package com.example.glasslauncher

import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Finds what a photo is of, so that the clock can stand behind it. This runs U²-Net-p, a small public network for exactly
 * that, on the phone itself: a photo never leaves it. The file holds the network as a list of steps with their weights.
 */
class SubjectFinder(source: InputStream) {
    private class Step(val kind: Int, val out: Int, val from: IntArray, val side: Int, val apart: Int, val wide: Int, val deep: Int, val positive: Boolean, val at: Int)

    /** Some layers of [w] by [h] numbers, which lie in one array or, where several sheets were only put together, in several. */
    private class Sheet(val c: Int, val h: Int, val w: Int, val parts: List<FloatArray>) {
        constructor(c: Int, h: Int, w: Int) : this(c, h, w, listOf(FloatArray(c * h * w)))

        val v: FloatArray get() = parts.single()

        /** Calls [use] with the array that layer [c] lies in, and where it begins there. */
        inline fun layer(c: Int, use: (FloatArray, Int) -> Unit) {
            var at = c * h * w
            for (part in parts) {
                if (at < part.size) return use(part, at)
                at -= part.size
            }
        }
    }

    private val steps: List<Step>
    private val weights: FloatArray
    private val places: Int
    private val lastUse: IntArray

    init {
        val data = DataInputStream(source.buffered(1 shl 16))
        val count = data.readUnsignedShort()
        places = data.readUnsignedShort()
        weights = FloatArray(data.readInt())
        var at = 0
        steps = List(count) {
            val kind = data.readUnsignedByte()
            val out = data.readUnsignedShort()
            val from = IntArray(data.readUnsignedByte()) { data.readUnsignedShort() }
            if (kind != CONV) return@List Step(kind, out, from, 0, 0, 0, 0, false, 0)
            val side = data.readUnsignedByte()
            val apart = data.readUnsignedByte()
            val wide = data.readUnsignedShort()
            val deep = data.readUnsignedShort()
            Step(kind, out, from, side, apart, wide, deep, data.readUnsignedByte() == 1, at).also { at += deep + deep * wide * side * side }
        }
        val raw = ByteArray(weights.size * 2)
        data.readFully(raw)
        val halves = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        for (i in weights.indices) weights[i] = ofHalf(halves.get(i).toInt() and 0xFFFF)
        lastUse = IntArray(places) { -1 }
        steps.forEachIndexed { index, step -> step.from.forEach { lastUse[it] = index } }
    }

    /** How much each point of a photo of [side] by [side] belongs to its subject, from 0 to 1. */
    fun find(pixels: IntArray, side: Int): FloatArray {
        val input = Sheet(3, side, side)
        var most = 1
        for (p in pixels) most = max(most, max(p shr 16 and 0xFF, max(p shr 8 and 0xFF, p and 0xFF)))
        for (i in pixels.indices) {
            val p = pixels[i]
            input.v[i] = ((p shr 16 and 0xFF) / most.toFloat() - 0.485f) / 0.229f
            input.v[side * side + i] = ((p shr 8 and 0xFF) / most.toFloat() - 0.456f) / 0.224f
            input.v[2 * side * side + i] = ((p and 0xFF) / most.toFloat() - 0.406f) / 0.225f
        }
        val hands = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
        val pool = Executors.newFixedThreadPool(hands)
        try {
            val held = arrayOfNulls<Sheet>(places)
            held[0] = input
            steps.forEachIndexed { index, step ->
                fun from(i: Int) = held[step.from[i]]!!
                held[step.out] = when (step.kind) {
                    CONV -> conv(from(0), step, pool, hands)
                    POOL -> half(from(0))
                    JOIN -> step.from.map { held[it]!! }.let { all -> Sheet(all.sumOf { it.c }, all[0].h, all[0].w, all.flatMap { it.parts }) }
                    GROW -> grown(from(0), from(1).h, from(1).w)
                    // Neither of the two is needed after this, so the sum takes the place of the first.
                    ADD -> from(0).also { a ->
                        val more = from(1).v
                        for (i in more.indices) a.v[i] += more[i]
                    }
                    else -> from(0).also { a -> for (i in a.v.indices) a.v[i] = 1f / (1f + exp(-a.v[i])) }
                }
                step.from.forEach { if (lastUse[it] == index && it != step.out) held[it] = null }
            }
            val out = held[steps.last().out]!!.v
            // The network says how sure it is; the surest point counts as certain.
            val low = out.min()
            val span = (out.max() - low).coerceAtLeast(1e-4f)
            // Where nothing stands out it is sure of nothing.
            val trust = ((out.max() - 0.5f) / 0.3f).coerceIn(0f, 1f)
            return FloatArray(out.size) { (out[it] - low) / span * trust }
        } finally {
            pool.shutdown()
        }
    }

