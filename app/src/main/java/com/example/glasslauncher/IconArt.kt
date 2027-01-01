package com.example.glasslauncher

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private fun alpha(c: Int) = c ushr 24

/** Points a hair inside iOS's outline of an icon, from -0.5 to 0.5. */
private val outline: List<Pair<Float, Float>> by lazy {
    continuousPoints(1f, 1f, Ios.ICON_CORNER)!!.flatten().map { (x, y) -> (x - 0.5f) * 0.985f to (y - 0.5f) * 0.985f }
}

/**
 * Whether an icon arrives already cut to One UI's own shape, which is rounder than an iOS icon: solid at
 * the middle of its sides, but open a tenth of the way in from its corners, where an iOS icon is solid.
 */
fun cutByOneUi(pixels: IntArray, size: Int): Boolean {
    fun solid(x: Float, y: Float) = alpha(pixels[(y * (size - 1)).roundToInt() * size + (x * (size - 1)).roundToInt()]) > 128
    fun corners(at: Float, wanted: Boolean) =
        listOf(at to at, 1f - at to at, at to 1f - at, 1f - at to 1f - at).all { (x, y) -> solid(x, y) == wanted }
    val sides = listOf(0.5f to 0.04f, 0.5f to 0.96f, 0.04f to 0.5f, 0.96f to 0.5f).all { (x, y) -> solid(x, y) }
    return sides && corners(0.098f, false) && corners(0.16f, true)
}

/**
 * How thick a line of one colour runs all the way round the edge of an old icon, in parts of its size, or 0. A round icon with a white line around it would
 * keep pieces of that line in the corners of its new square. [edge] gives the distance from the middle to the outline in a direction.
 */
private fun lineAround(pixels: IntArray, size: Int, midX: Float, midY: Float, edge: (Float, Float) -> Float): Float {
    fun colour(x: Float, y: Float) = pixels[y.roundToInt().coerceIn(0, size - 1) * size + x.roundToInt().coerceIn(0, size - 1)]
    fun off(a: Int, b: Int) = maxOf(abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)), abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)), abs((a and 0xFF) - (b and 0xFF)))
    val ways = (0 until 72).map { val turn = it * Math.PI / 36; kotlin.math.cos(turn).toFloat() to kotlin.math.sin(turn).toFloat() }
    val far = ways.map { (x, y) -> edge(x, y) }
    // The colour of the line, a little inside the outline, where nothing of what lies outside is left in it.
    val outer = ways.mapIndexed { i, (x, y) -> colour(midX + x * (far[i] - size * 0.0095f), midY + y * (far[i] - size * 0.0095f)) }
    val usual = listOf(16, 8, 0).map { s -> outer.map { it shr s and 0xFF }.sorted()[36] }.let { (a, b, c) -> (a shl 16) or (b shl 8) or c }
    if (outer.count { off(it, usual) < 40 } < 60) return 0f
    val deep = ways.mapIndexed { i, (x, y) ->
        var at = size * 0.0095f
        while (at < size * 0.11f && off(colour(midX + x * (far[i] - at), midY + y * (far[i] - at)), usual) < 60) at += 0.5f
        at / size
    }.sorted()
    // Where most of it is as deep as one may look, this is no line but the ground of the icon.
    return if (deep[50] > 0.1f) 0f else (deep[60] + 0.014f).coerceAtMost(0.11f)
}

/**
 * Turns any artwork into a full square, ready for the one shared icon mask, so no icon shows a corner or
 * frame of its own. Artwork with a body (a circle, a squircle, a rounded square) is enlarged to the edges
 * and its rim colours are carried on into the corners. A bare logo is set on a white tile, as on iOS, or
 * on a dark one if it is itself white.
 */
