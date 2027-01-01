package com.example.glasslauncher

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.pow

/**
 * Every measurement and material that makes a screen read as iOS, in one place. Home, Dock, App Library
 * and island sizes were measured on Apple's own iOS 27 pictures, in points on a 402 point wide iPhone;
 * [pt] turns them into the same share of this phone's width.
 */
object Ios {
    const val SCREEN = 402f

    // Home Screen: 64 point icons, 92.3 apart across and 100.3 down, the first row 89 from the top.
    const val ICON = 64f
    const val HOME_SIDE = 16.4f
    const val HOME_TOP = 81.4f
    /** From the bottom of the Dock up to the bottom of the sixth row. */
    const val HOME_BOTTOM = 172.5f
    const val ICON_GAP = 28.3f
    const val LABEL = 12.5f
    const val LABEL_WIDTH = 84f

    const val DOCK_SIDE = 17f
    const val DOCK_HEIGHT = 104f
    const val DOCK_CORNER = 44f
    /** Brings four Dock icons to 88.3 points apart. */
    const val DOCK_INSET = 7.4f
    const val DOCK_BOTTOM = 15.5f
    const val SEARCH_HEIGHT = 29.5f
    const val SEARCH_TO_DOCK = 18f

    /** What every sheet of SKUI's own is made of: its grey, its corners, and how much of the light behind it is left. */
    val SHEET = Color(0xFF1C1C1E)
    val SHEET_CORNER = 38.dp
    const val SHEET_DIM = 0.5f

    /** The corner of every icon, folder and icon-shaped tile, as a share of its width. */
    const val ICON_CORNER = 0.26f

    // App Library: 164.5 point cards, with the same 12 points around and between their icons.
    const val LIBRARY_TOP = 88f
    const val LIBRARY_SIDE = 26f
    const val LIBRARY_GAP = 21f
    const val LIBRARY_ROW_GAP = 15.5f
    const val LIBRARY_FIRST = 32f
    const val LIBRARY_ICON = 64f
    const val LIBRARY_MINI = 25.5f
    const val LIBRARY_MINI_GAP = 6.4f
    const val LIBRARY_CORNER = 28f

    // The open island: 14 points from the sides, black, then clear over its last stretch.
    const val ISLAND_WIDTH = 374f
    const val ISLAND_CORNER = 46f
    const val ISLAND_CLEAR = 90f

    // Control Center, measured on an iPhone: 68.6 point cells, 84.4 apart both ways.
    const val MODULE_SIDE = 39.7f
    const val MODULE_GAP = 15.8f
    const val MODULE_TOP = 135.6f
    /** The middle of its own status line, which moves down from beside the island. */
    const val MODULE_STATUS = 107f
    /** Larger modules. One cell is a circle and one cell across is a capsule. */
    const val MODULE_CORNER = 30f

    // The lock screen and Notification Center.
    const val CLOCK_TOP = 97f
    const val CLOCK_HIGH = 96.6f
    /** How much taller the clock can be pulled. */
    const val CLOCK_REACH = 250f
    // The widgets of the lock screen: four round ones, or wide ones that take the place of two.
    const val PIECE = 72f
    const val PIECE_GAP = 13f
    /** From the foot of the screen to widgets that stand over the corner buttons. */
    const val WIDGETS_LOW = 122f
    const val CORNER_BUTTON = 57f
    /** From the side of the screen to the middle of the flashlight and camera buttons, and up from the bottom. */
    const val CORNER_SIDE = 78f
    const val CORNER_UP = 75f

    // The menu that a held icon opens.
    const val MENU_WIDTH = 243f
    const val MENU_ROW = 41f
    const val MENU_CORNER = 28f

    // Widgets, notifications and the player.
    const val WIDGET_CORNER = 26f
    const val CARD_CORNER = 26f
    const val CARD_SIDE = 16f
    const val CARD_INSET = 13f
    const val CARD_GAP = 8f
    const val CARD_ICON = 39f
    /** The round glass button beside a heading, and whatever stands in one row with it. */
    const val NOTICE_BUTTON = 32f

    // The iPhone's materials lighten what is behind them. That only leaves white text readable while the
    // photo is not too bright itself, so the brighter it is, the more they darken instead.

    /** The one material of Control Center: a flat film over the blurred screen, never a lens. */
    val module: Color get() = Color.White.copy(alpha = GlassMix.film(0.3f - 0.16f * LauncherState.light))

    /** How much the whole screen darkens behind Control Center and Search. */
    val panelDim: Float get() = 0.5f + 0.12f * LauncherState.light

    /** A switched-off button lying on a module. */
    val moduleButton = Color.White.copy(alpha = 0.18f)

    /** What a slider is filled with. Brightness and volume share it. */
    val moduleFill = Color.White

    val hairline = Color.White.copy(alpha = 0.22f)
}

/** [points] on an iPhone, as the same share of this screen. */
@Composable
fun pt(points: Float): Dp = pointsOn(LocalConfiguration.current.smallestScreenWidthDp, points).dp

/** The same in dp, for a screen that is [narrow] dp across. */
internal fun pointsOn(narrow: Int, points: Float): Float = points * (narrow / Ios.SCREEN).coerceIn(0.8f, 1.35f)

