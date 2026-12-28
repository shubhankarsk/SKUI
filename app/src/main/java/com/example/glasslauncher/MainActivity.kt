package com.example.glasslauncher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.fragment.app.FragmentActivity
import java.io.File
import java.io.FileOutputStream

data class InstalledApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap
)

data class LauncherPreferencesState(
    val darkGlassTint: Boolean = true,
    val showAppLabels: Boolean = true,
    val showBadges: Boolean = true,
    val torchBeamFocus: Float = 0.55f,
    val wallpaperPath: String? = null,
    val pinnedDockPackages: List<String> = emptyList(),
    val pinnedGridPackages: List<String> = emptyList()
)

class LauncherPrefsStore(context: Context) {
    private val prefs = context.getSharedPreferences("skui_launcher_prefs", Context.MODE_PRIVATE)

    fun load(): LauncherPreferencesState {
        val dockCsv = prefs.getString("pinned_dock", "").orEmpty()
        val gridCsv = prefs.getString("pinned_grid", "").orEmpty()
        val rawWallpaper = prefs.getString("wallpaper_path", null)
        val validWallpaper = rawWallpaper?.takeIf { File(it).exists() }
        return LauncherPreferencesState(
            darkGlassTint = prefs.getBoolean("dark_glass_tint", true),
            showAppLabels = prefs.getBoolean("show_app_labels", true),
            showBadges = prefs.getBoolean("show_badges", true),
            torchBeamFocus = prefs.getFloat("torch_beam_focus", 0.55f).coerceIn(0f, 1f),
            wallpaperPath = validWallpaper,
            pinnedDockPackages = dockCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() },
            pinnedGridPackages = gridCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        )
    }

    fun save(state: LauncherPreferencesState) {
        prefs.edit()
            .putBoolean("dark_glass_tint", state.darkGlassTint)
            .putBoolean("show_app_labels", state.showAppLabels)
            .putBoolean("show_badges", state.showBadges)
            .putFloat("torch_beam_focus", state.torchBeamFocus.coerceIn(0f, 1f))
            .putString("wallpaper_path", state.wallpaperPath)
            .putString("pinned_dock", state.pinnedDockPackages.joinToString(","))
            .putString("pinned_grid", state.pinnedGridPackages.joinToString(","))
            .apply()
    }
}

class MainActivity : FragmentActivity() {

    private lateinit var prefsStore: LauncherPrefsStore
    private var currentPrefs = LauncherPreferencesState()
    private var onWallpaperUpdated: ((ImageBitmap?, String?) -> Unit)? = null

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* User picked or dismissed default Home app */ }

    private val wallpaperPicker = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val savedPath = importWallpaper(uri)
        val bitmap = savedPath?.let { loadWallpaperBitmap(it) }
        currentPrefs = currentPrefs.copy(wallpaperPath = savedPath)
        prefsStore.save(currentPrefs)
        onWallpaperUpdated?.invoke(bitmap, savedPath)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        prefsStore = LauncherPrefsStore(this)
        currentPrefs = prefsStore.load()
        val installedApps = loadInstalledApps()
        val initialWallpaper = currentPrefs.wallpaperPath?.let { loadWallpaperBitmap(it) }

        setContent {
            IosExactLauncherScreen(
                activity = this,
                installedApps = installedApps,
                initialPrefs = currentPrefs,
                initialWallpaper = initialWallpaper,
                onBindWallpaperCallback = { cb -> onWallpaperUpdated = cb },
                onPickWallpaper = { wallpaperPicker.launch("image/*") },
                onResetWallpaper = {
                    currentPrefs.wallpaperPath?.let { runCatching { File(it).delete() } }
                    currentPrefs = currentPrefs.copy(wallpaperPath = null)
                    prefsStore.save(currentPrefs)
                    onWallpaperUpdated?.invoke(null, null)
                },
                onSavePrefs = { updated ->
                    currentPrefs = updated.copy(wallpaperPath = currentPrefs.wallpaperPath)
                    prefsStore.save(currentPrefs)
                },
                onLaunchPackage = { pkg -> launchPackage(pkg) },
                onLaunchAssistant = { launchBixbyOrAssistant(this) },
                onRequestDefaultLauncher = { promptSetDefaultLauncher(this) }
            )
        }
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

    private fun loadWallpaperBitmap(path: String): ImageBitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            val sample = if (maxDim > 1440) maxDim / 1440 else 1
            val opts = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) }
            BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
        }.getOrNull()
    }

    private fun promptSetDefaultLauncher(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                if (!roleManager.isRoleHeld(RoleManager.ROLE_HOME)) {
                    runCatching {
                        roleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME))
                        return
                    }
                }
            }
        }
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun loadInstalledApps(): List<InstalledApp> {
        val queryIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = packageManager.queryIntentActivities(queryIntent, 0)
        return resolveInfos
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                val label = info.loadLabel(packageManager)?.toString().orEmpty()
                val drawable = runCatching { info.loadIcon(packageManager) }.getOrNull()
                    ?: return@mapNotNull null
                InstalledApp(
                    packageName = pkg,
                    label = label,
                    icon = drawable.toComposeBitmap()
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    private fun launchPackage(packageName: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(launchIntent) }
    }
}

private fun Drawable.toComposeBitmap(sizePx: Int = 128): ImageBitmap {
    if (this is BitmapDrawable) {
        return Bitmap.createScaledBitmap(bitmap, sizePx, sizePx, true).asImageBitmap()
    }
    val bmp = createBitmap(sizePx, sizePx)
    val canvas = Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bmp.asImageBitmap()
}
