package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.input.pointer.util.VelocityTracker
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
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray

const val CONTROL_COLUMNS = 4
private const val APP_PREFIX = "app:"
private val GAP = 14.dp

/** One control: its top-left grid cell and how many cells it covers. */
data class ControlSlot(val id: String, val x: Int, val y: Int, val w: Int, val h: Int) {
    fun overlaps(other: ControlSlot) =
        x < other.x + other.w && other.x < x + w && y < other.y + other.h && other.y < y + h
}

val defaultControls = listOf(
    ControlSlot("connectivity", 0, 0, 2, 2), ControlSlot("media", 2, 0, 2, 2), ControlSlot("focus", 0, 2, 2, 1),
    ControlSlot("brightness", 2, 2, 1, 2), ControlSlot("volume", 3, 2, 1, 2), ControlSlot("torch", 0, 3, 1, 1),
    ControlSlot("timer", 1, 3, 1, 1), ControlSlot("calculator", 0, 4, 1, 1), ControlSlot("camera", 1, 4, 1, 1),
    ControlSlot("assistant", 2, 4, 1, 1), ControlSlot("settings", 3, 4, 1, 1)
)

fun controlRows(slots: List<ControlSlot>): Int = slots.maxOfOrNull { it.y + it.h } ?: 0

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

private class ControlKind(
    val id: String, val label: String, val icon: ImageVector, val sizes: List<Pair<Int, Int>> = listOf(1 to 1, 2 to 1, 2 to 2)
)

private val controlKinds = listOf(
    ControlKind("connectivity", "Connectivity", Icons.Rounded.Wifi, listOf(2 to 2)),
    ControlKind("media", "Now Playing", Icons.Rounded.MusicNote, listOf(2 to 1, 2 to 2, 4 to 1, 4 to 2)),
    ControlKind("brightness", "Brightness", Icons.Rounded.LightMode, listOf(1 to 2, 1 to 3, 2 to 2)),
    ControlKind("volume", "Volume", Icons.Rounded.VolumeUp, listOf(1 to 2, 1 to 3, 2 to 2)),
    ControlKind("focus", "Focus", Icons.Rounded.DarkMode),
    ControlKind("torch", "Flashlight", Icons.Rounded.FlashlightOn),
    ControlKind("rotation", "Rotation Lock", Icons.Rounded.ScreenRotation),
    ControlKind("ringer", "Ringer", Icons.Rounded.Notifications),
    ControlKind("airplane", "Airplane Mode", Icons.Rounded.AirplanemodeActive),
    ControlKind("wifi", "Wi-Fi", Icons.Rounded.Wifi),
    ControlKind("bluetooth", "Bluetooth", Icons.Rounded.Bluetooth),
    ControlKind("data", "Mobile Data", Icons.Rounded.SignalCellularAlt),
    ControlKind("saver", "Low Power Mode", Icons.Rounded.BatterySaver),
    ControlKind("location", "Location", Icons.Rounded.LocationOn),
    ControlKind("nfc", "NFC", Icons.Rounded.Nfc),
    ControlKind("timer", "Timer", Icons.Rounded.Timer),
    ControlKind("alarm", "Alarm", Icons.Rounded.Alarm),
    ControlKind("calculator", "Calculator", Icons.Rounded.Calculate),
    ControlKind("camera", "Camera", Icons.Rounded.PhotoCamera),
    ControlKind("assistant", "Siri", Icons.Rounded.Mic),
    ControlKind("settings", "Phone Settings", Icons.Rounded.Settings),
    ControlKind("skui", "SKUI Settings", Icons.Rounded.Tune)
)

private fun sizesOf(id: String) =
    controlKinds.firstOrNull { it.id == id }?.sizes ?: listOf(1 to 1, 2 to 1, 2 to 2)

/** Live values and actions shared by the tiles. */
private class Controls(
    val audio: AudioManager,
    val connection: Connectivity,
    val playing: Boolean,
    val visible: Boolean,
    val on: (String) -> Boolean,
    val vibrating: Boolean,
    val brightness: Float,
    val volume: Float,
    val setBrightness: (Float) -> Unit,
    val setVolume: (Float) -> Unit,
    val act: (String) -> Unit
)

