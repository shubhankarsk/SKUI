package com.example.glasslauncher

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.Condition
import android.service.notification.ZenPolicy
import android.text.format.DateFormat
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

/** Who may still ring. Android sorts people into these four and lets no app name single ones, other than by making them favorites in Contacts. */
internal enum class Who(val title: String, val people: Int) { Everyone("Everyone", 1), Contacts("Contacts Only", 2), Favorites("Favorites", 3), Nobody("No One", 4) }

/** A time at which a Focus comes on by itself. [days] has a bit for each day, Monday first, and [from] and [to] are minutes of the day. What ends before it begins ends the day after. */
internal data class FocusTime(val days: Int, val from: Int, val to: Int, val on: Boolean = true) {

    private fun on(day: LocalDate) = days shr (day.dayOfWeek.value - 1) and 1 == 1

    private fun span(day: LocalDate): Pair<LocalDateTime, LocalDateTime> {
        val begins = day.atStartOfDay().plusMinutes(from.toLong())
        return begins to (if (to > from) day else day.plusDays(1)).atStartOfDay().plusMinutes(to.toLong())
    }

    /** From when to when it is on, if [now] lies in it. */
    fun around(now: LocalDateTime): Pair<LocalDateTime, LocalDateTime>? {
        if (!on) return null
        return listOf(now.toLocalDate(), now.toLocalDate().minusDays(1)).filter { on(it) }.map { span(it) }.firstOrNull { !now.isBefore(it.first) && now.isBefore(it.second) }
    }

    /** When it begins next. */
    fun next(now: LocalDateTime): LocalDateTime? {
        if (!on) return null
        return (0L..7L).map { now.toLocalDate().plusDays(it) }.filter { on(it) }.map { span(it).first }.firstOrNull { it.isAfter(now) }
    }
}

/** One Focus: what it is called and looks like, who and what may still be heard, and when it comes on by itself. */
internal data class Focus(
    val id: String, val name: String, /** One of [FocusSigns]. */ val sign: String, val tint: Int,
    val calls: Who = Who.Favorites, val messages: Who = Who.Nobody, /** Somebody who calls a second time within a quarter of an hour. */ val repeats: Boolean = true,
    /** The apps that are heard all the same, by their owners. */
    val apps: Set<String> = emptySet(), val badges: Boolean = true, val times: List<FocusTime> = emptyList(),
    /** The [HomeSet] that is on Home while this is on, or empty for no change. */
    val home: String = ""
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("sign", sign).put("tint", tint).put("calls", calls.name).put("messages", messages.name)
        .put("repeats", repeats).put("apps", JSONArray(apps.toList())).put("badges", badges).put("home", home)
        .put("times", JSONArray().also { all -> times.forEach { all.put(JSONObject().put("days", it.days).put("from", it.from).put("to", it.to).put("on", it.on)) } })

    companion object {
        private fun who(name: String) = Who.entries.firstOrNull { it.name == name } ?: Who.Favorites

        fun of(one: JSONObject): Focus? {
            val id = one.optString("id").ifEmpty { return null }
            val apps = one.optJSONArray("apps") ?: JSONArray()
            val times = one.optJSONArray("times") ?: JSONArray()
            return Focus(
                id, one.optString("name").ifEmpty { return null }, one.optString("sign"), one.optInt("tint"), who(one.optString("calls")), who(one.optString("messages")),
                one.optBoolean("repeats", true), (0 until apps.length()).map { apps.getString(it) }.toSet(), one.optBoolean("badges", true),
                (0 until times.length()).map { times.getJSONObject(it) }.map { FocusTime(it.optInt("days"), it.optInt("from"), it.optInt("to"), it.optBoolean("on", true)) }, one.optString("home")
            )
        }
    }
}

