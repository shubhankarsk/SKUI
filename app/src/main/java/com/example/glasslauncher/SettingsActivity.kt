package com.example.glasslauncher

import android.Manifest
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.WindowManager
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
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.lifecycleScope
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    HeySiri("Hey Siri"),
    Voice("Siri Voice"),
    Motion("Motion & Touch"),
    Sounds("Sounds"),
    Access("Permissions"),
    Security("Fingerprint & Security"),
    Backup("Backup");

    /** What the owner's finger has to open. */
    val guard: Area? get() = when (this) {
        Hidden -> Area.Hidden
        Security, Backup -> Area.Settings
        else -> null
    }

    /** Where Back leads. */
    val up: SettingsPage get() = if (this == Hidden) Home else if (this == HeySiri || this == Voice) Siri else Root
}

/** The colours tinted icons may have. */
internal val tintChoices = listOf(
    0xFF64D2FF, 0xFF00E5FF, 0xFF30D158, 0xFFFFD60A, 0xFFFF9F0A, 0xFFFF453A, 0xFFBF5AF2, 0xFFFFFFFF
).map { it.toInt() }

fun zoneCity(zone: String): String = when (zone) {
    "Asia/Kolkata", "Asia/Calcutta" -> "Mumbai"
    else -> zone.substringAfterLast('/').replace('_', ' ')
}

class SettingsActivity : ComponentActivity() {

    companion object {
        /** The page to show next, set by whoever opens Settings. */
        internal var wanted by mutableStateOf<SettingsPage?>(null)

        /** A file is being chosen in one of Android's own pages, which the page that asked for it waits out. */
        internal var choosing = false

        /** Whether Siri is being taught the owner's voice. */
        private var teaching by mutableStateOf(false)
    }