/**
 * iOS-style Control Center. Hold an empty spot or tap + to edit: drag to rearrange, pull a corner to
 * resize, tap minus to remove. Android does not let apps switch the radios, so those controls show
 * the real state and open the matching system panel.
 */
@Composable
fun ControlCenter(
    apps: List<InstalledApp>,
    topInset: Dp,
    visible: Boolean,
    onLaunchApp: (InstalledApp) -> Unit,
    onClose: () -> Unit,
    onDrag: (Float) -> Unit,
    onRelease: (Float) -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val controls = rememberControls(visible, onClose)
    val appsByKey = remember(apps) { apps.associateBy { it.key } }
    val slots = LauncherState.controls.filter {
        !it.id.startsWith(APP_PREFIX) || apps.isEmpty() || it.id.removePrefix(APP_PREFIX) in appsByKey
    }

    var editing by remember { mutableStateOf(false) }
    var gallery by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf(false) }
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragAt by remember { mutableStateOf(Offset.Zero) }
    var resizeId by remember { mutableStateOf<String?>(null) }
    var stretch by remember { mutableStateOf(Offset.Zero) }
    // How things would look if the finger let go now. Saved only when it does.
    var preview by remember { mutableStateOf<List<ControlSlot>?>(null) }
    LaunchedEffect(visible) {
        if (!visible) {
            editing = false
            gallery = false
            player = false
            dragId = null
            resizeId = null
            preview = null
        }
    }
    BackHandler(enabled = visible && (editing || gallery || player)) {
        if (player) player = false else if (gallery) gallery = false else editing = false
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
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        editing = true
                    },
                    onTap = { if (editing) editing = false else latestClose() }
                )
            }
            .pointerInput(Unit) {
                // The panel follows the finger back up and keeps its speed when let go.
                val tracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = { if (!editing) latestRelease(tracker.calculateVelocity().y) },
                    onDragCancel = { if (!editing) latestRelease(0f) }
                ) { change, amount ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    if (!editing) latestDrag(amount)
                }
            }
    ) {
        val side = 28.dp
        val top = topInset + 48.dp
        val cell = (maxWidth - side * 2 - GAP * (CONTROL_COLUMNS - 1)) / CONTROL_COLUMNS
        val pitch = cell + GAP
        val pitchPx = with(LocalDensity.current) { pitch.toPx() }
        val sidePx = with(LocalDensity.current) { side.toPx() }
        val topPx = with(LocalDensity.current) { top.toPx() }
        val roomForRows = ((maxHeight - top - 110.dp) / pitch).toInt().coerceAtLeast(4)

        val shown = preview ?: slots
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

        // The edit button, then the controls themselves.
        Row(
            Modifier.fillMaxWidth().padding(start = side, end = side, top = topInset + 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).clickable {
                    if (editing) gallery = true else editing = true
                },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, "Edit controls", Modifier.size(26.dp), Color.White)
            }
            if (editing) {
                Text(
                    "Done",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).clickable { editing = false }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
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

        shown.forEachIndexed { index, slot ->
            key(slot.id) {
                val move = spring<Dp>(dampingRatio = 0.8f, stiffness = 300f)
                val x = animateDpAsState(side + pitch * slot.x, move, label = "control_x")
                val y = animateDpAsState(top + pitch * slot.y, move, label = "control_y")
                val width = animateDpAsState(pitch * slot.w - GAP, move, label = "control_w")
                val height = animateDpAsState(pitch * slot.h - GAP, move, label = "control_h")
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
                                IntOffset(x.value.roundToPx(), y.value.roundToPx())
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
                    Tile(slot, controls, appsByKey[slot.id.removePrefix(APP_PREFIX)], cell, onLaunchApp) {
                        // Song details need notification access, so without it this opens the page that asks.
                        if (PhoneFeed.media != null) player = true else if (!PhoneFeed.connected) controls.act("feed")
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
                                radius = cell / 2,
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
                                .background(Color(0xE6E5E5EA), CircleShape)
                                .clickable { LauncherState.updateControls(latestSlots.filter { it.id != slot.id }) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Remove, "Remove control", Modifier.size(17.dp), Color.Black)
                        }
                    }
                }
            }
        }

        if (editing) {
            GlassCard(24, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp)) {
                Row(
                    Modifier.clickable { gallery = true }.padding(horizontal = 22.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(20.dp), Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text("Add a Control", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        AnimatedVisibility(
            visible = gallery,
            modifier = Modifier.zIndex(2f),
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = 320f)) { it } + fadeIn(tween(120)),
            exit = slideOutVertically(tween(240)) { it } + fadeOut(tween(240))
        ) {
            Gallery(
                apps = apps,
                used = slots.map { it.id }.toSet(),
                topInset = topInset,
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

        // Now Playing grows out of its tile into the full player.
        val tile = shown.firstOrNull { it.id == "media" }
        val from = TransformOrigin(
            pivotFractionX = if (tile == null) 0.5f else (tile.x + tile.w / 2f) / CONTROL_COLUMNS,
            pivotFractionY = if (tile == null) 0.2f else ((top + pitch * (tile.y + tile.h / 2f)) / maxHeight).coerceIn(0f, 1f)
        )
        val song = PhoneFeed.media
        LaunchedEffect(song == null) { if (song == null) player = false }
        AnimatedVisibility(
            visible = player && song != null,
            modifier = Modifier.zIndex(3f),
            enter = fadeIn(tween(140)) + scaleIn(iosFloat(0.42f, 0.82f), 0.35f, from),
            exit = fadeOut(tween(200)) + scaleOut(tween(240), 0.35f, from)
        ) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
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
            Color.White,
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
    slot: ControlSlot, controls: Controls, app: InstalledApp?, cell: Dp, onLaunchApp: (InstalledApp) -> Unit,
    onPlayer: () -> Unit
) {
    val kind = controlKinds.firstOrNull { it.id == slot.id }
    // One corner for everything: half a cell, so circles, pills, sliders and squares line up.
    Box(Modifier.fillMaxSize().glass(cell / 2), contentAlignment = Alignment.Center) {
        when {
            app != null -> Launchable(
                slot, cell, app.label, on = false, tint = Color.Transparent, onClick = { onLaunchApp(app) }
            ) { AppArt(app, it) }

            slot.id == "connectivity" -> {
                // The four buttons sit closer to each other than to the rim of their module.
                val inset = cell * 0.16f
                val gap = cell * 0.12f
                val size = (cell * 2 + GAP - inset * 2 - gap) / 2
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        Toggle("airplane", controls, size)
                        Toggle("data", controls, size)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        Toggle("wifi", controls, size)
                        Toggle("bluetooth", controls, size)
                    }
                }
            }

            slot.id == "media" -> MediaTile(slot.w, slot.h, controls.audio, controls.playing, controls.visible, onPlayer)

            slot.id == "brightness" ->
                Slider(cell, Icons.Rounded.LightMode, "Brightness", controls.brightness, Color(0xFFFFCC00), controls.setBrightness)

            slot.id == "volume" ->
                Slider(cell, Icons.Rounded.VolumeUp, "Volume", controls.volume, Color(0xFF0A84FF), controls.setVolume)

            kind != null -> {
                val on = controls.on(slot.id)
                val icon = if (slot.id == "ringer" && controls.vibrating) Icons.Rounded.Vibration else kind.icon
                Launchable(slot, cell, kind.label, on, tintOf(slot.id), onClick = { controls.act(slot.id) }) { size ->
                    if (slot.id == "assistant") {
                        SiriOrb(size * 0.6f)
                    } else {
                        Icon(icon, null, Modifier.size(size * 0.52f), if (on && slot.id == "torch") Color(0xFF0A84FF) else Color.White)
                    }
                }
            }
        }
    }
}

private fun tintOf(id: String): Color = when (id) {
    "torch" -> Color.White
    "focus" -> Color(0xFF5E5CE6)
    "airplane" -> Color(0xFFFF9F0A)
    "data" -> Color(0xFF30D158)
    "saver" -> Color(0xFFFFCC00)
    "rotation", "ringer" -> Color(0xFFFF453A)
    else -> Color(0xFF0A84FF)
}

/** A control as a circle, a pill with its name, or a large square, depending on its size. */
@Composable
private fun Launchable(
    slot: ControlSlot, cell: Dp, label: String, on: Boolean, tint: Color, onClick: () -> Unit, art: @Composable (Dp) -> Unit
) {
    val described = Modifier.fillMaxSize().clickable(onClick = onClick)
        .semantics { contentDescription = if (on) "$label, on" else label }
    if (slot.w == 1 && slot.h == 1) {
        Box(described.background(if (on) tint else Color.Transparent), contentAlignment = Alignment.Center) { art(cell * 0.72f) }
        return
    }
    // The symbol's circle keeps the same distance from the left, top and bottom of its module.
    val round = cell * 0.62f
    val inset = (cell - round) / 2
    val badge: @Composable () -> Unit = {
        Box(
            Modifier.size(round).background(
                if (on) tint else if (tint == Color.Transparent) tint else Ios.moduleButton, CircleShape
            ),
            contentAlignment = Alignment.Center
        ) { art(round) }
    }
    val words: @Composable () -> Unit = {
        Column {
            Text(
                label, color = Color.White, fontSize = 15.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if (on) Text("On", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        }
    }
    if (slot.h == 1) {
        Row(described.padding(start = inset, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            badge()
            Spacer(Modifier.width(10.dp))
            words()
        }
    } else {
        Column(described.padding(inset), verticalArrangement = Arrangement.SpaceBetween) {
            badge()
            words()
        }
    }
}

@Composable
private fun Toggle(id: String, controls: Controls, size: Dp) {
    val kind = controlKinds.first { it.id == id }
    val on = controls.on(id)
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (on) tintOf(id) else Ios.moduleButton)
            .clickable { controls.act(id) },
        contentAlignment = Alignment.Center
    ) {
        Icon(kind.icon, "${kind.label}, ${if (on) "on" else "off"}", Modifier.size(size * 0.48f), Color.White)
    }
}

@Composable
private fun Slider(cell: Dp, icon: ImageVector, label: String, value: Float, tint: Color, onChange: (Float) -> Unit) {
    val latest by rememberUpdatedState(onChange)
    val latestValue by rememberUpdatedState(value)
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
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        val next = start + (down.position.y - change.position.y) / size.height
                        if (abs(change.position.y - down.position.y) > 2f) latest(next.coerceIn(0f, 1f))
                        change.consume()
                        if (!change.pressed) break
                    }
                }
            }
    ) {
        val level = value.coerceIn(0f, 1f)
        val place = Modifier.align(Alignment.BottomCenter).padding(bottom = cell * 0.3f).size(cell * 0.4f)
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

/** Everything that can be added: built-in controls first, then any installed app. */
@Composable
private fun Gallery(
    apps: List<InstalledApp>, used: Set<String>, topInset: Dp, onAdd: (String) -> Unit, onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val wanted = query.trim()
    val kinds = controlKinds.filter { it.id !in used && it.label.contains(wanted, ignoreCase = true) }
    val openable = apps.filter { APP_PREFIX + it.key !in used && it.label.contains(wanted, ignoreCase = true) }
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = topInset + 10.dp)
            .clip(RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp))
            .background(Color(0xF01C1C1E))
            .pointerInput(Unit) { detectTapGestures { } }
            .imePadding()
            .padding(start = 18.dp, end = 18.dp, top = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Add a Control", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(
                "Cancel", color = Color(0xFF0A84FF), fontSize = 17.sp,
                modifier = Modifier.clickable(onClick = onClose).padding(6.dp)
            )
        }
        SearchField(query, "Search Controls", onChange = { query = it }, onGo = {
            kinds.firstOrNull()?.let { onAdd(it.id) } ?: openable.firstOrNull()?.let { onAdd(APP_PREFIX + it.key) }
        })
        Bouncy(Modifier.fillMaxSize()) { LazyVerticalGrid(
            columns = GridCells.Fixed(CONTROL_COLUMNS),
            flingBehavior = iosFling(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(bottom = 60.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(kinds, key = { it.id }) { kind ->
                GalleryItem(kind.label, onClick = { onAdd(kind.id) }) {
                    Box(
                        Modifier.size(62.dp).background(Color.White.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) { Icon(kind.icon, null, Modifier.size(28.dp), Color.White) }
                }
            }
            items(openable, key = { APP_PREFIX + it.key }) { app ->
                GalleryItem(app.label, onClick = { onAdd(APP_PREFIX + app.key) }) { AppArt(app, 62.dp) }
            }
        } }
    }
}

@Composable
private fun GalleryItem(label: String, onClick: () -> Unit, art: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        art()
        Spacer(Modifier.height(6.dp))
        Text(
            label, color = Color.White, fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun rememberControls(visible: Boolean, onClose: () -> Unit): Controls {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val torch = rememberTorch()
    val connection = rememberConnectivity(1000L, visible)
    var playing by remember { mutableStateOf(false) }
    var rotationLocked by remember { mutableStateOf(false) }
    var vibrating by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val maxVolume = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableFloatStateOf(0.5f) }
    var brightness by remember { mutableFloatStateOf(0.5f) }

    fun system(name: String, fallback: Int) =
        runCatching { Settings.System.getInt(context.contentResolver, name, fallback) }.getOrDefault(fallback)

    LaunchedEffect(visible) {
        if (visible) {
            volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
            brightness = system(Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        }
        while (visible) {
            playing = audio.isMusicActive
            rotationLocked = system(Settings.System.ACCELEROMETER_ROTATION, 1) == 0
            vibrating = audio.ringerMode != AudioManager.RINGER_MODE_NORMAL
            saving = context.getSystemService(PowerManager::class.java).isPowerSaveMode
            delay(500L)
        }
    }
    /** Runs [change], or asks for the permission Android wants before changing system settings. */
    fun changeSystem(change: () -> Unit) {
        if (Settings.System.canWrite(context)) {
            runCatching(change)
        } else {
            onClose()
            context.open(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
            )
        }
    }

    return Controls(
        audio = audio,
        connection = connection,
        playing = PhoneFeed.media?.playing ?: playing,
        visible = visible,
        vibrating = vibrating,
        on = { id ->
            when (id) {
                "airplane" -> connection.airplane
                "wifi" -> connection.wifi
                "bluetooth" -> connection.bluetooth
                "data" -> connection.online && !connection.wifi
                "focus" -> connection.focus
                "torch" -> torch.on
                "rotation" -> rotationLocked
                "ringer" -> vibrating
                "saver" -> saving
                else -> false
            }
        },
        brightness = brightness,
        volume = volume,
        setBrightness = { value ->
            changeSystem {
                brightness = value
                Settings.System.putInt(
                    context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (value * 255).toInt().coerceIn(1, 255)
                )
            }
        },
        setVolume = { value ->
            volume = value
            runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (value * maxVolume).roundToInt(), 0) }
        },
        act = { id ->
            when (id) {
                "torch" -> torch.toggle()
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
                "assistant" -> context.openSiri()
                "feed" -> context.openSkuiSettings(SettingsPage.Notices)
                "skui" -> context.openSkuiSettings()
                // As on iOS 27, a timer is set in the island, not in the clock app.
                "timer" -> if (IslandTimer.fits()) {
                    onClose()
                    IslandTimer.open()
                } else {
                    context.openControl(id)
                }
                else -> context.openControl(id)
            }
        }
    )
}

private fun Context.openControl(id: String) {
    val intent = when (id) {
        "airplane" -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
        "wifi", "data" -> Intent(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            } else {
                Settings.ACTION_WIFI_SETTINGS
            }
        )
        "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        "focus" -> Intent("android.settings.ZEN_MODE_SETTINGS")
        "saver" -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
        "location" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        "nfc" -> Intent(Settings.ACTION_NFC_SETTINGS)
        "timer" -> Intent(AlarmClock.ACTION_SHOW_TIMERS)
        "alarm" -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
        "calculator" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
        "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        else -> Intent(Settings.ACTION_SETTINGS)
    }
    open(intent)
}
