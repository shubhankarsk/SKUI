package com.example.glasslauncher

import android.app.AlarmManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as NameStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---- What all of them share ----

/** How the writing on a widget is coloured: its words, its quieter words, and what is drawn very faintly. */
private class Ink(val main: Color) {
    val quiet = main.copy(alpha = 0.62f)
    val faint = main.copy(alpha = 0.16f)
}

private val WhiteInk = Ink(Color.White)
private val LocalInk = staticCompositionLocalOf { WhiteInk }

private val Red = Color(0xFFFF453A)
private val Green = Color(0xFF30D158)
private val Orange = Color(0xFFFF9F0A)
private val Blue = Color(0xFF64D2FF)

private fun c(hex: Long) = Color(hex)

/** An accent. With tinted icons it is the chosen colour, and with clear ones there is none, as on iOS. On clear glass over a bright photo it is paler, or red is lost on grey. */
@Composable
private fun hue(color: Color): Color = when (LauncherState.prefs.iconStyle) {
    ICON_STYLE_TINTED -> Color(LauncherState.prefs.iconTint)
    ICON_STYLE_CLEAR -> Color.White
    else -> lerp(color, Color.White, 0.75f * GlassMix.seen(GlassMix.coat(0.93f)) * glassLight())
}

/** The colours of a widget's glass, from its head to its foot. */
internal class Tones(val head: Color, val foot: Color, /** How much of the wallpaper they cover. */ val body: Float = 0.93f)

/** The square clock has no light of its own. */
private val Coal = Tones(c(0xFF000000), c(0xFF000000), 0.94f)
private val Night = Tones(c(0xFF2C2C30), c(0xFF1A1A1D), 0.88f)

/** The sky of a place by its weather, as iOS paints it behind the figures. */
internal fun skyTones(code: Int, day: Boolean): Tones = when (code) {
    0, 1 -> if (day) Tones(c(0xFF2E7CD6), c(0xFF86C2F5)) else Tones(c(0xFF0A1230), c(0xFF34457C))
    2 -> if (day) Tones(c(0xFF3563B8), c(0xFF6F9BDD)) else Tones(c(0xFF111A38), c(0xFF414F78))
    3 -> if (day) Tones(c(0xFF62788F), c(0xFFA3B2C1)) else Tones(c(0xFF1B2333), c(0xFF444F62))
    45, 48 -> if (day) Tones(c(0xFF7B8894), c(0xFFB4BCC4)) else Tones(c(0xFF252B35), c(0xFF535B67))
    in 71..77, 85, 86 -> if (day) Tones(c(0xFF6F8BAA), c(0xFFC3D2E0)) else Tones(c(0xFF1E2A40), c(0xFF5D6F8C))
    in 95..99 -> if (day) Tones(c(0xFF363C58), c(0xFF6B7391)) else Tones(c(0xFF14162A), c(0xFF3B3F5E))
    else -> if (day) Tones(c(0xFF3E5068), c(0xFF7D90A5)) else Tones(c(0xFF121A28), c(0xFF36445A))
}

/** The light at an hour of the day, for a clock without hands: night, dawn, day and dusk. */
internal fun hourTones(hour: Int): Tones = when (hour) {
    in 5..6 -> Tones(c(0xFF3D4A86), c(0xFFF0A27A))
    in 7..16 -> Tones(c(0xFF2F7FD8), c(0xFF8CC8F8))
    in 17..19 -> Tones(c(0xFF4A3F86), c(0xFFF07F5E))
    else -> Tones(c(0xFF0B1130), c(0xFF33406F))
}

/** How large the glass of a widget is right now, while its corner is pulled. Its colours reach as far as that, whatever stands on it. */
internal val LocalFace = staticCompositionLocalOf<(Density.() -> IntSize)?> { null }

/**
 * Coloured glass. The wallpaper is bent and softened by the glass below, and shows through these colours a little. Light falls on it from above, and its
 * edge catches it. With clear or tinted icons the widgets go along: no colour of their own, or all of them the chosen one, as on iOS.
 */
@Composable
private fun BoxScope.Skin(tones: Tones, scene: (DrawScope.() -> Unit)? = null) {
    val prefs = LauncherState.prefs
    val face = LocalFace.current
    val shape = cut(pt(Ios.WIDGET_CORNER))
    val (head, foot, body) = when (prefs.iconStyle) {
        ICON_STYLE_CLEAR -> Triple(Color.Black, Color.Black, 0.16f)
        ICON_STYLE_TINTED -> Color(prefs.iconTint).let { Triple(Color(toned(it.argb(), BLACK_INT, 0.62f)), Color(toned(it.argb(), BLACK_INT, 0.84f)), 0.78f) }
        ICON_STYLE_DARK -> Triple(Color(toned(tones.head.argb(), BLACK_INT, 0.42f)), Color(toned(tones.foot.argb(), BLACK_INT, 0.5f)), tones.body)
        else -> Triple(tones.head, tones.foot, tones.body)
    }
    val own = prefs.iconStyle == ICON_STYLE_DEFAULT || prefs.iconStyle == ICON_STYLE_DARK
    // The less colour there is, the more it takes the film that cards have, or white words would be lost over a bright photo.
    val coat = GlassMix.coat(body)
    val bare = GlassMix.seen(coat) * (0.08f + 0.56f * glassLight())
    Box(
        Modifier.matchParentSize().then(if (face == null) Modifier else Modifier.layout { measurable, room ->
            val now = face()
            val placed = measurable.measure(Constraints.fixed(now.width, now.height))
            layout(room.maxWidth, room.maxHeight) { placed.place(0, 0) }
        }).clip(shape).drawBehind {
            drawRect(Color.Black.copy(alpha = bare))
            drawRect(Brush.verticalGradient(listOf(head.copy(alpha = coat), foot.copy(alpha = coat))))
            if (own && scene != null) scene()
            // A soft light from above and a little from the left, and the shade at the foot.
            drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.2f), Color.Transparent), Offset(size.width * 0.22f, -size.height * 0.12f), size.width * 0.75f))
            drawRect(Brush.verticalGradient(0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.1f)))
        }.border(
            pt(0.8f), Brush.linearGradient(0f to Color.White.copy(alpha = 0.6f), 0.32f to Color.White.copy(alpha = 0.08f), 0.7f to Color.White.copy(alpha = 0.05f), 1f to Color.White.copy(alpha = 0.34f)), shape
        )
    )
}

private const val BLACK_INT = 0xFF000000.toInt()
private fun Color.argb(): Int = ((alpha * 255f).roundToInt() shl 24) or ((red * 255f).roundToInt() shl 16) or ((green * 255f).roundToInt() shl 8) or (blue * 255f).roundToInt()

@Composable
private fun Words(
    text: String, size: Float, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal, color: Color = LocalInk.current.main, lines: Int = 1, even: Boolean = false,
    align: TextAlign? = null
) = Text(
    text, color = color, fontSize = ptText(size), lineHeight = ptText(size * 1.2f), fontWeight = weight, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = modifier,
    textAlign = align, style = if (even) TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum") else TextStyle(fontFamily = Inter)
)

/** Whether what is in a widget can be used, or the widget is being moved about. */
private val LocalLive = staticCompositionLocalOf { true }

/** What a widget needs before it can show anything, and the button for it. */
@Composable
private fun Lacking(need: Need, size: Float = 12f) {
    val context = LocalContext.current
    val live = LocalLive.current
    Column(verticalArrangement = Arrangement.spacedBy(pt(6f))) {
        Words(need.words, size, color = LocalInk.current.main.copy(alpha = 0.8f), lines = 4)
        if (need.step != null) Words(
            need.step, 13f, Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.22f)).clickable(enabled = live) { need.meet(context) }.padding(horizontal = pt(12f), vertical = pt(5f)),
            FontWeight.SemiBold
        )
    }
}

