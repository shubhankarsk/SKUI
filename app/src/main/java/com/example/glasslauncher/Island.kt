package com.example.glasslauncher

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Green = Color(0xFF30D158)
/** The orange of iOS 26 and later, which is a little redder than before. */
private val Orange = Color(0xFFFF9230)
private val Red = Color(0xFFFF453A)
private val Blue = Color(0xFF0A84FF)

/** The lighter blue of directions. */
private val RouteBlue = Color(0xFF64D2FF)

/** The glow round it in Groblin, how wide and how strong, from the outside in. */
private val RIM = listOf(5f to 0.14f, 3f to 0.22f, 1.2f to 0.85f)

/** How long a finished timer may keep ringing in the island. */
private const val TIMER_LINGERS = 60000L

/** How high the island is at rest, and how wide. */
internal val ISLAND_REST = 36.dp
internal val ISLAND_REST_WIDE = 116.dp

/** The island with nothing in it, for SKUI's own full-screen pages that have no use for a working one. */
@Composable
internal fun RestingIsland(modifier: Modifier = Modifier) =
    Box(modifier.padding(top = rememberIslandTop()).size(ISLAND_REST_WIDE, ISLAND_REST).background(Color.Black, CircleShape))

/** What the island leaves of the top of the screen. */
object IslandRoom {
    /** 0 while it is empty. At 1 the status bar leaves out the signal, as iOS does, and at 2 the Wi-Fi as well. */
    var taken by mutableIntStateOf(0)

    /** Where it stands on SKUI's own screen, so that touches elsewhere can fold it. */
    var bounds = Rect.Zero

    /** The island that lay over the app stays for the moment in which Home comes up under it, so that there is never none. Home's own waits for that. */
    var standsIn by mutableStateOf(false)

    /** While SKUI takes a screenshot. As on an iPhone, an island with nothing in it is no part of the picture. */
    var pictured by mutableStateOf(false)
        private set

    fun stepOut() {
        pictured = true
        Handler(Looper.getMainLooper()).postDelayed({ pictured = false }, 1300L)
    }
}

/** Digits of one width, so a running time does not shiver. */
private val evenDigits = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum")

/**
 * Springs that follow an iPhone's island frame by frame: as it takes in an activity, lets go of one, and folds an
 * open panel. The panels themselves open faster, each at its own pace.
 */
private const val GROWS = 0.54f
private const val SHRINKS = 0.48f
private const val CLOSES = 0.5f
private const val GIVE = 0.85f

/** An app is as small as the island an eighth of a second after Home is first seen, so the island has to be quick. */
private const val LANDS = 0.32f

/** After the island has come down for the app itself, it has the time an iPhone takes to widen. */
private const val WIDENS = 0.44f

/** How long the island stays empty between two activities. */
private const val THROUGH = 190L

private const val TORCH_CORNER = 60f
internal const val MUSIC = "music"
private const val TORCH = "torch"
private const val OPEN = "open "
private const val REST = "rest"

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
    val stopwatch: Boolean = false,
    /** Sound rather than the screen is being recorded. */
    val voice: Boolean = false,
    /** How far an order or a ride is, as its app says. For these [base] is when it should be there. */
    val stage: Leg? = null,
    /** When this is too old to be shown, or 0. */
    val until: Long = 0L,
    /** What brings it, or what one is driven in. */
    val ride: Ride? = null
) {
    /** Whether a countdown reached zero long enough ago to be forgotten. */
    fun over(now: Long): Boolean =
        kind == LiveKind.Timer && countsDown && frozen == null && base > 0L && now >= base + TIMER_LINGERS || until in 1L..now

    fun clockAt(now: Long): String? = when {
        frozen != null -> clock(frozen)
        base <= 0L -> null
        else -> clock((if (countsDown) base - now else now - base).coerceAtLeast(0L))
    }
}

/**
 * What can be live in the island, and its [rank] there: the lower one goes first. What Settings has switched off is kept by their order, so a new one comes last.
 */
enum class LiveKind(val rank: Int) { SetTimer(0), Siri(1), Call(2), Timer(3), Route(4), Music(6), Progress(7), Torch(8), Record(9), Delivery(5), Alarm(2) }

/** Something in the island: a notification, the music, or the flashlight. */
private class Live(val kind: LiveKind, val id: String, val notice: Notice? = null, val media: Media? = null)

/** A short announcement that widens the island and goes away by itself. [card] gives it a whole row, with [level] as a battery. */
private class Pulse(
    val icon: ImageVector, val color: Color, val words: String, val value: String, val card: Boolean = false, val level: Int = -1,
    /** The sign of a Focus, by its name, in place of [icon]. */
    val focus: String? = null,
    /** Its sign is a bell, which swings, and the island with it. */
    val bell: Boolean = false
)

/**
 * How much of each countdown is left. A clock app only tells when its timer ends, so the whole is taken to be what
 * was left when SKUI first saw it, or when it was last set anew.
 */
internal object TimerSpan {
    private class Seen(val base: Long, val left: Long, val whole: Long, val still: Boolean)

    private val seen = HashMap<String, Seen>()

    fun share(key: String, base: Long, left: Long, still: Boolean): Float {
        val before = seen[key]
        // Pausing and carrying on moves the end without setting a new time.
        val same = before != null && left <= before.left + 1500L && (still || before.still || abs(base - before.base) < 2500L)
        val whole = if (same && before != null) maxOf(before.whole, left) else left
        seen[key] = Seen(base, left, whole, still)
        return if (whole <= 0L) 0f else (left / whole.toFloat()).coerceIn(0f, 1f)
    }

    fun keep(keys: Set<String>) {
        seen.keys.retainAll(keys)
    }
}

/**
 * Picks what to show: the most urgent first, then a second for the bubble, skipping what was swiped away. [front] is
 * what was chosen to stand first, which only a call, Siri or the dial may push aside. Beside music a timer takes the
 * bubble, as on an iPhone.
 */
fun <T> islandPair(all: List<Pair<LiveKind, T>>, id: (T) -> String, dismissed: Set<String>, front: String?): Pair<T?, T?> {
    val left = all.filter { id(it.second) !in dismissed }.sortedBy { it.first.rank }
    val chosen = left.firstOrNull { id(it.second) == front }
    val urgent = left.firstOrNull()?.takeIf { it.first.rank <= LiveKind.Call.rank }
    val pair = listOfNotNull(urgent, chosen).plus(left).distinctBy { id(it.second) }.take(2)
    val ordered = if (chosen == null && pair.map { it.first } == listOf(LiveKind.Timer, LiveKind.Music)) pair.reversed() else pair
    return ordered.getOrNull(0)?.second to ordered.getOrNull(1)?.second
}

/** Whether Settings lets the island announce this: 1 for the battery, 2 for headphones, 4 for Focus, 8 for the ring switch. */
private fun tells(what: Int) = LauncherState.prefs.islandQuiet and what == 0

