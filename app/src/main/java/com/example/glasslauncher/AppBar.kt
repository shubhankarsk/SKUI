package com.example.glasslauncher

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.Rect
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/** How bright a colour looks, from 0 to 1. */
internal fun brightness(colour: Int): Float =
    (0.2126f * (colour shr 16 and 255) + 0.7152f * (colour shr 8 and 255) + 0.0722f * (colour and 255)) / 255f

private fun middle(list: IntArray, count: Int): Int {
    list.sort(0, count)
    return list[count / 2]
}

/**
 * The colours of an app right under the status bar, from left to right, in [parts] steps. [pixels] are rows of that place, [width]
 * wide. A letter or an icon that reaches up there does not count, because each step takes the middle one of its colours. What lies
 * within [skip] pixels of the middle is the island's, and is filled in from both sides. Null if the island is so wide that nothing of the app is seen beside it.
 */
internal fun barColours(pixels: IntArray, width: Int, skip: Int, parts: Int = 24): IntArray? {
    val rows = pixels.size / width
    val red = IntArray(rows * (width / parts + 2))
    val green = IntArray(red.size)
    val blue = IntArray(red.size)
    val found = arrayOfNulls<Int>(parts)
    for (part in 0 until parts) {
        val from = width * part / parts
        val to = width * (part + 1) / parts
        if (to > width / 2 - skip && from < width / 2 + skip) continue
        var count = 0
        for (y in 0 until rows) for (x in from until to) {
            val c = pixels[y * width + x]
            red[count] = c shr 16 and 255
            green[count] = c shr 8 and 255
            blue[count] = c and 255
            count++
        }
        found[part] = (255 shl 24) or (middle(red, count) shl 16) or (middle(green, count) shl 8) or middle(blue, count)
    }
    // One plain colour is what most apps have there, and small differences in it are only noise.
    val known = found.filterNotNull()
    if (known.isEmpty()) return null
    val typical = known.groupingBy { it }.eachCount().maxBy { it.value }
    if (typical.value * 10 >= known.size * 7) return IntArray(parts) { typical.key }
    val whole = IntArray(parts) { part ->
        found[part] ?: run {
            val left = (part downTo 0).firstOrNull { found[it] != null }
            val right = (part until parts).firstOrNull { found[it] != null }
            if (left == null) found[right!!]!! else if (right == null) found[left]!! else blend(found[left]!!, found[right]!!, (part - left) / (right - left).toFloat())
        }
    }
    // Twice, so that a photo below becomes a soft wash and not a row of stripes.
    var soft = whole
    repeat(2) {
        val last = soft
        soft = IntArray(parts) { at -> blend(blend(last[(at - 1).coerceAtLeast(0)], last[(at + 1).coerceAtMost(parts - 1)], 0.5f), last[at], 0.5f) }
    }
    return soft
}

private fun blend(a: Int, b: Int, t: Float): Int {
    fun one(shift: Int) = ((a shr shift and 255) * (1f - t) + (b shr shift and 255) * t).roundToInt().coerceIn(0, 255) shl shift
    return (255 shl 24) or one(16) or one(8) or one(0)
}

/** Below this the island would be lost in what it lies on. */
internal const val NEARLY_BLACK = 0.12f

/** How bright a picture is around the island. */
internal fun darkAbove(picture: Bitmap): Float {
    var sum = 0f
    for (x in 0 until 9) for (y in 0 until 3) sum += brightness(picture.getPixel(((0.26f + 0.06f * x) * (picture.width - 1)).toInt(), ((0.006f + 0.018f * y) * (picture.height - 1)).toInt()))
    return sum / 27f
}

/** Whether words on these colours have to be black. */
internal fun wantsBlack(colours: IntArray): Boolean = colours.sumOf { brightness(it).toDouble() } / colours.size.coerceAtLeast(1) > 0.56

/** Whether two samples are the same to the eye. */
internal fun sameColours(a: IntArray?, b: IntArray): Boolean =
    a != null && a.size == b.size && a.indices.all { i -> listOf(0, 8, 16).all { abs((a[i] shr it and 255) - (b[i] shr it and 255)) <= 3 } }

