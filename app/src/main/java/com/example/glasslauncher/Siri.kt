package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Whether Siri is up, wherever it was called from. The Dynamic Island shows it while it is. */
object SiriState {
    var on by mutableStateOf(false)
        private set
    private val main = Handler(Looper.getMainLooper())
    private var since = 0L
    private var ended = -10000L

    /** Android does not say when Bixby is done, so this lasts [hold], and longer while a voice is being taken in. */
    fun begin(context: Context, hold: Long = 9000L) {
        val app = context.applicationContext
        if (!on) since = SystemClock.elapsedRealtime()
        on = true
        main.removeCallbacksAndMessages(null)
        main.postDelayed({ rest(app) }, hold)
    }

    private fun rest(app: Context) {
        val hearing = runCatching {
            app.getSystemService(AudioManager::class.java).activeRecordingConfigurations
                .any { it.clientAudioSource == MediaRecorder.AudioSource.VOICE_RECOGNITION }
        }.getOrDefault(false)
        if (hearing && SystemClock.elapsedRealtime() - since < 60000L) main.postDelayed({ rest(app) }, 1500L) else end()
    }

    /** Bixby put up a window. Its last ones, as it leaves, do not count. */
    fun heard(context: Context) {
        if (on || SystemClock.elapsedRealtime() - ended > 1500L) begin(context)
    }

    fun end() {
        main.removeCallbacksAndMessages(null)
        if (on) ended = SystemClock.elapsedRealtime()
        on = false
    }
}

private const val BIXBY = "com.samsung.android.bixby.agent"
private val hues = listOf(
    Color(0xFFFF8A3D), Color(0xFFFF4F8B), Color(0xFFC065FF), Color(0xFF5B7CFF), Color(0xFF45D6FF), Color(0xFFFFC46B)
)

/** The colours around a circle, turned by [phase] of a full turn. The first and last match, so no seam shows. */
private fun turned(phase: Float): List<Color> = List(13) { step ->
    val at = ((step / 12f + phase) % 1f) * hues.size
    val index = at.toInt() % hues.size
    lerp(hues[index], hues[(index + 1) % hues.size], at - at.toInt())
}

