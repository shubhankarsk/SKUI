package com.example.glasslauncher

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh
import kotlinx.coroutines.launch

/**
 * A rounded-rectangle lens, after the Dock, the App Library and Control Center in the owner's recordings of an iPad (docs/LIQUID_GLASS.md). What makes Apple's
 * glass quiet is what it leaves alone: the middle is flat and shows what is behind it in its place. Only a band along the rim bends, over 0.6 of the corner's
 * radius, and shows what lies a little further in, mirrored. No colour is split off. The body takes the hard contrasts out of the photo by mixing in a [veil],
 * the same photo out of focus, and is a little lighter than what it lies on. A soft light runs along the inside of the rim where that faces up or down, and
 * the fine line itself is drawn by [rim]. Works on premultiplied colour, so it can also sit over transparency.
 */
private const val LENS_SOURCE = """
uniform shader backdrop;
uniform shader veil;
uniform float2 size;
uniform float2 origin;
uniform float2 imageOffset;
uniform float imageScale;
uniform float2 veilOffset;
uniform float veilScale;
uniform float share;
uniform float radius;
uniform float rim;
uniform float bend;
uniform float pixel;
uniform float lift;
uniform float edgeLight;
uniform float4 tint;
uniform float2 light;
uniform float2 touch;
uniform float glow;
uniform float dim;

float edgeDistance(float2 p) {
    float2 q = abs(p) - size * 0.5 + float2(radius);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - radius;
}

half4 main(float2 position) {
    float2 p = position - size * 0.5;
    float d = edgeDistance(p);
    float2 slope = float2(
        edgeDistance(p + float2(1.0, 0.0)) - edgeDistance(p - float2(1.0, 0.0)),
        edgeDistance(p + float2(0.0, 1.0)) - edgeDistance(p - float2(0.0, 1.0)));
    float2 normal = slope / max(length(slope), 0.0001);
    float edge = clamp(1.0 + d / rim, 0.0, 1.0);
    float curve = 1.0 - sqrt(max(1.0 - edge * edge, 0.0));

    float reach = min(max(size.x, size.y) * 0.5, 90.0 * pixel) + rim;
    float spot = 1.0 - clamp(distance(position, touch) / reach, 0.0, 1.0);
    spot = spot * spot * (3.0 - 2.0 * spot);
    float2 at = position + origin + (touch - position) * glow * spot * 0.22 - normal * bend * curve;

    float4 color = float4(backdrop.eval((at - imageOffset) / imageScale));
    if (share > 0.0) color = mix(color, float4(veil.eval((at - veilOffset) / veilScale)), share);
    // As dark as the photo is shown around it.
    color.rgb *= 1.0 - dim;
    color = color * (1.0 - tint.a) + float4(tint.rgb * tint.a, tint.a);

    float facing = abs(dot(normal, light));
    float depth = max(-d, 0.0) / pixel;
    float shine = lift
        + edgeLight * (0.105 * facing * facing * exp(-depth / 2.4) + 0.034 * exp(-depth / 6.5))
        + glow * (0.03 + 0.18 * spot);
    color.a = color.a + shine * (1.0 - color.a);
    color.rgb = min(color.rgb + float3(shine), float3(color.a));
    return half4(color);
}
"""

/** Where light falls on every piece of glass: from straight above at rest, as on iOS 27, moving as the phone tilts. */
object GlassLight {
    private val rest = Offset(0f, -1f)
    var direction by mutableStateOf(rest)
        private set
    private var angle = REST_ANGLE

    /** [x] and [y] are gravity along the screen, from -1 to 1. */
    fun tilt(x: Float, y: Float) {
        // Upright gives the resting angle; leaning left or right swings the light around the rim.
        val target = REST_ANGLE - x.coerceIn(-1f, 1f) * 1.5f
        val next = angle + (target - angle) * 0.3f
        // All glass on Home is drawn anew for every step, and a hand is never quite still. Steps of less than two degrees are seen by nobody.
        if (abs(next - angle) < 0.03f) return
        angle = next
        direction = Offset(cos(next), sin(next))
    }

    fun reset() {
        angle = REST_ANGLE
        direction = rest
    }
}

private const val REST_ANGLE = -1.5708f

/**
 * The live Home Screen, recorded so that glass in panels above it can bend the icons too. Null for
 * glass on the Home Screen itself, which bends the wallpaper photo instead.
 */
val LocalGlassSource = staticCompositionLocalOf<GraphicsLayer?> { null }

/** How far a panel has arrived, from 0 to 1. Glass appears by starting to bend light, not by fading. */
val LocalGlassPresence = staticCompositionLocalOf<() -> Float> { { 1f } }

