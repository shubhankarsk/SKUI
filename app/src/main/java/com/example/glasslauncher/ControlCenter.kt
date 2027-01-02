package com.example.glasslauncher

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

const val CONTROL_COLUMNS = 4
private const val APP_PREFIX = "app:"

/** Favourites, the player, and every connection: the pages iOS marks along the right edge. */
private val leafIcons = listOf(
    Signs.Favorite to "Favourites", PanelSigns.notes to "Now Playing", PanelSigns.tower to "Connectivity"
)

/**
 * How Control Center comes and goes. It fades in where it stands, at full size, hanging a little way below
 * the finger that pulls it by [tug], and springs up into place when let go.
 */
fun Modifier.controlsArrival(progress: () -> Float, tug: () -> Float): Modifier = graphicsLayer {
    val p = progress().coerceAtMost(1f)
    alpha = ((p - 0.03f) * 1.7f).coerceIn(0f, 1f)
    translationY = (tug() * 44f - (1f - p) * 20f).dp.toPx()
}

/** How far a panel hangs below its place for a finger that has pulled it [pulled] times its travel. */
fun tugFor(pulled: Float): Float = 1f - exp(-1.5f * pulled.coerceAtLeast(0f))

/** One control: its top-left grid cell and how many cells it covers. */
data class ControlSlot(val id: String, val x: Int, val y: Int, val w: Int, val h: Int) {
    fun overlaps(other: ControlSlot) =
        x < other.x + other.w && other.x < x + w && y < other.y + other.h && other.y < y + h
}

val defaultControls = listOf(
    ControlSlot("connectivity", 0, 0, 2, 2), ControlSlot("media", 2, 0, 2, 2), ControlSlot("rotation", 0, 2, 1, 1),
    ControlSlot("ringer", 1, 2, 1, 1), ControlSlot("focus", 0, 3, 2, 1), ControlSlot("brightness", 2, 2, 1, 2),
    ControlSlot("volume", 3, 2, 1, 2), ControlSlot("torch", 0, 4, 1, 1), ControlSlot("timer", 1, 4, 1, 1),
    ControlSlot("calculator", 2, 4, 1, 1), ControlSlot("camera", 3, 4, 1, 1), ControlSlot("assistant", 0, 5, 1, 1),
    ControlSlot("saver", 1, 5, 1, 1), ControlSlot("settings", 2, 5, 1, 1), ControlSlot("record", 3, 5, 1, 1)
)

fun controlRows(slots: List<ControlSlot>): Int = slots.maxOfOrNull { it.y + it.h } ?: 0

/** How many rows of controls fit beside each other when the phone lies on its side. */
internal const val SIDEWAYS_ROWS = 4

/**
 * The same controls on a phone that lies on its side, where only four rows fit: in blocks as wide as the screen usually is, one to the right of the other. What
 * was in the upper half stands in the first block, and things only move closer together where a control would lie across two blocks.
 */
internal fun sideways(slots: List<ControlSlot>): List<ControlSlot> {
    val placed = ArrayList<ControlSlot>()
    slots.sortedWith(compareBy({ it.y / SIDEWAYS_ROWS }, { it.y }, { it.x })).forEach { slot ->
        val tall = slot.h.coerceAtMost(SIDEWAYS_ROWS)
        val wanted = slot.copy(x = slot.x + slot.y / SIDEWAYS_ROWS * CONTROL_COLUMNS, y = slot.y % SIDEWAYS_ROWS, h = tall)
        fun free(at: ControlSlot) = at.y + at.h <= SIDEWAYS_ROWS && placed.none { it.overlaps(at) }
        placed += if (free(wanted)) wanted else generateSequence(0) { it + 1 }.flatMap { block ->
            (0..SIDEWAYS_ROWS - tall).asSequence().flatMap { y -> (0..CONTROL_COLUMNS - slot.w).asSequence().map { x -> slot.copy(x = block * CONTROL_COLUMNS + x, y = y, h = tall) } }
        }.first { free(it) }
    }
    val byId = placed.associateBy { it.id }
    return slots.map { byId.getValue(it.id) }
}

/** The free place closest to where [slot] wants to be, given what is already [placed]. */
private fun nearestFree(slot: ControlSlot, placed: List<ControlSlot>): ControlSlot {
    var best: ControlSlot? = null
    var bestCost = Float.MAX_VALUE
    for (y in 0..controlRows(placed) + slot.h) {
        for (x in 0..CONTROL_COLUMNS - slot.w) {
            // Ties go sideways before down, and down before up.
            val cost = abs(x - slot.x) + abs(y - slot.y) * 1.1f + if (y < slot.y) 0.4f else 0f
            if (cost < bestCost && placed.none { it.overlaps(slot.copy(x = x, y = y)) }) {
                bestCost = cost
                best = slot.copy(x = x, y = y)
            }
        }
    }
    return best ?: slot.copy(x = 0, y = controlRows(placed))
}

/**
 * Puts [changed] exactly where it asks to be. Controls it does not touch stay put, and the ones it
 * lands on step aside to the nearest free place.
 */
fun withControl(slots: List<ControlSlot>, changed: ControlSlot): List<ControlSlot> {
    val wanted = changed.copy(x = changed.x.coerceIn(0, CONTROL_COLUMNS - changed.w), y = changed.y.coerceAtLeast(0))
    val others = slots.filter { it.id != wanted.id }
    val placed = (others.filter { !it.overlaps(wanted) } + wanted).toMutableList()
    others.filter { it.overlaps(wanted) }.sortedWith(compareBy({ it.y }, { it.x })).forEach {
        placed += nearestFree(it, placed)
    }
    // The original order is kept so that nothing is redrawn needlessly.
    val byId = placed.associateBy { it.id }
    val known = slots.mapNotNull { byId[it.id] }
    return if (slots.any { it.id == wanted.id }) known else known + wanted
}

/** Adds a control in the first gap, reading from the top left. */
fun addControl(slots: List<ControlSlot>, id: String, w: Int, h: Int): List<ControlSlot> {
    var y = 0
    while (true) {
        for (x in 0..CONTROL_COLUMNS - w) {
            val slot = ControlSlot(id, x, y, w, h)
            if (slots.none { it.overlaps(slot) }) return slots + slot
        }
        y++
    }
}

fun controlsToJson(slots: List<ControlSlot>): String =
    JSONArray().also { out -> slots.forEach { out.put("${it.x}|${it.y}|${it.w}|${it.h}|${it.id}") } }.toString()

fun controlsFromJson(text: String): List<ControlSlot>? = runCatching {
    val array = JSONArray(text)
    (0 until array.length()).map { i ->
        val part = array.getString(i).split("|", limit = 5)
        val w = part[2].toInt().coerceIn(1, CONTROL_COLUMNS)
        ControlSlot(
            part[4], part[0].toInt().coerceIn(0, CONTROL_COLUMNS - w), part[1].toInt().coerceIn(0, 20),
            w, part[3].toInt().coerceIn(1, 4)
        )
    }.distinctBy { it.id }
}.getOrNull()

private fun sizesOf(id: String) = kindOf(id)?.sizes ?: listOf(1 to 1, 2 to 1, 2 to 2)

/**
 * Live values and actions shared by the tiles. It stays the same one for as long as the panel lives, and every value is read where it is shown. So a button that is switched
 * is the only thing that is built anew, and not all of the panel with it, for every step of the brightness as well.
 */
@Stable
internal class Controls(
    val audio: AudioManager,
    private val connected: State<Connectivity>,
    private val plays: State<Boolean>,
    private val seen: State<Boolean>,
    /** Whether a control is shown as on, which one that has been touched is at once. */
    val on: (String) -> Boolean,
    /** Whether that is only on its way, and the phone has not said so yet. */
    val due: (String) -> Boolean,
    private val shakes: State<Boolean>,
    private val bright: State<Float>,
    private val loud: State<Float>,
    val setBrightness: (Float) -> Unit,
    val setVolume: (Float) -> Unit,
    val act: (String) -> Unit,
    /** What was switched here last, or null when that is a while ago. The phone also changes things by itself, and nobody has to be told of those. */
    val touched: () -> String?,
    /** The second line of a control that has more to say than on or off, or an empty one that has nothing. */
    val said: (String) -> String?,
    /** Puts the panel away. */
    val leave: () -> Unit,
    /** Opens the phone's own page for a control. */
    val open: (String) -> Unit,
    /** Joins the Wi-Fi network of that name. */
    val join: (String) -> Unit,
    /** Changes a system setting, or asks for the permission to. */
    val change: (() -> Unit) -> Unit
) {
    val connection: Connectivity get() = connected.value
    val playing: Boolean get() = PhoneFeed.media?.playing ?: plays.value
    val visible: Boolean get() = seen.value
    val vibrating: Boolean get() = shakes.value
    val brightness: Float get() = bright.value
    val volume: Float get() = loud.value

    /** [on] for one control, for whoever shows only that one. */
    @Composable
    fun isOn(id: String): Boolean {
        val now by remember(this, id) { derivedStateOf { on(id) } }
        return now
    }

    /** [said] in the same way. */
    @Composable
    fun tells(id: String): String? {
        val now by remember(this, id) { derivedStateOf { said(id) } }
        return now
    }
}

