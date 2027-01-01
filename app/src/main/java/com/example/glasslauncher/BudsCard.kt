package com.example.glasslauncher

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Earbuds that have just connected. [turn] tells two times apart, and [level] is how full they are, or -1. */
internal class BudsCall(val name: String, val turn: Int, val level: Int = -1)

/** The card that comes up from the foot of the screen when earbuds connect, in every app. */
internal object BudsCard {
    var now by mutableStateOf<BudsCall?>(null)
        private set
    private var turns = 0
    private var shownAt = -60_000L
    const val PREVIEW = -2

    /** Only Android 13 and later can draw them. */
    val drawable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** Whether the card takes this one, so that the island does not announce it as well. */
    fun takes(context: Context, name: String): Boolean = drawable && LauncherState.prefs.budsCard && EdgeService.running != null && areBuds(name) &&
        !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked && context.getSystemService(PowerManager::class.java).isInteractive

    fun show(name: String) {
        val time = SystemClock.uptimeMillis()
        // Android tells of the same pair twice, once for music and once for calls.
        if (now?.name == name || time - shownAt < 6000L) return
        shownAt = time
        now = BudsCall(name, ++turns)
    }

    /** The card as it will look, for whoever wants to see it without taking the earbuds out. */
    fun preview() {
        shownAt = -60_000L
        now = BudsCall("Your Earbuds", ++turns, PREVIEW)
    }

    fun tell(turn: Int, level: Int) {
        now?.takeIf { it.turn == turn }?.let { now = BudsCall(it.name, turn, level) }
    }

    fun gone() {
        now = null
    }

    /** A moment ago earbuds have connected, and whatever Samsung says about that has been said already. */
    val fresh: Boolean get() = SystemClock.uptimeMillis() - shownAt < 9000L
}

private val budsNames = Regex("buds|pods|earbud|earphone|\\bears?\\b|\\btws\\b|airdopes|\\bwf-|freeclip|in-ear", RegexOption.IGNORE_CASE)

/** Whether something that is called [name] goes into the ears. Android calls speakers, cars and headphones by the same kind. */
internal fun areBuds(name: String): Boolean = budsNames.containsMatchIn(name)

/** Whether a window at [place] can be the small sign with which Samsung greets earbuds: near the top, not as wide as the screen where the status bar is, and not tall. */
internal fun isSign(place: Rect, wide: Int, tall: Int, density: Float): Boolean =
    place.top >= 0 && place.bottom > 40 * density && place.bottom < tall * 0.24f && place.height() in (22 * density).toInt()..(150 * density).toInt() &&
        place.width() > 56 * density && place.width() <= wide

/**
 * Where everything is on the card, in iPhone points. Measured on the owner's recording of an iPhone, after its picture had been straightened: a card of
 * 378 by 348, the name 40 below its top, the case 98 tall, and a button 44 tall at its foot (docs/EARBUDS_AND_SOUNDS.md).
 */
private const val CARD_TALL = 348f

/** The square in which the model turns. It is seen from a little above, and its lid reaches nearly to the upper edge. */
private const val MODEL_TALL = 236f

/** How tall the photo of them stands on it. What is seen in it ends a little before its edges. */
private const val PHOTO_TALL = 214f

/** The window it stands in, with room for the spring that brings it. */
internal val BUDS_ROOM = CARD_TALL + 30f

private const val STAYS = 9000L

/** SKUI's film is seen to its end, with the case shut again. */
private const val FILM_STAYS = 9200L

/** How dark the screen behind the card becomes. */
internal const val BUDS_VEIL = 0.5f

/** Samsung adds four signs of the address to the name of earbuds, and an iPhone would not. */
internal fun plainName(name: String): String = name.replace(Regex(" ?\\([0-9A-F]{4}\\)$"), "").ifBlank { name }

/**
 * The card itself, as an iPhone shows it for earbuds it knows already: their name, the two of them and their case turning slowly side by side, how full they
 * are, and Done. It goes by itself, with the button, or when it is pushed down, and a finger that goes across turns them. [onVeil] is told from 0 to 1 how
 * far the card has come, for the dark behind it, and [onGone] is called once it is out of sight.
 */
