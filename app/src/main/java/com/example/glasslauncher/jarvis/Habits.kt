package com.example.glasslauncher.jarvis

import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

internal fun DataOutputStream.numbers(all: FloatArray) = all.forEach { writeFloat(it) }

/** Anything that is no number at all makes the whole memory unreadable, and he begins anew instead of going on with it. */
internal fun DataInputStream.numbers(into: FloatArray) {
    for (i in into.indices) into[i] = readFloat().also { require(it.isFinite()) }
}

/** Averages by weekday and hour. Where little is known about a Tuesday at four, every day at four answers, and where that is little too, what he came with. */
internal class Table(private val factory: FloatArray, private val trustDay: Float, private val trustAll: Float) {
    private val sum = FloatArray(7 * 24)
    private val many = FloatArray(7 * 24)
    private val sumAll = FloatArray(24)
    private val manyAll = FloatArray(24)

    fun add(day: Int, hour: Int, value: Float, weight: Float) {
        sum[day * 24 + hour] += value * weight
        many[day * 24 + hour] += weight
        sumAll[hour] += value * weight
        manyAll[hour] += weight
    }

    /** [scale] is how this owner differs from the one he came with. */
    fun at(day: Int, hour: Int, scale: Float = 1f): Float {
        val all = (sumAll[hour] + factory[hour] * scale * trustAll) / (manyAll[hour] + trustAll)
        return (sum[day * 24 + hour] + all * trustDay) / (many[day * 24 + hour] + trustDay)
    }

    fun save(to: DataOutputStream) = listOf(sum, many, sumAll, manyAll).forEach { to.numbers(it) }

    fun load(from: DataInputStream) = listOf(sum, many, sumAll, manyAll).forEach { from.numbers(it) }

    fun fade(by: Float) {
        for (i in sum.indices) { sum[i] *= by; many[i] *= by }
        for (i in 0 until 24) { sumAll[i] *= by; manyAll[i] *= by }
    }
}

/** What he came with about an average owner: percent used in each hour, and how often the charger is taken in each. */
internal class Factory(val drain: FloatArray, val plug: FloatArray, val plugByLevel: FloatArray)

/**
 * What he has noticed about the battery: how fast it goes at which hour, and when the charger is taken. It is told the time, the level and whether the phone is charging,
 * and keeps averages of these and no record of what was done when.
 */
internal class Habits(private val factory: Factory) {
    private val drain = Table(factory.drain, 3f, 4f)
    private val plug = Table(factory.plug, 5f, 7f)
    private val levelPlugs = FloatArray(LEVELS)
    private val levelHours = FloatArray(LEVELS)
    private var used = 0f
    private var usual = 0f
    /** Today, and the hours just gone. */
    private var today = 0f
    private var todayUsual = 0f
    private val lately = FloatArray(24)
    private var at = 0
    private var before = -1f
    private var wasPlugged = false
    private var lastDay = -1
    var days = 0
        private set
    /** Hours since it was last on the charger. */
    var free = 0f
        private set

    val scale: Float get() = ((used + 60f) / (usual + 60f)).coerceIn(0.3f, 3f)

    /** Called every five minutes, or whenever the level changes. */
    fun note(date: Int, day: Int, hour: Int, level: Float, charging: Boolean, minutes: Float = 5f) {
        if (date != lastDay) {
            lastDay = date
            days++
            today = 0f
            todayUsual = 0f
            drain.fade(0.97f)
            plug.fade(0.97f)
            used *= 0.97f
            usual *= 0.97f
            for (i in 0 until LEVELS) { levelPlugs[i] *= 0.97f; levelHours[i] *= 0.97f }
        }
        val share = minutes / 60f
        if (before >= 0f && !charging && !wasPlugged) {
            val gone = (before - level).coerceIn(0f, 20f)
            val expected = drain.at(day, hour, scale) * share
            drain.add(day, hour, gone / share, share)
            used += gone
            usual += factory.drain[hour] * share
            today += gone
            todayUsual += expected
            lately[at] = gone / share
            at = (at + 1) % lately.size
            plug.add(day, hour, 0f, share)
            levelHours[stage(level)] += share
            free += share
        }
        if (charging && !wasPlugged && before >= 0f) {
            plug.add(day, hour, 1f / share, share)
            levelPlugs[stage(before)] += 1f
        }
        if (charging) { free = 0f; lately.fill(-1f) }
        wasPlugged = charging
        before = level
    }

