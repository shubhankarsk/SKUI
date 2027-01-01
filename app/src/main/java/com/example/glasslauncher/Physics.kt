package com.example.glasslauncher

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** A spring described the way Apple does: [response] is roughly how long it takes, in seconds. */
fun <T> iosSpring(response: Float, damping: Float, speed: Float = 1f): SpringSpec<T> {
    val pace = (2.0 * PI / response).toFloat() * speed
    return spring(dampingRatio = damping, stiffness = pace * pace)
}

/**
 * The same for motion measured from 0 to 1. Compose normally stops a spring once it is within a hundredth of
 * the end and jumps the rest, which on a full screen card is a visible snap of 20 pixels. This runs on
 * until what is left is smaller than a pixel.
 */
fun iosFloat(response: Float, damping: Float, speed: Float = 1f): SpringSpec<Float> {
    val pace = (2.0 * PI / response).toFloat() * speed
    return spring(dampingRatio = damping, stiffness = pace * pace, visibilityThreshold = 0.0004f)
}

/**
 * How each move of the system goes. Apple publishes none of these. They are the springs that fit iPadOS 27 as the owner's own iPad
 * recorded it, 60 pictures a second, most of them to within a hundredth of the way (docs/IPAD_MOTION.md). What an iPhone does
 * differently comes from an older recording of one.
 */
object Motion {
    /** An icon growing into its app: there in under a quarter of a second, with no bounce at all. */
    fun open() = iosFloat(0.29f, 1f, speed())
    /** The Home Screen behind an app that has just been left. It is the last thing to come to rest. */
    fun home() = iosFloat(0.56f, 1f, speed())
    /** Back into focus, where nothing has flown away over it. */
    fun focus() = iosFloat(0.32f, 1f, speed())
    /** A sheet that comes up from below, and the dark behind it. */
    fun <T> sheet() = iosSpring<T>(0.33f, 1f, speed())
    /** One page of Settings over another. */
    fun push() = iosFloat(0.29f, 1f, speed())
    /** One page to the next. */
    fun page() = iosSpring<Float>(0.314f, 1f)
    /** Notification Center on its way down, and up again with a long tail. */
    fun arrive() = iosFloat(0.36f, 1f, speed())
    fun leave() = iosFloat(0.42f, 1f, speed())
    /** Control Center is there at once and gone quickly. */
    fun appear() = iosFloat(0.34f, 1f, speed())
    fun vanish() = iosFloat(0.314f, 1f, speed())
    /** A pulled panel springing back up to its place under the released finger, a little too far and back. */
    fun recoil() = iosFloat(0.48f, 0.68f, speed())
    /** The next page of Control Center. */
    fun leaf() = iosFloat(0.39f, 0.78f)
    /** A control opening up into what it holds, and folding again without any play. */
    fun unfold() = iosFloat(0.33f, 0.86f)
    fun fold() = iosFloat(0.26f, 0.95f)
    /** Notifications of one app coming out of their pile, and whatever lies below them making room. */
    fun <T> pile() = iosSpring<T>(0.525f, 0.91f)
    /** The cards of the App Library, each on its own way out of the Dock and back into it. */
    fun card() = iosFloat(0.34f, 0.8f, speed())
    fun cardUp() = iosFloat(0.36f, 0.95f, speed())
    fun cardBack() = iosFloat(0.32f, 0.92f, speed())
    /** The apps of a category or a folder spreading out, and drawing together again. */
    fun spread() = iosFloat(0.48f, 1f, speed())
    fun gather() = iosFloat(0.33f, 0.95f, speed())
    /** The field of "Search or Ask" and what it suggests. */
    fun field() = iosFloat(0.4f, 0.73f)
    fun fall() = iosFloat(0.41f, 0.82f)
    /** How much of its size the Home Screen gives up while something opens over it. */
    const val SINK = 0.065f

    /** How much larger the wallpaper is behind an app. As since iOS 27.3 it draws back to its place while Home returns, slower than the icons come forward. */
    const val PAPER = 0.06f
    private const val DRAWS_BACK = 0.92f

    fun drawsBack() = iosFloat(DRAWS_BACK, 1f, speed())

    /** The size of the wallpaper [ms] after an app was let go. */
    fun paper(ms: Float): Float = 1f + PAPER * left(ms / 1000f * speed(), DRAWS_BACK, 1f)

    private fun speed() = LauncherState.prefs.animationSpeed
}

/**
 * How much is left of a way, from 1 to 0, [t] seconds after setting off on a spring of [response] and [damping]. [push] is how fast it is
 * already going, in ways a second, and less than nothing towards the end. For moves that several windows draw from one clock.
 */
internal fun left(t: Float, response: Float, damping: Float, push: Float = 0f): Float {
    if (t <= 0f) return 1f
    val pace = 2f * PI.toFloat() / response
    if (damping > 0.999f) return exp(-pace * t) * (1f + (push + pace) * t)
    val swing = pace * sqrt(1f - damping * damping)
    return exp(-damping * pace * t) * (cos(swing * t) + (push + damping * pace) / swing * sin(swing * t))
}

/** Lists on iOS lose a five-hundredth of their speed every millisecond, however fast they were going. */
private val glide = exponentialDecay<Float>(frictionMultiplier = 0.477f, absVelocityThreshold = 12f)

