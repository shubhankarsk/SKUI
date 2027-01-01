package com.example.glasslauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import kotlin.math.sin

/**
 * The owner's own earbuds, turning. It is a photo they took, cut out, and beside it a second picture that says how far every point of it is from the camera
 * (docs/EARBUDS_AND_SOUNDS.md). For every pixel the shader follows the line of sight through that relief, from the front to the back, until it meets the
 * surface, so what is near moves more than what is far, and hides it.
 *
 * A photo knows nothing of the back, so this turns by about twenty degrees to either side, not all the way round.
 *
 * All lengths are those of the photo, [BUDS_WIDE] by [BUDS_TALL], whatever its size in pixels. In [deep], red and green are the high and the low part of
 * the distance, and blue tells what a point is made of: 0 for plastic, a half for the clear lid, 1 for the metal of the stems. Those two catch a light that
 * stays where it is while they turn.
 */
internal const val BUDS_PHOTO_SOURCE = """
uniform float2 size;
uniform float2 way;
uniform float2 photoScale;
uniform float2 deepScale;
uniform float night;
uniform float fine;
uniform float dawn;
uniform shader photo;
uniform shader deep;

const float LOW = -340.0;
const float HIGH = 430.0;
const float EYE = 2600.0;

float3 toThing(float3 v) {
    float c = cos(way.x);
    float s = sin(way.x);
    float cp = cos(way.y);
    float sp = sin(way.y);
    float z = v.z * cp - v.y * sp;
    return float3(v.x * c - z * s, v.y * cp + v.z * sp, v.x * s + z * c);
}

float relief(float2 at) {
    float4 c = float4(deep.eval(at * deepScale));
    return LOW + (HIGH - LOW) * (c.r * 65280.0 + c.g * 255.0) / 65535.0;
}

float2 placeOf(float3 eye, float3 ray, float z) {
    float2 p = eye.xy + ray.xy * ((z - eye.z) / ray.z);
    return p * (EYE / (EYE - z)) + float2(500.0, 580.0);
}

half4 look(float2 at) {
    float3 eye = toThing(float3(0.0, 0.0, EYE));
    float3 ray = toThing(float3(at.x, at.y, -EYE));
    float step1 = (HIGH - LOW) / 30.0;
    float hit = LOW;
    float met = 0.0;
    for (int i = 0; i < 31; i++) {
        float z = HIGH - step1 * float(i);
        if (met < 0.5 && relief(placeOf(eye, ray, z)) >= z) {
            hit = z;
            met = 1.0;
        }
    }
    float behind = hit;
    float before = hit + step1;
    for (int i = 0; i < 5; i++) {
        float z = 0.5 * (behind + before);
        if (relief(placeOf(eye, ray, z)) >= z) behind = z; else before = z;
    }
    float2 p = placeOf(eye, ray, behind);
    float4 c = float4(photo.eval(p * photoScale));
    float kind = float4(deep.eval(p * deepScale)).b;

    float glass = smoothstep(0.25, 0.45, kind) * (1.0 - smoothstep(0.55, 0.75, kind)) * (1.0 - smoothstep(0.85, 0.98, c.a));
    float u = (p.x - 522.0 - (p.y - 148.0) * 0.24) / 170.0;
    float down = clamp((p.y - 148.0) / 587.0, 0.0, 1.0);
    float one = (u - 0.26 - 1.5 * way.x) / 0.13;
    float two = (u - 0.74 - 1.9 * way.x) / 0.07;
    float shine = glass * (0.46 * exp(-one * one) * (1.0 - 0.70 * down) + 0.24 * exp(-two * two) * (1.0 - 0.45 * down));

    float metal = smoothstep(0.70, 0.90, kind);
    float along = (dot(p - float2(500.0, 580.0), float2(0.86, -0.50)) + 40.0 - 620.0 * way.x) / 34.0;
    shine += metal * 0.30 * exp(-along * along);
    c = c * (1.0 - shine) + float4(shine);
    // The light goes over them once from the upper left as they come, as in a dark studio. Ahead of it only their edges can be made out.
    float ahead = dawn * 1.75 - (p.x / 1000.0 * 0.62 + p.y / 1160.0 * 0.38) - 0.12;
    float day = smoothstep(0.0, 0.42, ahead);
    float wave = (ahead - 0.10) / 0.09;
    float gleam = exp(-wave * wave) * (1.0 - smoothstep(0.8, 1.0, dawn));
    float3 seen = c.rgb * mix(0.07, 1.0 - 0.05 * night, day) + c.a * 0.30 * gleam;
    return half4(float4(min(seen, float3(c.a)), c.a));
}

half4 main(float2 place) {
    float grain = 1160.0 / size.y;
    float2 at = (place - size * 0.5) * grain;
    float2 off = float2(-0.125, -0.375);
    half4 sum = half4(0.0);
    for (int i = 0; i < 4; i++) {
        if (i == 0 || fine > 0.5) sum += look(at + off * grain * fine);
        off = float2(-off.y, off.x);
    }
    return fine > 0.5 ? sum * 0.25 : sum;
}
"""

/** The size of the photo in its own units. */
internal const val BUDS_WIDE = 1000f
internal const val BUDS_TALL = 1160f

/** Which earbuds the photo is of. */
internal fun inPhoto(name: String): Boolean = LauncherState.prefs.budsArt == ART_PHOTO && !BudsFilm.there && name.contains("buds", ignoreCase = true)

/** How far they are turned at [angle] of the turning that never ends, which for a photo becomes one from side to side. */
internal fun swayAt(angle: Float): Float = 0.07f + 0.28f * sin(angle)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class PhotoPainter private constructor(photo: Bitmap, deep: Bitmap) {
    private val shader = RuntimeShader(BUDS_PHOTO_SOURCE).apply {
        setInputShader("photo", BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
        // Its numbers are no colours, so nothing may turn them into those of the screen.
        setInputBuffer("deep", BitmapShader(deep, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
        setFloatUniform("photoScale", photo.width / BUDS_WIDE, photo.height / BUDS_TALL)
        setFloatUniform("deepScale", deep.width / BUDS_WIDE, deep.height / BUDS_TALL)
    }

    /** [turn] and [lean] are angles. Without [fine] every pixel is looked up once instead of four times. */
    fun brush(size: Size, turn: Float, lean: Float, night: Boolean, fine: Boolean, dawn: Float = 1f): Brush = ShaderBrush(
        shader.apply {
            setFloatUniform("size", size.width, size.height)
            setFloatUniform("way", turn, lean)
            setFloatUniform("night", if (night) 1f else 0f)
            setFloatUniform("fine", if (fine) 1f else 0f)
            setFloatUniform("dawn", dawn)
        }
    )

    companion object {
        /** Reads both pictures, away from the screen, or null when the phone cannot. */
        fun load(context: Context): PhotoPainter? = runCatching {
            fun read(name: String): Bitmap = context.assets.open("buds/$name").use { BitmapFactory.decodeStream(it) }!!
            PhotoPainter(read("buds.webp"), read("depth.png"))
        }.getOrNull()
    }
}
