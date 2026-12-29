package com.example.glasslauncher

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * Every measurement and material that makes a screen read as iOS, in one place. Sizes are points on a
 * 393 point wide iPhone; [pt] turns them into the same share of this phone's width.
 */
object Ios {
    const val SCREEN = 393f

    // Home Screen: four 93 point columns put the first icon 27 points from the edge.
    const val HOME_SIDE = 10.5f
    const val HOME_TOP = 22f
    const val HOME_BOTTOM = 142f
    const val ICON_GAP = 33f
    const val LABEL = 12f
    const val LABEL_WIDTH = 82f
    const val DOCK_SIDE = 12f
    const val DOCK_HEIGHT = 88f
    const val DOCK_CORNER = 36f

    /** The corner of every icon, folder and icon-shaped tile, as a share of its width. */
    const val ICON_CORNER = 0.225f

    // App Library: four 60 point icons in a card, with the same space around and between them.
    const val LIBRARY_SIDE = 24f
    const val LIBRARY_GAP = 20f
    const val LIBRARY_ICON = 60f
    const val LIBRARY_MINI = 26f

    // Widgets, notifications and the player.
    const val WIDGET_CORNER = 24f
    const val CARD_CORNER = 24f
    const val CARD_GAP = 8f
    const val CARD_ICON = 38f

    /** The one material of Control Center: a flat film over the blurred screen, never a lens. */
    val module = Color.White.copy(alpha = 0.13f)

    /** A switched-off button lying on a module. */
    val moduleButton = Color.White.copy(alpha = 0.15f)

    /** What a slider is filled with. Brightness and volume share it. */
    val moduleFill = Color.White.copy(alpha = 0.9f)

    /** Darkens glass under text, so that it can be read over any photo. */
    val cardShade = Color.Black.copy(alpha = 0.3f)

    val hairline = Color.White.copy(alpha = 0.22f)
}

/** [points] on an iPhone, as the same share of this screen. */
@Composable
fun pt(points: Float): Dp =
    (points * (LocalConfiguration.current.smallestScreenWidthDp / Ios.SCREEN).coerceIn(0.8f, 1.35f)).dp

/** Text as large as [points] on an iPhone, for words that belong to a fixed layout. */
@Composable
fun ptText(points: Float): TextUnit {
    val size = pt(points)
    return with(LocalDensity.current) { size.toSp() }
}

/** Icons are 60 points wide, unless Settings says otherwise. */
@Composable
fun iconSide(): Dp = pt(LauncherState.prefs.iconSize.toFloat())

/** One corner as three curves, measured from that corner in units of the radius. */
val continuousCorner = listOf(
    1.528665f to 0f, 1.088493f to 0f, 0.868407f to 0f, 0.631494f to 0.074911f,
    0.372824f to 0.16906f, 0.16906f to 0.372824f, 0.074911f to 0.631494f,
    0f to 0.868407f, 0f to 1.088493f, 0f to 1.528665f
)

/**
 * The points of a rectangle with iOS's continuous corners, clockwise from the top right: ten for each
 * corner, the first a line to and the rest curves in threes. Null when the corners are too large to ease
 * into the sides, which makes a plain capsule or circle.
 */
fun continuousPoints(width: Float, height: Float, radius: Float): List<List<Pair<Float, Float>>>? {
    if (radius <= 0f || radius * 1.528665f > minOf(width, height) / 2f + 0.01f) return null
    return (0 until 4).map { turn ->
        continuousCorner.map { (x, y) ->
            val along = x * radius
            val down = y * radius
            when (turn) {
                0 -> width - along to down
                1 -> width - down to height - along
                2 -> along to height - down
                else -> down to along
            }
        }
    }
}

/** A rounded rectangle whose corners ease into its sides with no visible join. Icons and cards share it. */
data class ContinuousShape(val radius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { radius.toPx() }
        val corners = continuousPoints(size.width, size.height, r)
            ?: return androidx.compose.foundation.shape.RoundedCornerShape(minOf(r, size.minDimension / 2f))
                .createOutline(size, layoutDirection, density)
        val path = Path()
        corners.forEachIndexed { turn, p ->
            if (turn == 0) path.moveTo(p[0].first, p[0].second) else path.lineTo(p[0].first, p[0].second)
            for (i in 1 until p.size step 3) {
                path.cubicTo(p[i].first, p[i].second, p[i + 1].first, p[i + 1].second, p[i + 2].first, p[i + 2].second)
            }
        }
        path.close()
        return Outline.Generic(path)
    }
}

/** A line exactly one pixel wide just inside [shape]. Goes after a clip to the same shape. */
fun Modifier.hairline(shape: Shape): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    // Half of the stroke falls outside and is clipped away.
    onDrawWithContent {
        drawContent()
        drawOutline(outline, Ios.hairline, style = Stroke(2f))
    }
}

/** What Home shows of [apps]. Work apps, second copies and repeats of one app stay in the App Library and Search. */
fun homeApps(apps: List<InstalledApp>, copies: Boolean): List<InstalledApp> =
    if (copies) apps else apps.filter { it.user == null }.distinctBy { it.packageName to it.label.lowercase() }
