package com.example.glasslauncher

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** How a card that does not fit above the corner buttons any more waits under the last one that does, in iPhone points: how far the first and the second look out. */
private const val FIRST_PEEK = 8.6f
private const val SECOND_PEEK = 14f
private const val SMALLER = 0.045f

/**
 * Where the notifications lie. Nothing of them ever goes below [line], which is just above the flashlight and the camera: a card that would is held there, slips
 * behind the one before it and is gone two cards later, as on iPadOS 27. And above them is room for the clock, [extra] pixels more of it than it needs, which
 * scrolls away first. So there are two ways the list comes to rest: low on the screen under the whole clock, and right below a small one. On the lock screen
 * low means that only what is new can be seen, and nothing at all if there is nothing new.
 */
internal class Shelf {
    var root: LayoutCoordinates? = null
    var list: LazyListState? = null

    /** From the top of the list, in pixels. */
    var line by mutableFloatStateOf(Float.MAX_VALUE)
    var extra by mutableIntStateOf(0)

    /** How high the head is with the small clock. */
    var head by mutableIntStateOf(0)

    /** By how much more it is with the whole clock, once that has been seen. */
    var grow by mutableIntStateOf(0)

    /** There is nothing to scroll, so a finger that goes up means the whole screen. */
    var bare by mutableStateOf(true)

    /** What has to be added at the end, so that even a short list can be pushed up below the small clock. */
    var filler by mutableIntStateOf(0)

    /** Whether all of that is known. */
    var measured by mutableStateOf(false)

    /** Whether the list stands where it opens. Before that it is not shown, or its first moment would be seen to sort itself. */
    var ready by mutableStateOf(false)
    val sizes = HashMap<Any, Int>()

    fun scrolled(list: LazyListState): Float = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else Float.MAX_VALUE

    /** 1 with the list low on the screen, 0 once it stands below the small clock. */
    fun low(list: LazyListState): Float = if (extra <= 0) 0f else (1f - scrolled(list) / extra).coerceIn(0f, 1f)

    /** How much of the clock there is room for. It keeps its height until the list pushes against it from below, and then gives way by just as much. */
    fun clock(list: LazyListState): Float = if (extra <= 0 || head <= 0) 0f else ((extra - scrolled(list)) / (if (grow > 0) grow else extra)).coerceIn(0f, 1f)
}

/** How far below the [line][Shelf.line] something of [high] pixels would end. */
private fun Shelf.hang(here: LayoutCoordinates?, high: Int): Float {
    val whole = root ?: return 0f
    if (here == null || !here.isAttached || !whole.isAttached) return 0f
    return whole.localPositionOf(here, Offset.Zero).y + high - line
}

/** Brings a [card] that is getting taller all the way above the line, as long as it grows. From low on the screen the whole list comes up first. */
internal suspend fun Shelf.reveal(card: () -> LayoutCoordinates?) {
    val list = list ?: return
    withTimeoutOrNull(1100L) {
        if (extra > 0 && scrolled(list) < extra - 1f) list.animateScrollBy(extra - scrolled(list), iosFloat(0.42f, 1f))
        var calm = 0
        while (calm < 24) {
            withFrameNanos { }
            val here = card() ?: return@withTimeoutOrNull
            val over = hang(here, here.size.height)
            calm = if (over > 0.5f) 0 else calm + 1
            if (over > 0.5f) list.scrollBy((over * 0.3f).coerceAtLeast(1f))
        }
    }
}