/** Glass that sits on the blurred App Library background, so it bends that instead of the sharp photo. */
val LocalGlassOnFrost = staticCompositionLocalOf { false }

/** Where a screen that is drawn inside another one lies, so that the glass on it bends the right part of its photo. */
class GlassRoom {
    var at: LayoutCoordinates? = null
}

/**
 * Another photo than Home's behind the glass, how bright it is, and how much darker it is shown, which counts for the clock's digits in [shade] and for all glass
 * in [dim]. In [room] it fills that, and else the whole window.
 */
class GlassPhoto(
    val backdrop: Bitmap?, val frosted: Bitmap?, val light: Float, val room: GlassRoom? = null, val shade: Float = 0f, val dim: Float = 0f,
    /** Between the two, for glass with words on it. */
    val soft: Bitmap? = frosted
)

/** How much darker the softened wallpaper is shown behind the App Library and Today View. White words have to be read on a bright one, too. */
fun frostDim(): Float = (0.06f + 0.34f * LauncherState.light).coerceIn(0.08f, 0.34f)

/** That and the owner's own dimming of the wallpaper, one after the other. */
private fun dimmed(onFrost: Boolean): Float {
    val own = LauncherState.prefs.wallpaperDim.coerceIn(0f, 0.9f)
    return if (onFrost) 1f - (1f - own) * (1f - frostDim()) else own
}

val LocalGlassPhoto = staticCompositionLocalOf<GlassPhoto?> { null }

/** How bright the photo is that glass lies on here. */
@Composable
fun glassLight(): Float = LocalGlassPhoto.current?.light ?: LauncherState.light

internal fun LayoutCoordinates.placeIn(room: GlassRoom?): Offset {
    val whole = room?.at?.takeIf { it.isAttached } ?: return positionInRoot()
    return whole.localPositionOf(this, Offset.Zero)
}

internal fun LayoutCoordinates.sizeOf(room: GlassRoom?): IntSize = (room?.at?.takeIf { it.isAttached } ?: findRootCoordinates()).size

/** Glass over another app, whose picture Android keeps to itself: clear, with only the light on its rim. */
val LocalGlassPlain = staticCompositionLocalOf { false }

/**
 * True inside Control Center, where every piece shares one flat material: a film and a hairline over the
 * already blurred screen. A lens there would magnify the icons behind it inside the sliders.
 */
val LocalGlassModule = staticCompositionLocalOf { false }

/**
 * The blurred screen behind Control Center. Its modules look through to it, and show it brighter and with more colour
 * than it has beside them, which is what makes them glass and not grey paper.
 */
class Mist {
    var layer by mutableStateOf<GraphicsLayer?>(null)
    /** The same as the modules show it, see [moduleMatrix]. One picture for all of them. */
    var lit by mutableStateOf<GraphicsLayer?>(null)
        private set
    private var mix: List<Float>? = null

    /** Takes [sharp], which is softened as it is drawn. Android works a blur out anew for everyone who draws it, so here it is drawn once, and everybody else gets that picture. */
    fun take(scope: CacheDrawScope, sharp: GraphicsLayer, size: IntSize): GraphicsLayer = with(scope) {
        val soft = obtainGraphicsLayer().apply {
            compositingStrategy = CompositingStrategy.Offscreen
            record(size = size) { drawLayer(sharp) }
        }
        layer = soft
        mix = null
        lit = obtainGraphicsLayer().apply { record(size = size) { drawLayer(soft) } }
        soft
    }

    /** The picture for a module, in the colours of this panel. */
    fun shown(dim: Float, through: Float, light: Float): GraphicsLayer? = lit?.also {
        val wanted = listOf(dim, through, light)
        if (wanted != mix) {
            mix = wanted
            it.colorFilter = ColorFilter.colorMatrix(ColorMatrix(moduleMatrix(dim, through, light)))
        }
    }

    fun clear() {
        layer = null
        lit = null
    }

    /** The picture behind it is whole, also where Home has no photo of its own. */
    var whole = false

    companion object {
        /** The blurred picture is this many times smaller than the screen. */
        const val SMALLER = 4f
    }
}

val LocalMist = staticCompositionLocalOf<Mist?> { null }

/**
 * What a panel over another app lies on: whether there is a picture of it at all, and how much the panel darkens it, or null for as much as Home. Both are only asked for as it is
 * drawn. The picture often comes when the panel is on its way already, and then not one of its pieces has to be built anew.
 */
internal class PanelGround(val bare: () -> Boolean, val dim: () -> Float?)

