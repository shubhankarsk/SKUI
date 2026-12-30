package com.example.glasslauncher

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Listening for "Hey Siri", in the same two steps as on iPhone: something very cheap that only notices that
 * somebody makes a sound, and behind it a neural network that only runs then. Everything here is plain
 * arithmetic on numbers held in memory. Nothing is stored and nothing leaves the phone.
 */

/** Samples in a second, in 10 ms, and in the 80 ms that the network takes at a time. */
internal const val RATE = 16000
internal const val HOP = 160
internal const val STEP = 1280

private const val BANDS = 32
private const val WINDOW = 400
private const val FFT = 512
private const val WIDTH = 96

/** Numbers of half the usual size, which halves the file. */
private fun half(bits: Int): Float {
    val sign = (bits and 0x8000) shl 16
    val power = (bits shr 10) and 0x1f
    val rest = bits and 0x3ff
    return when (power) {
        0 -> (if (sign != 0) -1f else 1f) * rest * 5.9604645e-8f
        31 -> Float.fromBits(sign or 0x7f800000 or (rest shl 13))
        else -> Float.fromBits(sign or ((power + 112) shl 23) or (rest shl 13))
    }
}

private fun DataInputStream.halves(count: Int): FloatArray {
    val raw = ByteArray(count * 2)
    readFully(raw)
    return FloatArray(count) { half(((raw[it * 2].toInt() and 0xff) shl 8) or (raw[it * 2 + 1].toInt() and 0xff)) }
}

private fun DataInputStream.floats(count: Int) = FloatArray(count) { readFloat() }

/** One step of the network: every number on the way out is a weighted sum of its neighbours on the way in. */
private class Sieve(val high: Int, val wide: Int, val from: Int, val to: Int, file: DataInputStream, base: Boolean) {
    val weights = file.halves(high * wide * from * to)
    val base = if (base) file.halves(to) else FloatArray(to)

    /** The last rows of the time before, which this step still needs. */
    private var kept = FloatArray(0)

    fun reset() = kept.fill(0f)

    /** [rows] moments of [columns] pitches with [from] numbers each go in, and as many moments come out. */
    fun run(input: FloatArray, rows: Int, columns: Int, bend: Boolean): FloatArray {
        val row = columns * from
        val before = high - 1
        val all = if (before == 0) input else {
            if (kept.size != before * row) kept = FloatArray(before * row)
            FloatArray((rows + before) * row).also {
                kept.copyInto(it)
                input.copyInto(it, before * row, 0, rows * row)
                it.copyInto(kept, 0, rows * row, (rows + before) * row)
            }
        }
        val out = FloatArray(rows * columns * to)
        val side = wide / 2
        for (t in 0 until rows) for (f in 0 until columns) {
            val at = (t * columns + f) * to
            base.copyInto(out, at)
            for (k in 0 until high) for (j in 0 until wide) {
                val g = f + j - side
                if (g < 0 || g >= columns) continue
                val source = (t + k) * row + g * from
                var w = (k * wide + j) * from * to
                for (i in 0 until from) {
                    add(out, at, weights, w, all[source + i], to)
                    w += to
                }
            }
            if (bend) for (o in at until at + to) {
                val x = out[o]
                out[o] = if (x >= 0f) x else max(x * 0.2f, -0.4f)
            }
        }
        return out
    }

    /** Written so that Android turns it into instructions that do four at a time. */
    private fun add(out: FloatArray, at: Int, weights: FloatArray, from: Int, by: Float, count: Int) {
        for (o in 0 until count) out[at + o] += weights[from + o] * by
    }
}

/** The largest of every [high] by [wide] neighbours. */
private fun largest(input: FloatArray, rows: Int, columns: Int, deep: Int, high: Int, wide: Int): FloatArray {
    val out = FloatArray(rows / high * (columns / wide) * deep)
    var at = 0
    for (t in 0 until rows / high) for (f in 0 until columns / wide) for (c in 0 until deep) {
        var most = -Float.MAX_VALUE
        for (k in 0 until high) for (j in 0 until wide) most = max(most, input[((t * high + k) * columns + f * wide + j) * deep + c])
        out[at++] = most
    }
    return out
}