/** A round button of clear glass, as they are in Apple's widgets since iOS 26. */
@Composable
private fun GlassButton(icon: ImageVector, says: String, side: Float, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(pt(side)).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))
            .border(pt(0.7f), Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.1f))), CircleShape).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, says, Modifier.size(pt(side * 0.6f)), Color.White) }
}

/**
 * One of SKUI's own widgets, on glass. [enabled] is false while the Home Screen is being edited. Where its corner can be pulled, [whole] tells how large it is at
 * each of its sizes: what is on the glass keeps that size while the glass is between two of them, and gives way softly to what belongs on the other.
 */
@Composable
fun OwnCard(entry: Entry.Widget, enabled: Boolean, whole: ((Entry.Widget) -> DpSize)? = null) {
    val kind = OwnWidget.of(entry.key) ?: return
    @Composable
    fun inside(one: Entry.Widget) = if (kind == OwnWidget.Stack) Stack(one, enabled) else Face(kind, one, enabled)
    Box(Modifier.fillMaxSize().glass(pt(Ios.WIDGET_CORNER), frost = true)) {
        if (whole == null) inside(entry) else AnimatedContent(
            entry, Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) using null }, contentAlignment = Alignment.TopStart,
            label = "widget_size", contentKey = { it.w to it.h }
        ) { one -> Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).size(whole(one))) { inside(one) } }
    }
}

/** What is on the glass, and where a tap on it leads. */
@Composable
private fun Face(kind: OwnWidget, entry: Entry.Widget, enabled: Boolean) {
    val context = LocalContext.current
    val wide = entry.w > 2
    // How many lines a list has room for once a widget is taller than the medium one.
    val room = if (entry.h < 4) 0 else if (entry.h < 6) 1 else 2
    val opens = Modifier.fillMaxSize().clickable(enabled = enabled && kind != OwnWidget.Apps) {
        when (kind) {
            OwnWidget.Clock -> context.open(Intent(AlarmClock.ACTION_SHOW_ALARMS))
            OwnWidget.Calendar -> context.openCalendar()
            OwnWidget.Battery -> context.open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
            OwnWidget.Music -> PhoneFeed.media?.packageName?.let { context.packageManager.getLaunchIntentForPackage(it) }?.let { context.open(it) }
            OwnWidget.Weather -> context.open(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", "weather " + entry.set.ifBlank { LauncherState.prefs.siriCity }))
            OwnWidget.Photo -> if (entry.set.isEmpty()) PhotoPicks.edit?.invoke(entry.id) else context.open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY))
            OwnWidget.Apps, OwnWidget.Stack -> Unit
        }
    }
    CompositionLocalProvider(LocalInk provides WhiteInk, LocalLive provides enabled) {
        Box(opens) {
            when (kind) {
                OwnWidget.Clock -> Clocks(ClockSet.of(entry.set), wide)
                OwnWidget.Calendar -> NextUp(wide, room)
                OwnWidget.Battery -> Batteries(wide)
                OwnWidget.Music -> Playing(wide, enabled, room)
                OwnWidget.Weather -> WeatherNow(entry.set, wide, room)
                OwnWidget.Photo -> PhotoFace(entry, enabled)
                OwnWidget.Apps -> Suggested(wide, enabled)
                OwnWidget.Stack -> Unit
            }
        }
    }
}

internal fun Context.openCalendar() {
    val at = ContentUris.appendId(CalendarContract.CONTENT_URI.buildUpon().appendPath("time"), System.currentTimeMillis()).build()
    open(Intent(Intent.ACTION_VIEW).setData(at))
}

// ---- Clocks ----

@Composable
private fun rememberSecond(): Instant {
    var second by remember { mutableLongStateOf(Instant.now().epochSecond) }
    val seen = rememberSeen()
    LaunchedEffect(seen) {
        while (true) {
            seen.awaited()
            second = Instant.now().epochSecond
            delay(1000L - System.currentTimeMillis() % 1000L + 4L)
        }
    }
    return Instant.ofEpochSecond(second)
}

@Composable
private fun BoxScope.Clocks(set: ClockSet, wide: Boolean) {
    val now = rememberSecond()
    val here = now.atZone(ZoneId.systemDefault())
    val zones = set.zones.ifEmpty { listOf(here.zone.id) }.take(if (wide) MOST_CLOCKS else 1)
    val first = now.atZone(ZoneId.of(zones.first()))
    if (!wide) {
        val city = zones.first().takeIf { set.zones.isNotEmpty() }
        if (set.hands && set.square) {
            // The widget itself is the face, and black as on an iPhone, unless everything on Home is to be clear or of one colour.
            Skin(Coal)
            if (LauncherState.prefs.iconStyle != ICON_STYLE_CLEAR && LauncherState.prefs.iconStyle != ICON_STYLE_TINTED) Box(Modifier.matchParentSize().background(Color.Black, cut(pt(Ios.WIDGET_CORNER))))
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { SquareDial(first, minOf(maxWidth, maxHeight), city, here) }
        } else if (set.hands) {
            Skin(Night)
            Box(Modifier.fillMaxSize().padding(pt(8f)), contentAlignment = Alignment.Center) { Dial(first, pt(138f), numbers = 12, city = city, here) }
        } else {
            Skin(hourTones(first.hour)) { if (first.hour !in 5..19) stars() }
            Column(Modifier.fillMaxSize().padding(pt(16f))) {
                Words(zoneCity(zones.first()), 16f, weight = FontWeight.SemiBold)
                Words(clockApart(first, here), 13f, color = LocalInk.current.quiet)
                Spacer(Modifier.weight(1f))
                Digits(first, 46f)
            }
        }
        return
    }
    if (zones.size == 1) {
        if (set.hands) Skin(Night) else Skin(hourTones(first.hour)) { if (first.hour !in 5..19) stars() }
        OneClock(first, here, set)
        return
    }
    if (set.hands) {
        Skin(Night)
        Row(Modifier.fillMaxSize().padding(horizontal = pt(10f)), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            zones.forEach { zone ->
                val there = now.atZone(ZoneId.of(zone))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val side = pt(if (zones.size > 2) 68f else 92f)
                    if (set.square) SquareDial(there, side, null, here, framed = true) else Dial(there, side, numbers = if (zones.size > 2) 4 else 12, city = null, here)
                    Spacer(Modifier.height(pt(7f)))
                    Words(zoneCity(zone), 13f, weight = FontWeight.SemiBold)
                    Words(clockApart(there, here), 11f, color = LocalInk.current.quiet)
                }
            }
        }
        return
    }
    // Each city on a pane of its own light: night there, and day here.
    Skin(Night)
    Column(Modifier.fillMaxSize().padding(pt(10f)), verticalArrangement = Arrangement.spacedBy(pt(8f))) {
        zones.chunked(2).forEach { pair ->
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(pt(8f))) {
                pair.forEach { zone ->
                    val there = now.atZone(ZoneId.of(zone))
                    val tones = hourTones(there.hour)
                    val shape = cut(pt(17f))
                    Row(
                        Modifier.weight(1f).fillMaxHeight().clip(shape).background(Brush.verticalGradient(listOf(tones.head.copy(alpha = 0.85f), tones.foot.copy(alpha = 0.85f))))
                            .border(pt(0.7f), Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.06f))), shape).padding(horizontal = pt(12f)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Words(zoneCity(zone), 13.5f, weight = FontWeight.SemiBold)
                            Words(clockApart(there, here), 11f, color = Color.White.copy(alpha = 0.75f))
                        }
                        Digits(there, 23f)
                    }
                }
            }
        }
    }
}