/** Holds a card above the line, see [Shelf]. [gap] is what lies between two cards, and [shy] how much of it may be seen yet. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Modifier.onShelf(shelf: Shelf, gap: Dp, shy: (() -> Float)? = null): Modifier {
    // In cards. The place itself is decided as it is laid out, in the very frame in which the list moves. Only size and light follow through this.
    val past = remember { mutableFloatStateOf(0f) }
    val first = pt(FIRST_PEEK)
    val second = pt(SECOND_PEEK)
    val least = pt(56f)
    return this
        .layout { measurable, constraints ->
            val card = measurable.measure(constraints)
            layout(card.width, card.height) {
                val hang = shelf.hang(coordinates, card.height)
                val steps = if (hang <= 0f) 0f else hang / (card.height + gap.toPx())
                if (past.floatValue != steps) past.floatValue = steps
                val out = first.toPx() * steps.coerceAtMost(1f) + (second - first).toPx() * (steps - 1f).coerceIn(0f, 1f)
                card.place(0, if (steps == 0f) 0 else (out - hang).roundToInt())
            }
        }
        .graphicsLayer {
            val steps = past.floatValue
            val seen = shy?.invoke() ?: 1f
            alpha = seen
            if (steps <= 0f) return@graphicsLayer
            val size = 1f - SMALLER * steps.coerceAtMost(2.4f)
            scaleX = size
            scaleY = size
            transformOrigin = TransformOrigin(0.5f, 1f)
            alpha = seen * (1f - soft((steps - 1.45f) / 0.6f))
        }
        .drawWithContent {
            // A tall card would look out above a small one that it lies behind.
            val hidden = (size.height - least.toPx()).coerceAtLeast(0f) * soft((past.floatValue - 0.3f) / 0.6f)
            if (hidden <= 0f) drawContent() else clipRect(top = hidden) { this@drawWithContent.drawContent() }
        }
}

/** For words between the cards, which dissolve instead, as soon as the card below them, [ahead] pixels on, reaches that line. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Modifier.overShelf(shelf: Shelf, ahead: () -> Float = { 0f }): Modifier {
    val past = remember { mutableFloatStateOf(0f) }
    return this
        .layout { measurable, constraints ->
            val words = measurable.measure(constraints)
            layout(words.width, words.height) {
                val gone = ((shelf.hang(coordinates, words.height) + ahead()) / (words.height + 10.dp.toPx())).coerceIn(0f, 1f)
                if (past.floatValue != gone) past.floatValue = gone
                words.place(0, 0)
            }
        }
        .graphicsLayer {
            val gone = past.floatValue
            alpha = 1f - soft(gone * 1.25f)
            val radius = gone * 7.dp.toPx()
            renderEffect = if (radius > 0.5f && gone < 0.99f) BlurEffect(radius, radius, TileMode.Decal) else null
        }
}

/** The head of the list. It stands still until its extra room is used up, and only then goes along. */
internal fun Modifier.shelfHead(shelf: Shelf, list: LazyListState): Modifier = layout { measurable, constraints ->
    val head = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val whole = shelf.clock(list)
    if (whole <= 0f && shelf.head != head.height) shelf.head = head.height
    if (whole >= 1f && shelf.head in 1 until head.height && shelf.grow != head.height - shelf.head) shelf.grow = head.height - shelf.head
    val high = if (shelf.extra > 0 && shelf.head > 0) shelf.head + shelf.extra else head.height
    layout(head.width, high) { head.place(0, shelf.scrolled(list).coerceIn(0f, shelf.extra.toFloat()).roundToInt()) }
}

internal fun Modifier.shelfEnd(shelf: Shelf): Modifier = layout { measurable, constraints ->
    val nothing = measurable.measure(Constraints.fixed(constraints.maxWidth, shelf.filler))
    layout(nothing.width, nothing.height) { nothing.place(0, 0) }
}

/**
 * Works out the two places in which the list comes to rest, and lets it end in no other, all in pixels. [keys] are its pieces without the head and the end, [view] is as high as
 * the list, [top] and [bottom] are kept free, and [low] is how much of the list shows below the whole clock. On the lock screen that is as much as its first
 * [shows] pieces need, and it opens there. Without [two] places it is an ordinary list.
 */
