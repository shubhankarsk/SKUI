package com.example.glasslauncher

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.os.UserManager
import android.util.DisplayMetrics
import android.view.KeyEvent
import android.widget.Toast
import android.window.SplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.stream.Collectors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class InstalledApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: ImageBitmap,
    val category: Int = -1,
    val installedAt: Long = 0L,
    /** White symbol on transparency, made only for the Clear and Tinted icon styles. */
    val glyph: ImageBitmap? = null,
    /** The icon on its dark tile, made only for the Dark style. */
    val night: ImageBitmap? = null,
    /** The work (or second) profile this copy lives in, or null for the owner's own apps. */
    val user: UserHandle? = null,
    val profile: Long = 0L,
    /** The colour along the icon's edge, 0 where it has none, or null if nobody has looked: see [edgeOf]. */
    val rim: Int? = null,
    /** What its maker calls it, where SKUI shows another name: see [iosName]. It can be looked for by both. */
    val also: String = "",
    /** The phone has archived it: what is in it is still there, and the app itself comes back when it is opened. */
    val archived: Boolean = false,
    /** How it is made black and white, for [Circuit]. */
    val stark: Stark? = null
) {
    val key: String get() = "$packageName/$activityName" + if (user == null) "" else "#$profile"

    /** Everything it can be looked for by. */
    val names: String get() = if (also.isEmpty()) label else "$label $also"

    fun isCalled(name: String): Boolean = label == name || also.isNotEmpty() && also == name

    /** Still being downloaded or installed, and so nothing to open yet. */
    val coming: Boolean get() = activityName.isEmpty()
}

/** Tells an app's notifications apart from those of its copy in the work profile. */
fun ownerOf(key: String): String {
    val profile = key.substringAfter('#', "")
    return key.substringBefore('/') + if (profile.isEmpty()) "" else "#$profile"
}

/** What an iPhone calls the app that does the same, for the few of this phone's own that have one there. [there] are the packages that are installed. */
internal fun iosName(packageName: String, there: Set<String>): String? = when (packageName) {
    "com.android.vending" -> "App Store"
    "com.sec.android.gallery3d" -> "Photos".takeIf { "com.google.android.apps.photos" !in there }
    "com.sec.android.app.myfiles" -> "Files".takeIf { "com.google.android.apps.nbu.files" !in there }
    "com.samsung.android.app.notes" -> "Notes"
    "com.google.android.gm" -> "Mail"
    "com.samsung.android.bixby.agent" -> "Siri"
    else -> null
}

class MainActivity : ComponentActivity() {

