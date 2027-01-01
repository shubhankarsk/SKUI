package com.example.glasslauncher

import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.BatteryManager
import android.os.IBinder
import android.os.Parcel
import android.provider.AlarmClock
import android.text.format.DateFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.glasslauncher.jarvis.Answer
import com.example.glasslauncher.jarvis.Breach
import com.example.glasslauncher.jarvis.Fence
import com.example.glasslauncher.jarvis.Manners
import com.example.glasslauncher.jarvis.Mind
import com.example.glasslauncher.jarvis.Reply
import com.example.glasslauncher.jarvis.Report
import com.example.glasslauncher.jarvis.Tidings
import com.example.glasslauncher.jarvis.Topic
import com.example.glasslauncher.jarvis.Word
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * SKUI's side of Jarvis: what it tells him, and what becomes of what he says. It notes when the phone is picked up and laid down and how full the battery is at these
 * moments, and for that needs nothing that SKUI does not hear anyway. He is asked only while somebody looks at the phone, at most every twenty minutes, or every five if
 * something is waiting to be said.
 */
internal object Jarvis {
    private lateinit var app: Context
    private val store by lazy { app.getSharedPreferences("jarvis", Context.MODE_PRIVATE) }
    private val memory get() = File(app.filesDir, "jarvis")
    private val one = Mutex()

    /** What he has learned, for his page in Settings. */
    var report by mutableStateOf<Report?>(null)
        private set

    /** Why he was stopped, or null while he may go on. */
    var stopped by mutableStateOf<Breach?>(null)
        private set
    private lateinit var fence: Fence

    private val power = ArrayList<IntArray>()
    private val nights = ArrayList<IntArray>()
    private val replies = ArrayList<IntArray>()
    private var thoughtAt = 0
    private var waiting = false
    private var litAt = 0

