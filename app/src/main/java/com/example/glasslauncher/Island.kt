package com.example.glasslauncher

import android.app.NotificationManager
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
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val Green = Color(0xFF30D158)
private val Orange = Color(0xFFFF9F0A)
private val Red = Color(0xFFFF453A)
private val Blue = Color(0xFF0A84FF)

/** How long a finished timer may keep ringing in the island. */
private const val TIMER_LINGERS = 60000L

/** Whether the island is so wide that the status bar has to leave out signal and Wi-Fi, as iOS does. */
object IslandRoom {
    var crowded by mutableStateOf(false)
}

/** Digits of one width, so a running time does not shiver. */
private val evenDigits = TextStyle(fontFeatureSettings = "tnum")

/** Fully damped, both ways: the island reaches its new shape and stops, without a bounce. */
private const val OPENS = 0.42f
private const val CLOSES = 0.34f
private val islandOpens = iosFloat(OPENS, 1f)
private val islandCloses = iosFloat(CLOSES, 1f)

/** The parts of an ongoing notification that the island can show live. */
class LiveInfo(
    val kind: LiveKind,
    /** When the clock in the notification started, or will reach zero; 0 when it has none. */
    val base: Long,
    val countsDown: Boolean,
    /** From 0 to 1, or null when the app gives no figure. */
    val progress: Float?,
    val answer: PendingIntent?,
    val hangUp: PendingIntent?,
    /** The time shown by a clock that stands still, or by an app that writes it out itself. */
    val frozen: Long? = null,
    val stopwatch: Boolean = false
) {
    /** Whether a countdown reached zero long enough ago to be forgotten. */
    fun over(now: Long): Boolean =
        kind == LiveKind.Timer && countsDown && frozen == null && base > 0L && now >= base + TIMER_LINGERS

    fun clockAt(now: Long): String? = when {
        frozen != null -> clock(frozen)
        base <= 0L -> null
        else -> clock((if (countsDown) base - now else now - base).coerceAtLeast(0L))
    }
}

/** In the order the island prefers them. */
enum class LiveKind { SetTimer, Siri, Call, Timer, Route, Music, Progress, Torch, Record }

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
    var wasLevel by remember { mutableIntStateOf(-1) }
    LaunchedEffect(battery.level, battery.known) {
        if (!battery.known) return@LaunchedEffect
        val crossed = listOf(20, 10, 5).any { wasLevel > it && battery.level <= it }
        if (crossed && !battery.charging) pulse = Pulse(Icons.Rounded.BatteryAlert, Red, "Battery", "${battery.level}%")
        wasLevel = battery.level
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
        val manager = context.getSystemService(NotificationManager::class.java)
        var quiet = manager.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
        val focus = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val on = manager.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
                if (on == quiet) return
                quiet = on
                pulse = Pulse(Icons.Rounded.DarkMode, Color(0xFF8E8CFF), "Focus", if (on) "On" else "Off")
            }
        }
        context.registerReceiver(focus, IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED))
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
            context.unregisterReceiver(focus)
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

/** How long until a clock that began, or ends, at [base] shows its next second. */
fun untilNextSecond(now: Long, base: Long, countsDown: Boolean): Long =
    if (countsDown) Math.floorMod(base - now, 1000L) + 1L else 1000L - Math.floorMod(now - base, 1000L)

/** The time now, renewed exactly when the clock in [info] changes, and never while it stands still. */
@Composable
private fun rememberSecond(info: LiveInfo?): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val base = info?.base ?: 0L
    val down = info?.countsDown == true
    val running = base > 0L && info?.frozen == null
    LaunchedEffect(running, base, down) {
        now = System.currentTimeMillis()
        while (running) {
            delay(untilNextSecond(System.currentTimeMillis(), base, down))
            withFrameNanos { }
            now = System.currentTimeMillis()
        }
    }
    return now
}

/**
 * The Dynamic Island. It hugs the camera at rest, shows what is going on in the phone, and splits in two
 * when two things are. Tap or hold to open it, tap it open to go to the app, swipe it sideways to put it away.
 *
 * [resting] draws the empty island too, and [quiet] keeps it empty. [onActive] is told how many things show: 0, 1 or 2. [locked] keeps private words and other apps out of reach.
 */
