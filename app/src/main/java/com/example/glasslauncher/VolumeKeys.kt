package com.example.glasslauncher

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The volume buttons on SKUI's own screens. The level shows in the island, and Samsung's volume panel stays
 * away because the press never reaches it. In other apps Android hands the buttons to those apps instead.
 */
object VolumeKeys {
    var showing by mutableStateOf(false)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    private val main = Handler(Looper.getMainLooper())
    private val hide = Runnable { showing = false }

    /** Takes a press of a volume button. Returns false when Android should have it after all. */
    fun take(context: Context, event: KeyEvent): Boolean {
        val way = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE
            KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER
            else -> return false
        }
        val audio = context.getSystemService(AudioManager::class.java)
        // During a call the buttons belong to the call.
        if (!LauncherState.prefs.showIsland || audio.mode != AudioManager.MODE_NORMAL) return false
        // A held button repeats this.
        if (event.action == KeyEvent.ACTION_DOWN) {
            runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, way, 0) }
            level = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            showing = true
            main.removeCallbacks(hide)
            main.postDelayed(hide, 1700L)
        }
        return true
    }
}