internal val LocalPanelGround = staticCompositionLocalOf<PanelGround?> { null }

/**
 * What an iPhone's modules do to the screen behind them, taken from a hundred pairs of points just inside and just
 * outside their rims: colour a third stronger, and everything lighter by nearly a fifth. [dim] is how much the panel
 * darkens the screen beside them. A denser glass lets less [through] and adds less [light].
 */
internal fun moduleMatrix(dim: Float, through: Float = 1f, light: Float = 0.19f): FloatArray {
    val through = (1f - dim).coerceIn(0f, 1f) * through
    val colour = 1.36f * through
    val grey = 0.96f * through - colour
    val lift = light * 255f
    val red = 0.2126f * grey
    val green = 0.7152f * grey
    val blue = 0.0722f * grey
    return floatArrayOf(
        colour + red, green, blue, 0f, lift,
        red, colour + green, blue, 0f, lift,
        red, green, colour + blue, 0f, lift,
        0f, 0f, 0f, 1f, 0f
    )
}

private class LensShape(
    val width: Float, val height: Float, val radius: Float, val rim: Float, val bend: Float,
    val pixel: Float, val tint: Color, val light: Offset, val touch: Offset, val glow: Float, val dim: Float,
    /** How much of the photo out of focus is mixed in, how much light the body adds, and how strong the light inside the rim is. */
    val share: Float, val lift: Float, val edgeLight: Float
)

private val nothing: Bitmap by lazy { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class Lens {
    private val shader = RuntimeShader(LENS_SOURCE)
    private var source: Bitmap? = null
    private var softSource: Bitmap? = null

    private fun set(shape: LensShape, origin: Offset, imageOffset: Offset, imageScale: Float) {
        shader.setFloatUniform("size", shape.width, shape.height)
        shader.setFloatUniform("origin", origin.x, origin.y)
        shader.setFloatUniform("imageOffset", imageOffset.x, imageOffset.y)
        shader.setFloatUniform("imageScale", imageScale)
        shader.setFloatUniform("radius", shape.radius)
        shader.setFloatUniform("rim", shape.rim)
        shader.setFloatUniform("bend", shape.bend)
        shader.setFloatUniform("pixel", shape.pixel)
        shader.setFloatUniform("tint", shape.tint.red, shape.tint.green, shape.tint.blue, shape.tint.alpha)
        shader.setFloatUniform("light", shape.light.x, shape.light.y)
        shader.setFloatUniform("touch", shape.touch.x, shape.touch.y)
        shader.setFloatUniform("glow", shape.glow)
        shader.setFloatUniform("dim", shape.dim)
        shader.setFloatUniform("lift", shape.lift)
        shader.setFloatUniform("edgeLight", shape.edgeLight)
    }

    private fun input(bitmap: Bitmap) = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }

    /** Bends a photo that covers the whole of [root], with [soft] mixed in. With no photo only the light on the glass is drawn. */
    fun brush(bitmap: Bitmap?, soft: Bitmap?, shape: LensShape, origin: Offset, root: IntSize): Brush {
        val wanted = bitmap ?: nothing
        if (source !== wanted) {
            source = wanted
            shader.setInputShader("backdrop", input(wanted))
        }
        val veil = if (bitmap == null) null else soft
        if (softSource !== (veil ?: wanted)) {
            softSource = veil ?: wanted
            shader.setInputShader("veil", input(veil ?: wanted))
        }
        // The same mapping as ContentScale.Crop, so that the glass lines up with the wallpaper behind it.
        val scale = if (bitmap == null) 1f else coverScale(root, wanted)
        set(shape, origin, if (bitmap == null) Offset.Zero else coverOffset(root, wanted, scale), scale)
        val softScale = if (veil == null) scale else coverScale(root, veil)
        val softAt = if (bitmap == null) Offset.Zero else coverOffset(root, veil ?: wanted, softScale)
        shader.setFloatUniform("veilScale", softScale)
        shader.setFloatUniform("veilOffset", softAt.x, softAt.y)
        shader.setFloatUniform("share", if (veil == null) 0f else shape.share)
        return ShaderBrush(shader)
    }
}

/** Null when this phone runs the lens, otherwise why it cannot. Shown in SKUI Settings. */
val lensProblem: String? by lazy {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        "needs Android 13 or later"
    } else {
        runCatching { Lens() }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
    }
}

