package com.example.glasslauncher

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Asked for by Control Center: the flashlight goes on, and its panel opens in the island with it. */
internal object IslandTorch {
    var wanted by mutableStateOf(false)
}

/**
 * The light of iOS 27's flashlight: a wide cone from the lens, blue inside, whose sides split into colours, and the
 * ball of light it comes out of when the panel opens. `lens` is where the light begins, `unit` one point, `power`
 * how strong the light is and `bloom` how much of it is still the ball. The torch stands 15 points below the lens.
 */
internal const val TORCH_SOURCE = """
uniform float2 lens;
uniform float unit;
uniform float power;
uniform float bloom;

float square(float x) { return x * x; }

half4 main(float2 p) {
    float2 q = (p - lens) / unit;
    float r = max(length(q), 0.001);
    float angle = acos(clamp(-q.y / r, -1.0, 1.0));

    // Red leaves the cone at a wider angle than blue, which is what colours its two sides.
    float soft = 0.13 + 0.5 * exp(-r / 9.0);
    float3 edge = float3(0.955, 0.875, 0.80);
    float3 cone = float3(1.0) - smoothstep(edge - float3(soft), edge + float3(soft), float3(angle));
    float far = 1.0 - smoothstep(14.0, 110.0, r);
    // The middle is a little darker than the sides.
    float side = 0.8 + 0.2 * smoothstep(0.1, 0.72, angle);
    float3 light = cone * mix(float3(0.40, 0.42, 0.98), float3(0.84, 0.82, 1.0), exp(-r / 24.0)) * far * side;
    float fringe = exp(-square((angle - 0.95) / 0.15)) * smoothstep(12.0, 46.0, r) * (1.0 - smoothstep(62.0, 104.0, r));
    light += float3(0.56, 0.30, 0.18) * fringe * 0.34;
    float inner = exp(-square((angle - 0.70) / 0.10)) * smoothstep(10.0, 42.0, r) * (1.0 - smoothstep(56.0, 96.0, r));
    light += float3(0.10, 0.34, 0.50) * inner * 0.34;
    float3 rgb = light * (1.0 - 0.85 * bloom) * mix(0.42, 1.0, power);

    // The light in the air around it, and the lamp itself.
    rgb += float3(0.24, 0.23, 0.62) * exp(-square(r / 88.0)) * (0.56 + 0.5 * bloom) * mix(0.5, 1.0, power);
    rgb += float3(0.93, 0.88, 1.0) * exp(-square(length(q * float2(1.0, 0.72)) / 9.5)) * (1.0 - bloom) * power;

    // The ball of light runs down into the torch and is drawn in by it.
    float2 ball = q - float2(0.0, 11.0 - 6.0 * bloom);
    float round_ = length(ball * float2(1.0, 0.9)) - mix(7.0, 25.0, bloom);
    float reach = 27.0 * (1.0 - bloom) + 2.0;
    float2 grip = abs(q - float2(0.0, 16.0 + reach)) - float2(6.6, reach);
    float stem = length(max(grip, float2(0.0))) + min(max(grip.x, grip.y), 0.0) - 2.0;
    float h = max(16.0 - abs(round_ - stem), 0.0) / 16.0;
    float shape = min(round_, stem) - h * h * 4.0;
    float white = (1.0 - smoothstep(-3.0, 2.5, shape)) + 0.55 * exp(-max(shape, 0.0) / 13.0);
    rgb = mix(rgb, float3(1.0, 0.97, 1.0), clamp(white, 0.0, 1.0) * smoothstep(0.0, 0.35, bloom));
    rgb = clamp(rgb, 0.0, 1.0);
    return half4(half3(rgb), half(max(rgb.r, max(rgb.g, rgb.b))));
}
"""

/** The compiled light, or null on phones older than Android 13. */
private class TorchLight {
    private val shader: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching { RuntimeShader(TORCH_SOURCE) }.getOrNull()
    } else {
        null
    }

    fun brush(lens: Offset, unit: Float, power: Float, bloom: Float): Brush? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || shader == null) return null
        return ShaderBrush(set(lens, unit, power, bloom))
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun set(lens: Offset, unit: Float, power: Float, bloom: Float): RuntimeShader = (shader as RuntimeShader).apply {
        setFloatUniform("lens", lens.x, lens.y)
        setFloatUniform("unit", unit)
        setFloatUniform("power", power)
        setFloatUniform("bloom", bloom)
    }
}