/** One clock on the wide glass: the time on one side, and the day with the next alarm on the other. */
@Composable
private fun OneClock(time: ZonedDateTime, here: ZonedDateTime, set: ClockSet) {
    val hands = set.hands
    val context = LocalContext.current
    val alarm = remember(time.minute) { context.alarmAt() }
    val away = time.offset != here.offset
    Row(Modifier.fillMaxSize().padding(horizontal = pt(14f), vertical = pt(11f)), verticalAlignment = Alignment.CenterVertically) {
        if (hands) {
            if (set.square) SquareDial(time, pt(130f), null, here, framed = true) else Dial(time, pt(130f), numbers = 12, city = null, here)
            Spacer(Modifier.width(pt(18f)))
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = pt(6f))) {
            Words(time.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)).uppercase(), 12f, weight = FontWeight.Bold, color = if (hands) hue(Red) else LocalInk.current.main.copy(alpha = 0.85f))
            Words(time.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)), 23f, weight = FontWeight.SemiBold)
            if (away) Words(zoneCity(time.zone.id) + ", " + clockApart(time, here), 12.5f, color = LocalInk.current.quiet)
            Spacer(Modifier.weight(1f))
            if (!hands) Digits(time, 48f) else if (!away) Today(time)
            Line(Signs.Alarm, if (alarm > 0L) hue(Orange) else LocalInk.current.quiet, if (alarm > 0L) alarmWords(alarm, System.currentTimeMillis(), ZoneId.systemDefault(), DateFormat.is24HourFormat(context)) else "No alarm", alarm > 0L)
        }
    }
}

/** A small sign and a few words beside it. */
@Composable
private fun Line(icon: ImageVector, tint: Color, words: String, strong: Boolean = true) = Row(
    Modifier.height(pt(21f)), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(pt(7f))
) {
    Box(Modifier.width(pt(18f)), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(pt(17f)), tint) }
    Words(words, 13.5f, weight = FontWeight.Medium, color = if (strong) LocalInk.current.main else LocalInk.current.quiet)
}

/** What else the day has beside the time: its weather and the next thing in the calendar, each only if SKUI knows it already. */
@Composable
private fun Today(time: ZonedDateTime) {
    val context = LocalContext.current
    val sky = rememberSky(LauncherState.prefs.siriCity)
    val next by produceState<DayEvent?>(null, time.hour, time.minute / 5) {
        value = withContext(Dispatchers.IO) { context.planned(1L, 6) }?.firstOrNull { !it.allDay && it.end > System.currentTimeMillis() }
    }
    if (sky != null) Row(Modifier.height(pt(21f)), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(pt(7f))) {
        SkySign(sky.code, sky.daylight, Modifier.size(pt(18f)))
        Words("${sky.now}° " + skyWords(sky.code), 13.5f, weight = FontWeight.Medium)
    }
    next?.let { event ->
        Row(Modifier.height(pt(21f)), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(pt(7f))) {
            Box(Modifier.width(pt(18f)), contentAlignment = Alignment.Center) { Box(Modifier.size(pt(9f)).background(hue(if (event.color == 0) Color(0xFF0A84FF) else Color(event.color).copy(alpha = 1f)), CircleShape)) }
            Words(
                Instant.ofEpochMilli(event.start).atZone(time.zone).format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a", Locale.ENGLISH)) + "  " + event.title,
                13.5f, weight = FontWeight.Medium
            )
        }
    }
}

private fun Context.alarmAt(): Long = runCatching { getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull() ?: 0L

/** "7:00 AM", with "Tomorrow" or the day before it when it is not today. */
internal fun alarmWords(at: Long, now: Long, zone: ZoneId, whole: Boolean): String {
    val then = Instant.ofEpochMilli(at).atZone(zone)
    val days = then.toLocalDate().toEpochDay() - Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
    val hour = then.format(DateTimeFormatter.ofPattern(if (whole) "HH:mm" else "h:mm a", Locale.ENGLISH))
    return if (days <= 0L) hour else if (days == 1L) "Tomorrow, $hour" else then.format(DateTimeFormatter.ofPattern("EEE, ", Locale.ENGLISH)) + hour
}

@Composable
private fun Digits(time: ZonedDateTime, size: Float) {
    val whole = DateFormat.is24HourFormat(LocalContext.current)
    Text(
        time.format(DateTimeFormatter.ofPattern(if (whole) "HH:mm" else "h:mm", Locale.ENGLISH)), color = LocalInk.current.main, fontSize = ptText(size), lineHeight = ptText(size * 1.06f),
        fontWeight = if (size > 30f) FontWeight.Light else FontWeight.Medium, maxLines = 1, style = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum")
    )
}

/** White by day and black by night, like the clocks of iOS, with [numbers] of the hours written on it. */
@Composable
private fun Dial(time: ZonedDateTime, side: Dp, numbers: Int, city: String?, here: ZonedDateTime) {
    val day = time.hour in 6..17
    val face = if (day) Color(0xFFFAFAFC) else Color(0xFF101013)
    val ink = if (day) Color.Black else Color.White
    val small = numbers < 12
    // The same share of any dial, whatever its size.
    val unit = side / 138f
    Box(Modifier.size(side).semantics { contentDescription = "${time.hour}:${time.minute.toString().padStart(2, '0')}" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            drawCircle(Brush.verticalGradient(listOf(face, Color(toned(face.argb(), if (day) 0xFFD9D9E0.toInt() else 0xFF26262B.toInt(), 0.7f)))), radius)
            drawCircle(Brush.linearGradient(listOf(Color.White.copy(alpha = if (day) 0.9f else 0.35f), Color.Transparent, Color.White.copy(alpha = if (day) 0.5f else 0.14f))), radius - 0.5f, style = Stroke(radius * 0.014f))
            repeat(60) { tick ->
                if (small && tick % 5 != 0) return@repeat
                val hour = tick % 5 == 0
                val way = towards(tick / 60f)
                drawLine(
                    ink.copy(alpha = if (hour) (if (small) 0.9f else 0.55f) else 0.24f), center + way * (radius * (if (small) 0.82f else if (hour) 0.895f else 0.915f)), center + way * (radius * 0.945f),
                    radius * (if (small) 0.045f else 0.016f), StrokeCap.Round
                )
            }
        }
        if (!small) for (hour in 1..12) {
            val way = towards(hour / 12f)
            Text(
                "$hour", color = ink, fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { (unit * 15.5f).toSp() }, lineHeight = with(androidx.compose.ui.platform.LocalDensity.current) { (unit * 18f).toSp() },
                fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.offset(x = unit * (way.x * 51f), y = unit * (way.y * 51f))
            )
        }
        if (city != null) {
            Words(zoneCity(city).take(3).uppercase(), 10f, Modifier.offset(y = unit * -24f), FontWeight.Bold, ink.copy(alpha = 0.6f))
            if (time.offset != here.offset) Words(clockApart(time, here).substringAfter(", ", ""), 9.5f, Modifier.offset(y = unit * 25f), FontWeight.SemiBold, ink.copy(alpha = 0.5f))
        }
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            fun hand(turn: Float, length: Float, wide: Float) {
                val way = towards(turn)
                // A thin neck, and then the hand itself, as Apple draws them.
                drawLine(ink, center, center + way * (radius * 0.2f), radius * wide * 0.5f, StrokeCap.Round)
                drawLine(Color.Black.copy(alpha = 0.18f), center + way * (radius * 0.2f) + Offset(0f, radius * 0.022f), center + way * (radius * length) + Offset(0f, radius * 0.022f), radius * wide, StrokeCap.Round)
                drawLine(ink, center + way * (radius * 0.2f), center + way * (radius * length), radius * wide, StrokeCap.Round)
            }
            hand((time.hour % 12 + time.minute / 60f) / 12f, 0.5f, 0.084f)
            hand((time.minute + time.second / 60f) / 60f, 0.8f, 0.084f)
            drawCircle(ink, radius * 0.058f)
            val way = towards(time.second / 60f)
            drawLine(Orange, center - way * (radius * 0.17f), center + way * (radius * 0.86f), radius * 0.024f, StrokeCap.Round)
            drawCircle(Orange, radius * 0.042f)
            drawCircle(face, radius * 0.018f)
        }
    }
}

