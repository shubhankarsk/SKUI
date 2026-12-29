package com.example.glasslauncher

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.delay

private val Green = Color(0xFF30D158)
private val Orange = Color(0xFFFF9F0A)
private val Red = Color(0xFFFF453A)
private val Blue = Color(0xFF0A84FF)

/** The parts of an ongoing notification that the island can show live. */
class LiveInfo(
    val kind: LiveKind,
    /** When the clock in the notification started, or will reach zero; 0 when it has none. */
    val base: Long,
    val countsDown: Boolean,
    /** From 0 to 1, or null when the app gives no figure. */
    val progress: Float?,
    val answer: PendingIntent?,
    val hangUp: PendingIntent?
) {
    fun clockAt(now: Long): String? =
        if (base <= 0L) null else clock((if (countsDown) base - now else now - base).coerceAtLeast(0L))
}

/** In the order the island prefers them. */
enum class LiveKind { Call, Route, Timer, Music, Progress, Torch }

/** Something in the island: a notification, the music, or the flashlight. */
private class Live(val kind: LiveKind, val id: String, val notice: Notice? = null, val media: Media? = null)

/** A short announcement that widens the island and goes away by itself. */
private class Pulse(val icon: ImageVector, val color: Color, val words: String, val value: String)

/** Picks what to show: the most urgent first, then a second for the bubble, skipping what was swiped away. */
fun <T> islandPair(all: List<Pair<LiveKind, T>>, id: (T) -> String, dismissed: Set<String>, swapped: Boolean): Pair<T?, T?> {
    val shown = all.filter { id(it.second) !in dismissed }.sortedBy { it.first.ordinal }.map { it.second }.take(2)
    val ordered = if (swapped && shown.size == 2) shown.reversed() else shown
    return ordered.getOrNull(0) to ordered.getOrNull(1)
}

/** Announces charging, headphones and the ring switch as they happen. */
@Composable
private fun rememberPulse(battery: Battery): Pulse? {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    var pulse by remember { mutableStateOf<Pulse?>(null) }
    var wasCharging by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(battery.charging, battery.known) {
        if (!battery.known) return@LaunchedEffect
        if (wasCharging == false && battery.charging) {
            pulse = Pulse(Icons.Rounded.Bolt, Green, "Charging", "${battery.level}%")
        }
        wasCharging = battery.charging
    }
    DisposableEffect(Unit) {
        val since = System.currentTimeMillis()
        val ringer = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                // Android repeats the last value at once to every new listener.
                if (System.currentTimeMillis() - since < 1500L) return
                pulse = when (audio.ringerMode) {
                    AudioManager.RINGER_MODE_NORMAL -> Pulse(Icons.Rounded.NotificationsActive, Color.White, "Ring", "On")
                    AudioManager.RINGER_MODE_VIBRATE -> Pulse(Icons.Rounded.NotificationsOff, Orange, "Vibrate", "On")
                    else -> Pulse(Icons.Rounded.NotificationsOff, Red, "Silent", "On")
                }
            }
        }
        val wearable = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET
        )
        val devices = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                if (System.currentTimeMillis() - since < 1500L) return
                val device = added.firstOrNull { it.isSink && it.type in wearable } ?: return
                pulse = Pulse(Icons.Rounded.Headphones, Color.White, device.productName.toString().ifBlank { "Headphones" }, "Connected")
            }
        }
        context.registerReceiver(ringer, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION))
        audio.registerAudioDeviceCallback(devices, null)
        onDispose {
            context.unregisterReceiver(ringer)
            audio.unregisterAudioDeviceCallback(devices)
        }
    }
    LaunchedEffect(pulse) {
        if (pulse != null) {
            delay(2800L)
            pulse = null
        }
    }
    return pulse
}

/** Wall clock time that moves once a second, but only while [running]. */
@Composable
private fun rememberSecond(running: Boolean): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running) {
        while (running) {
            now = System.currentTimeMillis()
            delay(1000L - now % 1000L)
            withFrameNanos { }
        }
    }
    return now
}

