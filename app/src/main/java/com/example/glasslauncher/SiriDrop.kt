package com.example.glasslauncher

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Siri's body in iOS 27: a drop of black Liquid Glass that pours out of the Dynamic Island, listens with a band of
 * light, draws together into a black capsule to think, and spreads out into the answer. One shader draws all of it,
 * so that it is one body throughout. The capsule, the field and the card were measured on recordings of iOS 27.
 *
 * The settled size, 170 by 126 points, and the way the light is mixed follow SiriGlass by Haplo LLC (MIT licence,
 * see docs/THIRD_PARTY_NOTICES.md), whose author measured the drop on iOS 27. The ribbon of light, the light under an
 * answer and how fast it all moves were measured on recordings of iPadOS 27, see docs/IPAD_MOTION.md.
 *
 * Lengths are pixels of the screen, and [unit] is one point. `middle` and `reach` are the centre and half the size
 * of the body, `spread` how far it is from drop (0) to card (1), `strands` the height of each band of light and the
 * loudness, `turns` where each band is in its swing, `line` how far down the light lies, `foot` how many points of
 * clear glass a card ends in, `glow` the coloured light along its lower edge while it is being pulled open,
 * and `beam` the light along that edge while an answer is read out.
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
uniform float foot;
uniform float glow;
uniform float time;
uniform float bright;
uniform float beam;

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

float3 prism(float k) {
    return clamp(float3(1.25 - abs(k + 1.0) * 1.05 + 0.3 * smoothstep(0.5, 1.0, k), 1.15 - abs(k) * 1.25, 1.16 - abs(k - 0.62) * 1.15), 0.0, 1.0);
}