/**
 * A black face with square sides, its marks standing along them all the way round. It has four numbers and, for a [city] that was chosen, that and how far its time
 * is off. Small, or beside something else, it is a tile of its own, [framed] by a thin light.
 */
@Composable
private fun SquareDial(time: ZonedDateTime, side: Dp, city: String?, here: ZonedDateTime, framed: Boolean = false) {
    val small = side < pt(80f)
    val unit = side / 100f
    Box(Modifier.size(side).semantics { contentDescription = "${time.hour}:${time.minute.toString().padStart(2, '0')}" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val half = size.minDimension / 2f
            val round = half * (if (framed) 0.4f else 0.3f)
            if (framed) {
                drawRoundRect(Color.Black, cornerRadius = CornerRadius(round))
                drawRoundRect(Color.White.copy(alpha = 0.16f), cornerRadius = CornerRadius(round), style = Stroke(half * 0.014f))
            }
            repeat(60) { tick ->
                val hour = tick % 5 == 0
                if (small && !hour) return@repeat
                val way = towards(tick / 60f)
                val outer = half * 0.9f
                val inner = half * (if (hour) 0.7f else 0.8f)
                drawLine(
                    Color.White.copy(alpha = if (hour) 1f else 0.62f), center + way * alongSquare(way, inner, round * inner / half), center + way * alongSquare(way, outer, round * outer / half),
                    half * (if (small) 0.045f else if (hour) 0.02f else 0.014f), StrokeCap.Round
                )
            }
        }
        if (!small) for (hour in listOf(12, 3, 6, 9)) {
            val way = towards(hour / 12f)
            val letter = with(LocalDensity.current) { (unit * 13f).toSp() }
            Text("$hour", color = Color.White, fontSize = letter, lineHeight = letter, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.offset(x = unit * (way.x * 26.5f), y = unit * (way.y * 26.5f)))
        }
        if (city != null) {
            Words(zoneCity(city).take(3).uppercase(), 10.5f, Modifier.offset(y = unit * -14.5f), FontWeight.SemiBold, Color.White)
            if (time.offset != here.offset) Words(clockApart(time, here).substringAfter(", ", ""), 12f, Modifier.offset(y = unit * 12f), FontWeight.Medium, Color.White)
        }
        Canvas(Modifier.fillMaxSize()) {
            val half = size.minDimension / 2f
            fun hand(turn: Float, length: Float) {
                val way = towards(turn)
                drawLine(Color.White, center, center + way * (half * 0.2f), half * 0.034f, StrokeCap.Round)
                drawLine(Color.Black.copy(alpha = 0.5f), center + way * (half * 0.2f), center + way * (half * length), half * 0.1f, StrokeCap.Round)
                drawLine(Color.White, center + way * (half * 0.2f), center + way * (half * length), half * 0.072f, StrokeCap.Round)
            }
            hand((time.hour % 12 + time.minute / 60f) / 12f, 0.52f)
            hand((time.minute + time.second / 60f) / 60f, 0.9f)
            drawCircle(Color.White, half * 0.056f)
            val way = towards(time.second / 60f)
            drawLine(Orange, center - way * (half * 0.17f), center + way * (half * 0.9f), half * 0.018f, StrokeCap.Round)
            drawCircle(Orange, half * 0.042f)
            drawCircle(Color.Black, half * 0.018f)
        }
    }
}

/** How far it is from the middle of a square to its edge in the direction [way]. Its sides are [half] away, and its corners are [round]. */
private fun alongSquare(way: Offset, half: Float, round: Float): Float {
    val x = abs(way.x)
    val y = abs(way.y)
    val plain = half / maxOf(x, y)
    val corner = half - round
    if (x * plain <= corner || y * plain <= corner) return plain
    // Where the line meets the circle around ([corner], [corner]).
    val along = (x + y) * corner
    return along + sqrt((along * along - 2f * corner * corner + round * round).coerceAtLeast(0f))
}

/** Which way a hand points that has made [turn] of its way around, 0 being straight up. */
private fun towards(turn: Float): Offset {
    val angle = Math.toRadians(turn * 360.0 - 90.0)
    return Offset(cos(angle).toFloat(), sin(angle).toFloat())
}

// ---- Calendar ----

@Composable
private fun BoxScope.NextUp(wide: Boolean, room: Int) {
    val context = LocalContext.current
    // A whole month where there is a month to put dots in.
    val far = if (room > 0) 31L else 7L
    val seen = rememberSeen()
    val events by produceState<List<DayEvent>?>(emptyList(), far, Need.looks, seen) {
        while (true) {
            seen.awaited()
            value = withContext(Dispatchers.IO) { context.planned(far, if (room > 0) 60 else 12) }
            delay(60_000L)
        }
    }
    rememberMinute()
    val today = LocalDate.now()
    Skin(Night)
    val head: @Composable () -> Unit = {
        Words(today.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)).uppercase(), 11.5f, weight = FontWeight.Bold, color = hue(Red))
        Words("${today.dayOfMonth}", 38f, weight = FontWeight.Normal)
    }
    if (room > 0) {
        Column(Modifier.fillMaxSize().padding(horizontal = pt(18f), vertical = pt(16f))) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Words(today.format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)), 24f, Modifier.weight(1f), FontWeight.Bold, hue(Red))
                Words("${today.year}", 24f, color = LocalInk.current.quiet)
            }
            Spacer(Modifier.height(pt(8f)))
            Month(today, events.orEmpty(), Modifier.fillMaxWidth(), 15f, 26f)
            Spacer(Modifier.height(pt(10f)))
            // A month of six weeks leaves room for one thing less.
            val short = remember(today) { monthRows(today, WeekFields.of(Locale.getDefault()).firstDayOfWeek).size < 6 }
            Events(events, if (room == 1) (if (short) 3 else 2) else if (short) 7 else 6, today, small = room == 1, span = "month")
        }
    } else if (wide) {
        Row(Modifier.fillMaxSize().padding(horizontal = pt(16f), vertical = pt(13f))) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                head()
                Spacer(Modifier.weight(1f))
                Events(events, 2, today, small = true)
            }
            Spacer(Modifier.width(pt(14f)))
            Month(today, events.orEmpty(), Modifier.width(pt(152f)), 11f, 17.5f)
        }
    } else {
        Column(Modifier.fillMaxSize().padding(horizontal = pt(15f), vertical = pt(13f))) {
            head()
            Spacer(Modifier.weight(1f))
            Events(events, if (events.orEmpty().size > 1) 2 else 1, today, small = true)
        }
    }
}

