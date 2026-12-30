package com.example.glasslauncher

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/** What iPhone asks for, too: the name three times alone, then as it is really used. */
private val phrases = listOf(
    "Say “Hey Siri”", "Say “Hey Siri” again", "Say “Hey Siri” one more time", "Say “Hey Siri, how’s the weather?”", "Say “Hey Siri, set a timer for three minutes”"
)

private val strandColors = listOf(Color(0xFFFF8A3D), Color(0xFFFF4F8B), Color(0xFF5B7CFF), Color(0xFF45D6FF))

/** From nothing, 0, to a raised voice, 1. */
internal fun loudness(sound: ShortArray): Float {
    var sum = 0f
    for (value in sound) sum += value.toFloat() * value
    val decibels = 20f * log10(sqrt(sum / sound.size).coerceAtLeast(1f))
    return ((decibels - 30f) / 45f).coerceIn(0f, 1f)
}

/**
 * Learns how the owner says "Hey Siri". Only what the network makes of the five phrases is kept, as numbers, never
 * the sound. [onEnd] tells whether it was finished.
 */
@Composable
internal fun HeySiriSetup(onEnd: (Boolean) -> Unit) {
    val context = LocalContext.current
    var started by remember { mutableStateOf(false) }
    val takes = remember { ArrayList<FloatArray>() }
    var count by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf("") }
    val loud = remember { mutableFloatStateOf(0f) }
    val shake = remember { Animatable(0f) }
    var missed by remember { mutableIntStateOf(0) }
    val done = count >= phrases.size

    BackHandler { onEnd(false) }
    // The listening in the background would hear the same phrases and open Siri over this.
    DisposableEffect(Unit) {
        val me = Any()
        HeySiri.hold(me)
        onDispose { HeySiri.release(me) }
    }
    if (started && !done) DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val learner = runCatching { Learner(HeySiri.wake(context)) }.getOrNull()
        var open = true
        var ready = 0L
        val microphone = learner?.let {
            Microphone(
                each = { piece ->
                    val level = loudness(piece)
                    val heard = learner.hear(piece)
                    val take = if (heard == Learner.Heard.Name) learner.take() else null
                    main.post {
                        if (!open) return@post
                        loud.floatValue = level
                        val now = System.nanoTime()
                        // One phrase counts once, and the end of the longer ones is not another try.
                        if (now < ready) return@post
                        if (take != null) {
                            takes.add(take)
                            count++
                            hint = ""
                            ready = now + 1_600_000_000L
                        } else if (heard == Learner.Heard.Else) {
                            missed++
                            hint = "I didn’t catch that. Try again."
                            ready = now + 500_000_000L
                        }
                    }
                },
                broken = { main.post { if (open) failed = "The microphone stopped. Go back and try again." } }
            )
        }
        if (microphone?.start() != true) failed = "The microphone is not available right now."
        onDispose {
            open = false
            microphone?.stop()
            loud.floatValue = 0f
        }
    }
    LaunchedEffect(missed) {
        if (missed == 0) return@LaunchedEffect
        shake.snapTo(1f)
        shake.animateTo(0f, tween(420))
    }
    LaunchedEffect(done) {
        if (!done) return@LaunchedEffect
        val saved = runCatching { Owner(takes.toList()).write(HeySiri.voiceFile(context)) }.isSuccess
        if (!saved) failed = "This could not be saved."
    }

    Column(
        Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(24.dp))
        AnimatedContent(
            targetState = if (!started) -1 else count,
            transitionSpec = { fadeIn(tween(260, 120)) togetherWith fadeOut(tween(160)) }, label = "hey_siri_step",
            modifier = Modifier.fillMaxWidth()
        ) { step ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(48.dp))
                if (step >= phrases.size) Box(Modifier.size(64.dp).background(Color(0xFF30D158), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
                } else if (step < 0) SiriOrb(64.dp) else Spacer(Modifier.height(64.dp))
                Spacer(Modifier.height(28.dp))
                Text(
                    if (step < 0) "Set Up “Hey Siri”" else if (step >= phrases.size) "“Hey Siri” Is Ready" else phrases[step],
                    color = Color.White, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer { translationX = sin(shake.value * 6f * PI.toFloat()) * shake.value * 10.dp.toPx() }
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    if (step < 0) "This teaches Siri how you say it. Go somewhere quiet and speak the way you normally would. SKUI keeps no recording, only what it learned from your voice, and only on this phone."
                    else if (step >= phrases.size) "Siri comes up when you say “Hey Siri”. If it misses you or comes up uncalled, change Sensitivity."
                    else hint.ifEmpty { "${step + 1} of ${phrases.size}" },
                    color = Color(0xFF98989F), fontSize = 17.sp, lineHeight = 22.sp, textAlign = TextAlign.Center
                )
            }
        }
        if (failed.isNotEmpty()) Text(
            failed, color = Color(0xFFFF9F0A), fontSize = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp)
        )
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (started && !done) Strands({ loud.floatValue }, Modifier.fillMaxWidth().height(150.dp))
        }
        Row(Modifier.padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(phrases.size) {
                Box(Modifier.size(8.dp).background(if (it < count) Color.White else Color(0xFF3A3A3C), CircleShape))
            }
        }
        if (!started || done) Wide(if (done) "Done" else "Continue", Color(0xFF0A84FF), Color.White) {
            if (done) onEnd(HeySiri.taught(context)) else started = true
        }
        if (!done) Wide(if (started) "Cancel" else "Not Now", Color.Transparent, Color(0xFF0A84FF)) { onEnd(false) }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Wide(label: String, back: Color, front: Color, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(50.dp).clip(CircleShape).background(back)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = front, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Siri's coloured waves, moved by the voice. */
@Composable
private fun Strands(loud: () -> Float, modifier: Modifier) {
    val swing = remember { Swing() }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos {
            swing.tick(it, loud())
            frame = it
        }
    }
    Canvas(modifier) {
        if (frame < 0L) return@Canvas
        val middle = size.height / 2f
        val high = size.height * 0.46f
        strandColors.forEachIndexed { index, color ->
            val tall = high * (0.05f + 0.95f * swing.level) * (1f - 0.16f * index)
            val path = Path()
            for (side in intArrayOf(1, -1)) {
                val steps = 48
                for (i in 0..steps) {
                    val x = (if (side > 0) i else steps - i) / steps.toFloat()
                    val from = x * 2f - 1f
                    val bell = (1f - from * from).let { it * it }
                    val y = middle - side * tall * bell * (0.55f + 0.45f * sin(from * (3.2f + index * 0.9f) + swing.turns[index]))
                    if (side > 0 && i == 0) path.moveTo(x * size.width, y) else path.lineTo(x * size.width, y)
                }
            }
            path.close()
            drawPath(path, Brush.horizontalGradient(listOf(color.copy(alpha = 0f), color.copy(alpha = 0.6f), color.copy(alpha = 0f))), blendMode = BlendMode.Screen)
        }
    }
}
