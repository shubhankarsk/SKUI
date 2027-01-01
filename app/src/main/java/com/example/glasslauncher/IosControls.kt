package com.example.glasslauncher

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Everything inside taps at the finger only if Settings allows it. */
@Composable
internal fun Feel(content: @Composable () -> Unit) {
    val view = LocalView.current
    val taps = remember(view) { Taps(view) }
    CompositionLocalProvider(LocalHapticFeedback provides taps, LocalTaps provides taps) { Lettered(content) }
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

/** The switch of iOS 26 and later: a long pill with a knob that is wider than it is tall. */
@Composable
fun IosSwitch(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    val taps = LocalTaps.current
    // Both are read while it is drawn and placed, so that a switch on its way builds nothing again.
    val track = animateColorAsState(
        if (checked) Color(0xFF34C759) else Color(0xFF787880).copy(alpha = 0.36f), label = "switch_track"
    )
    val thumb = animateDpAsState(
        if (checked) 23.dp else 2.dp, spring(dampingRatio = 0.8f, stiffness = 600f), label = "switch_thumb"
    )
    Box(
        modifier = Modifier
            .width(62.dp)
            .height(28.dp)
            .clip(CircleShape)
            .drawBehind { drawRect(track.value) }
            .toggleable(
                value = checked,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
                onValueChange = {
                    taps.play(if (it) Tap.On else Tap.Off)
                    onChange(it)
                }
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier
                .offset { IntOffset(thumb.value.roundToPx(), 0) }
                .size(37.dp, 24.dp)
                .shadow(2.dp, CircleShape)
                .background(Color.White, CircleShape)
        )
    }
}

private val KNOB = 38.dp

/**
 * A thin track with a white knob, wider than it is tall. Under the finger the knob grows and becomes a drop of clear glass, through which one sees the track. [value]
 * and the reported value run from 0 to 1, and there is a small dot under each of the [marks].
 */
@Composable
fun IosSlider(value: Float, label: String, marks: List<Float> = emptyList(), onChange: (Float) -> Unit) {
    val latest by rememberUpdatedState(onChange)
    var held by remember { mutableStateOf(false) }
    val taps = LocalTaps.current
    // At its ends, and at each of its marks as the knob comes past.
    TapAtEnds({ held }) { value }
    val mark = marks.indexOfFirst { abs(it - value) < 0.012f }
    LaunchedEffect(mark) { if (held && mark >= 0 && marks[mark] > 0f && marks[mark] < 1f) taps.play(Tap.Step) }
    val glass by animateFloatAsState(if (held) 1f else 0f, spring(dampingRatio = 0.72f, stiffness = 520f), label = "slider_glass")
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                val knob = KNOB.toPx()
                awaitEachGesture {
                    var change = awaitFirstDown()
                    held = true
                    do {
                        latest(((change.position.x - knob / 2) / (size.width - knob)).coerceIn(0f, 1f))
                        change.consume()
                        change = awaitPointerEvent().changes.first()
                    } while (change.pressed)
                    held = false
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val knobX = (maxWidth - KNOB) * value.coerceIn(0f, 1f)
        Box(
            Modifier.fillMaxWidth().height(38.dp).drawBehind {
                val tall = 6.dp.toPx()
                val top = (size.height - tall) / 2f
                drawRoundRect(Color(0xFF787880).copy(alpha = 0.30f), Offset(0f, top), Size(size.width, tall), CornerRadius(tall / 2f))
                drawRoundRect(Color(0xFF0A84FF), Offset(0f, top), Size(knobX.toPx() + KNOB.toPx() / 2f, tall), CornerRadius(tall / 2f))
                marks.forEach { drawCircle(Color(0xFF8E8E93), 1.6.dp.toPx(), Offset(KNOB.toPx() / 2f + it * (size.width - KNOB.toPx()), top + tall + 6.dp.toPx())) }
            }
        )
        Box(
            Modifier
                .offset(x = knobX)
                .size(KNOB, 24.dp)
                .graphicsLayer {
                    scaleX = 1f + 0.34f * glass
                    scaleY = 1f + 0.50f * glass
                }
                .shadow(3.dp, CircleShape)
                .drawBehind {
                    val round = CornerRadius(size.height / 2f)
                    drawRoundRect(Color.White.copy(alpha = (1f - 0.80f * glass).coerceIn(0f, 1f)), cornerRadius = round)
                    // Clear in the middle, with light along its upper and lower edge.
                    val rim = 1.4.dp.toPx()
                    drawRoundRect(
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.75f))),
                        Offset(rim / 2f, rim / 2f), Size(size.width - rim, size.height - rim), CornerRadius((size.height - rim) / 2f),
                        alpha = glass.coerceIn(0f, 1f), style = Stroke(rim)
                    )
                }
        )
    }
}