@Composable
fun DynamicIsland(
    modifier: Modifier = Modifier,
    open: MutableState<Boolean> = remember { mutableStateOf(false) },
    resting: Boolean = true,
    locked: Boolean = false,
    quiet: Boolean = false,
    onActive: (Int) -> Unit = {}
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
    val setting = IslandTimer.setting && !locked
    var wasSetting by remember { mutableStateOf(false) }
    LaunchedEffect(setting) {
        if (setting) expanded = true else if (wasSetting) expanded = false
        wasSetting = setting
    }
    // However the island is folded away, setting a timer ends with it.
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (wasOpen && !expanded) IslandTimer.close()
        wasOpen = expanded
    }
    val siri = SiriState.on
    LaunchedEffect(siri) { if (siri) expanded = false }
    // A timer that rang and was left alone does not stay at 0:00.
    var checked by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val nextEnd = PhoneFeed.notices.mapNotNull { it.live }.filter { it.kind == LiveKind.Timer && it.countsDown && it.frozen == null }
        .map { it.base + TIMER_LINGERS }.filter { it > checked }.minOrNull()
    LaunchedEffect(nextEnd) {
        checked = System.currentTimeMillis()
        if (nextEnd != null) {
            delay((nextEnd - System.currentTimeMillis()).coerceAtLeast(0L) + 20L)
            checked = System.currentTimeMillis()
        }
    }
    val lives = if (quiet) emptyList() else buildList {
        if (setting) add(LiveKind.SetTimer to Live(LiveKind.SetTimer, "set timer"))
        if (siri) add(LiveKind.Siri to Live(LiveKind.Siri, "siri"))
        PhoneFeed.notices.forEach { notice ->
            notice.live?.takeUnless { it.over(checked) }?.let { add(it.kind to Live(it.kind, notice.key, notice = notice)) }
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
    // Only SKUI's own screens can keep Samsung's volume panel away, so only there does the island show it.
    val volume = resting && VolumeKeys.showing
    val active = first != null || pulse != null || volume
    val count = if (second != null && pulse == null) 2 else if (active) 1 else 0
    LaunchedEffect(count) { onActive(count) }
    val crowded = volume || pulse != null || count == 2 || first?.kind == LiveKind.Route || first?.kind == LiveKind.Siri ||
        (first?.notice?.live?.clockAt(System.currentTimeMillis())?.length ?: 0) > 5
    LaunchedEffect(crowded) { IslandRoom.crowded = crowded }
    LaunchedEffect(first == null) { if (first == null) expanded = false }
    LaunchedEffect(expanded, setting, IslandTimer.step, torch.level) {
        if (expanded) {
            delay(if (setting) 20000L else 8000L)
            expanded = false
        }
    }
    if (!active && !resting) return

    val shown by rememberUpdatedState(first)
    val hasSecond by rememberUpdatedState(second != null)
    val openedUp = expanded && first != null && first.kind != LiveKind.Siri && (pulse == null || setting)
    val morph = if (openedUp) islandOpens else islandCloses
    val corner by animateFloatAsState(if (openedUp) Ios.ISLAND_CORNER else 18f, morph, label = "corner")
    // The island swells a little under a finger, before anything opens.
    var held by remember { mutableStateOf(false) }
    val swell = animateFloatAsState(if (held && !openedUp) 1.04f else 1f, iosFloat(0.28f, 1f), label = "swell")

    // Content on its way out keeps showing what it was, not what replaces it.
    val seen = remember { HashMap<String, Live>() }
    if (seen.size > 12) seen.clear()
    first?.let { seen[it.id] = it }

    Row(modifier) {
        val split = second != null && !openedUp && pulse == null && !volume
        // Balances the bubble, so the island itself stays centred on the camera.
        if (split) Spacer(Modifier.width(40.dp))
        IslandBody(
            corner, openedUp,
            Modifier
                .graphicsLayer {
                    scaleX = swell.value
                    scaleY = swell.value
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            held = shown != null
                            tryAwaitRelease()
                            held = false
                        },
                        onLongPress = {
                            if (shown != null && shown?.kind != LiveKind.Siri) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                expanded = true
                            }
                        },
                        onTap = {
                            val now = shown
                            if (now == null) return@detectTapGestures
                            if (now.kind == LiveKind.Siri) {
                                launchBixby(context)
                                return@detectTapGestures
                            }
                            if (now.kind == LiveKind.SetTimer) return@detectTapGestures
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
                                !sideways && total.y > far && shown != null && shown?.kind != LiveKind.Siri -> expanded = true
                            }
                        }
                    ) { change, amount ->
                        change.consume()
                        total += amount
                    }
                },
            glow = first?.kind == LiveKind.Siri && pulse == null,
            // The flashlight has the whole of its panel black, to stand out against.
            glassy = first?.kind != LiveKind.Torch
        ) {
            val state = when {
                pulse != null && !setting -> pulse
                openedUp -> "open " + first?.id
                volume -> VOLUME
                else -> first?.id ?: if (locked) LOCK else "rest"
            }
            AnimatedContent(
                state, contentAlignment = Alignment.TopCenter, label = "island",
                transitionSpec = {
                    val change = (fadeIn(tween(220, 60)) + scaleIn(iosFloat(OPENS, 1f), 0.88f)) togetherWith
                        (fadeOut(tween(130)) + scaleOut(tween(180), 0.88f))
                    val opens = targetState.let { it is String && it.startsWith("open ") }
                    change using SizeTransform(clip = false) { _, _ ->
                        iosSpring(if (opens) OPENS else CLOSES, 1f)
                    }
                }
            ) { now ->
                // Words melt into each other, rather than just fading, while the shape changes.
                val soft by transition.animateFloat({ tween(200) }, label = "soft") { if (it == EnterExitState.Visible) 0f else 1f }
                Box(
                    Modifier.graphicsLayer {
                        val radius = soft * 7.dp.toPx()
                        renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Decal) else null
                    }
                ) { when {
                    now is Pulse -> PulseRow(now)
                    else -> {
                        val name = now as String
                        val live = seen[name.removePrefix("open ")]
                        when {
                            name == VOLUME -> VolumeRow()
                            // A closed padlock beside the camera for as long as the phone is locked.
                            name == LOCK -> Box(Modifier.width(pt(146f)).height(34.dp).padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
                                Icon(Icons.Rounded.Lock, "Locked", Modifier.size(15.dp), Color.White)
                            }
                            live == null -> Spacer(Modifier.width(116.dp).height(34.dp))
                            name.startsWith("open ") -> OpenIsland(live, audio, torch, locked) { intent ->
                                // A timer's own buttons change the time in place, so the island stays open for them.
                                if (live.kind != LiveKind.Timer) expanded = false
                                PhoneFeed.send(context, intent)
                            }
                            else -> SmallIsland(live, split)
                        }
                    }
                } }
            }
        }
        AnimatedVisibility(
            visible = split,
            // The bubble pulls away from the island like a drop, and is swallowed again.
            enter = slideInHorizontally(iosSpring(OPENS, 1f)) { -it } + scaleIn(iosFloat(OPENS, 1f), 0.4f) + fadeIn(tween(110)),
            exit = slideOutHorizontally(iosSpring(CLOSES, 1f)) { -it } + scaleOut(iosFloat(CLOSES, 1f), 0.4f) + fadeOut(tween(170))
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

/** The body of the island: solid black. Opened up, its lower edge clears into Liquid Glass, if that is wanted. */
@Composable
private fun IslandBody(
    corner: Float, large: Boolean, modifier: Modifier, glow: Boolean = false, glassy: Boolean = true, content: @Composable () -> Unit
) {
    val lit by animateFloatAsState(if (glow) 1f else 0f, tween(320), label = "glow")
    val clear = animateFloatAsState(if (large && glassy && LauncherState.prefs.islandGlass) 1f else 0f, tween(260), label = "clear")
    val shape = RoundedCornerShape(corner.dp)
    val lens by remember { derivedStateOf { clear.value > 0.01f } }
    val skin = if (lens) Modifier.glass(corner.dp, lucid = true) else Modifier.clip(shape)
    val smoke = Modifier.drawBehind {
        // As on iOS 27: solid black, which over the last stretch dissolves into perfectly clear glass.
        // An island only one row high keeps its words on black.
        val fade = minOf(Ios.ISLAND_CLEAR.dp.toPx() / size.height.coerceAtLeast(1f), if (size.height < 120.dp.toPx()) 0.2f else 0.42f)
        fun black(left: Float) = Color.Black.copy(alpha = 1f - (1f - left) * clear.value.coerceIn(0f, 1f))
        drawRect(
            Brush.verticalGradient(
                0f to Color.Black, 1f - fade to Color.Black, 1f - fade * 0.55f to black(0.84f),
                1f - fade * 0.25f to black(0.42f), 1f to black(0.02f)
            )
        )
        if (clear.value > 0.01f) spectrum(clear.value.coerceIn(0f, 1f))
    }
    Box(
        modifier
            .then(skin)
            .then(smoke)
            .then(if (lit > 0.01f) Modifier.border(1.5.dp, siriBrush(lit), shape) else Modifier)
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

private const val VOLUME = "volume"
private const val LOCK = "lock"

/** The volume, across nearly the whole top of the screen, while its buttons are pressed. */
@Composable
private fun VolumeRow() {
    val level = animateFloatAsState(VolumeKeys.level, iosFloat(0.24f, 1f), label = "volume")
    Row(
        Modifier.width(pt(Ios.ISLAND_WIDTH)).height(pt(37f)).padding(horizontal = pt(14f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (VolumeKeys.level > 0f) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff, null, Modifier.size(pt(18f)), Color.White
        )
        Spacer(Modifier.width(pt(7f)))
        Text("Volume", color = Color.White, fontSize = ptText(15f), fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.weight(1f))
        Canvas(Modifier.width(pt(84f)).height(pt(6f)).semantics { contentDescription = "Volume ${(VolumeKeys.level * 100).roundToInt()} percent" }) {
            val round = CornerRadius(size.height / 2f)
            drawRoundRect(Color.White.copy(alpha = 0.28f), cornerRadius = round)
            if (level.value > 0f) {
                drawRoundRect(Color.White, size = Size(maxOf(size.height, size.width * level.value.coerceIn(0f, 1f)), size.height), cornerRadius = round)
            }
        }
    }
}

/**
 * The flashlight as iOS shows it: a torch throwing its beam up the island. Pulling up or down makes the
 * light stronger or weaker, on phones that can, and a tap switches it off.
 */
@Composable
private fun TorchPanel(torch: Torch) {
    val now by rememberUpdatedState(torch)
    val power = if (torch.levels > 1) (torch.level - 1f) / (torch.levels - 1) else 1f
    val beam = animateFloatAsState(power.coerceIn(0f, 1f), iosFloat(0.24f, 1f), label = "beam")
    Canvas(
        Modifier
            .width(pt(252f)).height(pt(290f))
            .semantics { contentDescription = "Flashlight on. Tap to turn off, slide to change its brightness" }
            .pointerInput(Unit) { detectTapGestures { now.toggle() } }
            .pointerInput(Unit) {
                var held = 1f
                detectVerticalDragGestures(onDragStart = { held = now.level.toFloat() }) { change, amount ->
                    change.consume()
                    if (now.levels > 1) {
                        held = (held - amount / size.height * 1.5f * now.levels).coerceIn(1f, now.levels.toFloat())
                        if (held.roundToInt() != now.level) now.dim(held.roundToInt())
                    }
                }
            }
    ) {
        val unit = size.width / 252f
        val lens = Offset(size.width / 2f, 196f * unit)
        // The cone begins inside the head, so that the light leaves the lens at its full width.
        val source = lens + Offset(0f, 13f * unit)
        val reach = (82f + 54f * beam.value) * unit
        val area = Size(reach * 2f, reach * 2f)
        val corner = source - Offset(reach, reach)
        val power = 0.6f + 0.4f * beam.value
        // A blue fringe, then white over it, fading before they meet the arc.
        listOf(Triple(47f, 0.6f, Color(0xFF9DBEFF)), Triple(42f, 0.95f, Color.White)).forEach { (half, strength, color) ->
            drawArc(
                Brush.radialGradient(
                    0f to color.copy(alpha = strength * power), 0.32f to color.copy(alpha = strength * power * 0.9f),
                    0.6f to color.copy(alpha = strength * power * 0.35f), 0.94f to color.copy(alpha = 0f),
                    center = source, radius = reach
                ),
                startAngle = -90f - half, sweepAngle = half * 2f, useCenter = true, topLeft = corner, size = area
            )
        }
        drawArc(
            Color.White.copy(alpha = 0.7f), startAngle = -138f, sweepAngle = 96f, useCenter = false, topLeft = corner, size = area,
            style = Stroke(1.6f * unit, cap = StrokeCap.Round)
        )
        // The torch itself: a wide head, a neck, and a body with its switch.
        val head = Path().apply {
            moveTo(lens.x - 15f * unit, lens.y + 4f * unit)
            lineTo(lens.x + 15f * unit, lens.y + 4f * unit)
            lineTo(lens.x + 15f * unit, lens.y + 12f * unit)
            lineTo(lens.x + 9.5f * unit, lens.y + 21f * unit)
            lineTo(lens.x - 9.5f * unit, lens.y + 21f * unit)
            lineTo(lens.x - 15f * unit, lens.y + 12f * unit)
            close()
        }
        drawPath(head, Color.White)
        drawRoundRect(
            Color.White, Offset(lens.x - 9.5f * unit, lens.y + 19f * unit), Size(19f * unit, 45f * unit), CornerRadius(4f * unit)
        )
        drawRoundRect(
            Color.Black.copy(alpha = 0.75f), Offset(lens.x - 2.5f * unit, lens.y + 28f * unit), Size(5f * unit, 10f * unit),
            CornerRadius(2.5f * unit)
        )
    }
}

/** A running timer in one row, as iOS has it: round buttons on the left, the time large on the right. */
@Composable
private fun TimerRow(notice: Notice, info: LiveInfo?, now: Long, locked: Boolean, onSend: (PendingIntent) -> Unit) {
    Row(
        Modifier.width(pt(Ios.ISLAND_WIDTH)).height(pt(88f)).padding(start = pt(18f), end = pt(22f), top = pt(6f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!locked) notice.actions.take(2).forEach { (label, intent) ->
            TimerButton(label) { onSend(intent) }
            Spacer(Modifier.width(pt(9f)))
        }
        val time = info?.clockAt(now) ?: "–:––"
        Text(
            if (info?.stopwatch == true) "Stopwatch" else "Timer", color = Orange, fontSize = ptText(15f),
            fontWeight = FontWeight.Medium, maxLines = 1, textAlign = TextAlign.End,
            modifier = Modifier.weight(1f).align(Alignment.Bottom).padding(end = pt(7f), bottom = pt(27f))
        )
        Text(
            time, color = Orange, fontSize = ptText(if (time.length > 5) 33f else 42f), fontWeight = FontWeight.Light,
            maxLines = 1, style = evenDigits
        )
    }
}

/** A screen recording, with the red button that ends it. Samsung's notice stops the recording when it is opened. */
@Composable
private fun RecordRow(notice: Notice, time: String?, locked: Boolean, onSend: (PendingIntent) -> Unit) {
    val stop = notice.actions.firstOrNull { (label, _) -> "stop" in label.lowercase() }?.second
        ?: notice.open?.takeIf { "stop" in (notice.title + notice.text).lowercase() }
    Row(
        Modifier.width(pt(Ios.ISLAND_WIDTH)).height(pt(88f)).padding(start = pt(22f), end = pt(18f), top = pt(6f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Screen Recording", color = Color.White, fontSize = ptText(17f), fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (time != null) Text(time, color = Red, fontSize = ptText(17f), fontWeight = FontWeight.Medium, maxLines = 1, style = evenDigits)
        }
        if (stop != null && !locked) {
            Box(
                Modifier.size(pt(50f)).border(pt(3f), Color.White.copy(alpha = 0.9f), CircleShape).clip(CircleShape).clickable { onSend(stop) }
                    .semantics { contentDescription = "Stop recording" },
                contentAlignment = Alignment.Center
            ) { Box(Modifier.size(pt(19f)).background(Red, RoundedCornerShape(pt(5f)))) }
        }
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
        LiveKind.Siri -> TurningOrb(23.dp)
        LiveKind.SetTimer -> Icon(Icons.Rounded.Timer, "Timer", Modifier.size(19.dp), Orange)
        LiveKind.Record -> Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(11.dp).background(Red, CircleShape))
        }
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
private fun SmallIsland(live: Live, paired: Boolean) {
    val info = live.notice?.live
    val now = rememberSecond(info)
    val words = when (live.kind) {
        LiveKind.Call -> info?.clockAt(now) ?: "Call"
        LiveKind.Siri -> "Siri"
        LiveKind.Timer -> info?.clockAt(now) ?: "Timer"
        LiveKind.Record -> info?.clockAt(now) ?: "Rec"
        LiveKind.Route -> live.notice?.title.orEmpty()
        LiveKind.Torch -> "On"
        LiveKind.Progress -> info?.clockAt(now).orEmpty()
        else -> ""
    }
    // Longer times and street names need more room beside the camera.
    val wide = when {
        live.kind == LiveKind.Route -> if (paired) 190.dp else 230.dp
        live.kind == LiveKind.Siri -> if (paired) 184.dp else 208.dp
        words.length > 5 -> if (paired) 188.dp else 206.dp
        else -> if (paired) 164.dp else 176.dp
    }
    Row(
        Modifier.width(wide).height(34.dp).padding(horizontal = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Leading(live)
        when (live.kind) {
            LiveKind.Music -> SoundBars(live.media?.playing == true, Orange, Modifier.width(19.dp).height(15.dp))
            LiveKind.Progress -> if (info?.progress != null) ProgressRing(info.progress) else {
                Text(words, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = evenDigits)
            }
            else -> Text(
                words, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = evenDigits,
                color = when (live.kind) {
                    LiveKind.Call -> Green
                    LiveKind.Record -> Red
                    LiveKind.Timer -> if (info?.frozen != null) Orange.copy(alpha = 0.6f) else Orange
                    else -> Color.White
                },
                modifier = if (live.kind == LiveKind.Route) Modifier.width(if (paired) 48.dp else 72.dp) else Modifier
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
    val now = rememberSecond(info)
    if (live.kind == LiveKind.Torch) return TorchPanel(torch)
    if (live.kind == LiveKind.Record && notice != null) return RecordRow(notice, info?.clockAt(now), locked, onSend)
    if (live.kind == LiveKind.Timer && notice != null) return TimerRow(notice, info, now, locked, onSend)
    Column(
        // The bottom is left to the clear edge, so nothing there has to be read.
        Modifier.width(pt(Ios.ISLAND_WIDTH)).padding(start = 22.dp, end = 22.dp, top = 42.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (live.kind == LiveKind.SetTimer) {
            TimerSetter()
            return@Column
        }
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
                val words = if (private || live.kind == LiveKind.Record) "" else notice?.text.orEmpty()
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

/** Light splitting into colours where the clear edge of the island bends it: blue, white, then orange. */
private fun DrawScope.spectrum(strength: Float) {
    val low = Offset(size.width / 2f, size.height)
    val wide = size.width * 0.3f
    // Round glows pressed flat against the edge.
    scale(1f, 0.1f, low) {
        listOf(
            Triple(-0.2f, Color(0xFF6FC8FF), 0.55f), Triple(0.22f, Color(0xFFFFA766), 0.4f), Triple(0f, Color.White, 0.75f)
        ).forEach { (aside, color, alpha) ->
            val middle = low + Offset(size.width * aside, 0f)
            drawCircle(
                Brush.radialGradient(listOf(color.copy(alpha = alpha * strength), color.copy(alpha = 0f)), middle, wide),
                wide, middle
            )
        }
    }
}

/** Orange for carrying on or pausing, grey for ending, with the sign that belongs to the app's own label. */
@Composable
private fun TimerButton(label: String, onClick: () -> Unit) {
    val word = label.lowercase()
    val (icon, main) = when {
        "pause" in word || "stop" in word -> Icons.Rounded.Pause to true
        "resume" in word || "start" in word || "continue" in word -> Icons.Rounded.PlayArrow to true
        "cancel" in word || "dismiss" in word || "delete" in word -> Icons.Rounded.Close to false
        "lap" in word -> Icons.Rounded.Flag to false
        "reset" in word -> Icons.Rounded.Refresh to false
        else -> null to false
    }
    if (icon == null) {
        Chip(label, Color.White.copy(alpha = 0.2f), onClick = onClick)
        return
    }
    Box(
        Modifier.size(50.dp).clip(CircleShape)
            .background(if (main) Orange.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.22f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, Modifier.size(27.dp), if (main) Orange else Color.White) }
}

@Composable
private fun CallButton(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, Modifier.size(27.dp), Color.White) }
}
