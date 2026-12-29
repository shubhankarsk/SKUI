package com.example.glasslauncher

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Siri's body in iOS 27: a drop of black Liquid Glass that pours out of the Dynamic Island, listens with a band of
 * light, and spreads out into the answer. One shader draws all of it, so that it is one body throughout.
 *
 * The settled size, 170 by 126 points, the three springs and the way the light is mixed follow SiriGlass by
 * Haplo LLC (MIT licence, see docs/THIRD_PARTY_NOTICES.md), whose author measured the drop on iOS 27.
 *
 * Lengths are pixels of the screen, and [unit] is one point. `middle` and `reach` are the centre and half the size
 * of the body, `spread` how far it is from drop (0) to card (1), `strands` the height of each band of light and the
 * loudness, `turns` where each band is in its swing, `line` how far down the light lies.
 */
internal const val DROP_SOURCE = """
uniform shader backdrop;
uniform float4 island;
uniform float2 middle;
uniform float2 reach;
uniform float corner;
uniform float neck;
uniform float spread;
uniform float grown;
uniform float unit;
uniform float4 strands;
uniform float4 turns;
uniform float line;
uniform float wake;
uniform float think;
uniform float time;
uniform float cover;
uniform float bright;

float square(float x) { return x * x; }

float slab(float2 p, float2 c, float2 h, float r) {
    float2 q = abs(p - c) - h + float2(r);
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

float bead(float2 p) {
    float n = 2.0 + 0.4 * grown;
    float2 q = max(abs(p - middle) / reach, float2(0.0001));
    float2 e = float2(pow(q.x, n), pow(q.y, n));
    float s = e.x + e.y;
    float r = pow(s, 1.0 / n);
    float2 g = pow(s, 1.0 / n - 1.0) * (e / q) / reach;
    return (r - 1.0) / max(length(g), 0.00001);
}

float body(float2 p) {
    float d = slab(p, middle, reach, min(corner, min(reach.x, reach.y)));
    if (spread < 0.999) d = mix(bead(p), d, spread);
    float2 half_ = island.zw * 0.5;
    float pill = slab(p, island.xy + half_, half_, half_.y);
    float h = max(neck - abs(pill - d), 0.0) / max(neck, 0.001);
    return min(pill, d) - h * h * neck * 0.25;
}

float bell(float x) {
    float u = clamp(1.0 - x * x, 0.0, 1.0);
    return u * sqrt(sqrt(u));
}

float3 lobes(float y, float3 tall, float3 lean, float edge) {
    float3 a = abs(tall);
    float3 dy = abs(float3(y) - lean);
    float3 lit = float3(1.0) - smoothstep(a - float3(edge), a + float3(edge), dy);
    float3 r = dy / (a + float3(edge));
    return lit * (float3(0.62) - 0.22 * r * r) * (float3(0.62) + 0.38 * smoothstep(float3(0.6), float3(7.0), a)) * float3(1.0, 0.72, 0.52);
}

float3 prism(float k) {
    return clamp(float3(1.25 - abs(k + 1.0) * 1.05 + 0.3 * smoothstep(0.5, 1.0, k), 1.15 - abs(k) * 1.25, 1.2 - abs(k - 0.8) * 1.1), 0.0, 1.0);
}

half4 main(float2 p) {
    float d = body(p);
    if (d > 1.0) return half4(0.0);
    float2 slope = float2(
        body(p + float2(1.0, 0.0)) - body(p - float2(1.0, 0.0)),
        body(p + float2(0.0, 1.0)) - body(p - float2(0.0, 1.0)));
    float2 normal = slope / max(length(slope), 0.0001);
    float depth = max(-d, 0.0) / unit;
    float under = smoothstep(-0.15, 0.85, normal.y);

    // Thick glass: whatever is behind is drawn inwards along the rim, its colours a little apart.
    float rim = mix(34.0, 16.0, spread);
    float edge = clamp(1.0 - depth / rim, 0.0, 1.0);
    float curve = 1.0 - sqrt(max(1.0 - edge * edge, 0.0));
    float2 shift = normal * curve * rim * 1.5 * unit * smoothstep(0.2, 1.0, grown);
    float4 behind = float4(backdrop.eval(p - shift));
    if (curve > 0.02) {
        behind.r = float(backdrop.eval(p - shift * 0.95).r);
        behind.b = float(backdrop.eval(p - shift * 1.05).b);
    }
    float3 rgb = behind.rgb * mix(0.92, 0.84, bright) + float3(0.03) * (1.0 - spread);
    float a = behind.a;

    // The island's black fills the drop down to its line and thins out below it. Spread out into a card it is an
    // even dark film, solid only up at the camera.
    float y = (p.y - line) / unit;
    float x = (p.x - middle.x) / (reach.x * 1.02);
    float drop = y < 0.0 ? mix(0.45, 1.0, 1.0 - smoothstep(-22.0, 0.0, y)) : 0.45 * (1.0 - smoothstep(3.0, 44.0, y));
    float rise = smoothstep(-38.0, 0.0, y);
    drop *= mix(0.12, 1.0, smoothstep(0.0, mix(3.5, 24.0, rise * rise), depth));
    drop = mix(1.0, drop, smoothstep(0.7, 1.0, grown));
    float down = (p.y - island.y - island.w) / unit;
    float card = mix(1.0, cover, smoothstep(4.0, 54.0, down));
    float ink = mix(drop, card, spread);
    rgb = mix(rgb, float3(0.052, 0.052, 0.058) * grown * mix(1.0, 0.75, spread), ink);
    a = mix(a, 1.0, ink);

    // The surface of the ink catches the light, and throws some of it into the foot of the drop.
    float env = bell(x);
    float arc = 5.0 + 15.0 * env;
    float glass = 1.0 - spread;
    float lit = smoothstep(-1.0, 2.0, y) * (1.0 - smoothstep(arc - 3.0, arc + 0.5, y)) * (0.05 + 0.12 * strands.w) * wake * glass;
    rgb = mix(rgb, float3(0.95, 0.95, 0.97), lit);
    a = mix(a, 1.0, lit);
    float foot = clamp((y - 4.0) / max(reach.y / unit * 0.92 - 4.0, 1.0), 0.0, 1.0);
    rgb += float3(smoothstep(0.0, 1.0, foot) * exp(-square(x / 0.62)) * (0.20 + 0.06 * strands.w) * wake * glass);

    // The voice: three bands, each between a wave and its mirror, white where they cross and split into colours
    // along their edges. While Siri thinks they gather in the middle.
    float gather = mix(1.0, 1.9, think);
    float at = x * gather;
    float open = wake * 1.15;
    float taper = pow(bell(at), 0.6) * (1.0 - smoothstep(open - 0.3, open, abs(x))) * wake * smoothstep(0.0, 5.0, depth);
    if (taper > 0.001 && abs(y) < strands.x + strands.y + strands.z + 30.0) {
        float3 tall = float3(strands.x * sin(2.827 * at + turns.x), strands.y * sin(4.084 * at + turns.y), strands.z * sin(5.498 * at + turns.z)) * bell(at);
        float3 lean = float3(0.55 * tall.y, 0.50 * tall.z, 0.45 * tall.x);
        float3 outside = max(abs(float3(y) - lean) - abs(tall), float3(0.0)) / (6.0 + 4.0 * strands.w);
        float halo = (exp(-outside.x) + exp(-outside.y) + exp(-outside.z)) / 3.0 * (0.08 + 0.20 * strands.w) * taper;
        rgb += halo * mix(float3(0.50, 0.46, 0.82), float3(0.95, 0.88, 0.95), smoothstep(-9.0, 5.0, y));
        float apart = (2.6 + 2.0 * strands.w) * sin(1.35 * x + turns.w) * mix(1.0, 1.4 + 0.5 * sin(time * 3.1), think);
        float3 beam = float3(0.0);
        float3 sum = float3(0.0);
        for (int i = 0; i < 7; i++) {
            float k = float(i) / 3.0 - 1.0;
            float3 l = lobes(y + k * apart, tall, lean, 1.1 + 0.35 * strands.w);
            float3 w = prism(k);
            beam += (l.x * float3(1.00, 0.52, 0.62) + l.y * float3(0.44, 0.64, 1.00) + l.z * float3(0.86, 0.66, 1.00)) * w;
            sum += w;
        }
        beam = beam / sum * mix(1.0, 1.08 + 0.22 * sin(time * 4.2), think);
        rgb += (float3(1.0) - exp(-beam * (1.8 + 0.6 * strands.w))) * taper;
    }

    // Over something bright the rim is shaded, or clear glass would have no outline there.
    float shade = bright * 0.3 * exp(-depth / 5.5) * (0.35 + 0.65 * under) * grown * glass;
    rgb *= 1.0 - shade;
    a = mix(a, 1.0, shade);

    // Light runs round the inside of the rim, brightest underneath. While Siri thinks a coloured gleam circles it.
    float band = exp(-depth / 3.4) * 0.75 * under * glass * smoothstep(0.55, 1.0, grown);
    rgb = mix(rgb, float3(1.0), band);
    a = mix(a, 1.0, band);
    float hair = exp(-square(depth / 0.55));
    rgb += float3(hair * mix(0.22 + 0.5 * under, 0.14 + 0.16 * under, spread) * grown);
    float facing = dot(normal, float2(-0.529, -0.849));
    float glint = exp(-square(depth / 1.1)) * (square(max(facing, 0.0)) + 0.45 * pow(max(-facing, 0.0), 3.0));
    rgb += float3((glint * mix(0.42, 0.3, spread) + exp(-depth / 7.0) * 0.07 * glass) * grown);
    if (think > 0.001) {
        float2 aim = float2(cos(time * 3.6), sin(time * 3.6));
        float2 out_ = (p - middle) / reach;
        float near = clamp(dot(out_ / max(length(out_), 0.001), aim), 0.0, 1.0);
        float tail = pow(near, 7.0);
        float3 tint = mix(float3(1.0, 0.55, 0.62), float3(0.50, 0.62, 1.0), 0.5 + 0.5 * sin(time * 1.7));
        rgb += mix(tint, float3(1.0), 0.45 * pow(near, 40.0)) * tail * (exp(-square(depth / 1.5)) * 1.1 + exp(-depth / 8.0) * 0.45) * think;
    }

    float whole = clamp(0.5 - d, 0.0, 1.0);
    rgb = clamp(rgb, 0.0, 1.0);
    a = max(a, max(rgb.r, max(rgb.g, rgb.b)));
    return half4(half3(rgb), half(a)) * half(whole);
}
"""