/**
 * Turns sound into a description of what is being said, 96 numbers for every 80 ms, each knowing the last three
 * quarters of a second. The network is Google's speech_embedding, which learned from two hundred million clips.
 * It is run here as a stream: what was worked out for the last step is kept rather than worked out again.
 */
internal class SpeechNet(file: DataInputStream) {
    private class Stage(val sieves: List<Sieve>, val high: Int, val wide: Int)

    private val stages: List<Stage>
    private val last: Sieve
    private val bandStart = IntArray(BANDS)
    private val bandWeights: Array<FloatArray>
    private val window = FloatArray(WINDOW) { (0.5 - 0.5 * cos(2.0 * PI * it / WINDOW)).toFloat() }
    private val turnCos = FloatArray(FFT / 2) { cos(2.0 * PI * it / FFT).toFloat() }
    private val turnSin = FloatArray(FFT / 2) { -sin(2.0 * PI * it / FFT).toFloat() }
    private val real = FloatArray(FFT)
    private val imaginary = FloatArray(FFT)

    init {
        fun across(from: Int, to: Int) = Sieve(1, 3, from, to, file, true)
        fun along(deep: Int) = Sieve(3, 1, deep, deep, file, true)
        stages = listOf(
            Stage(listOf(Sieve(3, 3, 1, 24, file, true), across(24, 24), along(24)), 2, 2),
            Stage(listOf(across(24, 48), along(48), across(48, 48), along(48)), 1, 2),
            Stage(listOf(across(48, 72), along(72), across(72, 72), along(72)), 2, 2),
            Stage(listOf(across(72, 96), along(96), across(96, 96), along(96)), 1, 2),
            Stage(listOf(across(96, 96), along(96), across(96, 96), along(96)), 2, 2)
        )
        last = Sieve(3, 1, 96, 96, file, false)
        bandWeights = Array(BANDS) {
            bandStart[it] = file.readUnsignedShort()
            file.floats(file.readUnsignedShort())
        }
    }

    fun reset() {
        stages.forEach { stage -> stage.sieves.forEach { it.reset() } }
        last.reset()
    }

    /** How loud each of 32 bands of pitch is over the 25 ms of [sound] that start at [at]. */
    fun bands(sound: ShortArray, at: Int, into: FloatArray, row: Int) {
        real.fill(0f)
        imaginary.fill(0f)
        for (i in 0 until WINDOW) real[i] = sound[at + i] * window[i]
        transform()
        for (band in 0 until BANDS) {
            var sum = 0f
            val weights = bandWeights[band]
            val start = bandStart[band]
            for (k in weights.indices) {
                val bin = start + k
                sum += weights[k] * (real[bin] * real[bin] + imaginary[bin] * imaginary[bin])
            }
            into[row * BANDS + band] = log10(max(sum, 1f)) + 2f
        }
    }

    /** The usual fast Fourier transform. */
    private fun transform() {
        var j = 0
        for (i in 1 until FFT) {
            var bit = FFT shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) real[i] = real[j].also { real[j] = real[i] }
        }
        var size = 2
        while (size <= FFT) {
            val middle = size / 2
            val stride = FFT / size
            for (start in 0 until FFT step size) for (k in 0 until middle) {
                val c = turnCos[k * stride]
                val s = turnSin[k * stride]
                val a = start + k
                val b = a + middle
                val x = real[b] * c - imaginary[b] * s
                val y = real[b] * s + imaginary[b] * c
                real[b] = real[a] - x
                imaginary[b] = imaginary[a] - y
                real[a] += x
                imaginary[a] += y
            }
            size *= 2
        }
    }

    /** The next eight moments of [bands] give the next description. The first nine after a reset know too little. */
    fun step(bands: FloatArray): FloatArray {
        var rows = 8
        var columns = BANDS
        var now = bands
        for (stage in stages) {
            for (sieve in stage.sieves) now = sieve.run(now, rows, columns, true)
            now = largest(now, rows, columns, stage.sieves.last().to, stage.high, stage.wide)
            rows /= stage.high
            columns /= stage.wide
        }
        return last.run(now, rows, columns, false)
    }
}

