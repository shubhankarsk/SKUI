package com.example.glasslauncher

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import kotlin.math.ceil
import kotlin.math.pow

/**
 * Digits of thick glass. Two small pictures say what their shape is: [mask] exactly, and [soft] out of focus, which rises from the edge of a stroke to its middle the way the
 * surface of a glass rod does. From that comes everything else: near its edges the glass shows the photo from further in, its body lightens what is behind it, and its rim
 * catches the light where it faces it, with a fainter glint on the far side, where the light leaves it again. All of it is one rectangle for the graphics chip, where the digits
 * took eight masks for every picture before.
 */
private const val CLOCK_SOURCE = """
uniform shader photo;
uniform shader crisp;
uniform shader mask;
uniform shader soft;
uniform float2 size;
uniform float2 offset;
uniform float scale;
uniform float2 crispOffset;
uniform float crispScale;
uniform float share;
uniform float pale;
uniform float margin;
uniform float maskScale;
uniform float softScale;
uniform float sharp;
uniform float dusk;
uniform float seen;
uniform float4 ink;
uniform float glass;
uniform float bend;
uniform float2 lamp;

float rise(float2 at) {
    return float4(soft.eval(at)).r;
}

half4 main(float2 position) {
    float cover = clamp((float4(mask.eval((position + float2(margin)) * maskScale)).r - 0.5) * sharp + 0.5, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0);
    float2 at = (position + float2(margin)) * softScale;
    float left = rise(at - float2(1.1, 0.0));
    float right = rise(at + float2(1.1, 0.0));
    float above = rise(at - float2(0.0, 1.1));
    float below = rise(at + float2(0.0, 1.1));
    float deep = (left + right + above + below) * 0.25;
    float2 slope = float2(right - left, below - above);
    float steep = length(slope);
    float2 inward = slope / max(steep, 0.001);
    float sure = clamp(steep * 3.5, 0.0, 1.0);
    float edge = clamp(1.0 - (deep - 0.42) / 0.5, 0.0, 1.0) * sure;

    float2 from = position + inward * bend * edge * edge;
    float3 color = float4(photo.eval((from - offset) / scale)).rgb;
    if (share > 0.0) color = mix(color, float4(crisp.eval((from - crispOffset) / crispScale)).rgb, share);
    color *= (1.0 - dusk) * seen;

    float facing = dot(-inward, lamp);
    float lit = max(facing, 0.0);
    float back = max(-facing, 0.0);
    // The thick part of the rim keeps some of the light to itself, and the body is a little lighter towards the lamp.
    color *= 1.0 - glass * 0.24 * edge * (1.0 - lit);
    float body = ink.a * (1.0 - 0.3 * glass * edge);
    color = mix(color, ink.rgb, body);
    // On a very bright photo nothing is light enough to be seen, and a little shade tells the glass from what it lies on.
    color *= 1.0 - pale * (0.1 + 0.4 * edge);
    float rim = smoothstep(0.34, 0.86, edge);
    float fine = smoothstep(0.7, 1.0, edge);
    float shine = glass * (1.0 - 0.6 * pale) * (rim * (0.4 * lit * sqrt(lit) + 0.17 * back * back) + fine * (0.14 + 0.3 * lit + 0.18 * back) + 0.05 * edge * edge);
    float a = cover * mix(clamp(body + shine, 0.0, 1.0), 1.0, seen);
    color = seen > 0.5 ? min(color + float3(shine), float3(1.0)) * cover : min(ink.rgb * (body + shine), float3(1.0)) * cover;
    return half4(half3(min(color, float3(a))), half(a));
}
"""