/** Everything the body of Siri looks like in one frame. Lengths are pixels. */
internal class DropLook(
    val island: Rect, val middle: Offset, val reach: Size, val corner: Float, val neck: Float, val spread: Float,
    val grown: Float, val unit: Float, val strands: FloatArray, val turns: FloatArray, val line: Float,
    val wake: Float, val think: Float, val time: Float, val cover: Float, val bright: Float
)

/** The compiled shader, or a simpler drawing on phones older than Android 13. */
internal class DropPainter {
    private val shader: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching { RuntimeShader(DROP_SOURCE) }.getOrNull()
    } else {
        null
    }
    val works: Boolean get() = shader != null

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun set(look: DropLook): RuntimeShader = (shader as RuntimeShader).apply {
        setFloatUniform("island", look.island.left, look.island.top, look.island.width, look.island.height)
        setFloatUniform("middle", look.middle.x, look.middle.y)
        setFloatUniform("reach", look.reach.width, look.reach.height)
        setFloatUniform("corner", look.corner)
        setFloatUniform("neck", look.neck)
        setFloatUniform("spread", look.spread)
        setFloatUniform("grown", look.grown)
        setFloatUniform("unit", look.unit)
        setFloatUniform("strands", look.strands[0], look.strands[1], look.strands[2], look.strands[3])
        setFloatUniform("turns", look.turns[0], look.turns[1], look.turns[2], look.turns[3])
        setFloatUniform("line", look.line)
        setFloatUniform("wake", look.wake)
        setFloatUniform("think", look.think)
        setFloatUniform("time", look.time)
        setFloatUniform("cover", look.cover)
        setFloatUniform("bright", look.bright)
    }

    /** For the recorded Home Screen: bends it in the drop, and softens it as the drop spreads into a card. */
    fun effect(look: DropLook): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || shader == null) return null
        val bend = AndroidRenderEffect.createRuntimeShaderEffect(set(look), "backdrop")
        val soft = look.spread.coerceIn(0f, 1f) * 20f * look.unit
        if (soft < 0.5f) return bend.asComposeRenderEffect()
        return AndroidRenderEffect.createChainEffect(
            bend, AndroidRenderEffect.createBlurEffect(soft, soft, Shader.TileMode.CLAMP)
        ).asComposeRenderEffect()
    }

    /** Over other apps, whose picture Android keeps to itself: the same glass with nothing in it to bend. */
    fun brush(look: DropLook): Brush? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || shader == null) return null
        val made = set(look)
        made.setInputShader("backdrop", BitmapShader(clear, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        return ShaderBrush(made)
    }

    fun DrawScope.plain(look: DropLook) {
        val corner = CornerRadius(minOf(look.corner, look.reach.height, look.reach.width))
        drawRoundRect(Color.Black, look.island.topLeft, look.island.size, CornerRadius(look.island.height / 2f))
        val at = Offset(look.middle.x - look.reach.width, look.middle.y - look.reach.height)
        val area = Size(look.reach.width * 2f, look.reach.height * 2f)
        drawRoundRect(Color.Black.copy(alpha = 1f - 0.1f * look.spread.coerceIn(0f, 1f)), at, area, corner)
        if (look.wake < 0.02f) return
        listOf(Color(0xFFFF7A9A), Color(0xFF6EA2FF), Color(0xFFD9A8FF)).forEachIndexed { strand, color ->
            val band = Path()
            fun height(step: Int): Float {
                val x = step / 30f - 1f
                val bell = (1f - x * x).coerceAtLeast(0f).pow(1.25f)
                return look.strands[strand] * look.unit * sin((0.9f + 0.4f * strand) * PI.toFloat() * x + look.turns[strand]) * bell
            }
            for (step in 0..60) {
                val x = at.x + area.width * step / 60f
                if (step == 0) band.moveTo(x, look.line) else band.lineTo(x, look.line + height(step))
            }
            for (step in 60 downTo 0) band.lineTo(at.x + area.width * step / 60f, look.line - height(step))
            band.close()
            drawPath(band, color.copy(alpha = 0.8f * look.wake.coerceIn(0f, 1f)), blendMode = BlendMode.Screen)
        }
    }

    private companion object {
        val clear: Bitmap by lazy { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }
    }
}

