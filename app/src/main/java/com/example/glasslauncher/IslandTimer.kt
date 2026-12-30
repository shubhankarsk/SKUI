package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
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
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private val Orange = Color(0xFFFF9230)

/** The dial is drawn a little paler. */
private val DialOrange = Color(0xFFFF9545)
private val DialGlow = Color(0xFFFFE3A8)

/** The shortest and the longest timer the dial sets, in seconds. */
const val TIMER_LEAST = 60
const val TIMER_MOST = 7200

/**
 * The length under the pointer when the ruler stands at [minutes]: whole minutes, or quarters of one while the
 * finger was first held still.
 */
fun dialSeconds(minutes: Float, fine: Boolean): Int {
    val step = if (fine) 15 else 60
    return ((minutes * 60f / step).roundToInt() * step).coerceIn(TIMER_LEAST, TIMER_MOST)
}

/** How bright something [aside] points from the middle of the ruler is. Both ends of it melt into the black. */
fun rulerFade(aside: Float): Float = ((146f - abs(aside)) / 52f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** Setting a timer inside the Dynamic Island. The phone's own clock app runs the timer. */
object IslandTimer {
    var setting by mutableStateOf(false)
        private set

    /** Kept, so the next timer starts from the last length chosen. iOS 27 begins at a quarter of an hour. */
    var seconds by mutableIntStateOf(900)

    /** Whether an island is on show to set it in. */
    fun fits(): Boolean = LauncherState.prefs.showIsland &&
        (Front.any || (EdgeService.running != null && LauncherState.prefs.islandEverywhere))

    fun open() {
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
 * and the bars next to it glow while it moves. Holding still before pulling spreads it out into quarter minutes.
 */
@Composable
internal fun TimerDial() {
    val context = LocalContext.current
    Box(Modifier.size(pt(Ios.ISLAND_WIDTH), pt(182f))) {
        TimerRuler(Modifier.fillMaxWidth().height(pt(117f)))
        Box(
            Modifier.padding(start = pt(23f), top = pt(117.5f)).size(pt(120f), pt(41f)).clip(CircleShape).background(Color(0xFF331A0D))
                .clickable { IslandTimer.start(context) },
            contentAlignment = Alignment.Center
        ) { Text("Start Timer", color = DialOrange, fontSize = ptText(17f), fontWeight = FontWeight.Medium, maxLines = 1) }
        RollingTime(
            clock(IslandTimer.seconds * 1000L), 43f, DialOrange,
            Modifier.align(Alignment.TopEnd).padding(end = pt(38f), top = pt(112f))
        )
    }
}

@Composable
private fun TimerRuler(modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer(48)
    // The minute under the pointer, and how far the ruler is spread out into quarter minutes.
    val place = remember { Animatable(IslandTimer.seconds / 60f) }
    val spread = remember { Animatable(0f) }
    var held by remember { mutableStateOf(false) }
    var fine by remember { mutableStateOf(false) }
    val warm = animateFloatAsState(if (held || place.isRunning) 1f else 0f, tween(if (held) 90 else 420), label = "warm")
    LaunchedEffect(Unit) {
        snapshotFlow { place.value }.drop(1).collect { at ->
            val next = dialSeconds(at, fine)
            if (next != IslandTimer.seconds) {
                IslandTimer.seconds = next
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }
    val numbers = TextStyle(fontSize = ptText(15f), fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
    Canvas(
        modifier
            .semantics { contentDescription = "Timer length" }
            .pointerInput(Unit) {
                val unit = size.width / Ios.ISLAND_WIDTH
                val lowest = TIMER_LEAST / 60f
                val highest = TIMER_MOST / 60f
                awaitEachGesture {
                    val down = awaitFirstDown()
                    scope.launch { place.stop() }
                    var from = down.position
                    var moved = false
                    // Held still first, the pull that follows is a fine one.
                    val waited = withTimeoutOrNull(420L) {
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
                        // A tap on a minute brings that minute under the pointer.
                        if (up != null && !up.pressed && !up.isConsumed && (up.position - down.position).getDistance() < viewConfiguration.touchSlop) {
                            val wanted = (place.value + (up.position.x - size.width / 2f) / (10f * unit)).roundToInt().toFloat()
                            scope.launch { place.animateTo(wanted.coerceIn(lowest, highest), iosFloat(0.45f, 0.9f)) }
                        }
                        return@awaitEachGesture
                    }
                    held = true
                    if (waited == null) {
                        fine = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch { spread.animateTo(1f, iosFloat(0.35f, 0.9f)) }
                    }
                    val tracker = VelocityTracker()
                    var last = from.x
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        tracker.addPosition(change.uptimeMillis, change.position)
                        val minute = (10f + 30f * spread.value) * unit
                        val next = place.value - (change.position.x - last) / minute
                        last = change.position.x
                        if (abs(change.position.x - from.x) > 2f) moved = true
                        change.consume()
                        // Past either end it gives a little and comes back.
                        val over = if (next < lowest) next - lowest else if (next > highest) next - highest else 0f
                        scope.launch { place.snapTo(if (over == 0f) next else next - over * 0.6f) }
                        if (!change.pressed) break
                    }
                    held = false
                    val minute = (10f + 30f * spread.value) * unit
                    val speed = if (moved) -tracker.calculateVelocity().x / minute else 0f
                    val step = if (fine) 4f else 1f
                    val rest = ((place.value + speed * 0.22f) * step).roundToInt() / step
                    val exact = fine
                    scope.launch {
                        place.animateTo(rest.coerceIn(lowest, highest), iosFloat(if (abs(speed) > 8f) 0.7f else 0.32f, 1f), speed)
                        if (exact) {
                            spread.animateTo(0f, iosFloat(0.35f, 1f))
                            fine = false
                        }
                    }
                }
            }
    ) {
        val unit = size.width / Ios.ISLAND_WIDTH
        val middle = size.width / 2f
        val minute = 10f + 30f * spread.value.coerceIn(0f, 1f)
        val at = place.value
        // Quarter minutes are only drawn while the ruler is spread out.
        val parts = if (spread.value > 0.01f) 4 else 1
        val reach = 150f / minute
        for (step in ceil((at - reach) * parts).toInt().coerceAtLeast(0)..floor((at + reach) * parts).toInt().coerceAtMost(TIMER_MOST / 60 * parts)) {
            val here = step / parts.toFloat()
            val aside = (here - at) * minute
            val whole = step % parts == 0
            val fade = rulerFade(aside) * (if (whole) 1f else spread.value.coerceIn(0f, 1f) * 0.8f)
            if (fade <= 0.01f) continue
            val passed = here <= at + 0.02f
            val near = exp(-(aside / 17f) * (aside / 17f)) * warm.value
            val color = lerp(DialOrange, DialGlow, near)
            val x = middle + aside * unit
            val tall = (if (whole) 35f else 22f) * unit
            drawRoundRect(
                color.copy(alpha = fade * (if (passed) 1f else 0.36f + 0.4f * near)), Offset(x - 1.45f * unit, 79.5f * unit - tall / 2f),
                Size(2.9f * unit, tall), CornerRadius(1.45f * unit)
            )
            if (!whole) continue
            val number = here.roundToInt()
            val shown = if (number % 5 == 0) 1f else spread.value.coerceIn(0f, 1f)
            if (number == 0 || shown < 0.02f) continue
            val words = measurer.measure("$number", numbers)
            drawText(
                words, lerp(DialOrange, DialGlow, near).copy(alpha = fade * shown * (if (passed) 1f else 0.45f)),
                Offset(x - words.size.width / 2f, 48.5f * unit - words.size.height / 2f)
            )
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

/** A time whose digits roll: the old one sinks away as the new one comes down from above. [size] is in points. */
@Composable
internal fun RollingTime(time: String, size: Float, color: Color, modifier: Modifier = Modifier) {
    val style = TextStyle(
        color = color, fontSize = ptText(size), lineHeight = ptText(size * 1.18f), fontWeight = FontWeight.Light, fontFeatureSettings = "tnum"
    )
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = time }) {
        time.forEachIndexed { index, sign ->
            // Counted from the right, so that seconds stay seconds when the hours go.
            key(time.length - index) {
                if (!sign.isDigit()) Text(sign.toString(), style = style, maxLines = 1) else AnimatedContent(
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
