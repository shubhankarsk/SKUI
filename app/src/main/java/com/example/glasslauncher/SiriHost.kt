package com.example.glasslauncher

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.AndroidUiDispatcher
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class SiriPhase { Off, Listening, Thinking, Answer }

/** Somebody from the address book, with the one number that was settled on. */
class Person(val name: String, val number: String, val kind: String, val picture: ImageBitmap?)

/** Something in the calendar. [end] is the same as [start] for a reminder. */
class DayEvent(val title: String, val start: Long, val end: Long, val allDay: Boolean, val color: Int, val place: String) {
    /** The same without a word of what it is, for a phone that is locked. */
    fun unnamed() = DayEvent("Event", start, end, allDay, color, "")
}

/** Everything Siri's screen shows and asks for, whoever does the thinking: SKUI itself, or Bixby behind it. */
interface SiriFace {
    val phase: SiriPhase
    val shown: Boolean
    val words: String
    val asked: String
    val reply: SiriReply?
    val typing: Boolean

    /** The field has come, but the finger that pulled it out is still down. What it suggests, and the keyboard, wait for that. */
    val held: Boolean get() = false
    val full: Boolean

    /** Whether something on a [SiriCard.Picks] is ticked. */
    fun ticked(pick: Pick): Boolean = pick.on == true
    val turns: List<Turn>
    val loud: Float
    val stalled: Boolean

    /** While an answer is being read out, and how loud that is just now, from 0 to 1. */
    val speaking: Boolean get() = false
    fun voiced(): Float = 0f
    var covering: Boolean
    fun tap()
    fun touch()
    fun end()
    fun gone()
    fun listen()
    fun again()
    fun type()
    fun fold()
    fun unfold()
    fun submit(text: String, typed: Boolean)
    fun search(text: String)
    fun open(intent: Intent)
    fun start(app: InstalledApp, from: Offset? = null)
    fun help(question: String, app: InstalledApp)
    fun callFrom(card: SiriCard.Calling)
    fun send(person: Person, text: String, whatsapp: Boolean)
}

/** What Siri shows under its sentence. */
sealed interface SiriCard {
    class Fact(val big: String, val small: String, val credit: String = "") : SiriCard
    class Weather(val sky: Sky, val day: Int) : SiriCard
    class Page(val article: Article, val picture: ImageBitmap?) : SiriCard
    class Countdown(val endsAt: Long, val seconds: Int) : SiriCard
    class Alarm(val time: String, val small: String) : SiriCard

    /** Calls by itself at [at], unless it is stopped before. */
    class Calling(val person: Person, val at: Long) : SiriCard
    class Draft(val person: Person, val words: String, val whatsapp: Boolean) : SiriCard
    class People(val people: List<Person>, val pick: (Person) -> Unit) : SiriCard
    class Level(val value: Float, val brightness: Boolean) : SiriCard
    class Notices(val list: List<Notice>) : SiriCard
    class Agenda(val events: List<DayEvent>) : SiriCard
    class Picks(val list: List<Pick>, val pick: (Pick) -> Unit) : SiriCard
    class Helpers(val question: String, val apps: List<InstalledApp>) : SiriCard
    class Song(val media: Media) : SiriCard
    data object Examples : SiriCard
}

class SiriButton(val label: String, val main: Boolean = false, val act: () -> Unit)

/**
 * An answer. [slot] is a detail Siri still needs, for which it listens again. After [stay] milliseconds the
 * answer goes by itself; without one it stays until it is put away.
 */
class SiriReply(
    val say: String, val card: SiriCard? = null, val buttons: List<SiriButton> = emptyList(), val slot: Slot? = null,
    val stay: Long = 0L, val aloud: String = say
)

private class Line(val number: String, val kind: String, val main: Boolean, val mobile: Boolean)
private class Contact(val name: String, val starred: Boolean, val photo: String?, val lines: MutableList<Line> = mutableListOf())

/** Whether [ask] shows or changes something of the owner's, or opens an app, which a locked phone must not do. */
internal fun personal(ask: Ask): Boolean = when (ask) {
    is Ask.Fact, is Ask.Weather, is Ask.Money, is Ask.Look, is Ask.Think, is Ask.Say, is Ask.Need, is Ask.Torch, is Ask.Volume,
    is Ask.Brightness, is Ask.Media, Ask.Care, Ask.Bye -> false
    is Ask.Device -> ask.what != "battery" && ask.what != "lock"
    is Ask.Many -> ask.asks.any { personal(it) }
    else -> true
}

/** Assistant apps a question can be passed on to. */
private val helpers = listOf(
    "com.openai.chatgpt", "com.google.android.apps.bard", "com.anthropic.claude", "ai.perplexity.app.android",
    "ai.x.grok", "com.microsoft.copilot", "com.deepseek.chat"
)

private val hour = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val weekday = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.US)

/**
 * Siri itself: listens, works out what was meant, does it, and says so. It lives in an [activity], because Android
 * only lets something visible use the microphone, make a sound or change the volume. On the Home Screen that is
 * the Home Screen; over other apps it is [SiriActivity]. [onGone] runs once the drop is back in the island.
 *
 * Must be made in the activity's onCreate, since that is the last moment to register for permissions.
 */
class SiriHost(private val activity: ComponentActivity, private val onGone: () -> Unit = {}) : SiriFace {
    override var phase by mutableStateOf(SiriPhase.Off)
        private set
    /** True from the first drop until the island has swallowed the last of it. */
    override var shown by mutableStateOf(false)
        private set
    /** The words being heard, as they come in. */
    override var words by mutableStateOf("")
        private set
    /** The last whole request. */
    override var asked by mutableStateOf("")
        private set
    override var reply by mutableStateOf<SiriReply?>(null)
        private set
    /** Whether something is to be typed: into the field on the body, or into the one under the conversation. */
    override var typing by mutableStateOf(false)
        private set
    override var held by mutableStateOf(false)
        private set
    /** Whether the card has been pulled open into the whole conversation. */
    override var full by mutableStateOf(false)
        private set
    /** What was asked and said since Siri came up. */
    override val turns = mutableStateListOf<Turn>()
    override var loud by mutableFloatStateOf(0f)
        private set
    override var speaking by mutableStateOf(false)
        private set
    /** A detail is still missing, but nobody said it in time. */
    override var stalled by mutableStateOf(false)
        private set
    /** Whether the drop is large enough to stand in for the island, which then hides. */
    override var covering by mutableStateOf(false)

