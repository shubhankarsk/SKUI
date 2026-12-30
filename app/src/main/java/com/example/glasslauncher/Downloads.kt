package com.example.glasslauncher

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.PackageInstaller
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** An app on its way onto the phone, from whatever store. [progress] runs from 0 to 1. */
internal data class Download(val packageName: String, val label: String, val icon: ImageBitmap?, val progress: Float, val active: Boolean, val new: Boolean)

/**
 * Android tells the Home app about every install that is under way, so that it can show the icon filling up. SKUI also learns from it which new apps
 * were begun by the owner, whose finger had opened the store just then.
 */
internal object Downloads {
    var list by mutableStateOf<List<Download>>(emptyList())
        private set
    /** The new ones as icons for Home, once they have a name and a picture. */
    fun waiting(there: List<InstalledApp>): List<InstalledApp> = if (there.isEmpty()) emptyList() else list.filter { one -> one.new && one.icon != null && one.label.isNotEmpty() && there.none { it.packageName == one.packageName } }
        .map { InstalledApp(it.packageName, "", it.label, it.icon!!, installedAt = System.currentTimeMillis()) }

    /** How far [app] has come, or null when nothing is being done to it. */
    fun progressOf(app: InstalledApp): Float? = if (app.user != null) null else list.firstOrNull { it.packageName == app.packageName && (app.coming || it.active) && it.progress < 1f }?.progress

    private val blessed = HashSet<Int>()
    private val art = HashMap<Int, ImageBitmap?>()
    private var watching = false

    /** Only the Home app that is in use may ask, so this is tried again whenever Home comes up. */
    fun watch(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || watching) return
        val apps = context.getSystemService(LauncherApps::class.java)
        if (!runCatching { apps.hasShortcutHostPermission() }.getOrDefault(false)) return
        watching = runCatching { apps.registerPackageInstallerSessionCallback(context.mainExecutor, Follower(context.applicationContext, apps)) }.isSuccess
        if (watching) read(context.applicationContext, apps)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private class Follower(val context: Context, val apps: LauncherApps) : PackageInstaller.SessionCallback() {
        override fun onCreated(sessionId: Int) {
            if (Guard.open(context, Area.Installs)) blessed.add(sessionId)
            read(context, apps)
        }

        override fun onBadgingChanged(sessionId: Int) {
            art.remove(sessionId)
            read(context, apps)
        }

        override fun onActiveChanged(sessionId: Int, active: Boolean) = read(context, apps)
        override fun onProgressChanged(sessionId: Int, progress: Float) = read(context, apps)

        override fun onFinished(sessionId: Int, success: Boolean) {
            art.remove(sessionId)
            // The finished app is on Home a moment later, and takes the place of this one.
            Handler(Looper.getMainLooper()).postDelayed({
                blessed.remove(sessionId)
                read(context, apps)
            }, 400L)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun read(context: Context, apps: LauncherApps) {
        val sessions = runCatching { apps.allPackageInstallerSessions }.getOrDefault(emptyList())
        list = sessions.mapNotNull { one ->
            val name = one.appPackageName ?: return@mapNotNull null
            if (one.sessionId in blessed) Arrivals.expect(context, name)
            val known = LauncherState.everyApp.any { it.packageName == name }
            val icon = art.getOrPut(one.sessionId) { one.appIcon?.let { runCatching { BitmapDrawable(context.resources, it).toIcon(true).asImageBitmap() }.getOrNull() } }
            Download(name, one.appLabel?.toString().orEmpty(), icon, one.progress.coerceIn(0f, 1f), one.isActive, new = !known)
        }.distinctBy { it.packageName }
    }
}
