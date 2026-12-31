package com.example.glasslauncher

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.app.UiModeManager
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.InvertColors
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tonality
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector

/** The sections of the control gallery. */
internal enum class ControlGroup(val title: String) {
    Connections("Connections"), Display("Display & Brightness"), Sounds("Sounds"), Capture("Capture"), Clock("Clock"),
    Power("Power & Phone"), Tools("Tools"), Vision("Accessibility"), Skui("SKUI")
}

/**
 * One control. [words] are other names it may be looked for by, [tiles] what Samsung calls its own button for the same thing,
 * and [app] the app it opens, without which it is not offered.
 */
internal class ControlKind(
    val id: String, val label: String, val icon: ImageVector, val group: ControlGroup, val words: String = "",
    val sizes: List<Pair<Int, Int>> = listOf(1 to 1, 2 to 1, 2 to 2), val tiles: List<String> = emptyList(), val app: String? = null
)

/** What the id of a button found in Samsung's own panel begins with. Its name follows. */
const val TILE_PREFIX = "tile:"

internal val controlKinds: List<ControlKind> = listOf(
    ControlKind("connectivity", "Connectivity", Icons.Rounded.Wifi, ControlGroup.Connections, "network wifi bluetooth airplane", listOf(2 to 2)),
    ControlKind("airplane", "Airplane Mode", Icons.Rounded.AirplanemodeActive, ControlGroup.Connections, "flight aeroplane", tiles = listOf("Airplane mode", "Flight mode", "Aeroplane mode")),
    ControlKind("wifi", "Wi-Fi", Icons.Rounded.Wifi, ControlGroup.Connections, "wifi wlan internet network", tiles = listOf("Wi-Fi", "WLAN")),
    ControlKind("bluetooth", "Bluetooth", Icons.Rounded.Bluetooth, ControlGroup.Connections, "earbuds devices", tiles = listOf("Bluetooth")),
    ControlKind("data", "Mobile Data", Icons.Rounded.SignalCellularAlt, ControlGroup.Connections, "cellular internet sim 5g 4g lte", tiles = listOf("Mobile data", "Cellular data")),
    ControlKind("hotspot", "Mobile Hotspot", Icons.Rounded.WifiTethering, ControlGroup.Connections, "personal tethering share internet", tiles = listOf("Mobile Hotspot", "Mobile hotspot", "Hotspot")),
    ControlKind("location", "Location", Icons.Rounded.LocationOn, ControlGroup.Connections, "gps maps", tiles = listOf("Location")),
    ControlKind("nfc", "NFC", Icons.Rounded.Nfc, ControlGroup.Connections, "contactless payments tap pay", tiles = listOf("NFC", "NFC and contactless payments")),
    ControlKind("sync", "Auto Sync", Icons.Rounded.Sync, ControlGroup.Connections, "accounts"),
    ControlKind("datasaver", "Data Saver", Icons.Rounded.DataUsage, ControlGroup.Connections, "ultra data saving low data mode", tiles = listOf("Data saver", "Ultra data saving")),
    ControlKind("vpn", "VPN", Icons.Rounded.VpnKey, ControlGroup.Connections, "private network"),
    ControlKind("quickshare", "Quick Share", Icons.Rounded.Share, ControlGroup.Connections, "airdrop nearby share send files", tiles = listOf("Quick Share")),
    ControlKind("smartview", "Smart View", Icons.Rounded.Cast, ControlGroup.Connections, "screen mirroring cast tv airplay", tiles = listOf("Smart View")),
    ControlKind("windows", "Link to Windows", Icons.Rounded.Computer, ControlGroup.Connections, "phone link pc", tiles = listOf("Link to Windows"), app = "com.microsoft.appmanager"),
    ControlKind("dex", "Samsung DeX", Icons.Rounded.DesktopWindows, ControlGroup.Connections, "desktop monitor", tiles = listOf("DeX", "Samsung DeX")),

    ControlKind("brightness", "Brightness", Icons.Rounded.LightMode, ControlGroup.Display, "screen light", listOf(1 to 2, 1 to 3, 2 to 2)),
    ControlKind("dark", "Dark Mode", Icons.Rounded.Tonality, ControlGroup.Display, "night theme appearance light", tiles = listOf("Dark mode", "Night mode")),
    ControlKind("autobright", "Auto Brightness", Icons.Rounded.BrightnessAuto, ControlGroup.Display, "adaptive"),
    ControlKind("eyecomfort", "Eye Comfort Shield", Icons.Rounded.RemoveRedEye, ControlGroup.Display, "blue light filter night shift true tone", tiles = listOf("Eye comfort shield", "Blue light filter")),
    ControlKind("extradim", "Extra Dim", Icons.Rounded.BrightnessLow, ControlGroup.Display, "reduce white point darker", tiles = listOf("Extra dim")),
    ControlKind("rotation", "Rotation Lock", Icons.Rounded.ScreenRotation, ControlGroup.Display, "auto rotate portrait orientation landscape"),
    ControlKind("timeout", "Screen Timeout", Icons.Rounded.Schedule, ControlGroup.Display, "auto lock sleep keep screen on"),
    ControlKind("aod", "Always On Display", Icons.Rounded.Smartphone, ControlGroup.Display, "aod clock", tiles = listOf("Always On Display")),
    ControlKind("textsize", "Text Size", Icons.Rounded.FormatSize, ControlGroup.Display, "font larger smaller"),

    ControlKind("volume", "Volume", Icons.Rounded.VolumeUp, ControlGroup.Sounds, "sound louder", listOf(1 to 2, 1 to 3, 2 to 2)),
    ControlKind("media", "Now Playing", Icons.Rounded.MusicNote, ControlGroup.Sounds, "music song player", listOf(2 to 1, 2 to 2, 4 to 1, 4 to 2)),
    ControlKind("focus", "Focus", Icons.Rounded.DarkMode, ControlGroup.Sounds, "do not disturb dnd quiet sleep bedtime"),
    ControlKind("ringer", "Ringer", Icons.Rounded.Notifications, ControlGroup.Sounds, "silent mode vibrate mute sound"),
    ControlKind("mute", "Mute Media", Icons.Rounded.VolumeOff, ControlGroup.Sounds, "silence music video"),
    ControlKind("mixer", "Volume Mixer", Icons.Rounded.Tune, ControlGroup.Sounds, "ring call alarm notification levels"),
    ControlKind("output", "Media Output", Icons.Rounded.Speaker, ControlGroup.Sounds, "speaker earbuds airplay device"),
    ControlKind("dolby", "Dolby Atmos", Icons.Rounded.GraphicEq, ControlGroup.Sounds, "spatial audio equalizer", tiles = listOf("Dolby Atmos")),

    ControlKind("record", "Screen Recording", Icons.Rounded.RadioButtonChecked, ControlGroup.Capture, "screen recorder capture video record"),
    ControlKind("screenshot", "Screenshot", Icons.Rounded.CropFree, ControlGroup.Capture, "screen capture picture"),
    ControlKind("camera", "Camera", Icons.Rounded.PhotoCamera, ControlGroup.Capture, "photo picture"),
    ControlKind("qr", "Scan QR Code", Icons.Rounded.QrCodeScanner, ControlGroup.Capture, "scanner barcode code reader", tiles = listOf("Scan QR code", "QR scanner")),
    ControlKind("voicememo", "Voice Recorder", Icons.Rounded.Mic, ControlGroup.Capture, "memos sound record audio", app = "com.sec.android.app.voicenote"),
    ControlKind("notes", "Samsung Notes", Icons.Rounded.Description, ControlGroup.Capture, "quick note write memo", app = "com.samsung.android.app.notes"),

    ControlKind("timer", "Timer", Icons.Rounded.Timer, ControlGroup.Clock, "countdown"),
    ControlKind("alarm", "Alarm", Icons.Rounded.Alarm, ControlGroup.Clock, "wake clock"),

    ControlKind("torch", "Flashlight", Icons.Rounded.FlashlightOn, ControlGroup.Power, "torch light lamp"),
    ControlKind("saver", "Low Power Mode", Icons.Rounded.BatterySaver, ControlGroup.Power, "power saving battery saver", tiles = listOf("Power saving", "Battery saver")),
    ControlKind("lock", "Lock Screen", Icons.Rounded.Lock, ControlGroup.Power, "sleep turn off screen"),
    ControlKind("power", "Power Off", Icons.Rounded.PowerSettingsNew, ControlGroup.Power, "restart shut down reboot menu"),
    ControlKind("recents", "Recent Apps", Icons.Rounded.Layers, ControlGroup.Power, "app switcher multitasking"),
    ControlKind("wireless", "Wireless Power Sharing", Icons.Rounded.BatteryChargingFull, ControlGroup.Power, "powershare charge", tiles = listOf("Wireless power sharing")),
    ControlKind("samsung", "Samsung's Panel", Icons.Rounded.GridView, ControlGroup.Power, "quick settings panel one ui"),
    ControlKind("settings", "Phone Settings", Icons.Rounded.Settings, ControlGroup.Power, "preferences"),

    ControlKind("calculator", "Calculator", Icons.Rounded.Calculate, ControlGroup.Tools, "sums math"),
    ControlKind("modes", "Modes and Routines", Icons.Rounded.AutoAwesome, ControlGroup.Tools, "shortcuts automation bixby", tiles = listOf("Modes"), app = "com.samsung.android.app.routines"),
    ControlKind("secure", "Secure Folder", Icons.Rounded.Security, ControlGroup.Tools, "private hidden locked", tiles = listOf("Secure Folder")),
    ControlKind("things", "SmartThings", Icons.Rounded.Home, ControlGroup.Tools, "home devices lights", tiles = listOf("SmartThings"), app = "com.samsung.android.oneconnect"),
    ControlKind("kids", "Samsung Kids", Icons.Rounded.ChildCare, ControlGroup.Tools, "child children", tiles = listOf("Kids", "Samsung Kids")),
    ControlKind("interpreter", "Interpreter", Icons.Rounded.Translate, ControlGroup.Tools, "translate language", tiles = listOf("Interpreter")),
    ControlKind("edge", "Edge Panels", Icons.Rounded.Smartphone, ControlGroup.Tools, "side panel apps", tiles = listOf("Edge panels")),
    ControlKind("touch", "Touch Sensitivity", Icons.Rounded.TouchApp, ControlGroup.Tools, "gloves screen protector", tiles = listOf("Touch sensitivity")),

    ControlKind("invert", "Invert Colors", Icons.Rounded.InvertColors, ControlGroup.Vision, "smart classic colour inversion negative", tiles = listOf("Color inversion", "Colour inversion")),
    ControlKind("colorfix", "Color Correction", Icons.Rounded.InvertColors, ControlGroup.Vision, "filters colour blind", tiles = listOf("Color correction", "Colour correction", "Color adjustment")),
    ControlKind("captions", "Live Caption", Icons.Rounded.ClosedCaption, ControlGroup.Vision, "subtitles hearing", tiles = listOf("Live Caption")),
    ControlKind("access", "Accessibility", Icons.Rounded.AccessibilityNew, ControlGroup.Vision, "talkback zoom magnifier assistive"),

    ControlKind("assistant", "Siri", Icons.Rounded.Mic, ControlGroup.Skui, "assistant voice ask"),
    ControlKind("skui", "SKUI Settings", Icons.Rounded.Tune, ControlGroup.Skui, "launcher preferences")
)

