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
 * How an app goes into the island. The phone moves the real window, and for an app that has a live activity of Samsung's it steers it at Samsung's own sign for it,
 * near the camera, whatever Home app is in use. That window cannot be stopped, and SKUI hears of it at a different moment each time: sometimes while the window is two
 * thirds as wide as the screen, sometimes when it is a third as wide and nearly faded (frame by frame in two recordings of the owner's Galaxy S24+). Anything that begins
 * at the size of the window would therefore now and then come up as a second, larger one after the first has gone. So nothing comes up at all: the island itself reaches
 * down as far as a window has come at the latest, closes around it, and draws it up. Before that point the window comes to meet it, and after it nobody misses the window.
 *
 * Times are in milliseconds from when Home is let through, and lengths in parts of the screen's width.
 */
internal object Gulp {
    /** From here on the island has it, and may show what the app is doing. */
    const val DOWN = 186L
    const val DONE = 244f

    /** Until when it reaches down, and from when it draws up. */
    private const val OUT = 78f
    private const val BACK = 82f

    private const val WIDE = 0.35f
    private const val LOW = 0.315f

    private fun soft(part: Float): Float = part.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

    /** How far it has reached: from 0, where it is the island and nothing else, to 1. */
    fun reach(ms: Float): Float = if (ms <= OUT) 1f - (1f - (ms / OUT).coerceIn(0f, 1f)).let { it * it * it } else 1f - soft((ms - BACK) / (DONE - 8f - BACK))

    /** Where it is, on a screen [across] pixels wide whose island is at [island]. It begins and ends as the island. */
    fun shape(ms: Float, across: Float, island: Rect): Rect {
        val middle = across / 2f
        val seat = if (island.height > 0f) island else Rect(middle - 0.16f * across, 0.016f * across, middle + 0.16f * across, 0.105f * across)
        val far = reach(ms)
        fun to(from: Float, end: Float) = from + (end - from) * far
        val half = to(seat.width / 2f, maxOf(WIDE * across, seat.width) / 2f)
        return Rect(middle - half, to(seat.top, minOf(seat.top, 0.016f * across)), middle + half, to(seat.bottom, maxOf(LOW * across, seat.bottom)))
    }

    /** Its lower corners are as round as a drop's all the way. */
    fun corner(ms: Float, shape: Rect): Float = minOf(shape.width / 2f, shape.height / 2f, shape.width * (0.5f - 0.18f * reach(ms)))

    /** How black it is. What goes in is only a trace of colour in it, at the moment it is widest. */
    fun ink(ms: Float, least: Float): Float = 1f - (1f - least) * soft(reach(ms))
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
            do ms = withFrameNanos { it - start } / 1_000_000f * speed while (ms < Gulp.DONE)
        } finally {
            ms = -1f
            onDone()
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val now = ms
        if (now < 0f) return@Canvas
        val box = Gulp.shape(now, size.width, island())
        val low = CornerRadius(Gulp.corner(now, box))
        // Above it is the island, and it has the island's own round corners there, so that the two are one shape.
        val high = CornerRadius(minOf(island().height.takeIf { it > 0f }?.let { it / 2f + 0.012f * size.width } ?: low.x, low.x))
        val body = Path().apply { addRoundRect(RoundRect(box.left, box.top, box.right, box.bottom, high, high, low, low)) }
        val food = what
        val ink = Gulp.ink(now, if (food?.art == null && food?.colour == null) 1f else if (food.real) 0.45f else 0.62f)
        val base = food?.colour?.let { Color(it) } ?: Color.Black
        drawPath(body, base)
        if (ink < 1f) clipPath(body) {
            food?.art?.let { art ->
                // A window keeps its upper part as it gets shorter. A cover is filled in from the middle.
                val scale = if (food.real) box.width / art.width else maxOf(box.width / art.width, box.height / art.height) * 1.12f
                val side = IntSize((art.width * scale).roundToInt().coerceAtLeast(1), (art.height * scale).roundToInt().coerceAtLeast(1))
                val top = if (food.real) box.top else box.center.y - side.height / 2f
                drawImage(art, dstOffset = IntOffset((box.center.x - side.width / 2f).roundToInt(), top.roundToInt()), dstSize = side)
            }
            // The island's black runs down into it from the top.
            drawRect(
                Brush.verticalGradient(0f to Color.Black, 0.32f + 0.3f * ink to Color.Black.copy(alpha = 0.35f + 0.65f * ink), 1f to Color.Black.copy(alpha = ink), startY = box.top, endY = box.bottom),
                Offset(box.left, box.top), box.size
            )
        }
        if (ink > 0f) drawPath(body, Color.Black, alpha = ink)
    }
}
