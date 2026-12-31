package com.example.glasslauncher

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

/** How much room the card takes, in iPhone points, and how much of that its turning things do. */
private const val CARD_TALL = 306f
private const val ART_TALL = 176f

/** The window it stands in, with room for the spring that brings it. */
internal val BUDS_ROOM = CARD_TALL + 34f

private const val STAYS = 8000L

/**
 * The card itself, as an iPhone shows it for earbuds it knows already: their name, the two of them and their case turning slowly in the air, and how full they
 * are. It goes by itself, with the cross, or when it is pushed down, and a finger that goes across turns them. [onGone] is called once it is out of sight.
 */
@Composable
internal fun BudsStage(call: BudsCall?, onGone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf<BudsCall?>(null) }
    var held by remember { mutableStateOf(false) }
    // In heights of the card, 0 where it rests.
    val down = remember { Animatable(1.2f) }
    // Everything is drawn once, very small, before it moves, because Android prepares a shader at its first use.
    var warm by remember { mutableIntStateOf(0) }
    val latestGone by rememberUpdatedState(onGone)
    LaunchedEffect(call?.turn) {
        if (call == null) {
            if (shown == null) return@LaunchedEffect
            down.animateTo(1.2f, iosFloat(0.38f, 1f))
            shown = null
            latestGone()
            return@LaunchedEffect
        }
        shown = call
        down.snapTo(1.2f)
        warm = 0
        repeat(3) { withFrameNanos { warm++ } }
        down.animateTo(0f, iosFloat(0.5f, 0.86f))
        var left = STAYS
        while (left > 0L) {
            delay(200L)
            if (!held) left -= 200L
        }
        BudsCard.gone()
    }
    LaunchedEffect(call) { if (call != null) shown = call }
    val buds = shown ?: return
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val painter = remember { runCatching { BudsPainter() }.getOrNull() }

    // Their angle, and how much faster than by themselves they turn just now.
    var angle by remember(buds.turn) { mutableFloatStateOf(-3.2f) }
    var push by remember(buds.turn) { mutableFloatStateOf(3.4f) }
    var time by remember(buds.turn) { mutableFloatStateOf(0f) }
    LaunchedEffect(buds.turn) {
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last == 0L) last = now
            val step = (now - last) / 1e9f
            // Sixty times a second is enough for something that turns this slowly.
            if (step < 0.0145f) return@withFrameNanos
            last = now
            val took = step.coerceAtMost(0.05f)
            time += took
            if (held) return@withFrameNanos
            angle += (TURNS + push) * took
            push *= exp(-2.6f * took)
        }
    }

    val dark = isSystemInDarkTheme()
    val ink = if (dark) Color.White else Color.Black
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .padding(horizontal = pt(6f)).padding(bottom = pt(6f)).fillMaxWidth().height(pt(CARD_TALL))
                .graphicsLayer {
                    val y = down.value
                    // Pulled up it gives a little, and no more.
                    translationY = if (y >= 0f) y * size.height else rubber(y * size.height, 40.dp.toPx())
                }
                .pointerInput(buds.turn) {
                    val tracker = VelocityTracker()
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
                            if (across) push = speed.x / density * 0.011f
                            else if (down.value > 0.28f || speed.y > 700 * density) BudsCard.gone()
                            else scope.launch { down.animateTo(0f, iosFloat(0.4f, 0.8f)) }
                        },
                        onDragCancel = {
                            held = false
                            scope.launch { down.animateTo(0f, iosFloat(0.4f, 0.8f)) }
                        }
                    ) { change, amount ->
                        if (way == Offset.Zero) across = abs(amount.x) > abs(amount.y)
                        way += amount
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        if (across) angle += amount.x / density * 0.011f else scope.launch { down.snapTo(down.value + amount.y / size.height) }
                    }
                }
                .clip(ContinuousShape(pt(46f)))
                .background(if (dark) Color(0xFF1C1C1E) else Color(0xFFFCFCFE))
                .semantics { contentDescription = if (buds.level == BudsCard.PREVIEW) "Preview" else "${buds.name} connected" + if (buds.level >= 0) ", ${buds.level} percent" else "" }
        ) {
            Box(Modifier.fillMaxWidth().height(pt(64f)).padding(top = pt(14f)), contentAlignment = Alignment.Center) {
                Text(
                    buds.name, color = ink.copy(alpha = 0.86f), fontSize = ptText(26f), lineHeight = ptText(32f), fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = pt(62f))
                )
                CloseSign(ink, Modifier.align(Alignment.CenterEnd).padding(end = pt(18f)))
            }
            Row(Modifier.fillMaxWidth().height(pt(ART_TALL)).padding(horizontal = pt(12f))) {
                listOf(false, true).forEach { case ->
                    Canvas(Modifier.weight(1f).fillMaxHeight().graphicsLayer { translationY = sin(time * 1.9f + if (case) 1.1f else 0f) * 2.6.dp.toPx() }) {
                        if (painter == null) return@Canvas
                        // A breath of shadow on nothing at all, far below them.
                        val low = Offset(size.width / 2f, size.height * 0.95f)
                        val wide = size.height * 0.33f
                        scale(1f, 0.13f, low) {
                            drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = if (dark) 0.4f else 0.13f), Color.Transparent), low, wide), wide, low)
                        }
                        if (warm in 1..2) drawRect(painter.brush(case, Size(4f, 4f), angle, LEAN, dark), size = Size(4f, 4f), alpha = 0.02f)
                        else if (warm > 2) drawRect(painter.brush(case, size, angle + if (case) 0.35f else 0f, LEAN + 0.05f * sin(time * 0.8f), dark))
                    }
                }
            }
            Spacer(Modifier.height(pt(6f)))
            if (buds.level >= 0) Row(Modifier.fillMaxWidth().padding(horizontal = pt(12f))) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    ChargeSign(buds.level, ink)
                    Spacer(Modifier.width(pt(6f)))
                    Text("${buds.level}%", color = ink.copy(alpha = 0.86f), fontSize = ptText(17f), lineHeight = ptText(22f), fontWeight = FontWeight.Medium, style = evenDigits)
                }
                // Android tells of the buds together, and nothing about their case.
                Spacer(Modifier.weight(1f))
            } else Text(
                if (buds.level == BudsCard.PREVIEW) "Preview" else "Connected", color = ink.copy(alpha = 0.5f), fontSize = ptText(17f), lineHeight = ptText(22f), fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

/** One turn takes six and a half seconds, as measured on an iPhone. */
private const val TURNS = 2f * PI.toFloat() / 6.5f

private val evenDigits = TextStyle(fontFeatureSettings = "tnum")

/** From how far above one looks at them. */
private const val LEAN = 0.2f

@Composable
private fun CloseSign(ink: Color, modifier: Modifier) {
    Box(modifier.size(pt(30f)).clip(CircleShape).background(ink.copy(alpha = 0.09f)).clickable { BudsCard.gone() }.semantics { contentDescription = "Close" }, contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Close, null, Modifier.size(pt(18f)), ink.copy(alpha = 0.55f))
    }
}

/** A small battery, [level] percent full. */
@Composable
private fun ChargeSign(level: Int, ink: Color) {
    Canvas(Modifier.width(pt(27f)).height(pt(13f))) {
        val body = size.width - 3.dp.toPx()
        val line = 1.dp.toPx()
        val inset = 2.dp.toPx()
        drawRoundRect(ink.copy(alpha = 0.4f), Offset(line / 2f, line / 2f), Size(body - line, size.height - line), CornerRadius(4.dp.toPx()), style = Stroke(line))
        drawRoundRect(
            if (level <= 20) Color(0xFFFF3B30) else Color(0xFF34C759), Offset(inset, inset),
            Size(((body - inset * 2f) * level / 100f).coerceAtLeast(2.dp.toPx()), size.height - inset * 2f), CornerRadius(2.5.dp.toPx())
        )
        drawRoundRect(ink.copy(alpha = 0.45f), Offset(body + 1.dp.toPx(), size.height * 0.33f), Size(2.dp.toPx(), size.height * 0.34f), CornerRadius(1.dp.toPx()))
    }
}