private val kindsById = controlKinds.associateBy { it.id }

/** The control behind [id], also for a button that was found in Samsung's panel. */
internal fun kindOf(id: String): ControlKind? = kindsById[id] ?: if (!id.startsWith(TILE_PREFIX)) null else id.removePrefix(TILE_PREFIX).let { name ->
    ControlKind(id, name, Icons.Rounded.GridView, ControlGroup.Power, "samsung", tiles = listOf(name))
}

/** Whether what someone typed is about this control: every word of it begins a word of its names. */
internal fun ControlKind.answers(typed: String): Boolean {
    val wanted = typed.lowercase().split(' ', '-', '?', '!', '.', ',').filter { it.isNotBlank() && it !in fillers }
    // "Where are Samsung's quick panel features" asks for all of them.
    if (wanted.isEmpty()) return true
    val names = (label + " " + words + " " + tiles.joinToString(" ")).lowercase().split(' ', '-').filter { it.isNotEmpty() }
    // "recording" finds "recorder", and "wi fi" finds "wifi".
    return wanted.all { word -> names.any { name -> name.startsWith(word) || (word.length > 5 && name.length > 4 && name.take(5) == word.take(5)) } } ||
        names.any { it == wanted.joinToString("") }
}

private val fillers = setOf("where", "is", "are", "the", "my", "a", "to", "mode", "button", "samsung", "samsungs", "samsung's", "quick", "panel", "features", "feature", "controls", "options", "all", "for", "i", "want", "show", "me", "how", "do", "in", "on", "of")