    /** Starts an app the way the screen around Siri does, or plainly when nothing is set. */
    var launch: ((InstalledApp, Offset?) -> Unit)? = null

    private val scope = CoroutineScope(SupervisorJob() + AndroidUiDispatcher.Main)
    private var work: Job? = null
    private var leave: Job? = null
    private var slot: Slot? = null
    /** What was asked last and in which words, for "and tomorrow" and "text her". It outlasts Siri's visit by two minutes, and is nowhere but here. */
    private var last: Ask? = null
    private var lastSaid = ""
    private var lastAt = 0L
    /** The phone's switches that are pressed once Siri has left the screen. */
    private val presses = ArrayList<Pair<String, Boolean?>>()
    private var byHand = false
    private var asking: CompletableDeferred<Map<String, Boolean>>? = null
    private val permissions = activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { given ->
        asking?.complete(given)
        asking = null
    }
    private val audio = activity.getSystemService(AudioManager::class.java)
    private val voice = Speaker(activity)
    private val ear = Ear(
        activity, onLevel = { loud = it }, onWords = { words = it }, onDone = { submit(it, typed = false) }, onDeaf = { missed(it) }
    )

    // ---- Coming and going ----

    /** Whether keys, and Android's Back among them, come to the screen Siri is on. */
    val focused: Boolean get() = activity.hasWindowFocus()

    /** With [byPull] a finger is still down, which [let] tells the end of. Siri is seen at once, but listens only when [after] has returned. */
    fun begin(typed: Boolean = false, byPull: Boolean = false, after: (suspend () -> Unit)? = null) {
        held = byPull
        leave?.cancel()
        work?.cancel()
        reply = null
        slot = null
        if (SystemClock.uptimeMillis() - lastAt > 120_000L) last = null
        asked = ""
        words = ""
        stalled = false
        turns.clear()
        full = false
        shown = true
        HeySiri.hold(this)
        typing = typed
        byHand = typed
        voice.prepare()
        if (typed) phase = SiriPhase.Answer else hear(after)
    }

    fun let() {
        held = false
    }

    override fun listen() = hear(null)

    private fun hear(after: (suspend () -> Unit)?) {
        held = false
        leave?.cancel()
        work?.cancel()
        voice.hush()
        speaking = false
        loud = 0f
        words = ""
        byHand = false
        typing = false
        full = false
        phase = SiriPhase.Listening
        work = scope.launch {
            if (!allowed(Manifest.permission.RECORD_AUDIO)) {
                return@launch show(
                    SiriReply(
                        "Siri needs the microphone to hear you.",
                        buttons = listOf(SiriButton("Type Instead") { type() }, SiriButton("Allow", main = true) { appSettings() })
                    )
                )
            }
            after?.invoke()
            // Bixby, or whatever else called Siri up, may still have the microphone. A screen that is being recorded with sound has it all the time.
            val breath = HeySiri.takeBreath()
            if (breath == null) withTimeoutOrNull(if (after == null) 900L else 300L) { while (taken()) delay(40L) }
            ear.start(names(), breath)
        }
    }

    private fun taken(): Boolean = runCatching { audio.activeRecordingConfigurations.isNotEmpty() }.getOrDefault(false)

    /** Opens the field for typing. Once something has been said, that is the one under the conversation. */
    override fun type() {
        leave?.cancel()
        ear.stop()
        voice.hush()
        speaking = false
        full = turns.isNotEmpty()
        typing = true
        phase = SiriPhase.Answer
    }

    /** Pulling the card down opens the whole conversation, and folding it goes back to the card. */
    override fun unfold() = type()

    override fun voiced(): Float = voice.loud()

    override fun fold() {
        if (reply == null) return end()
        full = false
        typing = false
    }

    /** A tap on the drop: ends the request, or cuts an answer short to hear the next one. */
    override fun tap() {
        when (phase) {
            SiriPhase.Listening -> ear.finish()
            SiriPhase.Answer -> listen()
            else -> Unit
        }
    }

    /** Somebody is reading or touching the card, so it no longer goes by itself. */
    override fun touch() {
        leave?.cancel()
    }

    override fun end() {
        if (phase == SiriPhase.Off) return
        // While the field still has it. Once the window has lost the focus, Android keeps in mind that the keyboard is wanted, and brings it back with Home.
        if (typing) activity.hideKeyboard()
        leave?.cancel()
        work?.cancel()
        asking = null
        ear.stop()
        voice.hush()
        speaking = false
        phase = SiriPhase.Off
    }

    /** The drop is back in the island. */
    override fun gone() {
        if (phase != SiriPhase.Off || !shown) return
        shown = false
        covering = false
        reply = null
        typing = false
        full = false
        turns.clear()
        words = ""
        // A launcher runs all day, so it does not keep a voice loaded for the next time.
        voice.end()
        HeySiri.release(this)
        if (presses.isNotEmpty()) PhoneControls.pressAll(activity.applicationContext, presses.toList(), audio)
        presses.clear()
        onGone()
    }

    /** Without any animation, for when nobody can see it. A question about a permission keeps it alive. */
    fun stop() {
        if (asking != null || unlocking) return
        end()
        gone()
    }

    fun destroy() {
        end()
        voice.end()
        HeySiri.release(this)
        scope.cancel()
    }

    private suspend fun allowed(vararg wanted: String): Boolean {
        fun missing() = wanted.filter { activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing().isEmpty()) return true
        val answer = CompletableDeferred<Map<String, Boolean>>()
        asking = answer
        if (runCatching { permissions.launch(missing().toTypedArray()) }.isFailure) {
            asking = null
            return false
        }
        answer.await()
        return missing().isEmpty()
    }

    // ---- Requests ----

    private fun names(): List<String> = LauncherState.apps.flatMap { listOf(it.label, it.also) }.filter { it.isNotEmpty() }.distinct()

