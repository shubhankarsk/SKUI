package com.example.glasslauncher

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** What was asked of Siri. Working this out needs no network and leaves nothing on record. */
sealed interface Ask {
    data class Open(val app: String) : Ask
    data class Call(val who: String) : Ask
    data class Message(val who: String, val words: String, val whatsapp: Boolean) : Ask
    data class Timer(val seconds: Int) : Ask
    data class TimerVerb(val verb: String) : Ask
    data class Alarm(val time: LocalTime, val label: String, val days: List<DayOfWeek>) : Ask
    data class Remind(val what: String, val at: LocalDateTime?) : Ask
    data class Torch(val on: Boolean) : Ask

    /** [to] is a percentage; without one, [step] is how far to go up or down. */
    data class Volume(val to: Int?, val step: Int) : Ask
    data class Brightness(val to: Int?, val step: Int) : Ask
    data class Media(val verb: String) : Ask
    data class Play(val what: String) : Ask

    /** Answered already: [big] is the answer itself and [small] what it answers. [kind] tells what can be asked next: a sum goes on, a time has other places. */
    data class Fact(val say: String, val big: String, val small: String, val kind: String = "") : Ask
    data class Weather(val place: String?, val day: Int) : Ask
    data class Money(val amount: Double, val from: String, val to: String) : Ask

    /** Something an encyclopedia knows. [question] is kept for an assistant, should it not. */
    data class Look(val topic: String, val question: String) : Ask

    /** [drive] starts the way there at once; without it the place is only shown. */
    data class Go(val place: String, val drive: Boolean = false) : Ask

    /** What the calendar holds [day] days from now, or whatever comes next when that is null. */
    data class Agenda(val day: Int?) : Ask

    /** Somebody may be in danger from themselves. */
    data object Care : Ask
    data class Search(val words: String) : Ask
    data class Notices(val from: String?) : Ask
    data class Device(val what: String) : Ask

    /** One of the phone's own switches, by the name it has in Control Center. Without [on] it goes to whichever it is not. */
    data class Switch(val id: String, val on: Boolean?) : Ask

    /** A Focus by its [name], on or off, and on for [minutes] where that was said. */
    data class Rest(val name: String, val on: Boolean, val minutes: Int? = null) : Ask

    /** Several things from one sentence, in the order in which they are done. */
    data class Many(val asks: List<Ask>) : Ask

    /** One detail is missing, so Siri asks for it and listens again. */
    data class Need(val slot: Slot, val question: String) : Ask
    data class Say(val words: String) : Ask
    data object Bye : Ask

    /** A question for another assistant that was named: "Ask ChatGPT what I can cook". [helper] is its package. */
    data class Hand(val helper: String, val name: String, val question: String) : Ask

    /** Beyond what SKUI can work out: a question for a larger assistant. */
    data class Think(val question: String) : Ask
}

/** What Siri is waiting to hear, and what it knows so far. */
data class Slot(val kind: Kind, val who: String = "", val whatsapp: Boolean = false) {
    enum class Kind { Timer, Alarm, CallWho, MessageWho, MessageWords, RemindWhat, RemindWhen, OpenWhat, WeatherWhere }
}

private val ones = listOf(
    "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen",
    "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"
)
private val tens = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
private val scales = mapOf(
    "hundred" to 100L, "thousand" to 1000L, "lakh" to 100000L, "lakhs" to 100000L, "million" to 1000000L, "crore" to 10000000L,
    "crores" to 10000000L, "billion" to 1000000000L
)

/** Turns spelled-out numbers into digits: "twenty five" becomes "25", and "two lakh" 200000. */
fun digits(text: String): String {
    val out = ArrayList<String>()
    var total = 0L
    var part = 0L
    var open = false
    var last = 0
    fun close() {
        if (open) out.add((total + part).toString())
        total = 0
        part = 0
        open = false
        last = 0
    }
    // "twenty-five" as one word.
    text.split(' ').flatMap { word -> if ('-' in word && word.substringBefore('-') in tens) word.split('-') else listOf(word) }
        .filter { it.isNotEmpty() }.forEach { word ->
            val one = ones.indexOf(word)
            val ten = tens.indexOf(word)
            val scale = scales[word]
            when {
                one >= 0 && (!open || last >= 100 || (last in 20..90 && one in 1..9)) -> {
                    part += one
                    open = true
                    last = one
                }
                ten >= 0 && (!open || last >= 100) -> {
                    part += (ten + 2) * 10L
                    open = true
                    last = (ten + 2) * 10
                }
                scale != null && open -> {
                    if (scale == 100L) part *= 100 else {
                        total += part.coerceAtLeast(1) * scale
                        part = 0
                    }
                    last = 100
                }
                scale != null && out.lastOrNull()?.toDoubleOrNull() != null -> {
                    val lead = out.removeAt(out.lastIndex).toDouble()
                    out.add(plain(lead * scale))
                }
                else -> {
                    val again = one >= 0 || ten >= 0
                    close()
                    if (again) {
                        part = if (one >= 0) one.toLong() else (ten + 2) * 10L
                        open = true
                        last = part.toInt()
                    } else {
                        out.add(word)
                    }
                }
            }
        }
    close()
    return out.joinToString(" ")
}

/** A number without needless zeros, and with no more places than can be read. */
fun plain(value: Double): String {
    if (value.isNaN() || value.isInfinite()) return "undefined"
    if (abs(value - value.roundToLong()) < 1e-9 && abs(value) < 1e15) return value.roundToLong().toString()
    val places = if (abs(value) >= 100) 2 else if (abs(value) >= 1) 4 else 6
    return String.format(Locale.US, "%.${places}f", value).trimEnd('0').trimEnd('.')
}

/** With separators, for reading rather than calculating. */
fun shown(value: Double): String {
    val text = plain(value)
    val whole = text.substringBefore('.').removePrefix("-")
    if (whole.length < 5 || !whole.all { it.isDigit() }) return text
    val rest = text.substringAfter('.', "")
    return (if (text.startsWith("-")) "-" else "") + whole.reversed().chunked(3).joinToString(",").reversed() + if (rest.isEmpty()) "" else ".$rest"
}

/** How long, in seconds, or null when no length is named. Expects [digits] to have run. */
fun lengthOf(text: String): Int? {
    var rest = " $text "
    var total = 0.0
    var found = false
    fun take(pattern: String, seconds: (MatchResult) -> Double) {
        val match = Regex(pattern).find(rest) ?: return
        total += seconds(match)
        found = true
        rest = rest.replaceRange(match.range, " ")
    }
    fun unit(word: String) = if (word.startsWith("h")) 3600.0 else if (word.startsWith("m")) 60.0 else 1.0
    take("""\bhalf an hour\b|\bhalf hour\b""") { 1800.0 }
    take("""\bquarter of an hour\b""") { 900.0 }
    take("""\bhalf a minute\b""") { 30.0 }
    take("""\b(?:(\d+)|an?) (hours?|minutes?) and a half\b""") { ((it.groupValues[1].toDoubleOrNull() ?: 1.0) + 0.5) * unit(it.groupValues[2]) }
    take("""\b(\d+) and a half (hours?|minutes?)\b""") { (it.groupValues[1].toDouble() + 0.5) * unit(it.groupValues[2]) }
    repeat(3) {
        take("""\b(\d+(?:\.\d+)?) ?-?(hours?|hrs?|hr|h|minutes?|mins?|min|seconds?|secs?|sec)\b""") {
            it.groupValues[1].toDouble() * unit(it.groupValues[2])
        }
    }
    if (!found) take("""\ban? (hour|minute|second)\b""") { unit(it.groupValues[1]) }
    return if (found && total >= 1) total.roundToInt() else null
}

