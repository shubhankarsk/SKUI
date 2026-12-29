package com.example.glasslauncher

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream
import kotlin.concurrent.thread

data class InstalledApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: ImageBitmap,
    val category: Int = -1
) {
    val key: String get() = "$packageName/$activityName"
}

data class LauncherPreferencesState(
    val darkGlassTint: Boolean = true,
    val showAppLabels: Boolean = true
)

class LauncherPrefsStore(context: Context) {
    private val prefs = context.getSharedPreferences("skui_launcher_prefs", Context.MODE_PRIVATE)

    fun load() = LauncherPreferencesState(
        darkGlassTint = prefs.getBoolean("dark_glass_tint", true),
        showAppLabels = prefs.getBoolean("show_app_labels", true)
    )

    fun save(state: LauncherPreferencesState) {
        prefs.edit()
            .putBoolean("dark_glass_tint", state.darkGlassTint)
            .putBoolean("show_app_labels", state.showAppLabels)
            .apply()
    }

    var layoutJson: String?
        get() = prefs.getString("layout_v1", null)
        set(value) = prefs.edit().putString("layout_v1", value).apply()

    var wallpaperPath: String?
        get() = prefs.getString("wallpaper_path", null)?.takeIf { File(it).exists() }
        set(value) = prefs.edit().putString("wallpaper_path", value).apply()
}

class MainActivity : ComponentActivity() {

    private lateinit var prefsStore: LauncherPrefsStore

    private var apps by mutableStateOf<List<InstalledApp>>(emptyList())
    private var defaultDock by mutableStateOf<List<String>>(emptyList())
    private var wallpaper by mutableStateOf<ImageBitmap?>(null)
    private var screenWasOff by mutableStateOf(false)
    private var unlockCycle by mutableIntStateOf(0)
    private var homeSignal by mutableIntStateOf(0)

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenWasOff = true
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = reloadApps()
    }

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { }

    private val wallpaperPicker = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val path = importWallpaper(uri) ?: return@registerForActivityResult
        prefsStore.wallpaperPath = path
        wallpaper = loadWallpaperBitmap(path)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        prefsStore = LauncherPrefsStore(this)
        wallpaper = prefsStore.wallpaperPath?.let { loadWallpaperBitmap(it) }
        reloadApps()

        registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })

        setContent {
            IosExactLauncherScreen(
                installedApps = apps,
                defaultDockPackages = defaultDock,
                initialPrefs = prefsStore.load(),
                wallpaper = wallpaper,
                unlockCycle = unlockCycle,
                screenWasOff = screenWasOff,
                homeSignal = homeSignal,
                onPickWallpaper = { wallpaperPicker.launch("image/*") },
                onResetWallpaper = {
                    prefsStore.wallpaperPath?.let { File(it).delete() }
                    prefsStore.wallpaperPath = null
                    wallpaper = null
                },
                onSavePrefs = { prefsStore.save(it) },
                savedLayout = prefsStore.layoutJson,
                onSaveLayout = { prefsStore.layoutJson = it },
                onLaunchApp = { app, from -> launchApp(app, from) },
                onLaunchAssistant = { launchBixbyOrAssistant(this) },
                onRequestDefaultLauncher = { promptSetDefaultLauncher() },
                onReplayUnlock = { unlockCycle++ }
            )
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (hasFocus && screenWasOff && !keyguard.isKeyguardLocked) {
            screenWasOff = false
            unlockCycle++
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homeSignal++
    }

    override fun onDestroy() {
        unregisterReceiver(screenReceiver)
        unregisterReceiver(packageReceiver)
        super.onDestroy()
    }

    private fun reloadApps() {
        thread {
            val loaded = loadInstalledApps()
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

    private fun loadInstalledApps(): List<InstalledApp> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != packageName }
            .mapNotNull { info ->
                val icon = runCatching { info.loadIcon(packageManager) }.getOrNull()
                    ?: return@mapNotNull null
                InstalledApp(
                    packageName = info.activityInfo.packageName,
                    activityName = info.activityInfo.name,
                    label = info.loadLabel(packageManager).toString(),
                    icon = icon.toComposeBitmap(),
                    category = info.activityInfo.applicationInfo.category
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

    private fun importWallpaper(uri: Uri): String? {
        return runCatching {
            val dest = File(filesDir, "skui_wallpaper.jpg")
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            } ?: return null
            dest.absolutePath
        }.getOrNull()
    }

    private fun loadWallpaperBitmap(path: String): ImageBitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        val options = BitmapFactory.Options().apply { inSampleSize = (maxDim / 1440).coerceAtLeast(1) }
        BitmapFactory.decodeFile(path, options)?.asImageBitmap()
    }.getOrNull()

    private fun promptSetDefaultLauncher() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                roleLauncher.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
                return
            }
        }
        runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
    }
}

private fun Drawable.toComposeBitmap(sizePx: Int = 192): ImageBitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    setBounds(0, 0, sizePx, sizePx)
    draw(Canvas(bitmap))
    return bitmap.asImageBitmap()
}
