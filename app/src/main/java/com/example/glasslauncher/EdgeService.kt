package com.example.glasslauncher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.abs
import kotlin.math.roundToInt
import com.example.glasslauncher.jarvis.Manners
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** SKUI's own screens that are in front. They draw their own island and panels, so the overlays step back. */
object Front {
    private val screens = HashSet<Any>()
    var changed: (() -> Unit)? = null
    val any: Boolean get() = screens.isNotEmpty()

    /** The one that has come to the front last. */
    var newest: Any? = null
        private set

    /** The colour of the page in front, if it is one of SKUI's own that is treated like any other app. Then the bar over it needs no picture to know it. */
    var paper: Int? = null
        set(value) {
            if (field == value) return
            field = value
            changed?.invoke()
        }

    /** Takes over touches at the top of the screen while SKUI's Home Screen is in front. */
    var touches: ((MotionEvent) -> Unit)? = null

    fun set(screen: Any, inFront: Boolean) {
        if (inFront) {
            screens.add(screen)
            newest = screen
        } else {
            screens.remove(screen)
            if (newest === screen) newest = null
        }
        changed?.invoke()
    }
}

/**
 * Tells [Front] when one of SKUI's own screens is out of sight. Android also pauses a screen that can still be seen: under the tools for a screenshot, a small
 * window, a question of the system. SKUI must not take that for an app in front, or it would lay the bar of an app over its own. Without the service that can tell
 * them apart, a screen is given a moment to be hidden or to come back.
 */
internal class InSight(private val screen: ComponentActivity) {
    private var job: Job? = null

    fun resumed() {
        job?.cancel()
        Front.set(screen, true)
    }

    fun gone() {
        job?.cancel()
        Front.set(screen, false)
    }

    /** [leaves] says that it is known to be going away. */
    fun paused(leaves: Boolean) {
        if (leaves) return gone()
        job?.cancel()
        job = screen.lifecycleScope.launch {
            delay(180L)
            // A few looks are enough. After that Android will say when it is hidden.
            repeat(20) {
                val hands = PanelHands.running
                if (hands == null) delay(500L)
                if (hands == null || !hands.homeInSight()) return@launch Front.set(screen, false)
                delay(500L)
            }
        }
    }
}

/** What Compose expects around a window that no activity owns. */
internal class OverlayOwner(onBack: () -> Unit) : SavedStateRegistryOwner, OnBackPressedDispatcherOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    override val onBackPressedDispatcher = OnBackPressedDispatcher { onBack() }

    init {
        saved.performRestore(null as Bundle?)
        registry.currentState = Lifecycle.State.RESUMED
    }

    /** A hidden window stops drawing and its timers rest. */
    fun awake(on: Boolean) {
        registry.currentState = if (on) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
    }

    fun end() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}

private enum class EdgePanel { Controls, Notices }

/**
 * Whether a pull from the top edge that ends now opens its panel. A flick decides by its direction, however short it was, and a slow
 * pull by how far it went. [far] is in dp and [speed] in dp a second.
 */
internal fun pullOpens(far: Float, speed: Float): Boolean = if (abs(speed) > 200f) speed > 0f else far > 60f

/**
 * Puts SKUI's quick panel, Notification Center and Dynamic Island in front of Samsung's in every app.
 * Only an accessibility service may draw above the status bar. This one is only told when Bixby
 * opens, and cannot read the screen: beyond that it sees touches on its own windows.
 */
class EdgeService : AccessibilityService() {

    companion object {
        /** For so long the last look at an app is good enough for the colours it leaves with, in milliseconds. */
        private const val FRESH = 45_000L

        /** The fourth way of the status bar in other apps. */
        const val CLEAR = 3

        var running by mutableStateOf<EdgeService?>(null)
            private set

        const val SAMSUNG_PANEL = "com.android.systemui"
    }

    private lateinit var windows: WindowManager
    private val scope = CoroutineScope(SupervisorJob() + AndroidUiDispatcher.Main)
    private val density get() = resources.displayMetrics.density
    private var barVisible = true
    private var barSeen = false

    private var strip: View? = null
    private var stripParams: WindowManager.LayoutParams? = null

    private var panelView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private val panelOwner = OverlayOwner { close() }
    private var panel by mutableStateOf<EdgePanel?>(null)
    /** The app that Control Center lies over, for the way to its settings. */
    private var underneath by mutableStateOf<InstalledApp?>(null)
    private var panelOpen by mutableStateOf(false)
    private val progress = Animatable(0f)
    private val tug = Animatable(0f)
    private var blur = 0
    /** What the panel lies over, softened behind it. Until there is a picture, or without one, the screen is only darkened. */
    private var behind by mutableStateOf<Behind?>(null)
    private var behindJob: Job? = null
    private var recent: Behind? = null
    private val mist = Mist().apply { whole = true }
    /** The picture is there, or none will come. The panel waits for that, or it would be in the picture itself. */
    private var looked by mutableStateOf(false)
    /** The picture comes when the panel is there already. */
    private var tardy by mutableStateOf(false)
    /** There is no picture, and Android does not soften the screen either. */
    private var blind by mutableStateOf(false)

    /** The panel lies over SKUI's own Home, and [home] is what that looked like when the finger came down. */
    private var overHome by mutableStateOf(false)
    private var home by mutableStateOf<ImageBitmap?>(null)

    /** The panels that have been built. Each is put together once, while nobody waits for it, and is only shown and hidden from then on. */
    private var built by mutableStateOf(emptySet<EdgePanel>())
    private var buildJob: Job? = null
    private var sleepJob: Job? = null
    private val arrived: () -> Float = { progress.value }
    private val controlling: () -> Boolean = { panel == EdgePanel.Controls }
    private val noticing: () -> Boolean = { panel == EdgePanel.Notices }
    private val ground = PanelGround({ behind == null && !(overHome && home != null) }, { if (overHome) null else behind?.let { dimFor(it.light) } })

    private val takeover by lazy { Takeover(this, scope) }

    // SKUI's status bar over other apps.
    private val barOwner = OverlayOwner { }
    private var barColours by mutableStateOf<IntArray?>(null)
    private var barShown by mutableStateOf(false)
    private var barFace: View? = null
    private var barJob: Job? = null
    private var barRest: Job? = null
    /** Waits a moment before a colour is remembered for an app. */
    private var settling: Job? = null
    /** On the way to Home or to the open apps, when nothing is where it was. */
    private var leaving = false

