package com.example.glasslauncher

import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * The part of understanding that lies around a single request: what was meant by looser words, several requests in one breath, and what "it", "him" or "and
 * tomorrow" stand for after the last one. Like the rest of it this happens on the phone, by rules that can be read here, and keeps nothing.
 */
internal fun sense(said: String, apps: List<String>, now: LocalDateTime, slot: Slot? = null, last: Ask? = null, before: String = ""): Ask {
    if (slot != null) return understand(said, apps, now, slot)
    after(said, last, before, apps, now)?.let { return it }
    val asks = pieces(said).map { one(it, apps, now) }
    if (asks.size > 1 && asks.all { certain(it) }) return Ask.Many(inOrder(asks))
    return one(said, apps, now)
}

/** One request, in whatever words it came. */
private fun one(said: String, apps: List<String>, now: LocalDateTime): Ask {
    val plain = loosen(said)
    extra(plain, now)?.let { return it }
    val first = understand(plain, apps, now)
    if (first !is Ask.Think && first !is Ask.Look) return first
    // Before a question goes to somebody else: is it a misspelled word, or a need that an app on this phone is there for?
    val mended = mend(plain)
    if (mended != plain) understand(mended, apps, now).takeIf { certain(it) && it !is Ask.Look }?.let { return it }
    need(tidyWords(plain), apps)?.let { return it }
    return first
}

/** Whether something can be done about it right away, so that it may be one of several. */
private fun certain(ask: Ask): Boolean = when (ask) {
    is Ask.Think, is Ask.Say, is Ask.Search, Ask.Bye, Ask.Care, is Ask.Many -> false
    else -> true
}

/** First what stays on this screen, then whatever still needs a word, and last what leads away from Siri. Of the last kind there can be only one. */
private fun inOrder(asks: List<Ask>): List<Ask> {
    fun leads(ask: Ask) = ask is Ask.Open || ask is Ask.Call || ask is Ask.Message || ask is Ask.Go || ask is Ask.Hand || ask is Ask.Play || ask is Ask.Device
    val (away, here) = asks.partition { leads(it) }
    val (open, done) = here.partition { it is Ask.Need || (it is Ask.Remind && it.at == null) }
    return done + (if (away.isEmpty()) open.take(1) else emptyList()) + away.take(1)
}

// ---- Several requests at once ----

private const val OPENERS =
    "open|launch|start|call|ring|text|message|whatsapp|send|tell|set|turn|switch|put|play|pause|stop|skip|resume|remind|wake|mute|unmute|increase|decrease|raise|lower|reduce|" +
        "dim|take|lock|show|read|check|what|what's|how|when|who|where|navigate|search|google|find|cancel|enable|disable|add|create|make|give|let"

private val strong = Regex("""(?:,|\.|;)? (?:and then|then|after that|and also|also|plus) (?=(?:$OPENERS)\b)|[.;] (?=(?:$OPENERS)\b)""", RegexOption.IGNORE_CASE)
private val weak = Regex("""(?:,)? and (?=(?:$OPENERS|an? (?:alarm|timer|reminder)|(?:the |my )?(?:$SWITCHES)$)\b)|, (?=(?:$OPENERS)\b)""", RegexOption.IGNORE_CASE)

/** Requests that end in words of one's own. An "and" may belong to those, so after them only "and then" begins something new. */
private val wordy = Regex("""^(?:remind|don't let me forget|text|message|whatsapp|send|tell|let|search|google|ask|add|create|note|shoot|drop)\b""", RegexOption.IGNORE_CASE)
private val switched = Regex("""^((?:turn|switch|put) (?:on|off)|enable|disable|activate|deactivate) .+$""", RegexOption.IGNORE_CASE)
private const val SWITCHES =
    "wi-?fi|bluetooth|flash ?light|torch|(?:mobile|cellular) data|hotspot|(?:airplane|flight) mode|do not disturb|dnd|focus|dark mode|location|gps|nfc|(?:battery|power) sav(?:er|ing)|low power mode"