@Composable
internal fun ShelfKeeper(shelf: Shelf, list: LazyListState, keys: List<Any>, view: Int, top: Int, bottom: Int, gap: Int, low: Int, two: Boolean, active: Boolean, least: Int, shows: Int = -1) {
    val latestKeys by rememberUpdatedState(keys)
    val rests = shows >= 0
    LaunchedEffect(view, top, bottom, gap, low, two, least, shows) {
        if (view <= 0) return@LaunchedEffect
        shelf.line = (view - bottom).toFloat()
        snapshotFlow { Triple(shelf.head, list.layoutInfo, latestKeys) }.collect { (head, info, all) ->
            if (head <= 0) return@collect
            if (shelf.sizes.size > 300) shelf.sizes.clear()
            info.visibleItemsInfo.forEach { shelf.sizes[it.key] = it.size }
            shelf.bare = all.isEmpty()
            val seen = if (rests) all.take(shows).sumOf { (shelf.sizes[it] ?: least) + gap } else low
            val room = if (two && (rests || all.isNotEmpty())) view - bottom - seen - top - head - gap else 0
            shelf.extra = if (room > (if (rests) 0 else least)) room else 0
            val known = all.sumOf { shelf.sizes[it] ?: least }
            shelf.filler = if (shelf.extra == 0) 0 else (view - top - bottom - head - gap * (all.size + 1) - known).coerceAtLeast(0)
            shelf.measured = true
        }
    }
    // It opens with the small clock, and the lock screen with the whole one.
    // Notification Center goes there as it is closed already, or is built, so that with the next pull everything is in its place from the first moment on.
    LaunchedEffect(active, two) {
        if (!active && rests) return@LaunchedEffect
        if (two) {
            // The head is measured first, and it is not there while the list stands further down.
            if (!shelf.measured && list.firstVisibleItemIndex > 0) list.scrollToItem(0)
            withTimeoutOrNull(if (active) 500L else 4000L) { snapshotFlow { shelf.measured }.first { it } }
            if (shelf.extra > 0 && !rests) list.scrollToItem(0, shelf.extra)
        }
        shelf.ready = true
    }
    LaunchedEffect(list, two) {
        if (!two) return@LaunchedEffect
        var before = 0f
        var up = true
        snapshotFlow { list.isScrollInProgress to shelf.scrolled(list) }.collect { (moving, now) ->
            if (moving) {
                if (now != before) up = now > before
                before = now
                return@collect
            }
            val whole = shelf.extra.toFloat()
            if (whole <= 0f || now < 1.5f || now > whole - 1.5f) return@collect
            // Between the finger and the throw that follows it nothing moves for a moment.
            delay(48L)
            if (list.isScrollInProgress || shelf.scrolled(list) != now) return@collect
            // Wherever it is let go in between, it goes on to the end that it was on its way to.
            val on = if (up) now > whole * 0.14f else now > whole * 0.86f
            list.glideBy(if (on) whole - now else -now)
        }
    }
}

/** Glides on by [far] pixels, unless a finger takes hold of the list meanwhile. */
private suspend fun LazyListState.glideBy(far: Float) {
    try {
        animateScrollBy(far, iosFloat(0.5f, 1f))
    } catch (stopped: CancellationException) {
        // Only the glide was stopped, and not whoever asked for it.
        currentCoroutineContext().ensureActive()
    }
}

/** Between the two places a throw does not run out by itself but ends in one of them, with all of its speed. One that comes from further up ends in the upper one. */
internal class ShelfFling(private val shelf: Shelf, private val list: LazyListState, private val usual: FlingBehavior) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val now = shelf.scrolled(list)
        val whole = shelf.extra.toFloat()
        if (whole <= 0f) return with(usual) { performFling(initialVelocity) }
        if (now >= whole - 1f) {
            if (initialVelocity >= 0f) return with(usual) { performFling(initialVelocity) }
            val real = this
            var caught = false
            // The last eight frames of the way belong to the spring that holds it there.
            val watched = object : ScrollScope {
                override fun scrollBy(pixels: Float): Float {
                    val done = real.scrollBy(pixels)
                    caught = shelf.scrolled(list) < whole + abs(pixels) * 8f
                    return if (caught) 0f else done
                }
            }
            val left = with(usual) { watched.performFling(initialVelocity) }
            if (caught) glide(whole - shelf.scrolled(list), left)
            return if (caught) 0f else left
        }
        if (now + initialVelocity * 0.22f > whole * 1.6f) return with(usual) { performFling(initialVelocity) }
        val goal = when {
            initialVelocity > 60f -> whole
            initialVelocity < -60f -> 0f
            else -> if (now > whole / 2f) whole else 0f
        }
        glide(goal - now, initialVelocity)
        return 0f
    }

    private suspend fun ScrollScope.glide(far: Float, speed: Float) {
        // What the end of the list did not let through has not been moved, and must not be moved back either.
        var moved = 0f
        AnimationState(0f, speed).animateTo(far, iosFloat(0.5f, 1f)) { moved += scrollBy(value - moved) }
    }
}
