package com.example.glasslauncher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.FrameLayout
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What SKUI knows about Bixby. */
object Bixby {
    /** All of Bixby's parts begin like this. */
    const val FAMILY = "com.samsung.android.bixby"
    /** Those that put up a window when it is called. */
    val apps = setOf("$FAMILY.agent", "$FAMILY.wakeup")

    private val rooms = Regex("setting|preference|onboard|provision|enrol|regist|training|labs|permission|license|agreement|history|webview|tutorial", RegexOption.IGNORE_CASE)
    private var quietUntil = 0L
    private var quietSince = 0L

    /** While its owner sets Bixby up, nothing may come in front of it. */
    fun leaveAlone(millis: Long = 300000L) {
        quietSince = SystemClock.elapsedRealtime()
        quietUntil = quietSince + millis
    }

    /** Its owner is back in SKUI, so setting Bixby up is over, however long it took. */
    fun returned() {
        if (SystemClock.elapsedRealtime() - quietSince > 1500L) quietUntil = 0L
    }

    val leftAlone: Boolean get() = SystemClock.elapsedRealtime() <= quietUntil

    /** Whether a window of Bixby's with this class [name] can be Bixby at work, and not one of its pages. */
    fun atWork(name: CharSequence?): Boolean = !leftAlone && !rooms.containsMatchIn(name?.toString()?.substringAfterLast('.').orEmpty())

    /** What its window said the last time, to find out why SKUI understood it wrongly. Kept in memory only. */
    val last = mutableStateListOf<String>()
    var result by mutableStateOf("Bixby has not come up yet since SKUI was started.")
        internal set

    internal fun note(texts: List<String>) {
        texts.forEach { if (it !in last && last.size < 60) last.add(it) }
    }
}

/** Siri's face for what Bixby hears and answers. */
private class BixbyFace(private val press: (String, Int) -> Unit, private val show: () -> Unit) : SiriFace {
    private var picks = emptyList<Pick>()
    private var touchedPicks by mutableStateOf(emptySet<Pick>())
    override fun ticked(pick: Pick): Boolean = pick.on ?: (pick in touchedPicks)
    override var phase by mutableStateOf(SiriPhase.Listening)
    override var shown by mutableStateOf(true)
    override var words by mutableStateOf("")
    override var asked by mutableStateOf("")
    override var reply by mutableStateOf<SiriReply?>(null)
    override val typing = false
    override val full = false
    override val turns = emptyList<Turn>()
    override var loud by mutableFloatStateOf(0.15f)
    override val stalled = false
    override var covering by mutableStateOf(false)
    var touched = 0L
        private set
    private var heard = 0

    fun follow(reader: BixbyReader) {
        if (phase == SiriPhase.Off) return
        // Only Bixby has the microphone, so the light moves when a word has come in, and not with the voice itself.
        loud = if (reader.heard != heard) 0.75f else (loud * 0.86f).coerceAtLeast(0.15f)
        heard = reader.heard
        words = reader.asked
        asked = reader.asked.replaceFirstChar { it.uppercase() }
        if (reader.answer.isEmpty()) {
            if (reply != null) reply = null
            phase = if (reader.thinking) SiriPhase.Thinking else SiriPhase.Listening
            return
        }
        if (reply?.say != reader.answer || reply?.buttons?.map { it.label } != reader.choices || picks != reader.picks) {
            picks = reader.picks
            val buttons = reader.choices.map { name -> SiriButton(name, main = picks.isNotEmpty()) { press(name, 0) } }
            // Where Bixby does not say what is ticked, its owner's own touches are remembered.
            val card = if (picks.isEmpty()) null else SiriCard.Picks(picks) { pick ->
                if (pick.on == null) touchedPicks = touchedPicks.let { if (pick in it) it - pick else it + pick }
                press(pick.title, pick.nth)
            }
            reply = SiriReply(reader.answer, card = card, buttons = buttons)
        }
        phase = if (reader.waits) SiriPhase.Listening else SiriPhase.Answer
    }