/**
 * The cheap first step. It compares how loud each hundredth of a second is with how quiet the room has been, and
 * in a silent room it is all that ever runs: about as much work as adding up the sound itself.
 */
internal class Gate {
    private var quiet = -1f
    private var left = 0
    private var before = 0f

    fun reset() {
        quiet = -1f
        left = 0
        before = 0f
    }

    fun open(piece: ShortArray): Boolean {
        var loud = 0
        for (part in 0 until STEP / HOP) {
            var sum = 0f
            for (i in part * HOP until (part + 1) * HOP) {
                val now = piece[i].toFloat()
                // Rumble, from a table or the wind, lies low and changes slowly. A voice does not.
                val quick = now - before + 0.05f * now
                before = now
                sum += quick * quick
            }
            val level = sqrt(sum / HOP)
            if (quiet < 0f) quiet = max(level, 1f)
            if (level > max(quiet * 1.7f, 12f)) loud++
            quiet = if (level < quiet) quiet + (level - quiet) * 0.25f else quiet * 1.0025f + 0.002f
        }
        if (loud >= 2) left = HOLD else if (left > 0) left--
        return left > 0
    }

    private companion object {
        /** Goes on for 0.8 seconds after the last sound, or it would shut between two words. */
        const val HOLD = 10
    }
}

/** The last step: how sure it is that the past second and a half held "Hey Siri". Trained for SKUI, twice over, and averaged. */
internal class Word(file: DataInputStream) {
    val span = file.readUnsignedShort()
    private val usual = file.floats(WIDTH)
    private val spread = file.floats(WIDTH)

    private inner class Head(file: DataInputStream) {
        private val first = file.readUnsignedShort()
        private val second = file.readUnsignedShort()
        private val w1 = file.floats(WIDTH * first)
        private val b1 = file.floats(first)
        private val w2 = file.floats(first * span * second)
        private val b2 = file.floats(second)
        private val w3 = file.floats(second)
        private val b3 = file.readFloat()
        private val middle = FloatArray(first * span)

        fun of(sights: FloatArray): Float {
            for (t in 0 until span) for (o in 0 until first) {
                var sum = b1[o]
                for (i in 0 until WIDTH) sum += sights[t * WIDTH + i] * w1[i * first + o]
                middle[t * first + o] = max(sum, 0f)
            }
            var out = b3
            for (o in 0 until second) {
                var sum = b2[o]
                for (i in middle.indices) sum += middle[i] * w2[i * second + o]
                out += max(sum, 0f) * w3[o]
            }
            return out
        }
    }

    private val heads = List(file.readUnsignedShort()) { Head(file) }

    /** Makes the 96 numbers comparable with each other. */
    fun level(sight: FloatArray) = FloatArray(WIDTH) { (sight[it] - usual[it]) / spread[it] }

    /** From about -15, certainly not, to 15, certainly. Even odds are 0. [sights] is [span] times 96 numbers, oldest first. */
    fun of(sights: FloatArray): Float {
        var sum = 0f
        heads.forEach { sum += it.of(sights) }
        return sum / heads.size
    }
}

/**
 * The step before the network, as on an iPhone: a listener of 45,000 numbers that runs whenever there is a sound, and wakes the
 * network only when something was at least a little like "Hey Siri". It takes a hundredth of the work and lets almost no real one pass.
 */
internal class Scout(file: DataInputStream) {
    val span = file.readUnsignedShort()
    private val first = file.readUnsignedShort()
    private val second = file.readUnsignedShort()
    private val w1 = file.halves(span * EACH * first)
    private val b1 = file.floats(first)
    private val w2 = file.halves(first * second)
    private val b2 = file.floats(second)
    private val w3 = file.floats(second)
    private val b3 = file.readFloat()
    private val a = FloatArray(first)
    private val b = FloatArray(second)

    /** Takes from the [bands] of 80 ms at [from] what it needs: two moments, 16 pitches. */
    fun outline(bands: FloatArray, from: Int, into: FloatArray, at: Int) {
        for (half in 0 until 2) for (pitch in 0 until 16) {
            var sum = 0f
            for (row in half * 4 until half * 4 + 4) sum += bands[from + row * BANDS + pitch * 2] + bands[from + row * BANDS + pitch * 2 + 1]
            into[at + half * 16 + pitch] = sum / 8f
        }
    }