/** What was on the screen when a panel came: a small picture for its glass, and how bright it is. It is dropped when the panel has gone. */
internal class Behind(val picture: ImageBitmap, val light: Float)

/** How bright a picture is where it matters for white words on top: between its average and its bright parts. */
internal fun lightOf(pixels: IntArray): Float {
    val sorted = FloatArray(pixels.size) { brightness(pixels[it]) }
    sorted.sort()
    return (0.5f * sorted.average().toFloat() + 0.5f * sorted[(sorted.size * 0.85f).toInt().coerceAtMost(sorted.size - 1)]).coerceIn(0f, 1f)
}

/** How much the panel darkens an app of that brightness, so that its white signs stay readable over a white page, too. */
internal fun dimFor(light: Float): Float = 0.5f + 0.14f * light

/**
 * [part] of a picture of the screen, [wide] by [high] pixels, in ordinary memory. The picture itself lies in the graphics memory, and to copy it out as a whole takes
 * ten million bytes and holds up everything that is being drawn. So the graphics chip makes it small first, in steps of a half, so that thin lines fade and do not
 * drop out, and only the little that is left is fetched.
 */
private fun fetched(shot: Bitmap, part: Rect, wide: Int, high: Int): Bitmap {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || shot.config != Bitmap.Config.HARDWARE) {
        val cut = Bitmap.createBitmap(shot, part.left, part.top, part.width(), part.height())
        val half = if (part.width() >= wide * 4) Bitmap.createScaledBitmap(cut, wide * 2, high * 2, true) else cut
        return Bitmap.createScaledBitmap(half, wide, high, true)
    }
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    fun drawn(from: Bitmap, seen: Rect, w: Int, h: Int, kind: Bitmap.Config): Bitmap {
        val picture = Picture()
        picture.beginRecording(w, h).drawBitmap(from, seen, Rect(0, 0, w, h), paint)
        picture.endRecording()
        return Bitmap.createBitmap(picture, w, h, kind)
    }
    if (part.width() < wide * 4) return drawn(shot, part, wide, high, Bitmap.Config.ARGB_8888)
    val half = drawn(shot, part, wide * 2, high * 2, Bitmap.Config.HARDWARE)
    return drawn(half, Rect(0, 0, wide * 2, high * 2), wide, high, Bitmap.Config.ARGB_8888).also { half.recycle() }
}

/** The small picture. [shot] is given back to Android at once. Not for the main thread. */
internal fun behindOf(shot: Bitmap): Behind = try {
    soften(shot)
} finally {
    shot.recycle()
}

private fun soften(shot: Bitmap): Behind {
    val small = fetched(shot, Rect(0, 0, shot.width, shot.height), (shot.width / 4).coerceAtLeast(1), (shot.height / 4).coerceAtLeast(1))
    val tiny = Bitmap.createScaledBitmap(small, 18, 39, true)
    val pixels = IntArray(18 * 39)
    tiny.getPixels(pixels, 0, 18, 0, 0, 18, 39)
    return Behind(small.asImageBitmap(), lightOf(pixels))
}

/** The colours under a status bar of [bar] pixels, and the small picture as well. The [island] is so wide. [shot] is given back to Android at once. Not for the main thread. */
internal fun coloursOf(shot: Bitmap, bar: Int, density: Float, island: Float): Pair<IntArray, Behind>? = try {
    val rows = (5 * density).toInt().coerceAtLeast(2)
    // The island hangs a little lower than the bar.
    val top = bar + (2 * density).toInt()
    if (top + rows > shot.height) null else {
        val width = shot.width
        val strip = fetched(shot, Rect(0, top, width, top + rows), width, rows)
        val pixels = IntArray(width * rows)
        strip.getPixels(pixels, 0, width, 0, 0, width, rows)
        barColours(pixels, width, maxOf(100 * density, island / 2f + 10 * density).toInt())?.let { it to soften(shot) }
    }
} finally {
    shot.recycle()
}

