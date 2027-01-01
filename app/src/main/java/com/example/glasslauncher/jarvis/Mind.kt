package com.example.glasslauncher.jarvis

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/** What he may speak about. The order is kept, because he remembers by it. */
internal enum class Topic { Battery, Alarm }

/**
 * What SKUI has noticed since he last thought, in numbers only: no app, no name and no word is among them. All times are minutes of the phone's own clock since 1970.
 */
internal class Tidings(
    val now: Int, /** One of eight kinds of app. */ val scene: Int, /** Minutes since the screen was lit. */ val since: Int, /** When the next alarm rings, or 0. */ val alarm: Int,
    /** One bit for each [Topic] that is switched on. */ val topics: Int, val most: Int, val early: Boolean
) {
    /** Time, percent and 1 if it is charging. */
    val power = ArrayList<IntArray>()
    /** When the phone was laid down for the night, when it was taken up again, and 1 if an alarm had been set. */
    val nights = ArrayList<IntArray>()
    /** Which matter, and the [Reply] to it. */
    val replies = ArrayList<IntArray>()

    fun save(to: DataOutputStream) {
        intArrayOf(now, scene, since, alarm, topics, most, if (early) 1 else 0).forEach { to.writeInt(it) }
        listOf(power, nights, replies).forEach { list ->
            to.writeInt(list.size)
            list.forEach { one -> one.forEach { to.writeInt(it) } }
        }
    }

    companion object {
        fun load(from: DataInputStream): Tidings {
            val t = Tidings(from.readInt(), from.readInt().also { require(it in 0 until Manners.SCENES) }, from.readInt(), from.readInt(), from.readInt(), from.readInt(), from.readInt() == 1)
            for ((list, wide) in listOf(t.power to 3, t.nights to 3, t.replies to 2)) repeat(from.readInt().also { require(it in 0..5000) }) { list.add(IntArray(wide) { from.readInt() }) }
            return t
        }
    }
}

/** Something he wants to say. [at] is the time it is about, [matter] tells two apart, and [young] means that he has not known the owner for long. */
internal class Word(val matter: Int, val topic: Topic, val at: Int, val sure: Int, val young: Boolean)

/** What he has learned so far, for Settings. Times are minutes of the day, -1 if he does not know yet. */
internal class Report(val days: Int, val up: Int, val down: Int, val pace: Float, val said: Int, val helped: Int)

internal class Answer(val memory: ByteArray, val cells: Int, val word: Word?, /** Something is waiting for a good moment. */ val open: Boolean, val report: Report) {
    fun save(): ByteArray = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).run {
            writeInt(memory.size)
            write(memory)
            writeInt(cells)
            writeBoolean(open)
            listOf(report.days, report.up, report.down, report.said, report.helped).forEach { writeInt(it) }
            writeFloat(report.pace)
            writeBoolean(word != null)
            word?.let { w -> listOf(w.matter, w.topic.ordinal, w.at, w.sure, if (w.young) 1 else 0).forEach { writeInt(it) } }
        }
    }.toByteArray()

    companion object {
        /** Null for anything that is not exactly an answer, also if something more hangs on to its end. */
        fun load(bytes: ByteArray): Answer? = runCatching {
            val from = DataInputStream(ByteArrayInputStream(bytes))
            val memory = ByteArray(from.readInt().also { require(it in 0..bytes.size) }).also { from.readFully(it) }
            val cells = from.readInt()
            val open = from.readBoolean()
            val n = IntArray(5) { from.readInt() }
            val report = Report(n[0], n[1], n[2], from.readFloat(), n[3], n[4])
            val word = if (from.readBoolean()) Word(from.readInt(), Topic.values()[from.readInt()], from.readInt(), from.readInt().also { require(it in 0..100) }, from.readInt() == 1) else null
            require(from.available() == 0)
            Answer(memory, cells, word, open, report)
        }.getOrNull()
    }
}

