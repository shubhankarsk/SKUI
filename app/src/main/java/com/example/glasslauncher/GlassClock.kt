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
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
import kotlin.math.sqrt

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
    /** [out] is 1 or -1: on which side of its line, walked from point to point, there is no glass. */
    private class Loop(val digit: Char, val points: FloatArray, val centre: Float, var out: Float = 1f)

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
            val first = loops.size
            do {
                val length = walk.length
                val steps = (length / 3f).toInt().coerceAtMost(600)
                if (steps < 4) continue
                val points = FloatArray(steps * 2)
                for (step in 0 until steps) {
                    walk.getPosTan(length * step / steps, at, null)
                    points[step * 2] = x + at[0]
                    points[step * 2 + 1] = height + at[1]
                }
                soften(points, (high * 0.02f / (length / steps)).roundToInt().coerceIn(0, steps / 6))
                val ys = points.filterIndexed { i, _ -> i % 2 == 1 }
                loops += Loop(letter, points, (ys.min() + ys.max()) / 2f / height)
            } while (walk.nextContour())
            // The hole of a 4 or a 9 lies inside another line, and there the glass is on its outer side.
            val glyph = loops.subList(first, loops.size)
            glyph.forEach { one ->
                val hole = glyph.count { it !== one && inside(it.points, one.points[0], one.points[1]) } % 2 == 1
                one.out = (if (area(one.points) >= 0f) 1f else -1f) * (if (hole) -1f else 1f)
            }
            x += paint.measureText(time, index, index + 1) - close
        }
        width = x + close
    }

    /**
     * Draws the digits into [path], [zoom] times as large and then [extra] taller, [left] from the edge. Into [edges] goes every piece of their outline once more,
     * sorted by how much it faces the light: the first of them lies fully in it, and the last turns its back to it.
     */
    fun trace(path: Path, edges: List<Path>, zoom: Float, extra: Float, left: Float) {
        path.reset()
        // Whatever way a line runs, what lies inside two of them is a hole.
        path.fillType = PathFillType.EvenOdd
        edges.forEach { it.reset() }
        loops.forEach { loop ->
            val n = loop.points.size / 2
            val xs = FloatArray(n)
            val ys = FloatArray(n)
            for (i in 0 until n) {
                val y = loop.points[i * 2 + 1]
                // The dots of the colon stay round and only move apart.
                val given = if (loop.digit.isDigit()) stretchAbove(loop.digit, y / height) else loop.centre
                xs[i] = left + loop.points[i * 2] * zoom
                ys[i] = y * zoom + given * extra
                if (i == 0) path.moveTo(xs[0], ys[0]) else path.lineTo(xs[i], ys[i])
            }
            path.close()
            if (edges.isEmpty()) return@forEach
            var last = -1
            for (i in 0 until n) {
                val j = (i + 1) % n
                val dx = xs[j] - xs[i]
                val dy = ys[j] - ys[i]
                val far = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-4f)
                val facing = (dy * LIGHT_X - dx * LIGHT_Y) / far * loop.out
                val at = (((1f - facing) / 2f) * edges.size).toInt().coerceIn(0, edges.size - 1)
                if (at != last) edges[at].moveTo(xs[i], ys[i])
                edges[at].lineTo(xs[j], ys[j])
                last = at
            }
        }
    }
}

/** Where the light comes from: above, and a little from the left. */
private const val LIGHT_X = -0.45f
private const val LIGHT_Y = -0.893f
/** The white of thick glass has a little of the sky in it. */
private val COOL = Color(0xFFF0F4FF)
/** How much larger the photo is through the flat of the glass, and in bands of that width along its edges. */
private val BENDS = listOf(0f to 1.08f, 15f to 1.13f, 9f to 1.2f, 5f to 1.3f)
/** In how many steps an edge turns from the light into the dark. */
private const val FACES = 10

/** Takes the sharpness off corners by putting each point into the middle of the [by] points on either side of it. Straight lines stay straight. */
private fun soften(points: FloatArray, by: Int) {
    if (by < 1) return
    val n = points.size / 2
    val was = points.copyOf()
    for (i in 0 until n) for (part in 0..1) {
        var sum = 0f
        for (k in -by..by) sum += was[Math.floorMod(i + k, n) * 2 + part]
        points[i * 2 + part] = sum / (2 * by + 1)
    }
}