    private fun conv(a: Sheet, step: Step, pool: java.util.concurrent.ExecutorService, hands: Int): Sheet {
        val out = Sheet(step.deep, a.h, a.w)
        val jobs = (0 until hands).map { hand -> Callable { share(a, step, step.deep * hand / hands, step.deep * (hand + 1) / hands, out.v) } }
        pool.invokeAll(jobs).forEach { it.get() }
        return out
    }

    /** Works out the layers from [first] up to [end] of one step. */
    private fun share(a: Sheet, step: Step, first: Int, end: Int, sum: FloatArray) {
        val size = a.h * a.w
        val d = step.apart
        val far = d * (step.side / 2)
        val w = a.w + 2 * far
        // One layer at a time with a margin of nothing around it, so that the sum needs no special case at the edges.
        val roomy = FloatArray(w * (a.h + 2 * far))
        for (deep in first until end) java.util.Arrays.fill(sum, deep * size, (deep + 1) * size, weights[step.at + deep])
        val cells = step.side * step.side
        for (c in 0 until step.wide) {
            a.layer(c) { from, at -> for (y in 0 until a.h) System.arraycopy(from, at + y * a.w, roomy, (y + far) * w + far, a.w) }
            for (deep in first until end) {
                val k = step.at + step.deep + (deep * step.wide + c) * cells
                val to = deep * size
                if (cells == 1) {
                    row1(sum, to, size, roomy, 0, weights[k])
                } else {
                    for (y in 0 until a.h) row9(sum, to + y * a.w, a.w, roomy, y * w, d * w, d, k)
                }
            }
        }
        if (step.positive) for (i in first * size until end * size) if (sum[i] < 0f) sum[i] = 0f
    }

    private fun row1(sum: FloatArray, at: Int, n: Int, from: FloatArray, f: Int, k: Float) {
        for (x in 0 until n) sum[at + x] += from[f + x] * k
    }

    private fun row9(sum: FloatArray, at: Int, n: Int, from: FloatArray, f: Int, line: Int, d: Int, k: Int) {
        val k0 = weights[k]
        val k1 = weights[k + 1]
        val k2 = weights[k + 2]
        val k3 = weights[k + 3]
        val k4 = weights[k + 4]
        val k5 = weights[k + 5]
        val k6 = weights[k + 6]
        val k7 = weights[k + 7]
        val k8 = weights[k + 8]
        val g = f + line
        val h = g + line
        for (x in 0 until n) {
            sum[at + x] += from[f + x] * k0 + from[f + d + x] * k1 + from[f + 2 * d + x] * k2 +
                from[g + x] * k3 + from[g + d + x] * k4 + from[g + 2 * d + x] * k5 +
                from[h + x] * k6 + from[h + d + x] * k7 + from[h + 2 * d + x] * k8
        }
    }

    private fun half(a: Sheet): Sheet {
        val out = Sheet(a.c, (a.h + 1) / 2, (a.w + 1) / 2)
        for (c in 0 until a.c) for (y in 0 until out.h) for (x in 0 until out.w) {
            val row = (c * a.h + y * 2) * a.w
            val under = if (y * 2 + 1 < a.h) row + a.w else row
            val next = min(x * 2 + 1, a.w - 1)
            out.v[(c * out.h + y) * out.w + x] = max(max(a.v[row + x * 2], a.v[row + next]), max(a.v[under + x * 2], a.v[under + next]))
        }
        return out
    }

    private fun grown(a: Sheet, h: Int, w: Int): Sheet {
        val out = Sheet(a.c, h, w)
        val left = IntArray(w)
        val share = FloatArray(w)
        for (x in 0 until w) {
            val at = ((x + 0.5f) * a.w / w - 0.5f).coerceIn(0f, a.w - 1f)
            left[x] = min(floor(at).toInt(), max(0, a.w - 2))
            share[x] = at - left[x]
        }
        for (y in 0 until h) {
            val at = ((y + 0.5f) * a.h / h - 0.5f).coerceIn(0f, a.h - 1f)
            val top = min(floor(at).toInt(), max(0, a.h - 2))
            val v = at - top
            for (c in 0 until a.c) {
                val one = (c * a.h + top) * a.w
                val two = if (a.h > 1) one + a.w else one
                val row = (c * h + y) * w
                for (x in 0 until w) {
                    val l = left[x]
                    val r = if (a.w > 1) l + 1 else l
                    val above = a.v[one + l] + (a.v[one + r] - a.v[one + l]) * share[x]
                    val below = a.v[two + l] + (a.v[two + r] - a.v[two + l]) * share[x]
                    out.v[row + x] = above + (below - above) * v
                }
            }
        }
        return out
    }