@Composable
internal fun BudsStage(call: BudsCall?, onVeil: (Float) -> Unit, onGone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf<BudsCall?>(null) }
    var held by remember { mutableStateOf(false) }
    // In heights of the card, 0 where it rests.
    val down = remember { Animatable(HIDDEN) }
    // Everything is drawn once, very small, before the card moves, because Android prepares a shader at its first use.
    var warm by remember { mutableIntStateOf(0) }
    // The photo is read before the card comes, and let go with it.
    var photo by remember { mutableStateOf<PhotoPainter?>(null) }
    val context = LocalContext.current
    val latestGone by rememberUpdatedState(onGone)
    val latestVeil by rememberUpdatedState(onVeil)
    LaunchedEffect(call?.turn) {
        if (call == null) {
            if (shown == null) return@LaunchedEffect
            down.animateTo(HIDDEN, iosFloat(0.38f, 1f))
            shown = null
            photo = null
            latestGone()
            return@LaunchedEffect
        }
        shown = call
        warm = 0
        down.snapTo(HIDDEN)
        photo = if (inPhoto(call.name) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) withContext(Dispatchers.IO) { PhotoPainter.load(context) } else null
        repeat(3) { withFrameNanos { warm++ } }
        down.animateTo(0f, iosFloat(0.5f, 0.86f))
        var left = if (BudsFilm.there || LauncherState.prefs.budsArt == ART_FILM && !BudsFilm.broken) FILM_STAYS else STAYS
        while (left > 0L) {
            delay(200L)
            if (!held) left -= 200L
        }
        BudsCard.gone()
    }
    LaunchedEffect(call) { if (call != null) shown = call }
    LaunchedEffect(Unit) { snapshotFlow { (1f - down.value).coerceIn(0f, 1f) }.collect { latestVeil(it) } }
    val buds = shown ?: return
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val painter = remember { runCatching { BudsPainter() }.getOrNull() }

    // Their angle, and how much faster than by themselves a finger has made them turn.
    var angle by remember(buds.turn) { mutableFloatStateOf(0.15f) }
    var push by remember(buds.turn) { mutableFloatStateOf(0f) }
    // How far a finger has turned the photo, which goes back to its own way afterwards.
    var pull by remember(buds.turn) { mutableFloatStateOf(0f) }
    // A phone that cannot keep up works every pixel out once instead of four times.
    var fine by remember { mutableStateOf(true) }
    LaunchedEffect(buds.turn) {
        var last = 0L
        var pace = 0.0166f
        var seen = 0
        while (true) withFrameNanos { now ->
            if (last == 0L) last = now
            val step = (now - last) / 1e9f
            // Sixty times a second is enough for something that turns this slowly.
            if (step < 0.0145f) return@withFrameNanos
            last = now
            pace += (step.coerceAtMost(0.08f) - pace) * 0.06f
            if (++seen > 40 && pace > 0.0235f) fine = false
            if (held) return@withFrameNanos
            val took = step.coerceAtMost(0.05f)
            angle += (TURNS + push) * took
            push *= exp(-2.6f * took)
            pull *= exp(-3.2f * took)
        }
    }

    // How far the light has gone over them, from 0 to 1.
    val dawn = remember(buds.turn) { Animatable(0f) }
    LaunchedEffect(buds.turn) {
        delay(260L)
        dawn.animateTo(1f, tween(1250, easing = LinearOutSlowInEasing))
    }
    // The case comes up shut, and opens as soon as it stands.
    val lid = remember(buds.turn) { Animatable(0f) }
    LaunchedEffect(buds.turn) {
        delay(720L)
        lid.animateTo(1f, iosFloat(0.95f, 0.72f))
    }
    // One of the owner's own goes before the one SKUI brings along.
    val theirs = BudsFilm.there
    val film = theirs || LauncherState.prefs.budsArt == ART_FILM && !BudsFilm.broken
    val reel = remember(buds.turn) { Reel() }
    // A film has its own light, and what it stands on goes on over the whole card.
    val dark = isSystemInDarkTheme() || film
    val wall = if (theirs) FILM else REEL
    val ink = if (dark) Color.White else Color.Black
    val tall = with(LocalDensity.current) { pt(CARD_TALL + 6f).toPx() }
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { if (it.y < size.height - tall) BudsCard.gone() } },
        contentAlignment = Alignment.BottomCenter
    ) {
        // Where it is seen, or Android would leave it out.
        if (warm in 1..2) Canvas(Modifier.size(4.dp)) {
            val brush = photo?.brush(size, 0.1f, 0f, dark, true) ?: painter?.brush(size, 0.4f, 0.5f, 1f, dark, true)
            if (brush != null) drawRect(brush, alpha = 0.02f)
        }
        Box(
            Modifier
                .padding(horizontal = pt(6f)).padding(bottom = pt(6f)).widthIn(max = pt(390f)).fillMaxWidth().height(pt(CARD_TALL))
                .graphicsLayer {
                    val y = down.value
                    // Pulled up it gives a little, and no more.
                    translationY = if (y >= 0f) y * size.height else rubber(y * size.height, 40.dp.toPx())
                }
                .pointerInput(buds.turn) {
                    val tracker = FingerSpeed()
                    var across = false
                    var way = Offset.Zero
                    detectDragGestures(
                        onDragStart = {
                            held = true
                            way = Offset.Zero
                            tracker.resetTracking()
                        },
                        onDragEnd = {
                            held = false
                            val speed = tracker.calculateVelocity()
                            if (across) {
                                reel.letGo()
                                if (photo == null) push = speed.x / density * 0.011f
                            }
                            else if (down.value > 0.28f || speed.y > 700 * density) BudsCard.gone()
                            else scope.launch { down.animateTo(0f, iosFloat(0.4f, 0.8f)) }
                        },
                        onDragCancel = {
                            held = false
                            reel.letGo()
                            scope.launch { down.animateTo(0f, iosFloat(0.4f, 0.8f)) }
                        }
                    ) { change, amount ->
                        if (way == Offset.Zero) across = abs(amount.x) > abs(amount.y)
                        way += amount
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        if (across) {
                            // Their front goes with the finger. In the film it goes to the left by itself.
                            if (film) reel.turn(-amount.x / density * 10.3f)
                            // The photo knows only one side of them, and gives way less and less.
                            else if (photo == null) angle += amount.x / density * 0.011f else pull += amount.x / density * 0.004f * (1f - abs(pull) / 0.30f).coerceIn(0f, 1f)
                        } else scope.launch { down.snapTo(down.value + amount.y / size.height) }
                    }
                }
                .clip(ContinuousShape(pt(41f)))
                .drawBehind {
                    // A studio: light that falls in from the upper right onto a plain wall, and the floor darker again.
                    drawRect(if (film) wall else if (dark) Color(0xFF17181A) else Color(0xFFF1F1F4))
                    if (film) return@drawBehind
                    val lamp = 0.35f + 0.65f * dawn.value
                    drawRect(
                        Brush.radialGradient(
                            listOf((if (dark) Color(0xFF4A4E52) else Color.White).copy(alpha = (if (dark) 0.9f else 1f) * lamp), (if (dark) Color(0xFF4A4E52) else Color.White).copy(alpha = 0f)),
                            Offset(size.width * 0.72f, size.height * 0.16f), size.width * 0.86f
                        )
                    )
                    drawRect(Brush.verticalGradient(0.52f to Color.Transparent, 1f to (if (dark) Color.Black.copy(alpha = 0.5f) else Color(0xFFB9BAC4).copy(alpha = 0.32f))))
                }
                .semantics { contentDescription = if (buds.level == BudsCard.PREVIEW) "Preview" else "${buds.name} connected" + if (buds.level >= 0) ", ${buds.level} percent" else "" },
            contentAlignment = Alignment.TopCenter
        ) {
            if (film) {
                BudsFilm.Art(!theirs, reel, Modifier.fillMaxWidth().height(pt(FILM_TALL)))
                // The film ends in the colour of the card on every side, and what a phone's player makes of that colour may be off by a shade.
                if (theirs) Box(Modifier.fillMaxWidth().height(pt(FILM_TALL)).drawBehind { drawRect(Brush.verticalGradient(0.55f to wall.copy(alpha = 0f), 0.96f to wall, 1f to wall)) })
                else Box(Modifier.fillMaxWidth().height(pt(FILM_TALL)).drawBehind {
                    drawRect(Brush.verticalGradient(0f to wall, 0.05f to wall.copy(alpha = 0f), 0.92f to wall.copy(alpha = 0f), 1f to wall))
                    drawRect(Brush.horizontalGradient(0f to wall, 0.1f to wall.copy(alpha = 0f), 0.9f to wall.copy(alpha = 0f), 1f to wall))
                })
            }
            Text(
                plainName(buds.name), color = ink.copy(alpha = 0.94f), fontSize = ptText(24f), lineHeight = ptText(30f), fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = pt(if (film) 211f else if (photo == null) 206f else 22f), start = pt(34f), end = pt(34f))
            )
            val own = photo
            if (film) Unit else if (own != null) {
                // The shadow they throw on the floor.
                Canvas(Modifier.offset(y = pt(222f)).size(pt(190f), pt(22f))) {
                    scale(1f, size.height / size.width, center) {
                        drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = (if (dark) 0.55f else 0.20f) * dawn.value), Color.Transparent), center, size.width / 2f), size.width / 2f)
                    }
                }
                Canvas(Modifier.offset(y = pt(146f - PHOTO_TALL / 2f)).size(pt(PHOTO_TALL * BUDS_WIDE / BUDS_TALL), pt(PHOTO_TALL)).graphicsLayer {
                    // They come a little nearer as the light finds them.
                    val near = 1.08f - 0.08f * dawn.value
                    scaleX = near
                    scaleY = near
                }) {
                    if (warm > 2) drawRect(own.brush(size, (swayAt(angle) + pull).coerceIn(-0.26f, 0.42f), 0.05f * sin(angle * 0.5f + 1f), dark, fine, dawn.value))
                }
            } else {
                // As wide as they are when the lid swings past the side.
                Canvas(Modifier.offset(y = pt(183f)).size(pt(210f), pt(26f))) {
                    scale(1f, size.height / size.width, center) {
                        drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = (if (dark) 0.6f else 0.22f) * dawn.value), Color.Transparent), center, size.width / 2f), size.width / 2f)
                    }
                }
                Canvas(Modifier.offset(y = pt(-9f)).requiredSize(pt(MODEL_TALL)).graphicsLayer {
                    val near = 1.06f - 0.06f * dawn.value
                    scaleX = near
                    scaleY = near
                }) {
                    if (painter != null && warm > 2) drawRect(painter.brush(size, angle, lid.value * BUDS_OPEN, dawn.value, dark, fine))
                }
            }
            if (film || own == null) Text(
                if (buds.level >= 0) "Connected · ${buds.level}%" else if (buds.level == BudsCard.PREVIEW) "Preview" else "Connected", color = ink.copy(alpha = 0.6f), fontSize = ptText(15f), lineHeight = ptText(20f),
                style = evenDigits, modifier = Modifier.offset(y = pt(if (film) 243f else 239f))
            ) else if (buds.level >= 0) Column(Modifier.offset(x = if (own != null) 0.dp else pt(-74f), y = pt(238f)).width(pt(80f)), horizontalAlignment = Alignment.CenterHorizontally) {
                // Android tells of the buds together, and nothing about their case.
                ChargeSign(buds.level, ink)
                Spacer(Modifier.height(pt(5f)))
                Text("${buds.level}%", color = ink.copy(alpha = 0.6f), fontSize = ptText(14f), lineHeight = ptText(18f), fontWeight = FontWeight.Medium, style = evenDigits)
            } else Text(
                if (buds.level == BudsCard.PREVIEW) "Preview" else "Connected", color = ink.copy(alpha = 0.5f), fontSize = ptText(15f), lineHeight = ptText(20f),
                modifier = Modifier.offset(y = pt(243f))
            )
            DoneButton(ink, dark, Modifier.padding(top = pt(279f), start = pt(33.5f), end = pt(33.5f)).fillMaxWidth())
        }
    }
}

