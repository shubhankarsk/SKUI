package com.example.glasslauncher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where the drop begins, in points from the top of the screen, and how far its light lies below its middle. */
private const val DROP_TOP = 3f
private const val LINE_DOWN = 7f

/** What the body holds just now. */
private enum class Holds { Nothing, Voice, Dots, Field, Card, Talk }

/**
 * Siri on the screen, as iOS 27 shows it: the drop that pours out of the island at [islandTop], the black capsule it
 * thinks in, the card it answers on, the field of "Search or Ask", and the whole conversation when the card is pulled
 * open. [live] is the Home Screen under it, for the glass to bend, or null over other apps.
 */
@Composable
fun SiriStage(host: SiriFace, live: GraphicsLayer?, islandTop: Dp) {
    if (!host.shown) return
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val unit = with(density) { pt(1f).toPx() }
    val rise = with(density) { islandTop.toPx() } / unit
    val motion = remember(rise) { DropMotion(DROP_TOP, rise, Ios.ISLAND_WIDTH) }
    val swing = remember { Swing() }
    val painter = remember { DropPainter() }
    val asking = remember { Asking() }
    val bent = if (live != null && painter.works) rememberGraphicsLayer() else null
    var screen by remember { mutableFloatStateOf(0f) }
    // How tall the field and the card want to be, in pixels.
    var fieldTall by remember { mutableFloatStateOf(0f) }
    var cardTall by remember { mutableFloatStateOf(0f) }
    var frame by remember { mutableLongStateOf(0L) }
    // How far a finger has pushed the whole of it up, or pulled its lower edge down, in points.
    val lift = remember { Animatable(0f) }
    val stretch = remember { Animatable(0f) }
    // A finger resting on the drop.
    val poke = remember { Animatable(0f) }
    // The light under an answer: bright while it is read out, a glimmer while it is only being read.
    val beam = remember { Animatable(0f) }

    val holds = when {
        host.phase == SiriPhase.Off -> Holds.Nothing
        host.full -> Holds.Talk
        host.phase == SiriPhase.Thinking -> Holds.Dots
        host.typing -> Holds.Field
        host.reply != null -> Holds.Card
        else -> Holds.Voice
    }
    val pose = when (holds) {
        Holds.Nothing -> Pose.Gone
        Holds.Talk -> if (screen > 0f) Pose.Full(screen / unit) else null
        Holds.Dots -> Pose.Thinking
        // Its foot is glass, but only as far up as there are no words on it.
        Holds.Field -> if (fieldTall > 0f) Pose.Card(fieldTall / unit, minOf(fieldTall / unit * 0.24f, 26f), field = true) else null
        Holds.Card -> if (cardTall > 0f) (cardTall / unit).let { Pose.Card(it, minOf(it * 0.4f, 46f), host.phase == SiriPhase.Listening) } else null
        Holds.Voice -> Pose.Drop
    }
    LaunchedEffect(pose) {
        if (pose == null) return@LaunchedEffect
        motion.take(pose)
        if (pose == Pose.Gone) {
            host.covering = false
            host.gone()
        }
    }
    LaunchedEffect(motion) { snapshotFlow { motion.grown.value > 0.36f }.collect { host.covering = it } }
    LaunchedEffect(holds == Holds.Field) { if (holds == Holds.Field) asking.clear() }
    LaunchedEffect(host.phase) {
        when (host.phase) {
            SiriPhase.Listening -> haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            SiriPhase.Answer, SiriPhase.Off -> haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            else -> Unit
        }
        if (host.phase == SiriPhase.Off) lift.animateTo(0f, tween(200))
    }
    // The clock of the light. It stands still, and costs nothing, while an answer is only being read.
    val speaks = host.speaking && holds == Holds.Card
    val alight = host.phase == SiriPhase.Listening || speaks
    LaunchedEffect(alight, speaks) {
        swing.rest()
        // Once Siri has said it all the light still has to come down.
        while (alight || motion.busy || beam.value > 0.42f) withFrameNanos {
            swing.tick(it, if (speaks) host.voiced() else host.loud)
            frame = it
        }
    }
    val shines = when {
        speaks -> 1f
        holds == Holds.Card && host.phase != SiriPhase.Listening -> 0.4f
        else -> 0f
    }
    LaunchedEffect(shines) { beam.animateTo(shines, tween(if (shines > beam.value) 380 else if (shines > 0f) 600 else 180)) }
    BackHandler { if (host.full && host.reply != null) host.fold() else host.end() }
    LeaveWithKeyboard(holds == Holds.Field && asking.text.isBlank()) { host.end() }

    Box(Modifier.fillMaxSize().onSizeChanged { screen = it.height.toFloat() }) {
        // Everything else on the screen puts Siri away.
        Box(Modifier.fillMaxSize().pointerInput(host) { detectTapGestures { host.end() } })

        // What another app shows is not known. Shaded for a bright one the glass keeps its outline there, and on a dark one that does not show.
        val bright = if (live != null) LauncherState.light else 1f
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
                val alive = motion.wake.value * (1f - motion.spread.value.coerceIn(0f, 1f))
                val breath = 0.006f * sin(swing.time * 2.4f)
                // The voice pushes it wider first and then taller, and a finger makes it swell towards itself.
                val swellWide = 1f + (0.085f * swing.body + breath + 0.045f * poke.value) * alive
                val swellTall = 1f + (0.05f * swing.level + 0.03f * swing.body - breath + 0.045f * poke.value) * alive
                val pushed = lift.value * u
                val pulled = stretch.value * u / 2f
                val middle = Offset(size.width / 2f, motion.middle.value * u + pushed + pulled)
                val reach = Size((motion.wide.value * swellWide).coerceAtLeast(6f) * u, ((motion.tall.value * swellTall).coerceAtLeast(6f) * u + pulled).coerceAtLeast(6f * u))
                val spread = motion.spread.value.coerceIn(0f, 1f)
                // Hidden in the island the drop does not show at all. The first of it pulls a neck out behind it.
                val out = ((middle.y + reach.height - pushed - from - high) / (10f * u) + 0.4f).coerceIn(0f, 1f)
                val inDrop = middle.y + LINE_DOWN * u
                val inCard = middle.y + reach.height - 27f * u
                val look = DropLook(
                    island = Rect(size.width / 2f - wide / 2f, from + pushed, size.width / 2f + wide / 2f, from + pushed + high),
                    middle = middle, reach = reach, corner = motion.corner.value * u, neck = (30f - 29f * grown) * out * u, spread = spread, grown = grown,
                    unit = u, strands = swing.strands, turns = swing.turns, line = inDrop + (inCard - inDrop) * spread,
                    wake = motion.wake.value.coerceIn(0f, 1f), foot = motion.foot.value.coerceAtLeast(0f), glow = (stretch.value / 70f).coerceIn(0f, 1f),
                    time = swing.time + stretch.value / 90f, bright = bright, beam = beam.value
                )
                val bottom = minOf(size.height, maxOf(middle.y + reach.height, from + high) + 46f * u).coerceAtLeast(1f)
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

        /** Nothing on the body ever shows past its edge, wherever that is on its way to. */
        val within = Modifier.drawWithContent {
            val half = motion.wide.value * unit
            val end = (motion.end + stretch.value - rise) * unit
            clipRect(size.width / 2f - half, 0f, size.width / 2f + half, end.coerceAtLeast(1f)) { this@drawWithContent.drawContent() }
        }
        val seat = Modifier.align(Alignment.TopCenter).offset { IntOffset(0, ((rise + lift.value) * unit).roundToInt()) }

        if (holds == Holds.Voice) {
            Box(
                Modifier.align(Alignment.TopCenter)
                    .offset { IntOffset(0, ((DROP_TOP + lift.value) * unit).roundToInt()) }
                    .size(pt(DropMotion.WIDE * 2f), pt(DropMotion.TALL * 2f))
                    .pointerInput(host) {
                        detectTapGestures(
                            onPress = {
                                scope.launch { poke.animateTo(1f, iosFloat(0.16f, 0.7f)) }
                                tryAwaitRelease()
                                scope.launch { poke.animateTo(0f, iosFloat(0.42f, 0.42f)) }
                            },
                            onTap = { host.tap() }
                        )
                    }
                    .pull(host, motion, lift, stretch, unit, scope)
                    .semantics { contentDescription = "Siri is listening. Tap when you are done" }
            )
        }
        if (holds == Holds.Dots) Box(seat.size(pt(DropMotion.CAPSULE_WIDE), pt(DropMotion.CAPSULE_TALL)).pull(host, motion, lift, stretch, unit, scope))
        Thought(holds == Holds.Dots, motion, unit, lift)
        Melt(holds == Holds.Field, 90, seat.width(pt(Ios.ISLAND_WIDTH)).then(within)) {
            Box(
                Modifier.onSizeChanged { fieldTall = it.height.toFloat() }.pull(host, motion, lift, stretch, unit, scope)
                    // Its own touches must not count as touches outside.
                    .pointerInput(host) { detectTapGestures { host.touch() } }
            ) { AskLine(host, asking) }
        }
        // As tall as the keyboard leaves room for. It hangs from the field, and scrolls when there is more.
        Box(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
            Melt(
                holds == Holds.Field, 90,
                Modifier.align(Alignment.TopCenter).layout { measurable, limits ->
                    val top = ((motion.end + lift.value + 16f) * unit).roundToInt().coerceAtLeast(0)
                    val settled = ((rise + 16f) * unit + fieldTall).roundToInt()
                    val room = (limits.maxHeight - settled - (12f * unit).roundToInt()).coerceAtLeast((120f * unit).roundToInt())
                    val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0, maxHeight = room))
                    layout(placed.width, limits.maxHeight) { placed.place(0, top) }
                },
                small = 0.76f
            ) { SearchResults(host, asking, live, Modifier.width(pt(370f))) }
        }
        Melt(holds == Holds.Card, 90, seat.width(pt(Ios.ISLAND_WIDTH)).then(within)) {
            Box(Modifier.onSizeChanged { cardTall = it.height.toFloat() }.pull(host, motion, lift, stretch, unit, scope)) { CardBody(host) }
        }
        // The handle rides on the lower edge of the body.
        Melt(
            holds == Holds.Card, 120,
            Modifier.align(Alignment.TopCenter).offset { IntOffset(0, ((motion.end + lift.value + stretch.value - 11f) * unit).roundToInt()) }
        ) { Box(Modifier.size(pt(49f), pt(4f)).background(Color.White.copy(alpha = 0.92f), CircleShape)) }
        Melt(holds == Holds.Talk, 150, Modifier.fillMaxSize()) { SiriTalk(host, islandTop) }
        if (LauncherState.prefs.siriCaptions) Heard(host, motion, unit)
    }
}

