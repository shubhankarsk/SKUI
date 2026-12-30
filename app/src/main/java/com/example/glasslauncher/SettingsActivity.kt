package com.example.glasslauncher

import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal enum class SettingsPage(val title: String) {
    Root("Settings"),
    Wallpaper("Wallpaper"),
    Glass("Liquid Glass"),
    Icons("App Icons"),
    Home("Home Screen & App Library"),
    Hidden("Hidden Apps"),
    Controls("Control Center"),
    Island("Dynamic Island"),
    StatusBar("Status Bar"),
    Notices("Notifications"),
    Siri("Siri"),
    Motion("Motion & Touch"),
    Access("Permissions"),
    Backup("Backup")
}

private val tintChoices = listOf(
    0xFF64D2FF, 0xFF00E5FF, 0xFF30D158, 0xFFFFD60A, 0xFFFF9F0A, 0xFFFF453A, 0xFFBF5AF2, 0xFFFFFFFF
).map { it.toInt() }

fun zoneCity(zone: String): String = when (zone) {
    "Asia/Kolkata" -> "Mumbai"
    else -> zone.substringAfterLast('/').replace('_', ' ')
}

class SettingsActivity : ComponentActivity() {

    companion object {
        /** The page to show next, set by whoever opens Settings. */
        internal var wanted by mutableStateOf<SettingsPage?>(null)
    }

    private val wallpaperPicker = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? -> if (uri != null) LauncherState.importWallpaper(this, uri) }

    private val nearbyRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { given ->
        // Android stops asking after two refusals, and then only its own page can change it.
        if (!given && !shouldShowRequestPermissionRationale(Earbuds.PERMISSION)) openAppInfo()
    }

    private val backupMade = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val worked = runCatching {
            contentResolver.openOutputStream(uri)!!.use { it.write(LauncherState.store.toBackup().toByteArray()) }
        }.isSuccess
        Toast.makeText(this, if (worked) "Backup saved" else "The backup could not be saved", Toast.LENGTH_SHORT).show()
    }

    private val backupChosen = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val text = runCatching { contentResolver.openInputStream(uri)!!.use { String(it.readBytes()) } }.getOrNull()
        val worked = text != null && LauncherState.restore(text)
        Toast.makeText(this, if (worked) "Backup restored" else "This is not a backup made by SKUI", Toast.LENGTH_SHORT).show()
    }

    private val roleRequest = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        LauncherState.init(this)
        setContent {
            SettingsScreen(
                onNearby = { nearbyRequest.launch(Earbuds.PERMISSION) },
                onPickWallpaper = { wallpaperPicker.launch("image/*") },
                onSetDefault = { requestHomeRole() },
                onBackup = { runCatching { backupMade.launch("SKUI backup.json") } },
                onRestore = { runCatching { backupChosen.launch(arrayOf("application/json", "text/*", "application/octet-stream")) } },
                onReplay = {
                    LauncherState.replayPending = true
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .setAction(Intent.ACTION_MAIN)
                            .addCategory(Intent.CATEGORY_HOME)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            )
        }
    }

    private fun requestHomeRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                roleRequest.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
                return
            }
        }
        runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
    }
}

/** What Android currently allows SKUI to do. */
private data class Access(
    val home: Boolean = false, val notices: Boolean = false, val overlay: Boolean = false, val edge: Boolean = false, val nearby: Boolean = false,
    val hands: Boolean = false, val change: Boolean = false, val quiet: Boolean = false, val trusted: Boolean = false
)

fun Context.isDefaultHome(): Boolean = packageManager.resolveActivity(
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY
)?.activityInfo?.packageName == packageName

/** iOS grouped-list colours for the phone's current light or dark mode. */
private class Palette(dark: Boolean) {
    val page = if (dark) Color.Black else Color(0xFFF2F2F7)
    val group = if (dark) Color(0xFF1C1C1E) else Color.White
    val text = if (dark) Color.White else Color.Black
    val secondary = Color(0xFF8E8E93)
    val line = if (dark) Color(0xFF38383A) else Color(0xFFD1D1D6)
    val link = if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
    val danger = Color(0xFFFF453A)
}

