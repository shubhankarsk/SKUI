package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.exp
import kotlin.math.roundToInt

private val Orange = Color(0xFFFF9F0A)

/** One minute to two hours, as on iOS 27: every minute to begin with, then every five. */
val timerMinutes: List<Int> = (1..30).toList() + (35..120 step 5)

fun timerWords(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} hr"
    else -> "${minutes / 60} hr ${minutes % 60} min"
}

/** Setting a timer inside the Dynamic Island. The phone's own clock app runs the timer. */
object IslandTimer {
    var setting by mutableStateOf(false)
        private set

    /** Kept, so the next timer starts from the last length chosen. */
    var step by mutableIntStateOf(4)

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
        val minutes = timerMinutes[step.coerceIn(0, timerMinutes.lastIndex)]
        val set = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, minutes * 60)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // A clock app that will not take a length still opens on its timers.
        if (runCatching { context.startActivity(set) }.isFailure) context.open(Intent(AlarmClock.ACTION_SHOW_TIMERS))
    }
}

@Composable
internal fun TimerSetter() {
    val context = LocalContext.current
    val minutes = timerMinutes[IslandTimer.step.coerceIn(0, timerMinutes.lastIndex)]
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Timer", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(timerWords(minutes), color = Orange, fontSize = 32.sp, fontWeight = FontWeight.Light, maxLines = 1)
        }
        StepSlider(timerMinutes.size, IslandTimer.step, Orange, "Timer length") { IslandTimer.step = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WideButton("Cancel", Color(0xFF3A3A3C), Color.White, Modifier.width(104.dp)) { IslandTimer.close() }
            WideButton("Start Timer", Orange, Color.Black, Modifier.weight(1f)) { IslandTimer.start(context) }
        }
    }
}

@Composable
private fun WideButton(label: String, color: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(46.dp).clip(CircleShape).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/** The step a finger at [x] is on, for a slider [width] across with [count] steps. */
fun stepAt(x: Float, width: Float, count: Int): Int =
    if (width <= 0f) 0 else (x / width * (count - 1)).roundToInt().coerceIn(0, count - 1)

/** A row of fine bars that rise under the finger and tick from one to the next. */
@Composable
internal fun StepSlider(count: Int, step: Int, color: Color, label: String, onChange: (Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val now by rememberUpdatedState(step)
    val change by rememberUpdatedState(onChange)
    val at = animateFloatAsState(step.toFloat(), iosFloat(0.24f, 0.8f), label = "step")
    fun move(x: Float, width: Float) {
        val next = stepAt(x, width, count)
        if (next == now) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        change(next)
    }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(54.dp)
            .semantics { contentDescription = label }
            .pointerInput(count) { detectTapGestures { move(it.x, size.width.toFloat()) } }
            .pointerInput(count) {
                detectHorizontalDragGestures { touch, _ ->
                    touch.consume()
                    move(touch.position.x, size.width.toFloat())
                }
            }
    ) {
        val thick = 3.dp.toPx()
        val gap = (size.width - thick) / (count - 1).coerceAtLeast(1)
        // About the same width of swell, however many bars there are.
        val reach = 13.dp.toPx() / gap
        repeat(count) { index ->
            val away = (index - at.value) / reach
            val tall = 14.dp.toPx() + 32.dp.toPx() * exp(-away * away)
            drawRoundRect(
                if (index <= at.value + 0.5f) color else Color.White.copy(alpha = 0.26f),
                topLeft = Offset(index * gap, (size.height - tall) / 2f), size = Size(thick, tall),
                cornerRadius = CornerRadius(thick / 2f)
            )
        }
    }
}