/** Bixby's own settings, where its wake phrase is chosen, or Samsung's Settings if it will not open. */
fun Context.openBixbySettings() {
    val tries = listOf(Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(BIXBY), Intent(Settings.ACTION_SETTINGS))
    tries.any { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
}

fun Context.openSiri() =
    open(Intent(this, SiriActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))

/** Bixby's icon offers "speak" and "type" shortcuts. This finds the speaking one by name, or by elimination. */
fun voiceShortcut(names: List<String>): Int {
    val typing = Regex("typ(e|ing)|text|keyboard|chat", RegexOption.IGNORE_CASE)
    val speaking = Regex("voice|speak|talk|say|listen|mic", RegexOption.IGNORE_CASE)
    val clear = names.indexOfFirst { speaking.containsMatchIn(it) && !typing.containsMatchIn(it) }
    if (clear >= 0) return clear
    val rest = names.indices.filter { !typing.containsMatchIn(names[it]) }
    return if (names.size == 2 && rest.size == 1) rest.first() else -1
}

/** Android shares another app's shortcuts only with the default Home app. */
private fun startBixbyVoice(context: Context): Boolean = runCatching {
    val launcher = context.getSystemService(LauncherApps::class.java)
    if (!launcher.hasShortcutHostPermission()) return false
    val query = LauncherApps.ShortcutQuery().setPackage(BIXBY).setQueryFlags(
        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
    )
    val all = launcher.getShortcuts(query, Process.myUserHandle()).orEmpty().filter { it.isEnabled }
    // The app's own id says more than a label that changes with the phone's language.
    val at = voiceShortcut(all.map { it.id }).takeIf { it >= 0 } ?: voiceShortcut(all.map { it.shortLabel?.toString().orEmpty() })
    if (at < 0) return false
    launcher.startShortcut(all[at], null, null)
    true
}.getOrDefault(false)

/**
 * Hands over to Bixby, which does all the listening and answering. Samsung publishes no way to start
 * it, so this uses its speaking shortcut first and its own app last.
 */
fun launchBixby(context: Context): Boolean {
    if (startBixbyVoice(context)) return true
    val manager = context.packageManager
    val tries = listOf(
        Intent(Intent.ACTION_VOICE_COMMAND).setPackage(BIXBY),
        Intent(Intent.ACTION_ASSIST).setPackage(BIXBY),
        Intent().setClassName(BIXBY, "com.samsung.android.bixby.assistanthome.AssistantHomeLauncherActivity"),
        manager.getLaunchIntentForPackage(BIXBY),
        Intent(Intent.ACTION_VOICE_COMMAND)
    )
    return tries.filterNotNull().any { intent ->
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}

/** A clear window over whatever is showing: the edges of the screen glow, then Bixby opens under them. */
class SiriActivity : ComponentActivity() {

    private val main = Handler(Looper.getMainLooper())
    private var handedOver = false
    private var leaving by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SiriGlow(leaving, onGone = { close() }, Modifier.pointerInput(Unit) { detectTapGestures { leaving = true } })
        }
        main.postDelayed({
            if (!isFinishing) {
                handedOver = true
                if (!launchBixby(this)) leaving = true
            }
        }, 480L)
        // Never leaves an invisible window over the phone.
        main.postDelayed({ leaving = true }, 12000L)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Focus comes back when Bixby's panel closes.
        if (hasFocus && handedOver) leaving = true
    }

    override fun onResume() {
        super.onResume()
        Front.set(this, true)
    }

    override fun onPause() {
        super.onPause()
        Front.set(this, false)
    }

    override fun onStop() {
        super.onStop()
        // Bixby opened as a full screen, so there is nothing left to glow around.
        if (handedOver) close()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun close() {
        if (isFinishing) return
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}

@Composable
private fun SiriGlow(leaving: Boolean, onGone: () -> Unit, modifier: Modifier) {
    val arrive = remember { Animatable(0f) }
    val context = LocalContext.current
    LaunchedEffect(leaving) {
        if (leaving) {
            SiriState.end()
            arrive.animateTo(0f, tween(300))
            onGone()
        } else {
            // The island is drawn at rest once, so that Siri can be seen growing out of it.
            withFrameNanos { }
            SiriState.begin(context, 12000L)
            arrive.animateTo(1f, iosFloat(0.6f, 0.72f))
        }
    }
    val endless = rememberInfiniteTransition(label = "siri")
    val turn = endless.animateFloat(0f, 1f, infiniteRepeatable(tween(5200, easing = LinearEasing)), label = "siri_turn")
    Box(modifier.fillMaxSize()) {
        // Wide and soft, then narrow and bright.
        listOf(Triple(34.dp, 26.dp, 0.75f), Triple(14.dp, 7.dp, 0.95f), Triple(4.dp, 1.dp, 1f)).forEach { (wide, soft, strong) ->
            Ring(wide, soft, { strong * arrive.value.coerceIn(0f, 1f) }, { turn.value }) { arrive.value }
        }
        // As in iOS 27, Siri lives in the island. This is the island itself, in front of the glow.
        val inset = rememberTopInset()
        CompositionLocalProvider(LocalGlassPlain provides true) {
            DynamicIsland(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = ((inset - 34.dp) / 2).coerceAtLeast(2.dp))
                    .graphicsLayer { alpha = (arrive.value * 6f).coerceIn(0f, 1f) },
                locked = true
            )
        }
    }
}

/** The colours of Siri along the edge of the island. */
fun siriBrush(strength: Float): Brush = Brush.horizontalGradient(turned(0.1f).map { it.copy(alpha = strength.coerceIn(0f, 1f)) })

/** The orb while Siri is up. It turns, so it is only drawn then. */
@Composable
fun TurningOrb(size: Dp) {
    val turn = rememberInfiniteTransition(label = "orb")
        .animateFloat(0f, 360f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "orb_turn")
    Box(Modifier.graphicsLayer { rotationZ = turn.value }) { SiriOrb(size) }
}

@Composable
private fun Ring(wide: Dp, soft: Dp, alpha: () -> Float, turn: () -> Float, grow: () -> Float) {
    Canvas(
        Modifier.fillMaxSize().graphicsLayer {
            this.alpha = alpha()
            renderEffect = BlurEffect(soft.toPx(), soft.toPx(), TileMode.Decal)
        }
    ) {
        drawRoundRect(
            Brush.sweepGradient(turned(turn()), Offset(size.width / 2f, size.height / 2f)),
            cornerRadius = CornerRadius(46.dp.toPx()),
            style = Stroke((wide.toPx() * grow()).coerceAtLeast(1f))
        )
    }
}

/** The small glowing ball that stands for Siri on buttons. It keeps still, so the Home Screen can rest. */
@Composable
fun SiriOrb(size: Dp) {
    Canvas(Modifier.size(size)) {
        val middle = Offset(this.size.width / 2f, this.size.height / 2f)
        val radius = this.size.minDimension / 2f
        drawCircle(Brush.sweepGradient(turned(0.1f), middle), radius, middle)
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0f)), middle, radius * 0.8f),
            radius * 0.8f, middle
        )
    }
}
