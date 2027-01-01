package com.example.glasslauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The part of a picture that is worth seeing, in parts of its width and height. */
internal class Cut(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    /**
     * Where a film of [wide] by [high] has to lie so that this part of it fills a window of [across] by [down], without a gap and without being stretched. The window
     * stretches every film to its own size, so what comes out is by how much each side has to grow from there, and then by how much it has to be moved.
     */
    fun place(wide: Float, high: Float, across: Float, down: Float): FloatArray {
        val size = maxOf(across / (wide * (right - left)), down / (high * (bottom - top)))
        val whole = floatArrayOf(wide * size, high * size)
        return floatArrayOf(whole[0] / across, whole[1] / down, across / 2f - whole[0] * (left + right) / 2f, down / 2f - whole[1] * (top + bottom) / 2f)
    }

    companion object {
        val WHOLE = Cut(0f, 0f, 1f, 1f)
    }
}

/** Leaves out the black around a film that was recorded from a screen. [frames] are some of its pictures, [w] by [h]. A line counts as soon as one of them has something on it. */
internal fun cutOf(frames: List<IntArray>, w: Int, h: Int): Cut {
    fun lit(colour: Int) = brightness(colour) > 0.10f
    fun row(y: Int) = frames.any { frame -> (0 until w).count { lit(frame[y * w + it]) } > w * 0.04f }
    val top = (0 until h).firstOrNull { row(it) } ?: return Cut.WHOLE
    val bottom = (h - 1 downTo 0).first { row(it) }
    fun column(x: Int) = frames.any { frame -> (top..bottom).count { lit(frame[it * w + x]) } > (bottom - top + 1) * 0.04f }
    val left = (0 until w).firstOrNull { column(it) } ?: return Cut.WHOLE
    val right = (w - 1 downTo 0).first { column(it) }
    // So little is a word or a line, and no picture.
    if (right - left < w * 0.3f || bottom - top < h * 0.12f) return Cut.WHOLE
    return Cut(left / w.toFloat(), top / h.toFloat(), (right + 1) / w.toFloat(), (bottom + 1) / h.toFloat())
}

/** What stands on the card of the earbuds: the film SKUI brings along, the model it works out for every pixel, or a photo of the owner's own pair. */
internal const val ART_FILM = 0
internal const val ART_MODEL = 1
internal const val ART_PHOTO = 2

/**
 * Where the case turns in the film SKUI brings along, in milliseconds. Before that it opens and after that it shuts, and at both of these it is seen from the front, so
 * that a finger can turn it round and round.
 */
private const val TURN_FROM = 1350f
private const val TURN_TO = 7240f

/** Where a finger comes to that moves the film by so many milliseconds from there. */
internal fun turned(at: Float, by: Float): Float {
    val lap = TURN_TO - TURN_FROM
    return TURN_FROM + ((at.coerceIn(TURN_FROM, TURN_TO) - TURN_FROM + by) % lap + lap) % lap
}

/** A finger on the film SKUI brings along. The film stands still under it and goes where it goes, and runs on from there afterwards. */
internal class Reel {
    private var player: MediaPlayer? = null
    private var at = 0f
    private var asked = -1
    private var seeking = false
    private var held = false

    fun thread(film: MediaPlayer?) {
        player = film
        seeking = false
        held = false
        film?.setOnSeekCompleteListener {
            seeking = false
            if (held) follow() else runCatching { it.start() }
        }
    }

    /** One place after the other, because each takes the phone a moment to find. */
    private fun follow() {
        val film = player ?: return
        if (seeking || asked == at.toInt()) return
        asked = at.toInt()
        seeking = runCatching { film.seekTo(asked.toLong(), MediaPlayer.SEEK_CLOSEST) }.isSuccess
    }

    fun turn(by: Float) {
        val film = player ?: return
        if (!held) {
            held = true
            runCatching {
                film.pause()
                at = film.currentPosition.toFloat()
            }
            asked = at.toInt()
        }
        at = turned(at, by)
        follow()
    }

    fun letGo() {
        if (!held) return
        held = false
        if (!seeking) runCatching { player?.start() }
    }
}

/**
 * The films on the card of the earbuds. SKUI brings one along, in which their case opens, turns all the way round and shuts again. The owner may choose another on the
 * phone: a few seconds are cut out of that without its sound, and they stay in SKUI's own folder there.
 */
internal object BudsFilm {
    const val LONG = 12_000L

    /** This phone could not play the one SKUI brings along, so the model takes its place. */
    var broken by mutableStateOf(false)
        private set

    var there by mutableStateOf(false)
        private set
    private fun file(context: Context) = File(context.filesDir, "buds/film.mp4")
    private fun notes(context: Context) = context.getSharedPreferences("buds_film", Context.MODE_PRIVATE)

    fun init(context: Context) {
        there = file(context).length() > 0L
    }

    fun remove(context: Context) {
        file(context).delete()
        there = false
    }

    private fun <T> asked(open: (MediaMetadataRetriever) -> Unit, what: (MediaMetadataRetriever) -> T): T? = runCatching {
        val reader = MediaMetadataRetriever()
        try {
            open(reader)
            what(reader)
        } finally {
            reader.release()
        }
    }.getOrNull()

    /** How long that film is, in milliseconds, or 0. */
    suspend fun lengthOf(context: Context, from: Uri): Long = withContext(Dispatchers.IO) {
        asked({ it.setDataSource(context, from) }) { it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() } ?: 0L
    }

    /** One picture out of it. */
    suspend fun pictureAt(context: Context, from: Uri, at: Long): Bitmap? = withContext(Dispatchers.IO) {
        asked({ it.setDataSource(context, from) }) { still(it, at, 480) }
    }

