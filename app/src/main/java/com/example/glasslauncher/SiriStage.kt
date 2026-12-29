package com.example.glasslauncher

import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Orange = Color(0xFFFF9F0A)
private val Green = Color(0xFF30D158)
private val Blue = Color(0xFF0A84FF)
private val dim = Color.White.copy(alpha = 0.62f)
private val block = Color.White.copy(alpha = 0.1f)
private val evenDigits = TextStyle(fontFeatureSettings = "tnum")
private val clockTime = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/** Where the body begins, in points from the top of the screen, and how far its light lies below its middle. */
private const val DROP_TOP = 3f
private const val LINE_DOWN = 7f

/** What to say while nothing has been said yet. */
private val examples = listOf(
    "Set a timer for 10 minutes", "Call Mom", "What's the weather tomorrow?", "WhatsApp Asha that I'm on my way",
    "Remind me to buy milk at 6", "What's 18 percent of 2,400?", "Who is Ada Lovelace?", "Open Camera"
)

/**
 * Siri on the screen, as iOS 27 shows it: the drop that pours out of the island at [islandTop], its light, and the
 * answer it opens into. [live] is the Home Screen under it, for the glass to bend, or null over other apps.
 */
@Composable
fun SiriStage(host: SiriHost, live: GraphicsLayer?, islandTop: Dp) {
    if (!host.shown) return
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val unit = with(density) { pt(1f).toPx() }
    val motion = remember { DropMotion(DROP_TOP, Ios.ISLAND_WIDTH) }
    val swing = remember { Swing() }
    val painter = remember { DropPainter() }
    val bent = if (live != null && painter.works) rememberGraphicsLayer() else null
    var tall by remember { mutableFloatStateOf(0f) }
    var frame by remember { mutableLongStateOf(0L) }
    // How far a finger has pulled the whole of it, in points.
    val lift = remember { Animatable(0f) }

    val carded = host.typing || host.reply != null
    val pose = when (host.phase) {
        SiriPhase.Off -> Pose.Gone
        SiriPhase.Thinking -> Pose.Thinking
        else -> if (carded && tall > 0f) Pose.Card(tall / unit, host.phase == SiriPhase.Listening) else if (carded) null else Pose.Drop
    }
    LaunchedEffect(pose) {
        if (pose == null) return@LaunchedEffect
        motion.take(pose)
        if (pose == Pose.Gone) {
            host.covering = false
            host.gone()
        }
    }
    LaunchedEffect(Unit) { snapshotFlow { motion.grown.value > 0.36f }.collect { host.covering = it } }
    LaunchedEffect(host.phase) {
        when (host.phase) {
            SiriPhase.Listening -> haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            SiriPhase.Answer, SiriPhase.Off -> haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            else -> Unit
        }
        if (host.phase == SiriPhase.Off) lift.animateTo(0f, tween(200))
    }
    // The clock of the light. It stands still, and costs nothing, while an answer is only being read.
    val alight = host.phase == SiriPhase.Listening || host.phase == SiriPhase.Thinking
    LaunchedEffect(alight) {
        swing.rest()
        while (alight || motion.busy) withFrameNanos {
            swing.tick(it, host.loud)
            frame = it
        }
    }
    BackHandler { host.end() }

    Box(Modifier.fillMaxSize()) {
        // Everything else on the screen puts Siri away.
        Box(Modifier.fillMaxSize().pointerInput(host) { detectTapGestures { host.end() } })

        val cover = if (live != null && bent != null) 0.74f else 0.93f
        val bright = if (live != null) LauncherState.light else 0.5f
        val hasIsland = LauncherState.prefs.showIsland
        Box(
            Modifier.fillMaxSize().drawBehind {
                // Read so that this is drawn again with every tick.
                if (frame < 0L) return@drawBehind
                val u = unit
                val grown = motion.grown.value.coerceIn(0f, 1f)
                val melt = ((grown - 0.35f) / 0.55f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
                val pillTall = (if (hasIsland) 34.dp else 24.dp).toPx()
                val pillWide = (if (hasIsland) 116.dp else 24.dp).toPx()
                // The island itself dissolves into the drop once the drop is large enough to hold it.
                val wide = pillWide - (pillWide * 0.43f) * melt
                val high = pillTall * (1f - 0.3f * melt)
                val from = islandTop.toPx() + (if (hasIsland) 0f else 5.dp.toPx()) + 8.dp.toPx() * melt
                val swell = 1f + (0.03f * swing.level + 0.006f * sin(swing.time * 2.4f)) * motion.wake.value * (1f - motion.spread.value.coerceIn(0f, 1f))
                val pulled = lift.value * u
                val middle = Offset(size.width / 2f, motion.middle.value * u + pulled)
                val reach = Size((motion.wide.value * swell).coerceAtLeast(6f) * u, (motion.tall.value * swell).coerceAtLeast(6f) * u)
                val spread = motion.spread.value.coerceIn(0f, 1f)
                // Hidden in the island the drop does not show at all. The first of it pulls a neck out behind it.
                val out = ((middle.y + reach.height - pulled - from - high) / (10f * u) + 0.4f).coerceIn(0f, 1f)
                val inDrop = middle.y + LINE_DOWN * u
                val inCard = middle.y + reach.height - 27f * u
                val look = DropLook(
                    island = Rect(size.width / 2f - wide / 2f, from + pulled, size.width / 2f + wide / 2f, from + pulled + high),
                    middle = middle, reach = reach, corner = Ios.ISLAND_CORNER * u, neck = (30f - 29f * grown) * out * u, spread = spread, grown = grown,
                    unit = u, strands = swing.strands, turns = swing.turns, line = inDrop + (inCard - inDrop) * spread,
                    wake = motion.wake.value.coerceIn(0f, 1f), think = motion.think.value.coerceIn(0f, 1f), time = swing.time, cover = cover, bright = bright
                )
                val bottom = minOf(size.height, maxOf(middle.y + reach.height, from + high) + 14f * u).coerceAtLeast(1f)
                if (live != null && bent != null) {
                    bent.record(IntSize(ceil(size.width).toInt().coerceAtLeast(1), ceil(bottom).toInt())) { drawLayer(live) }
                    bent.renderEffect = painter.effect(look)
                    drawLayer(bent)
                } else {
                    val glass = painter.brush(look)
                    if (glass != null) drawRect(glass, size = Size(size.width, bottom)) else with(painter) { plain(look) }
                }
            }
        )

        // The words on the card. They are laid out at full size from the start and come into focus as the body opens.
        if (carded) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, ((DROP_TOP + lift.value) * unit).roundToInt()) }
                    .width(pt(Ios.ISLAND_WIDTH))
                    .graphicsLayer {
                        val clear = ((motion.spread.value - 0.45f) / 0.5f).coerceIn(0f, 1f)
                        alpha = clear
                        val soft = (1f - clear) * 9.dp.toPx()
                        renderEffect = if (soft > 0.5f) BlurEffect(soft, soft, TileMode.Decal) else null
                    }
                    .drawWithContent {
                        val half = motion.wide.value * unit
                        val end = (motion.middle.value + motion.tall.value - DROP_TOP) * unit
                        clipRect(size.width / 2f - half, 0f, size.width / 2f + half, end.coerceAtLeast(1f)) { this@drawWithContent.drawContent() }
                    }
                    .onSizeChanged { tall = it.height.toFloat() }
                    .pull(host, lift, unit, scope)
            ) {
                CardBody(host)
                // Beside the camera, where the island keeps its small signs: ask something else.
                if (host.phase == SiriPhase.Answer && host.reply != null) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(top = pt(8f), end = pt(17f)).size(pt(32f)).clip(CircleShape)
                            .clickable { host.listen() }.semantics { contentDescription = "Ask something else" },
                        contentAlignment = Alignment.Center
                    ) { SiriOrb(pt(22f)) }
                }
            }
            // The handle rides on the lower edge of the body, wherever that is on its way to.
            Box(
                Modifier.align(Alignment.TopCenter)
                    .offset { IntOffset(0, ((motion.middle.value + motion.tall.value + lift.value - 14f) * unit).roundToInt()) }
                    .graphicsLayer { alpha = ((motion.spread.value - 0.6f) / 0.4f).coerceIn(0f, 1f) }
                    .size(pt(36f), pt(5f)).background(Color.White.copy(alpha = 0.28f), CircleShape)
            )
        } else {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, ((DROP_TOP + lift.value) * unit).roundToInt()) }
                    .size(pt(DropMotion.WIDE * 2f), pt(DropMotion.TALL * 2f))
                    .pointerInput(host) { detectTapGestures { host.tap() } }
                    .pull(host, lift, unit, scope)
                    .semantics { contentDescription = if (host.phase == SiriPhase.Listening) "Siri is listening. Tap when you are done" else "Siri" }
            )
        }
        Heard(host, motion, unit)
    }
}