/** This month as a page of a calendar, today in red, with a dot under each day that has something in it. */
@Composable
private fun Month(today: LocalDate, events: List<DayEvent>, modifier: Modifier, size: Float, row: Float) {
    val start = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    val weeks = remember(today, start) { monthRows(today, start) }
    val zone = ZoneId.systemDefault()
    val busy = remember(events) { events.map { Instant.ofEpochMilli(it.start).atZone(if (it.allDay) ZoneId.of("UTC") else zone).toLocalDate() }.toSet() }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(pt(row))) {
            for (i in 0L..6L) {
                val day = start.plus(i)
                Words(day.getDisplayName(NameStyle.NARROW, Locale.ENGLISH), size * 0.88f, Modifier.weight(1f), FontWeight.Bold, LocalInk.current.main.copy(alpha = if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) 0.42f else 0.62f), align = TextAlign.Center)
            }
        }
        weeks.forEach { week ->
            Row(Modifier.fillMaxWidth().height(pt(row)), verticalAlignment = Alignment.CenterVertically) {
                week.forEach { day ->
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        if (day != null) {
                            val now = day == today
                            if (now) Box(Modifier.size(pt(row * 0.96f)).background(hue(Red), CircleShape))
                            val free = day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY
                            Words("${day.dayOfMonth}", size, weight = if (now) FontWeight.Bold else FontWeight.Medium, color = if (now) (if (LauncherState.prefs.iconStyle == ICON_STYLE_CLEAR || LauncherState.prefs.iconStyle == ICON_STYLE_TINTED) Color.Black else Color.White) else LocalInk.current.main.copy(alpha = if (free || day < today) 0.5f else 0.95f), even = true)
                            if (!now && day in busy) Box(Modifier.align(Alignment.BottomCenter).size(pt(size * 0.24f)).background(LocalInk.current.quiet, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

/** The weeks of the month [today] is in, each of seven days, empty where another month's would be. */
internal fun monthRows(today: LocalDate, start: DayOfWeek): List<List<LocalDate?>> {
    val first = today.withDayOfMonth(1)
    val lead = (first.dayOfWeek.value - start.value + 7) % 7
    return (0 until lead + first.lengthOfMonth()).map { if (it < lead) null else first.plusDays((it - lead).toLong()) }.chunked(7).map { week -> week + List(7 - week.size) { null } }
}

/** What is next, each on a pane tinted with the colour of its calendar. */
@Composable
private fun Events(events: List<DayEvent>?, most: Int, today: LocalDate, small: Boolean = false, span: String = "week") {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    if (events == null) return Lacking(Need.Calendar)
    if (events.isEmpty()) return Words("No events in the next " + span, 13f, color = LocalInk.current.quiet, lines = 2)
    val whole = DateFormat.is24HourFormat(context)
    Column(verticalArrangement = Arrangement.spacedBy(pt(if (small) 4f else 6f))) {
        events.take(most).forEach { event ->
            val colour = hue(if (event.color == 0) Color(0xFF0A84FF) else Color(event.color).copy(alpha = 1f))
            Row(Modifier.fillMaxWidth().height(pt(if (small) 30f else 40f)).clip(RoundedCornerShape(pt(if (small) 7f else 9f))).background(colour.copy(alpha = 0.26f)), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(pt(3.5f)).fillMaxHeight().background(colour))
                Column(Modifier.padding(horizontal = pt(7f))) {
                    Words(event.title, if (small) 12f else 14f, weight = FontWeight.SemiBold)
                    Words(whenWords(event, today, zone, whole), if (small) 10.5f else 12f, color = LocalInk.current.main.copy(alpha = 0.75f))
                }
            }
        }
    }
}

/** "Tomorrow, 9:00 – 9:30 AM". What has begun already is on now. */
internal fun whenWords(event: DayEvent, today: LocalDate, zone: ZoneId, whole: Boolean): String {
    val at = Instant.ofEpochMilli(event.start).atZone(if (event.allDay) ZoneId.of("UTC") else zone)
    val days = at.toLocalDate().toEpochDay() - today.toEpochDay()
    val on = if (days <= 0L) "" else if (days == 1L) "Tomorrow" else at.format(DateTimeFormatter.ofPattern(if (days < 7L) "EEEE" else "EEE d MMM", Locale.ENGLISH))
    if (event.allDay) return on.ifEmpty { "Today" } + ", all day"
    val till = Instant.ofEpochMilli(event.end).atZone(zone)
    fun hour(time: ZonedDateTime, half: Boolean) = time.format(DateTimeFormatter.ofPattern(if (whole) "HH:mm" else if (half) "h:mm a" else "h:mm", Locale.ENGLISH))
    val same = whole || (at.hour < 12) == (till.hour < 12)
    return (if (on.isEmpty()) "" else "$on, ") + hour(at, half = !same) + " – " + hour(till, half = true)
}

// ---- Batteries ----

@Composable
private fun BoxScope.Batteries(wide: Boolean) {
    val context = LocalContext.current
    val battery = rememberBattery()
    // Android says when something for the ears comes or goes.
    var turns by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val audio = context.getSystemService(AudioManager::class.java)
        val heard = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { turns++ }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { turns++ }
        }
        audio.registerAudioDeviceCallback(heard, null)
        onDispose { audio.unregisterAudioDeviceCallback(heard) }
    }
    val seen = rememberSeen()
    val earbuds by produceState<Earbuds.Worn?>(null, Need.looks, turns, seen) {
        while (true) {
            seen.awaited()
            val now = withContext(Dispatchers.IO) { Earbuds.worn(context) }
            value = now
            // They tell their charge a moment after they have connected.
            delay(if (now != null && now.level < 0 && !now.barred) 4000L else 60_000L)
        }
    }
    val live = LocalLive.current
    val full by produceState(0L, battery, seen) {
        while (battery.charging) {
            seen.awaited()
            value = context.fullIn()
            delay(60_000L)
        }
        value = 0L
    }
    Skin(if (battery.charging) Tones(c(0xFF1E5B38), c(0xFF10231A), 0.66f) else if (battery.level <= 20) Tones(c(0xFF6B2723), c(0xFF231112), 0.66f) else Night)
    val state = if (battery.charging) (if (battery.level >= 100) "Fully charged" else if (full > 0L) "Full in ${spanWords(full)}" else "Charging") else if (battery.level <= 20) "Low battery" else "On battery"
    if (!wide) {
        Column(Modifier.fillMaxSize().padding(pt(15f))) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(pt(12f))) {
                Ring(battery.level, battery.charging, Signs.Smartphone, pt(58f))
                earbuds?.let { Box(Modifier.clip(CircleShape).clickable(enabled = live && it.barred) { Need.Devices.meet(context) }) { Ring(it.level, false, if (areBuds(it.name)) Signs.Earbuds else Signs.Headphones, pt(58f)) } }
            }
            Spacer(Modifier.weight(1f))
            Percent(battery.level, 36f)
            Words(if (earbuds?.barred == true) "Tap to add earbuds" else state, 12.5f, color = LocalInk.current.quiet)
        }
        return
    }
    Row(Modifier.fillMaxSize().padding(horizontal = pt(18f), vertical = pt(14f)), verticalAlignment = Alignment.CenterVertically) {
        Ring(battery.level, battery.charging, Signs.Smartphone, pt(118f))
        Spacer(Modifier.width(pt(20f)))
        Column(Modifier.weight(1f)) {
            Words(remember { context.phoneName() }, 13.5f, weight = FontWeight.SemiBold, color = LocalInk.current.quiet)
            Percent(battery.level, 46f)
            Words(state, 13.5f, weight = FontWeight.Medium, color = if (battery.charging) hue(Green) else if (battery.level <= 20) hue(Red) else LocalInk.current.quiet)
            earbuds?.let { worn ->
                Spacer(Modifier.height(pt(9f)))
                Row(
                    Modifier.clickable(enabled = live && worn.barred) { Need.Devices.meet(context) }, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(pt(9f))
                ) {
                    Ring(worn.level, false, if (areBuds(worn.name)) Signs.Earbuds else Signs.Headphones, pt(30f))
                    Column {
                        Words(worn.name, 12.5f, weight = FontWeight.SemiBold)
                        Words(if (worn.barred) "Tap to allow" else if (worn.level < 0) "Doesn’t tell its level" else "${worn.level}%", 11.5f, color = LocalInk.current.quiet)
                    }
                }
            }
        }
    }
}

@Composable
private fun Percent(level: Int, size: Float) {
    Row(verticalAlignment = Alignment.Bottom) {
        Words("$level", size, weight = FontWeight.Light, even = true)
        Words("%", size * 0.55f, Modifier.padding(bottom = pt(size * 0.13f)), FontWeight.Normal, LocalInk.current.quiet)
    }
}

/** How long the phone itself thinks it needs until it is full, or 0. */
private fun Context.fullIn(): Long = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) 0L else
    runCatching { getSystemService(BatteryManager::class.java).computeChargeTimeRemaining() }.getOrDefault(0L).coerceAtLeast(0L)

