package com.example.glasslauncher

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.session.MediaController
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The volume buttons. On SKUI's own screens the level shows in the island, and Samsung's volume panel stays away because the press never reaches it. In other apps the
 * buttons go to Samsung, unless their owner has them given to SKUI Panels first: see [over].
 */
object VolumeKeys {
    var showing by mutableStateOf(false)
        private set
    var level by mutableFloatStateOf(0f)
        private set

    /** Android has not let SKUI change the volume over other apps even once, so the buttons are Samsung's again. */
    var refused by mutableStateOf(false)
        private set
    /** A slider for the volume is in view, and moves instead of the island. */
    var inPanel = false
        set(value) {
            field = value
            if (value) showing = false
        }
    private val main = Handler(Looper.getMainLooper())
    private val hide = Runnable { showing = false }

    /** The button that is held down over another app and was taken, and what goes on as long as it is. */
    private var held = 0
    private var again: Runnable? = null
    private var worked = false
    private var failed = 0

    private fun wayOf(event: KeyEvent): Int? = when (event.keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE
        KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER
        else -> null
    }

    private fun show(audio: AudioManager) {
        level = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        LoudPhone.changed()
        if (inPanel) return
        showing = true
        main.removeCallbacks(hide)
        main.postDelayed(hide, 1700L)
    }

    /** Takes a press of a volume button. Returns false when Android should have it after all. */
    fun take(context: Context, event: KeyEvent): Boolean {
        val way = wayOf(event) ?: return false
        val audio = context.getSystemService(AudioManager::class.java)
        // During a call the buttons belong to the call.
        if (!LauncherState.prefs.showIsland || audio.mode != AudioManager.MODE_NORMAL) return false
        // A held button repeats this.
        if (event.action == KeyEvent.ACTION_DOWN) {
            runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, way, 0) }
            show(audio)
        }
        return true
    }

    /**
     * The same over any other app, where Android asks SKUI Panels first. Nothing but the two volume buttons is looked at. [free] says whether they are SKUI's to take
     * just now, and [player] is what plays music. A button whose press was taken is let go of here as well, or the app would hear half of it.
     */
    fun over(context: Context, event: KeyEvent, player: MediaController?, free: () -> Boolean): Boolean {
        val way = wayOf(event) ?: return false
        if (event.action == KeyEvent.ACTION_UP) {
            if (held != event.keyCode) return false
            letGo()
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (held == event.keyCode) return true
        letGo()
        val audio = context.getSystemService(AudioManager::class.java)
        if (refused || !free() || !ours(audio, player)) return false
        held = event.keyCode
        step(audio, way, player)
        // Android repeats a held button only for the app below, which does not get this one.
        again = object : Runnable {
            private var times = 0
            override fun run() {
                if (held == 0 || ++times > 60) return
                step(audio, way, player)
                main.postDelayed(this, 90L)
            }
        }.also { main.postDelayed(it, 420L) }
        return true
    }

    fun letGo() {
        held = 0
        again?.let { main.removeCallbacks(it) }
        again = null
    }

    /** Calls, ringing and alarms keep the buttons, and so does music that plays on another device. */
    private fun ours(audio: AudioManager, player: MediaController?): Boolean {
        if (audio.mode != AudioManager.MODE_NORMAL || audio.isVolumeFixed) return false
        val loud = setOf(AudioAttributes.USAGE_ALARM, AudioAttributes.USAGE_NOTIFICATION_RINGTONE, AudioAttributes.USAGE_VOICE_COMMUNICATION)
        if (runCatching { audio.activePlaybackConfigurations.any { it.audioAttributes.usage in loud } }.getOrDefault(false)) return false
        return player?.playbackInfo?.playbackType != MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
    }

    private fun step(audio: AudioManager, way: Int, player: MediaController?) {
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val atEnd = if (way == AudioManager.ADJUST_RAISE) before >= audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) else before <= 0
        runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, way, 0) }
        show(audio)
        if (atEnd) return
        if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != before) {
            worked = true
            return
        }
        // Some versions of Android let only what can be seen change the volume. The player may do it in SKUI's place.
        runCatching { player?.adjustVolume(way, 0) }
        main.postDelayed({
            if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != before) worked = true else if (!worked && ++failed >= 2) {
                refused = true
                letGo()
            }
            show(audio)
        }, 90L)
    }

    /** Another try, when its owner switches it on. */
    fun anew() {
        refused = false
        worked = false
        failed = 0
    }
}
