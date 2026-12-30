package com.example.glasslauncher

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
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
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** SKUI's own screens that are in front. They draw their own island and panels, so the overlays step back. */
object Front {
    private val screens = HashSet<Any>()
    var changed: (() -> Unit)? = null
    val any: Boolean get() = screens.isNotEmpty()

    /** Takes over touches at the top of the screen while SKUI's Home Screen is in front. */
    var touches: ((MotionEvent) -> Unit)? = null

    fun set(screen: Any, inFront: Boolean) {
        if (inFront) screens.add(screen) else screens.remove(screen)
        changed?.invoke()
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
 * Puts SKUI's quick panel, Notification Center and Dynamic Island in front of Samsung's in every app.
 * Only an accessibility service may draw above the status bar. This one is only told when Bixby
 * opens, and cannot read the screen: beyond that it sees touches on its own windows.
 */
class EdgeService : AccessibilityService() {

    companion object {
        var running by mutableStateOf<EdgeService?>(null)
            private set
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
    private var panelOpen by mutableStateOf(false)
    private val progress = Animatable(0f)
    private val tug = Animatable(0f)
    private var blur = 0

    private var islandView: View? = null
    private var islandParams: WindowManager.LayoutParams? = null
    private val islandOwner = OverlayOwner { }
    private val islandOpen = mutableStateOf(false)
    private var islandActive = false
    private val islandCount = mutableIntStateOf(0)

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                close(now = true)
                SiriState.end()
                LockScreen.show(this@EdgeService)
            } else if (intent.action == Intent.ACTION_SCREEN_ON) {
                LockScreen.showAgain(this@EdgeService)
            }
            refresh()
        }
    }

