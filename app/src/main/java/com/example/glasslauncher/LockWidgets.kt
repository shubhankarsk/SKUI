package com.example.glasslauncher

import android.app.AlarmManager
import android.app.KeyguardManager
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Everything the lock screen can tell, as far as it is known. */
internal class LockFacts(
    val battery: Battery, val buds: Int, val sky: Sky?, val events: List<DayEvent>?, val alarm: Long, val minute: Long, val hours24: Boolean, val now: LocalDateTime,
    /** SKUI may see devices nearby, which it takes to know how full the earbuds are. */
    val devices: Boolean = true
)

/** One kind of widget for the row under the clock, and whether its [section] of the list is the first of its app. */
internal class LockWidget(val id: String, val title: String, val section: String)

/** Every widget there is. Those with a city are made from the cities of the clock on Home. */
internal fun lockWidgets(zones: List<String>): List<LockWidget> = listOf(
    LockWidget("battery", "Battery", "Batteries"), LockWidget("battery_wide", "Batteries", "Batteries"), LockWidget("buds", "Earbuds", "Batteries"),
    LockWidget("day", "Today", "Calendar"), LockWidget("event_wide", "Up Next", "Calendar"),
    LockWidget("alarm", "Next Alarm", "Clock"), LockWidget("alarm_wide", "Next Alarm", "Clock")
) + zones.distinct().flatMap { zone -> listOf(LockWidget("clock:$zone", zoneCity(zone), "Clock"), LockWidget("clock_wide:$zone", zoneCity(zone), "Clock")) } + listOf(
    LockWidget("weather", "Temperature", "Weather"), LockWidget("weather_wide", "Conditions", "Weather"), LockWidget("rain", "Chance of Rain", "Weather"),
    LockWidget("sun", "Sunrise and Sunset", "Weather"), LockWidget("uv", "UV Index", "Weather"), LockWidget("humidity", "Humidity", "Weather")
)

/** What may stand beside the day over the clock: its id and its name. */
internal val dayLines: List<Pair<String, String>> = listOf(
    "" to "Nothing", "weather" to "Weather", "event" to "Next Event", "alarm" to "Next Alarm", "battery" to "Battery", "sun" to "Sunrise and Sunset", "rain" to "Chance of Rain"
)

private val skyKinds = setOf("weather", "rain", "sun", "uv", "humidity")
private fun kindOfWidget(id: String) = id.substringBefore(':').removeSuffix("_wide")

/** Looks up only what [designs] show, and only while they are to be seen. */
@Composable
internal fun rememberLockFacts(designs: List<LockDesign>): LockFacts {
    val context = LocalContext.current
    val battery = rememberBattery()
    val minute = rememberMinute()
    val kinds = remember(designs) { designs.flatMap { one -> one.widgets.map { kindOfWidget(it) } + one.line }.toSet() }
    val sky = rememberSky(LauncherState.prefs.siriCity, kinds.any { it in skyKinds } || designs.any { it.scene == Scene.Weather })
    // On a locked phone the time of an event may show without what it is.
    val named = LauncherState.prefs.lockEvents || !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
    val events by produceState<List<DayEvent>?>(emptyList(), "event" in kinds, minute, named, Need.looks) {
        if ("event" in kinds) value = withContext(Dispatchers.IO) { context.planned() }?.map { if (named) it else it.unnamed() }
    }
    val buds by produceState(-1, "buds" in kinds || "battery" in kinds, Need.looks) {
        while ("buds" in kinds || "battery" in kinds) {
            value = withContext(Dispatchers.IO) { context.budsBattery() }
            delay(30_000L)
        }
    }
    val alarm = remember(minute, kinds) { if ("alarm" in kinds) context.nextAlarm() else 0L }
    val devices = remember(minute, Need.looks) { Earbuds.allowed(context) }
    return LockFacts(battery, buds, sky, events, alarm, minute, DateFormat.is24HourFormat(context), LocalDateTime.now(), devices)
}

/** What the widget or line called [id] lacks, or nothing if it can tell what it is for. No alarm and no event are answers, too. */
internal fun needOf(id: String, facts: LockFacts): Need? = when (kindOfWidget(id)) {
    "weather", "humidity", "uv" -> if (facts.sky == null) Need.weather(LauncherState.prefs.siriCity) else null
    "rain" -> if (facts.sky == null) Need.weather(LauncherState.prefs.siriCity) else if (facts.sky.hours.isEmpty()) Need.Nothing else null
    "sun" -> if (facts.sky == null) Need.weather(LauncherState.prefs.siriCity) else if (facts.nextSun() == null) Need.Nothing else null
    "event" -> if (facts.events == null) Need.Calendar else null
    "buds" -> if (facts.buds >= 0) null else if (!facts.devices) Need.Devices else Need.Buds
    "battery" -> if (facts.battery.known) null else Need.Nothing
    else -> null
}