/** How much of the card a film takes, the black one of the owner's ends in, and the wall behind the case in SKUI's. */
private const val FILM_TALL = 224f
private val FILM = Color(0xFF08090A)
private val REEL = Color(0xFF26292D)

/** Where the card waits below the screen, in its own heights. */
private const val HIDDEN = 1.12f

/** One turn takes seven seconds, always at the same speed, so that all of them has been seen before the card goes by itself. */
private const val TURNS = 2f * PI.toFloat() / 7f

private val evenDigits = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum")

@Composable
private fun DoneButton(ink: Color, dark: Boolean, modifier: Modifier) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val shade by animateFloatAsState(if (pressed) 1f else 0f, iosFloat(if (pressed) 0.12f else 0.35f, 1f), label = "done")
    Box(
        modifier.height(pt(44f)).clip(ContinuousShape(pt(9f))).background(if (dark) Color(0xFF3A3A3C) else Color(0xFFE2E2E7))
            .drawBehind { drawRect(ink, alpha = 0.10f * shade) }.clickable(touch, null) { BudsCard.gone() },
        contentAlignment = Alignment.Center
    ) { Text("Done", color = ink.copy(alpha = 0.9f), fontSize = ptText(16f), lineHeight = ptText(21f), fontWeight = FontWeight.Medium) }
}

/** A battery as it is on that card: filled from edge to edge, without an outline, and pale where it is empty. */
@Composable
private fun ChargeSign(level: Int, ink: Color) {
    Canvas(Modifier.width(pt(32f)).height(pt(13f))) {
        val body = size.width - size.height * 0.20f
        val round = CornerRadius(size.height * 0.17f)
        drawRoundRect(ink.copy(alpha = 0.16f), Offset.Zero, Size(body, size.height), round)
        clipRect(right = body * level.coerceAtLeast(6) / 100f) {
            drawRoundRect(if (level <= 20) Color(0xFFFF3B30) else Color(0xFF34C759), Offset.Zero, Size(body, size.height), round)
        }
        drawRoundRect(
            if (level >= 100) Color(0xFF34C759) else ink.copy(alpha = 0.16f), Offset(body + size.height * 0.06f, size.height * 0.33f),
            Size(size.height * 0.12f, size.height * 0.34f), CornerRadius(size.height * 0.06f)
        )
    }
}