/**
 * The Dynamic Island. It hugs the camera at rest, shows what is going on in the phone, and splits in two
 * when two things are. Tap or hold to open it, tap it open to go to the app, swipe it sideways to put it away.
 *
 * [resting] draws the empty island too. [locked] keeps private words and other apps out of reach.
 */
@Composable
fun DynamicIsland(
    modifier: Modifier = Modifier,
    open: MutableState<Boolean> = remember { mutableStateOf(false) },
    resting: Boolean = true,
    locked: Boolean = false,
    onActive: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val battery = rememberBattery()
    val pulse = rememberPulse(battery)
    val torch = rememberTorch()
    var expanded by open
    var dismissed by remember { mutableStateOf(emptySet<String>()) }
    var swapped by remember { mutableStateOf(false) }

    val media = PhoneFeed.media
    // Paused music stays a little while, as it does on iOS.
    var musicLingers by remember { mutableStateOf(false) }
    LaunchedEffect(media?.playing, media == null) {
        if (media?.playing == true) musicLingers = true else {
            delay(20000L)
            musicLingers = false
        }
    }
    val lives = buildList {
        PhoneFeed.notices.forEach { notice ->
            notice.live?.let { add(it.kind to Live(it.kind, notice.key, notice = notice)) }
        }
        if (media != null && (media.playing || musicLingers)) {
            add(LiveKind.Music to Live(LiveKind.Music, "music " + media.title, media = media))
        }
        if (torch.on) add(LiveKind.Torch to Live(LiveKind.Torch, "torch"))
    }
    val ids = lives.map { it.second.id }.toSet()
    // Something swiped away comes back the next time it starts.
    LaunchedEffect(ids) { dismissed = dismissed intersect ids }
    val (first, second) = islandPair(lives, { it.id }, dismissed, swapped)
    val active = first != null || pulse != null
    LaunchedEffect(active) { onActive(active) }
    LaunchedEffect(first == null) { if (first == null) expanded = false }
    LaunchedEffect(expanded) {
        if (expanded) {
            delay(8000L)
            expanded = false
        }
    }
    if (!active && !resting) return

    val shown by rememberUpdatedState(first)
    val hasSecond by rememberUpdatedState(second != null)
    val openedUp = expanded && first != null && pulse == null
    val corner by animateFloatAsState(if (openedUp) 42f else 18f, spring(dampingRatio = 0.8f, stiffness = 300f), label = "corner")

    Row(modifier) {
        val split = second != null && !openedUp && pulse == null
        // Balances the bubble, so the island itself stays centred on the camera.
        if (split) Spacer(Modifier.width(40.dp))
        IslandBody(
            corner, openedUp,
            Modifier
                .pointerInput(Unit) {
                    detectTapGestures(
                        onLongPress = {
                            if (shown != null) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                expanded = true
                            }
                        },
                        onTap = {
                            val now = shown
                            if (now == null) return@detectTapGestures
                            if (!expanded) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                expanded = true
                            } else if (!locked) {
                                expanded = false
                                context.openLive(now)
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    var total = Offset.Zero
                    detectDragGestures(
                        onDragStart = { total = Offset.Zero },
                        onDragEnd = {
                            val far = 24.dp.toPx()
                            val sideways = abs(total.x) > abs(total.y)
                            when {
                                sideways && abs(total.x) > far && !expanded ->
                                    if (hasSecond) swapped = !swapped else shown?.let { dismissed = dismissed + it.id }
                                !sideways && total.y < -far / 2f -> expanded = false
                                !sideways && total.y > far && shown != null -> expanded = true
                            }
                        }
                    ) { change, amount ->
                        change.consume()
                        total += amount
                    }
                }
        ) {
            val state = when {
                pulse != null -> pulse
                openedUp -> "open " + first?.id
                else -> first?.id ?: "rest"
            }
            AnimatedContent(
                state, contentAlignment = Alignment.TopCenter, label = "island",
                transitionSpec = {
                    val change = (fadeIn(tween(200, 70)) + scaleIn(spring(dampingRatio = 0.75f, stiffness = 320f), 0.8f)) togetherWith
                        (fadeOut(tween(110)) + scaleOut(tween(140), 0.86f))
                    // A loose spring gives the island its bounce.
                    change using SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 0.66f, stiffness = 300f) }
                }
            ) { now ->
                when {
                    now is Pulse -> PulseRow(now)
                    now == "rest" || first == null -> Spacer(Modifier.width(116.dp).height(34.dp))
                    openedUp && now is String && now.startsWith("open ") -> OpenIsland(first, audio, torch, locked) { intent ->
                        expanded = false
                        PhoneFeed.send(context, intent)
                    }
                    else -> SmallIsland(first)
                }
            }
        }
        AnimatedVisibility(
            visible = split,
            enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = 300f), 0.2f) + fadeIn(tween(120)),
            exit = scaleOut(tween(160), 0.2f) + fadeOut(tween(160))
        ) {
            Row {
                Spacer(Modifier.width(6.dp))
                IslandBody(
                    17f, false,
                    Modifier.pointerInput(Unit) {
                        detectTapGestures {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            swapped = !swapped
                            expanded = true
                        }
                    }
                ) {
                    Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) { second?.let { Leading(it) } }
                }
            }
        }
    }
}

