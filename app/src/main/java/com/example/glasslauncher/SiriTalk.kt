package com.example.glasslauncher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** One request and what Siri said to it. */
class Turn(val asked: String) {
    var reply by mutableStateOf<SiriReply?>(null)
}

/**
 * Six points of light in a ring [open] of the way out from [at], for points [u] pixels wide, after [seconds]. The ring
 * creeps round once in eight seconds, while a swell runs round it in less than one. Measured on iPadOS 27.
 */
internal fun DrawScope.ring(at: Offset, u: Float, seconds: Float, open: Float = 1f, clear: Float = 1f) {
    if (clear <= 0.004f) return
    // It was one point until just now.
    if (open < 0.4f) drawCircle(Color.White.copy(alpha = clear), 4.4f * u * (1f - open / 0.4f), at)
    repeat(6) { index ->
        val angle = 60f * index + 45f * seconds - 90f
        val turn = angle * PI.toFloat() / 180f
        val swell = 0.5f + 0.5f * cos(turn - 2f * PI.toFloat() * seconds / 0.87f)
        val radius = (4.4f + (2f + 2.6f * swell * swell * (3f - 2f * swell) - 4.4f) * open.coerceIn(0f, 1f)) * u
        val place = at + Offset(cos(turn), sin(turn)) * (12.7f * u * open)
        val halo = radius * 2.3f
        drawCircle(Brush.radialGradient(0.3f to Color.White.copy(alpha = 0.3f * clear), 1f to Color.Transparent, center = place, radius = halo), halo, place)
        // The larger ones are drawn out a little along the ring.
        val long = radius * (1f + 0.12f * swell * open.coerceIn(0f, 1f))
        rotate(angle, place) { drawOval(Color.White.copy(alpha = clear), place - Offset(radius, long), Size(radius * 2f, long * 2f)) }
    }
}

/** The ring that goes round while Siri thinks, [size] points across. */
@Composable
internal fun ThinkingDots(size: Float) {
    val seconds = rememberSeconds()
    Canvas(Modifier.size(pt(size)).semantics { contentDescription = "Siri is thinking" }) { ring(center, this.size.minDimension / 36f, seconds.floatValue) }
}

/** Seconds since this came on the screen. */
@Composable
internal fun rememberSeconds(): MutableFloatState {
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val began = withFrameNanos { it }
        while (true) withFrameNanos { seconds.floatValue = (it - began) / 1e9f }
    }
    return seconds
}

/**
 * The whole conversation, which pulling the card down opens: what was asked on the right, what Siri said on the
 * left, and a field for whatever comes next. The two arrows fold it back into the card.
 */
@Composable
internal fun SiriTalk(host: SiriFace, top: Dp) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) {
        delay(420L)
        if (host.typing) runCatching { focus.requestFocus() }
    }
    val turns = host.turns
    val thinking = host.phase == SiriPhase.Thinking
    LaunchedEffect(turns.size, turns.lastOrNull()?.reply, thinking) {
        if (turns.isNotEmpty()) list.animateScrollToItem(turns.size)
    }
    fun send() {
        val line = text.trim()
        if (line.isEmpty()) return
        text = ""
        host.submit(line, typed = true)
    }
    Column(Modifier.fillMaxSize().pointerInput(host) { detectTapGestures { host.touch() } }.navigationBarsPadding().imePadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = list, contentPadding = PaddingValues(top = top + pt(62f), bottom = pt(10f)), flingBehavior = iosFling(),
                verticalArrangement = Arrangement.spacedBy(pt(18f)), modifier = Modifier.fillMaxSize()
            ) {
                items(turns.size) { at -> TurnView(host, turns[at], last = at == turns.lastIndex) }
                item { Box(Modifier.fillMaxWidth().height(pt(if (thinking) 34f else 1f)).padding(start = pt(20f))) { if (thinking) ThinkingDots(26f) } }
            }
            Box(Modifier.fillMaxWidth().height(top + pt(58f)).background(Brush.verticalGradient(0.62f to Color.Black, 1f to Color.Transparent)))
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = top + pt(10f), end = pt(19f)).size(pt(37f)).clip(CircleShape).background(Color(0xFF242426))
                    .clickable { host.fold() },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.CloseFullscreen, "Back to the card", Modifier.size(pt(18f)), Color.White) }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = pt(14f), end = pt(14f), top = pt(6f), bottom = pt(10f)).clip(ContinuousShape(pt(23f)))
                .background(Color(0xFF1D1D1F)).padding(start = pt(17f), end = pt(7f), top = pt(7f), bottom = pt(7f)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = text,
                onValueChange = {
                    host.touch()
                    if ('\n' in it) send() else text = it
                },
                textStyle = TextStyle(color = Color.White, fontSize = ptText(17f), lineHeight = ptText(22f)), cursorBrush = siriBrush(1f), maxLines = 5,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.weight(1f).padding(vertical = pt(5f)).focusRequester(focus).semantics { contentDescription = "Ask Siri" },
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) Text("Ask Siri", color = siriDim, fontSize = ptText(17f), maxLines = 1)
                        field()
                    }
                }
            )
            val empty = text.isBlank()
            RoundKey(if (empty) Icons.Rounded.Mic else Icons.Rounded.ArrowUpward, if (empty) "Speak" else "Send", !empty) {
                if (empty) host.listen() else send()
            }
        }
    }
}

@Composable
private fun TurnView(host: SiriFace, turn: Turn, last: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(pt(14f))) {
        Box(Modifier.fillMaxWidth().padding(start = pt(60f), end = pt(16f)), contentAlignment = Alignment.CenterEnd) {
            Text(
                turn.asked, color = Color.White, fontSize = ptText(17f), lineHeight = ptText(22f),
                modifier = Modifier.widthIn(max = pt(300f)).clip(ContinuousShape(pt(20f))).background(Color(0xFF2B2B2D)).padding(horizontal = pt(15f), vertical = pt(9f))
            )
        }
        val reply = turn.reply ?: return@Column
        Text(
            reply.say, color = Color.White, fontSize = ptText(17f), lineHeight = ptText(23f), modifier = Modifier.padding(horizontal = pt(20f))
        )
        val card = reply.card
        // A call or a message that was asked for earlier must not be started again by looking back at it.
        if (card != null && (last || (card !is SiriCard.Calling && card !is SiriCard.Draft && card !is SiriCard.People))) {
            Box(Modifier.padding(horizontal = pt(14f))) { CardView(host, card) }
        }
        if (last && reply.buttons.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = pt(14f)), horizontalArrangement = Arrangement.spacedBy(pt(9f))) {
                reply.buttons.forEach { button -> CardButton(button.label, button.main, Modifier.weight(1f), button.act) }
            }
        }
        Spacer(Modifier.height(pt(1f)))
    }
}