private fun Context.nextAlarm(): Long = runCatching { getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull() ?: 0L

private fun Context.budsBattery(): Int = runCatching {
    val name = getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }?.productName?.toString() ?: return -1
    Earbuds.battery(this, name)
}.getOrDefault(-1)

private fun LockFacts.hour(at: LocalTime, short: Boolean = false): String =
    at.format(DateTimeFormatter.ofPattern(if (hours24) "H:mm" else if (short) "h:mm" else "h:mm a", Locale.ENGLISH))

private fun LockFacts.alarmTime(): LocalDateTime? =
    alarm.takeIf { it > 0L }?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) }

/** The next time the sun comes up or goes down, and which of the two. */
private fun LockFacts.nextSun(): Pair<LocalDateTime, Boolean>? =
    sky?.sun?.withIndex()?.firstOrNull { it.value.isAfter(now) }?.let { it.value to (it.index % 2 == 0) }

private fun LockFacts.nextEvent(): DayEvent? = events?.firstOrNull { !it.allDay && it.end > System.currentTimeMillis() } ?: events?.firstOrNull()

private fun eventTime(event: DayEvent, facts: LockFacts): String {
    if (event.allDay) return "All day"
    val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(event.start), ZoneId.systemDefault())
    val days = at.toLocalDate().toEpochDay() - facts.now.toLocalDate().toEpochDay()
    val day = if (days <= 0L) "" else if (days == 1L) "Tomorrow " else at.format(DateTimeFormatter.ofPattern("EEE ", Locale.ENGLISH))
    return day + facts.hour(at.toLocalTime())
}

/** The words beside the day. Nothing where there is nothing to tell. */
internal fun besideDay(line: String, facts: LockFacts): String? = when (line) {
    "weather" -> facts.sky?.let { "${it.now}° ${skyWords(it.code)}" }
    "rain" -> facts.sky?.hours?.firstOrNull()?.let { "${it.rain}% rain" }
    "sun" -> facts.nextSun()?.let { (at, up) -> (if (up) "Sunrise " else "Sunset ") + facts.hour(at.toLocalTime()) }
    "battery" -> if (facts.battery.known) "${facts.battery.level}%" else null
    "alarm" -> facts.alarmTime()?.let { "Alarm " + facts.hour(it.toLocalTime()) }
    "event" -> facts.nextEvent()?.let { it.title.take(18) + " " + eventTime(it, facts) }
    else -> null
}

/** Which part of a lock screen something is, for the frames that the editor draws around them. */
enum class LockPart { Day, Clock, Small, Widgets }

