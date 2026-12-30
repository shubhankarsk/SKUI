package com.example.glasslauncher

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** The size of the video: the screen's own shape, no more than [most] across, in even numbers as encoders want them. */
fun recordSize(width: Int, height: Int, most: Int): Pair<Int, Int> {
    val scale = minOf(1f, most / minOf(width, height).coerceAtLeast(1).toFloat())
    fun even(value: Int) = ((value * scale).roundToInt() / 2 * 2).coerceAtLeast(2)
    return even(width) to even(height)
}

/** SKUI's own screen recorder. The video goes to the Gallery, and nowhere else. */
object ScreenRecorder {
    const val KEY = "skui recording"

    /** What the island shows while a recording runs or is about to. */
    var notice by mutableStateOf<Notice?>(null)
        internal set

    /** 3, 2, 1 before it starts, and 0 otherwise. */
    var counting by mutableIntStateOf(0)
        internal set

    val on: Boolean get() = notice != null

    /** Starts by asking, as Android wants it asked before every recording, or stops the one that runs. */
    fun toggle(context: Context) {
        if (on) {
            runCatching { context.startService(RecordService.stop(context)) }
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Toast.makeText(context, "Recording the screen needs Android 10 or later", Toast.LENGTH_LONG).show()
        } else {
            context.open(Intent(context, RecordActivity::class.java))
        }
    }
}

/** Nothing to look at: it only carries Android's questions. */
class RecordActivity : ComponentActivity() {
    private val screen = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            runCatching { startForegroundService(RecordService.start(this, result.resultCode, data)) }
                .onFailure { Toast.makeText(this, "The recording could not start", Toast.LENGTH_SHORT).show() }
        }
        finish()
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { askForScreen() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LauncherState.init(this)
        if (savedInstanceState != null) return
        val wanted = buildList {
            if (LauncherState.prefs.recordMic) add(Manifest.permission.RECORD_AUDIO)
            // The recording goes on without this one. Only its Stop button would be missing from the notifications.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isEmpty()) askForScreen() else permissions.launch(wanted.toTypedArray())
    }

    private fun askForScreen() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        val ask = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        runCatching { screen.launch(ask) }.onFailure { finish() }
    }
}

/** Records while a notification says so, which Android requires, and stops with it. */
class RecordService : Service() {

    companion object {
        private const val CHANNEL = "screen_recording"
        private const val RUNNING = 71
        private const val SAVED = 72
        private const val STOP = "com.example.glasslauncher.STOP_RECORDING"

        fun start(context: Context, code: Int, data: Intent): Intent =
            Intent(context, RecordService::class.java).putExtra("code", code).putExtra("data", data)

        fun stop(context: Context): Intent = Intent(context, RecordService::class.java).setAction(STOP)
    }

    private val main = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var recorder: MediaRecorder? = null
    private var display: VirtualDisplay? = null
    private var file: Uri? = null
    private var output: ParcelFileDescriptor? = null
    private var rolling = false
    private var ended = false