@Composable
private fun SettingsScreen(
    onNearby: () -> Unit, onPickWallpaper: () -> Unit, onSetDefault: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit, onReplay: () -> Unit
) {
    val colors = Palette(isSystemInDarkTheme())
    val prefs = LauncherState.prefs
    var page by remember { mutableStateOf(SettingsPage.Root) }

    val wanted = SettingsActivity.wanted
    LaunchedEffect(wanted) {
        if (wanted != null) page = wanted
        SettingsActivity.wanted = null
    }
    val context = LocalContext.current
    // Permissions change on Android's own screens, so their state is read again while this page shows.
    val access by produceState(Access(), page) {
        while (true) {
            value = Access(
                context.isDefaultHome(), PhoneFeed.connected, Settings.canDrawOverlays(context), EdgeService.running != null, Earbuds.allowed(context),
                PanelHands.running != null, Settings.System.canWrite(context),
                context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted, PhoneControls.trusted(context)
            )
            delay(700L)
        }
    }

    BackHandler(enabled = page != SettingsPage.Root) { page = if (page == SettingsPage.Hidden) SettingsPage.Home else SettingsPage.Root }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (targetState != SettingsPage.Root) {
                slideInHorizontally(tween(320)) { it } togetherWith slideOutHorizontally(tween(320)) { -it / 3 }
            } else {
                slideInHorizontally(tween(320)) { -it / 3 } togetherWith slideOutHorizontally(tween(320)) { it }
            }
        },
        label = "settings_page",
        modifier = Modifier.fillMaxSize().background(colors.page)
    ) { shown ->
        Bouncy(Modifier.fillMaxSize().background(colors.page)) { Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState(), flingBehavior = iosFling())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            if (shown == SettingsPage.Root) {
                Spacer(Modifier.height(44.dp))
            } else {
                Text(
                    "‹  Settings",
                    color = colors.link,
                    fontSize = 17.sp,
                    modifier = Modifier
                        .clickable { page = if (page == SettingsPage.Hidden) SettingsPage.Home else SettingsPage.Root }
                        .padding(vertical = 11.dp)
                )
            }
            Text(shown.title, color = colors.text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))

            when (shown) {
                SettingsPage.Root -> {
                    Group(colors) {
                        NavRow(colors, "Wallpaper", Icons.Rounded.Wallpaper, Color(0xFF32ADE6)) { page = SettingsPage.Wallpaper }
                        Line(colors)
                        NavRow(colors, "Liquid Glass", Icons.Rounded.BlurOn, Color(0xFF5E5CE6)) { page = SettingsPage.Glass }
                        Line(colors)
                        NavRow(colors, "App Icons", Icons.Rounded.Apps, Color(0xFFFF9F0A)) { page = SettingsPage.Icons }
                        Line(colors)
                        NavRow(colors, "Home Screen & App Library", Icons.Rounded.GridView, Color(0xFF0A84FF)) { page = SettingsPage.Home }
                    }
                    Group(colors) {
                        NavRow(colors, "Control Center", Icons.Rounded.Tune, Color(0xFF636366)) { page = SettingsPage.Controls }
                        Line(colors)
                        NavRow(colors, "Dynamic Island", Icons.Rounded.Smartphone, Color(0xFF1C1C1E)) { page = SettingsPage.Island }
                        Line(colors)
                        NavRow(colors, "Status Bar", Icons.Rounded.SignalCellularAlt, Color(0xFF30B0C7)) { page = SettingsPage.StatusBar }
                        Line(colors)
                        NavRow(colors, "Notifications & Lock Screen", Icons.Rounded.Notifications, Color(0xFFFF3B30)) { page = SettingsPage.Notices }
                        Line(colors)
                        NavRow(colors, "Siri", Icons.Rounded.Mic, Color(0xFFBF5AF2)) { page = SettingsPage.Siri }
                        Line(colors)
                        NavRow(colors, "Motion & Touch", Icons.Rounded.TouchApp, Color(0xFF34C759)) { page = SettingsPage.Motion }
                    }
                    Group(colors) {
                        NavRow(colors, "Permissions", Icons.Rounded.Security, Color(0xFF0A84FF)) { page = SettingsPage.Access }
                        Line(colors)
                        NavRow(colors, "Backup", Icons.Rounded.CloudUpload, Color(0xFF8E8E93)) { page = SettingsPage.Backup }
                        Line(colors)
                        NavRow(colors, "Default Home App", Icons.Rounded.Home, Color(0xFF8E8E93), if (access.home) "SKUI" else "Not Set", onSetDefault)
                    }
                    Footer(colors, "SKUI " + remember { context.versionName() })
                }

                SettingsPage.Wallpaper -> {
                    val wallpaper = LauncherState.wallpaper
                    var applied by remember { mutableStateOf("Also Set as Phone Wallpaper") }
                    if (wallpaper != null) {
                        Image(
                            bitmap = wallpaper,
                            contentDescription = "Current wallpaper",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .width(150.dp)
                                .height(320.dp)
                                .clip(RoundedCornerShape(24.dp))
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                    Group(colors) {
                        ActionRow("Choose Photo", colors.link, onPickWallpaper)
                        if (wallpaper != null) {
                            Line(colors)
                            ActionRow(applied, colors.link) {
                                LauncherState.applyToPhone(context) { worked ->
                                    applied = if (worked) "Phone Wallpaper Changed" else "Couldn't Change Phone Wallpaper"
                                }
                            }
                            Line(colors)
                            ActionRow("Use Phone Wallpaper", colors.danger) { LauncherState.resetWallpaper() }
                        }
                    }
                    Footer(
                        colors,
                        "Choose a photo here to get full Liquid Glass. Android does not let apps read the phone's own " +
                            "wallpaper, so glass over it can only catch the light. Setting the phone's wallpaper to match " +
                            "makes opening and closing apps look seamless."
                    )
                    Group(colors) {
                        SliderRow(colors, "Dim", "${(prefs.wallpaperDim * 100).roundToInt()}%", prefs.wallpaperDim / 0.6f) {
                            LauncherState.update(prefs.copy(wallpaperDim = it * 0.6f))
                        }
                        Line(colors)
                        SwitchRow(colors, "Blur Behind Icons", prefs.wallpaperBlur) { LauncherState.update(prefs.copy(wallpaperBlur = it)) }
                    }
                }

                SettingsPage.Glass -> {
                    Box(
                        Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        LauncherState.wallpaper?.let {
                            Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } ?: Box(Modifier.fillMaxSize().background(Color(0xFF3A5A78)))
                        GlassCard(30, Modifier.width(230.dp).height(84.dp), Alignment.Center) {
                            Text("Preview", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Group(colors) {
                        SwitchRow(colors, "Dark Glass", prefs.darkGlassTint) {
                            LauncherState.update(prefs.copy(darkGlassTint = it))
                        }
                        Line(colors)
                        SliderRow(colors, "Tint", "${(prefs.glassTint * 100).roundToInt()}%", prefs.glassTint / 0.8f) {
                            LauncherState.update(prefs.copy(glassTint = it * 0.8f))
                        }
                        Line(colors)
                        SliderRow(colors, "Frost", "${prefs.glassBlur}", (prefs.glassBlur - 1) / 9f) {
                            LauncherState.update(prefs.copy(glassBlur = 1 + (it * 9).roundToInt()))
                        }
                        Line(colors)
                        SliderRow(colors, "Refraction", "${(prefs.refraction * 100).roundToInt()}%", prefs.refraction) {
                            LauncherState.update(prefs.copy(refraction = it))
                        }
                    }
                    Group(colors) {
                        SwitchRow(colors, "Highlights Follow Tilt", prefs.motionLight) {
                            LauncherState.update(prefs.copy(motionLight = it))
                        }
                    }
                    Footer(
                        colors,
                        "Liquid Glass needs a photo chosen in Wallpaper. Drag the preview to feel it. Turning tilt off " +
                            "saves a little battery while the Home Screen is showing."
                    )
                    Footer(colors, lensProblem?.let { "Lens: off ($it)" } ?: "Lens: working on this phone")
                }

                SettingsPage.Icons -> {
                    Group(colors) {
                        ChoiceRow(colors, "Default", prefs.iconStyle == ICON_STYLE_DEFAULT) {
                            LauncherState.update(prefs.copy(iconStyle = ICON_STYLE_DEFAULT))
                        }
                        Line(colors)
                        ChoiceRow(colors, "Dark", prefs.iconStyle == ICON_STYLE_DARK) {
                            LauncherState.update(prefs.copy(iconStyle = ICON_STYLE_DARK))
                        }
                        Line(colors)
                        ChoiceRow(colors, "Clear", prefs.iconStyle == ICON_STYLE_CLEAR) {
                            LauncherState.update(prefs.copy(iconStyle = ICON_STYLE_CLEAR))
                        }
                        Line(colors)
                        ChoiceRow(colors, "Tinted", prefs.iconStyle == ICON_STYLE_TINTED) {
                            LauncherState.update(prefs.copy(iconStyle = ICON_STYLE_TINTED))
                        }
                        if (prefs.iconStyle == ICON_STYLE_TINTED) {
                            Line(colors)
                            Row(
                                Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                tintChoices.forEachIndexed { index, tint ->
                                    val selected = tint == prefs.iconTint
                                    Box(
                                        Modifier
                                            .size(32.dp)
                                            .border(2.dp, if (selected) colors.link else colors.line, CircleShape)
                                            .padding(4.dp)
                                            .background(Color(tint), CircleShape)
                                            .clickable { LauncherState.update(prefs.copy(iconTint = tint)) }
                                            .semantics { contentDescription = "Tint ${index + 1}" }
                                    )
                                }
                            }
                        }
                    }
                    Group(colors) {
                        SliderRow(colors, "Size", "${prefs.iconSize}", (prefs.iconSize - 48) / 20f) {
                            LauncherState.update(prefs.copy(iconSize = 48 + (it * 20).roundToInt()))
                        }
                        Line(colors)
                        SwitchRow(colors, "iOS Icon Shape", prefs.uniformIcons) {
                            LauncherState.update(prefs.copy(uniformIcons = it))
                        }
                        Line(colors)
                        SwitchRow(colors, "App Labels", prefs.showAppLabels) {
                            LauncherState.update(prefs.copy(showAppLabels = it))
                        }
                    }
                    Footer(colors, "iOS Icon Shape gives every app the same rounded shape. Turn it off to keep your theme's own icons.")
                }

                SettingsPage.Home -> {
                    var confirmReset by remember { mutableStateOf(false) }
                    GroupTitle(colors, "ICONS AND PAGES")
                    Group(colors) {
                        SwitchRow(colors, "Place Icons Anywhere", prefs.freePlacement) { LauncherState.update(prefs.copy(freePlacement = it)) }
                        Line(colors)
                        SwitchRow(colors, "Lock Home Screen", prefs.lockLayout) { LauncherState.update(prefs.copy(lockLayout = it)) }
                        Line(colors)
                        SwitchRow(colors, "App Labels", prefs.showAppLabels) { LauncherState.update(prefs.copy(showAppLabels = it)) }
                        Line(colors)
                        SwitchRow(colors, "Dock Background", prefs.showDockGlass) { LauncherState.update(prefs.copy(showDockGlass = it)) }
                        Line(colors)
                        SwitchRow(colors, "Search Button", prefs.searchPill) { LauncherState.update(prefs.copy(searchPill = it)) }
                        Line(colors)
                        SwitchRow(colors, "Siri Button", prefs.siriButton) { LauncherState.update(prefs.copy(siriButton = it)) }
                    }
                    Footer(
                        colors,
                        "Hold an empty spot to edit: drag icons and widgets, pull a widget's corner to resize it, and use Edit for more widgets, hiding " +
                            "pages, undo and redo. Hold a widget for Edit Widget. The clock is a widget like the others now."
                    )
                    GroupTitle(colors, "GESTURES")
                    Group(colors) {
                        StepRow(colors, "Pull Down", listOf("Search or Ask", "Notifications", "Nothing"), prefs.homePull) { LauncherState.update(prefs.copy(homePull = it)) }
                        Line(colors)
                        StepRow(colors, "Double-Tap", listOf("Nothing", "Lock Phone", "Siri"), prefs.doubleTap) { LauncherState.update(prefs.copy(doubleTap = it)) }
                    }
                    Footer(colors, "Double-tap an empty spot. Locking the phone needs SKUI Panels.")
                    GroupTitle(colors, "NEW APPS")
                    Group(colors) {
                        ChoiceRow(colors, "Add to Home Screen", prefs.newAppsHome) { LauncherState.update(prefs.copy(newAppsHome = true)) }
                        Line(colors)
                        ChoiceRow(colors, "App Library Only", !prefs.newAppsHome) { LauncherState.update(prefs.copy(newAppsHome = false)) }
                    }
                    Group(colors) {
                        SwitchRow(colors, "Badges on Home Screen", prefs.badges) { LauncherState.update(prefs.copy(badges = it)) }
                        Line(colors)
                        SwitchRow(colors, "Badges in App Library", prefs.libraryBadges) { LauncherState.update(prefs.copy(libraryBadges = it)) }
                    }
                    GroupTitle(colors, "APP LIBRARY")
                    Group(colors) {
                        SwitchRow(colors, "Work Apps and Duplicates on Home", prefs.showCopies) { LauncherState.update(prefs.copy(showCopies = it)) }
                        Line(colors)
                        SwitchRow(colors, "App Library in Dock", prefs.libraryInDock) { LauncherState.update(prefs.copy(libraryInDock = it)) }
                        Line(colors)
                        SwitchRow(colors, "iPad App Library Animation", prefs.libraryFlight) { LauncherState.update(prefs.copy(libraryFlight = it)) }
                        Line(colors)
                        NavRow(colors, "Hidden Apps", Icons.Rounded.VisibilityOff, Color(0xFF636366), "${prefs.hiddenApps.size}") { page = SettingsPage.Hidden }
                    }
                    Group(colors) {
                        ActionRow(
                            if (confirmReset) "Tap again to erase folders and order" else "Reset Home Screen Layout",
                            colors.danger
                        ) {
                            if (confirmReset) LauncherState.resetLayout()
                            confirmReset = !confirmReset
                        }
                    }
                }

                SettingsPage.Hidden -> {
                    val gone = LauncherState.everyApp.filter { it.key in prefs.hiddenApps }.sortedBy { it.label.lowercase() }
                    if (gone.isNotEmpty()) Group(colors) {
                        gone.forEachIndexed { index, app ->
                            if (index > 0) Line(colors)
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppArt(app, 34.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(app.label, color = colors.text, fontSize = 17.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                Text(
                                    "Show", color = colors.link, fontSize = 17.sp,
                                    modifier = Modifier.clickable { LauncherState.update(prefs.copy(hiddenApps = prefs.hiddenApps - app.key)) }.padding(8.dp)
                                )
                            }
                        }
                    }
                    Footer(
                        colors,
                        (if (gone.isEmpty()) "No app is hidden. " else "") + "Hold an app and choose Hide App. It then shows neither on the Home Screen nor in the App Library, " +
                            "in Search or to Siri. This only puts it out of sight: it can still notify you, and it is not locked."
                    )
                }

                SettingsPage.Controls -> {
                    var done by remember { mutableStateOf(false) }
                    Group(colors) {
                        SwitchRow(colors, "In Every App", prefs.edgePanels) { LauncherState.update(prefs.copy(edgePanels = it)) }
                    }
                    Footer(
                        colors,
                        "Open Control Center and tap +, or touch and hold an empty spot. Then drag controls to rearrange them, pull a corner to resize, tap the " +
                            "minus to remove, and use Add a Control for all the others, any of your apps, and Samsung's own buttons."
                    )
                    GroupTitle(colors, "SAMSUNG'S BUTTONS")
                    Group(colors) {
                        ChoiceRow(colors, "SKUI Quick Panel Buttons", access.hands) { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        Line(colors)
                        SwitchRow(colors, "Press Them for Me", prefs.panelButtons) { LauncherState.update(prefs.copy(panelButtons = it)) }
                    }
                    Footer(
                        colors,
                        "Android lets no app switch Wi-Fi, Bluetooth, mobile data, the hotspot or airplane mode. Without this, SKUI opens the page they are on. With it, " +
                            "SKUI opens Samsung's panel for a moment and presses the button there. Turn it on under Accessibility, Installed apps, SKUI Quick Panel " +
                            "Buttons. Android then says that SKUI can read the screen, because it cannot be allowed less. SKUI looks only at Samsung's panel and only " +
                            "when you tap such a control. It is off unless you turn it on, and some banking apps refuse to open while it is on."
                    )
                    GroupTitle(colors, "SCREEN RECORDING")
                    Group(colors) {
                        SwitchRow(colors, "Record the Microphone", prefs.recordMic) { LauncherState.update(prefs.copy(recordMic = it)) }
                        Line(colors)
                        SwitchRow(colors, "Full Resolution", prefs.recordFull) { LauncherState.update(prefs.copy(recordFull = it)) }
                        Line(colors)
                        SwitchRow(colors, "Three-Second Countdown", prefs.recordCountdown) { LauncherState.update(prefs.copy(recordCountdown = it)) }
                    }
                    Footer(
                        colors,
                        "Android asks before each recording. Stop it from the island or the notification, and the video is in your Gallery. It records your voice " +
                            "if you like, but not the sound of apps; Samsung's own recorder can do that."
                    )
                    Group(colors) {
                        ActionRow(if (done) "Control Center Reset" else "Reset Control Center", colors.danger) {
                            LauncherState.updateControls(defaultControls)
                            done = true
                        }
                    }
                }

                SettingsPage.Island -> {
                    Group(colors) {
                        SwitchRow(colors, "Dynamic Island", prefs.showIsland) { LauncherState.update(prefs.copy(showIsland = it)) }
                        Line(colors)
                        SwitchRow(colors, "In Every App", prefs.islandEverywhere) { LauncherState.update(prefs.copy(islandEverywhere = it)) }
                        Line(colors)
                        SwitchRow(colors, "Apps Close Into the Island", prefs.islandTakesApps) { LauncherState.update(prefs.copy(islandTakesApps = it)) }
                        Line(colors)
                        SwitchRow(colors, "Leave Out the App in Front", prefs.islandYields) { LauncherState.update(prefs.copy(islandYields = it)) }
                        Line(colors)
                        SwitchRow(colors, "Clear Lower Edge", prefs.islandGlass) { LauncherState.update(prefs.copy(islandGlass = it)) }
                    }
                    Footer(
                        colors,
                        "An app that is left while it plays music, counts down or shows the way goes up into the island, and what it is doing goes on there. Tapped on the " +
                            "Home Screen, it grows back out of it. While that app is on the screen the island leaves it out. SKUI knows only which app you opened from its Home Screen, " +
                            "so after swiping from app to app along the bottom edge this can be wrong until you go Home. In other apps the island needs SKUI Panels."
                    )
                    Group(colors) {
                        StepRow(colors, "Tap", listOf("Opens the App", "Unfolds"), if (prefs.islandTapOpens) 1 else 0) { LauncherState.update(prefs.copy(islandTapOpens = it == 1)) }
                        Line(colors)
                        val waits = listOf(4, 8, 15, 30)
                        StepRow(colors, "Folds After", waits.map { "$it Seconds" }, waits.indexOf(prefs.islandSeconds).coerceAtLeast(0)) { LauncherState.update(prefs.copy(islandSeconds = waits[it])) }
                    }
                    Footer(colors, "Holding does what a tap does not. Swipe the island sideways to put away what it shows, and once more to bring it back.")
                    GroupTitle(colors, "LIVE ACTIVITIES")
                    Group(colors) {
                        val kinds = listOf(
                            LiveKind.Music to "Music", LiveKind.Timer to "Timers", LiveKind.Route to "Directions", LiveKind.Call to "Calls", LiveKind.Progress to "Downloads and Deliveries",
                            LiveKind.Torch to "Flashlight", LiveKind.Record to "Recordings"
                        )
                        kinds.forEachIndexed { index, (kind, name) ->
                            if (index > 0) Line(colors)
                            val bit = 1 shl kind.ordinal
                            SwitchRow(colors, name, prefs.islandHides and bit == 0) { LauncherState.update(prefs.copy(islandHides = if (it) prefs.islandHides and bit.inv() else prefs.islandHides or bit)) }
                        }
                    }
                    GroupTitle(colors, "ANNOUNCEMENTS")
                    Group(colors) {
                        listOf(1 to "Charging and Low Battery", 2 to "Headphones", 4 to "Focus", 8 to "Ring and Vibrate").forEachIndexed { index, (bit, name) ->
                            if (index > 0) Line(colors)
                            SwitchRow(colors, name, prefs.islandQuiet and bit == 0) { LauncherState.update(prefs.copy(islandQuiet = if (it) prefs.islandQuiet and bit.inv() else prefs.islandQuiet or bit)) }
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Group(colors) { ChoiceRow(colors, "Show Earbud Battery", access.nearby) { if (!access.nearby) onNearby() } }
                        Footer(
                            colors,
                            "When earbuds connect, the island shows their name and, with this on, how full they are. Android asks for " +
                                "Nearby Devices, the only way it tells an app. Not all earbuds report a charge."
                        )
                    }
                }

                SettingsPage.StatusBar -> {
                    Group(colors) {
                        SwitchRow(colors, "iOS Status Bar", prefs.iosStatusBar) { LauncherState.update(prefs.copy(iosStatusBar = it)) }
                        Line(colors)
                        SwitchRow(colors, "Battery Percentage", prefs.batteryPercent) { LauncherState.update(prefs.copy(batteryPercent = it)) }
                    }
                    Footer(colors, "The status bar is SKUI's own only on its Home Screen, its lock screen and its panels. Over other apps Samsung's stays.")
                }

                SettingsPage.Notices -> {
                    GroupTitle(colors, "SET UP")
                    Group(colors) {
                        ActionRow("1.  Open App Info", colors.link) { context.openAppInfo() }
                        Line(colors)
                        ChoiceRow(colors, "2.  Notification Access", access.notices) { context.openNotificationAccess() }
                        Line(colors)
                        ChoiceRow(colors, "3.  Appear on Top", access.overlay) { context.openOverlayAccess() }
                        Line(colors)
                        ChoiceRow(colors, "4.  Panels in Every App", access.edge) {
                            context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    }
                    Footer(
                        colors,
                        "In App Info tap ⋮ and choose Allow restricted settings. Android hides steps 2 and 3 from apps installed " +
                            "outside a store until you do. If ⋮ doesn't offer it, try step 2 once and come back. Notifications " +
                            "are only shown, never saved or sent anywhere."
                    )
                    Footer(
                        colors,
                        "Step 4 opens Accessibility: tap Installed apps, then SKUI Panels, and turn it on. Android lets only an " +
                            "accessibility service draw above Samsung's status bar. SKUI's is told when Bixby opens, and cannot read your screen or what you type. " +
                            "Some banking and UPI apps refuse to open while any such service is on; if one does, turn this off."
                    )
                    Group(colors) {
                        SwitchRow(colors, "SKUI Lock Screen", prefs.lockScreen) {
                            LauncherState.update(prefs.copy(lockScreen = it))
                        }
                        Line(colors)
                        SwitchRow(colors, "Show Previews When Locked", prefs.lockPreviews) {
                            LauncherState.update(prefs.copy(lockPreviews = it))
                        }
                        Line(colors)
                        SwitchRow(colors, "SKUI Panels in Every App", prefs.edgePanels) {
                            LauncherState.update(prefs.copy(edgePanels = it))
                        }
                        Line(colors)
                        StepRow(colors, "Display As", listOf("Stacks", "List"), if (prefs.noticeList) 1 else 0) { LauncherState.update(prefs.copy(noticeList = it == 1)) }
                    }
                    Footer(
                        colors,
                        "SKUI's lock screen covers Samsung's, which stays on underneath. Swipe up and Android asks for your " +
                            "fingerprint or PIN as usual. With previews off, a locked phone shows only which app sent something."
                    )
                    Group(colors) { ActionRow("Preview Lock Screen", colors.link) { LockScreen.open(context) } }
                }

                SettingsPage.Siri -> {
                    Group(colors) {
                        ActionRow("Try Siri", colors.link) { context.openSiri() }
                        Line(colors)
                        SwitchRow(colors, "Button on Home Screen", prefs.siriButton) {
                            LauncherState.update(prefs.copy(siriButton = it))
                        }
                        Line(colors)
                        SwitchRow(colors, "Pull Down on the Island", prefs.siriPull) {
                            LauncherState.update(prefs.copy(siriPull = it))
                        }
                        Line(colors)
                        ActionRow("Choose Digital Assistant", colors.link) {
                            context.open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                        }
                    }
                    Footer(
                        colors,
                        "Siri lives in the island. It hears you through this phone's own speech recognition (" + remember { recognizers(context) } +
                            "), which may use the internet, and works out what you mean on the phone. A pull that starts on the island opens Search or Ask. " +
                            "For the side button, choose SKUI as the digital assistant, then set the button's long press to Digital assistant in " +
                            "Samsung's Settings, Advanced features, Side button."
                    )
                    Group(colors) {
                        SwitchRow(colors, "Speak Answers", prefs.siriSpeaks) { LauncherState.update(prefs.copy(siriSpeaks = it)) }
                        if (prefs.siriSpeaks) {
                            Line(colors)
                            SwitchRow(colors, "Quiet on Silent and Vibrate", prefs.siriHush) { LauncherState.update(prefs.copy(siriHush = it)) }
                        }
                        Line(colors)
                        SwitchRow(colors, "Always Show Request", prefs.siriCaptions) { LauncherState.update(prefs.copy(siriCaptions = it)) }
                    }
                    Footer(colors, "Typed requests are always answered without a voice. Always Show Request writes down what Siri hears, which helps when it hears wrongly. Pull the card down for the whole conversation.")
                    Group(colors) {
                        SwitchRow(colors, "Answers from the Web", prefs.siriWeb) { LauncherState.update(prefs.copy(siriWeb = it)) }
                        if (prefs.siriWeb) {
                            Line(colors)
                            FieldRow(colors, "Weather City", prefs.siriCity, "Asked once") { LauncherState.update(prefs.copy(siriCity = it)) }
                        }
                    }
                    Footer(
                        colors,
                        "Weather comes from Open-Meteo, facts from Wikipedia and exchange rates from ExchangeRate-API. They receive only the place, " +
                            "topic or currency you ask about, with no account and no location. SKUI uses the internet for nothing else."
                    )
                    GroupTitle(colors, "HEY SIRI")
                    Group(colors) {
                        ActionRow("Open Bixby Settings", colors.link) { context.openBixbySettings() }
                        Line(colors)
                        SwitchRow(colors, "Open Siri Instead of Bixby", prefs.siriTakesOver) {
                            LauncherState.update(prefs.copy(siriTakesOver = it))
                        }
                    }
                    Footer(
                        colors,
                        "Only Samsung's assistant may listen for a phrase all day. Bixby can learn one of your own: in Samsung's Settings go to " +
                            "Advanced features, Bixby, Labs and turn on Create wake-up phrase, then under Voice wake-up record Hey Siri. Not every " +
                            "Bixby version has it. With the switch above on, SKUI's Siri opens as soon as Bixby does. That is an experiment, and needs SKUI Panels."
                    )
                }

                SettingsPage.Motion -> {
                    Group(colors) {
                        SwitchRow(colors, "Unlock Animation", prefs.unlockAnimation) {
                            LauncherState.update(prefs.copy(unlockAnimation = it))
                        }
                        Line(colors)
                        SliderRow(colors, "Speed", "${(prefs.animationSpeed * 100).roundToInt()}%", prefs.animationSpeed - 0.5f) {
                            LauncherState.update(prefs.copy(animationSpeed = 0.5f + it))
                        }
                        Line(colors)
                        SwitchRow(colors, "Haptics", prefs.haptics) { LauncherState.update(prefs.copy(haptics = it)) }
                    }
                    if (prefs.unlockAnimation) {
                        Group(colors) { ActionRow("Preview Unlock Animation", colors.link, onReplay) }
                    }
                    Footer(
                        colors,
                        "At 100% everything moves at the speed measured on an iPhone. Closing apps into their icons: " +
                            if (LauncherState.store.aimsAtIcons) "this phone offers it to other Home apps." else
                                "this phone has not offered it to SKUI so far, so Samsung's own closing animation plays."
                    )
                }

                SettingsPage.Access -> {
                    Group(colors) {
                        ChoiceRow(colors, "Default Home App", access.home, onSetDefault)
                        Line(colors)
                        ChoiceRow(colors, "Notification Access", access.notices) { context.openNotificationAccess() }
                        Line(colors)
                        ChoiceRow(colors, "Appear on Top", access.overlay) { context.openOverlayAccess() }
                        Line(colors)
                        ChoiceRow(colors, "SKUI Panels", access.edge) { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        Line(colors)
                        ChoiceRow(colors, "SKUI Quick Panel Buttons", access.hands) { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    }
                    Footer(
                        colors,
                        "Music, notifications, timers and badges come from Notification Access. SKUI Panels draws the panels and the island over other apps, and cannot read " +
                            "the screen. Quick Panel Buttons can, and is only for Samsung's switches; leave it off if you do without them."
                    )
                    Group(colors) {
                        ChoiceRow(colors, "Change System Settings", access.change) { context.open(PhoneControls.writeAccess(context)) }
                        Line(colors)
                        ChoiceRow(colors, "Do Not Disturb Access", access.quiet) { context.open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                    }
                    Footer(colors, "The first is for brightness, rotation and the screen timeout, the second for the Focus control.")
                    GroupTitle(colors, "PROTECTED SETTINGS")
                    Group(colors) {
                        ChoiceRow(colors, if (access.trusted) "Given" else "Not Given", access.trusted) { }
                        Line(colors)
                        ActionRow("Copy the Command", colors.link) {
                            val board = context.getSystemService(ClipboardManager::class.java)
                            board.setPrimaryClip(ClipData.newPlainText("SKUI", "pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"))
                            Toast.makeText(context, "Command copied", Toast.LENGTH_SHORT).show()
                        }
                    }
                    Footer(
                        colors,
                        "Optional, and only for those who know such tools: with this, Extra Dim, Low Power Mode, Location, Dark Mode, Invert Colors and Color Correction become " +
                            "real switches. The command is run once, by adb on a computer or by an app on the phone such as Shizuku with a shell. It lets SKUI change " +
                            "protected settings of the phone, so give it only if you trust SKUI. Uninstalling SKUI takes it back."
                    )
                    Group(colors) { ActionRow("App Info", colors.link) { context.openAppInfo() } }
                }

                SettingsPage.Backup -> {
                    Group(colors) {
                        ActionRow("Save a Backup", colors.link, onBackup)
                        Line(colors)
                        ActionRow("Restore a Backup", colors.link, onRestore)
                    }
                    Footer(
                        colors,
                        "One file with your Home Screen, folders, Control Center and all settings, kept where you choose. It holds no notifications, no messages and nothing you " +
                            "asked Siri. The wallpaper is not in it. On another phone, widgets of other apps have to be added again."
                    )
                }
            }
            Spacer(Modifier.height(40.dp))
        } }
    }
}

@Composable
private fun Group(colors: Palette, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(ContinuousShape(24.dp)).background(colors.group),
        content = content
    )
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun GroupTitle(colors: Palette, text: String) {
    Text(text, color = colors.secondary, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, bottom = 6.dp))
}

@Composable
private fun Footer(colors: Palette, text: String) {
    Text(
        text,
        color = colors.secondary,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
    )
}

@Composable
private fun Line(colors: Palette) {
    Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(colors.line))
}

@Composable
private fun NavRow(colors: Palette, label: String, icon: ImageVector, tint: Color, value: String = "", onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(30.dp).background(tint, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(label, color = colors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
        if (value.isNotEmpty()) Text(value, color = colors.secondary, fontSize = 17.sp)
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun ActionRow(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        color = color,
        fontSize = 17.sp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)
    )
}

@Composable
private fun ChoiceRow(colors: Palette, label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = colors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = colors.link, modifier = Modifier.size(22.dp))
        } else {
            Spacer(Modifier.size(22.dp))
        }
    }
}

@Composable
private fun SwitchRow(colors: Palette, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = colors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
        IosSwitch(checked, label, onChange)
    }
}

/** A name on the left and a field to write in on the right. */
@Composable
private fun FieldRow(colors: Palette, label: String, value: String, hint: String, onChange: (String) -> Unit) {
    var text by remember { mutableStateOf(value) }
    val keyboard = LocalFocusManager.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = colors.text, fontSize = 17.sp)
        BasicTextField(
            value = text, onValueChange = {
                text = it
                onChange(it.trim())
            },
            singleLine = true, textStyle = TextStyle(color = colors.secondary, fontSize = 17.sp, textAlign = TextAlign.End), cursorBrush = SolidColor(colors.link),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { keyboard.clearFocus() }),
            modifier = Modifier.weight(1f).padding(start = 16.dp).semantics { contentDescription = label },
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterEnd) {
                    if (text.isEmpty()) Text(hint, color = colors.secondary.copy(alpha = 0.6f), fontSize = 17.sp, maxLines = 1)
                    field()
                }
            }
        )
    }
}

/** The names of the speech recognition this phone offers to apps. */
private fun recognizers(context: Context): String = runCatching {
    val manager = context.packageManager
    manager.queryIntentServices(Intent("android.speech.RecognitionService"), 0)
        .map { it.serviceInfo.applicationInfo.loadLabel(manager).toString() }.distinct().joinToString(", ")
}.getOrDefault("").ifEmpty { "none found" }

/** A setting with a few choices: a tap goes to the next one. */
@Composable
private fun StepRow(colors: Palette, label: String, choices: List<String>, chosen: Int, onChange: (Int) -> Unit) {
    val now = chosen.coerceIn(choices.indices)
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onChange((now + 1) % choices.size) }.padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = colors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
        Text(choices[now], color = colors.secondary, fontSize = 17.sp)
        Icon(Icons.Rounded.UnfoldMore, contentDescription = null, tint = colors.secondary, modifier = Modifier.padding(start = 3.dp).size(18.dp))
    }
}

private fun Context.versionName(): String = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()

@Composable
private fun SliderRow(colors: Palette, label: String, valueText: String, value: Float, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row {
            Text(label, color = colors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = colors.secondary, fontSize = 17.sp)
        }
        IosSlider(value, label, onChange)
    }
}

