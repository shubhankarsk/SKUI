package com.example.glasslauncher

import android.graphics.Bitmap
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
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
 * within [skip] pixels of the middle is the island's, and is filled in from both sides.
 */
internal fun barColours(pixels: IntArray, width: Int, skip: Int, parts: Int = 24): IntArray {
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
    if (known.isEmpty()) return IntArray(parts) { 255 shl 24 }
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
internal fun dimFor(light: Float): Float = 0.14f + 0.58f * light

/** The small picture. [shot] is given back to Android at once. Not for the main thread. */
internal fun behindOf(shot: Bitmap): Behind {
    val whole = shot.copy(Bitmap.Config.ARGB_8888, false)
    shot.recycle()
    return soften(whole).also { whole.recycle() }
}

private fun soften(whole: Bitmap): Behind {
    // In two steps, so that thin lines fade and do not drop out.
    val half = Bitmap.createScaledBitmap(whole, (whole.width / 2).coerceAtLeast(1), (whole.height / 2).coerceAtLeast(1), true)
    val small = Bitmap.createScaledBitmap(half, (half.width / 2).coerceAtLeast(1), (half.height / 2).coerceAtLeast(1), true)
    if (half !== small) half.recycle()
    val tiny = Bitmap.createScaledBitmap(small, 18, 39, true)
    val pixels = IntArray(18 * 39)
    tiny.getPixels(pixels, 0, 18, 0, 0, 18, 39)
    return Behind(small.asImageBitmap(), lightOf(pixels))
}

/** The colours under a status bar of [bar] pixels, and the small picture as well. The [island] is so wide. [shot] is given back to Android at once. Not for the main thread. */
internal fun coloursOf(shot: Bitmap, bar: Int, density: Float, island: Float): Pair<IntArray, Behind>? {
    val whole = shot.copy(Bitmap.Config.ARGB_8888, false)
    shot.recycle()
    val rows = (5 * density).toInt().coerceAtLeast(2)
    // The island hangs a little lower than the bar.
    val top = bar + (2 * density).toInt()
    if (top + rows > whole.height) return null
    val pixels = IntArray(whole.width * rows)
    whole.getPixels(pixels, 0, whole.width, 0, top, whole.width, rows)
    val width = whole.width
    val soft = soften(whole)
    whole.recycle()
    return barColours(pixels, width, maxOf(100 * density, island / 2f + 10 * density).toInt()) to soft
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
 * the app has right below, and looks as if it were the app's. Its lowest part lets the app through, so that no edge shows.
 */
@Composable
internal fun AppStatusBar(colours: IntArray, shown: Boolean, height: Dp) {
    val there = animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 140 else 70), label = "app_bar")
    val black = wantsBlack(colours)
    val ink by animateColorAsState(if (black) Color.Black else Color.White, tween(150), label = "ink")
    // One plain colour turns into the next. A photo is simply replaced, as nobody sees where it has changed.
    val plain = colours.all { it == colours.first() }
    val fill by animateColorAsState(Color(colours[colours.size / 2]), tween(150), label = "fill")
    Box(Modifier.fillMaxWidth().height(height).graphicsLayer { alpha = there.value }) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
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