/** A length as Siri says it: "1 hour and 5 minutes". */
fun lengthWords(seconds: Int): String {
    fun part(n: Int, word: String) = if (n == 0) null else "$n $word" + if (n == 1) "" else "s"
    return listOfNotNull(part(seconds / 3600, "hour"), part(seconds / 60 % 60, "minute"), part(seconds % 60, "second")).let { parts ->
        if (parts.size < 2) parts.joinToString() else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
    }
}

private val weekdays = DayOfWeek.values().associateBy { it.getDisplayName(TextStyle.FULL, Locale.ENGLISH).lowercase() }

/** The time of day named in [text]. Without "a.m." or "p.m." it is the next one to come after [now]. */
fun clockOf(text: String, now: LocalDateTime): LocalTime? {
    if (Regex("""\bnoon\b|\bmidday\b""").containsMatchIn(text)) return LocalTime.NOON
    if (Regex("""\bmidnight\b""").containsMatchIn(text)) return LocalTime.MIDNIGHT
    val half = Regex("""\b(half|quarter) (past|to) (\d{1,2})\b""").find(text)
    val match = if (half != null) null else
        Regex("""\b(\d{1,2})(?:[.: ](\d{2}))?(?: ?(a\.? ?m\.?|p\.? ?m\.?)(?![a-z]))""").find(text)
            ?: Regex("""(?:\bat|\bfor|\bby|\bto|^) ?(\d{1,2})(?:[.: ](\d{2}))?\b""").find(text)
            ?: Regex("""\b(\d{1,2}):(\d{2})\b""").find(text)
            ?: Regex("""\b(\d{1,2})()(?: o'?clock)""").find(text)
    var hour: Int
    val minute: Int
    val mark: String
    if (half != null) {
        val (part, side, at) = half.destructured
        val away = if (part == "half") 30 else 15
        hour = at.toInt() - if (side == "to") 1 else 0
        minute = if (side == "to") 60 - away else away
        mark = Regex("""\b(a|p)\.? ?m\b""").find(text)?.groupValues?.get(1).orEmpty()
    } else {
        match ?: return null
        hour = match.groupValues[1].toInt()
        minute = match.groupValues[2].toIntOrNull() ?: 0
        mark = match.groupValues.getOrNull(3).orEmpty()
    }
    if (hour > 23 || minute > 59) return null
    val late = Regex("""\b(evening|night|tonight|afternoon)\b""").containsMatchIn(text)
    val early = Regex("""\bmorning\b""").containsMatchIn(text)
    when {
        mark.startsWith("p") -> if (hour < 12) hour += 12
        mark.startsWith("a") -> if (hour == 12) hour = 0
        hour > 12 || hour == 0 -> Unit
        early -> if (hour == 12) hour = 0
        late -> if (hour < 12) hour += 12
        dayOf(text, now.toLocalDate()) != null -> Unit
        else -> {
            // Nobody asks for an alarm at a time that has just gone.
            val first = now.toLocalDate().atTime(hour % 12, minute)
            hour = listOf(first, first.plusHours(12), first.plusDays(1)).first { it.isAfter(now) }.hour
        }
    }
    return LocalTime.of(hour.coerceIn(0, 23), minute)
}

/** The day named in [text], or null when none is. */
fun dayOf(text: String, today: LocalDate): LocalDate? = when {
    "day after tomorrow" in text -> today.plusDays(2)
    Regex("""\btomorrow\b""").containsMatchIn(text) -> today.plusDays(1)
    Regex("""\b(today|tonight)\b""").containsMatchIn(text) -> today
    else -> weekdays.entries.firstOrNull { Regex("\\b${it.key}\\b").containsMatchIn(text) }?.let { (_, day) ->
        val ahead = (day.value - today.dayOfWeek.value + 7) % 7
        today.plusDays(if (ahead == 0) 7L else ahead.toLong())
    }
}

// ---- Maths ----

private val mathWords = listOf(
    """\bwhat(?:'s| is| are)\b""" to " ", """\bhow much is\b""" to " ", """\bcalculate\b|\bcompute\b|\bequals?\b|\bthe\b""" to " ",
    """\bplus\b|\badded to\b""" to "+", """\bminus\b|\bless\b""" to "-", """\btimes\b|\bmultiplied by\b|\binto\b|×|\bx\b""" to "*",
    """\bdivided by\b|\bover\b|÷""" to "/", """\bto +power +of\b|\bto +power\b|\braised +to\b""" to "^", """\bsquared\b""" to "^2",
    """\bcubed\b""" to "^3", """\bsquare root of\b|\broot of\b|√""" to "r", """%""" to " percent"
)

/** The value of a sum put in words or signs, or null when [text] is not one. */
fun calculate(text: String): Double? {
    var sum = " $text "
    mathWords.forEach { (word, sign) -> sum = sum.replace(Regex(word), sign) }
    sum = sum.replace(Regex("""(\d),(?=\d{2,3}\b)"""), "$1").replace("?", "")
    // "20 percent of 450", and "450 plus 18 percent".
    sum = sum.replace(Regex("""(\d+(?:\.\d+)?) ?percent of""")) { "${it.groupValues[1]}/100*" }
    Regex("""^\s*(\d+(?:\.\d+)?)\s*([+-])\s*(\d+(?:\.\d+)?) ?percent\s*$""").find(sum)?.let {
        val (whole, sign, part) = it.destructured
        val share = whole.toDouble() * part.toDouble() / 100
        return whole.toDouble() + if (sign == "+") share else -share
    }
    sum = sum.replace(Regex("""(\d+(?:\.\d+)?) ?percent"""), "($1/100)").replace(" ", "")
    if (!Regex("""[\d.+\-*/^()r]+""").matches(sum) || !sum.any { it.isDigit() } || !sum.any { it in "+-*/^r" }) return null
    return runCatching { Sum(sum).all() }.getOrNull()?.takeIf { !it.isNaN() }
}

private class Sum(private val text: String) {
    private var at = 0
    private fun peek() = text.getOrNull(at)
    fun all(): Double = add().also { require(at == text.length) }

    private fun add(): Double {
        var left = multiply()
        while (peek() == '+' || peek() == '-') left = if (text[at++] == '+') left + multiply() else left - multiply()
        return left
    }

    private fun multiply(): Double {
        var left = sign()
        while (peek() == '*' || peek() == '/') left = if (text[at++] == '*') left * sign() else left / sign()
        return left
    }

    private fun sign(): Double = when (peek()) {
        '-' -> { at++; -sign() }
        'r' -> { at++; sqrt(sign()) }
        else -> power()
    }

    private fun power(): Double {
        val base = atom()
        return if (peek() == '^') { at++; base.pow(sign()) } else base
    }

    private fun atom(): Double {
        if (peek() == '(') {
            at++
            return add().also { require(text[at++] == ')') }
        }
        val from = at
        while (peek()?.let { it.isDigit() || it == '.' } == true) at++
        return text.substring(from, at).toDouble()
    }
}

// ---- Units ----

private class Unit2(val kind: Char, val size: Double, val name: String)

