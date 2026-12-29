package com.example.glasslauncher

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
import android.view.KeyEvent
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
import androidx.compose.material.icons.rounded.MusicNote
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
internal fun MediaControls(audio: AudioManager, playing: Boolean, iconSize: Dp) {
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
