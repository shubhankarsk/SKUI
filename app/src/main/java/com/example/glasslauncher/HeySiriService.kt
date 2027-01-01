package com.example.glasslauncher

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** SKUI's own listening for "Hey Siri": whether it runs, what it is doing, and the owner's voice. */
object HeySiri {
    /** One line for Settings about what is going on right now. */
    var status by mutableStateOf("Off")
        internal set

    /** Everything on a screen that uses the microphone for Siri. While there is any, nothing else listens. */
    private val busy = HashSet<Any>()
    internal val held: Boolean get() = busy.isNotEmpty()

    fun hold(by: Any) {
        busy.add(by)
        ListenService.running?.review()
    }

    fun release(by: Any) {
        if (busy.remove(by)) ListenService.running?.review()
    }

    internal fun voiceFile(context: Context) = File(context.noBackupFilesDir, "hey_siri_voice")

    fun taught(context: Context): Boolean = voiceFile(context).exists()

    fun forget(context: Context) {
        voiceFile(context).delete()
        LauncherState.update(LauncherState.prefs.copy(heySiri = false))
        sync(context)
    }

    internal fun ready(context: Context): Boolean = LauncherState.prefs.heySiri && taught(context) &&
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /**
     * Starts or stops listening as Settings asks. Android lets an app begin to use the microphone in the background
     * only while it is on the screen, so the Home Screen calls this each time it comes to the front.
     */
    fun sync(context: Context) {
        val app = context.applicationContext
        val service = Intent(app, ListenService::class.java)
        val running = ListenService.running
        when {
            !ready(app) -> {
                app.stopService(service)
                status = "Off"
            }
            running != null -> running.review()
            else -> runCatching { app.startService(service) }
        }
    }

    /** What is being said right after "Hey Siri", until Siri asks for it. */
    private var breath: Breath? = null

    internal fun offer(new: Breath?) {
        breath?.close()
        breath = new
    }

    internal fun takeBreath(): Breath? = breath.also { breath = null }

    /** The trained part, read from the app itself. */
    internal fun wake(context: Context): Wake = context.assets.open("hey_siri.bin").use { Wake(it) }
}

/**
 * Reads the microphone and hands it to [each], 80 ms at a time, off the main thread, until it is stopped. What was read is gone
 * as soon as the next piece arrives. While [calm] says that the room is quiet it takes half a second at once, so that the
 * processor can sleep in between. A sound is then noticed later, but not missed, and what came in the meantime is worked off at once.
 */
internal class Microphone(@Volatile private var each: (ShortArray) -> Unit, private val calm: () -> Boolean = { false }, private val broken: () -> Unit) {
    @Volatile
    private var on = true
    private var record: AudioRecord? = null

    /** Tells this recording apart from those of other apps. */
    val session: Int get() = record?.audioSessionId ?: 0

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        val least = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val made = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(least, RATE * 4)
            )
        }.getOrNull() ?: return false
        val runs = made.state == AudioRecord.STATE_INITIALIZED && runCatching { made.startRecording() }.isSuccess &&
            made.recordingState == AudioRecord.RECORDSTATE_RECORDING
        if (runs) Trace.note(Trace.Kind.Microphone, "Hey Siri")
        if (!runs) {
            made.release()
            return false
        }
        record = made
        Thread({ read(made) }, "hey-siri").start()
        return true
    }

    private fun read(from: AudioRecord) {
        val long = ShortArray(STEP * LONG)
        val piece = ShortArray(STEP)
        while (on) {
            val wanted = if (calm()) long.size else STEP
            var filled = 0
            while (on && filled < wanted) {
                val got = from.read(long, filled, wanted - filled)
                if (got <= 0) break
                filled += got
            }
            if (filled < wanted) break
            for (at in 0 until wanted step STEP) {
                long.copyInto(piece, 0, at, at + STEP)
                if (on) each(piece)
            }
        }
        runCatching { from.stop() }
        from.release()
        if (on) broken()
    }

    /** From now on somebody else gets what it hears, without a gap. */
    fun pass(to: (ShortArray) -> Unit) {
        each = to
    }

    private companion object {
        /** Pieces of 80 ms in one go. */
        const val LONG = 6
    }

    /** Lets go of the microphone at once, so that Siri can take it. */
    fun stop() {
        on = false
        runCatching { record?.stop() }
    }
}

