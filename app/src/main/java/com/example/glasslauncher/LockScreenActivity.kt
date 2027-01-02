package com.example.glasslauncher

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Puts SKUI's lock screen in front of Samsung's each time the screen goes off. */
object LockScreen {
    /** The cover of what plays fills the screen, until it is tapped again. */
    var largeCover by mutableStateOf(false)

    /** Android only lets an app do this while the screen is off if it may appear over others. */
    fun allowed(context: Context): Boolean = EdgeService.running != null || Settings.canDrawOverlays(context)

    fun show(context: Context) {
        if (!LauncherState.prefs.lockScreen || !allowed(context)) return
        // Holding the phone to the ear during a call also turns the screen off.
        if (context.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) return
        shownAt = SystemClock.uptimeMillis()
        if (used) PhoneFeed.leftAt = System.currentTimeMillis()
        used = false
        LockDesigns.locked()
        open(EdgeService.running ?: context)
    }

    private var shownAt = 0L

    /** Somebody has opened the phone since the screen last went dark. */
    internal var used = true

    /** Some phones drop a screen started while the display is off, so this tries again as it lights up. */
    fun showAgain(context: Context) {
        val guard = context.getSystemService(KeyguardManager::class.java)
        if (!guard.isKeyguardLocked || SystemClock.uptimeMillis() - shownAt < 700L) return
        if (!LauncherState.prefs.lockScreen || !allowed(context) || visible) return
        if (context.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) return
        (EdgeService.running ?: context).open(
            Intent(context, LockScreenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION).putExtra(LATE, "yes")
        )
    }

    internal var visible = false

    /** It is lit and at rest, and how much its photo is darkened then. The cover over Samsung's bar has to look the same. */
    internal var still by mutableStateOf(false)
    internal var shade by mutableFloatStateOf(0f)
    internal const val LATE = "late"

    fun open(context: Context) = context.open(
        Intent(context, LockScreenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
    )
}

/**
 * An iOS-style lock screen drawn over the phone's own. Samsung's lock stays on underneath: swiping up
 * asks Android to unlock, and Android checks the fingerprint, face or PIN itself.
 */
class LockScreenActivity : ComponentActivity() {

    private var wakes by mutableIntStateOf(0)
    /** Counts the times the screen lit up on this one. */
    private var dawns by mutableIntStateOf(0)
    /** Counts the times a fingerprint opened the phone without a swipe. */
    private var opened by mutableIntStateOf(0)
    /** Android knows its owner, and only waits for a swipe. */
    private var known by mutableStateOf(false)
    /** What is under this window shows through it, instead of a photo of its own. */
    private var bare by mutableStateOf(false)
    /** Android has opened the phone. */
    private var freed = false
    private var asked = false
    /** The phone has been opened only for the editor, and this lock screen comes back after it. */
    private var staying = false
    private val guard by lazy { getSystemService(KeyguardManager::class.java) }

    private val unlocked = object : BroadcastReceiver() {
        // A fingerprint can unlock the phone without a swipe.
        override fun onReceive(context: Context, intent: Intent) {
            if (asked || freed || staying || !guard.isDeviceSecure) return
            passThrough()
            opened++
        }
    }

    /** Android tells nobody when it has recognised a face, so this looks. */
    private val watch = object : Runnable {
        override fun run() {
            known = !guard.isDeviceLocked
            window.decorView.postDelayed(this, 200L)
        }
    }
    /** Shows what is there, once Home has had its time, or at once when it is not Home that comes. */
    private val waitNoLonger = object : Runnable {
        var again = true
        override fun run() {
            if (Crossing.homeComes && again) window.decorView.postDelayed(this, 400L) else Crossing.waitNoLonger()
            again = false
        }
    }

    /** The sheet has gone, and this window only waits for Home's icons to stand still. */
    private var gone = false
    private val leaveNow = Runnable { leave() }

