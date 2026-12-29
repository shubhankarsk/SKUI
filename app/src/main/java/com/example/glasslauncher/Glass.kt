package com.example.glasslauncher

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * A rounded-rectangle lens: near the rim the backdrop is sampled from further inside, which bends
 * it the way thick glass does. A soft light from the top left picks out the edge.
 */
private const val LENS_SOURCE = """
uniform shader backdrop;
uniform float2 size;
uniform float2 origin;
uniform float2 imageOffset;
uniform float imageScale;
uniform float radius;
uniform float rim;
uniform float bend;
uniform float4 tint;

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
    float2 screen = position + origin - normal * bend * edge * edge;
    float3 color = float3(backdrop.eval((screen - imageOffset) / imageScale).rgb);
    color = mix(color, tint.rgb, tint.a);
    float facing = dot(normal, float2(-0.5, -0.866));
    float light = max(facing, 0.0) + 0.45 * max(-facing, 0.0);
    color += float3(light * edge * edge * edge * 0.22);
    color = clamp(color, float3(0.0), float3(1.0));
    return half4(half3(color), half(1.0));
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class Lens {
    private val shader = RuntimeShader(LENS_SOURCE)
    private var source: Bitmap? = null

    fun brush(
        bitmap: Bitmap, width: Float, height: Float, origin: Offset,
        imageOffset: Offset, imageScale: Float, radius: Float, rim: Float, bend: Float, tint: Color
    ): Brush {
        if (source !== bitmap) {
            source = bitmap
            val input = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            input.filterMode = BitmapShader.FILTER_MODE_LINEAR
            shader.setInputShader("backdrop", input)
        }
        shader.setFloatUniform("size", width, height)
        shader.setFloatUniform("origin", origin.x, origin.y)
        shader.setFloatUniform("imageOffset", imageOffset.x, imageOffset.y)
        shader.setFloatUniform("imageScale", imageScale)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("rim", rim)
        shader.setFloatUniform("bend", bend)
        shader.setFloatUniform("tint", tint.red, tint.green, tint.blue, tint.alpha)
        return ShaderBrush(shader)
    }
}

/** Liquid Glass: blurred, refracted wallpaper when SKUI has one, a translucent sheen otherwise. */
@Composable
fun Modifier.glass(radius: Dp): Modifier {
    val prefs = LauncherState.prefs
    val backdrop = LauncherState.backdrop
    val shape = RoundedCornerShape(radius)
    var origin by remember { mutableStateOf(Offset.Zero) }
    var root by remember { mutableStateOf(IntSize.Zero) }
    // Falls back to plain blur if the phone is too old for shaders or rejects this one.
    val lens = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { Lens() }.getOrNull() else null
    }
    val base = if (prefs.darkGlassTint) Color(0xFF0B0E14) else Color.White
    val tint = base.copy(alpha = prefs.glassTint)

    return this
        .onGloballyPositioned {
            origin = it.positionInRoot()
            root = it.findRootCoordinates().size
        }
        .clip(shape)
        .drawBehind {
            if (backdrop == null || root.width == 0) {
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.12f))
                    )
                )
                drawRect(tint)
                return@drawBehind
            }
            // Same mapping as ContentScale.Crop, so the glass lines up with the wallpaper behind it.
            val scale = maxOf(root.width / backdrop.width.toFloat(), root.height / backdrop.height.toFloat())
            val imageOffset = Offset(
                (root.width - backdrop.width * scale) / 2f,
                (root.height - backdrop.height * scale) / 2f
            )
            if (lens != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                drawRect(
                    lens.brush(
                        bitmap = backdrop, width = size.width, height = size.height, origin = origin,
                        imageOffset = imageOffset, imageScale = scale,
                        radius = minOf(radius.toPx(), size.minDimension / 2f),
                        rim = minOf(22.dp.toPx(), size.minDimension / 2f),
                        bend = 60.dp.toPx() * prefs.refraction, tint = tint
                    )
                )
            } else {
                drawImage(
                    image = backdrop.asImageBitmap(),
                    dstOffset = IntOffset(
                        (imageOffset.x - origin.x).roundToInt(), (imageOffset.y - origin.y).roundToInt()
                    ),
                    dstSize = IntSize(
                        (backdrop.width * scale).roundToInt(), (backdrop.height * scale).roundToInt()
                    )
                )
                drawRect(tint)
            }
        }
        .border(
            width = 0.8.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.55f),
                    Color.White.copy(alpha = 0.08f),
                    Color.White.copy(alpha = 0.28f)
                )
            ),
            shape = shape
        )
}

@Composable
fun GlassCard(
    radius: Int,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier.glass(radius.dp), contentAlignment = contentAlignment, content = content)
}