    fun save(to: DataOutputStream) {
        drain.save(to)
        plug.save(to)
        to.numbers(levelPlugs)
        to.numbers(levelHours)
        to.numbers(lately)
        to.numbers(floatArrayOf(used, usual, today, todayUsual, before, free))
        to.writeInt(at)
        to.writeBoolean(wasPlugged)
        to.writeInt(lastDay)
        to.writeInt(days)
    }

    fun load(from: DataInputStream) {
        drain.load(from)
        plug.load(from)
        from.numbers(levelPlugs)
        from.numbers(levelHours)
        from.numbers(lately)
        val some = FloatArray(6).also { from.numbers(it) }
        used = some[0]; usual = some[1]; today = some[2]; todayUsual = some[3]; before = some[4]; free = some[5]
        at = from.readInt().also { require(it in lately.indices) }
        wasPlugged = from.readBoolean()
        lastDay = from.readInt()
        days = from.readInt()
    }

    /** The phone was off or SKUI was not running. What happened meanwhile counts for nothing. */
    fun lost() {
        before = -1f
        lately.fill(-1f)
    }

    /** In how many minutes it is at ten percent if the day goes on as usual, or null if that is more than a day away. */
    fun lowIn(day: Int, hour: Int, minute: Int, level: Float): Int? {
        val now = ((today + 8f) / (todayUsual + 8f)).coerceIn(0.5f, 2f)
        var rest = level
        for (i in 0 until 26) {
            val h = hour + i
            val part = if (i == 0) 1f - minute / 60f else 1f
            val gone = drain.at((day + h / 24) % 7, h % 24, scale) * (1f + (now - 1f) * 0.8f) * part
            if (rest - gone < 10f) return ((if (i == 0) 0f else i * 60f - minute) + (rest - 10f).coerceAtLeast(0f) / gone * part * 60f).toInt()
            rest -= gone
        }
        return null
    }

    /** How fast it went in the last [ticks] of five minutes, in percent an hour. */
    fun pace(ticks: Int): Float {
        var sum = 0f
        var n = 0
        for (i in 1..ticks) { val x = lately[(at - i + lately.size) % lately.size]; if (x >= 0f) { sum += x; n++ } }
        return if (n == 0) 0f else sum / n
    }

    private fun eager(level: Float): Float {
        val s = stage(level)
        var plugs = 0f
        var hours = 0f
        for (i in 0 until LEVELS) { plugs += levelPlugs[i]; hours += levelHours[i] }
        val mean = (plugs + 1.3f) / (hours + 17f)
        val here = (levelPlugs[s] + factory.plugByLevel[s] * mean * 12f) / (levelHours[s] + 12f)
        return (here / mean).coerceIn(0.1f, 25f)
    }

    /** What is left in [hours] if nobody takes the charger. */
    fun left(day: Int, hour: Int, minute: Int, level: Float, hours: Int): Float {
        val now = ((today + 8f) / (todayUsual + 8f)).coerceIn(0.5f, 2f)
        var rest = level
        for (i in 0 until hours) { val h = hour + i; rest -= drain.at((day + h / 24) % 7, h % 24, scale) * (1f + (now - 1f) * 0.8f) }
        return rest
    }

    /** How likely it falls below ten percent before the charger is taken, counted hour by hour for a light, a usual and a heavy rest of the day. */
    fun runsLow(day: Int, hour: Int, minute: Int, level: Float): Float {
        val now = ((today + 8f) / (todayUsual + 8f)).coerceIn(0.5f, 2f)
        var all = 0f
        for (w in 0..2) {
            var rest = level
            var free = 1f
            for (i in 0 until 26) {
                val h = hour + i
                val d = (day + h / 24) % 7
                val part = if (i == 0) 1f - minute / 60f else 1f
                rest -= drain.at(d, h % 24, scale) * (1f + (now - 1f) * 0.8f) * HEAVY[w] * part
                if (rest < 10f) { all += free * SHARE[w]; break }
                free *= (1f - (plug.at(d, h % 24) * eager(rest) * part).coerceIn(0f, 0.97f))
            }
        }
        return all
    }