/** "Turn on Wi-Fi and Bluetooth, and wake me at 7" in its three parts, each a whole request. Anything else comes back in one piece. */
internal fun pieces(said: String): List<String> {
    val clean = said.trim().replace('’', '\'').trimEnd('.', '!', '?')
    val parts = ArrayList<String>()
    clean.split(strong).map { it.trim(' ', ',', '.') }.filter { it.isNotEmpty() }.forEach { part ->
        var from = 0
        var begins = part
        if (!wordy.containsMatchIn(bare(part))) for (cut in weak.findAll(part)) {
            parts.add(part.substring(from, cut.range.first))
            from = cut.range.last + 1
            begins = part.substring(from)
            // From here on it may be a message, which goes on to the end.
            if (wordy.containsMatchIn(bare(begins))) break
        }
        parts.add(begins)
    }
    if (parts.size !in 2..5) return listOf(said)
    var verb = ""
    return parts.map { part ->
        val whole = when {
            verb.isNotEmpty() && Regex("""^(?:the |my )?(?:$SWITCHES)$""", RegexOption.IGNORE_CASE).matches(part) -> "$verb $part"
            Regex("""^an? (?:alarm|timer|reminder)\b""", RegexOption.IGNORE_CASE).containsMatchIn(part) -> "set $part"
            else -> part
        }
        verb = switched.find(bare(whole))?.groupValues?.get(1) ?: ""
        whole
    }
}

private fun bare(text: String) = text.trim().replace(Regex("""^(?:(?:hey|hi|ok|okay) siri|siri|please|can you|could you|would you|will you|just)[, ]+""", RegexOption.IGNORE_CASE), "")

// ---- Looser words ----

private val fillers = Regex(
    """^(?:(?:hey|hi|ok|okay|hello) siri\b|siri\b|um+|uh+|erm|so|well|alright|right|actually|quickly|please|kindly|i was wondering if you could|is it possible to|do you mind|would you mind|i need you to|i want you to|go ahead and|can you|could you|would you|will you|can i|let's)[, ]+""",
    RegexOption.IGNORE_CASE
)
private val tails = Regex("""[, ]+(?:please|for me|real quick|right away|if you can|if possible|thanks|thank you|yaar)$""", RegexOption.IGNORE_CASE)