/** Up puts Siri away, down opens the field for typing. The body follows the finger a little of the way. */
private fun Modifier.pull(host: SiriHost, lift: Animatable<Float, AnimationVector1D>, unit: Float, scope: CoroutineScope): Modifier =
    pointerInput(host) {
        var total = 0f
        detectVerticalDragGestures(
            onDragStart = {
                total = 0f
                host.touch()
            },
            onDragCancel = { scope.launch { lift.animateTo(0f, iosFloat(0.35f, 0.8f)) } },
            onDragEnd = {
                val points = total / unit
                if (points < -34f) host.end() else {
                    if (points > 40f) host.type()
                    scope.launch { lift.animateTo(0f, iosFloat(0.35f, 0.8f)) }
                }
            }
        ) { change, amount ->
            change.consume()
            total += amount
            scope.launch { lift.snapTo(if (total < 0f) total / unit * 0.6f else rubber(total / unit, 120f)) }
        }
    }

/** What Siri is hearing, just below the body, as it is being said. Before that, something that could be said. */
@Composable
private fun Heard(host: SiriHost, motion: DropMotion, unit: Float) {
    var hint by remember { mutableStateOf("") }
    val waiting = host.phase == SiriPhase.Listening && host.words.isEmpty() && host.reply == null
    LaunchedEffect(waiting) {
        hint = ""
        if (waiting) {
            delay(1500L)
            hint = examples.random()
        }
    }
    val text = if (host.phase != SiriPhase.Listening) "" else host.words.ifEmpty { hint }
    var kept by remember { mutableStateOf("") }
    if (text.isNotEmpty() && kept != text) kept = text
    Box(
        Modifier.fillMaxWidth().offset { IntOffset(0, ((motion.middle.value + motion.tall.value + 11f) * unit).roundToInt()) },
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            text.isNotEmpty(), enter = fadeIn(tween(180)) + scaleIn(iosFloat(0.36f, 0.78f), 0.8f), exit = fadeOut(tween(140)) + scaleOut(tween(160), 0.9f)
        ) {
            val said = host.words.isNotEmpty()
            Box(
                Modifier.widthIn(max = pt(330f)).clip(ContinuousShape(pt(21f))).background(Color.Black.copy(alpha = 0.62f))
                    .rim(ContinuousShape(pt(21f))).padding(horizontal = pt(16f), vertical = pt(10f))
            ) {
                Text(
                    if (said || host.phase != SiriPhase.Listening) kept else "Try “$kept”",
                    color = if (said) Color.White else dim, fontSize = ptText(16f), lineHeight = ptText(20.5f),
                    fontWeight = if (said) FontWeight.Medium else FontWeight.Normal, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CardBody(host: SiriHost) {
    val reply = host.reply
    val screen = LocalConfiguration.current.screenHeightDp.dp
    Column(
        Modifier.fillMaxWidth().pointerInput(host) { detectTapGestures { host.touch() } }
            .padding(start = pt(19f), end = pt(19f), top = pt(47f), bottom = pt(9f))
    ) {
        if (reply != null) {
            if (LauncherState.prefs.siriRequest && host.asked.isNotEmpty()) {
                Text(host.asked, color = dim, fontSize = ptText(14f), lineHeight = ptText(18f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(pt(4f)))
            }
            Text(
                reply.say, color = Color.White, fontSize = ptText(if (reply.say.length > 130) 17f else 20f),
                lineHeight = ptText(if (reply.say.length > 130) 22f else 25f), fontWeight = FontWeight.SemiBold
            )
            reply.card?.let { card ->
                Spacer(Modifier.height(pt(13f)))
                // As tall as Apple lets an app's own part of the card be.
                // Only what does not fit scrolls, so that a pull on anything else reaches the card itself.
                val scroll = rememberScrollState()
                Box(
                    Modifier.fillMaxWidth().heightIn(max = minOf(pt(400f), screen * 0.5f))
                        .verticalScroll(scroll, enabled = scroll.maxValue in 1 until Int.MAX_VALUE)
                ) { CardView(host, card) }
            }
            if (host.stalled) {
                Spacer(Modifier.height(pt(13f)))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(pt(9f))) {
                    CardButton("Type", false, Modifier.weight(1f)) { host.type() }
                    CardButton("Speak", true, Modifier.weight(1f)) { host.again() }
                }
            }
            if (reply.buttons.isNotEmpty()) {
                Spacer(Modifier.height(pt(13f)))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(pt(9f))) {
                    reply.buttons.forEach { button -> CardButton(button.label, button.main, Modifier.weight(1f), button.act) }
                }
            }
        }
        // The room for this is there at once, and the body springs open over it.
        AnimatedVisibility(host.typing, enter = fadeIn(tween(240)), exit = fadeOut(tween(120))) {
            Column {
                if (reply != null) Spacer(Modifier.height(pt(13f)))
                AskField(host)
            }
        }
        // Room for the light while Siri listens for the rest of a request.
        if (host.phase == SiriPhase.Listening) Spacer(Modifier.height(pt(44f)))
        Spacer(Modifier.height(pt(14f)))
    }
}

/** "Search or Ask": type a request, or the name of an app. */
@Composable
private fun AskField(host: SiriHost) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // The keyboard comes once the card has nearly opened, so that the two do not fight over the frames.
        delay(260L)
        runCatching { focus.requestFocus() }
    }
    val query = text.trim()
    val matches = if (query.isEmpty()) emptyList() else {
        homeApps(LauncherState.apps, false).filter { app -> app.label.split(' ').any { it.startsWith(query, true) } || app.label.startsWith(query, true) }.take(4)
    }
    fun send() {
        if (query.isNotEmpty()) {
            text = ""
            host.submit(query, typed = true)
        }
    }
    Column {
        Row(
            Modifier.fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).padding(start = pt(15f), end = pt(6f), top = pt(6f), bottom = pt(6f)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = text, onValueChange = {
                    text = it
                    host.touch()
                },
                singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = ptText(17f)), cursorBrush = siriBrush(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Search or Ask" },
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) Text("Search or Ask", color = dim, fontSize = ptText(17f), maxLines = 1)
                        field()
                    }
                }
            )
            Spacer(Modifier.width(pt(8f)))
            RoundKey(if (query.isEmpty()) Icons.Rounded.Mic else Icons.Rounded.ArrowUpward, if (query.isEmpty()) "Speak" else "Ask Siri", query.isNotEmpty()) {
                if (query.isEmpty()) host.listen() else send()
            }
        }
        if (matches.isNotEmpty()) {
            Spacer(Modifier.height(pt(14f)))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(pt(12f))) {
                repeat(4) { at ->
                    val app = matches.getOrNull(at)
                    if (app == null) Spacer(Modifier.weight(1f)) else Column(
                        Modifier.weight(1f).clickable { host.start(app) }, horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(app.icon, app.label, Modifier.size(pt(54f)))
                        Spacer(Modifier.height(pt(5f)))
                        Text(app.label, color = Color.White, fontSize = ptText(11.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else if (host.reply == null) {
            Spacer(Modifier.height(pt(12f)))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(pt(8f))) {
                examples.forEach { line -> Pill(line) { host.submit(line, typed = true) } }
            }
        }
    }
}

@Composable
private fun RoundKey(icon: ImageVector, label: String, main: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(pt(32f)).clip(CircleShape).background(if (main) Color.White else Color.White.copy(alpha = 0.16f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, Modifier.size(pt(19f)), if (main) Color.Black else Color.White) }
}

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    Text(
        text, color = Color.White.copy(alpha = 0.9f), fontSize = ptText(14f), maxLines = 1,
        modifier = Modifier.clip(CircleShape).background(block).clickable(onClick = onClick).padding(horizontal = pt(13f), vertical = pt(8f))
    )
}

@Composable
private fun CardButton(label: String, main: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(CircleShape).background(if (main) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.16f)).clickable(onClick = onClick)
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
    Box(modifier.fillMaxWidth().clip(ContinuousShape(pt(22f))).background(block).padding(pt(14f))) { content() }
}

