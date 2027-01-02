package com.example.glasslauncher

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.TrafficStats
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Groblin: living light that has taken the phone over. Everything it changes is put back when it is switched off. */
internal object Circuit {
    val hues = listOf(0xFF3BFF00 to "Neon", 0xFF2BD9FF to "Ice", 0xFFA45CFF to "Violet", 0xFFFF9E1B to "Amber", 0xFFFF2E4D to "Ember")

    val on: Boolean get() = LauncherState.prefs.circuit
    val hue: Color get() = Color(hues[LauncherState.prefs.circuitHue.coerceIn(hues.indices)].first)

    private val main = Handler(Looper.getMainLooper())
    private val grown = Animatable(1f)

    /** Home is to show how it begins, or how it ends, the next time it is seen: 1 or -1. */
    var due by mutableIntStateOf(0)
        private set

    /** Home's own picture from before, which still shows wherever the light has not been yet. */
    var plain by mutableStateOf<ImageBitmap?>(null)
        private set
    private var started by mutableStateOf(false)

    /** How much of Home the light has flooded, from 0 to 1. */
    fun far(): Float = if (due > 0 && !started) 0f else grown.value

    /** [usual], or the colour of the light while it has the phone. */
    fun tint(usual: Color): Color = if (on) lerp(hue, Color.Black, 0.3f) else usual

    /** Switches it on, and remembers how the icons and the wallpaper were. */
    fun begin(context: Context, hue: Int = LauncherState.prefs.circuitHue) {
        val p = LauncherState.prefs
        val first = !p.circuit
        if (first) {
            plain = LauncherState.wallpaper
            started = false
            due = 1
        }
        val before = if (first) "${p.iconStyle} ${if (p.wallpaperBlur) 1 else 0}" else p.circuitBefore
        LauncherState.update(p.copy(circuit = true, circuitHue = hue, circuitBefore = before, wallpaperBlur = false, iconStyle = if (first) ICON_STYLE_DARK else p.iconStyle))
        LauncherState.repaint(context)
    }

    /** Home plays the end first, and then [finish] puts everything back. */
    fun end() {
        if (!on || due < 0) return
        due = -1
        plain = null
        thread {
            val photo = LauncherState.unpainted()
            main.post { if (due < 0) plain = photo }
        }
    }

