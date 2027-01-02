package com.example.glasslauncher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced

/**
 * Where the icons are that do not stand in Home's grid: in the App Library, in its list and in folders. An app that is opened there grows out of its icon and comes
 * back to it. Before, all that was known was where the finger had been, and the icon came to rest there, beside its place.
 */
internal object Spots {
    class Spot(val key: String) {
        var place: LayoutCoordinates? = null

        /** The icon, in whatever size it is drawn just now, as large as it is at rest. */
        fun seen(): Rect? {
            val here = place?.takeIf { it.isAttached && it.size.width > 0 } ?: return null
            val half = here.size.width / 2f
            val centre = here.localToRoot(Offset(half, half))
            return Rect(centre.x - half, centre.y - half, centre.x + half, centre.y + half)
        }
    }

    private val all = HashSet<Spot>()

    fun add(spot: Spot) = all.add(spot)

    /** With it goes the place on the screen, which would hold on to everything around it. */
    fun remove(spot: Spot) {
        all.remove(spot)
        spot.place = null
    }

    /** The one that was touched last. An app may have several icons here. */
    var chosen: Spot? = null
        private set

    /** The icon of the app [key] that lies nearest to [touch]. One farther off than an icon and its name are long was not meant. */
    fun at(key: String, touch: Offset): Rect? = nearest(key, touch)?.second

    /** The same, and from now on it is the one that the app belongs to. */
    fun choose(key: String, touch: Offset): Rect? = nearest(key, touch).also { chosen = it?.first }?.second

    private fun nearest(key: String, touch: Offset): Pair<Spot, Rect>? = all.mapNotNull { spot -> if (spot.key == key) spot.seen()?.let { spot to it } else null }
        .filter { (_, rect) -> (rect.center - touch).getDistance() < rect.width * 2f || touch.y in rect.top..rect.bottom }.minByOrNull { (it.second.center - touch).getDistance() }

    /** Its icon is under way, and its place is empty meanwhile, as in Home's grid. */
    fun empty(spot: Spot): Boolean = spot === chosen && (Voyage.out?.app?.key == spot.key || Voyage.away == Voyage.LISTED)
}

/** This is the icon of the app [key]. */
@Composable
internal fun Modifier.spot(key: String): Modifier {
    val spot = remember(key) { Spots.Spot(key) }
    DisposableEffect(spot) {
        Spots.add(spot)
        onDispose { Spots.remove(spot) }
    }
    return onPlaced { spot.place = it }.graphicsLayer { alpha = if (Spots.empty(spot)) 0f else 1f }
}