/**
 * From listening to thinking. The ribbon of light runs together into one bright point, which shrinks while the drop draws
 * together, and bursts into the ring once it is in its place. An answer that is there at once finds only the point.
 */
@Composable
private fun Thought(thinking: Boolean, motion: DropMotion, unit: Float, lift: Animatable<Float, AnimationVector1D>) {
    val clear = remember { Animatable(0f) }
    // How far the point is on its way from the middle of the light to the middle of the ring, how large it still is, and how far the ring is open.
    val way = remember { Animatable(0f) }
    val large = remember { Animatable(1f) }
    val open = remember { Animatable(0f) }
    LaunchedEffect(thinking) {
        if (!thinking) {
            clear.animateTo(0f, tween(110))
            return@LaunchedEffect
        }
        // Asked with the keyboard there was no light to begin with.
        val spoken = motion.wake.value > 0.05f
        way.snapTo(if (spoken) 0f else 1f)
        large.snapTo(if (spoken) 1f else 0f)
        open.snapTo(0f)
        launch { clear.animateTo(1f, tween(if (spoken) 60 else 160, if (spoken) 30 else 60)) }
        launch { way.animateTo(1f, iosFloat(0.36f, 0.9f)) }
        launch { large.animateTo(0f, tween(150, 70)) }
        delay(190L)
        open.animateTo(1f, iosFloat(0.38f, 0.72f))
    }
    val there by remember { derivedStateOf { clear.value > 0.004f } }
    if (!thinking && !there) return
    val seconds = rememberSeconds()
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Siri is thinking" }) {
        val part = way.value
        val from = Offset(size.width / 2f, (motion.middle.value + LINE_DOWN) * unit)
        val to = Offset(size.width / 2f + (32f - minOf(motion.wide.value, DropMotion.CAPSULE_WIDE / 2f)) * unit, motion.middle.value * unit)
        val at = from + (to - from) * part + Offset(0f, lift.value * unit)
        val big = large.value
        if (big > 0.004f) {
            val radius = (4.4f + 5f * big) * unit
            val halo = radius + 26f * big * unit
            drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = 0.75f * big * clear.value), 1f to Color.Transparent, center = at, radius = halo), halo, at)
            drawCircle(Color.White.copy(alpha = clear.value), radius, at)
        } else if (open.value <= 0f) {
            drawCircle(Color.White.copy(alpha = clear.value), 4.4f * unit, at)
        }
        if (open.value > 0f) ring(at, unit, seconds.floatValue, open.value, clear.value)
    }
}