    /**
     * Taking this window down is work for the same thread that moves the icons of Home, and so is all that Home takes up again once it is alone. Right behind the
     * sheet that fell into the middle of their flight. There is nothing left to be seen of this window, so it can just as well wait.
     */
    private fun leaveAtRest() {
        gone = true
        val wait = if (bare) Crossing.untilRest() else 0L
        window.decorView.removeCallbacks(leaveNow)
        if (wait == 0L) leave() else window.decorView.postDelayed(leaveNow, wait)
    }

    /** From here on the icons can be tapped. By now the sheet has passed nearly all of them, and they turn round at their smallest, where nobody sees a late picture. */
    private val letThrough = Runnable { if (freed && bare) window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) }

    private fun waitForHome() {
        waitNoLonger.again = true
        window.decorView.removeCallbacks(waitNoLonger)
        window.decorView.postDelayed(waitNoLonger, 170L)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LauncherState.init(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        enableEdgeToEdge()
        window.swift()
        known = !guard.isDeviceLocked
        registerReceiver(unlocked, IntentFilter(Intent.ACTION_USER_PRESENT))
        setContent { Lettered {
            // Back must never open the phone.
            BackHandler { }
            LockFace(
                wakes = wakes, dawns = dawns, opened = opened, known = known, secure = guard.isDeviceSecure, bare = { bare },
                onFree = { after, done, refused -> free(after, done, refused) },
                onLeft = {
                    Crossing.left()
                    waitForHome()
                },
                onStayed = { Crossing.stayed() },
                onGone = { leaveAtRest() },
                onStudio = { studio() },
                onCamera = {
                    val secure = guard.isKeyguardLocked
                    open(Intent(if (secure) MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                }
            )
        } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        cover()
        wakes++
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = VolumeKeys.take(this, event) || super.dispatchKeyEvent(event)

    override fun onStart() {
        super.onStart()
        // One that comes late stands in for a lock screen that is already lit.
        if (intent?.getStringExtra(LockScreen.LATE) == null) dawns++
    }

    override fun onPause() {
        super.onPause()
        window.decorView.removeCallbacks(watch)
        sight.paused(leaves = isFinishing || freed)
        // An app has been opened meanwhile, or the phone laid down.
        if (gone) leave()
    }

    private val sight = InSight(this)

    override fun onStop() {
        super.onStop()
        sight.gone()
        LockScreen.visible = false
    }

    override fun onResume() {
        super.onResume()
        // A fingerprint may have opened the phone while a late start was on its way.
        if (intent?.getStringExtra(LockScreen.LATE) != null && !guard.isKeyguardLocked && !freed && !asked) return leave()
        LockScreen.visible = true
        sight.resumed()
        window.decorView.removeCallbacks(watch)
        watch.run()
        hideBar()
    }

    /**
     * Samsung's own bar must not lie over this one. Asking once is not enough: a screen that is started while the phone is dark has no say over the bar yet, and
     * the phone brings it back with whatever takes the focus. So it is asked again each time this window gets that, and whenever the bar is there after all.
     */
    private fun hideBar() {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.isAppearanceLightStatusBars = false
        bars.hide(WindowInsetsCompat.Type.statusBars())
    }

    private var topAt = -1f
    private var pushedAt = -10_000L

    /** A swipe that begins at the very top makes the phone slide its own bar over this screen for some seconds, dark behind and with a clock of its own. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                topAt = if (event.y < 60f * resources.displayMetrics.density) event.y else -1f
                // Before it comes, SKUI's own is laid over the place, looking just like what is there.
                if (topAt >= 0f) EdgeService.running?.coverTop()
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (topAt >= 0f) {
                val pulled = event.y - topAt > 6f * resources.displayMetrics.density
                if (pulled || event.actionMasked == MotionEvent.ACTION_CANCEL) pushAway()
                if (event.actionMasked != MotionEvent.ACTION_MOVE) topAt = -1f
            }
        }
        return super.dispatchTouchEvent(event)
    }

    /** Asking for the bar and at once taking it back sends the one away that has slid in. */
    private fun pushAway() {
        val now = SystemClock.uptimeMillis()
        if (now - pushedAt < 500L) return
        pushedAt = now
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        window.decorView.postDelayed({
            bars.show(WindowInsetsCompat.Type.statusBars())
            window.decorView.postDelayed({ hideBar() }, 60L)
        }, 90L)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        hideBar()
        // Right after the screen lights up the phone may still be busy with its own lock screen.
        for (wait in longArrayOf(120L, 450L, 1100L)) window.decorView.postDelayed({ if (window.decorView.hasWindowFocus()) hideBar() }, wait)
    }

    override fun onDestroy() {
        LockScreen.visible = false
        Front.set(this, false)
        for (one in listOf(waitNoLonger, leaveNow, letThrough)) window.decorView.removeCallbacks(one)
        if (freed && !isFinishing) Crossing.end()
        unregisterReceiver(unlocked)
        super.onDestroy()
    }

    private fun leave() {
        if (isFinishing) return
        LockScreen.used = true
        // From here on Home is on its own.
        Crossing.end()
        finish()
        // By now the sheet has gone and nothing of this window is left to be seen.
        @Suppress("DEPRECATION")
        overridePendingTransition(0, if (bare) 0 else android.R.anim.fade_out)
    }

    /** Has Android open the phone. Then [done] is called, or [refused]. With something to do [after] it, this goes away at once. */
    private fun free(after: (() -> Unit)?, done: () -> Unit, refused: () -> Unit) {
        fun go() {
            if (after != null) {
                after()
                leave()
            } else {
                passThrough()
                done()
            }
        }
        if (freed || !guard.isKeyguardLocked) return go()
        asked = true
        guard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() {
                asked = false
                go()
            }

            override fun onDismissCancelled() = onDismissError()

            override fun onDismissError() {
                asked = false
                refused()
            }
        })
    }

    /** Opens the editor of lock screens, for which the phone has to be open. This stays under it, and is there again afterwards. */
    private fun studio() {
        if (asked || freed) return
        fun go() {
            staying = true
            Studio.open(this, fromLock = true)
        }
        if (!guard.isKeyguardLocked) return go()
        asked = true
        guard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() {
                asked = false
                go()
            }

            override fun onDismissCancelled() = onDismissError()

            override fun onDismissError() {
                asked = false
            }
        })
    }

    /** Lets Android show what is under this window, which goes on hiding it behind its own photo until that is ready. */
    private fun passThrough() {
        if (freed) return
        freed = true
        LockScreen.used = true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        Crossing.begin {
            bare = true
            window.decorView.postDelayed(letThrough, 340L)
        }
        runCatching { setTranslucent(true) }
        waitForHome()
    }

    /** The phone has been locked again before this was gone. */
    private fun cover() {
        asked = false
        staying = false
        gone = false
        window.decorView.removeCallbacks(leaveNow)
        window.decorView.removeCallbacks(letThrough)
        if (!freed) return
        freed = false
        bare = false
        Crossing.end()
        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) runCatching { setTranslucent(false) }
    }
}