    private fun still(reader: MediaMetadataRetriever, at: Long, most: Int): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) reader.getScaledFrameAtTime(at * 1000L, MediaMetadataRetriever.OPTION_CLOSEST, most, most)
        else reader.getFrameAtTime(at * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)

    /** Cuts [LONG] milliseconds out of [from], beginning at [start]. False if that kind of film cannot be read. */
    suspend fun take(context: Context, from: Uri, start: Long): Boolean = withContext(Dispatchers.IO) {
        if (Stored.full(context)) return@withContext false
        val part = File(context.filesDir, "buds/part.mp4").apply { parentFile?.mkdirs() }
        val skip = runCatching { copy(context, from, start, part) }.getOrElse {
            part.delete()
            return@withContext false
        }
        val cut = asked({ it.setDataSource(part.path) }) { reader ->
            val stills = (0 until 8).mapNotNull { still(reader, skip + 300L + it * (LONG - 900L) / 8L, 160) }
            val first = stills.firstOrNull() ?: return@asked Cut.WHOLE
            val same = stills.filter { it.width == first.width && it.height == first.height }
            cutOf(same.map { one -> IntArray(one.width * one.height).also { one.getPixels(it, 0, one.width, 0, 0, one.width, one.height) } }, first.width, first.height)
        } ?: Cut.WHOLE
        notes(context).edit().putLong("skip", skip).putString("cut", listOf(cut.left, cut.top, cut.right, cut.bottom).joinToString(",")).commit()
        val done = part.renameTo(file(context))
        withContext(Dispatchers.Main) { there = done }
        done
    }

    /** Copies the pictures as they are. A film can only begin at certain ones, so it may begin a little early, by the milliseconds that are given back. */
    private fun copy(context: Context, from: Uri, start: Long, to: File): Long {
        val reader = MediaExtractor()
        var writer: MediaMuxer? = null
        try {
            reader.setDataSource(context, from, null)
            val track = (0 until reader.trackCount).first { reader.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/") }
            val format = reader.getTrackFormat(track)
            reader.selectTrack(track)
            reader.seekTo(start * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val out = MediaMuxer(to.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            writer = out
            if (format.containsKey(MediaFormat.KEY_ROTATION)) out.setOrientationHint(format.getInteger(MediaFormat.KEY_ROTATION))
            val into = out.addTrack(format)
            out.start()
            val room = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(1 shl 20) else 4 shl 20
            val buffer = ByteBuffer.allocate(room)
            val piece = MediaCodec.BufferInfo()
            val first = reader.sampleTime.coerceAtLeast(0L)
            val early = (start * 1000L - first).coerceAtLeast(0L)
            while (true) {
                val size = reader.readSampleData(buffer, 0)
                val time = reader.sampleTime
                if (size < 0 || time - first > early + LONG * 1000L) break
                piece.set(0, size, (time - first).coerceAtLeast(0L), if (reader.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                out.writeSampleData(into, buffer, piece)
                reader.advance()
            }
            out.stop()
            return early / 1000L
        } finally {
            reader.release()
            runCatching { writer?.release() }
        }
    }

    /** Plays it in its window, without a sound. The owner's goes on again and again as long as that is there, and SKUI's [own] ends with the case shut. */
    private class Player(private val view: TextureView, private val own: Boolean, private val reel: Reel) : TextureView.SurfaceTextureListener {
        private var player: MediaPlayer? = null
        private val notes = notes(view.context)
        private val skip = if (own) 0L else notes.getLong("skip", 0L)
        private val cut = notes.getString("cut", null)?.takeIf { !own }?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 }?.let { Cut(it[0], it[1], it[2], it[3]) } ?: Cut.WHOLE
        private var wide = 0
        private var high = 0

        private fun place() {
            if (wide <= 0 || high <= 0 || view.width <= 0 || view.height <= 0) return
            val (x, y, right, down) = cut.place(wide.toFloat(), high.toFloat(), view.width.toFloat(), view.height.toFloat())
            view.setTransform(Matrix().apply {
                setScale(x, y)
                postTranslate(right, down)
            })
        }

        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            player = runCatching {
                MediaPlayer().apply {
                    if (own) view.context.resources.openRawResourceFd(R.raw.buds).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) } else setDataSource(file(view.context).path)
                    setSurface(Surface(surface))
                    setVolume(0f, 0f)
                    setOnVideoSizeChangedListener { _, w, h ->
                        wide = w
                        high = h
                        place()
                    }
                    setOnPreparedListener {
                        if (skip > 0L) it.seekTo(skip, MediaPlayer.SEEK_CLOSEST)
                        it.start()
                    }
                    if (own) reel.thread(this) else setOnCompletionListener {
                        it.seekTo(skip, MediaPlayer.SEEK_CLOSEST)
                        it.start()
                    }
                    setOnErrorListener { _, _, _ ->
                        if (own) broken = true
                        true
                    }
                    prepareAsync()
                }
            }.getOrNull()
            if (player == null && own) broken = true
        }

        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = place()

        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
            if (own) reel.thread(null)
            runCatching { player?.release() }
            player = null
            return true
        }

        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    }

    /** SKUI's [own], or the owner's. Until the first picture of a film is there, its beginning stands in its place. */
    @Composable
    fun Art(own: Boolean, reel: Reel, modifier: Modifier) = Box(modifier) {
        if (own) Image(ImageBitmap.imageResource(R.drawable.buds_still), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        AndroidView({ context -> TextureView(context).also { it.isOpaque = false; it.surfaceTextureListener = Player(it, own, reel) } }, Modifier.fillMaxSize())
    }
}
