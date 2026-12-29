package com.example.glasslauncher

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.text.format.DateFormat
import android.view.KeyEvent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Green = Color(0xFF30D158)
private val Blue = Color(0xFF0A84FF)
private val Orange = Color(0xFFFF9F0A)

private fun sendMediaKey(audio: AudioManager, code: Int) {
    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
}

fun Context.open(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

fun Context.openSkuiSettings() = open(Intent(this, SettingsActivity::class.java))

/** Android has no public call for this, so it may do nothing on some versions. */
@SuppressLint("WrongConstant", "PrivateApi")
fun Context.openNotifications() {
    runCatching {
        val service = getSystemService("statusbar")
        Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(service)
    }
}

fun launchBixbyOrAssistant(context: Context) {
    val bixby = Intent()
        .setClassName(
            "com.samsung.android.bixby.agent",
            "com.samsung.android.bixby.assistanthome.AssistantHomeLauncherActivity"
        )
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(bixby) }.isFailure) {
        context.open(Intent(Intent.ACTION_VOICE_COMMAND))
    }
}

private data class Battery(val level: Int, val charging: Boolean)

@Composable
private fun rememberBattery(): Battery {
    val context = LocalContext.current
    var battery by remember { mutableStateOf(Battery(100, false)) }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                battery = Battery(level * 100 / scale, intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose { context.unregisterReceiver(receiver) }
    }
    return battery
}

/** What the phone's radios are really doing right now. */
private data class Connectivity(
    val airplane: Boolean = false,
    val wifi: Boolean = false,
    val online: Boolean = false,
    val bluetooth: Boolean = false,
    val focus: Boolean = false,
    val bars: Int = 0
)

private fun readConnectivity(context: Context): Connectivity {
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
        bars = bars
    )
}

@Composable
private fun rememberConnectivity(everyMillis: Long, active: Boolean = true): Connectivity {
    val context = LocalContext.current
    var state by remember { mutableStateOf(Connectivity()) }
    LaunchedEffect(everyMillis, active) {
        while (active) {
            state = withContext(Dispatchers.IO) { readConnectivity(context) }
            delay(everyMillis)
        }
    }
    return state
}

/**
 * Clock on the left; signal, Wi-Fi and battery on the right, all from live system values. Tapping the
 * left side opens notifications and the right side opens Control Center.
 */
@Composable
fun IosStatusBar(height: Dp, onNotifications: () -> Unit, onControls: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val battery = rememberBattery()
    val connection = rememberConnectivity(4000L)
    val latestNotifications by rememberUpdatedState(onNotifications)
    val latestControls by rememberUpdatedState(onControls)
    var minute by remember { mutableLongStateOf(System.currentTimeMillis() / 60000L) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            minute = now / 60000L
            delay(60000L - now % 60000L + 20L)
        }
    }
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
            .padding(horizontal = 26.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(time, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        if (connection.airplane) {
            Icon(Icons.Rounded.AirplanemodeActive, "Airplane mode", Modifier.size(17.dp), Color.White)
        } else {
            Canvas(Modifier.width(18.dp).height(12.dp).semantics { contentDescription = "Signal ${connection.bars} of 4" }) {
                val bar = size.width / 5.5f
                repeat(4) { index ->
                    val tall = size.height * (0.4f + 0.2f * index)
                    drawRoundRect(
                        Color.White.copy(alpha = if (index < connection.bars) 1f else 0.35f),
                        topLeft = Offset(index * bar * 1.5f, size.height - tall),
                        size = Size(bar, tall),
                        cornerRadius = CornerRadius(bar / 3f)
                    )
                }
            }
        }
        if (connection.wifi) {
            Spacer(Modifier.width(5.dp))
            Icon(Icons.Rounded.Wifi, "Wi-Fi", Modifier.size(18.dp), Color.White)
        }
        Spacer(Modifier.width(6.dp))
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.width(28.dp).height(13.dp)) {
                val body = size.width - 3.dp.toPx()
                val corner = CornerRadius(4.dp.toPx())
                drawRoundRect(Color.White.copy(alpha = 0.4f), size = Size(body, size.height), cornerRadius = corner)
                drawRoundRect(
                    when {
                        battery.charging -> Green
                        battery.level <= 20 -> Color(0xFFFF453A)
                        else -> Color.White
                    },
                    size = Size(body * battery.level / 100f, size.height),
                    cornerRadius = corner
                )
                drawRoundRect(
                    Color.White.copy(alpha = 0.5f),
                    topLeft = Offset(body + 1.dp.toPx(), size.height * 0.33f),
                    size = Size(2.dp.toPx(), size.height * 0.34f),
                    cornerRadius = CornerRadius(1.dp.toPx())
                )
            }
            Text(
                "${battery.level}",
                color = if (battery.level > 50 && !battery.charging) Color.Black else Color.White,
                fontSize = 10.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 3.dp)
            )
        }
    }
}