/** What a pull on the panel sets: the strength of the lamp, from 1 up to [levels], or 0 for off. */
fun lampLevel(share: Float, levels: Int): Int = if (share <= 0.03f) 0 else ceil(share.coerceAtMost(1f) * levels - 0.001f).toInt().coerceIn(1, levels)

/** Half the width of the arc whose top stands [high] points above the lens, as measured at four strengths. */
fun arcHalf(high: Float): Float = 8.8f + 0.56f * high

/**
 * The flashlight as iOS 27 shows it. A pull changes how strong it is, and all the way down switches it off; so does
 * a tap. The panel stays, dark, and the light can be switched on again in it.
 */
@Composable
internal fun TorchPanel(torch: Torch) {
    val now by rememberUpdatedState(torch)
    val light = remember { TorchLight() }
    // While a finger is on it the light follows the finger, not the few steps that the lamp has.
    var held by remember { mutableStateOf(false) }
    var pull by remember { mutableFloatStateOf(1f) }
    val share = when {
        held -> pull
        !torch.on -> 0f
        torch.levels > 1 -> torch.level / torch.levels.toFloat()
        else -> 1f
    }
    val shown = animateFloatAsState(share.coerceIn(0f, 1f), if (held) iosFloat(0.12f, 1f) else iosFloat(0.36f, 0.95f), label = "torch")
    val mark = animateFloatAsState(if (held && share < 0.96f) 1f else 0f, tween(200), label = "most")
    // The light begins as a ball that runs down into the lens. It has all but gone when the panel stands still.
    val bloom = remember { Animatable(if (torch.on) 1f else 0f) }
    LaunchedEffect(Unit) { bloom.animateTo(0f, tween(620, 190, FastOutSlowInEasing)) }
    Canvas(
        Modifier
            .size(pt(226f), pt(323f))
            .semantics { contentDescription = if (torch.on) "Flashlight on. Tap to turn off, slide to change its brightness" else "Flashlight off. Tap to turn on" }
            .pointerInput(Unit) { detectTapGestures { now.toggle() } }
            .pointerInput(Unit) {
                var sent = 0
                fun send(level: Int) {
                    if (level == sent) return
                    sent = level
                    // Setting a strength also switches the lamp on.
                    if (level == 0) {
                        if (now.on) now.toggle()
                    } else if (now.levels > 1) {
                        now.dim(level)
                    } else if (!now.on) {
                        now.toggle()
                    }
                }
                detectVerticalDragGestures(
                    onDragStart = {
                        pull = if (!now.on) 0f else if (now.levels > 1) now.level / now.levels.toFloat() else 1f
                        sent = lampLevel(pull, now.levels)
                        held = true
                    },
                    onDragEnd = { held = false }, onDragCancel = { held = false }
                ) { change, amount ->
                    change.consume()
                    pull = (pull - amount / (size.height * 0.38f)).coerceIn(0f, 1f)
                    send(lampLevel(pull, now.levels))
                }
            }
    ) {
        val u = size.width / 226f
        val lens = Offset(size.width / 2f, 205f * u)
        val power = shown.value.coerceIn(0f, 1f)
        val lit = (power * 9f).coerceAtMost(1f)
        val ball = bloom.value.coerceIn(0f, 1f)
        if (lit > 0.003f) {
            val glow = light.brush(lens, u, power, ball)
            if (glow != null) drawRect(glow, alpha = lit) else plainBeam(lens, u, power * lit)
        }
        val there = (1f - ball * 2.2f).coerceIn(0f, 1f)
        if (there > 0f) {
            // The arc lies flat over the lens when the light is off, and rises with its strength.
            val high = 10f + 90f * power
            val flat = 1f - lit
            val half = arcHalf(high) + (19f - arcHalf(high)) * flat
            val ends = (high - sqrt((high * high - half * half).coerceAtLeast(0f))).coerceAtMost(high) * lit
            if (mark.value > 0.01f) arch(lens, u, 100f, Color.White.copy(alpha = 0.85f * mark.value * there), dotted = true)
            bow(lens, u, high, half, ends, Color.White.copy(alpha = (0.45f + 0.5f * lit) * there))
            if (now.levels > 1 && lit > 0.05f) {
                val angle = 0.66f + 20f / high
                sunlet(lens + Offset(sin(angle), -cos(angle)) * ((high + 2f) * u), u, Color.White.copy(alpha = 0.9f * lit * there))
            }
        }
        lamp(lens + Offset(0f, 15f * u), u, power, lit, (1f - (ball - 0.12f) * 2.4f).coerceIn(0f, 1f))
    }
}

