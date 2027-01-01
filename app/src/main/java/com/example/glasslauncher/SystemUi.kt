package com.example.glasslauncher

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Green = Color(0xFF30D158)

fun Context.open(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Opens an app from anywhere, in whichever profile it lives. */
internal fun Context.startApp(app: InstalledApp) = Arrivals.open(this, app) { Banks.clear(this, app.packageName, app.label) { startAppNow(app) } }

/** Where Android lets its owner switch SKUI's two services on and off. */
internal fun Context.openAccess() = open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

private fun Context.startAppNow(app: InstalledApp) {
    LauncherState.noteLaunch(app.key)
    if (app.user != null) {
        runCatching {
            getSystemService(LauncherApps::class.java)
                .startMainActivity(ComponentName(app.packageName, app.activityName), app.user, null, null)
        }
        return
    }
    open(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(app.packageName, app.activityName)
            .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    )
}

internal fun Context.openSkuiSettings(page: SettingsPage = SettingsPage.Root) {
    SettingsActivity.wanted = page
    open(Intent(this, SettingsActivity::class.java))
}

/** Samsung's module that can hide its live activities, or the app it belongs to. */
internal fun Context.openQuickStar() {
    val found = listOf("com.samsung.android.qstuner", "com.samsung.android.goodlock").firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
    if (found != null) return open(found)
    if (runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("samsungapps://ProductDetail/com.samsung.android.goodlock")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) {
        Toast.makeText(this, "Get Good Lock from the Galaxy Store first", Toast.LENGTH_LONG).show()
    }
}

/** Android has no public call for this, so it may do nothing on some versions. */
@SuppressLint("WrongConstant", "PrivateApi")
fun Context.openNotifications() {
    runCatching {
        val service = getSystemService("statusbar")
        Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(service)
    }
}

internal data class Battery(val level: Int, val charging: Boolean, val known: Boolean = true)

@Composable
internal fun rememberBattery(): Battery {
    val context = LocalContext.current
    fun read(intent: Intent): Battery {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        return Battery(level * 100 / scale, intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
    }
    // Android keeps the last word about it for whoever asks, so the first picture is right already.
    var battery by remember {
        val last = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        mutableStateOf(last?.let { read(it) } ?: Battery(100, false, known = false))
    }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                battery = read(intent)
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose { context.unregisterReceiver(receiver) }
    }
    return battery
}

/** What the phone's radios are really doing right now. */
internal data class Connectivity(
    val airplane: Boolean = false,
    val wifi: Boolean = false,
    val online: Boolean = false,
    val bluetooth: Boolean = false,
    val focus: Boolean = false,
    val bars: Int = 0,
    /** Whether Wi-Fi is switched on, which it can be without being on any network. */
    val wifiOn: Boolean = false,
    val wifiName: String = "",
    /** Whether mobile data is switched on, which it can be while Wi-Fi does the work. */
    val dataOn: Boolean = false,
    /** Null when the phone does not say. */
    val hotspot: Boolean? = null,
    /** The names of what is connected by Bluetooth. */
    val devices: List<String> = emptyList()
)

/** What was read last, so that a bar that has only just come does not begin without a signal. */
private var lastKnown = Connectivity()

/** [closely] also asks for what only Control Center shows. */
private fun readConnectivity(context: Context, closely: Boolean): Connectivity {
    fun global(name: String) =
        runCatching { Settings.Global.getInt(context.contentResolver, name, 0) != 0 }.getOrDefault(false)
    val network = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        manager.getNetworkCapabilities(manager.activeNetwork)
    }.getOrNull()
    val bars = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            context.getSystemService(TelephonyManager::class.java).signalStrength?.level ?: 0
        } else {
            0
        }
    }.getOrDefault(0)
    val filter = runCatching {
        context.getSystemService(NotificationManager::class.java).currentInterruptionFilter
    }.getOrDefault(NotificationManager.INTERRUPTION_FILTER_ALL)
    return Connectivity(
        airplane = global(Settings.Global.AIRPLANE_MODE_ON),
        wifi = network?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
        online = network != null,
        bluetooth = global("bluetooth_on"),
        focus = filter > NotificationManager.INTERRUPTION_FILTER_ALL,
        bars = bars,
        wifiOn = runCatching { context.applicationContext.getSystemService(WifiManager::class.java).isWifiEnabled }.getOrDefault(false),
        wifiName = if (closely) networkName(context) else "",
        dataOn = runCatching { context.getSystemService(TelephonyManager::class.java).isDataEnabled }.getOrDefault(false),
        hotspot = if (closely) hotspotOn(context) else null,
        devices = if (closely) pairedDevices(context).filter { it.connected }.map { it.name } else emptyList()
    )
}

