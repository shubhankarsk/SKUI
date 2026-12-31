package com.example.glasslauncher

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Where the icon of an app that has been left is, and how much of it can be seen. Lengths are pixels. */
internal class Perch(val centre: Offset, val wide: Float, val high: Float, val seen: Float)

/**
 * An app that has been left on its way into its icon at [seat]. The window belongs to the phone: One UI shrinks it to a small tile low in the middle of the
 * screen, wherever the icon is, and lets it fade there. So the icon comes up over that tile while it is still shrinking, takes on its place, its size and its
 * speed, and flies on from there, the way iPadOS 27 brings an app home: sideways, up and in size it is on three different springs, so that it goes in an arc,
 * gets a little smaller than it will be, and swells into its place.
 *
 * [led] says that there is such a window. Without one, as after the Home button, the icon comes from the middle of the screen.
 */
internal class Landing(val seat: Rect, private val screen: Size, private val led: Boolean, private val speed: Float = 1f) {

    fun at(ms: Float): Perch {
        val wideNow = along(WIDE, ms) * screen.width
        val highNow = along(HIGH, ms) * screen.height
        val leaves = if (led) LEAVES else 0f
        val seen = if (led) ((ms - 10f) / 26f).coerceIn(0f, 1f) else (ms / 50f).coerceIn(0f, 1f)
        if (led && ms < leaves) return Perch(Offset(screen.width / 2f, along(MIDDLE, ms) * screen.height), wideNow, highNow, seen)
        val t = (ms - leaves) / 1000f * speed
        val from: Offset
        val wide: Float
        val high: Float
        // How fast the tile was going, in ways a second, so that nothing jerks as the springs take over.
        val sink: Float
        val shrinkWide: Float
        val shrinkHigh: Float
        if (led) {
            fun rate(of: FloatArray) = (along(of, leaves + 6f) - along(of, leaves - 6f)) / 0.012f / speed
            from = Offset(screen.width / 2f, along(MIDDLE, leaves) * screen.height)
            wide = along(WIDE, leaves) * screen.width
            high = along(HIGH, leaves) * screen.height
            sink = rate(MIDDLE) * screen.height
            shrinkWide = rate(WIDE) * screen.width
            shrinkHigh = rate(HIGH) * screen.height
        } else {
            from = Offset(screen.width / 2f, screen.height * 0.5f)
            wide = screen.width * 0.46f
            high = screen.width * 0.62f
            sink = 0f
            shrinkWide = -(wide - seat.width) * 12f
            shrinkHigh = -(high - seat.height) * 12f
        }
        fun way(from: Float, to: Float, response: Float, damping: Float, pace: Float): Float {
            val span = from - to
            // A place that is hardly any way off is reached without the speed counting for much.
            val push = if (abs(span) < 1f) 0f else (pace / span).coerceIn(-24f, 24f)
            return to + span * left(t, response, damping, push)
        }
        return Perch(
            Offset(way(from.x, seat.center.x, 0.4f, 0.86f, 0f), way(from.y, seat.center.y, 0.45f, 0.92f, sink)),
            way(wide, seat.width, 0.5f, 0.86f, shrinkWide).coerceAtLeast(seat.width * 0.4f),
            way(high, seat.height, 0.5f, 0.86f, shrinkHigh).coerceAtLeast(seat.height * 0.4f), seen
        )
    }

    /** When it has come to rest. */
    val done: Float get() = (if (led) LEAVES else 0f) + 620f / speed