/** The arc at its real height, bent less and less as the light goes out. */
private fun DrawScope.bow(lens: Offset, u: Float, high: Float, half: Float, drop: Float, color: Color) {
    val top = lens.y - high * u
    val path = Path().apply {
        moveTo(lens.x - half * u, top + drop * u)
        // A curve through the top whose handles make it follow the circle closely.
        val lean = half * 0.56f
        cubicTo(lens.x - lean * u, top - drop * 0.02f * u, lens.x - half * 0.3f * u, top, lens.x, top)
        cubicTo(lens.x + half * 0.3f * u, top, lens.x + lean * u, top - drop * 0.02f * u, lens.x + half * u, top + drop * u)
    }
    drawPath(path, color, style = Stroke(1.5f * u, cap = StrokeCap.Round))
}

/** Where the light would end at its strongest. */
private fun DrawScope.arch(lens: Offset, u: Float, high: Float, color: Color, dotted: Boolean) {
    val half = Math.toDegrees(asin((arcHalf(high) / high).toDouble())).toFloat()
    drawArc(
        color, -90f - half, half * 2f, false, lens - Offset(high * u, high * u), Size(high * 2f * u, high * 2f * u),
        style = Stroke(1.5f * u, cap = StrokeCap.Round, pathEffect = if (dotted) PathEffect.dashPathEffect(floatArrayOf(0.1f, 4.6f * u)) else null)
    )
}

/** The small sun at the end of the arc. */
private fun DrawScope.sunlet(at: Offset, u: Float, color: Color) {
    drawCircle(color, 3.6f * u, at, style = Stroke(1.2f * u))
    repeat(8) { turn ->
        val angle = turn * Math.PI.toFloat() / 4f
        drawCircle(color, 0.85f * u, at + Offset(cos(angle), sin(angle)) * (7.2f * u))
    }
}

/** The torch itself, a little lighter along its edge. */
private fun DrawScope.lamp(top: Offset, u: Float, power: Float, lit: Float, alpha: Float) {
    if (alpha <= 0f) return
    val dark = Color(0xFF3B4168)
    val low = Color(0xFF7478D6)
    val fill = lerp(dark, lerp(low, Color(0xFFF4ECFF), (power * 1.15f - 0.15f).coerceIn(0f, 1f)), lit)
    val rim = lerp(Color(0xFF6E779B), Color.White, lit)
    if (lit > 0f) {
        val middle = top + Offset(0f, 28f * u)
        drawCircle(
            Brush.radialGradient(listOf(Color(0xFF9A93FF).copy(alpha = 0.34f * lit * alpha), Color(0x009A93FF)), middle, 46f * u), 46f * u, middle
        )
    }
    val glass = Path().apply {
        addRoundRect(RoundRect(Rect(top.x - 14.3f * u, top.y, top.x + 14.3f * u, top.y + 7.4f * u), CornerRadius(2.6f * u)))
    }
    val body = Path().apply {
        moveTo(top.x - 13f * u, top.y + 11f * u)
        lineTo(top.x + 13f * u, top.y + 11f * u)
        cubicTo(top.x + 13f * u, top.y + 17f * u, top.x + 8.2f * u, top.y + 18f * u, top.x + 8.2f * u, top.y + 24f * u)
        lineTo(top.x + 8.2f * u, top.y + 56f * u)
        lineTo(top.x - 8.2f * u, top.y + 56f * u)
        lineTo(top.x - 8.2f * u, top.y + 24f * u)
        cubicTo(top.x - 8.2f * u, top.y + 18f * u, top.x - 13f * u, top.y + 17f * u, top.x - 13f * u, top.y + 11f * u)
        close()
    }
    listOf(glass, body).forEach { part ->
        drawPath(part, fill.copy(alpha = alpha))
        drawPath(part, rim.copy(alpha = alpha), style = Stroke(1.3f * u, join = StrokeJoin.Round))
    }
}

/** The cone without a shader: white over blue, fading before it reaches the arc. */
private fun DrawScope.plainBeam(lens: Offset, u: Float, power: Float) {
    val reach = 96f * u
    listOf(Triple(50f, 0.35f, Color(0xFFB06A3C)), Triple(46f, 0.6f, Color(0xFF6C78FF)), Triple(40f, 0.5f, Color(0xFFD8D4FF))).forEach { (half, strength, color) ->
        drawArc(
            Brush.radialGradient(
                0f to color.copy(alpha = strength * power), 0.5f to color.copy(alpha = strength * power * 0.55f), 1f to color.copy(alpha = 0f),
                center = lens, radius = reach
            ),
            -90f - half, half * 2f, true, lens - Offset(reach, reach), Size(reach * 2f, reach * 2f)
        )
    }
}