/** Announces charging, headphones and the ring switch as they happen. */
@Composable
private fun rememberPulse(battery: Battery): Pulse? {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    var pulse by remember { mutableStateOf<Pulse?>(null) }
    var wasCharging by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(battery.charging, battery.known) {
        if (!battery.known) return@LaunchedEffect
        if (wasCharging == false && battery.charging && tells(1)) {
            pulse = Pulse(Signs.Bolt, Green, "Charging", "${battery.level}%")
        }
        wasCharging = battery.charging
    }
    // Earbuds tell their charge a moment after they connect, and only to apps that may see devices nearby.
    var heard by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(heard) {
        val name = heard ?: return@LaunchedEffect
        for (turn in 0 until 7) {
            val level = Earbuds.battery(context, name)
            val now = pulse
            if (level >= 0 && now != null && now.card && now.words == name) {
                pulse = Pulse(now.icon, now.color, now.words, now.value, card = true, level = level)
                break
            }
            delay(350L)
        }
        heard = null
    }
    var wasLevel by remember { mutableIntStateOf(-1) }
    LaunchedEffect(battery.level, battery.known) {
        if (!battery.known) return@LaunchedEffect
        val crossed = listOf(20, 10, 5).any { wasLevel > it && battery.level <= it }
        if (crossed && !battery.charging && tells(1)) pulse = Pulse(Signs.BatteryAlert, Red, "Battery", "${battery.level}%")
        wasLevel = battery.level
    }
    DisposableEffect(Unit) {
        val since = System.currentTimeMillis()
        val ringer = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                // Android repeats the last value at once to every new listener.
                if (System.currentTimeMillis() - since < 1500L || !tells(8)) return
                pulse = when (audio.ringerMode) {
                    // As on an iPhone: a bell on one side and a single word on the other. Silent Mode still shakes there, so it is the word for both.
                    AudioManager.RINGER_MODE_NORMAL -> Pulse(Signs.Notifications, Color.White, "", "Ring", bell = true)
                    else -> Pulse(Signs.NotificationsOff, Red, "", "Silent", bell = true)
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
                val name = device.productName.toString().ifBlank { "Headphones" }
                val bluetooth = device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || device.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                val icon = if (bluetooth) Signs.Earbuds else Signs.Headphones
                // Earbuds have a card of their own at the foot of the screen, and nothing else is to move meanwhile.
                if (!tells(2) || (bluetooth && BudsCard.takes(context, name))) return
                heard = name
                pulse = Pulse(icon, Color.White, name, "Connected", card = true)
            }
        }
        context.registerReceiver(ringer, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION))
        audio.registerAudioDeviceCallback(devices, null)
        onDispose {
            context.unregisterReceiver(ringer)
            audio.unregisterAudioDeviceCallback(devices)
        }
    }
    LaunchedEffect(Unit) {
        var before = Focuses.now
        snapshotFlow { Focuses.now }.collect { now ->
            val was = before
            before = now
            if (now?.id == was?.id || !tells(4)) return@collect
            val told = now ?: was ?: return@collect
            pulse = Pulse(Signs.DarkMode, lerp(Color(told.tint), Color.White, 0.3f), told.name, if (now != null) "On" else "Off", focus = told.sign)
        }
    }
    // The charge arriving late does not start the time again.
    LaunchedEffect(pulse?.words, pulse?.value) {
        if (pulse != null) {
            delay(if (pulse?.card == true) 3600L else 2800L)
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
            delay(if (info?.kind == LiveKind.Delivery) 15_000L else untilNextSecond(System.currentTimeMillis(), base, down))
            withFrameNanos { }
            now = System.currentTimeMillis()
        }
    }
    return now
}

/** There is one island, whichever screen draws it: what was put away on Home stays away over an app. */
private object IslandOrder {
    /** What was swiped away, the last of it at the end. */
    var away by mutableStateOf(emptyList<String>())

    /** What was chosen to stand first. */
    var front by mutableStateOf<String?>(null)
}

/** What a sideways swipe over the island does. */
enum class IslandSwipe { Hide, Restore, Swap, Nothing }

/**
 * As on an iPhone: a swipe towards the camera puts the activity away, one more puts the other away too, and a swipe
 * over the empty island brings back what went last. A swipe outwards brings back as well, or, with nothing put away,
 * changes the places of two. [start] is where the finger came down, from the middle, and [moved] how far it went.
 */
fun islandSwipe(start: Float, moved: Float, reach: Float, shown: Int, away: Int): IslandSwipe {
    val outwards = abs(start) < reach * 0.12f || (start < 0f) == (moved < 0f)
    return when {
        shown == 0 -> if (away > 0) IslandSwipe.Restore else IslandSwipe.Nothing
        outwards && away > 0 -> IslandSwipe.Restore
        outwards && shown > 1 -> IslandSwipe.Swap
        else -> IslandSwipe.Hide
    }
}

/**
 * The Dynamic Island. It hugs the camera at rest, shows what is going on in the phone, and splits in two
 * when two things are. Hold it to open it, tap it to go to the app. Swiped sideways it puts away what it
 * shows, one thing at a time, and swiped again when it is empty it brings that back.
 *
 * [overApps] is for the one that lies over other apps, and [quiet] keeps it empty. [onActive] is told how much shows: 0, 1 or 2 things, 3 for
 * an announcement as wide as the open island, 4 for an empty island that something can be swiped back into. [locked] keeps
 * private words and other apps out of reach.
 */