    private val wallpaperPicker = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? -> if (uri != null) LauncherState.importWallpaper(uri) }

    private val nearbyRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { given ->
        // Android stops asking after two refusals, and then only its own page can change it.
        if (!given && !shouldShowRequestPermissionRationale(Earbuds.PERMISSION)) openAppInfo()
    }

    private val microphoneRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { given ->
        if (given) teaching = true else if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) openAppInfo()
    }

    private val networksRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { given ->
        if (given.values.none { it } && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) openAppInfo()
    }

    private fun teach() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) teaching = true
        else microphoneRequest.launch(Manifest.permission.RECORD_AUDIO)
    }

    override fun onResume() {
        super.onResume()
        tellPaper()
    }

    override fun onPause() {
        Front.paper = null
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (Front.paper != null) tellPaper()
    }

    /** The bar over these pages has exactly their colour. A guess from a picture of the screen was right only until something scrolled. */
    private fun tellPaper() {
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        Front.paper = Palette(dark).page.toArgb()
    }

    override fun onStop() {
        super.onStop()
        // Nothing may use the microphone out of sight, and the phrases have to be said in one go.
        teaching = false
        if (!busy) asking = 0
    }

    private var made: String? = null
    private var sealed by mutableStateOf<String?>(null)

    /** Which question about a password is on the screen: 1 for a new backup, 2 for one that is being opened. */
    private var asking by mutableIntStateOf(0)
    private var wrong by mutableStateOf(false)
    private var busy by mutableStateOf(false)

    private fun say(words: String) = Toast.makeText(this, words, Toast.LENGTH_SHORT).show()

    private val backupMade = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        choosing = false
        val text = made
        made = null
        if (uri == null || text == null) return@registerForActivityResult
        val worked = runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
        say(if (worked) "Encrypted backup saved" else "The backup could not be saved")
    }

    private val backupChosen = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        choosing = false
        if (uri == null) return@registerForActivityResult
        val text = runCatching {
            // One byte more than allowed is enough to know that it is no backup.
            contentResolver.openInputStream(uri)!!.use { from ->
                val into = ByteArrayOutputStream()
                val part = ByteArray(16 * 1024)
                while (into.size() <= Vault.LARGEST) {
                    val got = from.read(part)
                    if (got < 0) break
                    into.write(part, 0, got)
                }
                into.toString("UTF-8").takeIf { into.size() <= Vault.LARGEST }
            }
        }.getOrNull()
        if (text != null && Vault.isSealed(text)) {
            sealed = text
            wrong = false
            asking = 2
        } else {
            restored(text)
        }
    }

    private fun restored(text: String?) = say(if (text != null && LauncherState.restore(text)) "Backup restored" else "This is not a backup made by SKUI")

    /** The key is drawn from the password slowly on purpose, so away from the screen. */
    private fun lockUp(password: String) {
        busy = true
        lifecycleScope.launch {
            val plain = LauncherState.store.toBackup()
            made = withContext(Dispatchers.Default) { runCatching { Vault.seal(plain, password.toCharArray()) }.getOrNull() }
            busy = false
            asking = 0
            if (made == null) return@launch say("The backup could not be encrypted")
            choosing = runCatching { backupMade.launch("SKUI backup.skui") }.isSuccess
        }
    }

    private fun unlock(password: String) {
        val text = sealed ?: return
        busy = true
        lifecycleScope.launch {
            val plain = withContext(Dispatchers.Default) { Vault.open(text, password.toCharArray()) }
            busy = false
            wrong = plain == null
            if (plain == null) return@launch
            asking = 0
            sealed = null
            restored(plain)
        }
    }

    private val roleRequest = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        LauncherState.init(this)
        // Another app's window over these switches could have them say something else than they do.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window.setHideOverlayWindows(true)
        setContent {
            if (teaching) HeySiriSetup { learned ->
                teaching = false
                if (learned) {
                    LauncherState.update(LauncherState.prefs.copy(heySiri = true))
                    HeySiri.sync(this)
                }
            } else Box(Modifier.fillMaxSize()) {
                // Neither these pages nor a password belong in the list of open apps, in a picture, or under another app's window.
                val secret = asking != 0
                DisposableEffect(secret) {
                    if (secret) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
                }
                SettingsScreen(
                onTeach = { teach() },
                onNearby = { nearbyRequest.launch(Earbuds.PERMISSION) },
                onNetworks = { networksRequest.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
                onPickWallpaper = { wallpaperPicker.launch("image/*") },
                onSetDefault = { requestHomeRole() },
                onBackup = {
                    wrong = false
                    asking = 1
                },
                onRestore = { choosing = runCatching { backupChosen.launch(arrayOf("*/*")) }.isSuccess },
                onReplay = {
                    LauncherState.replayPending = true
                    startActivity(
                        Intent(this@SettingsActivity, MainActivity::class.java)
                            .setAction(Intent.ACTION_MAIN)
                            .addCategory(Intent.CATEGORY_HOME)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                )
                if (secret) {
                    BackHandler { if (!busy) asking = 0 }
                    PasswordSheet(
                        remember { Palette(true) }.let { if (isSystemInDarkTheme()) it else Palette(false) }, new = asking == 1, wrong = wrong, busy = busy,
                        onCancel = { asking = 0 }, onDone = { if (asking == 1) lockUp(it) else unlock(it) }
                    )
                }
            }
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
    val networks: Boolean = false, val hands: Boolean = false, val change: Boolean = false, val quiet: Boolean = false, val trusted: Boolean = false
)

fun Context.isDefaultHome(): Boolean = packageManager.resolveActivity(
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY
)?.activityInfo?.packageName == packageName

/** iOS grouped-list colours for the phone's current light or dark mode. */
internal class Palette(dark: Boolean) {
    val page = if (dark) Color.Black else Color(0xFFF2F2F7)
    val group = if (dark) Color(0xFF1C1C1E) else Color.White
    val text = if (dark) Color.White else Color.Black
    val secondary = Color(0xFF8E8E93)
    val line = if (dark) Color(0xFF38383A) else Color(0xFFD1D1D6)
    val link = if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
    val danger = Color(0xFFFF453A)
}

@Composable
internal fun SettingsScreen(
    onTeach: () -> Unit, onNearby: () -> Unit, onNetworks: () -> Unit, onPickWallpaper: () -> Unit, onSetDefault: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit, onReplay: () -> Unit
) {
    val colors = Palette(isSystemInDarkTheme())
    val prefs = LauncherState.prefs
    var page by remember { mutableStateOf(SettingsPage.Root) }

    val context = LocalContext.current

    /** Goes to [to], if its owner's finger agrees where one is needed. What is left is shut behind one. */
    fun go(to: SettingsPage) {
        val area = to.guard
        if (area == null) page = to else Guard.pass(context, area) { page = to }
    }
    LaunchedEffect(page) { listOf(Area.Hidden, Area.Settings).forEach { if (page.guard != it) Guard.lock(it) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        // Out of sight, a guarded page is shut, except while it waits for a file to be chosen.
        if (page.guard != null && !SettingsActivity.choosing) page = page.up
    }

    val wanted = SettingsActivity.wanted
    LaunchedEffect(wanted) {
        if (wanted != null) go(wanted)
        SettingsActivity.wanted = null
    }
    // Looked up again when listening is switched, which is when it can have changed.
    val voice = remember(prefs, HeySiri.status) { HeySiri.taught(context) }
    // Permissions change on Android's own screens, so their state is read again while this page shows.
    val access by produceState(Access(), page) {
        while (true) {
            value = Access(
                context.isDefaultHome(), PhoneFeed.connected, Settings.canDrawOverlays(context), EdgeService.running != null, Earbuds.allowed(context),
                mayNameNetworks(context), PanelHands.running != null, Settings.System.canWrite(context),
                context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted, PhoneControls.trusted(context)
            )
            delay(700L)
        }
    }

    BackHandler(enabled = page != SettingsPage.Root) { page = page.up }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (targetState != initialState.up) {
                slideInHorizontally(tween(320)) { it } togetherWith slideOutHorizontally(tween(320)) { -it / 3 }
            } else {
                slideInHorizontally(tween(320)) { -it / 3 } togetherWith slideOutHorizontally(tween(320)) { it }
            }
        },
        label = "settings_page",
        modifier = Modifier.fillMaxSize().background(colors.page)
    ) { shown ->
        // What scrolls up dissolves under the status bar.
        Box(Modifier.fillMaxSize().background(colors.page).fadeTop(rememberTopInset() - 4.dp, 14.dp)) { Bouncy(Modifier.fillMaxSize()) { Column(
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
                        .clickable { page = page.up }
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
                        Line(colors)
                        NavRow(colors, "Sounds", Icons.Rounded.VolumeUp, Color(0xFFFF2D55)) { page = SettingsPage.Sounds }
                    }
                    Group(colors) {
                        NavRow(colors, "Fingerprint & Security", Icons.Rounded.Fingerprint, Color(0xFF34C759)) { go(SettingsPage.Security) }
                        Line(colors)
                        NavRow(colors, "Permissions", Icons.Rounded.Security, Color(0xFF0A84FF)) { page = SettingsPage.Access }
                        Line(colors)
                        NavRow(colors, "Backup", Icons.Rounded.CloudUpload, Color(0xFF8E8E93)) { go(SettingsPage.Backup) }
                        Line(colors)
                        NavRow(colors, "Default Home App", Icons.Rounded.Home, Color(0xFF8E8E93), if (access.home) "SKUI" else "Not Set", onSetDefault)
                    }
                    Footer(colors, "SKUI " + remember { context.versionName() })
                }

                SettingsPage.Wallpaper -> {
                    val wallpaper = LauncherState.wallpaper
                    var applied by remember { mutableStateOf("Also Set as Phone Wallpaper") }
                    val design = LockDesigns.now
                    val facts = rememberLockFacts(remember(design) { listOf(design) })
                    Row(
                        Modifier.fillMaxWidth().clickable { Studio.open(context) }.semantics { contentDescription = "Lock Screen and Home Screen, customize" },
                        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)
                    ) {
                        listOf("Lock Screen", "Home Screen").forEachIndexed { index, name ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Mini(136.dp) { if (index == 0) LockPreview(design, LockDesigns.look, facts) else HomePreview(wallpaper) }
                                Text(name, color = colors.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Group(colors) {
                        ActionRow("Customize", colors.link) { Studio.open(context) }
                        Line(colors)
                        ActionRow("Add New Wallpaper", colors.link) { Studio.open(context, place = "add") }
                    }
                    Footer(
                        colors,
                        "Fonts and colors of the clock, widgets, the two buttons, and several Lock Screens to change between, each with its own Home Screen. " +
                            "Holding SKUI's Lock Screen opens the same gallery, and a swipe in it changes over."
                    )
                    Group(colors) {
                        ActionRow("Choose One Photo for Both", colors.link, onPickWallpaper)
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
                    GlassPreview()
                    Spacer(Modifier.height(20.dp))
                    // One slider for what most people want, as iOS 27 has it. The finer ones follow it.
                    val opacity = GlassMix.density(prefs.glassTint)
                    Group(colors) {
                        SliderRow(colors, "Clear", "Tinted", opacity) {
                            LauncherState.update(prefs.copy(glassTint = it * GlassMix.FULL, glassBlur = 1 + (it * 9).roundToInt()))
                        }
                    }
                    Footer(colors, "For the Dock, App Library, Control Center, notifications, menus, sheets and Search. Tinted makes words easier to read.")
                    GroupTitle(colors, "FINE TUNING")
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
                            "pages, undo and redo. While you carry an app, tap others with a second finger to take them along, or swipe with it to turn the page."
                    )
                    GroupTitle(colors, "GESTURES")
                    Group(colors) {
                        StepRow(colors, "Pull Down", listOf("Search or Ask", "Notifications", "Nothing"), prefs.homePull) { LauncherState.update(prefs.copy(homePull = it)) }
                        Line(colors)
                        StepRow(colors, "Double-Tap", listOf("Nothing", "Lock Phone", "Siri"), prefs.doubleTap) { LauncherState.update(prefs.copy(doubleTap = it)) }
                        Line(colors)
                        SwitchRow(colors, "Today View", prefs.todayView) { LauncherState.update(prefs.copy(todayView = it)) }
                    }
                    Footer(colors, "Double-tap an empty spot. Locking the phone needs SKUI Panels. Today View is a page of widgets: swipe right on the first page.")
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
                        NavRow(colors, "Hidden Apps", Icons.Rounded.VisibilityOff, Color(0xFF636366)) { go(SettingsPage.Hidden) }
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
                            "in Search or to Siri, and its notifications stay out of SKUI. You find it in the Hidden folder at the end of the App Library, behind your fingerprint. Android's own " +
                            "list of open apps and Samsung's notifications still show it."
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
                    Group(colors) {
                        ChoiceRow(colors, "Names of Wi-Fi Networks", access.networks) { if (!access.networks) onNetworks() }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Line(colors)
                            ChoiceRow(colors, "Names of Bluetooth Devices", access.nearby) { if (!access.nearby) onNearby() }
                        }
                    }
                    Footer(
                        colors,
                        "Hold Connectivity, Brightness or Volume to open it up, and hold Wi-Fi or Bluetooth in there for the list. Android hides the names of networks behind " +
                            "the location permission and those of devices behind the one for nearby devices. SKUI reads nothing else with them. Networks also need Location to be on."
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
                            "SKUI has Samsung's panel do it behind a still picture of the screen, so that you never see it. Turn it on under Accessibility, Installed apps, SKUI " +
                            "Quick Panel Buttons. Android then says that SKUI can read the screen, because it cannot be allowed less. SKUI looks only at the phone's own panels " +
                            "and only when you tap such a control, and the picture is gone a second later. It takes such a picture also when you pull Control Center down over an app, " +
                            "to blur the app behind it, and for the status bar if you have that match your apps. No picture is ever stored or sent. It is off unless you turn it on, and some banking apps refuse to open while it is on."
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
                    GroupTitle(colors, "SAMSUNG’S OWN LIVE ACTIVITY")
                    Group(colors) { ActionRow("Open QuickStar", colors.link) { context.openQuickStar() } }
                    Footer(
                        colors,
                        "Samsung shows the same activities beside the clock, and its closing apps fly there instead of into the island. Only Samsung’s own Good Lock can " +
                            "switch that off: open QuickStar, turn it on, go to Visibility of indicator icons and turn off Ongoing Chip. It needs One UI 9. After that " +
                            "the island is the only one."
                    )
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
                        GroupTitle(colors, "EARBUDS")
                        Group(colors) {
                            if (BudsCard.drawable) {
                                SwitchRow(colors, "Card When They Connect", prefs.budsCard) { LauncherState.update(prefs.copy(budsCard = it)) }
                                Line(colors)
                                if (prefs.budsCard && access.edge) {
                                    ActionRow("Show Preview", colors.link) { BudsCard.preview() }
                                    Line(colors)
                                }
                            }
                            ChoiceRow(colors, "Show Earbud Battery", access.nearby) { if (!access.nearby) onNearby() }
                        }
                        val sign = remember { LauncherState.store.sign }
                        Footer(
                            colors,
                            (if (access.edge) "" else "The card needs SKUI Panels. Without it the island says who has connected. ") +
                                "For the battery Android asks for Nearby Devices. It gives one number for both earbuds and none for the case." +
                                if (sign.isEmpty()) "" else " Samsung's own sign was last sent away here: $sign."
                        )
                    }
                }

                SettingsPage.StatusBar -> {
                    Group(colors) {
                        SwitchRow(colors, "iOS Status Bar", prefs.iosStatusBar) { LauncherState.update(prefs.copy(iosStatusBar = it)) }
                        Line(colors)
                        SwitchRow(colors, "Battery Percentage", prefs.batteryPercent) { LauncherState.update(prefs.copy(batteryPercent = it)) }
                    }
                    Group(colors) {
                        StepRow(colors, "In Other Apps", listOf("Samsung's", "SKUI, Black", "SKUI, Matched"), prefs.appBar) {
                            LauncherState.update(prefs.copy(appBar = it, barTipDismissed = true))
                        }
                        if (prefs.appBar > 0 && !access.edge) {
                            Line(colors)
                            ChoiceRow(colors, "Needs SKUI Panels", false) { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        }
                        if (prefs.appBar == 2 && !access.hands) {
                            Line(colors)
                            ChoiceRow(colors, "Needs SKUI Quick Panel Buttons", false) { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        }
                    }
                    Footer(
                        colors,
                        "Android draws the status bar in other apps and lets nobody take it away, so SKUI lays its own over it. Black needs nothing more. Matched takes the " +
                            "app's own color: after each touch, and every few seconds, SKUI looks at a picture of the screen, reads the few lines right under the bar and drops it. " +
                            "It is never stored or sent. A green or orange dot shows that an app uses the camera or the microphone, since Android's own mark is covered. " +
                            "Full-screen apps have no bar, and keep only the island."
                    )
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
                        SwitchRow(colors, "Compact Clock", LockDesigns.now.tiny) { LockDesigns.put(LockDesigns.now.copy(tiny = it), on = false) }
                        Line(colors)
                        ActionRow("Customize Lock Screens", colors.link) { Studio.open(context) }
                        Line(colors)
                        SwitchRow(colors, "Show Previews When Locked", prefs.lockPreviews) { on ->
                            // More to be seen on a locked phone is its owner's choice.
                            val next = { LauncherState.update(LauncherState.prefs.copy(lockPreviews = on)) }
                            if (on) Guard.pass(context, Area.Settings, then = next) else next()
                        }
                        Line(colors)
                        SwitchRow(colors, "SKUI Panels in Every App", prefs.edgePanels) {
                            LauncherState.update(prefs.copy(edgePanels = it))
                        }
                        Line(colors)
                        SwitchRow(colors, "Keep Samsung’s Panel Closed", prefs.shutSamsung) { LauncherState.update(prefs.copy(shutSamsung = it)) }
                        Line(colors)
                        SwitchRow(colors, "SKUI Banners", prefs.banners) { LauncherState.update(prefs.copy(banners = it)) }
                        Line(colors)
                        StepRow(colors, "Display As", listOf("Stacks", "List"), if (prefs.noticeList) 1 else 0) { LauncherState.update(prefs.copy(noticeList = it == 1)) }
                    }
                    Footer(
                        colors,
                        "SKUI's lock screen covers Samsung's, which stays on underneath. Swipe up and Android asks for your " +
                            "fingerprint or PIN as usual. Hold it to customize it. With previews off, a locked phone shows only which app sent something."
                    )
                    Footer(
                        colors,
                        "Android gives no app a way to switch Samsung's pop-ups off, so SKUI's banners lie over them, and its panels take the place of Samsung's. Both need SKUI Panels and " +
                            "SKUI Quick Panel Buttons in Accessibility. Calls and alarms stay Samsung's, so that you cannot miss one. Samsung's own panel is still there: add its button to Control Center."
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
                        NavRow(colors, "Siri Voice", Icons.Rounded.RecordVoiceOver, Color(0xFFFF2D55)) { page = SettingsPage.Voice }
                        Line(colors)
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
                    Group(colors) {
                        NavRow(colors, "Hey Siri", Icons.Rounded.GraphicEq, Color(0xFF5E5CE6), if (prefs.siriBrain == 1 || prefs.siriTakesOver) "Bixby" else if (prefs.heySiri && voice) "SKUI" else "Off") {
                            page = SettingsPage.HeySiri
                        }
                    }
                }

                SettingsPage.Voice -> {
                    val box = remember { VoiceBox(context) }
                    val engines = remember { VoiceBox.engines(context) }
                    val engine = prefs.siriEngine.ifEmpty { GOOGLE_VOICES }
                    DisposableEffect(engine) {
                        box.open(engine)
                        onDispose { box.close() }
                    }
                    val offered = worthOffering(box.voices, prefs.siriOnline)
                    val now = prefs.siriVoice.ifEmpty { box.usual }
                    val here = box.voices.firstOrNull { it.name == now }?.country ?: offered.firstOrNull { it.country == "US" }?.country ?: offered.firstOrNull()?.country

                    fun choose(one: VoiceChoice) {
                        LauncherState.update(LauncherState.prefs.copy(siriVoice = one.name))
                        box.play(one.name, LauncherState.prefs.siriPace)
                    }
                    if (box.failed || (box.ready && offered.isEmpty())) Footer(
                        colors, "This engine has no English voice on the phone. Get Speech Recognition & Synthesis from Google in the Play Store, or tap Download More Voices."
                    )
                    if (offered.isNotEmpty()) {
                        GroupTitle(colors, "VARIETY")
                        Group(colors) {
                            offered.map { it.country }.distinct().forEachIndexed { index, country ->
                                if (index > 0) Line(colors)
                                ChoiceRow(colors, variety(country), country == here) { offered.first { it.country == country }.let(::choose) }
                            }
                        }
                        GroupTitle(colors, "VOICE")
                        Group(colors) {
                            offered.filter { it.country == here }.forEachIndexed { index, one ->
                                if (index > 0) Line(colors)
                                val more = if (one.name == box.playing) "  Speaking…" else if (one.online) "  Online" else ""
                                ChoiceRow(colors, "Voice ${index + 1}$more", one.name == now) { choose(one) }
                            }
                        }
                    }
                    Group(colors) {
                        SliderRow(colors, "Speed", "${(prefs.siriPace * 100).roundToInt()}%", (prefs.siriPace - 0.7f) / 0.7f) {
                            LauncherState.update(prefs.copy(siriPace = ((0.7f + it * 0.7f) * 20f).roundToInt() / 20f))
                        }
                        Line(colors)
                        ActionRow("Hear It", colors.link) { box.play(now, prefs.siriPace) }
                    }
                    Group(colors) {
                        SwitchRow(colors, "Online Voices", prefs.siriOnline) { LauncherState.update(prefs.copy(siriOnline = it)) }
                        Line(colors)
                        ActionRow("Download More Voices", colors.link) {
                            context.open(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(engine))
                        }
                    }
                    Footer(colors, "Tap a voice to hear it. Online voices can sound better, but every answer Siri reads out is then sent to the maker of the voice.")
                    if (engines.size > 1) {
                        GroupTitle(colors, "MADE BY")
                        Group(colors) {
                            engines.forEachIndexed { index, (name, label) ->
                                if (index > 0) Line(colors)
                                ChoiceRow(colors, label, name == engine) { LauncherState.update(prefs.copy(siriEngine = name, siriVoice = "")) }
                            }
                        }
                    }
                    Footer(
                        colors,
                        "Apple’s own voices exist only on Apple’s devices. For a voice even closer to a person than Google’s, install a speech engine with Kokoro voices, " +
                            "such as VoxSherpa TTS from the Play Store. It works without the internet and then shows up here, but may think for a moment before it speaks."
                    )
                }

                SettingsPage.HeySiri -> {
                    val on = prefs.heySiri && voice
                    GroupTitle(colors, "WITH SAMSUNG’S LISTENING CHIP")
                    Group(colors) {
                        ActionRow("Open Bixby Settings", colors.link) { context.openBixbySettings() }
                    }
                    Footer(
                        colors,
                        "The way that needs almost no battery and no green dot. The chip in a Galaxy answers only to Bixby, so Bixby has to learn the phrase. In Bixby’s settings:\n" +
                            "1. Labs: turn on Create wake-up phrase, if it is there. Bixby’s language may have to be English (United States).\n" +
                            "2. Voice registration: create Hey Siri and record it. If it is seldom heard, delete the recording and make a new one in a quiet room, at the distance you usually speak from.\n" +
                            "3. Wake-up sensitivity: High.\n" +
                            "4. Wake up when media is playing: on. It is off on some phones, and then music makes Bixby deaf.\n" +
                            "SKUI cannot train the chip or change these itself. Nothing of SKUI comes in front of Bixby for five minutes after you tap the button."
                    )
                    Group(colors) {
                        ChoiceRow(colors, "Then Bixby Answers, Seen as Siri", prefs.siriBrain == 1) { LauncherState.update(prefs.copy(siriBrain = 1)) }
                        Line(colors)
                        ChoiceRow(colors, "Then SKUI’s Siri Answers", prefs.siriBrain == 0 && prefs.siriTakesOver) {
                            LauncherState.update(prefs.copy(siriBrain = 0, siriTakesOver = true))
                        }
                        Line(colors)
                        ChoiceRow(colors, "Leave Bixby as It Is", prefs.siriBrain == 0 && !prefs.siriTakesOver) {
                            LauncherState.update(prefs.copy(siriBrain = 0, siriTakesOver = false))
                        }
                    }
                    if (prefs.siriBrain == 1 && !access.hands) {
                        Group(colors) { ActionRow("Turn On SKUI Quick Panel Buttons", colors.danger) { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
                        Footer(colors, "Needed for this, because only that service may read Bixby’s window and lie in front of it.")
                    } else if (prefs.siriBrain == 0 && prefs.siriTakesOver && !access.edge) {
                        Group(colors) { ActionRow("Turn On SKUI Panels", colors.danger) { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
                        Footer(colors, "Needed for this, because it tells SKUI when Bixby wakes up.")
                    } else {
                        Footer(
                            colors,
                            "With Bixby answering, Bixby hears you, does what you ask and speaks with its own voice, which you choose in its settings. SKUI hides its window and shows its " +
                                "words as Siri. Woken by voice, Bixby may be seen for a moment before Siri is there. Pull Siri’s card down to see Bixby itself."
                        )
                    }
                    if (prefs.siriBrain == 1) {
                        Group(colors) {
                            ActionRow("Try It Now", colors.link) { context.openSiri() }
                            if (Bixby.last.isNotEmpty()) {
                                Line(colors)
                                ActionRow("Copy What Bixby’s Window Said", colors.link) {
                                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Bixby", Bixby.result + "\n" + Bixby.last.joinToString("\n")))
                                }
                            }
                        }
                        Footer(colors, "Last time: ${Bixby.result} Samsung describes Bixby’s window nowhere, so SKUI may take the wrong words for the answer. The copy shows why. It is kept only until SKUI restarts and goes nowhere by itself.")
                    }
                    GroupTitle(colors, "WITH SKUI’S OWN EAR")
                    Group(colors) {
                        SwitchRow(colors, "Listen for “Hey Siri”", on) {
                            if (it && !voice) onTeach() else {
                                LauncherState.update(prefs.copy(heySiri = it))
                                HeySiri.sync(context)
                            }
                        }
                        if (on) {
                            Line(colors)
                            StepRow(colors, "Listen", listOf("Always", "Screen On or Charging", "While Charging", "After Pick-Up"), prefs.heySiriWhen) {
                                LauncherState.update(prefs.copy(heySiriWhen = it))
                                HeySiri.sync(context)
                            }
                            Line(colors)
                            StepRow(colors, "Sensitivity", listOf("Low", "Normal", "High"), prefs.heySiriEase) {
                                LauncherState.update(prefs.copy(heySiriEase = it))
                                // Read when listening begins, so it begins anew.
                                HeySiri.hold(prefs)
                                HeySiri.release(prefs)
                            }
                            Line(colors)
                            SwitchRow(colors, "Allow Siri When Locked", prefs.siriLocked) { on ->
                                val next = { LauncherState.update(LauncherState.prefs.copy(siriLocked = on)) }
                                if (on) Guard.pass(context, Area.Settings, then = next) else next()
                            }
                        }
                        if (voice) {
                            Line(colors)
                            ActionRow("Teach Siri Your Voice Again", colors.link, onTeach)
                            Line(colors)
                            ActionRow("Forget My Voice", colors.danger) { HeySiri.forget(context) }
                        }
                    }
                    if (on) Footer(colors, "Right now: ${HeySiri.status}.")
                    Footer(
                        colors,
                        "Built in steps like Apple’s: a tiny check notices that somebody speaks, a tiny network whether it may be the phrase, and only then a larger one decides " +
                            "whether it was “Hey Siri”, said the way you taught it. After Pick-Up opens the microphone for 20 seconds when the screen lights up, " +
                            "and for longer only on the charger. No sound is kept or sent. But iPhone has a chip of its own for this, and Android lets only Samsung’s apps use " +
                            "the one in a Galaxy. SKUI runs on the main processor instead, so it takes more battery, and Android’s green dot stays on while the " +
                            "microphone is open. Power saving pauses it. After a restart it begins when you first see the Home Screen. Use either this or Bixby, not both."
                    )
                    if (on && !access.edge && !access.overlay) {
                        Group(colors) { ActionRow("Turn On SKUI Panels", colors.link) { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
                        Footer(colors, "Until then Siri can only come up on the Home Screen, because Android does not let a listening app open anything over another.")
                    }
                    if (on && prefs.siriLocked) Footer(
                        colors,
                        "On the locked phone Siri tells the weather, facts and sums and controls music, volume, brightness and the flashlight. Calls, messages, " +
                            "notifications, your calendar, timers and apps need the phone unlocked first."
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
                        "At 100% everything moves as fast as on iPadOS 27 and iOS, measured picture by picture. With SKUI Panels on, an app opens out of its " +
                            "icon in one piece, and its icon flies home when you leave it. The window you swipe away is still moved by Samsung for a tenth of a second."
                    )
                }

                SettingsPage.Sounds -> {
                    Group(colors) { SwitchRow(colors, "SKUI Sounds", prefs.sounds) { LauncherState.update(prefs.copy(sounds = it)) } }
                    Footer(colors, "They follow your ringer: on silent and on vibrate SKUI makes no sound. All of them are SKUI's own, made for the moments at which an iPhone has one.")
                    if (prefs.sounds) {
                        val states by produceState(emptyMap<Chime, Boolean?>()) {
                            while (true) {
                                value = Chime.entries.associateWith { Chimes.samsungs(context, it) }
                                delay(1500L)
                            }
                        }
                        GroupTitle(colors, "TAP TO LISTEN")
                        Group(colors) {
                            Chime.entries.filter { it != Chime.Tick }.forEachIndexed { index, chime ->
                                if (index > 0) Line(colors)
                                val quiet = states[chime] == true || (states[chime] == null && !prefs.soundsAlone && states.containsKey(chime))
                                ValueRow(colors, chime.title, if (quiet) "Samsung's" else "SKUI's") { Chimes.hear(chime) }
                            }
                        }
                        val taken = listOf(Chime.Lock, Chime.Power).filter { states[it] == true }
                        val unsure = states.isNotEmpty() && listOf(Chime.Lock, Chime.Power).any { states[it] == null }
                        if (taken.isNotEmpty() || unsure) {
                            Group(colors) {
                                ActionRow("Open Samsung's Sound Settings", colors.link) { context.open(Intent(Settings.ACTION_SOUND_SETTINGS)) }
                                if (unsure) {
                                    Line(colors)
                                    SwitchRow(colors, "Samsung's Are Off", prefs.soundsAlone) { LauncherState.update(prefs.copy(soundsAlone = it)) }
                                }
                            }
                            Footer(
                                colors,
                                "Samsung makes a sound of its own at the same moment, so SKUI keeps quiet there. Under System sound, switch off " +
                                    (if (taken.size == 1 && !unsure) (if (taken[0] == Chime.Lock) "Screen lock" else "Charging") else "Screen lock and Charging") + ", and SKUI's comes instead."
                            )
                        }
                        if (!access.edge) Footer(colors, "The sounds for locking and charging need SKUI Panels.")
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        var given by remember { mutableIntStateOf(-1) }
                        val scope = rememberCoroutineScope()
                        GroupTitle(colors, "TONES")
                        Group(colors) {
                            ActionRow(if (given < 0) "Add SKUI's Tones to This Phone" else if (given == 0) "They could not be added" else "Added", colors.link) {
                                scope.launch { given = withContext(Dispatchers.IO) { Chimes.give(context) } }
                            }
                        }
                        Footer(colors, "Glasswork for calls, Droplet and Pebble for messages, and Daybreak for alarms. They are then in Samsung's own lists of tones, where you choose them. Which one an app uses is up to Android and that app.")
                    }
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
                            "the screen. Quick Panel Buttons can. It is for Samsung's switches and for Bixby answering as Siri; leave it off if you do without them."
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

                SettingsPage.Security -> SecuritySettings(colors)

                SettingsPage.Backup -> {
                    Group(colors) {
                        ActionRow("Save a Backup", colors.link, onBackup)
                        Line(colors)
                        ActionRow("Restore a Backup", colors.link, onRestore)
                    }
                    Footer(
                        colors,
                        "One file with your Home Screen, folders, Control Center and settings, kept where you choose and encrypted with a password of yours (AES-256). It holds no " +
                            "notifications, no messages and nothing you asked Siri. The wallpaper is not in it. Nor is anything that protects the phone: a file can never switch off a " +
                            "fingerprint check or let a locked phone show more. On another phone, widgets of other apps have to be added again."
                    )
                }
            }
            Spacer(Modifier.height(40.dp))
        } } }
    }
}

@Composable
internal fun Group(colors: Palette, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(ContinuousShape(24.dp)).background(colors.group),
        content = content
    )
    Spacer(Modifier.height(24.dp))
}

@Composable
internal fun GroupTitle(colors: Palette, text: String) {
    Text(text, color = colors.secondary, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, bottom = 6.dp))
}

@Composable
internal fun Footer(colors: Palette, text: String) {
    Text(
        text,
        color = colors.secondary,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
    )
}

@Composable
internal fun Line(colors: Palette) {
    Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(colors.line))
}

@Composable
internal fun NavRow(colors: Palette, label: String, icon: ImageVector, tint: Color, value: String = "", onClick: () -> Unit) {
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
private fun ValueRow(colors: Palette, label: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.text, fontSize = 17.sp, maxLines = 1, modifier = Modifier.weight(1f))
        Text(value, color = colors.secondary, fontSize = 17.sp, maxLines = 1)
    }
}

@Composable
internal fun ActionRow(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        color = color,
        fontSize = 17.sp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)
    )
}

@Composable
internal fun ChoiceRow(colors: Palette, label: String, selected: Boolean, onClick: () -> Unit) {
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
internal fun SwitchRow(colors: Palette, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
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

