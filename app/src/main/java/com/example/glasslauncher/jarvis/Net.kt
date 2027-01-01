package com.example.glasslauncher.jarvis

import java.nio.ByteBuffer
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * A small neural network: one hidden layer, and a straight way past it. It tells how likely each of [outs] answers is. Everything is counted here, so it needs no
 * library, no graphics chip and nothing from outside the phone.
 *
 * It comes trained. On the phone it goes on learning with [learn], but is held to what it came with, so that one odd week does not turn it round. It never gets larger: with
 * the days of a single owner a larger one did no better in any of 600 trials (docs/JARVIS.md).
 */
internal class Net(val ins: Int, val hidden: Int, val outs: Int, seed: Long = 1) {
    val inner = FloatArray(hidden * (ins + 1))
    val outer = FloatArray(outs * (hidden + 1))
    val past = FloatArray(outs * ins)
    private val parts get() = arrayOf(inner, outer, past)
    private var factory: Array<FloatArray>? = null
    private val h = FloatArray(hidden)
    private val back = FloatArray(hidden)

    init {
        val random = Random(seed)
        val spread = 1f / sqrt(ins.toFloat())
        for (i in inner.indices) inner[i] = random.nextGaussian().toFloat() * spread
        for (i in outer.indices) outer[i] = random.nextGaussian().toFloat() * 0.05f
    }

    val size get() = inner.size + outer.size + past.size

    /** How likely each answer is, written into [to]. */
    fun guess(x: FloatArray, to: FloatArray) {
        for (j in 0 until hidden) {
            var at = j * (ins + 1)
            var sum = inner[at + ins]
            for (i in 0 until ins) sum += inner[at++] * x[i]
            h[j] = tanh(sum)
        }
        var top = Float.NEGATIVE_INFINITY
        for (k in 0 until outs) {
            var sum = outer[k * (hidden + 1) + hidden]
            for (j in 0 until hidden) sum += outer[k * (hidden + 1) + j] * h[j]
            for (i in 0 until ins) sum += past[k * ins + i] * x[i]
            to[k] = sum
            if (sum > top) top = sum
        }
        var all = 0f
        for (k in 0 until outs) { to[k] = exp(to[k] - top); all += to[k] }
        for (k in 0 until outs) to[k] /= all
    }

    /** Adds to [into] how each weight would have to change for [answer] to have been likelier, [weight] times. Returns how surprised it was. */
    fun blame(x: FloatArray, answer: Int, out: FloatArray, into: Array<FloatArray>, weight: Float = 1f): Float {
        guess(x, out)
        val surprise = -ln(maxOf(out[answer], 1e-7f))
        back.fill(0f)
        for (k in 0 until outs) {
            val off = (out[k] - if (k == answer) 1f else 0f) * weight
            val at = k * (hidden + 1)
            for (j in 0 until hidden) { into[1][at + j] += off * h[j]; back[j] += off * outer[at + j] }
            into[1][at + hidden] += off
            for (i in 0 until ins) into[2][k * ins + i] += off * x[i]
        }
        for (j in 0 until hidden) {
            val off = back[j] * (1f - h[j] * h[j])
            val at = j * (ins + 1)
            for (i in 0 until ins) into[0][at + i] += off * x[i]
            into[0][at + ins] += off
        }
        return surprise * weight
    }

    fun blank() = Array(3) { FloatArray(parts[it].size) }

    private var slip: Array<FloatArray>? = null

    /** One thing that really happened, learned on the phone. [pull] draws every weight back toward what it came with. */
    fun learn(x: FloatArray, answer: Int, out: FloatArray, step: Float, pull: Float) {
        val from = factory ?: Array(3) { parts[it].copyOf() }.also { factory = it }
        val change = slip ?: blank().also { slip = it }
        change.forEach { it.fill(0f) }
        blame(x, answer, out, change)
        for (p in 0..2) { val w = parts[p]; for (i in w.indices) w[i] -= step * change[p][i].coerceIn(-2f, 2f) + pull * (w[i] - from[p][i]) }
    }

    fun twin() = Net(ins, hidden, outs).also { n ->
        for (p in 0..2) parts[p].copyInto(n.parts[p])
        n.factory = factory?.let { f -> Array(3) { f[it].copyOf() } }
    }

    /** From here on [learn] draws it back toward [from]. */
    fun heldTo(from: Net) = also { factory = Array(3) { p -> from.parts[p].copyOf() } }

    fun save(): ByteArray {
        val to = ByteBuffer.allocate(16 + size * 4).putInt(MARK).putInt(ins).putInt(hidden).putInt(outs)
        parts.forEach { p -> p.forEach { to.putFloat(it) } }
        return to.array()
    }

    fun same(o: Net) = ins == o.ins && hidden == o.hidden && outs == o.outs && (0..2).all { p -> parts[p].indices.all { abs(parts[p][it] - o.parts[p][it]) < 1e-7f } }

    companion object {
        private const val MARK = 0x4a525631

        /** Null if it is not whole, so that a damaged file leaves him without a skill and not with a mad one. */
        fun load(bytes: ByteArray): Net? = runCatching {
            val from = ByteBuffer.wrap(bytes)
            if (from.int != MARK) return null
            val (i, h, o) = Triple(from.int, from.int, from.int)
            if (i !in 1..256 || h !in 1..256 || o !in 2..16 || bytes.size != 16 + 4 * (h * (i + 1) + o * (h + 1) + o * i)) return null
            Net(i, h, o).also { n -> n.parts.forEach { p -> for (k in p.indices) { p[k] = from.float; if (!p[k].isFinite()) return null } } }
        }.getOrNull()
    }
}
