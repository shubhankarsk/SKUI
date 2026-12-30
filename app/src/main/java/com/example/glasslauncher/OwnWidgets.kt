package com.example.glasslauncher

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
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
    Weather("Weather", "The weather in a city of your choice, from Open-Meteo.", true),
    Apps("Suggestions", "The apps you are most likely to want next.", false),
    Stack("Smart Stack", "Several widgets in one place. Swipe through them, or let the one that matters come up by itself.", true);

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

// ---- Calendar ----

/** What is in the calendar from now on for so many [days], and no more than [most] of it. */
internal fun Context.planned(days: Long = 7L, most: Int = 12): List<DayEvent>? {
    if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return null
    Trace.note(Trace.Kind.Calendar, "Widgets and lock screen")
    val now = System.currentTimeMillis()
    val span = CalendarContract.Instances.CONTENT_URI.buildUpon()
    ContentUris.appendId(span, now)
    ContentUris.appendId(span, now + days * 86_400_000L)
    val list = ArrayList<DayEvent>()
    runCatching {
        contentResolver.query(span.build(), arrayOf("title", "begin", "end", "allDay", "displayColor"), "visible=1", null, "begin ASC")?.use {
            while (it.moveToNext() && list.size < most) {
                list.add(DayEvent(it.getString(0) ?: "No title", it.getLong(1), it.getLong(2), it.getInt(3) == 1, it.getInt(4), ""))
            }
        }
    }
    return list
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
            when (kind) {
                OwnWidget.Clock -> ClockChoices(ClockSet.of(entry.set), if (entry.w > 2) MOST_CLOCKS else 1) { onChange(it.text()) }
                OwnWidget.Stack -> StackChoices(stackOf(entry.set)) { list -> onChange(list.joinToString(",") { it.name.lowercase() }) }
                else -> CityField(entry.set, onChange)
            }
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

/** What is in a stack, in its order. Tapped, one is taken out, or added at its end. */
@Composable
private fun StackChoices(chosen: List<OwnWidget>, onChange: (List<OwnWidget>) -> Unit) {
    Text("Tap to add or take out. They are turned in this order.", color = Quiet, fontSize = ptText(13f), modifier = Modifier.padding(start = 28.dp, end = 28.dp, bottom = 8.dp))
    (chosen + OwnWidget.entries.filter { it != OwnWidget.Stack && it !in chosen }).forEach { kind ->
        val on = kind in chosen
        Row(
            Modifier.fillMaxWidth().clickable(enabled = !on || chosen.size > 1) { onChange(if (on) chosen - kind else chosen + kind) }.padding(horizontal = 28.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
        ) {
            Text(kind.title, color = if (on) Color.White else Quiet, fontSize = ptText(17f), maxLines = 1)
            if (on) Icon(Icons.Rounded.Check, "In the stack", Modifier.size(22.dp), Color(0xFF0A84FF))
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