    /** "Jarvis, …" is meant for him. On a locked phone Siri answers herself. */
    private fun forJarvis(text: String): Boolean {
        val asked = Regex("^(?:hey |ok |ask |tell )*jarvis\\b[\\s,:]*(.*)$", RegexOption.IGNORE_CASE).find(text.trim())?.groupValues?.get(1) ?: return false
        if (activity.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return false
        JarvisSession.passed = asked.ifBlank { null }
        end()
        activity.openSkuiSettings(SettingsPage.JarvisTalk)
        return true
    }

    override fun submit(text: String, typed: Boolean) {
        if (text.isBlank() || forJarvis(text)) return
        ear.stop()
        voice.hush()
        speaking = false
        leave?.cancel()
        work?.cancel()
        byHand = typed
        asked = text.trim().replaceFirstChar { it.uppercase() }
        words = ""
        loud = 0f
        stalled = false
        // The field has done its work. Under the conversation it stays for the next line.
        if (!full) typing = false
        turns.add(Turn(asked))
        phase = SiriPhase.Thinking
        work = scope.launch {
            val since = System.currentTimeMillis()
            if (LauncherState.everyApp.isEmpty()) LauncherState.everyApp = withContext(Dispatchers.IO) { readApps() }
            val open = slot
            val known = names()
            val now = LocalDateTime.now()
            val ask = withContext(Dispatchers.Default) {
                sense(text, known, now, open, last, lastSaid)
            }
            slot = null
            if (ask != Ask.Bye) {
                last = ask
                if (open == null) lastSaid = text
            }
            lastAt = SystemClock.uptimeMillis()
            val answer = runCatching { answer(ask, open) }.getOrElse {
                if (it is CancellationException) throw it
                SiriReply("Something went wrong with that. Please try again.")
            }
            // Long enough to be seen thinking, or the drop would only twitch.
            delay((520L - (System.currentTimeMillis() - since)).coerceAtLeast(0L))
            if (answer == null) end() else show(answer)
        }
    }

    private fun show(next: SiriReply) {
        reply = next
        slot = next.slot
        turns.lastOrNull()?.reply = next
        phase = SiriPhase.Answer
        fun onward() {
            speaking = false
            when {
                phase != SiriPhase.Answer || reply !== next -> Unit
                next.slot != null && !byHand -> again()
                next.slot != null -> type()
                next.stay > 0L && !full -> {
                    leave?.cancel()
                    leave = scope.launch {
                        delay(next.stay)
                        end()
                    }
                }
            }
        }
        val silent = LauncherState.prefs.siriHush && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL
        if (!byHand && LauncherState.prefs.siriSpeaks && !silent && next.aloud.isNotBlank()) {
            speaking = true
            voice.say(next.aloud) { onward() }
        } else {
            scope.launch {
                delay(if (next.slot != null) 500L else 0L)
                onward()
            }
        }
    }

    /** Listens for the missing detail, with the question still on the card. */
    override fun again() {
        stalled = false
        words = ""
        loud = 0f
        typing = false
        full = false
        phase = SiriPhase.Listening
        ear.start(names())
    }

    private fun missed(why: Deaf) {
        loud = 0f
        if (phase != SiriPhase.Listening) return
        when (why) {
            // Nobody spoke. iOS goes away without a word, too.
            Deaf.Silence -> if (reply == null) end() else {
                stalled = reply?.slot != null
                phase = SiriPhase.Answer
            }
            Deaf.Offline -> show(SiriReply("The phone's speech recognition needs an internet connection.", buttons = listOf(SiriButton("Type Instead", true) { type() })))
            Deaf.NoMicrophone -> show(
                SiriReply(
                    "The speech recognition on this phone may not use the microphone. Allow it for the Google app too.",
                    buttons = listOf(SiriButton("Type Instead", true) { type() })
                )
            )
            Deaf.NoEngine -> show(
                SiriReply(
                    "This phone has no speech recognition for English. Speech Recognition & Synthesis from Google adds it.",
                    buttons = listOf(SiriButton("Type Instead") { type() }, SiriButton("Get It", true) { store("com.google.android.tts") })
                )
            )
            Deaf.Trouble -> show(
                SiriReply("I couldn't listen just now.", buttons = listOf(SiriButton("Type Instead") { type() }, SiriButton("Try Again", true) { listen() }))
            )
        }
    }

    // ---- Doing things ----

    /** Leaves, and opens [intent] on the way out. */
    private fun go(intent: Intent, say: String = ""): SiriReply? {
        if (runCatching { activity.startActivity(intent) }.isFailure) return SiriReply("No app on this phone can do that.")
        return if (say.isEmpty()) null else SiriReply(say, stay = 1200L)
    }

    private fun tryOpen(intent: Intent): Boolean = runCatching { activity.startActivity(intent) }.isSuccess

    override fun open(intent: Intent) {
        if (tryOpen(intent)) end()
    }

    private fun appSettings() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}")))

