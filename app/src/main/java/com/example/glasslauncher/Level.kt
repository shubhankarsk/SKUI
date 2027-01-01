package com.example.glasslauncher

import android.content.Context
import android.graphics.RectF
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How far the island reaches past the hole of the camera above and below, and how far below the status bar of an app it may hang, in dp. */
private const val EDGE = 1.5f
private const val HANGS = 4.5f

/** Half the hole of a camera whose size the phone does not tell. */
private const val LENS = 11.5f

/** The middle of the island and of the words beside it on an iPhone, measured from the top of the screen, in points. */
private const val IPHONE = 33f

/**
 * Where the island begins, in dp. On an iPhone it hangs a good way below the edge. Here the hole of the camera decides how far down it can go, because the island has to
 * cover all of it, and so does the status bar that apps leave free, which ends higher than an iPhone's. [bar] is how high that is, [hole] from where to where the camera
 * reaches, [tall] how high the island is, and [wanted] where its middle would be on an iPhone.
 */
internal fun islandTop(bar: Float, hole: Pair<Float, Float>?, tall: Float, wanted: Float): Float {
    val (upper, lower) = hole ?: (bar / 2f - LENS to bar / 2f + LENS)
    val lowest = minOf(wanted - tall / 2f, bar + HANGS - tall, upper - EDGE)
    return maxOf(lowest, lower + EDGE - tall, 2f)
}

/** The hole of the front camera, from its upper to its lower edge, in dp. Null if the phone names no hole but only a strip, or has none in the middle. */
internal fun lens(context: Context): Pair<Float, Float>? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return runCatching {
        val metrics = context.getSystemService(WindowManager::class.java).currentWindowMetrics
        val box = RectF()
        metrics.windowInsets.displayCutout?.cutoutPath?.computeBounds(box, true)
        val density = context.resources.displayMetrics.density
        val round = box.width() > 6 * density && box.width() in box.height() * 0.8f..box.height() * 1.25f
        val central = kotlin.math.abs(box.centerX() - metrics.bounds.width() / 2f) < 6 * density
        if (round && central && box.top > density) box.top / density to box.bottom / density else null
    }.getOrNull()
}

/** The distance of the island from the top of the screen, the same on every screen and over every app, so that it never moves as one gives way to another. */
@Composable
internal fun rememberIslandTop(): Dp {
    val context = LocalContext.current
    val turned = LocalConfiguration.current.orientation
    val hole = remember(context, turned) { lens(context) }
    return islandTop(rememberTopInset().value, hole, ISLAND_REST.value, pt(IPHONE).value).dp
}

/** The middle of the island, on which the time, the signs beside it and the buttons of SKUI's own panels stand as well. */
@Composable
internal fun rememberLevel(): Dp = rememberIslandTop() + ISLAND_REST / 2

/** Where banners begin: a little below the island, or as high as Samsung's own, if that turns out to begin higher and would show above. */
internal object BannerPlace {
    var top by mutableStateOf(45.dp)
}