@Composable
internal fun rememberConnectivity(everyMillis: Long, active: Boolean = true, closely: Boolean = false): Connectivity = rememberConnected(everyMillis, active, closely).value

/** The same for those who do not want to be built anew with every change, but read it where they need it. */
@Composable
internal fun rememberConnected(everyMillis: Long, active: Boolean = true, closely: Boolean = false): State<Connectivity> {
    val context = LocalContext.current
    val known = remember { mutableStateOf(lastKnown) }
    var state by known
    val seen = rememberSeen()
    LaunchedEffect(everyMillis, active, seen) {
        while (active) {
            seen.awaited()
            state = withContext(Dispatchers.IO) { readConnectivity(context, closely) }
            lastKnown = if (closely) state else state.copy(wifiName = lastKnown.wifiName, hotspot = lastKnown.hotspot, devices = lastKnown.devices)
            PhoneControls.rest(everyMillis)
        }
    }
    return known
}

/** The page about one Focus, or about all of them. */
internal fun Context.openFocus(id: String?) {
    FocusPages.about = id
    openSkuiSettings(if (id == null) SettingsPage.Focus else SettingsPage.FocusOne)
}

internal fun Context.openFocusAccess() = open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))

/** What stands to the left of the island. The lock screen has the time in large type, so the network goes there. */
enum class StatusLead { Time, Network }

/** How much stays free between the edge of the screen, [half] a screen from the middle, and an island that is [taken] so far. */
internal fun leadRoom(half: Dp, taken: Int): Dp = half - when (taken) {
    0 -> 58.dp
    1 -> 90.dp
    else -> 101.dp
} - 5.dp

/** [name] where there are [room] dp for it: "Jio True5G" gives way to "Jio", which is what the network is called, before it is cut off. */
internal fun leadName(name: String, room: Float): String {
    fun fits(words: String) = words.length * 7.6f <= room - 12f
    if (fits(name)) return name
    val parts = name.split(' ').filter { it.isNotBlank() }
    return (parts.size - 1 downTo 1).map { parts.take(it).joinToString(" ") }.firstOrNull { fits(it) } ?: parts.firstOrNull().orEmpty()
}

/** The mobile network's name, as the phone reports it, or nothing without a SIM. */
@Composable
internal fun rememberNetworkName(): String {
    val context = LocalContext.current
    return remember {
        runCatching { context.getSystemService(TelephonyManager::class.java).networkOperatorName }.getOrNull().orEmpty().trim()
    }
}

@Composable
internal fun SignalBars(bars: Int, ink: Color = Color.White) {
    Canvas(Modifier.width(18.dp).height(12.dp).semantics { contentDescription = "Signal $bars of 4" }) {
        val bar = size.width / 5.5f
        repeat(4) { index ->
            val tall = size.height * (0.4f + 0.2f * index)
            drawRoundRect(
                ink.copy(alpha = if (index < bars) 1f else 0.35f),
                topLeft = Offset(index * bar * 1.5f, size.height - tall),
                size = Size(bar, tall),
                cornerRadius = CornerRadius(bar / 3f)
            )
        }
    }
}

