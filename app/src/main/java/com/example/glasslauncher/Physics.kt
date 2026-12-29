package com.example.glasslauncher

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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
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
 * How each move of the system goes, timed frame by frame on an iPhone. Apple publishes none of these, so
 * they are the springs that fit the recording, to within a frame of a 30 frame video.
 */
object Motion {
    /** An icon growing into its app: there in under a quarter of a second, with no bounce at all. */
    fun open() = iosFloat(0.29f, 1f, speed())
    /** The app falling back into its icon, with the slightest give. */
    fun close() = iosFloat(0.38f, 0.86f, speed())
    /** The Home Screen coming back into focus behind it. */
    fun focus() = iosFloat(0.28f, 1f, speed())
    /** One page to the next. */
    fun page() = iosSpring<Float>(0.314f, 1f)
    fun arrive() = iosFloat(0.4f, 1f, speed())
    fun leave() = iosFloat(0.34f, 1f, speed())
    fun search(open: Boolean) = iosFloat(if (open) 0.32f else 0.28f, 1f, speed())
    /** A pulled panel springing back up to its place under the released finger. */
    fun recoil() = iosFloat(0.42f, 0.86f, speed())
    /** Icons closing in after an unlock, and how much too large they start. */
    const val UNLOCK = 0.26f
    const val UNLOCK_ZOOM = 2f
    /** How much of its size the Home Screen gives up while something opens over it. */
    const val SINK = 0.065f

    private fun speed() = LauncherState.prefs.animationSpeed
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

private class RubberBand(private val scope: CoroutineScope, private val vertical: Boolean) : NestedScrollConnection {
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
        if (source != NestedScrollSource.UserInput || amount == 0f) return Offset.Zero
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
        // Arriving at the end with speed left over: overshoot, then settle.
        scope.launch { shift.animateTo(0f, iosSpring(0.5f, 1f), speed.coerceIn(-9000f, 9000f) * 0.6f) }
        return velocityOf(speed)
    }
}

/** Gives a scrolling list iOS's rubber-band edges in place of Android's stretch. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Bouncy(modifier: Modifier = Modifier, vertical: Boolean = true, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val band = remember { RubberBand(scope, vertical) }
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
