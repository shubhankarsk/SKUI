package com.example.glasslauncher

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Bixby has heard its phrase, and SKUI's Siri is to answer.
 *
 * Bixby's window lies above every app. A window that opens under it is held back by Android for five seconds, and if somebody takes the microphone away from it, it complains. Its owner
 * recorded both on 1 January 2027. So Bixby goes first, with Android's Back, and only while it is certain that Bixby is what hears it. Meanwhile a picture of what was there before
 * lies over its bar, and on Home Siri is there from the first moment.
 */
internal class Takeover(private val service: AccessibilityService, private val scope: CoroutineScope) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val owner = OverlayOwner { }
    private var job: Job? = null
    private var frame: FrameLayout? = null
    private var picture by mutableStateOf<ImageBitmap?>(null)
    private var lifted by mutableStateOf(false)

    fun begin() {
        if (job?.isActive != true) job = scope.launch { take() }
    }

    private suspend fun take() = coroutineScope {
        val home = SiriHost.beneath
        val hands = PanelHands.running
        // Where nobody can tell whether Back would reach Bixby or the app under it, a window has to do.
        if (service.getSystemService(KeyguardManager::class.java).isKeyguardLocked || home == null && hands == null) return@coroutineScope service.openSiri(apart = true)
        val gone = CompletableDeferred<Unit>()
        try {
            if (home != null && !(home.shown && (home.phase == SiriPhase.Listening || home.phase == SiriPhase.Thinking))) home.begin(after = { gone.await() })
            val veil = launch { veil(home, hands) }
            val shut = shut(home, hands)
            gone.complete(Unit)
            // Its last windows, as it leaves, are not a new call.
            SiriState.passed()
            if (home == null) service.openSiri(apart = true)
            if (shut) delay(240L)
            veil.cancel()
            lifted = true
            delay(200L)
        } finally {
            gone.complete(Unit)
            withContext(NonCancellable) { lower() }
        }
    }

    /** Whether Bixby is what hears Back now. Home knows that it does not hear it itself. */
    private suspend fun hears(home: SiriHost?, hands: PanelHands?): Boolean = home?.focused == false || home == null && hands?.bixby()?.hears == true

    private suspend fun there(home: SiriHost?, hands: PanelHands?): Boolean = if (home != null) !home.focused else hands?.bixby()?.there == true

    private suspend fun shut(home: SiriHost?, hands: PanelHands?): Boolean {
        // The call comes a moment before its window does.
        withTimeoutOrNull(700L) { while (!hears(home, hands)) delay(20L) } ?: return home != null && shutByHome(hands)
        repeat(3) {
            if (!hears(home, hands)) return true
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            if (withTimeoutOrNull(450L) { while (there(home, hands)) delay(20L) } != null) return true
        }
        return false
    }

    /** If Bixby takes no keys at all, it goes when Home is pressed. On Home that changes nothing else, and anywhere else it would leave the app. */
    private suspend fun shutByHome(hands: PanelHands?): Boolean {
        if (hands?.bixby()?.there != true) return false
        pressedAt = SystemClock.uptimeMillis()
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        return withTimeoutOrNull(600L) { while (hands.bixby().there) delay(20L) } != null
    }

    /** Lays what was there before over the lowest part of the screen, where Bixby has its bar. Without a picture of it there is nothing to lay. */
    private suspend fun veil(home: SiriHost?, hands: PanelHands?) {
        val seen: ImageBitmap = (if (home != null) HomeFace.whole?.invoke() else hands?.underBixby()?.asImageBitmap()) ?: return
        picture = seen
        lifted = false
        val view = FrameLayout(service)
        view.setViewTreeLifecycleOwner(owner)
        view.setViewTreeSavedStateRegistryOwner(owner)
        view.addView(ComposeView(service).apply {
            setContent {
                val shown by animateFloatAsState(if (lifted) 0f else 1f, tween(160), label = "veil")
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        alpha = shown
                    }.drawBehind {
                        val image = picture ?: return@drawBehind
                        fun part(from: Float, to: Float, strong: Float) {
                            val a = (image.height * from).roundToInt()
                            val b = (image.height * to).roundToInt()
                            val top = (size.height * from).roundToInt()
                            drawImage(image, IntOffset(0, a), IntSize(image.width, b - a), IntOffset(0, top), IntSize(size.width.roundToInt(), (size.height * to).roundToInt() - top), alpha = strong)
                        }
                        // Bixby makes the rest a little darker, so there must be no edge.
                        for (i in 0 until STEPS) part(TOP + SOFT * i / STEPS, TOP + SOFT * (i + 1) / STEPS, (i + 1f) / (STEPS + 1))
                        part(TOP + SOFT, 1f, 1f)
                    }
                )
            }
        })
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = 0
        }
        if (runCatching { windows.addView(view, params) }.isSuccess) frame = view
    }

    private fun lower() {
        frame?.let { old -> runCatching { windows.removeView(old) } }
        frame = null
        picture = null
    }

    fun end() {
        job?.cancel()
        lower()
        owner.end()
    }

    companion object {
        /** Bixby's bar and its messages lie below this part of the screen. */
        private const val TOP = 0.74f
        private const val SOFT = 0.08f
        private const val STEPS = 24
        private var pressedAt = -10_000L

        /** The Home button was not pressed by anybody just now, but to send Bixby away. */
        val pressesHome: Boolean get() = SystemClock.uptimeMillis() - pressedAt < 900L
    }
}
