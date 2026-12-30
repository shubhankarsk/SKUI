package com.example.glasslauncher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/**
 * How an app goes into the island. The phone moves the real window, and for an app that has a live activity of Samsung's it steers it at Samsung's own
 * sign for it, left of the camera, whatever Home app is in use. That window cannot be stopped, but for its first half it stays in the middle, getting
 * smaller, just as on an iPhone. So the island comes down over it at that point, takes on its size and colours, and draws it up into the middle of the
 * screen along the way an iPhone's app goes. What the phone does with its window after that happens behind it.
 *
 * Times are in milliseconds from when Home is let through, and lengths in parts of the screen's width. The way in is an iPhone's, frame by frame. When it
 * begins was measured on a Galaxy S24+ over twelve closings.
 */
internal object Gulp {
    /** From here on the island has it, and may show what the app is doing. */
    const val DOWN = 232L
    const val DONE = 300f

    private val times = floatArrayOf(40f, 66f, 95f, 128f, 162f, 197f, 232f, 268f)
    private val wide = floatArrayOf(0.64f, 0.585f, 0.53f, 0.46f, 0.395f, 0.345f, 0.32f, 0.305f)
    private val low = floatArrayOf(1.04f, 0.85f, 0.69f, 0.52f, 0.37f, 0.245f, 0.155f, 0.10f)
    private val high = floatArrayOf(0.125f, 0.085f, 0.045f, 0.022f, 0.016f, 0.016f, 0.016f, 0.016f)

    private fun along(values: FloatArray, ms: Float): Float {
        if (ms <= times.first()) return values.first()
        if (ms >= times.last()) return values.last()
        val i = times.indexOfLast { it <= ms }
        val part = (ms - times[i]) / (times[i + 1] - times[i])
        // Through the measured points without a corner at any of them.
        fun slope(at: Int) = if (at == 0 || at == values.lastIndex) 0f else (values[at + 1] - values[at - 1]) / (times[at + 1] - times[at - 1])
        val first = if (i == 0) (values[1] - values[0]) / (times[1] - times[0]) else slope(i)
        val span = times[i + 1] - times[i]
        val p2 = part * part
        val p3 = p2 * part
        return (2 * p3 - 3 * p2 + 1) * values[i] + (p3 - 2 * p2 + part) * span * first + (-2 * p3 + 3 * p2) * values[i + 1] + (p3 - p2) * span * slope(i + 1)
    }

    /** Where it is, on a screen [across] pixels wide whose island is at [island]. It ends inside the island. */
    fun shape(ms: Float, across: Float, island: Rect): Rect {
        val middle = across / 2f
        val half = along(wide, ms) * across / 2f
        val seat = if (island.height > 0f) island else Rect(middle - 0.16f * across, 0.016f * across, middle + 0.16f * across, 0.105f * across)
        val last = ((ms - 200f) / 70f).coerceIn(0f, 1f)
        fun into(from: Float, to: Float) = from + (to - from) * last
        // Never wider at the end than what takes it in, which may be small when it is empty.
        val side = into(half, minOf(half, seat.width / 2f))
        return Rect(middle - side, into(along(high, ms) * across, seat.top), middle + side, into(along(low, ms) * across, seat.bottom))
    }

    /** Its lower corners get as round as a drop's, and at last as the island's own. */
    fun corner(ms: Float, shape: Rect): Float = minOf(shape.width / 2f, shape.height / 2f, shape.width * (0.17f + 0.33f * ((ms - 60f) / 140f).coerceIn(0f, 1f)))

    /** How much of it is there. It comes up over the window while that is still whole. */
    fun seen(ms: Float): Float = ((ms - 42f) / 26f).coerceIn(0f, 1f)

    /** How far its colours have gone over into the island's black, which has [least] of it from the start. */
    fun ink(ms: Float, least: Float): Float = least + (1f - least) * ((ms - 95f) / 115f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
}

/**
 * What the app that goes in looks like. With [real] its own last look, blurred until nothing of it can be read, and otherwise a wash of the cover it plays,
 * which is only a guess at it and so stays dark. Without either the island comes down black.
 */
internal class Mouthful(val art: ImageBitmap?, val colour: Int?, val real: Boolean)

/** Draws one app going in, each time [turn] changes, and calls [onDone] when it is gone. */
@Composable
internal fun GulpArt(turn: Int, food: () -> Mouthful, island: () -> Rect, onDone: () -> Unit) {
    var ms by remember { mutableFloatStateOf(-1f) }
    var what by remember { mutableStateOf<Mouthful?>(null) }
    LaunchedEffect(turn) {
        if (turn == 0) return@LaunchedEffect
        what = food()
        val speed = LauncherState.prefs.animationSpeed.coerceIn(0.5f, 2f)
        try {
            val start = withFrameNanos { it }
            do {
                // The phone's own window keeps its pace whatever SKUI is set to, so only the way in after that goes faster or slower.
                val real = withFrameNanos { it - start } / 1_000_000f
                ms = if (real < 95f) real else 95f + (real - 95f) * speed
            } while (ms < Gulp.DONE)
        } finally {
            ms = -1f
            onDone()
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val now = ms
        val seen = Gulp.seen(now)
        if (now < 0f || seen <= 0f) return@Canvas
        val box = Gulp.shape(now, size.width, island())
        val round = CornerRadius(Gulp.corner(now, box))
        val body = Path().apply { addRoundRect(RoundRect(box, round)) }
        val food = what
        val ink = Gulp.ink(now, if (food?.art == null && food?.colour == null) 1f else if (food.real) 0.04f else 0.5f)
        val base = food?.colour?.let { Color(it) } ?: Color.Black
        drawPath(body, base, alpha = seen)
        if (ink < 1f) clipPath(body) {
            food?.art?.let { art ->
                // A window keeps its upper part as it gets shorter. A cover is filled in from the middle.
                val scale = if (food.real) box.width / art.width else maxOf(box.width / art.width, box.height / art.height) * 1.12f
                val side = IntSize((art.width * scale).roundToInt().coerceAtLeast(1), (art.height * scale).roundToInt().coerceAtLeast(1))
                val top = if (food.real) box.top else box.center.y - side.height / 2f
                drawImage(art, dstOffset = IntOffset((box.center.x - side.width / 2f).roundToInt(), top.roundToInt()), dstSize = side, alpha = seen)
            }
            // The island's black runs down into it from the top.
            drawRect(
                Brush.verticalGradient(0f to Color.Black, 0.32f + 0.3f * ink to Color.Black.copy(alpha = 0.35f + 0.65f * ink), 1f to Color.Black.copy(alpha = ink), startY = box.top, endY = box.bottom),
                Offset(box.left, box.top), box.size, alpha = seen
            )
        }
        if (ink > 0f) drawPath(body, Color.Black, alpha = seen * ink)
    }
}
