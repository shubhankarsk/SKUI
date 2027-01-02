package com.example.glasslauncher

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.net.ConnectivityManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * SKUI's side of Jarvis's language model. The model is no part of SKUI: it is a file of its own, downloaded once when its owner asks for it, and stays where it is when SKUI is
 * updated. It is opened only while somebody talks to him, and let go of a moment later.
 */
internal object Brain {
    /** Qwen3.5 0.8B, made by Alibaba's Qwen team under the Apache 2.0 licence, made smaller by Unsloth. This very version of it and no other: [SUM] is worked out from every byte of it. */
    private const val PLACE = "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/6ab461498e2023f6e3c1baea90a8f0fe38ab64d0/Qwen3.5-0.8B-Q4_K_M.gguf"
    private const val SUM = "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517"
    private const val FILE = "qwen3.5-0.8b-q4.gguf"
    const val SIZE = "533 MB"
    private const val LEAST = 480L * 1024 * 1024
    private const val MOST = 620L * 1024 * 1024

    enum class Have { No, Coming, Checking, Yes }

    var have by mutableStateOf(Have.No)
        private set

    /** How much of it is there, from 0 to 1. */
    var part by mutableFloatStateOf(0f)
        private set

    /** What went wrong the last time, in words for its owner. */
    var fault by mutableStateOf<String?>(null)
        private set

    private fun folder(context: Context) = File(context.filesDir, "brain").apply { mkdirs() }
    private fun whole(context: Context) = File(folder(context), FILE)
    private fun half(context: Context) = File(folder(context), "$FILE.part")

    /** In bytes, for the page about storage. */
    fun size(context: Context): Long = folder(context).listFiles().orEmpty().sumOf { it.length() }

    /** Looks whether it is there. A file only gets its name once it has been checked. */
    fun look(context: Context) {
        if (have == Have.Coming || have == Have.Checking) return
        have = if (whole(context).length() in LEAST..MOST) Have.Yes else Have.No
        if (have == Have.No) part = (half(context).length() / 532_517_120f).coerceIn(0f, 1f)
    }

    /** Why it cannot be had on this phone at all, or null. */
    fun unfit(context: Context): String? {
        if ("arm64-v8a" !in Build.SUPPORTED_ABIS) return "It needs a 64-bit ARM processor."
        val can = runCatching { File("/proc/cpuinfo").useLines { lines -> lines.firstOrNull { it.startsWith("Features") } } }.getOrNull().orEmpty().split(' ', '\t')
        // The processor has to know these, or the model would bring its process down.
        if (can.size > 1 && !(can.contains("asimddp") && can.contains("i8mm") && can.contains("asimdhp"))) return "This phone’s processor is too old for it."
        val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        if (memory.totalMem < 5_000_000_000L) return "It needs a phone with at least 6 GB of memory."
        if (!BrainNative.here) return "This build of SKUI came without the part that runs it."
        return null
    }