/** How much of the clock's own colour lies over its glass: none of the photo is left without glass, and nearly all of it with the most. */
internal fun clockBody(glass: Float, white: Boolean, light: Float): Float {
    val least = if (white) 0.16f - 0.05f * light else 0.2f
    return 1f - (1f - least) * glass.coerceIn(0f, 1f).pow(0.5f)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class ClockGlass {
    private val shader = RuntimeShader(CLOCK_SOURCE)
    private val nothing = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    private var photo: Bitmap? = null
    private var crisp: Bitmap? = null

    /** The two pictures of a shape. There are three of each, as Android may still be drawing with the last ones. */
    private class Shape(val mask: Bitmap, val soft: Bitmap)

    private var room = 0 to 0
    private var shapes = emptyArray<Shape?>()
    private var turn = 0
    private var traced: List<Any>? = null
    private val line = Path()
    private val matrix = Matrix()
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1 }

    /** Draws [path] small. [said] is what it looks like in words, and as long as that is the same, so is the picture. */
    private fun trace(path: Path, said: List<Any>, size: Size, sharp: Float, soft: Float, margin: Float) {
        // In steps, so that a clock that is being pulled taller does not want another picture each time.
        fun steps(pixels: Float) = (ceil(pixels / 48f) * 48f).toInt().coerceAtLeast(48)
        val wanted = steps((size.width + 2 * margin) * sharp) to steps((size.height + 2 * margin) * sharp)
        if (wanted != room) {
            room = wanted
            shapes = arrayOfNulls(3)
        }
        turn = (turn + 1) % shapes.size
        val (wide, high) = wanted
        val shape = shapes[turn] ?: Shape(
            Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(ceil(wide * soft / sharp).toInt() + 1, ceil(high * soft / sharp).toInt() + 1, Bitmap.Config.ARGB_8888)
        ).also { shapes[turn] = it }
        for ((picture, part) in listOf(shape.mask to sharp, shape.soft to soft)) {
            picture.eraseColor(0xFF000000.toInt())
            matrix.setTranslate(margin, margin)
            matrix.postScale(part, part)
            line.set(path)
            line.transform(matrix)
            Canvas(picture).drawPath(line, pen)
        }
        shader.setInputShader("mask", input(shape.mask))
        shader.setInputShader("soft", input(shape.soft))
        traced = said
    }

    private fun input(bitmap: Bitmap) = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }

    /**
     * [path] in glass, [thick] pixels being how far its rim reaches in. The [picture] behind it begins at [place] and is [cover] times as large, and a little darker by [shade].
     * [ink] lies over it as thick as its alpha says.
     */
    fun brush(
        path: Path, said: List<Any>, size: Size, thick: Float, picture: Bitmap?, place: Offset, cover: Float, shade: Float, ink: Color, glass: Float, refraction: Float,
        /** The photo itself, where it begins and how many times as large it is. The clearer the glass, the more of that is seen and not the one out of focus. */
        clear: Bitmap? = null, clearPlace: Offset = Offset.Zero, clearCover: Float = 1f, light: Float = 0f
    ): ShaderBrush {
        val soft = 1f / thick.coerceAtLeast(2f)
        // Half as fine as the screen is enough for an edge that is made sharp again.
        val sharp = (620f / (size.width + 2f)).coerceIn(0.3f, 1f).coerceAtLeast(soft)
        val margin = ceil(3f * thick)
        val now = said + listOf(size, thick)
        if (now != traced) trace(path, now, size, sharp, soft, margin)
        val wanted = picture ?: nothing
        if (photo !== wanted) {
            photo = wanted
            shader.setInputShader("photo", input(wanted))
        }
        val fine = clear ?: wanted
        if (crisp !== fine) {
            crisp = fine
            shader.setInputShader("crisp", input(fine))
        }
        shader.setFloatUniform("crispOffset", clearPlace.x, clearPlace.y)
        shader.setFloatUniform("crispScale", clearCover)
        shader.setFloatUniform("share", if (clear == null || picture == null) 0f else 0.85f * glass * glass)
        shader.setFloatUniform("pale", ((light - 0.62f) / 0.3f).coerceIn(0f, 1f))
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("offset", place.x, place.y)
        shader.setFloatUniform("scale", cover)
        shader.setFloatUniform("margin", margin)
        shader.setFloatUniform("maskScale", sharp)
        shader.setFloatUniform("softScale", soft)
        shader.setFloatUniform("sharp", 1f / sharp)
        shader.setFloatUniform("dusk", shade)
        shader.setFloatUniform("seen", if (picture == null) 0f else 1f)
        shader.setFloatUniform("ink", ink.red, ink.green, ink.blue, ink.alpha)
        shader.setFloatUniform("glass", glass)
        shader.setFloatUniform("bend", thick * 2.6f * refraction * glass)
        shader.setFloatUniform("lamp", GlassLight.direction.x, GlassLight.direction.y)
        return ShaderBrush(shader)
    }
}