/**
 * "Hey Siri, what's the weather?" in one go. The microphone that heard the name stays open, and what follows is
 * handed to the phone's speech recognition through a pipe, from the first word on.
 */
internal class Breath(private val microphone: Microphone, first: ShortArray) {
    private val waiting = LinkedBlockingQueue<ShortArray>()
    private var way: Array<ParcelFileDescriptor>? = null
    @Volatile
    private var closed = false

    /** How loud it is now, from 0 to 1, and for how many of these pieces a voice was there. */
    @Volatile
    var loud = 0f
        private set
    @Volatile
    var voiced = 0
        private set
    val session: Int get() = microphone.session

    init {
        waiting.add(first)
        microphone.pass { piece ->
            loud = loudness(piece)
            if (loud > 0.35f) voiced++
            // Ten seconds, should nobody ever read them.
            if (!closed && waiting.size < 125) waiting.add(piece.copyOf())
        }
    }

    /** The end of the pipe that the speech recognition reads. */
    fun source(): ParcelFileDescriptor? {
        val made = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull() ?: return null
        way = made
        Thread({ pour(made[1]) }, "hey-siri-breath").start()
        return made[0]
    }

    private fun pour(into: ParcelFileDescriptor) {
        runCatching {
            ParcelFileDescriptor.AutoCloseOutputStream(into).use { out ->
                val bytes = ByteArray(STEP * 2)
                while (!closed) {
                    val piece = waiting.poll(200L, TimeUnit.MILLISECONDS) ?: continue
                    for (i in piece.indices) {
                        bytes[i * 2] = piece[i].toInt().toByte()
                        bytes[i * 2 + 1] = (piece[i].toInt() shr 8).toByte()
                    }
                    out.write(bytes, 0, piece.size * 2)
                }
            }
        }
    }

    fun close() {
        if (closed) return
        closed = true
        microphone.stop()
        runCatching { way?.get(0)?.close() }
    }
}

/**
 * Keeps listening while other apps are in front. Android asks for a notification for this and shows its green dot
 * for as long as the microphone is open, so it is only open when it is meant to be.
 */
class ListenService : Service() {