private val units: Map<String, Unit2> = buildMap {
    fun put(kind: Char, size: Double, name: String, vararg words: String) = words.forEach { put(it, Unit2(kind, size, name)) }
    put('l', 1000.0, "kilometres", "km", "kms", "kilometre", "kilometres", "kilometer", "kilometers")
    put('l', 1.0, "metres", "m", "metre", "metres", "meter", "meters")
    put('l', 0.01, "centimetres", "cm", "cms", "centimetre", "centimetres", "centimeter", "centimeters")
    put('l', 0.001, "millimetres", "mm", "millimetre", "millimetres", "millimeter", "millimeters")
    put('l', 1609.344, "miles", "mile", "miles")
    put('l', 0.9144, "yards", "yard", "yards")
    put('l', 0.3048, "feet", "foot", "feet", "ft")
    put('l', 0.0254, "inches", "inch", "inches")
    put('w', 1000.0, "kilograms", "kg", "kgs", "kilo", "kilos", "kilogram", "kilograms")
    put('w', 1.0, "grams", "g", "gram", "grams")
    put('w', 453.59237, "pounds", "lb", "lbs", "pound", "pounds")
    put('w', 28.349523125, "ounces", "oz", "ounce", "ounces")
    put('w', 1000000.0, "tonnes", "ton", "tons", "tonne", "tonnes")
    put('v', 1.0, "litres", "l", "litre", "litres", "liter", "liters")
    put('v', 0.001, "millilitres", "ml", "millilitre", "millilitres", "milliliter", "milliliters")
    put('v', 3.785411784, "gallons", "gallon", "gallons")
    put('v', 0.2365882365, "cups", "cup", "cups")
    put('s', 1.0, "kilometres per hour", "kmph", "kph", "km/h", "kilometres per hour", "kilometers per hour")
    put('s', 1.609344, "miles per hour", "mph", "miles per hour")
    put('s', 3.6, "metres per second", "m/s", "metres per second", "meters per second")
    put('a', 1.0, "square metres", "square metres", "square meters", "sq m")
    put('a', 0.09290304, "square feet", "square feet", "square foot", "sq ft")
    put('a', 4046.8564224, "acres", "acre", "acres")
    put('a', 10000.0, "hectares", "hectare", "hectares")
    put('d', 1.0, "megabytes", "mb", "megabyte", "megabytes")
    put('d', 1024.0, "gigabytes", "gb", "gigabyte", "gigabytes")
    put('d', 1048576.0, "terabytes", "tb", "terabyte", "terabytes")
    put('t', 1.0, "degrees Celsius", "c", "celsius", "degrees celsius", "degree celsius", "centigrade")
    put('t', 2.0, "degrees Fahrenheit", "f", "fahrenheit", "degrees fahrenheit", "degree fahrenheit")
    put('t', 3.0, "kelvin", "k", "kelvin")
}

private val coins = mapOf(
    "rupee" to "INR", "rupees" to "INR", "inr" to "INR", "rs" to "INR", "dollar" to "USD", "dollars" to "USD", "usd" to "USD", "us dollars" to "USD",
    "euro" to "EUR", "euros" to "EUR", "eur" to "EUR", "pound sterling" to "GBP", "pounds sterling" to "GBP", "british pounds" to "GBP", "gbp" to "GBP",
    "yen" to "JPY", "jpy" to "JPY", "dirham" to "AED", "dirhams" to "AED", "aed" to "AED", "australian dollars" to "AUD", "aud" to "AUD",
    "canadian dollars" to "CAD", "cad" to "CAD", "singapore dollars" to "SGD", "sgd" to "SGD", "swiss francs" to "CHF", "chf" to "CHF", "yuan" to "CNY",
    "cny" to "CNY"
)

private val conversion = Regex("""(?:convert |how much is |how many .+? (?:is|are|in) |what(?:'s| is) )?(-?\d+(?:\.\d+)?) ?([a-z/ ]+?) (?:to|in|into|as) ([a-z/ ]+)""")
private val backwards = Regex("""how many ([a-z ]+?) (?:are |is )?(?:there )?in (an?|\d+(?:\.\d+)?) ([a-z ]+)""")

private fun convert(text: String): Ask? {
    val clean = text.trim().trimEnd('?', '.').replace("°", " degrees ").replace(Regex(" +"), " ")
    val (amount, from, to) = conversion.matchEntire(clean)?.let { Triple(it.groupValues[1].toDouble(), it.groupValues[2].trim(), it.groupValues[3].trim()) }
        ?: backwards.matchEntire(clean)?.let { Triple(it.groupValues[2].toDoubleOrNull() ?: 1.0, it.groupValues[3].trim(), it.groupValues[1].trim()) }
        ?: return null
    val a = units[from]
    val b = units[to]
    if (a != null && b != null && a.kind == b.kind) {
        val value = if (a.kind != 't') amount * a.size / b.size else {
            val celsius = if (a.size == 1.0) amount else if (a.size == 2.0) (amount - 32) * 5 / 9 else amount - 273.15
            if (b.size == 1.0) celsius else if (b.size == 2.0) celsius * 9 / 5 + 32 else celsius + 273.15
        }
        val rounded = if (abs(value) >= 1) (value * 100).roundToLong() / 100.0 else value
        return Ask.Fact("${shown(amount)} ${a.name} is ${shown(rounded)} ${b.name}.", "${shown(rounded)} ${b.name}", "${shown(amount)} ${a.name}", "unit")
    }
    val x = coins[from]
    val y = coins[to]
    return if (x != null && y != null && x != y) Ask.Money(amount, x, y) else null
}

// ---- Places and apps ----

private val zoneNames = mapOf(
    "mumbai" to "Asia/Kolkata", "delhi" to "Asia/Kolkata", "new delhi" to "Asia/Kolkata", "pune" to "Asia/Kolkata", "bangalore" to "Asia/Kolkata",
    "bengaluru" to "Asia/Kolkata", "chennai" to "Asia/Kolkata", "hyderabad" to "Asia/Kolkata", "india" to "Asia/Kolkata",
    "san francisco" to "America/Los_Angeles", "california" to "America/Los_Angeles", "seattle" to "America/Los_Angeles",
    "las vegas" to "America/Los_Angeles", "boston" to "America/New_York", "washington" to "America/New_York", "miami" to "America/New_York",
    "texas" to "America/Chicago", "houston" to "America/Chicago", "dallas" to "America/Chicago", "beijing" to "Asia/Shanghai", "china" to "Asia/Shanghai",
    "japan" to "Asia/Tokyo", "germany" to "Europe/Berlin", "munich" to "Europe/Berlin", "frankfurt" to "Europe/Berlin", "france" to "Europe/Paris",
    "england" to "Europe/London", "uk" to "Europe/London", "the uk" to "Europe/London", "uae" to "Asia/Dubai", "abu dhabi" to "Asia/Dubai",
    "italy" to "Europe/Rome", "milan" to "Europe/Rome", "spain" to "Europe/Madrid", "barcelona" to "Europe/Madrid", "switzerland" to "Europe/Zurich",
    "geneva" to "Europe/Zurich", "nepal" to "Asia/Kathmandu", "sri lanka" to "Asia/Colombo", "pakistan" to "Asia/Karachi", "bangladesh" to "Asia/Dhaka"
)