fun squareOff(pixels: IntArray, size: Int, drawn: Boolean = false): IntArray {
    if (pixels.all { alpha(it) >= 250 }) return pixels
    var left = size
    var top = size
    var right = -1
    var bottom = -1
    var solid = 0
    var light = 0L
    for (y in 0 until size) for (x in 0 until size) {
        val c = pixels[y * size + x]
        if (alpha(c) < 128) continue
        solid++
        light += (c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)
        if (x < left) left = x
        if (x > right) right = x
        if (y < top) top = y
        if (y > bottom) bottom = y
    }
    // Clear, frosted themes are nearly transparent on purpose.
    if (solid < size * size / 50) return pixels
    val w = right - left + 1
    val h = bottom - top + 1
    val body = solid > 0.76f * w * h && abs(w - h) < 0.08f * maxOf(w, h) && w > size * 0.4f

    fun blend(x: Float, y: Float): Int {
        val x0 = x.toInt().coerceIn(0, size - 1)
        val y0 = y.toInt().coerceIn(0, size - 1)
        val x1 = (x0 + 1).coerceAtMost(size - 1)
        val y1 = (y0 + 1).coerceAtMost(size - 1)
        val fx = (x - x0).coerceIn(0f, 1f)
        val fy = (y - y0).coerceIn(0f, 1f)
        val four = intArrayOf(pixels[y0 * size + x0], pixels[y0 * size + x1], pixels[y1 * size + x0], pixels[y1 * size + x1])
        val share = floatArrayOf((1 - fx) * (1 - fy), fx * (1 - fy), (1 - fx) * fy, fx * fy)
        // Weighted by opacity, so see-through neighbours do not darken an edge.
        var a = 0f
        var r = 0f
        var g = 0f
        var b = 0f
        for (i in 0..3) {
            val weight = share[i] * alpha(four[i])
            a += weight
            r += weight * (four[i] shr 16 and 0xFF)
            g += weight * (four[i] shr 8 and 0xFF)
            b += weight * (four[i] and 0xFF)
        }
        if (a < 0.5f) return 0
        return (a.roundToInt() shl 24) or ((r / a).roundToInt() shl 16) or ((g / a).roundToInt() shl 8) or (b / a).roundToInt()
    }

    val out = IntArray(size * size)
    val lined = if (!body || drawn) 0f else {
        val mx = (left + right) / 2f
        val my = (top + bottom) / 2f
        lineAround(pixels, size, mx, my) { x, y ->
            var far = maxOf(w, h) * 0.72f
            while (far > 1f) {
                val px = (mx + x * far).roundToInt()
                val py = (my + y * far).roundToInt()
                if (px in 0 until size && py in 0 until size && alpha(pixels[py * size + px]) >= 250) break
                far -= 0.5f
            }
            far
        }
    }
    if (body && !drawn && lined == 0f) {
        // Colours at its rim that differ from place to place cannot be carried on into the corners without being seen. Such a picture is enlarged a little instead.
        val filled = IntArray(size * size) { i -> blend(left + (i % size) * (w - 1f) / (size - 1f), top + (i / size) * (h - 1f) / (size - 1f)) }
        val rim = outline.map { (x, y) -> Triple(x * 0.9f, y * 0.9f, filled[((y * 0.9f + 0.5f) * (size - 1)).roundToInt() * size + ((x * 0.9f + 0.5f) * (size - 1)).roundToInt()]) }
        if (groundOf(rim) == null) return squareOff(grown(filled, size, growthOf(filled, size, outline)), size, drawn = true)
    }
    if (body) {
        // An icon that already reaches its edges is not resampled, so it stays sharp.
        val fills = left <= 1 && top <= 1 && right >= size - 2 && bottom >= size - 2
        val rim = size * maxOf(0.03f, lined)
        val midX = (left + right) / 2f
        val midY = (top + bottom) / 2f
        for (y in 0 until size) for (x in 0 until size) {
            val sx = if (fills) x.toFloat() else left + x * (w - 1f) / (size - 1f)
            val sy = if (fills) y.toFloat() else top + y * (h - 1f) / (size - 1f)
            var c = if (fills) pixels[y * size + x] else blend(sx, sy)
            val far = hypot(midX - sx, midY - sy).coerceAtLeast(1f)
            val dx = (midX - sx) / far
            val dy = (midY - sy) / far
            // Old outlines often carry a thin highlight or shadow, which would show as a ring: it goes too.
            val beyondX = (sx - dx * rim).roundToInt()
            val beyondY = (sy - dy * rim).roundToInt()
            // Where a line has to go, whatever lies beyond the picture counts as outside, too.
            val nearRim = if (beyondX in 0 until size && beyondY in 0 until size) alpha(pixels[beyondY * size + beyondX]) < 250 else lined > 0f
            if (alpha(c) < 250 || nearRim) {
                // Walks in to the outline and past that rim.
                var step = 0f
                while (step < far && alpha(pixels[(sy + dy * step).roundToInt().coerceIn(0, size - 1) * size +
                        (sx + dx * step).roundToInt().coerceIn(0, size - 1)]) < 250) step += 1f
                step = (step + if (step > 0f) rim * 1.3f else rim).coerceAtMost(far)
                c = blend(sx + dx * step, sy + dy * step)
            }
            out[y * size + x] = c or (0xFF shl 24)
        }
        return out
    }
    val tile = if (light / (solid * 3L) > 225L) 0x1C1C1E else 0xFFFFFF
    val scale = maxOf(w, h) / (size * 0.72f)
    for (y in 0 until size) for (x in 0 until size) {
        val sx = (left + right) / 2f + (x - (size - 1) / 2f) * scale
        val sy = (top + bottom) / 2f + (y - (size - 1) / 2f) * scale
        val c = if (sx < 0f || sy < 0f || sx > size - 1f || sy > size - 1f) 0 else blend(sx, sy)
        val a = alpha(c)
        fun mix(shift: Int) = ((c shr shift and 0xFF) * a + (tile shr shift and 0xFF) * (255 - a)) / 255
        out[y * size + x] = (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }
    return out
}
