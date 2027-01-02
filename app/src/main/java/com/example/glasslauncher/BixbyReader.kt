package com.example.glasslauncher

/**
 * One piece of text in Bixby's window, and how far down it stands. [tap] when it can be tapped, [field] when it is typed into. Texts with the same [row] lie on one
 * thing that can be tapped, and [on] is whether that is ticked, or null where nobody says so.
 */
data class Said(val text: String, val top: Int, val tap: Boolean = false, val field: Boolean = false, val row: Int = -1, val on: Boolean? = null)

/** One of several things to choose from. [nth] is which one with this [title] it is. */
data class Pick(val title: String, val detail: String, val on: Boolean?, val nth: Int = 0)

/**
 * Follows what Bixby writes while it works, and tells the request from the answer. Samsung describes its window nowhere. This goes by how the words behave, and since
 * 0.29.3 by its owner's recording and copy of 2 January 2027: the bar says "Listening…", then the request as it is heard, then "Thinking…" with a list of steps above it,
 * and "Responding…" once the answer stands there.
 */
class BixbyReader {
    var asked = ""
        private set
    var answer = ""
        private set
    /** Short things that can be tapped, such as names to choose from or "Send". */
    var choices = emptyList<String>()
        private set
    /** A list of things to choose from, such as alarms. */
    var picks = emptyList<Pick>()
        private set
    var thinking = false
        private set
    /** Bixby has answered, and listens for more while the answer still stands. */
    var waits = false
        private set
    /** Bixby listens for more after an answer. */
    var turns = 0
        private set
    /** How often the request has grown, which is when a voice was heard. */
    var heard = 0
        private set

    private var old: Set<String>? = null
    /** What Bixby tells of its work, which is no answer. */
    private val steps = HashSet<String>()
    private var place = 0
    private var grew = false
    private var since = 0L

    /** Takes in what the window shows at [now], in milliseconds. */
    fun look(seen: List<Said>, now: Long) {
        val all = seen.filter { !it.field }.map { it.copy(text = tidy(it.text)) }.filter { it.text.any(Char::isLetterOrDigit) }
        val rows = rowsOf(all)
        val plain = all.filter { it !in rows.second }
        val listens = plain.any { hint(it.text, ears) }
        val works = plain.any { hint(it.text, minds) } && plain.none { hint(it.text, mouths) }
        val real = plain.filter { !hint(it.text, ears) && !hint(it.text, minds) && !hint(it.text, mouths) && !furniture(it.text) }
        val taps = real.filter { it.tap && it.text.length <= 24 && it.text.count { c -> c == ' ' } <= 3 }
        val texts = (real - taps.toSet()).distinctBy { it.text }
        val before = old ?: texts.map { it.text }.toSet().also { old = it }
        val fresh = texts.filter { it.text !in before && it.text !in steps }

        // While it thinks, short lines tell of its steps. Only something long is already the answer.
        if (works && answer.isEmpty() && fresh.none { it.text.length > STEP }) {
            if (asked.isEmpty()) fresh.firstOrNull { !step(it.text) && steps.isEmpty() }?.let { take(it, now) }
            fresh.forEach { if (it.text != asked && !follows(it)) steps.add(it.text) }
            thinking = true
            return
        }
        // Bixby has the next request in mind: what stands there now belongs to the last one, until a new word is heard.
        if (listens && answer.isNotEmpty()) {
            waits = true
            old = before + texts.map { it.text } + asked
            if (rows.first.isNotEmpty()) picks = rows.first
            return
        }
        if (waits) {
            val next = fresh.firstOrNull { it.text != answer && !answer.contains(it.text) }
            if (next == null) {
                if (rows.first.isNotEmpty()) picks = rows.first
                return
            }
            waits = false
            asked = ""
            answer = ""
            picks = emptyList()
            choices = emptyList()
            steps.clear()
            grew = false
            turns++
            take(next, now)
            return
        }
        choices = taps.map { it.text }.distinct().take(3)
        if (answer.isEmpty()) {
            val next = fresh.firstOrNull { asked.isNotEmpty() && it.text != asked && follows(it) } ?: if (asked.isEmpty()) fresh.minByOrNull { it.top }?.takeIf { it.text.length <= 160 } else null
            if (next != null) {
                if (asked.isNotEmpty()) grew = true
                take(next, now)
            }
        }
        val rest = fresh.filter { it.text != asked && !(asked.isNotEmpty() && asked.startsWith(it.text)) }
        val told = rest.sortedBy { it.top }.map { it.text }.let { all2 -> all2.filter { one -> all2.none { it != one && it.contains(one) } } }.joinToString("\n").take(900)
        picks = if (told.isNotEmpty() || answer.isNotEmpty()) rows.first else emptyList()
        if (told.isNotEmpty() && told != answer) {
            answer = told
            since = now
        } else if (told.isEmpty() && answer.isEmpty() && asked.isNotEmpty() && !grew && now - since > 2600L) {
            // Nothing came after it and it never grew: Bixby shows only its answer.
            answer = asked
            asked = ""
        }
        thinking = answer.isEmpty() && asked.isNotEmpty() && now - since > 900L
    }

