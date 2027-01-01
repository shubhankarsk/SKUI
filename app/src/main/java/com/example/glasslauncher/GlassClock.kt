package com.example.glasslauncher

import android.content.Context
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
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
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposePath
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
import kotlin.math.roundToInt

/** One typeface the clock can have: its file, and how thin and bold it gets. */
class ClockType(val file: String, val thin: Int, val bold: Int)

/** The first grows with the clock, for which [TallDigits] draws it anew. The last two have one weight. */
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

/** The outline of a time in a font, in digits that are [high] pixels tall. */
private class ClockDigits(time: String, face: Typeface, high: Float) {
    /** Lines that were united do not say which of them is a hole. */
    private val shape = android.graphics.Path().apply { fillType = android.graphics.Path.FillType.EVEN_ODD }
    val width: Float

    init {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.typeface = face
        paint.textSize = 200f
        val box = android.graphics.Rect()
        // The height of a figure that stands on the line and has none of its own overhang.
        val sample = time.firstOrNull { it.isDigit() }?.let { if (it in '0'..'9') "1" else (it - it.digitToInt() + 1).toString() } ?: "1"
        paint.getTextBounds(sample, 0, 1, box)
        paint.textSize = 200f * high / box.height().coerceAtLeast(1)
        time.indices.forEach { at ->
            val drawn = android.graphics.Path()
            paint.getTextPath(time, at, at + 1, 0f, 0f, drawn)
            // Fonts may build a digit from overlapping pieces, whose seams the lit edge would show.
            val whole = android.graphics.Path(drawn)
            whole.op(drawn, android.graphics.Path.Op.UNION)
            whole.offset(paint.measureText(time, 0, at), high)
            shape.addPath(whole)
        }
        width = paint.measureText(time)
    }

    fun trace(into: android.graphics.Path, zoom: Float, left: Float) {
        into.set(shape)
        into.transform(Matrix().apply { setScale(zoom, zoom); postTranslate(left, 0f) })
    }
}

/** The white of thick glass has a little of the sky in it. */
private val COOL = Color(0xFFF4F8FF)

/**
 * The clock of the lock screen and Notification Center: digits of clear or colored glass, or solid ones. At [tall] 1 they reach as far down the empty lock
 * screen as [design] says. With [cut] the subject of the photo stands in front of them.
 *
 * As on an iPhone the glass is quiet: the photo behind it out of focus, brighter by about half, and a fine line of light inside its edge. There is no outline and
 * no shadow around it, which made the older clock look like a sticker.
 */
