package com.example.glasslauncher

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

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
internal class Landing(val seat: Rect, private val screen: Size, private val led: Boolean, private val speed: Float = 1f, private val late: Float = 0f) {

    fun at(since: Float): Perch {
        // Until the window is that small there is nothing to be seen of it.
        val ms = (since - late).coerceAtLeast(0f)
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
    val done: Float get() = late + (if (led) LEAVES else 0f) + 620f / speed

    companion object {
        /** From here on, in milliseconds after the phone has told Home of its coming, the icon is on its own. */
        const val LEAVES = 31f

        /** Home may also just be there again, without having been asked for a place. Then the window is this much behind, as measured on the same phone. */
        const val UNTOLD = 55f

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
    /**
     * An app that is landing. [id] is the icon on Home that stays hidden until then, or null if it goes into a folder. One that has no icon on the page in view
     * has no [landing] either, and simply dissolves into Home. [shot] is Home as it was, where there is such a picture. [listed] is one whose icon stands in the App Library.
     */
    class Home(val app: InstalledApp?, val id: String?, val landing: Landing?, val above: Boolean, val shot: HomePicture.Shot?, val listed: Boolean = false) {
        val born = SystemClock.uptimeMillis()
        val done: Float get() = landing?.done ?: DISSOLVES
    }

    /** An app that is opening. [grown] is how far its card has come, and [asked] when the phone was asked for the app, in uptime milliseconds. */
    class Out(val app: InstalledApp, val from: Rect, val island: Boolean, val art: ImageBitmap?, val grown: () -> Float) {
        val born = SystemClock.uptimeMillis()
        var asked by mutableStateOf(0L)
        /** When its own window was seen, and whether that can be told at all. */
        var there by mutableStateOf(0L)
        var watched = false

        /** How much of the card is left. It goes once the app's own window stands under it, which takes longer for one that has to start first. */
        fun veil(now: Long): Float {
            if (asked == 0L) return 1f
            val since = (now - asked).toFloat()
            val from = when {
                !watched -> HOLDS
                there != 0L -> maxOf(HOLDS, there - asked + SETTLES)
                else -> if (seenBefore) PATIENT else WARY
            }
            return 1f - soft((since - from) / CLEARS)
        }
    }

    /** Whether this phone has ever told of the window of an app that was opened. Until then nothing waits for that very long. */
    var seenBefore = false
        private set

    fun arrived(trip: Out) {
        if (trip.there != 0L) return
        trip.there = SystemClock.uptimeMillis()
        seenBefore = true
        Gauge.arrived()
    }

    var home by mutableStateOf<Home?>(null)
        private set
    var out by mutableStateOf<Out?>(null)
        private set

    /** The icon that is still on its way. Home leaves its place empty. */
    var away by mutableStateOf<String?>(null)
        private set

    /** Android's own opening takes about this long until nothing moves in it any more, and SKUI's card stays over it for that time. */
    private const val HOLDS = 215f
    private const val CLEARS = 115f
    /** From the moment the phone tells of a window until it is all there. */
    private const val SETTLES = 45f
    /** The longest that the icon waits for an app that starts slowly, and the same on a phone that may never tell. */
    private const val PATIENT = 1100f
    private const val WARY = 420f
    private const val DISSOLVES = 520f

    fun land(app: InstalledApp?, id: String?, landing: Landing?, listed: Boolean = false) {
        out = null
        val stage = EdgeService.running?.takeIf { it.stageReady }
        val shot = HomePicture.shot?.takeIf { it.fits }
        // Without a picture of Home, or a window to show it in, there is nothing to dissolve into.
        if (landing == null && (stage == null || shot == null)) return
        home = Home(app, id, landing, above = stage != null, shot = shot, listed = listed)
        away = id ?: if (listed) LISTED else null
        stage?.stage(true)
    }

    fun open(app: InstalledApp, from: Rect, island: Boolean, art: ImageBitmap?, grown: () -> Float): Out? {
        settle()
        val stage = EdgeService.running?.takeIf { it.stageReady } ?: return null
        return Out(app, from, island, art, grown).also {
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

    const val LONGEST = PATIENT + CLEARS

    /** Stands in [away] for an icon that is none of Home's grid, see [Spots]. */
    const val LISTED = "listed"
}

/** Draws an app that is landing, on Home itself or above it. */
@Composable
internal fun LandingArt(trip: Voyage.Home) {
    var ms by remember(trip) { mutableFloatStateOf(0f) }
    LaunchedEffect(trip) {
        // Whatever drew this first may have come late, but the window it follows did not wait.
        val behind = (SystemClock.uptimeMillis() - trip.born).coerceIn(0L, 60L)
        val start = withFrameNanos { it }
        do ms = withFrameNanos { it - start } / 1_000_000f + behind while (ms < trip.done)
        Voyage.landed(trip)
        repeat(2) { withFrameNanos { } }
        Voyage.over(trip)
    }
    val filter = coverFilter()
    val landing = trip.landing
    trip.shot?.takeIf { trip.above }?.let { shot ->
        HomeArt(shot, landing?.seat.takeIf { trip.id != null }, comes = if (landing == null) 130f else 85f, leaves = if (landing == null) 330f else 420f) { ms }
    }
    if (landing == null || trip.app == null) return
    Canvas(Modifier.fillMaxSize()) {
        val now = landing.at(ms)
        // Into a folder it goes for good.
        val stays = if (trip.id == null && !trip.listed) ((landing.done * 0.55f - ms) / 110f).coerceIn(0f, 1f) else 1f
        icon(trip.app, now.centre, now.wide, now.high, now.seen * stays, filter)
    }
}

/** Draws the card of an app that is opening over the window that the phone brings up meanwhile. */
@Composable
internal fun OpeningArt(trip: Voyage.Out) {
    val dark = isSystemInDarkTheme()
    val filter = coverFilter()
    var now by remember(trip) { mutableLongStateOf(trip.born) }
    LaunchedEffect(trip) {
        do {
            withFrameNanos { }
            now = SystemClock.uptimeMillis()
            val asked = trip.asked
        } while (if (asked == 0L) now - trip.born < 1200L else trip.veil(now) > 0f && now - asked < Voyage.LONGEST)
        Voyage.over(trip)
    }
    LaunchedEffect(trip) {
        val hands = PanelHands.running ?: return@LaunchedEffect
        val before = hands.appWindows()
        if (before.isEmpty()) return@LaunchedEffect
        trip.watched = true
        snapshotFlow { trip.asked }.first { it != 0L }
        while (true) {
            delay(32L)
            if (hands.appWindows().any { it !in before }) return@LaunchedEffect Voyage.arrived(trip)
        }
    }
    val frosted = LauncherState.frosted
    val frost = remember(frosted) { frosted?.asImageBitmap() }
    // It fades as one picture, or what lies under each part of it would shine through.
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = trip.veil(now) }) {
        val p = trip.grown()
        // Until then Home has it to itself, and nothing else can be in the way.
        if (trip.veil(now) <= 0f || p <= 0.3f) return@Canvas
        if (frost != null && p < 0.985f) ring(frost, soft((p - 0.5f) / 0.22f))
        opening(trip.app, trip.from, p, Splash.of(trip.app, dark), trip.island, filter, trip.art)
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

/** How large the icon stands in the middle of a card that fills the screen, and a cover that came out of the island, in dp. */
private const val ICON_IN_CARD = 88f
private const val COVER_IN_CARD = 148f

private val coverPath = Path()

/**
 * The icon as it becomes the app, [p] of the way from [from] to the whole screen. The card goes on in the colour that the icon has at its edge, and turns into
 * [colour], the first thing the app itself will show. The icon stays in the middle of it until the app is there. On an iPad the app's own picture takes its
 * place at once, which Android has no way to give, and a card with nothing on it looks broken.
 *
 * An app that comes out of the [island] starts as black as that is, and brings along what stood there: [art], the cover of its music, if there is one.
 */
internal fun DrawScope.opening(app: InstalledApp, from: Rect, p: Float, colour: Color, island: Boolean, filter: ColorFilter?, art: ImageBitmap? = null) {
    fun between(a: Float, b: Float) = a + (b - a) * p
    // A little larger than the screen, so that the slow end of the spring and the round corners lie outside it, and nothing under them shows.
    val beyond = 0.04f
    val left = between(from.left, -beyond * size.width)
    val top = between(from.top, -beyond * size.height)
    val wide = between(from.right, (1f + beyond) * size.width) - left
    val high = between(from.bottom, (1f + beyond) * size.height) - top
    val round = if (island) from.height / 2f else from.width * Ios.ICON_CORNER
    val corner = CornerRadius(minOf(round + (48.dp.toPx() - round) * (p * 4f).coerceAtMost(1f), wide / 2f))
    val seen = (p * 14f).coerceIn(0f, 1f)
    val place = Offset(left, top)
    val card = Size(wide, high)
    val middle = Offset(left + wide / 2f, top + high / 2f)
    if (island) {
        drawRoundRect(Color.Black, place, card, corner, alpha = seen)
        drawRoundRect(colour, place, card, corner, alpha = soft((p - 0.35f) / 0.5f))
        // From where it stood beside the camera into the middle.
        val small = from.height * 0.66f
        val way = soft(p * 1.25f)
        val side = small + ((if (art != null) COVER_IN_CARD else ICON_IN_CARD).dp.toPx() - small) * p
        val start = Offset(from.left + from.height * 0.5f, from.center.y)
        val at = Offset(start.x + (middle.x - start.x) * way, start.y + (middle.y - start.y) * p)
        if (art == null) icon(app, at, side, side, 1f, filter) else {
            val whole = maxOf(side / art.width, side / art.height)
            coverPath.reset()
            coverPath.addRoundRect(RoundRect(at.x - side / 2f, at.y - side / 2f, at.x + side / 2f, at.y + side / 2f, CornerRadius(side * (0.24f - 0.14f * p))))
            clipPath(coverPath) {
                drawImage(
                    art, dstOffset = IntOffset((at.x - art.width * whole / 2f).roundToInt(), (at.y - art.height * whole / 2f).roundToInt()),
                    dstSize = IntSize((art.width * whole).roundToInt(), (art.height * whole).roundToInt())
                )
            }
        }
        return
    }
    val edge = Splash.edge(app)
    val turned = if (edge == null) 1f else soft((p - 0.24f) / 0.42f)
    if (edge != null) drawRoundRect(edge, place, card, corner, alpha = seen, colorFilter = filter)
    if (turned > 0f) drawRoundRect(colour, place, card, corner, alpha = turned * (if (edge == null) seen else 1f))
    // It grows with the card at first and then stays behind.
    val side = minOf(wide, from.width + (ICON_IN_CARD.dp.toPx() - from.width) * soft(p * 1.3f))
    icon(app, middle, side, side, 1f, filter)
}
