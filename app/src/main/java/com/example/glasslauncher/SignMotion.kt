package com.example.glasslauncher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * How symbols move when what they stand for changes. On an iPhone a symbol is never simply exchanged for another one: the bell swings, its bar is drawn across it, the
 * arrow runs once around the lock, the moon rocks, and everything else gives a little under the finger and springs back. A symbol that waits for the phone lights up in waves.
 *
 * Everything here is worked out from the time alone, and nothing is drawn anew while a symbol stands still. Where the phone has its animations switched off, as its
 * settings for easier viewing do, each of them is at its end at once.
 */
internal object Stir {
    /** How long a bell takes to come to rest, in seconds, and everything else. */
    const val SWINGS = 1.15f
    const val GIVES = 0.5f
    /** How often something rings that goes on ringing, in seconds from one time to the next. */
    const val AGAIN = 1.25f
    /** Where a bell hangs, and where an alarm clock stands, in parts of the symbol's square. */
    val HANGS = TransformOrigin(0.5f, 0.3f)
    val STANDS = TransformOrigin(0.5f, 0.56f)

    /** How far a bell leans over that was struck [s] seconds ago, in degrees. */
    fun swing(s: Float): Float = if (s <= 0f || s >= SWINGS) 0f else 24f * sin(2f * PI.toFloat() * 2.9f * s) * exp(-3.1f * s) * (1f - (s / SWINGS).let { it * it * it })

    /** How far an alarm clock leans over, [s] seconds into one of its rings. In between it stands still for a moment. */
    fun shake(s: Float): Float = if (s <= 0f || s >= 0.78f) 0f else 10f * sin(2f * PI.toFloat() * 8f * s) * sin(PI.toFloat() * s / 0.78f)

    /** The size of a symbol that was touched [s] seconds ago: it gives first, then comes up a little too far. */
    fun give(s: Float): Float = if (s <= 0f || s >= GIVES) 1f else 1f - 0.2f * sin(2f * PI.toFloat() * 2.4f * s) * exp(-6.5f * s)

    /** How much of the way [s] seconds are, out of [all], beginning and ending gently. */
    fun way(s: Float, all: Float): Float = soft(s / all)

    /** How strongly part [at] of a symbol with [parts] parts shines, [turn] of the way through one wave. */
    fun wave(at: Int, parts: Int, turn: Float): Float {
        val crest = turn * (parts + 1.6f) - 0.8f
        return 0.34f + 0.66f * (1f - abs(crest - at)).coerceIn(0f, 1f)
    }
}

/** The symbol of the control [id], which moves as it is switched [on] or off. [waits] is as long as the phone has been asked and has not answered. */
@Composable
internal fun ControlSign(id: String, on: Boolean, waits: Boolean, plain: ImageVector, told: String?, tint: Color, modifier: Modifier) {
    val still = PanelSigns.of(id, on) ?: plain
    val gone = remember { Animatable(1f) }
    var was by remember { mutableStateOf(on) }
    val span = if (id == "ringer") Stir.SWINGS else if (id == "rotation" || id == "sync") 0.62f else Stir.GIVES
    LaunchedEffect(on) {
        if (on == was) return@LaunchedEffect
        gone.snapTo(0f)
        was = on
        gone.animateTo(1f, tween((span * 1000f / LauncherState.prefs.animationSpeed.coerceAtLeast(0.2f)).toInt(), easing = LinearEasing))
    }
    val moves by remember { derivedStateOf { gone.value < 1f } }
    val waves = if (waits) PanelSigns.waves(id) else null
    if (on == was && !moves && waves == null) {
        Icon(still, told, modifier, tint)
        return
    }
    /** Seconds since it was switched. In the very first picture nothing has moved yet. */
    fun since() = if (on != was) 0f else gone.value * span
    Box(modifier.then(if (told != null) Modifier.semantics { contentDescription = told } else Modifier), contentAlignment = Alignment.Center) {
        when {
            waves != null -> {
                val turn = rememberInfiniteTransition(label = "waves").animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "waves")
                waves.forEachIndexed { at, part -> Icon(part, null, Modifier.fillMaxSize().graphicsLayer { alpha = Stir.wave(at, waves.size, turn.value) }, tint) }
            }
            id == "ringer" -> {
                // The bar is drawn across it as it falls silent, and taken off again the same way.
                fun barred() = Stir.way(since(), 0.26f).let { if (on) it else 1f - it }
                Box(Modifier.fillMaxSize().graphicsLayer {
                    rotationZ = Stir.swing(since())
                    transformOrigin = Stir.HANGS
                }) {
                    Icon(PanelSigns.bellBody, null, Modifier.fillMaxSize().graphicsLayer { alpha = 1f - 0.5f * barred() }, tint)
                    // What strikes it is a little behind.
                    Icon(PanelSigns.bellTongue, null, Modifier.fillMaxSize().graphicsLayer {
                        alpha = 1f - barred()
                        rotationZ = 0.5f * (Stir.swing(since() - 0.05f) - Stir.swing(since()))
                        transformOrigin = Stir.HANGS
                    }, tint)
                    Canvas(Modifier.fillMaxSize()) {
                        val unit = size.minDimension / 256f
                        val far = barred()
                        if (far > 0.01f) drawLine(tint, Offset(80f, 80f) * unit, Offset(80f + 96f * far, 80f + 102f * far) * unit, 11f * unit, StrokeCap.Round)
                    }
                }
            }
            id == "rotation" -> {
                Icon(PanelSigns.turnArrow, null, Modifier.fillMaxSize().graphicsLayer { rotationZ = 360f * Stir.way(since(), span) * (if (on) 1f else -1f) }, tint)
                Icon(if (on) PanelSigns.lockShut else PanelSigns.lockOpen, null, Modifier.fillMaxSize().graphicsLayer {
                    scaleX = Stir.give(since())
                    scaleY = scaleX
                }, tint)
            }
            id == "sync" -> Icon(still, null, Modifier.fillMaxSize().graphicsLayer { rotationZ = 180f * (Stir.way(since(), span) - 1f) }, tint)
            else -> Icon(still, null, Modifier.fillMaxSize().graphicsLayer {
                scaleX = Stir.give(since())
                scaleY = scaleX
            }, tint)
        }
    }
}

/** Rings for as long as it stands there with [on], like an alarm clock. */
@Composable
internal fun Modifier.rings(on: Boolean, at: TransformOrigin = Stir.STANDS): Modifier {
    if (!on) return this
    val turn = rememberInfiniteTransition(label = "rings").animateFloat(0f, Stir.AGAIN, infiniteRepeatable(tween((Stir.AGAIN * 1000f).toInt(), easing = LinearEasing)), label = "rings")
    return graphicsLayer {
        rotationZ = Stir.shake(turn.value)
        transformOrigin = at
    }
}

/** Swings once each time [what] changes, and, with [first], also as it appears. */
@Composable
internal fun Modifier.swings(what: Any?, first: Boolean = true): Modifier {
    val gone = remember { Animatable(1f) }
    var was by remember { mutableStateOf(if (first) Unit else what) }
    LaunchedEffect(what) {
        if (what == was) return@LaunchedEffect
        was = what
        gone.snapTo(0f)
        gone.animateTo(1f, tween((Stir.SWINGS * 1000f).toInt(), easing = LinearEasing))
    }
    return graphicsLayer {
        rotationZ = Stir.swing(gone.value * Stir.SWINGS)
        transformOrigin = Stir.HANGS
    }
}
