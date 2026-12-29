package com.example.glasslauncher

import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PathMeasure
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Where a digit takes on height: around [middle], over [reach] either way, and what [share] of it. */
private class Give(val middle: Float, val reach: Float, val share: Float)

private val bowls = listOf(Give(0.29f, 0.17f, 0.5f), Give(0.71f, 0.17f, 0.5f))
private val gives = mapOf(
    '1' to listOf(Give(0.6f, 0.36f, 1f)),
    '2' to listOf(Give(0.56f, 0.3f, 1f)),
    '4' to listOf(Give(0.34f, 0.34f, 1f)),
    '5' to listOf(Give(0.25f, 0.13f, 0.5f), Give(0.71f, 0.16f, 0.5f)),
    '6' to listOf(Give(0.25f, 0.13f, 0.5f), Give(0.71f, 0.16f, 0.5f)),
    '7' to listOf(Give(0.58f, 0.42f, 1f)),
    '9' to listOf(Give(0.29f, 0.16f, 0.5f), Give(0.75f, 0.13f, 0.5f))
)

/**
 * How much of the height added to [digit] lies above a point that is [down] of the way to its foot. Only
 * the upright parts give way, so its strokes keep their weight however tall it gets, as on iOS.
 */
fun stretchAbove(digit: Char, down: Float): Float = (gives[digit] ?: bowls).sumOf { give ->
    val t = ((down - give.middle) / give.reach).coerceIn(-1f, 1f)
    give.share * 0.5 * (1.0 + t + sin(PI * t) / PI)
}.toFloat()

/** The outlines of a time in large digits, as points that can be pulled taller. */
private class ClockDigits(time: String, size: Float) {
    private class Loop(val digit: Char, val points: FloatArray, val centre: Float)

    private val loops = ArrayList<Loop>()
    val width: Float
    val height: Float

    init {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = size
        paint.typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(Typeface.DEFAULT, 600, false)
        } else {
            Typeface.DEFAULT_BOLD
        }
        val box = android.graphics.Rect()
        paint.getTextBounds("1", 0, 1, box)
        height = box.height().toFloat().coerceAtLeast(1f)
        var x = 0f
        val at = FloatArray(2)
        time.forEachIndexed { index, letter ->
            val drawn = android.graphics.Path()
            paint.getTextPath(time, index, index + 1, 0f, 0f, drawn)
            // Fonts may build a digit from overlapping pieces, whose seams the lit edge would show.
            val whole = android.graphics.Path(drawn)
            whole.op(drawn, android.graphics.Path.Op.UNION)
            val walk = PathMeasure(whole, true)
            do {
                val length = walk.length
                val steps = (length / 2f).toInt().coerceAtMost(900)
                if (steps < 4) continue
                val points = FloatArray(steps * 2)
                for (step in 0 until steps) {
                    walk.getPosTan(length * step / steps, at, null)
                    points[step * 2] = x + at[0]
                    points[step * 2 + 1] = height + at[1]
                }
                val ys = points.filterIndexed { i, _ -> i % 2 == 1 }
                loops += Loop(letter, points, (ys.min() + ys.max()) / 2f / height)
            } while (walk.nextContour())
            x += paint.measureText(time, index, index + 1) - size * 0.02f
        }
        width = x + size * 0.02f
    }

    /** Draws the digits into [path], [zoom] times as large and then [extra] taller. */
    fun trace(path: Path, zoom: Float, extra: Float) {
        path.reset()
        loops.forEach { loop ->
            var i = 0
            while (i < loop.points.size) {
                val y = loop.points[i + 1]
                // The dots of the colon stay round and only move apart.
                val given = if (loop.digit.isDigit()) stretchAbove(loop.digit, y / height) else loop.centre
                val px = loop.points[i] * zoom
                val py = y * zoom + given * extra
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                i += 2
            }
            path.close()
        }
    }
}

/**
 * The clock of the lock screen and Notification Center: digits of clear glass that magnify and brighten
 * the photo behind them, with a lit edge. At [tall] 1 they reach down the empty lock screen.
 */
@Composable
fun GlassClock(time: String, tall: () -> Float, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val size = with(density) { pt(Ios.CLOCK_SIZE).toPx() }
    val most = with(density) { pt(92f).toPx() }
    val face = remember(time, size) { ClockDigits(time, size) }
    val picture = if (LocalGlassPlain.current) null else LauncherState.backdrop
    val shader = remember(picture) { picture?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) } }
    val matrix = remember { Matrix() }
    val path = remember { Path() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var root by remember { mutableStateOf(IntSize.Zero) }

    fun zoom(room: Float, up: Float): Float {
        val fits = room / face.width
        return minOf(1f, fits) * (1f - up) + minOf(1.17f, fits) * up
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .onGloballyPositioned {
                origin = it.positionInRoot()
                root = it.findRootCoordinates().size
            }
            .layout { measurable, constraints ->
                val up = tall()
                val high = (face.height * zoom(constraints.maxWidth.toFloat(), up) + most * up).roundToInt()
                val placeable = measurable.measure(constraints.copy(minHeight = high, maxHeight = high))
                layout(placeable.width, high) { placeable.place(0, 0) }
            }
            .semantics { contentDescription = time }
    ) {
        val up = tall()
        val scale = zoom(this.size.width, up)
        face.trace(path, scale, most * up)
        path.translate(Offset((this.size.width - face.width * scale) / 2f, 0f))
        val light = LauncherState.light
        if (picture != null && shader != null && root.width > 0) {
            // The same photo, a little larger around the middle of the clock, as through thick glass.
            val cover = coverScale(root, picture)
            val place = coverOffset(root, picture, cover) - origin
            val middle = Offset(this.size.width / 2f, this.size.height / 2f)
            matrix.setScale(cover, cover)
            matrix.postTranslate(place.x, place.y)
            matrix.postScale(1.1f, 1.1f, middle.x, middle.y)
            shader.setLocalMatrix(matrix)
            drawPath(path, ShaderBrush(shader))
        }
        val body = if (picture == null) 0.62f else 0.32f + 0.45f * light
        drawPath(path, Brush.verticalGradient(listOf(Color.White.copy(alpha = body), Color.White.copy(alpha = body + 0.08f))))
        drawPath(
            path,
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.75f), 0.5f to Color.White.copy(alpha = 0.3f), 1f to Color.White.copy(alpha = 0.65f)
            ),
            style = Stroke(1.dp.toPx())
        )
    }
}