@Composable
fun DynamicIsland(
    modifier: Modifier = Modifier,
    open: MutableState<Boolean> = remember { mutableStateOf(false) },
    overApps: Boolean = false,
    locked: Boolean = false,
    padlock: Padlock = Padlock.None,
    /** Each time this counts up, the island widens for a moment: the phone has not recognised its owner. */
    shrug: Int = 0,
    quiet: Boolean = false,
    /** What it lies on is nearly black. As on an iPhone, a thin line then keeps its shape apart from that, while there is something in it. */
    dusk: Boolean = false,
    onActive: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val battery = rememberBattery()
    val pulse = rememberPulse(battery)
    val torch = rememberTorch()
    var expanded by open

    val media = PhoneFeed.playing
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
    // A timer that rang and was left alone does not stay at 0:00, and one that was put away comes back to ring.
    var checked by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val timers = PhoneFeed.notices.filter { it.live?.let { one -> one.kind == LiveKind.Timer && one.countsDown && one.frozen == null } == true }
    val nextEnd = timers.mapNotNull { it.live?.base }.flatMap { listOf(it, it + TIMER_LINGERS) }.filter { it > checked }.minOrNull()
    LaunchedEffect(nextEnd) {
        checked = System.currentTimeMillis()
        if (nextEnd != null) {
            delay((nextEnd - System.currentTimeMillis()).coerceAtLeast(0L) + 20L)
            val now = System.currentTimeMillis()
            IslandOrder.away = IslandOrder.away - timers.filter { (it.live?.base ?: Long.MAX_VALUE) in (now - 2000L)..now }.map { it.key }.toSet()
            checked = now
        }
    }
    // Switched off in its own panel, the flashlight stays there, dark, until the panel folds.
    var lamp by remember { mutableStateOf(torch.on) }
    var lampOpen by remember { mutableStateOf(false) }
    LaunchedEffect(torch.on, expanded) { lamp = torch.on || (expanded && lampOpen) }
    val lives = if (quiet) emptyList() else buildList {
        // Neither the dial nor a lamp that is off has a small form, so they go as soon as the island folds.
        if (setting && expanded) add(LiveKind.SetTimer to Live(LiveKind.SetTimer, "set timer"))
        if (siri) add(LiveKind.Siri to Live(LiveKind.Siri, "siri"))
        // Each thing that happens to an order may be a notification of its own. Only the last word on it counts.
        val told = PhoneFeed.notices + listOfNotNull(OrderPage.now)
        val latest = told.filter { it.live?.kind == LiveKind.Delivery }.groupBy { it.owner }.mapValues { (_, all) -> all.maxBy { it.time }.key }
        told.forEach { notice ->
            val live = notice.live?.takeUnless { it.over(checked) } ?: return@forEach
            if (live.kind != LiveKind.Delivery || latest[notice.owner] == notice.key) add(live.kind to Live(live.kind, notice.key, notice = notice))
        }
        if (media != null && (media.playing || musicLingers)) {
            add(LiveKind.Music to Live(LiveKind.Music, MUSIC, media = media))
        }
        ScreenRecorder.notice?.let { add(LiveKind.Record to Live(LiveKind.Record, it.key, notice = it)) }
        if (torch.on || (lamp && expanded)) add(LiveKind.Torch to Live(LiveKind.Torch, TORCH))
    }.filter { (kind, live) ->
        val from = live.notice?.packageName ?: live.media?.packageName
        // On Home, too, from the moment the app opens, so that the island is seen to take it back in when it closes.
        IslandGate.shows(kind) && (locked || from == null || from != IslandGate.inFront || !LauncherState.prefs.islandYields)
    }
    val ids = lives.map { it.second.id }.toSet()
    LaunchedEffect(ids, quiet) {
        if (quiet) return@LaunchedEffect
        TimerSpan.keep(ids)
        // Something swiped away comes back the next time it starts.
        IslandOrder.away = IslandOrder.away.filter { it in ids }
        if (IslandOrder.front !in ids) IslandOrder.front = null
    }
    // Music that was put away comes back when it is started again, as it does on iOS.
    var played by remember { mutableStateOf(media?.playing == true) }
    LaunchedEffect(media?.playing) {
        if (media?.playing == true && !played) IslandOrder.away = IslandOrder.away - MUSIC
        played = media?.playing == true
    }
    val swallow = rememberSwallow(!locked) { id ->
        IslandOrder.away = IslandOrder.away - id
        IslandOrder.front = id
    }
    // Over a panel that lies over Home it is the one above that is seen and touched.
    val lampAsked = IslandTorch.wanted && torch.on && !locked && overApps == (!Front.any || HomeFace.covered)
    LaunchedEffect(lampAsked) {
        if (!lampAsked) return@LaunchedEffect
        IslandOrder.away = IslandOrder.away - TORCH
        IslandOrder.front = TORCH
        lampOpen = true
        expanded = true
        // Last, because it ends this effect.
        IslandTorch.wanted = false
    }
    // An app still on its way into the island does not show there yet.
    val inside = lives.filter { expanded || !IslandGate.holds(it.second.id) }
    val (first, second) = islandPair(inside, { it.id }, IslandOrder.away.toSet(), IslandOrder.front)
    if (overApps) SideEffect { IslandGate.showing = first?.id }
    // On Home a touch goes to its own island, also while the one above still stands in for it.
    if (!overApps) LaunchedEffect(expanded) { if (expanded) IslandRoom.standsIn = false }
    LaunchedEffect(expanded, first?.kind) { lampOpen = expanded && first?.kind == LiveKind.Torch }
    // Over other apps it has a window of its own, which is there without the island and on a phone on its side as well: see VolumeOver.
    val volume = !overApps && VolumeKeys.showing
    val put = if (quiet) 0 else IslandOrder.away.size
    val count = if (second != null && pulse == null) 2 else if (first != null || pulse != null || volume) 1 else if (put > 0) 4 else 0
    val told = if (pulse?.card == true && !setting) 3 else count
    LaunchedEffect(told) { onActive(told) }
    val crowded = volume || pulse != null || first?.kind == LiveKind.Call || first?.kind == LiveKind.Siri ||
        (count == 1 && (first?.notice?.live?.clockAt(System.currentTimeMillis())?.length ?: 0) > 5)
    LaunchedEffect(crowded, count) { IslandRoom.taken = if (crowded) 2 else if (count == 1 || count == 2) 1 else 0 }
    LaunchedEffect(first == null) { if (first == null) expanded = false }
    // An open island folds by itself once it is left alone.
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(expanded, setting, touched, torch.on) {
        if (expanded && !touched) {
            delay(if (setting) 20000L else LauncherState.prefs.islandSeconds * 1000L)
            expanded = false
        }
    }

    val shown by rememberUpdatedState(first)
    val other by rememberUpdatedState(second)
    val openedUp = expanded && first != null && first.kind != LiveKind.Siri && (pulse == null || setting)
    val roomy = openedUp || (pulse?.card == true && !setting)
    // One word for all of it, so that a battery level joining in does not play the whole change again.
    val wanted: Any = when {
        pulse != null && !setting -> if (pulse.card) DEVICE else pulse
        openedUp -> OPEN + first?.id
        volume -> VOLUME
        else -> first?.id ?: if (padlock != Padlock.None) LOCK else REST
    }
    // From one activity to another the island goes back to its empty size first, and the bubble with it.
    var state by remember { mutableStateOf(wanted) }
    var split by remember { mutableStateOf(false) }
    val pairs = second != null && !openedUp && pulse == null && !volume
    LaunchedEffect(wanted, pairs) {
        if (state != wanted && state.isSmall() && wanted.isSmall() && IslandGate.landing == null) {
            split = false
            state = if (padlock != Padlock.None) LOCK else REST
            delay(THROUGH)
        }
        state = wanted
        split = pairs
    }
    val pace = (if (roomy) openPace(first?.kind, pulse?.card == true) else CLOSES)
    val corner by animateFloatAsState(
        if (roomy) (if (first?.kind == LiveKind.Torch && openedUp) TORCH_CORNER else Ios.ISLAND_CORNER) else 18f, iosFloat(pace, GIVE), label = "corner"
    )
    // The island swells a little under a finger, before anything opens, and gives way to one that swipes.
    var held by remember { mutableStateOf(false) }
    val swell = animateFloatAsState(if (held && !openedUp) 1.04f else 1f, iosFloat(0.28f, 1f), label = "swell")
    val slide = remember { Animatable(0f) }
    val shrugs = remember { Animatable(0f) }
    // It sways along with a bell that swings in it.
    val sways = remember { Animatable(1f) }
    LaunchedEffect(pulse) {
        if (pulse?.bell != true) return@LaunchedEffect
        sways.snapTo(0f)
        sways.animateTo(1f, tween((Stir.SWINGS * 1000f).toInt(), easing = LinearEasing))
    }
    LaunchedEffect(shrug) {
        if (shrug == 0) return@LaunchedEffect
        shrugs.animateTo(0.09f, tween(110))
        shrugs.animateTo(0f, iosFloat(0.36f, 0.8f))
    }

    // Content on its way out keeps showing what it was, not what replaces it.
    val seen = remember { HashMap<String, Live>() }
    if (seen.size > 12) seen.clear()
    listOfNotNull(first, second).forEach { seen[it.id] = it }

    fun unfold(live: Live) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (live.id != shown?.id) IslandOrder.front = live.id
        lampOpen = live.kind == LiveKind.Torch
        expanded = true
    }

    /** A tap goes to the app, as on an iPhone. What has no app to go to, or may not be opened now, unfolds instead. */
    fun choose(live: Live) {
        val target = if (locked || live.kind == LiveKind.Torch || live.kind == LiveKind.Record) null else context.placeOf(live)
        if (target == null) {
            if (!expanded) unfold(live)
        } else {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            // On Home the app grows out of the island. Anywhere else Android opens it its own way.
            val from = live.notice?.packageName ?: live.media?.packageName
            val out = !overApps && Front.any && from != null && IslandGate.release?.invoke(from, target) == true
            expanded = false
            if (!out) target()
        }
    }

    Row(
        modifier
            .onGloballyPositioned { IslandRoom.bounds = it.boundsInRoot() }
            .graphicsLayer {
                translationX = slide.value - Stir.swing(sways.value * Stir.SWINGS) * 0.16f * density
                alpha = if (IslandRoom.pictured && shown == null && pulse == null && !volume) 0f else if (!overApps && !locked && IslandRoom.standsIn) 0f else 1f
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    touched = true
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                        } while (event.changes.any { it.pressed })
                    } finally {
                        touched = false
                    }
                }
            }
            .pointerInput(Unit) {
                var total = Offset.Zero
                var start = 0f
                fun back() = scope.launch { slide.animateTo(0f, iosFloat(0.36f, 0.7f)) }
                detectDragGestures(
                    onDragStart = {
                        total = Offset.Zero
                        start = it.x - size.width / 2f
                    },
                    onDragCancel = { back() },
                    onDragEnd = {
                        back()
                        val far = 20.dp.toPx()
                        val sideways = abs(total.x) > abs(total.y)
                        val now = shown
                        if (sideways && abs(total.x) > far && !expanded) {
                            val showing = listOfNotNull(now, other)
                            val swipe = islandSwipe(start, total.x, size.width.toFloat(), showing.size, IslandOrder.away.size)
                            if (swipe != IslandSwipe.Nothing) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            when (swipe) {
                                IslandSwipe.Hide -> now?.takeUnless { it.kind == LiveKind.Siri }?.let { IslandOrder.away = IslandOrder.away - it.id + it.id }
                                IslandSwipe.Restore -> {
                                    IslandOrder.front = IslandOrder.away.lastOrNull()
                                    IslandOrder.away = IslandOrder.away.dropLast(1)
                                }
                                IslandSwipe.Swap -> IslandOrder.front = other?.id
                                IslandSwipe.Nothing -> Unit
                            }
                        } else if (!sideways && total.y < -far * 0.6f) {
                            expanded = false
                        } else if (!sideways && total.y > far && now != null && now.kind != LiveKind.Siri) {
                            expanded = true
                        }
                    }
                ) { change, amount ->
                    change.consume()
                    total += amount
                    if (!expanded && abs(total.x) > abs(total.y)) scope.launch { slide.snapTo(rubber(total.x, 22.dp.toPx())) }
                }
            }
    ) {
        IslandBody(
            corner, openedUp,
            Modifier
                .graphicsLayer {
                    scaleX = swell.value + 0.05f * swallow.bulge + shrugs.value
                    scaleY = swell.value + 0.13f * swallow.bulge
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
                            shown?.takeUnless { it.kind == LiveKind.Siri || expanded }?.let { if (LauncherState.prefs.islandTapOpens) choose(it) else unfold(it) }
                        },
                        onTap = {
                            val now = shown
                            if (now == null || now.kind == LiveKind.SetTimer) return@detectTapGestures
                            if (now.kind == LiveKind.Siri) launchBixby(context)
                            else if (LauncherState.prefs.islandTapOpens && !expanded) unfold(now) else choose(now)
                        }
                    )
                },
            glow = first?.kind == LiveKind.Siri && pulse == null,
            // The flashlight has the whole of its panel black, to stand out against.
            glassy = first?.kind != LiveKind.Torch, bare = overApps,
            line = if (!dusk || shown == null && pulse == null) null else first?.media?.tint?.let { androidx.compose.ui.graphics.lerp(Color.White, Color(it), 0.45f) } ?: Color.White
        ) {
            AnimatedContent(
                state, contentAlignment = Alignment.TopCenter, label = "island",
                transitionSpec = {
                    val big = targetState.isLarge()
                    val was = initialState.isLarge()
                    val kind = seen[(targetState as? String).orEmpty().removePrefix(OPEN)]?.kind
                    // An app that has just closed: its picture comes up under the last of its window.
                    val lands = targetState == IslandGate.landing
                    // The shape moves first. What was there is gone almost at once, and what comes follows out of a blur.
                    val comes = if (lands) fadeIn(if (IslandGate.gulps) tween(190, 130) else tween(130, 50)) + scaleIn(iosFloat(0.34f, 0.74f), 0.55f) else
                        fadeIn(tween(if (big) 190 else 170, if (big) 60 else if (was) 170 else 130)) +
                            scaleIn(iosFloat(if (big) 0.42f else 0.36f, 1f), if (big) 0.9f else 0.8f)
                    val goes = fadeOut(tween(if (was) 120 else 70)) + scaleOut(tween(190), if (was) 0.88f else 0.8f)
                    comes togetherWith goes using SizeTransform(clip = false) { from, to ->
                        iosSpring(
                            when {
                                lands -> if (IslandGate.gulps) WIDENS else LANDS
                                big -> openPace(kind, targetState == DEVICE)
                                was -> CLOSES
                                to.width > from.width -> GROWS
                                else -> SHRINKS
                            }, GIVE
                        )
                    }
                }
            ) { now ->
                val big = now.isLarge()
                val soft by transition.animateFloat(
                    {
                        if (targetState != EnterExitState.Visible) tween(90) else if (now == IslandGate.landing) (if (IslandGate.gulps) tween(220, 120) else tween(160, 50))
                        else tween(if (big) 250 else 200, if (big) 60 else 120)
                    }, label = "soft"
                ) { if (it == EnterExitState.Visible) 0f else 1f }
                Box(
                    Modifier.graphicsLayer {
                        val radius = soft * (if (big) 15.dp else 8.dp).toPx()
                        renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Decal) else null
                    }
                ) { when {
                    now is Pulse -> PulseRow(now)
                    else -> {
                        val name = now as String
                        val id = name.removePrefix(OPEN)
                        val live = first?.takeIf { it.id == id } ?: second?.takeIf { it.id == id } ?: seen[id]
                        when {
                            name == VOLUME -> VolumeRow()
                            name == DEVICE -> {
                                // Kept while it folds away, when the announcement itself is already gone.
                                var last by remember { mutableStateOf(pulse) }
                                if (pulse?.card == true && last !== pulse) last = pulse
                                last?.let { DeviceRow(it) }
                            }
                            // A padlock beside the camera for as long as the phone is locked.
                            name == LOCK -> Box(Modifier.width(pt(158f)).height(ISLAND_REST).padding(start = pt(11f)), contentAlignment = Alignment.CenterStart) {
                                PadlockSign(padlock == Padlock.Closed)
                            }
                            live == null -> Spacer(Modifier.width(ISLAND_REST_WIDE).height(ISLAND_REST))
                            name.startsWith(OPEN) -> OpenIsland(live, audio, torch, locked) { intent ->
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
        Bubble(second.takeIf { split }, onOpen = { choose(it) }, onHold = { if (it.kind != LiveKind.Siri) unfold(it) })
    }
}

private fun Any.isLarge(): Boolean = this is String && (startsWith(OPEN) || this == DEVICE)

/** Whether this is one activity shown beside the camera, rather than nothing, an announcement or an open panel. */
private fun Any.isSmall(): Boolean = this is String && !isLarge() && this != REST && this != LOCK && this != VOLUME

/** How quickly each kind of panel opens. */
private fun openPace(kind: LiveKind?, card: Boolean): Float = when {
    card -> 0.4f
    kind == LiveKind.Torch -> 0.45f
    kind == LiveKind.Timer || kind == LiveKind.SetTimer -> 0.4f
    else -> 0.35f
}

/**
 * The second activity, in a drop of its own. It comes out of the island's end, holds on to it by a thread for a
 * moment, and goes back in the same way. The island moves over to make room, so that both stand about the camera.
 */
@Composable
private fun Bubble(live: Live?, onOpen: (Live) -> Unit, onHold: (Live) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val out = animateFloatAsState(if (live != null) 1f else 0f, iosFloat(if (live != null) GROWS else SHRINKS, GIVE), label = "bubble")
    // What was in it stays until it is swallowed.
    var last by remember { mutableStateOf(live) }
    if (live != null && last !== live) last = live
    val there by remember { derivedStateOf { out.value > 0.002f } }
    val shown = last
    if (!there || shown == null) return
    val latest by rememberUpdatedState(shown)
    val open by rememberUpdatedState(onOpen)
    val hold by rememberUpdatedState(onHold)
    Box(
        Modifier
            .layout { measurable, limits ->
                val seat = measurable.measure(limits.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                val part = out.value
                layout((seat.width * part).roundToInt().coerceAtLeast(0), seat.height) { seat.place((seat.width * (part - 1f)).roundToInt(), 0) }
            }
            .drawBehind {
                // The thread between the two, which thins until it breaks.
                val gap = (size.width - size.height) - size.width * (1f - out.value)
                val most = size.width - size.height
                if (gap <= 0f || gap >= most * 0.98f) return@drawBehind
                val thick = size.height * 0.62f * (1f - gap / most).pow(1.4f)
                val right = size.width - size.height
                val left = right - gap
                val middle = size.height / 2f
                val into = size.height * 0.24f
                val waist = middle - thick / 2f
                val thread = Path().apply {
                    moveTo(left - into, middle - size.height * 0.4f)
                    cubicTo(left + gap * 0.2f, waist, right - gap * 0.2f, waist, right + into, middle - size.height * 0.4f)
                    lineTo(right + into, middle + size.height * 0.4f)
                    cubicTo(right - gap * 0.2f, waist + thick, left + gap * 0.2f, waist + thick, left - into, middle + size.height * 0.4f)
                    close()
                }
                drawPath(thread, Color.Black)
            }
            .padding(start = 7.5.dp)
    ) {
        Box(
            Modifier.size(ISLAND_REST).background(Color.Black, CircleShape).pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { hold(latest) },
                    onTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        open(latest)
                    }
                )
            }.semantics { contentDescription = "Dynamic Island, second activity" },
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.graphicsLayer {
                    val clear = ((out.value - 0.45f) / 0.5f).coerceIn(0f, 1f)
                    alpha = clear
                    scaleX = 0.7f + 0.3f * clear
                    scaleY = scaleX
                }
            ) { Leading(shown) }
        }
    }
}

/**
 * The body of the island: solid black. Opened up, its lower edge clears into Liquid Glass, if that is wanted. Over an app it is [bare]: Android lets nobody bend
 * what another app shows, so there the app itself is seen through the edge, live and unbent, under the light of a rim.
 */
@Composable
private fun IslandBody(
    corner: Float, large: Boolean, modifier: Modifier, glow: Boolean = false, glassy: Boolean = true, bare: Boolean = false, line: Color? = null, content: @Composable () -> Unit
) {
    val lit by animateFloatAsState(if (glow) 1f else 0f, tween(320), label = "glow")
    val clear = animateFloatAsState(if (large && glassy && LauncherState.prefs.islandGlass) 1f else 0f, tween(260), label = "clear")
    val shape = RoundedCornerShape(corner.dp)
    val drawn = animateFloatAsState(if (line != null) 1f else 0f, tween(240), label = "line")
    val ink = remember { mutableStateOf(Color.White) }
    if (line != null) ink.value = line
    val lens by remember { derivedStateOf { clear.value > 0.01f } }
    val skin = if (lens && !bare) Modifier.glass(corner.dp, lucid = true) else Modifier.clip(shape)
    val smoke = Modifier.drawBehind {
        // As on iOS 27: solid black, which over the last stretch dissolves into perfectly clear glass.
        // An island only one row high keeps its words on black.
        val fade = minOf(
            Ios.ISLAND_CLEAR.dp.toPx() / size.height.coerceAtLeast(1f),
            if (size.height < 120.dp.toPx()) 0.2f else if (size.height < 200.dp.toPx()) 0.3f else 0.42f
        )
        fun black(left: Float) = Color.Black.copy(alpha = 1f - (1f - left) * clear.value.coerceIn(0f, 1f))
        drawRect(
            // The words of an app stay as sharp as they are, so there it clears only below what can be tapped.
            if (bare) Brush.verticalGradient(
                0f to Color.Black, 1f - fade * 0.66f to Color.Black, 1f - fade * 0.42f to black(0.88f),
                1f - fade * 0.2f to black(0.46f), 1f to black(0.03f)
            ) else Brush.verticalGradient(
                0f to Color.Black, 1f - fade to Color.Black, 1f - fade * 0.55f to black(0.84f),
                1f - fade * 0.25f to black(0.42f), 1f to black(0.02f)
            )
        )
        if (clear.value > 0.01f) {
            val strength = clear.value.coerceIn(0f, 1f)
            if (bare) rim(corner.dp.toPx(), fade, strength)
            spectrum(strength * if (bare) 0.6f else 1f)
        }
    }
    Box(
        modifier
            .then(skin)
            .then(smoke)
            .drawWithContent {
                drawContent()
                // In Groblin the veins begin at its edge.
                if (Circuit.on) for ((wide, strong) in RIM) drawRoundRect(
                    Circuit.hue.copy(alpha = strong), Offset(-wide / 2f, -wide / 2f), Size(size.width + wide, size.height + wide), CornerRadius(corner.dp.toPx() + wide / 2f), style = Stroke(wide.dp.toPx())
                )
                val there = drawn.value
                if (there > 0.01f) {
                    val wide = 0.8.dp.toPx()
                    drawRoundRect(
                        ink.value.copy(alpha = 0.24f * there), Offset(wide / 2f, wide / 2f), Size(size.width - wide, size.height - wide), CornerRadius(corner.dp.toPx() - wide / 2f), style = Stroke(wide)
                    )
                }
            }
            .then(if (lit > 0.01f) Modifier.border(1.5.dp, siriBrush(lit), shape) else Modifier)
            .semantics { contentDescription = "Dynamic Island" }
    ) { content() }
}

/** The way to the app behind an activity, or null when there is none. */
private fun Context.placeOf(live: Live): (() -> Unit)? {
    val notice = live.notice
    if (notice != null) return notice.open?.let { there -> { PhoneFeed.send(this, there) } }
    return live.media?.let { packageManager.getLaunchIntentForPackage(it.packageName) }?.let { there -> { open(there) } }
}

private const val VOLUME = "volume"
private const val DEVICE = "device"
private const val LOCK = "lock"

/** The padlock beside the camera of a locked phone. It turns open when the phone knows its owner. */
enum class Padlock { None, Closed, Open }

/** The shackle swings round its right leg like a door, which is how it opens on an iPhone. */
@Composable
private fun PadlockSign(closed: Boolean) {
    val turn = animateFloatAsState(if (closed) 0f else 1f, tween(200), label = "shackle")
    Canvas(Modifier.width(pt(17f)).height(pt(17f)).semantics { contentDescription = if (closed) "Locked" else "Unlocked" }) {
        val unit = size.width / 17f
        val hinge = 8.4f
        val leg = hinge - 6.2f * cos(PI.toFloat() * turn.value)
        val high = 5f - turn.value
        // Closed, both legs stand in the body. Open, the free one ends in the air.
        val end = 8.6f - 2.4f * turn.value
        val shackle = Path().apply {
            moveTo(leg * unit, end * unit)
            lineTo(leg * unit, high * unit)
            cubicTo(leg * unit, (high - 4.1f) * unit, hinge * unit, (high - 4.1f) * unit, hinge * unit, high * unit)
            lineTo(hinge * unit, 8.6f * unit)
        }
        drawPath(shackle, Color.White, style = Stroke(1.7f * unit))
        drawRoundRect(Color.White, Offset(0f, 7.8f * unit), Size(10.6f * unit, 8.2f * unit), CornerRadius(2f * unit))
    }
}

/** The volume, across nearly the whole top of the screen, while its buttons are pressed. */
@Composable
private fun VolumeRow() {
    val level = animateFloatAsState(VolumeKeys.level, iosFloat(0.24f, 1f), label = "volume")
    Row(
        Modifier.width(pt(Ios.ISLAND_WIDTH)).height(pt(37f)).padding(horizontal = pt(14f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (VolumeKeys.level > 0f) Signs.VolumeUp else Signs.VolumeOff, null, Modifier.size(pt(18f)), Color.White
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
 * The volume over another app. It grows out of the island, which is as black, and goes back into it. Where there is none, as over a film on a phone that lies on its
 * [side], it comes down from the edge.
 */
@Composable
internal fun VolumeOver(island: Boolean, side: Boolean) {
    val shown = VolumeKeys.showing
    val grown = remember { Animatable(0f) }
    LaunchedEffect(shown) { grown.animateTo(if (shown) 1f else 0f, if (shown) iosFloat(0.34f, 0.82f) else iosFloat(0.3f, 1f)) }
    val whole = if (side) pt(250f) else pt(Ios.ISLAND_WIDTH)
    val top = if (side) pt(14f) else rememberIslandTop()
    val level = animateFloatAsState(VolumeKeys.level, iosFloat(0.24f, 1f), label = "volume")
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier.padding(top = top)
                .graphicsLayer {
                    if (island) return@graphicsLayer
                    alpha = (grown.value * 2f).coerceIn(0f, 1f)
                    translationY = -(1f - grown.value) * (top.toPx() + size.height)
                }
                .asWide { if (island) ISLAND_REST_WIDE + (whole - ISLAND_REST_WIDE) * grown.value.coerceAtLeast(0f) else whole }
                .height(ISLAND_REST).clip(CircleShape).background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Row(
                Modifier.requiredWidth(whole).graphicsLayer { alpha = ((grown.value - 0.45f) / 0.4f).coerceIn(0f, 1f) }.padding(horizontal = pt(15f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(if (VolumeKeys.level > 0f) Signs.VolumeUp else Signs.VolumeOff, null, Modifier.size(pt(18f)), Color.White)
                Spacer(Modifier.width(pt(9f)))
                if (!side) {
                    Text("Volume", color = Color.White, fontSize = ptText(15f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                }
                Canvas((if (side) Modifier.weight(1f) else Modifier.width(pt(84f))).height(pt(6f)).semantics { contentDescription = "Volume ${(VolumeKeys.level * 100).roundToInt()} percent" }) {
                    val round = CornerRadius(size.height / 2f)
                    drawRoundRect(Color.White.copy(alpha = 0.28f), cornerRadius = round)
                    if (level.value > 0f) drawRoundRect(Color.White, size = Size(maxOf(size.height, size.width * level.value.coerceIn(0f, 1f)), size.height), cornerRadius = round)
                }
            }
        }
    }
}

/** A running timer in one row, as iOS has it: round buttons on the left, the time large on the right. */
@Composable
private fun TimerRow(notice: Notice, info: LiveInfo?, now: Long, locked: Boolean, onSend: (PendingIntent) -> Unit) {
    Row(
        Modifier.width(pt(Ios.ISLAND_WIDTH)).height(pt(84f)).padding(start = pt(18f), end = pt(22f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!locked) notice.actions.take(2).forEach { (label, intent) ->
            TimerButton(label) { onSend(intent) }
            Spacer(Modifier.width(pt(9f)))
        }
        val time = info?.clockAt(now) ?: "–:––"
        val size = if (time.length > 5) 34f else 44f
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.Bottom) {
            // Its foot stands on the line of the large digits.
            Text(
                if (info?.stopwatch == true) "Stopwatch" else "Timer", color = Orange, fontSize = ptText(16f), lineHeight = ptText(20f),
                fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(end = pt(10f), bottom = pt(size * 0.249f - 4.6f))
            )
            RollingTime(time, size, Orange)
        }
    }
}

/** Whether what rings there is a timer that has run out, and no alarm. */
private val Notice.saysTimer: Boolean get() = (title + " " + text).contains("timer", ignoreCase = true) || title.contains("time’s up", ignoreCase = true) || title.contains("time's up", ignoreCase = true)

/** The time an alarm was set for, which is when it began to ring. */
@Composable
private fun alarmTime(notice: Notice): String {
    if (notice.saysTimer) return "0:00"
    val whole = DateFormat.is24HourFormat(LocalContext.current)
    return remember(notice.key, notice.time, whole) { SimpleDateFormat(if (whole) "HH:mm" else "h:mm", Locale.ENGLISH).format(Date(notice.time)) }
}

/**
 * An alarm that rings, as on an iPhone: its clock shakes beside its name and its time, and the buttons are those that the clock app gives it. The clock app's own screen
 * or pop-up is not touched by this, so an alarm can always be stopped there as well.
 */
@Composable
private fun AlarmRow(notice: Notice, locked: Boolean, onSend: (PendingIntent) -> Unit) {
    Row(
        Modifier.width(pt(Ios.ISLAND_WIDTH)).height(pt(84f)).padding(start = pt(20f), end = pt(18f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(if (notice.saysTimer) Signs.Timer else Signs.Alarm, null, Modifier.size(pt(34f)).rings(true), Orange)
        Spacer(Modifier.width(pt(11f)))
        Column(Modifier.weight(1f)) {
            Text(
                notice.title.ifBlank { if (notice.saysTimer) "Timer" else "Alarm" }, color = Orange, fontSize = ptText(15f), lineHeight = ptText(18f), fontWeight = FontWeight.Medium, maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(alarmTime(notice), color = Color.White, fontSize = ptText(27f), lineHeight = ptText(31f), fontWeight = FontWeight.Medium, maxLines = 1, style = evenDigits)
        }
        // What ends it stands last and is the one that stands out.
        if (!locked) notice.actions.take(2).sortedBy { (label, _) -> if ("snooze" in label.lowercase()) 0 else 1 }.forEach { (label, intent) ->
            val main = "snooze" !in label.lowercase()
            Spacer(Modifier.width(pt(8f)))
            Box(
                Modifier.height(pt(44f)).clip(CircleShape).background(if (main) Orange else Color.White.copy(alpha = 0.2f)).clickable { onSend(intent) }.padding(horizontal = pt(15f)),
                contentAlignment = Alignment.Center
            ) { Text(label, color = if (main) Color.Black else Color.White, fontSize = ptText(15f), fontWeight = FontWeight.SemiBold, maxLines = 1) }
        }
    }
}

/** A screen recording, with the red button that ends it. Samsung's notice stops the recording when it is opened. */
@Composable
private fun RecordRow(notice: Notice, time: String?, locked: Boolean, onSend: (PendingIntent) -> Unit) {
    val stop = notice.actions.firstOrNull { (label, _) -> "stop" in label.lowercase() }?.second
        ?: notice.open?.takeIf { "stop" in (notice.title + notice.text).lowercase() }
    Row(
        Modifier.width(pt(Ios.ISLAND_WIDTH)).height(pt(84f)).padding(start = pt(22f), end = pt(18f), top = pt(6f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(pt(11f)).background(Red, CircleShape))
                Spacer(Modifier.width(pt(6f)))
                Text(time ?: "Recording", color = Red, fontSize = ptText(16f), fontWeight = FontWeight.Medium, maxLines = 1, style = evenDigits)
            }
            Text(
                if (notice.live?.voice == true) notice.appName else "Screen Recording", color = Color.White, fontSize = ptText(17f),
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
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

/**
 * A call in one row, as on an iPhone: the face, how long it has lasted over the name, and round buttons. The speaker
 * is there when the phone app itself offers it, because Android lets no other app switch it.
 */
@Composable
private fun CallRow(notice: Notice, info: LiveInfo?, now: Long, onSend: (PendingIntent) -> Unit) {
    Row(
        Modifier.width(pt(Ios.ISLAND_WIDTH)).height(pt(84f)).padding(start = pt(15f), end = pt(15f), top = pt(5f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Caller(notice, 50f)
        Spacer(Modifier.width(pt(11f)))
        Column(Modifier.weight(1f)) {
            val time = if (info?.answer == null) info?.clockAt(now) else null
            if (time != null) Text(time, color = Green, fontSize = ptText(15f), fontWeight = FontWeight.Medium, maxLines = 1, style = evenDigits)
            Text(
                notice.title, color = Color.White, fontSize = ptText(17f), fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        val speaker = notice.actions.firstOrNull { (label, _) -> "speaker" in label.lowercase() }?.second
        if (speaker != null && info?.answer == null) {
            CallButton(Signs.VolumeUp, "Speaker", Color.White.copy(alpha = 0.2f)) { onSend(speaker) }
            Spacer(Modifier.width(pt(9f)))
        }
        info?.hangUp?.let { CallButton(Signs.CallEnd, "End call", Red) { onSend(it) } }
        info?.answer?.let {
            Spacer(Modifier.width(pt(9f)))
            CallButton(Signs.Call, "Answer", Green) { onSend(it) }
        }
    }
}

/** The caller's picture, or the first letter of the name, or a plain figure for a number. */
@Composable
private fun Caller(notice: Notice, size: Float) {
    val face = notice.picture
    if (face != null) {
        Image(face, null, Modifier.size(pt(size)).clip(CircleShape))
        return
    }
    Box(
        Modifier.size(pt(size)).background(Brush.verticalGradient(listOf(Color(0xFFA6ABB8), Color(0xFF7D828F))), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        val letter = notice.title.firstOrNull { it.isLetter() }
        if (letter == null) Icon(Signs.Person, null, Modifier.size(pt(size * 0.62f)), Color.White) else {
            Text(letter.uppercase(), color = Color.White, fontSize = ptText(size * 0.44f), fontWeight = FontWeight.Medium)
        }
    }
}

/** Earbuds or headphones that have just connected, with their charge when the phone tells it. */
@Composable
private fun DeviceRow(pulse: Pulse) {
    Row(
        Modifier.width(pt(Ios.ISLAND_WIDTH)).height(pt(84f)).padding(start = pt(22f), end = pt(19f), top = pt(5f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(pulse.icon, null, Modifier.size(pt(42f)), Color.White)
        Spacer(Modifier.width(pt(17f)))
        Column(Modifier.weight(1f)) {
            Text(pulse.value, color = Color.White.copy(alpha = 0.55f), fontSize = ptText(14.5f), maxLines = 1)
            Text(
                pulse.words, color = Color.White, fontSize = ptText(17f), fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (pulse.level >= 0) {
            val charge = remember { Animatable(0f) }
            LaunchedEffect(pulse.level) { charge.animateTo(pulse.level / 100f, iosFloat(0.6f, 1f)) }
            val color = if (pulse.level <= 20) Red else Green
            Box(
                Modifier.size(pt(43f)).drawBehind {
                    val line = Stroke(3.4.dp.toPx(), cap = StrokeCap.Round)
                    val inset = line.width / 2f
                    val area = Size(size.width - line.width, size.height - line.width)
                    drawArc(color.copy(alpha = 0.25f), -90f, 360f, false, Offset(inset, inset), area, style = line)
                    drawArc(color, -90f, 360f * charge.value.coerceIn(0f, 1f), false, Offset(inset, inset), area, style = line)
                },
                contentAlignment = Alignment.Center
            ) { Text("${pulse.level}", color = color, fontSize = ptText(16f), fontWeight = FontWeight.SemiBold, style = evenDigits) }
        }
    }
}

@Composable
private fun PulseRow(pulse: Pulse) {
    Row(
        // Beside the clock and the battery, never over them.
        Modifier.width(200.dp).height(36.dp).padding(start = 11.dp, end = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (pulse.focus != null) FocusMark(pulse.focus, 15.dp, pulse.color)
            else if (pulse.bell) Icon(pulse.icon, null, Modifier.size(18.dp).swings(pulse.value), pulse.color)
            else Icon(pulse.icon, null, Modifier.size(16.dp), pulse.color)
            Spacer(Modifier.width(5.dp))
            // A word must not run under the camera. Of a Focus whose name has no room there, the sign says it, as on the iPhone.
            val style = TextStyle(color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Inter)
            val measurer = rememberTextMeasurer(4)
            val room = with(LocalDensity.current) { 56.dp.roundToPx() }
            val fits = pulse.focus == null || remember(pulse.words, style, room) { measurer.measure(pulse.words, style).size.width } <= room
            if (fits && pulse.words.isNotEmpty()) Text(pulse.words, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(56.dp))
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
        LiveKind.SetTimer -> Icon(Signs.Timer, "Timer", Modifier.size(19.dp), Orange)
        LiveKind.Record -> if (notice?.live?.voice == true) SoundBars(true, Red, Modifier.width(24.dp).height(15.dp)) else {
            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(11.dp).background(Red, CircleShape)) }
        }
        LiveKind.Music -> Cover(live.media, 5.2.dp, Modifier.size(22.dp))
        LiveKind.Call -> if (notice?.live?.answer != null) Caller(notice, 24f) else Icon(Signs.Call, "Call", Modifier.size(19.dp), Green)
        LiveKind.Timer -> {
            val info = notice?.live
            if (info == null || info.stopwatch || !info.countsDown) Icon(Signs.Timer, "Timer", Modifier.size(19.dp), Orange) else {
                val now = rememberSecond(info)
                val left = info.frozen ?: (info.base - now).coerceAtLeast(0L)
                // Run out, it rings.
                TimerSign(TimerSpan.share(live.id, info.base, left, info.frozen != null), info.frozen != null, Modifier.size(21.dp).rings(left == 0L))
            }
        }
        LiveKind.Alarm -> Icon(if (notice?.saysTimer == true) Signs.Timer else Signs.Alarm, "Alarm", Modifier.size(20.dp).rings(true), Orange)
        LiveKind.Route -> TurnSign(notice, Modifier.size(23.dp))
        LiveKind.Torch -> Icon(Signs.FlashlightOn, "Flashlight", Modifier.size(19.dp), Color.White)
        LiveKind.Progress, LiveKind.Delivery -> {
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
        LiveKind.Alarm -> live.notice?.let { alarmTime(it) }.orEmpty()
        LiveKind.Record -> when {
            info?.voice == true -> info.clockAt(now).orEmpty()
            live.id == ScreenRecorder.KEY && ScreenRecorder.counting > 0 -> "${ScreenRecorder.counting}"
            else -> ""
        }
        LiveKind.Route, LiveKind.Torch -> ""
        LiveKind.Progress -> info?.clockAt(now).orEmpty()
        LiveKind.Delivery -> if ((info?.base ?: 0L) > 0L) "${Deliveries.minutes(info!!.base, now)} min" else ""
        else -> ""
    }
    // Longer times need more room beside the camera. Next to a bubble there is only the sign on the left.
    val wide = animateDpAsState(
        when {
            paired -> 150.dp
            live.kind == LiveKind.Call || live.kind == LiveKind.Siri -> 208.dp
            live.kind == LiveKind.Record && words.isEmpty() -> 148.dp
            live.kind == LiveKind.Route || live.kind == LiveKind.Torch -> 167.dp
            live.kind == LiveKind.Music -> 168.dp
            live.kind == LiveKind.Delivery -> if (words.isEmpty()) 167.dp else 196.dp
            words.length > 5 -> 206.dp
            else -> 178.dp
        },
        iosSpring(if (paired) SHRINKS else GROWS, GIVE), label = "wide"
    )
    val alone = animateFloatAsState(if (paired) 0f else 1f, tween(if (paired) 90 else 170, if (paired) 0 else 170), label = "alone")
    val both by remember { derivedStateOf { alone.value > 0.01f } }
    Row(
        Modifier.asWide { wide.value }.height(ISLAND_REST).padding(start = 8.5.dp, end = 10.5.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Leading(live)
        if (!both) return@Row
        Box(Modifier.weight(1f).graphicsLayer { alpha = alone.value }) { Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically
        ) {
        // A call keeps its time next to its sign, and shows on the other side that it is going on.
        if (live.kind == LiveKind.Call && info?.answer == null) {
            Text(words, color = Green, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = evenDigits, modifier = Modifier.padding(start = 3.dp))
            Spacer(Modifier.weight(1f))
        }
        when (live.kind) {
            LiveKind.Call -> if (info?.answer != null) Icon(Signs.Call, "Incoming call", Modifier.size(18.dp).rings(true), Green) else {
                SoundBars(info?.clockAt(now) != null, Orange, Modifier.width(26.dp).height(14.dp))
            }
            LiveKind.Music -> SoundBars(live.media?.playing == true, Color(live.media?.tint ?: PLAIN_TINT), Modifier.width(19.dp).height(11.dp))
            LiveKind.Progress -> if (info?.progress != null) ProgressRing(info.progress) else {
                Text(words, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = evenDigits)
            }
            LiveKind.Delivery -> if (words.isEmpty()) (info?.ride ?: Ride.Bike).let { RideArt(it, Modifier.size((19f * it.wide / it.high).coerceAtMost(40f).dp, 19.dp)) } else {
                Text(words, color = Green, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = evenDigits)
            }
            else -> Text(
                words, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = evenDigits,
                color = when (live.kind) {
                    LiveKind.Record -> Red
                    LiveKind.Timer -> if (info?.frozen != null) Orange.copy(alpha = 0.6f) else Orange
                    LiveKind.Alarm -> Orange
                    else -> Color.White
                }
            )
        }
        } }
    }
}

/** The next turn, in the picture the navigation app gives for it, or a plain arrow when it gives none that fits. */
@Composable
private fun TurnSign(notice: Notice?, modifier: Modifier) {
    val picture = notice?.picture
    val cut = remember(picture) { picture != null && isCutOut(picture.asAndroidBitmap()) }
    if (picture == null || !cut) {
        Icon(Signs.Navigation, "Directions", modifier.padding(2.dp), RouteBlue)
    } else {
        Image(picture, "Next turn", modifier, colorFilter = ColorFilter.tint(RouteBlue))
    }
}

/** Whether a picture is a sign on nothing, which can be coloured, rather than a filled tile. */
private fun isCutOut(picture: Bitmap): Boolean {
    val right = picture.width - 1
    val low = picture.height - 1
    if (right < 1 || low < 1) return false
    return listOf(0 to 0, right to 0, 0 to low, right to low, right / 2 to 0, 0 to low / 2).count { (x, y) -> picture.getPixel(x, y) ushr 24 < 40 } >= 5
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

/**
 * The player in the open island, every part of it where it is on an iPhone: the cover, the song beside the middle of
 * it, the line with the times at its ends, and five signs at equal distances.
 */
@Composable
private fun MusicPanel(media: Media, audio: AudioManager) {
    Box(Modifier.size(pt(Ios.ISLAND_WIDTH), pt(184.5f))) {
        Row(Modifier.fillMaxWidth().padding(start = pt(19f), end = pt(20f), top = pt(21.7f)).height(pt(60f)), verticalAlignment = Alignment.CenterVertically) {
            Cover(media, pt(13f), Modifier.size(pt(60f)))
            Column(Modifier.weight(1f).padding(start = pt(13f), end = pt(12f))) {
                Text(
                    media.title, color = Color.White, fontSize = ptText(16.5f), lineHeight = ptText(18f), fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    media.artist, color = Color.White.copy(alpha = 0.55f), fontSize = ptText(16.5f), lineHeight = ptText(18f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            SoundBars(media.playing, Color(media.tint), Modifier.width(pt(25f)).height(pt(20f)))
        }
        Box(Modifier.fillMaxWidth().padding(start = pt(19f), end = pt(19f), top = pt(104.8f) - 12.dp)) { Scrubber(media, inline = true) }
        Row(Modifier.fillMaxWidth().padding(start = pt(5.5f), end = pt(5.5f), top = pt(120f)).height(pt(50f)), verticalAlignment = Alignment.CenterVertically) {
            val seat = Modifier.weight(1f)
            val like = media.like
            Box(seat, contentAlignment = Alignment.Center) {
                if (like != null) {
                    Icon(
                        Signs.Star, like.second,
                        Modifier.clip(CircleShape).clickable { PhoneFeed.like() }.padding(pt(9f)).size(pt(27f)),
                        // iOS keeps the star filled, and only lights it for a favourite.
                        Color.White.copy(alpha = if (media.liked) 1f else 0.42f)
                    )
                }
            }
            PlayerKey(PlayerSign.Previous, "Previous", seat) { PhoneFeed.previous(audio) }
            PlayerKey(if (media.playing) PlayerSign.Pause else PlayerSign.Play, if (media.playing) "Pause" else "Play", seat) { PhoneFeed.playPause(audio) }
            PlayerKey(PlayerSign.Next, "Next", seat) { PhoneFeed.next(audio) }
            Box(seat, contentAlignment = Alignment.Center) { OutputSign(pt(25f)) }
        }
    }
}

/** One sign of the player. It gives under the finger and springs back, as iOS's do. */
@Composable
private fun PlayerKey(sign: PlayerSign, label: String, modifier: Modifier, onClick: () -> Unit) {
    val click by rememberUpdatedState(onClick)
    var down by remember { mutableStateOf(false) }
    val press = animateFloatAsState(if (down) 0.8f else 1f, iosFloat(0.26f, 0.7f), label = "press")
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(pt(50f)).pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        down = true
                        tryAwaitRelease()
                        down = false
                    },
                    onTap = { click() }
                )
            }.semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Button
                onClick { click(); true }
            },
            contentAlignment = Alignment.Center
        ) {
            PlayerGlyph(sign, Modifier.size(pt(40f)).graphicsLayer {
                scaleX = press.value
                scaleY = press.value
            })
        }
    }
}

/** The island opened up. The first line starts below the camera. */
@Composable
private fun OpenIsland(live: Live, audio: AudioManager, torch: Torch, locked: Boolean, onSend: (PendingIntent) -> Unit) {
    val notice = live.notice
    val info = notice?.live
    val now = rememberSecond(info)
    if (live.kind == LiveKind.Torch) return TorchPanel(torch)
    if (live.kind == LiveKind.SetTimer) return TimerDial()
    if (live.kind == LiveKind.Record && notice != null) return RecordRow(notice, info?.clockAt(now), locked, onSend)
    if (live.kind == LiveKind.Call && notice != null) return CallRow(notice, info, now, onSend)
    if (live.kind == LiveKind.Music && live.media != null) return MusicPanel(PhoneFeed.media ?: live.media, audio)
    if (live.kind == LiveKind.Timer && notice != null) return TimerRow(notice, info, now, locked, onSend)
    if (live.kind == LiveKind.Alarm && notice != null) return AlarmRow(notice, locked, onSend)
    if (live.kind == LiveKind.Delivery && notice != null && info != null) return DeliveryPanel(notice, info, now, locked, onSend)
    Column(
        // The bottom is left to the clear edge, so nothing there has to be read.
        Modifier.width(pt(Ios.ISLAND_WIDTH)).padding(start = 22.dp, end = 22.dp, top = 42.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val picture = notice?.icon
            if (live.kind == LiveKind.Route) {
                TurnSign(notice, Modifier.size(50.dp))
                Spacer(Modifier.width(12.dp))
            } else if (picture != null) {
                Image(picture, null, Modifier.size(50.dp).clip(RoundedCornerShape(12.dp)))
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                val private = locked && !LauncherState.prefs.lockPreviews
                Text(
                    if (private) notice?.appName.orEmpty() else notice?.title.orEmpty(), color = Color.White, fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                // Google Play counts down to nothing and then goes on installing without a word.
                val words = if (private) "" else notice?.text.orEmpty().let { if (it.startsWith("0 sec")) "Almost Done" else it }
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
                    time, color = Orange, fontSize = 30.sp, fontWeight = FontWeight.Medium,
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
        if (!locked && notice != null && notice.actions.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                notice.actions.take(3).forEach { (label, intent) ->
                    Chip(label, Color.White.copy(alpha = 0.2f), Modifier.weight(1f)) { onSend(intent) }
                }
            }
        }
    }
}

/** An order or a ride: how far it is, what its app says about it, and in how many minutes it should be there. */
@Composable
private fun DeliveryPanel(notice: Notice, info: LiveInfo, now: Long, locked: Boolean, onSend: (PendingIntent) -> Unit) {
    val private = locked && !LauncherState.prefs.lockPreviews
    Column(
        Modifier.width(pt(Ios.ISLAND_WIDTH)).padding(start = 22.dp, end = 22.dp, top = 42.dp, bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            notice.icon?.let {
                Image(it, null, Modifier.size(46.dp).clip(cut(46.dp * Ios.ICON_CORNER)))
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    if (private) notice.appName else info.stage?.words ?: notice.title.ifBlank { notice.appName }, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                val said = if (private) "" else notice.text.ifBlank { notice.title }
                if (said.isNotBlank()) Text(said, color = Color.White.copy(alpha = 0.62f), fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (info.base > 0L) Column(Modifier.padding(start = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${Deliveries.minutes(info.base, now)}", color = Green, fontSize = 32.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = evenDigits)
                Text("min", color = Green, fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
        val part = info.progress
        val at = info.stage
        // How far along it is, by the app's own bar or else by the stage, whose middle it has reached.
        val far = part ?: at?.let { (it.ordinal + if (it == Leg.Near) 0.92f else 0.6f) / Leg.entries.size }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (far != null) {
                val ride = info.ride ?: Ride.Bike
                val gone = animateFloatAsState(far.coerceIn(0f, 1f), iosFloat(0.9f, 1f), label = "ride")
                Canvas(Modifier.fillMaxWidth().height(34.dp).padding(bottom = 1.dp).semantics { contentDescription = ride.words }) {
                    val high = if (ride == Ride.Car) size.height * 0.72f else size.height
                    val unit = high / ride.high
                    // Its nose stands where the green ends, and all of it stays on the road.
                    val left = (size.width * gone.value - ride.nose * unit).coerceIn(0f, (size.width - ride.wide * unit).coerceAtLeast(0f))
                    ride.draw(this, left, unit)
                }
            }
            Canvas(Modifier.fillMaxWidth().height(6.dp).semantics { contentDescription = at?.words ?: "On its way" }) {
                val round = CornerRadius(size.height / 2f)
                if (part != null) {
                    drawRoundRect(Color.White.copy(alpha = 0.2f), cornerRadius = round)
                    drawRoundRect(Green, size = Size((size.width * part.coerceIn(0f, 1f)).coerceAtLeast(size.height), size.height), cornerRadius = round)
                } else if (at != null) {
                    val gap = 5.dp.toPx()
                    val wide = (size.width - gap * (Leg.entries.size - 1)) / Leg.entries.size
                    Leg.entries.forEach { one -> drawRoundRect(if (one <= at) Green else Color.White.copy(alpha = 0.2f), Offset(one.ordinal * (wide + gap), 0f), Size(wide, size.height), round) }
                }
            }
        }
        if (!locked && notice.actions.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            notice.actions.take(3).forEach { (label, intent) -> Chip(label, Color.White.copy(alpha = 0.2f), Modifier.weight(1f)) { onSend(intent) } }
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

/** The edge of clear glass where nothing behind it can be bent: dark on the outside, so that it is seen on a white page, and a line of light within. */
private fun DrawScope.rim(corner: Float, part: Float, strength: Float) {
    fun line(inset: Float, wide: Float, color: Color, alpha: Float) = drawRoundRect(
        Brush.verticalGradient(1f - part to color.copy(alpha = 0f), 1f to color.copy(alpha = alpha * strength)),
        Offset(inset, inset), Size(size.width - 2f * inset, size.height - 2f * inset), CornerRadius(corner - inset), style = Stroke(wide)
    )
    val dot = 1.dp.toPx()
    line(3f * dot, 6f * dot, Color.Black, 0.1f)
    line(0.4f * dot, 0.8f * dot, Color.Black, 0.3f)
    line(1.3f * dot, dot, Color.White, 0.62f)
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
        "pause" in word || "stop" in word -> Signs.Pause to true
        "resume" in word || "start" in word || "continue" in word -> Signs.PlayArrow to true
        "cancel" in word || "dismiss" in word || "delete" in word -> Signs.Close to false
        "lap" in word -> Signs.Flag to false
        "reset" in word -> Signs.Refresh to false
        else -> null to false
    }
    if (icon == null) {
        Chip(label, Color.White.copy(alpha = 0.2f), onClick = onClick)
        return
    }
    Box(
        Modifier.size(pt(49.6f)).clip(CircleShape)
            .background(if (main) Color(0xFF481D0A) else Color(0xFF262626))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        when (icon) {
            Signs.Pause -> PlayerGlyph(PlayerSign.Pause, Modifier.size(pt(26f)).semantics { contentDescription = label }, Orange)
            Signs.PlayArrow -> PlayerGlyph(PlayerSign.Play, Modifier.size(pt(28f)).semantics { contentDescription = label }, Orange)
            else -> Icon(icon, label, Modifier.size(pt(28f)), Color.White)
        }
    }
}

@Composable
private fun CallButton(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(pt(50f)).clip(CircleShape).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, Modifier.size(pt(26f)), Color.White) }
}
