package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private val Blue = Color(0xFF0A84FF)
private val Green = Color(0xFF34C759)
private val Grey = Color(0xFF8E8E93)

/**
 * The phone's own pages in the places where an iPhone's Settings has them. SKUI shows none of them itself, because Android keeps their switches to itself: each one
 * opens the real page, the first of [ways] that this phone has. One that it has no page for is left out.
 */
internal enum class PhonePage(val title: String, val sign: ImageVector, val tint: Color, vararg val ways: String, val also: String = "") {
    Airplane("Airplane Mode", Signs.AirplanemodeActive, Color(0xFFFF9500), Settings.ACTION_AIRPLANE_MODE_SETTINGS, also = "flight offline"),
    Wifi("Wi-Fi", Signs.Wifi, Blue, Settings.ACTION_WIFI_SETTINGS, also = "wifi internet network wlan"),
    Bluetooth("Bluetooth", Signs.Bluetooth, Blue, Settings.ACTION_BLUETOOTH_SETTINGS, also = "earbuds pair devices"),
    Cellular("Cellular", Signs.CellTower, Green, Settings.ACTION_NETWORK_OPERATOR_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS, also = "mobile networks data sim roaming"),
    Hotspot("Personal Hotspot", Signs.WifiTethering, Green, "android.settings.TETHER_SETTINGS", "com.android.settings.TetherSettings", Settings.ACTION_WIRELESS_SETTINGS, also = "tethering share internet"),
    Battery("Battery", Signs.BatteryFull, Green, "android.intent.action.POWER_USAGE_SUMMARY", Settings.ACTION_BATTERY_SAVER_SETTINGS, also = "low power charge"),

    Accessibility("Accessibility", Signs.Accessibility, Blue, Settings.ACTION_ACCESSIBILITY_SETTINGS, also = "vision hearing"),
    Display("Display & Brightness", Signs.WbSunny, Blue, Settings.ACTION_DISPLAY_SETTINGS, also = "screen timeout refresh rate text size"),
    TextSize("Text Size", Signs.FormatSize, Blue, "android.settings.TEXT_READING_SETTINGS", Settings.ACTION_DISPLAY_SETTINGS, also = "font bold larger smaller"),
    Zoom("Display Zoom", Signs.Search, Blue, "android.settings.TEXT_READING_SETTINGS", Settings.ACTION_DISPLAY_SETTINGS, also = "screen zoom larger text"),
    Quiet("Samsung’s Do Not Disturb", Signs.Bedtime, Color(0xFF5856D6), "android.settings.ZEN_MODE_SETTINGS", also = "modes alarms"),
    Privacy("Privacy & Security", Signs.PanTool, Blue, Settings.ACTION_PRIVACY_SETTINGS, Settings.ACTION_SECURITY_SETTINGS, also = "permissions camera microphone"),
    Location("Location", Signs.LocationOn, Blue, Settings.ACTION_LOCATION_SOURCE_SETTINGS, also = "gps"),
    Apps("Apps", Signs.Apps, Color(0xFF5E5CE6), Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS, Settings.ACTION_APPLICATION_SETTINGS, also = "uninstall force stop"),

    About("About", Signs.Info, Grey, Settings.ACTION_DEVICE_INFO_SETTINGS, also = "model number phone status"),
    Update("Software Update", Signs.SystemUpdate, Grey, "android.settings.SYSTEM_UPDATE_SETTINGS", also = "one ui version"),
    Storage("Storage", Signs.Storage, Grey, Settings.ACTION_INTERNAL_STORAGE_SETTINGS, also = "space memory"),
    DateTime("Date & Time", Signs.Schedule, Blue, Settings.ACTION_DATE_SETTINGS, also = "clock zone 24 hour"),
    Keyboards("Keyboard", Signs.Keyboard, Grey, Settings.ACTION_INPUT_METHOD_SETTINGS, also = "input typing"),
    Language("Language & Region", Signs.Language, Blue, Settings.ACTION_LOCALE_SETTINGS, also = "english hindi"),
    Vpn("VPN", Signs.VpnKey, Grey, Settings.ACTION_VPN_SETTINGS),
    Defaults("Default Apps", Signs.Star, Color(0xFFFF9F0A), Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, also = "browser phone sms home"),
    Everything("All Phone Settings", Signs.Settings, Grey, Settings.ACTION_SETTINGS, also = "samsung one ui android");

    private fun intents(): List<Intent> = ways.map { way ->
        if (way.startsWith("com.android.settings.")) Intent().setClassName("com.android.settings", way) else Intent(way)
    }

    /** The way there on this phone, or null when it has none. */
    fun way(context: Context): Intent? = intents().firstOrNull { runCatching { context.packageManager.resolveActivity(it, 0) }.getOrNull() != null }

    /** What stands at the end of its row, read fresh each time and only where Android tells it to every app. */
    fun value(context: Context): String {
        fun global(name: String) = runCatching { Settings.Global.getInt(context.contentResolver, name) }.getOrNull()
        fun said(on: Boolean?) = when (on) {
            true -> "On"
            false -> "Off"
            null -> ""
        }
        return when (this) {
            Airplane -> said(global(Settings.Global.AIRPLANE_MODE_ON)?.let { it != 0 })
            Wifi -> said(runCatching { context.applicationContext.getSystemService(WifiManager::class.java)?.isWifiEnabled }.getOrNull())
            Bluetooth -> said(global(Settings.Global.BLUETOOTH_ON)?.let { it != 0 })
            Battery -> runCatching { context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }.getOrNull()?.takeIf { it in 1..100 }?.let { "$it%" }.orEmpty()
            else -> ""
        }
    }
}

/** What a group of the first page holds: a page of SKUI's own or one of the phone's. */
internal sealed interface Way {
    class Own(val page: SettingsPage) : Way
    class Phone(val page: PhonePage) : Way
}

@Composable
internal fun Ways(colors: Palette, some: List<Way>, onOwn: (SettingsPage) -> Unit) {
    val context = LocalContext.current
    // Read again whenever its owner comes back from one of them.
    var round by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { round++ }
    val there = remember { some.filter { it is Way.Own || (it as Way.Phone).page.way(context) != null } }
    Group(colors) {
        there.forEachIndexed { index, one ->
            if (index > 0) Line(colors, 60.dp)
            when (one) {
                is Way.Own -> NavRow(colors, one.page) { onOwn(one.page) }
                is Way.Phone -> {
                    val value = remember(round) { one.page.value(context) }
                    Row(
                        Modifier.fillMaxWidth().sought(one.page.title, colors).clickable { one.page.way(context)?.let { context.open(it) } }.heightIn(min = 52.dp)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Tile(one.page.sign, one.page.tint)
                        Spacer(Modifier.width(14.dp))
                        Text(one.page.title, color = colors.text, fontSize = 17.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        if (value.isNotEmpty()) Text(value, color = colors.secondary, fontSize = 17.sp, maxLines = 1)
                        Onward(colors)
                    }
                }
            }
        }
    }
}

@Composable
internal fun GeneralPages(colors: Palette) {
    fun some(vararg pages: PhonePage) = pages.map { Way.Phone(it) }
    Ways(colors, some(PhonePage.About, PhonePage.Update, PhonePage.Storage)) { }
    Ways(colors, some(PhonePage.DateTime, PhonePage.Keyboards, PhonePage.Language, PhonePage.Vpn, PhonePage.Defaults)) { }
    Ways(colors, some(PhonePage.Everything)) { }
    Footer(colors, "These open your phone's own pages. Android lets no app change what is on them.")
}