/** Search leaves together with its keyboard: one swipe back, rather than one for the keyboard and another for the rest. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LeaveWithKeyboard(empty: Boolean, onLeave: () -> Unit) {
    val keyboard = WindowInsets.isImeVisible
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(keyboard, empty) {
        if (!empty) seen = false else if (keyboard) seen = true else if (seen) {
            seen = false
            onLeave()
        }
    }
}

/**
 * Words on the body. They come into focus out of a blur [wait] milliseconds after their shape has begun to open, and
 * melt away faster than that. While they go they keep what they said.
 */
@Composable
private fun Melt(visible: Boolean, wait: Int, modifier: Modifier, small: Float = 1f, content: @Composable () -> Unit) {
    val clear = remember { Animatable(0f) }
    LaunchedEffect(visible) { clear.animateTo(if (visible) 1f else 0f, if (visible) tween(300, wait) else tween(100)) }
    // It grows on a spring of its own, which is still moving when the words are already clear.
    val size = remember { Animatable(small) }
    if (small < 1f) LaunchedEffect(visible) {
        if (visible) delay(wait.toLong())
        size.animateTo(if (visible) 1f else 0.5f + 0.5f * small, if (visible) Motion.field() else tween(160))
    }
    val there by remember { derivedStateOf { clear.value > 0.004f } }
    if (!visible && !there) return
    Box(
        modifier.graphicsLayer {
            val part = clear.value.coerceIn(0f, 1f)
            alpha = part
            if (small < 1f) {
                scaleX = size.value
                scaleY = size.value
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
            val soft = (1f - part) * 13.dp.toPx()
            renderEffect = if (soft > 0.5f) BlurEffect(soft, soft, TileMode.Decal) else null
        }
    ) { content() }
}

/**
 * Up puts Siri away. Down takes the lower edge of the card along with the finger, where it lights up, and opens the
 * whole conversation; from the drop it opens the field for typing.
 */
private fun Modifier.pull(
    host: SiriFace, motion: DropMotion, lift: Animatable<Float, AnimationVector1D>, stretch: Animatable<Float, AnimationVector1D>, unit: Float,
    scope: CoroutineScope
): Modifier = pointerInput(host, motion) {
    var total = 0f
    val tracker = VelocityTracker()
    fun back() {
        scope.launch { lift.animateTo(0f, iosFloat(0.35f, 0.8f)) }
        scope.launch { stretch.animateTo(0f, iosFloat(0.35f, 0.8f)) }
    }
    detectVerticalDragGestures(
        onDragStart = {
            total = 0f
            tracker.resetTracking()
            host.touch()
        },
        onDragCancel = { back() },
        onDragEnd = {
            val points = total / unit
            val speed = tracker.calculateVelocity().y / unit
            // A card is let go of early, while a field and a capsule have nothing to open into.
            val opens = !host.typing && host.phase != SiriPhase.Thinking && (points > 60f || (points > 14f && speed > 700f))
            when {
                points < -34f || (points < -10f && speed < -600f) -> host.end()
                opens -> {
                    scope.launch {
                        // The spring goes on from where the finger let go.
                        motion.absorb(stretch.value)
                        stretch.snapTo(0f)
                        host.unfold()
                    }
                    scope.launch { lift.animateTo(0f, iosFloat(0.35f, 0.9f)) }
                }
                else -> back()
            }
        }
    ) { change, amount ->
        change.consume()
        tracker.addPosition(change.uptimeMillis, change.position)
        total += amount
        val points = total / unit
        scope.launch {
            if (points < 0f) {
                lift.snapTo(points * 0.6f)
                stretch.snapTo(0f)
            } else {
                lift.snapTo(0f)
                stretch.snapTo(if (host.reply != null && !host.typing) points else rubber(points, 90f))
            }
        }
    }
}

/** What Siri is hearing, just below the body, as it is being said. Before that, something that could be said. */
@Composable
private fun Heard(host: SiriFace, motion: DropMotion, unit: Float) {
    var hint by remember { mutableStateOf("") }
    val waiting = host.phase == SiriPhase.Listening && host.words.isEmpty() && host.reply == null
    LaunchedEffect(waiting) {
        hint = ""
        if (waiting) {
            delay(1500L)
            hint = siriExamples.random()
        }
    }
    val text = if (host.phase != SiriPhase.Listening) "" else host.words.ifEmpty { hint }
    var kept by remember { mutableStateOf("") }
    if (text.isNotEmpty() && kept != text) kept = text
    Box(
        Modifier.fillMaxWidth().offset { IntOffset(0, ((motion.end + 11f) * unit).roundToInt()) },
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
                    color = if (said) Color.White else siriDim, fontSize = ptText(16f), lineHeight = ptText(20.5f),
                    fontWeight = if (said) FontWeight.Medium else FontWeight.Normal, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** What the card says: the answer in plain words, and under it whatever belongs to it. */
@Composable
private fun CardBody(host: SiriFace) {
    val reply = host.reply ?: return
    val screen = LocalConfiguration.current.screenHeightDp.dp
    Column(Modifier.fillMaxWidth().pointerInput(host) { detectTapGestures { host.touch() } }.padding(top = pt(35.5f), bottom = pt(38f))) {
        if (LauncherState.prefs.siriCaptions && host.asked.isNotEmpty()) {
            Text(
                host.asked, color = siriDim, fontSize = ptText(14f), lineHeight = ptText(18f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = pt(27f), end = pt(27f), bottom = pt(4f))
            )
        }
        Text(
            reply.say, color = Color.White, fontSize = ptText(17.5f), lineHeight = ptText(23f), fontWeight = FontWeight.Normal,
            modifier = Modifier.padding(horizontal = pt(27f))
        )
        reply.card?.let { card ->
            Spacer(Modifier.height(pt(16f)))
            // Only what does not fit scrolls, so that a pull on anything else reaches the card itself.
            val scroll = rememberScrollState()
            Box(
                Modifier.fillMaxWidth().padding(horizontal = pt(10f)).heightIn(max = minOf(pt(470f), screen * 0.55f)).clip(ContinuousShape(pt(26f)))
                    .verticalScroll(scroll, enabled = scroll.maxValue in 1 until Int.MAX_VALUE)
            ) { CardView(host, card) }
        }
        if (host.stalled) {
            Row(Modifier.fillMaxWidth().padding(start = pt(14f), end = pt(14f), top = pt(14f)), horizontalArrangement = Arrangement.spacedBy(pt(9f))) {
                CardButton("Type", false, Modifier.weight(1f)) { host.type() }
                CardButton("Speak", true, Modifier.weight(1f)) { host.again() }
            }
        }
        if (reply.buttons.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(start = pt(14f), end = pt(14f), top = pt(14f)), horizontalArrangement = Arrangement.spacedBy(pt(9f))) {
                reply.buttons.forEach { button -> CardButton(button.label, button.main, Modifier.weight(1f), button.act) }
            }
        }
        // Room for the light while Siri listens for the rest of a request.
        if (host.phase == SiriPhase.Listening) Spacer(Modifier.height(pt(40f)))
    }
}