    private fun take(next: Said, now: Long) {
        asked = next.text
        place = next.top
        since = now
        heard++
    }

    /** What lies in rows, as things to choose from, and the texts they were made of. One single row is a button. */
    private fun rowsOf(all: List<Said>): Pair<List<Pick>, Set<Said>> {
        // Some windows put the words of a row together themselves.
        val groups = all.filter { it.row >= 0 }.groupBy { it.row }.values.mapNotNull { lot ->
            val words = lot.flatMap { it.text.split('\n', ',').map { part -> part.trim() }.filter { part -> part.isNotEmpty() } }
            val whole = lot.size == 1 && words.size >= 2 && lot[0].text.any(Char::isDigit)
            if ((lot.size in 2..4 || whole) && words.sumOf { it.length } <= 90) Triple(lot, words, lot.firstNotNullOfOrNull { it.on }) else null
        }
        if (groups.size < 2) return emptyList<Pick>() to emptySet()
        val times = HashMap<String, Int>()
        val list = groups.sortedBy { it.first[0].top }.map { (lot, words, on) ->
            // With a date in it a comma belongs to the words.
            val parts = if (lot.size >= 2) lot.map { it.text } else words
            Pick(parts[0], parts.drop(1).joinToString(" · "), on, times.merge(parts[0], 1, Int::plus)!! - 1)
        }
        return list.take(ROWS) to groups.flatMap { it.first }.toSet()
    }

    /** Whether [next] is the request as it goes on, or as it is corrected: it begins the same way, or stands where the last one stood. */
    private fun follows(next: Said): Boolean {
        if (asked.isEmpty()) return false
        val same = next.text.lowercase().commonPrefixWith(asked.lowercase()).length
        if (same >= 4 && same >= asked.length * 0.5f) return true
        return kotlin.math.abs(next.top - place) <= 8 && next.text.length in asked.length / 2..asked.length + 60
    }

    private fun step(text: String): Boolean = text.lowercase().let { low -> doings.any { low.startsWith(it) } }

    private fun furniture(text: String): Boolean {
        val low = text.lowercase().trimEnd('.', '…', '!', '?', ':')
        return low in words || greetings.any { low.startsWith(it) } || clock.matches(low)
    }

    companion object {
        /** Steps of its work are shorter than this. */
        private const val STEP = 64
        private const val ROWS = 7
        private val ears = listOf("listening", "speak now", "go ahead", "tap to stop")
        private val minds = listOf("thinking", "searching", "processing", "working on", "analyzing", "analysing", "just a moment", "one moment", "generating")
        private val mouths = listOf("responding", "speaking", "answering")
        private val doings = listOf("okay, i", "ok, i", "on it", "accessing", "looking", "checking", "finding", "getting", "opening", "reading") + minds
        private val greetings = listOf(
            "how can i help", "what can i help", "what can i do", "ask bixby", "ask me anything", "hi, i'm bixby", "i'm bixby", "talk or type", "tap to speak", "tap the mic",
            "bixby can make", "ai can make", "results may", "check for accuracy", "powered by", "say \"hi", "say “hi"
        )
        private val clock = Regex("\\d{1,2}:\\d{2}( ?[ap]m)?")
        private val words = setOf(
            "bixby", "hi bixby", "hi, bixby", "hey siri", "close", "more options", "settings", "keyboard", "microphone", "mic", "voice", "expand", "collapse", "minimize", "stop",
            "copy", "share", "like", "dislike", "good response", "bad response", "perplexity", "source", "sources", "feedback", "back", "home", "new chat", "history", "send message",
            "message", "type a message", "navigate up", "ok", "off", "on", "gemini", "live", "bixby live", "camera", "gallery", "add", "menu", "show more", "view more", "see more"
        )
        private val pages = listOf(
            "voice wake-up", "wake-up sensitivity", "wake-up phrase", "voice registration", "respond to my voice", "language and voice", "quick commands", "labs", "privacy", "about bixby",
            "create wake-up phrase", "wake up when media", "bixby settings", "terms", "permissions"
        )

        private fun tidy(text: String) = text.replace('\u00a0', ' ').replace(Regex("[ \t]+"), " ").trim().trim('“', '”', '"').trim()

        private fun hint(text: String, of: List<String>): Boolean = text.length <= 40 && text.lowercase().let { low -> of.any { low.startsWith(it) } }

        /** Whether these are the words of one of Bixby's pages, on which its owner sets it up, and not of Bixby at work. */
        fun isPage(texts: List<String>): Boolean = texts.count { one -> one.lowercase().let { low -> pages.any { low.startsWith(it) } } } >= 2

        /** Whether Bixby says that it listens, thinks or speaks. Its pages do not. */
        fun atWork(texts: List<String>): Boolean = texts.any { one -> tidy(one).let { hint(it, ears) || hint(it, minds) || hint(it, mouths) } } && !isPage(texts)
    }
}