/** The line along the top of Control Center: network on the left, rotation lock and battery on the right. For a moment [words] about what has just been switched take its place. */
@Composable
internal fun ControlStatus(rotationLocked: Boolean, words: String?, modifier: Modifier = Modifier) {
    AnimatedContent(words, modifier, transitionSpec = { fadeIn(tween(170)) togetherWith fadeOut(tween(130)) }, contentAlignment = Alignment.Center, label = "control_status") { told ->
        if (told == null) StatusLine(rotationLocked) else Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(told, color = Color.White, fontSize = ptText(15f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StatusLine(rotationLocked: Boolean) {
    val battery = rememberBattery()
    val connection = rememberConnectivity(2000L)
    val network = rememberNetworkName()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (connection.airplane) {
            Icon(Signs.AirplanemodeActive, "Airplane mode", Modifier.size(17.dp), Color.White)
        } else {
            SignalBars(connection.bars)
            if (network.isNotEmpty()) {
                Spacer(Modifier.width(5.dp))
                Text(network, color = Color.White, fontSize = ptText(15f), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        if (connection.wifi) {
            Spacer(Modifier.width(5.dp))
            Icon(Signs.Wifi, "Wi-Fi", Modifier.size(18.dp), Color.White)
        }
        Spacer(Modifier.weight(1f))
        if (rotationLocked) {
            Icon(Signs.ScreenLockRotation, "Rotation locked", Modifier.size(15.dp), Color.White)
            Spacer(Modifier.width(5.dp))
        }
        Text("${battery.level}%", color = Color.White, fontSize = ptText(15f), fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.width(5.dp))
        Canvas(Modifier.width(28.dp).height(13.dp)) {
            val body = size.width - 3.dp.toPx()
            val line = 1.dp.toPx()
            val inset = 2.dp.toPx()
            drawRoundRect(
                Color.White.copy(alpha = 0.45f), Offset(line / 2f, line / 2f), Size(body - line, size.height - line),
                CornerRadius(4.dp.toPx()), style = Stroke(line)
            )
            drawRoundRect(
                if (battery.charging) Green else if (battery.level <= 20) Color(0xFFFF453A) else Color.White,
                Offset(inset, inset), Size((body - inset * 2f) * battery.level / 100f, size.height - inset * 2f),
                CornerRadius(2.5.dp.toPx())
            )
            drawRoundRect(
                Color.White.copy(alpha = 0.5f), Offset(body + 1.dp.toPx(), size.height * 0.33f),
                Size(2.dp.toPx(), size.height * 0.34f), CornerRadius(1.dp.toPx())
            )
        }
    }
}

/**
 * Clock on the left; signal, Wi-Fi and battery on the right, all from live system values. Tapping the
 * left side opens notifications and the right side opens Control Center. The [grabber] is the short line
 * that marks where Control Center can be pulled from.
 */
@Composable
fun IosStatusBar(
    height: Dp, onNotifications: () -> Unit, onControls: () -> Unit, modifier: Modifier = Modifier,
    lead: StatusLead = StatusLead.Time, grabber: Boolean = false,
    /** The island is wider by a padlock, and what stands beside it gives way. */
    wide: Boolean = false,
    /** White, but black over a light app. */
    ink: Color = Color.White,
    /** Also marks the microphone and the camera being used, where Android's own mark cannot be seen. */
    watched: Boolean = false
) {
    val aside by animateFloatAsState(if (wide) 8.5f else 0f, iosFloat(0.4f, 1f), label = "aside")
    // What stands on the right keeps to the middle between the island and the edge as well.
    val over = animateFloatAsState(if (IslandRoom.taken > 0) 10.5f else 0f, iosFloat(0.4f, 1f), label = "over")
    val unit = pt(1f)
    val network = rememberNetworkName()
    val context = LocalContext.current
    val battery = rememberBattery()
    val connection = rememberConnectivity(4000L)
    // Never so low that the words reach out of the bar.
    val low = (rememberLevel() * 2 - height).coerceIn(0.dp, (height - 19.dp).coerceAtLeast(0.dp))
    val latestNotifications by rememberUpdatedState(onNotifications)
    val latestControls by rememberUpdatedState(onControls)
    val minute = rememberMinute()
    val time = remember(minute) {
        LocalTime.now().format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm"))
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(Unit) {
                detectTapGestures { if (it.x < size.width / 2) latestNotifications() else latestControls() }
            }
            .drawBehind {
                if (!grabber) return@drawBehind
                val unit = size.width / Ios.SCREEN
                val wide = 55f * unit
                drawRoundRect(
                    Color.White.copy(alpha = 0.5f), Offset(size.width - 46f * unit - wide, size.height + 1f * unit),
                    Size(wide, 2.6f * unit), CornerRadius(1.3f * unit)
                )
            }
            // On the island's own middle line, which lies lower than that of the bar.
            .padding(top = low)
            .freeAtEnd { unit * (35.7f - aside - over.value).coerceAtLeast(0f) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        // In the middle between the edge and the island, and on the island's own middle line. An island at work takes some of that room, and the time moves over
        // with it, so that it never stands closer to the island than to the edge. The name of a network is shortened when it still does not fit.
        val whole = pt((147f - 2f * aside).coerceAtLeast(0f))
        val half = (LocalConfiguration.current.screenWidthDp / 2f).dp
        val timeRoom = animateDpAsState(if (IslandRoom.taken == 0) whole else minOf(whole, half - if (IslandRoom.taken == 1) 78.dp else 97.dp), iosSpring(0.4f, 1f), label = "time_room")
        val free = animateDpAsState(minOf(whole, leadRoom((LocalConfiguration.current.screenWidthDp / 2f).dp, IslandRoom.taken)), iosSpring(0.4f, 1f), label = "lead_room")
        AnimatedContent(
            lead to if (lead == StatusLead.Time) "" else leadName(network, minOf(whole, leadRoom((LocalConfiguration.current.screenWidthDp / 2f).dp, IslandRoom.taken)).value),
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) }, contentAlignment = Alignment.Center, label = "lead"
        ) { (now, name) ->
            Box(Modifier.asWide { if (now == StatusLead.Time) timeRoom.value else free.value }.padding(start = if (now == StatusLead.Time) 0.dp else 10.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (now == StatusLead.Time) time else name, color = ink, fontSize = ptText(if (now == StatusLead.Time) 17f else 15f),
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                // The Focus that is on stands beside the time, which stays where it is for that.
                val focus = Focuses.now
                if (focus != null && now == StatusLead.Time && IslandRoom.taken == 0) {
                    FocusMark(focus.sign, 13.5.dp, ink, Modifier.offset(x = if (time.length > 4) 33.dp else 28.dp).semantics { contentDescription = "Focus, ${focus.name}" })
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (watched) {
            WatchDot()
            Spacer(Modifier.width(6.dp))
        }
        // Beside an island at work iOS leaves out the signal, and beside a wide one only the battery still fits.
        val roomy = IslandRoom.taken < 2
        if (roomy && connection.airplane) {
            Icon(Signs.AirplanemodeActive, "Airplane mode", Modifier.size(17.dp), ink)
        } else if (IslandRoom.taken == 0) {
            SignalBars(connection.bars, ink)
        }
        if (roomy && connection.wifi) {
            Spacer(Modifier.width(5.dp))
            Icon(Signs.Wifi, "Wi-Fi", Modifier.size(18.dp), ink)
        }
        Spacer(Modifier.width(6.dp))
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.width(28.dp).height(13.dp)) {
                val body = size.width - 3.dp.toPx()
                val corner = CornerRadius(4.dp.toPx())
                drawRoundRect(ink.copy(alpha = 0.4f), size = Size(body, size.height), cornerRadius = corner)
                // The full part ends in a straight edge, however little it is.
                clipRect(right = body * battery.level / 100f) {
                    drawRoundRect(
                        when {
                            battery.charging -> Green
                            battery.level <= 20 -> Color(0xFFFF453A)
                            else -> ink
                        },
                        size = Size(body, size.height), cornerRadius = corner
                    )
                }
                drawRoundRect(
                    ink.copy(alpha = 0.5f),
                    topLeft = Offset(body + 1.dp.toPx(), size.height * 0.33f),
                    size = Size(2.dp.toPx(), size.height * 0.34f),
                    cornerRadius = CornerRadius(1.dp.toPx())
                )
            }
            if (LauncherState.prefs.batteryPercent) {
                // One colour for all of it, as on an iPhone. In two, one for each side of the edge, a digit in the middle falls apart.
                val digits = if (battery.charging || battery.level <= 20) Color.White else if (ink.red > 0.5f) Color.Black else Color.White
                Box(Modifier.width(28.dp).height(13.dp).padding(end = 3.dp), contentAlignment = Alignment.Center) {
                    Text("${battery.level}", color = digits, fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

/**
 * The current minute since 1970. It follows Android's own clock signals, because a timer of ours stops
 * while the phone sleeps and would show an old time on waking.
 */
@Composable
fun rememberMinute(): Long {
    val context = LocalContext.current
    var minute by remember { mutableLongStateOf(System.currentTimeMillis() / 60000L) }
    // While the screen is dark nobody tells the time, and what Android says as it lights up comes after the first pictures. They would show the old one.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { minute = System.currentTimeMillis() / 60000L }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                minute = System.currentTimeMillis() / 60000L
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        onDispose { context.unregisterReceiver(receiver) }
    }
    return minute
}

/** How far the Dock stays off the bottom: as on an iPhone, or above Android's own buttons. */
@Composable
fun rememberDockGap(): Dp {
    val bar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The line for gestures takes up to 24 dp and may lie over the foot of the Dock. Buttons are 48 dp high and need their room.
    return if (bar > 32.dp) bar else pt(Ios.DOCK_BOTTOM)
}

/** The status bar's full height even while SKUI hides it, so nothing jumps when it comes and goes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberTopInset(): Dp =
    maxOf(WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding(), 36.dp)

/** The flashlight, which can also be switched from outside SKUI. */
class Torch(
    val on: Boolean, val toggle: () -> Unit,
    /** How many strengths the lamp has; 1 when it can only be on or off. */
    val levels: Int = 1, val level: Int = 1, val dim: (Int) -> Unit = {}
)

@Composable
fun rememberTorch(): Torch {
    val context = LocalContext.current
    val cameras = remember { context.getSystemService(CameraManager::class.java) }
    var camera by remember { mutableStateOf<String?>(null) }
    var on by remember { mutableStateOf(false) }
    var levels by remember { mutableIntStateOf(1) }
    var level by remember { mutableIntStateOf(1) }
    // Asking the camera service is slow, so it happens in the background before it is needed.
    LaunchedEffect(Unit) {
        camera = withContext(Dispatchers.IO) {
            runCatching {
                cameras.cameraIdList.firstOrNull {
                    val info = cameras.getCameraCharacteristics(it)
                    info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                        info.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                }
            }.getOrNull()
        }
        val mine = camera
        if (mine != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            levels = withContext(Dispatchers.IO) {
                runCatching {
                    cameras.getCameraCharacteristics(mine).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL)
                }.getOrNull() ?: 1
            }
            level = runCatching { cameras.getTorchStrengthLevel(mine) }.getOrDefault(1)
        }
    }
    DisposableEffect(camera) {
        val mine = camera
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == mine) on = enabled
            }

            override fun onTorchStrengthLevelChanged(cameraId: String, newStrengthLevel: Int) {
                if (cameraId == mine) level = newStrengthLevel
            }
        }
        if (mine != null) cameras.registerTorchCallback(callback, null)
        onDispose { if (mine != null) cameras.unregisterTorchCallback(callback) }
    }
    return Torch(
        on, { camera?.let { runCatching { cameras.setTorchMode(it, !on) } } }, levels, level,
        dim = { wanted ->
            val mine = camera
            if (mine != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                level = wanted
                runCatching { cameras.turnOnTorchWithStrengthLevel(mine, wanted.coerceIn(1, levels)) }
            }
        }
    )
}

@Composable
internal fun MediaControls(
    audio: AudioManager, playing: Boolean, iconSize: Dp, spread: Arrangement.Horizontal = Arrangement.SpaceEvenly,
    modifier: Modifier = Modifier.fillMaxWidth(), dull: Boolean = false
) {
    val beside = if (dull) 0.62f else 1f
    Row(
        modifier = modifier,
        horizontalArrangement = spread,
        verticalAlignment = Alignment.CenterVertically
    ) {
        MediaButton(PlayerSign.Previous, "Previous", iconSize, beside) { PhoneFeed.previous(audio) }
        PlayButton(audio, playing, iconSize)
        MediaButton(PlayerSign.Next, "Next", iconSize, beside) { PhoneFeed.next(audio) }
    }
}

@Composable
internal fun PlayButton(audio: AudioManager, playing: Boolean, iconSize: Dp) {
    MediaButton(if (playing) PlayerSign.Pause else PlayerSign.Play, if (playing) "Pause" else "Play", iconSize) { PhoneFeed.playPause(audio) }
}

@Composable
private fun MediaButton(sign: PlayerSign, label: String, iconSize: Dp, strong: Float = 1f, onClick: () -> Unit) {
    PlayerGlyph(
        sign, Modifier.clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = label }.padding(4.dp).size(iconSize)
            // As one picture, for its triangles lie over each other.
            .then(if (strong < 1f) Modifier.graphicsLayer { alpha = strong } else Modifier).padding(iconSize * 0.05f)
    )
}
