package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private val Orange = Color(0xFFFF9230)

/** The dial is drawn a little paler. */
private val DialOrange = Color(0xFFFF9545)
private val DialGlow = Color(0xFFFFE3A8)

/** The longest timer the dial sets, in seconds. */
const val TIMER_MOST = 7200

/**
 * The length under the pointer when the ruler stands at [minutes]. On the ruler of seconds that is any second. On the
 * ruler of minutes only the minutes change, and the [odd] seconds chosen before stay as they were.
 */
fun dialSeconds(minutes: Float, bySeconds: Boolean, odd: Int): Int {
    if (bySeconds) return (minutes * 60f).roundToInt().coerceIn(1, TIMER_MOST)
    val whole = ((minutes * 60f - odd) / 60f).roundToInt()
    return if (odd > 0) whole.coerceIn(0, TIMER_MOST / 60 - 1) * 60 + odd else whole.coerceIn(1, TIMER_MOST / 60) * 60
}

/** How wide one minute is, in points, when the ruler is [spread] of the way from minutes to seconds. */
fun minuteWide(spread: Float): Float = 10f * 60f.pow(spread)

/** What stands over a bar on the ruler of seconds: the whole time at a full minute, and only the seconds between. */
fun secondLabel(second: Int): String =
    if (second % 60 == 0) "${second / 60}:00" else ":" + (second % 60).toString().padStart(2, '0')

/** How bright something [aside] points from the middle of the ruler is. Both ends of it melt into the black. */
fun rulerFade(aside: Float): Float = ((146f - abs(aside)) / 52f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** Setting a timer inside the Dynamic Island. The phone's own clock app runs the timer. */
object IslandTimer {
    var setting by mutableStateOf(false)
        private set

    /** Kept, so the next timer starts from the last length chosen. iOS 27 begins at a quarter of an hour. */
    var seconds by mutableIntStateOf(900)

    /** Whether the ruler shows seconds. Holding the ruler, or tapping that part of the time, changes over. */
    var bySeconds by mutableStateOf(false)

    /** Whether an island is on show to set it in. */
    fun fits(): Boolean = LauncherState.prefs.showIsland &&
        (Front.any || (EdgeService.running != null && LauncherState.prefs.islandEverywhere))

    fun open() {
        bySeconds = false
        setting = true
    }

    fun close() {
        setting = false
    }

    fun start(context: Context) {
        close()
        val set = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // A clock app that will not take a length still opens on its timers.
        if (runCatching { context.startActivity(set) }.isFailure) context.open(Intent(AlarmClock.ACTION_SHOW_TIMERS))
    }
}

/**
 * The dial of iOS 27: a ruler of minutes that slides under a fixed pointer. What has passed the pointer is bright,
 * and the bars next to it glow while it moves. Holding it spreads it out into seconds, and holding it again brings the
 * minutes back.
 */
@Composable
internal fun TimerDial() {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    // The minute under the pointer.
    val place = remember { Animatable(IslandTimer.seconds / 60f) }
    var held by remember { mutableStateOf(false) }
    val bySeconds = IslandTimer.bySeconds
    Box(Modifier.size(pt(Ios.ISLAND_WIDTH), pt(182f))) {
        TimerRuler(place, held, { held = it }, Modifier.fillMaxWidth().height(pt(117f)))
        Box(
            Modifier.padding(start = pt(23f), top = pt(117.5f)).size(pt(120f), pt(41f)).clip(CircleShape).background(Color(0xFF331A0D))
                .clickable { IslandTimer.start(context) },
            contentAlignment = Alignment.Center
        ) { Text("Start Timer", color = DialOrange, fontSize = ptText(17f), fontWeight = FontWeight.Medium, maxLines = 1) }
        val time = clock(IslandTimer.seconds * 1000L)
        RollingTime(
            time, if (time.length > 5) 38f else 43f, DialOrange,
            Modifier.align(Alignment.TopEnd).padding(end = pt(38f), top = pt(if (time.length > 5) 115f else 112f)).pointerInput(Unit) {
                detectTapGestures {
                    // The last two digits are the seconds, and a tap on them turns the ruler into seconds.
                    val wanted = it.x > size.width * (if (IslandTimer.seconds >= 3600) 0.68f else 0.55f)
                    if (wanted != IslandTimer.bySeconds) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        IslandTimer.bySeconds = wanted
                    }
                }
            },
            // Under a finger the digits only change. Rolling at that speed they would never be seen.
            rolling = !held && !place.isRunning,
            tone = { fromRight -> if (!bySeconds || fromRight <= 2) 1f else 0.5f }
        )
    }
}

