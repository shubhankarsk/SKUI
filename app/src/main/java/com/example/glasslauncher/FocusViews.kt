package com.example.glasslauncher

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.coroutines.delay

/** The symbols a Focus may have, by the names they are saved under. */
internal object FocusSigns {
    val names = listOf("moon", "person", "badge", "bed", "car", "weights", "game", "blossom", "book", "star", "heart", "home", "music", "camera", "bell", "sun")

    /** The symbol, and how large it is drawn for a round of 1. */
    fun of(name: String): Pair<ImageVector, Float> = when (name) {
        "person" -> PanelSigns.person to 1f
        "badge" -> PanelSigns.badge to 0.86f
        "bed" -> PanelSigns.bed to 0.78f
        "car" -> PanelSigns.car to 1f
        "weights" -> PanelSigns.weights to 1f
        "game" -> PanelSigns.game to 0.96f
        "blossom" -> PanelSigns.blossom to 1f
        "book" -> PanelSigns.book to 0.98f
        "star" -> Signs.Star to 0.56f
        "heart" -> Signs.Favorite to 0.54f
        "home" -> Signs.Home to 0.54f
        "music" -> PanelSigns.notes to 0.54f
        "camera" -> PanelSigns.camera to 1f
        "bell" -> PanelSigns.bell to 1f
        "sun" -> PanelSigns.sun to 1.4f
        else -> PanelSigns.moon to 1.2f
    }
}

/** The symbol of a Focus for a round that is [round] across. */
@Composable
internal fun FocusSign(name: String, round: Dp, tint: Color, modifier: Modifier = Modifier) {
    val (sign, share) = FocusSigns.of(name)
    Box(modifier.size(round), contentAlignment = Alignment.Center) { Icon(sign, null, Modifier.requiredSize(round * share), tint) }
}

/** The same alone, where there is no round: in the status bar and in lines of text. [size] is how high it is seen. */
@Composable
internal fun FocusMark(name: String, size: Dp, tint: Color, modifier: Modifier = Modifier) {
    val (sign, share) = FocusSigns.of(name)
    Box(modifier.size(size), contentAlignment = Alignment.Center) { Icon(sign, null, Modifier.requiredSize(size * 2.05f * share), tint) }
}

// ---- Control Center ----

/** The module while a Focus is on: its sign in white, which ends it, and its name, which leads to the others. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ActiveFocus(focus: Focus, cell: Dp, onEnd: () -> Unit, onMore: () -> Unit) {
    val round = pt(41.5f)
    val inset = (cell - round) / 2
    val words = Focuses.words(LocalContext.current)
    Row(
        Modifier.fillMaxSize().combinedClickable(onLongClick = onMore, onClick = onMore).semantics { contentDescription = "${focus.name}, $words" }.padding(start = inset, end = pt(8f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(round).clip(CircleShape).background(Color.White).combinedClickable(remember { MutableInteractionSource() }, indication = null, onLongClick = onMore, onClick = onEnd)
                .semantics { contentDescription = "Turn off ${focus.name}" }
        ) { FocusSign(focus.sign, round, Color(focus.tint)) }
        Spacer(Modifier.width(pt(8f)))
        Column {
            Text(focus.name, color = Color.White, fontSize = ptText(14.5f), lineHeight = ptText(17f), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(words, color = Color.White.copy(alpha = 0.65f), fontSize = ptText(12f), lineHeight = ptText(14.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private const val ROW_HIGH = 58f
private const val END_HIGH = 43f
private const val GAP = 8f
private const val EDGE = 14f

/** How tall the card has to be, in points, for [count] Focuses, with the ends of one of them [open]. */
internal fun focusTall(count: Int, open: Boolean, hint: Boolean): Float =
    EDGE * 2 + count * (ROW_HIGH + GAP) + (if (open) 3 * END_HIGH + 4f else 0f) + 50f + if (hint) 62f else 0f

/**
 * Every Focus under the other, as iOS lists them: a touch switches one on and the one before it off, or off if it was on. The three dots open until when it may stay on.
 * [open] is the one whose dots have been touched.
 */