internal fun spanWords(millis: Long): String {
    val minutes = ((millis + 59_999L) / 60_000L).toInt()
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h" + if (minutes % 60 == 0) "" else " ${minutes % 60} min"
}

/** What its owner calls this phone, rather than the number on its box. */
private fun Context.phoneName(): String = runCatching { Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL.orEmpty()

/** Apple's ring. While it charges, a bolt stands in a gap at its top. */
@Composable
private fun Ring(level: Int, charging: Boolean, icon: ImageVector, side: Dp) {
    val color = hue(if (charging || level > 20) Green else Red)
    val ink = LocalInk.current
    Box(Modifier.size(side).semantics { contentDescription = if (level < 0) "Level not known" else "$level percent" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val line = size.minDimension * 0.1f
            val box = Size(size.width - line, size.height - line)
            val at = Offset(line / 2f, line / 2f)
            drawArc(ink.faint, 0f, 360f, false, at, box, style = Stroke(line))
            val gap = if (charging) 17f else 0f
            val sweep = (360f - 2 * gap) * level.coerceIn(0, 100) / 100f
            if (sweep > 0.5f) {
                // Its own light, thrown a little way around it.
                drawArc(color.copy(alpha = 0.22f), -90f + gap, sweep, false, at, box, style = Stroke(line * 1.55f, cap = StrokeCap.Round))
                drawArc(color, -90f + gap, sweep, false, at, box, style = Stroke(line, cap = StrokeCap.Round))
            }
        }
        if (charging) Icon(Signs.Bolt, null, Modifier.align(Alignment.TopCenter).offset(y = side * -0.045f).size(side * 0.2f), color)
        Icon(icon, null, Modifier.size(side * 0.42f), ink.main)
    }
}

// ---- Music ----

@Composable
private fun BoxScope.Playing(wide: Boolean, enabled: Boolean, room: Int) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val media = PhoneFeed.media
    val plain = LauncherState.prefs.iconStyle.let { it == ICON_STYLE_CLEAR || it == ICON_STYLE_TINTED }
    if (media?.haze != null && !plain) {
        // The cover's own colours fill the glass.
        Image(media.haze, null, Modifier.matchParentSize().clip(cut(pt(Ios.WIDGET_CORNER))), contentScale = ContentScale.Crop, alpha = 0.86f)
        Skin(Tones(Color.Black, Color.Black, 0.26f))
    } else {
        Skin(if (media == null) Tones(c(0xFFFA4D63), c(0xFF8F1430), 0.78f) else Tones(Color(toned(media.tint, BLACK_INT, 0.5f)), Color(toned(media.tint, BLACK_INT, 0.8f))))
    }
    val play: @Composable (Float) -> Unit = { side ->
        GlassButton(if (media?.playing == true) Signs.Pause else Signs.PlayArrow, if (media?.playing == true) "Pause" else "Play", side, enabled) { PhoneFeed.playPause(audio) }
    }
    val words: @Composable (Boolean) -> Unit = { large ->
        Words(media?.title?.ifBlank { null } ?: "Not Playing", if (large) 16.5f else 14.5f, weight = FontWeight.SemiBold, lines = if (large && (media?.length ?: 0L) <= 0L) 2 else 1)
        if (media != null) Words(media.artist.ifBlank { media.appName }, if (large) 14f else 13f, color = Color.White.copy(alpha = 0.72f))
        if (!PhoneFeed.connected) Lacking(Need.Music)
    }
    if (!wide) {
        Column(Modifier.fillMaxSize().padding(pt(14f))) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                // What it lacks needs the room that the cover has otherwise.
                Sleeve(media, if (PhoneFeed.connected) 66f else 40f, if (PhoneFeed.connected) 11f else 8f)
                play(38f)
            }
            Spacer(Modifier.weight(1f))
            words(false)
        }
        return
    }
    val next by produceState(emptyList<QueueLine>(), media?.title, media?.packageName, room) { if (room > 0) value = withContext(Dispatchers.IO) { PhoneFeed.upNext(12) } }
    val controls: @Composable (Float) -> Unit = { side ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            GlassButton(Signs.FastRewind, "Previous", side * 0.86f, enabled) { PhoneFeed.previous(audio) }
            play(side)
            GlassButton(Signs.FastForward, "Next", side * 0.86f, enabled) { PhoneFeed.next(audio) }
        }
    }
    if (room > 0 && next.isEmpty()) {
        // Nothing to list, so the cover has the room.
        Column(Modifier.fillMaxSize().padding(horizontal = pt(22f), vertical = pt(18f)), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            Sleeve(media, if (room == 1) 166f else 286f, if (room == 1) 18f else 24f)
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) { words(true) }
                if (media?.playing == true) SoundBars(true, Color.White.copy(alpha = 0.9f), Modifier.padding(start = pt(6f), top = pt(4f)).size(pt(21f), pt(14f)))
            }
            Spacer(Modifier.height(pt(9f)))
            if (media != null && media.length > 0L) Progress(media)
            Spacer(Modifier.height(pt(6f)))
            Box(Modifier.width(pt(216f))) { controls(48f) }
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(pt(if (room > 0) 18f else 15f))) {
        Row(Modifier.fillMaxWidth().then(if (room > 0) Modifier else Modifier.weight(1f)), verticalAlignment = Alignment.CenterVertically) {
            Sleeve(media, 126f, 15f)
            Spacer(Modifier.width(pt(15f)))
            Column(Modifier.weight(1f).height(pt(126f))) {
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) { words(true) }
                    if (media?.playing == true) SoundBars(true, Color.White.copy(alpha = 0.9f), Modifier.padding(start = pt(6f), top = pt(4f)).size(pt(19f), pt(13f)))
                }
                Spacer(Modifier.weight(1f))
                if (media != null && media.length > 0L) Progress(media)
                Spacer(Modifier.height(pt(8f)))
                controls(42f)
            }
        }
        if (room > 0) Queue(next.take(if (room == 1) 3 else 7), enabled)
    }
}

/** The cover, lying on the glass with a shadow and a bright edge. */
@Composable
private fun Sleeve(media: Media?, side: Float, corner: Float) {
    val shape = cut(pt(corner))
    Box(
        Modifier.drawBehind {
            // Android's own shadow would be cut off at the edge of the widget.
            repeat(5) { ring ->
                val out = (ring + 1) * size.width * 0.012f
                drawRoundRect(Color.Black.copy(alpha = 0.05f), Offset(-out, -out + size.height * 0.03f), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(pt2(corner, size.width / side) + out))
            }
        }
    ) {
        Cover(media, pt(corner), Modifier.size(pt(side)))
        Box(Modifier.matchParentSize().border(pt(0.7f), Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.5f), Color.White.copy(alpha = 0.08f))), shape))
    }
}

private fun pt2(points: Float, scale: Float) = points * scale

@Composable
private fun Progress(media: Media) {
    var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    val seen = rememberSeen()
    LaunchedEffect(media.playing, media.title, seen) {
        while (media.playing) {
            seen.awaited()
            now = android.os.SystemClock.elapsedRealtime()
            delay(1000L)
        }
    }
    val at = media.positionAt(maxOf(now, media.measuredAt))
    Column {
        Canvas(Modifier.fillMaxWidth().height(pt(5f)).semantics { contentDescription = "${clock(at)} of ${clock(media.length)}" }) {
            val round = CornerRadius(size.height / 2f)
            drawRoundRect(Color.White.copy(alpha = 0.26f), cornerRadius = round)
            drawRoundRect(Color.White.copy(alpha = 0.92f), size = Size((size.width * at / media.length.toFloat()).coerceIn(size.height, size.width), size.height), cornerRadius = round)
        }
        Row(Modifier.fillMaxWidth().padding(top = pt(3f)), horizontalArrangement = Arrangement.SpaceBetween) {
            Words(clock(at), 10.5f, color = Color.White.copy(alpha = 0.66f), weight = FontWeight.Medium, even = true)
            Words("−" + clock((media.length - at).coerceAtLeast(0L)), 10.5f, color = Color.White.copy(alpha = 0.66f), weight = FontWeight.Medium, even = true)
        }
    }
}