/** Hugs the camera at rest, widens for charging or music, and opens into media controls. */
@Composable
fun DynamicIsland(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val battery = rememberBattery()
    var expanded by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            playing = audio.isMusicActive
            delay(1000L)
        }
    }
    LaunchedEffect(expanded) {
        if (expanded) {
            delay(6000L)
            expanded = false
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(if (expanded) 40.dp else 18.dp))
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { expanded = !expanded }
            .animateContentSize(spring(dampingRatio = 0.72f, stiffness = 340f))
            .semantics { contentDescription = "Dynamic Island" }
    ) {
        if (expanded) {
            Column(
                modifier = Modifier.width(340.dp).padding(start = 22.dp, end = 22.dp, top = 40.dp, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (playing) "Now Playing" else "Not Playing",
                        color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "${battery.level}%",
                        color = if (battery.charging) Green else Color.White.copy(alpha = 0.7f),
                        fontSize = 15.sp
                    )
                }
                MediaControls(audio, playing, 36.dp)
            }
        } else {
            val active = playing || battery.charging
            Row(
                modifier = Modifier.width(if (active) 168.dp else 116.dp).height(34.dp).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (active) {
                    Icon(
                        if (playing) Icons.Rounded.MusicNote else Icons.Rounded.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = if (playing) Orange else Green
                    )
                    Text(
                        "${battery.level}%",
                        color = if (battery.charging) Green else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaControls(audio: AudioManager, playing: Boolean, iconSize: Dp) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        MediaButton(Icons.Rounded.SkipPrevious, "Previous", iconSize) {
            sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
        MediaButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", iconSize) {
            sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        }
        MediaButton(Icons.Rounded.SkipNext, "Next", iconSize) {
            sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_NEXT)
        }
    }
}

@Composable
private fun MediaButton(icon: ImageVector, label: String, iconSize: Dp, onClick: () -> Unit) {
    Icon(
        icon,
        contentDescription = label,
        modifier = Modifier.clip(CircleShape).clickable(onClick = onClick).padding(4.dp).size(iconSize),
        tint = Color.White
    )
}

/**
 * iOS-style Control Center. Android does not let apps switch the radios, so those buttons show the
 * real state and open the matching system panel.
 */
@Composable
fun ControlCenter(
    topInset: Dp,
    visible: Boolean,
    onClose: () -> Unit,
    onDrag: (Float) -> Unit,
    onRelease: (Float) -> Unit
) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val cameras = remember { context.getSystemService(CameraManager::class.java) }
    val connection = rememberConnectivity(1000L, visible)
    var torchCamera by remember { mutableStateOf<String?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    val maxVolume = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableFloatStateOf(0.5f) }
    var brightness by remember { mutableFloatStateOf(0.5f) }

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
            brightness =
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        }
        while (visible) {
            playing = audio.isMusicActive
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
    val latestDrag by rememberUpdatedState(onDrag)
    val latestRelease by rememberUpdatedState(onRelease)

    fun openInternet() {
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Settings.Panel.ACTION_INTERNET_CONNECTIVITY
        } else {
            Settings.ACTION_WIFI_SETTINGS
        }
        context.open(Intent(action))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (LauncherState.backdrop == null) 0.5f else 0.18f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
            .pointerInput(Unit) {
                // The panel follows the finger back up and keeps its speed when let go.
                val tracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = { latestRelease(tracker.calculateVelocity().y) },
                    onDragCancel = { latestRelease(0f) }
                ) { change, amount ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    latestDrag(amount)
                }
            }
            .padding(start = 28.dp, end = 28.dp, top = topInset + 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            GlassCard(34, Modifier.weight(1f).aspectRatio(1f), Alignment.Center) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        RoundToggle(Icons.Rounded.AirplanemodeActive, "Airplane mode", connection.airplane, Orange) {
                            context.open(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
                        }
                        RoundToggle(
                            Icons.Rounded.SignalCellularAlt, "Mobile data", connection.online && !connection.wifi, Green
                        ) { openInternet() }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        RoundToggle(Icons.Rounded.Wifi, "Wi-Fi", connection.wifi, Blue) { openInternet() }
                        RoundToggle(Icons.Rounded.Bluetooth, "Bluetooth", connection.bluetooth, Blue) {
                            context.open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                        }
                    }
                }
            }
            GlassCard(34, Modifier.weight(1f).aspectRatio(1f)) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(Icons.Rounded.MusicNote, null, Modifier.size(26.dp), Color.White.copy(alpha = 0.8f))
                    Text(
                        if (playing) "Now Playing" else "Not Playing",
                        color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                    )
                    MediaControls(audio, playing, 30.dp)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f).height(168.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                GlassCard(38, Modifier.fillMaxWidth().weight(1f), Alignment.CenterStart) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { context.open(Intent("android.settings.ZEN_MODE_SETTINGS")) }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(44.dp).background(
                                if (connection.focus) Color(0xFF5E5CE6) else Color.White.copy(alpha = 0.18f), CircleShape
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.DarkMode, null, Modifier.size(24.dp), Color.White)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Focus", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            if (connection.focus) {
                                Text("On", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RoundButton(Icons.Rounded.FlashlightOn, "Flashlight", torchOn) {
                        torchCamera?.let { camera -> runCatching { cameras.setTorchMode(camera, !torchOn) } }
                    }
                    RoundButton(Icons.Rounded.Timer, "Timer") { context.open(Intent(AlarmClock.ACTION_SHOW_TIMERS)) }
                }
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                VerticalSlider(Icons.Rounded.LightMode, "Brightness", brightness, Modifier.weight(1f)) { value ->
                    if (Settings.System.canWrite(context)) {
                        brightness = value
                        runCatching {
                            Settings.System.putInt(
                                context.contentResolver,
                                Settings.System.SCREEN_BRIGHTNESS,
                                (value * 255).toInt().coerceIn(1, 255)
                            )
                        }
                    } else {
                        onClose()
                        context.open(
                            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                        )
                    }
                }
                VerticalSlider(Icons.Rounded.VolumeUp, "Volume", volume, Modifier.weight(1f)) { value ->
                    volume = value
                    runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (value * maxVolume).toInt(), 0) }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RoundButton(Icons.Rounded.Calculate, "Calculator") {
                context.open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))
            }
            RoundButton(Icons.Rounded.PhotoCamera, "Camera") {
                context.open(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            }
            RoundButton(Icons.Rounded.Mic, "Assistant") { launchBixbyOrAssistant(context) }
            RoundButton(Icons.Rounded.Settings, "Phone settings") { context.open(Intent(Settings.ACTION_SETTINGS)) }
        }
    }
}