@Composable
private fun TimerRuler(place: Animatable<Float, AnimationVector1D>, held: Boolean, onHeld: (Boolean) -> Unit, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer(96)
    val bySeconds = IslandTimer.bySeconds
    // How far the ruler is spread out into seconds.
    val spread = remember { Animatable(if (bySeconds) 1f else 0f) }
    LaunchedEffect(bySeconds) { spread.animateTo(if (bySeconds) 1f else 0f, iosFloat(0.5f, 0.95f)) }
    // The seconds that stay as they are while only the minutes are turned.
    var odd by remember { mutableIntStateOf(IslandTimer.seconds % 60) }
    LaunchedEffect(bySeconds) { odd = IslandTimer.seconds % 60 }
    val hold by rememberUpdatedState(onHeld)
    val warm = animateFloatAsState(if (held || place.isRunning) 1f else 0f, tween(if (held) 90 else 420), label = "warm")
    LaunchedEffect(Unit) {
        snapshotFlow { place.value }.drop(1).collect { at ->
            val next = dialSeconds(at, IslandTimer.bySeconds, odd)
            if (next != IslandTimer.seconds) {
                IslandTimer.seconds = next
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                Chimes.play(context, Chime.Tick)
            }
        }
    }
    val numbers = TextStyle(fontSize = ptText(15f), fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
    Canvas(
        modifier
            .semantics { contentDescription = if (bySeconds) "Timer length in seconds. Hold for minutes" else "Timer length in minutes. Hold for seconds" }
            .pointerInput(Unit) {
                val unit = size.width / Ios.ISLAND_WIDTH
                val highest = TIMER_MOST / 60f
                fun lowest() = if (IslandTimer.bySeconds) 1f / 60f else if (odd > 0) odd / 60f else 1f

                /** The nearest place to [at] where the ruler may come to rest. */
                fun rest(at: Float) = dialSeconds(at, IslandTimer.bySeconds, odd) / 60f
                awaitEachGesture {
                    val down = awaitFirstDown()
                    scope.launch { place.stop() }
                    var from = down.position
                    var moved = false
                    // Held still, it changes over between minutes and seconds, and the pull that follows sets those.
                    val waited = withTimeoutOrNull(380L) {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                            if (!change.pressed || change.isConsumed) return@withTimeoutOrNull false
                            val gone = change.position - down.position
                            if (abs(gone.y) > viewConfiguration.touchSlop && abs(gone.y) > abs(gone.x)) return@withTimeoutOrNull false
                            if (abs(gone.x) > viewConfiguration.touchSlop) {
                                from = change.position
                                change.consume()
                                moved = true
                                return@withTimeoutOrNull true
                            }
                        }
                        @Suppress("UNREACHABLE_CODE")
                        true
                    }
                    if (waited == false) {
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        // A tap on a bar brings that bar under the pointer.
                        if (up != null && !up.pressed && !up.isConsumed && (up.position - down.position).getDistance() < viewConfiguration.touchSlop) {
                            val wanted = rest(place.value + (up.position.x - size.width / 2f) / (minuteWide(spread.value) * unit))
                            scope.launch { place.animateTo(wanted, iosFloat(0.45f, 0.9f)) }
                        } else {
                            scope.launch { place.animateTo(rest(place.value), iosFloat(0.3f, 1f)) }
                        }
                        return@awaitEachGesture
                    }
                    if (waited == null) {
                        odd = IslandTimer.seconds % 60
                        IslandTimer.bySeconds = !IslandTimer.bySeconds
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    hold(true)
                    val tracker = VelocityTracker()
                    var last = from.x
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        tracker.addPosition(change.uptimeMillis, change.position)
                        val next = place.value - (change.position.x - last) / (minuteWide(spread.value) * unit)
                        last = change.position.x
                        if (abs(change.position.x - from.x) > 2f) moved = true
                        change.consume()
                        // Past either end it gives a little and comes back.
                        val over = if (next < lowest()) next - lowest() else if (next > highest) next - highest else 0f
                        scope.launch { place.snapTo(if (over == 0f) next else next - over * 0.6f) }
                        if (!change.pressed) break
                    }
                    hold(false)
                    val minute = minuteWide(spread.value) * unit
                    val speed = if (moved) -tracker.calculateVelocity().x / minute else 0f
                    // Counted in bars, so that a flick runs equally far on both rulers.
                    val quick = abs(speed) * minuteWide(spread.value) / 10f > 8f
                    scope.launch { place.animateTo(rest(place.value + speed * 0.22f), iosFloat(if (quick) 0.7f else 0.32f, 1f), speed) }
                }
            }
    ) {
        val unit = size.width / Ios.ISLAND_WIDTH
        val middle = size.width / 2f
        val open = spread.value.coerceIn(0f, 1f)
        val minute = minuteWide(open)
        val at = place.value
        val reach = 150f / minute

        /** One bar [here] minutes along, and what is written over it. */
        fun bar(here: Float, strength: Float, words: String?, wordStrength: Float) {
            val aside = (here - at) * minute
            val fade = rulerFade(aside)
            if (fade <= 0.01f) return
            val passed = aside <= 0.4f
            val near = exp(-(aside / 17f) * (aside / 17f)) * warm.value
            val color = lerp(DialOrange, DialGlow, near)
            val x = middle + aside * unit
            if (strength > 0.01f) drawRoundRect(
                color.copy(alpha = fade * strength * (if (passed) 1f else 0.36f + 0.4f * near)), Offset(x - 1.45f * unit, 62f * unit),
                Size(2.9f * unit, 35f * unit), CornerRadius(1.45f * unit)
            )
            if (words == null || wordStrength <= 0.02f) return
            val laid = measurer.measure(words, numbers)
            drawText(
                laid, color.copy(alpha = fade * wordStrength * (if (passed) 1f else 0.45f)),
                Offset(x - laid.size.width / 2f, 48.5f * unit - laid.size.height / 2f)
            )
        }

        // While it spreads, the bars of the minutes stay and those of the seconds come up between them.
        val fine = ((minute / 60f - 2.4f) / 4f).coerceIn(0f, 1f)
        if (fine > 0f) {
            val named = ((open - 0.72f) / 0.28f).coerceIn(0f, 1f)
            for (second in ceil((at - reach) * 60f).toInt().coerceAtLeast(0)..floor((at + reach) * 60f).toInt().coerceAtMost(TIMER_MOST)) {
                bar(second / 60f, if (second % 60 == 0) 1f else fine, if (second % 5 == 0) secondLabel(second) else null, named)
            }
        }
        val plain = (1f - open * 2.6f).coerceIn(0f, 1f)
        if (fine <= 0f || plain > 0f) {
            for (number in ceil(at - reach).toInt().coerceAtLeast(0)..floor(at + reach).toInt().coerceAtMost(TIMER_MOST / 60)) {
                bar(number.toFloat(), if (fine > 0f) 0f else 1f, if (number > 0 && number % 5 == 0) "$number" else null, plain)
            }
        }
        val pointer = Path().apply {
            moveTo(middle, 105.5f * unit)
            lineTo(middle + 5.2f * unit, 114.6f * unit)
            lineTo(middle - 5.2f * unit, 114.6f * unit)
            close()
        }
        drawPath(pointer, DialOrange)
        drawPath(pointer, DialOrange, style = Stroke(1.8f * unit, join = StrokeJoin.Round))
    }
}