/** What people say, and how [understand] knows it. Only whole sentences are rewritten, so nothing is taken for something else. The names keep their capitals. */
private val ways: List<Pair<Regex, String>> = listOf(
    // People
    """(?:give|get) (.+?) an? (?:call|ring)(?: back)?""" to "call $1", """i (?:want|need|would like|'d like) to (?:talk|speak) (?:to|with) (.+)""" to "call $1", """(?:call|ring) (.+?) back""" to "call $1",
    """(?:get|put) (.+) on the (?:phone|line)""" to "call $1", """let (.+?) know (?:that |about )?(.+)""" to "tell $1 that $2",
    """(?:shoot|drop|send|write) (.+?) an? (?:text|message|note|line)(?:,? (?:that|saying|to say))? (.+)""" to "tell $1 that $2",
    """(?:whatsapp|text|message) (.+?) (?:that|saying|to say) (.+)""" to "message $1 that $2", """(.+?) ko (?:call|phone) (?:karo|kar|lagao|kar do)""" to "call $1",
    // Reminders and alarms
    """(?:don't let me forget|make sure i(?: don't forget)?|i (?:need|have) to remember|help me remember|note to self)(?: to| that|:)? (.+)""" to "remind me to $1",
    """(in .+?|at .+?|tomorrow(?: at .+?)?|tonight(?: at .+?)?),? remind me (?:to|that|about) (.+)""" to "remind me to $2 $1",
    """(?:get me up|i (?:need|want|have) to (?:wake|get) up|wake me) (?:up )?(at|by|in|around) (.+)""" to "wake me up at $2",
    """alarm (?:laga do|lagao|set karo)(?: for)? (.+?)(?: baje(?: ka)?)?""" to "set an alarm for $1", """(\d+|[a-z]+) baje (?:ka |ke liye )?(?:alarm (?:laga do|lagao)|uthana|jaga dena|jagana)""" to "set an alarm for $1",
    """(?:start )?an? (.+?)[ -](minute|hour|second)s? (?:timer|countdown)""" to "set a timer for $1 $2", """(.+?)[ -](minute|hour|second)s? (?:timer|countdown)""" to "set a timer for $1 $2",
    """(?:time|count) (?:me )?(?:for )?(.+ (?:minutes?|hours?|seconds?))""" to "set a timer for $1", """(?:set )?(?:a )?timer (?:for )?(\d+)""" to "set a timer for $1 minutes",
    // Light, sound, the screen
    """(?:lights? on|i need (?:some |a )?light|it's (?:so |too )?dark in here|torch (?:jalao|on karo|chalu karo))""" to "turn on the flashlight",
    """(?:lights? off|kill the light|torch (?:band karo|bujhao|off karo))""" to "turn off the flashlight",
    """(?:it's|the screen is|screen is|my screen is) (?:way |a bit |a little |so )?too (?:bright|harsh)""" to "decrease the brightness",
    """(?:the screen is|screen is|my screen is|it's) (?:way |a bit |a little |so )?too dark|i can't see (?:the screen|anything|my screen)""" to "increase the brightness",
    """(?:it's|this is|the music is|that's) (?:way |a bit |a little |so )?too loud|(?:keep it|turn it) down(?: a bit| a little)?|awaa?z kam karo""" to "decrease the volume",
    """(?:it's|this is|the music is|that's) (?:way |a bit |a little |so )?too (?:quiet|low|soft)|i can'?t hear (?:it|this|anything)|turn it up(?: a bit| a little)?|awaa?z badhao""" to "increase the volume",
    """(?:crank|pump) it up""" to "volume to maximum", """(?:be quiet|shush|silence|chup)""" to "mute the volume",
    // Music
    """(?:play|put on|i want to hear|i want to listen to|listen to|let me hear) (?:me )?(?:some |any )?(?:music|songs?|something|gaana|gaane)""" to "play music", """(?:put on|i want to hear|i want to listen to|listen to|let me hear) (.+)""" to "play $1",
    """(?:gaana|gaane|music|song) (?:bajao|chalao|laga do)""" to "play music", """(?:gaana|music|song) (?:band karo|roko)""" to "pause the music", """(?:i (?:don't|do not) like this(?: song| one)?|change (?:the|this) song|agla gaana)""" to "next song",
    // The weather
    """what's it like (?:outside|out)(.*)""" to "what's the weather$1", """(?:is|will) it (?:be )?(?:cold|hot|warm|cool|sunny|cloudy|windy|nice)(?: outside| out)?(.*)""" to "what's the weather$1",
    """(?:do|should|will) i (?:need|take|bring|wear) (?:an? |my )?(?:jacket|coat|sweater|raincoat|umbrella)(.*)""" to "what's the weather$1",
    """(?:mausam kaisa hai|aaj ka mausam)(.*)""" to "what's the weather$1", """(?:kya )?baarish (?:hogi|ho rahi hai)(.*)""" to "will it rain$1",
    // The time, the phone
    """(?:kitna baja(?: hai)?|time kya (?:hua )?hai|kitne baje hain|got the time|have you got the time)""" to "what time is it",
    """(?:how much (?:battery|charge|juice)(?: do i have| is there| is)?(?: left)?|am i running low|battery kitni hai)""" to "battery", """(?:what did i miss|anything new|any(?:thing)? (?:news|new messages)(?: for me)?|catch me up)""" to "show my notifications",
    """(?:what am i doing|what's (?:up|on|happening)|do i have anything(?: on| planned)?|am i (?:free|busy))(?: for)?( today| tomorrow| tonight| on [a-z]+|)""" to "what's on my calendar$1",
    """(.+?) (?:kholo|open karo|khol do)""" to "open $1", """(?:i want to use|bring up|pull up|fire up|get me into) (.+)""" to "open $1"
).map { (way, plain) -> Regex(way, RegexOption.IGNORE_CASE) to plain }

private val part = Regex("""\$\d""")

/** [said] without what is said only to be polite, and in plainer words where there are such. */
internal fun loosen(said: String): String {
    var words = said.trim().replace('’', '\'').trimEnd('.', '!', '?').replace(Regex("""\s+"""), " ")
    while (true) {
        val next = words.replaceFirst(fillers, "").replaceFirst(tails, "").trim()
        if (next == words || next.isEmpty()) break
        words = next
    }
    ways.forEach { (way, plain) ->
        val found = way.matchEntire(words) ?: return@forEach
        return part.replace(plain) { found.groupValues[it.value[1].digitToInt()] }.replace(Regex("""\s+"""), " ").trim()
    }
    return words
}

private val known = listOf(
    "timer", "alarm", "weather", "remind", "reminder", "brightness", "volume", "flashlight", "torch", "bluetooth", "message", "whatsapp", "calendar", "battery", "screenshot", "temperature",
    "calculate", "navigate", "directions", "notifications", "minutes", "minute", "hours", "seconds", "tomorrow", "hotspot", "airplane"
)

