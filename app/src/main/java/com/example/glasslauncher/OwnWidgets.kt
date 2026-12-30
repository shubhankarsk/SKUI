package com.example.glasslauncher

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What the key of a widget that SKUI makes itself begins with, where other widgets name an app. */
const val OWN_WIDGET = "skui:"

/** Four clocks fit side by side. */
const val MOST_CLOCKS = 4

/** The widgets SKUI makes itself. They show only what the phone really knows. */
enum class OwnWidget(val title: String, val words: String, val editable: Boolean) {
    Clock("Clock", "One to four cities, with hands or in figures.", true),
    Calendar("Calendar", "Today, and what is next in your calendar.", false),
    Battery("Batteries", "This phone, and earbuds that tell how full they are.", false),
    Music("Now Playing", "What is playing, with its buttons.", false),
    Weather("Weather", "The weather in a city of your choice, from Open-Meteo.", true);

    val key: String get() = OWN_WIDGET + name.lowercase()

    val sizes: List<Pair<Int, Int>> get() = listOf(2 to 2, 4 to 2) + if (this == Calendar || this == Music || this == Weather) listOf(4 to 4, 4 to 6) else emptyList()

    fun entry(size: Pair<Int, Int>, set: String = ""): Entry.Widget =
        Entry.Widget("widget:" + UUID.randomUUID(), 0, key, title, size.first, size.second, set)

    companion object {
        fun of(key: String): OwnWidget? = if (key.startsWith(OWN_WIDGET)) entries.firstOrNull { it.key == key } else null
    }
}

/** What Edit Widget chose for a clock, kept as one line of text: its cities, and whether it has hands. */
data class ClockSet(val zones: List<String>, val hands: Boolean = true) {
    fun text(): String = zones.joinToString(",") + if (hands) "" else "|figures"

    companion object {
        fun of(text: String): ClockSet {
            val zones = text.substringBefore('|').split(',').filter { zone -> zone.isNotBlank() && runCatching { ZoneId.of(zone) }.isSuccess }
            return ClockSet(zones.distinct().take(MOST_CLOCKS), !text.endsWith("|figures"))
        }
    }
}

/** How far a city's clock is from the one here: "Today, +5:30", as iOS writes it. */
fun clockApart(there: ZonedDateTime, here: ZonedDateTime): String {
    val minutes = (there.offset.totalSeconds - here.offset.totalSeconds) / 60
    val days = there.toLocalDate().toEpochDay() - here.toLocalDate().toEpochDay()
    val day = if (days > 0L) "Tomorrow" else if (days < 0L) "Yesterday" else "Today"
    if (minutes == 0) return day
    val rest = abs(minutes) % 60
    return "$day, " + (if (minutes < 0) "−" else "+") + abs(minutes) / 60 + if (rest == 0) "" else ":" + rest.toString().padStart(2, '0')
}

/** Every city the phone knows a clock for, by name. */
fun allCities(): List<Pair<String, String>> = ZoneId.getAvailableZoneIds()
    .filter { zone -> zone.substringBefore('/') in setOf("Africa", "America", "Antarctica", "Asia", "Atlantic", "Australia", "Europe", "Indian", "Pacific") }
    .map { it to zoneCity(it) }.distinctBy { it.second }.sortedBy { it.second }

private val Quiet = Color.White.copy(alpha = 0.62f)