    companion object {
        /** The size of the picture the network was made for. */
        const val SIDE = 320
        private const val CONV = 0
        private const val POOL = 1
        private const val JOIN = 2
        private const val GROW = 3
        private const val ADD = 4

        fun ofHalf(h: Int): Float {
            val sign = if (h and 0x8000 != 0) -1f else 1f
            val power = h shr 10 and 0x1F
            val rest = h and 0x3FF
            return if (power == 0) sign * rest / 16777216f else sign * Float.fromBits((power + 112 shl 23) or (rest shl 13))
        }
    }
}

/** A square [mask] of [from] points across, with [to] of them instead. */
fun enlarged(mask: FloatArray, from: Int, to: Int): FloatArray = FloatArray(to * to) { i ->
    val u = ((i % to + 0.5f) * from / to - 0.5f).coerceIn(0f, from - 1f)
    val v = ((i / to + 0.5f) * from / to - 0.5f).coerceIn(0f, from - 1f)
    val a = min(u.toInt(), from - 2)
    val b = min(v.toInt(), from - 2)
    val above = mask[b * from + a] + (mask[b * from + a + 1] - mask[b * from + a]) * (u - a)
    val under = mask[(b + 1) * from + a] + (mask[(b + 1) * from + a + 1] - mask[(b + 1) * from + a]) * (u - a)
    above + (under - above) * (v - b)
}

/**
 * Draws the edge of a coarse [mask] of [mw] by [mh] along the edges of the photo itself, of [w] by [h]. This is the guided
 * filter: around every point the mask is taken to follow the photo's brightness in a straight line.
 */
fun refinedMask(mask: FloatArray, mw: Int, mh: Int, pixels: IntArray, w: Int, h: Int, reach: Int): FloatArray {
    val light = FloatArray(w * h)
    val soft = FloatArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x
        light[i] = lightness(pixels[i])
        val u = ((x + 0.5f) * mw / w - 0.5f).coerceIn(0f, mw - 1.001f)
        val v = ((y + 0.5f) * mh / h - 0.5f).coerceIn(0f, mh - 1.001f)
        val a = u.toInt()
        val b = v.toInt()
        val r = min(a + 1, mw - 1)
        val below = min(b + 1, mh - 1)
        val above = mask[b * mw + a] + (mask[b * mw + r] - mask[b * mw + a]) * (u - a)
        val under = mask[below * mw + a] + (mask[below * mw + r] - mask[below * mw + a]) * (u - a)
        soft[i] = above + (under - above) * (v - b)
    }
    fun mean(of: FloatArray): FloatArray = boxMean(boxMean(of, w, h, reach), h, w, reach)
    val ml = mean(light)
    val ms = mean(soft)
    val mls = mean(FloatArray(w * h) { light[it] * soft[it] })
    val mll = mean(FloatArray(w * h) { light[it] * light[it] })
    val a = FloatArray(w * h) { (mls[it] - ml[it] * ms[it]) / (mll[it] - ml[it] * ml[it] + 1e-4f) }
    val b = FloatArray(w * h) { ms[it] - a[it] * ml[it] }
    val ma = mean(a)
    val mb = mean(b)
    return FloatArray(w * h) {
        val t = ma[it] * light[it] + mb[it]
        // Firm where it is nearly certain, soft only along the edge.
        ((t - 0.3f) / 0.4f).coerceIn(0f, 1f).let { s -> s * s * (3f - 2f * s) }
    }
}

/** The mean of each row over [reach] to either side, turned on its side, so that twice of it does both directions. */
private fun boxMean(of: FloatArray, w: Int, h: Int, reach: Int): FloatArray {
    val out = FloatArray(of.size)
    for (y in 0 until h) {
        var sum = 0f
        var count = 0
        for (x in 0..min(reach, w - 1)) {
            sum += of[y * w + x]
            count++
        }
        for (x in 0 until w) {
            out[x * h + y] = sum / count
            if (x + reach + 1 < w) {
                sum += of[y * w + x + reach + 1]
                count++
            }
            if (x - reach >= 0) {
                sum -= of[y * w + x - reach]
                count--
            }
        }
    }
    return out
}

/** Whether a subject belongs in front of the clock: it has to touch the clock's place, but must not hide the time. [mask] is of the screen, [w] by [h]. */
fun depthWorks(mask: FloatArray, w: Int, h: Int, left: Float, top: Float, right: Float, bottom: Float, least: Float = 0.01f): Boolean {
    var hidden = 0f
    var count = 0
    var all = 0f
    for (y in 0 until h) for (x in 0 until w) {
        val v = mask[y * w + x]
        all += v
        if (x < left * w || x > right * w || y < top * h || y > bottom * h) continue
        hidden += v
        count++
    }
    val share = if (count == 0) 0f else hidden / count
    val whole = all / (w * h)
    // Under the line where a subject fills almost everything there is no telling it from its surroundings.
    return share in 0.004f..0.42f && whole in least..0.85f
}

