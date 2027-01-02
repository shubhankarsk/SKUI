package com.example.glasslauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** The phone's volume can change under any slider: by the buttons on its side, by an app, or on a pair of earbuds. */
internal object LoudPhone {
    /** Goes up with every change, whoever made it. */
    var turn by mutableIntStateOf(0)
        private set

    fun changed() {
        turn++
    }

    /** What Android sends around then. Its name is not among the published ones, but has been the same since the first versions. */
    const val CHANGED = "android.media.VOLUME_CHANGED_ACTION"
}

/** Listens for the phone's volume for as long as this is there. */
@Composable
internal fun HearVolume() {
    val context = LocalContext.current
    DisposableEffect(context) {
        val ear = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = LoudPhone.changed()
        }
        val wanted = IntentFilter(LoudPhone.CHANGED)
        runCatching { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) context.registerReceiver(ear, wanted, Context.RECEIVER_NOT_EXPORTED) else context.registerReceiver(ear, wanted) }
        onDispose { runCatching { context.unregisterReceiver(ear) } }
    }
}

/**
 * Keeps [level] where the phone's own volume is, which has [most] steps and is at [told] now. A finger on the slider is finer than those steps, and the phone answers
 * it late, so nothing is moved until the slider has been left alone for a moment since [touched].
 */
@Composable
internal fun FollowVolume(active: Boolean, level: MutableState<Float>, touched: MutableLongState, most: Int, told: () -> Int) {
    LaunchedEffect(active) {
        if (active) snapshotFlow { LoudPhone.turn to touched.longValue }.collectLatest { (_, at) ->
            val rest = if (at == 0L) 0L else at + 350L - SystemClock.uptimeMillis()
            if (rest > 0L) delay(rest)
            val step = told()
            if ((level.value * most).roundToInt() != step) animate(level.value, step.toFloat() / most, animationSpec = iosFloat(0.24f, 1f)) { now, _ -> level.value = now }
        }
    }
}