/**
 * Jarvis himself. He is woken for a moment, given his memory and what has happened since, thinks once and hands both back. Between two such moments there is nothing of him
 * in the phone but a file that only SKUI can read.
 */
internal class Mind(memory: ByteArray?) {
    private val factory = Schooling.average
    private val came = Schooling.battery
    private var battery = came
    private var habits = Habits(factory)
    private var mornings = Mornings()
    private var evenings = Mornings()
    private var lessons = Lessons()
    private var manners = Manners(Schooling.manners.twin(), Topic.values().size)

    /** The last thing he was told of the battery. */
    private var lastAt = 0
    private var lastLevel = 0
    private var lastCharging = false
    /** What he saw in each hour since the charger, until it shows how that ends, and whether it has. */
    private var looks = ArrayList<FloatArray>()
    private var ended = false
    private var spokenOf = false
    private var lastLook = 0
    private var lastLesson = 0
    /** The morning the day has begun with. */
    private var upAt = 0
    private var alarmTold = 0
    private var said = 0
    private var helped = 0
    private var matter = 0
    /** What he has said and has had no answer to yet: the matter, its topic, the moment, and what he had seen. */
    private var asked: Asked? = null

    private class Asked(val matter: Int, val topic: Int, val m: Moment, val x: FloatArray)

    init { if (memory != null && runCatching { load(DataInputStream(ByteArrayInputStream(memory))) }.isFailure) forget() }

    private fun forget() {
        battery = came
        habits = Habits(factory); mornings = Mornings(); evenings = Mornings(); lessons = Lessons()
        manners = Manners(Schooling.manners.twin(), Topic.values().size)
        lastAt = 0; lastLevel = 0; lastCharging = false; looks = ArrayList(); ended = false; spokenOf = false; lastLook = 0; lastLesson = 0; upAt = 0; alarmTold = 0; said = 0; helped = 0
        matter = 0; asked = null
    }

    // ---- What happened ----

    /** The levels he is told lie apart, and what is between two of them is taken to have gone evenly. */
    private fun power(at: Int, level: Int, charging: Boolean) {
        if (lastAt == 0 || at - lastAt > LOST || at < lastAt) {
            habits.lost()
            looks.clear()
            ended = lastAt != 0
        } else {
            val steps = (at - lastAt) / 5
            for (i in 1..steps) tick(lastAt + i * 5, lastLevel + (level - lastLevel) * i / steps.toFloat(), lastCharging)
            if (steps == 0 && charging == lastCharging) return
        }
        if (charging != lastCharging || lastAt == 0) tick(at, level.toFloat(), charging)
        lastAt = at
        lastLevel = level
        lastCharging = charging
    }

    private fun tick(at: Int, level: Float, charging: Boolean) {
        val date = dateOf(at)
        habits.note(date, date % 7, at % 1440 / 60, level, charging)
        if (charging) {
            if (!ended) looks.forEach { lessons.note(it, 0) }
            looks.clear()
            ended = false
            spokenOf = false
        } else if (!ended && level < 10f) {
            looks.forEach { lessons.note(it, 1) }
            looks.clear()
            ended = true
        } else if (!ended && level > 12f && at - lastLook >= 60) {
            lastLook = at
            looks.add(seen(at, level))
        }
    }

    private fun seen(at: Int, level: Float) = FloatArray(Habits.SIGNS).also { habits.signs(dateOf(at) % 7, at % 1440 / 60, at % 60, level, it) }

    // ---- What he makes of it ----

    /** How likely the battery falls below ten percent before the charger is taken. */
    private fun low(x: FloatArray) = FloatArray(2).also { battery.guess(x, it) }[1]

    private fun answered(to: Asked, reply: Reply) {
        manners.heard(to.topic, to.m, to.x, reply)
        said++
        if (reply == Reply.Helpful) helped++
        asked = null
    }