    override fun tap() = Unit
    override fun touch() {
        touched = SystemClock.elapsedRealtime()
    }
    override fun end() {
        phase = SiriPhase.Off
    }
    override fun gone() {
        if (phase == SiriPhase.Off) shown = false
    }
    override fun listen() = Unit
    override fun again() = Unit
    override fun type() = Unit
    override fun fold() = Unit
    /** Pulling the card down shows Bixby itself, where everything can be reached. */
    override fun unfold() = show()
    override fun submit(text: String, typed: Boolean) = Unit
    override fun search(text: String) = Unit
    override fun open(intent: Intent) = Unit
    override fun start(app: InstalledApp, from: Offset?) = Unit
    override fun help(question: String, app: InstalledApp) = Unit
    override fun callFrom(card: SiriCard.Calling) = Unit
    override fun send(person: Person, text: String, whatsapp: Boolean) = Unit
}

/**
 * Siri in front of Bixby. Bixby listens on Samsung's own chip, hears the request, answers it and speaks. In front of its window lies
 * the picture of what was there before, and on that Siri, who shows the words that Bixby's window holds. Only an accessibility
 * service that may read windows can do this, which is why it belongs to [PanelHands].
 */
internal class BixbyMask(private val service: AccessibilityService, private val scope: CoroutineScope, private val photograph: suspend () -> Bitmap?) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val owner = OverlayOwner { }
    private var view: FrameLayout? = null
    private var job: Job? = null
    private var looking: Job? = null
    private var ended = -10000L

    /** What lay on the screen before Bixby came, and where. */
    private var still by mutableStateOf<Pair<ImageBitmap, Rect>?>(null)
    /** There is no such picture, so the screen goes dark instead. Bixby's answers reach nearly to its top. */
    private var blind by mutableStateOf(false)

    private fun all(): List<AccessibilityWindowInfo> = runCatching { service.windows.toList() }.getOrDefault(emptyList())
    private fun owned(window: AccessibilityWindowInfo) = runCatching { if (service is PanelHands) service.ownerOf(window) else window.root?.packageName?.toString() }.getOrNull().orEmpty()
    private fun bixby(): List<AccessibilityWindowInfo> = all().filter { owned(it).startsWith(Bixby.FAMILY) }
    /** The app in front, not counting Bixby. */
    private fun front(): AccessibilityWindowInfo? =
        all().firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && owned(it).let { name -> name.isNotEmpty() && !name.startsWith(Bixby.FAMILY) } }

    /** Something moved in Bixby's window called [name]. */
    fun stir(name: CharSequence?) {
        if (job?.isActive == true || looking?.isActive == true || SystemClock.elapsedRealtime() - ended < 1500L || SiriHost.atHome?.shown == true) return
        if (Bixby.leftAlone) Bixby.result = "SKUI kept out of the way, because Bixby’s settings had just been opened from here."
        if (!Bixby.atWork(name)) return
        // Until 0.29.2 this asked whether the app under Bixby could be seen, for under one of Bixby's pages it cannot. But Android does not tell of a window that is
        // wholly covered, and the Bixby of One UI 9 covers the whole screen also while it listens. So its own words tell now.
        looking = scope.launch {
            val since = SystemClock.elapsedRealtime()
            var texts = emptyList<String>()
            while (SystemClock.elapsedRealtime() - since < 1200L) {
                val works = withContext(Dispatchers.Default) {
                    val here = bixby()
                    texts = here.flatMap { read(it) }.map { it.text }
                    here.isNotEmpty() && (BixbyReader.atWork(texts) || front() != null && !BixbyReader.isPage(texts))
                }
                if (works) return@launch begin(null)
                delay(30L)
            }
            if (texts.isEmpty()) return@launch
            Bixby.last.clear()
            Bixby.note(texts)
            Bixby.result = if (BixbyReader.isPage(texts)) "Bixby showed one of its pages." else "Bixby was there, but did not say that it listens, so SKUI kept out of its way."
        }
    }

    /** Siri has been called in SKUI. Bixby is started behind a picture that is taken before it can be seen at all. */
    fun call() {
        if (job?.isActive == true) return
        looking?.cancel()
        HeySiri.offer(null)
        begin { launchBixby(service) }
    }

    private fun begin(start: (() -> Boolean)?) {
        job = scope.launch {
            val reader = BixbyReader()
            var open = false
            val face = BixbyFace(press = { name, nth -> press(name, nth) }, show = { open = true })
            val before = front()?.let { owned(it) } ?: if (SiriHost.beneath != null) service.packageName else null
            Bixby.last.clear()
            still = null
            blind = false
            try {
                if (start != null) {
                    val metrics = service.resources.displayMetrics
                    still = photograph()?.let { it.asImageBitmap() to Rect(0, 0, it.width.coerceAtLeast(1), it.height.coerceAtLeast(metrics.heightPixels)) }
                } else {
                    // With the picture there from its first moment there is nothing dark to be seen in between.
                    withTimeoutOrNull(260L) { cover() }
                }
                if (!raise(face)) {
                    Bixby.result = "Android did not let SKUI lie in front of Bixby."
                    return@launch
                }
                if (start != null) {
                    if (!start()) {
                        Bixby.result = "Bixby could not be started."
                        face.end()
                    }
                } else if (still == null) {
                    launch { cover() }
                }
                follow(face, reader, before, expected = start != null) { open }
            } finally {
                ended = SystemClock.elapsedRealtime()
                lower()
            }
        }
    }

    /** Home draws itself. Of another app Android gives a picture without Bixby since version 14, unless Bixby covers all of it. Then it is the whole screen, out of focus. */
    private suspend fun cover() {
        val metrics = service.resources.displayMetrics
        val whole = Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
        val seen = if (SiriHost.beneath != null) HomeFace.whole?.invoke() else (service as? PanelHands)?.underBixby()?.asImageBitmap()
        if (seen != null) {
            still = seen to whole
            return
        }
        val soft = photograph()?.let { shot ->
            withContext(Dispatchers.Default) {
                runCatching {
                    val small = Bitmap.createScaledBitmap(shot.copy(Bitmap.Config.ARGB_8888, false), 54, (54f * shot.height / shot.width.coerceAtLeast(1)).toInt().coerceAtLeast(1), true)
                    blurred(small, 6).asImageBitmap()
                }.getOrNull()
            }
        }
        if (soft != null) still = soft to whole else blind = true
    }

    private suspend fun follow(face: BixbyFace, reader: BixbyReader, before: String?, expected: Boolean, open: () -> Boolean) {
        val since = SystemClock.elapsedRealtime()
        var came = !expected
        var missing = 0L
        var read = false
        while (face.phase != SiriPhase.Off) {
            delay(110L)
            val now = SystemClock.elapsedRealtime()
            val here = withContext(Dispatchers.Default) { bixby() }
            if (here.isEmpty()) missing += 110L else {
                missing = 0L
                came = true
            }
            val other = withContext(Dispatchers.Default) { front()?.let { owned(it) } }
            when {
                // Bixby has opened something, and that is the answer.
                came && other != null && before != null && other != before -> {
                    Bixby.result = "Bixby opened another app."
                    return face.end()
                }
                open() -> {
                    Bixby.result = "Bixby was shown because the card was pulled down."
                    return face.end()
                }
                came && missing > 400L -> {
                    if (!read) Bixby.result = "Bixby came up and closed again before it had written anything."
                    return stay(face, reader)
                }
                !came && now - since > 3500L -> {
                    Bixby.result = "Bixby did not come up."
                    return face.end()
                }
            }
            if (here.isEmpty()) continue
            val said = withContext(Dispatchers.Default) { here.flatMap { read(it) } }
            val texts = said.map { it.text }
            Bixby.note(texts)
            if (BixbyReader.isPage(texts)) {
                Bixby.result = "Bixby showed one of its pages."
                Bixby.leaveAlone()
                return face.end()
            }
            reader.look(said, now)
            if (reader.asked.isNotEmpty() || reader.answer.isNotEmpty()) read = true
            face.follow(reader)
            if (read) Bixby.result = "Siri showed what Bixby wrote." else if (now - since > 9000L) {
                // Better to see Bixby than to look at a Siri that knows nothing.
                Bixby.result = if (texts.isEmpty()) "Bixby’s window gave SKUI no words to read." else "SKUI did not recognise a request or an answer in Bixby’s window."
                return face.end()
            }
        }
        // Put away by its owner. Back closes Bixby, but it must not reach the app under it.
        if (bixby().any { it.isActive || it.isFocused }) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        withTimeoutOrNull(900L) { while (bixby().isNotEmpty()) delay(80L) }
    }

    /** Bixby has closed its window. An answer stays long enough to be read, over the live screen. */
    private suspend fun stay(face: BixbyFace, reader: BixbyReader) {
        still = null
        blind = false
        if (reader.answer.isNotEmpty()) {
            val long = (2500L + 55L * reader.answer.length).coerceAtMost(14000L)
            val until = SystemClock.elapsedRealtime() + long
            while (face.phase != SiriPhase.Off && (SystemClock.elapsedRealtime() < until || SystemClock.elapsedRealtime() - face.touched < 12000L)) delay(100L)
        }
        face.end()
    }

    private fun read(window: AccessibilityWindowInfo): List<Said> {
        val out = ArrayList<Said>()
        val place = Rect()
        var rows = 0
        /** Whether something in this row can be ticked, and is. */
        fun ticked(node: AccessibilityNodeInfo, depth: Int): Boolean? {
            if (node.isCheckable) return node.isChecked
            if (depth < 4) for (index in 0 until node.childCount) runCatching { node.getChild(index) }.getOrNull()?.let { child -> ticked(child, depth + 1)?.let { return it } }
            return null
        }
        fun walk(node: AccessibilityNodeInfo, depth: Int, tap: Boolean, row: Int, on: Boolean?) {
            if (depth > 30 || out.size > 120) return
            val taps = tap || node.isClickable
            val own = if (node.isClickable) rows++ else row
            val tick = if (node.isClickable) ticked(node, 0) else on
            val kind = node.className?.toString().orEmpty()
            val text = node.text?.toString().orEmpty().ifEmpty { if (node.childCount == 0) node.contentDescription?.toString().orEmpty() else "" }
            if (text.isNotBlank() && node.isVisibleToUser) {
                node.getBoundsInScreen(place)
                out.add(Said(text, place.top, taps, node.isEditable || kind.endsWith("EditText"), own, tick))
            }
            for (index in 0 until node.childCount) runCatching { node.getChild(index) }.getOrNull()?.let { walk(it, depth + 1, taps, own, tick) }
        }
        runCatching { window.root }.getOrNull()?.let { walk(it, 0, false, -1, null) }
        return out
    }

    /** Taps in Bixby's window what is called [name] there, the [nth] of them if there are several. */
    private fun press(name: String, nth: Int) {
        var done = false
        var left = nth
        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (done || depth > 30) return
            val own = (node.text ?: node.contentDescription)?.toString()?.trim()
            if (own == name || own?.startsWith("$name,") == true || node.contentDescription?.toString()?.trim() == name) {
                if (left-- > 0) return
                var button: AccessibilityNodeInfo? = node
                while (button != null && !button.isClickable) button = button.parent
                done = button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            }
            for (index in 0 until node.childCount) runCatching { node.getChild(index) }.getOrNull()?.let { walk(it, depth + 1) }
        }
        scope.launch(Dispatchers.Default) { bixby().forEach { window -> runCatching { window.root }.getOrNull()?.let { walk(it, 0) } } }
    }

    private suspend fun raise(face: BixbyFace): Boolean {
        val frame = FrameLayout(service)
        frame.setViewTreeLifecycleOwner(owner)
        frame.setViewTreeSavedStateRegistryOwner(owner)
        frame.addView(ComposeView(service).apply {
            setContent {
                CompositionLocalProvider(LocalGlassPlain provides true, LocalOnBackPressedDispatcherOwner provides owner) {
                    val inset = rememberTopInset()
                    val dark by animateFloatAsState(if (blind) 1f else 0f, tween(120), label = "dark")
                    Box(
                        Modifier.fillMaxSize().drawBehind {
                            val picture = still
                            // The clock and the battery above it go on being the real ones.
                            clipRect(top = inset.toPx()) {
                                if (picture != null) {
                                    val (image, place) = picture
                                    drawImage(image, dstOffset = IntOffset(place.left, place.top), dstSize = IntSize(place.width(), place.height()))
                                } else if (dark > 0f) drawRect(Color.Black.copy(alpha = 0.98f * dark))
                            }
                        }
                    ) { Lettered { SiriStage(face, null, rememberIslandTop()) } }
                }
            }
        })
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Without focus, or Bixby would think that its owner had gone somewhere else.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = 0
        }
        if (runCatching { windows.addView(frame, params) }.isFailure) return false
        view = frame
        // Two frames, so that the picture is really there before Bixby is.
        delay(40L)
        return true
    }

    private fun lower() {
        val frame = view ?: return
        view = null
        still = null
        blind = false
        // Siri has 0.4 seconds to melt back into the island.
        frame.postDelayed({ runCatching { windows.removeView(frame) } }, 420L)
    }

    fun end() {
        looking?.cancel()
        job?.cancel()
        view?.let { frame -> runCatching { windows.removeView(frame) } }
        view = null
        owner.end()
    }
}