/** The body of the island: smoked Liquid Glass, darkest around the camera, or plain black. */
@Composable
private fun IslandBody(corner: Float, large: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    val glass = LauncherState.prefs.islandGlass
    val shape = RoundedCornerShape(corner.dp)
    val skin = if (glass) Modifier.glass(corner.dp) else Modifier.clip(shape).background(Color.Black)
    val smoke = when {
        !glass -> Modifier
        large -> Modifier.background(
            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0.5f)))
        )
        else -> Modifier.background(
            Brush.horizontalGradient(
                listOf(
                    Color.Black.copy(alpha = 0.42f), Color.Black.copy(alpha = 0.9f), Color.Black.copy(alpha = 0.42f)
                )
            )
        )
    }
    Box(
        modifier
            .then(skin)
            .then(smoke)
            .semantics { contentDescription = "Dynamic Island" }
    ) { content() }
}

private fun Context.openLive(live: Live) {
    val notice = live.notice
    if (notice != null) {
        notice.open?.let { PhoneFeed.send(this, it) }
    } else {
        live.media?.let { packageManager.getLaunchIntentForPackage(it.packageName) }?.let { open(it) }
    }
}

@Composable
private fun PulseRow(pulse: Pulse) {
    Row(
        Modifier.width(262.dp).height(36.dp).padding(horizontal = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(pulse.icon, null, Modifier.size(18.dp), pulse.color)
            Spacer(Modifier.width(6.dp))
            // Long device names must not run under the camera.
            Text(
                pulse.words, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.width(76.dp)
            )
        }
        Text(pulse.value, color = pulse.color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** What fits beside the camera on the left, and in the bubble. */
@Composable
private fun Leading(live: Live) {
    val notice = live.notice
    val progress = notice?.live?.progress
    when (live.kind) {
        LiveKind.Music -> Cover(live.media, 6.dp, Modifier.size(23.dp))
        LiveKind.Call -> Icon(Icons.Rounded.Call, "Call", Modifier.size(19.dp), Green)
        LiveKind.Timer -> Icon(Icons.Rounded.Timer, "Timer", Modifier.size(19.dp), Orange)
        LiveKind.Route -> Icon(Icons.Rounded.Navigation, "Directions", Modifier.size(19.dp), Blue)
        LiveKind.Torch -> Icon(Icons.Rounded.FlashlightOn, "Flashlight", Modifier.size(19.dp), Color.White)
        LiveKind.Progress -> {
            val icon = notice?.icon
            if (icon != null) Image(icon, null, Modifier.size(22.dp)) else if (progress != null) ProgressRing(progress)
        }
    }
}

@Composable
private fun SmallIsland(live: Live) {
    val info = live.notice?.live
    val now = rememberSecond(info != null && info.base > 0L)
    val words = when (live.kind) {
        LiveKind.Call -> info?.clockAt(now) ?: "Call"
        LiveKind.Timer -> info?.clockAt(now).orEmpty()
        LiveKind.Route -> live.notice?.title.orEmpty()
        LiveKind.Torch -> "On"
        else -> ""
    }
    // Longer times and street names need more room beside the camera.
    val wide = when {
        live.kind == LiveKind.Route -> 230.dp
        words.length > 5 -> 206.dp
        else -> 176.dp
    }
    Row(
        Modifier.width(wide).height(34.dp).padding(horizontal = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Leading(live)
        when (live.kind) {
            LiveKind.Music -> SoundBars(live.media?.playing == true, Orange, Modifier.width(19.dp).height(15.dp))
            LiveKind.Progress -> info?.progress?.let { ProgressRing(it) }
            else -> Text(
                words, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = when (live.kind) {
                    LiveKind.Call -> Green
                    LiveKind.Timer -> Orange
                    else -> Color.White
                },
                modifier = if (live.kind == LiveKind.Route) Modifier.width(72.dp) else Modifier
            )
        }
    }
}

@Composable
private fun ProgressRing(progress: Float) {
    Canvas(Modifier.size(20.dp)) {
        val line = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
        val inset = 1.5.dp.toPx()
        val area = Size(size.width - 2 * inset, size.height - 2 * inset)
        drawArc(Color.White.copy(alpha = 0.25f), -90f, 360f, false, Offset(inset, inset), area, style = line)
        drawArc(Blue, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(inset, inset), area, style = line)
    }
}

/** The island opened up. The first line starts below the camera. */
@Composable
private fun OpenIsland(live: Live, audio: AudioManager, torch: Torch, locked: Boolean, onSend: (PendingIntent) -> Unit) {
    val notice = live.notice
    val info = notice?.live
    val now = rememberSecond(info != null && info.base > 0L)
    Column(
        Modifier.width(348.dp).padding(start = 20.dp, end = 20.dp, top = 40.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (live.kind == LiveKind.Music) {
            val media = live.media ?: return@Column
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Cover(media, 13.dp, Modifier.size(58.dp))
                Spacer(Modifier.width(12.dp))
                SongName(media, media.playing, 16, Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                SoundBars(media.playing, Orange, Modifier.width(24.dp).height(20.dp))
            }
            Scrubber(media)
            MediaControls(audio, media.playing, 38.dp)
            return@Column
        }
        if (live.kind == LiveKind.Torch) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.FlashlightOn, null, Modifier.size(34.dp), Color.White)
                Text(
                    "Flashlight", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(start = 12.dp)
                )
                Chip("Turn Off", Color.White.copy(alpha = 0.2f)) { torch.toggle() }
            }
            return@Column
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val picture = (if (live.kind == LiveKind.Call) notice?.picture else null) ?: notice?.icon
            if (picture != null) {
                val round = if (live.kind == LiveKind.Call) CircleShape else RoundedCornerShape(12.dp)
                Image(picture, null, Modifier.size(50.dp).clip(round))
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                // Before unlocking, only calls say who they are, as on any lock screen.
                val private = locked && live.kind != LiveKind.Call && !LauncherState.prefs.lockPreviews
                Text(
                    if (private) notice?.appName.orEmpty() else notice?.title.orEmpty(), color = Color.White, fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                val words = if (private) "" else notice?.text.orEmpty()
                if (words.isNotBlank()) {
                    Text(
                        words, color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp, lineHeight = 17.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            val time = info?.clockAt(now)
            if (time != null) {
                Text(
                    time, color = if (live.kind == LiveKind.Call) Green else Orange,
                    fontSize = if (live.kind == LiveKind.Call) 17.sp else 30.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 10.dp)
                )
            }
        }
        val progress = info?.progress
        if (progress != null) {
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(6.dp).background(Blue, CircleShape))
            }
        }
        if (live.kind == LiveKind.Call && (info?.hangUp != null || info?.answer != null)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                info.hangUp?.let { CallButton(Icons.Rounded.CallEnd, "End call", Red) { onSend(it) } }
                info.answer?.let { CallButton(Icons.Rounded.Call, "Answer", Green) { onSend(it) } }
            }
        } else if (!locked && notice != null && notice.actions.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                notice.actions.take(3).forEach { (label, intent) ->
                    Chip(label, Color.White.copy(alpha = 0.2f), Modifier.weight(1f)) { onSend(intent) }
                }
            }
        }
    }
}

@Composable
private fun Chip(label: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(CircleShape).background(color).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CallButton(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, Modifier.size(27.dp), Color.White) }
}