/** Text as large as [points] on an iPhone, for words that belong to a fixed layout. */
@Composable
fun ptText(points: Float): TextUnit {
    val size = pt(points)
    return with(LocalDensity.current) { size.toSp() }
}

/** The size of an iOS icon, unless Settings says otherwise; 60 there means exactly iOS. */
@Composable
fun iconSide(): Dp = pt(Ios.ICON * LauncherState.prefs.iconSize / 60f)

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

/** How far round a corner the light on its rim reaches, from the level edge to the upright one, in parts of its radius. */
private val RIM_LIGHT = listOf(0f to 1f, 0.15f to 0.77f, 0.4f to 0.42f, 0.6f to 0.22f, 0.78f to 0.09f, 1f to 0.02f)

/** That as a brush for a shape [high] pixels tall. Light that comes from the side [leans] further round the corner and down that side, or less far. */
private fun alongRim(radius: Float, high: Float, leans: Float = 0f, colour: (Float) -> Color): Brush {
    val part = (radius / high.coerceAtLeast(1f)).coerceIn(0.01f, 0.5f)
    val reach = 1f + 0.8f * leans.coerceIn(-1f, 1f)
    val least = 0.3f * leans.coerceIn(0f, 1f)
    val head = RIM_LIGHT.map { (at, much) -> minOf(at * part * reach, 0.5f) to colour(maxOf(much, least)) }
    val foot = head.reversed().map { (at, c) -> 1f - at to c }
    return Brush.verticalGradient(*(head + foot).toTypedArray(), startY = 0f, endY = high)
}

/** The fine line of light along the edge of glass, see [rimmed]. */
fun Modifier.rim(shape: Shape, strength: Float = 1f): Modifier = rimmed(shape, 1000.dp) { strength }

/**
 * The fine line of light along the edge of glass, measured on an iPad: light is added, a little more than a quarter, where the edge lies level, and less and
 * less of it as the edge turns upright. Added light keeps the colour of what is behind it, which a white line would cover. It moves as the phone is tilted.
 * [deep] glass has a soft light along the inside of that line as well, which elsewhere the lens draws. Goes after a clip.
 */
internal fun Modifier.rimmed(shape: Shape, radius: Dp, deep: Boolean = false, strength: () -> Float): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val corner = minOf(radius.toPx(), size.minDimension / 2f)
    val much = strength()
    fun light(leans: Float) = alongRim(corner, size.height, leans) { Color.White.copy(alpha = (0.3f * it * much).coerceIn(0f, 1f)) }
    val usual = light(0f)
    // Half of it lies outside, where it is cut off.
    val line = Stroke(1.5f * density)
    val inside = if (deep) listOf(4f to 0.2f, 9f to 0.13f, 17f to 0.09f).map { (wide, part) -> Stroke(wide * density) to part } else emptyList()
    onDrawWithContent {
        inside.forEach { (wide, part) -> drawOutline(outline, usual, alpha = part, style = wide, blendMode = BlendMode.Plus) }
        drawContent()
        val leans = GlassLight.direction.x
        if (abs(leans) < 0.03f) {
            drawOutline(outline, usual, style = line, blendMode = BlendMode.Plus)
        } else {
            // Both halves are equally bright in the middle, where they meet.
            clipRect(right = size.width / 2f) { drawOutline(outline, light(-leans), style = line, blendMode = BlendMode.Plus) }
            clipRect(left = size.width / 2f) { drawOutline(outline, light(leans), style = line, blendMode = BlendMode.Plus) }
        }
    }
}

/** Just outside its upright edges the same glass draws a hair of shade, which is all that parts it there from what is around it. Goes before the clip. */
internal fun Modifier.contour(shape: Shape, radius: Dp, strength: () -> Float): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val corner = minOf(radius.toPx(), size.minDimension / 2f)
    val much = strength()
    val shade = alongRim(corner, size.height) { Color.Black.copy(alpha = (0.4f * (1f - it).pow(1.5f) * much).coerceIn(0f, 0.6f)) }
    val line = Stroke(1.1f * density)
    onDrawBehind { drawOutline(outline, shade, style = line) }
}

/**
 * What lies between the glass of a notification and its words. On the iPhone a card is a little lighter
 * than the photo behind it; over a bright photo this darkens it, so that white words stay readable.
 */
fun Modifier.cardFilm(light: Float = LauncherState.light): Modifier = drawBehind {
    // Glass that is tinted itself needs neither.
    val left = 1f - 0.75f * GlassMix.density()
    drawRect(Color.White.copy(alpha = (0.14f - 0.25f * light).coerceAtLeast(0f) * left))
    drawRect(Color.Black.copy(alpha = (0.55f * light - 0.12f).coerceIn(0f, 0.34f) * left))
}

/** What Home shows of [apps]. Work apps, second copies and repeats of one app stay in the App Library and Search. */
fun homeApps(apps: List<InstalledApp>, copies: Boolean): List<InstalledApp> =
    if (copies) apps else apps.filter { it.user == null }.distinctBy { it.packageName to it.label.lowercase() }