    private fun finish(context: Context) {
        val p = LauncherState.prefs
        val was = p.circuitBefore.split(' ').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 } ?: listOf(ICON_STYLE_DEFAULT, 0)
        // Whoever has chosen other icons meanwhile keeps those.
        LauncherState.update(p.copy(circuit = false, circuitBefore = "", wallpaperBlur = was[1] == 1, iconStyle = if (p.iconStyle == ICON_STYLE_DARK) was[0] else p.iconStyle))
        LauncherState.repaint(context)
    }

    /** Home shows how the light comes, or how it goes. */
    suspend fun play(context: Context) {
        val before = LauncherState.wallpaper
        if (due > 0) {
            grown.snapTo(0f)
            started = true
            // The new picture takes a moment to be painted the first time.
            withTimeoutOrNull(8000L) { snapshotFlow { LauncherState.wallpaper }.first { it != null && it !== plain } }
            delay(260L)
            grown.animateTo(1f, tween(2300, easing = CubicBezierEasing(0.3f, 0.1f, 0.45f, 1f)))
        } else {
            withTimeoutOrNull(6000L) { snapshotFlow { plain != null || !LauncherState.hasPhoto }.first { it } }
            delay(200L)
            grown.animateTo(0f, tween(1400, easing = CubicBezierEasing(0.5f, 0f, 0.7f, 0.9f)))
            finish(context)
            withTimeoutOrNull(6000L) { snapshotFlow { LauncherState.wallpaper }.first { it !== before } }
            withFrameNanos { }
        }
        due = 0
        started = false
        plain = null
        grown.snapTo(1f)
    }

    /** The picture as Home and the lock screen show it, [across] pixels wide. It is worked out once for each colour and then read from a file. Not for the main thread. */
    fun skin(context: Context, across: Int): Bitmap {
        val colour = hue
        val high = (across * LockDesigns.tall).toInt()
        if (across != LockDesigns.wide) return CircuitFlow.paint(across, high, colour)
        val file = File(context.filesDir, "circuit/$LOOK-${across}x$high-${colour.toArgb().toUInt().toString(16)}.png")
        runCatching { if (file.exists()) BitmapFactory.decodeFile(file.path) else null }.getOrNull()?.let { return it }
        val made = CircuitFlow.paint(across, high, colour)
        thread(priority = Thread.MIN_PRIORITY) {
            runCatching {
                file.parentFile?.listFiles()?.forEach { it.delete() }
                file.parentFile?.mkdirs()
                val part = File(file.path + ".part")
                part.outputStream().use { made.compress(Bitmap.CompressFormat.PNG, 100, it) }
                part.renameTo(file)
            }
        }
        return made
    }

    /** Where every icon is, by its app. */
    internal val seats = HashMap<String, MutableList<ChipSeat>>()

    /** The middle of the icon of [owner] on the page that is shown, and how wide it is, in points, or null where it is not to be seen. */
    fun place(owner: String): Pair<Offset, Float>? = seats[owner]?.firstNotNullOfOrNull { seat ->
        val it = seat.at?.takeIf { it.isAttached } ?: return@firstNotNullOfOrNull null
        val all = it.findRootCoordinates().size
        if (all.width <= 0) return@firstNotNullOfOrNull null
        val unit = all.width / 402f
        val middle = it.localToRoot(Offset(it.size.width / 2f, it.size.height / 2f)) / unit
        // An icon in one of Home's columns, and no other.
        if (middle.y * unit in 0f..all.height.toFloat() && Circuitry.COLUMNS.any { x -> abs(x - middle.x) < 9f }) middle to it.size.width / unit else null
    }

    private var light: Pair<Long, ImageBitmap>? = null

    /** The light that runs in a wire, painted once for a colour and a size of screen. */
    fun comet(unit: Float): ImageBitmap {
        val of = hue.toArgb().toLong() shl 32 or unit.toRawBits().toLong()
        return light?.takeIf { it.first == of }?.second ?: Comet.paint(unit, hue).asImageBitmap().also { light = of to it }
    }

    private val sockets = HashMap<Long, ImageBitmap>()

    /** The legs of a chip [wide] pixels wide and the light round it, painted once for each size. It is larger than the chip by [Socket.margin] on every side. */
    fun socket(wide: Int, waits: Boolean): ImageBitmap {
        val of = hue.toArgb().toLong() shl 32 or (wide.toLong() shl 1) or (if (waits) 1L else 0L)
        return sockets[of] ?: run {
            if (sockets.size > 12) sockets.clear()
            Socket.paint(wide, hue, waits).asImageBitmap().also { sockets[of] = it }
        }
    }

    private var board: Circuitry? = null

    fun boardFor(high: Float): Circuitry = board?.takeIf { it.high == high } ?: Circuitry(high).also { board = it }

    /** Where a finger lies, or lay last, in parts of the width, and whether it still does. */
    var finger by mutableStateOf(Offset(0.5f, 1f))
        private set
    var held by mutableStateOf(false)
        private set

    fun feel(at: Offset, down: Boolean) {
        finger = at
        held = down
    }
}

/** Goes up when it is drawn differently, so that no picture from before is taken. */
private const val LOOK = 4

/** Lets Groblin feel where a finger lies. It takes nothing away from anybody. */
internal fun Modifier.feltByCircuit(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        Circuit.feel(down.position / size.width.toFloat(), true)
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            Circuit.feel(change.position / size.width.toFloat(), change.pressed)
            if (!change.pressed) break
        }
        Circuit.feel(Circuit.finger, false)
    }
}

