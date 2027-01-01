package com.example.glasslauncher

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Everything that lies on the wallpaper of Home, as it was the last time Home stood still. The phone leaves a tenth of a second or more between the window of an
 * app that is left and Home, in which only the wallpaper can be seen. With this SKUI can show Home in that moment, in its own window above everything.
 * It is kept in memory only, as one picture, and dropped as soon as Home changes.
 */
internal object HomePicture {
    class Shot(
        val icons: ImageBitmap,
        /** What shows the time or the weather, and may be out of date a minute later. */
        val widgets: List<Rect>, val dock: Rect?
    ) {
        val minute = minuteNow()
        private val prefs = LauncherState.prefs
        private val wallpaper = LauncherState.wallpaper

        /** Settings may have changed how Home looks while it was out of sight. */
        val fits: Boolean get() = prefs == LauncherState.prefs && wallpaper === LauncherState.wallpaper && wallpaper != null
    }

    var shot by mutableStateOf<Shot?>(null)

    /** Where the icon of the app stands that was opened last, which is not on Home while that is open. Null if it was opened from anywhere else. */
    var empty by mutableStateOf<Rect?>(null)

    fun minuteNow(): Long = System.currentTimeMillis() / 60_000L
}

/** [picture] as large as it has to be to fill the screen, just as Home shows its wallpaper. */
internal fun DrawScope.fillWith(picture: ImageBitmap, alpha: Float) {
    val scale = maxOf(size.width / picture.width, size.height / picture.height)
    val wide = (picture.width * scale).roundToInt()
    val high = (picture.height * scale).roundToInt()
    drawImage(picture, dstOffset = IntOffset(((size.width - wide) / 2f).roundToInt(), ((size.height - high) / 2f).roundToInt()), dstSize = IntSize(wide, high), alpha = alpha)
}

/** The wallpaper as it stands behind the icons. */
@Composable
private fun rememberPaper(): Pair<ImageBitmap?, ImageBitmap?> {
    val prefs = LauncherState.prefs
    val frosted = LauncherState.frosted
    val backdrop = LauncherState.backdrop
    val behind = if (prefs.wallpaperBlur) remember(frosted) { frosted?.asImageBitmap() } else LauncherState.wallpaper
    return behind to remember(backdrop) { backdrop?.takeUnless { it.isRecycled }?.asImageBitmap() }
}

/**
 * Home coming forward as an app closes, [ms] after that was let go. The place of the icon that is still on its way, [seat], stays empty. It fades in over
 * [comes] milliseconds and gives way to the real Home, which stands still under it by then, after [leaves].
 */
@Composable
internal fun HomeArt(shot: HomePicture.Shot, seat: Rect?, comes: Float, leaves: Float, ms: () -> Float) {
    val (paper, glass) = rememberPaper()
    if (paper == null) return
    val prefs = LauncherState.prefs
    // Hands that jump a little are seen by nobody. A clock that goes and comes back is.
    val old = remember(shot) { HomePicture.minuteNow() - shot.minute !in 0L..30L }
    fun strength(now: Float) = soft((now - 6f) / comes) * (1f - soft((now - leaves) / 110f))
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = strength(ms()) }) {
        Canvas(Modifier.fillMaxSize()) {
            val now = ms()
            if (strength(now) <= 0f) return@Canvas
            scale(Motion.paper(now)) { fillWith(paper, 1f) }
            if (prefs.wallpaperDim > 0f) drawRect(Color.Black, alpha = prefs.wallpaperDim.coerceIn(0f, 0.9f))
            scale(1f - Motion.SINK * 0.68f * left(now / 1000f * prefs.animationSpeed, 0.58f, 1f)) {
                // With the light on its rim.
                val place = seat?.inflate(3.dp.toPx())
                val docked = seat != null && shot.dock?.contains(seat.center) == true
                // In the Dock its place is not bare wallpaper but glass, which in its flat middle is a softened picture under a tint.
                if (docked && prefs.showDockGlass && glass != null) clipRect(place!!.left, place.top, place.right, place.bottom) {
                    fillWith(glass, 1f)
                    drawRect(GlassMix.base, alpha = prefs.glassTint.coerceIn(0f, 1f))
                }
                val holes = listOfNotNull(place) + if (old) shot.widgets else emptyList()
                except(holes, 0) { drawImage(shot.icons) }
            }
        }
        // The phone shows its own for a moment, and here nothing of that can be seen.
        if (prefs.iosStatusBar) IosStatusBar(HomeFace.bar, onNotifications = { }, onControls = { })
    }
}

private fun DrawScope.except(holes: List<Rect>, from: Int, draw: DrawScope.() -> Unit) {
    val hole = holes.getOrNull(from) ?: return draw()
    clipRect(hole.left, hole.top, hole.right, hole.bottom, ClipOp.Difference) { except(holes, from + 1, draw) }
}

/** Between the edges of a growing card and those of the screen: the softened wallpaper, which Home shows there by then. The phone's own window comes up under it unseen. */
internal fun DrawScope.ring(frost: ImageBitmap, strength: Float) {
    if (strength <= 0f) return
    fillWith(frost, strength)
    drawRect(Color.Black, alpha = LauncherState.prefs.wallpaperDim.coerceIn(0f, 0.9f) * strength)
}

internal fun soft(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** The colour an icon has along its edge, so that a card growing out of it can go on in it. */
internal fun edgeOf(icon: Bitmap): Int? = runCatching {
    val points = listOf(0.5f to 0.06f, 0.06f to 0.5f, 0.94f to 0.5f, 0.5f to 0.94f, 0.28f to 0.07f, 0.72f to 0.93f)
    val seen = points.map { (x, y) -> icon.getPixel((x * (icon.width - 1)).toInt(), (y * (icon.height - 1)).toInt()) }.filter { it ushr 24 > 200 }
    if (seen.size < 3) return null
    // The one in the middle of each colour, so that a letter that reaches the edge does not count.
    fun middle(shift: Int) = seen.map { it shr shift and 255 }.sorted()[seen.size / 2]
    (255 shl 24) or (middle(16) shl 16) or (middle(8) shl 8) or middle(0)
}.getOrNull()