    /** Android announces the Home and Recents gestures this way. */
    private val homePressed = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Whatever comes next, it is not that app any more.
            IslandGate.inFront = null
            SiriState.end()
            close()
        }
    }

    /**
     * Only Bixby's windows are reported here, so the island can show Siri when a voice or the side key wakes it. When Siri has
     * Bixby answer, the service that can read it takes care of everything.
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !Bixby.atWork(event.className)) return
        if (LauncherState.prefs.siriBrain == 1 && PanelHands.running != null) return
        val came = SiriState.heard(this)
        if (!came || !LauncherState.prefs.siriTakesOver || SiriHost.atHome?.shown == true) return
        // Bixby gives way when another window opens. Siri is there at once and listens as soon as Bixby lets go of the microphone.
        SiriState.end()
        openSiri(apart = true)
    }

    override fun onInterrupt() = Unit

    override fun onServiceConnected() {
        LauncherState.init(this)
        windows = getSystemService(WindowManager::class.java)
        running = this
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        })
        runCatching { registerReceiver(homePressed, IntentFilter("android.intent.action.CLOSE_SYSTEM_DIALOGS")) }
        Front.changed = {
            if (Front.any) close()
            refresh()
        }
        runCatching { addStrip() }
        runCatching { addPanel() }
        runCatching { addIsland() }
        scope.launch { snapshotFlow { LauncherState.prefs }.collect { refresh() } }
        scope.launch { snapshotFlow { progress.value }.collect { frost(it) } }
        refresh()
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
        listOf(strip, panelView, islandView).forEach { view -> if (view != null) runCatching { windows.removeView(view) } }
        strip = null
        panelView = null
        islandView = null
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

    /** Steps back in SKUI's own screens, full-screen video and games, sideways, and behind the real lock. */
    private fun refresh() {
        if (running == null) return
        val upright = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val clear = barVisible && upright && !locked && !Front.any
        // Over SKUI's own Home the strip only passes touches on, which keeps a second pull from reaching Samsung's panel.
        val onHome = Front.touches != null && upright && !locked && LauncherState.prefs.iosStatusBar
        touchable(strip, stripParams, onHome || (clear && LauncherState.prefs.edgePanels))
        val showIsland = clear && LauncherState.prefs.islandEverywhere && LauncherState.prefs.showIsland
        islandView?.let {
            it.visibility = if (showIsland) View.VISIBLE else View.GONE
            islandOwner.awake(showIsland)
        }
        touchable(islandView, islandParams, showIsland && islandActive)
    }

    private fun touchable(view: View?, params: WindowManager.LayoutParams?, on: Boolean) {
        if (view == null || params == null) return
        val before = params.flags
        val off = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        params.flags = if (on) before and off.inv() else before or off
        if (params.flags != before) runCatching { windows.updateViewLayout(view, params) }
    }

    // ---- The strip along the top that catches the pull ----

    @SuppressLint("ClickableViewAccessibility")
    private fun addStrip() {
        val view = View(this)
        val slop = 8 * density
        var downX = 0f
        var downY = 0f
        var pulling = false
        var forSiri = false
        var tracker: VelocityTracker? = null
        var passOn: ((MotionEvent) -> Unit)? = null
        view.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) passOn = Front.touches
            passOn?.let { home ->
                // The strip lies along the top left corner, so positions are the same in both windows.
                val copy = MotionEvent.obtain(event)
                home(copy)
                copy.recycle()
                return@setOnTouchListener true
            }
            val wide = resources.displayMetrics.widthPixels
            fun travel() = if (panel == EdgePanel.Notices) resources.displayMetrics.heightPixels.toFloat() else 300 * density
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    pulling = false
                    forSiri = LauncherState.prefs.siriPull && abs(downX - wide / 2f) < 58 * density
                    tracker?.recycle()
                    tracker = VelocityTracker.obtain()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - downY
                    if (forSiri && dy > slop && dy > abs(event.rawX - downX)) {
                        // One pull calls Siri once.
                        forSiri = false
                        downY = Float.MAX_VALUE
                        openSiri(typed = true)
                    } else if (!pulling && dy > slop && dy > abs(event.rawX - downX)) {
                        pulling = true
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
                    val speed = (tracker?.yVelocity ?: 0f) / travel()
                    settle((event.rawY - downY) / travel() + speed * 0.2f > 0.3f, speed)
                    pulling = false
                }
            }
            tracker?.addMovement(event)
            true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Hidden system bars mean a video, a game, or SKUI's own Home Screen.
            view.setOnApplyWindowInsetsListener { _, insets ->
                val told = insets.isVisible(WindowInsets.Type.statusBars())
                // "Hidden" is only believed once this phone has shown it can also say "visible".
                barSeen = barSeen || told
                val visible = told || !barSeen
                if (visible != barVisible) {
                    barVisible = visible
                    view.post { refresh() }
                }
                insets
            }
        }
        val params = params(WindowManager.LayoutParams.MATCH_PARENT, barHeight(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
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
            CompositionLocalProvider(
                LocalOnBackPressedDispatcherOwner provides panelOwner, LocalGlassPlain provides true, LocalContext provides inside
            ) { Feel { Panels() } }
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
        panelParams = params
    }

    private fun FrameLayout.host(owner: OverlayOwner, content: @Composable () -> Unit) {
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        addView(ComposeView(context).apply { setContent(content) })
    }

    private fun arrive(which: EdgePanel) {
        panel = which
        islandOpen.value = false
        panelOwner.awake(true)
        panelView?.visibility = View.VISIBLE
    }

    private fun settle(open: Boolean, velocity: Float = 0f) {
        panelOpen = open
        // Taking focus lets Back close the panel.
        val view = panelView
        val params = panelParams
        if (view != null && params != null) {
            val flag = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            params.flags = if (open) params.flags and flag.inv() else params.flags or flag
            // The last of the closing spring is too small to see, so the app below already gets the touches.
            val through = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            params.flags = if (open) params.flags and through.inv() else params.flags or through
            runCatching { windows.updateViewLayout(view, params) }
        }
        scope.launch {
            progress.animateTo(if (open) 1f else 0f, if (open) Motion.arrive() else Motion.leave(), velocity)
            if (!panelOpen) hide()
        }
        scope.launch { tug.animateTo(0f, Motion.recoil()) }
    }

    /** Android's own power menu, which apps cannot open by themselves. */
    fun showPowerMenu() {
        runCatching { performGlobalAction(GLOBAL_ACTION_POWER_DIALOG) }
    }

    /** One of Android's own actions, once whatever is on the screen has had [wait] to leave. */
    fun actAfter(action: Int, wait: Long) {
        scope.launch {
            delay(wait)
            runCatching { performGlobalAction(action) }
        }
    }

    private fun hide() {
        panel = null
        panelView?.visibility = View.GONE
        panelOwner.awake(false)
    }

    private fun close(now: Boolean = false) {
        if (panel == null) return
        settle(false)
        if (now) {
            scope.launch { progress.snapTo(0f) }
            hide()
        }
    }

    /** Blurs the app behind, in steps, since each change is a trip to the system. */
    private fun frost(amount: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val view = panelView ?: return
        val params = panelParams ?: return
        val wanted = (amount.coerceIn(0f, 1f) * 6f).roundToInt() * (6 * density).toInt()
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
        Box(
            Modifier.fillMaxSize().onSizeChanged { tall = it.height.coerceAtLeast(1) }.drawBehind {
                drawRect(Color.Black.copy(alpha = 0.42f * progress.value.coerceIn(0f, 1f)))
            }
        ) {
            when (panel) {
                EdgePanel.Controls -> CompositionLocalProvider(
                    LocalGlassPresence provides { progress.value }, LocalGlassModule provides true
                ) {
                    Box(
                        Modifier.fillMaxSize().controlsArrival({ progress.value }, { tug.value })
                    ) {
                        ControlCenter(
                            apps = LauncherState.apps, topInset = topInset, visible = true,
                            onLaunchApp = {
                                close()
                                startApp(it)
                            },
                            onClose = { close() },
                            onDrag = { amount ->
                                scope.launch { progress.snapTo((progress.value + amount / pull).coerceIn(0f, 1f)) }
                            },
                            onRelease = { speed -> settle(progress.value + speed / pull * 0.2f > 0.72f, speed / pull) },
                            tug = { tug.value }
                        )
                    }
                }
                EdgePanel.Notices -> Box(
                    Modifier
                        .fillMaxSize()
                        .liftable(
                            canLift = { !list.canScrollForward },
                            onStart = { },
                            onLift = { dy -> scope.launch { progress.snapTo((1f + dy / tall).coerceIn(0f, 1f)) } },
                            onRelease = { speed -> settle(progress.value + speed / tall * 0.2f > 0.8f, speed / tall) }
                        )
                        .offset { IntOffset(0, ((progress.value.coerceAtMost(1f) - 1f) * tall).roundToInt()) }
                        .background(Color.Black.copy(alpha = 0.18f))
                ) {
                    NoticeBoard(
                        topInset = topInset, bottomInset = pt(Ios.CORNER_UP + 50f), locked = false, active = true, state = list,
                        onOpen = { notice ->
                            close()
                            PhoneFeed.open(this@EdgeService, notice)
                        },
                        onAction = { it() }
                    )
                    CornerButtons(Modifier.align(Alignment.BottomCenter)) {
                        close()
                        open(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                    }
                    HomeBar(Modifier.align(Alignment.BottomCenter))
                }
                null -> Unit
            }
            // Control Center has a status line of its own.
            if (panel == EdgePanel.Notices) {
                Box(Modifier.graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }) {
                    IosStatusBar(
                        topInset, onNotifications = { close() }, onControls = { close() }, lead = StatusLead.Network, grabber = true
                    )
                }
            }
        }
    }

    // ---- The island ----

    private fun addIsland() {
        val frame = FrameLayout(this)
        val params = params(
            (250 * density).toInt(), barHeight() + (6 * density).toInt(),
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
                val inset = rememberTopInset()
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    DynamicIsland(
                        Modifier.padding(top = ((inset - 34.dp) / 2).coerceAtLeast(2.dp)), islandOpen, resting = false,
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
                // Shrinks only after the island has, and never cuts off the bubble beside it.
                val card = count == 3
                if (!open && !card) delay(if (count == 2) 40L else 620L)
                // Empty, but with something to swipe back into it, it takes no more room than itself.
                params.width = ((if (open || card) 404 else if (count == 4) 132 else 250) * density).toInt()
                params.height = if (open) (330 * density).toInt() else if (card) (112 * density).toInt() else barHeight() + (6 * density).toInt()
                runCatching { windows.updateViewLayout(frame, params) }
            }
        }
    }
}