/** One of SKUI's own widgets, on glass. [enabled] is false while the Home Screen is being edited. */
@Composable
fun OwnCard(entry: Entry.Widget, enabled: Boolean) {
    val kind = OwnWidget.of(entry.key) ?: return
    val context = LocalContext.current
    val wide = entry.w > 2
    // How many lines a list has room for once a widget is taller than the medium one.
    val room = if (entry.h < 4) 0 else if (entry.h < 6) 1 else 2
    Box(Modifier.fillMaxSize().glass(pt(Ios.WIDGET_CORNER))) {
        // Keeps white text readable over a bright photo.
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.16f)))
        val opens = Modifier.fillMaxSize().clickable(enabled = enabled) {
            when (kind) {
                OwnWidget.Clock -> context.open(Intent(AlarmClock.ACTION_SHOW_ALARMS))
                OwnWidget.Calendar -> context.openCalendar()
                OwnWidget.Battery -> context.open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
                OwnWidget.Music -> PhoneFeed.media?.packageName?.let { context.packageManager.getLaunchIntentForPackage(it) }?.let { context.open(it) }
                OwnWidget.Weather -> context.open(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", "weather " + entry.set))
            }
        }
        Box(opens) {
            when (kind) {
                OwnWidget.Clock -> Clocks(ClockSet.of(entry.set), wide)
                OwnWidget.Calendar -> NextUp(wide, room)
                OwnWidget.Battery -> Batteries(wide)
                OwnWidget.Music -> Playing(wide, enabled, room)
                OwnWidget.Weather -> WeatherNow(entry.set, wide, room)
            }
        }
    }
}

private fun Context.openCalendar() {
    val at = ContentUris.appendId(CalendarContract.CONTENT_URI.buildUpon().appendPath("time"), System.currentTimeMillis()).build()
    open(Intent(Intent.ACTION_VIEW).setData(at))
}

// ---- Clocks ----

@Composable
private fun Clocks(set: ClockSet, wide: Boolean) {
    var second by remember { mutableLongStateOf(Instant.now().epochSecond) }
    LaunchedEffect(Unit) {
        while (true) {
            second = Instant.now().epochSecond
            delay(1000L - System.currentTimeMillis() % 1000L + 4L)
        }
    }
    val here = Instant.ofEpochSecond(second).atZone(ZoneId.systemDefault())
    val zones = set.zones.ifEmpty { listOf(here.zone.id) }.take(if (wide) MOST_CLOCKS else 1)
    if (!wide) {
        val there = Instant.ofEpochSecond(second).atZone(ZoneId.of(zones.first()))
        Column(
            Modifier.fillMaxSize().padding(pt(12f)), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            if (set.hands) ClockFace(there, pt(98f), numbers = true) else Figures(there, 40f)
            Spacer(Modifier.height(pt(5f)))
            CityWords(zones.first(), there, here)
        }
        return
    }
    Row(
        Modifier.fillMaxSize().padding(horizontal = pt(8f)), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
    ) {
        zones.forEach { zone ->
            val there = Instant.ofEpochSecond(second).atZone(ZoneId.of(zone))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (set.hands) ClockFace(there, pt(if (zones.size > 2) 66f else 92f), numbers = zones.size < 3) else Figures(there, if (zones.size > 2) 21f else 34f)
                Spacer(Modifier.height(pt(6f)))
                CityWords(zone, there, here)
            }
        }
    }
}

