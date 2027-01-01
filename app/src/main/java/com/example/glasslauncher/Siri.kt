package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Whether Bixby is up, woken by its own phrase or key. The Dynamic Island shows it while it is. */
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

    /** Bixby put up a window. Its last ones, as it leaves, do not count. Tells whether it has just come. */
    fun heard(context: Context): Boolean {
        if (!on && SystemClock.elapsedRealtime() - ended <= 1500L) return false
        val new = !on
        begin(context)
        return new
    }

    /** The same where SKUI's Siri answers in its place, and the island has nothing to show for Bixby. */
    fun calls(): Boolean {
        if (on || SystemClock.elapsedRealtime() - ended <= 1500L) return false
        passed()
        return true
    }

    fun passed() {
        ended = SystemClock.elapsedRealtime()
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
    Bixby.leaveAlone()
    val tries = listOf(Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(BIXBY), Intent(Settings.ACTION_SETTINGS))
    tries.any { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
}

private const val TYPED = "typed"

/**
 * Calls Siri to listen, or with [typed] to take a written request. On the Home Screen it needs no window of its own.
 * With [overLock] it lights the screen and appears on the locked phone, where it only does what anybody may ask.
 * With [apart] it opens a window even there, which sends away whatever lies over the Home Screen.
 * When Siri has Bixby answer, spoken requests go there instead.
 */
fun Context.openSiri(typed: Boolean = false, overLock: Boolean = false, apart: Boolean = false) {
    if (!typed && LauncherState.prefs.siriBrain == 1) PanelHands.running?.let { return it.callBixby() }
    val home = SiriHost.atHome
    if (home != null && !overLock && !apart) return home.begin(typed)
    SiriActivity.overLock = overLock
    SiriActivity.ours = true
    open(Intent(this, SiriActivity::class.java).putExtra(TYPED, typed).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
}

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

/**
 * Siri over other apps, and behind the side button when SKUI is the digital assistant: a clear window with nothing
 * in it but the drop. Being a real window it may listen and speak, which nothing hidden may do on Android 17.
 */
class SiriActivity : ComponentActivity() {
    private lateinit var siri: SiriHost
    private var begun = 0L
    private var cut = false

    internal companion object {
        /** Set by SKUI itself just before it opens Siri. Other apps can open this window, but not over the lock. */
        var overLock = false
        /** Set along with it. Without it somebody else has opened this window. */
        var ours = false

        /** The parts of Android that open an assistant when its owner presses the side button. */
        private val phone = setOf("android", "com.android.systemui")
    }

    /** Whether this was opened by the owner's hand, as far as Android says: by SKUI, or by the phone itself. */
    private fun trusted(from: Intent): Boolean {
        val mine = ours
        ours = false
        if (mine) return true
        // An app may name anybody here as the one who sent it. Without that claim Android tells the truth.
        from.removeExtra(Intent.EXTRA_REFERRER)
        from.removeExtra(Intent.EXTRA_REFERRER_NAME)
        return referrer?.host in phone
    }

    /** Over the lock only when it was called there. */
    private fun place() {
        val over = overLock
        overLock = false
        begun = SystemClock.elapsedRealtime()
        cut = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(over)
            setTurnScreenOn(over)
        } else {
            @Suppress("DEPRECATION")
            val flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            if (over) window.addFlags(flags) else window.clearFlags(flags)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        place()
        enableEdgeToEdge()
        LauncherState.init(this)
        window.swift()
        siri = SiriHost(this) { close() }
        setContent {
            Lettered { SiriStage(siri, null, rememberIslandTop()) }
        }
        hideBar()
        siri.strange = !trusted(intent)
        siri.begin(intent.getBooleanExtra(TYPED, false))
    }

    /** Called again while it is up: the side button starts a new request. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        place()
        siri.strange = !trusted(intent)
        siri.begin(intent.getBooleanExtra(TYPED, false))
    }

    /** Samsung's status bar lies above every app, and so would run across the answer. */
    private fun hideBar() {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.statusBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBar()
    }

    override fun onResume() {
        super.onResume()
        Front.set(this, true)
        // The screen has only just come on, and Android had stopped this for a moment.
        if (cut) {
            cut = false
            siri.begin()
        }
    }

    override fun onPause() {
        super.onPause()
        Front.set(this, false)
    }

    override fun onStop() {
        super.onStop()
        cut = siri.shown && SystemClock.elapsedRealtime() - begun < 1200L
        siri.stop()
    }

    override fun onDestroy() {
        Front.set(this, false)
        siri.destroy()
        super.onDestroy()
    }

    private fun close() {
        if (isFinishing) return
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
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
