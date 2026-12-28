package com.example.glasslauncher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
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
    val pinnedDockPackages: List<String> = emptyList(),
    val pinnedGridPackages: List<String> = emptyList()
)

class LauncherPrefsStore(context: Context) {
    private val prefs = context.getSharedPreferences("skui_launcher_prefs", Context.MODE_PRIVATE)

    fun load(): LauncherPreferencesState {
        val dockCsv = prefs.getString("pinned_dock", "").orEmpty()
        val gridCsv = prefs.getString("pinned_grid", "").orEmpty()
        return LauncherPreferencesState(
            darkGlassTint = prefs.getBoolean("dark_glass_tint", true),
            showAppLabels = prefs.getBoolean("show_app_labels", true),
            showBadges = prefs.getBoolean("show_badges", true),
            torchBeamFocus = prefs.getFloat("torch_beam_focus", 0.55f).coerceIn(0f, 1f),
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
            .putString("pinned_dock", state.pinnedDockPackages.joinToString(","))
            .putString("pinned_grid", state.pinnedGridPackages.joinToString(","))
            .apply()
    }
}

class MainActivity : FragmentActivity() {

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* User picked or dismissed default Home app */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefsStore = LauncherPrefsStore(this)
        val initialPrefs = prefsStore.load()
        val installedApps = loadInstalledApps()

        setContent {
            IosExactLauncherScreen(
                activity = this,
                installedApps = installedApps,
                initialPrefs = initialPrefs,
                onSavePrefs = { updated -> prefsStore.save(updated) },
                onLaunchPackage = { pkg -> launchPackage(pkg) },
                onLaunchAssistant = { launchBixbyOrAssistant(this) },
                onRequestDefaultLauncher = { promptSetDefaultLauncher(this) }
            )
        }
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