/** Twice the area inside a closed line, negative if it runs the other way round. */
private fun area(points: FloatArray): Float {
    val n = points.size / 2
    var sum = 0f
    for (i in 0 until n) {
        val j = (i + 1) % n
        sum += points[i * 2] * points[j * 2 + 1] - points[j * 2] * points[i * 2 + 1]
    }
    return sum
}

private fun inside(points: FloatArray, x: Float, y: Float): Boolean {
    val n = points.size / 2
    var odd = false
    for (i in 0 until n) {
        val j = (i + 1) % n
        val y1 = points[i * 2 + 1]
        val y2 = points[j * 2 + 1]
        if ((y1 > y) != (y2 > y) && x < points[i * 2] + (y - y1) / (y2 - y1) * (points[j * 2] - points[i * 2])) odd = !odd
    }
    return odd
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
    val edges = remember { List(FACES) { Path() } }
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
        face.trace(path, if (design.solid) emptyList() else edges, scale, pulled(), (this.size.width - face.width * scale) / 2f)
        // A hundredth of the height the digits have at rest, so that small clocks look like large ones.
        val unit = high / 100f
        val white = design.color == LockDesign.WHITE
        val ink = Color(clockInk(design.color, design.strength))
        if (design.solid) {
            drawPath(path, ink)
        } else {
            // It stands off the photo by a breath of shadow.
            for (wide in floatArrayOf(9f, 5f, 2.4f)) drawPath(path, Color.Black.copy(alpha = 0.045f + 0.05f * light), style = Stroke(wide * unit))
            clipPath(path) {
                if (picture != null && shader != null && root.width > 0) {
                    val cover = coverScale(root, picture)
                    val place = coverOffset(root, picture, cover) - origin
                    val middle = Offset(this.size.width / 2f, this.size.height / 2f)
                    // Through the flat of the glass the photo looks a little larger, and more and more so toward the rim, where the glass curves away.
                    for ((wide, much) in BENDS) {
                        matrix.setScale(cover, cover)
                        matrix.postTranslate(place.x, place.y)
                        matrix.postScale(much, much, middle.x, middle.y)
                        shader.setLocalMatrix(matrix)
                        if (wide == 0f) drawPath(path, ShaderBrush(shader)) else drawPath(path, ShaderBrush(shader), alpha = 0.75f, style = Stroke(wide * unit))
                    }
                }
                // White glass lets more of the photo through the darker that is. Colored glass has to keep its color.
                val body = if (picture == null) 0.55f else if (white) (0.25f + 0.5f * light) * (0.6f + 0.4f * design.strength) else 0.36f + 0.34f * design.strength
                val clear = if (white) COOL else ink
                drawPath(path, Brush.verticalGradient(listOf(clear.copy(alpha = (body + 0.07f).coerceAtMost(1f)), clear.copy(alpha = body * 0.86f))))
                // Light lies on the shoulders that face it and shines through the foot of the ones that do not. In between the glass is only seen by its shade.
                val lamp = if (white) Color.White else lerp(ink, Color.White, 0.75f)
                edges.forEachIndexed { at, edge ->
                    val facing = 1f - 2f * (at + 0.5f) / FACES
                    val lit = maxOf(facing, 0f)
                    val through = maxOf(-facing, 0f)
                    // The widest reaches the middle of every stroke and of the dots, or those would look at one like eyes.
                    for (wide in floatArrayOf(25f, 18f, 12f, 8f, 5f)) {
                        val glow = 0.012f + 0.052f * lit * lit + 0.032f * through * through
                        drawPath(edge, lamp.copy(alpha = glow), style = Stroke(wide * unit, cap = StrokeCap.Round))
                    }
                    drawPath(edge, Color.Black.copy(alpha = 0.09f * (1f - maxOf(lit, through))), style = Stroke(5f * unit))
                    drawPath(edge, lamp.copy(alpha = (0.16f + 0.8f * lit + 0.5f * through * through).coerceAtMost(0.95f)), style = Stroke(1.9f * unit))
                }
            }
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