/**
 * A time whose digits roll: the old one sinks away as the new one comes down from above. [size] is in points. [tone]
 * says how bright each sign is, counted from the right.
 */
@Composable
internal fun RollingTime(
    time: String, size: Float, color: Color, modifier: Modifier = Modifier, rolling: Boolean = true, tone: (Int) -> Float = { 1f }
) {
    val style = TextStyle(
        color = color, fontSize = ptText(size), lineHeight = ptText(size * 1.18f), fontWeight = FontWeight.Light, fontFeatureSettings = "tnum"
    )
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = time }) {
        time.forEachIndexed { index, sign ->
            // Counted from the right, so that seconds stay seconds when the hours go.
            val place = time.length - index
            key(place) {
                val bright = animateFloatAsState(tone(place), tween(220), label = "tone")
                Box(Modifier.graphicsLayer { alpha = bright.value }) {
                    if (!sign.isDigit() || !rolling) Text(sign.toString(), style = style, maxLines = 1) else AnimatedContent(
                        sign, label = "digit",
                        transitionSpec = {
                            (slideInVertically(tween(250)) { -it / 3 } + fadeIn(tween(190, 50))) togetherWith
                                (slideOutVertically(tween(250)) { it / 3 } + fadeOut(tween(140))) using SizeTransform(clip = false)
                        }
                    ) { Text(it.toString(), style = style, maxLines = 1) }
                }
            }
        }
    }
}

/** What is left of a timer, as iOS 27 draws it: an arc that begins at twelve, and a short thick hand at its end. */
@Composable
internal fun TimerSign(left: Float, still: Boolean, modifier: Modifier) {
    val shown = animateFloatAsState(left.coerceIn(0f, 1f), tween(if (still) 200 else 700), label = "timer_sign")
    Canvas(modifier.semantics { contentDescription = "Timer" }) {
        // In 22.8ths of its size, the width it was measured at.
        val u = size.minDimension / 22.8f
        val line = 3.4f * u
        val area = Size(size.minDimension - line, size.minDimension - line)
        val color = if (still) Orange.copy(alpha = 0.6f) else Orange
        val sweep = 360f * shown.value
        drawArc(Orange.copy(alpha = 0.26f), 0f, 360f, false, Offset(line / 2f, line / 2f), area, style = Stroke(line))
        if (sweep > 0.5f) drawArc(color, -90f, sweep, false, Offset(line / 2f, line / 2f), area, style = Stroke(line, cap = StrokeCap.Round))
        val turn = Math.toRadians(sweep - 90.0)
        val way = Offset(cos(turn).toFloat(), sin(turn).toFloat())
        drawLine(color, center + way * (0.8f * u), center + way * (5.4f * u), 3f * u, StrokeCap.Round)
    }
}