@Composable
private fun CardView(host: SiriHost, card: SiriCard) {
    val context = LocalContext.current
    when (card) {
        is SiriCard.Fact -> Panel {
            Column {
                Text(card.small, color = dim, fontSize = ptText(15f), maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                Sign(Icons.Rounded.Alarm, Orange)
                Spacer(Modifier.width(pt(13f)))
                Column {
                    Text(card.time, color = Color.White, fontSize = ptText(32f), lineHeight = ptText(37f), fontWeight = FontWeight.Light, style = evenDigits)
                    Text(card.small, color = dim, fontSize = ptText(14f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        is SiriCard.Agenda -> Rows(card.events.size) { at -> EventRow(card.events[at]) }
        is SiriCard.Helpers -> Rows(card.apps.size + 1) { at ->
            val app = card.apps.getOrNull(at)
            if (app != null) ItemRow(app.icon, "Ask ${app.label}", "", "") { host.help(card.question, app) } else {
                Row(
                    Modifier.fillMaxWidth().clickable { host.search(card.question) }.padding(horizontal = pt(13f), vertical = pt(10f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Sign(Icons.Rounded.Search, Blue, 36f)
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
                        Text(now.artist, color = dim, fontSize = ptText(15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                MediaControls(audio, now.playing, pt(34f))
            }
        }
        SiriCard.Examples -> Rows(examples.size) { at ->
            Text(
                examples[at], color = Color.White, fontSize = ptText(16f),
                modifier = Modifier.fillMaxWidth().clickable { host.submit(examples[at], typed = true) }.padding(horizontal = pt(15f), vertical = pt(11.5f))
            )
        }
    }
}

/** Rows on one panel, with a hairline between them. */
@Composable
private fun Rows(count: Int, row: @Composable (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(ContinuousShape(pt(22f))).background(block)) {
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
            Image(picture, null, Modifier.size(pt(36f)).clip(ContinuousShape(pt(8.5f))), contentScale = ContentScale.Crop)
            Spacer(Modifier.width(pt(12f)))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = ptText(16f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (text.isNotBlank()) Text(text, color = dim, fontSize = ptText(14f), lineHeight = ptText(18f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (aside.isNotEmpty()) Text(aside, color = dim, fontSize = ptText(12.5f), maxLines = 1, modifier = Modifier.padding(start = pt(8f)))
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
            Text(small, color = dim, fontSize = ptText(13.5f), maxLines = 1)
        }
    }
}

/** The seconds in which a call can still be stopped run out around the face. */
@Composable
private fun CallingCard(host: SiriHost, card: SiriCard.Calling) {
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
                Text(listOf(card.person.kind, card.person.number).filter { it.isNotEmpty() }.distinct().joinToString(" · "), color = dim, fontSize = ptText(14f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.Call, null, Modifier.size(pt(25f)), Green)
        }
    }
}

@Composable
private fun DraftCard(host: SiriHost, card: SiriCard.Draft) {
    var text by remember(card) { mutableStateOf(card.words) }
    Column(verticalArrangement = Arrangement.spacedBy(pt(11f))) {
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(pt(10f))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Face(card.person, 32f)
                    Spacer(Modifier.width(pt(9f)))
                    Text("To: ${card.person.name}", color = dim, fontSize = ptText(15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicTextField(
                    value = text, onValueChange = {
                        text = it
                        host.touch()
                    },
                    textStyle = TextStyle(color = Color.White, fontSize = ptText(17f), lineHeight = ptText(22f)), cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.fillMaxWidth().clip(ContinuousShape(pt(18f))).background(if (card.whatsapp) Color(0xFF1F7A4D) else Blue)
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
            Icon(if (card.brightness) Icons.Rounded.Brightness6 else Icons.Rounded.VolumeUp, null, Modifier.size(pt(24f)), Color.White)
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
            Text(listOf(span, event.place).filter { it.isNotBlank() }.joinToString(" · "), color = dim, fontSize = ptText(14f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    if (card.article.about.isNotBlank()) Text(card.article.about, color = dim, fontSize = ptText(14f), lineHeight = ptText(18f))
                }
                if (card.picture != null) {
                    Spacer(Modifier.width(pt(12f)))
                    Image(card.picture, card.article.title, Modifier.size(pt(78f)).clip(ContinuousShape(pt(15f))), contentScale = ContentScale.Crop)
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
        Modifier.fillMaxWidth().clip(ContinuousShape(pt(22f))).background(Brush.verticalGradient(tones.map { it.copy(alpha = 0.92f) })).padding(pt(15f)),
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
private fun SkySign(code: Int, day: Boolean, modifier: Modifier) {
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