/** Puts right the slips of a hurried thumb in the words that matter: "set an alram", "wether tomorow". */
internal fun mend(said: String): String = said.split(' ').joinToString(" ") { word ->
    val low = word.lowercase()
    if (low.length < 5 || low in known || low.any { !it.isLetter() }) word else known.firstOrNull { slip(low, it) } ?: word
}

/** Whether [typed] is [meant] with one letter wrong, missing, too many, or two that have changed places. The first letter is always right. */
private fun slip(typed: String, meant: String): Boolean {
    if (typed[0] != meant[0] || kotlin.math.abs(typed.length - meant.length) > 1) return false
    if (typed.length == meant.length) {
        val off = typed.indices.filter { typed[it] != meant[it] }
        return off.size == 1 || (off.size == 2 && off[1] == off[0] + 1 && typed[off[0]] == meant[off[1]] && typed[off[1]] == meant[off[0]])
    }
    val (long, short) = if (typed.length > meant.length) typed to meant else meant to typed
    return long.indices.any { long.removeRange(it, it + 1) == short }
}

/** What there are apps for. The first of them that is on this phone opens, and nothing is ordered or paid for by Siri. */
private val needs = listOf(
    """\b(?:cab|taxi|ride|auto|rickshaw)\b""" to listOf("Uber", "Ola", "Rapido", "Namma Yatri"),
    """\b(?:order (?:some |me )?(?:food|dinner|lunch|breakfast|pizza|biryani)|i'?m (?:hungry|starving)|bhook lagi hai|khana mangao)\b""" to listOf("Zomato", "Swiggy"),
    """\b(?:groceries|order (?:milk|vegetables|eggs|bread))\b""" to listOf("Blinkit", "Zepto", "Instamart", "BigBasket", "Swiggy"),
    """\b(?:upi|pay (?:someone|a bill|the bill|him|her)|send money|scan (?:a |the |this )?qr)\b""" to listOf("Google Pay", "GPay", "PhonePe", "Paytm"),
    """\b(?:book (?:a |some |my )?(?:train|flight|hotel|bus)s?(?: ticket| tickets)?)\b""" to listOf("IRCTC Rail Connect", "MakeMyTrip", "ixigo", "redBus", "Booking.com"),
    """\b(?:watch (?:a |some )?(?:movie|show|film|series)|i'?m bored)\b""" to listOf("Netflix", "Prime Video", "JioHotstar", "YouTube")
).map { (words, apps) -> Regex(words) to apps }

private fun need(text: String, apps: List<String>): Ask? {
    val (_, wanted) = needs.firstOrNull { it.first.containsMatchIn(text) } ?: return null
    return wanted.firstNotNullOfOrNull { name -> apps.firstOrNull { it.equals(name, ignoreCase = true) } }?.let { Ask.Open(it) }
}

// ---- A few more things that only need thinking ----

private val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

