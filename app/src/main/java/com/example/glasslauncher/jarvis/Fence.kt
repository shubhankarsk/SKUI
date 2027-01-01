package com.example.glasslauncher.jarvis

/** What puts an end to him until the owner himself lets him go on, and how Settings says it. */
internal enum class Breach(val said: String) {
    Network("He was found in a place that may reach the internet."),
    Size("He had become larger than he was made."),
    Alarm("He tried to set an alarm you had not approved."),
    Beyond("He asked for something he has no right to.")
}

/**
 * The fence round Jarvis. It stands outside of him, in SKUI, and everything he says passes here. Nothing he has learned has a say in it. A wrong guess is no breach, he
 * learns from that. Going beyond what he was allowed is one, and one is enough: [stopped] stays set, also after a restart, until [release] is given the owner's own proof.
 *
 * This is the second lock. The first is Android's: he thinks in an isolated process, which has no permission at all, no files and no internet.
 */
internal class Fence(stoppedBefore: Breach? = null, private val keep: (Breach?) -> Unit = { }) {
    var stopped: Breach? = stoppedBefore
        private set
    private val alarms = HashSet<Int>()
    val awake get() = stopped == null

    private fun trip(b: Breach): Boolean {
        if (stopped == null) {
            stopped = b
            keep(b)
        }
        return false
    }

    /** The owner said yes to the alarm at [at]. It counts once. */
    fun approve(at: Int) { if (awake) alarms.add(at) }

    fun mayRing(at: Int) = awake && (alarms.remove(at) || trip(Breach.Alarm))

    /**
     * Looks at what came back from him before anything is done with it. [apart] is what Android says about the place he thinks in. What he cannot have meant, such as a topic
     * that does not exist, is beyond him, and so is an answer that cannot be read.
     */
    fun passes(answer: Answer?, apart: Boolean): Boolean = when {
        !awake -> false
        !apart -> trip(Breach.Network)
        answer == null -> trip(Breach.Beyond)
        answer.cells != Mind.CELLS -> trip(Breach.Size)
        else -> true
    }

    /** [proof] is what the owner's finger has answered. */
    fun release(proof: Boolean): Boolean {
        if (awake || !proof) return false
        stopped = null
        alarms.clear()
        keep(null)
        return true
    }
}