/** The time as the clock shows it. */
@Composable
internal fun lockTime(design: LockDesign, minute: Long): String {
    val context = LocalContext.current
    return remember(minute, design.figures) {
        inFigures(LocalTime.now().format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm", Locale.ENGLISH)), design.figures)
    }
}

/** The day as iOS writes it, such as "Tue 29 Dec", in the phone's own order and language. */
internal fun shortDate(): String {
    val today = LocalDate.now()
    return runCatching {
        today.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMM")))
    }.getOrElse { today.format(DateTimeFormatter.ofPattern("EEE d MMM")) }.replace(",", "")
}

/**
 * The top of a lock screen: the day with what stands beside it, the clock, and the widgets. [line] takes the day's place for
 * a moment. The editor puts its frames around the three parts with [part].
 */
@Composable
internal fun LockHead(
    design: LockDesign, facts: LockFacts, line: String?, tall: () -> Float, cut: ImageBitmap?, modifier: Modifier = Modifier, widgets: Boolean = !design.low,
    part: @Composable (LockPart, @Composable () -> Unit) -> Unit = { _, content -> content() }
) {
    val ink = Color(clockInk(design.color, design.strength))
    val soft = Shadow(Color.Black.copy(alpha = 0.2f), Offset(0f, 1f), 10f)
    val day = remember(facts.minute) { shortDate() }
    val beside = besideDay(design.line, facts)
    val time = lockTime(design, facts.minute)
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            val size = if (design.tiny) 17f else 21f
            if (design.tiny) {
                val context = LocalContext.current
                val own = remember(design.tinyFont, design.weight, design.figures) {
                    if (design.tinyFont < 0) null else FontFamily(clockTypeface(context, design.copy(font = design.tinyFont)))
                }
                part(LockPart.Small) {
                    Text(
                        time, color = ink, fontSize = ptText(17f), lineHeight = ptText(22f), fontWeight = if (own == null) FontWeight.SemiBold else null, fontFamily = own,
                        style = TextStyle(fontFamily = Inter, shadow = soft), maxLines = 1
                    )
                }
                Spacer(Modifier.width(pt(12f)))
            }
            part(LockPart.Day) {
                val shown = line ?: if (beside == null) day else "$day  $beside"
                AnimatedContent(shown, transitionSpec = { fadeIn(tween(110, 60)) togetherWith fadeOut(tween(70)) }, contentAlignment = Alignment.Center, label = "day") { words ->
                    Text(
                        words, color = ink, fontSize = ptText(if (words.length > 18) minOf(size, 19f) else size), lineHeight = ptText(size + 5f), fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFamily = Inter, shadow = soft), maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (!design.tiny) {
            Spacer(Modifier.height(pt(10f)))
            part(LockPart.Clock) { GlassClock(time, tall, design = design, cut = cut) }
        }
        if (widgets) {
            Spacer(Modifier.height(pt(14f)))
            part(LockPart.Widgets) { if (design.widgets.isNotEmpty()) WidgetRow(design.widgets, facts, ink) }
        }
    }
}

@Composable
internal fun WidgetRow(widgets: List<String>, facts: LockFacts, ink: Color, whole: Boolean = false, badge: @Composable (String) -> Unit = { }) {
    // On the lock screen itself a widget with nothing to tell steps aside, and comes back with the first thing it knows.
    val shown = if (whole) widgets else widgets.filter { needOf(it, facts) == null }
    Row(Modifier.heightIn(min = pt(Ios.PIECE)), horizontalArrangement = Arrangement.spacedBy(pt(Ios.PIECE_GAP))) {
        shown.forEach { id ->
            Box {
                WidgetPiece(id, facts, ink)
                badge(id)
            }
        }
    }
}

/** One widget: round, or as wide as two. All of them have only the color of the clock, as on iOS. */
@Composable
internal fun WidgetPiece(id: String, facts: LockFacts, ink: Color) {
    val side = pt(Ios.PIECE)
    val wide = widgetSpan(id) == 2
    val kind = kindOfWidget(id)
    val zone = id.substringAfter(':', "")
    val film = Color.Black.copy(alpha = 0.1f + 0.14f * glassLight())
    Box(
        Modifier.width(if (wide) side * 2 + pt(Ios.PIECE_GAP) else side).height(side).semantics { contentDescription = widgetWords(id, facts) },
        contentAlignment = if (wide) Alignment.CenterStart else Alignment.Center
    ) {
        val need = needOf(id, facts)
        if (!wide && (need != null || kind != "battery" && kind != "buds")) Box(Modifier.fillMaxSize().clip(CircleShape).background(film).background(ink.copy(alpha = 0.12f)))
        if (need != null) {
            if (wide) Lines(if (kind == "event") "Calendar" else "Weather", need.step ?: need.brief, null, ink) else Signed(signOf(kind), need.brief, null, ink.copy(alpha = ink.alpha * 0.7f))
        } else if (wide) when (kind) {
            "battery" -> Bars(facts, ink)
            "weather" -> Lines(facts.sky?.place ?: "Weather", facts.sky?.let { "${it.now}°  ${skyWords(it.code)}" }.orEmpty(), facts.sky?.days?.firstOrNull()?.let { "H:${it.high}° L:${it.low}°" }, ink)
            "event" -> {
                val event = facts.nextEvent()
                Lines(
                    event?.let { eventTime(it, facts) } ?: "Calendar",
                    event?.title ?: "No events this week", event?.place?.takeIf { it.isNotBlank() }, ink
                )
            }
            "alarm" -> {
                val at = facts.alarmTime()
                Lines("Next Alarm", at?.let { facts.hour(it.toLocalTime()) } ?: "None", at?.let { alarmDay(it, facts) }, ink)
            }
            "clock" -> {
                val there = there(zone)
                Lines(zoneCity(zone), facts.hour(there.toLocalTime()), clockApart(there, ZonedDateTime.now()), ink)
            }
        } else when (kind) {
            "battery" -> Ring(facts.battery.level / 100f, "${facts.battery.level}", if (facts.battery.charging) Signs.Bolt else Signs.BatteryFull, ink)
            "buds" -> Ring(facts.buds / 100f, "${facts.buds}", Signs.Headphones, ink)
            "day" -> Stack(facts.now.format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)).uppercase(), "${facts.now.dayOfMonth}", ink)
            "alarm" -> Signed(Signs.Alarm, facts.alarmTime()?.let { facts.hour(it.toLocalTime(), short = true) } ?: "Off", facts.alarmTime()?.takeIf { !facts.hours24 }?.let { if (it.hour < 12) "AM" else "PM" }, ink)
            "clock" -> Hands(zone, ink)
            "weather" -> Box(contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val sky = facts.sky
                    if (sky != null) SkySign(sky.code, sky.daylight, Modifier.size(pt(24f)))
                    Text(sky?.let { "${it.now}°" }.orEmpty(), color = ink, fontSize = ptText(21f), lineHeight = ptText(24f), fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
            "rain" -> Signed(Signs.Umbrella, facts.sky?.hours?.firstOrNull()?.let { "${it.rain}%" }.orEmpty(), null, ink)
            "humidity" -> Signed(Signs.WaterDrop, facts.sky?.let { "${it.humidity}%" }.orEmpty(), null, ink)
            "uv" -> Signed(Signs.LightMode, facts.sky?.let { "${it.uv}" }.orEmpty(), "UV", ink)
            "sun" -> {
                val next = facts.nextSun()
                Signed(Signs.WbTwilight, next?.let { facts.hour(it.first.toLocalTime(), short = true) }.orEmpty(), next?.let { if (it.second) "RISE" else "SET" }, ink)
            }
            else -> Unit
        }
    }
}

private fun there(zone: String): ZonedDateTime = runCatching { ZonedDateTime.now(ZoneId.of(zone)) }.getOrElse { ZonedDateTime.now() }

private fun signOf(kind: String): ImageVector = when (kind) {
    "buds" -> Signs.Headphones
    "battery" -> Signs.BatteryFull
    "rain" -> Signs.Umbrella
    "humidity" -> Signs.WaterDrop
    "sun" -> Signs.WbTwilight
    "event" -> Signs.CalendarToday
    else -> Signs.LightMode
}

private fun alarmDay(at: LocalDateTime, facts: LockFacts): String = when (at.toLocalDate().toEpochDay() - facts.now.toLocalDate().toEpochDay()) {
    0L -> "Today"
    1L -> "Tomorrow"
    else -> at.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH))
}

