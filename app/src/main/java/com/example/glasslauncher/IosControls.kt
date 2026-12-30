package com.example.glasslauncher

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** For those who turned haptics off. */
private object NoHaptics : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

/** Everything inside taps at the finger only if Settings allows it. */
@Composable
internal fun Feel(content: @Composable () -> Unit) {
    val real = LocalHapticFeedback.current
    CompositionLocalProvider(LocalHapticFeedback provides if (LauncherState.prefs.haptics) real else NoHaptics) { content() }
}

/** Whether a finger is on something, known the moment it lands. */
internal class Touch {
    var down by mutableStateOf(false)
        internal set
}

/**
 * Tells [touch] about a finger at once. A button in a page that scrolls normally waits a tenth of a second first, in case the
 * finger is about to scroll, and that wait is what makes a screen feel slow. Nothing is taken from the button here.
 */
internal fun Modifier.touches(touch: Touch): Modifier = pointerInput(touch) {
    awaitEachGesture {
        val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        touch.down = true
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id } ?: break
                if (!change.pressed || (change.position - first.position).getDistance() > viewConfiguration.touchSlop) break
            }
        } finally {
            touch.down = false
        }
    }
}

@Composable
fun IosSwitch(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    val track by animateColorAsState(
        if (checked) Color(0xFF34C759) else Color(0xFF787880).copy(alpha = 0.36f), label = "switch_track"
    )
    val thumb by animateDpAsState(
        if (checked) 22.dp else 2.dp, spring(dampingRatio = 0.8f, stiffness = 600f), label = "switch_thumb"
    )
    Box(
        modifier = Modifier
            .width(51.dp)
            .height(31.dp)
            .clip(CircleShape)
            .background(track)
            .toggleable(
                value = checked,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
                onValueChange = onChange
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier
                .offset(x = thumb)
                .size(27.dp)
                .shadow(2.dp, CircleShape)
                .background(Color.White, CircleShape)
        )
    }
}

/** Thin track with a round white knob. [value] and the reported value run from 0 to 1. */
@Composable
fun IosSlider(value: Float, label: String, onChange: (Float) -> Unit) {
    val latest by rememberUpdatedState(onChange)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                val knob = 28.dp.toPx()
                awaitEachGesture {
                    var change = awaitFirstDown()
                    do {
                        latest(((change.position.x - knob / 2) / (size.width - knob)).coerceIn(0f, 1f))
                        change.consume()
                        change = awaitPointerEvent().changes.first()
                    } while (change.pressed)
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val knobX = (maxWidth - 28.dp) * value.coerceIn(0f, 1f)
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(Color(0xFF787880).copy(alpha = 0.36f), CircleShape)
        )
        Box(
            Modifier
                .width(knobX + 14.dp)
                .height(4.dp)
                .background(Color(0xFF0A84FF), CircleShape)
        )
        Box(
            Modifier
                .offset(x = knobX)
                .size(28.dp)
                .shadow(3.dp, CircleShape)
                .background(Color.White, CircleShape)
        )
    }
}