/** One cell is a circle and one cell across a capsule; anything larger has the same corners, however large. */
@Composable
private fun cornerOf(w: Int, h: Int, cell: Dp): Dp = if (w > 1 && h > 1) pt(Ios.MODULE_CORNER) else cell / 2

/**
 * iOS-style Control Center. Hold an empty spot or tap + to edit: drag to rearrange, pull a corner to
 * resize, tap minus to remove. Swiping up turns to the player and then to every connection; swiping up
 * from the bottom edge, or tapping beside the controls, closes it. Holding a control that has more to it opens it up into a card.
 * Android does not let apps switch the radios, so those controls show the real state and have Samsung's button pressed out of sight.
 */
@Composable
fun ControlCenter(
    apps: List<InstalledApp>,
    topInset: Dp,
    visible: Boolean,
    onLaunchApp: (InstalledApp) -> Unit,
    onClose: () -> Unit,
    onDrag: (Float) -> Unit,
    onRelease: (Float) -> Unit,
    tug: () -> Float = { 0f },
    /** The app this lies over, whose settings are one tap away. */
    front: InstalledApp? = null
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<Detail?>(null) }
    val controls = rememberControls(visible, onClose) { detail = it }
    val appsByKey = remember(apps) { apps.associateBy { it.key } }
    val slots = LauncherState.controls.filter {
        !it.id.startsWith(APP_PREFIX) || apps.isEmpty() || it.id.removePrefix(APP_PREFIX) in appsByKey
    }

    // What has just been switched, said in place of the status line for a moment. Until the phone says that it is so, it is said to be on its way.
    var words by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(visible) {
        words = null
        if (!visible) return@LaunchedEffect
        var before: Pair<Set<String>, Set<String>>? = null
        snapshotFlow { switches.filter { controls.on(it) }.toSet() to switches.filter { controls.due(it) }.toSet() }.collect { now ->
            val last = before
            before = now
            if (last == null) return@collect
            val (on, due) = now
            val id = controls.touched()?.takeIf { (it in last.first) != (it in on) || it in last.second && it !in due } ?: return@collect
            words = "${if (id == "rotation") "Portrait Orientation Lock" else kindOf(id)?.label}: " + if (id in due) (if (id in on) "Turning On…" else "Turning Off…") else if (id in on) "On" else "Off"
        }
    }
    LaunchedEffect(words) {
        val now = words ?: return@LaunchedEffect
        delay(if (now.endsWith('…')) 8000L else 1500L)
        words = null
    }
    var editing by remember { mutableStateOf(false) }
    var gallery by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf(false) }
    // The card on show, which stays for as long as it takes to fold away.
    var card by remember { mutableStateOf<Detail?>(null) }
    var cardFrom by remember { mutableStateOf<ControlSlot?>(null) }
    // Whose ends are shown on the card of Focus.
    var focusOpen by remember { mutableStateOf<String?>(null) }
    val spread = remember { Animatable(0f) }
    LaunchedEffect(detail) {
        val next = detail
        if (next != null) {
            // From one card into another there is nothing to grow out of again.
            if (card == null) cardFrom = LauncherState.controls.firstOrNull { it.id == next.slot } ?: LauncherState.controls.firstOrNull { it.id == "connectivity" && next in setOf(Detail.Wifi, Detail.Bluetooth) }
            card = next
            spread.animateTo(1f, Motion.unfold())
        } else if (card != null) {
            spread.animateTo(0f, Motion.fold())
            card = null
            focusOpen = null
        }
    }
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragAt by remember { mutableStateOf(Offset.Zero) }
    var resizeId by remember { mutableStateOf<String?>(null) }
    var stretch by remember { mutableStateOf(Offset.Zero) }
    val leaf = remember { Animatable(0f) }
    fun turnTo(page: Int, speed: Float = 0f) {
        scope.launch { leaf.animateTo(page.toFloat(), Motion.leaf(), speed) }
    }
    // How things would look if the finger let go now. Saved only when it does.
    var preview by remember { mutableStateOf<List<ControlSlot>?>(null) }
    LaunchedEffect(visible) {
        if (!visible) {
            editing = false
            gallery = false
            player = false
            detail = null
            card = null
            spread.snapTo(0f)
            PhoneControls.note = null
            dragId = null
            resizeId = null
            preview = null
            leaf.snapTo(0f)
        }
    }
    BackHandler(enabled = visible && (editing || gallery || player || detail != null)) {
        if (detail != null) detail = if (detail == Detail.Wifi || detail == Detail.Bluetooth) Detail.Connectivity.takeIf { cardFrom?.id == "connectivity" } else null else if (player) player = false else if (gallery) gallery = false else editing = false
    }

    val latestClose by rememberUpdatedState(onClose)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestRelease by rememberUpdatedState(onRelease)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = {
                        // On its side there is no room to move things about.
                        if (size.width < size.height) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            editing = true
                        }
                    },
                    onTap = { if (editing) editing = false else latestClose() }
                )
            }
            .pointerInput(Unit) {
                // From the bottom edge the panel follows the finger away. Anywhere else the pages turn.
                val tracker = FingerSpeed()
                var fromEdge = false
                var closing: Boolean? = null
                detectVerticalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        fromEdge = it.y > size.height * 0.88f
                        closing = null
                    },
                    onDragEnd = {
                        val speed = tracker.calculateVelocity().y
                        if (closing == true) latestRelease(speed) else if (closing == false) {
                            val flick = -speed / size.height
                            turnTo((leaf.value + flick * 0.22f).roundToInt().coerceIn(0, leafIcons.lastIndex), flick)
                        }
                    },
                    onDragCancel = { if (closing == true) latestRelease(0f) else if (closing == false) turnTo(leaf.value.roundToInt()) }
                ) { change, amount ->
                    if (editing || gallery || player || detail != null) return@detectVerticalDragGestures
                    // On its side everything is on one page, and any pull puts it away.
                    if (size.width > size.height) fromEdge = true
                    tracker.addPosition(change.uptimeMillis, change.position)
                    val away = closing ?: (fromEdge || (amount > 0f && leaf.value < 0.01f) || (amount < 0f && leaf.value > leafIcons.lastIndex - 0.01f))
                    closing = away
                    if (away) latestDrag(amount) else {
                        scope.launch { leaf.snapTo((leaf.value - amount / size.height).coerceIn(0f, leafIcons.lastIndex.toFloat())) }
                    }
                }
            }
    ) {
        val lying = maxWidth > maxHeight
        val shown = if (lying) remember(slots) { sideways(slots) } else preview ?: slots
        val gap = pt(Ios.MODULE_GAP)
        val top = if (lying) 52.dp else maxOf(pt(Ios.MODULE_TOP), topInset + 74.dp)
        val columns = if (lying) shown.maxOfOrNull { it.x + it.w } ?: CONTROL_COLUMNS else CONTROL_COLUMNS
        val cell = if (lying) minOf((maxHeight - top - 24.dp - gap * (SIDEWAYS_ROWS - 1)) / SIDEWAYS_ROWS, (maxWidth - 80.dp - gap * (columns - 1)) / columns)
        else (maxWidth - pt(Ios.MODULE_SIDE) * 2 - gap * (CONTROL_COLUMNS - 1)) / CONTROL_COLUMNS
        val pitch = cell + gap
        val side = if (lying) (maxWidth - (pitch * columns - gap)) / 2 else pt(Ios.MODULE_SIDE)
        val pitchPx = with(LocalDensity.current) { pitch.toPx() }
        val sidePx = with(LocalDensity.current) { side.toPx() }
        val topPx = with(LocalDensity.current) { top.toPx() }
        val roomForRows = ((maxHeight - top - 70.dp) / pitch).toInt().coerceAtLeast(4)

        val latestSlots by rememberUpdatedState(slots)
        val latestRoom by rememberUpdatedState(maxOf(roomForRows, controlRows(slots)))
        val lastWarning = remember { longArrayOf(0L) }

        fun corner(slot: ControlSlot) = Offset(sidePx + slot.x * pitchPx, topPx + slot.y * pitchPx)

        fun fits(next: List<ControlSlot>): Boolean {
            if (controlRows(next) <= latestRoom) return true
            if (SystemClock.uptimeMillis() - lastWarning[0] > 2500L) {
                lastWarning[0] = SystemClock.uptimeMillis()
                Toast.makeText(context, "No room left. Remove or shrink a control first.", Toast.LENGTH_SHORT).show()
            }
            return false
        }

        /** Shows an arrangement while the finger is still down. */
        fun tryOut(next: List<ControlSlot>) {
            if (next != (preview ?: latestSlots) && controlRows(next) <= latestRoom) {
                preview = next
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }

        fun keep() {
            preview?.let { LauncherState.updateControls(it) }
            preview = null
        }

        // Its own status line, which iOS moves down here from beside the island.
        ControlStatus(
            controls.isOn("rotation"), words,
            Modifier.offset(y = if (lying) 18.dp else top - pt(Ios.MODULE_TOP - Ios.MODULE_STATUS) - 10.dp).padding(horizontal = if (lying) side + 4.dp else pt(42f)).height(20.dp)
        )

        val turned by remember { derivedStateOf { leaf.value.roundToInt() } }
        val moving by remember { derivedStateOf { leaf.value != leaf.value.roundToInt().toFloat() } }

        /** Slides a page with the finger, and fades it as it goes. */
        fun Modifier.page(index: Int) = graphicsLayer {
            val away = index - leaf.value
            translationY = away * size.height
            alpha = (1f - 1.6f * abs(away)).coerceIn(0f, 1f)
        }

        if (turned == 1 || moving) {
            Box(Modifier.fillMaxSize().page(1).padding(start = side, end = side, top = top)) {
                val media = PhoneFeed.media
                if (media != null) {
                    Box(Modifier.pointerInput(Unit) { detectTapGestures { } }) {
                        FullPlayer(media, controls.audio, controls.volume, controls.setVolume) {
                            apps.firstOrNull { it.packageName == media.packageName }?.let(onLaunchApp)
                        }
                    }
                } else {
                    Box(Modifier.fillMaxWidth().height(cell * 2 + gap).glass(pt(Ios.MODULE_CORNER))) {
                        MediaTile(4, 2, controls.audio, controls.playing, visible) { if (!PhoneFeed.connected) controls.act("feed") }
                    }
                }
            }
        }
        if (turned == 2 || moving) {
            Column(
                Modifier.fillMaxSize().page(2).padding(start = side, end = side, top = top),
                verticalArrangement = Arrangement.spacedBy(pt(10f))
            ) {
                listOf("airplane", "wifi", "bluetooth", "data", "hotspot", "nfc", "location").forEach { ConnectionRow(it, controls, cell) }
            }
        }

        if (!editing && !lying) {
            // Which page this is. Each mark also turns to its page.
            Column(Modifier.align(Alignment.CenterEnd).width(pt(38f)), horizontalAlignment = Alignment.CenterHorizontally) {
                leafIcons.forEachIndexed { index, (icon, name) ->
                    Box(
                        Modifier.fillMaxWidth().height(pt(54f)).clip(CircleShape).clickable { turnTo(index) },
                        contentAlignment = Alignment.Center
                    ) { Icon(icon, name, Modifier.size(pt(17f)), Color.White.copy(alpha = if (index == turned) 1f else 0.42f)) }
                }
            }
        }

        val onFavourites = turned == 0 || moving
        // Open places show as faint circles, so it is clear where a control can go.
        if (editing) {
            Canvas(Modifier.fillMaxSize()) {
                for (row in 0 until latestRoom) {
                    for (column in 0 until CONTROL_COLUMNS) {
                        val spot = ControlSlot("", column, row, 1, 1)
                        if (shown.any { it.overlaps(spot) && it.id != dragId }) continue
                        val radius = cell.toPx() / 2f
                        val middle = corner(spot) + Offset(radius, radius)
                        val landing = dragId != null && shown.any { it.id == dragId && it.overlaps(spot) }
                        drawCircle(Color.White.copy(alpha = if (landing) 0.26f else 0.07f), radius, middle)
                    }
                }
            }
        }

        // The edit button and the power button, level with the island. Both leave while editing.
        if (!editing) Row(
            Modifier.fillMaxWidth().padding(horizontal = if (lying) 14.dp else pt(27f)).height(if (lying) 56.dp else rememberLevel() * 2),
            horizontalArrangement = if (lying) Arrangement.End else Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!lying) Box(
                Modifier.size(36.dp).clip(CircleShape).clickable {
                    turnTo(0)
                    editing = true
                },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(pt(29f)).background(Color.White.copy(alpha = 0.17f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Signs.Add, "Edit controls", Modifier.size(pt(20f)), Color.White)
                }
            }
            if (!lying && front != null) {
                // New in iOS 27: to the settings of the app that is open.
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable {
                        latestClose()
                        context.openSettingsOf(front)
                    }.semantics { contentDescription = "Settings of ${front.label}" }, contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(pt(29f)).background(Color.White.copy(alpha = 0.17f), CircleShape), contentAlignment = Alignment.Center) { AppArt(front, pt(18f)) }
                }
                Spacer(Modifier.weight(1f))
            }
            // Only the service that draws over the status bar may open the power menu.
            val service = EdgeService.running
            if (service != null) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable {
                        latestClose()
                        service.showPowerMenu()
                    },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(pt(29f)).background(Color.White.copy(alpha = 0.17f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Signs.PowerSettingsNew, "Power", Modifier.size(pt(18f)), Color.White)
                    }
                }
            }
        }

        val wiggle = if (editing) {
            rememberInfiniteTransition(label = "control_jiggle").animateFloat(
                initialValue = -0.9f,
                targetValue = 0.9f,
                animationSpec = infiniteRepeatable(tween(140, easing = LinearEasing), RepeatMode.Reverse),
                label = "control_angle"
            )
        } else {
            null
        }

        // Everything else steps back for a card.
        fun Modifier.behind() = graphicsLayer {
            val p = spread.value.coerceIn(0f, 1f)
            alpha = (1f - 1.5f * p).coerceAtLeast(0f)
            scaleX = 1f - 0.07f * p
            scaleY = scaleX
        }

        if (onFavourites) Box(Modifier.fillMaxSize().behind().page(0)) { shown.forEachIndexed { index, slot ->
            key(slot.id) {
                val move = spring<Dp>(dampingRatio = 0.8f, stiffness = 300f)
                val x = animateDpAsState(side + pitch * slot.x, move, label = "control_x")
                val y = animateDpAsState(top + pitch * slot.y, move, label = "control_y")
                val width = animateDpAsState(pitch * slot.w - gap, move, label = "control_w")
                val height = animateDpAsState(pitch * slot.h - gap, move, label = "control_h")
                val dragged = dragId == slot.id
                val resizing = resizeId == slot.id
                val latestSlot by rememberUpdatedState(slot)
                val sizes = sizesOf(slot.id)
                Box(
                    Modifier
                        .zIndex(if (dragged || resizing) 1f else 0f)
                        .offset {
                            if (dragged) {
                                IntOffset(dragAt.x.roundToInt(), dragAt.y.roundToInt())
                            } else {
                                // Rows further down hang a little lower while the panel is being pulled.
                                IntOffset(x.value.roundToPx(), y.value.roundToPx() + (tug() * slot.y * 2.5f).dp.roundToPx())
                            }
                        }
                        .size(
                            // Between two sizes the control leans toward the finger before it gives way.
                            if (resizing) (width.value + stretch.x.dp).coerceAtLeast(40.dp) else width.value,
                            if (resizing) (height.value + stretch.y.dp).coerceAtLeast(40.dp) else height.value
                        )
                        .graphicsLayer {
                            if (!dragged && !resizing) {
                                rotationZ = (wiggle?.value ?: 0f) * (if (index % 2 == 0) 1f else -1f) / maxOf(slot.w, slot.h)
                            }
                            val lift = if (dragged) 1.08f else 1f
                            scaleX = lift
                            scaleY = lift
                            alpha = if (dragged) 0.92f else 1f
                        }
                ) {
                    Tile(slot, controls, appsByKey[slot.id.removePrefix(APP_PREFIX)], cell, gap, onLaunchApp, onHold = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val more = detailOf(slot.id)
                        if (more != null) detail = more else if (!lying) editing = true
                    }) {
                        // Song details need notification access, so without it this opens the page that asks.
                        val song = PhoneFeed.media
                        // The large player is as tall as a phone that stands upright.
                        if (song != null && lying) apps.firstOrNull { it.packageName == song.packageName }?.let(onLaunchApp)
                        else if (song != null) player = true else if (!PhoneFeed.connected) controls.act("feed")
                    }
                    if (editing) {
                        // Covers the control so that touching it moves it instead of using it.
                        Box(
                            Modifier.fillMaxSize().pointerInput(slot.id) {
                                var before = emptyList<ControlSlot>()
                                var self = latestSlot
                                detectDragGestures(
                                    onDragStart = {
                                        before = latestSlots
                                        self = latestSlot
                                        dragAt = corner(self)
                                        dragId = slot.id
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragEnd = {
                                        val from = dragAt
                                        val to = corner(latestSlot)
                                        keep()
                                        scope.launch {
                                            animate(0f, 1f, animationSpec = iosFloat(0.36f, 0.8f)) { t, _ ->
                                                if (dragId == slot.id) dragAt = from + (to - from) * t
                                            }
                                            if (dragId == slot.id) dragId = null
                                        }
                                    },
                                    onDragCancel = {
                                        preview = null
                                        dragId = null
                                    }
                                ) { change, amount ->
                                    change.consume()
                                    dragAt += amount
                                    // Always worked out from the start, so controls that stepped aside step back.
                                    val column = ((dragAt.x - sidePx) / pitchPx).roundToInt()
                                    val row = ((dragAt.y - topPx) / pitchPx).roundToInt().coerceIn(0, latestRoom - self.h)
                                    tryOut(withControl(before, self.copy(x = column, y = row)))
                                }
                            }
                        )
                        val round = slot.w == 1 && slot.h == 1
                        if (sizes.size > 1) {
                            ResizeHandle(
                                radius = cornerOf(slot.w, slot.h, cell),
                                modifier = Modifier.align(Alignment.BottomEnd),
                                onStart = {
                                    resizeId = slot.id
                                    stretch = Offset.Zero
                                    latestSlots to latestSlot
                                },
                                onPull = { (before, start), pulled ->
                                    val wantW = start.w + pulled.x / pitchPx
                                    val wantH = start.h + pulled.y / pitchPx
                                    val best = sizes.minByOrNull { abs(it.first - wantW) + abs(it.second - wantH) } ?: return@ResizeHandle
                                    stretch = Offset(
                                        ((wantW - best.first) * 18f).coerceIn(-10f, 10f),
                                        ((wantH - best.second) * 18f).coerceIn(-10f, 10f)
                                    )
                                    tryOut(withControl(before, start.copy(w = best.first, h = best.second)))
                                },
                                onEnd = {
                                    keep()
                                    resizeId = null
                                },
                                onTap = {
                                    val now = latestSlot
                                    val next = sizes[(sizes.indexOf(now.w to now.h) + 1) % sizes.size]
                                    val changed = withControl(latestSlots, now.copy(w = next.first, h = next.second))
                                    if (fits(changed)) {
                                        LauncherState.updateControls(changed)
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            )
                        }
                        Box(
                            Modifier
                                .align(Alignment.TopStart)
                                .offset(x = if (round) (-3).dp else (-6).dp, y = if (round) (-3).dp else (-6).dp)
                                .size(24.dp)
                                .clickable { LauncherState.updateControls(latestSlots.filter { it.id != slot.id }) },
                            contentAlignment = Alignment.Center
                        ) { MinusBadge("Remove control") }
                    }
                }
            }
        } }

        if (editing) {
            Row(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 22.dp).clip(CircleShape)
                    .clickable { gallery = true }.padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Signs.AddCircle, null, Modifier.size(19.dp), Color.White)
                Spacer(Modifier.width(6.dp))
                Text("Add a Control", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Sheet(gallery, { gallery = false }, Modifier.zIndex(2f)) {
            Gallery(
                apps = apps,
                used = slots.map { it.id }.toSet(),
                onSearchPanel = {
                    PanelHands.running?.look(latestClose) { found, states ->
                        LauncherState.updateTiles(found)
                        PhoneControls.learn(states)
                        val words = if (found.isEmpty()) "SKUI could not read any buttons there" else "Found ${found.size} buttons. They are under Add a Control now."
                        Toast.makeText(context.applicationContext, words, Toast.LENGTH_LONG).show()
                    }
                },
                onSetUp = {
                    latestClose()
                    context.openSkuiSettings(SettingsPage.Controls)
                },
                onAdd = { id ->
                    val (w, h) = sizesOf(id).first()
                    val next = addControl(latestSlots, id, w, h)
                    if (fits(next)) {
                        LauncherState.updateControls(next)
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        gallery = false
                    }
                },
                onClose = { gallery = false }
            )
        }

        val shownCard = card
        if (shownCard != null) {
            val width = with(LocalDensity.current) { maxWidth.toPx() }
            val height = with(LocalDensity.current) { maxHeight.toPx() }
            val gapPx = with(LocalDensity.current) { gap.toPx() }
            val slot = cardFrom?.let { was -> shown.firstOrNull { it.id == was.id } ?: was } ?: ControlSlot("", 1, 2, 2, 1)
            val from = Rect(corner(slot), Size(slot.w * pitchPx - gapPx, slot.h * pitchPx - gapPx))
            // From one card to the next its edges move, too.
            // On a phone that lies on its side the whole card is made smaller, with everything in it.
            val high = if (shownCard == Detail.Focus) focusTall(Focuses.all.size, focusOpen != null, !rememberFocusAccess()) else shownCard.tall
            val shrink = if (lying) ((maxHeight - 28.dp) / pt(high)).coerceAtMost(1f) else 1f
            val wide by animateFloatAsState(with(LocalDensity.current) { minOf(pt(shownCard.wide) * shrink, maxWidth - 32.dp).toPx() }, iosFloat(0.36f, 0.9f), label = "wide")
            val tall by animateFloatAsState(
                with(LocalDensity.current) { (if (lying) pt(high) * shrink else minOf(pt(high), maxHeight - topInset - 90.dp)).toPx() }, iosFloat(0.36f, 0.9f), label = "tall"
            )
            val to = Rect(Offset((width - wide) / 2f, (height - tall) / 2f), Size(wide, tall))
            Box(Modifier.fillMaxSize().zIndex(2f).pointerInput(Unit) { detectTapGestures { detail = null } }) {
                DetailCard(spread, from, to, cornerOf(slot.w, slot.h, cell), shrink, small = {
                    if (slot.id == "connectivity") ConnectivityTile(controls, cell, gap) { }
                    if (slot.id == "focus" && slot.w > 1 && slot.h == 1) FocusTile(cell, { }) { }
                }) { AnimatedContent(
                    shownCard, label = "card", modifier = Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(200, 80)) togetherWith fadeOut(tween(120)) }
                ) { which ->
                    when (which) {
                        Detail.Connectivity -> ConnectivityDetail(controls) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            detail = it
                        }
                        Detail.Wifi -> WifiDetail(controls)
                        Detail.Bluetooth -> BluetoothDetail(controls)
                        Detail.Brightness -> BrightnessDetail(controls)
                        Detail.Volume -> VolumeDetail(controls)
                        Detail.TextSize -> TextSizeDetail(controls)
                        Detail.Focus -> FocusList(
                            focusOpen, { focusOpen = it }, onSettings = {
                                latestClose()
                                context.openFocus(it)
                            }, onAccess = {
                                latestClose()
                                context.openFocusAccess()
                            }, modifier = Modifier.fillMaxSize()
                        )
                    }
                } }
            }
        }

        // What could not be done, said here and not on a page of Samsung's.
        val note = PhoneControls.note
        LaunchedEffect(note) {
            if (note == null) return@LaunchedEffect
            delay(7000L)
            if (PhoneControls.note === note) PhoneControls.note = null
        }
        AnimatedVisibility(
            visible = note != null, modifier = Modifier.align(Alignment.BottomCenter).zIndex(4f).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 26.dp),
            enter = slideInVertically(Motion.sheet()) { it / 2 } + fadeIn(tween(160)), exit = fadeOut(tween(200))
        ) {
            val last = remember { arrayOfNulls<PhoneControls.Note>(1) }
            if (note != null) last[0] = note
            last[0]?.let { told ->
                Row(
                    Modifier.fillMaxWidth().glass(pt(26f)).padding(start = pt(18f), end = pt(10f), top = pt(12f), bottom = pt(12f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(told.words, color = Color.White, fontSize = ptText(14f), lineHeight = ptText(18f), modifier = Modifier.weight(1f))
                    if (told.id != null) Column(horizontalAlignment = Alignment.End) {
                        @Composable
                        fun Word(words: String, onTap: () -> Unit) = Text(
                            words, color = Color(0xFF0A84FF), fontSize = ptText(14f), fontWeight = FontWeight.SemiBold, maxLines = 1,
                            modifier = Modifier.clip(CircleShape).clickable {
                                PhoneControls.note = null
                                onTap()
                            }.padding(horizontal = pt(10f), vertical = pt(6f))
                        )
                        Word("Open Page") { controls.open(told.id) }
                        Word("Copy Details") {
                            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("SKUI", PanelHands.seen))
                        }
                    }
                }
            }
        }

        // Now Playing grows out of its tile into the full player.
        val tile = shown.firstOrNull { it.id == "media" }
        val from = TransformOrigin(
            pivotFractionX = if (tile == null) 0.5f else (tile.x + tile.w / 2f) / columns,
            pivotFractionY = if (tile == null) 0.2f else ((top + pitch * (tile.y + tile.h / 2f)) / maxHeight).coerceIn(0f, 1f)
        )
        val song = PhoneFeed.media
        LaunchedEffect(song == null) { if (song == null) player = false }
        AnimatedVisibility(
            visible = player && song != null,
            modifier = Modifier.zIndex(3f),
            enter = fadeIn(tween(90)) + scaleIn(Motion.unfold(), 0.35f, from),
            exit = fadeOut(tween(150)) + scaleOut(Motion.fold(), 0.35f, from)
        ) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = Ios.SHEET_DIM))
                    .pointerInput(Unit) { detectTapGestures { player = false } }
                    .padding(start = side, end = side, top = topInset),
                contentAlignment = Alignment.Center
            ) {
                // A touch on the card itself must not close it.
                Box(Modifier.pointerInput(Unit) { detectTapGestures { } }) {
                    PhoneFeed.media?.let { now ->
                        FullPlayer(now, controls.audio, controls.volume, controls.setVolume) {
                            apps.firstOrNull { it.packageName == now.packageName }?.let(onLaunchApp)
                        }
                    }
                }
            }
        }
    }
}