    companion object {
        /** From here on, in milliseconds after the phone has told Home of its coming, the icon is on its own. */
        const val LEAVES = 31f

        // One UI's window from that moment, measured on a Galaxy S24+: its width in parts of the screen's, its height and its middle in parts of the screen's height.
        private val TIMES = floatArrayOf(0f, 14f, 27f, 40f, 58f, 78f, 95f)
        private val WIDE = floatArrayOf(0.62f, 0.51f, 0.415f, 0.35f, 0.285f, 0.23f, 0.2f)
        private val HIGH = floatArrayOf(0.5f, 0.31f, 0.215f, 0.17f, 0.135f, 0.105f, 0.09f)
        private val MIDDLE = floatArrayOf(0.465f, 0.54f, 0.59f, 0.622f, 0.657f, 0.692f, 0.714f)

        private fun along(values: FloatArray, ms: Float): Float {
            if (ms <= TIMES.first()) return values.first()
            if (ms >= TIMES.last()) return values.last()
            val i = TIMES.indexOfLast { it <= ms }
            val part = (ms - TIMES[i]) / (TIMES[i + 1] - TIMES[i])
            fun slope(at: Int) = if (at == 0 || at == values.lastIndex) 0f else (values[at + 1] - values[at - 1]) / (TIMES[at + 1] - TIMES[at - 1])
            val span = TIMES[i + 1] - TIMES[i]
            val first = if (i == 0) (values[1] - values[0]) / (TIMES[1] - TIMES[0]) else slope(i)
            val p2 = part * part
            val p3 = p2 * part
            return (2 * p3 - 3 * p2 + 1) * values[i] + (p3 - 2 * p2 + part) * span * first + (-2 * p3 + 3 * p2) * values[i + 1] + (p3 - p2) * span * slope(i + 1)
        }
    }
}

/**
 * Apps on their way out of their icons and back into them. Home draws these ways itself as long as nothing else lies over it. While the phone fades Home in under
 * a closing window, or puts the window of a new app over it, only the window of SKUI Panels can be seen, and then the same thing is drawn there.
 */
internal object Voyage {
    /** An app that is landing. [id] is the icon on Home that stays hidden until then, or null if it goes into a folder. */
    class Home(val app: InstalledApp, val id: String?, val landing: Landing, val above: Boolean) {
        val born = SystemClock.uptimeMillis()
    }

    /** An app that is opening. [grown] is how far its card has come, and [asked] when the phone was asked for the app, in uptime milliseconds. */
    class Out(val app: InstalledApp, val from: Rect, val grown: () -> Float) {
        val born = SystemClock.uptimeMillis()
        var asked by mutableStateOf(0L)
    }

    var home by mutableStateOf<Home?>(null)
        private set
    var out by mutableStateOf<Out?>(null)
        private set

    /** The icon that is still on its way. Home leaves its place empty. */
    var away by mutableStateOf<String?>(null)
        private set

    /** Android's own opening takes about this long until nothing moves in it any more, and SKUI's card stays over it for that time. */
    private const val HOLDS = 235f
    private const val CLEARS = 120f

    fun land(app: InstalledApp, id: String?, landing: Landing) {
        out = null
        val stage = EdgeService.running?.takeIf { it.stageReady }
        home = Home(app, id, landing, above = stage != null)
        away = id
        stage?.stage(true)
    }

    fun open(app: InstalledApp, from: Rect, grown: () -> Float): Out? {
        settle()
        val stage = EdgeService.running?.takeIf { it.stageReady } ?: return null
        return Out(app, from, grown).also {
            out = it
            stage.stage(true)
        }
    }

    /** The app is not coming after all, or somebody touches Home, which is not to wait for an icon. */
    fun settle() {
        if (away == null && home == null && out == null) return
        val seen = out != null || home?.above == true
        away = null
        home = null
        out = null
        if (seen) EdgeService.running?.stage(false)
    }

    fun over(trip: Home) {
        if (home !== trip) return
        home = null
        if (trip.above) EdgeService.running?.stage(false)
    }

    fun over(trip: Out) {
        if (out !== trip) return
        out = null
        EdgeService.running?.stage(false)
    }

    /** The real icon takes its place first. The one that flew lies exactly over it for two frames more, so nobody sees the change. */
    fun landed(trip: Home) {
        if (home === trip) away = null
    }

    /** How much of the card over a new app is left, [ms] after the phone was asked for it. */
    fun veil(ms: Float): Float = (1f - (ms - HOLDS) / CLEARS).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

    const val LONGEST = HOLDS + CLEARS
}