half4 main(float2 p) {
    float d = body(p);
    if (d > 1.0) {
        // Some of its light falls out on what lies below it.
        float far = d / unit;
        float shine = max(wake * (1.0 - spread) * (0.62 + 0.38 * strands.w), beam);
        if (shine < 0.01 || far > 44.0) return half4(0.0);
        float2 to = (p - middle) / reach;
        float down = to.y / max(length(to), 0.001);
        float out_ = exp(-far / 9.5) * smoothstep(0.1, 0.98, down) * mix(0.26, 0.2 * exp(-square(to.x / 0.6)), spread) * shine * (1.0 - smoothstep(30.0, 44.0, far));
        return half4(half3(out_), half(out_));
    }
    float2 slope = float2(
        body(p + float2(1.0, 0.0)) - body(p - float2(1.0, 0.0)),
        body(p + float2(0.0, 1.0)) - body(p - float2(0.0, 1.0)));
    float2 normal = slope / max(length(slope), 0.0001);
    float depth = max(-d, 0.0) / unit;
    float under = smoothstep(-0.15, 0.85, normal.y);

    // Thick glass: whatever is behind is drawn inwards along the rim, its colours a little apart.
    float rim = mix(21.0, 16.0, spread);
    float edge = clamp(1.0 - depth / rim, 0.0, 1.0);
    float curve = 1.0 - sqrt(max(1.0 - edge * edge, 0.0));
    // In the low foot of a field or a card there is no room for that: the edge of a widget behind it came out twice, as a thin ring, and words upside down.
    float low_ = smoothstep(0.0, 6.0, foot) * spread;
    float2 shift = normal * curve * rim * mix(mix(2.7, 1.5, spread), 0.35, low_) * unit * smoothstep(0.2, 1.0, grown);
    float4 behind = float4(backdrop.eval(p - shift));
    if (curve > 0.02) {
        behind.r = float(backdrop.eval(p - shift * 0.985).r);
        behind.b = float(backdrop.eval(p - shift * 1.015).b);
    }
    float3 rgb = behind.rgb * mix(mix(0.92, 0.84, bright), 1.0, spread) + float3(0.03) * (1.0 - spread);
    float a = behind.a;

    // The island's black fills the drop, jet black at the top and hardly lighter down to its line, and thins out below it. A card is solid black, which over
    // the last stretch dissolves into perfectly clear glass.
    float y = (p.y - line) / unit;
    float x = (p.x - middle.x) / (reach.x * 1.02);
    float drop = y < 0.0 ? mix(0.66, 1.0, 1.0 - smoothstep(-11.0, 0.0, y)) : 0.66 * (1.0 - smoothstep(0.0, 40.0, y));
    float rise = smoothstep(-15.0, 3.0, y);
    drop *= mix(0.12, 1.0, smoothstep(0.0, mix(3.5, 24.0, rise * rise), depth));
    drop = mix(1.0, drop, smoothstep(0.7, 1.0, grown));
    float height = (middle.y + reach.y - p.y) / unit;
    // Smoked glass: clear enough to see that something is behind it, dark enough not to read it.
    float frank = smoothstep(29.0, 34.0, foot);
    float card = foot < 0.5 ? 1.0 : mix(mix(0.5, 0.42, frank), 1.0, smoothstep(foot * 0.06, foot, height));
    float quiet = mix(1.0, mix(0.45, 1.0, frank), smoothstep(0.0, 6.0, foot) * spread);
    float ink = mix(drop, card, spread);
    float night = smoothstep(-52.0, -4.0, y);
    rgb = mix(rgb, mix(float3(0.004), float3(0.03, 0.03, 0.035), night) * grown * (1.0 - spread), ink);
    a = mix(a, 1.0, ink);

    // Some of the light gathers in the foot of the drop.
    float glass = 1.0 - spread;
    float low = clamp((y - 4.0) / max(reach.y / unit * 0.92 - 4.0, 1.0), 0.0, 1.0);
    rgb += float3(smoothstep(0.0, 1.0, low) * exp(-square(x / 0.62)) * (0.22 + 0.14 * strands.w) * wake * glass);

    // The voice is a ribbon of light stretched across the glass like silk: one swinging edge above the line, one below
    // it, and a fold running between them. Glass takes white apart, so each colour has its edges in a slightly different
    // place. Where all of them meet the ribbon is white, and only its edges are coloured, now one way and then the other.
    float open = wake * 1.15;
    float2 span = float2(strands.x * 1.25, strands.y * 1.2 + strands.z * 0.3) * mix(1.0, 0.62, spread);
    float shown = wake * (1.0 - smoothstep(open - 0.3, open, abs(x))) * smoothstep(0.0, 3.0, depth);
    if (shown > 0.001 && abs(y) < span.x + span.y + 60.0) {
        float swell = square(clamp(1.0 - x * x, 0.0, 1.0));
        float above = 0.55 + swell * span.x * (0.3 + 0.7 * (0.5 + 0.5 * sin(2.3 * x + turns.x)));
        float below = 0.55 + swell * span.y * (0.3 + 0.7 * (0.5 + 0.5 * sin(2.7 * x + turns.y)));
        float fold = mix(-above, below, 0.5 + 0.42 * sin(3.1 * x + turns.z));
        float apart = (0.7 + 3.9 * strands.w) * swell * sin(2.4 * x + turns.w) + 0.5 * sin(turns.w);
        float other = (0.7 + 3.9 * strands.w) * swell * sin(2.0 * x + turns.w * 0.8 + 2.2);
        float soft = 0.7 + 1.5 * strands.w * swell;
        float3 light = float3(0.0);
        float3 sum = float3(0.0);
        for (int i = 0; i < 9; i++) {
            float k = float(i) / 4.0 - 1.0;
            float up = y + k * apart;
            float dn = y + k * other;
            float inside = smoothstep(-soft, soft, up + above) * smoothstep(-soft, soft, below - dn);
            float far = y + k * 0.5 * (other - apart) - fold;
            float silk = (far < 0.0 ? 0.34 + 0.6 * smoothstep(-11.0, 0.0, far) : 0.62 - 0.26 * smoothstep(0.0, 9.0, far)) + 1.9 * exp(-square(far / 1.9));
            float3 w = prism(k);
            light += inside * silk * w;
            sum += w;
        }
        light = light / sum;
        float thick = 0.3 + 0.7 * smoothstep(0.0, 0.2, swell);
        rgb += (float3(1.0) - exp(-light * (2.5 - 1.05 * strands.w))) * shown * thick;
        a = mix(a, 1.0, clamp(light.g * 1.4 * shown * thick, 0.0, 1.0));
        // It lights up the black above it, and less of what is below, tinged like the edge that it falls from.
        float over = max(-above - y, 0.0);
        float beneath = max(y - below, 0.0);
        float upper = 1.0 - smoothstep(-1.5, 1.5, y);
        float lit = (exp(-over / (3.0 + 6.0 * strands.w)) * 0.24 + exp(-over / (8.0 + 9.0 * strands.w)) * 0.13) * upper + exp(-beneath / (3.0 + 7.0 * strands.w)) * 0.24 * (1.0 - upper);
        lit *= (0.4 + 0.6 * strands.w) * shown * smoothstep(0.02, 0.6, swell);
        float tinge = clamp(mix(-other, apart, upper) / 5.0, -1.0, 1.0) * 0.4;
        rgb += lit * (float3(1.0) + tinge * float3(-1.0, 0.1, 1.0));
        // Along the rim it runs up and down a little way, taken apart into its colours.
        float side = exp(-square(depth / 1.5)) * exp(-abs(y) / (10.0 + 26.0 * strands.w)) * smoothstep(0.55, 0.95, abs(x)) * (0.3 + 0.6 * strands.w) * glass;
        rgb += side * mix(float3(0.6, 0.88, 1.0), float3(1.0, 0.82, 0.6), smoothstep(-14.0, 14.0, y * (x < 0.0 ? 1.0 : -1.0) + apart * 3.0)) * wake;
    }

    // Under an answer the same light lies along the lower edge. It rises with the voice that reads the answer out.
    if (beam > 0.003 && spread > 0.3) {
        float lean = x - 0.16 * sin(turns.x * 0.6);
        float middle_ = exp(-square(lean / 0.6));
        float ends = 1.0 - smoothstep(0.6, 0.97, abs(x));
        float crest = 1.1 + 11.0 * strands.w * strands.w * middle_ * (0.6 + 0.4 * sin(1.7 * x + turns.y));
        float apart = (0.6 + 2.0 * strands.w) * sin(1.2 * x + turns.w);
        float3 light = float3(0.0);
        float3 sum = float3(0.0);
        for (int i = 0; i < 7; i++) {
            float k = float(i) / 3.0 - 1.0;
            float3 w = prism(k);
            light += smoothstep(-1.1, 1.1, crest - height + k * apart) * w;
            sum += w;
        }
        light = (float3(1.0) - exp(-light / sum * 2.6)) * ends * mix(0.75, 1.0, middle_);
        float up = max(height - crest, 0.0);
        float3 tint = float3(1.0) + 0.26 * sin(turns.w + 0.9 * x) * float3(-0.9, -0.05, 0.75);
        float3 mist = clamp(tint, 0.0, 1.4) * (0.34 * exp(-up / (4.0 + 7.0 * strands.w)) + 0.3 * exp(-up / (17.0 + 12.0 * strands.w))) * mix(0.3, 1.0, middle_) * ends;
        float shine = beam * (0.45 + 0.55 * strands.w) * smoothstep(0.3, 0.9, spread);
        rgb += (light + mist) * shine;
        a = mix(a, 1.0, clamp((light.g + mist.g) * shine, 0.0, 1.0));
    }

    // Over something bright the rim is shaded, or clear glass would have no outline there.
    float shade = bright * 0.3 * exp(-depth / 5.5) * (0.35 + 0.65 * under) * grown * glass;
    rgb *= 1.0 - shade;
    a = mix(a, 1.0, shade);

    // Light runs round the inside of the rim, brightest underneath.
    float band = exp(-depth / 3.4) * 0.75 * under * glass * smoothstep(0.55, 1.0, grown);
    rgb = mix(rgb, float3(1.0), band);
    a = mix(a, 1.0, band);
    float hair = exp(-square(depth / 0.55));
    rgb += float3(hair * mix(mix(0.13, 0.22, night) + 0.5 * under, 0.04 + 0.5 * under * under, spread) * grown * quiet);
    float facing = dot(normal, float2(-0.529, -0.849));
    float glint = exp(-square(depth / 1.1)) * (square(max(facing, 0.0)) + 0.45 * pow(max(-facing, 0.0), 3.0));
    rgb += float3((glint * mix(0.42, 0.3, spread) * quiet + exp(-depth / 7.0) * 0.07 * glass * mix(0.1, 1.0, night)) * grown);
    if (glow > 0.001) {
        // Pulled open, its lower edge lights up in all the colours of Siri.
        float3 rain = float3(0.5) + 0.5 * cos(6.2832 * (float3(0.42 * x + 0.06 * time) + float3(0.0, 0.67, 0.36)));
        float near = exp(-square(depth / 3.2)) + 0.62 * exp(-depth / 24.0);
        rgb += mix(rain, float3(1.0), 0.28 * exp(-square(depth / 2.0))) * near * smoothstep(0.1, 0.9, normal.y) * glow;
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
    val wake: Float, val foot: Float, val glow: Float, val time: Float, val bright: Float, val beam: Float = 0f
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
        setFloatUniform("foot", look.foot)
        setFloatUniform("glow", look.glow)
        setFloatUniform("time", look.time)
        setFloatUniform("bright", look.bright)
        setFloatUniform("beam", look.beam)
    }

    /** For the recorded Home Screen, which it bends in the glass. */
    fun effect(look: DropLook): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || shader == null) return null
        return AndroidRenderEffect.createRuntimeShaderEffect(set(look), "backdrop").asComposeRenderEffect()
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
        drawRoundRect(Color.Black, at, area, corner)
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

    /** The drop's own body, which follows the voice like jelly: a little late, a little too far, and back. */
    var body = 0f
        private set
    private var rate = 0f
    private val hearing = Hearing()
    private var last = 0L

    /** Moves on to [now], in nanoseconds, while the microphone hears [loud], from 0 to 1. */
    fun tick(now: Long, loud: Float) {
        val step = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        time += step
        // Quiet is not dead: the line breathes, so that it is plain that Siri is there.
        val wanted = maxOf(hearing.of(loud, step), 0.05f + 0.04f * sin(time * 2.4f))
        val pace = if (wanted > level) 34f else 7.5f
        level += (wanted - level) * (1f - exp(-pace * step))
        // In two halves, so that a dropped frame cannot make it jump.
        repeat(2) {
            rate += ((level - body) * JELLY * JELLY - rate * 2f * 0.42f * JELLY) * step / 2f
            body += rate * step / 2f
        }
        val quick = 1f + 2.4f * level
        turns[0] += step * 1.7f * quick
        turns[1] -= step * 2.3f * quick
        turns[2] += step * 3.1f * quick
        turns[3] += step * 0.9f
        strands[0] = 2.8f + 14f * level
        strands[1] = 1.7f + 10f * level
        strands[2] = 1.1f + 7.5f * level
        strands[3] = level
    }

    fun rest() {
        last = 0L
        body = level
        rate = 0f
    }

    private companion object {
        /** How fast the body swings, in radians a second: about three and a half times in one second. */
        const val JELLY = 22f
    }
}

