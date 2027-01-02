package com.example.glasslauncher

import android.app.Notification
import android.content.Context
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import kotlin.math.abs

/** A running or paused clock. [base] is in wall-clock time and only counts while [frozen] is null. */
class ClockFace(val stopwatch: Boolean, val countsDown: Boolean, val base: Long, val frozen: Long?)

/** What was found inside a notification's own drawing. */
private class Drawn(val base: Long?, val countsDown: Boolean, val shown: Long?)

internal val clockApps = setOf(
    "com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock",
    "com.oneplus.deskclock", "com.coloros.alarmclock"
)
private val timerWords = Regex("timer|countdown", RegexOption.IGNORE_CASE)
private val stopwatchWords = Regex("stop ?watch|chronometer", RegexOption.IGNORE_CASE)
private val pausedWords = Regex("resume|start|continue|restart", RegexOption.IGNORE_CASE)
private val runningWords = Regex("pause|lap|stop", RegexOption.IGNORE_CASE)
private val clockText = Regex("""-?\d{1,3}:\d{2}(:\d{2})?""")

/** "05:32" or "1:02:03" in milliseconds, or null for anything else, such as "6:30 am". */
fun readClockText(text: String): Long? {
    val words = text.trim()
    if (!clockText.matches(words)) return null
    if (words.startsWith("-")) return 0L
    return words.split(":").fold(0L) { total, part -> total * 60L + part.toLong() } * 1000L
}

private val quietAlarm = Regex("upcoming|snoozed|missed|next alarm|will ring", RegexOption.IGNORE_CASE)
private val loudChannel = Regex("firing|ringing|alert", RegexOption.IGNORE_CASE)

/**
 * Whether the notification of a clock is an alarm, or a timer that has run out, which rings at this moment. Clock apps say so in different ways: with a screen that
 * [covers] everything, with a button to put it off, or by the name of their [channel], as Samsung's draws its buttons itself and tells nobody of them. One that is only
 * announced, that was put off or that nobody heard has none of these, or says so in words.
 */
fun alarmRings(packageName: String, category: String?, channel: String, covers: Boolean, title: String, text: String, buttons: List<String>): Boolean {
    if (category != Notification.CATEGORY_ALARM && packageName !in clockApps) return false
    if (quietAlarm.containsMatchIn(title) || quietAlarm.containsMatchIn(text)) return false
    val named = buttons.any { "snooze" in it.lowercase() }
    return if (packageName in clockApps) named || covers || category == Notification.CATEGORY_ALARM && loudChannel.containsMatchIn(channel) else category == Notification.CATEGORY_ALARM && covers && named
}

/**
 * Works out whether a clock is running, and from when. A paused clock is known by its Resume button, or by
 * showing a time that its own start does not explain. [base] and [elapsed] are on the since-boot clock.
 */
fun faceOf(
    base: Long?, viewCountsDown: Boolean, shown: Long?, elapsed: Long, wall: Long, buttons: List<String>, stopwatch: Boolean
): ClockFace? {
    if (base == null && shown == null) return null
    val down = !stopwatch || viewCountsDown || (base != null && base > elapsed + 1500L)
    // A clock left lying around at zero, or never started, is not a timer.
    if (base != null && base <= 0L && (shown ?: 0L) == 0L) return null
    val told = if (base == null || base <= 0L) null else (if (down) base - elapsed else elapsed - base).coerceAtLeast(0L)
    val paused = when {
        buttons.any { pausedWords.containsMatchIn(it) } -> true
        buttons.any { runningWords.containsMatchIn(it) } -> false
        else -> told != null && shown != null && abs(shown - told) > 2500L
    }
    if (paused) return (shown ?: told)?.takeIf { it > 0L }?.let { ClockFace(stopwatch, down, 0L, it) }
    val value = told ?: shown ?: return null
    if (value == 0L && down) return null
    return ClockFace(stopwatch, down, if (down) wall + value else wall - value, null)
}

/**
 * Reads a timer or stopwatch. Most clock apps fill in Android's own countdown fields. Samsung's leaves them
 * empty and hands over a small drawing with the running clock inside, so that is drawn off screen and read.
 */
fun readClock(context: Context, note: Notification, packageName: String): ClockFace? {
    val extras = note.extras
    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
    val names = listOf(note.channelId.orEmpty(), note.category.orEmpty(), title)
    val stopwatch = names.any { stopwatchWords.containsMatchIn(it) } && !timerWords.containsMatchIn(title)
    val named = stopwatch || names.any { timerWords.containsMatchIn(it) }
    if (!named || (packageName !in clockApps && note.category != "stopwatch")) return null

    val buttons = note.actions.orEmpty().map { it.title?.toString().orEmpty() }
    val wall = System.currentTimeMillis()
    val elapsed = SystemClock.elapsedRealtime()
    if (extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) && note.`when` > 0L) {
        val down = extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false) || note.`when` > wall + 1500L
        return ClockFace(stopwatch && !down, down, note.`when`, null)
    }
    @Suppress("DEPRECATION")
    val drawings = listOfNotNull(
        runCatching { extras.getParcelable<RemoteViews>("android.ongoingActivityNoti.chronometerRemoteView") }.getOrNull(),
        note.contentView, note.bigContentView, note.headsUpContentView
    )
    for (drawing in drawings) {
        val drawn = runCatching { look(drawing.apply(context, FrameLayout(context))) }.getOrNull() ?: continue
        faceOf(drawn.base, drawn.countsDown, drawn.shown, elapsed, wall, buttons, stopwatch)?.let { return it }
    }
    // Some apps simply write the time out and post it again every second.
    val written = listOf(
        extras.getCharSequence(Notification.EXTRA_TEXT), title, extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
    ).firstNotNullOfOrNull { it?.let { words -> readClockText(words.toString()) } }
    return faceOf(null, false, written, elapsed, wall, buttons, stopwatch)
}

private fun look(root: View): Drawn? {
    var chronometer: Chronometer? = null
    var written: Long? = null
    fun walk(view: View) {
        // Hidden parts belong to the clock's other state.
        if (view.visibility != View.VISIBLE) return
        if (view is Chronometer) {
            if (chronometer == null) chronometer = view
        } else if (view is TextView && written == null) {
            written = readClockText(view.text?.toString().orEmpty())
        }
        if (view is ViewGroup) for (index in 0 until view.childCount) walk(view.getChildAt(index))
    }
    walk(root)
    val clock = chronometer
    if (clock == null && written == null) return null
    val own = clock?.let { readClockText(it.text?.toString().orEmpty()) }
    return Drawn(clock?.base, clock?.isCountDown == true, own?.takeIf { it > 0L } ?: written ?: own)
}