/** The chip growing out of the island over what is behind it, [far] of the way. First the screen goes dark, and then each line runs ahead with a bright head. */
@Composable
internal fun CircuitRise(skin: ImageBitmap, far: () -> Float) {
    val done = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        val now = far()
        if (now <= 0f) return@Canvas
        if (now >= 1f) return@Canvas fillWith(skin, 1f)
        drawRect(Color.Black, alpha = (now / DUSK).coerceIn(0f, 1f))
        val unit = size.width / 402f
        val board = Circuit.boardFor(size.height / unit)
        val way = ((now - DUSK * 0.5f) / (1f - DUSK * 0.5f)).coerceIn(0f, 1f) * board.reach
        if (way <= 0f) return@Canvas
        done.reset()
        for (track in board.rails) for (i in 1 until track.along.size) {
            if (way <= track.along[i - 1]) break
            val from = track.at(track.along[i - 1])
            val to = track.at(minOf(way, track.along[i]))
            val long = (to - from).getDistance()
            if (long < 0.01f) continue
            // A box round each piece, wide enough to meet the next one. All of them are drawn in the same sense, or they would cut holes into each other.
            val along = (to - from) / long * 30f
            val aside = Offset(-along.y, along.x) * 1.6f
            val p = from - along
            val q = to + along * 0.2f
            done.moveTo((p.x + aside.x) * unit, (p.y + aside.y) * unit)
            done.lineTo((q.x + aside.x) * unit, (q.y + aside.y) * unit)
            done.lineTo((q.x - aside.x) * unit, (q.y - aside.y) * unit)
            done.lineTo((p.x - aside.x) * unit, (p.y - aside.y) * unit)
            done.close()
        }
        clipPath(done) { fillWith(skin, 1f) }
        val hue = Circuit.hue
        for (track in board.wires) if (way < track.end + 90f) lit(track, unit, hue, way - 90f, way) { ((it - way + 90f) / 90f).coerceIn(0f, 1f) * 1.2f }
        for (track in board.rails) if (way < track.end + 60f) {
            lit(track, unit, hue, way - 130f, way) { ((it - way + 130f) / 130f).coerceIn(0f, 1f) * 1.2f }
            // Its head glows while it grows.
            if (way < track.end) track.at(way).let { at ->
                for ((wide, much) in GLOW) drawCircle(hue.copy(alpha = much), wide * 0.8f * unit, at * unit)
                drawCircle(Color.White, 3.4f * unit, at * unit)
            }
        }
        // What lies aside comes up as the light gets to the end.
        if (now > 0.88f) fillWith(skin, (now - 0.88f) / 0.12f)
    }
}

/** The part of the way after which the screen is dark. */
private const val DUSK = 0.16f

/** Light in [track] between two distances from the island, as strong in each place as [power] says. Each straight piece is one line that changes along its way. */
private inline fun DrawScope.lit(track: Track, unit: Float, hue: Color, from: Float, to: Float, power: (Float) -> Float) {
    val wide = if (track.half > 2f) 1f else 0.62f
    for (i in 1 until track.along.size) {
        val a = maxOf(from, track.along[i - 1])
        val b = minOf(to, track.along[i])
        if (b - a < 0.5f) continue
        val steps = ((b - a) / 9f).toInt().coerceIn(1, 24)
        val strong = FloatArray(steps + 1) { power(a + (b - a) * it / steps).coerceIn(0f, 1.3f) }
        if (strong.all { it < 0.02f }) continue
        val start = track.at(a) * unit
        val end = track.at(b) * unit
        val colour = Brush.linearGradient(strong.map { hue.copy(alpha = it.coerceAtMost(1f)) }, start, end)
        // Round where the light begins and ends, and flat where it goes on round a bend.
        val cap = if (a == from || b == to) StrokeCap.Round else StrokeCap.Butt
        for ((across, much) in GLOW) drawLine(colour, start, end, across * wide * unit, cap, alpha = much)
        drawLine(colour, start, end, 2.6f * wide * unit, cap)
        drawLine(Brush.linearGradient(strong.map { Color.White.copy(alpha = ((it - 0.25f) * 0.95f).coerceIn(0f, 1f)) }, start, end), start, end, 1.9f * wide * unit, cap)
    }
}

/** The shine round the light, how wide and how strong, from the outside in. */
private val GLOW = listOf(26f to 0.035f, 19f to 0.055f, 13f to 0.08f, 8f to 0.13f, 4.5f to 0.22f)

/** Something that came for an app: where its icon is, in points, when that was, and how wide the icon is. */
internal class Arrival(val at: Offset, val wide: Float, val began: Float)

/**
 * What moves on the chip, and all of it means something. The rails are filled as far as the battery is, and light climbs in them while it charges. What is loaded runs down the
 * wires and what is sent runs up, more and faster the more it is. When something arrives for an app, light runs from the island to its icon. And the lines near a finger light up.
 * With nothing to tell a slow beat goes on for a while and then rests, and with [lively] off only the battery shows.
 */
