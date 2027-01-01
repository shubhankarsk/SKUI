package com.example.glasslauncher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.first

/** Whether a panel that is kept ready is open. What is in it has nothing to do while it is not. */
internal val LocalInUse = staticCompositionLocalOf<() -> Boolean> { { true } }

/**
 * Whether anybody can see this. Android stops the animations of a screen that another app covers, but not its timers: behind every app Home went on asking the phone for its
 * network every few seconds, counting the seconds of its clocks and looking for earbuds, and with many apps open there was all the less left for the one in front.
 */
@Composable
internal fun rememberSeen(): () -> Boolean {
    val owner = LocalLifecycleOwner.current
    val used = LocalInUse.current
    val sight = remember(owner, used) { Sight(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED), used) }
    DisposableEffect(owner, sight) {
        val watcher = LifecycleEventObserver { _, _ -> sight.shown = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        owner.lifecycle.addObserver(watcher)
        onDispose { owner.lifecycle.removeObserver(watcher) }
    }
    return sight.seen
}

private class Sight(shown: Boolean, used: () -> Boolean) {
    var shown by mutableStateOf(shown)
    val seen: () -> Boolean = { this.shown && used() }
}

/** Goes on at once if this can be seen, and else when it can be again. */
internal suspend fun (() -> Boolean).awaited() {
    val seen = this
    if (!seen()) snapshotFlow { seen() }.first { it }
}
