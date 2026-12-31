package com.example.glasslauncher

import android.content.ContentValues
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import androidx.annotation.RequiresApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

/**
 * SKUI's sounds, at the moments at which an iPhone makes one. None of them is a recording: every one is worked out here from a few sines and a little noise, and
 * the melodies are SKUI's own. They keep quiet on silent and on vibrate, during calls, and wherever Samsung makes a sound at the same moment.
 */
internal enum class Chime(val title: String) { Lock("Lock"), Power("Charging"), Done("Confirmed"), Tick("Timer Dial") }

internal object Chimes {
    private const val RATE = 44_100
    private val work = Executors.newSingleThreadExecutor { task -> Thread(task, "chimes").apply { isDaemon = true } }
    private val tracks = HashMap<Chime, AudioTrack>()
    private var tickedAt = 0L

    /** Whether Samsung makes its own sound when that happens. Null when the phone does not say. */
    fun samsungs(context: Context, chime: Chime): Boolean? {
        val name = when (chime) {
            Chime.Lock -> "lockscreen_sounds_enabled"
            Chime.Power -> "charging_sounds_enabled"
            else -> return false
        }
        val all = context.contentResolver
        val told = listOf<() -> Int>({ Settings.System.getInt(all, name, -1) }, { Settings.Secure.getInt(all, name, -1) }, { Settings.Global.getInt(all, name, -1) })
            .mapNotNull { look -> runCatching(look).getOrNull() }.filter { it >= 0 }
        // Never set means as the phone came, with the sound on.
        return if (told.isEmpty()) null else told.none { it == 0 }
    }

    /** Whether SKUI makes that sound: switched on, and nobody else would make one with it. */
    fun mine(context: Context, chime: Chime): Boolean {
        val prefs = LauncherState.prefs
        return prefs.sounds && !(samsungs(context, chime) ?: !prefs.soundsAlone)
    }

