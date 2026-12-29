package com.example.glasslauncher

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

data class InstalledApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: ImageBitmap,
    val category: Int = -1,
    val installedAt: Long = 0L
) {
    val key: String get() = "$packageName/$activityName"
}

class MainActivity : ComponentActivity() {

    private var apps by mutableStateOf<List<InstalledApp>>(emptyList())
    private var defaultDock by mutableStateOf<List<String>>(emptyList())
    private var screenWasOff by mutableStateOf(false)
    private var unlockCycle by mutableIntStateOf(0)
    private var homeSignal by mutableIntStateOf(0)
    private var returnSignal by mutableIntStateOf(0)
    private var wasStopped = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenWasOff = true
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = reloadApps()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        LauncherState.init(this)

        registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })

        setContent {
            // Loads the apps at start, and again whenever the icon shape setting changes.
            LaunchedEffect(LauncherState.prefs.uniformIcons) { reloadApps() }
            IosExactLauncherScreen(
                installedApps = apps,
                defaultDockPackages = defaultDock,
                unlockCycle = unlockCycle,
                screenWasOff = screenWasOff,
                homeSignal = homeSignal,
                returnSignal = returnSignal,
                onLaunchApp = { app, from -> launchApp(app, from) }
            )
        }
    }

    override fun onStop() {
        super.onStop()
        wasStopped = true
    }

    override fun onResume() {
        super.onResume()
        applyStatusBar()
        if (LauncherState.replayPending) {
            LauncherState.replayPending = false
            unlockCycle++
        } else if (wasStopped && !screenWasOff) {
            returnSignal++
        }
        wasStopped = false
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        applyStatusBar()
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (screenWasOff && !keyguard.isKeyguardLocked) {
            screenWasOff = false
            unlockCycle++
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Coming back from an app keeps the page; pressing Home on the Home Screen goes to page one.
        if (intent.hasCategory(Intent.CATEGORY_HOME) && !wasStopped) homeSignal++
    }

    override fun onDestroy() {
        unregisterReceiver(screenReceiver)
        unregisterReceiver(packageReceiver)
        super.onDestroy()
    }

    private fun applyStatusBar() {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.isAppearanceLightStatusBars = false
        if (LauncherState.prefs.iosStatusBar) {
            bars.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            bars.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    private fun reloadApps() {
        val uniform = LauncherState.prefs.uniformIcons
        thread {
            val loaded = loadInstalledApps(uniform)
            val dock = findDefaultDockPackages()
            runOnUiThread {
                defaultDock = dock
                apps = loaded
            }
        }
    }

    private fun findDefaultDockPackages(): List<String> = listOf(
        Intent(Intent.ACTION_DIAL),
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING),
        Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
        Intent("android.media.action.STILL_IMAGE_CAMERA")
    ).mapNotNull {
        packageManager.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }

    private fun loadInstalledApps(uniform: Boolean): List<InstalledApp> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(query, 0)
            .filter { it.activityInfo.name != MainActivity::class.java.name }
            .mapNotNull { info ->
                val icon = runCatching { info.loadIcon(packageManager).toIcon(uniform) }.getOrNull()
                    ?: return@mapNotNull null
                InstalledApp(
                    packageName = info.activityInfo.packageName,
                    activityName = info.activityInfo.name,
                    label = info.loadLabel(packageManager).toString(),
                    icon = icon,
                    category = info.activityInfo.applicationInfo.category,
                    installedAt = runCatching {
                        packageManager.getPackageInfo(info.activityInfo.packageName, 0).firstInstallTime
                    }.getOrDefault(0L)
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun launchApp(app: InstalledApp, from: Rect?) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(app.packageName, app.activityName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val zoom = from?.let {
            ActivityOptions.makeScaleUpAnimation(window.decorView, it.left, it.top, it.width(), it.height())
                .toBundle()
        }
        runCatching { startActivity(intent, zoom) }
    }
}

private const val ICON_PX = 192

/** The continuous-corner "squircle" that iOS icons use. */
private val squircle: Path by lazy {
    Path().apply {
        val r = ICON_PX / 2f
        for (step in 0 until 360) {
            val angle = step * PI / 180.0
            val x = r + r * (sign(cos(angle)) * abs(cos(angle)).pow(0.4)).toFloat()
            val y = r + r * (sign(sin(angle)) * abs(sin(angle)).pow(0.4)).toFloat()
            if (step == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

private fun Drawable.toIcon(uniform: Boolean): ImageBitmap {
    val art = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(art)
    if (!uniform || this !is AdaptiveIconDrawable) {
        setBounds(0, 0, ICON_PX, ICON_PX)
        draw(canvas)
        if (!uniform) return art.asImageBitmap()
    } else {
        // Adaptive layers are 108 units wide with the middle 72 visible.
        val bleed = ICON_PX / 4
        listOf(background, foreground).forEach { layer: Drawable? ->
            layer?.setBounds(-bleed, -bleed, ICON_PX + bleed, ICON_PX + bleed)
            layer?.draw(canvas)
        }
    }
    val masked = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    Canvas(masked).drawPath(squircle, paint)
    return masked.asImageBitmap()
}
