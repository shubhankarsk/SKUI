package com.example.glasslauncher

import android.media.AudioManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

private val Orange = Color(0xFFFF9230)
private val Green = Color(0xFF30D158)
private val Blue = Color(0xFF0A84FF)
internal val siriDim = Color.White.copy(alpha = 0.58f)

/** The grey of a panel on the card. It is solid, because the foot of the card is clear glass. */
private val block = Color(0xFF1D1D1F)
private val evenDigits = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum")
private val clockTime = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/** What to say while nothing has been said yet. */
internal val siriExamples = listOf(
    "Set a timer for 10 minutes", "Call Mom", "What's the weather tomorrow?", "WhatsApp Asha that I'm on my way",
    "Remind me to buy milk at 6", "Turn on Wi-Fi and set a timer for 5 minutes", "What's 18 percent of 2,400?", "Who is Ada Lovelace?"
)

@Composable
internal fun RoundKey(icon: ImageVector, label: String, main: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(pt(32f)).clip(CircleShape).background(if (main) Color.White else Color.White.copy(alpha = 0.16f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, Modifier.size(pt(19f)), if (main) Color.Black else Color.White) }
}

@Composable
internal fun CardButton(label: String, main: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(CircleShape).background(if (main) Color(0xFFF2F2F7) else Color(0xFF2C2C2E)).clickable(onClick = onClick)
            .padding(horizontal = pt(10f), vertical = pt(12f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, color = if (main) Color.Black else Color.White, fontSize = ptText(16f), fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().clip(cut(pt(26f))).background(block).padding(pt(14f))) { content() }
}

@Composable
internal fun CardView(host: SiriFace, card: SiriCard) {
    val context = LocalContext.current
    when (card) {
        is SiriCard.Fact -> Panel {
            Column {
                Text(card.small, color = siriDim, fontSize = ptText(15f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    card.big, color = Color.White, fontSize = ptText(if (card.big.length > 16) 27f else 38f), lineHeight = ptText(if (card.big.length > 16) 32f else 45f),
                    fontWeight = FontWeight.Light, style = evenDigits
                )
                if (card.credit.isNotEmpty()) Credit(card.credit)
            }
        }
        is SiriCard.Weather -> WeatherCard(card)
        is SiriCard.Page -> PageCard(card)
        is SiriCard.Countdown -> CountdownCard(card)
        is SiriCard.Alarm -> Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Sign(Signs.Alarm, Orange)
                Spacer(Modifier.width(pt(13f)))
                Column {
                    Text(card.time, color = Color.White, fontSize = ptText(32f), lineHeight = ptText(37f), fontWeight = FontWeight.Light, style = evenDigits)
                    Text(card.small, color = siriDim, fontSize = ptText(14f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        is SiriCard.Calling -> CallingCard(host, card)
        is SiriCard.Draft -> DraftCard(host, card)
        is SiriCard.People -> Rows(card.people.size) { at ->
            val person = card.people[at]
            PersonRow(person, person.kind.ifEmpty { person.number }) { card.pick(person) }
        }
        is SiriCard.Level -> LevelCard(card)
        is SiriCard.Notices -> Rows(card.list.size) { at ->
            val notice = card.list[at]
            ItemRow(notice.picture ?: notice.icon, notice.title.ifBlank { notice.appName }, notice.text, ago(System.currentTimeMillis(), notice.time)) {
                PhoneFeed.open(context, notice)
                host.end()
            }
        }
        is SiriCard.Picks -> Rows(card.list.size) { at -> PickRow(host, card.list[at]) { card.pick(card.list[at]) } }
        is SiriCard.Agenda -> Rows(card.events.size) { at -> EventRow(card.events[at]) }
        is SiriCard.Helpers -> Rows(card.apps.size + 1) { at ->
            val app = card.apps.getOrNull(at)
            if (app != null) ItemRow(app.icon, "Ask ${app.label}", "", "") { host.help(card.question, app) } else {
                Row(
                    Modifier.fillMaxWidth().clickable { host.search(card.question) }.padding(horizontal = pt(13f), vertical = pt(10f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Sign(Signs.Search, Blue, 36f)
                    Spacer(Modifier.width(pt(12f)))
                    Text("Search the Web", color = Color.White, fontSize = ptText(16f), fontWeight = FontWeight.Medium)
                }
            }
        }
        is SiriCard.Song -> Panel {
            val audio = remember { context.getSystemService(AudioManager::class.java) }
            val now = PhoneFeed.media ?: card.media
            Column(verticalArrangement = Arrangement.spacedBy(pt(12f))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(now, pt(11f), Modifier.size(pt(58f)))
                    Spacer(Modifier.width(pt(12f)))
                    Column(Modifier.weight(1f)) {
                        Text(now.title, color = Color.White, fontSize = ptText(17f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(now.artist, color = siriDim, fontSize = ptText(15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                MediaControls(audio, now.playing, pt(34f))
            }
        }
        SiriCard.Examples -> Rows(siriExamples.size) { at ->
            Text(
                siriExamples[at], color = Color.White, fontSize = ptText(16f),
                modifier = Modifier.fillMaxWidth().clickable { host.submit(siriExamples[at], typed = true) }.padding(horizontal = pt(15f), vertical = pt(11.5f))
            )
        }
    }
}

/** Rows on one panel, with a hairline between them. */
@Composable
private fun Rows(count: Int, row: @Composable (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(cut(pt(26f))).background(block)) {
        repeat(count) { at ->
            if (at > 0) Box(Modifier.fillMaxWidth().padding(start = pt(15f)).height(0.5.dp).background(Color.White.copy(alpha = 0.16f)))
            row(at)
        }
    }
}

@Composable
private fun Sign(icon: ImageVector, color: Color, size: Float = 46f) {
    Box(Modifier.size(pt(size)).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(pt(size * 0.58f)), Color.White)
    }
}

@Composable
private fun Credit(text: String) {
    Text(text, color = Color.White.copy(alpha = 0.4f), fontSize = ptText(11f), modifier = Modifier.padding(top = pt(5f)))
}

@Composable
private fun ItemRow(picture: ImageBitmap?, title: String, text: String, aside: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = pt(13f), vertical = pt(10f)), verticalAlignment = Alignment.CenterVertically) {
        if (picture != null) {
            Image(picture, null, Modifier.size(pt(36f)).clip(cut(pt(8.5f))), contentScale = ContentScale.Crop)
            Spacer(Modifier.width(pt(12f)))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = ptText(16f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (text.isNotBlank()) Text(text, color = siriDim, fontSize = ptText(14f), lineHeight = ptText(18f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (aside.isNotEmpty()) Text(aside, color = siriDim, fontSize = ptText(12.5f), maxLines = 1, modifier = Modifier.padding(start = pt(8f)))
    }
}

/** A face, or the first letters of a name where there is none. */
@Composable
private fun Face(person: Person, size: Float) {
    if (person.picture != null) {
        Image(person.picture, null, Modifier.size(pt(size)).clip(CircleShape), contentScale = ContentScale.Crop)
        return
    }
    Box(
        Modifier.size(pt(size)).background(Brush.verticalGradient(listOf(Color(0xFFA6ABB8), Color(0xFF7D828F))), CircleShape), contentAlignment = Alignment.Center
    ) {
        val letters = person.name.split(' ').filter { it.firstOrNull()?.isLetter() == true }.let { listOfNotNull(it.firstOrNull(), it.drop(1).lastOrNull()) }
        Text(letters.joinToString("") { it.take(1).uppercase() }.ifEmpty { "#" }, color = Color.White, fontSize = ptText(size * 0.4f), fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun PersonRow(person: Person, small: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = pt(13f), vertical = pt(9f)), verticalAlignment = Alignment.CenterVertically) {
        Face(person, 38f)
        Spacer(Modifier.width(pt(12f)))
        Column {
            Text(person.name, color = Color.White, fontSize = ptText(16f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(small, color = siriDim, fontSize = ptText(13.5f), maxLines = 1)
        }
    }
}

/** The seconds in which a call can still be stopped run out around the face. */
@Composable
private fun CallingCard(host: SiriFace, card: SiriCard.Calling) {
    val left = remember(card) { Animatable(1f) }
    LaunchedEffect(card) {
        left.animateTo(0f, tween((card.at - System.currentTimeMillis()).coerceIn(1L, SiriHost.CALL_WAIT).toInt(), easing = LinearEasing))
        host.callFrom(card)
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(pt(60f)).drawBehind {
                    val line = 3.dp.toPx()
                    val area = Size(size.width - line, size.height - line)
                    drawArc(Color.White.copy(alpha = 0.18f), -90f, 360f, false, Offset(line / 2f, line / 2f), area, style = Stroke(line))
                    drawArc(Green, -90f, 360f * left.value, false, Offset(line / 2f, line / 2f), area, style = Stroke(line, cap = StrokeCap.Round))
                },
                contentAlignment = Alignment.Center
            ) { Face(card.person, 49f) }
            Spacer(Modifier.width(pt(13f)))
            Column(Modifier.weight(1f)) {
                Text(card.person.name, color = Color.White, fontSize = ptText(18f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(card.person.kind, card.person.number).filter { it.isNotEmpty() }.distinct().joinToString(" · "), color = siriDim, fontSize = ptText(14f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Signs.Call, null, Modifier.size(pt(25f)), Green)
        }
    }
}

@Composable
private fun DraftCard(host: SiriFace, card: SiriCard.Draft) {
    var text by remember(card) { mutableStateOf(card.words) }
    Column(verticalArrangement = Arrangement.spacedBy(pt(11f))) {
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(pt(10f))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Face(card.person, 32f)
                    Spacer(Modifier.width(pt(9f)))
                    Text("To: ${card.person.name}", color = siriDim, fontSize = ptText(15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicTextField(
                    value = text, onValueChange = {
                        text = it
                        host.touch()
                    },
                    textStyle = TextStyle(fontFamily = Inter, color = Color.White, fontSize = ptText(17f), lineHeight = ptText(22f)), cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.fillMaxWidth().clip(cut(pt(18f))).background(if (card.whatsapp) Color(0xFF1F7A4D) else Blue)
                        .padding(horizontal = pt(14f), vertical = pt(10f)).semantics { contentDescription = "Message" }
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(pt(9f))) {
            CardButton("Cancel", false, Modifier.weight(1f)) { host.end() }
            CardButton(if (card.whatsapp) "Open WhatsApp" else "Open Messages", true, Modifier.weight(1.35f)) { host.send(card.person, text, card.whatsapp) }
        }
    }
}

@Composable
private fun CountdownCard(card: SiriCard.Countdown) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(card) {
        while (now < card.endsAt) {
            delay(untilNextSecond(System.currentTimeMillis(), card.endsAt, true))
            now = System.currentTimeMillis()
        }
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(pt(46f))) {
                val line = 3.5.dp.toPx()
                val area = Size(size.width - line, size.height - line)
                drawArc(Orange.copy(alpha = 0.25f), -90f, 360f, false, Offset(line / 2f, line / 2f), area, style = Stroke(line))
                val share = ((card.endsAt - now) / (card.seconds * 1000f)).coerceIn(0f, 1f)
                drawArc(Orange, -90f, 360f * share, false, Offset(line / 2f, line / 2f), area, style = Stroke(line, cap = StrokeCap.Round))
            }
            Spacer(Modifier.width(pt(14f)))
            Text("Timer", color = Orange, fontSize = ptText(16f), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(clock((card.endsAt - now + 999L).coerceAtLeast(0L)), color = Orange, fontSize = ptText(38f), fontWeight = FontWeight.Light, style = evenDigits, maxLines = 1)
        }
    }
}

@Composable
private fun LevelCard(card: SiriCard.Level) {
    val level = remember(card) { Animatable(0f) }
    LaunchedEffect(card) { level.animateTo(card.value.coerceIn(0f, 1f), iosFloat(0.5f, 0.9f)) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (card.brightness) Signs.Brightness6 else Signs.VolumeUp, null, Modifier.size(pt(24f)), Color.White)
            Spacer(Modifier.width(pt(13f)))
            Canvas(Modifier.weight(1f).height(pt(7f))) {
                val round = CornerRadius(size.height / 2f)
                drawRoundRect(Color.White.copy(alpha = 0.24f), cornerRadius = round)
                if (level.value > 0f) drawRoundRect(Color.White, size = Size(maxOf(size.height, size.width * level.value), size.height), cornerRadius = round)
            }
            Text(
                "${(card.value * 100).roundToInt()}%", color = Color.White, fontSize = ptText(16f), fontWeight = FontWeight.Medium, style = evenDigits,
                textAlign = TextAlign.End, modifier = Modifier.width(pt(54f))
            )
        }
    }
}

/** One of several to choose from, with a circle that is filled and ticked once it is chosen. */
@Composable
private fun PickRow(host: SiriFace, pick: Pick, onPick: () -> Unit) {
    val on = host.ticked(pick)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPick).semantics { selected = on }.padding(horizontal = pt(14f), vertical = pt(if (pick.detail.isEmpty()) 12f else 8f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(pt(22f)).then(if (on) Modifier.background(Blue, CircleShape) else Modifier.border(1.5.dp, Color.White.copy(alpha = 0.34f), CircleShape)),
            contentAlignment = Alignment.Center
        ) { if (on) Icon(Signs.Check, null, Modifier.size(pt(14f)), Color.White) }
        Spacer(Modifier.width(pt(12f)))
        Column(Modifier.weight(1f)) {
            Text(pick.title, color = Color.White, fontSize = ptText(17f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (pick.detail.isNotEmpty()) Text(pick.detail, color = siriDim, fontSize = ptText(14f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EventRow(event: DayEvent) {
    val zone = ZoneId.systemDefault()
    fun time(at: Long) = Instant.ofEpochMilli(at).atZone(zone).format(clockTime)
    Row(Modifier.fillMaxWidth().padding(horizontal = pt(14f), vertical = pt(10f)), verticalAlignment = Alignment.CenterVertically) {
        val color = if (event.color == 0) Color(0xFFFF453A) else Color(event.color).copy(alpha = 1f)
        Box(Modifier.size(pt(4f), pt(36f)).background(color, CircleShape))
        Spacer(Modifier.width(pt(11f)))
        Column(Modifier.weight(1f)) {
            Text(event.title, color = Color.White, fontSize = ptText(16f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val span = if (event.allDay) "All day" else if (event.end <= event.start) time(event.start) else "${time(event.start)} – ${time(event.end)}"
            Text(listOf(span, event.place).filter { it.isNotBlank() }.joinToString(" · "), color = siriDim, fontSize = ptText(14f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PageCard(card: SiriCard.Page) {
    Panel {
        Column {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(card.article.title, color = Color.White, fontSize = ptText(19f), lineHeight = ptText(23f), fontWeight = FontWeight.Bold)
                    if (card.article.about.isNotBlank()) Text(card.article.about, color = siriDim, fontSize = ptText(14f), lineHeight = ptText(18f))
                }
                if (card.picture != null) {
                    Spacer(Modifier.width(pt(12f)))
                    Image(card.picture, card.article.title, Modifier.size(pt(78f)).clip(cut(pt(15f))), contentScale = ContentScale.Crop)
                }
            }
            Spacer(Modifier.height(pt(9f)))
            Text(card.article.words, color = Color.White.copy(alpha = 0.86f), fontSize = ptText(15f), lineHeight = ptText(20f), maxLines = 9, overflow = TextOverflow.Ellipsis)
            Credit("Wikipedia · CC BY-SA")
        }
    }
}

@Composable
private fun WeatherCard(card: SiriCard.Weather) {
    val sky = card.sky
    val that = sky.days.getOrNull(card.day)
    // The colour of the sky at that hour, as the weather app paints its background.
    val tones = when {
        card.day == 0 && !sky.daylight -> listOf(Color(0xFF101B3F), Color(0xFF2C3A68))
        (if (card.day == 0) sky.code else that?.code ?: 0) in 0..2 -> listOf(Color(0xFF2F7FD6), Color(0xFF74B4EC))
        else -> listOf(Color(0xFF4C6079), Color(0xFF7F91A5))
    }
    Column(
        Modifier.fillMaxWidth().clip(cut(pt(26f))).background(Brush.verticalGradient(tones.map { it.copy(alpha = 0.92f) })).padding(pt(15f)),
        verticalArrangement = Arrangement.spacedBy(pt(12f))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(sky.place, color = Color.White, fontSize = ptText(17f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${if (card.day == 0) sky.now else that?.high ?: sky.now}°", color = Color.White, fontSize = ptText(50f), lineHeight = ptText(56f), fontWeight = FontWeight.Thin)
            }
            Column(horizontalAlignment = Alignment.End) {
                SkySign(if (card.day == 0) sky.code else that?.code ?: 0, card.day > 0 || sky.daylight, Modifier.size(pt(36f)))
                Spacer(Modifier.height(pt(5f)))
                Text(skyWords(if (card.day == 0) sky.code else that?.code ?: 0), color = Color.White, fontSize = ptText(14.5f), fontWeight = FontWeight.Medium)
                if (that != null) Text("H:${that.high}° L:${that.low}°", color = Color.White, fontSize = ptText(14.5f), fontWeight = FontWeight.Medium)
            }
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.35f)))
        val steps = if (card.day == 0) sky.hours.take(6) else sky.days.drop(card.day).take(6)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            steps.forEach { step ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(pt(4f))) {
                    Text(step.name, color = Color.White.copy(alpha = 0.85f), fontSize = ptText(12.5f), fontWeight = FontWeight.Medium, maxLines = 1)
                    SkySign(step.code, step.day, Modifier.size(pt(23f)))
                    Text(if (step.rain >= 20) "${step.rain}%" else "", color = Color(0xFF8FD8FF), fontSize = ptText(10.5f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text("${step.high}°", color = Color.White, fontSize = ptText(16f), fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
        }
        Text("Weather data by Open-Meteo.com", color = Color.White.copy(alpha = 0.55f), fontSize = ptText(11f))
    }
}

/** The weather as a small picture: a yellow sun or a pale moon, white clouds, blue rain. */
@Composable
internal fun SkySign(code: Int, day: Boolean, modifier: Modifier) {
    Canvas(modifier.semantics { contentDescription = skyWords(code) }) {
        val u = size.minDimension / 24f
        val sunny = Color(0xFFFFD60A)
        val pale = Color(0xFFF2F2F7)
        when (code) {
            0, 1 -> if (day) sun(Offset(12f * u, 12f * u), u, sunny) else moon(Offset(12f * u, 12f * u), 7.5f * u, pale)
            2 -> {
                if (day) sun(Offset(15.5f * u, 8.5f * u), u * 0.75f, sunny) else moon(Offset(16f * u, 8f * u), 5f * u, pale)
                cloud(Offset(10.5f * u, 15f * u), u * 0.88f, Color.White)
            }
            else -> {
                val wet = code in 51..67 || code in 80..82 || code in 95..99
                val snowy = code in 71..77 || code in 85..86
                cloud(Offset(12f * u, (if (wet || snowy) 9.5f else 12.5f) * u), u, Color.White)
                if (code in 95..99) {
                    drawLine(sunny, Offset(13f * u, 14.5f * u), Offset(10.5f * u, 18.5f * u), 1.7f * u, StrokeCap.Round)
                    drawLine(sunny, Offset(10.5f * u, 18.5f * u), Offset(13f * u, 18.5f * u), 1.7f * u, StrokeCap.Round)
                    drawLine(sunny, Offset(13f * u, 18.5f * u), Offset(11f * u, 22.5f * u), 1.7f * u, StrokeCap.Round)
                } else if (wet) {
                    listOf(7.5f, 12f, 16.5f).forEach { x ->
                        drawLine(Color(0xFF5AC8FA), Offset(x * u, 16.8f * u), Offset((x - 1.6f) * u, 21f * u), 1.6f * u, StrokeCap.Round)
                    }
                } else if (snowy) {
                    listOf(7f to 18f, 12f to 20.5f, 17f to 18f).forEach { (x, y) -> drawCircle(Color.White, 1.25f * u, Offset(x * u, y * u)) }
                } else if (code == 45 || code == 48) {
                    listOf(19f, 21.8f).forEach { y -> drawLine(Color.White.copy(alpha = 0.7f), Offset(5f * u, y * u), Offset(19f * u, y * u), 1.3f * u, StrokeCap.Round) }
                }
            }
        }
    }
}

private fun DrawScope.sun(at: Offset, u: Float, color: Color) {
    drawCircle(color, 4.6f * u, at)
    repeat(8) { turn ->
        val angle = turn * Math.PI.toFloat() / 4f
        val way = Offset(cos(angle), sin(angle))
        drawLine(color, at + way * (7f * u), at + way * (9.6f * u), 1.6f * u, StrokeCap.Round)
    }
}

/** A disc with a second one lifted out of it. */
private fun DrawScope.moon(at: Offset, radius: Float, color: Color) {
    val path = Path().apply { addOval(Rect(at.x - radius, at.y - radius, at.x + radius, at.y + radius)) }
    val bite = at + Offset(radius * 0.55f, -radius * 0.4f)
    val hole = Path().apply { addOval(Rect(bite.x - radius * 0.86f, bite.y - radius * 0.86f, bite.x + radius * 0.86f, bite.y + radius * 0.86f)) }
    val left = Path().apply { op(path, hole, PathOperation.Difference) }
    drawPath(left, color)
}

private fun DrawScope.cloud(at: Offset, u: Float, color: Color) {
    drawRoundRect(color, Offset(at.x - 8.5f * u, at.y - 0.6f * u), Size(17f * u, 6f * u), CornerRadius(3f * u))
    drawCircle(color, 4.6f * u, at + Offset(-1.6f * u, -1.4f * u))
    drawCircle(color, 3.3f * u, at + Offset(3.9f * u, 0.2f * u))
    drawCircle(color, 2.7f * u, at + Offset(-5.6f * u, 1.2f * u))
}
