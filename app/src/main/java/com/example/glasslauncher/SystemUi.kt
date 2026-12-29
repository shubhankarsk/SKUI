package com.example.glasslauncher

import androidx.compose.runtime.MutableState
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraCharacteristics
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import android.text.format.DateFormat
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
private val Orange = Color(0xFFFF9F0A)

fun Context.open(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

internal fun Context.openSkuiSettings(page: SettingsPage = SettingsPage.Root) {
    SettingsActivity.wanted = page
    open(Intent(this, SettingsActivity::class.java))
}

/** Android has no public call for this, so it may do nothing on some versions. */
@SuppressLint("WrongConstant", "PrivateApi")
fun Context.openNotifications() {
    runCatching {
        val service = getSystemService("statusbar")
        Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(service)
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
internal data class Connectivity(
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
internal fun rememberConnectivity(everyMillis: Long, active: Boolean = true): Connectivity {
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
fun IosStatusBar(
    height: Dp, onNotifications: () -> Unit, onControls: () -> Unit, modifier: Modifier = Modifier, showTime: Boolean = true
) {
    val context = LocalContext.current
    val battery = rememberBattery()
    val connection = rememberConnectivity(4000L)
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
            .padding(horizontal = 26.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The lock screen already shows the time in large type.
        if (showTime) Text(time, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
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
fun DynamicIsland(modifier: Modifier = Modifier, open: MutableState<Boolean> = remember { mutableStateOf(false) }) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val battery = rememberBattery()
    var expanded by open
    val media = PhoneFeed.media
    var sounding by remember { mutableStateOf(false) }
    val playing = media?.playing ?: sounding

    LaunchedEffect(Unit) {
        while (true) {
            sounding = audio.isMusicActive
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
                modifier = Modifier.width(340.dp).padding(start = 20.dp, end = 20.dp, top = 38.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (playing || media != null) {
                        Cover(media, 13.dp, Modifier.size(56.dp))
                        Spacer(Modifier.width(12.dp))
                    }
                    SongName(media, playing, 16, Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    if (playing) {
                        SoundBars(true, Orange, Modifier.width(24.dp).height(20.dp))
                    } else {
                        Text(
                            "${battery.level}%",
                            color = if (battery.charging) Green else Color.White.copy(alpha = 0.7f),
                            fontSize = 15.sp
                        )
                    }
                }
                if (media != null) Scrubber(media)
                MediaControls(audio, playing, 36.dp)
            }
        } else {
            val active = playing || battery.charging
            Row(
                modifier = Modifier.width(if (active) 168.dp else 116.dp).height(34.dp).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (playing) {
                    Cover(media, 6.dp, Modifier.size(23.dp))
                    SoundBars(true, Orange, Modifier.width(19.dp).height(15.dp))
                } else if (active) {
                    Icon(Icons.Rounded.Bolt, null, Modifier.size(17.dp), Green)
                    Text("${battery.level}%", color = Green, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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

/** The status bar's full height even while SKUI hides it, so nothing jumps when it comes and goes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberTopInset(): Dp =
    maxOf(WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding(), 36.dp)

/** The flashlight, which can also be switched from outside SKUI. */
class Torch(val on: Boolean, val toggle: () -> Unit)

@Composable
fun rememberTorch(): Torch {
    val context = LocalContext.current
    val cameras = remember { context.getSystemService(CameraManager::class.java) }
    var camera by remember { mutableStateOf<String?>(null) }
    var on by remember { mutableStateOf(false) }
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
    }
    DisposableEffect(camera) {
        val mine = camera
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == mine) on = enabled
            }
        }
        if (mine != null) cameras.registerTorchCallback(callback, null)
        onDispose { if (mine != null) cameras.unregisterTorchCallback(callback) }
    }
    return Torch(on) { camera?.let { runCatching { cameras.setTorchMode(it, !on) } } }
}

@Composable
internal fun MediaControls(audio: AudioManager, playing: Boolean, iconSize: Dp) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        MediaButton(Icons.Rounded.SkipPrevious, "Previous", iconSize) { PhoneFeed.previous(audio) }
        PlayButton(audio, playing, iconSize)
        MediaButton(Icons.Rounded.SkipNext, "Next", iconSize) { PhoneFeed.next(audio) }
    }
}

@Composable
internal fun PlayButton(audio: AudioManager, playing: Boolean, iconSize: Dp) {
    MediaButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", iconSize) {
        PhoneFeed.playPause(audio)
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