/**
 * Makes the most of whatever voice there is. Phones and people differ in how loud they are, and a recognizer tells its
 * loudness on a scale of its own, so what counts is where a sound lies between this room's quiet and this voice's peaks.
 */
internal class Hearing {
    private var quiet = 0.12f
    private var peak = 0.5f

    /** From 0, the quiet of the room, to 1, as loud as this voice gets, for [loud] heard during the last [step] seconds. */
    fun of(loud: Float, step: Float): Float {
        val heard = loud.coerceIn(0f, 1f)
        quiet += (heard - quiet) * (1f - exp(-(if (heard < quiet) 6f else 0.12f) * step))
        peak = if (heard > peak) heard else peak + (maxOf(0.42f, quiet + 0.24f) - peak) * (1f - exp(-0.35f * step))
        val span = maxOf(peak - quiet, 0.2f)
        val share = ((heard - quiet - 0.03f) / span).coerceIn(0f, 1f)
        // Lifts the quiet half, where most of speech lies.
        return share * (1.6f - 0.6f * share)
    }
}

/** What the body is at any moment. [Card] is as tall as its words need, and ends in [Card.foot] points of clear glass. */
internal sealed interface Pose {
    data object Gone : Pose
    data object Drop : Pose
    data object Thinking : Pose
    data class Card(val height: Float, val foot: Float, val listening: Boolean = false, val field: Boolean = false) : Pose