    fun play(context: Context, chime: Chime) {
        if (!LauncherState.prefs.sounds) return
        val now = SystemClock.uptimeMillis()
        if (chime == Chime.Tick) {
            // A fast turn of the dial is a purr, and not a roar.
            if (now - tickedAt < 32L) return
            tickedAt = now
        }
        val app = context.applicationContext
        work.execute {
            val audio = app.getSystemService(AudioManager::class.java)
            if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL || audio.mode != AudioManager.MODE_NORMAL || !mine(app, chime)) return@execute
            runCatching { sound(chime) }
        }
    }

    /** Lets it be heard whatever else is set, for whoever asks for that in Settings. */
    fun hear(chime: Chime) = work.execute { runCatching { sound(chime) } }

    private fun sound(chime: Chime) {
        val track = tracks.getOrPut(chime) { load(pcm(wave(chime))) }
        if (track.playState != AudioTrack.PLAYSTATE_STOPPED) track.stop()
        track.reloadStaticData()
        track.play()
    }

    private fun load(samples: ShortArray): AudioTrack {
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size * 2).build()
        track.write(samples, 0, samples.size)
        return track
    }

    // ---- How they are made ----

    private class Tape(seconds: Float) {
        val line = FloatArray((seconds * RATE).toInt())

        /** A tone of [pitch] from [at] on that dies away in [fades] seconds. Each of [over] is a higher one with it: how many times higher, how loud, and how much sooner it is gone. */
        fun strike(at: Float, pitch: Float, loud: Float, fades: Float, over: List<Triple<Float, Float, Float>> = emptyList(), rise: Float = 0.002f) {
            val from = (at * RATE).toInt()
            (listOf(Triple(1f, 1f, 1f)) + over).forEach { (times, share, sooner) ->
                val turn = 2.0 * PI * pitch * times / RATE
                if (pitch * times > RATE * 0.45f) return@forEach
                for (i in from until line.size) {
                    val t = (i - from) / RATE.toFloat()
                    val left = exp(-t * 5f * sooner / fades)
                    if (left < 0.0006f) break
                    line[i] += (sin(turn * (i - from)) * loud * share * left * min(1f, t / rise)).toFloat()
                }
            }
        }

        /** A short breath of noise around [pitch], as from two small things that touch. */
        fun knock(at: Float, pitch: Float, loud: Float, fades: Float, seed: Int, narrow: Float = 0.35f) {
            val from = (at * RATE).toInt()
            var dice = seed
            var low = 0f
            var band = 0f
            val way = 2f * sin(PI.toFloat() * min(pitch, RATE * 0.16f) / RATE)
            for (i in from until line.size) {
                val t = (i - from) / RATE.toFloat()
                val left = exp(-t * 5f / fades)
                if (left < 0.0006f) break
                dice = dice * 1103515245 + 12345
                val noise = (dice shr 16 and 0x7fff) / 16384f - 1f
                low += way * band
                band += way * (noise - low - narrow * band)
                line[i] += band * loud * left * min(1f, t / 0.0004f)
            }
        }
    }

    private val glass = listOf(Triple(2.01f, 0.32f, 1.7f), Triple(3.02f, 0.13f, 2.6f), Triple(5.4f, 0.05f, 5f))
    private val wood = listOf(Triple(3.94f, 0.28f, 4.2f), Triple(9.3f, 0.07f, 9f))

    /** The sound itself, from -1 to 1. */
    internal fun wave(chime: Chime): FloatArray = when (chime) {
        // A latch: a light click, and right after it the bolt.
        Chime.Lock -> Tape(0.16f).apply {
            knock(0f, 3400f, 0.5f, 0.016f, 7)
            strike(0f, 1650f, 0.16f, 0.018f)
            knock(0.052f, 1250f, 0.62f, 0.032f, 91, narrow = 0.5f)
            strike(0.052f, 232f, 0.5f, 0.075f, listOf(Triple(2.3f, 0.35f, 1.8f)), rise = 0.0012f)
        }.line
        // Two warm glasses a fifth apart, the second while the first still rings.
        Chime.Power -> Tape(1.15f).apply {
            strike(0f, 392f, 0.34f, 0.75f, glass, rise = 0.006f)
            strike(0.105f, 587.33f, 0.36f, 1.0f, glass, rise = 0.006f)
        }.line
        // Up a step and there.
        Chime.Done -> Tape(0.75f).apply {
            strike(0f, 783.99f, 0.27f, 0.22f, glass)
            strike(0.085f, 1174.66f, 0.33f, 0.62f, glass)
        }.line
        Chime.Tick -> Tape(0.02f).apply {
            knock(0f, 2600f, 0.2f, 0.007f, 3)
            strike(0f, 1900f, 0.07f, 0.007f)
        }.line
    }

    private fun pcm(line: FloatArray): ShortArray {
        val last = min(line.size, RATE / 200)
        return ShortArray(line.size) { i ->
            // Soft at the top, and without a click at the end.
            val end = min(1f, (line.size - 1 - i) / last.toFloat())
            (tanh(line[i] * 1.15f) * end * 32_000f).toInt().toShort()
        }
    }

    // ---- Tones for calls, messages and alarms ----

    /** A tone of SKUI's own to choose in Android's settings. */
    internal enum class Tone(val title: String, val folder: String) {
        Glasswork("SKUI Glasswork", Environment.DIRECTORY_RINGTONES), Droplet("SKUI Droplet", Environment.DIRECTORY_NOTIFICATIONS), Pebble("SKUI Pebble", Environment.DIRECTORY_NOTIFICATIONS),
        Daybreak("SKUI Daybreak", Environment.DIRECTORY_ALARMS)
    }

    internal fun wave(tone: Tone): FloatArray = when (tone) {
        Tone.Droplet -> Tape(0.9f).apply {
            strike(0f, 880f, 0.3f, 0.3f, glass)
            strike(0.07f, 1318.51f, 0.34f, 0.7f, glass)
            strike(0.14f, 987.77f, 0.2f, 0.7f, glass)
        }.line
        Tone.Pebble -> Tape(0.55f).apply {
            strike(0f, 698.46f, 0.42f, 0.2f, wood)
            strike(0.12f, 1046.5f, 0.42f, 0.34f, wood)
        }.line
        // Sixteen steps of wood with glass under them, twice, so that it can go round.
        Tone.Glasswork -> Tape(8.32f).apply {
            val steps = listOf(74, 0, 81, 78, 0, 83, 0, 81, 76, 0, 83, 81, 0, 78, 74, 0)
            val lower = listOf(50, 55, 57, 55)
            repeat(4) { bar ->
                steps.forEachIndexed { at, key ->
                    val note = if (bar == 3 && at > 9 && key > 0) key + 5 else key
                    if (note > 0) strike(bar * 2.08f + at * 0.13f, pitch(note), if (at % 4 == 0) 0.4f else 0.3f, 0.42f, wood)
                }
                strike(bar * 2.08f, pitch(lower[bar]), 0.22f, 1.9f, glass, rise = 0.02f)
            }
        }.line
        // It begins as if from far away, and comes nearer.
        Tone.Daybreak -> Tape(15.36f).apply {
            val steps = listOf(62, 69, 74, 78, 81, 78, 74, 69)
            repeat(8) { bar ->
                val near = 0.12f + 0.3f * (bar / 7f)
                steps.forEachIndexed { at, key -> strike(bar * 1.92f + at * 0.24f, pitch(key + if (bar % 4 == 3) 5 else if (bar % 4 == 2) -2 else 0), near, 1.1f, glass, rise = 0.01f) }
                if (bar > 3) strike(bar * 1.92f, pitch(86), near * 0.7f, 0.5f, wood)
            }
        }.line
    }

    private fun pitch(key: Int): Float = 440f * Math.pow(2.0, (key - 69) / 12.0).toFloat()

    /** Puts the tones where Android looks for them. Needs no permission, since they are SKUI's own files. Returns how many are there now. */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun give(context: Context): Int = Tone.entries.count { tone -> runCatching { put(context, tone) }.getOrDefault(false) }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun put(context: Context, tone: Tone): Boolean {
        val store = context.contentResolver
        val all = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val file = tone.title + ".wav"
        val there = store.query(all, arrayOf("_id"), "_display_name=? AND owner_package_name=?", arrayOf(file, context.packageName), null)?.use { it.moveToFirst() } == true
        if (there) return true
        val place: Uri = store.insert(all, ContentValues().apply {
            put("_display_name", file)
            put("title", tone.title)
            put("mime_type", "audio/x-wav")
            put("relative_path", tone.folder)
            put("is_ringtone", if (tone.folder == Environment.DIRECTORY_RINGTONES) 1 else 0)
            put("is_notification", if (tone.folder == Environment.DIRECTORY_NOTIFICATIONS) 1 else 0)
            put("is_alarm", if (tone.folder == Environment.DIRECTORY_ALARMS) 1 else 0)
            put("is_pending", 1)
        }) ?: return false
        val done = runCatching { store.openOutputStream(place)!!.use { it.write(wav(pcm(wave(tone)))) } }.isSuccess
        if (!done) {
            store.delete(place, null, null)
            return false
        }
        store.update(place, ContentValues().apply { put("is_pending", 0) }, null, null)
        return true
    }

    /** A sound file of [samples], with the 44 bytes that every player looks for first. */
    internal fun wav(samples: ShortArray): ByteArray = ByteBuffer.allocate(44 + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()).putInt(36 + samples.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(samples.size * 2)
        samples.forEach { putShort(it) }
    }.array()

    /** For the test: how loud a sound gets. */
    internal fun peak(line: FloatArray): Float = line.maxOf { abs(it) }
}
