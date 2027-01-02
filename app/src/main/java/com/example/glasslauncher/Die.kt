package com.example.glasslauncher

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** One line of metal from the island outwards: [points] along it, x and y in turn, [half] as wide as it is, and how bright it is by itself. A rail is dark metal with a groove. */
internal class Track(val points: FloatArray, val half: Float, val bright: Float, val rail: Boolean = false) {
    /** The length up to each of its points. */
    val along = FloatArray(points.size / 2).also { far -> for (i in 1 until far.size) far[i] = far[i - 1] + hypot(points[i * 2] - points[i * 2 - 2], points[i * 2 + 1] - points[i * 2 - 1]) }
    val end: Float get() = along.last()

    fun at(way: Float): Offset {
        val w = way.coerceIn(0f, end)
        var i = 1
        while (i < along.size - 1 && along[i] < w) i++
        val part = (w - along[i - 1]) / (along[i] - along[i - 1]).coerceAtLeast(0.001f)
        return Offset(points[i * 2 - 2] + (points[i * 2] - points[i * 2 - 2]) * part, points[i * 2 - 1] + (points[i * 2 + 1] - points[i * 2 - 1]) * part)
    }

    /** How far along it is where it gets down to [y]. All of them only ever run downwards. */
    fun wayDown(y: Float): Float {
        for (i in 1 until along.size) {
            val a = points[i * 2 - 1]
            val b = points[i * 2 + 1]
            if (y <= b && b > a) return along[i - 1] + (along[i] - along[i - 1]) * ((y - a) / (b - a)).coerceIn(0f, 1f)
        }
        return end
    }
}

/** A short line from a wire to a leg of an icon. */
internal class Stub(val x: Float, val y: Float, val to: Float, val half: Float, val bright: Float, val rail: Boolean)

/** A part of the chip, and what it is made of. */
internal class Bank(val left: Float, val top: Float, val right: Float, val bottom: Float, val kind: Int, val seed: Int)

/**
 * The chip that the screen is in Groblin. Wires fan out of the island, run down between the icons in bundles, each round a rail of metal, and turn into the Dock. Short ones
 * lead to the legs of every icon, and between them lie memory, logic and coils. The numbers are points of a screen 402 wide and [high] high.
 */
internal class Circuitry(val high: Float) {
    /** Where the Dock begins. An empty battery fills the rails up to here. */
    val floor = high - 106f

    /** The top of the row of banks that holds the readings. */
    val told = high - 196f
    val rails: List<Track>
    val wires: List<Track>
    val taps: List<Stub>
    val banks: List<Bank>

    /** The way to the end that is furthest from the island. */
    val reach: Float

    init {
        val metal = ArrayList<Track>()
        val lines = ArrayList<Track>()
        GUTTERS.forEachIndexed { b, x ->
            val start = 201f + (b - 2) * 21.5f
            val side = sign(x - start)
            LINES.forEach { (off, half, bright) ->
                // Lines beside each other keep their distance round a bend, so the outer one turns a little earlier.
                val first = TURNS[b] - side * off * BEND
                val way = arrayListOf(start + off, 36f, start + off, first, x + off, first + abs(x - start))
                if (b < 4) {
                    val second = high - 150f - off * BEND
                    val to = COLUMNS[b]
                    way += listOf(x + off, second, to + off, second + to - x, to + off, high + 20f)
                } else {
                    way += listOf(x + off, high - 150f)
                }
                val track = Track(way.toFloatArray().straight(), half, bright, off == 0f)
                if (off == 0f) metal += track else lines += track
            }
        }
        for (side in floatArrayOf(-1f, 1f)) SIDES.forEach { (off, half, bright) ->
            val out = 201f + side * (97f - off)
            lines += Track(floatArrayOf(201f + side * 50f, 29.5f + off, out - side * 12f, 29.5f + off, out, 41.5f + off, out, 60f), half, bright, off == 0f)
        }
        rails = metal
        wires = lines
        taps = ROWS.flatMap { row ->
            GUTTERS.flatMapIndexed { b, x ->
                floatArrayOf(-1f, 1f).filterNot { it < 0f && b == 0 || it > 0f && b == 4 }.flatMap { side ->
                    LEGS.mapIndexed { n, y ->
                        // The legs at the ends reach the outer wires, and the one in the middle the rail.
                        val (off, half, bright) = LINES[if (side > 0f) 4 - minOf(n, 4 - n) else minOf(n, 4 - n)]
                        Stub(x + off, row + y, x + side * 17f, if (off == 0f) 0.9f else half * 0.9f, bright, off == 0f)
                    }
                }
            }
        }
        val made = ArrayList<Bank>()
        fun row(top: Float, bottom: Float, kinds: String, seed: Int, edges: List<Pair<Float, Float>> = GUTTERS.zipWithNext { a, b -> a + 11f to b - 11f }) =
            edges.forEachIndexed { i, (a, b) -> made += Bank(a, top, b, bottom, KINDS.indexOf(kinds[i]), seed + i) }
        row(62f, 160f, "SLCS", 40, listOf(4f to 98f, 102f to 199f, 203f to 300f, 304f to 398f))
        row(166f, 270f, "LSLI", 50)
        ROWS.forEachIndexed { r, y -> row(y - 36f, y + 56f, PLAN[r], r * 4 + 8) }
        row(told, told + 54f, "-LL-", 80)
        row(high - 92f, high + 10f, "LSL", 70, listOf(4f to 120f, 124f to 278f, 282f to 398f))
        banks = made
        reach = (metal + lines).maxOf { it.end }
    }

