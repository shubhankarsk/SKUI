package com.example.glasslauncher

/** One piece of text in Bixby's window, and how far down it stands. [tap] when it can be tapped, [field] when it is typed into. */
data class Said(val text: String, val top: Int, val tap: Boolean = false, val field: Boolean = false)

/**
 * Follows what Bixby writes while it works, and tells the request from the answer. Samsung describes its window nowhere, so
 * this goes by how the words behave: what is being heard comes first and grows in one place, and what is new after it is the answer.
 */
class BixbyReader {
    var asked = ""
        private set
    var answer = ""
        private set
    /** Short things that can be tapped, such as names to choose from or "Send". */
    var choices = emptyList<String>()
        private set
    var thinking = false
        private set
    /** Bixby listens for more after an answer. */
    var turns = 0
        private set
    /** How often the request has grown, which is when a voice was heard. */
    var heard = 0
        private set

    private var old: Set<String>? = null
    private var place = 0
    private var grew = false
    private var since = 0L

    /** Takes in what the window shows at [now], in milliseconds. */
    fun look(seen: List<Said>, now: Long) {
        val plain = seen.filter { !it.field }.map { it.copy(text = tidy(it.text)) }.filter { it.text.any(Char::isLetterOrDigit) }
        val listens = plain.any { hint(it.text, ears) }
        val works = plain.any { hint(it.text, minds) }
        val real = plain.filter { !hint(it.text, ears) && !hint(it.text, minds) && !furniture(it.text) }
        val taps = real.filter { it.tap && it.text.length <= 24 && it.text.count { c -> c == ' ' } <= 3 }
        val texts = (real - taps.toSet()).distinctBy { it.text }
        val before = old ?: texts.map { it.text }.toSet().also { old = it }
        choices = taps.map { it.text }.distinct().take(3)
        val fresh = texts.filter { it.text !in before }

        // Bixby has the next request in mind: what stands there now belongs to the last one.
        if (listens && answer.isNotEmpty() && fresh.none { it.text == asked }) {
            old = before + texts.map { it.text } + asked
            asked = ""
            answer = ""
            grew = false
            turns++
            since = now
            return
        }
        if (answer.isEmpty()) {
            val next = fresh.firstOrNull { asked.isNotEmpty() && it.text != asked && follows(it) } ?: if (asked.isEmpty()) fresh.minByOrNull { it.top }?.takeIf { it.text.length <= 160 } else null
            if (next != null) {
                if (asked.isNotEmpty()) grew = true
                asked = next.text
                place = next.top
                since = now
                heard++
            }
        }
        val rest = fresh.filter { it.text != asked && !(asked.isNotEmpty() && asked.startsWith(it.text)) }
        val told = rest.sortedBy { it.top }.map { it.text }.let { all -> all.filter { one -> all.none { it != one && it.contains(one) } } }.joinToString("\n").take(900)
        if (told.isNotEmpty() && told != answer) {
            answer = told
            since = now
        } else if (told.isEmpty() && answer.isEmpty() && asked.isNotEmpty() && !grew && now - since > 2600L) {
            // Nothing came after it and it never grew: Bixby shows only its answer.
            answer = asked
            asked = ""
        }
        thinking = answer.isEmpty() && asked.isNotEmpty() && (works || now - since > 900L)
    }

    /** Whether [next] is the request as it goes on, or as it is corrected: it begins the same way, or stands where the last one stood. */
    private fun follows(next: Said): Boolean {
        val same = next.text.lowercase().commonPrefixWith(asked.lowercase()).length
        if (same >= 4 && same >= asked.length * 0.5f) return true
        return kotlin.math.abs(next.top - place) <= 8 && next.text.length in asked.length / 2..asked.length + 60
    }

    private fun tidy(text: String) = text.replace('\u00a0', ' ').replace(Regex("[ \t]+"), " ").trim().trim('“', '”', '"').trim()

    private fun hint(text: String, of: List<String>): Boolean = text.length <= 40 && text.lowercase().let { low -> of.any { low.startsWith(it) } }

    private fun furniture(text: String): Boolean {
        val low = text.lowercase().trimEnd('.', '…', '!', '?', ':')
        return low in words || greetings.any { low.startsWith(it) } || clock.matches(low)
    }

    companion object {
        private val ears = listOf("listening", "speak now", "go ahead", "tap to stop")
        private val minds = listOf("thinking", "searching", "processing", "working on", "analyzing", "analysing", "just a moment", "one moment", "generating")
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

        /** Whether these are the words of one of Bixby's pages, on which its owner sets it up, and not of Bixby at work. */
        fun isPage(texts: List<String>): Boolean = texts.count { one -> one.lowercase().let { low -> pages.any { low.startsWith(it) } } } >= 2
    }
}