    private var apps by mutableStateOf<List<InstalledApp>>(emptyList())
    private var defaultDock by mutableStateOf<List<String>>(emptyList())
    private var screenWasOff by mutableStateOf(false)
    private var unlockCycle by mutableIntStateOf(0)
    private var unlockFrom = Unlock.UNSEEN
    private var homeSignal by mutableIntStateOf(0)
    private var returnSignal by mutableIntStateOf(0)
    private var wasStopped = false
    /** Home was already out of sight, behind an app, when the screen went off. */
    private var leftForApp = false
    private var resumed = false
    private var unlockedAt = 0L
    private lateinit var siri: SiriHost

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                unlockedAt = SystemClock.uptimeMillis()
                if (resumed) playUnlock()
            } else {
                unlockedAt = 0L
                screenWasOff = true
                Guard.lockAll()
                // The notification service does this when it is running, which it is even in other apps.
                if (!PhoneFeed.connected) LockScreen.show(context)
            }
        }
    }

    /** Hears about apps in every profile, where a broadcast would only cover the owner's. */
    private val appsChanged = object : LauncherApps.Callback() {
        override fun onPackageAdded(packageName: String, user: UserHandle) = heard(packageName, 250L)
        override fun onPackageRemoved(packageName: String, user: UserHandle) = heard(packageName, 250L)
        // Nearly always something inside of an app that nobody can see. Many do that each time they are opened.
        override fun onPackageChanged(packageName: String, user: UserHandle) = heard(packageName, 1600L)
        override fun onPackagesAvailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = heard(names.firstOrNull().orEmpty(), 250L)
        override fun onPackagesUnavailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = heard(names.firstOrNull().orEmpty(), 250L)
    }

    private val profileReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = reloadApps()
    }

    private val wallpaperPicker = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? -> if (uri != null) LauncherState.importWallpaper(uri) }

    private var photoFor: ((Uri) -> Unit)? = null
    private val photoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) photoFor?.invoke(uri)
        photoFor = null
    }

    /** Turns gravity into the direction light falls on the glass. Runs only while Home is showing. */
    private val tiltListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            GlassLight.tilt(event.values[0] / 9.81f, event.values[1] / 9.81f)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        LauncherState.init(this)
        Widgets.init(this)
        siri = SiriHost(this)
        PhotoPicks.pick = { then ->
            photoFor = then
            runCatching { photoPicker.launch("image/*") }
        }
        // Asks for the smoothest rate; the phone still decides, and lowers it to save power.
        window.swift()

        registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_USER_PRESENT)
        })
        getSystemService(LauncherApps::class.java).registerCallback(appsChanged)
        Downloads.watch(this)
        registerReceiver(profileReceiver, IntentFilter(Intent.ACTION_MANAGED_PROFILE_ADDED).apply {
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
            // The icons of calendars show the day.
            addAction(Intent.ACTION_DATE_CHANGED)
        })

        setContent {
            // Loads the apps at start, and again whenever a setting needs new icon art.
            LaunchedEffect(LauncherState.prefs.uniformIcons, LauncherState.prefs.iconStyle, LauncherState.prefs.iconPack, LauncherState.prefs.iosNames) {
                reloadApps()
            }
            Feel {
                val coming = Downloads.list
                IosExactLauncherScreen(
                    everyApp = remember(apps, coming.map { it.packageName to it.icon }) { apps + Downloads.waiting(apps) },
                    defaultDockPackages = defaultDock,
                    unlockCycle = unlockCycle,
                    unlockFrom = unlockFrom,
                    screenWasOff = screenWasOff,
                    homeSignal = homeSignal,
                    returnSignal = returnSignal,
                    siri = siri,
                    onLaunchApp = { app, from -> launchApp(app, from) },
                    onAddWidget = { offer, done -> addWidget(offer, done) },
                    onConfigureWidget = { id -> runCatching { Widgets.configure(this, id, RECONFIGURE_WIDGET) } },
                    onDismissSystemBar = { dismissSystemBar() },
                    onPickWallpaper = { wallpaperPicker.launch("image/*") }
                )
            }
        }
    }

    private var newWidget: Pair<Int, (Int) -> Unit>? = null

    /** Android asks once whether SKUI may show widgets, then some widgets ask for their own settings. */
    private fun addWidget(offer: WidgetOffer, done: (Int) -> Unit) {
        val info = offer.info ?: return
        val id = runCatching { Widgets.allocate() }.getOrNull() ?: return
        newWidget = id to done
        if (Widgets.bind(id, info)) return setUpWidget(id)
        val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        @Suppress("DEPRECATION")
        runCatching { startActivityForResult(ask, BIND_WIDGET) }.onFailure { finishWidget(false) }
    }

    private fun setUpWidget(id: Int) {
        val info = Widgets.info(id) ?: return finishWidget(false)
        if (!Widgets.needsSetup(info)) return finishWidget(true)
        runCatching { Widgets.configure(this, id, CONFIGURE_WIDGET) }.onFailure { finishWidget(false) }
    }

    private fun finishWidget(worked: Boolean) {
        val (id, done) = newWidget ?: return
        newWidget = null
        if (worked) {
            done(id)
        } else {
            Widgets.delete(id)
            Toast.makeText(this, "The widget wasn't added", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Widget settings can only answer this way")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val ok = resultCode == RESULT_OK
        when (requestCode) {
            BIND_WIDGET -> if (ok) newWidget?.let { setUpWidget(it.first) } else finishWidget(false)
            CONFIGURE_WIDGET -> finishWidget(ok)
        }
    }

    /** Starts the icons flying in once the lock screen has gone. */
    private fun playUnlock() {
        // While SKUI's own lock screen is still drawn over this, it says when.
        if (Crossing.busy) return
        if (!screenWasOff || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        screenWasOff = false
        // Unlocking into another app and coming Home later is not an unlock.
        val stale = unlockedAt != 0L && SystemClock.uptimeMillis() - unlockedAt > 2500L
        unlockFrom = Unlock.UNSEEN
        if (!stale) unlockCycle++
    }

    /** SKUI's lock screen has let this be seen through it. Its sheet is on its way up, and the icons follow. */
    private fun comeAfterSheet(from: Float) {
        // This is an unlock, not a return from an app.
        wasStopped = false
        if (!screenWasOff) return
        screenWasOff = false
        unlockFrom = from
        unlockCycle++
    }

    /** Tells the lock screen in front once this is drawn with its icons out of sight, a few frames from now. */
    private fun standBehindSheet() {
        Crossing.homeStarts()
        val view = window.decorView
        var frames = 3
        val step = object : Runnable {
            override fun run() {
                view.invalidate()
                if (frames-- > 0) view.postOnAnimation(this) else Crossing.homeReady { comeAfterSheet(it) }
            }
        }
        step.run()
    }

    /** Pushes away the bar Android slides in when a pull starts at the very top. */
    private fun dismissSystemBar() {
        if (!LauncherState.prefs.iosStatusBar) return
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.show(WindowInsetsCompat.Type.statusBars())
        window.decorView.postDelayed({ applyStatusBar() }, 60L)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = VolumeKeys.take(this, event) || super.dispatchKeyEvent(event)

    override fun onPause() {
        super.onPause()
        resumed = false
        hideKeyboard()
        SiriHost.atHome = null
        Front.touches = null
        sight.paused(leaves = SystemClock.uptimeMillis() - sentAt < 2500L)
        getSystemService(SensorManager::class.java).unregisterListener(tiltListener)
    }

    /** When SKUI itself last opened an app. */
    private var sentAt = -10_000L
    private val sight = InSight(this)

    private var catching: Job? = null
    private var listening: Job? = null

    /** Everything that can wait until Home has come to rest. In the moment it comes back, each frame is needed for the way it moves. */
    private fun catchUp(after: Long) {
        catching?.cancel()
        catching = lifecycleScope.launch {
            delay(after)
            if (!resumed) return@launch
            Need.looks++
            LockDesigns.hourly()
            // Android tells only the Home app that is in use, which SKUI may have become just now.
            Downloads.watch(this@MainActivity)
            // The first moment after a restart, and the only place from which Android lets listening begin.
            HeySiri.sync(this@MainActivity)
            Whereabouts.look(this@MainActivity)
        }
    }

    override fun onStart() {
        super.onStart()
        SiriHost.beneath = siri
        // Android hands over everything the widgets have missed in one go. Home is on the move now, and what stands in them can stand a moment longer.
        listening?.cancel()
        listening = lifecycleScope.launch {
            if (wasStopped) delay(900L)
            Widgets.listen(true)
        }
        if (Crossing.busy) standBehindSheet()
    }

    override fun onStop() {
        super.onStop()
        listening?.cancel()
        Widgets.listen(false)
        if (SiriHost.beneath === siri) SiriHost.beneath = null
        siri.stop()
        wasStopped = true
        sight.gone()
        if (getSystemService(PowerManager::class.java).isInteractive && !LockScreen.visible) leftForApp = true
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        Bixby.returned()
        // Back on Home, whatever the finger had opened is left.
        Guard.left(Area.Installs)
        Guard.left(Area.System)
        IslandGate.inFront = null
        Banks.restore(this)
        SiriHost.atHome = siri
        // With SKUI Panels on, touches along the top come through its strip, so that they never reach Samsung's bar.
        Front.touches = { event -> window.decorView.dispatchTouchEvent(event) }
        sight.resumed()
        SiriState.end()
        catchUp(if (wasStopped) 700L else 0L)
        applyStatusBar()
        if (LauncherState.prefs.motionLight) {
            val sensors = getSystemService(SensorManager::class.java)
            sensors.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let {
                sensors.registerListener(tiltListener, it, SensorManager.SENSOR_DELAY_UI)
            }
        } else {
            GlassLight.reset()
        }
        if (LauncherState.replayPending) {
            LauncherState.replayPending = false
            unlockFrom = 0f
            unlockCycle++
        } else if (wasStopped && (!screenWasOff || (leftForApp && !Crossing.busy && !getSystemService(KeyguardManager::class.java).isKeyguardLocked))) {
            // Also after a phone call at the ear, or after the phone was locked and opened again in an app: Home comes back from
            // that app, and has not been unlocked just now.
            screenWasOff = false
            returnSignal++
        }
        wasStopped = false
        leftForApp = false
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        applyStatusBar()
        EdgeService.running?.atHome()
        dropStrayKeyboard()
        playUnlock()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (Takeover.pressesHome) return
        Homecoming.answer(intent)
        // Coming back from an app keeps the page; pressing Home on the Home Screen goes to page one.
        if (intent.hasCategory(Intent.CATEGORY_HOME) && !wasStopped) {
            if (siri.shown) siri.end() else homeSignal++
        }
    }

    /** Android wants room, or nobody sees Home for now. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) LockDesigns.ease()
    }

    override fun onDestroy() {
        Widgets.forgetViews()
        PhotoPicks.pick = null
        siri.destroy()
        Front.set(this, false)
        unregisterReceiver(screenReceiver)
        getSystemService(LauncherApps::class.java).unregisterCallback(appsChanged)
        unregisterReceiver(profileReceiver)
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

    /** What has been made of each app, by its key, and what it was made from. As long as that is the same, nothing of it is drawn again. */
    private val made = ConcurrentHashMap<String, Pair<String, InstalledApp>>()
    private val loader = Executors.newSingleThreadExecutor { work -> Thread(work, "SKUI apps") }
    @Volatile private var turn = 0
    private var hearing: Job? = null
    private var heardAt = 0L

    /** Android says that [name] is other than before. Several of these often come at once, and then one look [after] the last of them is enough. */
    private fun heard(name: String, after: Long) {
        val now = SystemClock.uptimeMillis()
        if (hearing?.isActive != true) heardAt = now
        hearing?.cancel()
        // A theme or an icon pack changes how others look, without their having changed.
        if (name.contains("theme", ignoreCase = true) || name.contains("icon", ignoreCase = true) || name == LauncherState.prefs.iconPack) made.clear()
        hearing = lifecycleScope.launch {
            delay(if (now - heardAt > 6000L) 0L else after)
            reloadApps(afresh = false)
        }
    }

    /** Looks at all apps, and makes what is new. [afresh] also makes everything else again, as when a calendar has to show another day. */
    private fun reloadApps(afresh: Boolean = true) {
        if (afresh) made.clear()
        val uniform = LauncherState.prefs.uniformIcons
        val style = LauncherState.prefs.iconStyle
        val mine = ++turn
        loader.execute {
            // Another look has been asked for meanwhile, which sees the same and more.
            if (mine != turn) return@execute
            val loaded = loadInstalledApps(uniform, style)
            val dock = findDefaultDockPackages()
            runCatching { Arrivals.look(this, loaded) }
            runOnUiThread {
                defaultDock = dock
                // The same as before, down to the last icon. Home has nothing to do.
                if (apps.size == loaded.size && apps.indices.all { apps[it] === loaded[it] }) return@runOnUiThread
                apps = loaded
                LauncherState.everyApp = loaded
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

    /** Everything the picture of an app hangs on. An update gives it another place on the phone. */
    private fun markOf(info: ApplicationInfo, icon: Int, how: String): String = info.sourceDir.orEmpty() + "|" + icon + "|" + how

    private inline fun known(key: String, mark: String, make: () -> InstalledApp?): InstalledApp? {
        made[key]?.let { (before, app) -> if (before == mark) return app }
        Gauge.drawn++
        return make()?.also { made[key] = mark to it }
    }

    private fun loadInstalledApps(uniform: Boolean, style: Int): List<InstalledApp> {
        val pack = LauncherState.prefs.iconPack
        val from = if (pack.isEmpty()) "" else runCatching { packageManager.getApplicationInfo(pack, 0).sourceDir }.getOrNull().orEmpty()
        val ios = LauncherState.prefs.iosNames
        val how = "$uniform $style $ios $from ${resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK}"
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val all = packageManager.queryIntentActivities(query, 0)
        val there = all.map { it.activityInfo.packageName }.toSet()
        return all
            .filter { it.activityInfo.name != MainActivity::class.java.name }
            .onAllHands { info -> known(info.activityInfo.packageName + "/" + info.activityInfo.name, markOf(info.activityInfo.applicationInfo, info.iconResource, how)) {
                val icon = runCatching {
                    iconsOf(info.activityInfo.packageName, info.activityInfo.name, uniform, style) { info.loadIcon(packageManager).undimmed(info.activityInfo.applicationInfo, info.iconResource) }
                }.getOrNull()
                    ?: return@known null
                val own = info.loadLabel(packageManager).toString()
                val shown = (if (ios) iosName(info.activityInfo.packageName, there) else null) ?: own
                InstalledApp(
                    packageName = info.activityInfo.packageName,
                    activityName = info.activityInfo.name,
                    label = shown, also = if (shown == own) "" else own,
                    icon = icon.day.onChip().asImageBitmap(),
                    glyph = icon.glyph?.onChip()?.asImageBitmap(),
                    night = icon.night?.onChip()?.asImageBitmap(),
                    rim = edgeOf(icon.day) ?: 0,
                    stark = starkOf(icon.day),
                    category = info.activityInfo.applicationInfo.category,
                    installedAt = runCatching {
                        packageManager.getPackageInfo(info.activityInfo.packageName, 0).firstInstallTime
                    }.getOrDefault(0L)
                )
            } }
            .plus(loadArchivedApps(uniform, style, how, if (ios) there else null))
            .plus(loadProfileApps(uniform, style, how))
            .sortedBy { it.label.lowercase() }
    }

    /** Apps that the phone has put away to save room. Only the one place for launchers still knows them, and would draw a cloud of its own on their icons. */
    private fun loadArchivedApps(uniform: Boolean, style: Int, how: String, names: Set<String>?): List<InstalledApp> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return emptyList()
        val launcher = getSystemService(LauncherApps::class.java)
        return runCatching {
            launcher.setArchiveCompatibility(LauncherApps.ArchiveCompatibilityParams().apply { setEnableIconOverlay(false) })
            launcher.getActivityList(null, Process.myUserHandle()).filter { it.applicationInfo.isArchived }
        }.getOrDefault(emptyList()).mapNotNull { info ->
            known(info.componentName.flattenToString() + " archived", markOf(info.applicationInfo, info.applicationInfo.icon, how)) {
                val art = runCatching { iconsOf(info.componentName.packageName, info.componentName.className, uniform, style) { info.getIcon(0) } }.getOrNull() ?: return@known null
                val own = info.label.toString()
                val shown = names?.let { iosName(info.componentName.packageName, it) } ?: own
                InstalledApp(
                    packageName = info.componentName.packageName,
                    activityName = info.componentName.className,
                    label = shown, also = if (shown == own) "" else own,
                    icon = art.day.onChip().asImageBitmap(),
                    glyph = art.glyph?.onChip()?.asImageBitmap(),
                    night = art.night?.onChip()?.asImageBitmap(),
                    rim = edgeOf(art.day) ?: 0,
                    stark = starkOf(art.day),
                    category = info.applicationInfo.category,
                    installedAt = info.firstInstallTime,
                    archived = true
                )
            }
        }
    }

    /** Apps in the work profile, or in a second copy such as Dual Messenger, marked with a small badge. */
    private fun loadProfileApps(uniform: Boolean, style: Int, how: String): List<InstalledApp> {
        val launcher = getSystemService(LauncherApps::class.java)
        val users = getSystemService(UserManager::class.java)
        val profiles = runCatching { launcher.profiles }.getOrDefault(emptyList()).filter { it != Process.myUserHandle() }
        return profiles.flatMap { user ->
            val serial = users.getSerialNumberForUser(user)
            runCatching { launcher.getActivityList(null, user) }.getOrDefault(emptyList())
                // Android invents this entry for apps that have no screen to open.
                .filter { it.componentName.className != "android.app.AppDetailsActivity" }
                .onAllHands { info -> known(info.componentName.flattenToString() + "#" + serial, markOf(info.applicationInfo, info.applicationInfo.icon, how)) {
                    val art = runCatching {
                        iconsOf(info.componentName.packageName, info.componentName.className, uniform, style) {
                            info.getIcon(0).undimmed(info.applicationInfo, info.applicationInfo.icon)
                        }
                    }.getOrNull() ?: return@known null
                    InstalledApp(
                        packageName = info.componentName.packageName,
                        activityName = info.componentName.className,
                        label = info.label.toString(),
                        icon = art.day.withWorkBadge().onChip().asImageBitmap(),
                        glyph = art.glyph?.withWorkBadge()?.onChip()?.asImageBitmap(),
                        night = art.night?.withWorkBadge()?.onChip()?.asImageBitmap(),
                        rim = edgeOf(art.day) ?: 0,
                        stark = starkOf(art.day),
                        category = info.applicationInfo.category,
                        installedAt = info.firstInstallTime,
                        user = user,
                        profile = serial
                    )
                } }
        }
    }

    /**
     * Samsung darkens icons its theme does not cover while dark mode is on. For those, this reads the
     * app's own artwork; icons that come from a theme are left as the theme drew them.
     */
    private fun Drawable.undimmed(app: ApplicationInfo, resource: Int): Drawable {
        if (resource == 0) return this
        // One UI hands over many icons as finished pictures, darkened and cut to its own rounder shape.
        if (this !is AdaptiveIconDrawable && !isCutByOneUi()) return this
        val own = runCatching {
            packageManager.getResourcesForApplication(app)
                .getDrawableForDensity(resource, DisplayMetrics.DENSITY_XXXHIGH, null)
        }.getOrNull()
        return own as? AdaptiveIconDrawable ?: this
    }

    private fun launchApp(app: InstalledApp, from: Rect?) {
        sentAt = SystemClock.uptimeMillis()
        // Everything that suggests apps sorts them anew with this, and in the next moments each picture counts.
        window.decorView.postDelayed({ LauncherState.noteLaunch(app.key) }, 1300L)
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(app.packageName, app.activityName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        // SKUI grows the icon into a full screen itself; the app's window fades in on top as that lands.
        val way = ActivityOptions.makeCustomAnimation(this, R.anim.app_open, R.anim.app_hold)
        // Android would show the icon once more, in the middle of an empty window. The colour alone goes on from where SKUI's own ends.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) way.setSplashScreenStyle(SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR)
        val zoom = way.toBundle()
        if (app.user != null || app.archived) {
            // Android itself offers to switch work apps back on if they are paused, and to fetch one again that it has archived.
            runCatching {
                getSystemService(LauncherApps::class.java)
                    .startMainActivity(ComponentName(app.packageName, app.activityName), app.user ?: Process.myUserHandle(), from, if (app.archived) null else zoom)
            }
            return
        }
        runCatching { startActivity(intent, zoom) }
    }
}

/**
 * The same picture in the memory of the graphics chip, and only there. Android takes the copies it keeps there of ordinary pictures away as soon as memory gets short, which
 * it does once many apps are open, and then each way back Home began with sending all icons and the wallpaper there again. Its dots can not be read any more.
 */
internal fun Bitmap.onChip(): Bitmap =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || config == Bitmap.Config.HARDWARE) this else runCatching { copy(Bitmap.Config.HARDWARE, false) }.getOrNull() ?: this

internal const val ICON_PX = 192
private const val BIND_WIDGET = 71
private const val CONFIGURE_WIDGET = 72
private const val RECONFIGURE_WIDGET = 73

/** The iOS icon outline: a rounded square whose corners ease into its sides, with no visible join. */
private val squircle: Path by lazy {
    val size = ICON_PX.toFloat()
    Path().apply {
        continuousPoints(size, size, size * Ios.ICON_CORNER)!!.forEachIndexed { turn, p ->
            if (turn == 0) moveTo(p[0].first, p[0].second) else lineTo(p[0].first, p[0].second)
            for (i in 1 until p.size step 3) {
                cubicTo(p[i].first, p[i].second, p[i + 1].first, p[i + 1].second, p[i + 2].first, p[i + 2].second)
            }
        }
        close()
    }
}

/** Makes something of each one, on as many cores as the phone has to spare. Drawing a hundred icons one after another would keep Home waiting. */
private fun <T, R : Any> List<T>.onAllHands(make: (T) -> R?): List<R> = parallelStream().map { Optional.ofNullable(make(it)) }.collect(Collectors.toList()).mapNotNull { it.orElse(null) }

/** Looks at the finished picture, since nothing else says where it came from. */
private fun Drawable.isCutByOneUi(): Boolean {
    val side = 96
    val small = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    setBounds(0, 0, side, side)
    draw(Canvas(small))
    val pixels = IntArray(side * side)
    small.getPixels(pixels, 0, side, 0, 0, side, side)
    return cutByOneUi(pixels, side)
}

/** A small blue briefcase in the corner, so a work app is never mistaken for the personal one. */
internal fun Bitmap.withWorkBadge(): Bitmap {
    val out = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawBitmap(this, 0f, 0f, null)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val x = 156f
    val y = 156f
    paint.color = 0xFFFFFFFF.toInt()
    canvas.drawCircle(x, y, 35f, paint)
    paint.color = 0xFF0A84FF.toInt()
    canvas.drawCircle(x, y, 31f, paint)
    paint.color = 0xFFFFFFFF.toInt()
    canvas.drawRoundRect(x - 17f, y - 9f, x + 17f, y + 15f, 5f, 5f, paint)
    canvas.drawRoundRect(x - 8f, y - 16f, x + 8f, y - 6f, 4f, 4f, paint)
    paint.color = 0xFF0A84FF.toInt()
    canvas.drawRect(x - 4f, y - 12f, x + 4f, y - 9f, paint)
    canvas.drawRect(x - 17f, y + 1f, x + 17f, y + 3.5f, paint)
    return out
}

private fun clearGlyph(icon: Bitmap): Bitmap {
    val pixels = IntArray(ICON_PX * ICON_PX)
    icon.getPixels(pixels, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX)
    return Bitmap.createBitmap(glyphPixels(pixels, ICON_PX), ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
}

/**
 * Finds the symbol on an icon: the colour near the rim is the background, and the further a pixel is
 * from it, the more solid white it becomes.
 */
fun glyphPixels(pixels: IntArray, size: Int): IntArray {
    // Median of a ring just inside the edge, so a symbol that touches the rim cannot skew it.
    val ring = (0 until 72).map { step ->
        val angle = step * 2 * PI / 72
        val reach = size * 0.43
        val x = (size / 2.0 + reach * cos(angle)).toInt().coerceIn(0, size - 1)
        val y = (size / 2.0 + reach * sin(angle)).toInt().coerceIn(0, size - 1)
        pixels[y * size + x]
    }.filter { it ushr 24 > 200 }
    fun middle(shift: Int) = ring.map { it shr shift and 0xFF }.sorted().let { if (it.isEmpty()) 0 else it[it.size / 2] }
    val r = middle(16)
    val g = middle(8)
    val b = middle(0)
    fun distance(c: Int) = maxOf(abs((c shr 16 and 0xFF) - r), abs((c shr 8 and 0xFF) - g), abs((c and 0xFF) - b))
    return IntArray(pixels.size) { i ->
        val c = pixels[i]
        val solid = ((distance(c) - 36) / 90f).coerceIn(0f, 1f)
        ((c ushr 24) * solid).toInt() shl 24 or 0xFFFFFF
    }
}

/** Draws a layer of an icon that is 108 units wide with the middle 72 visible. */
private fun Drawable?.layer(): IntArray {
    val pixels = IntArray(ICON_PX * ICON_PX)
    if (this == null) return pixels
    val art = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
    val bleed = ICON_PX / 4
    setBounds(-bleed, -bleed, ICON_PX + bleed, ICON_PX + bleed)
    draw(Canvas(art))
    art.getPixels(pixels, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX)
    art.recycle()
    return pixels
}

/** The parts this icon is made of, whatever kind it is. */
internal fun Drawable.parts(): IconLayers {
    if (this is AdaptiveIconDrawable) {
        val ground = background.layer()
        // A ground that is see-through somewhere has no colour of its own there, and stands on white.
        return layersOf(IntArray(ground.size) { over(ground[it]) }, foreground.layer(), ICON_PX)
    }
    // Whatever outline the artwork came with is filled out first, so that only the one below can be seen.
    return layersOf(square(), ICON_PX)
}

private fun over(c: Int): Int = if (c ushr 24 == 255) c else toned(0xFFFFFFFF.toInt(), c or (0xFF shl 24), (c ushr 24) / 255f)

/** Cuts a full square to iOS's outline, and lets its edge catch the light. */
internal fun IntArray.cut(glass: Boolean = true): Bitmap {
    val art = Bitmap.createBitmap(this, ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
    val masked = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    Canvas(masked).drawPath(squircle, paint)
    if (!glass) return masked
    val pixels = IntArray(ICON_PX * ICON_PX)
    masked.getPixels(pixels, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX)
    return Bitmap.createBitmap(rimmed(pixels, ICON_PX), ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
}

/** An icon for [style]: in its own colours always, and as that style needs it. */
internal class IconArt(val day: Bitmap, val night: Bitmap?, val glyph: Bitmap?)

/** The icon as its maker drew it, filling a square. */
private fun Drawable.square(): IntArray {
    if (this is AdaptiveIconDrawable) return background.layer().let { ground -> over(IntArray(ground.size) { over(ground[it]) }, foreground.layer()) }
    val art = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
    setBounds(0, 0, ICON_PX, ICON_PX)
    draw(Canvas(art))
    val pixels = IntArray(ICON_PX * ICON_PX)
    art.getPixels(pixels, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX)
    art.recycle()
    return squareOff(pixels, ICON_PX)
}

/** What an app's icon becomes. One that was [drawn] for an icon pack has its light and its proportions already, and in its own colours only gets iOS's outline. */
internal fun Drawable.toIcons(uniform: Boolean, style: Int, drawn: Boolean = false): IconArt {
    if (!uniform) {
        val own = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
        setBounds(0, 0, ICON_PX, ICON_PX)
        draw(Canvas(own))
        return IconArt(own, null, if (style == ICON_STYLE_CLEAR) clearGlyph(own) else null)
    }
    val parts = parts()
    return IconArt(
        if (drawn) square().cut(glass = false) else dayIcon(parts).cut(), if (style == ICON_STYLE_DARK) nightIcon(parts).cut() else null,
        if (style == ICON_STYLE_CLEAR || style == ICON_STYLE_TINTED) glyphOf(parts).cut(glass = false) else null
    )
}

internal fun Drawable.toIcon(uniform: Boolean): Bitmap = toIcons(uniform, ICON_STYLE_DEFAULT).day