/** How the bands of light swing. They follow the voice at once and calm down slowly. */
internal class Swing {
    val turns = floatArrayOf(0.4f, 1.9f, 3.1f, 0.8f)
    val strands = FloatArray(4)
    var time = 0f
        private set
    var level = 0f
        private set
    private var last = 0L

    /** Moves on to [now], in nanoseconds, while the microphone hears [loud], from 0 to 1. */
    fun tick(now: Long, loud: Float) {
        val step = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        time += step
        // Quiet is not dead: the line breathes, so that it is plain that Siri is there.
        val wanted = maxOf(loud.coerceIn(0f, 1f), 0.05f + 0.04f * sin(time * 2.4f))
        val pace = if (wanted > level) 18f else 5.5f
        level += (wanted - level) * (1f - exp(-pace * step))
        val quick = 1f + 1.9f * level
        turns[0] += step * 1.7f * quick
        turns[1] -= step * 2.3f * quick
        turns[2] += step * 3.1f * quick
        turns[3] += step * 0.9f
        strands[0] = 2.8f + 11f * level
        strands[1] = 1.7f + 7f * level
        strands[2] = 1.1f + 5f * level
        strands[3] = level
    }

    fun rest() {
        last = 0L
    }
}

/** What the body is at any moment. [Card] is as tall as its words need. */
internal sealed interface Pose {
    data object Gone : Pose
    data object Drop : Pose
    data object Thinking : Pose
    data class Card(val height: Float, val listening: Boolean) : Pose
}