    private val stopped = object : MediaProjection.Callback() {
        // Also when the phone is locked, or its own chip in the status bar is tapped.
        override fun onStop() = end()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || intent == null) {
            end()
            return START_NOT_STICKY
        }
        if (projection != null || ended) return START_NOT_STICKY
        LauncherState.init(this)
        val worked = runCatching {
            foreground()
            val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra("data", Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra("data")
            }
            val given = getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(intent.getIntExtra("code", Activity.RESULT_CANCELED), data!!)!!
            given.registerCallback(stopped, main)
            projection = given
        }.isSuccess
        if (worked) count(if (LauncherState.prefs.recordCountdown) 3 else 0) else fail()
        return START_NOT_STICKY
    }

    private val sound: Boolean
        get() = LauncherState.prefs.recordMic && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun stopIntent(): PendingIntent =
        PendingIntent.getService(this, 0, stop(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun foreground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Screen Recording", NotificationManager.IMPORTANCE_LOW))
        val note = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_record)
            .setContentTitle("Screen Recording")
            .setContentText("SKUI is recording the screen")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stopIntent()).build())
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                (if (sound) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
            startForeground(RUNNING, note, types)
        } else {
            startForeground(RUNNING, note)
        }
    }

    private fun tell(since: Long) {
        ScreenRecorder.notice = Notice(
            ScreenRecorder.KEY, packageName, "Screen Recording", null, "Screen Recording", "", System.currentTimeMillis(), null, null,
            listOf("Stop" to stopIntent()), clearable = false, closesOnOpen = false, secret = false,
            live = LiveInfo(LiveKind.Record, since, false, null, null, null), lasting = true
        )
    }

    /** Counts down as iOS does, so that the panel it was started from is gone by the time it records. */
    private fun count(left: Int) {
        if (ended) return
        ScreenRecorder.counting = left
        if (left == 0) return roll()
        tell(0L)
        main.postDelayed({ count(left - 1) }, 1000L)
    }

    private fun roll() {
        val worked = runCatching {
            val window = getSystemService(WindowManager::class.java)
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            window.defaultDisplay.getRealMetrics(metrics)
            val (wide, high) = recordSize(metrics.widthPixels, metrics.heightPixels, if (LauncherState.prefs.recordFull) 1440 else 1080)
            val name = "Screen Recording " + SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())
            val uri = contentResolver.insert(
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4")
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/Screen recordings")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            )!!
            file = uri
            val target = contentResolver.openFileDescriptor(uri, "w")!!
            output = target
            val made = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(this) else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder = made
            val heard = sound
            if (heard) made.setAudioSource(MediaRecorder.AudioSource.MIC)
            made.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            made.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            made.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            made.setVideoSize(wide, high)
            made.setVideoFrameRate(60)
            made.setVideoEncodingBitRate((wide.toLong() * high * 6L).coerceIn(6_000_000L, 28_000_000L).toInt())
            if (heard) {
                made.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                made.setAudioEncodingBitRate(160_000)
                made.setAudioSamplingRate(48_000)
            }
            made.setOutputFile(target.fileDescriptor)
            made.setOnErrorListener { _, _, _ -> end() }
            made.prepare()
            display = projection!!.createVirtualDisplay(
                "SKUI Screen Recording", wide, high, metrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, made.surface, null, null
            )
            made.start()
            rolling = true
        }.isSuccess
        if (worked) tell(System.currentTimeMillis()) else fail()
    }

    private fun fail() {
        Toast.makeText(this, "The recording could not start", Toast.LENGTH_SHORT).show()
        end()
    }

    /** Ends once, however it was asked to, and leaves either a whole video or nothing. */
    private fun end() {
        if (ended) return
        ended = true
        main.removeCallbacksAndMessages(null)
        ScreenRecorder.notice = null
        ScreenRecorder.counting = 0
        // A recording stopped before its first frame cannot be finished, and says so by throwing.
        val whole = rolling && runCatching { recorder?.stop() }.isSuccess
        runCatching { recorder?.release() }
        runCatching { display?.release() }
        runCatching { output?.close() }
        runCatching {
            projection?.unregisterCallback(stopped)
            projection?.stop()
        }
        val uri = file
        if (uri != null) runCatching {
            if (whole) {
                contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                saved(uri)
            } else {
                contentResolver.delete(uri, null, null)
            }
        }
        @Suppress("DEPRECATION")
        stopForeground(true)
        stopSelf()
    }

    private fun saved(uri: Uri) {
        val see = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val note = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_record)
            .setContentTitle("Screen Recording")
            .setContentText("Saved to your Gallery")
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(this, 1, see, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .build()
        getSystemService(NotificationManager::class.java).notify(SAVED, note)
    }

    override fun onDestroy() {
        end()
        super.onDestroy()
    }
}