    /** Without points that lie on top of each other. */
    private fun FloatArray.straight(): FloatArray {
        val kept = ArrayList<Float>()
        for (i in indices step 2) if (kept.isEmpty() || hypot(this[i] - kept[kept.size - 2], this[i + 1] - kept.last()) > 0.01f) kept += listOf(this[i], this[i + 1])
        return kept.toFloatArray()
    }

    companion object {
        /** The gaps between the columns of icons, and the middles of those. */
        val GUTTERS = floatArrayOf(14f, 108f, 201f, 294f, 388f).toList()
        val COLUMNS = floatArrayOf(61f, 154f, 247f, 341f)

        /** The middles of the four rows of icons under a widget. */
        val ROWS = listOf(312f, 412f, 511f, 611f)

        /** The five legs on each side of an icon, from its middle. */
        val LEGS = listOf(-14f, -7f, 0f, 7f, 14f)
        const val KINDS = "SLIC-"
        private val PLAN = listOf("SLCS", "CSLI", "LCSL", "ICLC")
        private val TURNS = floatArrayOf(52f, 63f, 60f, 63f, 52f)

        /** What one bundle is made of: how far from its middle, half as wide as it is, and how bright. */
        private val LINES = listOf(Triple(-9f, 0.5f, 0.62f), Triple(-6f, 0.5f, 0.22f), Triple(0f, 2.7f, 0f), Triple(6f, 0.5f, 0.22f), Triple(9f, 0.5f, 0.62f))
        private val SIDES = listOf(Triple(-8.6f, 0.5f, 0.62f), Triple(-5f, 0.6f, 0.3f), Triple(0f, 2.2f, 0f), Triple(5f, 0.6f, 0.3f), Triple(8.6f, 0.5f, 0.62f))
        private const val BEND = 0.41421f
    }
}

/** Paints the chip. */
internal object CircuitFlow {
    private fun dice(a: Int, b: Int): Float {
        var h = a * 374761393 + b * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
    }

    private fun noise(x: Float, y: Float): Float {
        val a = floor(x).toInt()
        val b = floor(y).toInt()
        val u = (x - a).let { it * it * (3f - 2f * it) }
        val v = (y - b).let { it * it * (3f - 2f * it) }
        val top = dice(a, b) + (dice(a + 1, b) - dice(a, b)) * u
        val low = dice(a, b + 1) + (dice(a + 1, b + 1) - dice(a, b + 1)) * u
        return top + (low - top) * v
    }

    /** What lies in the banks, drawn with lines as fine as the screen has them. [unit] is how many pixels a point has. */
    private class Grain(private val unit: Float) {
        fun edge(d: Float) = (0.5f - d * unit).coerceIn(0f, 1f)