    /** Somebody has opened the phone since it was last dark. An alarm that lights the screen in the night has not. */
    private var present = false

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        fence = Fence(store.getString("stopped", null)?.let { name -> Breach.values().firstOrNull { it.name == name } ?: Breach.Beyond }) { why ->
            // Written at once, because whoever has gone too far must not get away by being started anew.
            store.edit().putString("stopped", why?.name).commit()
            stopped = why
        }
        stopped = fence.stopped
        report = store.getString("report", null)?.split(' ')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 6 }
            ?.let { Report(it[0].toInt(), it[1].toInt(), it[2].toInt(), it[3], it[4].toInt(), it[5].toInt()) }
    }

    val awake: Boolean get() = ::app.isInitialized && LauncherState.prefs.jarvis && fence.awake

    /** Minutes of the phone's own clock since 1970. */
    internal fun minuteOf(time: Long) = ((time + TimeZone.getDefault().getOffset(time)) / 60_000L).toInt()
    /** Only a test gives him another clock. */
    internal var clock: () -> Long = System::currentTimeMillis
    private fun now() = minuteOf(clock())

    private fun alarm(): Int = runCatching { app.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull()?.let { minuteOf(it) } ?: 0

    /** How full it is, as Android has it at hand. Nobody is woken for it. */
    private fun note() {
        val battery = runCatching { app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull() ?: return
        val of = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        if (level < 0 || of <= 0) return
        val one = intArrayOf(now(), level * 100 / of, if (battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) 1 else 0)
        synchronized(power) {
            val last = power.lastOrNull()
            if (last != null && last[0] == one[0] && last[2] == one[2]) return
            power.add(one)
            if (power.size > 600) power.removeAt(0)
        }
    }

    // ---- What SKUI Panels hears ----

    /** The phone has been opened. */
    fun opened() {
        if (!awake || present) return
        present = true
        litAt = now()
        note()
        val down = store.getInt("down", 0)
        val up = store.getInt("up", 0)
        // A night is at least three hours in which nobody opened the phone, and comes once a day.
        if (down > 0 && litAt - down >= 180 && litAt - up >= 840) {
            val rang = store.getInt("alarm", 0)
            synchronized(nights) { nights.add(intArrayOf(down, litAt, if (rang in down..litAt + 15) 1 else 0)) }
            store.edit().putInt("up", litAt).apply()
        }
    }

    /** The screen has gone dark. */
    fun dark() {
        if (!awake || !present) return
        present = false
        note()
        store.edit().putInt("down", now()).putInt("alarm", alarm()).apply()
    }

    /** The charger has come or gone. */
    fun charger() {
        if (awake) note()
    }

    // ---- Asking him ----

    val due: Boolean get() = awake && present && now() - thoughtAt >= if (waiting) 5 else 20

    /**
     * Lets him think once. [scene] is what the phone is being used for, and with one of [Manners.QUIET] he says nothing. What he wants to say has been through the fence by
     * the time it is returned, and has to be answered with [replied] or taken back with [unsaid].
     */
    suspend fun think(scene: Int): Word? = one.withLock { withContext(NonCancellable) { if (awake) thought(scene) else null } }

    /** Whole or not at all: the screen may go dark meanwhile, and nothing may be told twice. */
    private suspend fun thought(scene: Int): Word? {
        thoughtAt = now()
        note()
        val prefs = LauncherState.prefs
        val tide = Tidings(now(), scene, (now() - litAt).coerceAtLeast(0), alarm(), prefs.jarvisTopics, if (prefs.jarvisMost == 1) 3 else 1, prefs.jarvisEarly)
        // What is told here is only forgotten once he has answered.
        val told = listOf(power to tide.power, nights to tide.nights, replies to tide.replies).map { (from, to) -> synchronized(from) { to.addAll(from); from to from.size } }
        val answer = withContext(Dispatchers.IO) {
            val (how, bytes) = ask(runCatching { memory.readBytes() }.getOrNull(), ByteArrayOutputStream().also { tide.save(DataOutputStream(it)) }.toByteArray()) ?: return@withContext null
            // Only these two are answers of his. Anything else is Android's way to say that his process failed.
            if (how != JarvisProcess.DONE && how != JarvisProcess.OPEN) return@withContext null
            val answer = bytes?.let { Answer.load(it) }
            if (!fence.passes(answer, how == JarvisProcess.DONE) || answer == null) return@withContext null
            // A new file first, so that there is always a whole one.
            val fresh = File(app.filesDir, "jarvis.new")
            if (runCatching { fresh.writeBytes(answer.memory) }.isFailure || !fresh.renameTo(memory)) return@withContext null
            answer
        } ?: return null
        for ((list, many) in told) synchronized(list) { repeat(minOf(many, list.size)) { list.removeAt(0) } }
        waiting = answer.open
        report = answer.report
        answer.report.run { store.edit().putString("report", "$days $up $down $pace $said $helped").apply() }
        // Switched off a moment ago counts as well.
        return answer.word?.takeIf { LauncherState.prefs.jarvis && LauncherState.prefs.jarvisTopics and (1 shl it.topic.ordinal) != 0 }
    }

    /** Goes to him, waits for what he says, and leaves. Null if he cannot be reached. */
    private suspend fun ask(memory: ByteArray?, tidings: ByteArray): Pair<Int, ByteArray?>? {
        var way: ServiceConnection? = null
        try {
            return withTimeoutOrNull(8000L) {
                val door = suspendCancellableCoroutine<IBinder?> { wait ->
                    val to = object : ServiceConnection {
                        override fun onServiceConnected(name: ComponentName?, service: IBinder?) { if (wait.isActive) wait.resume(service) }
                        override fun onServiceDisconnected(name: ComponentName?) { }
                        override fun onNullBinding(name: ComponentName?) { if (wait.isActive) wait.resume(null) }
                    }
                    way = to
                    // He may take his time. The app in front goes before him.
                    val there = runCatching { app.bindService(Intent(app, JarvisProcess::class.java), to, Context.BIND_AUTO_CREATE or Context.BIND_NOT_FOREGROUND) }.getOrDefault(false)
                    if (!there && wait.isActive) wait.resume(null)
                } ?: return@withTimeoutOrNull null
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                try {
                    data.writeByteArray(memory)
                    data.writeByteArray(tidings)
                    if (!door.transact(JarvisProcess.THINK, data, reply, 0)) null else reply.readInt() to reply.createByteArray()
                } catch (_: Exception) {
                    // His process may be ended by Android at any time.
                    null
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
        } finally {
            way?.let { runCatching { app.unbindService(it) } }
        }
    }

    // ---- What becomes of it ----

    fun replied(word: Word, reply: Reply) {
        synchronized(replies) { replies.add(intArrayOf(word.matter, reply.ordinal)) }
        val prefs = LauncherState.prefs
        if (reply == Reply.Never) LauncherState.update(prefs.copy(jarvisTopics = prefs.jarvisTopics and (1 shl word.topic.ordinal).inv()))
    }

    /** It was not shown after all, and does not count. */
    fun unsaid(word: Word) {
        synchronized(replies) { replies.add(intArrayOf(word.matter, Mind.UNSAID)) }
    }

    /** The owner has touched the button that sets this alarm. The phone's own clock app keeps and rings it. */
    fun setAlarm(context: Context, word: Word): Boolean {
        if (word.topic != Topic.Alarm) return false
        fence.approve(word.at)
        return ring(context, word.at)
    }

    private fun ring(context: Context, at: Int): Boolean = fence.mayRing(at) && runCatching {
        context.startActivity(
            Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, at % 1440 / 60).putExtra(AlarmClock.EXTRA_MINUTES, at % 60)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "Set by Jarvis").putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.isSuccess

    /** Whether the phone's next alarm is the one at [at]. */
    fun rings(at: Int): Boolean = alarm() == at

    /** Lets him go on after the owner's finger. */
    fun release(proof: Boolean) = fence.release(proof)

    /** Everything he knows is gone, and he begins as he came. Why he was stopped stays. */
    fun forget() {
        listOf(power, nights, replies).forEach { synchronized(it) { it.clear() } }
        memory.delete()
        store.edit().remove("report").remove("down").remove("up").remove("alarm").apply()
        report = null
        waiting = false
        thoughtAt = 0
    }
}

/** A time of day, as the phone writes it. */
internal fun clockWords(minute: Int, whole: Boolean): String {
    val h = Math.floorMod(minute, 1440) / 60
    val m = "%02d".format(Locale.ROOT, Math.floorMod(minute, 60))
    return if (whole) "$h:$m" else "${(h + 11) % 12 + 1}:$m ${if (h < 12) "AM" else "PM"}"
}

/** His words for [word]. What he says is a guess, and sounds like one. Nothing in it is a joke about something forgotten. */
internal fun jarvisSays(word: Word, whole: Boolean): String {
    val time = clockWords(if (word.topic == Topic.Battery) (word.at + 5) / 10 * 10 else word.at, whole)
    val guess = if (word.young) " I don’t know you well yet, so take it as a guess." else ""
    return when (word.topic) {
        Topic.Battery -> when (word.matter % 3) {
            0 -> "At this pace the battery is at 10% by about $time. A short charge before then would do."
            1 -> "The battery and the rest of your day don’t quite fit. I make it 10% by about $time."
            else -> "I’d find a charger at some point. Otherwise it’s 10% by about $time."
        }
        Topic.Alarm -> {
            val day = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")[Mind.dateOf(word.at) % 7]
            "No alarm is set for $day. You’re usually up around $time."
        }
    } + guess
}

/** The eight kinds of app he tells apart. Where he could be in the way it is one of [Manners.QUIET]. */
internal fun sceneOf(packageName: String, label: String, category: Int): Int = when {
    Regex("whatsapp|telegram|signal|messag|messeng|discord|dialer|incallui|\\bmeet\\b|tachyon|zoom|teams").containsMatchIn(packageName.lowercase()) -> 1
    Regex("camera|\\.maps|waze|uber|rapido|olacabs").containsMatchIn(packageName.lowercase()) -> 0
    else -> when (categoryOf(packageName, label, category)) {
        "Games" -> 2
        "Entertainment" -> 3
        "Social" -> 4
        "Productivity & Finance", "Education" -> 6
        "Utilities" -> 7
        else -> 5
    }
}

internal fun Context.wholeDay(): Boolean = DateFormat.is24HourFormat(this)
