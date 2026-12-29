package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

const val CONTROL_COLUMNS = 4
private const val APP_PREFIX = "app:"
private val GAP = 14.dp

/** One control and how many grid cells it covers. */
data class ControlSlot(val id: String, val w: Int, val h: Int)

val defaultControls = listOf(
    ControlSlot("connectivity", 2, 2), ControlSlot("media", 2, 2), ControlSlot("focus", 2, 1),
    ControlSlot("brightness", 1, 2), ControlSlot("volume", 1, 2), ControlSlot("torch", 1, 1),
    ControlSlot("timer", 1, 1), ControlSlot("calculator", 1, 1), ControlSlot("camera", 1, 1),
    ControlSlot("assistant", 1, 1), ControlSlot("settings", 1, 1)
)

/** Gives each control the first free place that fits it, in order, like icons on a Home Screen. */
fun packControls(slots: List<ControlSlot>): Map<String, IntOffset> {
    val taken = HashSet<IntOffset>()
    return slots.associate { slot ->
        var row = 0
        var column = 0
        while (true) {
            val cells = (0 until slot.h).flatMap { dy -> (0 until slot.w).map { dx -> IntOffset(column + dx, row + dy) } }
            if (column + slot.w <= CONTROL_COLUMNS && cells.none { it in taken }) {
                taken += cells
                break
            }
            column++
            if (column + slot.w > CONTROL_COLUMNS) {
                column = 0
                row++
            }
        }
        slot.id to IntOffset(column, row)
    }
}

fun controlRows(slots: List<ControlSlot>): Int {
    val places = packControls(slots)
    return slots.maxOfOrNull { (places[it.id]?.y ?: 0) + it.h } ?: 0
}

fun controlsToJson(slots: List<ControlSlot>): String =
    JSONArray().also { out -> slots.forEach { out.put("${it.w}|${it.h}|${it.id}") } }.toString()

fun controlsFromJson(text: String): List<ControlSlot>? = runCatching {
    val array = JSONArray(text)
    (0 until array.length()).map { i ->
        val (w, h, id) = array.getString(i).split("|", limit = 3)
        ControlSlot(id, w.toInt().coerceIn(1, CONTROL_COLUMNS), h.toInt().coerceIn(1, 4))
    }.distinctBy { it.id }
}.getOrNull()

private class ControlKind(
    val id: String, val label: String, val icon: ImageVector, val sizes: List<Pair<Int, Int>> = listOf(1 to 1, 2 to 1, 2 to 2)
)

