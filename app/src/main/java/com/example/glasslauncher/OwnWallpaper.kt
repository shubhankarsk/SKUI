package com.example.glasslauncher

import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * SKUI's own wallpaper: a low sun, or the moon, seen through a pane of fluted glass. It is worked out anew for each hour or colour and is nobody else's picture.
 * The first of its looks goes with the time of day, the last takes any colour.
 */
internal object OwnWallpaper {
    val looks = listOf("Dynamic", "Dawn", "Noon", "Dusk", "Night", "Color")
    const val DYNAMIC = 0
    const val COLOR = 5

    /** The sky from above to below, the sun in it, and how far down that stands. */
    internal class Light(val hour: Float, val high: Int, val middle: Int, val low: Int, val sun: Int, val at: Float)

    private val day = listOf(
        Light(0f, 0xFF050919.toInt(), 0xFF0D1737.toInt(), 0xFF1D2D57.toInt(), 0xFFC4D2FF.toInt(), 0.30f),
        Light(4f, 0xFF080D24.toInt(), 0xFF1B2050.toInt(), 0xFF3C3266.toInt(), 0xFFB9C3F5.toInt(), 0.52f),
        Light(6f, 0xFF1C2A5E.toInt(), 0xFF7A5488.toInt(), 0xFFEE9A7C.toInt(), 0xFFFFD2A6.toInt(), 0.64f),
        Light(8.5f, 0xFF2F6DB4.toInt(), 0xFF7FB3E0.toInt(), 0xFFF3D9B4.toInt(), 0xFFFFF1CF.toInt(), 0.44f),
        Light(12.5f, 0xFF1A62C2.toInt(), 0xFF4F9DEA.toInt(), 0xFFB6DDF8.toInt(), 0xFFFFFFFF.toInt(), 0.27f),
        Light(16.5f, 0xFF285A9E.toInt(), 0xFFC79A6C.toInt(), 0xFFF6C678.toInt(), 0xFFFFE7AE.toInt(), 0.44f),
        Light(18.7f, 0xFF271D5A.toInt(), 0xFFA03E76.toInt(), 0xFFF1734F.toInt(), 0xFFFFA966.toInt(), 0.62f),
        Light(20.5f, 0xFF0D1030.toInt(), 0xFF2C2159.toInt(), 0xFF53316B.toInt(), 0xFFD9CCFF.toInt(), 0.46f),
        Light(24f, 0xFF050919.toInt(), 0xFF0D1737.toInt(), 0xFF1D2D57.toInt(), 0xFFC4D2FF.toInt(), 0.30f)
    )

    /** How it looks at [hour], from 0 to 24, between the two times it is painted for. */
    fun at(hour: Float): Light {
        val h = hour.coerceIn(0f, 24f)
        val next = day.indexOfFirst { it.hour >= h }.coerceAtLeast(1)
        val a = day[next - 1]
        val b = day[next]
        val part = (h - a.hour) / (b.hour - a.hour)
        return Light(h, mixed(a.high, b.high, part), mixed(a.middle, b.middle, part), mixed(a.low, b.low, part), mixed(a.sun, b.sun, part), a.at + (b.at - a.at) * part)
    }

    /** The same picture in one colour, and what lies beside it. */
    fun of(hue: Int): Light = Light(
        0f, turned(hue, -0.03f, 1.05f, 0.34f), hue, mixed(turned(hue, 0.07f, 0.86f, 1.12f), LockDesign.WHITE, 0.22f), mixed(turned(hue, 0.04f, 0.6f, 1.2f), LockDesign.WHITE, 0.6f), 0.42f
    )

    fun light(look: Int, hue: Int, hour: Int): Light = when (look) {
        1 -> at(6.2f)
        2 -> at(12.5f)
        3 -> at(18.9f)
        4 -> at(23f)
        COLOR -> of(hue)
        else -> at(hour + 0.5f)
    }

    private const val FLUTES = 9f

    /** Paints it, [wide] by [high]. Each flute of the glass is a lens standing upright, which shows a slice of the sky that is wider than itself. */
    fun paint(wide: Int, high: Int, light: Light): IntArray {
        val out = IntArray(wide * high)
        val tall = high / wide.toFloat()
        // What does not change from row to row: where each column looks, and how much light its flute keeps.
        val looksAt = FloatArray(wide)
        val shade = FloatArray(wide)
        for (x in 0 until wide) {
            val cell = x / (wide - 1f) * FLUTES
            val middle = floor(cell.coerceAtMost(FLUTES - 0.001f)) + 0.5f
            val off = cell - middle
            looksAt[x] = (middle + off * (2.1f + 5.2f * off * off)) / FLUTES
            shade[x] = 1f - 0.13f * smooth(0.3f, 0.5f, -off) + 0.075f * smooth(0.28f, 0.44f, off) - 0.12f * smooth(0.455f, 0.5f, off)
        }
        val r = 0.3f
        IntStream.range(0, high).parallel().forEach { y ->
            val v = y / (high - 1f)
            val foot = 1f - 0.16f * smooth(0.8f, 1f, v)
            for (x in 0 until wide) {
                val u = looksAt[x]
                val sky = if (v < 0.52f) mixed(light.high, light.middle, smooth(0f, 0.52f, v)) else mixed(light.middle, light.low, smooth(0.52f, 0.92f, v))
                val dx = u - 0.5f
                val dy = (v - light.at) * tall
                val far = sqrt(dx * dx + dy * dy)
                val glow = exp(-(far / 0.46f) * (far / 0.46f)) * 0.52f
                val disc = 1f - smooth(r * 0.88f, r * 1.04f, far)
                // The sun is brighter above than below, where the haze takes some of it.
                val near = mixed(light.sun, light.low, 0.38f * smooth(-r, r, dy))
                out[y * wide + x] = lit(mixed(mixed(sky, light.sun, glow), near, disc * 0.94f), shade[x] * foot)
            }
        }
        return out
    }

    private fun lit(c: Int, by: Float): Int {
        fun part(shift: Int) = ((c shr shift and 255) * by).toInt().coerceIn(0, 255)
        return (255 shl 24) or (part(16) shl 16) or (part(8) shl 8) or part(0)
    }

    /** How far apart two colours are, for tests. */
    internal fun apart(a: Int, b: Int): Int = abs((a shr 16 and 255) - (b shr 16 and 255)) + abs((a shr 8 and 255) - (b shr 8 and 255)) + abs((a and 255) - (b and 255))
}