/** The four that every iPhone has, and those it offers besides. */
internal val firstFocuses = listOf(
    Focus(Focuses.DND, "Do Not Disturb", "moon", 0xFF5E5CE6.toInt()),
    Focus("personal", "Personal", "person", 0xFFAF52DE.toInt(), Who.Contacts, Who.Favorites),
    Focus("work", "Work", "badge", 0xFF22B8C9.toInt(), Who.Contacts, Who.Favorites),
    Focus("sleep", "Sleep", "bed", 0xFF6A5AE8.toInt())
)

internal val moreFocuses = listOf(
    Focus("driving", "Driving", "car", 0xFF0A84FF.toInt(), Who.Contacts), Focus("fitness", "Fitness", "weights", 0xFF30D158.toInt(), Who.Contacts, Who.Favorites),
    Focus("gaming", "Gaming", "game", 0xFF2C7BF2.toInt()), Focus("mindfulness", "Mindfulness", "blossom", 0xFF00B8A9.toInt()), Focus("reading", "Reading", "book", 0xFFFF9F0A.toInt())
)

/** Until when a Focus may be switched on from Control Center, as an iPhone offers it: for an hour, and until the evening or the morning, whichever comes first. */
internal fun focusEnds(now: LocalDateTime): List<Pair<String, LocalDateTime>> {
    val today = now.toLocalDate()
    val (words, end) = when (now.hour) {
        in 0..4 -> "Until This Morning" to today.atTime(7, 0)
        in 5..16 -> "Until This Evening" to today.atTime(19, 0)
        else -> "Until Tomorrow Morning" to today.plusDays(1).atTime(7, 0)
    }
    return listOf("For 1 Hour" to now.plusHours(1), words to end)
}

/**
 * When to have the phone wake SKUI so that it is there at [goal]. Without a permission of its own Android lets an app be woken only roughly: up to three quarters of the
 * time later that it still was away, and an hour at most. So SKUI has itself woken a little early each time, and asks again from there.
 */
internal fun wakeFor(now: Long, goal: Long): Long {
    val left = goal - now
    return if (left <= 90_000L) goal else if (left > 8_400_000L) goal - 3_600_000L else now + left * 4 / 7
}

/**
 * The Focuses. Each is a rule of Android's own, which silences the phone and knows who may ring all the same. So it goes on when SKUI is not running, and can be seen and
 * ended in the phone's settings. One at a time is on.
 */
internal object Focuses {
    const val DND = "dnd"

    private val main = Handler(Looper.getMainLooper())
    private val work = Executors.newSingleThreadExecutor()
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences

    var all by mutableStateOf(firstFocuses)
        private set

    /** The one SKUI has switched on. */
    private var mine by mutableStateOf<String?>(null)

    /** The phone keeps quiet, and it was not SKUI that had it do so. */
    private var foreign by mutableStateOf(false)

    /** When it ends by itself, or 0. */
    var until by mutableLongStateOf(0L)
        private set

    /** The one that a touch on the sign itself brings back. */
    private var last = DND

    /** How many changes Android has not answered yet. What it says meanwhile may still be about the one before. */
    private var open = 0
    private var ticks = false

    /** The one that is on. What Samsung's own panel has switched on counts as Do Not Disturb. */
    val now: Focus? get() = all.firstOrNull { it.id == mine } ?: if (foreign) all.firstOrNull { it.id == DND } else null

    fun of(id: String?): Focus? = all.firstOrNull { it.id == id }

    private val manager get() = app.getSystemService(NotificationManager::class.java)

    /** Whether the phone is quiet, whoever made it so. */
    private fun quiet() = runCatching { manager.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL }.getOrDefault(false)

