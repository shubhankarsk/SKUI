package com.example.glasslauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val Green = Color(0xFF30D158)
private val Blue = Color(0xFF0A84FF)

private fun sendMediaKey(audio: AudioManager, code: Int) {
    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
}

private fun Context.open(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Shows real battery and playback state, with media controls when expanded. */
@Composable
fun DynamicIsland(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    var expanded by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var battery by remember { mutableIntStateOf(0) }
    var charging by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                battery = level * 100 / scale
                charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose { context.unregisterReceiver(receiver) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            playing = audio.isMusicActive
            delay(1000L)
        }
    }
    LaunchedEffect(expanded) {
        if (expanded) {
            delay(5000L)
            expanded = false
        }
    }

    Surface(
        onClick = { expanded = !expanded },
        shape = RoundedCornerShape(if (expanded) 36.dp else 20.dp),
        color = Color.Black,
        modifier = modifier
            .animateContentSize(spring(dampingRatio = 0.75f, stiffness = 380f))
            .semantics { contentDescription = "Dynamic Island" }
    ) {
        if (expanded) {
            Column(
                modifier = Modifier.width(330.dp).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (playing) "Now playing" else "Nothing playing", color = Color.White, fontSize = 14.sp)
                    Text("$battery%", color = if (charging) Green else Color.White, fontSize = 14.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    MediaButton("⏮", "Previous") { sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
                    MediaButton("⏯", "Play or pause") { sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
                    MediaButton("⏭", "Next") { sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_NEXT) }
                }
            }
        } else {
            val active = playing || charging
            Row(
                modifier = Modifier.width(if (active) 210.dp else 120.dp).height(34.dp).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (active) {
                    Text(if (playing) "♫" else "⚡", color = Green, fontSize = 15.sp)
                    Text("$battery%", color = Green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun MediaButton(symbol: String, label: String, onClick: () -> Unit) {
    Text(
        symbol,
        color = Color.White,
        fontSize = 28.sp,
        modifier = Modifier.clickable(onClick = onClick).padding(6.dp).semantics { contentDescription = label }
    )
}

/** iOS-style Control Center. Toggles that Android reserves open the matching system panel. */
@Composable
fun ControlCenter(onClose: () -> Unit) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val cameras = remember { context.getSystemService(CameraManager::class.java) }
    val torchCamera = remember {
        runCatching {
            cameras.cameraIdList.firstOrNull {
                val info = cameras.getCameraCharacteristics(it)
                info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    info.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        }.getOrNull()
    }
    var torchOn by remember { mutableStateOf(false) }
    val maxVolume = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember {
        mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume)
    }
    var brightness by remember {
        mutableFloatStateOf(
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        )
    }

    DisposableEffect(Unit) {
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == torchCamera) torchOn = enabled
            }
        }
        cameras.registerTorchCallback(callback, null)
        onDispose { cameras.unregisterTorchCallback(callback) }
    }

    val internet = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        Settings.Panel.ACTION_INTERNET_CONNECTIVITY
    } else {
        Settings.ACTION_WIFI_SETTINGS
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.8f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Tile("Airplane", Modifier.weight(1f)) { context.open(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) }
            Tile("Internet", Modifier.weight(1f), Blue) { context.open(Intent(internet)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Tile("Bluetooth", Modifier.weight(1f), Blue) { context.open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            Tile("Focus", Modifier.weight(1f)) {
                context.open(Intent("android.settings.ZEN_MODE_SETTINGS"))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Tile("⏮", Modifier.weight(1f)) { sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
            Tile("⏯", Modifier.weight(1f)) { sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
            Tile("⏭", Modifier.weight(1f)) { sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_NEXT) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            VerticalSlider("Brightness", brightness, Modifier.weight(1f)) { value ->
                if (Settings.System.canWrite(context)) {
                    brightness = value
                    Settings.System.putInt(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS,
                        (value * 255).toInt().coerceIn(1, 255)
                    )
                } else {
                    context.open(
                        Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                }
            }
            VerticalSlider("Volume", volume, Modifier.weight(1f)) { value ->
                volume = value
                runCatching {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, (value * maxVolume).toInt(), 0)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Tile("Torch", Modifier.weight(1f), if (torchOn) Color(0xFFFF9F0A) else null) {
                torchCamera?.let { runCatching { cameras.setTorchMode(it, !torchOn) } }
            }
            Tile("Timer", Modifier.weight(1f)) { context.open(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Tile("Calculator", Modifier.weight(1f)) {
                context.open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))
            }
            Tile("Camera", Modifier.weight(1f)) {
                context.open(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            }
        }
    }
}

@Composable
private fun Tile(label: String, modifier: Modifier, tint: Color? = null, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(26.dp),
        color = tint ?: Color.White.copy(alpha = 0.16f),
        modifier = modifier.height(72.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun VerticalSlider(label: String, value: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    val latestOnChange by rememberUpdatedState(onChange)
    Box(
        modifier = modifier
            .height(160.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(Color.White.copy(alpha = 0.16f))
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
                .height((160 * value.coerceIn(0f, 1f)).dp)
                .background(Color.White.copy(alpha = 0.85f))
        )
        Text(
            label,
            color = if (value > 0.15f) Color.Black else Color.White,
            fontSize = 13.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)
        )
    }
}
