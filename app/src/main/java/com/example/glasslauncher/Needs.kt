package com.example.glasslauncher

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * What stands between a widget and something to show. [words] say it in full, [brief] in the little room of a round widget, and [step] is on the button that
 * helps, where one does.
 */
internal enum class Need(val words: String, val brief: String, val step: String?) {
    City("Weather needs to know your city.", "City?", "Choose City"),
    Web("Weather comes from the internet, and answers from there are switched off.", "Off", "Turn On"),
    Internet("There is no internet right now. SKUI asks again every minute.", "Offline", "Try Again"),
    Wait("Asking for the weather…", "…", null),
    Calendar("SKUI may not read your calendar yet.", "Allow", "Allow"),
    Buds("No earbuds are connected.", "None", "Connect"),
    Devices("SKUI may not see how full your earbuds are yet.", "Allow", "Allow"),
    Music("SKUI may not see what is playing yet.", "Allow", "Allow"),
    Nothing("There is nothing to tell right now.", "None", null);

    /** Takes the step. A permission is asked for by Android itself, and only because this was touched. */
    fun meet(context: Context) = when (this) {
        City -> {
            Sought.page = SettingsPage.Siri
            Sought.at = -1f
            Sought.words = "Weather City"
            context.openSkuiSettings(SettingsPage.Siri)
        }
        Web -> LauncherState.update(LauncherState.prefs.copy(siriWeb = true))
        Internet -> Skies.again()
        Calendar -> ask(context, Manifest.permission.READ_CALENDAR)
        Buds -> context.open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        Devices -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ask(context, Manifest.permission.BLUETOOTH_CONNECT) else Unit
        Music -> context.openNotificationAccess()
        Wait, Nothing -> Unit
    }

    companion object {
        /** Goes up whenever a screen of SKUI comes back to the front, as something may have been allowed meanwhile. */
        var looks by mutableIntStateOf(0)

        private val asked = HashSet<String>()

        /** What is missing for the weather in [city], where there is none. */
        fun weather(city: String): Need = when {
            !LauncherState.prefs.siriWeb -> Web
            city.isBlank() -> City
            Skies.silent -> Internet
            else -> Wait
        }

        private fun ask(context: Context, permission: String) {
            val screen = context.screen()
            // Android shows its question twice at most. After that the only way is its page about SKUI.
            if (screen == null || permission in asked && !screen.shouldShowRequestPermissionRationale(permission)) return context.openAppInfo()
            asked += permission
            runCatching { screen.requestPermissions(arrayOf(permission), 41) }.onFailure { context.openAppInfo() }
        }
    }
}

/** The screen this belongs to, if it is one. */
private tailrec fun Context.screen(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.screen()
    else -> null
}
