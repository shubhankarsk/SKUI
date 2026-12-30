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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The way between a whole screen and the island. As on an iPhone, an app that is left while it plays, counts down or
 * shows the way does not shrink into its icon: its window is drawn up into the island, which swallows it and then
 * shows what it is doing. Tapped there, the app comes back out of the island.
 */
object IslandGate {
    /** The activity whose app is still on its way in. The island keeps it back until the window is through. */
    var coming by mutableStateOf<String?>(null)
        private set

    /** Goes up with each app taken in. */
    var taken by mutableIntStateOf(0)
        private set

    /** When the window reaches the island, on the clock that runs from the phone's start. */
    var arrives = 0L
        private set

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
        PhoneFeed.media?.let { if (it.packageName == packageName && it.playing && shows(LiveKind.Music)) return MUSIC }
        val now = System.currentTimeMillis()
        return PhoneFeed.notices.firstOrNull { it.packageName == packageName && it.live != null && !it.live.over(now) && shows(it.live.kind) }?.key
    }

    /** Whether Settings lets the island show this kind of activity. */
    fun shows(kind: LiveKind): Boolean = LauncherState.prefs.islandHides and (1 shl kind.ordinal) == 0

    /** Lets activity [id] in, whose window reaches the island [after] that many milliseconds. */
    fun take(id: String, after: Long) {
        coming = id
        arrives = SystemClock.uptimeMillis() + after
        taken++
    }

    /** Whether activity [id] is still on its way. A window that never arrived holds nothing back for long. */
    fun holds(id: String): Boolean = coming == id && SystemClock.uptimeMillis() < arrives + 900L

    fun through(id: String?) {
        if (coming == id) coming = null
    }
}

/** From 0, as a window touches the island, to 1, when nothing of it is left to see. */
internal class Swallow {
    val progress = Animatable(1f)

    /** How much larger the island is for a moment, with its mouth full. */
    val bulge: Float
        get() {
            val p = progress.value
            return if (p <= 0f || p >= 1f) 0f else sin(p * PI.toFloat())
        }
}

/** Plays the swallowing for every app that is let in, on the Home Screen only, and tells which activity to bring to the front. */
@Composable
internal fun rememberSwallow(home: Boolean, onFront: (String) -> Unit): Swallow {
    val swallow = remember { Swallow() }
    val seen = remember { intArrayOf(IslandGate.taken) }
    LaunchedEffect(IslandGate.taken) {
        if (!home || seen[0] == IslandGate.taken) return@LaunchedEffect
        seen[0] = IslandGate.taken
        val id = IslandGate.coming ?: return@LaunchedEffect
        try {
            onFront(id)
            delay((IslandGate.arrives - SystemClock.uptimeMillis()).coerceIn(0L, 600L))
            launch {
                swallow.progress.snapTo(0f)
                swallow.progress.animateTo(1f, tween(300, easing = LinearEasing))
            }
            // What the app is doing grows out of the island while the last of the window goes in.
            delay(120L)
        } finally {
            IslandGate.through(id)
        }
    }
    return swallow
}

/**
 * The last of a window on its way up: a black funnel under the island, narrow where it goes in and wide below, that
 * is drawn up and gone in a fifth of a second.
 */
internal fun DrawScope.funnel(progress: Float) {
    if (progress <= 0f || progress >= 0.8f) return
    val p = progress / 0.8f
    val left = (1f - p) * (1f - p)
    val length = 74.dp.toPx() * left
    if (length < 1f) return
    val top = size.height * 0.55f
    val bottom = size.height + length
    val middle = size.width / 2f
    val neck = minOf(size.width * 0.36f, 52.dp.toPx())
    val foot = neck * (0.62f + 0.75f * left)
    val shape = Path().apply {
        moveTo(middle - neck, top)
        cubicTo(middle - neck, size.height + length * 0.15f, middle - foot, size.height + length * 0.35f, middle - foot, bottom - foot * 0.35f)
        cubicTo(middle - foot, bottom - foot * 0.1f, middle - foot * 0.6f, bottom, middle, bottom)
        cubicTo(middle + foot * 0.6f, bottom, middle + foot, bottom - foot * 0.1f, middle + foot, bottom - foot * 0.35f)
        cubicTo(middle + foot, size.height + length * 0.35f, middle + neck, size.height + length * 0.15f, middle + neck, top)
        close()
    }
    drawPath(
        shape,
        Brush.verticalGradient(
            listOf(Color.Black, Color.Black.copy(alpha = 0.92f), Color.Black.copy(alpha = 0.35f * left)), top, bottom.coerceAtLeast(top + 1f)
        )
    )
    drawCircle(Color.Black.copy(alpha = 0.25f * left), foot * 0.5f, Offset(middle, size.height))
}
