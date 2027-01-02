package com.example.glasslauncher

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The way between a whole screen and the island. As on an iPhone, an app that is left while it plays, counts down or
 * shows the way does not shrink into its icon but goes up into the island, which then shows what it is doing. The phone
 * itself moves the real window, and nothing else may fly beside it: the island only opens up to meet it, with the
 * app's picture coming up right where the window ends. Tapped there, the app comes back out of the island.
 */
object IslandGate {
    /** The activity whose app is about to land. The island keeps it back for one frame, to begin from how it looked over the app. */
    var coming by mutableStateOf<String?>(null)
        private set

    /** The activity that is landing right now. It comes in quicker than any other, together with the window. */
    var landing by mutableStateOf<String?>(null)
        private set

    /** Goes up with each app taken in. */
    var taken by mutableIntStateOf(0)
        private set

    private var since = 0L

    /**
     * The app that was opened from Home and is in front, as far as SKUI can know. On an iPhone an app's own activity is not in the
     * island while the app is on the screen, because it is there to be seen already.
     */
    var inFront by mutableStateOf<String?>(null)

    /** Set by the Home Screen: opens the app of that package out of the island by the given way. False if it cannot. */
    var release: ((String, () -> Unit) -> Boolean)? = null

    /** What the app is doing that the island can show, as the island's own name for it, or null. */
    fun activityOf(packageName: String): String? {
        val prefs = LauncherState.prefs
        if (!prefs.showIsland || !prefs.islandTakesApps) return null
        PhoneFeed.playing?.let { if (it.packageName == packageName && it.playing && shows(LiveKind.Music)) return MUSIC }
        val now = System.currentTimeMillis()
        return PhoneFeed.notices.firstOrNull { it.packageName == packageName && it.live != null && !it.live.over(now) && shows(it.live.kind) }?.key
    }

    /** Whether Settings lets the island show this kind of activity. */
    fun shows(kind: LiveKind): Boolean = LauncherState.prefs.islandHides and (1 shl kind.ordinal) == 0

    /** What the island over the apps shows at the moment. */
    var showing: String? = null

    /** The island comes down for the app that is closing, instead of only waiting for it. */
    var gulps = false
        private set

    /** Lets activity [id] in, whose app is closing. */
    fun take(id: String) {
        gulps = EdgeService.running?.ready == true
        // Already there to be seen, it stays where it is, and the app goes in behind it.
        coming = id.takeUnless { gulps && showing == id }
        landing = id
        since = SystemClock.uptimeMillis()
        taken++
    }

    /** Whether activity [id] is still kept back. Home may never have come up to let it in, so this does not last. */
    fun holds(id: String): Boolean = coming == id && SystemClock.uptimeMillis() < since + 900L

    fun through(id: String) {
        if (coming == id) coming = null
    }

    /** The app in front is being left, or the open apps are being looked at. What it does stays out of the island until it has gone in, as on an iPhone. */
    fun leaving(scope: CoroutineScope) {
        val was = inFront ?: return
        if (activityOf(was) == null) {
            inFront = null
            return
        }
        scope.launch {
            delay(900L)
            if (inFront == was) inFront = null
        }
    }

    fun landed(id: String) {
        if (landing == id) landing = null
    }
}

/** From 0, as a window touches the island, to 1, when it is in. */
internal class Swallow {
    val progress = Animatable(1f)

    /** How much larger the island is for a moment, with its mouth full. */
    val bulge: Float
        get() {
            val p = progress.value
            return if (p <= 0f || p >= 1f) 0f else sin(p * PI.toFloat())
        }
}

/** Meets every app that is let in, on the Home Screen and over the apps, and tells which activity to bring to the front. */
@Composable
internal fun rememberSwallow(meets: Boolean, onFront: (String) -> Unit): Swallow {
    val swallow = remember { Swallow() }
    val seen = remember { intArrayOf(IslandGate.taken) }
    LaunchedEffect(IslandGate.taken) {
        if (!meets || seen[0] == IslandGate.taken) return@LaunchedEffect
        seen[0] = IslandGate.taken
        val id = IslandGate.landing ?: return@LaunchedEffect
        try {
            onFront(id)
            if (IslandGate.gulps) {
                // Empty until the app is in. Only then does it widen for what the app is doing, as an iPhone's does.
                delay(Gulp.DOWN)
                IslandGate.through(id)
            } else {
                withFrameNanos { }
                IslandGate.through(id)
                // The window needs about an eighth of a second from when Home is first seen until it is as small as the island.
                delay(80L)
            }
            swallow.progress.snapTo(0f)
            swallow.progress.animateTo(1f, tween(300, easing = LinearEasing))
        } finally {
            IslandGate.through(id)
            IslandGate.landed(id)
        }
    }
    return swallow
}