/**
 * The same for a tall clock, which reaches down to the middle of the screen: what is in front of it may cover some of its upper half, or keep to its lower half and
 * cover some of that, as a spire does.
 */
internal fun standsInFront(mask: FloatArray, w: Int, h: Int, least: Float = 0.01f): Boolean =
    depthWorks(mask, w, h, 0.12f, 0.15f, 0.88f, 0.34f, least) || depthWorks(mask, w, h, 0.12f, 0.34f, 0.88f, 0.47f, least)

/**
 * What stands against the sky: buildings, mountains, trees. The network looks for one thing that a photo is of and sees none in a skyline, but there the clock
 * belongs behind the roofs. So the sky is followed down from the top edge, over everything that changes only softly, and what is left and stands on the ground is in
 * front. Null for a photo without a sky, or one in which it cannot be told where it ends. [pixels] is the picture on the screen, [w] by [h].
 */
internal fun skylineMask(pixels: IntArray, w: Int, h: Int): FloatArray? {
    val red = FloatArray(w * h)
    val green = FloatArray(w * h)
    val blue = FloatArray(w * h)
    // A little softened, or the grain of a photo taken at night would stop the search at once.
    for (y in 0 until h) for (x in 0 until w) {
        var r = 0
        var g = 0
        var b = 0
        for (v in -1..1) for (u in -1..1) {
            val p = pixels[(y + v).coerceIn(0, h - 1) * w + (x + u).coerceIn(0, w - 1)]
            r += p shr 16 and 0xFF
            g += p shr 8 and 0xFF
            b += p and 0xFF
        }
        val i = y * w + x
        red[i] = r / 9f
        green[i] = g / 9f
        blue[i] = b / 9f
    }
    fun apart(a: Int, b: Int) = max(abs(red[a] - red[b]), max(abs(green[a] - green[b]), abs(blue[a] - blue[b])))
    val sky = BooleanArray(w * h)
    // What the sky looked like on the way to each point, which forgets slowly. A soft edge changes little from one point to the next, but much against that.
    val wasR = FloatArray(w * h)
    val wasG = FloatArray(w * h)
    val wasB = FloatArray(w * h)
    val queue = IntArray(w * h)
    var first = 0
    var end = 0
    for (x in 0 until w) {
        sky[x] = true
        wasR[x] = red[x]
        wasG[x] = green[x]
        wasB[x] = blue[x]
        queue[end++] = x
    }
    while (first < end) {
        val i = queue[first++]
        val x = i % w
        val y = i / w
        for (way in 0 until 4) {
            val u = x + (if (way == 0) 1 else if (way == 1) -1 else 0)
            val v = y + (if (way == 2) 1 else if (way == 3) -1 else 0)
            if (u < 0 || u >= w || v < 0 || v >= h) continue
            val j = v * w + u
            if (sky[j] || apart(i, j) > 9f) continue
            if (max(abs(red[j] - wasR[i]), max(abs(green[j] - wasG[i]), abs(blue[j] - wasB[i]))) > 26f) continue
            sky[j] = true
            wasR[j] = wasR[i] * 0.95f + red[j] * 0.05f
            wasG[j] = wasG[i] * 0.95f + green[j] * 0.05f
            wasB[j] = wasB[i] * 0.95f + blue[j] * 0.05f
            queue[end++] = j
        }
    }
    // Nearly all of the top has to be sky, and a good part of the whole.
    val head = h / 6
    var above = 0
    for (i in 0 until head * w) if (sky[i]) above++
    if (above < head * w * 0.93f || end < w * h * 0.2f || end > w * h * 0.9f) return null
    // A bird or a cloud is not in front of anything: only what stands on the ground counts.
    val front = FloatArray(w * h)
    first = 0
    end = 0
    for (x in 0 until w) {
        val i = (h - 1) * w + x
        if (sky[i]) continue
        front[i] = 1f
        queue[end++] = i
    }
    while (first < end) {
        val i = queue[first++]
        val x = i % w
        val y = i / w
        for (v in -1..1) for (u in -1..1) {
            if (x + u < 0 || x + u >= w || y + v < 0 || y + v >= h) continue
            val j = i + v * w + u
            if (sky[j] || front[j] > 0f) continue
            front[j] = 1f
            queue[end++] = j
        }
    }
    // Along its upper edge the picture has to change at once. In haze nobody could say what is in front.
    var edge = 0f
    var count = 0
    for (x in 0 until w) {
        val y = (1 until h).firstOrNull { front[it * w + x] > 0f } ?: continue
        if (y < 4 || y > h - 4) continue
        edge += apart((y - 3) * w + x, (y + 2) * w + x)
        count++
    }
    return front.takeIf { count > w / 2 && edge / count > 16f }
}