    private var islandView: View? = null
    private var islandParams: WindowManager.LayoutParams? = null
    private val islandOwner = OverlayOwner { }
    private val islandOpen = mutableStateOf(false)
    private var islandActive = false
    private val islandCount = mutableIntStateOf(0)
    /** The app below is nearly black there, as far as its colours are known. */
    private var islandDusk by mutableStateOf(false)
    private var islandAt = Rect.Zero

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_POWER_DISCONNECTED) {
                Jarvis.charger()
                return
            }
            if (intent.action == Intent.ACTION_POWER_CONNECTED) {
                Jarvis.charger()
                Chimes.play(context, Chime.Power)
                // Samsung's pill fills up beside the camera for about four seconds.
                coverBar(5200L)
                return
            }
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                Jarvis.dark()
                attending?.cancel()
                Chimes.play(context, Chime.Lock)
                Banners.gone()
                BudsCard.gone()
                Guard.lockAll()
                close(now = true)
                SiriState.end()
                LockScreen.show(this@EdgeService)
            } else if (intent.action == Intent.ACTION_SCREEN_ON) {
                LockScreen.showAgain(this@EdgeService)
                // Without a lock nothing else says that the phone was opened.
                if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) attend()
            } else if (intent.action == Intent.ACTION_USER_PRESENT) attend()
            refresh()
        }
    }

    /** Android announces the Home and Recents gestures this way. */
    private val homePressed = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Samsung's panel says this too as it opens and shuts, also when SKUI has it do so out of sight.
            if (PanelHands.running?.busy == true || SystemClock.uptimeMillis() - shutAt < 900L || Takeover.pressesHome) return
            Guard.left(Area.Installs)
            Guard.left(Area.System)
            // Whatever comes next, it is not that app any more.
            IslandGate.leaving(scope)
            SiriState.end()
            // Its window needs a moment to be made, and by the time Home is let through it has to be there.
            if (LauncherState.prefs.islandTakesApps && islandView?.visibility == View.VISIBLE && !Front.any) {
                openMouth(1500L)
                lastGlance()
            } else if (!Front.any) openMouth(700L)
            // The window is about to shrink away under it. The panel goes first, so that only one thing is seen to move.
            leave()
            leaving = true
            barColours = null
            val home = intent.getStringExtra("reason") != "recentapps"
            toHome = home && barShown && LauncherState.wallpaper != null && isDefaultHome()
            onward = if (home && LauncherState.prefs.appBar in 2..CLEAR) anotherHome() else null
            refresh()
            toHome = false
            scope.launch {
                delay(900L)
                leaving = false
                onward?.let { IslandGate.inFront = it }
                onward = null
                refresh()
            }
        }
    }

    /**
     * Only Bixby's windows are reported here, so the island can show Siri when a voice or the side key wakes it. When Siri has
     * Bixby answer, the service that can read it takes care of everything.
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (event.packageName?.toString() == SAMSUNG_PANEL) return samsungOpens(event.text.joinToString(" ") + " " + event.contentDescription)
            val area = Shops.areaOf(event.packageName?.toString(), event.className?.toString())
            if (area != null) return keep(area)
        }
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || event.packageName?.startsWith(Bixby.FAMILY) != true || !Bixby.atWork(event.className)) return
        if (LauncherState.prefs.siriBrain == 1 && PanelHands.running != null) return
        if (!LauncherState.prefs.siriTakesOver) {
            SiriState.heard(this)
            return
        }
        if (!SiriState.calls()) return
        close()
        takeover.begin()
    }

    private var gatedAt = 0L

    /** A store, the installer or Android's settings has come to the front. Without its owner's finger SKUI's page goes over it at once. */
    private fun keep(area: Area) {
        // SKUI itself goes to those pages now and then, behind its still picture.
        if (PanelHands.running?.busy == true || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        if (Guard.used(this, area)) return
        if (GuardActivity.passedBy) {
            // It is in use beside the page that guards it, in a split screen or a small window. There is no covering that, only leaving it.
            performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }
        val now = SystemClock.uptimeMillis()
        if (GuardActivity.gate != null || now - gatedAt < 700L) return
        gatedAt = now
        GuardActivity.gate(this, area)
    }

    // ---- Samsung's own panel ----

    private var shutAt = -10_000L
    private var askedAt = -10_000L
    private var shutJob: Job? = null

    /** Its owner has asked for Samsung's panel, with SKUI's own button for that. */
    fun letSamsung() {
        askedAt = SystemClock.uptimeMillis()
    }

    /** Something of the system interface has opened. If it is Samsung's panel, that goes, and SKUI's comes in its place. [told] is what Android calls it. */
    private fun samsungOpens(told: String) {
        val hands = PanelHands.running ?: return
        val now = SystemClock.uptimeMillis()
        val prefs = LauncherState.prefs
        // Not twice in a row: if it comes back at once, somebody wants it.
        if (!prefs.edgePanels || !prefs.shutSamsung || hands.busy || now - askedAt < 6000L || now - shutAt < 1800L || shutJob?.isActive == true) return
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        shutJob = scope.launch {
            for (wait in longArrayOf(30L, 90L, 140L, 220L)) {
                delay(wait)
                if (hands.busy) return@launch
                if (!hands.shadeOpen()) continue
                shutSamsung()
                // On Home the same pull has reached SKUI already.
                if (panel == null && !Front.any) {
                    progress.snapTo(0f)
                    arrive(if ("quick" in told.lowercase()) EdgePanel.Controls else EdgePanel.Notices)
                    settle(true)
                }
                return@launch
            }
        }
    }

    private fun shutSamsung() {
        shutAt = SystemClock.uptimeMillis()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
    }

    /** Has Android tell SKUI only about the windows that matter for what is switched on. */
    private fun listen() {
        val wanted = Bixby.apps + Shops.watched(LauncherState.prefs.guards) + if (LauncherState.prefs.edgePanels && LauncherState.prefs.shutSamsung) setOf(SAMSUNG_PANEL) else emptySet()
        val info = serviceInfo ?: return
        // Only while its owner has given SKUI the volume buttons does Android report buttons at all.
        val keys = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        val flags = if (LauncherState.prefs.volumeKeys) info.flags or keys else info.flags and keys.inv()
        if (info.packageNames?.toSet() == wanted && info.flags == flags) return
        info.packageNames = wanted.toTypedArray()
        info.flags = flags
        runCatching { serviceInfo = info }
    }

    override fun onInterrupt() = Unit

    // ---- The volume buttons ----

    /** Everything but the two volume buttons goes on untouched and unread. */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        return VolumeKeys.over(this, event, PhoneFeed.controller) {
            // SKUI's own screens take them themselves, and in a camera they are the shutter.
            LauncherState.prefs.volumeKeys && !Front.any && !hushed && lenses.isEmpty() && !getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
                getSystemService(PowerManager::class.java).isInteractive
        }
    }

    /** The cameras that are in use. */
    private val lenses = HashSet<String>()
    private var lensWatch: CameraManager.AvailabilityCallback? = null

    private fun watchLenses(on: Boolean) {
        val cameras = getSystemService(CameraManager::class.java) ?: return
        lensWatch?.let { runCatching { cameras.unregisterAvailabilityCallback(it) } }
        lensWatch = null
        lenses.clear()
        if (!on) return
        val watch = object : CameraManager.AvailabilityCallback() {
            override fun onCameraUnavailable(cameraId: String) {
                lenses.add(cameraId)
            }

            override fun onCameraAvailable(cameraId: String) {
                lenses.remove(cameraId)
            }
        }
        if (runCatching { cameras.registerAvailabilityCallback(watch, Handler(Looper.getMainLooper())) }.isSuccess) lensWatch = watch
    }

    private var loudView: View? = null
    private val loudOwner = OverlayOwner { }
    private var loudRest: Job? = null
    private var loudIsland by mutableStateOf(false)
    private var loudSide by mutableStateOf(false)

    private fun addLoud() {
        val frame = FrameLayout(this)
        frame.host(loudOwner) { VolumeOver(loudIsland, loudSide) }
        frame.visibility = View.GONE
        windows.addView(
            frame, params(WindowManager.LayoutParams.MATCH_PARENT, (64 * density).toInt(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        )
        loudOwner.awake(false)
        loudView = frame
        frame.swift()
        scope.launch {
            snapshotFlow { VolumeKeys.showing && !Front.any }.collect { on ->
                if (on) {
                    loudRest?.cancel()
                    loudSide = lying
                    loudIsland = !lying && islandView?.visibility == View.VISIBLE
                    loudOwner.awake(true)
                    frame.visibility = View.VISIBLE
                } else if (frame.visibility == View.VISIBLE) {
                    loudRest = scope.launch {
                        delay(520L)
                        frame.visibility = View.GONE
                        loudOwner.awake(false)
                    }
                }
            }
        }
        scope.launch { snapshotFlow { LauncherState.prefs.volumeKeys }.collect { watchLenses(it) } }
    }

    override fun onServiceConnected() {
        LauncherState.init(this)
        windows = getSystemService(WindowManager::class.java)
        running = this
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        })
        Jarvis.init(this)
        scope.launch { snapshotFlow { LauncherState.prefs.jarvis }.collect { if (it && getSystemService(PowerManager::class.java).isInteractive) attend() else attending?.cancel() } }
        runCatching { registerReceiver(homePressed, IntentFilter("android.intent.action.CLOSE_SYSTEM_DIALOGS")) }
        Front.changed = {
            if (Front.any && !HomeFace.covered) close()
            if (Front.any && Front.newest is MainActivity) standIn()
            refresh()
        }
        runCatching { addBar() }
        runCatching { addStrip() }
        runCatching { addPanel() }
        runCatching { addCover() }
        runCatching { addBanner() }
        runCatching { addMouth() }
        runCatching { addIsland() }
        runCatching { addLoud() }
        if (BudsCard.drawable) runCatching { hearBuds() }
        scope.launch {
            snapshotFlow { LauncherState.prefs }.collect {
                listen()
                refresh()
            }
        }
        scope.launch { snapshotFlow { progress.value }.collect { frost(it) } }
        refresh()
        buildAhead()
    }

    /** Builds both panels a while after the start, each in a moment in which nothing of SKUI's moves, so that the first pull finds them ready as well. */
    private fun buildAhead() {
        buildJob?.cancel()
        buildJob = scope.launch {
            delay(3500L)
            val power = getSystemService(PowerManager::class.java)
            for (one in EdgePanel.entries) {
                while (panel != null || leaving || islandOpen.value || Banners.now != null || !power.isInteractive || Front.any && HomeFace.free?.invoke() != true) delay(900L)
                if (one in built) continue
                val view = panelView ?: return@launch
                passTouches(true)
                sleepJob?.cancel()
                built = built + one
                panelOwner.awake(true)
                // Nothing of it is placed anywhere, so there is nothing to be seen. It only gets its measure.
                view.visibility = View.VISIBLE
                repeat(4) { withFrameNanos { } }
                if (panel == null) {
                    view.visibility = View.GONE
                    sleep()
                }
                delay(900L)
            }
        }
    }

    /** Lets a closed panel hear that it is closed, which ends everything it asks the phone for, and then sends it to sleep. */
    private fun sleep() {
        sleepJob?.cancel()
        sleepJob = scope.launch {
            repeat(3) { withFrameNanos { } }
            delay(40L)
            if (panel == null) panelOwner.awake(false)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        stop()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        close(now = true)
        refresh()
    }

    private fun stop() {
        if (running == null) return
        running = null
        Front.changed = null
        runCatching { unregisterReceiver(screen) }
        runCatching { unregisterReceiver(homePressed) }
        scope.cancel()
        panelOwner.end()
        islandOwner.end()
        loudOwner.end()
        watchLenses(false)
        VolumeKeys.letGo()
        mouthOwner.end()
        barOwner.end()
        takeover.end()
        bannerOwner.end()
        coverOwner.end()
        budsOwner?.end()
        budsHeard?.let { runCatching { getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(it) } }
        BudsCard.gone()
        IslandRoom.standsIn = false
        listOf(barFace, strip, panelView, coverView, bannerView, mouthView, islandView, veilView, budsView).forEach { view -> if (view != null) runCatching { windows.removeView(view) } }
        barFace = null
        strip = null
        panelView = null
        islandView = null
        mouthView = null
        coverView = null
        bannerView = null
        budsView = null
        veilView = null
    }

    private fun params(width: Int, height: Int, flags: Int) = WindowManager.LayoutParams(
        width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        // Reaches up beside the camera.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun barHeight(): Int {
        val told = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windows.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
        } else {
            0
        }
        return maxOf(told, (28 * density).toInt())
    }

    /** Steps back in SKUI's own screens, sideways, and behind the real lock. In full-screen apps only the island stays, as on an iPhone. */
    private var hushed = false
    private var hushedAt = 0L

    /** Takes every window of SKUI's off the screen until Home is back, for an app that wants nothing over it. */
    fun hush() {
        hushed = true
        hushedAt = SystemClock.uptimeMillis()
        close(now = true)
    }

    private var frontJob: Job? = null

    /** Knows which app is in front while something is on in the island that this very app may be showing. */
    private fun watchFront(on: Boolean) {
        if (!on) {
            frontJob?.cancel()
            frontJob = null
            return
        }
        if (frontJob?.isActive == true) return
        frontJob = scope.launch {
            delay(140L)
            while (true) {
                val hands = PanelHands.running ?: break
                if (PhoneFeed.media != null || PhoneFeed.notices.any { it.live != null }) hands.frontApp()?.takeIf { it != packageName && !leaving && !Front.any }?.let { IslandGate.inFront = it }
                delay(1600L)
            }
        }
    }

    private var orderJob: Job? = null

    /** Looks for an order on the page of an app that brings them, while that app is in front. Of any other app nothing but its name is known here. */
    private fun watchOrders(on: Boolean) {
        if (!on) {
            orderJob?.cancel()
            orderJob = null
            return
        }
        if (orderJob?.isActive == true) return
        orderJob = scope.launch {
            delay(1800L)
            while (true) {
                val hands = PanelHands.running
                val app = hands?.frontApp()?.takeIf { it != packageName && !leaving && !Front.any && OrderPage.brings(it) }
                if (app != null) hands.wordsOn(app)?.let { OrderPage.take(this@EdgeService, app, it) }
                delay(if (app != null) 12_000L else 5_000L)
            }
        }
    }

    private fun refresh() {
        if (running == null) return
        if (hushed && Front.any && SystemClock.uptimeMillis() - hushedAt > 1500L) hushed = false
        val upright = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val clear = upright && !locked && !Front.any && !hushed
        // What covers the top of Home has no business over an app, not even for the moment in which that comes.
        if (clear && !standing && coverView?.visibility == View.VISIBLE) {
            coverRest?.cancel()
            coverView?.visibility = View.GONE
            coverOwner.awake(false)
        }
        watchFront(clear && LauncherState.prefs.islandYields && LauncherState.prefs.islandEverywhere && getSystemService(PowerManager::class.java).isInteractive)
        watchOrders(clear && LauncherState.prefs.orderPages && IslandGate.shows(LiveKind.Delivery) && getSystemService(PowerManager::class.java).isInteractive)
        // On its side the phone has no room for the island and the bar, but the panels can be pulled down just the same.
        val aside = !upright && !locked && !Front.any && !hushed
        val prefs = LauncherState.prefs
        // Over SKUI's own Home the strip only passes touches on, which keeps a second pull from reaching Samsung's panel.
        val onHome = Front.touches != null && upright && !locked && prefs.iosStatusBar
        stripParams?.let { params ->
            // A little lower than the bar, since thumbs are. In a full-screen app only the very edge, where nothing has buttons.
            val tall = if (onHome) barHeight() else if (barVisible && !aside) barHeight() + (6 * density).toInt() else (14 * density).toInt()
            if (params.height != tall) {
                params.height = tall
                strip?.let { runCatching { windows.updateViewLayout(it, params) } }
            }
        }
        strip?.visibility = if (hushed && !Front.any) View.GONE else View.VISIBLE
        touchable(strip, stripParams, onHome || ((clear || aside) && prefs.edgePanels))
        val showIsland = (clear || (standing && upright && !locked && !hushed)) && prefs.islandEverywhere && prefs.showIsland
        islandView?.let {
            it.visibility = if (showIsland) View.VISIBLE else View.GONE
            islandOwner.awake(showIsland)
        }
        touchable(islandView, islandParams, (clear || HomeFace.covered) && showIsland && islandActive)
        // Under a panel that lies over the whole screen there is no bar to match, and none may come up over it.
        refreshBar(clear && barVisible && (!leaving || onward != null) && !(panelOpen && panel == EdgePanel.Notices && progress.value > 0.98f))
    }

    // ---- Over Samsung's status bar on Home ----

    private var coverView: View? = null
    private var coverParams: WindowManager.LayoutParams? = null
    private val coverOwner = OverlayOwner { }
    private var coverRest: Job? = null

    private val lying: Boolean get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    /** The size of the whole screen. */
    private fun screenSize(): IntSize =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) windows.currentWindowMetrics.bounds.let { IntSize(it.width(), it.height()) }
        else resources.displayMetrics.let { IntSize(it.widthPixels, it.heightPixels) }

    private fun addCover() {
        val frame = FrameLayout(this)
        val params = params(WindowManager.LayoutParams.MATCH_PARENT, barHeight(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        frame.host(coverOwner) {
            val prefs = LauncherState.prefs
            val noted = HomeFace.noted || LockScreen.still
            val picture = (if (noted) LockDesigns.look?.photo else null) ?: if (prefs.wallpaperBlur) LauncherState.frosted?.asImageBitmap() else LauncherState.wallpaper
            if (picture != null) BarCover(picture, screenSize(), if (LockScreen.still) LockScreen.shade else if (noted) 0f else prefs.wallpaperDim, HomeFace.bar, noted)
        }
        frame.visibility = View.GONE
        windows.addView(frame, params)
        coverOwner.awake(false)
        coverView = frame
        coverParams = params
    }

    /** A finger is about to pull at the top of the Lock Screen, which may bring Samsung's bar for some seconds. */
    fun coverTop() = coverBar(4200L)

    private fun uncoverBar() {
        coverRest?.cancel()
        coverRest = scope.launch {
            // Samsung's needs a moment to fade.
            delay(260L)
            coverView?.visibility = View.GONE
            coverOwner.awake(false)
        }
    }

    /** Lays SKUI's status bar over Samsung's for [millis], if Home or the Lock Screen is in front and hides that one anyway. */
    private fun coverBar(millis: Long) {
        val view = coverView ?: return
        // Nothing of Samsung's is there to be covered.
        if (LauncherState.prefs.appBar == CLEAR) return
        val locked = Front.newest is LockScreenActivity && LockScreen.still
        if (!locked && (Front.newest !is MainActivity || !(HomeFace.plain || HomeFace.noted) || !LauncherState.prefs.iosStatusBar || LauncherState.wallpaper == null)) return
        if (locked && LockDesigns.look == null) return
        if (resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT) return
        coverParams?.let { params ->
            params.height = (HomeFace.bar.value * density).roundToInt()
            runCatching { windows.updateViewLayout(view, params) }
        }
        coverOwner.awake(true)
        view.visibility = View.VISIBLE
        coverRest?.cancel()
        coverRest = scope.launch {
            delay(millis)
            view.visibility = View.GONE
            coverOwner.awake(false)
        }
    }

    // ---- Jarvis ----

    private var attending: Job? = null

    /** From now until the screen goes dark he is asked now and then whether he has something to say. First once Home or the app has settled after unlocking. */
    private fun attend() {
        attending?.cancel()
        if (!Jarvis.awake) return
        attending = scope.launch {
            // Home's icons are flying in just now.
            delay(1500L)
            Jarvis.opened()
            delay(6000L)
            while (true) {
                if (Jarvis.due) Jarvis.think(scene())?.let { word ->
                    var shown = false
                    try {
                        // A moment has gone by. What was a good one may not be any more.
                        shown = scene() !in Manners.QUIET && Banners.say(word, jarvisSays(word, wholeDay()))
                    } finally {
                        if (!shown) Jarvis.unsaid(word)
                    }
                }
                delay(60_000L)
            }
        }
    }

    /** What the phone is being used for, as one of the eight kinds he knows. Wherever he could be in the way, or nobody can tell, it is one in which he keeps quiet. */
    private suspend fun scene(): Int {
        val calls = getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL
        val focus = getSystemService(NotificationManager::class.java).currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
        if (calls || focus || hushed || leaving || panel != null || SiriState.on || Banners.now != null || BudsCard.now != null || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return 0
        if (lying) return 2
        if (Front.any) return if (Front.newest is MainActivity && HomeFace.plain) 7 else 0
        val hands = PanelHands.running ?: return 0
        if (hands.typing()) return 1
        val app = hands.frontApp() ?: return 0
        val known = LauncherState.everyApp.firstOrNull { it.packageName == app }
        if (known != null && Banks.isOne(app, known.label)) return 0
        val kind = runCatching { packageManager.getApplicationInfo(app, 0).category }.getOrDefault(-1)
        return sceneOf(app, known?.label.orEmpty(), kind)
    }

    // ---- Notifications as they come ----

    private var bannerView: View? = null
    private var bannerParams: WindowManager.LayoutParams? = null
    private val bannerOwner = OverlayOwner { Banners.gone() }
    /** How high Samsung's is, and whether it is still there. */
    private var samsungTall by mutableIntStateOf(0)
    private var samsungThere = false
    private var bannerRest: Job? = null
    private var bannerWatch: Job? = null

    private fun addBanner() {
        val frame = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
                if (event.action == KeyEvent.ACTION_UP) Banners.gone()
                return true
            }
        }
        val params = params(
            WindowManager.LayoutParams.MATCH_PARENT, (160 * density).toInt(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        )
        params.y = (BannerPlace.top.value * density).toInt()
        frame.host(bannerOwner) {
            CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides bannerOwner) {
                Feel {
                    BannerStage(
                        Banners.now, overHome = Front.newest is MainActivity && HomeFace.plain, least = with(LocalDensity.current) { samsungTall.toDp() }, covering = { samsungThere }, screen = screenSize(),
                        onTall = { bannerRoom(it) }, onLarge = { bannerTakesKeys(it) },
                        onOpen = { notice ->
                            Banners.gone()
                            PhoneFeed.open(this@EdgeService, notice)
                        },
                        onGone = { sent ->
                            val his = Banners.now?.jarvis != null
                            Banners.gone()
                            if (sent && !his) followUp()
                        }
                    )
                }
            }
        }
        frame.visibility = View.GONE
        windows.addView(frame, params)
        bannerOwner.awake(false)
        bannerView = frame
        frame.swift()
        bannerParams = params
        scope.launch { snapshotFlow { Banners.now?.turn }.collect { if (it != null) bannerComes() else bannerGoes() } }
    }

    private fun bannerComes() {
        val view = bannerView ?: return
        bannerRest?.cancel()
        bannerOwner.awake(true)
        bannerParams?.let { params ->
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            // Samsung's is not as wide as a screen that lies on its side either, and what is beside it can be touched.
            params.width = if (lying) (560 * density).toInt() else WindowManager.LayoutParams.MATCH_PARENT
            runCatching { windows.updateViewLayout(view, params) }
        }
        view.visibility = View.VISIBLE
        coverBar(9000L)
        bannerWatch?.cancel()
        samsungTall = 0
        samsungThere = false
        // Jarvis's words come from no app, so nothing of Samsung's comes with them.
        if (Banners.now?.jarvis == null) bannerWatch = scope.launch {
            while (true) {
                delay(110L)
                val place = PanelHands.running?.popUp()
                samsungThere = place != null
                // The first time it may turn out that Samsung's begins higher up. From then on SKUI's does so as well.
                if (place != null && place.top > 30 * density && place.top - density < BannerPlace.top.value * density) {
                    BannerPlace.top = ((place.top - density) / density).dp
                    bannerParams?.let { params ->
                        params.y = (place.top - density).toInt()
                        runCatching { windows.updateViewLayout(view, params) }
                    }
                }
                val top = BannerPlace.top.value * density
                // Never smaller again while it lasts, or it would twitch as Samsung's goes.
                if (place != null) samsungTall = maxOf(samsungTall, (place.bottom - top + 3 * density).toInt())
            }
        }
    }

    private fun bannerGoes() {
        val view = bannerView ?: return
        bannerTakesKeys(false)
        // What it lay over can be touched again at once.
        bannerParams?.let { params ->
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            runCatching { windows.updateViewLayout(view, params) }
        }
        bannerRest?.cancel()
        bannerRest = scope.launch {
            // It needs a moment to leave.
            delay(420L)
            bannerWatch?.cancel()
            view.visibility = View.GONE
            bannerOwner.awake(false)
            coverBar(500L)
        }
    }

    /** The window is as high as the banner, so that everything below it can be touched. */
    private fun bannerRoom(tall: Int) {
        val view = bannerView ?: return
        val params = bannerParams ?: return
        val high = tall + (12 * density).toInt()
        val flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        if (params.height == high && params.flags == flags) return
        params.height = high
        params.flags = flags
        runCatching { windows.updateViewLayout(view, params) }
    }

    /** Only a banner that has been opened up needs the keyboard. */
    private fun bannerTakesKeys(on: Boolean) {
        val view = bannerView ?: return
        val params = bannerParams ?: return
        val flags = if (on) params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv() else params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (flags == params.flags) return
        params.flags = flags
        runCatching { windows.updateViewLayout(view, params) }
    }

    /** SKUI's banner has been sent away, and Samsung's follows it. */
    private fun followUp() {
        val hands = PanelHands.running ?: return
        scope.launch {
            val place = hands.popUp() ?: return@launch
            // By now SKUI's own window lets touches through.
            delay(30L)
            hands.flick(place)
        }
    }

    // ---- Earbuds that connect ----

    private var budsHeard: AudioDeviceCallback? = null
    private var budsView: View? = null
    private var budsParams: WindowManager.LayoutParams? = null
    private var veilView: View? = null
    private var veilParams: WindowManager.LayoutParams? = null
    private var budsOwner: OverlayOwner? = null
    private var budsJob: Job? = null
    private var budsAt = 0L

    private fun hearBuds() {
        val since = SystemClock.uptimeMillis()
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                // Every new listener is told first of what is there already.
                if (SystemClock.uptimeMillis() - since < 1500L) return
                val name = added.firstOrNull { it.isSink && (it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET) }?.productName?.toString() ?: return
                if (BudsCard.takes(this@EdgeService, name)) BudsCard.show(name)
            }
        }
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(callback, null)
        budsHeard = callback
        scope.launch { snapshotFlow { BudsCard.now?.turn }.collect { if (it != null) budsCome(it) } }
    }

    private fun budsRoom(): Int = (pointsOn(resources.configuration.smallestScreenWidthDp, BUDS_ROOM) * density).toInt()

    /** The window for the card is made when the first earbuds connect, and is there only while the card is. */
    private fun budsCome(turn: Int) {
        val call = BudsCard.now ?: return
        val name = call.name
        val view = budsView ?: makeBuds() ?: return
        budsAt = SystemClock.uptimeMillis()
        budsParams?.let { params ->
            val screen = screenSize()
            params.width = minOf(screen.width, (440 * density).toInt())
            params.height = minOf(screen.height, budsRoom())
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            runCatching { windows.updateViewLayout(view, params) }
        }
        budsOwner?.awake(true)
        veilTakes(true)
        veilView?.visibility = View.VISIBLE
        view.visibility = View.VISIBLE
        budsJob?.cancel()
        if (call.level == BudsCard.PREVIEW) return
        budsJob = scope.launch {
            launch {
                // Earbuds tell their charge a moment after they connect, and only to apps that may see devices nearby.
                for (again in 0 until 9) {
                    val level = withContext(Dispatchers.Default) { Earbuds.battery(this@EdgeService, name) }
                    if (level >= 0) {
                        BudsCard.tell(turn, level)
                        break
                    }
                    delay(400L)
                }
            }
            shooSign()
        }
    }

    /** Samsung greets them as well, with a small sign below the camera. It is sent back up, as a finger would do it, and twice at most. */
    private suspend fun shooSign() {
        val hands = PanelHands.running ?: return
        var sent = 0
        repeat(50) {
            delay(130L)
            val (place, from) = hands.greeting() ?: return@repeat
            LauncherState.store.sign = "$from, ${(place.width() / density).roundToInt()} by ${(place.height() / density).roundToInt()}, ${(place.top / density).roundToInt()} from the top"
            if (++sent > 2) return
            // The dark behind the card lies over that sign, and would get the flick itself.
            veilTakes(false)
            delay(70L)
            hands.flick(place)
            delay(260L)
            veilTakes(true)
            delay(340L)
        }
    }

    /** Whether the dark behind the card keeps touches to itself. */
    private fun veilTakes(all: Boolean) {
        val params = veilParams ?: return
        val not = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        params.flags = if (all) params.flags and not.inv() else params.flags or not
        veilView?.let { runCatching { windows.updateViewLayout(it, params) } }
    }

    private fun makeBuds(): View? {
        val owner = OverlayOwner { BudsCard.gone() }
        val frame = FrameLayout(this)
        val params = params(WindowManager.LayoutParams.MATCH_PARENT, budsRoom(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        params.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        // As on an iPhone everything behind the card is dark meanwhile, and a touch there sends the card away.
        val veil = View(this)
        veil.setBackgroundColor(0xFF000000.toInt())
        veil.alpha = 0f
        veil.visibility = View.GONE
        veil.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN && SystemClock.uptimeMillis() - budsAt > 700L) BudsCard.gone()
            true
        }
        frame.host(owner) {
            Feel {
                BudsStage(BudsCard.now, { veil.alpha = BUDS_VEIL * it }) {
                    frame.visibility = View.GONE
                    veil.visibility = View.GONE
                    owner.awake(false)
                }
            }
        }
        frame.visibility = View.GONE
        // First the dark, so that the card lies above it.
        val under = params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        if (runCatching { windows.addView(veil, under) }.isSuccess) {
            veilView = veil
            veilParams = under
        }
        if (runCatching { windows.addView(frame, params) }.isFailure) {
            veilView?.let { runCatching { windows.removeView(it) } }
            veilView = null
            return null
        }
        budsOwner = owner
        budsView = frame
        frame.swift()
        budsParams = params
        return frame
    }

    // ---- An app on its way into the island ----

    private var mouthView: View? = null
    private val mouthOwner = OverlayOwner { }
    private var mouthRest: Job? = null
    private var standing = false
    private var standJob: Job? = null

    /** Whether the island is there to come down for an app. */
    val ready: Boolean get() = mouthView != null && islandView?.visibility == View.VISIBLE

    /** Whether the way of an app into its icon and out of it can be drawn above the phone's own windows, see [Voyage]. */
    val stageReady: Boolean get() = mouthView != null && resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    /** Has the window for that ready, and takes it away when nothing is on its way any more. */
    fun stage(on: Boolean) = openMouth(if (on) 1300L else 34L)

    /** Under the island, as large as the screen, never touched, and only there while an app is being left or is opening. */
    private fun addMouth() {
        val frame = FrameLayout(this)
        val params = params(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        )
        frame.host(mouthOwner) {
            GulpArt(
                IslandGate.taken.takeIf { IslandGate.gulps } ?: 0,
                food = {
                    val id = IslandGate.landing
                    val media = PhoneFeed.media?.takeIf { id == MUSIC }
                    val seen = seen()
                    Mouthful(seen ?: media?.haze, null, real = seen != null)
                },
                // Its window is narrower than the screen, and in the middle of it.
                island = {
                    val shift = (resources.displayMetrics.widthPixels - (islandParams?.width ?: 0)) / 2f
                    islandAt.translate(shift, 0f)
                },
                onDone = { openMouth(60L) }
            )
            Voyage.home?.takeIf { it.above }?.let { LandingArt(it) }
            Voyage.out?.let { OpeningArt(it) }
        }
        frame.visibility = View.GONE
        windows.addView(frame, params)
        mouthOwner.awake(false)
        mouthView = frame
    }

    /** The app in front the last time it was looked at for the colour of its status bar, and when that was. In memory only, and not for long. */
    private var glance: Behind? = null
    private var glancedAt = 0L

    private fun glanced(soft: Behind) {
        glance = soft
        glancedAt = SystemClock.uptimeMillis()
    }

    /** What the window that closes looked like, as a few spots of colour. */
    private fun seen(): ImageBitmap? {
        val last = glance?.takeIf { SystemClock.uptimeMillis() - glancedAt < FRESH } ?: return null
        return runCatching { blurred(Bitmap.createScaledBitmap(last.picture.asAndroidBitmap(), 36, 78, true), 3).asImageBitmap() }.getOrNull()
    }

    /** One more look as the app begins to be left, if its colours may be looked at anyway and the last look was long ago. The phone has enough to draw just then. */
    private fun lastGlance() {
        val hands = PanelHands.running ?: return
        if (LauncherState.prefs.appBar != 2 || veiled || glance != null && SystemClock.uptimeMillis() - glancedAt < FRESH) return
        scope.launch {
            val shot = hands.picture() ?: return@launch
            withContext(Dispatchers.Default) { runCatching { behindOf(shot) }.getOrNull() }?.let { glanced(it) }
        }
    }

    private fun openMouth(rest: Long) {
        val view = mouthView ?: return
        mouthOwner.awake(true)
        view.visibility = View.VISIBLE
        mouthRest?.cancel()
        mouthRest = scope.launch {
            delay(rest)
            view.visibility = View.GONE
            mouthOwner.awake(false)
        }
    }

    /** Home is let through under the closing window, and at first cannot be seen. The island over the app stays for that long, or there would be none. */
    private fun standIn() {
        if (standing || islandView?.visibility != View.VISIBLE) return
        standing = true
        IslandRoom.standsIn = true
        islandOpen.value = false
        if (IslandGate.taken > 0 && IslandGate.landing != null) openMouth(900L)
        standJob?.cancel()
        standJob = scope.launch {
            withTimeoutOrNull(720L) { snapshotFlow { IslandRoom.standsIn }.first { !it } }
            // Home's own comes back first, and in the same place, so nobody sees the change.
            IslandRoom.standsIn = false
            glance = null
            delay(34L)
            standing = false
            refresh()
        }
    }

    // ---- The status bar ----

    /** Shows SKUI's bar over Samsung's, once it is known what the app looks like there. */
    private fun refreshBar(room: Boolean) {
        val way = LauncherState.prefs.appBar
        val paper = Front.paper
        val on = room && (way == 1 || way == CLEAR || (way == 2 && (PanelHands.running != null || paper != null)))
        barClear = way == CLEAR
        if (on && way >= 2 && paper != null) {
            barJob?.cancel()
            barJob = null
            papered = true
            showBar(IntArray(2) { paper })
            return
        }
        if (papered) {
            papered = false
            barColours = null
        }
        if (!on) {
            barJob?.cancel()
            barJob = null
            barColours = null
        } else if (way == 1) {
            barColours = black
        } else if (barColours == null || barColours === black) {
            barColours = null
            val known = BarMemory.of(this, onward ?: IslandGate.inFront, night)
            val first = known ?: hoped
            hoped = null
            calm = 0
            if (way == CLEAR) {
                // Only the signs stand there, so nothing has to wait for the app. If it has never been open, the phone's own look says whether they are black.
                barColours = first ?: IntArray(2) { if (night) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
                if (known == null) look(340L, 900L, 1900L)
            } else {
                if (first != null) {
                    scope.launch {
                        // As the window of the app arrives. The top of another Home is there at once, because the app shrinks away from it.
                        if (onward == null) delay(130L)
                        if (barColours == null && barJob != null) showBar(first)
                    }
                }
                if (onward != null) look(980L, 1900L) else if (barJob?.isActive != true || known != null) if (known != null) look(720L, 1700L) else look(320L, 900L, 2000L)
            }
        }
        if (on && barColours != null) showBar(barColours!!) else if (!on) hideBar()
    }

    private val night: Boolean get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /** Only the signs, and no colour under them: its owner has hidden Samsung's with QuickStar. */
    private var barClear by mutableStateOf(false)

    /** What an app begins with by its own word, for one that has not been open since SKUI looks. */
    private var hoped: IntArray? = null

    /** SKUI is opening an app itself, and tells what colour that begins with. */
    fun expect(colour: Int) {
        hoped = IntArray(2) { colour }
    }

    /** The colour in the bar is that of a page of SKUI's own. */
    private var papered = false

    /** Home is what comes next. Samsung's own bar shows there for a sixth of a second before it goes, so this one stays that long, with the top of Home on it. */
    private var toHome = false
    private var barHome by mutableStateOf<ImageBitmap?>(null)

    /**
     * The bar has a window of its own, under all the others. It once lay in the one that catches the pulls, which stays, and changes its height just as Home comes
     * back. Now and then the phone went on showing the last picture of that window, and the bar of a white app stayed over Home. This one goes as a whole.
     */
    private fun addBar() {
        val frame = FrameLayout(this)
        frame.host(barOwner) { AppStatusBar(lastColours, barShown, with(LocalDensity.current) { barHeight().toDp() }, barHome, barClear) }
        frame.visibility = View.GONE
        windows.addView(
            frame, params(WindowManager.LayoutParams.MATCH_PARENT, barHeight(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        )
        barOwner.awake(false)
        barFace = frame
    }

    private fun showBar(colours: IntArray) {
        barHome = null
        barColours = colours
        lastColours = colours
        islandDusk = colours.sumOf { brightness(it).toDouble() } / colours.size.coerceAtLeast(1) < NEARLY_BLACK
        barRest?.cancel()
        barOwner.awake(true)
        barFace?.visibility = View.VISIBLE
        barShown = true
    }

    /** Home is in front and at rest. Whatever may have gone wrong on the way there, nothing of an app's bar is left over it after this. */
    fun atHome() {
        if (!Front.any) return
        refresh()
        scope.launch {
            delay(700L)
            if (!Front.any || panel != null) return@launch
            barRest?.cancel()
            barShown = false
            barHome = null
            barFace?.visibility = View.GONE
            barOwner.awake(false)
        }
    }

    private fun hideBar() {
        if (!barShown || barHome != null) return
        barRest?.cancel()
        if (toHome) {
            if (!barClear) barHome = LauncherState.wallpaper else lastColours = black
            barRest = scope.launch {
                delay(430L)
                // Home has the same bar in the same place by now, so this one goes at once.
                barFace?.visibility = View.GONE
                barShown = false
                delay(60L)
                barHome = null
                barOwner.awake(false)
            }
            return
        }
        barShown = false
        barRest = scope.launch {
            delay(140L)
            // Its fade may not have come to an end where the phone had much to do, and would stand still halfway as soon as this window rests. So it is taken away whole.
            barFace?.visibility = View.GONE
            barOwner.awake(false)
        }
    }

    private val black = IntArray(2) { 255 shl 24 }
    /** Kept while the bar fades away. */
    private var lastColours by mutableStateOf(black)

    /** When the app was touched last, and how many looks in a row have found nothing new in it. */
    private var touchedAt = 0L
    private var lookedAt = 0L
    private var calm = 0

    /**
     * A finger has gone down in the app. A tap may lead to a page of another colour, so there is a look soon after it. While somebody scrolls or plays, one touch
     * follows the other, and the phone has a picture to draw for every frame. A look would cost it one or two of them, so there is none until the finger has rested.
     */
    private fun touched() {
        val way = LauncherState.prefs.appBar
        if (way != CLEAR && (barJob == null || way != 2)) return
        val now = SystemClock.uptimeMillis()
        val busy = now - touchedAt < 1500L
        touchedAt = now
        if (!busy) follow()
        when {
            // Here a look decides no more than whether the signs are black or white. Three that find nothing new are enough for this visit.
            way == CLEAR -> if (calm < 3 && !Front.any && barVisible) look(maxOf(800L, lookedAt + 5000L - now))
            !busy && calm < 4 -> look(300L, 1100L)
            !busy -> look(maxOf(450L, lookedAt + 2000L - now))
            else -> look(maxOf(800L, lookedAt + (if (calm < 4) 1200L else 4000L) - now))
        }
    }

    private var followJob: Job? = null

    /**
     * Another app may be on its way after a touch: from Samsung's Home, from a link, from a notification. For a second SKUI watches the numbers of the windows that are
     * there, which costs the apps nothing. With a new one it asks once whose it is, and the bar takes that app's colour as it comes, not when it has been looked at.
     */
    private fun follow() {
        if (followJob?.isActive == true) return
        val hands = PanelHands.running ?: return
        followJob = scope.launch {
            val before = hands.appWindows()
            repeat(12) {
                delay(80L)
                if (leaving || Front.any) return@launch
                if (hands.appWindows().none { it !in before }) return@repeat
                val app = hands.frontApp()
                if (app == null || app == packageName || app == IslandGate.inFront || leaving || Front.any) return@launch
                IslandGate.inFront = app
                barColours = null
                return@launch refresh()
            }
        }
    }

    /** The Home app of this phone, if that is not SKUI. */
    private fun anotherHome(): String? = runCatching {
        packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }.getOrNull()?.takeIf { it != packageName }

    /** Where the way Home leads, while it is under way and that is not SKUI's own. */
    private var onward: String? = null

    /** Looks at the app a few times from now, as whatever has been touched comes to rest. */
    private fun look(vararg after: Long) {
        barJob?.cancel()
        barJob = scope.launch {
            var gone = 0L
            for (moment in after) {
                delay(moment - gone)
                gone = moment
                sample()
            }
            // Something may also change by itself, such as the picture of the next song. Each look costs a picture of the whole screen, so an app that stays the same
            // is looked at less and less often, and not at all by itself while the phone saves power.
            if (LauncherState.prefs.appBar == CLEAR) return@launch
            var rest = 9000L
            while (true) {
                delay(rest)
                if (getSystemService(PowerManager::class.java).isPowerSaveMode) continue
                rest = if (sample()) 9000L else (rest * 2).coerceAtMost(72_000L)
            }
        }
    }

    /** An open island hangs over the place that is looked at. */
    private val islandLarge: Boolean get() = islandOpen.value || islandCount.intValue == 3

    /**
     * Something of SKUI's own lies over the app. The dark behind the earbuds' card covers the bar as well, so a colour taken now would be darkened twice, and the volume
     * is as wide as the screen and black.
     */
    private val veiled: Boolean get() = veilView?.visibility == View.VISIBLE || loudView?.visibility == View.VISIBLE

    /** Looks once, and says whether the app has another colour there than before. */
    private suspend fun sample(): Boolean {
        val hands = PanelHands.running ?: return false
        // Not through SKUI's own panel, and not while the screen is on its way to something else.
        if (panel != null || leaving || islandLarge || veiled || !getSystemService(PowerManager::class.java).isInteractive) return false
        val app = IslandGate.inFront
        lookedAt = SystemClock.uptimeMillis()
        val shot = hands.picture() ?: return false
        val bar = barHeight()
        val here = density
        val wide = islandAt.width
        val (found, soft) = withContext(Dispatchers.Default) { runCatching { coloursOf(shot, bar, here, wide) }.getOrNull() } ?: return false
        // It may have come while the picture was made.
        if (veiled) return false
        // Android gives no second picture right after one, so a panel that is pulled down in the next moment takes this.
        recent = soft
        glanced(soft)
        scope.launch {
            delay(430L)
            if (recent === soft) recent = null
        }
        if (panel != null || leaving || islandLarge || Front.any || LauncherState.prefs.appBar !in 2..CLEAR || !barVisible) return false
        // The way Home begins with a touch as well. By the time of the look the app may have shrunk already, and Home stands at the top. So a colour counts as that of
        // the app only when the app is still there a second later.
        settling?.cancel()
        if (app != null && app == IslandGate.inFront) settling = scope.launch {
            delay(1100L)
            if (app == IslandGate.inFront && !leaving && !Front.any) BarMemory.keep(this@EdgeService, app, night, found)
        }
        val same = sameColours(barColours, found)
        calm = if (same) calm + 1 else 0
        if (!same) showBar(found) else if (!barShown) showBar(barColours!!)
        return !same
    }

    private fun touchable(view: View?, params: WindowManager.LayoutParams?, on: Boolean) {
        if (view == null || params == null) return
        val before = params.flags
        val off = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        params.flags = if (on) before and off.inv() else before or off
        if (params.flags != before) runCatching { windows.updateViewLayout(view, params) }
    }

    // ---- The strip along the top that catches the pull ----

    private var downX = 0f
    private var downY = 0f
    private var pulling = false
    private var forSiri = false
    private var tracker: VelocityTracker? = null
    private var passOn: ((MotionEvent) -> Unit)? = null
    /** A touch at the top of Home that may become a pull. If it does not, Home gets it after all, from [first] on. */
    private var atHome = false
    private var first: MotionEvent? = null

    private fun toHome(event: MotionEvent) {
        val home = passOn ?: return
        // The strip lies along the top left corner, so positions are the same in both windows.
        val copy = MotionEvent.obtain(event)
        home(copy)
        copy.recycle()
    }

    private fun giveBack() {
        atHome = false
        passOn = Front.touches
        first?.let {
            toHome(it)
            it.recycle()
        }
        first = null
        home = null
        forget()
    }

    /**
     * Samsung's status bar slides in over Home whenever a finger comes from the very top, and no app can prevent that. What is drawn above it hides it, so the panels
     * come in the window of SKUI Panels then. Home itself still draws those that are pulled down from lower on the screen.
     */
    private fun startsAtHome(event: MotionEvent): Boolean {
        val wide = resources.displayMetrics.widthPixels
        val off = abs(event.rawX - wide / 2f)
        val siri = LauncherState.prefs.siriPull && off < 58 * density
        val island = LauncherState.prefs.showIsland && off < maxOf(58 * density, IslandRoom.bounds.width / 2f + 4 * density)
        return Front.touches != null && LauncherState.prefs.edgePanels && !siri && !island && HomeFace.free?.invoke() == true
    }

    /** One touch along the top edge, wherever it was caught. */
    private fun pull(event: MotionEvent) {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            atHome = startsAtHome(event)
            passOn = if (atHome) null else Front.touches
            first?.recycle()
            first = if (atHome) MotionEvent.obtain(event) else null
        }
        if (passOn != null) return toHome(event)
        val slop = 8 * density
        val wide = resources.displayMetrics.widthPixels
        fun travel() = if (panel == EdgePanel.Notices) screenHeight().toFloat() else minOf(300 * density, screenHeight() * 0.7f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                pulling = false
                forSiri = LauncherState.prefs.siriPull && abs(downX - wide / 2f) < 58 * density
                tracker?.recycle()
                tracker = VelocityTracker.obtain()
                // The panel needs to know what it will lie over, and the finger still has a little way to go.
                if (atHome) scope.launch { home = HomeFace.whole?.invoke() } else if (downX > wide / 2f && !forSiri) lookBehind()
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = event.rawY - downY
                if (forSiri && dy > slop && dy > abs(event.rawX - downX)) {
                    // One pull calls Siri once.
                    forSiri = false
                    downY = Float.MAX_VALUE
                    openSiri(typed = true)
                } else if (atHome && !pulling && (abs(event.rawX - downX) > slop || dy < -slop)) {
                    // Sideways it turns the page.
                    giveBack()
                    return toHome(event)
                } else if (!pulling && dy > slop && dy > abs(event.rawX - downX)) {
                    pulling = true
                    overHome = atHome
                    arrive(if (downX > wide / 2) EdgePanel.Controls else EdgePanel.Notices)
                    downY = event.rawY
                }
                if (pulling) {
                    val pulled = (event.rawY - downY) / travel()
                    scope.launch {
                        progress.snapTo(pulled.coerceIn(0f, 1f))
                        tug.snapTo(tugFor(pulled))
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (pulling) {
                tracker?.computeCurrentVelocity(1000)
                val speed = tracker?.yVelocity ?: 0f
                // If Android takes the touch away in the middle of a pull, it counts just the same.
                settle(pullOpens((event.rawY - downY) / density, speed / density), speed / travel())
                pulling = false
            } else if (atHome) {
                giveBack()
                toHome(event)
            } else if (panel == null) {
                forget()
            }
        }
        tracker?.addMovement(event)
    }

    private fun screenHeight(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) windows.currentWindowMetrics.bounds.height() else resources.displayMetrics.heightPixels

    @SuppressLint("ClickableViewAccessibility")
    private fun addStrip() {
        val view = object : FrameLayout(this) {
            override fun onInterceptTouchEvent(event: MotionEvent) = true
        }
        view.setOnTouchListener { _, event ->
            // A touch anywhere else says no more than that there was one. The app may look different after it.
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                touched()
            } else {
                pull(event)
            }
            true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Hidden system bars mean a video, a game, a player, or SKUI's own Home Screen.
            view.setOnApplyWindowInsetsListener { _, insets ->
                val told = insets.isVisible(WindowInsets.Type.statusBars())
                // "Hidden" is only believed once this phone has shown it can also say "visible".
                barSeen = barSeen || told
                val visible = told || !barSeen
                // Something small lies over Home, such as the tools for a screenshot, and Samsung's bar is back for as long as that has the focus.
                if (told && barSeen && panel == null) coverBar(6000L) else if (!told && coverView?.visibility == View.VISIBLE) uncoverBar()
                if (visible != barVisible) {
                    barVisible = visible
                    view.post { refresh() }
                }
                insets
            }
        }
        val params = params(
            WindowManager.LayoutParams.MATCH_PARENT, barHeight(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        )
        windows.addView(view, params)
        strip = view
        stripParams = params
    }

    // ---- The panels ----

    /** A full-screen window kept ready but hidden, so the first pull does not wait for it to be built. */
    private fun addPanel() {
        val frame = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
                if (event.action == KeyEvent.ACTION_UP) panelOwner.onBackPressedDispatcher.onBackPressed()
                return true
            }
        }
        // Anything that opens a screen also puts the panel away, or it would cover that screen.
        val inside = object : ContextWrapper(this) {
            override fun startActivity(intent: Intent) {
                super.startActivity(intent)
                close()
            }

            override fun startActivity(intent: Intent, options: Bundle?) {
                super.startActivity(intent, options)
                close()
            }
        }
        frame.host(panelOwner) {
            CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides panelOwner, LocalContext provides inside) { Feel { Panels() } }
        }
        frame.visibility = View.GONE
        val params = params(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        }
        windows.addView(frame, params)
        panelOwner.awake(false)
        panelView = frame
        frame.swift()
        panelParams = params
    }

    private fun FrameLayout.host(owner: OverlayOwner, content: @Composable () -> Unit): View {
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        val face = ComposeView(context).apply { setContent { Lettered(content) } }
        addView(face)
        return face
    }

    /** Takes the picture that Control Center softens behind its glass. */
    private fun lookBehind() {
        behindJob?.cancel()
        looked = false
        behindJob = scope.launch {
            val found = recent ?: withTimeoutOrNull(480L) {
                val shot = PanelHands.running?.picture() ?: return@withTimeoutOrNull null
                withContext(Dispatchers.Default) { runCatching { behindOf(shot) }.getOrNull() }
            }
            behind = found
            blind = found == null && !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && windows.isCrossWindowBlurEnabled)
            tardy = found == null
            looked = true
            if (found != null) return@launch
            // The phone was too slow for that. The panel is there now, so this time only the app itself is asked for.
            val late = withTimeoutOrNull(1600L) {
                val shot = PanelHands.running?.appPicture() ?: return@withTimeoutOrNull null
                withContext(Dispatchers.Default) { runCatching { behindOf(shot) }.getOrNull() }
            }
            if (late != null && panel == EdgePanel.Controls) behind = late
        }
    }

    private fun forget() {
        behindJob?.cancel()
        behindJob = null
        behind = null
    }

    private fun arrive(which: EdgePanel) {
        if (!pulling) overHome = Front.any
        if (overHome) {
            forget()
            blind = false
            tardy = false
            looked = true
            HomeFace.cover(true)
            // The focus goes to this window for as long as it is open, and with it the word on whether Android's own bar may be seen.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && LauncherState.prefs.iosStatusBar) panelView?.windowInsetsController?.hide(WindowInsets.Type.statusBars())
            standJob?.cancel()
            standing = LauncherState.prefs.islandEverywhere
            IslandRoom.standsIn = standing
        } else if (which == EdgePanel.Notices) forget() else if (behindJob == null) lookBehind()
        // Whatever Samsung has open is not to be seen or found again underneath.
        val hands = PanelHands.running
        if (hands != null && !hands.busy && SystemClock.uptimeMillis() - shutAt > 900L) scope.launch { if (hands.shadeOpen()) shutSamsung() }
        underneath = null
        if (which == EdgePanel.Controls && !overHome && hands != null) scope.launch {
            val app = hands.frontApp()
            underneath = LauncherState.apps.firstOrNull { it.packageName == app && it.packageName != packageName }
        }
        sleepJob?.cancel()
        built = built + which
        panel = which
        islandOpen.value = false
        panelOwner.awake(true)
        panelView?.visibility = View.VISIBLE
        if (overHome) refresh()
    }

    private fun settle(open: Boolean, velocity: Float = 0f) {
        panelOpen = open
        passTouches(!open)
        scope.launch {
            val quick = panel == EdgePanel.Controls
            progress.animateTo(if (open) 1f else 0f, if (open) (if (quick) Motion.appear() else Motion.arrive()) else if (quick) Motion.vanish() else Motion.leave(), velocity)
            if (!panelOpen) hide()
        }
        scope.launch { tug.animateTo(0f, Motion.recoil()) }
    }

    private fun passTouches(on: Boolean) {
        val view = panelView ?: return
        val params = panelParams ?: return
        // Taking focus lets Back close the panel.
        val flag = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        params.flags = if (on) params.flags or flag else params.flags and flag.inv()
        // The last of the closing spring is too small to see, so the app below already gets the touches.
        val through = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        params.flags = if (on) params.flags or through else params.flags and through.inv()
        runCatching { windows.updateViewLayout(view, params) }
    }

    /** Android's own power menu, which apps cannot open by themselves. */
    fun showPowerMenu() {
        runCatching { performGlobalAction(GLOBAL_ACTION_POWER_DIALOG) }
    }

    /** One of Android's own actions, once whatever is on the screen has had [wait] to leave. */
    fun actAfter(action: Int, wait: Long) {
        scope.launch {
            delay(wait)
            if (action == GLOBAL_ACTION_TAKE_SCREENSHOT) {
                IslandRoom.stepOut()
                delay(60L)
            }
            runCatching { performGlobalAction(action) }
        }
    }

    private fun hide() {
        panel = null
        forget()
        panelView?.visibility = View.GONE
        sleep()
        if (!overHome) return
        overHome = false
        home = null
        HomeFace.cover(false)
        // Until Android has put its own bar away again.
        coverBar(600L)
        IslandRoom.standsIn = false
        standJob?.cancel()
        standJob = scope.launch {
            delay(34L)
            standing = false
            refresh()
        }
    }

    private fun close(now: Boolean = false) {
        if (panel == null) return
        settle(false)
        if (now) {
            scope.launch { progress.snapTo(0f) }
            hide()
        }
    }

    /** Away in a tenth of a second, without the spring. */
    private fun leave() {
        if (panel == null) return
        panelOpen = false
        passTouches(true)
        scope.launch {
            progress.animateTo(0f, tween(100, easing = LinearEasing))
            if (!panelOpen) hide()
        }
    }

    /** While SKUI works in one of Android's own windows, Back has to reach that one, and not the panel above it. */
    fun standAside(aside: Boolean) {
        val view = panelView ?: return
        val params = panelParams ?: return
        if (panel == null || !panelOpen) return
        val flag = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        params.flags = if (aside) params.flags or flag else params.flags and flag.inv()
        runCatching { windows.updateViewLayout(view, params) }
    }

    /** Blurs the app behind, in steps, since each change is a trip to the system. */
    private fun frost(amount: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val view = panelView ?: return
        val params = panelParams ?: return
        // The curtain of Notification Center covers everything, and SKUI's own picture is soft already.
        val wanted = if (behind != null || overHome || panel == EdgePanel.Notices) 0 else (amount.coerceIn(0f, 1f) * 6f).roundToInt() * (6 * density).toInt()
        if (wanted == blur) return
        blur = wanted
        params.setBlurBehindRadius(wanted)
        runCatching { windows.updateViewLayout(view, params) }
    }

    @Composable
    private fun Panels() {
        val topInset = rememberTopInset()
        val list = rememberLazyListState()
        var tall by remember { mutableIntStateOf(1) }
        val pull = 300 * density
        val shot = behind
        // How dark the screen gets behind Control Center: as much as the app needs, and without a picture enough to read by.
        val whole = home.takeIf { overHome }
        val dim = animateFloatAsState(if (overHome) Ios.panelDim else if (shot != null) dimFor(shot.light) else if (blind) 0.9f else 0.42f, tween(160), label = "dim")
        val there = animateFloatAsState(if (looked) 1f else 0f, tween(90), label = "there")
        val came = animateFloatAsState(if (shot != null) 1f else 0f, if (tardy) tween(240) else snap(), label = "came")
        Box(Modifier.fillMaxSize().onSizeChanged { tall = it.height.coerceAtLeast(1) }) {
            // The top of Home without its status bar, in place of the real one, over which Android's own slides in with every pull from up there.
            if (whole != null && LauncherState.prefs.iosStatusBar) {
                Canvas(Modifier.fillMaxSize()) { clipRect(bottom = topInset.toPx()) { fillWith(whole, 1f) } }
                if (panel == EdgePanel.Controls) Box(Modifier.graphicsLayer { alpha = (1f - 2f * progress.value).coerceIn(0f, 1f) }) {
                    IosStatusBar(topInset, onNotifications = { }, onControls = { })
                }
            }
            val controls = panel == EdgePanel.Controls
            val notices = panel == EdgePanel.Notices
            if (controls || EdgePanel.Controls in built) CompositionLocalProvider(
                LocalGlassPresence provides arrived, LocalGlassModule provides true, LocalMist provides mist, LocalPanelGround provides ground, LocalInUse provides controlling
            ) {
                Box(Modifier.fillMaxSize().placedWhen(controlling)) {
                    if (!controls) Unit else if (whole != null) AppFog(whole, mist, { progress.value }, { (progress.value * 4f).coerceIn(0f, 1f) })
                    else if (shot != null) AppFog(shot.picture, mist, { progress.value }, { minOf(there.value, came.value, (progress.value * 4f).coerceIn(0f, 1f)) })
                    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = (dim.value * progress.value * there.value).coerceIn(0f, 1f)) })
                    Box(
                        Modifier.fillMaxSize().graphicsLayer { alpha = there.value }.controlsArrival({ progress.value }, { tug.value })
                    ) {
                        ControlCenter(
                            apps = LauncherState.apps, topInset = topInset, visible = controls,
                            onLaunchApp = {
                                close()
                                startApp(it)
                            },
                            onClose = { close() },
                            onDrag = { amount ->
                                scope.launch { progress.snapTo((progress.value + amount / pull).coerceIn(0f, 1f)) }
                            },
                            onRelease = { speed -> settle(progress.value + speed / pull * 0.2f > 0.72f, speed / pull) },
                            tug = { tug.value }, front = underneath
                        )
                    }
                }
            }
            if (notices || EdgePanel.Notices in built) CompositionLocalProvider(LocalInUse provides noticing) { Box(Modifier.fillMaxSize().placedWhen(noticing)) {
                NoticeCurtain(
                    arrived, notices, list, topInset,
                    onOpen = { notice ->
                        close()
                        PhoneFeed.open(this@EdgeService, notice)
                    },
                    onCamera = {
                        close()
                        open(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                    },
                    Modifier.liftable(
                        canLift = { !list.canScrollForward },
                        onStart = { },
                        onLift = { dy -> scope.launch { progress.snapTo((1f + dy / tall).coerceIn(0f, 1f)) } },
                        onRelease = { speed -> settle(progress.value + speed / tall * 0.2f > 0.8f, speed / tall) }
                    ),
                    scene = if (whole == null) null else { { fillWith(whole, 1f) } },
                    bare = 0.9f
                )
            } }
            // Control Center has a status line of its own.
            if (panel == EdgePanel.Notices && !lying) {
                val under by remember { derivedStateOf { progress.value > 0.5f } }
                Box(Modifier.graphicsLayer { alpha = if (overHome) 1f else progress.value.coerceIn(0f, 1f) }) {
                    IosStatusBar(
                        topInset, onNotifications = { close() }, onControls = { close() }, lead = if (overHome && !under) StatusLead.Time else StatusLead.Network, grabber = under || !overHome
                    )
                }
            }
            // Where nothing else draws the island over Home's.
            if (overHome && LauncherState.prefs.showIsland && !LauncherState.prefs.islandEverywhere) RestingIsland(Modifier.align(Alignment.TopCenter))
        }
    }

    // ---- The island ----

    private fun addIsland() {
        val frame = object : FrameLayout(this) {
            private var beside = false

            // Its window is wider than what is in it. What is touched beside the island is the status bar, and can be pulled down.
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) return super.dispatchTouchEvent(event)
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    val edge = 7 * density
                    beside = LauncherState.prefs.edgePanels && islandAt.width > 0f && !islandAt.inflate(edge).contains(Offset(event.x, event.y))
                    if (beside) islandOpen.value = false
                }
                if (!beside) return super.dispatchTouchEvent(event)
                pull(event)
                return true
            }
        }
        val params = params(
            (250 * density).toInt(), barHeight() + (8 * density).toInt(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        )
        // Touching anything else folds the open island away.
        frame.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) islandOpen.value = false
            false
        }
        frame.host(islandOwner) {
            CompositionLocalProvider(LocalGlassPlain provides true, LocalOnBackPressedDispatcherOwner provides islandOwner) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    DynamicIsland(
                        Modifier.padding(top = rememberIslandTop()).onGloballyPositioned { islandAt = it.boundsInRoot() }, islandOpen, overApps = true, dusk = islandDusk,
                        onActive = {
                            islandActive = it > 0
                            islandCount.intValue = it
                            refresh()
                        }
                    )
                }
            }
        }
        windows.addView(frame, params)
        islandView = frame
        islandParams = params
        scope.launch {
            // The window is only large while the island is, so it never blocks touches to the app below.
            snapshotFlow { islandOpen.value to islandCount.intValue }.collectLatest { (open, count) ->
                // At rest it keeps to whatever pace the app below has.
                frame.swift(open)
                // Shrinks only after the island has, and never cuts off the bubble beside it.
                val card = count == 3
                if (!open && !card) delay(if (count == 2) 40L else 620L)
                // Empty, but with something to swipe back into it, it takes no more room than itself.
                params.width = ((if (open || card) 404 else if (count == 4) 132 else 250) * density).toInt()
                params.height = if (open) (336 * density).toInt() else if (card) (118 * density).toInt() else barHeight() + (8 * density).toInt()
                runCatching { windows.updateViewLayout(frame, params) }
            }
        }
    }
}
