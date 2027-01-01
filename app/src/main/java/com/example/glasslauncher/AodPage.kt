package com.example.glasslauncher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

/**
 * Always On Display, where an iPhone has it. Samsung draws that screen while the phone sleeps, and nothing of another app can be on it. So SKUI presses Samsung's own
 * switch, if it may press the buttons of the quick panel, and leads to Samsung's page for everything else.
 */
@Composable
internal fun AodPage(colors: Palette) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    fun now() = PhoneControls.isOn(context, "aod", audio)
    var on by remember { mutableStateOf(now()) }
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        // Samsung takes a moment. What stands here is always what the phone says, and never what was asked for.
        if (pressed) delay(2600L)
        pressed = false
        while (true) {
            on = now()
            delay(900L)
        }
    }
    val hands = PanelHands.running != null
    Group(colors) {
        SwitchRow(colors, "Always On Display", on) { wanted ->
            if (hands) {
                on = wanted
                pressed = true
                PhoneControls.act(context, "aod", !wanted, audio) { }
            } else context.openAod()
        }
    }
    Footer(
        colors,
        if (hands) "The time, your notifications and the song stay on the dark screen. SKUI presses Samsung’s own switch for this."
        else "SKUI may not press Samsung’s switch yet, so this opens Samsung’s page. Turn on SKUI Quick Panel Buttons under Permissions to switch it here."
    )
    Group(colors) { ActionRow("When to Show, Clock and Wallpaper", colors.link) { context.openAod() } }
    Footer(
        colors,
        "These are on Samsung’s page, under Lock screen and AOD. Samsung draws this screen itself and lets no app change how it looks. It takes battery the whole time " +
            "it shows, least with Tap to Show, and it stays off while the phone saves power."
    )
}

/** Samsung's page for it, or the nearest one that opens on this phone. */
internal fun Context.openAod() {
    val ways = listOf(
        Intent("android.service.quicksettings.action.QS_TILE_PREFERENCES").setPackage("com.samsung.android.app.aodservice"),
        Intent("android.settings.LOCK_SCREEN_SETTINGS"),
        Intent(Settings.ACTION_DISPLAY_SETTINGS),
        Intent(Settings.ACTION_SETTINGS)
    )
    ways.forEachIndexed { at, way ->
        try {
            startActivity(way.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            if (at > 1) Toast.makeText(applicationContext, "Look under Lock screen and AOD", Toast.LENGTH_LONG).show()
            return
        } catch (_: ActivityNotFoundException) {
            // The next one, then.
        } catch (_: SecurityException) {
            // It is there, but only for Samsung.
        }
    }
}