        /** Lines [wide], one every [apart]. */
        private fun lines(t: Float, apart: Float, wide: Float): Float = (t / apart).let { edge(abs(it - floor(it) - 0.5f) * apart - wide / 2f) }

        fun of(kind: Int, x: Float, y: Float, w: Float, h: Float, seed: Int): Float = when (kind) {
            0 -> memory(x, y, w, h)
            1 -> logic(x, y, seed)
            2 -> coil(x, y, w, h)
            3 -> core(x, y, w, h, seed)
            else -> 0f
        }

        private fun memory(x: Float, y: Float, w: Float, h: Float): Float {
            val keep = edge(1.6f - abs(x - w / 2f)) * edge(2.4f - abs(y - h / 2f))
            val spine = if (abs(y - h / 2f) < 2.6f) lines(y - h / 2f, 4.8f, 2.2f) * 0.8f * lines(x, 3.4f, 2.2f) else 0f
            return lines(x, 2.3f, 1.15f) * (0.55f + 0.45f * lines(y, 7.5f, 5.5f)) * keep * 0.62f + spine
        }

        /** Cells in rows between two lines that feed them. */
        private fun logic(x: Float, y: Float, seed: Int): Float {
            val row = floor(y / 5.4f).toInt()
            val down = y / 5.4f - row
            val feed = edge(minOf(down, 1f - down) * 5.4f - 0.35f) * 0.75f
            val cell = floor(x / 1.9f).toInt()
            if (dice(Math.floorDiv(cell + row * 5, 7) + seed, row + seed * 3) < 0.16f) return feed
            val a = dice(cell + seed * 31, row * 13 + seed)
            val b = dice(cell * 3 + seed, row * 7 + 5)
            val low = 0.16f + if (a > 0.35f) 0.30f * a else 0f
            val high = 0.84f - if (b > 0.45f) 0.30f * b else 0f
            val bar = edge(abs(x - cell * 1.9f - 0.95f) - 0.48f) * ((down - low) * 5.4f * unit).coerceIn(0f, 1f) * ((high - down) * 5.4f * unit).coerceIn(0f, 1f)
            return maxOf(feed, if (bar > 0f) bar * (0.22f + 0.78f * dice(cell + 9, row + seed).pow(2.2f)) else 0f)
        }

        private fun coil(x: Float, y: Float, w: Float, h: Float): Float {
            val a = maxOf(abs(x - w / 2f), abs(y - h / 2f) - (h - w) / 2f)
            return if (a < w / 2f - 3f && a > 9f) lines(a + 1f, 5.2f, 2.6f) * 0.75f else 0f
        }

        private fun core(x: Float, y: Float, w: Float, h: Float, seed: Int): Float {
            val turned = seed % 2 == 1
            val u = (if (turned) w - x else x) / w
            val v = (if (turned) h - y else y) / h
            if (u < 0f || v < 0f || u > 1f || v > 1f) return 0f
            val i = if (u < 0.30f) 0 else if (u < 0.62f) 1 else 2
            val j = if (v < 0.22f) 0 else if (v < 0.55f) 1 else if (v < 0.78f) 2 else 3
            val d = minOf(minOf(u - ACROSS[i], ACROSS[i + 1] - u) * w, minOf(v - DOWN[j], DOWN[j + 1] - v) * h)
            val fill = when ((dice(i * 5 + seed, j + seed * 3) * 3.99f).toInt()) {
                0 -> lines(x, 2f, 1f) * 0.6f
                1 -> lines(y, 2f, 1f) * 0.6f
                2 -> logic(x, y, seed) * 0.9f
                else -> 0.30f
            }
            return fill * edge(2.6f - d) * (0.5f + 0.5f * dice(i + 9, j + seed)) + edge(abs(d - 1.3f) - 0.35f) * 0.55f
        }

        private companion object {
            val ACROSS = floatArrayOf(0f, 0.30f, 0.62f, 1f)
            val DOWN = floatArrayOf(0f, 0.22f, 0.55f, 0.78f, 1f)
        }
    }