private val controlKinds = listOf(
    ControlKind("connectivity", "Connectivity", Icons.Rounded.Wifi, listOf(2 to 2)),
    ControlKind("media", "Now Playing", Icons.Rounded.MusicNote, listOf(2 to 1, 2 to 2, 4 to 1)),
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
    ControlKind("assistant", "Assistant", Icons.Rounded.Mic),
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
    // An uninstalled app leaves no hole, and comes back to its place if it is installed again.
    val slots = LauncherState.controls.filter {
        !it.id.startsWith(APP_PREFIX) || apps.isEmpty() || it.id.removePrefix(APP_PREFIX) in appsByKey
    }

    var editing by remember { mutableStateOf(false) }
    var gallery by remember { mutableStateOf(false) }
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragAt by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(visible) {
        if (!visible) {
            editing = false
            gallery = false
            dragId = null
        }
    }
    BackHandler(enabled = visible && (editing || gallery)) { if (gallery) gallery = false else editing = false }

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

        val places = packControls(slots)
        val latestSlots by rememberUpdatedState(slots)
        val latestRoom by rememberUpdatedState(roomForRows)

        fun corner(id: String): Offset {
            val at = packControls(latestSlots)[id] ?: IntOffset(0, 0)
            return Offset(sidePx + at.x * pitchPx, topPx + at.y * pitchPx)
        }

        val lastWarning = remember { longArrayOf(0L) }

        /** Saves a new arrangement, unless it would run off the screen. */
        fun arrange(next: List<ControlSlot>, explain: Boolean = false): Boolean {
            val fits = controlRows(next) <= maxOf(latestRoom, controlRows(latestSlots))
            if (fits) {
                LauncherState.updateControls(next)
            } else if (explain && SystemClock.uptimeMillis() - lastWarning[0] > 2500L) {
                lastWarning[0] = SystemClock.uptimeMillis()
                Toast.makeText(context, "No room left. Remove or shrink a control first.", Toast.LENGTH_SHORT).show()
            }
            return fits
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

        slots.forEachIndexed { index, slot ->
            key(slot.id) {
                val at = places[slot.id] ?: IntOffset(0, 0)
                val move = spring<Dp>(dampingRatio = 0.76f, stiffness = 380f)
                val x = animateDpAsState(side + pitch * at.x, move, label = "control_x")
                val y = animateDpAsState(top + pitch * at.y, move, label = "control_y")
                val width by animateDpAsState(pitch * slot.w - GAP, move, label = "control_w")
                val height by animateDpAsState(pitch * slot.h - GAP, move, label = "control_h")
                val dragged = dragId == slot.id
                Box(
                    Modifier
                        .zIndex(if (dragged) 1f else 0f)
                        .offset {
                            if (dragged) {
                                IntOffset(dragAt.x.roundToInt(), dragAt.y.roundToInt())
                            } else {
                                IntOffset(x.value.roundToPx(), y.value.roundToPx())
                            }
                        }
                        .size(width, height)
                        .graphicsLayer {
                            rotationZ = (wiggle?.value ?: 0f) * (if (index % 2 == 0) 1f else -1f) / maxOf(slot.w, slot.h)
                            val lift = if (dragged) 1.07f else 1f
                            scaleX = lift
                            scaleY = lift
                        }
                ) {
                    Tile(slot, controls, appsByKey[slot.id.removePrefix(APP_PREFIX)], cell, onLaunchApp)
                    if (editing) {
                        // Covers the control so that touching it moves it instead of using it.
                        Box(
                            Modifier.fillMaxSize().pointerInput(slot.id) {
                                var lastMove = 0L
                                detectDragGestures(
                                    onDragStart = {
                                        dragAt = corner(slot.id)
                                        dragId = slot.id
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragEnd = {
                                        val from = dragAt
                                        val to = corner(slot.id)
                                        scope.launch {
                                            animate(0f, 1f, animationSpec = spring(0.75f, 420f)) { t, _ ->
                                                dragAt = from + (to - from) * t
                                            }
                                            if (dragId == slot.id) dragId = null
                                        }
                                    },
                                    onDragCancel = { dragId = null }
                                ) { change, amount ->
                                    change.consume()
                                    dragAt += amount
                                    val current = latestSlots
                                    val self = current.firstOrNull { it.id == slot.id } ?: return@detectDragGestures
                                    val centreX = (dragAt.x - sidePx) / pitchPx + self.w / 2f
                                    val centreY = (dragAt.y - topPx) / pitchPx + self.h / 2f
                                    val spots = packControls(current)
                                    val target = current.firstOrNull { other ->
                                        val spot = spots[other.id]
                                        other.id != self.id && spot != null &&
                                            centreX > spot.x && centreX < spot.x + other.w &&
                                            centreY > spot.y && centreY < spot.y + other.h
                                    }
                                    // The pause keeps two controls from trading places over and over.
                                    if (target != null && change.uptimeMillis - lastMove > 220L) {
                                        val next = current.toMutableList()
                                        val to = current.indexOf(target)
                                        next.remove(self)
                                        next.add(to.coerceAtMost(next.size), self)
                                        if (arrange(next)) {
                                            lastMove = change.uptimeMillis
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                }
                            }
                        )
                        Box(
                            Modifier
                                .align(Alignment.TopStart)
                                .offset(x = (-7).dp, y = (-7).dp)
                                .size(26.dp)
                                .background(Color(0xFFD1D1D6), CircleShape)
                                .clickable { LauncherState.updateControls(latestSlots.filter { it.id != slot.id }) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Remove, "Remove control", Modifier.size(18.dp), Color.Black)
                        }
                        if (sizesOf(slot.id).size > 1) {
                            ResizeHandle(
                                modifier = Modifier.align(Alignment.BottomEnd),
                                pitch = pitchPx,
                                current = { latestSlots.firstOrNull { it.id == slot.id } ?: slot },
                                sizes = sizesOf(slot.id)
                            ) { w, h ->
                                val next = latestSlots.map { if (it.id == slot.id) it.copy(w = w, h = h) else it }
                                if (arrange(next, explain = true)) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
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
                    if (arrange(latestSlots + ControlSlot(id, w, h), explain = true)) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        gallery = false
                    }
                },
                onClose = { gallery = false }
            )
        }
    }
}

/** The curved grip on a control's corner. Drag it, or tap it to step through the sizes. */
@Composable
private fun ResizeHandle(
    modifier: Modifier, pitch: Float, current: () -> ControlSlot, sizes: List<Pair<Int, Int>>, onResize: (Int, Int) -> Unit
) {
    val latest by rememberUpdatedState(onResize)
    Box(
        modifier
            .offset(x = 9.dp, y = 9.dp)
            .size(34.dp)
            .pointerInput(pitch) {
                detectTapGestures {
                    val now = current()
                    val next = sizes[(sizes.indexOf(now.w to now.h) + 1) % sizes.size]
                    latest(next.first, next.second)
                }
            }
            .pointerInput(pitch) {
                var start = current()
                var pulled = Offset.Zero
                detectDragGestures(
                    onDragStart = {
                        start = current()
                        pulled = Offset.Zero
                    }
                ) { change, amount ->
                    change.consume()
                    pulled += amount
                    val wantW = start.w + pulled.x / pitch
                    val wantH = start.h + pulled.y / pitch
                    val best = sizes.minByOrNull { abs(it.first - wantW) + abs(it.second - wantH) }
                    val now = current()
                    if (best != null && best != now.w to now.h) latest(best.first, best.second)
                }
            }
            .semantics { contentDescription = "Resize control" },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(18.dp).background(Color.White, RoundedCornerShape(topStart = 4.dp, topEnd = 9.dp, bottomEnd = 18.dp, bottomStart = 9.dp)))
    }
}

@Composable
private fun Tile(
    slot: ControlSlot, controls: Controls, app: InstalledApp?, cell: Dp, onLaunchApp: (InstalledApp) -> Unit
) {
    val radius = if (slot.w == 1 || slot.h == 1) (cell / 2).value.roundToInt() else 36
    val kind = controlKinds.firstOrNull { it.id == slot.id }
    GlassCard(radius, Modifier.fillMaxSize(), Alignment.Center) {
        when {
            app != null -> Launchable(
                slot, app.label, on = false, tint = Color.Transparent, onClick = { onLaunchApp(app) }
            ) { AppArt(app, it) }

            slot.id == "connectivity" -> {
                val size = cell * 0.76f
                Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                        Toggle("airplane", controls, size)
                        Toggle("data", controls, size)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                        Toggle("wifi", controls, size)
                        Toggle("bluetooth", controls, size)
                    }
                }
            }

            slot.id == "media" -> if (slot.h == 1) {
                Box(Modifier.padding(horizontal = 10.dp)) { MediaControls(controls.audio, controls.playing, 30.dp) }
            } else {
                Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Icon(Icons.Rounded.MusicNote, null, Modifier.size(26.dp), Color.White.copy(alpha = 0.8f))
                    Text(
                        if (controls.playing) "Now Playing" else "Not Playing",
                        color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                    )
                    MediaControls(controls.audio, controls.playing, 30.dp)
                }
            }

            slot.id == "brightness" ->
                Slider(Icons.Rounded.LightMode, "Brightness", controls.brightness, Color(0xFFFFCC00), controls.setBrightness)

            slot.id == "volume" ->
                Slider(Icons.Rounded.VolumeUp, "Volume", controls.volume, Color(0xFF0A84FF), controls.setVolume)

            kind != null -> {
                val on = controls.on(slot.id)
                val icon = if (slot.id == "ringer" && controls.vibrating) Icons.Rounded.Vibration else kind.icon
                Launchable(slot, kind.label, on, tintOf(slot.id), onClick = { controls.act(slot.id) }) { size ->
                    Icon(icon, null, Modifier.size(size * 0.52f), if (on && slot.id == "torch") Color(0xFF0A84FF) else Color.White)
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
    slot: ControlSlot, label: String, on: Boolean, tint: Color, onClick: () -> Unit, art: @Composable (Dp) -> Unit
) {
    val described = Modifier.fillMaxSize().clickable(onClick = onClick)
        .semantics { contentDescription = if (on) "$label, on" else label }
    if (slot.w == 1 && slot.h == 1) {
        Box(described.background(if (on) tint else Color.Transparent), contentAlignment = Alignment.Center) { art(58.dp) }
        return
    }
    val badge: @Composable () -> Unit = {
        Box(
            Modifier.size(46.dp).background(
                if (on) tint else if (tint == Color.Transparent) tint else Color.White.copy(alpha = 0.18f), CircleShape
            ),
            contentAlignment = Alignment.Center
        ) { art(46.dp) }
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
        Row(described.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            badge()
            Spacer(Modifier.width(10.dp))
            words()
        }
    } else {
        Column(described.padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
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
            .background(if (on) tintOf(id) else Color.White.copy(alpha = 0.18f))
            .clickable { controls.act(id) },
        contentAlignment = Alignment.Center
    ) {
        Icon(kind.icon, "${kind.label}, ${if (on) "on" else "off"}", Modifier.size(size * 0.48f), Color.White)
    }
}

@Composable
private fun Slider(icon: ImageVector, label: String, value: Float, tint: Color, onChange: (Float) -> Unit) {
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
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(value.coerceIn(0f, 1f))
                .background(Color.White.copy(alpha = 0.94f))
        )
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).size(28.dp),
            tint = if (value > 0.2f) tint else Color.White
        )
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
        LazyVerticalGrid(
            columns = GridCells.Fixed(CONTROL_COLUMNS),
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
        }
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
    val cameras = remember { context.getSystemService(CameraManager::class.java) }
    val connection = rememberConnectivity(1000L, visible)
    var torchCamera by remember { mutableStateOf<String?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var rotationLocked by remember { mutableStateOf(false) }
    var vibrating by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val maxVolume = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableFloatStateOf(0.5f) }
    var brightness by remember { mutableFloatStateOf(0.5f) }

    fun system(name: String, fallback: Int) =
        runCatching { Settings.System.getInt(context.contentResolver, name, fallback) }.getOrDefault(fallback)

    // Asking the camera service is slow, so it happens in the background before the panel is needed.
    LaunchedEffect(Unit) {
        torchCamera = withContext(Dispatchers.IO) {
            runCatching {
                cameras.cameraIdList.firstOrNull {
                    val info = cameras.getCameraCharacteristics(it)
                    info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                        info.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                }
            }.getOrNull()
        }
    }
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
    DisposableEffect(torchCamera) {
        val camera = torchCamera
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == camera) torchOn = enabled
            }
        }
        if (camera != null) cameras.registerTorchCallback(callback, null)
        onDispose { if (camera != null) cameras.unregisterTorchCallback(callback) }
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
        playing = playing,
        vibrating = vibrating,
        on = { id ->
            when (id) {
                "airplane" -> connection.airplane
                "wifi" -> connection.wifi
                "bluetooth" -> connection.bluetooth
                "data" -> connection.online && !connection.wifi
                "focus" -> connection.focus
                "torch" -> torchOn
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
                "torch" -> torchCamera?.let { camera -> runCatching { cameras.setTorchMode(camera, !torchOn) } }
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
                "assistant" -> launchBixbyOrAssistant(context)
                "skui" -> context.openSkuiSettings()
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