/** Which of the phone's ears and eyes are in use, by any app. */
@Composable
private fun rememberWatchers(): Pair<Boolean, Boolean> {
    val context = LocalContext.current
    var hears by remember { mutableStateOf(false) }
    var sees by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val audio = context.getSystemService(AudioManager::class.java)
        val cameras = context.getSystemService(CameraManager::class.java)
        val ears = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                hears = !configs.isNullOrEmpty()
            }
        }
        val taken = HashSet<String>()
        val eyes = object : CameraManager.AvailabilityCallback() {
            override fun onCameraUnavailable(cameraId: String) {
                taken.add(cameraId)
                sees = true
            }

            override fun onCameraAvailable(cameraId: String) {
                taken.remove(cameraId)
                sees = taken.isNotEmpty()
            }
        }
        hears = runCatching { audio.activeRecordingConfigurations.isNotEmpty() }.getOrDefault(false)
        runCatching { audio.registerAudioRecordingCallback(ears, main) }
        runCatching { cameras.registerAvailabilityCallback(eyes, main) }
        onDispose {
            runCatching { audio.unregisterAudioRecordingCallback(ears) }
            runCatching { cameras.unregisterAvailabilityCallback(eyes) }
        }
    }
    return hears to sees
}

/** iOS's green dot for the camera and orange dot for the microphone. Android's own is under SKUI's bar, so this has to take its place. */
@Composable
internal fun WatchDot(modifier: Modifier = Modifier) {
    val (hears, sees) = rememberWatchers()
    if (!hears && !sees) return
    Box(
        modifier.size(pt(6.5f)).background(if (sees) Color(0xFF30D158) else Color(0xFFFF9F0A), CircleShape)
            .semantics { contentDescription = if (sees) "Camera in use" else "Microphone in use" }
    )
}

/**
 * SKUI's status bar in another app. Android draws its own there and lets nobody take it away, so this lies over it, in the colours
 * the app has right below, and looks as if it were the app's. Its lowest part lets the app through, so that no edge shows. With [home] it shows the top of that instead.
 */
@Composable
internal fun AppStatusBar(colours: IntArray, shown: Boolean, height: Dp, home: ImageBitmap? = null, clear: Boolean = false) {
    val there = animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 140 else 70), label = "app_bar")
    val black = home == null && wantsBlack(colours)
    val ink by animateColorAsState(if (black) Color.Black else Color.White, tween(150), label = "ink")
    // One plain colour turns into the next. A photo is simply replaced, as nobody sees where it has changed.
    val plain = colours.all { it == colours.first() }
    val fill by animateColorAsState(Color(colours[colours.size / 2]), tween(150), label = "fill")
    val screen = screenSize().second
    Box(Modifier.fillMaxWidth().height(height).graphicsLayer { alpha = there.value }) {
        // With Samsung's own signs hidden there is nothing to lay a colour over: the app itself is seen up to the edge.
        if (!clear) Canvas(Modifier.fillMaxWidth().height(height)) {
            if (home != null) {
                // On the way Home, this is the top of Home: the owner's photo as it lies there, so that nobody sees Samsung's bar come and go under it.
                val scale = maxOf(size.width / home.width, screen.toPx() / home.height)
                val wide = IntSize((home.width * scale).roundToInt(), (home.height * scale).roundToInt())
                clipRect {
                    drawImage(home, dstOffset = IntOffset(((size.width - wide.width) / 2f).roundToInt(), ((screen.toPx() - wide.height) / 2f).roundToInt()), dstSize = wide)
                    drawRect(Color.Black, alpha = LauncherState.prefs.wallpaperDim.coerceIn(0f, 0.9f))
                }
                return@Canvas
            }
            val end = size.height - 4.dp.toPx()
            val way = Brush.horizontalGradient(colours.map { Color(it) })
            if (plain) drawRect(fill, size = size.copy(height = end)) else drawRect(way, size = size.copy(height = end))
            val step = (size.height - end) / 4f
            repeat(4) { at ->
                val here = androidx.compose.ui.geometry.Offset(0f, end + at * step)
                val piece = size.copy(height = step)
                if (plain) drawRect(fill, here, piece, alpha = 0.8f - 0.2f * at) else drawRect(way, here, piece, alpha = 0.8f - 0.2f * at)
            }
        }
        IosStatusBar(height, onNotifications = { }, onControls = { }, ink = ink, watched = true)
    }
}