    private class Line(val ax: Float, val ay: Float, bx: Float, by: Float, val half: Float, val bright: Float, val rail: Boolean) {
        val long = hypot(bx - ax, by - ay)
        val dx = (bx - ax) / long
        val dy = (by - ay) / long
        val left = minOf(ax, bx) - half - 4f
        val right = maxOf(ax, bx) + half + 4f
        val top = minOf(ay, by) - half - 4f
        val bottom = maxOf(ay, by) + half + 4f
    }

    /** A small plate, where something is soldered on. */
    private class Plate(val x: Float, val y: Float, val w: Float, val h: Float, val leg: Boolean)

    private class Tile(val lines: Array<Line>, val plates: Array<Plate>, val banks: Array<Bank>)

    /** Each row is worked out by itself, on as many cores as there are. Not for the main thread. */
    fun paint(wide: Int, tall: Int, hue: Color): Bitmap {
        val unit = wide / 402f
        val board = Circuitry(tall / unit)
        val lines = ArrayList<Line>()
        for (tap in board.taps) lines += Line(tap.x, tap.y, tap.to, tap.y, tap.half, tap.bright, tap.rail)
        for (i in 0 until 9) lines += Line(165f + i * 9f, -4f, 165f + i * 9f, 20f, if (i % 2 == 1) 0.5f else 0.9f, if (i % 2 == 1) 0.7f else 0.2f, false)
        for (track in board.wires + board.rails) for (i in 1 until track.along.size)
            lines += Line(track.points[i * 2 - 2], track.points[i * 2 - 1], track.points[i * 2], track.points[i * 2 + 1], track.half, track.bright, track.rail)
        val plates = board.taps.map { Plate(it.to, it.y, 2.6f, 1.6f, true) } + board.taps.filterNot { it.rail }.map { Plate(it.x, it.y, 1.7f, 1.7f, false) } +
            (board.wires + board.rails).filter { it.points[it.points.size - 1] == board.high - 150f }.map { Plate(it.points[it.points.size - 2], it.points.last(), if (it.rail) 3.6f else 1.1f, if (it.rail) 3.6f else 1.1f, false) }
        val across = wide / BLOCK + 1
        // What can be seen at all in a small square of the screen.
        val tiles = Array(across * (tall / BLOCK + 1)) { n ->
            val l = n % across * BLOCK / unit
            val t = n / across * BLOCK / unit
            val r = l + BLOCK / unit
            val b = t + BLOCK / unit
            Tile(
                lines.filter { it.left < r && it.right > l && it.top < b && it.bottom > t }.toTypedArray(),
                plates.filter { it.x - it.w - 1f < r && it.x + it.w + 1f > l && it.y - it.h - 1f < b && it.y + it.h + 1f > t }.toTypedArray(),
                board.banks.filter { it.left < r && it.right > l && it.top < b && it.bottom > t }.toTypedArray()
            )
        }
        val grain = Grain(unit)
        val light = floatArrayOf(hue.red, hue.green, hue.blue)
        val out = IntArray(wide * tall)
        // The light that everything gives off, in squares of a few pixels. It is spread out and laid over the picture at the end.
        val step = (wide / 270f).roundToInt().coerceAtLeast(1)
        val cells = (wide + step - 1) / step
        val rows = (tall + step - 1) / step
        val shine = FloatArray(cells * rows)
        val dark = ByteArray(wide * tall)
        IntStream.range(0, rows).parallel().forEach { part ->
            for (row in part * step until minOf(tall, (part + 1) * step)) {
                val y = (row + 0.5f) / unit
                // Under the names it is darker.
                var calm = 1f
                for (r in Circuitry.ROWS) calm *= 1f - 0.55f * exp(-((y - r - 44f) / 9f).pow(4))
                for (column in 0 until wide) {
                    val x = (column + 0.5f) / unit
                    val tile = tiles[row / BLOCK * across + column / BLOCK]
                    var near = 1e9f
                    var line: Line? = null
                    var nx = 0f
                    var ny = 0f
                    for (one in tile.lines) {
                        val t = ((x - one.ax) * one.dx + (y - one.ay) * one.dy).coerceIn(0f, one.long)
                        val ex = x - one.ax - one.dx * t
                        val ey = y - one.ay - one.dy * t
                        val d = hypot(ex, ey)
                        if (d - one.half < near) {
                            near = d - one.half
                            line = one
                            nx = ex / d.coerceAtLeast(1e-4f)
                            ny = ey / d.coerceAtLeast(1e-4f)
                        }
                    }
                    var ground = 0f
                    var rim = 0f
                    for (bank in tile.banks) {
                        val w = bank.right - bank.left
                        val h = bank.bottom - bank.top
                        val u = x - bank.left
                        val v = y - bank.top
                        // A box with two of its corners cut off.
                        val d = maxOf(maxOf(abs(u - w / 2f) - w / 2f, abs(v - h / 2f) - h / 2f), maxOf(CUT - (w - u) - v, CUT - u - (h - v)) / 1.4142f)
                        if (d > 1f) continue
                        val inside = grain.edge(d + 3.4f)
                        val corner = exp(-minOf(hypot(u - w, v), hypot(u, v - h)) / 11f)
                        if (inside > 0f) ground = maxOf(ground, grain.of(bank.kind, u - 3.5f, v - 3.5f, w - 7f, h - 7f, bank.seed) * (0.42f + 0.58f * exp(d / 9f)) * (1.15f - 0.5f * v / h) * inside)
                        ground = maxOf(ground, grain.edge(abs(d + 0.6f) - 0.35f) * (0.5f + 0.5f * corner))
                        rim = maxOf(rim, grain.edge(abs(d + 0.6f) - 0.55f) * corner)
                    }
                    // Light that falls across it in broad bands.
                    val u = x * 0.78f + y * 0.62f
                    val sheen = 0.38f + 0.9f * bell((u - 250f) / 70f) + 0.55f * bell((u - 520f) / 60f) + 0.8f * bell((u - 720f) / 95f)
                    val base = 1.6f * ground * sheen * calm * ((near - 1.2f) / 2.2f).coerceIn(0f, 1f)
                    val cover = grain.edge(near)
                    rim *= 1f - cover
                    var steel = 0f
                    var wire = 0f
                    var white = 0f
                    val one = line
                    if (cover > 0f && one != null) {
                        val bevel = (1f + near / minOf(one.half * 0.55f, 1.3f)).coerceIn(0f, 1f)
                        val sx = nx * bevel * 1.2f
                        val sy = ny * bevel * 1.2f
                        val size = sqrt(sx * sx + sy * sy + 1f)
                        val key = ((-0.50f * sx - 0.70f * sy + 0.52f) / size).coerceIn(0f, 1f)
                        if (one.half > 2f) {
                            val side = ((0.75f * sx + 0.25f * sy + 0.35f) / size).coerceIn(0f, 1f)
                            val a = x * one.dy - y * one.dx
                            val b = x * one.dx + y * one.dy
                            val band = (0.5f + 0.5f * sin(b * 0.018f + a * 0.05f + x * 0.011f + 1.2f)).pow(5)
                            val brushed = noise(a * 2.9f + 7f, b * 0.055f + 3f) * 0.6f + noise(a * 7.1f, b * 0.16f) * 0.4f
                            steel = (0.16f + 0.34f * key * key + 0.62f * band * (1f - bevel) + 1.15f * key.pow(12) * bevel + 0.28f * side.pow(5) + (brushed - 0.5f) * (0.16f + 0.22f * band)).coerceIn(0f, 1.2f)
                            // The groove in which the charge of the battery will lie.
                            steel *= 1f - 0.85f * grain.edge(abs(near + one.half) - 1.05f)
                            wire = 0.05f
                        } else {
                            val middle = (1f - (near + one.half) / one.half).coerceIn(0f, 1f)
                            steel = (0.20f + 0.5f * key * key) * (0.30f - 0.2f * one.bright)
                            wire = (0.16f + 0.84f * one.bright) * (0.55f + 0.45f * middle)
                            white = 0.55f * one.bright * middle * middle
                        }
                    }
                    var plate = 0f
                    var leg = 0f
                    for (p in tile.plates) {
                        val d = maxOf(abs(x - p.x) - p.w, abs(y - p.y) - p.h)
                        if (p.leg) leg = maxOf(leg, grain.edge(d) * (0.6f + 0.3f * (-d).coerceIn(0f, 1f))) else plate = maxOf(plate, grain.edge(d))
                    }
                    var colour = 255 shl 24
                    for (c in 0..2) {
                        var v = light[c] * base * 0.30f + base * base * 0.32f + GROUND[c] * (0.4f + sheen)
                        v += (steel * STEEL[c] + light[c] * wire + white - v) * cover
                        v += (light[c] * 0.85f + 0.25f - v) * rim
                        if (leg > 0f) v += (leg * STEEL[c] - v) * minOf(1f, leg * 1.7f)
                        v += (0.75f + 0.25f * light[c] - v) * plate
                        colour = colour or ((v.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl (16 - 8 * c))
                    }
                    out[row * wide + column] = colour
                    dark[row * wide + column] = (cover * 127f).toInt().toByte()
                    shine[part * cells + column / step] += rim * 0.8f + plate * 0.9f + if (one != null && !one.rail) cover * (0.10f + 0.75f * one.bright) else 0f
                }
            }
        }
        val each = 1f / (step * step)
        for (i in shine.indices) shine[i] *= each
        val close = spread(shine, cells, rows, 2.62f * unit / step)
        val far = spread(shine, cells, rows, 9.7f * unit / step)
        for (i in close.indices) close[i] = close[i] * 0.30f + far[i] * 0.42f
        IntStream.range(0, tall).parallel().forEach { row ->
            val v = ((row + 0.5f) / step - 0.5f).coerceIn(0f, rows - 1f)
            val j = v.toInt().coerceAtMost(maxOf(0, rows - 2))
            val down = v - j
            val next = if (rows > 1) cells else 0
            for (column in 0 until wide) {
                val u = ((column + 0.5f) / step - 0.5f).coerceIn(0f, cells - 1f)
                val i = u.toInt().coerceAtMost(maxOf(0, cells - 2))
                val aside = u - i
                val n = j * cells + i
                val top = close[n] + (close[n + 1] - close[n]) * aside
                val low = close[n + next] + (close[n + next + 1] - close[n + next]) * aside
                val much = (top + (low - top) * down) * (1f - dark[row * wide + column] / 127f * 0.7f) * 255f
                val at = row * wide + column
                val was = out[at]
                val r = minOf(255, (was shr 16 and 255) + (light[0] * much + 0.5f).toInt())
                val g = minOf(255, (was shr 8 and 255) + (light[1] * much + 0.5f).toInt())
                val b = minOf(255, (was and 255) + (light[2] * much + 0.5f).toInt())
                out[at] = (255 shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, wide, tall, Bitmap.Config.ARGB_8888)
    }

    private fun bell(x: Float) = exp(-x * x)

    /** [of] as light spreads it, [wide] cells far. */
    private fun spread(of: FloatArray, cells: Int, rows: Int, wide: Float): FloatArray {
        val reach = ceil(wide * 3f).toInt()
        val part = FloatArray(reach + 1) { exp(-it * it / (2f * wide * wide)) }
        val sum = part.sum() * 2f - part[0]
        for (i in part.indices) part[i] /= sum
        val half = FloatArray(of.size)
        IntStream.range(0, rows).parallel().forEach { y ->
            for (x in 0 until cells) {
                var all = of[y * cells + x] * part[0]
                for (i in 1..reach) all += (of[y * cells + maxOf(0, x - i)] + of[y * cells + minOf(cells - 1, x + i)]) * part[i]
                half[y * cells + x] = all
            }
        }
        val whole = FloatArray(of.size)
        IntStream.range(0, rows).parallel().forEach { y ->
            for (i in -reach..reach) {
                val from = (y + i).coerceIn(0, rows - 1) * cells
                val much = part[abs(i)]
                for (x in 0 until cells) whole[y * cells + x] += half[from + x] * much
            }
        }
        return whole
    }

    private const val BLOCK = 24

    /** How much of a bank's corner is cut off. */
    private const val CUT = 7f
    private val STEEL = floatArrayOf(0.93f, 1f, 1.02f)
    private val GROUND = floatArrayOf(0.010f, 0.016f, 0.012f)
}

/** The light that runs in a wire: a head and the tail behind it, painted once as a picture. It runs downwards in it. */
internal object Comet {
    /** How long the tail is and how far the glow reaches ahead, in points. */
    const val TAIL = 64f
    const val AHEAD = 9f
    private const val ASIDE = 9f

    fun paint(unit: Float, hue: Color): Bitmap {
        val wide = ceil(ASIDE * unit).toInt() * 2
        val high = ceil((TAIL + AHEAD) * unit).toInt()
        val out = IntArray(wide * high)
        for (row in 0 until high) for (column in 0 until wide) {
            val x = (column + 0.5f - wide / 2f) / unit
            val y = (row + 0.5f) / unit - TAIL
            val strong = (1f + minOf(y, 0f) / TAIL).coerceIn(0f, 1f).let { it * it * 1.2f }
            val d = hypot(x, maxOf(y, 0f))
            val fade = (1f - d / ASIDE).coerceIn(0f, 1f)
            val glow = (0.46f * exp(-(d / 2.2f).pow(2)) + 0.24f * exp(-(d / 5f).pow(2))) * fade
            val core = (0.5f - (d - 0.85f) * unit).coerceIn(0f, 1f)
            val white = (0.5f - (d - 0.6f) * unit).coerceIn(0f, 1f) * ((strong - 0.25f) * 0.95f).coerceIn(0f, 1f)
            val alpha = (maxOf(glow, core) * strong).coerceIn(0f, 1f)
            fun byte(c: Float) = ((c + (1f - c) * white) * 255f + 0.5f).toInt()
            out[row * wide + column] = ((alpha * 255f + 0.5f).toInt() shl 24) or (byte(hue.red) shl 16) or (byte(hue.green) shl 8) or byte(hue.blue)
        }
        return Bitmap.createBitmap(out, wide, high, Bitmap.Config.ARGB_8888)
    }
}

/** What an icon sits in: ten legs of metal and the light round it, painted once as a picture. */
internal object Socket {
    fun margin(wide: Int) = ceil(wide * 0.16f).toInt()

    fun paint(wide: Int, hue: Color, waits: Boolean): Bitmap {
        val out = margin(wide)
        val all = wide + out * 2
        val part = wide / 61f
        val corner = wide * Ios.ICON_CORNER
        val pixels = IntArray(all * all)
        val metal = if (waits) floatArrayOf(hue.red * 0.45f + 0.55f, hue.green * 0.45f + 0.55f, hue.blue * 0.45f + 0.55f) else floatArrayOf(0.62f, 0.70f, 0.65f)
        for (row in 0 until all) for (column in 0 until all) {
            val x = column + 0.5f - all / 2f
            val y = row + 0.5f - all / 2f
            val ax = abs(x) - wide / 2f + corner
            val ay = abs(y) - wide / 2f + corner
            val d = hypot(maxOf(ax, 0f), maxOf(ay, 0f)) + minOf(maxOf(ax, ay), 0f) - corner
            // Well under the icon nothing is needed.
            if (d < -4f * part) continue
            val reach = if (waits) 9.4f * part else 6f * part
            val far = (1f - maxOf(d, 0f) / reach).coerceIn(0f, 1f)
            val glow = (if (waits) 0.62f else 0.32f) * far * far
            var leg = 0f
            var shade = 0f
            for (n in -2..2) {
                val lx = abs(abs(x) - wide / 2f - 0.95f * part) - 2.95f * part
                val ly = y - n * 7f * part
                val e = (0.5f - maxOf(lx, abs(ly) - 1.5f * part)).coerceIn(0f, 1f)
                if (e > leg) {
                    leg = e
                    shade = if (ly < -0.3f * part && ly > -1.15f * part) 0.55f else 0f
                }
            }
            val alpha = leg + glow * (1f - leg)
            if (alpha <= 0.002f) continue
            fun byte(light: Float, steel: Float) = (((steel + (1f - steel) * shade) * leg + light * glow * (1f - leg)) / alpha * 255f + 0.5f).toInt().coerceIn(0, 255)
            pixels[row * all + column] = ((alpha * 255f + 0.5f).toInt() shl 24) or (byte(hue.red, metal[0]) shl 16) or (byte(hue.green, metal[1]) shl 8) or byte(hue.blue, metal[2])
        }
        return Bitmap.createBitmap(pixels, all, all, Bitmap.Config.ARGB_8888)
    }
}