@Composable
internal fun CircuitLayer(modifier: Modifier = Modifier, lively: Boolean = true) {
    val context = LocalContext.current
    val hue = Circuit.hue
    val owner = LocalLifecycleOwner.current
    val seen = rememberSeen()
    val battery = rememberBattery()
    val moves = remember(lively) { lively && !runCatching { context.getSystemService(PowerManager::class.java).isPowerSaveMode }.getOrDefault(false) }
    var time by remember { mutableFloatStateOf(0f) }
    // How much light there is to run. It comes and goes softly.
    var flow by remember { mutableFloatStateOf(0f) }
    // How far everything that comes down, and everything that goes up, has run by now.
    val run = remember { FloatArray(2) }
    var arrivals by remember { mutableStateOf(emptyList<Arrival>()) }
    val press = remember { Animatable(0f) }
    // The rails are filled from below once the chip has grown.
    val charge = remember { Animatable(if (Circuit.due == 0) 1f else 0f) }
    LaunchedEffect(Circuit.due) { charge.animateTo(if (Circuit.due == 0) 1f else 0f, tween(if (Circuit.due == 0) 1100 else 250, easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f))) }
    DisposableEffect(owner) {
        val watch = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) flow = 0f }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch) }
    }
    LaunchedEffect(moves) {
        if (!moves) {
            flow = 0f
            arrivals = emptyList()
            return@LaunchedEffect
        }
        while (true) {
            seen.awaited()
            var last = withFrameNanos { it }
            var rested = 0f
            while (seen()) {
                // After half a minute it runs out, and then costs nothing until there is something to tell again.
                fun busy() = Circuit.held || arrivals.isNotEmpty() || Vitals.down > BUSY || Vitals.up > BUSY
                if (busy()) rested = 0f
                if (rested > PATIENCE && flow <= 0f) {
                    snapshotFlow { busy() || !seen() }.first { it }
                    last = withFrameNanos { it }
                    rested = 0f
                }
                val now = withFrameNanos { it }
                val gone = ((now - last) / 1e9f).coerceIn(0f, 0.1f)
                last = now
                rested += gone
                flow = (flow + if (rested > PATIENCE) -gone * 0.6f else gone * 1.4f).coerceIn(0f, 1f)
                run[0] += gone * PACE * (1f + 1.4f * Vitals.down)
                run[1] += gone * PACE * (1f + 1.4f * Vitals.up)
                time += gone
                if (arrivals.any { time - it.began > ARRIVES }) arrivals = arrivals.filter { time - it.began <= ARRIVES }
                // Sixty pictures a second are enough for it, also where the screen shows more.
                delay(9L)
            }
        }
    }
    LaunchedEffect(moves) {
        if (moves) snapshotFlow { Circuit.held }.collectLatest { press.animateTo(if (it) 1f else 0f, spring(0.9f, if (it) 260f else 60f)) }
    }
    LaunchedEffect(moves) {
        if (!moves) return@LaunchedEffect
        var before = PhoneFeed.counts
        snapshotFlow { PhoneFeed.counts }.collect { now ->
            val more = now.filter { (app, count) -> count > (before[app] ?: 0) }.keys
            before = now
            if (more.size <= 4 && seen()) arrivals = arrivals + more.mapNotNull { Circuit.place(it)?.let { (at, wide) -> Arrival(at, wide, time) } }
        }
    }
    Canvas(modifier.fillMaxSize()) {
        if (size.width <= 0f || !battery.known || charge.value <= 0f) return@Canvas
        val unit = size.width / 402f
        val board = Circuit.boardFor(size.height / unit)
        val bottom = size.height / unit + (board.floor - size.height / unit) * charge.value
        val full = bottom - (bottom - 46f) * (battery.level / 100f).coerceIn(0f, 1f) * charge.value
        for (track in board.rails) filled(track, unit, hue, track.wayDown(full))
    }
    Canvas(modifier.fillMaxSize()) {
        val much = flow
        val finger = press.value.coerceIn(0f, 1f)
        if (much <= 0f && finger <= 0f || size.width <= 0f) return@Canvas
        val unit = size.width / 402f
        val board = Circuit.boardFor(size.height / unit)
        val now = time
        val light = Circuit.comet(unit)
        if (battery.charging && much > 0f) {
            // From the plug up to where it is filled.
            val full = board.floor - (board.floor - 46f) * (battery.level / 100f).coerceIn(0f, 1f)
            for (track in board.rails) {
                val head = track.end + 60f - (now * 260f) % (track.end - track.wayDown(full) + 200f)
                lit(track, unit, hue, maxOf(head, track.wayDown(full)), head + 110f) { way -> (1f - (way - head) / 110f).coerceIn(0f, 1f) * much * 1.2f }
            }
        }
        board.wires.forEachIndexed { n, track ->
            // The bright wires bring, and the faint ones between them send. Each has its own time, and how many of them are in use tells how much it is.
            val sends = track.bright < 0.5f
            val share = if (sends) Vitals.up else Vitals.down
            val turn = (n * 0.618034f) % 1f
            val used = if (sends) share * 1.05f else 0.34f + 0.7f * share
            if (much > 0f && (n * 0.7548777f) % 1f < used) {
                val apart = 900f - 560f * share
                var head = (run[if (sends) 1 else 0] + turn * apart) % apart
                while (head < track.end + Comet.TAIL) {
                    comet(track, unit, light, if (sends) track.end - head else head, !sends, much)
                    head += apart
                }
            }
        }
        if (finger > 0.01f) {
            val touch = Circuit.finger * 402f
            for (track in board.wires + board.rails) track.nearest(touch).let { (way, far) ->
                if (far < 64f) lit(track, unit, hue, way - 120f, way + 120f) { (track.at(it) - touch).getDistance().let { d -> exp(-d * d / 2400f) } * finger }
            }
        }
        for (one in arrivals) arrive(one, now - one.began, board, unit, hue)
    }
}