/**
 * Liquid Glass. On the Home Screen it bends the SKUI wallpaper photo; in panels it bends the Home
 * Screen itself, softened by [haze]. [frost] softens the photo as well, for glass with words on it: a clear lens would bend whatever has hard edges into smears
 * behind them. Glass in the page throws no shadow, as on an iPhone, and what floats above it, as a menu does, throws one as if it stood [cast] above. [lucid] glass has no tint and hardly any blur. Touching it lights it from the fingertip and makes it swell and stretch like gel.
 */
@Composable
fun Modifier.glass(radius: Dp, gel: Boolean = true, lucid: Boolean = false, haze: Dp = 8.dp, frost: Boolean = false, cast: Dp = 0.dp, airy: Boolean = false): Modifier {
    val prefs = LauncherState.prefs
    val onFrost = LocalGlassOnFrost.current
    val other = LocalGlassPhoto.current
    val backdrop = when {
        LocalGlassPlain.current -> null
        other != null -> if (onFrost) other.frosted else if (frost) other.soft ?: other.backdrop else other.backdrop
        else -> if (onFrost) LauncherState.frosted else if (frost) LauncherState.soft ?: LauncherState.backdrop else LauncherState.backdrop
    }
    // Glass that shows the photo sharp takes the hard contrasts out of it by mixing some of this in.
    val veil = if (frost || onFrost || lucid) null else if (other != null) other.soft else LauncherState.soft
    // What the photo is darkened by where no glass lies on it. Glass that forgets it shines like a lamp on a bright wallpaper.
    val shaded = other?.dim ?: dimmed(onFrost)
    val live = LocalGlassSource.current
    val presence = LocalGlassPresence.current
    val shape = cut(radius)
    val module = LocalGlassModule.current
    val plain = LocalGlassPlain.current
    val mist = LocalMist.current
    val ground = LocalPanelGround.current
    val through = GlassMix.through()
    val lift = GlassMix.lift()
    var origin by remember { mutableStateOf(Offset.Zero) }
    var root by remember { mutableStateOf(IntSize.Zero) }
    // Falls back to plain glass if the phone is too old for shaders or rejects this one.
    val lens = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { Lens() }.getOrNull() else null
    }
    val behind = if (live != null && lens != null) rememberGraphicsLayer() else null
    // Soft glass needs no more than a quarter of the picture. Clear glass keeps all of it.
    val smaller = if (haze >= 6.dp && !lucid) 4f else 1f
    val base = GlassMix.base
    // With no photo there is nothing opaque to look through, so the glass gets a little body of its own.
    // Over live icons it is a little denser, so that labels on it stay readable.
    val tint = when {
        lucid -> Color.Transparent
        live != null -> GlassMix.live()
        backdrop == null -> Color.White.copy(alpha = 0.15f)
        onFrost -> GlassMix.onFrost()
        else -> base.copy(alpha = prefs.glassTint)
    }

    // Its edges come with the glass itself.
    // On Home the line of light is fainter than on what comes over it, as a photo of both phones side by side shows.
    val calm = if (other == null && live == null && !onFrost && !module) GlassMix.CALM else 1f
    val edges = { GlassMix.rim() * if (module) 1f else calm * presence().coerceIn(0f, 1f) }
    val scope = rememberCoroutineScope()
    val press = remember { Animatable(0f) }
    val stretch = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var touch by remember { mutableStateOf(Offset.Zero) }

    return this
        .onGloballyPositioned {
            origin = it.placeIn(other?.room)
            root = it.sizeOf(other?.room)
        }
        .pointerInput(gel) {
            if (!gel) return@pointerInput
            // Only watches: nothing is consumed, so buttons and gestures underneath work as usual.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touch = down.position
                scope.launch { press.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 1100f)) }
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial)
                        .changes.firstOrNull { it.id == down.id } ?: break
                    touch = change.position
                    val pull = change.position - down.position
                    scope.launch { stretch.snapTo(pull) }
                    if (!change.pressed) break
                }
                scope.launch { press.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 260f)) }
                scope.launch { stretch.animateTo(Offset.Zero, spring(dampingRatio = 0.4f, stiffness = 240f)) }
            }
        }
        .graphicsLayer {
            // Small pieces swell more than large ones, by about the same distance on screen. Pulling
            // meets rising resistance and stretches the glass along the pull while thinning it across.
            val longest = maxOf(size.width, size.height, 1f)
            val swell = press.value * 6.dp.toPx() / longest
            val limit = 70.dp.toPx()
            val leanX = tanh(stretch.value.x / limit)
            val leanY = tanh(stretch.value.y / limit)
            val gel = minOf(9.dp.toPx() / longest, 0.12f)
            scaleX = 1f + swell + (abs(leanX) - 0.6f * abs(leanY)) * gel
            scaleY = 1f + swell + (abs(leanY) - 0.6f * abs(leanX)) * gel
            translationX = leanX * 7.dp.toPx()
            translationY = leanY * 7.dp.toPx()
        }
        .then(if (cast > 0.dp && !module) Modifier.shadow(cast, shape, clip = false) else Modifier)
        .then(if (lucid) Modifier else Modifier.contour(shape, radius, edges))
        .clip(shape)
        .drawBehind {
            if (module) {
                val bare = plain || ground?.bare?.invoke() == true
                val behindPanel = if (bare || (LauncherState.wallpaper == null && mist?.whole != true)) null else mist?.shown(ground?.dim?.invoke() ?: Ios.panelDim, through, lift)
                if (behindPanel != null && root.width > 0) {
                    translate(-origin.x, -origin.y) {
                        scale(Mist.SMALLER, Mist.SMALLER, Offset.Zero) { drawLayer(behindPanel) }
                    }
                } else {
                    // Over other apps the panel dims the screen evenly itself, whatever the wallpaper.
                    drawRect(if (bare) Color.White.copy(alpha = GlassMix.film(0.2f)) else Ios.module)
                }
                drawRect(Color.White.copy(alpha = 0.16f * press.value.coerceIn(0f, 1f)))
                return@drawBehind
            }
            if (lens == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || root.width == 0) {
                if (backdrop != null && root.width > 0) {
                    val scale = coverScale(root, backdrop)
                    val at = coverOffset(root, backdrop, scale) - origin
                    drawImage(
                        image = backdrop.asImageBitmap(),
                        dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()),
                        dstSize = IntSize((backdrop.width * scale).roundToInt(), (backdrop.height * scale).roundToInt())
                    )
                    drawRect(Color.Black.copy(alpha = shaded))
                }
                drawRect(tint)
                drawRect(Color.White.copy(alpha = 0.12f * press.value.coerceIn(0f, 1f)))
                return@drawBehind
            }
            // Glass with rounder corners is thicker: a wider curved rim that bends more.
            val corner = minOf(radius.toPx(), size.minDimension / 2f)
            val rim = minOf(corner * 0.6f, size.minDimension * 0.42f).coerceIn(3.dp.toPx(), 20.dp.toPx())
            val arrived = presence().coerceIn(0f, 1f)
            val form = LensShape(
                width = size.width, height = size.height,
                radius = corner, rim = rim,
                bend = rim * 1.55f * prefs.refraction * arrived, pixel = 1.dp.toPx(), tint = tint,
                light = GlassLight.direction, touch = touch, glow = press.value.coerceIn(0f, 1f), dim = if (live != null) 0f else shaded,
                share = if (airy) GlassMix.airy() else GlassMix.share(), lift = if (lucid) 0f else GlassMix.body(onFrost) * arrived, edgeLight = if (lucid) 0.4f else GlassMix.rim() * calm * arrived
            )
            if (live != null && behind != null) {
                // Blur and lens as one effect draw nothing at all on a Galaxy, although each of them works by itself: Home was seen through the glass, sharp and
                // only darkened. So a small copy is softened first, as it is behind Control Center, and the lens adds no more than its tint and its light.
                behind.record(IntSize(ceil(size.width / smaller).toInt().coerceAtLeast(1), ceil(size.height / smaller).toInt().coerceAtLeast(1))) {
                    scale(1f / smaller, 1f / smaller, Offset.Zero) { translate(-origin.x, -origin.y) { drawLayer(live) } }
                }
                val soft = ((if (lucid) 1.5.dp else haze * GlassMix.soften(prefs.glassBlur)).toPx() / smaller).coerceAtLeast(0.5f)
                behind.renderEffect = BlurEffect(soft, soft, TileMode.Clamp)
                scale(smaller, smaller, Offset.Zero) { drawLayer(behind) }
                drawRect(lens.brush(null, null, form, origin, root))
            } else {
                drawRect(lens.brush(backdrop, veil, form, origin, root))
            }
        }
        .rimmed(shape, radius, deep = module, strength = if (lucid) ({ 0.55f }) else edges)
}

internal fun coverScale(root: IntSize, image: Bitmap) =
    maxOf(root.width / image.width.toFloat(), root.height / image.height.toFloat())

internal fun coverOffset(root: IntSize, image: Bitmap, scale: Float) =
    Offset((root.width - image.width * scale) / 2f, (root.height - image.height * scale) / 2f)

@Composable
fun GlassCard(
    radius: Int,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    gel: Boolean = true,
    frost: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier.glass(radius.dp, gel, frost = frost), contentAlignment = contentAlignment, content = content)
}
