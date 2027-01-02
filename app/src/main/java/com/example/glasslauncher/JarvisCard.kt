package com.example.glasslauncher

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import com.example.glasslauncher.jarvis.Reply
import com.example.glasslauncher.jarvis.Topic
import com.example.glasslauncher.jarvis.Word
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** His sign: a ring, and a light that goes once round it when he has something to say. [way] is how far it has gone, from 0 to 1. */
@Composable
internal fun JarvisSign(size: Dp, way: Float = 1f) = Canvas(Modifier.size(size).clip(cut(size * Ios.ICON_CORNER))) {
    val s = this.size.minDimension
    val middle = Offset(s / 2f, s / 2f)
    val ring = s * 0.27f
    drawRect(Brush.linearGradient(listOf(Color(0xFF27324A), Color(0xFF0C111C)), Offset.Zero, Offset(s, s)))
    drawCircle(Color(0xFF9CC3FF).copy(alpha = 0.34f), ring, middle, style = Stroke(s * 0.055f))
    val turn = (-0.25f + way) * 2f * PI.toFloat() + 0.8f
    val at = middle + Offset(cos(turn), sin(turn)) * ring
    drawCircle(Brush.radialGradient(listOf(Color(0xFFBFD9FF).copy(alpha = 0.6f), Color.Transparent), at, s * 0.2f), s * 0.2f, at)
    drawCircle(Color.White, s * 0.075f, at)
}

/** What he says, and the three answers he learns from. An alarm is only ever set by the button that names its time. */
@Composable
internal fun JarvisCard(word: Word, text: String, solid: Color?, onReply: (Reply) -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shape = cut(pt(Ios.CARD_CORNER))
    var done by remember(word.matter) { mutableStateOf(false) }
    var words by remember(word.matter) { mutableStateOf(text) }
    val way = remember(word.matter) { Animatable(0f) }
    LaunchedEffect(word.matter) {
        delay(320L)
        way.animateTo(1f, iosFloat(1.1f, 1f))
    }
    val time = remember(word.at) { clockWords(word.at, context.wholeDay()) }

    fun answer(reply: Reply) {
        if (done) return
        done = true
        val set = reply == Reply.Helpful && word.topic == Topic.Alarm
        val rung = set && Jarvis.setAlarm(context, word)
        onReply(reply)
        scope.launch {
            if (set) {
                words = if (rung) "I asked your clock app for $time." else "Your clock app takes no alarms from other apps."
                // The phone itself says when its next alarm is.
                if (rung) repeat(10) {
                    delay(180L)
                    if (Jarvis.rings(word.at)) words = "$time is set. It’s called “Set by Jarvis”."
                }
                delay(1900L)
            } else if (reply == Reply.Never) {
                words = "Understood. You can switch this on again in SKUI Settings."
                delay(2100L)
            }
            onDone()
        }
    }

    Box(
        Modifier.fillMaxWidth().then(if (solid != null) Modifier.clip(shape).background(solid) else Modifier.glass(pt(Ios.CARD_CORNER), gel = false, frost = true, cast = 2.dp)).rim(shape)
    ) {
        Box(Modifier.matchParentSize().cardFilm(glassLight()))
        Column(Modifier.padding(start = pt(Ios.CARD_INSET), end = pt(15f), top = pt(13.5f), bottom = pt(13.5f))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // He comes up with the card, does what goes with his words, and then stands still, since a card may lie there for long.
                var lively by remember(word.matter) { mutableStateOf(true) }
                LaunchedEffect(word.matter) {
                    delay(9000L)
                    lively = false
                }
                JarvisBody(if (done) Mood.Glad else if (word.topic == Topic.Battery) Mood.Care else Mood.Rest, Modifier.size(pt(66f), pt(58f)), lively = lively)
                Spacer(Modifier.width(pt(8f)))
                Column(Modifier.weight(1f)) {
                    Text("Jarvis", color = Color.White, fontSize = ptText(15f), lineHeight = ptText(18f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(words, color = Color.White.copy(alpha = 0.95f), fontSize = ptText(15f), lineHeight = ptText(18f), maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!done) Row(Modifier.fillMaxWidth().padding(top = pt(12f)), horizontalArrangement = Arrangement.spacedBy(pt(7f))) {
                @Composable
                fun button(label: String, reply: Reply, strong: Boolean = false) = Box(
                    Modifier.weight(1f).height(pt(36f)).clip(cut(pt(18f))).background(Color.White.copy(alpha = if (strong) 0.30f else 0.15f)).clickable { answer(reply) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label, color = Color.White, fontSize = ptText(14f), lineHeight = ptText(18f), fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1,
                        textAlign = TextAlign.Center
                    )
                }
                button(if (word.topic == Topic.Alarm) "Set $time" else "Helpful", Reply.Helpful, strong = true)
                button("Not Now", Reply.NotNow)
                button("Never This", Reply.Never)
            }
        }
    }
}