/**
 * What can be switched, and how. Android keeps most switches from apps, so each of these takes the first way that is open: SKUI's
 * own, the phone's protected settings if their owner has let SKUI at them, Samsung's own button, or the page the switch is on.
 */
internal object PhoneControls {
    private val main = Handler(Looper.getMainLooper())

    /** Something to say under the controls. With [id] it also offers that control's page. */
    class Note(val words: String, val id: String? = null)

    var note by mutableStateOf<Note?>(null)

    /** What has been asked for and has not happened yet. The buttons show it at once, as Samsung's panel takes a second or two. */
    val pending = mutableStateMapOf<String, Boolean>()

    private fun wish(id: String, on: Boolean) {
        pending[id] = on
        // Whatever became of it, after this time the phone's own word counts again.
        val mine = ++wishes
        lastWish[id] = mine
        main.postDelayed({ if (lastWish[id] == mine) pending.remove(id) }, 12_000L)
    }

    private var wishes = 0
    private val lastWish = HashMap<String, Int>()

    /** Whether the phone itself says that [id] is on, or null for what it does not tell. */
    private fun real(context: Context, id: String): Boolean? = runCatching {
        when (id) {
            "wifi" -> context.applicationContext.getSystemService(WifiManager::class.java).isWifiEnabled
            "data" -> context.getSystemService(TelephonyManager::class.java).isDataEnabled
            "bluetooth" -> Settings.Global.getInt(context.contentResolver, "bluetooth_on", 0) != 0
            "airplane" -> Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
            "nfc" -> NfcAdapter.getDefaultAdapter(context)?.isEnabled
            "location" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) context.getSystemService(LocationManager::class.java).isLocationEnabled else null
            "saver" -> context.getSystemService(PowerManager::class.java).isPowerSaveMode
            "hotspot" -> hotspotOn(context)
            else -> null
        }
    }.getOrNull()

    /** SKUI's hand in Samsung's panel, if its owner has let it in there. */
    private val hands: PanelHands? get() = PanelHands.running?.takeIf { LauncherState.prefs.panelButtons }

    private fun missing(id: String) {
        pending.remove(id)
        val name = kindOf(id)?.label ?: "this"
        note = Note(
            if (id in mains) "SKUI could not find the $name switch anywhere on this phone." else "SKUI found no $name button in Samsung’s panel. If it is not there, add it once.", id
        )
    }

    /** Controls that have a page of the phone's settings with one main switch on it, which is the last way to them. */
    private val mains = mapOf("wifi" to Settings.ACTION_WIFI_SETTINGS, "bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS, "location" to Settings.ACTION_LOCATION_SOURCE_SETTINGS)

    /** Presses Samsung's button for [id], or its switch in Android's Internet window or on its settings page, all of it unseen. */
    private fun pressed(context: Context, id: String, tiles: List<String>, by: PanelHands, leave: () -> Unit) {
        if (by.busy) return
        val before = real(context, id)
        if (before != null) wish(id, !before)
        val ways = ArrayList<((Boolean) -> Unit) -> Unit>()
        ways += { done -> by.press(id, tiles, leave, done) }
        if (id == "wifi" || id == "data") ways += { done -> by.net(id == "wifi", null, leave, done) }
        mains[id]?.let { page -> ways += { done -> by.main(id, tiles, Intent(page), leave, done) } }
        // Android's own window comes first for these two: it is the same on every phone, and no pages have to be leafed through.
        val first = LauncherState.store.wayTo(id).takeIf { it >= 0 } ?: if (id == "wifi" || id == "data") 1 else 0
        val order = ways.indices.sortedBy { if (it == first) -1 else it }
        fun next(at: Int) {
            val way = order.getOrNull(at) ?: return missing(id)
            ways[way] { worked ->
                // One way has to be over before the next begins. A button may also have been there and done nothing, which only the phone can tell.
                if (!worked) main.postDelayed({ next(at + 1) }, 60L) else happened(context, id, before, 0) { yes ->
                    if (yes) {
                        LauncherState.store.setWayTo(id, way)
                        pending.remove(id)
                    } else {
                        next(at + 1)
                    }
                }
            }
        }
        PanelHands.seen = ""
        next(0)
    }

    /** Waits up to three seconds for the phone to say that [id] is no longer as it was [before]. */
    private fun happened(context: Context, id: String, before: Boolean?, waited: Int, then: (Boolean) -> Unit) {
        val now = real(context, id)
        if (before == null || now == null || now != before) then(true) else if (waited >= 3000) then(false)
        else main.postDelayed({ happened(context, id, before, waited + 150, then) }, 150L)
    }

    /** Joins a Wi-Fi network. Android lets only its own window do that, so SKUI taps the name there. */
    fun join(context: Context, name: String, leave: () -> Unit) {
        val by = hands
        if (by == null) {
            leave()
            return page(context, "wifi")
        }
        note = Note("Joining $name…")
        by.net(true, name, leave) { note = if (it) null else Note("$name could not be joined from here.", "wifi") }
    }

    /** Protected settings behind some controls: the table they are in, their name, and what stands for on and off. */
    private class Hidden(val global: Boolean, val name: String, val on: Int = 1, val off: Int = 0)

    private val hidden = mapOf(
        "extradim" to Hidden(false, "reduce_bright_colors_activated"),
        "invert" to Hidden(false, "accessibility_display_inversion_enabled"),
        "colorfix" to Hidden(false, "accessibility_display_daltonizer_enabled"),
        "saver" to Hidden(true, "low_power"),
        "location" to Hidden(false, "location_mode", on = 3)
    )

    /** Whether the phone's owner has given SKUI the permission that only a computer, or an app like Shizuku, can give. */
    fun trusted(context: Context): Boolean =
        context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    private fun read(resolver: ContentResolver, one: Hidden): Boolean = runCatching {
        if (one.global) Settings.Global.getInt(resolver, one.name, one.off) else Settings.Secure.getInt(resolver, one.name, one.off)
    }.getOrDefault(one.off) != one.off

    private fun write(resolver: ContentResolver, one: Hidden, on: Boolean): Boolean = runCatching {
        val value = if (on) one.on else one.off
        if (one.global) Settings.Global.putInt(resolver, one.name, value) else Settings.Secure.putInt(resolver, one.name, value)
    }.getOrDefault(false)

    fun isDark(context: Context): Boolean =
        context.applicationContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /** Whether a control is on, for those the phone tells about. */
    fun isOn(context: Context, id: String, audio: AudioManager): Boolean = when (id) {
        "dark" -> isDark(context)
        "record" -> ScreenRecorder.on
        "autobright" -> system(context, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        "eyecomfort" -> system(context, "blue_light_filter", 0) == 1
        "aod" -> system(context, "aod_mode", 0) == 1
        "mute" -> runCatching { audio.isStreamMute(AudioManager.STREAM_MUSIC) }.getOrDefault(false)
        "extradim", "invert", "colorfix" -> hidden[id]?.let { read(context.contentResolver, it) } == true
        else -> false
    }

    private fun system(context: Context, name: String, fallback: Int) =
        runCatching { Settings.System.getInt(context.contentResolver, name, fallback) }.getOrDefault(fallback)

    /** How long the screen stays on, in words, for the control that changes it. */
    fun timeout(context: Context): String {
        val seconds = system(context, Settings.System.SCREEN_OFF_TIMEOUT, 30_000) / 1000
        return if (seconds < 60) "$seconds seconds" else if (seconds < 120) "1 minute" else "${seconds / 60} minutes"
    }

    private fun say(context: Context, words: String) = Toast.makeText(context.applicationContext, words, Toast.LENGTH_SHORT).show()

    /** Whether [id] is on, as far as the phone tells. */
    fun state(context: Context, id: String, audio: AudioManager): Boolean? = when (id) {
        "focus" -> context.getSystemService(NotificationManager::class.java).currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
        "dark" -> isDark(context)
        else -> real(context, id) ?: hidden[id]?.let { read(context.contentResolver, it) }
    }

    /** Whether SKUI can press [id] itself. Otherwise there is only its page. */
    fun reaches(context: Context, id: String): Boolean = id == "focus" || id == "dark" || hands != null || (hidden[id] != null && trusted(context))

    /** Presses several switches one after the other, each once the one before it is done. */
    fun pressAll(context: Context, wishes: List<Pair<String, Boolean?>>, audio: AudioManager) {
        val (id, on) = wishes.firstOrNull() ?: return
        val now = state(context, id, audio)
        if (on == null || now != on) act(context, id, now ?: !(on ?: true), audio) { }
        fun next(waited: Int) {
            if (waited < 14_000 && (hands?.busy == true || pending.containsKey(id))) main.postDelayed({ next(waited + 200) }, 200L) else pressAll(context, wishes.drop(1), audio)
        }
        if (wishes.size > 1) main.postDelayed({ next(0) }, 400L)
    }

    /** Does what a tap on a control asks for. [leave] puts the panel away first, where it would be in the way. */
    fun act(context: Context, id: String, on: Boolean, audio: AudioManager, leave: () -> Unit) {
        when (id) {
            "record" -> {
                if (!ScreenRecorder.on) leave()
                ScreenRecorder.toggle(context)
            }
            "screenshot" -> service(context, AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, 520L, leave)
            "lock" -> service(context, AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, 200L, leave)
            "power" -> service(context, AccessibilityService.GLOBAL_ACTION_POWER_DIALOG, 200L, leave)
            "recents" -> service(context, AccessibilityService.GLOBAL_ACTION_RECENTS, 250L, leave)
            "samsung" -> {
                EdgeService.running?.letSamsung()
                service(context, AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, 250L, leave)
            }
            "focus" -> focus(context, !on)
            "dark" -> dark(context, !on, leave)
            "mute" -> runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0) }
            "output" -> context.chooseOutput()
            else -> {
                val one = hidden[id]
                if (one != null && trusted(context) && write(context.contentResolver, one, !on)) return
                val kind = kindOf(id) ?: return
                val by = hands
                if (kind.tiles.isNotEmpty() && by != null) {
                    pressed(context, id, kind.tiles, by, leave)
                    return
                }
                leave()
                page(context, id)
            }
        }
    }

    private fun service(context: Context, action: Int, wait: Long, leave: () -> Unit) {
        val panels = EdgeService.running
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || panels == null) {
            say(context, "This needs SKUI Panels. Turn it on under Notifications & Lock Screen, step 4.")
            leave()
            context.openSkuiSettings(SettingsPage.Notices)
            return
        }
        leave()
        if (action == AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) IslandRoom.stepOut()
        main.postDelayed({ runCatching { panels.performGlobalAction(action) } }, wait)
    }

    /** Android lets an app end only the quiet it began itself, so if nothing changes the phone's own page opens. */
    private fun focus(context: Context, on: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val wanted = if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
        val asked = runCatching {
            val listener = PhoneFeed.service
            if (manager.isNotificationPolicyAccessGranted) manager.setInterruptionFilter(wanted) else listener!!.requestInterruptionFilter(wanted)
        }.isSuccess
        main.postDelayed({
            val now = manager.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
            if (!asked || now != on) context.open(Intent("android.settings.ZEN_MODE_SETTINGS"))
        }, 700L)
    }

    private fun dark(context: Context, on: Boolean, leave: () -> Unit) {
        val modes = context.getSystemService(UiModeManager::class.java)
        val wanted = if (on) UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO
        // Many phones allow this to any app, and others do nothing and say nothing.
        runCatching { modes.nightMode = wanted }
        if (trusted(context)) runCatching { Settings.Secure.putInt(context.contentResolver, "ui_night_mode", wanted) }
        main.postDelayed({
            if (isDark(context) != on) {
                val by = hands
                if (by != null) pressed(context, "dark", kindOf("dark")!!.tiles, by, leave) else {
                    leave()
                    page(context, "dark")
                }
            }
        }, 650L)
    }

    /** The screen the switch is on. The first of several that this phone has. */
    fun page(context: Context, id: String) {
        val kind = kindOf(id)
        val launch = (kind?.app ?: packages[id])?.let { context.packageManager.getLaunchIntentForPackage(it) }
        val pages = listOfNotNull(launch) + pagesOf(id)
        for (intent in pages) if (runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) {
            // Where only a page near it could be opened, say what to look for there.
            if (id in nearby) say(context, "Look for ${kind?.label ?: "it"} here")
            return
        }
        context.open(Intent(Settings.ACTION_SETTINGS))
        say(context, "Search for ${kind?.label ?: "it"} here")
    }

    private val nearby = setOf("eyecomfort", "extradim", "aod", "dolby", "edge", "touch", "wireless", "captions", "colorfix", "invert", "timeout")

    /** Apps of Samsung's that stand behind a control, where the phone shows them to a launcher. */
    private val packages = mapOf(
        "secure" to "com.samsung.knox.securefolder", "quickshare" to "com.samsung.android.app.sharelive", "smartview" to "com.samsung.android.smartmirroring",
        "kids" to "com.sec.android.app.kidshome", "interpreter" to "com.samsung.android.app.interpreter", "dex" to "com.sec.android.app.desktoplauncher"
    )

    private fun named(name: String, screen: String) = Intent().setComponent(ComponentName(name, screen))

    private fun pagesOf(id: String): List<Intent> = when (id) {
        "airplane" -> listOf(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
        "wifi", "data" -> listOf(
            Intent(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIFI_SETTINGS)
        )
        "bluetooth" -> listOf(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        "hotspot" -> listOf(named("com.android.settings", "com.android.settings.TetherSettings"), Intent(Settings.ACTION_WIRELESS_SETTINGS))
        "location" -> listOf(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        "nfc" -> listOf(Intent(Settings.ACTION_NFC_SETTINGS))
        "datasaver" -> listOf(Intent("android.settings.DATA_SAVER_SETTINGS"), Intent(Settings.ACTION_DATA_USAGE_SETTINGS))
        "vpn" -> listOf(Intent(Settings.ACTION_VPN_SETTINGS))
        "quickshare" -> listOf(Intent("com.google.android.gms.settings.NEARBY_SHARE_SETTINGS"), Intent(Settings.ACTION_WIRELESS_SETTINGS))
        "smartview" -> listOf(Intent("com.samsung.wfd.LAUNCH_WFD_PICKER_DLG"), Intent(Settings.ACTION_CAST_SETTINGS))
        "dark", "eyecomfort", "timeout", "edge", "touch" -> listOf(Intent(Settings.ACTION_DISPLAY_SETTINGS))
        "textsize" -> listOf(Intent("android.settings.TEXT_READING_SETTINGS"), Intent(Settings.ACTION_DISPLAY_SETTINGS))
        "extradim" -> listOf(Intent("android.settings.REDUCE_BRIGHT_COLORS_SETTINGS"), Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        "colorfix" -> listOf(Intent("com.android.settings.ACCESSIBILITY_COLOR_SPACE_SETTINGS"), Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        "invert", "access" -> listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        "captions" -> listOf(Intent(Settings.ACTION_CAPTIONING_SETTINGS), Intent(Settings.ACTION_SOUND_SETTINGS))
        "dolby" -> listOf(Intent(Settings.ACTION_SOUND_SETTINGS))
        "saver", "wireless" -> listOf(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        "timer" -> listOf(Intent(AlarmClock.ACTION_SHOW_TIMERS))
        "alarm" -> listOf(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        "calculator" -> listOf(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))
        "camera" -> listOf(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        "qr" -> listOf(named("com.sec.android.app.camera", "com.sec.android.app.camera.QrScannerActivity"), Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        "secure" -> listOf(Intent(Settings.ACTION_SECURITY_SETTINGS))
        "settings" -> listOf(Intent(Settings.ACTION_SETTINGS))
        else -> emptyList()
    }

    /** Steps through the times the screen may stay on: half a minute, one, two, five and ten. */
    fun nextTimeout(context: Context) {
        val steps = listOf(30_000, 60_000, 120_000, 300_000, 600_000)
        val now = system(context, Settings.System.SCREEN_OFF_TIMEOUT, 30_000)
        val next = steps.firstOrNull { it > now } ?: steps.first()
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, next)
        say(context, "Screen stays on for " + timeout(context))
    }

    fun autoBrightness(context: Context, on: Boolean) {
        Settings.System.putInt(
            context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
            if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
    }

    /** The page on which Android lets SKUI change the screen's brightness, rotation and timeout. */
    fun writeAccess(context: Context): Intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
}