@Composable
private fun CityWords(zone: String, there: ZonedDateTime, here: ZonedDateTime) {
    Text(
        zoneCity(zone), color = Color.White, fontSize = ptText(12.5f), lineHeight = ptText(15f), fontWeight = FontWeight.SemiBold, maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
    Text(clockApart(there, here), color = Quiet, fontSize = ptText(11f), lineHeight = ptText(13.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Figures(time: ZonedDateTime, size: Float) {
    val context = LocalContext.current
    val day = android.text.format.DateFormat.is24HourFormat(context)
    Text(
        time.format(DateTimeFormatter.ofPattern(if (day) "HH:mm" else "h:mm", Locale.ENGLISH)), color = Color.White, fontSize = ptText(size), lineHeight = ptText(size * 1.15f),
        fontWeight = FontWeight.Light, maxLines = 1, style = TextStyle(fontFeatureSettings = "tnum")
    )
}

/** White by day and black by night, like the clocks of iOS. */
@Composable
private fun ClockFace(time: ZonedDateTime, side: Dp, numbers: Boolean) {
    val day = time.hour in 6..17
    val face = if (day) Color.White else Color(0xFF1C1C1E)
    val ink = if (day) Color.Black else Color.White
    Canvas(Modifier.size(side).semantics { contentDescription = "${time.hour}:${time.minute.toString().padStart(2, '0')}" }) {
        val radius = size.minDimension / 2f
        drawCircle(face, radius)
        repeat(if (numbers) 60 else 12) { tick ->
            val hour = !numbers || tick % 5 == 0
            val angle = Math.toRadians(tick * (if (numbers) 6.0 else 30.0))
            val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
            drawLine(
                ink.copy(alpha = if (hour) 1f else 0.32f), center + direction * (radius * (if (hour) 0.8f else 0.86f)), center + direction * (radius * 0.92f),
                radius * (if (hour) 0.045f else 0.022f), StrokeCap.Round
            )
        }
        fun hand(turn: Float, length: Float, width: Float, color: Color, tail: Float = 0f) {
            val angle = Math.toRadians(turn * 360.0 - 90.0)
            val along = Offset(cos(angle).toFloat(), sin(angle).toFloat())
            drawLine(color, center - along * (radius * tail), center + along * (radius * length), radius * width, StrokeCap.Round)
        }
        hand((time.hour % 12 + time.minute / 60f) / 12f, 0.5f, 0.085f, ink)
        hand((time.minute + time.second / 60f) / 60f, 0.76f, 0.065f, ink)
        hand(time.second / 60f, 0.84f, 0.028f, Color(0xFFFF9F0A), tail = 0.16f)
        drawCircle(Color(0xFFFF9F0A), radius * 0.055f)
        drawCircle(face, radius * 0.022f)
    }
}

// ---- Calendar ----

internal fun Context.planned(): List<DayEvent>? {
    if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return null
    val now = System.currentTimeMillis()
    val span = CalendarContract.Instances.CONTENT_URI.buildUpon()
    ContentUris.appendId(span, now)
    ContentUris.appendId(span, now + 7L * 86_400_000L)
    val list = ArrayList<DayEvent>()
    runCatching {
        contentResolver.query(span.build(), arrayOf("title", "begin", "end", "allDay", "displayColor"), "visible=1", null, "begin ASC")?.use {
            while (it.moveToNext() && list.size < 12) {
                list.add(DayEvent(it.getString(0) ?: "No title", it.getLong(1), it.getLong(2), it.getInt(3) == 1, it.getInt(4), ""))
            }
        }
    }
    return list
}

@Composable
private fun NextUp(wide: Boolean, room: Int) {
    val context = LocalContext.current
    val events by produceState<List<DayEvent>?>(emptyList()) {
        while (true) {
            value = withContext(Dispatchers.IO) { context.planned() }
            delay(60_000L)
        }
    }
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val date: @Composable () -> Unit = {
        Text(
            today.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)).uppercase(), color = Color(0xFFFF6961), fontSize = ptText(11f), lineHeight = ptText(13f),
            fontWeight = FontWeight.Bold, maxLines = 1
        )
        Text("${today.dayOfMonth}", color = Color.White, fontSize = ptText(33f), lineHeight = ptText(37f), fontWeight = FontWeight.Light)
    }
    val list: @Composable (Int) -> Unit = { most ->
        val all = events
        when {
            all == null -> Text(
                "Ask Siri what is in your calendar once, and allow it, to see it here.", color = Quiet, fontSize = ptText(12f), lineHeight = ptText(15f), maxLines = 4
            )
            all.isEmpty() -> Text("No events this week", color = Quiet, fontSize = ptText(13f), lineHeight = ptText(16f), maxLines = 2)
            else -> Column(verticalArrangement = Arrangement.spacedBy(pt(6f))) {
                all.take(most).forEach { event ->
                    Row(Modifier.fillMaxWidth().height(pt(31f))) {
                        Box(Modifier.width(pt(3.5f)).fillMaxHeight().background(if (event.color == 0) Color(0xFF0A84FF) else Color(event.color).copy(alpha = 1f), CircleShape))
                        Spacer(Modifier.width(pt(7f)))
                        Column {
                            Text(
                                event.title, color = Color.White, fontSize = ptText(12.5f), lineHeight = ptText(15.5f), fontWeight = FontWeight.SemiBold, maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val at = Instant.ofEpochMilli(event.start).atZone(if (event.allDay) ZoneId.of("UTC") else zone)
                            val on = when (at.toLocalDate().toEpochDay() - today.toEpochDay()) {
                                in Long.MIN_VALUE..0L -> ""
                                1L -> "Tomorrow "
                                else -> at.format(DateTimeFormatter.ofPattern("EEE ", Locale.ENGLISH))
                            }
                            Text(
                                on + if (event.allDay) "All day" else at.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)), color = Quiet, fontSize = ptText(11.5f),
                                lineHeight = ptText(14.5f), maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
    if (room > 0) {
        Column(Modifier.fillMaxSize().padding(pt(18f))) {
            date()
            Spacer(Modifier.height(pt(14f)))
            list(if (room == 1) 6 else 12)
        }
    } else if (wide) {
        Row(Modifier.fillMaxSize().padding(pt(15f))) {
            Column(Modifier.width(pt(96f))) { date() }
            Box(Modifier.weight(1f)) { list(3) }
        }
    } else {
        Column(Modifier.fillMaxSize().padding(pt(14f))) {
            date()
            Spacer(Modifier.weight(1f))
            list(1)
        }
    }
}

// ---- Batteries ----

@Composable
private fun Batteries(wide: Boolean) {
    val context = LocalContext.current
    val battery = rememberBattery()
    val earbuds by produceState<Pair<String, Int>?>(null) {
        while (true) {
            value = withContext(Dispatchers.IO) { context.wornBattery() }
            delay(30_000L)
        }
    }
    val all = listOfNotNull(Triple(android.os.Build.MODEL.orEmpty(), battery.level, battery.charging), earbuds?.let { Triple(it.first, it.second, false) })
    if (!wide) {
        Column(Modifier.fillMaxSize().padding(pt(14f)), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(pt(10f))) {
                all.forEach { (_, level, charging) -> LevelRing(level, charging, pt(52f)) }
            }
            Column {
                Text("${battery.level}%", color = Color.White, fontSize = ptText(30f), lineHeight = ptText(34f), fontWeight = FontWeight.Light)
                Text(if (battery.charging) "Charging" else all.first().first, color = Quiet, fontSize = ptText(12f), lineHeight = ptText(15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        return
    }
    Row(Modifier.fillMaxSize().padding(horizontal = pt(14f)), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        all.forEach { (name, level, charging) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                LevelRing(level, charging, pt(72f))
                Spacer(Modifier.height(pt(8f)))
                Text("$level%", color = Color.White, fontSize = ptText(17f), lineHeight = ptText(20f), fontWeight = FontWeight.SemiBold)
                Text(name, color = Quiet, fontSize = ptText(11.5f), lineHeight = ptText(14f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Earbuds or a headset in use now, with their charge if they tell it. */
private fun Context.wornBattery(): Pair<String, Int>? {
    val out = getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET } ?: return null
    val name = out.productName?.toString().orEmpty()
    val level = Earbuds.battery(this, name)
    return if (level < 0) null else name to level
}

@Composable
private fun LevelRing(level: Int, charging: Boolean, side: Dp) {
    val color = if (charging || level > 20) Color(0xFF30D158) else Color(0xFFFF453A)
    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val line = size.minDimension * 0.105f
            val box = Size(size.width - line, size.height - line)
            val at = Offset(line / 2f, line / 2f)
            drawArc(Color.White.copy(alpha = 0.18f), 0f, 360f, false, at, box, style = Stroke(line))
            drawArc(color, -90f, 3.6f * level.coerceIn(0, 100), false, at, box, style = Stroke(line, cap = StrokeCap.Round))
        }
        Icon(if (charging) Icons.Rounded.Bolt else Icons.Rounded.Smartphone, null, Modifier.size(side * 0.4f), Color.White)
    }
}

// ---- Music ----

@Composable
private fun Playing(wide: Boolean, enabled: Boolean, room: Int) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val media = PhoneFeed.media
    val buttons: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(pt(6f)), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (media?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (media?.playing == true) "Pause" else "Play",
                Modifier.size(pt(34f)).clip(CircleShape).clickable(enabled = enabled) { PhoneFeed.playPause(audio) }.padding(pt(3f)), Color.White
            )
            Icon(
                Icons.Rounded.FastForward, "Next", Modifier.size(pt(34f)).clip(CircleShape).clickable(enabled = enabled) { PhoneFeed.next(audio) }.padding(pt(3f)), Color.White
            )
        }
    }
    val words: @Composable () -> Unit = {
        Text(
            media?.title?.ifBlank { null } ?: "Not Playing", color = Color.White, fontSize = ptText(14f), lineHeight = ptText(17f), fontWeight = FontWeight.SemiBold,
            maxLines = if (wide) 2 else 1, overflow = TextOverflow.Ellipsis
        )
        if (media != null) Text(media.artist.ifBlank { media.appName }, color = Quiet, fontSize = ptText(12.5f), lineHeight = ptText(15.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!PhoneFeed.connected) Text("Needs Notification Access", color = Quiet, fontSize = ptText(11.5f), lineHeight = ptText(14f), maxLines = 1)
    }
    if (room > 0) {
        val next by produceState(emptyList<QueueLine>(), media?.title, media?.packageName) { value = withContext(Dispatchers.IO) { PhoneFeed.upNext(12) } }
        Column(Modifier.fillMaxSize().padding(pt(18f))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(media, 16.dp, Modifier.size(pt(118f)))
                Spacer(Modifier.width(pt(16f)))
                Column(Modifier.weight(1f)) {
                    words()
                    Spacer(Modifier.height(pt(12f)))
                    buttons()
                }
            }
            if (next.isEmpty()) return@Column
            Spacer(Modifier.height(pt(16f)))
            Text("UP NEXT", color = Color(0xFFFF453A), fontSize = ptText(11.5f), lineHeight = ptText(14f), fontWeight = FontWeight.Bold)
            next.take(if (room == 1) 3 else 7).forEach { one ->
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = enabled) { PhoneFeed.playQueued(one.id) }.padding(vertical = pt(7f)), verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(pt(40f)).clip(RoundedCornerShape(pt(8f))).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                        if (one.art != null) Image(one.art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(Icons.Rounded.MusicNote, null, Modifier.size(pt(20f)), Quiet)
                    }
                    Spacer(Modifier.width(pt(12f)))
                    Column(Modifier.weight(1f)) {
                        Text(one.title, color = Color.White, fontSize = ptText(14f), lineHeight = ptText(17f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (one.artist.isNotBlank()) Text(one.artist, color = Quiet, fontSize = ptText(12f), lineHeight = ptText(15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    } else if (wide) {
        Row(Modifier.fillMaxSize().padding(pt(15f)), verticalAlignment = Alignment.CenterVertically) {
            Cover(media, 14.dp, Modifier.size(pt(118f)))
            Spacer(Modifier.width(pt(14f)))
            Column(Modifier.weight(1f)) {
                words()
                Spacer(Modifier.height(pt(12f)))
                buttons()
            }
        }
    } else {
        Column(Modifier.fillMaxSize().padding(pt(13f)), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Cover(media, 11.dp, Modifier.size(pt(58f)))
                buttons()
            }
            Column { words() }
        }
    }
}

// ---- Weather ----

/** The last answer for each city, so that coming back to a page asks nothing. */
internal object Skies {
    private val told = ConcurrentHashMap<String, Pair<Long, Sky>>()

    fun last(city: String): Sky? = told[city]?.second

    suspend fun ask(city: String): Sky? {
        val before = told[city]
        if (before != null && System.currentTimeMillis() - before.first < 30L * 60_000L) return before.second
        val now = withContext(Dispatchers.IO) { SiriWeb.sky(city) } ?: return before?.second
        told[city] = System.currentTimeMillis() to now
        return now
    }
}

/** The weather in [city], asked for again every half hour while anybody looks and [wanted]. */
@Composable
internal fun rememberSky(city: String, wanted: Boolean = true): Sky? {
    val web = LauncherState.prefs.siriWeb
    val sky by produceState(Skies.last(city), city, web, wanted) {
        value = Skies.last(city)
        while (wanted && web && city.isNotBlank()) {
            value = Skies.ask(city)
            delay(if (value == null) 60_000L else 10L * 60_000L)
        }
    }
    return sky
}

@Composable
private fun WeatherNow(chosen: String, wide: Boolean, room: Int) {
    val prefs = LauncherState.prefs
    val city = chosen.ifBlank { prefs.siriCity }
    val sky = rememberSky(city)
    val now = sky
    if (now == null) {
        Text(
            when {
                city.isBlank() -> "Hold this widget and choose Edit Widget to name a city."
                !prefs.siriWeb -> "Turn on Answers from the Web in SKUI Settings, Siri."
                else -> "Asking for the weather in $city…"
            },
            color = Quiet, fontSize = ptText(13f), lineHeight = ptText(17f), modifier = Modifier.padding(pt(15f))
        )
        return
    }
    val today = now.days.firstOrNull()
    val left: @Composable () -> Unit = {
        Text(now.place, color = Color.White, fontSize = ptText(14f), lineHeight = ptText(17f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${now.now}°", color = Color.White, fontSize = ptText(38f), lineHeight = ptText(43f), fontWeight = FontWeight.Light)
    }
    val right: @Composable () -> Unit = {
        SkySign(now.code, now.daylight, Modifier.size(pt(24f)))
        Text(skyWords(now.code), color = Color.White, fontSize = ptText(12.5f), lineHeight = ptText(15f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (today != null) Text("H:${today.high}° L:${today.low}°", color = Color.White, fontSize = ptText(12.5f), lineHeight = ptText(15f), maxLines = 1)
    }
    if (!wide) {
        Column(Modifier.fillMaxSize().padding(pt(14f))) {
            left()
            Spacer(Modifier.weight(1f))
            right()
        }
        return
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = pt(16f), vertical = pt(if (room > 0) 18f else 13f)),
        verticalArrangement = if (room > 0) Arrangement.spacedBy(pt(14f)) else Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) { left() }
            Column(horizontalAlignment = Alignment.End) { right() }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            now.hours.take(6).forEach { hour ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(pt(3f))) {
                    Text(hour.name, color = Quiet, fontSize = ptText(11f), lineHeight = ptText(13f), maxLines = 1)
                    SkySign(hour.code, hour.day, Modifier.size(pt(19f)))
                    Text("${hour.high}°", color = Color.White, fontSize = ptText(12.5f), lineHeight = ptText(15f), maxLines = 1)
                }
            }
        }
        if (room > 0) Days(now, if (room == 1) 4 else 7)
    }
}

/** One line for each day, with its lowest and highest set against those of the whole week, as in iOS's Weather. */
@Composable
private fun Days(sky: Sky, most: Int) {
    val days = sky.days.take(most)
    val low = days.minOfOrNull { it.low } ?: return
    val span = ((days.maxOf { it.high }) - low).coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(pt(9f))) {
        days.forEach { day ->
            Box(Modifier.fillMaxWidth().height(pt(0.5f)).background(Color.White.copy(alpha = 0.18f)))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(day.name, color = Color.White, fontSize = ptText(14.5f), lineHeight = ptText(18f), fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.width(pt(62f)))
                SkySign(day.code, true, Modifier.size(pt(22f)))
                Text(
                    if (day.rain >= 20) "${day.rain}%" else "", color = Color(0xFF64D2FF), fontSize = ptText(11.5f), lineHeight = ptText(14f), maxLines = 1,
                    modifier = Modifier.width(pt(40f)).padding(start = pt(6f))
                )
                Text("${day.low}°", color = Quiet, fontSize = ptText(14.5f), lineHeight = ptText(18f), maxLines = 1, modifier = Modifier.width(pt(32f)))
                Canvas(Modifier.weight(1f).height(pt(4.5f)).semantics { contentDescription = "${day.low} to ${day.high} degrees" }) {
                    val round = CornerRadius(size.height / 2f)
                    drawRoundRect(Color.Black.copy(alpha = 0.3f), cornerRadius = round)
                    val from = (day.low - low).toFloat() / span * size.width
                    val wide = ((day.high - day.low).toFloat() / span * size.width).coerceAtLeast(size.height)
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(Color(0xFF64D2FF), Color(0xFFA7E36B), Color(0xFFFFD60A), Color(0xFFFF9F0A)), 0f, size.width),
                        Offset(minOf(from, size.width - wide), 0f), Size(wide, size.height), round
                    )
                }
                Text("${day.high}°", color = Color.White, fontSize = ptText(14.5f), lineHeight = ptText(18f), maxLines = 1, modifier = Modifier.width(pt(40f)).padding(start = pt(8f)))
            }
        }
    }
}

// ---- Edit Widget ----

/** The sheet behind Edit Widget. It saves as it is changed, and the widget follows at once. */
@Composable
fun WidgetEditor(entry: Entry.Widget, onChange: (String) -> Unit, onClose: () -> Unit) {
    val kind = OwnWidget.of(entry.key) ?: return
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.72f).clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)).background(Color(0xFF1C1C1E))
                .pointerInput(Unit) { detectTapGestures { } }.imePadding()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(kind.title, color = Color.White, fontSize = ptText(22f), fontWeight = FontWeight.Bold)
                Text(
                    "Done", color = Color(0xFF0A84FF), fontSize = ptText(17f), fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onClose).padding(6.dp)
                )
            }
            if (kind == OwnWidget.Clock) ClockChoices(ClockSet.of(entry.set), if (entry.w > 2) MOST_CLOCKS else 1) { onChange(it.text()) } else CityField(entry.set, onChange)
        }
    }
}

@Composable
private fun ClockChoices(set: ClockSet, most: Int, onChange: (ClockSet) -> Unit) {
    var query by remember { mutableStateOf("") }
    val cities = remember { allCities() }
    Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).padding(3.dp)) {
        listOf(true to "Hands", false to "Figures").forEach { (hands, name) ->
            Box(
                Modifier.weight(1f).clip(CircleShape).background(if (set.hands == hands) Color.White.copy(alpha = 0.24f) else Color.Transparent)
                    .clickable { onChange(set.copy(hands = hands)) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) { Text(name, color = Color.White, fontSize = ptText(15f), fontWeight = FontWeight.SemiBold) }
        }
    }
    Spacer(Modifier.height(12.dp))
    Box(Modifier.padding(horizontal = 16.dp)) { SearchField(query, "Search Cities", onChange = { query = it }, onGo = { }) }
    Text(
        if (most == 1) "One city. The wide widget holds four." else "Up to four cities, ${set.zones.size} chosen.", color = Quiet, fontSize = ptText(13f),
        modifier = Modifier.padding(start = 28.dp, top = 10.dp, bottom = 4.dp)
    )
    val wanted = query.trim()
    val shown = if (wanted.isEmpty()) cities.sortedBy { it.first !in set.zones } else {
        cities.filter { (zone, city) -> city.contains(wanted, true) || zone.replace('_', ' ').contains(wanted, true) }
    }
    LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 20.dp)) {
        items(shown, key = { it.first }) { (zone, city) ->
            val chosen = zone in set.zones
            Row(
                Modifier.fillMaxWidth().clickable {
                    val next = if (chosen) set.zones - zone else if (most == 1) listOf(zone) else (set.zones + zone).takeLast(most)
                    onChange(set.copy(zones = next))
                }.padding(horizontal = 28.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(city, color = Color.White, fontSize = ptText(17f), maxLines = 1)
                    Text(zone.substringBefore('/'), color = Quiet, fontSize = ptText(12.5f), maxLines = 1)
                }
                if (chosen) Icon(Icons.Rounded.Check, "Chosen", Modifier.size(22.dp), Color(0xFF0A84FF))
            }
        }
    }
}

@Composable
private fun CityField(city: String, onChange: (String) -> Unit) {
    var text by remember { mutableStateOf(city) }
    Box(Modifier.padding(horizontal = 16.dp)) { SearchField(text, "City", onChange = { text = it }, onGo = { onChange(text.trim()) }) }
    Text(
        "Use this city", color = Color(0xFF0A84FF), fontSize = ptText(17f), fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 22.dp, top = 8.dp).clickable { onChange(text.trim()) }.padding(6.dp)
    )
    Text(
        "Only the name of the city is sent, to Open-Meteo, at most twice an hour.", color = Quiet, fontSize = ptText(13f), lineHeight = ptText(17f),
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 6.dp)
    )
}