/** One light with its tail, [head] from the island. It is a picture that is laid along the wire, cut where that bends. */
private fun DrawScope.comet(track: Track, unit: Float, light: ImageBitmap, head: Float, down: Boolean, much: Float) {
    val turn = if (down) 1f else -1f
    for (i in 1 until track.along.size) {
        val a = track.along[i - 1]
        val b = track.along[i]
        // How far from the head this piece of the wire reaches, along the way it runs. Only the piece with the head itself shows the glow ahead of that.
        var first = if (down) a - head else head - b
        var last = if (down) b - head else head - a
        if (first > 0f || last < -Comet.TAIL) continue
        if (last >= 0f) last = Comet.AHEAD
        first = first.coerceAtLeast(-Comet.TAIL)
        val top = ((first + Comet.TAIL) * unit).roundToInt().coerceIn(0, light.height)
        val high = ((last + Comet.TAIL) * unit).roundToInt().coerceIn(0, light.height) - top
        if (high <= 0) continue
        val dx = (track.points[i * 2] - track.points[i * 2 - 2]) / (b - a) * turn
        val dy = (track.points[i * 2 + 1] - track.points[i * 2 - 1]) / (b - a) * turn
        val from = track.at(head + first * turn) * unit
        fun lay() = drawImage(light, IntOffset(0, top), IntSize(light.width, high), IntOffset(-light.width / 2, 0), IntSize(light.width, high), alpha = much)
        translate(from.x, from.y) { if (dx == 0f && dy > 0f) lay() else rotate(Math.toDegrees(atan2(-dx, dy).toDouble()).toFloat(), Offset.Zero) { lay() } }
    }
}

/** The charge in the groove of a rail, from [from] down to its end. */
private fun DrawScope.filled(track: Track, unit: Float, hue: Color, from: Float) {
    for (i in 1 until track.along.size) {
        val a = maxOf(from, track.along[i - 1])
        val b = track.along[i]
        if (b - a < 0.2f) continue
        val start = track.at(a) * unit
        val end = track.at(b) * unit
        for ((wide, much) in GLOW) drawLine(hue.copy(alpha = much * 0.8f), start, end, wide * 0.9f * unit, StrokeCap.Butt)
        drawLine(lerp(hue, Color.White, 0.18f), start, end, 1.8f * unit, StrokeCap.Round)
    }
    // The line that it stands at.
    val top = track.at(from) * unit
    for ((wide, much) in GLOW) drawCircle(hue.copy(alpha = much), wide * 0.5f * unit, top)
    drawLine(Color.White, top - Offset(2.7f * unit, 0f), top + Offset(2.7f * unit, 0f), 1.4f * unit, StrokeCap.Round)
}

/** Light from the island to an icon, [gone] seconds after something came for it, and then a ring that opens round that. */
private fun DrawScope.arrive(one: Arrival, gone: Float, board: Circuitry, unit: Float, hue: Color) {
    // The bright wire that lies right beside it.
    val track = board.wires.filter { it.bright > 0.5f && it.end > 300f }.minByOrNull { wire -> wire.at(wire.wayDown(one.at.y)).let { abs(abs(it.x - one.at.x) - one.wide / 2f) } } ?: return
    val to = track.wayDown(one.at.y)
    val head = (gone / RUNS).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) } * (to + 60f)
    if (head < to + 60f) lit(track, unit, hue, head - 110f, minOf(head, to)) { way -> (1f - (head - way) / 110f).coerceIn(0f, 1f) * 1.3f }
    val open = (gone - RUNS * 0.8f) / (ARRIVES - RUNS * 0.8f)
    if (open <= 0f || open >= 1f) return
    val from = track.at(to)
    drawLine(hue.copy(alpha = 1f - open), from * unit, Offset(one.at.x + (from.x - one.at.x) * 0.9f, one.at.y) * unit, 2f * unit, StrokeCap.Round)
    for (ring in 0..3) {
        val out = one.wide * (0.5f + 0.03f * ring + 0.20f * open)
        drawRoundRect(hue.copy(alpha = (1f - open) * (0.42f - 0.09f * ring)), (one.at - Offset(out, out)) * unit, Size(out * 2f * unit, out * 2f * unit), CornerRadius(out * 2f * Ios.ICON_CORNER * unit))
    }
}