    private fun store(name: String) {
        if (!tryOpen(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$name")))) {
            open(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$name")))
        } else {
            end()
        }
    }

    /** Opens [app], which grows out of [from] when its icon was seen there. */
    override fun start(app: InstalledApp, from: Offset?) {
        val show = launch
        end()
        if (show != null) show(app, from) else activity.startApp(app)
    }

    override fun search(text: String) = open(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text))

    private var unlocking = false

    /** Another app has opened Siri, and not its owner. */
    var strange = false

    /** Brings up the phone's own lock, when there is one, and tells whether it was opened. */
    private suspend fun unlocked(): Boolean {
        val guard = activity.getSystemService(KeyguardManager::class.java)
        if (!guard.isKeyguardLocked) return true
        val opened = CompletableDeferred<Boolean>()
        unlocking = true
        try {
            guard.requestDismissKeyguard(activity, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    opened.complete(true)
                }

                override fun onDismissCancelled() {
                    opened.complete(false)
                }

                override fun onDismissError() {
                    opened.complete(false)
                }
            })
            return opened.await()
        } finally {
            unlocking = false
        }
    }

    /** On a locked phone Siri says only what anybody may hear. For everything else it wants the phone unlocked first. */
    private suspend fun answer(ask: Ask, open: Slot?): SiriReply? =
        if (personal(ask) && !unlocked()) SiriReply("You’ll need to unlock your phone first.", stay = 2600L) else carryOut(ask, open)

    private suspend fun carryOut(ask: Ask, open: Slot?): SiriReply? = when (ask) {
        is Ask.Open -> {
            val named = LauncherState.apps.filter { it.isCalled(ask.app) }
            (named.firstOrNull { it.user == null } ?: named.firstOrNull())?.let { start(it) }
            null
        }
        is Ask.Call -> call(ask.who)
        is Ask.Message -> message(ask)
        is Ask.Timer -> timer(ask.seconds)
        is Ask.TimerVerb -> timerVerb(ask.verb)
        is Ask.Alarm -> alarm(ask)
        is Ask.Remind -> remind(ask)
        is Ask.Agenda -> agenda(ask.day)
        is Ask.Torch -> torch(ask.on)
        is Ask.Volume -> volume(ask)
        is Ask.Brightness -> brightness(ask)
        is Ask.Media -> media(ask.verb)
        is Ask.Play -> play(ask.what)
        is Ask.Fact -> SiriReply(ask.say, SiriCard.Fact(ask.big, ask.small))
        is Ask.Weather -> weather(ask, open)
        is Ask.Money -> money(ask)
        is Ask.Look -> look(ask.topic, ask.question)
        is Ask.Go -> {
            val place = Uri.encode(ask.place)
            val route = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$place"))
            if (ask.drive && tryOpen(route)) null else go(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$place")))
        }
        is Ask.Search -> go(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, ask.words))
        is Ask.Notices -> notices(ask.from)
        is Ask.Device -> device(ask.what)
        is Ask.Switch -> switch(ask.id, ask.on)
        is Ask.Rest -> rest(ask)
        is Ask.Many -> many(ask.asks)
        is Ask.Need -> SiriReply(ask.question, slot = ask.slot)
        is Ask.Say -> if (ask.words.startsWith("Try:")) SiriReply("Here are some things you can ask.", SiriCard.Examples) else SiriReply(ask.words)
        Ask.Care -> care()
        Ask.Bye -> null
        is Ask.Think -> think(ask.question)
        is Ask.Hand -> {
            val app = LauncherState.apps.firstOrNull { it.packageName == ask.helper && it.user == null }
            if (app == null) SiriReply("${ask.name} isn’t on this phone.") else {
                help(ask.question, app)
                null
            }
        }
    }

    /** One after the other. What they say is put together, and the last one that has something to show shows it. */
    private suspend fun many(asks: List<Ask>): SiriReply? {
        val told = ArrayList<SiriReply>()
        asks.forEachIndexed { index, ask ->
            val reply = carryOut(ask, null)
            // Music that pauses says nothing by itself.
            if (reply != null) told.add(reply) else if (index == asks.lastIndex && told.none { it.buttons.isNotEmpty() }) return null
        }
        if (told.isEmpty()) return null
        val shows = told.lastOrNull { it.card != null } ?: told.last()
        return SiriReply(
            told.joinToString(" ") { it.say }, shows.card, told.lastOrNull { it.buttons.isNotEmpty() }?.buttons ?: emptyList(), told.last().slot,
            // Long enough to read all of it.
            stay = if (told.any { it.slot != null || it.buttons.isNotEmpty() || it.stay == 0L }) 0L else told.sumOf { it.stay } + 600L
        )
    }

    /** Presses one of the phone's switches. That happens in Samsung's own panel, out of sight, and only when nothing of Siri is in the way any more. */
    private fun switch(id: String, on: Boolean?): SiriReply? {
        val name = kindOf(id)?.label ?: return device(id)
        val now = PhoneControls.state(activity, id, audio)
        if (on != null && now == on) return SiriReply("$name is already ${if (on) "on" else "off"}.", stay = 1500L)
        if (!PhoneControls.reaches(activity, id)) return device(id)
        presses.add(id to on)
        val to = on ?: now?.not()
        return SiriReply(if (to == null) "Switching $name." else "Turning ${if (to) "on" else "off"} $name.", stay = 700L)
    }

    private fun rest(ask: Ask.Rest): SiriReply {
        val one = if (ask.name.isEmpty()) Focuses.now ?: Focuses.of(Focuses.DND) else Focuses.all.firstOrNull { it.name.equals(ask.name, true) }
            ?: Focuses.all.firstOrNull { it.name.startsWith(ask.name, true) }
        if (one == null) return SiriReply("You have no Focus called ${ask.name}. There are " + Focuses.all.joinToString(", ") { it.name } + ".")
        val on = Focuses.now?.id == one.id
        if (!ask.on) {
            if (!on) return SiriReply("${one.name} is already off.", stay = 1500L)
            Focuses.end(activity.applicationContext)
            return SiriReply("${one.name} is off.", stay = 1200L)
        }
        if (on && ask.minutes == null) return SiriReply("${one.name} is already on.", stay = 1500L)
        Focuses.begin(one.id, ask.minutes?.let { System.currentTimeMillis() + it * 60_000L } ?: 0L)
        return SiriReply("${one.name} is on" + if (ask.minutes == null) "." else ", ${Focuses.words(activity).replaceFirstChar { it.lowercase() }}.", stay = 1500L)
    }

    private fun care(): SiriReply {
        val india = (activity.getSystemService(TelephonyManager::class.java).networkCountryIso.ifEmpty { Locale.getDefault().country }).equals("in", true)
        val number = if (india) "14416" else ""
        return SiriReply(
            "It sounds like you're carrying something very heavy, and you don't have to do that alone. " +
                if (india) "Tele MANAS, 14416, is free and answers day and night." else "Please reach out to someone you trust, or to a helpline near you, now.",
            buttons = listOf(
                if (india) SiriButton("Call 14416", true) { open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) }
                else SiriButton("Find a Helpline", true) { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://findahelpline.com"))) }
            )
        )
    }

    // ---- People ----

    private fun readContacts(): List<Contact> {
        val found = LinkedHashMap<Long, Contact>()
        val phone = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        Trace.note(Trace.Kind.Contacts, "Siri")
        val columns = arrayOf("contact_id", "display_name", "data1", "data2", "data3", "is_super_primary", "starred", "photo_thumb_uri")
        activity.contentResolver.query(phone, columns, null, null, "display_name")?.use { row ->
            while (row.moveToNext()) {
                val number = row.getString(2) ?: continue
                val contact = found.getOrPut(row.getLong(0)) { Contact(row.getString(1) ?: number, row.getInt(6) == 1, row.getString(7)) }
                // The same number often comes twice, once from WhatsApp.
                if (contact.lines.any { digitsOnly(it.number).takeLast(10) == digitsOnly(number).takeLast(10) }) continue
                val type = row.getInt(3)
                val kind = ContactsContract.CommonDataKinds.Phone.getTypeLabel(activity.resources, type, row.getString(4)).toString()
                contact.lines.add(Line(number, kind, row.getInt(5) == 1, type == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE))
            }
        }
        return found.values.toList()
    }

    private fun digitsOnly(number: String) = number.filter { it.isDigit() || it == '+' }

    private fun Contact.person(line: Line): Person {
        val picture = photo?.let { address ->
            runCatching { activity.contentResolver.openInputStream(Uri.parse(address))?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
        }
        return Person(name, line.number, line.kind, picture?.asImageBitmap())
    }

    /** Whoever [who] may be: nobody, one person with one number, or a few to choose from. */
    private suspend fun find(who: String): List<Person> = withContext(Dispatchers.IO) {
        val number = digitsOnly(digits(who).replace(" ", ""))
        if (number.length >= 3 && digits(who).none { it.isLetter() }) {
            return@withContext listOf(Person(number, number, "", null))
        }
        val all = readContacts()
        val likely = people(who, all.map { it.name }).map { all[it] }.sortedByDescending { it.starred }
        if (likely.size == 1) {
            val lines = likely[0].lines
            val best = lines.firstOrNull { it.main } ?: lines.singleOrNull() ?: lines.singleOrNull { it.mobile }
            if (best != null) listOf(likely[0].person(best)) else lines.map { likely[0].person(it) }
        } else {
            likely.take(5).mapNotNull { one -> (one.lines.firstOrNull { it.main || it.mobile } ?: one.lines.firstOrNull())?.let { one.person(it) } }
        }
    }

    private fun strangers() = SiriReply(
        "I need your contacts to find people by name.",
        buttons = listOf(SiriButton("Open Settings", true) { appSettings() })
    )

    private suspend fun call(who: String): SiriReply? {
        if (digits(who).any { it.isLetter() } && !allowed(Manifest.permission.READ_CONTACTS)) return strangers()
        val found = find(who)
        return when (found.size) {
            0 -> SiriReply("I couldn't find ${who.words()} in your contacts.")
            1 -> dial(found[0])
            else -> SiriReply("Which one?", SiriCard.People(found) { one -> pick { dial(one) } })
        }
    }

    /** Goes on with what was chosen from a list. */
    private fun pick(next: suspend () -> SiriReply?) {
        leave?.cancel()
        voice.hush()
        speaking = false
        work?.cancel()
        work = scope.launch { next()?.let { show(it) } ?: end() }
    }

    private suspend fun dial(person: Person): SiriReply? {
        val number = Uri.fromParts("tel", person.number, null)
        val emergency = person.number.length <= 4 || runCatching {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && activity.getSystemService(TelephonyManager::class.java).isEmergencyNumber(person.number)
        }.getOrDefault(false)
        // Short numbers are only ever filled in. The person makes that call.
        if (emergency || !allowed(Manifest.permission.CALL_PHONE)) return go(Intent(Intent.ACTION_DIAL, number))
        // Opened by another app, Siri might be hearing that app's voice. Then nobody is called without a tap.
        if (strange) return SiriReply("Call ${person.name}?", buttons = listOf(SiriButton("Cancel") { end() }, SiriButton("Call", true) { callNow(person) }))
        return SiriReply(
            "Calling ${person.name}.", SiriCard.Calling(person, System.currentTimeMillis() + CALL_WAIT),
            buttons = listOf(SiriButton("Cancel") { end() }, SiriButton("Call Now", true) { callNow(person) })
        )
    }

    /** The time to change one's mind is up. */
    override fun callFrom(card: SiriCard.Calling) {
        if (phase == SiriPhase.Answer && reply?.card === card) callNow(card.person)
    }

    private fun callNow(person: Person) {
        val number = Uri.fromParts("tel", person.number, null)
        if (!tryOpen(Intent(Intent.ACTION_CALL, number))) tryOpen(Intent(Intent.ACTION_DIAL, number))
        end()
    }

    private suspend fun message(ask: Ask.Message): SiriReply? {
        if (digits(ask.who).any { it.isLetter() } && !allowed(Manifest.permission.READ_CONTACTS)) return strangers()
        val found = find(ask.who)
        return when (found.size) {
            0 -> SiriReply("I couldn't find ${ask.who.words()} in your contacts.")
            1 -> draft(found[0], ask)
            else -> SiriReply("Which one?", SiriCard.People(found) { one -> pick { draft(one, ask) } })
        }
    }

    private fun draft(person: Person, ask: Ask.Message) = SiriReply(
        "Your message to ${person.name} is ready. You send it in ${if (ask.whatsapp) "WhatsApp" else "Messages"}.",
        SiriCard.Draft(person, ask.words, ask.whatsapp)
    )

    /** Opens the message in its app, written out. Android leaves the sending to the person. */
    override fun send(person: Person, text: String, whatsapp: Boolean) {
        val intent = if (whatsapp) {
            val phone = activity.getSystemService(TelephonyManager::class.java)
            val country = phone.simCountryIso.ifEmpty { phone.networkCountryIso }.ifEmpty { Locale.getDefault().country }.uppercase()
            val full = (PhoneNumberUtils.formatNumberToE164(person.number, country) ?: person.number).filter { it.isDigit() }
            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$full?text=${Uri.encode(text)}")).setPackage("com.whatsapp")
        } else {
            Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", person.number, null)).putExtra("sms_body", text)
        }
        if (tryOpen(intent)) end() else show(SiriReply(if (whatsapp) "WhatsApp isn't on this phone." else "No app on this phone sends messages."))
    }

    // ---- Time ----

    /** Waits a moment for [sign] that another app did as it was asked. Android itself never says. */
    private suspend fun seen(sign: () -> Boolean): Boolean {
        repeat(9) {
            if (runCatching(sign).getOrDefault(false)) return true
            delay(150L)
        }
        return false
    }

    private suspend fun timer(seconds: Int): SiriReply {
        if (seconds !in 1..86400) return SiriReply("A timer can run for up to 24 hours.")
        val set = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (!tryOpen(set)) return SiriReply("The clock app on this phone doesn't take timers from other apps.")
        val end = System.currentTimeMillis() + seconds * 1000L
        val runs = seen { PhoneFeed.notices.any { it.live?.kind == LiveKind.Timer && it.live.countsDown && abs(it.live.base - end) < 6000L } }
        val length = lengthWords(seconds)
        if (!runs) return SiriReply("I passed a timer for $length to your clock app.", buttons = listOf(SiriButton("Show Timers") { open(Intent(AlarmClock.ACTION_SHOW_TIMERS)) }), stay = 5000L)
        return SiriReply("${length.replaceFirstChar { it.uppercase() }}, counting down.", SiriCard.Countdown(end, seconds), stay = 2400L)
    }

    private fun timerVerb(verb: String): SiriReply? {
        val running = PhoneFeed.notices.firstOrNull { it.live?.kind == LiveKind.Timer && it.live.countsDown }
        if (running == null) {
            return if (PhoneFeed.connected) SiriReply("There's no timer running.", stay = 2200L) else go(Intent(AlarmClock.ACTION_SHOW_TIMERS))
        }
        val info = running.live
        if (verb == "left") {
            val left = info?.clockAt(System.currentTimeMillis()) ?: return go(Intent(AlarmClock.ACTION_SHOW_TIMERS))
            return SiriReply("There's $left left on your timer.", SiriCard.Fact(left, "Timer"), stay = 4000L)
        }
        val wanted = when (verb) {
            "pause" -> listOf("pause", "stop")
            "resume" -> listOf("resume", "start", "continue")
            else -> listOf("cancel", "dismiss", "delete", "reset")
        }
        val button = running.actions.firstOrNull { (label, _) -> wanted.any { it in label.lowercase() } }
            ?: return go(Intent(AlarmClock.ACTION_SHOW_TIMERS))
        PhoneFeed.send(activity, button.second)
        return SiriReply(if (verb == "pause") "Timer paused." else if (verb == "resume") "Timer resumed." else "Timer cancelled.", stay = 1600L)
    }

    private suspend fun alarm(ask: Ask.Alarm): SiriReply {
        val set = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, ask.time.hour).putExtra(AlarmClock.EXTRA_MINUTES, ask.time.minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (ask.label.isNotEmpty()) set.putExtra(AlarmClock.EXTRA_MESSAGE, ask.label)
        // Java's calendar counts from Sunday, which is 1.
        if (ask.days.isNotEmpty()) set.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(ask.days.map { it.value % 7 + 1 }))
        if (!tryOpen(set)) return SiriReply("The clock app on this phone doesn't take alarms from other apps.")
        val time = ask.time.format(hour)
        val days = when {
            ask.days.isEmpty() -> if (ask.time.isAfter(LocalTime.now())) "today" else "tomorrow"
            ask.days.size == 7 -> "every day"
            ask.days.size == 5 && ask.days.none { it.value > 5 } -> "on weekdays"
            else -> "every " + ask.days.joinToString(" and ") { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } }
        }
        // The phone tells when its next alarm is, which confirms this one unless another comes first.
        val alarms = activity.getSystemService(AlarmManager::class.java)
        val rings = seen {
            alarms.nextAlarmClock?.triggerTime?.let {
                val next = LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault())
                next.hour == ask.time.hour && next.minute == ask.time.minute
            } == true
        }
        return SiriReply(
            if (rings) "Your alarm is set for $time $days." else "I asked your clock app for an alarm at $time $days.",
            SiriCard.Alarm(time, listOf(ask.label, days.replaceFirstChar { it.uppercase() }).filter { it.isNotEmpty() }.joinToString(" · ")), stay = 3200L
        )
    }

    private suspend fun remind(ask: Ask.Remind): SiriReply? {
        val at = ask.at ?: return SiriReply("When should I remind you?", slot = Slot(Slot.Kind.RemindWhen, ask.what))
        val start = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val end = start + 15 * 60000L
        val form = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra("title", ask.what)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
        if (!allowed(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) return go(form)
        val saved = withContext(Dispatchers.IO) {
            runCatching {
                val calendar = activity.contentResolver.query(
                    CalendarContract.Calendars.CONTENT_URI, arrayOf("_id"), "calendar_access_level>=500 AND visible=1", null, "isPrimary DESC, _id"
                )?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return@runCatching false
                val event = activity.contentResolver.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
                    put("calendar_id", calendar)
                    put("title", ask.what)
                    put("dtstart", start)
                    put("dtend", end)
                    put("eventTimezone", TimeZone.getDefault().id)
                }) ?: return@runCatching false
                activity.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
                    put("event_id", ContentUris.parseId(event))
                    put("minutes", 0)
                    put("method", 1)
                })
                true
            }.getOrDefault(false)
        }
        if (!saved) return go(form)
        val today = LocalDate.now()
        val day = when (at.toLocalDate()) {
            today -> "today"
            today.plusDays(1) -> "tomorrow"
            else -> "on " + at.format(weekday)
        }
        return SiriReply(
            "OK, your calendar will remind you $day at ${at.format(hour)}.",
            SiriCard.Agenda(listOf(DayEvent(ask.what, start, start, false, 0, ""))), stay = 5000L
        )
    }

    private suspend fun agenda(day: Int?): SiriReply {
        if (!allowed(Manifest.permission.READ_CALENDAR)) {
            return SiriReply("I need your calendar for that.", buttons = listOf(SiriButton("Open Settings", true) { appSettings() }))
        }
        val zone = ZoneId.systemDefault()
        val from = if (day == null) Instant.now() else LocalDate.now().plusDays(day.toLong()).atStartOfDay(zone).toInstant()
        val until = if (day == null) from.plusSeconds(30L * 86400L) else from.plusSeconds(86400L)
        val events = withContext(Dispatchers.IO) {
            val span = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(span, from.toEpochMilli())
            ContentUris.appendId(span, until.toEpochMilli())
            val list = ArrayList<DayEvent>()
            runCatching {
                activity.contentResolver.query(
                    span.build(), arrayOf("title", "begin", "end", "allDay", "displayColor", "eventLocation"), "visible=1", null, "begin ASC"
                )?.use {
                    while (it.moveToNext() && list.size < 40) {
                        list.add(DayEvent(it.getString(0) ?: "No title", it.getLong(1), it.getLong(2), it.getInt(3) == 1, it.getInt(4), it.getString(5).orEmpty()))
                    }
                }
            }
            list
        }
        if (day == null) {
            val next = events.firstOrNull { !it.allDay && it.start > System.currentTimeMillis() } ?: return SiriReply("Nothing is planned in the next 30 days.")
            val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(next.start), zone)
            val on = if (at.toLocalDate() == LocalDate.now()) "today" else "on " + at.format(weekday)
            return SiriReply("Next is ${next.title}, $on at ${at.format(hour)}.", SiriCard.Agenda(listOf(next)))
        }
        val name = when (day) {
            0 -> "today"
            1 -> "tomorrow"
            else -> "on " + LocalDate.now().plusDays(day.toLong()).format(weekday)
        }
        if (events.isEmpty()) return SiriReply("You have nothing planned $name.")
        return SiriReply("You have ${if (events.size == 1) "one event" else "${events.size} events"} $name.", SiriCard.Agenda(events.take(5)))
    }

    // ---- The phone ----

    private suspend fun torch(on: Boolean): SiriReply {
        val done = withContext(Dispatchers.IO) {
            runCatching {
                val cameras = activity.getSystemService(CameraManager::class.java)
                val lamp = cameras.cameraIdList.first { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                cameras.setTorchMode(lamp, on)
            }.isSuccess
        }
        return SiriReply(if (!done) "The flashlight isn't available right now." else if (on) "The flashlight is on." else "The flashlight is off.", stay = 1300L)
    }

    private fun volume(ask: Ask.Volume): SiriReply {
        val most = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val now = audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / most
        val wanted = (ask.to?.toFloat() ?: (now + ask.step)).coerceIn(0f, 100f)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (wanted / 100f * most).roundToInt(), 0) }
        val got = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / most
        return SiriReply("Volume is at ${(got * 100).roundToInt()} percent.", SiriCard.Level(got, false), stay = 1800L)
    }

    private fun brightness(ask: Ask.Brightness): SiriReply {
        if (!Settings.System.canWrite(activity)) {
            return SiriReply(
                "SKUI needs permission to change the brightness.",
                buttons = listOf(SiriButton("Allow", true) {
                    open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${activity.packageName}")))
                })
            )
        }
        val now = runCatching { Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(128) * 100f / 255f
        val wanted = (ask.to?.toFloat() ?: (now + ask.step)).coerceIn(1f, 100f)
        runCatching { Settings.System.putInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (wanted * 2.55f).roundToInt().coerceIn(1, 255)) }
        return SiriReply("Brightness is at ${wanted.roundToInt()} percent.", SiriCard.Level(wanted / 100f, true), stay = 1800L)
    }

    private fun media(verb: String): SiriReply? {
        val now = PhoneFeed.media
        when (verb) {
            "what" -> return when {
                now != null -> SiriReply("This is ${now.title}" + if (now.artist.isBlank()) "." else " by ${now.artist}.", SiriCard.Song(now))
                PhoneFeed.connected -> SiriReply("Nothing is playing on this phone.")
                else -> SiriReply(
                    "I need Notification Access to see what's playing.",
                    buttons = listOf(SiriButton("Open Settings", true) {
                        activity.openNotificationAccess()
                        end()
                    })
                )
            }
            "next" -> PhoneFeed.next(audio)
            "previous" -> PhoneFeed.previous(audio)
            else -> {
                val playing = now?.playing ?: audio.isMusicActive
                if (playing != (verb == "play")) PhoneFeed.playPause(audio)
            }
        }
        return null
    }

    private fun play(what: String): SiriReply? {
        val on = Regex("""^(.+) (?:on|in|with|using) ([^ ]+(?: [^ ]+)?)$""", RegexOption.IGNORE_CASE).find(what)
        val app = on?.let { match -> nearest(match.groupValues[2].lowercase(), names())?.let { name -> LauncherState.apps.firstOrNull { it.isCalled(name) && it.user == null } } }
        val query = if (app != null && on != null) on.groupValues[1] else what
        val search = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").putExtra(SearchManager.QUERY, query)
        if (app == null) {
            if (tryOpen(search)) return null
            return go(Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra("query", query))
        }
        if (tryOpen(search.setPackage(app.packageName))) return null
        if (tryOpen(Intent(Intent.ACTION_SEARCH).setPackage(app.packageName).putExtra(SearchManager.QUERY, query))) return null
        start(app)
        return null
    }

    private fun notices(from: String?): SiriReply {
        if (!PhoneFeed.connected) {
            return SiriReply("I need Notification Access for that.", buttons = listOf(SiriButton("Open Settings", true) {
                activity.openNotificationAccess()
                end()
            }))
        }
        val all = PhoneFeed.notices.filter { !it.lasting && it.live == null && it.clearable }.sortedByDescending { it.time }
        val wanted = if (from == null) all else {
            all.filter { from in it.title.lowercase() || from in it.appName.lowercase() }
        }
        if (wanted.isEmpty()) return SiriReply(if (from == null) "You have no new notifications." else "There's nothing new from ${from.words()}.")
        val count = if (wanted.size == 1) "one notification" else "${wanted.size} notifications"
        val aloud = wanted.take(3).joinToString(" ") { "${it.appName}: ${it.title}. ${it.text}.".take(220) }
        return SiriReply("You have $count.", SiriCard.Notices(wanted.take(4)), aloud = "You have $count. $aloud")
    }

    private fun device(what: String): SiriReply? {
        fun edge(action: Int, needs: Int, wait: Long = 0L): SiriReply? {
            val service = EdgeService.running
            if (service == null || Build.VERSION.SDK_INT < needs) {
                return SiriReply("That needs SKUI Panels, in Accessibility.", buttons = listOf(SiriButton("Open Settings", true) { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }))
            }
            // Siri must be out of the way first, or it would be in the picture.
            service.actAfter(action, wait)
            return null
        }
        fun page(action: String, name: String): SiriReply? = go(Intent(action), "Android lets only you switch $name. Here it is.")
        return when (what) {
            "battery" -> {
                val battery = activity.getSystemService(BatteryManager::class.java)
                val level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                SiriReply("Your battery is at $level percent" + if (battery.isCharging) " and charging." else ".", SiriCard.Fact("$level%", if (battery.isCharging) "Charging" else "Battery"))
            }
            "screenshot" -> edge(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, Build.VERSION_CODES.P, 900L)
            "lock" -> edge(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, Build.VERSION_CODES.P, 500L)
            "power" -> edge(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG, Build.VERSION_CODES.O, 500L)
            "recents" -> edge(AccessibilityService.GLOBAL_ACTION_RECENTS, Build.VERSION_CODES.O, 400L)
            "alarms" -> go(Intent(AlarmClock.ACTION_SHOW_ALARMS))
            "camera" -> go(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            "wifi" -> page(Settings.ACTION_WIFI_SETTINGS, "Wi-Fi")
            "bluetooth" -> page(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth")
            "airplane" -> page(Settings.ACTION_AIRPLANE_MODE_SETTINGS, "flight mode")
            "data" -> page(Settings.ACTION_DATA_ROAMING_SETTINGS, "mobile data")
            "hotspot" -> page(Settings.ACTION_WIRELESS_SETTINGS, "the hotspot")
            "saver" -> page(Settings.ACTION_BATTERY_SAVER_SETTINGS, "power saving")
            "focus" -> page("android.settings.ZEN_MODE_SETTINGS", "Do Not Disturb")
            else -> go(Intent(Settings.ACTION_SETTINGS))
        }
    }

    // ---- The web ----

    private fun webOff() = SiriReply(
        "Answers from the web are switched off in SKUI Settings.",
        buttons = listOf(SiriButton("Turn On", true) {
            LauncherState.update(LauncherState.prefs.copy(siriWeb = true))
            submit(asked, byHand)
        })
    )

    private suspend fun weather(ask: Ask.Weather, open: Slot?): SiriReply {
        if (!LauncherState.prefs.siriWeb) return webOff()
        val place = ask.place ?: LauncherState.prefs.siriCity
        if (place.isBlank()) return SiriReply("Which city are you in? I'll remember it.", slot = Slot(Slot.Kind.WeatherWhere, ask.day.toString()))
        val sky = withContext(Dispatchers.IO) { SiriWeb.sky(place) } ?: return SiriReply("I couldn't get the weather for ${place.words()}.")
        if (open?.kind == Slot.Kind.WeatherWhere) LauncherState.update(LauncherState.prefs.copy(siriCity = sky.place))
        val day = ask.day.coerceIn(0, sky.days.lastIndex.coerceAtLeast(0))
        val that = sky.days.getOrNull(day)
        val say = if (day == 0 || that == null) {
            "It's ${sky.now} degrees and ${skyWords(sky.code).lowercase()} in ${sky.place}." + if ((that?.rain ?: 0) >= 40) " Rain is likely today." else ""
        } else {
            val name = if (day == 1) "Tomorrow" else LocalDate.now().plusDays(day.toLong()).dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
            "$name looks ${skyWords(that.code).lowercase()} in ${sky.place}, up to ${that.high} degrees."
        }
        return SiriReply(say, SiriCard.Weather(sky, day))
    }

    private suspend fun money(ask: Ask.Money): SiriReply {
        if (!LauncherState.prefs.siriWeb) return webOff()
        val rate = withContext(Dispatchers.IO) { SiriWeb.rate(ask.from, ask.to) } ?: return SiriReply("I couldn't get today's exchange rate.")
        val worth = String.format(Locale.US, "%,.2f", ask.amount * rate)
        return SiriReply(
            "${shown(ask.amount)} ${ask.from} is about $worth ${ask.to}.",
            SiriCard.Fact("$worth ${ask.to}", "${shown(ask.amount)} ${ask.from}", "Rates By Exchange Rate API")
        )
    }

    private suspend fun look(topic: String, question: String): SiriReply {
        val found = if (LauncherState.prefs.siriWeb) withContext(Dispatchers.IO) { SiriWeb.look(topic) } else null
        if (found == null) return pass(question)
        val picture = if (found.picture == null) null else withContext(Dispatchers.IO) { SiriWeb.picture(found.picture) }
        return SiriReply(
            firstSentences(found.words), SiriCard.Page(found, picture?.asImageBitmap()),
            buttons = listOf(SiriButton("Ask Another App") { show(pass(question)) }, SiriButton("Read More", true) { open(Intent(Intent.ACTION_VIEW, Uri.parse(found.link))) })
        )
    }

    /** A question of fact may still have an article that answers it. Anything else is passed on. */
    private suspend fun think(question: String): SiriReply {
        val about = subjectOf(question)
        return if (about == null) pass(question) else look(about, question)
    }

    private fun pass(question: String): SiriReply {
        val before = LauncherState.prefs.siriHelper
        val apps = helpers.mapNotNull { name -> LauncherState.apps.firstOrNull { it.packageName == name && it.user == null } }
            .sortedByDescending { it.packageName == before }
        return SiriReply(
            if (apps.isEmpty()) "I don't know that one, but the web may." else "I don't know that one. Shall I ask ${apps.first().label}?",
            SiriCard.Helpers(question, apps)
        )
    }

    /** Hands the question to another assistant: as shared text where it takes that, otherwise on the clipboard. */
    override fun help(question: String, app: InstalledApp) {
        LauncherState.update(LauncherState.prefs.copy(siriHelper = app.packageName))
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(app.packageName).putExtra(Intent.EXTRA_TEXT, question)
        if (tryOpen(share)) return end()
        runCatching { activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Question", question)) }
        Toast.makeText(activity, "Question copied. Paste it in ${app.label}.", Toast.LENGTH_LONG).show()
        end()
        activity.startApp(app)
    }

    // ---- Apps, when the Home Screen has not listed them yet ----

    private fun readApps(): List<InstalledApp> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return activity.packageManager.queryIntentActivities(query, 0).mapNotNull { info ->
            runCatching {
                InstalledApp(
                    info.activityInfo.packageName, info.activityInfo.name, info.loadLabel(activity.packageManager).toString(),
                    activity.iconsOf(info.activityInfo.packageName, info.activityInfo.name, LauncherState.prefs.uniformIcons, ICON_STYLE_DEFAULT) {
                        info.loadIcon(activity.packageManager)
                    }.day.asImageBitmap()
                )
            }.getOrNull()
        }.sortedBy { it.label.lowercase() }
    }

    companion object {
        /** How long a call can still be stopped. */
        const val CALL_WAIT = 3000L

        /** The Home Screen's own Siri, while the Home Screen is in front. */
        var atHome: SiriHost? = null

        /** The same as long as the Home Screen can be seen, perhaps under something that lets it through, as Bixby does. */
        var beneath: SiriHost? = null
    }
}

private fun String.words() = split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