@Composable
internal fun FocusList(open: String?, onOpen: (String?) -> Unit, onSettings: (String?) -> Unit, onAccess: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val on = Focuses.now
    val allowed = rememberFocusAccess()
    Column(modifier.verticalScroll(rememberScrollState(), flingBehavior = iosFling()).padding(pt(EDGE)), verticalArrangement = Arrangement.spacedBy(pt(GAP))) {
        Focuses.all.forEach { focus ->
            FocusRow(
                focus, on?.id == focus.id, open == focus.id,
                onTap = { if (on?.id == focus.id) Focuses.end(context) else Focuses.begin(focus.id) },
                onDots = { onOpen(if (open == focus.id) null else focus.id) }, onEnd = {
                    Focuses.begin(focus.id, it)
                    onOpen(null)
                }, onSettings = { onSettings(focus.id) }
            )
        }
        Row(
            Modifier.fillMaxWidth().height(pt(42f)).clip(CircleShape).clickable { onSettings(null) }.semantics { contentDescription = "New Focus" }, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(Modifier.size(pt(28f)).background(Color.White.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) { Icon(Signs.Add, null, Modifier.size(pt(17f)), Color.White) }
            Spacer(Modifier.width(pt(9f)))
            Text("New Focus", color = Color.White, fontSize = ptText(15.5f), fontWeight = FontWeight.Medium)
        }
        if (!allowed) Text(
            "For its own people and apps, each Focus needs Do Not Disturb Access. Until then all of them are plain Do Not Disturb. Allow…", color = Color.White.copy(alpha = 0.72f),
            fontSize = ptText(12.5f), lineHeight = ptText(16f), maxLines = 3, modifier = Modifier.fillMaxWidth().height(pt(54f)).clickable(onClick = onAccess).padding(horizontal = pt(8f))
        )
    }
}

@Composable
private fun FocusRow(focus: Focus, on: Boolean, open: Boolean, onTap: () -> Unit, onDots: () -> Unit, onEnd: (Long) -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val plate by animateColorAsState(if (on) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.13f), tween(if (on) 130 else 220), label = "plate")
    val ink = if (on) Color.Black else Color.White
    val round = pt(38f)
    Column(Modifier.fillMaxWidth().clip(cut(pt(ROW_HIGH / 2f))).background(plate)) {
        Row(
            Modifier.fillMaxWidth().height(pt(ROW_HIGH)).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap)
                .semantics { contentDescription = "${focus.name}, ${if (on) "on" else "off"}" }.padding(start = pt(10f), end = pt(8f)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(round).background(if (on) Color(focus.tint) else Color.White.copy(alpha = 0.16f), CircleShape)) { FocusSign(focus.sign, round, Color.White) }
            Spacer(Modifier.width(pt(11f)))
            Column(Modifier.weight(1f)) {
                Text(focus.name, color = ink, fontSize = ptText(16f), lineHeight = ptText(19f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (on) Text(Focuses.words(context), color = ink.copy(alpha = 0.6f), fontSize = ptText(12.5f), lineHeight = ptText(15f), maxLines = 1)
            }
            Box(
                Modifier.size(pt(40f)).clip(CircleShape).clickable(onClick = onDots).semantics { contentDescription = "Until when, ${focus.name}" }, contentAlignment = Alignment.Center
            ) { Box(Modifier.size(pt(28f)).background(ink.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) { Icon(Signs.MoreHoriz, null, Modifier.size(pt(19f)), ink) } }
        }
        if (open) {
            val ends = remember(focus.id) { focusEnds(LocalDateTime.now()).map { it.first to it.second.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() } }
            ends.forEach { (words, end) -> EndRow(words, ink, on && abs(Focuses.until - end) < 60_000L) { onEnd(end) } }
            EndRow("Settings", ink, false, onSettings)
            Spacer(Modifier.height(pt(4f)))
        }
    }
}

@Composable
private fun EndRow(words: String, ink: Color, chosen: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(start = pt(59f), end = pt(14f)).height(pt(0.5f)).background(ink.copy(alpha = 0.16f)))
    Row(
        Modifier.fillMaxWidth().height(pt(END_HIGH - 0.5f)).clickable(onClick = onClick).padding(start = pt(59f), end = pt(16f)), verticalAlignment = Alignment.CenterVertically
    ) {
        Text(words, color = ink, fontSize = ptText(15f), maxLines = 1, modifier = Modifier.weight(1f))
        if (chosen) Icon(Signs.Check, "Chosen", Modifier.size(pt(17f)), ink)
    }
}

/** Whether each Focus may have people of its own. Looked up again now and then, for it changes on a page of Android's. */
@Composable
internal fun rememberFocusAccess(): Boolean {
    val context = LocalContext.current
    val allowed by produceState(Focuses.allowed(context)) {
        while (!value) {
            delay(1000L)
            value = Focuses.allowed(context)
        }
    }
    return allowed
}

// ---- The lock screen ----

/** The Focus that is on, at the foot of the lock screen between the two buttons. A touch leads to the others. */
@Composable
internal fun FocusChip(modifier: Modifier = Modifier, onTap: () -> Unit) {
    val focus = Focuses.now ?: return
    Row(
        modifier.padding(bottom = pt(Ios.CORNER_UP - 15f)).clip(CircleShape).clickable(onClick = onTap).semantics { contentDescription = "Focus, ${focus.name}" }
            .padding(horizontal = pt(12f)).height(pt(30f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FocusMark(focus.sign, pt(14f), Color.White)
        Spacer(Modifier.width(pt(6f)))
        Text(focus.name, color = Color.White, fontSize = ptText(14f), lineHeight = ptText(17f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The list of Focuses on a sheet, over the lock screen and over Notification Center. [onPage] is given what leads to a page in Settings. */
@Composable
internal fun FocusSheet(shown: Boolean, onClose: () -> Unit, onPage: (Context.() -> Unit) -> Unit) {
    var open by remember { mutableStateOf<String?>(null) }
    Sheet(shown, {
        open = null
        onClose()
    }) {
        SheetCard("Focus", onClose, high = 0.62f) {
            FocusList(open, { open = it }, onSettings = { id -> onPage { openFocus(id) } }, onAccess = { onPage { openFocusAccess() } })
        }
    }
}