    /** All that the network is shown to judge whether the battery will last. */
    fun signs(day: Int, hour: Int, minute: Int, level: Float, into: FloatArray) {
        val p = runsLow(day, hour, minute, level).coerceIn(0.002f, 0.998f)
        val turn = (hour + minute / 60f) / 24f * 2f * PI.toFloat()
        val usualNow = drain.at(day, hour, scale)
        into[0] = ln(p / (1f - p)) / 3f
        into[1] = level / 50f - 1f
        into[2] = ln((pace(12) + 2f) / (usualNow + 2f))
        into[3] = ln((pace(24) + 2f) / (usualNow + 2f))
        into[4] = ln((today + 8f) / (todayUsual + 8f))
        into[5] = sin(turn)
        into[6] = cos(turn)
        into[7] = minOf(1f, days / 21f)
        into[8] = left(day, hour, minute, level, 4) / 50f - 1f
        into[9] = left(day, hour, minute, level, 8) / 50f - 1f
        into[10] = ln(scale)
        into[11] = minOf(1f, free / 16f)
        into[12] = ln(eager(level)) / 3f
        into[13] = plug.at(day, hour) * 4f
    }

    companion object {
        const val SIGNS = 14
        const val LEVELS = 6
        private val HEAVY = floatArrayOf(0.72f, 1f, 1.38f)
        private val SHARE = floatArrayOf(0.25f, 0.5f, 0.25f)
        fun stage(level: Float) = when { level < 12 -> 0; level < 20 -> 1; level < 30 -> 2; level < 45 -> 3; level < 70 -> 4; else -> 5 }
    }
}

/** When the phone is first taken up on each weekday. Days like the one asked for count more, lately counts more, and one odd morning counts little. */
internal class Mornings {
    private val seen = ArrayList<IntArray>()
    val known get() = seen.size

    fun save(to: DataOutputStream) {
        to.writeInt(seen.size)
        seen.forEach { s -> s.forEach { to.writeInt(it) } }
    }

    fun load(from: DataInputStream) = repeat(from.readInt().also { require(it in 0..84) }) { seen.add(IntArray(3) { from.readInt() }) }

    fun note(date: Int, minute: Int, alarm: Boolean) {
        seen.add(intArrayOf(date, minute, if (alarm) 1 else 0))
        if (seen.size > 84) seen.removeAt(0)
    }

    private fun weigh(date: Int, other: IntArray): Double {
        val same = date % 7 == other[0] % 7
        val age = date - other[0]
        // Whether this weekday goes with the working ones or with the free ones shows in the days themselves.
        return Math.pow(0.975, age.toDouble()) * if (same) 4.0 else if (kin(date % 7, other[0] % 7)) 1.0 else 0.06
    }

    private val mean = DoubleArray(7)
    private val count = IntArray(7)
    private var freshFor = -1

    private fun kin(a: Int, b: Int): Boolean {
        if (freshFor != seen.size + (seen.lastOrNull()?.get(0) ?: 0) * 100) {
            mean.fill(0.0); count.fill(0)
            for (s in seen) { mean[s[0] % 7] += s[1].toDouble(); count[s[0] % 7]++ }
            for (i in 0..6) if (count[i] > 0) mean[i] /= count[i].toDouble()
            freshFor = seen.size + (seen.lastOrNull()?.get(0) ?: 0) * 100
        }
        if (count[a] < 2 || count[b] < 2) return (a >= 5) == (b >= 5)
        return abs(mean[a] - mean[b]) < 38
    }

    /** The middle one of the weighed mornings, in minutes of the day, or null before he has seen three. */
    fun expect(date: Int): Int? {
        if (seen.size < 3) return null
        val w = seen.map { it[1] to weigh(date, it) }.sortedBy { it.first }
        var half = w.sumOf { it.second } / 2
        for ((m, x) in w) { half -= x; if (half <= 0) return m }
        return w.last().first
    }

    /** How likely an alarm is set for such a day. */
    fun alarm(date: Int): Double {
        var yes = 0.5
        var all = 1.0
        for (s in seen) { val w = weigh(date, s); all += w; if (s[2] == 1) yes += w }
        return yes / all
    }
}
