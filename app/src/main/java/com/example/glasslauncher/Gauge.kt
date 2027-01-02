package com.example.glasslauncher

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Debug
import android.os.SystemClock
import android.view.Choreographer
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * How smoothly apps open on this very phone. While an icon grows into its app SKUI notes when each picture is due and how long the app takes to be there. Nothing else can
 * tell that: a test bench has neither this phone's chip nor its other apps. It costs one addition for each picture, is kept in memory only, and nobody is sent any of it.
 */
internal object Gauge {
    /** One opening: how long until the app's window was there, or 0 if that was not seen, the longest wait between two pictures, and how many of them came late. All in milliseconds. */
    class Trip(val took: Int, val longest: Int, val pictures: Int, val late: Int)

    private const val MOST = 60
    private val trips = ArrayDeque<Trip>()

    /** How many icons have been drawn since SKUI started. */
    @Volatile var drawn = 0

    private var run = 0
    private var pictures = 0
    private var late = 0
    private var longest = 0f
    private var there = 0L

    val all: List<Trip> get() = trips.toList()

    /** An app is being opened. */
    fun begin(context: Context) {
        // How many pictures the screen shows in a second.
        val pace = runCatching { context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).refreshRate }.getOrDefault(60f)
        val mine = ++run
        val began = SystemClock.uptimeMillis()
        val due = 1000f / pace.coerceIn(30f, 240f)
        var before = 0L
        pictures = 0
        late = 0
        longest = 0f
        there = 0L
        val watch = object : Choreographer.FrameCallback {
            override fun doFrame(now: Long) {
                if (mine != run) return
                if (before != 0L) take((now - before) / 1_000_000f, due)
                before = now
                if (SystemClock.uptimeMillis() - began < WATCHED) Choreographer.getInstance().postFrameCallback(this)
                else keep(Trip(if (there == 0L) 0 else (there - began).toInt(), longest.roundToInt(), pictures, late))
            }
        }
        Choreographer.getInstance().postFrameCallback(watch)
    }

    private fun take(gap: Float, due: Float) {
        pictures++
        if (gap > due * 1.6f) late++
        if (gap > longest) longest = gap
    }

    /** The window of the app that is being opened can be seen. */
    fun arrived() {
        if (there == 0L) there = SystemClock.uptimeMillis()
    }

    internal fun keep(trip: Trip) {
        trips.addLast(trip)
        while (trips.size > MOST) trips.removeFirst()
    }

    fun clear() = trips.clear()

    /** The one in the middle, which a few odd ones do not change. */
    fun middle(of: List<Int>): Int = if (of.isEmpty()) 0 else of.sorted()[of.size / 2]

    private const val WATCHED = 700L

    class Words(val rows: List<Pair<String, String>>)

    /** What there is to say about it. Asking for SKUI's memory takes a moment, so not on the main thread. */
    fun tell(context: Context): Words {
        val trips = all
        val took = trips.map { it.took }.filter { it > 0 }
        val shown = trips.sumOf { it.pictures }
        val missed = trips.sumOf { it.late }
        val free = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        fun gb(bytes: Long) = "%.1f GB".format(bytes / 1_073_741_824.0)
        return Words(
            buildList {
                add("Apps Opened" to "${trips.size}")
                if (took.isNotEmpty()) {
                    add("Until the App Is There" to "${middle(took)} ms")
                    add("The Slowest" to "${took.max()} ms")
                }
                if (shown > 0) {
                    add("Late Pictures" to "$missed of $shown")
                    add("Longest Wait for One" to "${trips.maxOf { it.longest }} ms")
                }
                add("Icons Drawn" to "$drawn")
                add("SKUI’s Memory" to "${Debug.getPss() / 1024} MB")
                add("Free on the Phone" to "${gb(free.availMem)} of ${gb(free.totalMem)}")
            }
        )
    }
}

/** Settings, Motion & Touch: what [Gauge] has seen. */
@Composable
internal fun GaugeSettings(colors: Palette) {
    val context = LocalContext.current
    var words by remember { mutableStateOf<Gauge.Words?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            words = withContext(Dispatchers.Default) { runCatching { Gauge.tell(context) }.getOrNull() }
            delay(4000L)
        }
    }
    Group(colors) {
        words?.rows.orEmpty().forEachIndexed { index, (name, value) ->
            if (index > 0) Line(colors)
            FactRow(colors, name, value)
        }
    }
    Footer(
        colors,
        "Counted on this phone since SKUI last started, for the first ${700} milliseconds of each app you open from SKUI. At 120 pictures a second each one has 8 milliseconds. " +
            "A few late ones are normal, more so right after an update of SKUI. Nothing of it leaves the phone."
    )
    Group(colors) {
        ActionRow("Copy", colors.link) {
            val text = words?.rows.orEmpty().joinToString("\n") { (name, value) -> "$name: $value" }
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("SKUI", text))
        }
        Line(colors)
        ActionRow("Start Again", colors.link) {
            Gauge.clear()
            words = null
        }
    }
}