/** The place on it that is nearest to [at], as the way there from the island, and how far off it is. */
private fun Track.nearest(at: Offset): Pair<Float, Float> {
    var least = Float.MAX_VALUE
    var way = 0f
    for (i in 1 until along.size) {
        val a = Offset(points[i * 2 - 2], points[i * 2 - 1])
        val step = Offset(points[i * 2], points[i * 2 + 1]) - a
        val t = (((at.x - a.x) * step.x + (at.y - a.y) * step.y) / (step.x * step.x + step.y * step.y)).coerceIn(0f, 1f)
        val far = (at - a - step * t).getDistance()
        if (far < least) {
            least = far
            way = along[i - 1] + (along[i] - along[i - 1]) * t
        }
    }
    return way to least
}

/** How fast the light runs, in points a second. */
private const val PACE = 190f

/** How long it goes on by itself, in seconds, and the share of traffic that keeps it going. */
private const val PATIENCE = 30f
private const val BUSY = 0.12f

/** How long the light takes from the island to an icon, and until its ring has faded, in seconds. */
private const val RUNS = 0.75f
private const val ARRIVES = 1.7f

/** How full the memory is and how much is loaded and sent, read once a second while somebody looks. Both are counters that every app may read. */
internal object Vitals {
    /** From 0 for nothing to 1 for five megabytes a second and more, on a scale that also shows a little. */
    var down by mutableFloatStateOf(0f)
        private set
    var up by mutableFloatStateOf(0f)
        private set

    /** Bytes a second, both ways together, and the last of those as parts of the scale. */
    var speed by mutableLongStateOf(0L)
        private set
    var past by mutableStateOf(List(PAST) { 0f })
        private set

    /** The part of the memory that is in use. */
    var memory by mutableFloatStateOf(0f)
        private set

    fun share(bytes: Float): Float = (ln(1f + bytes / 2000f) / ln(1f + 5_000_000f / 2000f)).coerceIn(0f, 1f)

    suspend fun read(context: Context) {
        val manager = context.getSystemService(ActivityManager::class.java)
        var at = 0L
        var got = 0L
        var sent = 0L
        while (true) {
            val (all, used) = withContext(Dispatchers.Default) {
                val now = Triple(SystemClock.elapsedRealtime(), TrafficStats.getTotalRxBytes(), TrafficStats.getTotalTxBytes())
                now to runCatching { ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }.let { 1f - it.availMem.toFloat() / it.totalMem } }.getOrDefault(0f)
            }
            val (now, rx, tx) = all
            // The first reading, and one after a long break, tell nothing about this second.
            val gone = (now - at) / 1000f
            val known = at > 0L && gone in 0.2f..4f && rx >= got && tx >= sent
            val came = if (known) (rx - got) / gone else 0f
            val went = if (known) (tx - sent) / gone else 0f
            at = now
            got = rx
            sent = tx
            down = share(came)
            up = share(went)
            speed = (came + went).toLong()
            past = past.drop(1) + share(came + went)
            memory = used.coerceIn(0f, 1f)
            delay(1000L)
        }
    }

    const val PAST = 24
}

/** 340 KB/s, 1.2 MB/s. */
internal fun speedOf(bytes: Long): String = when {
    bytes < 1000L -> "0 KB/s"
    bytes < 1_000_000L -> "${bytes / 1000L} KB/s"
    bytes < 10_000_000L -> String.format(Locale.US, "%.1f MB/s", bytes / 1e6)
    else -> "${bytes / 1_000_000L} MB/s"
}