private fun extra(said: String, now: LocalDateTime): Ask? {
    val text = tidyWords(said)
    Regex("""^(?:how long|how much time|how many (?:hours|minutes))(?: is it| is left| do i have| left)? (?:until|till|to|before) (.+)$""").find(text)?.let { match ->
        val time = clockOf("at ${match.groupValues[1]}", now) ?: return@let
        val then = now.toLocalDate().atTime(time).let { if (it.isAfter(now)) it else it.plusDays(1) }
        val left = lengthWords((ChronoUnit.SECONDS.between(now, then).toInt() + 59) / 60 * 60)
        return Ask.Fact("It's $left until ${then.format(clock)}.", left, "Until ${then.format(clock)}")
    }
    Regex("""^(?:split|divide) (?:rs\.? ?|rupees )?(\d+(?:\.\d+)?)(?: rupees| dollars)? (?:between|among|by|with|for) (\d+)(?: people| of us| friends)?$""").find(text)?.let {
        val (whole, among) = it.destructured
        if (among.toInt() == 0) return@let
        val share = Math.round(whole.toDouble() / among.toInt() * 100) / 100.0
        return Ask.Fact("That's ${shown(share)} each.", shown(share), "${shown(whole.toDouble())} between $among", "sum")
    }
    Regex("""^(?:what(?:'s| is|s)?|calculate|give me)?(?: an?| the)? ?(\d+(?:\.\d+)?) ?(?:%|percent) tip (?:on|for|of) (?:rs\.? ?)?(\d+(?:\.\d+)?)$""").find(text)?.let {
        val (part, whole) = it.destructured
        val tip = Math.round(whole.toDouble() * part.toDouble()) / 100.0
        return Ask.Fact("The tip is ${shown(tip)}, so ${shown(whole.toDouble() + tip)} in all.", shown(tip), "$part% of ${shown(whole.toDouble())}", "sum")
    }
    Regex("""^what (?:percent|percentage)(?: of (\d+(?:\.\d+)?) is (\d+(?:\.\d+)?)| is (\d+(?:\.\d+)?) of (\d+(?:\.\d+)?))$""").find(text)?.let {
        val part = (it.groupValues[2] + it.groupValues[3]).toDouble()
        val whole = (it.groupValues[1] + it.groupValues[4]).toDouble()
        if (whole == 0.0) return@let
        val share = Math.round(part / whole * 1000) / 10.0
        return Ask.Fact("It's ${shown(share)} percent.", "${shown(share)}%", "${shown(part)} of ${shown(whole)}", "sum")
    }
    Regex("""^(?:how old (?:is|am|are) (?:someone|somebody|you|i|a person) (?:if |when )?(?:i was |i'm |you were |they were )?|age of someone )born in (\d{4})$""").find(text)?.let {
        val years = now.year - it.groupValues[1].toInt()
        if (years !in 0..130) return@let
        return Ask.Fact("Turning $years this year.", "$years", "Born in ${it.groupValues[1]}")
    }
    Regex("""^(?:how do you spell|spell) ([a-z]+)$""").find(text)?.let {
        val word = it.groupValues[1]
        return Ask.Fact(word.uppercase().toCharArray().joinToString(", ") + ".", word, "Spelling")
    }
    return null
}

// ---- What came before ----

private val again = Regex("""^(?:again|once more|one more time|do (?:that|it|this) again|repeat(?: that)?|another(?: one)?|one more|same again|phir se)$""")
private val lead = Regex("""^(?:and|then|ok|okay|also|but|no|nope|sorry|actually|i mean|i meant|what about|how about|what if it's|make (?:it|that)|change (?:it|that) to|set (?:it|that) to)[, ]+""")
private val more = Regex("""^(?:(?:a )?(?:bit|little)(?: bit)? more|more|even more|higher|further|keep going|up|louder|brighter|aur|thoda aur)$""")
private val less = Regex("""^(?:(?:a )?(?:bit|little)(?: bit)? less|less|lower|too much|not (?:so|that) much|down|quieter|softer|dimmer|kam|thoda kam)$""")
private val him = Regex("""\b(?:him|her|them)\b""", RegexOption.IGNORE_CASE)
private val his = Regex("""\b(his|her|its|their)\b""", RegexOption.IGNORE_CASE)
private val he = Regex("""\b(?:he|she|it|they|him|her|them|this|that)\b""", RegexOption.IGNORE_CASE)

/**
 * What [said] means after [last], which was asked in the words [before]: "and tomorrow", "make it ten", "text her that I'm late", "how old is he", "times three",
 * "turn it off". Null when it stands for itself.
 */
