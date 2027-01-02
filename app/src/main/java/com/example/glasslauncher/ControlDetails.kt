package com.example.glasslauncher

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What a control opens up into when it is held. [wide] and [tall] are in iPhone points. */
internal enum class Detail(val slot: String, val wide: Float, val tall: Float) {
    Connectivity("connectivity", 304f, 478f),
    Wifi("wifi", 330f, 470f),
    Bluetooth("bluetooth", 330f, 470f),
    Brightness("brightness", 300f, 500f),
    Volume("volume", 330f, 420f),
    TextSize("textsize", 330f, 250f),
    Focus("focus", 316f, 342f)
}

/** The detail behind a control, for those that have one. */
internal fun detailOf(id: String): Detail? = Detail.entries.firstOrNull { it.slot == id }

private fun between(a: Float, b: Float, p: Float) = a + (b - a) * p

/**
 * The card a control opens up into. As with a folder, it is the control itself that grows: it starts out exactly over it, at [from],
 * moves to the middle, and what was in it gives way to what there is room for now. [open] runs from 0 to 1 and may go a little beyond.
 */
@Composable
internal fun DetailCard(
    open: Animatable<Float, AnimationVector1D>, from: Rect, to: Rect, startCorner: Dp,
    /** How much smaller than its natural size it is, where there is no room for that. */
    shrink: Float = 1f, small: @Composable () -> Unit, large: @Composable () -> Unit
) {
    val corner = pt(38f)
    // Two moments on the way, and not every step of it, are what this has to be put together anew for.
    val under by remember(open) { derivedStateOf { open.value < 0.45f } }
    val away by remember(open) { derivedStateOf { open.value > 0.3f } }
    val plain = LocalGlassPlain.current
    val ground = LocalPanelGround.current
    Box(
        Modifier
            .layout { measurable, constraints ->
                val p = open.value
                val wide = between(from.width, to.width, p).coerceAtLeast(1f)
                val high = between(from.height, to.height, p).coerceAtLeast(1f)
                val placeable = measurable.measure(Constraints.fixed(wide.roundToInt(), high.roundToInt()))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(
                        (between(from.center.x, to.center.x, p) - wide / 2f).roundToInt(), (between(from.center.y, to.center.y, p) - high / 2f).roundToInt()
                    )
                }
            }
            .glass(if (away) corner else startCorner)
            // Over an app whose picture there is none of, a list has to be on something of its own, or the app's words stand between its lines.
            .drawBehind { if (plain || ground?.bare?.invoke() == true) drawRect(Color(0xFF2A2A2D), alpha = (open.value * 1.6f).coerceIn(0f, 0.97f)) }
            // A touch on the card itself must not close it.
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val narrow = with(density) { from.width.toDp() to from.height.toDp() }
        val broad = with(density) { to.width.toDp() to to.height.toDp() }
        if (under) Box(
            Modifier.requiredSize(narrow.first, narrow.second).graphicsLayer {
                val p = open.value.coerceAtLeast(0f)
                alpha = (1f - p * 3.6f).coerceIn(0f, 1f)
                scaleX = between(1f, 1.5f, p)
                scaleY = scaleX
            }, contentAlignment = Alignment.Center
        ) { small() }
        Box(
            Modifier.requiredSize(broad.first / shrink, broad.second / shrink).graphicsLayer {
                val p = open.value
                // What it holds can be seen while it is still as small as the button, and grows along.
                alpha = ((p - 0.05f) / 0.36f).coerceIn(0f, 1f)
                val now = between(from.width, to.width, p) / to.width
                scaleX = now.coerceIn(0.2f, 1.2f) * shrink
                scaleY = scaleX
            }
        ) { large() }
    }
}

// ---- Every connection ----

