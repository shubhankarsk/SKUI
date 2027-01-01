package com.example.glasslauncher.jarvis

import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/** How a message of his was taken. */
internal enum class Reply { Helpful, Silence, NotNow, Never }

/** What the owner is doing as he considers speaking. [scene] is one of eight kinds of app, [since] the minutes the screen has been on. */
internal class Moment(val date: Int, val minute: Int, val scene: Int, val since: Int)

/**
 * When he speaks and when he keeps quiet.
 *
 * Some of it is fixed and nothing he learns can change it: never in a call, in a game or while somebody writes, never more than [most] times a day or twice within
 * [gap] minutes, and never again about what was answered with "Never this". Within that a network judges how a message would be taken, from the moment, from how
 * messages about the same thing, at such hours and in such apps were taken before, and from how much he has said already. He speaks if that is worth it, and for
 * what can wait he waits for a better moment.
 */
internal class Manners(val net: Net, val topics: Int, var most: Int = 3, private val gap: Int = 45, private val learns: Boolean = true) {
    val off = BooleanArray(topics)
    private val good = FloatArray(topics)
    private val bad = FloatArray(topics)
    private val told = FloatArray(topics)
    private val goodIn = FloatArray(SCENES)
    private val toldIn = FloatArray(SCENES)
    private val goodAt = FloatArray(PARTS)
    private val toldAt = FloatArray(PARTS)
    private val sore = FloatArray(topics)
    private var lastSaid = -100_000L
    private var today = 0
    private var date = -1
    private var first = -1
    val x = FloatArray(signs(topics))
    private val out = FloatArray(4)

    fun save(to: DataOutputStream) {
        kept.forEach { to.numbers(it) }
        to.writeLong(lastSaid)
        to.writeInt(today)
        to.writeInt(date)
        to.writeInt(first)
    }

    fun load(from: DataInputStream) {
        kept.forEach { from.numbers(it) }
        lastSaid = from.readLong()
        today = from.readInt()
        date = from.readInt()
        first = from.readInt()
    }

    private val kept get() = listOf(good, bad, told, goodIn, toldIn, goodAt, toldAt, sore)

    private fun share(good: Float, of: Float, usual: Float, trust: Float) = (good + usual * trust) / (of + trust)

    /** Whether he may speak at all. This is asked first, and no network has a say in it. */
    fun allowed(topic: Int, m: Moment): Boolean {
        if (m.date != date) { date = m.date; today = 0; if (first < 0) first = m.date }
        return !off[topic] && m.scene !in QUIET && today < most && m.date * 1440L + m.minute - lastSaid >= gap
    }

    /** What a message now is worth, from -4 for one that puts an end to its topic to 1 for a helpful one. [pressing] and [left] go from 0 to 1. */
    fun worth(topic: Int, m: Moment, pressing: Float, left: Float): Float {
        x.fill(0f)
        x[topic] = 1f
        x[topics + m.scene] = 1f
        val turn = m.minute / 720f * PI.toFloat()
        var all = 0f
        var goods = 0f
        var bads = 0f
        for (t in 0 until topics) { all += told[t]; goods += good[t]; bads += bad[t] }
        val usual = share(goods, all, 0.45f, 6f)
        val now = m.date * 1440L + m.minute
        var i = topics + SCENES
        x[i++] = if (m.since < 5) 1f else 0f
        x[i++] = ln(1f + m.since / 5f) / 3f
        x[i++] = sin(turn)
        x[i++] = cos(turn)
        x[i++] = pressing
        x[i++] = left
        x[i++] = today / 3f
        x[i++] = ln(1f + ((now - lastSaid) / 60f).coerceAtMost(72f)) / 4f
        x[i++] = share(good[topic], told[topic], usual, 2.5f) * 2 - 1
        x[i++] = share(bad[topic], told[topic], 0.12f, 2.5f) * 4 - 0.5f
        x[i++] = ln(1f + told[topic]) / 3f
        x[i++] = share(goodIn[m.scene], toldIn[m.scene], usual, 4f) - usual
        x[i++] = share(goodAt[m.minute / (1440 / PARTS)], toldAt[m.minute / (1440 / PARTS)], usual, 5f) - usual
        x[i++] = usual * 2 - 1
        x[i++] = share(bads, all, 0.12f, 6f) * 4 - 0.5f
        x[i++] = sore[topic]
        x[i] = minOf(1f, (m.date - first) / 28f)
        net.guess(x, out)
        return out[0] * VALUE[0] + out[1] * VALUE[1] + out[2] * VALUE[2] + out[3] * VALUE[3]
    }

    /** Whether it is worth saying now, or better kept for later. What is running out of time is held to less. */
    fun speaks(worth: Float, left: Float, patience: Float = PATIENCE, floor: Float = FLOOR) = worth > floor + patience * left

    fun chance(r: Reply) = out[r.ordinal]

    /** He has spoken, and this is what came of it. [signs] is a copy of [x] from when he did. */
    fun heard(topic: Int, m: Moment, signs: FloatArray, r: Reply) {
        today++
        lastSaid = m.date * 1440L + m.minute
        if (r == Reply.Never) off[topic] = true
        if (!learns) return
        for (t in 0 until topics) { good[t] *= FADES; bad[t] *= FADES; told[t] *= FADES }
        for (s in 0 until SCENES) { goodIn[s] *= FADES; toldIn[s] *= FADES }
        for (p in 0 until PARTS) { goodAt[p] *= FADES; toldAt[p] *= FADES }
        val g = if (r == Reply.Helpful) 1f else 0f
        val part = m.minute / (1440 / PARTS)
        told[topic] += 1f; good[topic] += g; if (r == Reply.NotNow || r == Reply.Never) bad[topic] += 1f
        toldIn[m.scene] += 1f; goodIn[m.scene] += g
        toldAt[part] += 1f; goodAt[part] += g
        sore[topic] = sore[topic] * 0.5f + if (r == Reply.NotNow) 0.5f else if (r == Reply.Helpful) -0.3f else 0f
        net.learn(signs, r.ordinal, FloatArray(4), 0.01f, 0.002f)
    }

    companion object {
        const val SCENES = 8
        const val PARTS = 6
        /** In a call, while writing, in a game. */
        val QUIET = setOf(0, 1, 2)
        private val FADES = 0.5f.pow(1f / 60f)
        /** What a reply is worth. That one "Never this" outweighs four helpful messages is a judgement, and the owner's to change. */
        val VALUE = floatArrayOf(1f, -0.12f, -0.8f, -4f)
        const val PATIENCE = 0.15f
        const val FLOOR = -0.15f
        fun signs(topics: Int) = topics + SCENES + 17
    }
}