    fun think(t: Tidings): Answer {
        for (r in t.replies) asked?.takeIf { it.matter == r[0] }?.let {
            if (r[1] in 0..3) answered(it, Reply.values()[r[1]])
            else if (r[1] == UNSAID) {
                // Nobody has seen it. It may come again at a better time.
                asked = null
                if (it.topic == Topic.Battery.ordinal) spokenOf = false else alarmTold = 0
            }
        }
        for (n in t.nights) {
            if (upAt > 0 && n[0] > upAt) evenings.note(dateOf(upAt), n[0] - startOf(dateOf(upAt)), false)
            mornings.note(dateOf(n[1]), n[1] % 1440, n[2] == 1)
            upAt = n[1]
        }
        t.power.forEach { power(it[0], it[1], it[2] == 1) }
        if (lastCharging && t.now - lastLesson >= 7 * 1440) {
            lastLesson = t.now
            battery = lessons.hold(came, t.now.toLong()) ?: came
        }

        val m = Moment(dateOf(t.now), t.now % 1440, t.scene, t.since)
        manners.most = t.most.coerceIn(0, 3)
        for (i in manners.off.indices) manners.off[i] = t.topics and (1 shl i) == 0
        // Who has said something and hears nothing for hours has his answer.
        asked?.let { if (t.now - startOf(it.m.date) - it.m.minute > 240) answered(it, Reply.Silence) }
        val open = listOfNotNull(batteryMatter(t), alarmMatter(t))
        var word: Word? = null
        if (asked == null) for (o in open.sortedByDescending { it.pressing }) {
            if (!manners.allowed(o.topic.ordinal, m)) continue
            val worth = manners.worth(o.topic.ordinal, m, o.pressing, o.left)
            if (!manners.speaks(worth, o.left, floor = if (t.early) EAGER else Manners.FLOOR)) continue
            asked = Asked(++matter, o.topic.ordinal, m, manners.x.copyOf())
            if (o.topic == Topic.Battery) spokenOf = true else alarmTold = dateOf(upAt)
            word = Word(matter, o.topic, o.at, (o.sure * 100).toInt().coerceIn(0, 100), habits.days < 14)
            break
        }
        return Answer(save(), battery.hidden * 1000 + manners.net.hidden, word, open.isNotEmpty(), report(t.now))
    }

    private class Open(val topic: Topic, val at: Int, val sure: Float, val pressing: Float, val left: Float)

    private fun batteryMatter(t: Tidings): Open? {
        if (lastCharging || spokenOf || ended || lastLevel <= 12 || habits.days <= LEARNS || t.topics and 1 == 0) return null
        val sure = low(seen(t.now, lastLevel.toFloat()))
        if (sure < if (t.early) EARLY else CAREFUL) return null
        val minutes = habits.lowIn(dateOf(t.now) % 7, t.now % 1440 / 60, t.now % 60, lastLevel.toFloat()) ?: return null
        return Open(Topic.Battery, t.now + minutes, sure, 0.5f + 0.5f * sure, ((minutes - 90) / 360f).coerceIn(0f, 1f))
    }

    private fun alarmMatter(t: Tidings): Open? {
        if (t.topics and 2 == 0 || mornings.known < 5 || upAt == 0 || t.now - upAt !in 360..1700) return null
        val today = dateOf(upAt)
        val bed = startOf(today) + (evenings.expect(today) ?: return null)
        val up = startOf(today + 1) + (mornings.expect(today + 1) ?: return null)
        if (t.now !in bed - 120..bed + 180 || t.now > up - 120 || alarmTold == today) return null
        val sure = mornings.alarm(today + 1).toFloat()
        // One that rings anywhere near is the one for tomorrow.
        if (sure < USUAL || t.alarm in t.now..up + 180) return null
        return Open(Topic.Alarm, up / 5 * 5, sure, 0.5f + 0.5f * sure, ((bed + 180 - t.now) / 300f).coerceIn(0f, 1f))
    }

