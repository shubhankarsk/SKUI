package com.example.glasslauncher

import android.content.Context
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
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

/** One typeface the clock can have: its file, how thin and bold it gets, and whether its outlines may be pulled taller. */
class ClockType(val file: String, val thin: Int, val bold: Int)

/** The first is the one that grows with the clock. The last two have one weight. */
val clockTypes: List<ClockType> = listOf(
    ClockType("a", 100, 900), ClockType("b", 200, 1000), ClockType("c", 200, 900), ClockType("d", 100, 900),
    ClockType("e", 100, 900), ClockType("h", 100, 900), ClockType("f", 500, 500), ClockType("g", 400, 400)
)

private val faces = HashMap<String, Typeface>()

/** The typeface [design] asks for. Other figures than 0 to 9 are only in the phone's own. */
fun clockTypeface(context: Context, design: LockDesign): Typeface {
    val face = clockTypes[design.font.coerceIn(clockTypes.indices)]
    val weight = ((face.thin + (face.bold - face.thin) * design.weight) / 20f).roundToInt() * 20
    val own = design.figures != Figures.Western
    return faces.getOrPut(if (own) "own$weight" else "${face.file}$weight") {
        runCatching {
            if (own) throw IllegalStateException()
            Typeface.Builder(context.assets, "clock/${face.file}.ttf").setFontVariationSettings("'wght' $weight").build()!!
        }.getOrElse {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(Typeface.DEFAULT, weight.coerceIn(1, 1000), false) else Typeface.DEFAULT_BOLD
        }
    }
}

/** The outlines of a time in digits that are [high] pixels tall, as points that can be pulled taller. */
private class ClockDigits(time: String, face: Typeface, high: Float, tidy: Boolean) {
    private class Loop(val digit: Char, val points: FloatArray, val centre: Float)

    private val loops = ArrayList<Loop>()
    val width: Float
    val height: Float

    init {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.typeface = face
        paint.textSize = 200f
        val box = android.graphics.Rect()
        // The height of a figure that stands on the line and has none of its own overhang.
        val sample = time.firstOrNull { it.isDigit() }?.let { if (it in '0'..'9') "1" else (it - it.digitToInt() + 1).toString() } ?: "1"
        paint.getTextBounds(sample, 0, 1, box)
        val size = 200f * high / box.height().coerceAtLeast(1)
        paint.textSize = size
        height = high
        val close = if (tidy) size * 0.02f else 0f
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
            x += paint.measureText(time, index, index + 1) - close
        }
        width = x + close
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
 * The clock of the lock screen and Notification Center: digits of clear or colored glass that magnify and brighten the photo
 * behind them, with a lit edge, or solid ones. At [tall] 1 they reach as far down the empty lock screen as [design] says.
 * With [cut] the subject of the photo stands in front of them.
 */
@Composable
fun GlassClock(time: String, tall: () -> Float, modifier: Modifier = Modifier, design: LockDesign = LockDesigns.now, cut: ImageBitmap? = null) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val high = with(density) { pt(Ios.CLOCK_HIGH).toPx() }
    val most = with(density) { pt(Ios.CLOCK_REACH).toPx() }
    val grown = with(density) { pt(92f).toPx() }
    val typeface = remember(design.font, design.weight, design.figures) { clockTypeface(context, design) }
    val face = remember(time, high, typeface) { ClockDigits(time, typeface, high, design.font == 0) }
    val own = LocalGlassPhoto.current
    val picture = if (LocalGlassPlain.current) null else if (own != null) own.backdrop else LauncherState.backdrop
    val light = own?.light ?: LauncherState.light
    val shader = remember(picture) { picture?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) } }
    val matrix = remember { Matrix() }
    val path = remember { Path() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var root by remember { mutableStateOf(IntSize.Zero) }
    val latest by rememberUpdatedState(design)

    // The photo is a little darker on the screen than it is, and so has to be what is cut out of it.
    val shade = own?.shade ?: 0f
    val asDark = remember(shade) { ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(1f - shade, 1f - shade, 1f - shade, 1f) }) }

    fun pulled(): Float = if (latest.canStretch) tall() * latest.stretch * most else 0f
    fun zoom(room: Float): Float {
        val fits = room / face.width
        if (!latest.canStretch) return minOf(1.08f, fits)
        val up = (pulled() / grown).coerceIn(0f, 1f)
        return minOf(1f, fits) * (1f - up) + minOf(1.17f, fits) * up
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .onGloballyPositioned {
                origin = it.placeIn(own?.room)
                root = it.sizeOf(own?.room)
            }
            .layout { measurable, constraints ->
                val tallness = (face.height * zoom(constraints.maxWidth.toFloat()) + pulled()).roundToInt()
                val placeable = measurable.measure(constraints.copy(minHeight = tallness, maxHeight = tallness))
                layout(placeable.width, tallness) { placeable.place(0, 0) }
            }
            .semantics { contentDescription = time }
    ) {
        val scale = zoom(this.size.width)
        face.trace(path, scale, pulled())
        path.translate(Offset((this.size.width - face.width * scale) / 2f, 0f))
        val white = design.color == LockDesign.WHITE
        val ink = Color(clockInk(design.color, design.strength))
        if (design.solid) {
            drawPath(path, ink)
        } else {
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
            // White glass lets more of the photo through the darker that is. Colored glass has to keep its color.
            val body = if (picture == null) 0.62f else if (white) (0.32f + 0.45f * light) * (0.55f + 0.45f * design.strength) else 0.4f + 0.34f * design.strength
            drawPath(path, Brush.verticalGradient(listOf(ink.copy(alpha = body), ink.copy(alpha = (body + 0.08f).coerceAtMost(1f)))))
            val rim = if (white) Color.White else lerp(ink, Color.White, 0.6f)
            drawPath(
                path,
                Brush.verticalGradient(0f to rim.copy(alpha = 0.75f), 0.5f to rim.copy(alpha = 0.3f), 1f to rim.copy(alpha = 0.65f)),
                style = Stroke(1.dp.toPx())
            )
        }
        if (cut != null && root.width > 0) {
            // The photo lies still behind the words, so its subject is drawn from where the screen begins.
            // A little beyond the clock as well, where its lit edge ends.
            val more = 3.dp.toPx()
            clipRect(-more, -more, this.size.width + more, this.size.height + more) {
                drawImage(
                    cut, dstOffset = IntOffset(-origin.x.roundToInt(), (root.height * CUT_TOP - origin.y).roundToInt()),
                    dstSize = IntSize(root.width, (root.height * (CUT_FOOT - CUT_TOP)).roundToInt()), colorFilter = asDark
                )
            }
        }
    }
}