    /** Why he would rather not think just now, or null. */
    fun tired(context: Context): String? {
        val power = context.getSystemService(PowerManager::class.java)
        if (power.isPowerSaveMode) return "Low Power Mode is on."
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) return "The phone is too warm just now."
        val battery = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull() ?: return null
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        return if (level < 20 && battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == 0) "The battery is below 20%." else null
    }

    // ---- Downloading ----

    @Volatile private var wanted = 0

    fun metered(context: Context): Boolean = runCatching { context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered }.getOrDefault(true)

    /** Only Hugging Face and the places it keeps its files in, and only encrypted. */
    internal fun allowed(address: URL): Boolean = address.protocol == "https" && (address.port == -1 || address.port == 443) && address.userInfo == null &&
        (address.host == "huggingface.co" || address.host.endsWith(".huggingface.co") || address.host.endsWith(".hf.co"))

    /** Fetches it, or goes on where it was left. */
    fun fetch(context: Context) {
        if (have != Have.No) return
        val app = context.applicationContext
        if (folder(app).usableSpace < 900L * 1024 * 1024) {
            fault = "There is not enough free storage. It needs $SIZE, and some room beside it."
            return
        }
        fault = null
        have = Have.Coming
        val mine = ++wanted
        Trace.note(Trace.Kind.Internet, "huggingface.co")
        thread(name = "Brain download") {
            var tries = 0
            var worked = false
            while (mine == wanted && !worked && tries < 6) {
                val before = half(app).length()
                worked = runCatching { load(app, mine) }.getOrDefault(false)
                // As long as something comes, it may go on failing now and then.
                tries = if (half(app).length() > before + 1_000_000L) 0 else tries + 1
                if (!worked && mine == wanted) Thread.sleep(1500L * (tries + 1))
            }
            if (mine != wanted) return@thread
            if (!worked) return@thread end("The download stopped. Check the connection and try again. It goes on where it was.")
            have = Have.Checking
            val right = runCatching { sumOf(half(app)) == SUM }.getOrDefault(false)
            if (mine != wanted) return@thread
            if (!right) {
                half(app).delete()
                part = 0f
                return@thread end("What arrived was not the file SKUI asked for, so it was deleted.")
            }
            if (!half(app).renameTo(whole(app))) return@thread end("The file could not be kept.")
            part = 1f
            have = Have.Yes
        }
    }

    private fun end(words: String) {
        fault = words
        have = Have.No
    }

    /** Takes what is missing. True once all of it is there. */
    private fun load(app: Context, mine: Int): Boolean {
        val into = half(app)
        var address = URL(PLACE)
        repeat(6) {
            if (!allowed(address)) return false
            val line = address.openConnection() as HttpURLConnection
            line.instanceFollowRedirects = false
            line.connectTimeout = 15_000
            line.readTimeout = 30_000
            line.setRequestProperty("User-Agent", "SKUI")
            line.setRequestProperty("Accept-Encoding", "identity")
            val there = into.length()
            if (there > 0L) line.setRequestProperty("Range", "bytes=$there-")
            try {
                when (val code = line.responseCode) {
                    301, 302, 303, 307, 308 -> {
                        address = URL(address, line.getHeaderField("Location") ?: return false)
                        return@repeat
                    }
                    200, 206 -> {
                        val from = if (code == 206) there else 0L
                        val all = from + line.contentLengthLong
                        if (all !in LEAST..MOST) return false
                        line.inputStream.use { stream ->
                            FileOutputStream(into, code == 206).use { out ->
                                val some = ByteArray(1 shl 16)
                                var got = from
                                var told = 0L
                                while (mine == wanted) {
                                    val n = stream.read(some)
                                    if (n < 0) break
                                    out.write(some, 0, n)
                                    got += n
                                    if (got > MOST) throw IOException("too long")
                                    if (got - told > 1_000_000L) {
                                        told = got
                                        part = (got / all.toFloat()).coerceIn(0f, 1f)
                                    }
                                }
                            }
                        }
                        return into.length() == all
                    }
                    // There is nothing after what is there already.
                    416 -> return there in LEAST..MOST
                    else -> return false
                }
            } finally {
                line.disconnect()
            }
        }
        return false
    }

    internal fun sumOf(file: File): String {
        val sum = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { stream ->
            val some = ByteArray(1 shl 18)
            while (true) {
                val n = stream.read(some)
                if (n < 0) break
                sum.update(some, 0, n)
            }
        }
        return sum.digest().joinToString("") { "%02x".format(it) }
    }

    /** Stops the download. What has come so far stays. */
    fun pause(context: Context) {
        wanted++
        have = Have.No
        look(context)
    }

    fun delete(context: Context) {
        wanted++
        have = Have.No
        folder(context).listFiles().orEmpty().forEach { it.delete() }
        part = 0f
        fault = null
    }

    // ---- Talking ----

    /** What he knows about himself. It says what he is not good at, because a model of this size does not know it by itself. */
    internal fun manner(day: String): String =
        "You are Jarvis, the small assistant inside SKUI, a home screen for Android phones. You run on the owner's phone itself, without internet. Today is $day. " +
            "Answer in the language of the question, clearly and kindly, in at most four short sentences unless more is asked for. Write plain text without markup. " +
            "You can explain, rewrite, translate, summarize and think along. You cannot open apps, change settings or look anything up, and you know no news. " +
            "If you are not sure of a fact, say so instead of guessing. For health, law and money, say who would know better."

    /** One that is open. [words] is what it has said so far, in whole letters. */
    class Talk(private val context: Context, private val link: ServiceConnection, private val door: IBinder) {
        private fun call(code: Int, put: (Parcel) -> Unit = { }): Pair<Int, ByteArray?> {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            return try {
                put(data)
                if (!door.transact(code, data, reply, 0)) BrainProcess.LOST to null
                else reply.readInt() to if (code == BrainProcess.READ) reply.createByteArray() else null
            } catch (gone: Exception) {
                BrainProcess.LOST to null
            } finally {
                data.recycle()
                reply.recycle()
            }
        }

        fun open(file: ParcelFileDescriptor, threads: Int): Int = call(BrainProcess.OPEN) {
            it.writeInt(1)
            file.writeToParcel(it, 0)
            it.writeInt(threads)
        }.first

        fun ask(manner: String, lines: List<Pair<Boolean, String>>, most: Int, heat: Float): Int = call(BrainProcess.ASK) { data ->
            data.writeByteArray(manner.toByteArray())
            data.writeIntArray(IntArray(lines.size) { if (lines[it].first) 0 else 1 })
            lines.forEach { data.writeByteArray(it.second.toByteArray()) }
            data.writeInt(most)
            data.writeFloat(heat)
        }.first

        fun read(): Pair<Int, String> = call(BrainProcess.READ).let { (state, bytes) -> state to wholeLetters(bytes ?: ByteArray(0)) }
        fun stop() {
            call(BrainProcess.STOP)
        }

        fun close() {
            runCatching { context.unbindService(link) }
        }
    }

    /** [bytes] as text, without a letter at the end of which only a part has come. */
    internal fun wholeLetters(bytes: ByteArray): String {
        var end = bytes.size
        var back = 0
        while (back < 4 && end - back > 0) {
            val b = bytes[end - 1 - back].toInt() and 0xFF
            back++
            if (b < 0x80) break
            if (b >= 0xC0) {
                val needs = if (b >= 0xF0) 4 else if (b >= 0xE0) 3 else 2
                if (back < needs) end -= back
                break
            }
        }
        return String(bytes, 0, end, Charsets.UTF_8)
    }

    /** Opens it, which takes a second or two, or gives null. */
    suspend fun wake(context: Context): Talk? {
        val app = context.applicationContext
        val talk = withTimeoutOrNull(9_000L) { bound(app) } ?: return null
        val worked = withContext(Dispatchers.IO) {
            val file = runCatching { ParcelFileDescriptor.open(whole(app), ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull() ?: return@withContext false
            // A few of the processor's eight or ten parts. The rest belongs to what is on the screen.
            val threads = (Runtime.getRuntime().availableProcessors() / 3).coerceIn(2, 3)
            var state = file.use { talk.open(it, threads) }
            var waited = 0L
            while (state == BrainProcess.OPENING && waited < 20_000L) {
                delay(60L)
                waited += 60L
                state = talk.read().first
            }
            state == BrainProcess.READY
        }
        if (!worked) talk.close()
        return talk.takeIf { worked }
    }

    private suspend fun bound(app: Context): Talk? = suspendCancellableCoroutine { wait ->
        val link = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, door: IBinder?) {
                if (wait.isActive) wait.resume(door?.let { Talk(app, this, it) }) else runCatching { app.unbindService(this) }
            }

            override fun onServiceDisconnected(name: ComponentName?) = Unit
        }
        val there = runCatching { app.bindService(Intent(app, BrainProcess::class.java), link, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        if (!there) {
            runCatching { app.unbindService(link) }
            if (wait.isActive) wait.resume(null)
        }
        wait.invokeOnCancellation { runCatching { app.unbindService(link) } }
    }
}