fun zoneOf(place: String): ZoneId? {
    val name = place.trim().lowercase()
    val id = zoneNames[name] ?: ZoneId.getAvailableZoneIds()
        .filter { '/' in it && !it.startsWith("Etc") && !it.startsWith("SystemV") }
        .firstOrNull { it.substringAfterLast('/').replace('_', ' ').lowercase() == name }
    return id?.let { runCatching { ZoneId.of(it) }.getOrNull() }
}

/** How many letters have to change to turn [a] into [b]. */
private fun distance(a: String, b: String): Int {
    var row = IntArray(b.length + 1) { it }
    a.forEachIndexed { i, ca ->
        val next = IntArray(b.length + 1)
        next[0] = i + 1
        b.forEachIndexed { j, cb -> next[j + 1] = minOf(next[j] + 1, row[j + 1] + 1, row[j] + if (ca == cb) 0 else 1) }
        row = next
    }
    return row[b.length]
}

/** The app or person meant by a name that was heard, which is seldom spelled as it is written. */
fun nearest(heard: String, names: List<String>): String? {
    fun bare(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    val want = bare(heard)
    if (want.isEmpty()) return null
    names.firstOrNull { bare(it) == want }?.let { return it }
    // "WhatsApp" for "whats app messenger", "Maps" for "google maps".
    val spoken = heard.lowercase().split(' ').filter { it.isNotEmpty() }
    names.filter { bare(it).startsWith(want) }.minByOrNull { it.length }?.let { return it }
    names.filter { name -> val b = bare(name); b.length > 2 && (spoken.any { it == b } || want.endsWith(b) || want.startsWith(b)) }
        .maxByOrNull { it.length }?.let { return it }
    names.filter { want.length > 2 && want in bare(it) }.minByOrNull { it.length }?.let { return it }
    val allowed = if (want.length >= 8) 2 else if (want.length >= 5) 1 else 0
    return names.map { it to distance(want, bare(it)) }.filter { it.second <= allowed }.minByOrNull { it.second }?.first
}

// ---- Understanding ----

private val manners = Regex(
    """^(?:(?:hey|hi|ok|okay|hello) siri\b|siri\b|please|can you|could you|would you|will you|i want to|i want you to|i'd like to|i would like to|kindly|just|now)[, ]+"""
)

/** Lower case, without politeness or a wake phrase, with numbers in digits. */
fun tidyWords(text: String): String {
    var words = text.trim().replace('’', '\'').lowercase().replace(Regex("""[!?]+$"""), "").trimEnd('.').replace(Regex("""\s+"""), " ")
    // Speech recognition writes "a.m." with full stops, which must survive the trimming above.
    words = words.replace(Regex("""\b([ap])\.? ?m\b\.?"""), "$1m")
    while (true) {
        val next = words.replaceFirst(manners, "").replace(Regex(""",? please$"""), "")
        if (next == words) break
        words = next
    }
    return digits(words).trim()
}

private val stops = Regex("""(?:never ?mind|cancel|stop|forget it|nothing|go away|close|dismiss|bye|goodbye|that's all|no thanks?|thats all)""")

private fun spokenTime(time: LocalTime): String = time.format(DateTimeFormatter.ofPattern(if (time.minute == 0) "h a" else "h:mm a", Locale.US))

private fun String.title() = replaceFirstChar { it.uppercase() }

private val danger = Regex(
    """\b(kill(?:ing)? myself|end(?:ing)? my life|(?:want|wanna|going) to die|suicid(?:e|al)|hurt(?:ing)? myself|harm(?:ing)? myself|don'?t want to (?:live|be alive)|no reason to live)\b"""
)

/** The person and the words in "message Asha that I'm late". Only names that end where the words begin can be told apart. */
private fun message(text: String, raw: String): Ask? {
    val start = Regex("""^(?:send (?:an? )?)?(whatsapp|text|message|sms)(?: message)?(?: to)? (.+)$""").find(text)
        ?: Regex("""^send (.+?) an? (whatsapp|text|message|sms)(?: message)?(.*)$""").find(text)?.let {
            return parts(it.groupValues[1] + it.groupValues[3], it.groupValues[2] == "whatsapp", raw)
        }
        ?: Regex("""^tell (.+)$""").find(text)?.takeIf { !Regex("""^tell me\b""").containsMatchIn(text) }?.let { return parts(it.groupValues[1], false, raw) }
        ?: Regex("""^(?:send (?:an? )?)?(whatsapp|text|message|sms)(?: message)?$""").find(text)?.let {
            return Ask.Need(Slot(Slot.Kind.MessageWho, whatsapp = it.groupValues[1] == "whatsapp"), "Who should I send it to?")
        }
        ?: return null
    return parts(start.groupValues[2], start.groupValues[1] == "whatsapp", raw)
}

private fun parts(rest: String, whatsapp: Boolean, raw: String): Ask {
    val on = whatsapp || Regex("""\b(on|via|using|through) whatsapp\b""").containsMatchIn(rest)
    val clean = rest.replace(Regex("""\b(on|via|using|through) whatsapp\b"""), " ").replace(Regex(" +"), " ").trim()
    // "text Mom I'll be late" has nothing between the two, but few names go on with words like these.
    val split = Regex("""^(.+?)(?: that | saying | to say | and say |, )(.+)$""").find(clean)
        ?: Regex("""^(.+?) ((?:i|i'm|i'll|i've|i'd|we|we're|we'll|you|you're|it's|let's|please|can|could|will|are|is|do|did|don't|where|what|when|why|how|happy|good|hi|hello|hey|sorry|thanks?|yes|no|ok|okay|on my way|call me|come|reached|running late)\b.*)$""").find(clean)
    val who = split?.groupValues?.get(1) ?: clean
    val words = split?.groupValues?.get(2).orEmpty()
    if (words.isEmpty()) return Ask.Need(Slot(Slot.Kind.MessageWords, who.trim(), on), "What do you want to say?")
    // The message goes out as it was said, capitals included.
    val at = raw.lowercase().indexOf(words)
    return Ask.Message(who.trim(), (if (at >= 0) raw.substring(at) else words).trim().title(), on)
}

/** The assistants that can be asked by name, as people say them and as speech recognition writes them. */
private val assistants = listOf(
    Triple("""chat ?g(?:p|b|e)? ?t|chat jpt|gpt""", "ChatGPT", "com.openai.chatgpt"), Triple("gemini", "Gemini", "com.google.android.apps.bard"),
    Triple("claude|claud|clod", "Claude", "com.anthropic.claude"), Triple("perplexity", "Perplexity", "ai.perplexity.app.android"),
    Triple("grok|groc", "Grok", "ai.x.grok"), Triple("copilot|co-pilot", "Copilot", "com.microsoft.copilot"), Triple("deep ?seek", "DeepSeek", "com.deepseek.chat")
)

/** "Ask ChatGPT for a dinner with eggs and rice", or null when no assistant is named that way. */
internal fun handed(raw: String): Ask.Hand? {
    val plain = raw.trim().replace(Regex("""^(?:hey |hi |ok |okay )?siri[, ]+""", RegexOption.IGNORE_CASE), "")
    assistants.forEach { (said, name, helper) ->
        val found = Regex("""^(?:please )?(?:ask|use) (?:$said)\b[,:]?\s*(.*)$""", RegexOption.IGNORE_CASE).find(plain) ?: return@forEach
        val question = found.groupValues[1].trim().replaceFirstChar { it.uppercase() }
        return if (question.isEmpty()) null else Ask.Hand(helper, name, question)
    }
    return null
}

/** Works out what [said] asks for. [apps] are the names on the phone, and [slot] a detail Siri has just asked about. */
fun understand(said: String, apps: List<String>, now: LocalDateTime, slot: Slot? = null): Ask {
    val raw = said.trim()
    val text = tidyWords(raw)
    if (text.isEmpty() || stops.matches(text)) return Ask.Bye
    if (slot != null) fill(slot, text, raw, apps, now)?.let { return it }
    if (!danger.containsMatchIn(raw.lowercase().replace('’', '\''))) handed(raw)?.let { return it }

    // Timers and alarms.
    if (Regex("""\b(timer|countdown)\b""").containsMatchIn(text) || Regex("""^(count down|start counting)""").containsMatchIn(text)) {
        val verb = when {
            Regex("""\b(cancel|stop|delete|end|remove|clear|turn off)\b""").containsMatchIn(text) -> "cancel"
            Regex("""\b(pause|hold)\b""").containsMatchIn(text) -> "pause"
            Regex("""\b(resume|continue|unpause)\b""").containsMatchIn(text) -> "resume"
            Regex("""\b(how (much|long)|left|remaining|check)\b""").containsMatchIn(text) -> "left"
            else -> null
        }
        if (verb != null) return Ask.TimerVerb(verb)
        return lengthOf(text)?.let { Ask.Timer(it) } ?: Ask.Need(Slot(Slot.Kind.Timer), "For how long?")
    }
    Regex("""^wake me(?: up)?\b(.*)$|\balarms?\b""").find(text)?.let {
        if (Regex("""\b(show|see|list|what|which|cancel|delete|turn off|remove)\b""").containsMatchIn(text)) return Ask.Device("alarms")
        return alarm(text, now) ?: Ask.Need(Slot(Slot.Kind.Alarm), "What time should I set it for?")
    }
    Regex("""^(?:remind me|set a reminder|add a reminder|create a reminder|reminder)(?: to| that| about| for)?\b ?(.*)$""").find(text)?.let {
        val what = it.groupValues[1].trim()
        return if (what.isEmpty()) Ask.Need(Slot(Slot.Kind.RemindWhat), "What do you want to be reminded about?") else remind(what, now)
    }

    // People.
    Regex("""^(?:call|phone|ring|dial|make a call to|give a call to)(?: up)?\b ?(.*)$""").find(text)?.let {
        val who = it.groupValues[1].replace(Regex("""\b(on|with) (speaker|speakerphone|phone|mobile)\b"""), "").trim()
        return if (who.isEmpty()) Ask.Need(Slot(Slot.Kind.CallWho), "Who would you like to call?") else Ask.Call(who)
    }
    message(text, raw)?.let { return it }
    if (danger.containsMatchIn(raw.lowercase().replace('’', '\''))) return Ask.Care

    // The calendar.
    Regex("""^(?:add|create|schedule|set up|make|put)(?: me)?(?: an?| the)?(?: new)? ((?:event|meeting|appointment|call)\b.*)$""").find(text)?.let {
        val what = it.groupValues[1].replace(Regex("""^event(?: called| named| for)? ?"""), "").replace(Regex(""" (?:in|to|on) (?:my |the )?calendar"""), "").trim()
        return if (what.isEmpty()) Ask.Need(Slot(Slot.Kind.RemindWhat), "What should I call it?") else remind(what, now)
    }
    if (Regex("""\b(calendar|schedule|agenda|meetings?|appointments?|events?)\b""").containsMatchIn(text) &&
        Regex("""^(what|when|show|read|check|do i|any|my|tell|how)""").containsMatchIn(text) &&
        !(text.startsWith("show") && nearest(text.replace(Regex("""^show(?: me)?(?: the| my)? """), ""), apps) != null)
    ) {
        if (Regex("""\b(next|when)\b""").containsMatchIn(text) && dayOf(text, now.toLocalDate()) == null) return Ask.Agenda(null)
        return Ask.Agenda((dayOf(text, now.toLocalDate()) ?: now.toLocalDate()).let { ChronoUnit.DAYS.between(now.toLocalDate(), it).toInt() })
    }

    // Switches.
    if (Regex("""\b(torch|flashlight|flash light)\b""").containsMatchIn(text)) return Ask.Torch(!Regex("""\b(off|stop|disable)\b""").containsMatchIn(text))
    if (Regex("""\b(volume|louder|quieter|softer|mute|unmute)\b""").containsMatchIn(text)) return Ask.Volume(level(text), step(text))
    if (Regex("""\b(brightness|brighter|dimmer|dim the screen|dim screen)\b""").containsMatchIn(text)) return Ask.Brightness(level(text), step(text))
    rest(text)?.let { return it }
    switch(text)?.let { return it }
    device(text)?.let { return Ask.Device(it) }

    // Music.
    when {
        Regex("""^(?:pause|stop)(?: the| this)?(?: music| song| playback| audio| track)?$""").matches(text) -> return Ask.Media("pause")
        Regex("""^(?:resume|continue|unpause|play)(?: the| my)?(?: music| song| playback| audio)?$""").matches(text) -> return Ask.Media("play")
        Regex("""^(?:next|skip)(?: the| this)?(?: song| track| one)?$|^play the next (?:song|track)$""").matches(text) -> return Ask.Media("next")
        Regex("""^(?:previous|last|go back)(?: song| track| a song)?$|^play the (?:previous|last) (?:song|track)$""").matches(text) -> return Ask.Media("previous")
        Regex("""^what(?:'s| is)(?: this)? (?:song|playing|this song).*|^what song is this.*|^who sings this.*|^which song is.*""").matches(text) -> return Ask.Media("what")
    }
    Regex("""^play (.+)$""").find(text)?.let { return Ask.Play(raw.substringAfter(' ', it.groupValues[1]).trim().let { w -> if (w.isEmpty()) it.groupValues[1] else w }) }

    // Notifications.
    if (Regex("""\b(notifications?|messages?)\b""").containsMatchIn(text) && Regex("""^(read|check|show|any|do i have|what|tell me)\b""").containsMatchIn(text)) {
        return Ask.Notices(Regex("""\bfrom (.+)$""").find(text)?.groupValues?.get(1))
    }

    // Apps, before questions, so that "open calculator" is never looked up.
    Regex("""^(?:open|launch|start|run|go to|show me|show|take me to)\b(?: up)?(?: the| my)? ?(.*?)(?: app| application)?$""").find(text)?.let {
        val name = it.groupValues[1].trim()
        if (name.isEmpty()) return Ask.Need(Slot(Slot.Kind.OpenWhat), "Which app?")
        nearest(name, apps)?.let { app -> return Ask.Open(app) }
        if (text.startsWith("take me to") || text.startsWith("go to")) return Ask.Go(name, true)
        if (Regex("""^(open|launch|run)\b""").containsMatchIn(text)) return Ask.Say("I couldn't find an app called ${name.title()}.")
    }

    // Ways and places.
    Regex("""^(?:navigate(?: me)? to|directions? to|get (?:me )?directions? to|drive(?: me)? to|how do i get to|route to|where is|where's|find) (.+)$""").find(text)?.let {
        val place = it.groupValues[1]
        if (!text.startsWith("find") || Regex("""\b(near|nearby|nearest|closest)\b""").containsMatchIn(place)) {
            if (!Regex("""^(my phone|my)\b""").containsMatchIn(place)) {
                return Ask.Go(place, Regex("""^(navigate|direction|get|drive|how|route)""").containsMatchIn(text))
            }
        }
    }
    if (Regex("""\b(near me|nearby|nearest|closest)\b""").containsMatchIn(text)) return Ask.Go(text.replace(Regex("""^(?:where is|where's|show me|find|what's|what is)(?: the)? """), ""))

    // Weather.
    if (Regex("""\b(weather|forecast|temperature|rain(?:ing)?|umbrella|humid(?:ity)?|snow(?:ing)?|how (?:hot|cold|warm) is it)\b""").containsMatchIn(text) &&
        convert(text) == null
    ) {
        val place = Regex("""\b(?:in|at|for) (?!the (?:morning|evening|afternoon)|today|tomorrow|tonight|this|next)([a-z .'\-]+?)(?: today| tomorrow| tonight| right now| now| on [a-z]+| this .*| next .*)?$""")
            .find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() && it !in weekdays }
        val day = dayOf(text, now.toLocalDate())
        return Ask.Weather(place, if (day == null) 0 else ChronoUnit.DAYS.between(now.toLocalDate(), day).toInt().coerceIn(0, 6))
    }

    clockQuestion(text, now)?.let { return it }
    convert(text)?.let { return it }
    calculate(text)?.let {
        val asked = raw.trimEnd('?', '.').replace(Regex("""^(?:[Ww]hat(?:'s|’s| is)|[Cc]alculate|[Hh]ow much is) """), "")
        return Ask.Fact("That's ${shown(it)}.", shown(it), asked, "sum")
    }
    small(text)?.let { return it }

    // Searching, looking up, and everything else.
    Regex("""^(?:search(?: the web| google| online)?(?: for)?|google|look up on (?:the web|google)) (.+)$""").find(text)?.let { return Ask.Search(it.groupValues[1]) }
    Regex("""^(?:who(?:'s| is| was| are| were)|what(?:'s| is| was| are| were)|define|look up|tell me about|what do you know about|information (?:on|about)) (?:an? |the )?(.+)$""")
        .find(text)?.let {
            val topic = it.groupValues[1]
            // Long or personal questions are not the name of an article.
            val named = topic.split(' ').size <= 5 && !Regex("""\b(my|your|i|we|you|best|should|better|difference|between|why|how)\b""").containsMatchIn(topic)
            return if (named) Ask.Look(topic, raw) else Ask.Think(raw)
        }
    // Just the name of an app.
    if (text.split(' ').size <= 3) apps.firstOrNull { it.equals(text, ignoreCase = true) }?.let { return Ask.Open(it) }
    return Ask.Think(raw)
}