@Composable
fun GlassClock(time: String, tall: () -> Float, modifier: Modifier = Modifier, design: LockDesign = LockDesigns.now, cut: ImageBitmap? = null) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val high = with(density) { pt(Ios.CLOCK_HIGH).toPx() }
    val most = with(density) { pt(Ios.CLOCK_REACH).toPx() }
    val grown = with(density) { pt(92f).toPx() }
    val typeface = remember(design.font, design.weight, design.figures) { clockTypeface(context, design) }
    val own = LocalGlassPhoto.current
    val plain = LocalGlassPlain.current
    val drawn = design.canStretch && time.all { it in '0'..'9' || it == ':' }
    val tallFace = remember(time, high, design.weight, drawn) { if (drawn) TallDigits(time, high, design.weight) else null }
    val face = remember(time, high, typeface, drawn) { if (drawn) null else ClockDigits(time, typeface, high) }
    val wide = tallFace?.width ?: face!!.width
    val picture = if (plain) null else if (own != null) own.soft ?: own.backdrop else LauncherState.soft ?: LauncherState.backdrop
    val crisp = if (plain) null else if (own != null) own.backdrop else LauncherState.backdrop
    val light = own?.light ?: LauncherState.light
    val shader = remember(picture) { picture?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) } }
    val matrix = remember { Matrix() }
    val line = remember { android.graphics.Path() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var root by remember { mutableStateOf(IntSize.Zero) }
    val latest by rememberUpdatedState(design)
    val lens = remember { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { ClockGlass() }.getOrNull() else null }

    // The photo is a little darker on the screen than it is, and so has to be what is cut out of it.
    val shade = own?.shade ?: 0f
    val asDark = remember(shade) { ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(1f - shade, 1f - shade, 1f - shade, 1f) }) }

    fun pulled(): Float = if (latest.canStretch) tall() * latest.stretch * most else 0f
    fun zoom(room: Float): Float {
        val fits = room / wide
        if (!latest.canStretch) return minOf(1.08f, fits)
        val up = (pulled() / grown).coerceIn(0f, 1f)
        return minOf(1.06f, fits) * (1f - up) + minOf(1.36f, fits * 0.97f) * up
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .onGloballyPositioned {
                origin = it.placeIn(own?.room)
                root = it.sizeOf(own?.room)
            }
            .layout { measurable, constraints ->
                val tallness = (high * zoom(constraints.maxWidth.toFloat()) + pulled()).roundToInt()
                val placeable = measurable.measure(constraints.copy(minHeight = tallness, maxHeight = tallness))
                layout(placeable.width, tallness) { placeable.place(0, 0) }
            }
            .semantics { contentDescription = time }
    ) {
        val scale = zoom(this.size.width)
        val left = (this.size.width - wide * scale) / 2f
        if (tallFace != null) tallFace.trace(line, scale, pulled(), left) else face?.trace(line, scale, left)
        val path = line.asComposePath()
        val white = design.color == LockDesign.WHITE
        val ink = Color(clockInk(design.color, design.strength))
        // Without any glass it is one plain color, as with the most of it nearly nothing of that is left.
        if (design.glass < 0.015f) {
            drawPath(path, ink)
        } else if (lens != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && (picture == null || root.width > 0)) {
            val cover = if (picture == null) 1f else coverScale(root, picture)
            val place = if (picture == null) Offset.Zero else coverOffset(root, picture, cover) - origin
            val clear = if (white) COOL else ink
            val body = clockBody(design.glass, white, light) * if (white) 0.62f + 0.38f * design.strength else 1f
            val said = listOf(time, high, design.font, design.weight, design.figures, scale, pulled(), left)
            drawRect(
                lens.brush(
                    line, said, this.size, high * 0.034f, picture, place, cover, shade, clear.copy(alpha = body.coerceIn(0f, 1f)), design.glass, LauncherState.prefs.refraction.coerceAtLeast(0.35f),
                    crisp, if (crisp == null) Offset.Zero else coverOffset(root, crisp, coverScale(root, crisp)) - origin, if (crisp == null) 1f else coverScale(root, crisp), light)
            )
        } else {
            // On a very bright photo, and only there, a breath of shade tells the glass from what it lies on.
            val pale = ((light - 0.62f) / 0.3f).coerceIn(0f, 1f)
            if (pale > 0f) for (far in floatArrayOf(10f, 5f)) drawPath(path, Color.Black.copy(alpha = 0.035f * pale), style = Stroke(far.dp.toPx()))
            clipPath(path) {
                if (picture != null && shader != null && root.width > 0) {
                    val cover = coverScale(root, picture)
                    val place = coverOffset(root, picture, cover) - origin
                    matrix.setScale(cover, cover)
                    matrix.postTranslate(place.x, place.y)
                    shader.setLocalMatrix(matrix)
                    drawPath(path, ShaderBrush(shader))
                    if (shade > 0f) drawPath(path, Color.Black.copy(alpha = shade))
                }
                // Colored glass has to keep its color, and white glass takes a little more light from a dark photo than from a bright one.
                val body = clockBody(design.glass, white, light) * if (white) 0.62f + 0.38f * design.strength else 1f
                val clear = if (white) COOL else ink
                drawPath(path, Brush.verticalGradient(listOf(clear.copy(alpha = (body + 0.05f).coerceAtMost(1f)), clear.copy(alpha = body * 0.92f))))
                // Only the inner half of a line along the edge is seen. The soft one makes the glass thick, and the fine one is its light.
                val lamp = if (white) Color.White else lerp(ink, Color.White, 0.75f)
                drawPath(path, lamp.copy(alpha = 0.07f), style = Stroke(7.dp.toPx()))
                drawPath(path, lamp.copy(alpha = 0.09f), style = Stroke(3.6.dp.toPx()))
                drawPath(path, lamp.copy(alpha = 0.42f), style = Stroke(1.5.dp.toPx()))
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