    /** How likely the last [span] outlines held it. How loud it was makes no difference. */
    fun of(outlines: FloatArray): Float {
        var mean = 0f
        for (value in outlines) mean += value
        mean /= outlines.size
        b1.copyInto(a)
        for (i in outlines.indices) {
            val by = outlines[i] - mean
            val row = i * first
            for (o in 0 until first) a[o] += w1[row + o] * by
        }
        b2.copyInto(b)
        for (i in 0 until first) {
            val by = a[i]
            if (by <= 0f) continue
            val row = i * second
            for (o in 0 until second) b[o] += w2[row + o] * by
        }
        var out = b3
        for (i in 0 until second) if (b[i] > 0f) out += w3[i] * b[i]
        return out
    }

    companion object {
        const val EACH = 32
    }
}

/** Everything together: takes in sound 80 ms at a time and says when "Hey Siri" was in it. */
internal class Wake(stream: InputStream) {
    private val file = DataInputStream(stream.buffered(1 shl 16))
    private val net = SpeechNet(file)
    private val word = Word(file)
    private val scout = Scout(file)
    private val gate = Gate()
    val size = word.span * WIDTH

    /** Off while the owner's voice is learned, when nothing may be missed and it is over in a minute. */
    var sparing = true

    var owner: Owner? = null
        set(value) {
            field = value
            // Whoever says it in a way the network is less sure of, for which an accent is enough, must not have to be surer than they can be.
            allowance = if (value == null) 0f else (3f - value.usual(word::of)).coerceIn(0f, 2.5f)
        }
    private var allowance = 0f

    /** 0 to 2, from strict to easy. */
    var ease = 1

    /** The last [BEFORE] pieces, and the little that the next step needs of the one before them. */
    private val sound = ShortArray(BEFORE * STEP + REST)
    private val bands = FloatArray(8 * BANDS)
    /** What the pieces of [sound] look like as pitches, for those that somebody asked about. */
    private val seen = FloatArray(BEFORE * 8 * BANDS)
    private val known = BooleanArray(BEFORE)
    private val outlines = FloatArray(scout.span * Scout.EACH)
    private var left = 0
    private val sights = FloatArray(size)
    private var steps = 0

    /** Whether somebody is making a sound, so that the network runs. */
    var awake = false
        private set

    /** Whether the room is quiet, so that whoever reads the microphone may take its time. */
    var idle = true
        private set

    /** How much work it has been: pieces heard, looked at by the scout, and by the network. */
    val work = IntArray(3)

    /** How sure it was just now. See [Word.of]. */
    var sure = NEVER
        private set

    fun reset() {
        gate.reset()
        sound.fill(0)
        known.fill(false)
        awake = false
        idle = true
        left = 0
        sure = NEVER
    }

    /** What the network made of the last second and a half. */
    fun sights(): FloatArray = sights.copyOf()

    fun hear(piece: ShortArray): Boolean {
        sound.copyInto(sound, 0, STEP, sound.size)
        piece.copyInto(sound, sound.size - STEP)
        seen.copyInto(seen, 0, 8 * BANDS, seen.size)
        known.copyInto(known, 0, 1, known.size)
        known[BEFORE - 1] = false
        sure = NEVER
        work[0]++
        idle = !gate.open(piece)
        if (idle) {
            awake = false
            left = 0
            return false
        }
        if (sparing) {
            if (guess() > SCOUT) left = STAY else if (left > 0) left--
            if (left == 0) {
                awake = false
                return false
            }
        }
        if (awake) {
            look(BEFORE - 1)
            return steps >= 9 + word.span && judge()
        }
        // Goes back to before the sound began, since the network has to know what came before a word.
        awake = true
        steps = 0
        net.reset()
        var called = false
        for (back in 0 until BEFORE) {
            look(back)
            if (steps >= 9 + word.span && judge()) called = true
        }
        return called
    }

    /** What the scout makes of the last second. */
    private fun guess(): Float {
        work[1]++
        for (k in 0 until scout.span) {
            val at = BEFORE - scout.span + k
            pitches(at)
            scout.outline(seen, at * 8 * BANDS, outlines, k * Scout.EACH)
        }
        return scout.of(outlines)
    }