/** The body on its way from one [Pose] to the next, in points. Every spring picks up the speed of the one before it. */
internal class DropMotion(private val top: Float, private val card: Float) {
    val middle = Animatable(SEED_AT)
    val tall = Animatable(SEED_TALL)
    val wide = Animatable(SEED_WIDE)
    val spread = Animatable(0f)
    val grown = Animatable(0f)
    val wake = Animatable(0f)
    val think = Animatable(0f)

    val busy: Boolean get() = wake.value > 0.001f || think.value > 0.001f

    suspend fun take(pose: Pose) = coroutineScope {
        when (pose) {
            Pose.Drop -> {
                val fresh = grown.value < 0.5f && spread.value < 0.1f
                launch { middle.animateTo(top + TALL, hertz(2.3f, 0.78f)) }
                launch {
                    if (fresh) delay(30L)
                    tall.animateTo(TALL, hertz(2f, if (fresh) 0.62f else 0.8f))
                }
                launch {
                    if (fresh) delay(90L)
                    wide.animateTo(WIDE, hertz(1.7f, if (fresh) 0.6f else 0.8f))
                }
                launch { spread.animateTo(0f, tween(220)) }
                launch { grown.animateTo(1f, tween(400, easing = CubicBezierEasing(0.4f, 0f, 0.4f, 1f))) }
                launch { think.animateTo(0f, tween(260)) }
                launch {
                    if (fresh) delay(160L)
                    wake.animateTo(1f, tween(420))
                }
            }
            Pose.Thinking -> {
                // It draws itself together, and the light with it.
                launch { middle.animateTo(top + TALL * SMALL, iosFloat(0.36f, 0.82f)) }
                launch { tall.animateTo(TALL * SMALL, iosFloat(0.36f, 0.82f)) }
                launch { wide.animateTo(WIDE * SMALL, iosFloat(0.36f, 0.82f)) }
                launch { spread.animateTo(0f, tween(240)) }
                launch { grown.animateTo(1f, tween(200)) }
                launch { think.animateTo(1f, tween(320)) }
                launch { wake.animateTo(1f, tween(260)) }
            }
            is Pose.Card -> {
                val still = spread.value > 0.9f
                val half = pose.height / 2f
                launch { middle.animateTo(top + half, iosFloat(if (still) 0.34f else 0.44f, if (still) 0.95f else 0.8f)) }
                launch { tall.animateTo(half, iosFloat(if (still) 0.34f else 0.44f, if (still) 0.95f else 0.8f)) }
                launch { wide.animateTo(card / 2f, iosFloat(0.38f, 0.86f)) }
                launch { spread.animateTo(1f, iosFloat(0.34f, 1f)) }
                launch { grown.animateTo(1f, tween(200)) }
                launch { think.animateTo(0f, tween(200)) }
                launch { wake.animateTo(if (pose.listening) 1f else 0f, tween(if (pose.listening) 380 else 220)) }
            }
            Pose.Gone -> {
                // A breath outwards, then the island swallows it. The light goes out first.
                val pull = CubicBezierEasing(0.5f, -0.22f, 0.7f, 0.75f)
                launch { wake.animateTo(0f, tween(200)) }
                launch { think.animateTo(0f, tween(200)) }
                launch { spread.animateTo(0f, tween(250)) }
                launch { tall.animateTo(SEED_TALL, tween(LEAVES, easing = pull)) }
                launch { wide.animateTo(SEED_WIDE, tween(LEAVES, easing = pull)) }
                launch { middle.animateTo(SEED_AT, tween(LEAVES, easing = pull)) }
                launch {
                    delay(90L)
                    grown.animateTo(0f, tween(LEAVES - 90))
                }
            }
        }
    }

    companion object {
        /** Half of the drop's measured size. */
        const val WIDE = 85f
        const val TALL = 63f
        private const val SMALL = 0.86f
        private const val SEED_WIDE = 16f
        private const val SEED_TALL = 12f
        private const val SEED_AT = 20f
        private const val LEAVES = 380

        private fun hertz(rate: Float, damping: Float) =
            spring<Float>(damping, (2f * PI.toFloat() * rate).pow(2), 0.01f)
    }
}