    /** The whole of a screen [height] points tall, for the conversation. */
    data class Full(val height: Float) : Pose
}

/**
 * The body on its way from one [Pose] to the next, in points. Every spring picks up the speed of the one before it.
 * The drop begins at [top], everything flat at [rise], where the island is.
 */
internal class DropMotion(private val top: Float, private val rise: Float, private val card: Float) {
    val middle = Animatable(rise + SEED_AT)
    val tall = Animatable(SEED_TALL)
    val wide = Animatable(SEED_WIDE)
    val spread = Animatable(0f)
    val grown = Animatable(0f)
    val wake = Animatable(0f)
    val foot = Animatable(0f)
    val corner = Animatable(Ios.ISLAND_CORNER)

    val busy: Boolean get() = wake.value > 0.001f

    /** Where its lower edge is. */
    val end: Float get() = middle.value + tall.value

    /** Takes over the [points] by which a finger has pulled its lower edge down. */
    suspend fun absorb(points: Float) {
        middle.snapTo(middle.value + points / 2f)
        tall.snapTo(tall.value + points / 2f)
    }

    suspend fun take(pose: Pose) = coroutineScope {
        when (pose) {
            Pose.Drop -> {
                val fresh = grown.value < 0.5f && spread.value < 0.1f
                // On an iPad it lets go of the edge after 180 milliseconds and hangs still after 350, with its light on almost from the first.
                launch { middle.animateTo(top + TALL, iosFloat(0.34f, 0.86f)) }
                launch { tall.animateTo(TALL, iosFloat(0.36f, if (fresh) 0.74f else 0.86f)) }
                launch {
                    if (fresh) delay(40L)
                    wide.animateTo(WIDE, iosFloat(0.38f, if (fresh) 0.74f else 0.86f))
                }
                launch { spread.animateTo(0f, tween(200)) }
                launch { grown.animateTo(1f, tween(290, easing = CubicBezierEasing(0.4f, 0f, 0.4f, 1f))) }
                launch {
                    if (fresh) delay(70L)
                    wake.animateTo(1f, tween(300))
                }
            }
            Pose.Thinking -> {
                // It draws itself together into a black capsule, and its light into one bright point: see Thought.
                flat(CAPSULE_TALL, CAPSULE_WIDE, 24f, iosFloat(0.33f, 0.88f), Ios.ISLAND_CORNER)
                launch { wake.animateTo(0f, tween(110)) }
            }
            is Pose.Card -> {
                // The card is there before its words are. A change of its height, once it is open, is quicker.
                val still = spread.value > 0.95f && wide.value > card * 0.49f && wide.value < card * 0.51f
                when {
                    still -> flat(pose.height, card, pose.foot, iosFloat(0.34f, 0.95f), Ios.ISLAND_CORNER)
                    // The field of Search or Ask comes with a little more swing across than down.
                    pose.field -> flat(pose.height, card, pose.foot, Motion.fall(), Ios.ISLAND_CORNER, Motion.field())
                    else -> flat(pose.height, card, pose.foot, iosFloat(0.35f, 0.86f), Ios.ISLAND_CORNER)
                }
                launch { wake.animateTo(if (pose.listening) 1f else 0f, tween(if (pose.listening) 380 else 220)) }
            }
            is Pose.Full -> {
                // Its corners come to rest outside the screen.
                val spring = iosFloat(0.42f, 0.95f)
                launch { middle.animateTo(pose.height / 2f, spring) }
                launch { tall.animateTo(pose.height / 2f + 34f, spring) }
                launch { wide.animateTo(Ios.SCREEN / 2f + 34f, spring) }
                launch { corner.animateTo(62f, spring) }
                launch { foot.animateTo(0f, tween(160)) }
                launch { spread.animateTo(1f, tween(160)) }
                launch { grown.animateTo(1f, tween(160)) }
                launch { wake.animateTo(0f, tween(160)) }
            }
            Pose.Gone -> {
                // A breath outwards, then the island swallows it. The light goes out first.
                val pull = CubicBezierEasing(0.5f, -0.22f, 0.7f, 0.75f)
                val time = if (tall.value > 200f) LEAVES + 60 else LEAVES
                launch { wake.animateTo(0f, tween(200)) }
                launch { corner.animateTo(Ios.ISLAND_CORNER, tween(200)) }
                launch { foot.animateTo(0f, tween(time)) }
                launch { spread.animateTo(0f, tween(250, 60)) }
                launch { tall.animateTo(SEED_TALL, tween(time, easing = pull)) }
                launch { wide.animateTo(SEED_WIDE, tween(time, easing = pull)) }
                launch { middle.animateTo(rise + SEED_AT, tween(time, easing = pull)) }
                launch {
                    delay(90L)
                    grown.animateTo(0f, tween(time - 90))
                }
            }
        }
    }

    /** Any flat shape: it hangs from where the island is. */
    private fun CoroutineScope.flat(height: Float, width: Float, clear: Float, spring: AnimationSpec<Float>, round: Float, across: AnimationSpec<Float> = spring) {
        launch { middle.animateTo(rise + height / 2f, spring) }
        launch { tall.animateTo(height / 2f, spring) }
        launch { wide.animateTo(width / 2f, across) }
        launch { corner.animateTo(round, spring) }
        launch { foot.animateTo(clear, tween(240)) }
        launch { spread.animateTo(1f, tween(170)) }
        launch { grown.animateTo(1f, tween(200)) }
    }

    companion object {
        /** Half of the drop's measured size. */
        const val WIDE = 85f
        const val TALL = 63f

        /** The capsule it thinks in. */
        const val CAPSULE_WIDE = 260f
        const val CAPSULE_TALL = 65f
        private const val SEED_WIDE = 16f
        private const val SEED_TALL = 12f
        /** Inside the island, a little below its middle. */
        private const val SEED_AT = 17.6f
        private const val LEAVES = 380
    }
}
