package com.example.glasslauncher

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

/** What a finger feels. All of them are light: an iPhone answers with the shortest of taps, and never while nothing is held. */
internal enum class Tap {
    /** Held long enough. */
    Hold,

    /** One step of something that goes in steps: a size, a mark, a place in the grid. */
    Step,

    /** A page has come into its place. */
    Page,

    /** Something that was carried has been put down. */
    Drop, On, Off,

    /** A slider has come to its end. */
    End
}

/**
 * Plays them on the phone's own motor, by the names Android has for them, so that they are as strong as its owner set them in the phone's settings. The newer
 * and softer ones came with Android 14. Before that the nearest older one stands in.
 */
internal class Taps(private val view: View?) : HapticFeedback {
    private var last = 0L

    fun play(tap: Tap) {
        if (view == null || !LauncherState.prefs.haptics) return
        // Two at once are one stronger one, which none of them is meant to be.
        val now = SystemClock.uptimeMillis()
        if (now - last < 18L) return
        last = now
        val new = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val some = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        view.performHapticFeedback(
            when (tap) {
                Tap.Hold -> HapticFeedbackConstants.LONG_PRESS
                Tap.Step -> if (new) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
                Tap.Page -> if (new) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
                Tap.Drop -> if (some) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.VIRTUAL_KEY
                Tap.On -> if (new) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.VIRTUAL_KEY
                Tap.Off -> if (new) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
                Tap.End -> if (some) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.VIRTUAL_KEY
            }
        )
    }

    /** For everything that asks in Compose's own way, which knows only two of them. */
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = play(if (hapticFeedbackType == HapticFeedbackType.LongPress) Tap.Hold else Tap.Step)
}

internal val LocalTaps = staticCompositionLocalOf { Taps(null) }

/** Taps once as [level], from 0 to 1, comes to either end under a finger, and not again before it has left that end. */
@Composable
internal fun TapAtEnds(held: () -> Boolean, level: () -> Float) {
    val taps = LocalTaps.current
    val on by rememberUpdatedState(held)
    val now by rememberUpdatedState(level)
    LaunchedEffect(Unit) {
        snapshotFlow { now().let { if (it <= 0f) -1 else if (it >= 1f) 1 else 0 } }.distinctUntilChanged().drop(1).collect { if (it != 0 && on()) taps.play(Tap.End) }
    }
}