/** The curved white grip that hugs a control's corner. Drag it, or tap it to step through the sizes. */
@Composable
private fun <T> ResizeHandle(
    radius: Dp, modifier: Modifier, onStart: () -> T, onPull: (T, Offset) -> Unit, onEnd: () -> Unit, onTap: () -> Unit
) {
    val start by rememberUpdatedState(onStart)
    val pull by rememberUpdatedState(onPull)
    val end by rememberUpdatedState(onEnd)
    val tap by rememberUpdatedState(onTap)
    Canvas(
        modifier
            .offset(x = 8.dp, y = 8.dp)
            .size(32.dp)
            .pointerInput(Unit) { detectTapGestures { tap() } }
            .pointerInput(Unit) {
                var begun: T? = null
                var pulled = Offset.Zero
                detectDragGestures(
                    onDragStart = {
                        begun = start()
                        pulled = Offset.Zero
                    },
                    onDragEnd = { end() },
                    onDragCancel = { end() }
                ) { change, amount ->
                    change.consume()
                    pulled += amount
                    begun?.let { pull(it, pulled) }
                }
            }
            .semantics { contentDescription = "Resize control" }
    ) {
        // The control's own corner sits 8 dp in from this canvas's bottom right.
        val r = radius.toPx() + 1.dp.toPx()
        val right = size.width - 8.dp.toPx() + 1.dp.toPx()
        val bottom = size.height - 8.dp.toPx() + 1.dp.toPx()
        val half = if (radius > 34.dp) 17f else 19f
        drawArc(
            Color.White.copy(alpha = 0.85f),
            startAngle = 45f - half,
            sweepAngle = half * 2f,
            useCenter = false,
            topLeft = Offset(right - 2f * r, bottom - 2f * r),
            size = Size(2f * r, 2f * r),
            style = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun Tile(
    slot: ControlSlot, controls: Controls, app: InstalledApp?, cell: Dp, gap: Dp, onLaunchApp: (InstalledApp) -> Unit, onHold: () -> Unit,
    onPlayer: () -> Unit
) {
    val kind = kindOf(slot.id)
    Box(Modifier.fillMaxSize().glass(cornerOf(slot.w, slot.h, cell)), contentAlignment = Alignment.Center) {
        when {
            app != null -> Launchable(
                slot, cell, app.label, on = false, tint = Color.Transparent, onHold = onHold, onClick = { onLaunchApp(app) }
            ) { AppArt(app, it) }

            slot.id == "connectivity" -> ConnectivityTile(controls, cell, gap, onHold)

            slot.id == "media" -> MediaTile(slot.w, slot.h, controls.audio, controls.playing, controls.visible, onPlayer)

            slot.id == "brightness" ->
                Slider(cell, PanelSigns.sun, "Brightness", controls.brightness, Color(0xFFFFCC00), controls.setBrightness, onHold)

            slot.id == "volume" -> {
                val worn = rememberWorn(controls.audio, controls.visible)
                Slider(cell, worn ?: PanelSigns.sound(controls.volume), "Volume", controls.volume, VOLUME_BLUE, controls.setVolume, onHold, part = if (worn != null) 0.5f else 1f)
            }

            slot.id == "focus" && slot.w > 1 && slot.h == 1 -> FocusTile(cell, { controls.act("focus") }, onHold)

            kind != null -> {
                val on = controls.isOn(slot.id)
                val own = PanelSigns.of(slot.id, on)
                Launchable(slot, cell, if (slot.id == "focus") Focuses.now?.name ?: kind.label else kind.label, on, tintOf(slot.id), said = controls.tells(slot.id), ring = slot.id == "focus", onHold = onHold, onClick = { controls.act(slot.id) }) { size ->
                    if (slot.id == "assistant") {
                        SiriOrb(size * 0.6f)
                    } else if (slot.id == "focus") {
                        val one = Focuses.now
                        FocusSign(one?.sign ?: "moon", if (slot.w == 1) size * 1.25f else size, if (one != null) Color(one.tint) else Color.White)
                    } else {
                        // Switched on, a control turns white and its symbol takes the colour. Those drawn for it are measured by the whole round of the glass.
                        ControlSign(
                            slot.id, on, controls.due(slot.id), kind.icon, null, if (on) tintOf(slot.id) else Color.White,
                            if (own != null) Modifier.requiredSize(size * 1.25f) else Modifier.size(size * 0.6f)
                        )
                    }
                }
            }
        }
    }
}

/** With a Focus on, its sign and name, and else what there is to choose from. */
@Composable
private fun FocusTile(cell: Dp, onEnd: () -> Unit, onMore: () -> Unit) {
    val now = Focuses.now
    if (now != null) ActiveFocus(now, cell, onEnd, onMore) else RestfulFocus(cell, onMore, onMore)
}

/** Focus while none is on: what the phone could rest for, in three white rounds, its name, and the sign that there is a choice. Measured by the height of the glass. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RestfulFocus(cell: Dp, onHold: () -> Unit, onClick: () -> Unit) {
    Box(Modifier.fillMaxSize().combinedClickable(onLongClick = onHold, onClick = onClick).semantics { contentDescription = "Focus" }) {
        rests.forEach { rest ->
            val side = cell * rest.size
            Box(
                Modifier.offset(x = cell * rest.x - side / 2, y = cell * rest.y - side / 2).size(side).background(Color.White, CircleShape), contentAlignment = Alignment.Center
            ) { Icon(rest.sign, null, Modifier.size(side * rest.fill), rest.tint) }
        }
        Row(Modifier.align(Alignment.CenterStart).padding(start = cell * 0.93f), verticalAlignment = Alignment.CenterVertically) {
            Text("Focus", color = Color.White, fontSize = ptText(15.5f), lineHeight = ptText(18f), fontWeight = FontWeight.Medium, maxLines = 1)
            Spacer(Modifier.width(pt(5f)))
            Canvas(Modifier.size(pt(7.5f), pt(12f))) {
                val line = 1.6.dp.toPx()
                val up = size.height * 0.28f
                fun peak(at: Float, tip: Float) {
                    drawLine(Color.White.copy(alpha = 0.72f), Offset(0f, at), Offset(size.width / 2f, tip), line, StrokeCap.Round)
                    drawLine(Color.White.copy(alpha = 0.72f), Offset(size.width, at), Offset(size.width / 2f, tip), line, StrokeCap.Round)
                }
                peak(up, 0f)
                peak(size.height - up, size.height)
            }
        }
    }
}

private class Rest(val sign: ImageVector, val tint: Color, val x: Float, val y: Float, val size: Float, val fill: Float)

private val rests by lazy {
    listOf(
        Rest(PanelSigns.moon, Color(0xFF5E5CE6), 0.36f, 0.403f, 0.325f, 1.2f), Rest(PanelSigns.bed, Color(0xFF6A5AE8), 0.678f, 0.431f, 0.25f, 0.78f),
        Rest(PanelSigns.badge, Color(0xFF22B8C9), 0.5375f, 0.68f, 0.194f, 0.86f)
    )
}

/**
 * Three large buttons and four small ones, with the same space around and between them. As on iOS the four small ones are not
 * buttons but a sign that there is more: a touch on them, or holding anything here, opens the module up.
 */
@Composable
private fun ConnectivityTile(controls: Controls, cell: Dp, gap: Dp, onMore: () -> Unit) {
    val space = pt(14f)
    val size = (cell * 2 + gap - space * 3) / 2
    val small = pt(5.6f)
    val latest by rememberUpdatedState(onMore)
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onLongPress = { latest() }) { latest() } }, contentAlignment = Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(space)) {
            Row(horizontalArrangement = Arrangement.spacedBy(space)) {
                Toggle("airplane", controls, size, onMore)
                Toggle("quickshare", controls, size, onMore)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(space)) {
                Toggle("wifi", controls, size, onMore)
                Column(
                    Modifier.clip(RoundedCornerShape(pt(12f))).clickable(onClick = onMore).semantics { contentDescription = "More connections" },
                    verticalArrangement = Arrangement.spacedBy(small)
                ) {
                    listOf("data" to "bluetooth", "hotspot" to "location").forEach { (left, right) ->
                        Row(horizontalArrangement = Arrangement.spacedBy(small)) {
                            listOf(left, right).forEach { id ->
                                val one = (size - small) / 2
                                val on = controls.isOn(id)
                                Box(Modifier.size(one).background(if (on) tintOf(id) else Ios.moduleButton, CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(kindOf(id)!!.icon, null, Modifier.size(one * 0.5f), Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The blue of the loudspeaker, lighter than that of switches. */
internal val VOLUME_BLUE: Color get() = Circuit.tint(Color(0xFF06BEE8))

internal fun tintOf(id: String): Color = if (Circuit.on) Circuit.tint(Color.White) else when (id) {
    "torch", "focus", "dark" -> Color(0xFF5E5CE6)
    "airplane" -> Color(0xFFFF9230)
    "data", "hotspot" -> Color(0xFF30D158)
    "saver", "autobright", "eyecomfort", "extradim" -> Color(0xFFFFB800)
    "rotation", "ringer", "record", "mute" -> Color(0xFFFF453A)
    else -> Color(0xFF0A84FF)
}

/**
 * A control as a circle, a pill with its name, or a large square, depending on its size. As on iOS 27 the whole of it turns white
 * when it is on. Only Focus, with [ring], and apps keep a circle of their own inside. [said] is the second line.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Launchable(
    slot: ControlSlot, cell: Dp, label: String, on: Boolean, tint: Color, said: String? = null, ring: Boolean = false, onHold: () -> Unit, onClick: () -> Unit,
    art: @Composable (Dp) -> Unit
) {
    val lit = on && !ring
    val white = animateFloatAsState(if (lit) 1f else 0f, tween(if (lit) 110 else 200), label = "lit")
    val described = Modifier.fillMaxSize().drawBehind { if (white.value > 0f) drawRect(Color.White.copy(alpha = white.value)) }.combinedClickable(onLongClick = onHold, onClick = onClick)
        .semantics { contentDescription = if (on) "$label, on" else label }
    if (slot.w == 1 && slot.h == 1) {
        Box(described, contentAlignment = Alignment.Center) { art(cell * 0.8f) }
        return
    }
    val app = tint == Color.Transparent
    // The symbol's circle keeps the same distance from the left, top and bottom of its module.
    val round = pt(41.5f)
    val inset = (cell - round) / 2
    val badge: @Composable () -> Unit = {
        Box(
            Modifier.size(round).then(if (ring) Modifier.background(if (on) Color.White else Ios.moduleButton, CircleShape) else Modifier),
            contentAlignment = Alignment.Center
        ) { art(if (ring || app) round else round * 1.24f) }
    }
    val ink = if (lit) Color.Black else Color.White
    val words: @Composable () -> Unit = {
        Column {
            Text(
                label, color = ink.copy(alpha = if (lit) 0.78f else 1f), fontSize = ptText(15f), lineHeight = ptText(17.5f), fontWeight = FontWeight.SemiBold,
                maxLines = if (slot.h == 1 && !app) 2 else 2, overflow = TextOverflow.Ellipsis
            )
            val second = said ?: if (app || ring) null else if (on) "On" else "Off"
            if (!second.isNullOrEmpty()) Text(second, color = ink.copy(alpha = 0.6f), fontSize = ptText(13f), lineHeight = ptText(15.5f), maxLines = 1)
        }
    }
    if (slot.h == 1) {
        Row(described.padding(start = inset, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            badge()
            Spacer(Modifier.width(pt(8f)))
            words()
        }
    } else {
        Column(described.padding(inset), verticalArrangement = Arrangement.SpaceBetween) {
            badge()
            words()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Toggle(id: String, controls: Controls, size: Dp, onHold: () -> Unit) {
    val kind = kindOf(id)!!
    val on = controls.isOn(id)
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (on) tintOf(id) else Ios.moduleButton)
            // The glass around it already lights up. Android's own grey over the button would look as if it could not be used.
            .combinedClickable(remember { MutableInteractionSource() }, indication = null, onLongClick = onHold) { controls.act(id) },
        contentAlignment = Alignment.Center
    ) {
        val large = PanelSigns.of(id, on)
        // Those of the panel are measured by the whole round.
        ControlSign(
            id, on, controls.due(id), kind.icon, if (id == "quickshare") kind.label else "${kind.label}, ${if (on) "on" else "off"}", Color.White,
            Modifier.size(if (large != null) size else size * 0.5f)
        )
    }
}

/** One connection on the page that has them all: its button, its name and how things stand. */
@Composable
private fun ConnectionRow(id: String, controls: Controls, cell: Dp) {
    val kind = kindOf(id)!!
    val on = controls.isOn(id)
    val high = cell * 0.92f
    Row(
        Modifier.fillMaxWidth().height(high).glass(high / 2).clickable { controls.act(id) }.padding(horizontal = pt(12f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val round = pt(41.5f)
        Box(
            Modifier.size(round).background(if (on) tintOf(id) else Ios.moduleButton, CircleShape), contentAlignment = Alignment.Center
        ) {
            val large = PanelSigns.of(id, on)
            ControlSign(id, on, controls.due(id), kind.icon, null, Color.White, Modifier.size(if (large != null) round else round * 0.52f))
        }
        Spacer(Modifier.width(pt(11f)))
        Column {
            Text(kind.label, color = Color.White, fontSize = ptText(16f), lineHeight = ptText(19f), fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                controls.tells(id) ?: if (on) "On" else "Off", color = Color.White.copy(alpha = 0.7f), fontSize = ptText(13f), lineHeight = ptText(16f), maxLines = 1
            )
        }
    }
}

/** The light grey minus that sits on the corner of whatever can be taken away. */
@Composable
internal fun MinusBadge(label: String, modifier: Modifier = Modifier) {
    Box(
        modifier.size(pt(24f)).background(Color(0xE0D5D6E0), CircleShape).semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { Box(Modifier.width(pt(11f)).height(pt(2f)).background(Color(0xFF3A3A44), CircleShape)) }
}

/** What is worn on the ears and has the sound now, which then stands on the slider for the volume, as on an iPhone. */
@Composable
internal fun rememberWorn(audio: AudioManager, visible: Boolean): ImageVector? {
    val worn by produceState<ImageVector?>(null, visible) {
        if (visible) value = withContext(Dispatchers.Default) {
            val kinds = runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type } }.getOrDefault(emptyList())
            when {
                kinds.any { it == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it == AudioDeviceInfo.TYPE_BLE_HEADSET } -> Signs.Earbuds
                kinds.any { it == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it == AudioDeviceInfo.TYPE_WIRED_HEADSET || it == AudioDeviceInfo.TYPE_USB_HEADSET } -> Signs.Headphones
                else -> null
            }
        }
    }
    return worn
}

@Composable
internal fun Slider(
    cell: Dp, icon: ImageVector, label: String, value: Float, tint: Color, onChange: (Float) -> Unit, onHold: (() -> Unit)? = null,
    /** How much of its width the sign's square takes. Those of [PanelSigns] are measured by all of it. */
    part: Float = 1f
) {
    val latest by rememberUpdatedState(onChange)
    val latestHold by rememberUpdatedState(onHold)
    val latestValue by rememberUpdatedState(value)
    val under = remember { mutableStateOf(false) }
    TapAtEnds({ under.value }) { value }
    Box(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                // Slides from wherever it already is, so touching it never makes the level jump.
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val start = latestValue
                    under.value = true
                    var still = latestHold != null
                    while (true) {
                        // A finger that rests on it without moving asks for more than the level.
                        val event = if (!still) awaitPointerEvent() else withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { awaitPointerEvent() }
                        if (event == null) {
                            still = false
                            latestHold?.invoke()
                            continue
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (abs(change.position.y - down.position.y) > 4f) still = false
                        val next = start + (down.position.y - change.position.y) / size.height
                        if (abs(change.position.y - down.position.y) > 2f) latest(next.coerceIn(0f, 1f))
                        change.consume()
                        if (!change.pressed) break
                    }
                    under.value = false
                }
            }
    ) {
        val level = value.coerceIn(0f, 1f)
        // Measured by the width of the slider, as the signs are.
        val place = Modifier.align(Alignment.BottomCenter).padding(bottom = cell * (1f - part) / 2f).requiredSize(cell * part)
        // White on the empty track, coloured where the fill has covered it, split exactly at the level.
        Icon(icon, contentDescription = null, modifier = place, tint = Color.White)
        Box(
            Modifier.fillMaxSize().drawWithContent {
                clipRect(top = size.height * (1f - level)) { this@drawWithContent.drawContent() }
            }
        ) {
            Box(Modifier.fillMaxSize().background(Ios.moduleFill))
            Icon(icon, contentDescription = null, modifier = place, tint = tint)
        }
    }
}

/**
 * Everything that can be added: SKUI's controls by kind, the buttons of Samsung's own panel, then any installed app. What is in the
 * panel already stays in the list with a mark, so that nothing seems to be missing.
 */
@Composable
private fun Gallery(
    apps: List<InstalledApp>, used: Set<String>, onAdd: (String) -> Unit, onSearchPanel: () -> Unit, onSetUp: () -> Unit, onClose: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val wanted = query.trim()
    val here = remember { controlKinds.filter { kind -> kind.app == null || context.packageManager.getLaunchIntentForPackage(kind.app) != null } }
    val kinds = here.filter { it.answers(wanted) }
    val known = remember { controlKinds.flatMap { kind -> kind.tiles.map { it.lowercase() } }.toSet() }
    val tiles = LauncherState.tiles.filter { it.lowercase() !in known && it.contains(wanted, ignoreCase = true) }
    val openable = apps.filter { it.label.contains(wanted, ignoreCase = true) }
    Box(Modifier.imePadding()) {
        SheetCard("Add a Control", onClose, high = 0.88f) {
            Column(Modifier.fillMaxSize().padding(horizontal = pt(18f))) {
                CompositionLocalProvider(LocalGlassModule provides true) {
                    SearchField(query, "Search Controls", centred = true, onChange = { query = it }, onGo = {
                        val first = kinds.firstOrNull { it.id !in used }?.id ?: tiles.firstOrNull()?.let { TILE_PREFIX + it } ?: openable.firstOrNull()?.let { APP_PREFIX + it.key }
                        if (first != null) onAdd(first)
                    })
                }
                Bouncy(Modifier.fillMaxSize(), top = false) { LazyVerticalGrid(
                    columns = GridCells.Fixed(CONTROL_COLUMNS),
                    flingBehavior = iosFling(),
                    verticalArrangement = Arrangement.spacedBy(pt(20f)),
                    contentPadding = PaddingValues(top = pt(22f), bottom = 60.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    ControlGroup.entries.forEach { group ->
                        val shown = kinds.filter { it.group == group }
                        if (shown.isEmpty()) return@forEach
                        item(key = "group " + group.name, span = { GridItemSpan(maxLineSpan) }) { GalleryTitle(group.title) }
                        items(shown, key = { it.id }) { kind ->
                            GalleryItem(kind.label, kind.id in used, onClick = { onAdd(kind.id) }) {
                                Box(
                                    Modifier.size(pt(62f)).background(Color.White.copy(alpha = 0.1f), CircleShape), contentAlignment = Alignment.Center
                                ) { 
                                    val own = PanelSigns.of(kind.id, false)
                                    if (kind.id == "assistant") SiriOrb(pt(32f)) else Icon(own ?: kind.icon, null, Modifier.size(pt(if (own != null) 62f else 27f)), Color.White)
                                }
                            }
                        }
                    }
                    if (wanted.isEmpty() || tiles.isNotEmpty() || kinds.isEmpty()) {
                        item(key = "samsung title", span = { GridItemSpan(maxLineSpan) }) { GalleryTitle("Samsung's Own Buttons") }
                        items(tiles, key = { TILE_PREFIX + it }) { name ->
                            GalleryItem(name, TILE_PREFIX + name in used, onClick = { onAdd(TILE_PREFIX + name) }) {
                                Box(Modifier.size(pt(62f)).background(Color.White.copy(alpha = 0.1f), CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(Signs.GridView, null, Modifier.size(pt(27f)), Color.White)
                                }
                            }
                        }
                        item(key = "samsung words", span = { GridItemSpan(maxLineSpan) }) {
                            val ready = PanelHands.running != null
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(pt(22f))).background(Color.White.copy(alpha = 0.08f))
                                    .clickable { if (ready) onSearchPanel() else onSetUp() }.padding(horizontal = pt(18f), vertical = pt(13f))
                            ) {
                                Text(
                                    if (!ready) "Use Every Button of Samsung's Panel" else if (LauncherState.tiles.isEmpty()) "Find Samsung's Buttons" else "Look Again",
                                    color = Color(0xFF0A84FF), fontSize = ptText(16f), fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    if (ready) "Opens Samsung's panel for a moment and lists every button in it here, by its own name."
                                    else "Android lets no app switch Wi-Fi, mobile data or the hotspot. With one more permission SKUI presses Samsung's own buttons for you.",
                                    color = Color.White.copy(alpha = 0.62f), fontSize = ptText(13f), lineHeight = ptText(17f)
                                )
                            }
                        }
                    }
                    if (openable.isNotEmpty()) {
                        item(key = "apps title", span = { GridItemSpan(maxLineSpan) }) { GalleryTitle("Apps") }
                    }
                    items(openable, key = { APP_PREFIX + it.key }) { app ->
                        GalleryItem(app.label, APP_PREFIX + app.key in used, onClick = { onAdd(APP_PREFIX + app.key) }) { AppArt(app, pt(62f)) }
                    }
                } }
            }
        }
    }
}

@Composable
private fun GalleryTitle(words: String) {
    Text(words, color = Color.White, fontSize = ptText(16f), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = pt(4f), start = pt(6f)))
}

@Composable
private fun GalleryItem(label: String, added: Boolean, onClick: () -> Unit, art: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(enabled = !added, onClick = onClick).semantics { if (added) contentDescription = "$label, in Control Center" },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            Box(Modifier.graphicsLayer { alpha = if (added) 0.45f else 1f }) { art() }
            if (added) Box(
                Modifier.align(Alignment.TopEnd).size(pt(20f)).background(Color(0xFF30D158), CircleShape), contentAlignment = Alignment.Center
            ) { Icon(Signs.Check, null, Modifier.size(pt(14f)), Color.White) }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label, color = Color.White, fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** How everything stood at one moment. */
private class Standing(
    val playing: Boolean, val rotation: Boolean, val vibrating: Boolean, val saving: Boolean, val syncing: Boolean, val located: Boolean, val touching: Boolean, val others: Set<String>,
    val staysOn: String
)

@Composable
internal fun rememberControls(visible: Boolean, onClose: () -> Unit, onDetail: (Detail) -> Unit): Controls {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val taps = LocalTaps.current
    val torch = rememberTorch()
    val connected = rememberConnected(1000L, visible, closely = true)
    val connection by connected
    val plays = remember { mutableStateOf(false) }
    var playing by plays
    var rotationLocked by remember { mutableStateOf(false) }
    val shakes = remember { mutableStateOf(false) }
    var vibrating by shakes
    var saving by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    var located by remember { mutableStateOf(false) }
    var touching by remember { mutableStateOf(false) }
    var others by remember { mutableStateOf<Set<String>>(emptySet()) }
    var staysOn by remember { mutableStateOf("") }
    var last by remember { mutableStateOf<Pair<String, Long>?>(null) }
    val maxVolume = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    val loud = remember { mutableStateOf(0.5f) }
    var volume by loud
    val volumeHeld = remember { mutableLongStateOf(0L) }
    val bright = remember { mutableStateOf(0.5f) }
    var brightness by bright
    val seen = rememberUpdatedState(visible)
    val sight = rememberSeen()
    val latestClose by rememberUpdatedState(onClose)
    val latestDetail by rememberUpdatedState(onDetail)
    val light by rememberUpdatedState(torch)
    val sound by rememberUpdatedState(taps)

    fun system(name: String, fallback: Int) =
        runCatching { Settings.System.getInt(context.contentResolver, name, fallback) }.getOrDefault(fallback)

    // The buttons on the side of the phone move the slider too. With it in view there is no need to show the level anywhere else.
    if (visible) HearVolume()
    FollowVolume(visible, loud, volumeHeld, maxVolume) { audio.getStreamVolume(AudioManager.STREAM_MUSIC) }
    val shownHere = visible && LauncherState.controls.any { it.id == "volume" }
    DisposableEffect(shownHere) {
        if (shownHere) VolumeKeys.inPanel = true
        onDispose { if (shownHere) VolumeKeys.inPanel = false }
    }
    LaunchedEffect(visible) {
        if (visible) {
            volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
            brightness = system(Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        }
        while (visible) {
            sight.awaited()
            // Android is asked a dozen things here, each of which is a call to another process. While the panel is on its way none of them may keep a frame waiting.
            val stand = withContext(Dispatchers.Default) {
                Standing(
                    audio.isMusicActive, system(Settings.System.ACCELEROMETER_ROTATION, 1) == 0, audio.ringerMode != AudioManager.RINGER_MODE_NORMAL,
                    context.getSystemService(PowerManager::class.java).isPowerSaveMode, runCatching { ContentResolver.getMasterSyncAutomatically() }.getOrDefault(false),
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && runCatching { context.getSystemService(LocationManager::class.java).isLocationEnabled }.getOrDefault(false),
                    runCatching { NfcAdapter.getDefaultAdapter(context)?.isEnabled == true }.getOrDefault(false),
                    // Three of them also stand under the brightness, whether they are in the panel or not.
                    (LauncherState.controls.map { it.id } + listOf("dark", "eyecomfort", "autobright")).distinct().filter { PhoneControls.isOn(context, it, audio) }.toSet(),
                    PhoneControls.timeout(context)
                )
            }
            playing = stand.playing
            rotationLocked = stand.rotation
            vibrating = stand.vibrating
            saving = stand.saving
            syncing = stand.syncing
            located = stand.located
            touching = stand.touching
            others = stand.others
            staysOn = stand.staysOn
            PhoneControls.rest(500L)
        }
    }
    /** Runs [change], or asks for the permission Android wants before changing system settings. */
    fun changeSystem(change: () -> Unit) {
        if (Settings.System.canWrite(context)) {
            runCatching(change)
        } else {
            latestClose()
            context.open(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
            )
        }
    }

    val told: (String) -> Boolean = { id ->
        when (id) {
            "airplane" -> connection.airplane
            "wifi" -> connection.wifiOn
            "bluetooth" -> connection.bluetooth
            "data" -> connection.dataOn && !connection.airplane
            "hotspot" -> connection.hotspot == true
            "focus" -> Focuses.now != null
            "torch" -> light.on
            "rotation" -> rotationLocked
            "ringer" -> vibrating
            "saver" -> saving
            "sync" -> syncing
            "location" -> located
            "nfc" -> touching
            else -> id in others
        }
    }

    val stands: (String) -> Boolean = { id -> PhoneControls.pending[id] ?: told(id) }
    // What has been asked for is let go of once the phone's own word, as it is shown here, says the same.
    LaunchedEffect(visible) {
        if (visible) snapshotFlow { PhoneControls.sure.keys.filter { PhoneControls.pending[it] == told(it) } }.collect { it.forEach(PhoneControls::settle) }
    }

    return remember(context, audio) { Controls(
        audio = audio,
        connected = connected,
        plays = plays,
        seen = seen,
        shakes = shakes,
        on = stands,
        due = { id -> id in PhoneControls.pending && id !in PhoneControls.sure },
        bright = bright,
        loud = loud,
        setBrightness = { value ->
            changeSystem {
                // A finger moves far more often than there are steps, and each step goes through Android's settings.
                val step = (value * 255).toInt().coerceIn(1, 255)
                val before = (brightness * 255).toInt().coerceIn(1, 255)
                brightness = value
                if (step != before) Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, step)
            }
        },
        setVolume = { value ->
            val step = (value * maxVolume).roundToInt()
            val before = (volume * maxVolume).roundToInt()
            volume = value
            volumeHeld.longValue = SystemClock.uptimeMillis()
            if (step != before) runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0) }
        },
        act = { id ->
            last = id to SystemClock.uptimeMillis()
            sound.play(if (stands(id)) Tap.Off else Tap.On)
            when (id) {
                // As on iOS 27, its panel opens in the island as the light goes on.
                "torch" -> {
                    IslandTorch.wanted = !light.on && Front.any && LauncherState.prefs.showIsland
                    light.toggle()
                }
                "rotation" -> changeSystem {
                    Settings.System.putInt(
                        context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (rotationLocked) 1 else 0
                    )
                    rotationLocked = !rotationLocked
                }
                "ringer" -> runCatching {
                    audio.ringerMode = if (vibrating) AudioManager.RINGER_MODE_NORMAL else AudioManager.RINGER_MODE_VIBRATE
                    vibrating = !vibrating
                }
                "sync" -> runCatching {
                    ContentResolver.setMasterSyncAutomatically(!syncing)
                    syncing = !syncing
                }
                "assistant" -> {
                    latestClose()
                    context.openSiri()
                }
                "feed" -> context.openSkuiSettings(SettingsPage.Notices)
                "mixer" -> latestDetail(Detail.Volume)
                "textsize" -> latestDetail(Detail.TextSize)
                "skui" -> context.openSkuiSettings()
                "focus" -> Focuses.toggle(context)
                // As on iOS 27, a timer is set in the island, not in the clock app.
                "timer" -> if (IslandTimer.fits()) {
                    // On the Home Screen the island stands over Control Center, which stays as it is.
                    if (!Front.any) latestClose()
                    IslandTimer.open()
                } else {
                    PhoneControls.page(context, id)
                }
                "timeout" -> changeSystem {
                    PhoneControls.nextTimeout(context)
                    staysOn = PhoneControls.timeout(context)
                }
                "autobright" -> changeSystem {
                    val on = "autobright" !in others
                    PhoneControls.autoBrightness(context, on)
                    others = if (on) others + id else others - id
                }
                else -> {
                    val on = when (id) {
                        "saver" -> saving
                        "location" -> located
                        else -> id in others
                    }
                    PhoneControls.act(context, id, on, audio) { latestClose() }
                }
            }
        },
        touched = { last?.takeIf { SystemClock.uptimeMillis() - it.second < 6000L }?.first },
        said = { id ->
            PhoneControls.pending[id]?.takeIf { id !in PhoneControls.sure }?.let { if (it) "Turning On…" else "Turning Off…" } ?: when (id) {
                "focus" -> if (Focuses.now == null) null else Focuses.words(context)
                "timeout" -> staysOn
                "record" -> if (ScreenRecorder.on) "Recording" else "Off"
                "wifi" -> if (connection.wifiOn) connection.wifiName.ifEmpty { if (connection.wifi) "Connected" else "Not Connected" } else "Off"
                "bluetooth" -> if (connection.bluetooth) connection.devices.firstOrNull() ?: "On" else "Off"
                "hotspot" -> connection.hotspot?.let { if (it) "On" else "Off" } ?: ""
                in switches -> null
                else -> ""
            }
        },
        leave = { latestClose() },
        open = { id ->
            latestClose()
            PhoneControls.page(context, id)
        },
        join = { name -> PhoneControls.join(context, name) { latestClose() } },
        change = { changeSystem(it) }
    ) }
}

/** The controls that are on or off, and whose state the phone tells. */
private val switches = setOf(
    "airplane", "wifi", "bluetooth", "data", "torch", "rotation", "ringer", "saver", "sync", "location", "nfc", "dark", "autobright", "extradim", "invert",
    "colorfix", "mute", "eyecomfort", "aod"
)

/** The settings an app has for itself, if it offers any to others, and else its page in the phone's. */
internal fun Context.openSettingsOf(app: InstalledApp) {
    val own = Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(app.packageName)
    val there = runCatching { packageManager.queryIntentActivities(own, 0).firstOrNull { it.activityInfo.exported && it.activityInfo.permission == null } }.getOrNull()
    if (there != null && runCatching { startActivity(own.setClassName(there.activityInfo.packageName, there.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")))
}