    /** Whether what the network has just seen was "Hey Siri" from its owner. */
    private fun judge(): Boolean {
        val now = word.of(sights)
        if (now > sure) sure = now
        val mine = owner
        // Without having heard its owner it has to be surer. With it, sounding like them helps, and not sounding like them hurts.
        return if (mine == null) now > 3f else now + LIKENESS * (mine.like(sights) - 0.4f) > LIMITS[ease.coerceIn(LIMITS.indices)] - allowance
    }

    private fun pitches(at: Int) {
        if (known[at]) return
        known[at] = true
        for (row in 0 until 8) net.bands(sound, at * STEP + row * HOP, seen, at * 8 + row)
    }

    private fun look(at: Int) {
        work[2]++
        pitches(at)
        seen.copyInto(bands, 0, at * 8 * BANDS, (at + 1) * 8 * BANDS)
        val sight = word.level(net.step(bands))
        sights.copyInto(sights, 0, WIDTH, size)
        sight.copyInto(sights, size - WIDTH)
        steps++
    }

    companion object {
        const val NEVER = -99f
        private const val LIKENESS = 10f
        private val LIMITS = floatArrayOf(3f, 1.5f, 0f)
        private const val BEFORE = 22
        /** From here on the scout wakes the network, which then stays for 0.4 seconds more. */
        private const val SCOUT = -1f
        private const val STAY = 5
        private const val REST = WINDOW - HOP
    }
}

/** What the owner's own "Hey Siri" looks like to the network, five times over. */
internal class Owner(private val takes: List<FloatArray>) {
    private val lengths = takes.map { take -> length(take) }

    private fun length(of: FloatArray): Float {
        var sum = 0f
        for (value in of) sum += value * value
        return sqrt(sum).coerceAtLeast(1e-6f)
    }

    /** How sure [judge] is of the middle one of them. */
    fun usual(judge: (FloatArray) -> Float): Float = takes.map(judge).sorted().let { if (it.isEmpty()) 3f else it[it.size / 2] }

    /** How much [sights] looks like the nearest of them: 1 is the same, and 0.1 is what other words come to. */
    fun like(sights: FloatArray): Float {
        val own = length(sights)
        var best = -1f
        takes.forEachIndexed { index, take ->
            if (take.size != sights.size) return@forEachIndexed
            var sum = 0f
            for (i in take.indices) sum += take[i] * sights[i]
            best = max(best, sum / (own * lengths[index]))
        }
        return best
    }

    fun write(file: File) = DataOutputStream(file.outputStream().buffered()).use { out ->
        out.writeShort(takes.size)
        takes.forEach { take ->
            out.writeShort(take.size)
            take.forEach(out::writeFloat)
        }
    }

    companion object {
        fun read(file: File): Owner? = runCatching {
            DataInputStream(file.inputStream().buffered()).use { from -> Owner(List(from.readUnsignedShort()) { from.floats(from.readUnsignedShort()) }) }
        }.getOrNull()
    }
}

/** Waits for the owner to say the phrase while it is being taught. */
internal class Learner(private val wake: Wake) {
    init {
        wake.sparing = false
    }

    enum class Heard { Nothing, Name, Else }

    private var best = Wake.NEVER
    private var kept = FloatArray(0)
    private var since = 0
    private var voiced = 0

    fun hear(piece: ShortArray): Heard {
        wake.hear(piece)
        if (!wake.awake) {
            // Whatever it was is over. A cough or a chair does not count as a try.
            val tried = voiced > 14 && best < ENOUGH
            voiced = 0
            best = Wake.NEVER
            return if (tried) Heard.Else else Heard.Nothing
        }
        voiced++
        since++
        if (wake.sure > best) {
            best = wake.sure
            kept = wake.sights()
            since = 0
        }
        if (best < ENOUGH || since < 3) return Heard.Nothing
        best = Wake.NEVER
        voiced = 0
        return Heard.Name
    }

    fun take(): FloatArray = kept

    private companion object {
        /** Lower than for waking up, because here it is known what is being said. */
        const val ENOUGH = -1f
    }
}