/** What a question of fact is about, for looking it up, or null when no article could settle it. */
fun subjectOf(question: String): String? {
    val text = tidyWords(question)
    if (Regex("""\b(i|me|my|we|our|you|your|should|best|better|worth)\b""").containsMatchIn(text)) return null
    val shape = Regex(
        """^(?:how (?:tall|old|big|high|deep|long|far|heavy|fast|large|many people live in|much does)|when (?:was|is|did|were)|where (?:was|is|did|were)|who (?:is|was|are|were|invented|discovered|wrote|made|founded|directed|won|painted|built)|what (?:is|was|are|were|does)|which|what|capital of|population of)\b"""
    )
    if (!shape.containsMatchIn(text)) return null
    return text.replace(Regex("""^how (?:tall|old|big|high|deep|long|heavy|fast|large) (?:is|was|are|were) (?:the )?"""), "")
        .replace(Regex("""^how many people live in """), "").trim().ifEmpty { null }
}

/** The first sentence, and the second if both are short. A full stop after an initial or "Dr" does not end one. */
fun firstSentences(text: String): String {
    val ends = Regex("""(?<![A-Z]|\b(?:Dr|Mr|Mrs|Ms|St|No|vs|etc))[.!?](?=\s+[A-Z“"])""").findAll(text).map { it.range.last + 1 }.toList()
    val first = ends.firstOrNull() ?: return text.trim()
    val second = ends.getOrNull(1) ?: text.length
    return text.substring(0, if (first < 90 && second <= 220) second else first).trim()
}