/** Draws an app that is landing, on Home itself or above it. */
@Composable
internal fun LandingArt(trip: Voyage.Home) {
    var ms by remember(trip) { mutableFloatStateOf(0f) }
    LaunchedEffect(trip) {
        // Whatever drew this first may have come late, but the window it follows did not wait.
        val behind = (SystemClock.uptimeMillis() - trip.born).coerceIn(0L, 60L)
        val start = withFrameNanos { it }
        do ms = withFrameNanos { it - start } / 1_000_000f + behind while (ms < trip.landing.done)
        Voyage.landed(trip)
        repeat(2) { withFrameNanos { } }
        Voyage.over(trip)
    }
    val filter = coverFilter()
    Canvas(Modifier.fillMaxSize()) {
        val now = trip.landing.at(ms)
        // Into a folder it goes for good.
        val stays = if (trip.id == null) ((trip.landing.done * 0.55f - ms) / 110f).coerceIn(0f, 1f) else 1f
        icon(trip.app, now.centre, now.wide, now.high, now.seen * stays, filter)
    }
}

/** Draws the card of an app that is opening over the window that the phone brings up meanwhile. */
@Composable
internal fun OpeningArt(trip: Voyage.Out) {
    val dark = isSystemInDarkTheme()
    val filter = coverFilter()
    var now by remember(trip) { mutableFloatStateOf(0f) }
    LaunchedEffect(trip) {
        val start = withFrameNanos { it }
        val behind = SystemClock.uptimeMillis() - trip.born
        do {
            now = withFrameNanos { it - start } / 1_000_000f + behind
            val asked = trip.asked
        } while (if (asked == 0L) now < 1200f else now - (asked - trip.born) < Voyage.LONGEST)
        Voyage.over(trip)
    }
    Canvas(Modifier.fillMaxSize()) {
        val ms = now
        val asked = trip.asked
        val left = if (asked == 0L) 1f else Voyage.veil(ms - (asked - trip.born))
        val p = trip.grown()
        // Until then Home has it to itself, and nothing else can be in the way.
        if (left > 0f && p > 0.3f) opening(trip.app, trip.from, p, Splash.of(trip.app, dark), island = false, filter = filter, strength = left)
    }
}

@Composable
internal fun coverFilter(): ColorFilter? {
    val style = LauncherState.prefs.iconStyle
    val tint = LauncherState.prefs.iconTint
    return remember(style, tint) { iconFilter(style, tint) }
}

private fun DrawScope.icon(app: InstalledApp, centre: Offset, wide: Float, high: Float, alpha: Float, filter: ColorFilter?) {
    if (alpha <= 0f) return
    translate(centre.x - wide / 2f, centre.y - high / 2f) {
        scale(wide / app.icon.width, high / app.icon.height, Offset.Zero) { drawImage(app.icon, Offset.Zero, alpha = alpha, colorFilter = filter) }
    }
}

/**
 * The icon as it becomes the app, [p] of the way from [from] to the whole screen. As on iPadOS 27 its picture is stretched to the shape of the card and is gone
 * within the first third, and what is left is the first thing the app itself shows, its [colour].
 */
internal fun DrawScope.opening(app: InstalledApp, from: Rect, p: Float, colour: Color, island: Boolean, filter: ColorFilter?, strength: Float = 1f) {
    fun between(a: Float, b: Float) = a + (b - a) * p
    val left = between(from.left, 0f)
    val top = between(from.top, 0f)
    val wide = between(from.right, size.width) - left
    val high = between(from.bottom, size.height) - top
    // Keeps the round corners of a small card almost until it fills the screen, where the window of the app is about to come up under it.
    val round = if (island) from.height / 2f else from.width * 0.225f
    val corner = (round + (48.dp.toPx() - round) * (p * 4f).coerceAtMost(1f)) * ((0.94f - p) / 0.14f).coerceIn(0f, 1f)
    // Out of the island it comes as black as the island is.
    val paint = if (island) lerp(Color.Black, colour, (p * 1.5f - 0.3f).coerceIn(0f, 1f)) else colour
    drawRoundRect(paint, Offset(left, top), Size(wide, high), CornerRadius(minOf(corner, wide / 2f)), alpha = (p * 14f).coerceIn(0f, 1f) * strength)
    val art = if (island) (p * 5f - 0.4f).coerceIn(0f, 1f) * (1.6f - 2.4f * p).coerceIn(0f, 1f) else (1f - (p - 0.06f) / 0.3f).coerceIn(0f, 1f)
    val side = if (island) from.height * 0.7f + (108.dp.toPx() - from.height * 0.7f) * p else 0f
    icon(app, Offset(left + wide / 2f, top + high / 2f), if (island) side else wide, if (island) side else high, art * art * strength, filter)
}