/** The two readings on the chip, over the Dock: its memory cells are lit as far as the memory is in use, and beside that is what the last seconds loaded and sent. */
@Composable
internal fun CircuitReadings(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val seen = rememberSeen()
    val hue = Circuit.hue
    val measurer = rememberTextMeasurer()
    val small = ptText(7.6f)
    val word = remember(small) { TextStyle(fontFamily = Inter, fontSize = small, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp) }
    val shows = seen()
    LaunchedEffect(shows) { if (shows) Vitals.read(context) }
    val memory = "${(Vitals.memory * 100f).roundToInt()}%"
    val speed = speedOf(Vitals.speed)
    Canvas(modifier.fillMaxSize().semantics { contentDescription = "Memory in use $memory, network $speed" }) {
        val unit = size.width / 402f
        val board = Circuit.boardFor(size.height / unit)
        // On a short screen the icons reach down to there.
        if (board.told < Circuitry.ROWS.last() + 54f) return@Canvas
        fun told(left: Float, name: String, value: String, bar: (Int) -> Float, lit: (Int) -> Boolean) {
            val title = measurer.measure(name, word)
            val number = measurer.measure(value, word)
            val y = (board.told + 12f) * unit
            drawText(title, hue, Offset((left + 7f) * unit, y - title.size.height / 2f))
            drawText(number, Color.White, Offset((left + 65f) * unit - number.size.width, y - number.size.height / 2f))
            for (i in 0 until Vitals.PAST) {
                val high = 26f * bar(i)
                val x = left + 7f + i * 2.45f
                drawRect(if (lit(i)) hue else hue.copy(alpha = 0.16f), Offset(x, board.told + 47f - high) * unit, Size(1.45f * unit, high * unit))
            }
        }
        told(25f, "RAM", memory, { 1f }) { it < Vitals.memory * Vitals.PAST }
        told(305f, "NET", speed, { maxOf(0.05f, Vitals.past[it]) }) { true }
    }
}

/** An icon while the light has the phone: a chip of black glass with legs of metal and a lit edge. The one of an app that something has come for is lit much more. */
@Composable
internal fun CircuitIcon(app: InstalledApp, size: Dp, modifier: Modifier) {
    val hue = Circuit.hue
    val stark = app.stark ?: remember(app.icon) { starkOf(app.icon.asAndroidBitmap()) }
    val filter = remember(stark) { stark?.filter() }
    val corner = size * Ios.ICON_CORNER
    val large = size >= 32.dp
    val owner = ownerOf(app.key)
    val waits = large && (PhoneFeed.counts[owner] ?: 0) > 0 && Focuses.now?.badges != false
    val seat = remember { ChipSeat() }
    if (large) DisposableEffect(owner) {
        Circuit.seats.getOrPut(owner) { ArrayList() } += seat
        onDispose {
            Circuit.seats[owner]?.remove(seat)
            seat.at = null
        }
    }
    Box(
        modifier.size(size).then(if (large) Modifier.onPlaced { seat.at = it } else Modifier).drawBehind {
            if (!large) return@drawBehind
            // Legs and the light that comes out from under it, as one picture that all icons share.
            val wide = this.size.width.roundToInt()
            val out = Socket.margin(wide).toFloat()
            drawImage(Circuit.socket(wide, waits), Offset(-out, -out))
        }
    ) {
        Image(app.icon, null, Modifier.fillMaxSize(), filterQuality = FilterQuality.Medium, colorFilter = filter)
        if (large) {
            val edge = if (waits) listOf(Color.White, lerp(hue, Color.White, 0.35f), Color.White) else listOf(lerp(hue, Color.White, 0.3f), hue.copy(alpha = 0.35f), hue.copy(alpha = 0.8f))
            Box(Modifier.fillMaxSize().border(if (waits) 1.7.dp else 1.2.dp, Brush.verticalGradient(edge), cut(corner)))
        }
    }
}

/** What makes a folder sit on the chip as the icons do. */
internal fun Modifier.soldered(hue: Color): Modifier = drawWithContent {
    val wide = size.width.roundToInt()
    val out = Socket.margin(wide).toFloat()
    drawImage(Circuit.socket(wide, false), Offset(-out, -out))
    drawContent()
    val line = 1.2.dp.toPx()
    drawRoundRect(
        Brush.verticalGradient(listOf(lerp(hue, Color.White, 0.3f), hue.copy(alpha = 0.35f), hue.copy(alpha = 0.8f))), Offset(line / 2f, line / 2f), Size(size.width - line, size.height - line),
        CornerRadius(size.width * Ios.ICON_CORNER), style = Stroke(line)
    )
}

/** Where an icon is, for as long as it is on the screen. */
internal class ChipSeat {
    var at: LayoutCoordinates? = null
}

/** How the picture of an icon becomes a white sign on black: how bright its tile is, and how much more, or with a minus less, than that its sign is. */
class Stark(private val tile: Float, private val much: Float) {
    fun filter(): ColorFilter {
        fun row(part: Float) = floatArrayOf(LIGHT[0] * much * part, LIGHT[1] * much * part, LIGHT[2] * much * part, 0f, -tile * much * 255f * part)
        return ColorFilter.colorMatrix(ColorMatrix(row(0.985f) + row(0.985f) + row(0.995f) + floatArrayOf(0f, 0f, 0f, 1f, 0f)))
    }
}