private object IosFling : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (abs(initialVelocity) < 40f) return initialVelocity
        var left = initialVelocity
        var before = 0f
        AnimationState(initialValue = 0f, initialVelocity = initialVelocity).animateDecay(glide) {
            val step = value - before
            before = value
            left = velocity
            // Out of content: what speed remains goes into the bounce.
            if (abs(step - scrollBy(step)) > 0.5f) cancelAnimation() else if (!isRunning) left = 0f
        }
        return left
    }
}

/** How a list let go of keeps moving. */
fun iosFling(): FlingBehavior = IosFling

/** How far a list that has run out of content gives, for a finger that has moved [pull] past the end. */
fun rubber(pull: Float, length: Float): Float {
    if (length <= 0f) return 0f
    return sign(pull) * (1f - 1f / (abs(pull) * 0.55f / length + 1f)) * length
}

/** The finger movement that [rubber] turned into [shown], for catching a list that is still bouncing. */
fun unrubber(shown: Float, length: Float): Float {
    if (length <= 0f) return 0f
    val part = (abs(shown) / length).coerceAtMost(0.95f)
    return sign(shown) * (1f / (1f - part) - 1f) * length / 0.55f
}

private class RubberBand(private val scope: CoroutineScope, private val vertical: Boolean, private val top: Boolean) : NestedScrollConnection {
    val shift = Animatable(0f)
    var length = 1f
    private var pull = 0f

    private fun along(offset: Offset) = if (vertical) offset.y else offset.x
    private fun offsetOf(amount: Float) = if (vertical) Offset(0f, amount) else Offset(amount, 0f)
    private fun along(velocity: Velocity) = if (vertical) velocity.y else velocity.x
    private fun velocityOf(amount: Float) = if (vertical) Velocity(0f, amount) else Velocity(amount, 0f)

    private fun move(amount: Float) {
        pull += amount
        val shown = rubber(pull, length)
        // At once, so the list never trails the finger by a frame.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { shift.snapTo(shown) }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val amount = along(available)
        if (source != NestedScrollSource.UserInput || amount == 0f) return Offset.Zero
        // A new touch catches the list where it is, mid-bounce.
        if (pull == 0f && abs(shift.value) > 1f) pull = unrubber(shift.value, length)
        if (pull == 0f || sign(amount) == sign(pull)) return Offset.Zero
        // Coming back uses up the stretch before the content moves again.
        val used = if (abs(amount) > abs(pull)) -pull else amount
        move(used)
        return offsetOf(used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        val amount = along(available)
        if (source != NestedScrollSource.UserInput || amount == 0f || amount > 0f && !top) return Offset.Zero
        move(amount)
        return offsetOf(amount)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (pull == 0f) return Velocity.Zero
        pull = 0f
        val speed = along(available)
        scope.launch { shift.animateTo(0f, iosSpring(0.5f, 1f), speed * 0.35f) }
        return velocityOf(speed)
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val speed = along(available)
        if (abs(speed) < 60f) return Velocity.Zero
        // Arriving at the end with speed left over, it runs on into the bounce with all of it, and takes longer to come back.
        scope.launch { shift.animateTo(0f, iosSpring(0.65f, 1f), speed.coerceIn(-9000f, 9000f)) }
        return velocityOf(speed)
    }
}

/** Gives a scrolling list iOS's rubber-band edges in place of Android's stretch. In a sheet a pull at the [top] belongs to the sheet. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Bouncy(modifier: Modifier = Modifier, vertical: Boolean = true, top: Boolean = true, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val band = remember(top) { RubberBand(scope, vertical, top) }
    Box(
        modifier
            .onSizeChanged { band.length = (if (vertical) it.height else it.width).toFloat().coerceAtLeast(1f) }
            .nestedScroll(band)
            // Moves by placement, so that glass inside keeps lining up with what is behind it.
            .offset {
                val by = band.shift.value.roundToInt()
                if (vertical) IntOffset(0, by) else IntOffset(by, 0)
            }
    ) {
        CompositionLocalProvider(LocalOverscrollConfiguration provides null, content = content)
    }
}

/**
 * How fast a finger is as it lets go. One that came to rest before that lets go at no speed at all, however fast it was: a gesture is not told of the finger
 * coming up, and would otherwise go on with the speed of its last movement, however long ago that was.
 */
internal class FingerSpeed {
    private val tracker = VelocityTracker()
    private var movedAt = 0L

    fun addPosition(time: Long, position: Offset) {
        tracker.addPosition(time, position)
        movedAt = time
    }

    fun resetTracking() = tracker.resetTracking()

    fun calculateVelocity(): Velocity = if (SystemClock.uptimeMillis() - movedAt > REST) Velocity.Zero else tracker.calculateVelocity()

    private companion object {
        const val REST = 80L
    }
}

/** As wide as [wide] says at each moment. Only the places of things are worked out again while it moves, and nothing is built anew. */
internal fun Modifier.asWide(wide: () -> Dp): Modifier = layout { thing, room ->
    val across = wide().roundToPx().coerceIn(0, room.maxWidth)
    val placed = thing.measure(room.copy(minWidth = across, maxWidth = across))
    layout(across, placed.height) { placed.place(0, 0) }
}

/** Keeps [space] free on the right in the same way. */
internal fun Modifier.freeAtEnd(space: () -> Dp): Modifier = layout { thing, room ->
    val left = space().roundToPx().coerceIn(0, room.maxWidth)
    val placed = thing.measure(room.copy(minWidth = (room.minWidth - left).coerceAtLeast(0), maxWidth = room.maxWidth - left))
    layout((placed.width + left).coerceAtLeast(room.minWidth), placed.height) { placed.place(0, 0) }
}