internal fun after(said: String, last: Ask?, before: String, apps: List<String>, now: LocalDateTime): Ask? {
    // Of several things it is the last one that "it" stands for.
    val then = (last as? Ask.Many)?.asks?.lastOrNull { it !is Ask.Say } ?: last ?: return null
    val text = tidyWords(said)
    if (text.isEmpty()) return null
    if (again.matches(text)) return if (before.isEmpty() || then is Ask.Call || then is Ask.Message || then is Ask.Bye) null else one(before, apps, now)
    var rest = text
    while (true) rest = rest.replaceFirst(lead, "").takeIf { it != rest && it.isNotEmpty() } ?: break
    val turned = rest != text
    val today = now.toLocalDate()
    fun day() = dayOf(rest, today)?.let { ChronoUnit.DAYS.between(today, it).toInt() }
    val off = Regex("""^(?:turn|switch|put) (?:it|that|them) (?:back )?(on|off)(?: again)?$|^(?:back )?(on|off)(?: again)?$""").find(text)?.groupValues?.let { (it[1] + it[2]) == "off" }
    when (then) {
        is Ask.Weather -> {
            day()?.let { if (turned || rest.split(' ').size <= 3) return then.copy(day = it.coerceIn(0, 6)) }
            if (Regex("""^(?:and |then )?(?:what|how) about .+|^and .+""").containsMatchIn(text) || Regex("""^in [a-z .]+$""").matches(rest)) {
                return then.copy(place = rest.removePrefix("in ").removePrefix("for ").trim())
            }
        }
        is Ask.Agenda -> day()?.let { if (turned || rest.split(' ').size <= 3) return Ask.Agenda(it) }
        is Ask.Timer -> {
            val length = lengthOf(rest) ?: rest.toIntOrNull()?.takeIf { turned }?.times(60)
            if (length != null) {
                if (Regex("""\b(?:add|plus|more|longer|extra)\b""").containsMatchIn(text)) return Ask.Many(listOf(Ask.TimerVerb("cancel"), Ask.Timer(then.seconds + length)))
                if (Regex("""\b(?:another|second|also)\b|^and\b""").containsMatchIn(text)) return Ask.Timer(length)
                if (turned) return Ask.Many(listOf(Ask.TimerVerb("cancel"), Ask.Timer(length)))
            }
            timerWord(text)?.let { return Ask.TimerVerb(it) }
        }
        is Ask.TimerVerb -> timerWord(text)?.let { return Ask.TimerVerb(it) }
        is Ask.Alarm -> if (turned || Regex("""^(?:another|one|one more)\b""").containsMatchIn(rest)) {
            val time = clockOf("at " + rest.replace(Regex("""^(?:another|one more|one)(?: alarm)?(?: for| at)? ?"""), "").removePrefix("at ").removePrefix("for "), now)?.let { sameHalf(it, then.time, rest) }
            if (time != null) {
                val next = then.copy(time = time)
                val instead = !Regex("""^(?:and|also|another|one)\b""").containsMatchIn(text) && time != then.time
                // No app may take an alarm away again. Whoever has two now should know.
                return if (instead) Ask.Many(listOf(next, Ask.Say("The one for ${then.time.format(clock)} is still on. Only your clock app can remove it."))) else next
            }
        }
        is Ask.Remind -> if (turned && then.at != null) {
            val day = dayOf(rest, today)
            val time = clockOf("at " + rest.removePrefix("at "), now).takeIf { Regex("""\d|noon|midnight""").containsMatchIn(rest) }?.let { sameHalf(it, then.at.toLocalTime(), rest) }
            if (day != null || time != null) return Ask.Remind(then.what, (day ?: then.at.toLocalDate()).atTime(time ?: then.at.toLocalTime()))
        }
        is Ask.Volume -> step(text)?.let { return Ask.Volume(null, it) } ?: percent(rest, turned)?.let { return Ask.Volume(it, 0) }
        is Ask.Brightness -> step(text)?.let { return Ask.Brightness(null, it) } ?: percent(rest, turned)?.let { return Ask.Brightness(it, 0) }
        is Ask.Torch -> if (off != null) return Ask.Torch(!off)
        is Ask.Switch -> if (off != null) return then.copy(on = !off)
        is Ask.Media, is Ask.Play -> step(text)?.takeIf { more.matches(text) || less.matches(text) }?.let { return Ask.Volume(null, it) }
        is Ask.Call -> if (him.containsMatchIn(said)) return one(him.replace(said, then.who), apps, now).takeIf { it is Ask.Message || it is Ask.Call || it is Ask.Need }
        is Ask.Message -> if (him.containsMatchIn(said)) return one(him.replace(said, then.who), apps, now).takeIf { it is Ask.Message || it is Ask.Call || it is Ask.Need }
        is Ask.Money -> Regex("""^(?:and )?(?:in|into|to) (.+)$|^(.+)$""").find(rest)?.takeIf { turned || text.startsWith("in ") }?.let {
            (one("${plain(then.amount)} ${then.from.lowercase()} to ${(it.groupValues[1] + it.groupValues[2]).trim()}", apps, now) as? Ask.Money)?.let { next -> return next }
        }
        is Ask.Fact -> number(then, rest, text, turned, apps, now)?.let { return it }
        is Ask.Look -> {
            if (Regex("""^(?:tell me more|more|go on|read more|more about (?:him|her|it|them|that))$""").matches(text)) return Ask.Think(then.question)
            // "How old is he" asks about whoever was looked up.
            val asks = Regex("""^(?:how|when|where|what|who|which|is|was|are|did|does)\b""").containsMatchIn(text)
            if (asks && text.split(' ').size <= 9) {
                val name = then.topic.split(' ').joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
                val owned = his.containsMatchIn(said) && Regex("""\b(?:his|her|its|their) [a-z]""", RegexOption.IGNORE_CASE).containsMatchIn(said)
                if (owned) return Ask.Think(his.replaceFirst(said, "$name's"))
                if (he.containsMatchIn(said)) return Ask.Think(he.replaceFirst(said, name))
            }
        }
        else -> Unit
    }
    return null
}

