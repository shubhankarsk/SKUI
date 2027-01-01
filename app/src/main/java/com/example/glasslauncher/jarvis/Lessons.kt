package com.example.glasslauncher.jarvis

import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Random
import kotlin.math.ln
import kotlin.math.roundToInt

/** What has happened, kept for the weekly lesson: what he saw at the time, in numbers, and how it turned out. */
internal class Lessons(private val room: Int = 700) {
    private val xs = ArrayList<FloatArray>()
    private val ys = ArrayList<Int>()
    val size get() = xs.size

    fun note(x: FloatArray, answer: Int) {
        xs.add(x.copyOf())
        ys.add(answer)
        if (xs.size > room) { xs.removeAt(0); ys.removeAt(0) }
    }

    private fun surprise(net: Net, from: Int, to: Int): Float {
        val out = FloatArray(net.outs)
        var sum = 0f
        for (i in from until to) { net.guess(xs[i], out); sum -= ln(maxOf(out[ys[i]], 1e-6f)) }
        return sum / (to - from)
    }

    private fun studied(factory: Net, until: Int, seed: Long): Net = factory.twin().also { net ->
        val out = FloatArray(net.outs)
        val r = Random(seed)
        repeat(ROUNDS * until) { val i = r.nextInt(until); net.learn(xs[i], ys[i], out, 0.004f, 0.0005f) }
    }

    /**
     * The weekly lesson, while the phone charges. He always begins again from what he came with and goes through everything kept, so mistakes do not pile up. Unless that
     * makes him clearly better on the newest quarter, which he was not shown, he stays as he came. Null if there is too little to learn from yet.
     */
    fun hold(factory: Net, seed: Long): Net? {
        if (xs.size < 120) return null
        val cut = xs.size * 3 / 4
        return if (surprise(studied(factory, cut, seed), cut, xs.size) < surprise(factory, cut, xs.size) * SURE) studied(factory, xs.size, seed) else factory
    }

    fun save(to: DataOutputStream) {
        to.writeInt(xs.size)
        for (i in xs.indices) { xs[i].forEach { to.writeShort((it * 1000).roundToInt().coerceIn(-32000, 32000)) }; to.writeByte(ys[i]) }
    }

    fun load(from: DataInputStream, signs: Int) = repeat(from.readInt().also { require(it in 0..room) }) {
        xs.add(FloatArray(signs) { from.readShort() / 1000f })
        ys.add(from.readByte().toInt().also { require(it in 0..1) })
    }

    private companion object {
        const val ROUNDS = 6

        /** What he learned at home has to be this much better before it counts. */
        const val SURE = 0.94f
    }
}