    companion object {
        internal var running: ListenService? = null
            private set
        private const val CHANNEL = "hey_siri"
        private const val NOTE = 73
        /** For how long it listens after the screen has lit up, if it is only to listen then. */
        private const val LISTENS = 20_000L
        private const val STOP = "com.example.glasslauncher.STOP_LISTENING"
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var audio: AudioManager
    private lateinit var power: PowerManager
    private var wake: Wake? = null
    private var microphone: Microphone? = null
    private var trouble = 0
    private val again = Runnable { review() }

    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_ON) return review()
            litAt = SystemClock.elapsedRealtime()
            // Opening the microphone takes a moment, and the lock screen is just coming up.
            main.removeCallbacks(again)
            main.postDelayed(again, 400L)
        }
    }
    /** When the screen last lit up, after which the phone is likely to be spoken to. */
    private var litAt = 0L

    /** Another app that starts to record, such as the camera or a call, gets the microphone to itself. */
    private val recordings = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) = review()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        LauncherState.init(this)
        if (intent?.action == STOP) {
            LauncherState.update(LauncherState.prefs.copy(heySiri = false))
            HeySiri.status = "Off"
            stopSelf()
            return START_NOT_STICKY
        }
        if (running != null) return START_NOT_STICKY
        // Android refuses this when SKUI is not on the screen. The next visit to the Home Screen tries again.
        if (!HeySiri.ready(this) || runCatching { foreground() }.isFailure) {
            HeySiri.status = "Starts when you next see the Home Screen"
            stopSelf()
            return START_NOT_STICKY
        }
        running = this
        litAt = SystemClock.elapsedRealtime()
        audio = getSystemService(AudioManager::class.java)
        power = getSystemService(PowerManager::class.java)
        registerReceiver(changes, IntentFilter(Intent.ACTION_SCREEN_ON).apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        })
        audio.registerAudioRecordingCallback(recordings, main)
        review()
        return START_NOT_STICKY
    }

    private fun foreground() {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Hey Siri", NotificationManager.IMPORTANCE_MIN))
        val off = PendingIntent.getService(
            this, 0, Intent(this, ListenService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val note = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_siri)
            .setContentTitle("Hey Siri")
            .setContentText("SKUI is listening for “Hey Siri”. Nothing is recorded.")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Turn Off", off).build())
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) startForeground(NOTE, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(NOTE, note)
    }

    /** Opens or closes the microphone, whichever is right at this moment. */
    internal fun review() {
        if (running !== this) return
        main.removeCallbacks(again)
        if (!HeySiri.ready(this)) return stopSelf()
        val reason = pause()
        if (reason == null) {
            listen()
            // Only for as long as it takes to pick the phone up and speak.
            if (LauncherState.prefs.heySiriWhen == 3) main.postDelayed(again, LISTENS + 100L)
        } else {
            deaf()
            HeySiri.status = reason
            // Android does not say when a call is over.
            if (audio.mode != AudioManager.MODE_NORMAL) main.postDelayed(again, 5000L)
        }
    }

    /** Why it should not listen now, or null when it should. */
    private fun pause(): String? {
        val plug = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val plugged = plug != 0
        val lit = power.isInteractive
        return when {
            HeySiri.held -> "Siri is up"
            audio.mode != AudioManager.MODE_NORMAL -> "Paused during a call"
            audio.activeRecordingConfigurations.any { it.clientAudioSessionId != microphone?.session } -> "Paused while another app uses the microphone"
            power.isPowerSaveMode && !plugged -> "Paused in power saving"
            LauncherState.prefs.heySiriWhen == 1 && !lit && !plugged -> "Rests while the screen is off"
            LauncherState.prefs.heySiriWhen == 2 && !plugged -> "Waits for the charger"
            LauncherState.prefs.heySiriWhen == 3 && !plugged && (!lit || SystemClock.elapsedRealtime() - litAt >= LISTENS) -> "Rests until the screen lights up"
            else -> null
        }
    }

    private fun listen() {
        if (microphone != null) return
        val word = wake ?: runCatching {
            HeySiri.wake(this).also { it.owner = Owner.read(HeySiri.voiceFile(this)) }
        }.getOrNull() ?: return stopSelf()
        wake = word
        word.reset()
        word.ease = LauncherState.prefs.heySiriEase
        var called = false
        lateinit var mine: Microphone
        mine = Microphone(
            each = { piece ->
                if (!called && word.hear(piece)) {
                    called = true
                    val end = piece.copyOf()
                    val breath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Breath(mine, end) else null
                    main.post { if (microphone === mine) heard(breath) else breath?.close() }
                }
            },
            calm = { word.idle && !called },
            broken = {
                main.post {
                    if (microphone !== mine) return@post
                    microphone = null
                    retry()
                }
            }
        )
        if (mine.start()) {
            microphone = mine
            trouble = 0
            HeySiri.status = "Listening"
        } else {
            retry()
        }
    }

    /** The microphone would not open or broke off, which passes by itself most of the time. */
    private fun retry() {
        HeySiri.status = "The microphone is busy"
        trouble = (trouble + 1).coerceAtMost(6)
        main.removeCallbacks(again)
        main.postDelayed(again, 1000L shl trouble)
    }

    private fun deaf() {
        microphone?.stop()
        microphone = null
    }

    private fun heard(breath: Breath?) {
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val lit = power.isInteractive
        val may = (!locked && lit) || LauncherState.prefs.siriLocked
        val way = SiriHost.atHome != null || EdgeService.running != null || Settings.canDrawOverlays(this)
        if (breath == null || !may || !way) deaf()
        // Siri has the microphone from here on. If it never comes up, listening begins again after this.
        microphone = null
        main.removeCallbacks(again)
        main.postDelayed(again, 2500L)
        if (!way) HeySiri.status = "Heard you, but only SKUI Panels may open Siri over other apps"
        if (!may || !way) return
        HeySiri.offer(breath)
        main.postDelayed({ HeySiri.offer(null) }, 2400L)
        // Android lets the panels' service open a window over other apps, but not this one.
        (EdgeService.running ?: this).openSiri(overLock = locked || !lit)
    }

    override fun onDestroy() {
        if (running === this) {
            running = null
            main.removeCallbacksAndMessages(null)
            deaf()
            runCatching { unregisterReceiver(changes) }
            runCatching { audio.unregisterAudioRecordingCallback(recordings) }
        }
        super.onDestroy()
    }
}