private fun fill(slot: Slot, text: String, raw: String, apps: List<String>, now: LocalDateTime): Ask? = when (slot.kind) {
    Slot.Kind.Timer -> (lengthOf(text) ?: text.toIntOrNull()?.times(60))?.let { Ask.Timer(it) }
    Slot.Kind.Alarm -> alarm("at $text", now)
    Slot.Kind.CallWho -> Ask.Call(text.removePrefix("call "))
    Slot.Kind.MessageWho -> Ask.Need(Slot(Slot.Kind.MessageWords, text.removePrefix("to "), slot.whatsapp), "What do you want to say?")
    Slot.Kind.MessageWords -> Ask.Message(slot.who, raw.title(), slot.whatsapp)
    Slot.Kind.RemindWhat -> remind(text.removePrefix("to "), now)
    Slot.Kind.RemindWhen -> (remind("at $text", now) as? Ask.Remind)?.at?.let { Ask.Remind(slot.who, it) }
        ?: (remind(text, now) as? Ask.Remind)?.at?.let { Ask.Remind(slot.who, it) }
    Slot.Kind.OpenWhat -> nearest(text, apps)?.let { Ask.Open(it) }
    Slot.Kind.WeatherWhere -> Ask.Weather(text.removePrefix("in ").removePrefix("i'm in ").removePrefix("it's ").trim(), slot.who.toIntOrNull() ?: 0)
}

private val family = listOf(
    listOf("mom", "mum", "mummy", "mommy", "mother", "maa", "ma", "aai", "amma", "mumma"),
    listOf("dad", "daddy", "papa", "pappa", "father", "baba", "appa", "pa"),
    listOf("wife", "wifey"), listOf("husband", "hubby"), listOf("brother", "bro", "bhai", "bhaiya", "dada"), listOf("sister", "sis", "didi", "tai")
)

/** The places in [names] of whoever [heard] may mean, the likeliest first: whole names, then parts of names, then near misses. */
fun people(heard: String, names: List<String>): List<Int> {
    fun parts(s: String) = s.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }
    val want = parts(heard.removePrefix("my "))
    if (want.isEmpty()) return emptyList()
    val same = family.firstOrNull { want.size == 1 && want[0] in it } ?: emptyList()
    val split = names.map { parts(it) }
    val exact = split.indices.filter { split[it] == want }
    if (exact.isNotEmpty()) return exact
    val whole = split.indices.filter { at -> want.all { w -> split[at].any { it == w } } }
    if (whole.isNotEmpty()) return whole.sortedBy { split[it].size }
    val kin = split.indices.filter { at -> split[at].any { it in same } }
    if (kin.isNotEmpty()) return kin.sortedBy { split[it].size }
    val begun = split.indices.filter { at -> want.all { w -> split[at].any { it.startsWith(w) } } }
    if (begun.isNotEmpty()) return begun.sortedBy { split[it].size }
    // Names are often written down differently from how they are heard.
    fun miss(at: Int) = want.sumOf { w -> split[at].minOfOrNull { distance(w, it) } ?: 99 }
    val slack = want.map { if (it.length >= 6) 2 else if (it.length >= 4) 1 else 0 }.sum()
    return split.indices.map { it to miss(it) }.filter { (_, miss) -> miss <= slack }
        .sortedBy { it.second }.map { it.first }.take(4)
}