/** Four rows of two, each a large button with its name and how things stand, as iOS has it. */
@Composable
internal fun ConnectivityDetail(controls: Controls, onMore: (Detail) -> Unit) {
    val links = controls.connection
    val rows = listOf("airplane" to "quickshare", "wifi" to "bluetooth", "data" to "hotspot", "location" to "nfc")
    Column(Modifier.fillMaxSize().padding(horizontal = pt(12f), vertical = pt(20f)), verticalArrangement = Arrangement.SpaceBetween) {
        rows.forEach { (left, right) ->
            Row(Modifier.fillMaxWidth()) {
                listOf(left, right).forEach { id ->
                    val kind = kindOf(id)!!
                    val on = controls.on(id)
                    val more = detailOf(id)
                    val how = PhoneControls.pending[id]?.takeIf { id !in PhoneControls.sure }?.let { if (it) "Turning On…" else "Turning Off…" } ?: when (id) {
                        "wifi" -> if (!on) "Off" else links.wifiName.ifEmpty { if (links.wifi) "Connected" else "Not Connected" }
                        "bluetooth" -> if (!on) "Off" else links.devices.firstOrNull() ?: "On"
                        "data" -> if (!on) "Off" else rememberNetworkName().ifEmpty { "On" }
                        "hotspot" -> if (links.hotspot == null) "" else if (on) "On" else "Off"
                        "quickshare" -> ""
                        else -> if (on) "On" else "Off"
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        BigToggle(id, "${kind.label}, ${how.ifEmpty { "open" }}", on, tintOf(id), onHold = more?.let { { onMore(it) } }) { controls.act(id) }
                        Spacer(Modifier.height(pt(5f)))
                        Row(
                            Modifier.clip(CircleShape).clickable { if (more != null) onMore(more) else controls.act(id) }.padding(horizontal = pt(6f)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(kind.label, color = Color.White, fontSize = ptText(13.5f), lineHeight = ptText(16f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        how, color = Color.White.copy(alpha = 0.62f), fontSize = ptText(12f), lineHeight = ptText(14.5f), maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                                    )
                                    if (more != null) Icon(Signs.ChevronRight, null, Modifier.size(pt(13f)), Color.White.copy(alpha = 0.62f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BigToggle(id: String, told: String, on: Boolean, tint: Color, size: Float = 60f, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    Box(
        Modifier.size(pt(size)).clip(CircleShape).background(if (on) tint else Ios.moduleButton)
            // The glass around it already lights up. Android's own grey over the button would look as if it could not be used.
            .combinedClickable(remember { MutableInteractionSource() }, indication = null, onLongClick = onHold, onClick = onClick)
            .semantics { contentDescription = told },
        contentAlignment = Alignment.Center
    ) {
        // Those drawn for the panel are measured by the whole round.
        val own = PanelSigns.of(id, on)
        ControlSign(id, on, id in PhoneControls.pending && id !in PhoneControls.sure, kindOf(id)!!.icon, null, Color.White, Modifier.size(pt(if (own != null) size else size * 0.47f)))
    }
}

// ---- Lists ----

/** The head of a list: what it is about, and its switch. */
@Composable
private fun ListHead(title: String, on: Boolean, onChange: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = pt(20f), end = pt(16f), top = pt(16f), bottom = pt(10f)), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = ptText(20f), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        IosSwitch(on, title) { onChange() }
    }
    Hair()
}

@Composable
private fun Hair() = Box(Modifier.fillMaxWidth().padding(start = pt(20f)).height(pt(0.5f)).background(Color.White.copy(alpha = 0.16f)))

@Composable
private fun ListRow(name: String, under: String, mark: Boolean, onClick: (() -> Unit)?, end: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = pt(20f), vertical = pt(10f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(pt(26f))) { if (mark) Icon(Signs.Check, "Connected", Modifier.size(pt(18f)), Color(0xFF0A84FF)) }
        Column(Modifier.weight(1f)) {
            Text(name, color = Color.White, fontSize = ptText(16.5f), lineHeight = ptText(20f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (under.isNotEmpty()) Text(under, color = Color.White.copy(alpha = 0.6f), fontSize = ptText(12.5f), lineHeight = ptText(15f), maxLines = 2)
        }
        end()
    }
}

@Composable
private fun ListFoot(words: String, onClick: () -> Unit) {
    Hair()
    Text(
        words, color = Color.White, fontSize = ptText(16.5f), fontWeight = FontWeight.Medium,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = pt(20f), vertical = pt(14f))
    )
}

/** A Wi-Fi network within reach. [bars] goes from 0 to 3. */
internal class Network(val name: String, val bars: Int, val locked: Boolean)

/** Without this permission, which Android ties to the location, it tells an app of no network, not even of the one it is on. */
internal fun mayNameNetworks(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** The name of the network the phone is on, or nothing when Android keeps it back. */
@Suppress("DEPRECATION")
@SuppressLint("MissingPermission")
internal fun networkName(context: Context): String = runCatching {
    if (!mayNameNetworks(context)) return ""
    context.applicationContext.getSystemService(WifiManager::class.java).connectionInfo?.ssid.orEmpty().trim('"').takeIf { it != "<unknown ssid>" && it != "0x" }
}.getOrNull().orEmpty()

/** Best first, and each name once although several stations may carry it. */
internal fun sortNetworks(found: List<Network>): List<Network> =
    found.filter { it.name.isNotBlank() }.groupBy { it.name }.map { (_, same) -> same.maxBy { it.bars } }.sortedWith(compareByDescending<Network> { it.bars }.thenBy { it.name.lowercase() })

@Suppress("DEPRECATION")
@SuppressLint("MissingPermission")
private fun readNetworks(context: Context): List<Network> = runCatching {
    val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    sortNetworks(wifi.scanResults.map { one ->
        val safe = listOf("WPA", "WEP", "SAE", "PSK", "EAP").any { it in one.capabilities }
        Network(one.SSID.orEmpty(), WifiManager.calculateSignalLevel(one.level, 4), safe)
    })
}.getOrDefault(emptyList())

@Suppress("DEPRECATION")
@Composable
internal fun WifiDetail(controls: Controls) {
    val context = LocalContext.current
    val on = controls.on("wifi")
    val may = remember { mayNameNetworks(context) }
    val networks by produceState(emptyList<Network>(), on, may) {
        if (!on || !may) return@produceState
        runCatching { context.applicationContext.getSystemService(WifiManager::class.java).startScan() }
        while (true) {
            value = withContext(Dispatchers.IO) { readNetworks(context) }
            delay(3000L)
        }
    }
    val here = controls.connection.wifiName
    Column(Modifier.fillMaxSize()) {
        ListHead("Wi-Fi", on) { controls.act("wifi") }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState(), flingBehavior = iosFling())) {
            if (on) {
                if (controls.connection.wifi) ListRow(here.ifEmpty { "Connected" }, if (here.isEmpty()) "" else "Connected", mark = true, onClick = null) { WifiMark(3) }
                if (!may) ListRow("Show Networks", "Android calls this the location permission. SKUI uses it for nothing but their names.", false, {
                    controls.leave()
                    context.openSkuiSettings(SettingsPage.Controls)
                })
                networks.filter { it.name != here }.forEach { one ->
                    ListRow(one.name, "", mark = false, onClick = { controls.join(one.name) }) {
                        if (one.locked) Icon(Signs.Lock, "Secured", Modifier.size(pt(14f)), Color.White.copy(alpha = 0.6f))
                        Spacer(Modifier.width(pt(8f)))
                        WifiMark(one.bars)
                    }
                }
            }
        }
        ListFoot("Wi-Fi Settings…") { controls.open("wifi") }
    }
}

@Composable
private fun WifiMark(bars: Int) =
    Icon(Signs.Wifi, "Signal $bars of 3", Modifier.size(pt(19f)), Color.White.copy(alpha = floatArrayOf(0.35f, 0.55f, 0.8f, 1f)[bars.coerceIn(0, 3)]))

/** Something the phone has been paired with. */
internal class Paired(val name: String, val connected: Boolean, val battery: Int)

@SuppressLint("MissingPermission")
internal fun pairedDevices(context: Context): List<Paired> = runCatching {
    if (!Earbuds.allowed(context)) return emptyList()
    val playing = context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.productName?.toString().orEmpty() }
    context.getSystemService(BluetoothManager::class.java).adapter.bondedDevices.map { one ->
        val name = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) one.alias else null) ?: one.name ?: one.address
        // Android leaves this method out of its published list, so sound outputs stand in for it where it is missing.
        val linked = runCatching { BluetoothDevice::class.java.getMethod("isConnected").invoke(one) as? Boolean }.getOrNull() ?: (name in playing || one.name in playing)
        Paired(name, linked, if (linked) Earbuds.battery(context, one.name ?: name) else -1)
    }.sortedWith(compareByDescending<Paired> { it.connected }.thenBy { it.name.lowercase() })
}.getOrDefault(emptyList())

@Composable
internal fun BluetoothDetail(controls: Controls) {
    val context = LocalContext.current
    val on = controls.on("bluetooth")
    val may = remember { Earbuds.allowed(context) }
    val devices by produceState(emptyList<Paired>(), on) {
        while (on) {
            value = withContext(Dispatchers.IO) { pairedDevices(context) }
            delay(2000L)
        }
        value = emptyList()
    }
    Column(Modifier.fillMaxSize()) {
        ListHead("Bluetooth", on) { controls.act("bluetooth") }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState(), flingBehavior = iosFling())) {
            if (on && !may) ListRow("Show Devices", "Needs the permission for nearby devices.", false, {
                controls.leave()
                context.openSkuiSettings(SettingsPage.Controls)
            })
            devices.forEach { one ->
                val how = if (!one.connected) "Not Connected" else if (one.battery >= 0) "Connected, ${one.battery}%" else "Connected"
                // Android connects devices only for the phone's own page.
                ListRow(one.name, how, one.connected, { controls.open("bluetooth") }) { Icon(Signs.Bluetooth, null, Modifier.size(pt(17f)), Color.White.copy(alpha = 0.6f)) }
            }
        }
        ListFoot("Bluetooth Settings…") { controls.open("bluetooth") }
    }
}

// ---- Light, sound and words ----

@Composable
internal fun BrightnessDetail(controls: Controls) {
    Column(Modifier.fillMaxSize().padding(vertical = pt(26f)), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
        Box(Modifier.width(pt(122f)).height(pt(318f)).clip(cut(pt(40f))).background(Ios.moduleButton)) {
            Slider(pt(112f), PanelSigns.sun, "Brightness", controls.brightness, Color(0xFFFFCC00), controls.setBrightness)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = pt(10f))) {
            listOf("dark" to "Dark Mode", "eyecomfort" to "Eye Comfort", "autobright" to "Automatic").forEach { (id, label) ->
                val on = controls.on(id)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    BigToggle(id, "$label, ${if (on) "on" else "off"}", on, tintOf(id), 56f) { controls.act(id) }
                    Spacer(Modifier.height(pt(5f)))
                    Text(label, color = Color.White, fontSize = ptText(12.5f), lineHeight = ptText(15f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(if (on) "On" else "Off", color = Color.White.copy(alpha = 0.62f), fontSize = ptText(12f), lineHeight = ptText(14f))
                }
            }
        }
    }
}

private val streams = listOf(
    Triple(AudioManager.STREAM_MUSIC, "Media", Signs.VolumeUp), Triple(AudioManager.STREAM_RING, "Ringtone", Signs.Notifications),
    Triple(AudioManager.STREAM_NOTIFICATION, "Alerts", Signs.Notifications), Triple(AudioManager.STREAM_ALARM, "Alarm", Signs.Alarm)
)

/** Every volume the phone has, side by side. */
@Composable
internal fun VolumeDetail(controls: Controls) {
    Row(Modifier.fillMaxSize().padding(horizontal = pt(18f), vertical = pt(24f)), horizontalArrangement = Arrangement.SpaceBetween) {
        val worn = rememberWorn(controls.audio, controls.visible)
        streams.forEach { (stream, label, icon) ->
            val most = remember { controls.audio.getStreamMaxVolume(stream).coerceAtLeast(1) }
            val own = remember { mutableStateOf(controls.audio.getStreamVolume(stream).toFloat() / most) }
            val held = remember { mutableLongStateOf(0L) }
            val media = stream == AudioManager.STREAM_MUSIC
            if (!media) FollowVolume(controls.visible, own, held, most) { controls.audio.getStreamVolume(stream) }
            val level = if (media) controls.volume else own.value
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(pt(62f)).weight(1f).clip(cut(pt(31f))).background(Ios.moduleButton)) {
                    val sign = when (stream) {
                        AudioManager.STREAM_MUSIC -> if (worn != null) null else PanelSigns.sound(level)
                        AudioManager.STREAM_ALARM -> null
                        else -> PanelSigns.bell
                    }
                    Slider(pt(62f), sign ?: worn.takeIf { media } ?: icon, label, level, VOLUME_BLUE, {
                        // Below the lowest step a ringtone would turn into silent mode, which Android asks about first.
                        if (media) controls.setVolume(it) else {
                            own.value = it
                            held.longValue = SystemClock.uptimeMillis()
                            runCatching { controls.audio.setStreamVolume(stream, (it * most).roundToInt(), 0) }
                        }
                    }, part = if (sign == null) 0.5f else 1f)
                }
                Spacer(Modifier.height(pt(8f)))
                Text(label, color = Color.White, fontSize = ptText(12.5f), fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

internal val textSizes = listOf(0.85f, 1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f)

/** The step of [textSizes] that is nearest to [scale]. */
internal fun textStep(scale: Float): Int = textSizes.indices.minBy { abs(textSizes[it] - scale) }

/** The size of the words in every app. It changes when the finger lets go, since the whole phone is drawn anew each time. */
@Composable
internal fun TextSizeDetail(controls: Controls) {
    val context = LocalContext.current
    var step by remember { mutableFloatStateOf(textStep(runCatching { Settings.System.getFloat(context.contentResolver, Settings.System.FONT_SCALE) }.getOrDefault(1f)).toFloat()) }
    var chosen by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(chosen, step) {
        val wanted = chosen ?: return@LaunchedEffect
        delay(500L)
        controls.change { Settings.System.putFloat(context.contentResolver, Settings.System.FONT_SCALE, textSizes[wanted]) }
        chosen = null
    }
    Column(Modifier.fillMaxSize().padding(pt(22f)), verticalArrangement = Arrangement.SpaceBetween) {
        Text("Text Size", color = Color.White, fontSize = ptText(20f), fontWeight = FontWeight.Bold)
        Text(
            "The quick brown fox jumps over the lazy dog", color = Color.White, lineHeight = (17 * textSizes[step.roundToInt()] * 1.2f / context.resources.configuration.fontScale).sp,
            fontSize = (17 * textSizes[step.roundToInt()] / context.resources.configuration.fontScale).sp, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        IosSlider(step / textSizes.lastIndex, "Text size") {
            step = (it * textSizes.lastIndex).roundToInt().toFloat()
            chosen = step.roundToInt()
        }
        Text("${(textSizes[step.roundToInt()] * 100).roundToInt()}%", color = Color.White.copy(alpha = 0.62f), fontSize = ptText(13f))
    }
}

/** Whether the phone is sharing its internet, or null when it does not say. */
internal fun hotspotOn(context: Context): Boolean? = runCatching {
    // The phone leaves the last word about it lying around for whoever asks.
    val last = context.applicationContext.registerReceiver(null, IntentFilter("android.net.wifi.WIFI_AP_STATE_CHANGED")) ?: return null
    when (last.getIntExtra("wifi_state", -1)) {
        12, 13 -> true
        10, 11 -> false
        else -> null
    }
}.getOrNull()
