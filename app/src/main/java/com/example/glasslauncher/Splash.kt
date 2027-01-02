package com.example.glasslauncher

import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.ContextThemeWrapper
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The colour of the first thing an app shows. An icon on an iPhone opens into the app itself, never into some card in between. Android first puts up
 * an empty window in a colour that each app chooses, so SKUI looks up that colour as the finger comes down, and the card that grows out of the icon
 * already has it when the window takes over.
 */
internal object Splash {
    private val known = ConcurrentHashMap<String, Int>()
    private val asked = ConcurrentHashMap.newKeySet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun dark(context: Context): Boolean =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun name(app: InstalledApp, dark: Boolean) = "${app.packageName}/${app.activityName}/${app.installedAt}/$dark"

    /** What is known so far, or Android's own colours for an app that says nothing. */
    fun of(app: InstalledApp, dark: Boolean): Color = Color(known[name(app, dark)] ?: if (dark) 0xFF1A1A1A.toInt() else 0xFFF7F7F8.toInt())

    /** The same as a number, and only if it is known. */
    fun told(context: Context, app: InstalledApp): Int? = known[name(app, dark(context))]

    private val edges = HashMap<String, Color?>()

    /** The colour that the icon of [app] has along its edge, or null where it has none. Only for the main thread. */
    fun edge(app: InstalledApp): Color? {
        app.rim?.let { return if (it == 0) null else Color(it) }
        val name = "${app.key}/${app.installedAt}/${System.identityHashCode(app.icon)}"
        if (edges.size > 200) edges.clear()
        return edges.getOrPut(name) { edgeOf(app.icon.asAndroidBitmap())?.let { Color(it) } }
    }

    /** Finds out about [app] in the background, once. */
    fun prepare(context: Context, app: InstalledApp) {
        // Another profile keeps the insides of its apps to itself.
        if (app.user != null || app.coming) return
        val dark = dark(context)
        val name = name(app, dark)
        if (known.containsKey(name) || !asked.add(name)) return
        scope.launch { runCatching { find(context, app) }.getOrNull()?.let { known[name] = it } }
    }

    private fun find(context: Context, app: InstalledApp): Int? {
        val info = context.packageManager.getActivityInfo(ComponentName(app.packageName, app.activityName), 0)
        val there = context.createPackageContext(app.packageName, Context.CONTEXT_RESTRICTED)
            .createConfigurationContext(Configuration(context.resources.configuration))
        val theme = info.themeResource.takeIf { it != 0 } ?: android.R.style.Theme_DeviceDefault_DayNight
        val names = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            intArrayOf(android.R.attr.windowSplashScreenBackground, android.R.attr.windowBackground, android.R.attr.colorBackground)
        } else {
            intArrayOf(android.R.attr.windowBackground, android.R.attr.colorBackground)
        }
        // Android wants them in ascending order, so each is asked for by itself.
        for (one in names) {
            val list = ContextThemeWrapper(there, theme).obtainStyledAttributes(intArrayOf(one))
            val found = try { list.getDrawable(0) } finally { list.recycle() }
            found?.let { colourOf(it) }?.let { return it }
        }
        return null
    }

    /** A plain colour, or that of the upper corner of a picture. See-through ones say nothing. */
    private fun colourOf(from: Drawable): Int? {
        if (from is ColorDrawable) return from.color.takeIf { it ushr 24 > 250 }
        val bit = Bitmap.createBitmap(8, 16, Bitmap.Config.ARGB_8888)
        from.setBounds(0, 0, 8, 16)
        from.draw(Canvas(bit))
        return bit.getPixel(0, 1).takeIf { it ushr 24 > 250 }.also { bit.recycle() }
    }
}