private fun alarm(text: String, now: LocalDateTime): Ask? {
    // "Wake me in 20 minutes" is a time too.
    Regex("""\bin (.+)$""").find(text)?.let { lengthOf(it.groupValues[1]) }?.let {
        return Ask.Alarm(now.plusSeconds(it.toLong()).toLocalTime().truncatedTo(ChronoUnit.MINUTES), "", emptyList())
    }
    var time = clockOf(text, now) ?: return null
    // Whoever wants to be woken at seven means the morning, whatever the time is now.
    if (text.startsWith("wake me") && time.hour in 16..23 && !Regex("""\b(?:pm|evening|night|tonight|afternoon)\b|\b(?:1[6-9]|2[0-3])[: ]\d\d\b""").containsMatchIn(text)) time = time.minusHours(12)
    val every = Regex("""\b(every|each|daily|everyday)\b""").containsMatchIn(text)
    val days = when {
        Regex("""\bweekdays?\b""").containsMatchIn(text) -> DayOfWeek.values().take(5)
        Regex("""\bweekends?\b""").containsMatchIn(text) -> DayOfWeek.values().drop(5)
        every && Regex("""\b(day|daily|everyday|morning|evening|night)\b""").containsMatchIn(text) -> DayOfWeek.values().toList()
        every -> weekdays.filter { Regex("\\b${it.key}s?\\b").containsMatchIn(text) }.values.toList()
        else -> emptyList()
    }
    val label = Regex("""\b(?:called|named|labelled|labeled) (.+)$""").find(text)?.groupValues?.get(1)?.title().orEmpty()
    return Ask.Alarm(time, label, days)
}

private fun remind(text: String, now: LocalDateTime): Ask {
    val after = Regex("""\bin ((?:\d|an?\b|half).*)$""").find(text)?.let { match -> lengthOf(match.groupValues[1])?.let { match to it } }
    if (after != null) {
        return Ask.Remind(text.removeRange(after.first.range).trim().removePrefix("to ").title(), now.plusSeconds(after.second.toLong()).truncatedTo(ChronoUnit.MINUTES))
    }
    val day = dayOf(text, now.toLocalDate())
    val time = clockOf(text, now)
    val what = text
        .replace(Regex("""\b(?:at|by) (?:noon|midnight|(?:half|quarter) (?:past|to) \d+|\d{1,2}(?:[.: ]\d{2})?(?: ?[ap]m)?(?: o'?clock)?)(?: in the (?:morning|evening|afternoon)| at night)?"""), " ")
        .replace(Regex("""\b(?:on )?(?:day after tomorrow|tomorrow|today|tonight|${weekdays.keys.joinToString("|")})(?: (?:morning|evening|afternoon|night))?\b"""), " ")
        .replace(Regex(" +"), " ").trim().removePrefix("to ").trim()
    val at = when {
        time != null -> {
            val on = (day ?: now.toLocalDate()).atTime(time)
            if (day == null && !on.isAfter(now)) on.plusDays(1) else on
        }
        day != null -> day.atTime(9, 0)
        else -> null
    }
    return Ask.Remind(what.ifEmpty { "Reminder" }.title(), at)
}

private fun level(text: String): Int? = when {
    Regex("""\b(unmute)\b""").containsMatchIn(text) -> 40
    Regex("""\b(mute|silent)\b""").containsMatchIn(text) -> 0
    Regex("""\b(max|maximum|full|highest)\b""").containsMatchIn(text) -> 100
    Regex("""\b(min|minimum|lowest)\b""").containsMatchIn(text) -> 5
    Regex("""\bhalf\b""").containsMatchIn(text) -> 50
    else -> Regex("""\b(\d{1,3})\b""").find(text)?.takeIf { !Regex("""\bby \d""").containsMatchIn(text) }?.groupValues?.get(1)?.toInt()?.coerceIn(0, 100)
}

private fun step(text: String): Int {
    val by = Regex("""\bby (\d{1,3})""").find(text)?.groupValues?.get(1)?.toInt() ?: 20
    return if (Regex("""\b(down|lower|decrease|reduce|quieter|softer|less|dimmer|dim)\b""").containsMatchIn(text)) -by else by
}

private val switchNames = listOf(
    "wifi" to "wi-? ?fi", "bluetooth" to "bluetooth", "airplane" to "(?:airplane|aeroplane|flight) mode", "data" to "(?:mobile|cellular) data", "hotspot" to "(?:personal )?hotspot|tethering",
    "focus" to "do not disturb|dnd|focus(?: mode)?", "saver" to "battery saver|low power(?: mode)?|power saving(?: mode)?", "dark" to "dark (?:mode|theme)", "location" to "location(?: services)?|gps", "nfc" to "nfc"
)

private val lasting = Regex("""\bfor (?:(an?|\d{1,3}) (hours?|minutes?|mins?)|half an hour)\b""")

/** "Turn on Work Focus", "sleep mode off", "do not disturb for an hour". Without a name or a time it is a switch like the others. */
private fun rest(text: String): Ask? {
    if (Regex("""\b(?:settings?|is|what|why|how|when|battery|power|airplane|flight|dark|saving)\b""").containsMatchIn(text)) return null
    val off = Regex("""\b(?:off|disable|deactivate|stop|end)\b""").containsMatchIn(text)
    val on = Regex("""\b(?:on|enable|activate|start|set)\b""").containsMatchIn(text)
    val long = lasting.find(text)
    val minutes = long?.let { if (it.groupValues[1].isEmpty()) 30 else (it.groupValues[1].toIntOrNull() ?: 1) * if (it.groupValues[2].startsWith("h")) 60 else 1 }
    if (Regex("""\b(?:do not disturb|dnd)\b""").containsMatchIn(text)) return if (minutes != null && !off) Ask.Rest("do not disturb", true, minutes) else null
    val bare = (if (long != null) text.removeRange(long.range) else text).replace(Regex("""\b(?:turn|switch|put|set|on|off|enable|disable|activate|deactivate|start|stop|end|my|the|to|please)\b"""), " ")
        .replace(Regex(" +"), " ").trim()
    val name = Regex("""^(.+) focus(?: mode)?$""").find(bare)?.groupValues?.get(1)
        ?: Regex("""^(personal|work|sleep|driving|fitness|gaming|mindfulness|reading) mode$""").find(bare)?.groupValues?.get(1)
    if (name == null) return if (bare == "focus" && minutes != null && !off) Ask.Rest("", true, minutes) else null
    return if (off || on || minutes != null) Ask.Rest(name, !off, minutes) else null
}

/** "Turn on Wi-Fi", "Bluetooth off", "enable dark mode": a switch with a word that says where it is to go. */
private fun switch(text: String): Ask? {
    val on = when {
        Regex("""\b(?:off|disable|deactivate|stop)\b""").containsMatchIn(text) -> false
        Regex("""\b(?:on|enable|activate|start)\b""").containsMatchIn(text) -> true
        Regex("""\btoggle\b""").containsMatchIn(text) -> null
        else -> return null
    }
    if (Regex("""\b(?:settings?|is|what|why|how|when)\b""").containsMatchIn(text)) return null
    return switchNames.firstOrNull { Regex("\\b(?:${it.second})\\b").containsMatchIn(text) }?.let { Ask.Switch(it.first, on) }
}