    private fun report(now: Int): Report {
        val tomorrow = dateOf(if (upAt > 0) upAt else now) + 1
        return Report(habits.days, mornings.expect(tomorrow) ?: -1, evenings.expect(tomorrow - 1) ?: -1, if (habits.days > 1) habits.scale * AVERAGE else -1f, said, helped)
    }

    // ---- His memory ----

    private fun save(): ByteArray = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).run {
            writeInt(MARK)
            habits.save(this)
            mornings.save(this)
            evenings.save(this)
            lessons.save(this)
            for (net in listOf(battery, manners.net)) net.save().let { writeInt(it.size); write(it) }
            manners.save(this)
            intArrayOf(lastAt, lastLevel, if (lastCharging) 1 else 0, if (ended) 1 else 0, if (spokenOf) 1 else 0, lastLook, lastLesson, upAt, alarmTold, said, helped, matter).forEach { writeInt(it) }
            writeInt(looks.size)
            looks.forEach { numbers(it) }
            writeBoolean(asked != null)
            asked?.let { a -> intArrayOf(a.matter, a.topic, a.m.date, a.m.minute, a.m.scene, a.m.since).forEach { writeInt(it) }; numbers(a.x) }
        }
    }.toByteArray()

    private fun load(from: DataInputStream) {
        require(from.readInt() == MARK)
        habits.load(from)
        mornings.load(from)
        evenings.load(from)
        lessons.load(from, Habits.SIGNS)
        fun net(like: Net): Net = Net.load(ByteArray(from.readInt().also { require(it in 0..100_000) }).also { from.readFully(it) }).let { n ->
            requireNotNull(n).also { require(it.ins == like.ins && it.hidden == like.hidden && it.outs == like.outs) }
        }
        battery = net(came)
        manners = Manners(net(Schooling.manners).heldTo(Schooling.manners), Topic.values().size).also { it.load(from) }
        val n = IntArray(12) { from.readInt() }
        lastAt = n[0]; lastLevel = n[1]; lastCharging = n[2] == 1; ended = n[3] == 1; spokenOf = n[4] == 1; lastLook = n[5]; lastLesson = n[6]; upAt = n[7]; alarmTold = n[8]; said = n[9]; helped = n[10]
        matter = n[11]
        repeat(from.readInt().also { require(it in 0..2000) }) { looks.add(FloatArray(Habits.SIGNS).also { x -> from.numbers(x) }) }
        if (from.readBoolean()) asked = Asked(from.readInt(), from.readInt().also { require(it in manners.off.indices) }, Moment(from.readInt(), from.readInt(), from.readInt().also { require(it in 0 until Manners.SCENES) }, from.readInt()), FloatArray(manners.x.size).also { from.numbers(it) })
    }

    companion object {
        private const val MARK = 0x4a4d3031
        /** How many cells he was made with, in both of his networks. */
        const val CELLS = 20 * 1000 + 24
        /** Instead of a [Reply]: it could not be shown, so it does not count. */
        const val UNSAID = 4

        /** Days on which he only watches. */
        const val LEARNS = 3
        /** Longer than this without a word about the battery, and nobody knows what happened. */
        private const val LOST = 14 * 60
        /** How sure he has to be. On made-up owners he was wrong about once a week with the first, and once in two weeks with the second. */
        private const val EARLY = 0.35f
        private const val CAREFUL = 0.5f
        private const val USUAL = 0.8f
        /** Whoever wants to be warned early would rather hear something in vain now and then. */
        private const val EAGER = -0.3f
        /** Percent of the battery an average owner uses in an hour of the day. */
        private const val AVERAGE = 3.3f

        /** Days are counted so that 0 is a Monday, and its remainder by seven the day of the week. */
        fun dateOf(minute: Int) = minute / 1440 + 3
        fun startOf(date: Int) = (date - 3) * 1440
    }
}
