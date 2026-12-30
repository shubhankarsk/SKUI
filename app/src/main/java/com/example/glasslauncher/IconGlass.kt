package com.example.glasslauncher

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Any app's icon as an iPhone would have it. Apple's icons are made of layers: a ground, which is a colour that gets a little darker toward its foot, and a
 * symbol of glass on it, which throws a soft shadow and catches the light along its upper edge. Android's newer icons come in two layers as well, and
 * from the older ones, which are a single picture, the symbol can be lifted off whenever its ground is plain. A picture that fills its whole tile stays
 * the picture it is, and only its tile becomes glass.
 *
 * Everything here works on plain pixels, a square of [IconLayers.size] on each side, so that it can be tested without a phone.
 */
internal class IconLayers(
    val size: Int,
    /** Opaque, and filling the square. */
    val ground: IntArray,
    /** What stands on it, with its own transparency. */
    val front: IntArray,
    /** The ground is one colour, or runs from one to another. */
    val plain: Boolean,
    /** What stands on it keeps clear of the edges, as a symbol or a word does. */
    val solo: Boolean
)

private const val R = 16
private const val G = 8
private const val B = 0

private fun part(c: Int, shift: Int) = c ushr shift and 0xFF
private fun clear(c: Int) = c ushr 24
private fun argb(a: Int, r: Int, g: Int, b: Int) = (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

internal fun toned(from: Int, to: Int, part: Float): Int {
    if (part <= 0f) return from
    fun one(shift: Int) = (part(from, shift) + (part(to, shift) - part(from, shift)) * min(part, 1f)).roundToInt()
    return argb(clear(from), one(R), one(G), one(B))
}

internal fun lumaOf(c: Int): Float = (0.3f * part(c, R) + 0.59f * part(c, G) + 0.11f * part(c, B)) / 255f
private fun vivid(c: Int): Float = (max(part(c, R), max(part(c, G), part(c, B))) - min(part(c, R), min(part(c, G), part(c, B)))) / 255f

/** A ground that is one colour, or runs evenly from one side to another: a colour in the middle, and how it changes across and down. */
internal class Ground(private val middle: FloatArray, private val across: FloatArray, private val down: FloatArray) {
    fun at(x: Float, y: Float): Int = argb(
        255, (middle[0] + across[0] * x + down[0] * y).roundToInt(), (middle[1] + across[1] * x + down[1] * y).roundToInt(), (middle[2] + across[2] * x + down[2] * y).roundToInt()
    )
}

/** The ground under the points [at], each as x, y from -0.5 to 0.5 with its colour, or null when they do not have one in common. */
internal fun groundOf(at: List<Triple<Float, Float, Int>>): Ground? {
    if (at.size < 12) return null
    val shifts = intArrayOf(R, G, B)
    val usual = shifts.map { s -> at.map { part(it.third, s) }.sorted()[at.size / 2] }
    // A symbol that reaches the rim somewhere is left out, but it must stay the exception.
    val same = at.filter { p -> shifts.indices.all { abs(part(p.third, shifts[it]) - usual[it]) < 74 } }
    if (same.size < at.size * 0.86f) return null
    val n = same.size.toFloat()
    val mx = same.sumOf { it.first.toDouble() }.toFloat() / n
    val my = same.sumOf { it.second.toDouble() }.toFloat() / n
    val xx = same.sumOf { ((it.first - mx) * (it.first - mx)).toDouble() }.toFloat().coerceAtLeast(1e-4f)
    val yy = same.sumOf { ((it.second - my) * (it.second - my)).toDouble() }.toFloat().coerceAtLeast(1e-4f)
    val middle = FloatArray(3)
    val across = FloatArray(3)
    val down = FloatArray(3)
    shifts.forEachIndexed { i, s ->
        val mean = same.sumOf { part(it.third, s).toDouble() }.toFloat() / n
        across[i] = same.sumOf { ((it.first - mx) * part(it.third, s)).toDouble() }.toFloat() / xx
        down[i] = same.sumOf { ((it.second - my) * part(it.third, s)).toDouble() }.toFloat() / yy
        middle[i] = mean - across[i] * mx - down[i] * my
    }
    val ground = Ground(middle, across, down)
    val off = same.map { p -> shifts.maxOf { s -> abs(part(ground.at(p.first, p.second), s) - part(p.third, s)) } }.sorted()
    return ground.takeIf { off[(off.size * 0.9f).toInt().coerceAtMost(off.size - 1)] < 17 }
}

private fun place(i: Int, size: Int) = (i + 0.5f) / size - 0.5f

/** Takes a finished, opaque picture apart, if there is a symbol on a plain ground to be found in it. */
internal fun layersOf(picture: IntArray, size: Int): IconLayers {
    val rim = ArrayList<Triple<Float, Float, Int>>()
    val inset = (size * 0.035f).roundToInt()
    val far = size - 1 - inset
    // The corners are left out, since those may have been filled in.
    for (step in 0 until 44) {
        val along = (size * (0.16f + 0.68f * step / 43f)).roundToInt()
        listOf(along to inset, along to far, inset to along, far to along).forEach { (x, y) -> rim.add(Triple(place(x, size), place(y, size), picture[y * size + x])) }
    }
    val ground = groundOf(rim) ?: return IconLayers(size, picture, IntArray(size * size), plain = false, solo = false)
    val front = IntArray(size * size)
    val under = IntArray(size * size)
    for (y in 0 until size) for (x in 0 until size) {
        val i = y * size + x
        val back = ground.at(place(x, size), place(y, size))
        under[i] = back
        val c = picture[i]
        val off = max(abs(part(c, R) - part(back, R)), max(abs(part(c, G) - part(back, G)), abs(part(c, B) - part(back, B))))
        val solid = ((off - 7f) / 27f).coerceIn(0f, 1f)
        if (solid <= 0f) continue
        // Its own colour without what shines through at a soft edge.
        fun own(s: Int) = (part(back, s) + (part(c, s) - part(back, s)) / solid).roundToInt()
        front[i] = argb((solid * 255f).roundToInt(), own(R), own(G), own(B))
    }
    return IconLayers(size, under, front, plain = true, solo = standsAlone(front, size))
}

/** The two layers of a newer icon. Where they are not used as they are meant, the picture they make together is taken apart instead. */
internal fun layersOf(back: IntArray, front: IntArray, size: Int): IconLayers {
    val covered = front.count { clear(it) > 200 } / (size * size).toFloat()
    val grid = ArrayList<Triple<Float, Float, Int>>()
    val step = size / 24
    for (y in step / 2 until size step step) for (x in step / 2 until size step step) back[y * size + x].let { if (clear(it) > 250) grid.add(Triple(place(x, size), place(y, size), it)) }
    val ground = if (grid.size < 400) null else groundOf(grid)
    if (covered > 0.86f || covered < 0.004f || ground == null) return layersOf(over(back, front), size)
    return IconLayers(size, IntArray(size * size) { ground.at(place(it % size, size), place(it / size, size)) }, front, plain = true, solo = standsAlone(front, size))
}

/** One picture laid over another. */
internal fun over(back: IntArray, front: IntArray): IntArray = IntArray(back.size) { i ->
    val a = clear(front[i]) / 255f
    if (a >= 1f) front[i] else if (a <= 0f) back[i] else {
        val b = back[i]
        val whole = a + clear(b) / 255f * (1f - a)
        fun one(s: Int) = ((part(front[i], s) * a + part(b, s) * (clear(b) / 255f) * (1f - a)) / whole).roundToInt()
        argb((whole * 255f).roundToInt(), one(R), one(G), one(B))
    }
}

/** Where something solid is: left, top, right and bottom, or null. */
internal fun boxOf(front: IntArray, size: Int): IntArray? {
    var left = size
    var top = size
    var right = -1
    var bottom = -1
    for (y in 0 until size) for (x in 0 until size) if (clear(front[y * size + x]) > 90) {
        if (x < left) left = x
        if (x > right) right = x
        if (y < top) top = y
        if (y > bottom) bottom = y
    }
    return if (right < left) null else intArrayOf(left, top, right, bottom)
}

private fun standsAlone(front: IntArray, size: Int): Boolean {
    val box = boxOf(front, size) ?: return false
    val edge = size * 0.045f
    return box[0] >= edge && box[1] >= edge && box[2] <= size - 1 - edge && box[3] <= size - 1 - edge
}

/**
 * How much a symbol of [wide] by [tall], in parts of the tile, has to grow or shrink to be as large as Apple's are on their grid. Words may be wider. Most
 * icons are left alone, and none is changed by much.
 */
internal fun fitOf(wide: Float, tall: Float): Float {
    val long = max(wide, tall)
    val word = wide / tall.coerceAtLeast(0.01f) > 2.1f
    val least = if (word) 0.64f else 0.5f
    val most = if (word) 0.8f else 0.72f
    return (if (long < least) least / long else if (long > most) most / long else 1f).coerceIn(0.82f, 1.4f)
}

/** The symbol again, [scale] times as large, moved most of the way to the middle. */
private fun fitted(front: IntArray, size: Int): IntArray {
    val box = boxOf(front, size) ?: return front
    val scale = fitOf((box[2] - box[0] + 1f) / size, (box[3] - box[1] + 1f) / size)
    val cx = (box[0] + box[2]) / 2f
    val cy = (box[1] + box[3]) / 2f
    val half = (size - 1) / 2f
    // What its maker set a little off the middle for the eye stays so.
    val tx = half + (cx - half) * 0.35f
    val ty = half + (cy - half) * 0.35f
    if (scale == 1f && abs(tx - cx) < 1f && abs(ty - cy) < 1f) return front
    val out = IntArray(size * size)
    for (y in 0 until size) for (x in 0 until size) out[y * size + x] = sampled(front, size, cx + (x - tx) / scale, cy + (y - ty) / scale)
    return out
}

private fun sampled(from: IntArray, size: Int, x: Float, y: Float): Int {
    if (x < -1f || y < -1f || x > size || y > size) return 0
    val x0 = kotlin.math.floor(x).toInt()
    val y0 = kotlin.math.floor(y).toInt()
    val fx = x - x0
    val fy = y - y0
    var a = 0f
    var r = 0f
    var g = 0f
    var b = 0f
    for (k in 0..3) {
        val px = x0 + (k and 1)
        val py = y0 + (k shr 1)
        if (px !in 0 until size || py !in 0 until size) continue
        val c = from[py * size + px]
        val w = (if (k and 1 == 0) 1f - fx else fx) * (if (k shr 1 == 0) 1f - fy else fy) * clear(c)
        a += w
        r += w * part(c, R)
        g += w * part(c, G)
        b += w * part(c, B)
    }
    return if (a < 0.5f) 0 else argb(a.roundToInt(), (r / a).roundToInt(), (g / a).roundToInt(), (b / a).roundToInt())
}

/** Three passes of a plain blur over how solid something is. */
private fun softened(front: IntArray, size: Int, radius: Int): FloatArray {
    var now = FloatArray(size * size) { clear(front[it]) / 255f }
    repeat(3) {
        repeat(2) {
            // Each pass blurs the rows and turns the picture on its side, so that the next one does the columns.
            val next = FloatArray(size * size)
            val span = 2 * radius + 1
            for (y in 0 until size) {
                var sum = 0f
                for (x in -radius..radius) if (x in 0 until size) sum += now[y * size + x]
                for (x in 0 until size) {
                    next[x * size + y] = sum / span
                    val gone = x - radius
                    val come = x + radius + 1
                    if (gone >= 0) sum -= now[y * size + gone]
                    if (come < size) sum += now[y * size + come]
                }
            }
            now = next
        }
    }
    return now
}

private const val WHITE = 0xFFFFFFFF.toInt()
private const val BLACK = 0xFF000000.toInt()

/** The dark tile of iOS, lighter at its head. */
internal fun nightAt(down: Float): Int = toned(0xFF38383C.toInt(), 0xFF141416.toInt(), down)

/** The ground of an icon as iOS lights it: a little lighter at its head and darker at its foot. One that does so by itself keeps its own light, [part] of this being added. */
private fun lit(c: Int, down: Float, part: Float): Int {
    if (part <= 0f) return c
    val luma = lumaOf(c)
    if (luma > 0.93f && vivid(c) < 0.08f) return toned(c, 0xFFE6E6EC.toInt(), down * 0.8f)
    val up = (1f - 2f * down).coerceAtLeast(0f)
    val low = (2f * down - 1f).coerceAtLeast(0f)
    return toned(toned(c, WHITE, up * part * (if (luma < 0.12f) 0.17f else 0.13f)), BLACK, low * part * 0.13f)
}

/** How solid [front] is at a place that may lie outside. */
private fun solidAt(front: IntArray, size: Int, x: Int, y: Int): Float = if (x !in 0 until size || y !in 0 until size) 0f else clear(front[y * size + x]) / 255f

/**
 * Light along the edges of something of glass that is lit from above and a little from the left: bright where its edge faces the light, and faint again on
 * the far side, where the light leaves it.
 */
private fun edged(front: IntArray, size: Int, bright: Float, faint: Float): IntArray {
    val reach = (size / 84f).roundToInt().coerceAtLeast(1)
    return IntArray(size * size) { i ->
        val c = front[i]
        val a = clear(c) / 255f
        if (a < 0.05f) return@IntArray c
        val x = i % size
        val y = i / size
        val near = 1f - (solidAt(front, size, x - reach / 2, y - reach) + solidAt(front, size, x - reach, y - reach)) / 2f
        val away = 1f - (solidAt(front, size, x + reach / 2, y + reach) + solidAt(front, size, x + reach, y + reach)) / 2f
        toned(c, WHITE, max(near * bright, away * faint))
    }
}

/** How thick the strokes of [front] are: 1 for a body, and toward 0 for thin lines and small letters, which light along their edges would wash out. */
private fun bodyOf(front: IntArray, size: Int): Float {
    val reach = (size / 84f).roundToInt().coerceAtLeast(1)
    var all = 0
    var edge = 0
    for (y in 0 until size) for (x in 0 until size) if (clear(front[y * size + x]) > 128) {
        all++
        if (solidAt(front, size, x, y - reach) < 0.5f || solidAt(front, size, x, y + reach) < 0.5f || solidAt(front, size, x - reach, y) < 0.5f || solidAt(front, size, x + reach, y) < 0.5f) edge++
    }
    return if (all == 0) 0f else (1f - (edge / all.toFloat() - 0.2f) / 0.22f).coerceIn(0f, 1f)
}

/** The symbol as glass, throwing its shadow on [ground]. */
private fun stood(ground: IntArray, front: IntArray, size: Int, shade: Float): IntArray {
    val box = boxOf(front, size) ?: return ground
    val shadow = softened(front, size, (size * 0.018f).roundToInt().coerceAtLeast(1))
    val drop = (size * 0.02f).roundToInt()
    val tall = (box[3] - box[1]).coerceAtLeast(1).toFloat()
    val thick = bodyOf(front, size)
    val glass = edged(front, size, 0.06f + 0.44f * thick, 0.2f * thick)
    return IntArray(size * size) { i ->
        val x = i % size
        val y = i / size
        val dark = if (y >= drop) shadow[(y - drop) * size + x] else 0f
        // The shadow has something of the colour it falls on.
        val back = toned(ground[i], toned(ground[i], BLACK, 0.72f), dark * shade)
        val c = glass[i]
        val a = clear(c) / 255f
        if (a <= 0f) return@IntArray back
        val down = ((y - box[1]) / tall).coerceIn(0f, 1f)
        val pale = lumaOf(c) > 0.86f
        val body = toned(toned(c, WHITE, 0.12f * thick * (1f - down)), BLACK, if (pale) 0f else 0.05f * down)
        // Toward its foot a white symbol lets a trace of the ground through.
        val thin = if (pale) 0.09f * down * thick else 0f
        toned(back or BLACK, body, a * (1f - thin))
    }
}

/** The tile itself is of glass, too: its edge catches the light. [cut] is the icon after it has got its outline. */
internal fun rimmed(cut: IntArray, size: Int, bright: Float = 0.42f, faint: Float = 0.26f): IntArray = edged(cut, size, bright, faint)

/** The icon in its own colours. */
internal fun dayIcon(icon: IconLayers): IntArray {
    val size = icon.size
    val centre = size / 2
    val own = abs(lumaOf(icon.ground[centre]) - lumaOf(icon.ground[(size - 1) * size + centre]))
    val part = (1f - own / 0.12f).coerceIn(0f, 1f)
    val ground = IntArray(size * size) { i -> if (icon.plain) lit(icon.ground[i], (i / size) / (size - 1f), part) else sheen(icon.ground[i], (i / size) / (size - 1f)) }
    if (!icon.plain) return ground
    if (!icon.solo) return over(ground, icon.front).let { all -> IntArray(all.size) { all[it] or BLACK } }
    val middle = lumaOf(icon.ground[size * size / 2 + size / 2])
    return stood(ground, fitted(icon.front, size), size, if (middle > 0.8f) 0.3f else 0.42f)
}

/** A picture that fills its tile keeps its colours. Only a trace of light lies on its upper part. */
private fun sheen(c: Int, down: Float): Int = toned(toned(c, WHITE, 0.07f * (1f - down * 2.4f).coerceAtLeast(0f)), BLACK, 0.06f * (down * 2f - 1f).coerceAtLeast(0f))

/** The icon at night: its symbol on a dark tile. What was white on a colour takes on that colour, as Apple's own do. */
internal fun nightIcon(icon: IconLayers): IntArray {
    val size = icon.size
    if (!icon.plain) return IntArray(size * size) { i -> toned(icon.ground[i], BLACK, 0.16f + 0.24f * (i / size) / (size - 1f)) }
    val ground = IntArray(size * size) { nightAt((it / size) / (size - 1f)) }
    val own = icon.ground[size * size / 2 + size / 2]
    val solid = icon.front.filter { clear(it) > 200 }
    val pale = solid.isNotEmpty() && solid.count { lumaOf(it) > 0.8f && vivid(it) < 0.2f } > solid.size * 0.7f
    val colour = if (vivid(own) > 0.2f) bright(own) else null
    val front = if (pale && colour != null) {
        IntArray(size * size) { i -> (icon.front[i] and BLACK) or (toned(colour, WHITE, 0.22f * (1f - (i / size) / (size - 1f))) and 0xFFFFFF) }
    } else {
        risen(icon.front, size)
    }
    if (!icon.solo) return over(ground, front).let { all -> IntArray(all.size) { all[it] or BLACK } }
    return stood(ground, fitted(front, size), size, 0.5f)
}

/**
 * Dark letters and strokes would be lost on a dark tile, and turn light. Each piece of the symbol is looked at by itself, so that a word can turn white and
 * the green dot beside it stay green. A piece with a picture in it, such as a lens, stays as it is.
 */
private fun risen(front: IntArray, size: Int): IntArray {
    val out = front.copyOf()
    val seen = BooleanArray(size * size)
    val line = IntArray(size * size)
    for (start in front.indices) {
        if (seen[start] || clear(front[start]) < 20) continue
        var end = 1
        line[0] = start
        seen[start] = true
        var at = 0
        while (at < end) {
            val i = line[at++]
            val x = i % size
            val y = i / size
            if (x > 0 && !seen[i - 1] && clear(front[i - 1]) >= 20) { seen[i - 1] = true; line[end++] = i - 1 }
            if (x < size - 1 && !seen[i + 1] && clear(front[i + 1]) >= 20) { seen[i + 1] = true; line[end++] = i + 1 }
            if (y > 0 && !seen[i - size] && clear(front[i - size]) >= 20) { seen[i - size] = true; line[end++] = i - size }
            if (y < size - 1 && !seen[i + size] && clear(front[i + size]) >= 20) { seen[i + size] = true; line[end++] = i + size }
        }
        // Its colour is what lies inside it. At its edges the colour of the old ground may still cling to it.
        fun inner(i: Int): Boolean {
            val x = i % size
            val y = i / size
            return clear(front[i]) > 250 && x > 1 && y > 1 && x < size - 2 && y < size - 2 && clear(front[i - 2]) > 250 && clear(front[i + 2]) > 250 &&
                clear(front[i - 2 * size]) > 250 && clear(front[i + 2 * size]) > 250
        }
        val solid = (0 until end).map { line[it] }.filter { clear(front[it]) > 200 }
        if (solid.isEmpty()) continue
        val inside = solid.filter(::inner)
        val telling = inside.ifEmpty { solid }
        val lumas = telling.map { lumaOf(front[it]) }.sorted()
        val luma = lumas[lumas.size / 2]
        // A body has to be nearly all of one colour. For the strokes of a letter most of it is enough.
        val alike = lumas.count { abs(it - luma) < 0.15f } / lumas.size.toFloat()
        val enough = if (inside.size > solid.size * 0.8f) 0.95f else 0.6f
        if (luma > 0.42f || alike < enough) continue
        fun usual(s: Int) = telling.map { part(front[it], s) }.sorted()[telling.size / 2]
        val mean = argb(255, usual(R), usual(G), usual(B))
        // Grey and black become white, and a dark colour the same colour with light in it.
        val new = if (vivid(mean) < 0.22f) grey(0.95f) else if (luma < 0.3f) toned(bright(mean), WHITE, 0.25f) else continue
        for (k in 0 until end) out[line[k]] = (front[line[k]] and BLACK) or (new and 0xFFFFFF)
    }
    return out
}

private fun grey(level: Float): Int = (level * 255f).roundToInt().let { argb(255, it, it, it) }

/** The same colour, light enough to stand on black. */
private fun bright(c: Int): Int {
    val top = max(part(c, R), max(part(c, G), part(c, B))).coerceAtLeast(1)
    val full = 255f / top
    val most = argb(255, (part(c, R) * full).roundToInt(), (part(c, G) * full).roundToInt(), (part(c, B) * full).roundToInt())
    return toned(most, WHITE, ((0.42f - lumaOf(most)) * 0.9f).coerceIn(0f, 0.4f))
}

/**
 * Only the symbol, in shades of white, for the clear and the tinted icons. What stands out most from its ground is the most solid. A picture that fills its
 * tile has no symbol, and becomes a grey picture that lets a little through.
 */
internal fun glyphOf(icon: IconLayers): IntArray {
    val size = icon.size
    if (!icon.plain) return IntArray(size * size) { i -> (0xE0 shl 24) or (grey(sqrt(lumaOf(icon.ground[i])) * 0.95f) and 0xFFFFFF) }
    fun stands(i: Int): Float {
        val c = icon.front[i]
        val b = icon.ground[i]
        val off = sqrt((0.3f * sq(part(c, R) - part(b, R)) + 0.59f * sq(part(c, G) - part(b, G)) + 0.11f * sq(part(c, B) - part(b, B)))) / 255f
        return off
    }
    var most = 0.05f
    for (i in icon.front.indices) if (clear(icon.front[i]) > 200) most = max(most, stands(i))
    val front = IntArray(size * size) { i ->
        val a = clear(icon.front[i])
        if (a == 0) 0 else {
            val level = 0.5f + 0.5f * (stands(i) / most).coerceIn(0f, 1f)
            argb((a * level).roundToInt(), 255, 255, 255)
        }
    }
    return edged(if (icon.solo) fitted(front, size) else front, size, 0f, 0f)
}

private fun sq(v: Int): Float = (v * v).toFloat()

/**
 * How far a picture with rounded corners of its own has to be enlarged until iOS's outline cuts through nothing but the picture. [rim] holds points just
 * inside that outline, from -0.5 to 0.5. Up to a sixth is hardly noticed, and better than corners that are made up.
 */
internal fun growthOf(pixels: IntArray, size: Int, rim: List<Pair<Float, Float>>): Float {
    var scale = 1f
    while (scale < 1.165f) {
        val missing = rim.count { (x, y) ->
            val px = ((x / scale + 0.5f) * (size - 1)).roundToInt()
            val py = ((y / scale + 0.5f) * (size - 1)).roundToInt()
            px !in 0 until size || py !in 0 until size || clear(pixels[py * size + px]) < 245
        }
        if (missing == 0) return scale
        scale += 0.015f
    }
    return scale
}

/** The picture enlarged about its middle. */
internal fun grown(pixels: IntArray, size: Int, scale: Float): IntArray {
    if (scale <= 1f) return pixels
    val half = (size - 1) / 2f
    return IntArray(size * size) { sampled(pixels, size, half + (it % size - half) / scale, half + (it / size - half) / scale) }
}