private fun device(text: String): String? = when {
    Regex("""\b(screen ?shot|capture (?:the|my) screen)\b""").containsMatchIn(text) -> "screenshot"
    Regex("""^lock (?:the |my )?(?:phone|screen)$|^turn off (?:the |my )?screen$""").containsMatchIn(text) -> "lock"
    Regex("""\b(restart|reboot|shut ?down|power off|switch off|turn off) (?:the |my |this )?(phone|device)\b|^power off$""").containsMatchIn(text) -> "power"
    Regex("""\bwi-? ?fi\b""").containsMatchIn(text) -> "wifi"
    Regex("""\bbluetooth\b""").containsMatchIn(text) -> "bluetooth"
    Regex("""\b(airplane|aeroplane|flight) mode\b""").containsMatchIn(text) -> "airplane"
    Regex("""\b(mobile|cellular) data\b""").containsMatchIn(text) -> "data"
    Regex("""\b(do not disturb|dnd|focus)\b""").containsMatchIn(text) -> "focus"
    Regex("""\b(hotspot|tethering)\b""").containsMatchIn(text) -> "hotspot"
    Regex("""\b(battery|charge left|how much charge)\b""").containsMatchIn(text) && !Regex("""\b(saver|low power)\b""").containsMatchIn(text) -> "battery"
    Regex("""\b(battery saver|low power|power saving)\b""").containsMatchIn(text) -> "saver"
    Regex("""\b(take|click) (?:a |my )?(selfie|photo|picture)\b""").containsMatchIn(text) -> "camera"
    Regex("""^(?:show |see |open )?(?:my )?(?:recent apps|recents|multitasking)$""").containsMatchIn(text) -> "recents"
    else -> null
}

private fun clockQuestion(text: String, now: LocalDateTime): Ask? {
    Regex("""\btime\b.*?\b(?:in|at) (.+)$""").find(text)?.let { match ->
        val place = match.groupValues[1].removeSuffix(" right now").removeSuffix(" now")
        val zone = zoneOf(place) ?: return@let
        val there = ZonedDateTime.now(zone)
        val name = place.split(' ').joinToString(" ") { it.title() }
        return Ask.Fact("It's ${spokenTime(there.toLocalTime())} in $name.", spokenTime(there.toLocalTime()), name, "time")
    }
    if (Regex("""^(?:what(?:'s| is) the time|what time is it|time|tell me the time|current time|the time)(?: now| right now)?$""").matches(text)) {
        return Ask.Fact("It's ${spokenTime(now.toLocalTime())}.", spokenTime(now.toLocalTime()), now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.US)), "time")
    }
    if (Regex("""\b(?:what(?:'s| is)?|which|tell me)\b.*\b(?:date|day)\b""").containsMatchIn(text) && !Regex("""\b(of|for|when|birthday)\b""").containsMatchIn(text)) {
        val day = dayOf(text, now.toLocalDate()) ?: now.toLocalDate()
        val words = day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.US))
        val lead = if (day == now.toLocalDate()) "It's" else "That's"
        return Ask.Fact("$lead $words.", words, day.year.toString())
    }
    Regex("""^how many days (?:until|till|to|before) (.+)$""").find(text)?.let { match ->
        val day = namedDay(match.groupValues[1], now.toLocalDate()) ?: return@let
        val days = ChronoUnit.DAYS.between(now.toLocalDate(), day)
        val words = if (days == 1L) "1 day" else "$days days"
        return Ask.Fact("It's $words until ${match.groupValues[1].title()}.", words, day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.US)))
    }
    return null
}

private val feasts = mapOf(
    "christmas" to (12 to 25), "new year" to (1 to 1), "new years" to (1 to 1), "new year's" to (1 to 1), "new year's day" to (1 to 1),
    "new year's eve" to (12 to 31), "valentine's day" to (2 to 14), "halloween" to (10 to 31), "independence day" to (8 to 15),
    "republic day" to (1 to 26), "gandhi jayanti" to (10 to 2)
)

private fun namedDay(text: String, today: LocalDate): LocalDate? {
    val name = text.trim()
    feasts[name]?.let { (month, day) -> return LocalDate.of(today.year, month, day).let { if (it.isBefore(today)) it.plusYears(1) else it } }
    val months = java.time.Month.values().associateBy { it.getDisplayName(TextStyle.FULL, Locale.ENGLISH).lowercase() }
    val match = Regex("""(\d{1,2})(?:st|nd|rd|th)?(?: of)? ([a-z]+)|([a-z]+) (\d{1,2})(?:st|nd|rd|th)?""").matchEntire(name) ?: return dayOf(name, today)
    val month = months[match.groupValues[2].ifEmpty { match.groupValues[3] }] ?: return null
    val day = match.groupValues[1].ifEmpty { match.groupValues[4] }.toInt()
    return runCatching { LocalDate.of(today.year, month, day) }.getOrNull()?.let { if (it.isBefore(today)) it.plusYears(1) else it }
}

private val jokes = listOf(
    "I told my alarm clock we should see other people. It went off.",
    "My calendar is in great shape. It has been working out for 365 days.",
    "I asked the timer how it felt about its job. It said its days are numbered, but only up to 24 hours.",
    "The flashlight and I had an argument. It made some bright points.",
    "I tried to write a song about a broken pencil, but there was no point."
)

/** Small talk, and the few things that only need chance. */
private fun small(text: String): Ask? = when {
    Regex("""^(?:hello|hi|hey|good (?:morning|afternoon|evening)|namaste|how are you.*)$""").matches(text) -> Ask.Say("Hello! What can I do for you?")
    Regex("""^good night.*""").matches(text) -> Ask.Say("Good night. Sleep well.")
    Regex("""^(?:do you love me|i love you|i like you|you're (?:the best|great|awesome|amazing)).*""").matches(text) -> Ask.Say("That's kind of you. I'm happy to help.")
    Regex("""\b(joke|make me laugh|something funny)\b""").containsMatchIn(text) -> Ask.Say(jokes.random())
    Regex("""^(?:thanks?|thank you).*$""").matches(text) -> Ask.Say("You're welcome.")
    Regex("""^(?:who|what) are you$|^what(?:'s| is) your name$""").matches(text) ->
        Ask.Say("I'm the assistant built into SKUI. I open apps, set timers and alarms, make calls, press the phone's switches and look things up.")
    Regex("""^(?:what can you do|help)$""").matches(text) ->
        Ask.Say("Try: set a timer for 10 minutes, call Mom, what's 18 percent of 2,400, weather in Pune, or open WhatsApp.")
    Regex("""\b(flip|toss) (?:a )?coin\b""").containsMatchIn(text) -> listOf("Heads", "Tails").random().let { Ask.Fact("It's ${it.lowercase()}.", it, "Coin toss") }
    Regex("""\broll (?:a |the )?(dice|die)\b""").containsMatchIn(text) -> (1..6).random().let { Ask.Fact("It's a $it.", "$it", "Dice") }
    Regex("""\brandom number\b""").containsMatchIn(text) -> {
        val ends = Regex("""\d+""").findAll(text).map { it.value.toLong() }.toList()
        val low = if (ends.size > 1) minOf(ends[0], ends[1]) else 1L
        val high = if (ends.size > 1) maxOf(ends[0], ends[1]) else ends.firstOrNull() ?: 100L
        (low..maxOf(low, high)).random().let { Ask.Fact("How about $it?", "$it", "From $low to $high") }
    }
    else -> null
}