    /** With this right each Focus has its own people. Without it a Focus is plain Do Not Disturb. */
    fun allowed(context: Context) = runCatching { context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted }.getOrDefault(false)

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        app = context.applicationContext
        prefs = app.notes("skui_focus")
        read(LauncherState.store.focusJson)
        mine = prefs.getString("on", null)?.takeIf { id -> all.any { it.id == id } }
        until = if (mine == null) 0L else prefs.getLong("until", 0L)
        last = prefs.getString("last", DND) ?: DND
        // Ended elsewhere while SKUI was away.
        if (mine != null && !quiet()) over()
        foreign = mine == null && quiet()
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                when (intent.action) {
                    NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> heard()
                    // The alarm has most likely done it already, and the screen is just coming up.
                    Intent.ACTION_SCREEN_ON -> main.postDelayed({ look() }, 1500L)
                    else -> look()
                }
            }
        }, IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        look()
    }

    private fun read(text: String?) {
        val saved = runCatching { JSONArray(text).let { list -> (0 until list.length()).mapNotNull { Focus.of(list.getJSONObject(it)) } } }.getOrNull().orEmpty()
        if (saved.any { it.id == DND }) all = saved.distinctBy { it.id }
    }

    /** A backup has been restored. */
    fun reload() {
        read(LauncherState.store.focusJson)
        look()
    }

    /** What they are goes where the rest of the settings is, and into a backup with it. Which one is on belongs to this phone alone. */
    private fun save() {
        LauncherState.store.focusJson = JSONArray().also { list -> all.forEach { list.put(it.toJson()) } }.toString()
        prefs.edit().putString("on", mine).putLong("until", until).putString("last", last).apply()
    }

    /** Gives each Focus the layout of Home that is meant for it, and adds the one that SKUI calls Deep Focus. Only once, and only where nothing has been chosen. */
    fun arrange() {
        val wanted = mapOf("personal" to "personal", "work" to "work", "sleep" to "sleep", "driving" to "travel", "fitness" to "fitness")
        all = all.map { if (it.home.isEmpty() && it.id in wanted) it.copy(home = wanted.getValue(it.id)) else it } +
            if (all.any { it.id == "deep" }) emptyList() else listOf(Focus("deep", "Deep Focus", "star", 0xFFFF9F0A.toInt(), Who.Favorites, Who.Nobody, home = "focus"))
        save()
    }

    // ---- On and off ----

    /** Switches [id] on, and whichever was on before it off. [end] is when it goes by itself, or 0. */
    fun begin(id: String, end: Long = 0L) {
        val focus = of(id) ?: return
        val was = mine
        mine = id
        last = id
        until = end
        foreign = false
        save()
        LockDesigns.heed()
        HomeSets.heed()
        arm()
        tell(focus, was?.takeIf { it != id })
    }

    private fun tell(focus: Focus, was: String?) {
        open++
        work.execute {
            val worked = runCatching { hush(focus, was) }.getOrDefault(false)
            main.post {
                open--
                if (open > 0) return@post
                if (!worked && !quiet()) {
                    over()
                    PhoneControls.note = PhoneControls.Note("${focus.name} could not be turned on. SKUI needs Do Not Disturb Access for it.", "focus")
                } else heard()
            }
        }
    }

    /** Away from the screen: has the phone keep quiet for [focus], and no longer for [was]. */
    private fun hush(focus: Focus, was: String?): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && allowed(app)) {
            val rule = runCatching { rule(focus) }.getOrNull()
            if (rule != null) {
                runCatching { switch(rule, true) }
                // The one before goes only now, so that the phone is not loud in between.
                was?.let { prefs.getString("rule_$it", null) }?.let { runCatching { switch(it, false) } }
                if (settles(true)) return true
            }
        }
        plain(true)
        return settles(true)
    }

    /** Switches off whatever is on. What something else has begun, only that can end, or its button in Samsung's panel, which SKUI then presses. */
    fun end(context: Context) {
        val was = mine
        over()
        open++
        work.execute {
            was?.let { prefs.getString("rule_$it", null) }?.let { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) runCatching { switch(it, false) } }
            plain(false)
            val worked = settles(false)
            main.post {
                open--
                if (open > 0) return@post
                heard()
                if (!worked) PhoneControls.endQuiet(context)
            }
        }
    }

    /** Nothing of SKUI's is on any more. */
    private fun over() {
        mine = null
        until = 0L
        foreign = false
        save()
        LockDesigns.heed()
        HomeSets.heed()
        arm()
    }

    fun toggle(context: Context) = if (now != null) end(context) else begin(of(last)?.id ?: DND)

    /** The one way there is without a rule: quiet as the phone's own settings have it. */
    private fun plain(on: Boolean) {
        val wanted = if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
        runCatching { if (allowed(app)) manager.setInterruptionFilter(wanted) else PhoneFeed.service?.requestInterruptionFilter(wanted) }
    }

    /** Waits until the phone is as it should be. Android answers within a few hundredths of a second. */
    private fun settles(on: Boolean): Boolean {
        repeat(24) {
            if (quiet() == on) return true
            SystemClock.sleep(50L)
        }
        return quiet() == on
    }

    /** Android says that it has become quiet, or loud again. */
    private fun heard() {
        if (open > 0) return
        val quiet = quiet()
        if (!quiet && mine != null) over()
        foreign = quiet && mine == null
        LockDesigns.heed()
        HomeSets.heed()
    }

    // ---- Android's rules ----

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun condition(id: String): Uri = Uri.parse("condition://${app.packageName}/focus/$id")

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun switch(rule: String, on: Boolean) {
        val known = manager.automaticZenRules[rule] ?: return
        val state = if (on) Condition.STATE_TRUE else Condition.STATE_FALSE
        manager.setAutomaticZenRuleState(
            rule, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) Condition(known.conditionId, "", state, Condition.SOURCE_USER_ACTION) else Condition(known.conditionId, "", state)
        )
    }

    /** The rule for [focus], made when there is none yet, and as the Focus is set up now. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun rule(focus: Focus): String {
        val page = ComponentName(app, SettingsActivity::class.java)
        val new = AutomaticZenRule(focus.name, null, page, condition(focus.id), policy(focus), NotificationManager.INTERRUPTION_FILTER_PRIORITY, true)
        val known = prefs.getString("rule_${focus.id}", null)?.takeIf { manager.automaticZenRules.containsKey(it) }
        if (known != null && runCatching { manager.updateAutomaticZenRule(known, new) }.getOrDefault(false)) return known
        return manager.addAutomaticZenRule(new).also { prefs.edit().putString("rule_${focus.id}", it).apply() }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun policy(focus: Focus): ZenPolicy = ZenPolicy.Builder()
        .allowAlarms(true).allowMedia(true).allowSystem(false).allowEvents(false)
        // With nobody and nothing allowed Android mutes the stream that notifications are heard on, and then SKUI could not be heard for the apps that may.
        .allowReminders(focus.apps.isNotEmpty())
        .allowCalls(focus.calls.people).allowMessages(focus.messages.people).allowRepeatCallers(focus.repeats)
        // What comes in is kept for later. It only does not light the screen or lie down over an app.
        .showInNotificationList(true).showBadges(true).showPeeking(false).showLights(false).showInAmbientDisplay(false)
        .build()

    private fun forget(id: String) {
        val rule = prefs.getString("rule_$id", null) ?: return
        prefs.edit().remove("rule_$id").remove("begun_$id").apply()
        work.execute { runCatching { manager.removeAutomaticZenRule(rule) } }
    }

    // ---- Setting up ----

    fun put(focus: Focus) {
        all = if (all.any { it.id == focus.id }) all.map { if (it.id == focus.id) focus else it } else all + focus
        save()
        // The one that is on goes by its new word at once.
        if (mine == focus.id) tell(focus, null)
        HomeSets.heed()
        look()
    }

    fun remove(id: String) {
        if (id == DND) return
        if (mine == id) end(app)
        all = all.filter { it.id != id }
        if (last == id) last = DND
        save()
        forget(id)
        LockDesigns.all.filter { it.focus == id }.forEach { LockDesigns.put(it.copy(focus = ""), on = false) }
        arm()
    }

    // ---- By the clock ----

    private fun LocalDateTime.millis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Ends what is over, and begins what is due. What its owner has ended early stays off until its next time. */
    fun look(at: LocalDateTime = LocalDateTime.now()) {
        if (mine != null && until > 0L && at.millis() >= until) end(app)
        val due = all.flatMap { focus -> focus.times.mapNotNull { time -> time.around(at)?.let { focus to it } } }
            .filter { (focus, span) -> span.first.millis() > prefs.getLong("begun_${focus.id}", 0L) }.maxByOrNull { it.second.first }
        if (due != null) {
            val (focus, span) = due
            prefs.edit().putLong("begun_${focus.id}", span.first.millis()).apply()
            begin(focus.id, span.second.millis())
        } else arm()
    }

    /** Has the phone wake SKUI for whatever comes next, and while the screen is on looks at every minute. */
    @SuppressLint("MissingPermission")
    private fun arm() {
        val at = LocalDateTime.now()
        val next = (all.flatMap { focus -> focus.times.mapNotNull { it.next(at)?.millis() } } + listOfNotNull(until.takeIf { mine != null && it > 0L })).minOrNull()
        tick(next != null)
        runCatching {
            val alarms = app.getSystemService(AlarmManager::class.java)
            val wake = PendingIntent.getBroadcast(app, 0, Intent(app, FocusAlarm::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            if (next == null) alarms.cancel(wake) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, wakeFor(System.currentTimeMillis(), next), wake)
        }
    }

    private val minutes = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) = look()
    }

    private fun tick(on: Boolean) {
        if (on == ticks) return
        ticks = on
        runCatching { if (on) app.registerReceiver(minutes, IntentFilter(Intent.ACTION_TIME_TICK)) else app.unregisterReceiver(minutes) }
    }

    /** "On", or until when. */
    fun words(context: Context): String {
        if (now == null) return "Off"
        if (until <= 0L) return "On"
        val end = LocalDateTime.ofInstant(Instant.ofEpochMilli(until), ZoneId.systemDefault())
        return "Until ${clock(context, end.hour * 60 + end.minute)}"
    }

    // ---- Apps that are heard all the same ----

    internal fun fair(sound: Uri): Boolean = (sound.scheme == "content" || sound.scheme == "android.resource") && sound.authority?.substringAfterLast('@')?.startsWith(app.packageName) != true

    fun lets(owner: String): Boolean = of(mine)?.apps?.contains(owner) == true

    /**
     * Android lets no app lift the silence for another one. So for an app that is allowed SKUI makes the sound itself: the one that its notification has, and only when
     * the phone is not on silent or vibrate.
     */
    fun ring(sound: Uri?) {
        // The address comes from the other app. Only a sound that lies on the phone with Android or in an app will do, never one from the internet or out of SKUI's own files.
        if (sound == null || !fair(sound)) return
        work.execute {
            runCatching {
                if (app.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL) return@execute
                RingtoneManager.getRingtone(app, sound)?.apply {
                    audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                    play()
                }
            }
        }
    }
}

/** A minute of the day as the phone writes the time. */
internal fun clock(context: Context, minute: Int): String =
    LocalDate.now().atStartOfDay().plusMinutes(minute.toLong()).format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm a"))

/** The days of a schedule in a few words. */
internal fun daysOf(days: Int): String = when (days) {
    0 -> "Never"
    0b1111111 -> "Every Day"
    0b0011111 -> "Weekdays"
    0b1100000 -> "Weekends"
    else -> listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").filterIndexed { at, _ -> days shr at and 1 == 1 }.joinToString(" ")
}

/** Wakes SKUI when a Focus begins or ends by the clock. */
class FocusAlarm : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        LauncherState.init(context)
        Focuses.look()
    }
}