/** What each colour adds to how bright something looks. Blue counts a little more than for the eye, or white on a blue tile would hardly be told from it. */
private val LIGHT = floatArrayOf(0.34f, 0.50f, 0.16f)

internal fun starkOf(icon: Bitmap): Stark? = runCatching {
    fun bright(x: Int, y: Int): Float? = icon.getPixel(x * icon.width / 48, y * icon.height / 48).takeIf { it ushr 24 > 200 }
        ?.let { ((it shr 16 and 255) * LIGHT[0] + (it shr 8 and 255) * LIGHT[1] + (it and 255) * LIGHT[2]) / 255f }
    // The tile is what most of the strip along its edge looks like, even where the sign reaches into that.
    val along = (4 until 44).flatMap { listOf(bright(it, 3), bright(it, 44), bright(3, it), bright(44, it)) }.filterNotNull().sorted()
    if (along.size < 40) return null
    val level = along[along.size / 2]
    val apart = (4 until 44).flatMap { y -> (4 until 44).mapNotNull { x -> bright(x, y)?.minus(level) } }
    val lighter = apart.filter { it > 0.06f }
    val darker = apart.filter { it < -0.06f }
    // Its sign is whatever there is more of, and the brightest tenth of that becomes white.
    val sign = (if (lighter.sum() >= -darker.sum()) lighter else darker).sortedBy { abs(it) }
    val most = sign.getOrNull(sign.size * 9 / 10) ?: return Stark(level, 1.2f)
    Stark(level, (if (most < 0f) -1f else 1f) * (1f / abs(most)).coerceIn(1f, 5f))
}.getOrNull()

/** Settings, Appearance, Groblin. */
@Composable
internal fun CircuitSettings(colors: Palette, onHome: () -> Unit) {
    val context = LocalContext.current
    val prefs = LauncherState.prefs
    val hue = Circuit.hue
    val look by produceState<ImageBitmap?>(null, hue) { value = withContext(Dispatchers.Default) { runCatching { Circuit.skin(context, 720).asImageBitmap() }.getOrNull() } }
    Box(
        Modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth().height(360.dp).clip(cut(28.dp)).background(Color(0xFF0B0E12)).feltByCircuit().semantics { contentDescription = "How it looks" },
        contentAlignment = Alignment.TopCenter
    ) {
        // The upper part of a whole screen.
        Box(
            Modifier.layout { measurable, room ->
                val whole = measurable.measure(Constraints.fixed(room.maxWidth, (room.maxWidth * LockDesigns.tall).roundToInt()))
                layout(room.maxWidth, room.maxHeight) { whole.place(0, 0) }
            }
        ) {
            look?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            CircuitLayer()
            Box(Modifier.align(Alignment.TopCenter).padding(top = 10.dp).size(108.dp, 31.dp).background(Color.Black, CircleShape).border(1.dp, hue.copy(alpha = 0.8f), CircleShape))
        }
    }
    Group(colors) {
        SwitchRow(colors, "Groblin", prefs.circuit && Circuit.due >= 0) {
            if (it) Circuit.begin(context) else Circuit.end()
            onHome()
        }
        Line(colors)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Circuit.hues.forEachIndexed { index, (light, name) ->
                val chosen = prefs.circuitHue == index
                Box(
                    Modifier.size(44.dp).clip(CircleShape).then(if (chosen) Modifier.border(2.5.dp, Color(light), CircleShape) else Modifier).clickable {
                        if (prefs.circuit) Circuit.begin(context, index) else LauncherState.update(prefs.copy(circuitHue = index))
                    }.semantics { contentDescription = name + if (chosen) ", chosen" else "" }, contentAlignment = Alignment.Center
                ) { Box(Modifier.size(30.dp).background(Color(light), CircleShape)) }
            }
        }
    }
    Footer(
        colors,
        "Your screen becomes a chip, and what moves on it is real. The metal rails are filled as far as your battery is, and light climbs in them while it charges. Light runs down the wires when your " +
            "phone loads something and up when it sends. RAM shows how full the memory is, and NET how fast your internet is right now. When an app notifies you, light runs from the Dynamic Island to " +
            "it, and it stays lit until you have seen it. Switched off, your photo and your icons are as they were. The light rests after half a minute and in Low Power Mode. Other apps keep their own " +
            "look, because Android lets no app change that."
    )
}