/** What a screen reader says for a widget. */
private fun widgetWords(id: String, facts: LockFacts): String = when (kindOfWidget(id)) {
    "battery" -> "Battery, ${facts.battery.level} percent"
    "buds" -> if (facts.buds >= 0) "Earbuds, ${facts.buds} percent" else "Earbuds, not connected"
    "alarm" -> facts.alarmTime()?.let { "Next alarm, " + facts.hour(it.toLocalTime()) } ?: "No alarm"
    "clock" -> id.substringAfter(':').let { zoneCity(it) + ", " + facts.hour(there(it).toLocalTime()) }
    "event" -> facts.nextEvent()?.let { it.title + ", " + eventTime(it, facts) } ?: "No events"
    "day" -> facts.now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH))
    else -> facts.sky?.let { "Weather, ${it.now} degrees, ${skyWords(it.code)}, rain ${it.hours.firstOrNull()?.rain ?: 0} percent" } ?: "Weather"
}

/** An open ring that fills, with a number in it and a sign in its gap. */
@Composable
private fun Ring(share: Float, words: String, icon: ImageVector, ink: Color) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val line = size.width * 0.088f
            val edge = line / 2f + size.width * 0.03f
            val box = Size(size.width - 2 * edge, size.height - 2 * edge)
            val stroke = Stroke(line, cap = StrokeCap.Round)
            drawArc(ink.copy(alpha = 0.3f), 130f, 280f, false, Offset(edge, edge), box, style = stroke)
            if (share > 0f) drawArc(ink, 130f, 280f * share.coerceIn(0.01f, 1f), false, Offset(edge, edge), box, style = stroke)
        }
        Text(words, color = ink, fontSize = ptText(if (words.length > 2) 20f else 24f), lineHeight = ptText(28f), fontWeight = FontWeight.Medium, maxLines = 1)
        Icon(icon, null, Modifier.align(Alignment.BottomCenter).padding(bottom = pt(3f)).size(pt(15f)), ink)
    }
}