@Composable
private fun Queue(next: List<QueueLine>, enabled: Boolean) {
    Spacer(Modifier.height(pt(16f)))
    Words("Playing Next", 15f, weight = FontWeight.Bold)
    Spacer(Modifier.height(pt(4f)))
    next.forEach { one ->
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { PhoneFeed.playQueued(one.id) }.padding(vertical = pt(6f)), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(pt(42f)).clip(RoundedCornerShape(pt(9f))).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                if (one.art != null) Image(one.art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Signs.MusicNote, null, Modifier.size(pt(20f)), Color.White.copy(alpha = 0.7f))
            }
            Spacer(Modifier.width(pt(12f)))
            Column(Modifier.weight(1f)) {
                Words(one.title, 14.5f, weight = FontWeight.Medium)
                if (one.artist.isNotBlank()) Words(one.artist, 12.5f, color = Color.White.copy(alpha = 0.66f))
            }
        }
    }
}

// ---- Weather ----

/** The same few places every time, so that the stars stand still. */
private fun DrawScope.stars() = repeat(26) { i ->
    val x = (i * 0.618034f) % 1f
    val y = (i * 0.381966f * 1.7f) % 0.7f
    drawCircle(Color.White.copy(alpha = 0.2f + 0.5f * ((i * 7) % 5) / 5f), size.minDimension * (0.0035f + 0.003f * (i % 3)), Offset(size.width * x, size.height * y))
}

/** What the sky looks like, painted very softly behind the figures. */
private fun DrawScope.sky(code: Int, day: Boolean) {
    val s = size.minDimension
    fun puff(x: Float, y: Float, r: Float, a: Float) = Offset(size.width * x, size.height * y).let { drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = a), Color.Transparent), it, s * r), s * r, it) }
    if (code <= 2) {
        if (day) {
            val sun = Offset(size.width * 0.86f, s * 0.1f)
            drawCircle(Brush.radialGradient(listOf(c(0xFFFFF3C4).copy(alpha = 0.75f), c(0xFFFFE08A).copy(alpha = 0.25f), Color.Transparent), sun, s * 0.95f), s * 0.95f, sun)
        } else {
            stars()
        }
    }
    if (code in 2..48) listOf(Triple(0.62f, 0.2f, 0.46f), Triple(0.92f, 0.34f, 0.4f), Triple(0.2f, 0.5f, 0.42f)).forEach { (x, y, r) -> puff(x, y, r, if (day) 0.24f else 0.1f) }
    val wet = code in 51..67 || code in 80..82 || code in 95..99
    if (wet) repeat(30) { i ->
        val x = size.width * ((i * 0.618034f) % 1f)
        val y = size.height * ((i * 0.27f) % 1f)
        drawLine(Color.White.copy(alpha = 0.16f), Offset(x, y), Offset(x - s * 0.02f, y + s * 0.085f), s * 0.007f, StrokeCap.Round)
    }
    if (code in 71..77 || code == 85 || code == 86) repeat(26) { i -> drawCircle(Color.White.copy(alpha = 0.45f), s * (0.007f + 0.004f * (i % 3)), Offset(size.width * ((i * 0.618034f) % 1f), size.height * ((i * 0.31f) % 1f))) }
}

@Composable
private fun BoxScope.WeatherNow(chosen: String, wide: Boolean, room: Int) {
    val prefs = LauncherState.prefs
    val city = chosen.ifBlank { prefs.siriCity }
    val now = rememberSky(city)
    if (now == null) {
        Skin(skyTones(1, LocalTime.now().hour in 6..18)) { sky(1, LocalTime.now().hour in 6..18) }
        Box(Modifier.fillMaxSize().padding(pt(16f)), contentAlignment = Alignment.BottomStart) { Lacking(Need.weather(city), 14f) }
        return
    }
    Skin(skyTones(now.code, now.daylight)) { sky(now.code, now.daylight) }
    val today = now.days.firstOrNull()
    val left: @Composable () -> Unit = {
        Words(now.place, 16f, weight = FontWeight.SemiBold)
        Words("${now.now}°", 46f, weight = FontWeight.Light)
    }
    if (!wide) {
        Column(Modifier.fillMaxSize().padding(pt(15f))) {
            left()
            Spacer(Modifier.weight(1f))
            SkySign(now.code, now.daylight, Modifier.size(pt(21f)))
            Spacer(Modifier.height(pt(3f)))
            Words(skyWords(now.code), 13.5f, weight = FontWeight.SemiBold)
            if (today != null) Words("H:${today.high}° L:${today.low}°", 13.5f, weight = FontWeight.Medium)
        }
        return
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = pt(17f), vertical = pt(if (room > 0) 17f else 13f)), verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) { left() }
            Column(horizontalAlignment = Alignment.End) {
                SkySign(now.code, now.daylight, Modifier.size(pt(23f)))
                Spacer(Modifier.height(pt(4f)))
                Words(skyWords(now.code), 13.5f, weight = FontWeight.SemiBold)
                if (today != null) Words("H:${today.high}° L:${today.low}°", 13.5f, weight = FontWeight.Medium)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            now.hours.take(6).forEach { hour ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(pt(4f))) {
                    Words(hour.name, 11.5f, weight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.72f))
                    SkySign(hour.code, hour.day, Modifier.size(pt(20f)))
                    Words("${hour.high}°", 14f, weight = FontWeight.SemiBold)
                }
            }
        }
        if (room > 0) Days(now, if (room == 1) 4 else 7)
        if (room > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOfNotNull("Feels Like" to "${now.feels}°", "Humidity" to "${now.humidity}%", "UV Index" to "${now.uv}", now.sun.getOrNull(1)?.let { "Sunset" to it.format(DateTimeFormatter.ofPattern("H:mm")) }).forEach { (name, value) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Words(name, 11.5f, color = Color.White.copy(alpha = 0.72f), weight = FontWeight.SemiBold)
                    Words(value, 16f, weight = FontWeight.SemiBold)
                }
            }
        }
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
            Box(Modifier.fillMaxWidth().height(pt(0.5f)).background(Color.White.copy(alpha = 0.24f)))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Words(day.name, 15f, Modifier.width(pt(62f)), FontWeight.SemiBold)
                SkySign(day.code, true, Modifier.size(pt(22f)))
                Words(if (day.rain >= 20) "${day.rain}%" else "", 11.5f, Modifier.width(pt(40f)).padding(start = pt(6f)), FontWeight.Bold, Blue)
                Words("${day.low}°", 15f, Modifier.width(pt(32f)), FontWeight.Medium, Color.White.copy(alpha = 0.66f))
                Canvas(Modifier.weight(1f).height(pt(5f)).semantics { contentDescription = "${day.low} to ${day.high} degrees" }) {
                    val round = CornerRadius(size.height / 2f)
                    drawRoundRect(Color.Black.copy(alpha = 0.22f), cornerRadius = round)
                    val from = (day.low - low).toFloat() / span * size.width
                    val wide = ((day.high - day.low).toFloat() / span * size.width).coerceAtLeast(size.height)
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(Color(0xFF64D2FF), Color(0xFFA7E36B), Color(0xFFFFD60A), Color(0xFFFF9F0A)), 0f, size.width),
                        Offset(minOf(from, size.width - wide), 0f), Size(wide, size.height), round
                    )
                }
                Words("${day.high}°", 15f, Modifier.width(pt(40f)).padding(start = pt(8f)), FontWeight.Medium)
            }
        }
    }
}

// ---- Suggestions ----

/** How Home opens an app, so that it grows out of the finger from a widget as well. Without it an app simply starts. */
internal val LocalLaunch = staticCompositionLocalOf<((InstalledApp) -> Unit)?> { null }