@Composable
private fun RoundToggle(icon: ImageVector, label: String, on: Boolean, tint: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(if (on) tint else Color.White.copy(alpha = 0.18f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = "$label, ${if (on) "on" else "off"}", modifier = Modifier.size(27.dp), tint = Color.White)
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, on: Boolean = false, onClick: () -> Unit) {
    GlassCard(38, Modifier.size(72.dp), Alignment.Center) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (on) Color.White else Color.Transparent)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(30.dp), tint = if (on) Blue else Color.White)
        }
    }
}

@Composable
private fun VerticalSlider(
    icon: ImageVector, label: String, value: Float, modifier: Modifier, onChange: (Float) -> Unit
) {
    val latestOnChange by rememberUpdatedState(onChange)
    GlassCard(
        radius = 34,
        modifier = modifier
            .height(168.dp)
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                awaitEachGesture {
                    var change = awaitFirstDown()
                    do {
                        latestOnChange((1f - change.position.y / size.height).coerceIn(0f, 1f))
                        change.consume()
                        change = awaitPointerEvent().changes.first()
                    } while (change.pressed)
                }
            }
    ) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(168.dp * value.coerceIn(0f, 1f))
                .background(Color.White.copy(alpha = 0.92f))
        )
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).size(28.dp),
            tint = if (value > 0.2f) Color(0xFF6E6E73) else Color.White
        )
    }
}