/** "Make it 6:30" after an alarm for seven in the morning means the morning again, unless [words] say otherwise. */
private fun sameHalf(time: LocalTime, before: LocalTime, words: String): LocalTime =
    if (time.hour / 12 == before.hour / 12 || Regex("""\b(?:am|pm|morning|evening|night|afternoon|noon|midnight)\b""").containsMatchIn(words)) time else time.plusHours(12)

private fun timerWord(text: String): String? = when {
    Regex("""^(?:cancel|stop|delete|remove|end) (?:it|that)$""").matches(text) -> "cancel"
    Regex("""^(?:pause|hold)(?: it| that)?$""").matches(text) -> "pause"
    Regex("""^(?:resume|continue|unpause)(?: it| that)?$""").matches(text) -> "resume"
    Regex("""^how (?:much|long)(?: time)?(?: is)?(?: left| to go| remaining)?$""").matches(text) -> "left"
    else -> null
}

private fun step(text: String): Int? = if (more.matches(text)) 12 else if (less.matches(text)) -12 else null

private fun percent(rest: String, turned: Boolean): Int? = when {
    !turned -> null
    Regex("""^(?:max|maximum|full|all the way(?: up)?)$""").matches(rest) -> 100
    Regex("""^(?:half|halfway)$""").matches(rest) -> 50
    else -> Regex("""^(\d{1,3})(?: ?(?:%|percent))?$""").find(rest)?.groupValues?.get(1)?.toInt()?.coerceIn(0, 100)
}

/** Goes on counting with the number that was the last answer, or shows it in something else. */
private fun number(last: Ask.Fact, rest: String, text: String, turned: Boolean, apps: List<String>, now: LocalDateTime): Ask? {
    when (last.kind) {
        "sum" -> {
            val value = last.big.replace(",", "").trimEnd('%').toDoubleOrNull() ?: return null
            val number = plain(value)
            val sum = when {
                Regex("""^(?:double|twice) (?:that|it)$""").matches(text) -> "$number * 2"
                Regex("""^half (?:of )?(?:that|it)$""").matches(text) -> "$number / 2"
                Regex("""^(?:plus|minus|times|multiplied by|divided by|add|subtract|less|\+|-|\*|/) ?.*\d""").containsMatchIn(rest) ->
                    number + " " + rest.replace(Regex("""^add\b"""), "plus").replace(Regex("""^subtract\b"""), "minus")
                Regex("""\b(?:that|it)\b""").containsMatchIn(rest) && rest.any { it.isDigit() } -> rest.replaceFirst(Regex("""\b(?:that|it)\b"""), number)
                Regex("""^(?:in|into|to) [a-z ]+$""").matches(rest) -> null
                else -> return null
            } ?: return null
            return calculate(sum)?.let { Ask.Fact("That's ${shown(it)}.", shown(it), sum.replace("*", "×").replace("/", "÷"), "sum") }
        }
        "unit" -> Regex("""^(?:in|into|to) ([a-z ]+)$|^([a-z ]+)$""").find(rest)?.takeIf { turned || text.startsWith("in ") }?.let {
            val next = understand("${last.small.replace(",", "")} in ${it.groupValues[1] + it.groupValues[2]}".lowercase(), apps, now)
            return (next as? Ask.Fact)?.takeIf { fact -> fact.kind == "unit" }
        }
        "time" -> if (turned || text.startsWith("in ")) {
            val next = understand("what time is it in ${rest.removePrefix("in ")}", apps, now)
            return (next as? Ask.Fact)?.takeIf { fact -> fact.kind == "time" && fact.small != last.small }
        }
    }
    return null
}