@Composable
private fun Stack(small: String, big: String, ink: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(small, color = ink, fontSize = ptText(12f), lineHeight = ptText(14f), fontWeight = FontWeight.Bold, maxLines = 1)
        Text(big, color = ink, fontSize = ptText(29f), lineHeight = ptText(32f), fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun Signed(icon: ImageVector, words: String, under: String?, ink: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(pt(18f)), ink)
        Text(words, color = ink, fontSize = ptText(if (words.length > 4) 16f else 19f), lineHeight = ptText(22f), fontWeight = FontWeight.SemiBold, maxLines = 1)
        if (under != null) Text(under, color = ink.copy(alpha = 0.8f), fontSize = ptText(9.5f), lineHeight = ptText(11f), fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** A small clock with hands for another city. */
@Composable
private fun Hands(zone: String, ink: Color) {
    val time = there(zone).toLocalTime()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            zoneCity(zone).filter { it.isLetter() }.take(3).uppercase(), color = ink.copy(alpha = 0.75f), fontSize = ptText(9.5f), lineHeight = ptText(11f), fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = pt(26f))
        )
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.width / 2f
            for (hour in 0 until 12) {
                val angle = hour * PI / 6.0
                val out = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                drawLine(ink.copy(alpha = if (hour % 3 == 0) 1f else 0.5f), center + out * (radius * 0.82f), center + out * (radius * 0.91f), radius * 0.05f, StrokeCap.Round)
            }
            fun hand(turn: Float, length: Float, width: Float) {
                val angle = turn * 2.0 * PI - PI / 2.0
                drawLine(ink, center, center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * (radius * length), radius * width, StrokeCap.Round)
            }
            hand((time.hour % 12 + time.minute / 60f) / 12f, 0.42f, 0.11f)
            hand(time.minute / 60f, 0.68f, 0.08f)
            drawCircle(ink, radius * 0.08f)
        }
    }
}

/** Three lines of words, which is what most wide widgets are. */
@Composable
private fun Lines(first: String, second: String, third: String?, ink: Color) {
    val soft = TextStyle(fontFamily = Inter, shadow = Shadow(Color.Black.copy(alpha = 0.22f), Offset(0f, 1f), 8f))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
        Text(first, color = ink, fontSize = ptText(14.5f), lineHeight = ptText(18f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = soft)
        Text(second, color = ink, fontSize = ptText(16f), lineHeight = ptText(20f), fontWeight = FontWeight.Medium, maxLines = if (third == null) 2 else 1, overflow = TextOverflow.Ellipsis, style = soft)
        if (third != null) Text(third, color = ink.copy(alpha = 0.75f), fontSize = ptText(14f), lineHeight = ptText(18f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, style = soft)
    }
}

/** The phone and the earbuds, each with a bar. */
@Composable
private fun Bars(facts: LockFacts, ink: Color) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(pt(7f))) {
        val rows = listOf(Triple(if (facts.battery.charging) Signs.Bolt else Signs.BatteryFull, facts.battery.level, facts.battery.known)) +
            if (facts.buds >= 0) listOf(Triple(Signs.Headphones, facts.buds, true)) else emptyList()
        rows.forEach { (icon, level, known) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(pt(17f)), ink)
                Canvas(Modifier.padding(horizontal = pt(6f)).weight(1f).height(pt(8f))) {
                    val round = CornerRadius(size.height / 2f)
                    drawRoundRect(ink.copy(alpha = 0.3f), Offset.Zero, size, round)
                    drawRoundRect(ink, Offset.Zero, Size(maxOf(size.height, size.width * level / 100f), size.height), round)
                }
                Text(if (known) "$level%" else "", color = ink, fontSize = ptText(14f), lineHeight = ptText(18f), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

/** The frame the editor draws around a part that can be changed. */
@Composable
internal fun FrameBox(round: Float, chosen: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val corner = pt(round)
    val shape = RoundedCornerShape(corner)
    Box(modifier.clip(shape).background(if (chosen) Color.White.copy(alpha = 0.14f) else Color.Transparent), contentAlignment = Alignment.Center) {
        content()
        Canvas(Modifier.matchParentSize()) {
            val line = 1.4f * density
            drawRoundRect(
                Color.White.copy(alpha = if (chosen) 0.95f else 0.45f), Offset(line / 2f, line / 2f), Size(size.width - line, size.height - line),
                CornerRadius(corner.toPx() - line / 2f), style = Stroke(line)
            )
        }
    }
}