/** How much darker the photo is behind the open list, as measured on an iPhone. */
private const val DUSK = 0.36f

@Composable
internal fun LockFace(
    wakes: Int, dawns: Int, opened: Int, known: Boolean, secure: Boolean, bare: () -> Boolean,
    onFree: (after: (() -> Unit)?, done: () -> Unit, refused: () -> Unit) -> Unit,
    onLeft: () -> Unit, onStayed: () -> Unit, onGone: () -> Unit, onStudio: () -> Unit, onCamera: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val shelf = remember { Shelf() }
    val topInset = rememberTopInset()
    val battery = rememberBattery()
    // How far the sheet has been lifted, as a share of the screen's height.
    val lift = remember { Animatable(0f) }
    // The lock screen's own look, which is gone the moment the phone is open.
    val look = remember { Animatable(1f) }
    var tall by remember { mutableFloatStateOf(1f) }
    // The sheet is on its way out, and no finger can take hold of it any more.
    var gone by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    // Android has been asked while the finger is still on the screen, and the sheet has been let go to leave.
    var early by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val settle = iosFloat(0.38f, 0.86f)
    val latestKnown by rememberUpdatedState(known)

    fun back() {
        asking = false
        leaving = false
        gone = false
        onStayed()
        scope.launch { lift.animateTo(0f, settle) }
        scope.launch { look.animateTo(1f, tween(160)) }
    }

    /** Carries the sheet away, with the speed of the finger in screens a second. */
    fun fly(speed: Float) {
        if (gone) return
        gone = true
        onLeft()
        scope.launch { look.animateTo(0f, tween(50, easing = LinearEasing)) }
        scope.launch {
            lift.animateTo(1f, iosFloat(Unlock.SHEET, Unlock.SHEET_GIVE, LauncherState.prefs.animationSpeed), speed)
            // Android opens the phone in its own time. What is under this is needed before it can go.
            withTimeoutOrNull(3000L) {
                while (gone && !bare() && (asking || Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)) delay(16L)
            }
            if (!gone) return@launch
            if (!asking) return@launch onGone()
            // Android wants a PIN after all. The sheet stands again behind it, and leaves once more when that is done.
            gone = false
            onStayed()
            look.snapTo(1f)
            lift.snapTo(0f)
        }
    }

    fun ask(after: (() -> Unit)?) {
        if (asking) return
        asking = true
        onFree(after, {
            asking = false
            if (leaving) fly(0f)
        }, { back() })
    }
    LaunchedEffect(wakes) {
        asking = false
        early = false
        leaving = false
        gone = false
        look.snapTo(1f)
        lift.snapTo(0f)
    }
    // Whenever the screen lights up the notifications lie low again.
    LaunchedEffect(wakes, dawns) { list.scrollToItem(0) }
    LaunchedEffect(opened) { if (opened > 0) fly(0f) }

    // The screen comes up out of black, the words ahead of the photo.
    val dawn = remember { Animatable(1f) }
    var risen by remember { mutableIntStateOf(0) }
    LaunchedEffect(dawns) {
        if (dawns == 0) return@LaunchedEffect
        dawn.snapTo(0f)
        risen = dawns
        // The first pictures after the dark take the phone longest, for everything in them is new to it. They are spent while nothing is to be seen yet.
        repeat(2) { withFrameNanos { } }
        dawn.animateTo(1f, tween(240, easing = LinearEasing))
    }
    val light = { if (risen != dawns) 0f else dawn.value }

    // The padlock beside the camera turns open once the phone knows its owner, and leaves the island a moment later.
    var padlock by remember { mutableStateOf(if (secure) Padlock.Closed else Padlock.None) }
    var puzzled by remember { mutableIntStateOf(0) }
    LaunchedEffect(known, secure, wakes, dawns) {
        puzzled = 0
        if (secure && !known) {
            padlock = Padlock.Closed
            // Not recognised so far: the island shrugs, and the line under it says what to do.
            delay(1100L)
            puzzled++
        } else if (padlock != Padlock.None) {
            padlock = Padlock.Open
            delay(520L)
            padlock = Padlock.None
        }
    }
    var fresh by remember { mutableStateOf(true) }
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(wakes, dawns) {
        fresh = true
        waited = false
        delay(1100L)
        fresh = false
        delay(1600L)
        waited = true
    }
    val line = when {
        secure && !known && puzzled > 0 -> "Swipe up to unlock"
        fresh && battery.known && battery.charging -> "${battery.level}% Charged"
        else -> null
    }

    // The list of Focuses is open.
    var focusing by remember { mutableStateOf(false) }
    LaunchedEffect(wakes, dawns) {
        focusing = false
        while (true) {
            LockDesigns.heed()
            delay(2000L)
        }
    }
    // The photo darkens behind the notifications once they are on their way up, and takes half a second for that. It is the last thing to clear up again.
    val raised by remember { derivedStateOf { shelf.extra > 0 && shelf.low(list) < 0.62f } }
    val dusk = animateFloatAsState(if (raised) 1f else 0f, tween(520, easing = FastOutSlowInEasing), label = "dusk")
    // With the clock out of sight the time stands beside the island.
    val away by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val haptics = LocalHapticFeedback.current
    val latestStudio by rememberUpdatedState(onStudio)
    val design = LockDesigns.now
    val face = LockDesigns.look
    val glassPhoto = remember(face, design.home) { face?.let { GlassPhoto(it.backdrop, it.frosted, it.light, shade = shadeOf(it, design), soft = it.soft) } }
    CompositionLocalProvider(LocalGlassPhoto provides glassPhoto) { Box(
        Modifier
            .fillMaxSize()
            // As on an iPhone, holding the lock screen opens the gallery of all of them.
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = {
                        if (!gone && lift.value < 0.01f) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            latestStudio()
                        }
                    },
                    onTap = { LockDesigns.tapped() }
                )
            }
            .liftable(
                canLift = { !gone && (shelf.bare || !list.canScrollForward) },
                onStart = { },
                onLift = { dy ->
                    if (!gone) {
                        val up = (-dy / tall).coerceIn(0f, 1f)
                        scope.launch { lift.snapTo(up) }
                        // Where Android needs no more proof it is asked before the finger lets go, so that Home is ready by then.
                        if (up > 0.03f && latestKnown && !early) {
                            early = true
                            ask(null)
                        }
                    }
                },
                onRelease = { speed ->
                    if (gone) return@liftable
                    early = false
                    leaving = lift.value - speed / tall * 0.2f > 0.16f
                    if (leaving) {
                        // A phone that still wants its PIN shows that first, over a sheet that is back in its place.
                        if (latestKnown) fly(-speed / tall) else scope.launch { lift.animateTo(0f, settle, -speed / tall) }
                        ask(null)
                    } else {
                        scope.launch { lift.animateTo(0f, settle, -speed / tall) }
                    }
                }
            )
            .onSizeChanged {
                tall = it.height.toFloat().coerceAtLeast(1f)
                LockDesigns.measured(it.width, it.height)
            }
    ) {
        CoverSheet({ lift.value }, { look.value }, bare) { DUSK * dusk.value }
        if (LauncherState.prefs.circuit) CircuitLayer(
            Modifier.graphicsLayer {
                translationY = -lift.value * size.height
                alpha = light().coerceIn(0f, 1f) * (1f - lift.value * 1.6f).coerceIn(0f, 1f)
            }
        )
        LaunchedEffect(Unit) {
            snapshotFlow { lift.value < 0.002f && look.value > 0.98f && light() > 0.98f && !leaving }.collect { LockScreen.still = it }
        }
        LaunchedEffect(Unit) {
            snapshotFlow {
                val own = LockDesigns.look
                val base = if (own != null && !LockDesigns.sameOnHome) 0f else LauncherState.prefs.wallpaperDim.coerceIn(0f, 0.9f)
                val words = (0.5f * (own?.light ?: LauncherState.light) - 0.08f).coerceIn(0f, 0.4f)
                1f - (1f - base) * (1f - words) * (1f - DUSK * dusk.value)
            }.collect { LockScreen.shade = it }
        }
        DisposableEffect(Unit) { onDispose { LockScreen.still = false } }
        LargeCover(PhoneFeed.playing.takeIf { LauncherState.prefs.lockPlayer }, Modifier.graphicsLayer { translationY = -lift.value * size.height })
        Box(Modifier.fillMaxSize().drawBehind { if (light() < 1f) drawRect(Color.Black.copy(alpha = 1f - light())) })
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                // The words leave with the sheet, over a photo that stays where the Home Screen has it.
                translationY = -lift.value * size.height
                alpha = (light() * 2.2f).coerceIn(0f, 1f)
            }
        ) {
            val low = design.low && design.widgets.isNotEmpty()
            var told by remember(wakes, dawns) { mutableStateOf(false) }
            val number = PhoneFeed.notices.count { !it.secret }
            val counted = LauncherState.prefs.noticeCount && !told
            // Over a cover that fills the screen the glass bends that, and not the photo it hides.
            val haze = PhoneFeed.playing?.takeIf { LockScreen.largeCover && LauncherState.prefs.lockPlayer && it.art != null }?.haze
            val cover = remember(haze) { haze?.asAndroidBitmap()?.let { GlassPhoto(it, it, 0.35f, dim = 0.28f) } }
            CompositionLocalProvider(LocalGlassPhoto provides (cover ?: LocalGlassPhoto.current)) { NoticeBoard(
                topInset = topInset, bottomInset = pt(noticesEnd(low)), locked = true, active = true, state = list,
                onOpen = { notice -> ask { PhoneFeed.open(context, notice) } }, onAction = { ask(it) },
                line = line, clock = { look.value }, shelf = shelf, low = low, counted = counted, onCover = { LockScreen.largeCover = !LockScreen.largeCover }
            ) }
            if (counted && number > 0) {
                val way = pt(30f)
                Text(
                    if (number == 1) "1 Notification" else "$number Notifications", color = Color.White, fontSize = ptText(16f), fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = pt(if (low) 206f else 121f)).graphicsLayer { alpha = (1f - shelf.scrolled(list) / way.toPx()).coerceIn(0f, 1f) * look.value }
                        .clip(CircleShape).clickable(onClickLabel = "Show them") { told = true }.padding(horizontal = pt(14f), vertical = pt(6f))
                )
            }
            val empty = PhoneFeed.connected && PhoneFeed.notices.none { !it.secret }
            if (low) {
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = pt(Ios.WIDGETS_LOW)).graphicsLayer { alpha = look.value }) {
                    WidgetRow(design.widgets, rememberLockFacts(remember(design) { listOf(design) }), Color(clockInk(design.color, design.strength)))
                }
            }
            if (empty && PhoneFeed.playing == null) {
                val shows = pt(44f)
                Text(
                    "No Older Notifications", color = Color.White.copy(alpha = 0.9f), fontSize = ptText(17f),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = pt(if (low) 212f else 127f))
                        .graphicsLayer { alpha = (lift.value * tall / shows.toPx()).coerceIn(0f, 1f) }
                )
            }
            CornerButtons(Modifier.align(Alignment.BottomCenter), { ask(it) }, onCamera)
            FocusChip(Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = look.value }) { if (LauncherState.prefs.lockControls) focusing = true else ask { focusing = true } }
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                val hint = animateFloatAsState(if (waited && (known || !secure)) 0.8f else 0f, tween(300), label = "hint")
                Text("Swipe up to open", color = Color.White, fontSize = ptText(14f), modifier = Modifier.padding(bottom = pt(9f)).graphicsLayer { alpha = hint.value })
                HomeBar()
            }
            IosStatusBar(
                topInset, onNotifications = { }, onControls = { }, lead = if (away) StatusLead.Time else StatusLead.Network, grabber = true, wide = padlock != Padlock.None
            )
        }
        FocusSheet(focusing, { focusing = false }) { page ->
            focusing = false
            ask { page(context) }
        }
        if (LauncherState.prefs.showIsland) {
            DynamicIsland(
                Modifier.align(Alignment.TopCenter).padding(top = rememberIslandTop())
                    .graphicsLayer { alpha = (light() * 2.2f).coerceIn(0f, 1f) },
                locked = true, padlock = padlock, shrug = puzzled
            )
        }
    } }
}