/** The apps most likely wanted now, as iOS puts them into its Siri Suggestions. */
@Composable
private fun BoxScope.Suggested(wide: Boolean, enabled: Boolean) {
    val context = LocalContext.current
    val launch = LocalLaunch.current
    val apps = LauncherState.apps
    val recent = LauncherState.recent
    val shown = remember(apps, recent, wide) { LauncherState.suggested(homeApps(apps, false), if (wide) 8 else 4) }
    Skin(Night)
    Column(Modifier.fillMaxSize().padding(horizontal = pt(if (wide) 10f else 14f), vertical = pt(12f)), verticalArrangement = Arrangement.SpaceEvenly) {
        shown.chunked(if (wide) 4 else 2).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { app ->
                    Column(Modifier.weight(1f).clickable(enabled = enabled) { if (launch != null) launch(app) else context.startApp(app) }.semantics { contentDescription = app.label }, horizontalAlignment = Alignment.CenterHorizontally) {
                        AppArt(app, pt(if (wide) 50f else 56f))
                        if (wide) Words(app.label, 10.5f, Modifier.padding(top = pt(3f), start = pt(2f), end = pt(2f)), FontWeight.Medium)
                    }
                }
                repeat((if (wide) 4 else 2) - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---- Smart Stack ----

/** Where stacks are on the page in view. A pull that begins on one turns it, and does not open Search. */
internal object StackRoom {
    val places = HashMap<String, Rect>()
    fun at(point: Offset): Boolean = places.values.any { it.contains(point) }
}

/** What is in a stack, kept as one line of text. */
internal fun stackOf(text: String): List<OwnWidget> =
    text.split(',').mapNotNull { name -> OwnWidget.entries.firstOrNull { it != OwnWidget.Stack && it != OwnWidget.Photo && it.name.equals(name.trim(), ignoreCase = true) } }.distinct()
        .ifEmpty { listOf(OwnWidget.Weather, OwnWidget.Calendar, OwnWidget.Music, OwnWidget.Battery) }

/** Which widget a stack should show by itself now, or null when none is called for more than the others. */
internal fun stackPick(kinds: List<OwnWidget>, playing: Boolean, minutesToEvent: Long?, battery: Int, charging: Boolean, hour: Int): OwnWidget? = listOfNotNull(
    OwnWidget.Battery.takeIf { battery in 1..15 && !charging },
    OwnWidget.Calendar.takeIf { minutesToEvent != null && minutesToEvent in 0..45 },
    OwnWidget.Music.takeIf { playing },
    OwnWidget.Weather.takeIf { hour in 5..9 },
    OwnWidget.Battery.takeIf { charging }
).firstOrNull { it in kinds }

/** Several widgets in one place. A swipe up or down turns to the next one, and by itself it turns to the one that matters now. */
@Composable
private fun Stack(entry: Entry.Widget, enabled: Boolean) {
    val context = LocalContext.current
    val kinds = remember(entry.set) { stackOf(entry.set) }
    val at = remember(entry.id) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var turned by remember { mutableLongStateOf(-HALF_HOUR) }
    var held by remember { mutableStateOf(false) }
    val battery = rememberBattery()
    val media = PhoneFeed.media
    rememberMinute()
    val latest by rememberUpdatedState(enabled)
    DisposableEffect(entry.id) { onDispose { StackRoom.places.remove(entry.id) } }
    LaunchedEffect(kinds, media?.playing, battery.charging, battery.level <= 15, LocalTime.now().hour, LocalTime.now().minute / 5) {
        // Whoever has turned it by hand is left alone for a while.
        if (kinds.size < 2 || held || android.os.SystemClock.elapsedRealtime() - turned < HALF_HOUR) return@LaunchedEffect
        val soon = if (OwnWidget.Calendar in kinds) withContext(Dispatchers.IO) { context.planned() }?.firstOrNull { !it.allDay && it.end > System.currentTimeMillis() }?.let { (it.start - System.currentTimeMillis()) / 60_000L } else null
        val pick = stackPick(kinds, media?.playing == true, soon, battery.level, battery.charging, LocalTime.now().hour) ?: return@LaunchedEffect
        val now = Math.floorMod(at.value.roundToInt(), kinds.size)
        val to = kinds.indexOf(pick)
        if (to != now) at.animateTo(at.value.roundToInt() + Math.floorMod(to - now, kinds.size).toFloat(), iosFloat(0.6f, 0.9f))
    }
    val shape = cut(pt(Ios.WIDGET_CORNER))
    Box(
        Modifier.fillMaxSize().clip(shape).onGloballyPositioned { StackRoom.places[entry.id] = it.boundsInRoot() }.pointerInput(kinds.size) {
            if (kinds.size < 2) return@pointerInput
            val speed = FingerSpeed()
            var from = 0
            detectVerticalDragGestures(
                onDragStart = {
                    held = true
                    from = at.value.roundToInt()
                    speed.resetTracking()
                },
                onDragCancel = {
                    held = false
                    scope.launch { at.animateTo(at.value.roundToInt().toFloat(), iosFloat(0.4f, 0.9f)) }
                },
                onDragEnd = {
                    held = false
                    turned = android.os.SystemClock.elapsedRealtime()
                    val flick = -speed.calculateVelocity().y / size.height
                    val goal = stackGoal(from, at.value, flick)
                    scope.launch { at.animateTo(goal.toFloat(), iosFloat(0.42f, 0.86f), flick) }
                }
            ) { change, amount ->
                if (!latest) return@detectVerticalDragGestures
                change.consume()
                speed.addPosition(change.uptimeMillis, change.position)
                scope.launch { at.snapTo(at.value - amount / size.height) }
            }
        }
    ) {
        val here = floor(at.value).toInt()
        for (page in listOf(here, here + 1)) {
            val shift = page - at.value
            if (abs(shift) >= 0.999f && page != here) continue
            val kind = kinds[Math.floorMod(page, kinds.size)]
            androidx.compose.runtime.key(kind) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    translationY = (page - at.value) * size.height
                    // The one that leaves sinks back a little, as a card in a pile does.
                    val away = abs(page - at.value).coerceIn(0f, 1f)
                    scaleX = 1f - 0.1f * away
                    scaleY = 1f - 0.1f * away
                    alpha = 1f - 0.4f * away
                }) { Face(kind, entry.copy(key = kind.key, set = ""), enabled && !held) }
            }
        }
        if (kinds.size > 1) Dots(kinds.size, { at.value }, { held || at.isRunning }, Modifier.align(Alignment.CenterEnd))
    }
}

private const val HALF_HOUR = 30L * 60_000L

/** Which page a stack comes to rest on that was at [from], has been drawn to [now], and is let go at [speed] pages a second. */
internal fun stackGoal(from: Int, now: Float, speed: Float): Int = if (abs(speed) > 0.7f) (if (speed > 0f) floor(now).toInt() + 1 else floor(now).toInt()).coerceIn(from - 1, from + 1) else now.roundToInt().coerceIn(from - 1, from + 1)

/** The dots beside a stack, seen only while it is being turned. */
@Composable
private fun Dots(count: Int, at: () -> Float, turning: () -> Boolean, modifier: Modifier) {
    val seen by androidx.compose.animation.core.animateFloatAsState(if (turning()) 1f else 0f, androidx.compose.animation.core.tween(if (turning()) 120 else 500), label = "dots")
    if (seen <= 0.01f) return
    Column(modifier.padding(end = pt(6f)).graphicsLayer { alpha = seen }, verticalArrangement = Arrangement.spacedBy(pt(5f))) {
        val now = Math.floorMod(at().roundToInt(), count)
        repeat(count) { Box(Modifier.size(pt(5.5f)).background(Color.White.copy(alpha = if (it == now) 1f else 0.4f), CircleShape)) }
    }
}
