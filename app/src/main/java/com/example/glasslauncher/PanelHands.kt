package com.example.glasslauncher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.ImageView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [text] with only plain hyphens and spaces. Android writes "Wi\u2011Fi" with a hyphen that keeps the word on one line in some
 * places and with the usual one in others, and both have to be the same word here.
 */
fun plainMarks(text: String): String = buildString(text.length) {
    text.forEach { c ->
        when (c) {
            '\u2010', '\u2011', '\u2012', '\u2013', '\u2212' -> append('-')
            '\u00a0', '\u202f', '\u2009' -> append(' ')
            '\u00ad', '\u200b', '\u200e', '\u200f', '\u2060' -> Unit
            else -> append(c)
        }
    }
}

/**
 * The name of a button as a person would say it, from what the panel tells a screen reader: "Wi-Fi,On,Home" is "Wi-Fi".
 * Samsung breaks long names over two lines, so "Mobile" and "data" on two lines are one name, but a line that says "Off" is no part of it.
 */
fun tileName(told: String): String =
    plainMarks(told).lines().map { it.trim() }.filter { it.isNotEmpty() }.let { lines -> lines.take(1) + lines.drop(1).takeWhile { it.lowercase() !in states } }
        .joinToString(" ").split(',', '.', ';').first().replace(Regex("\\s+"), " ").trim().removeSuffix(" button").removeSuffix(" Button").trim()

private val states = setOf("on", "off", "unavailable", "turned on", "turned off", "switch", "active", "inactive")

/** Whether a button that tells [told] about itself is the one called [name], also where its state follows without a comma. */
fun tileIs(told: String, name: String): Boolean {
    val whole = tileName(told)
    val wanted = plainMarks(name)
    if (whole.equals(wanted, ignoreCase = true)) return true
    if (!whole.startsWith(wanted, ignoreCase = true) || whole[wanted.length].isLetterOrDigit()) return false
    // "Wi-Fi On JioFiber" is Wi-Fi, and "Wi-Fi Calling" is not.
    val rest = whole.drop(wanted.length).trim('-', ':', '(', ')', ' ').lowercase()
    return rest in states || rest.split(' ', '-', ':', '(', ')').first() in states
}

private fun walk(node: AccessibilityNodeInfo, depth: Int = 0, visit: (AccessibilityNodeInfo) -> Unit) {
    if (depth > 60) return
    visit(node)
    for (index in 0 until node.childCount) runCatching { node.getChild(index) }.getOrNull()?.let { walk(it, depth + 1, visit) }
}

private fun told(node: AccessibilityNodeInfo): String = (node.contentDescription ?: node.text)?.toString().orEmpty()

/** What can be tapped at [node] or around it, and how far up that is. */
private fun button(node: AccessibilityNodeInfo): Pair<AccessibilityNodeInfo, Int>? {
    var clickable: AccessibilityNodeInfo? = node
    var steps = 0
    while (clickable != null && !clickable.isClickable && steps < 5) {
        clickable = clickable.parent
        steps++
    }
    return clickable?.takeIf { it.isClickable }?.let { it to steps }
}

private fun isSwitch(node: AccessibilityNodeInfo): Boolean =
    node.isCheckable || node.className?.toString().orEmpty().let { it.endsWith("Switch") || it.endsWith("ToggleButton") }

/** Every word in and under [node], for a row whose switch says nothing about itself. */
private fun words(node: AccessibilityNodeInfo): String {
    val out = StringBuilder()
    walk(node) { out.append(told(it)).append(' ') }
    return plainMarks(out.toString())
}

/** The button that goes by one of [names], best the switch itself and not only the word under it, which opens a page. */
internal fun tileIn(roots: List<AccessibilityNodeInfo>, names: List<String>): AccessibilityNodeInfo? {
    var best: AccessibilityNodeInfo? = null
    var worth = 0
    roots.forEach { root ->
        walk(root) { node ->
            val told = listOfNotNull(node.contentDescription?.toString(), node.text?.toString())
            if (told.none { one -> names.any { tileIs(one, it) } }) return@walk
            val (button, steps) = button(node) ?: return@walk
            val value = 12 - steps * 2 + (if (isSwitch(node)) 4 else 0) + if (node.contentDescription != null) 2 else 0
            if (value > worth) {
                worth = value
                best = button
            }
        }
    }
    return best
}

/** The switch in Android's own Internet window for Wi-Fi, or with [wifi] false the one for mobile data. [names] is what the phone calls Wi-Fi. */
internal fun netSwitchIn(roots: List<AccessibilityNodeInfo>, wifi: Boolean, names: List<String>): AccessibilityNodeInfo? {
    var found: AccessibilityNodeInfo? = null
    roots.forEach { root ->
        walk(root) { node ->
            if (found != null || !isSwitch(node)) return@walk
            val place = node.viewIdResourceName.orEmpty()
            var around: AccessibilityNodeInfo? = node
            var said = words(node)
            var steps = 0
            while (said.none { it.isLetter() } && around != null && steps < 3) {
                around = around.parent
                said = around?.let { words(it) }.orEmpty()
                steps++
            }
            // The switch's own id is the surest sign, in every language.
            val aboutWifi = "wifi" in place || names.any { said.contains(plainMarks(it), ignoreCase = true) }
            if ((place.isNotEmpty() || said.any { it.isLetter() }) && aboutWifi == wifi) found = button(node)?.first ?: node
        }
    }
    return found
}

/** Whether a window of the system interface at that [place] is its panel, on a screen that is [tall] pixels high. */
internal fun isShade(place: Rect, tall: Int): Boolean = place.height() > tall * 0.55f && place.top < tall * 0.2f

private val panelParts = Regex("notification_(panel|stack|shade)|quick_(qs|settings|panel)|qs_(frame|panel|container|root)|shade_|noti_")
private val otherParts = Regex("biometric|fingerprint|global_action|power|volume|screenshot|bouncer|credential|recents|dialog", RegexOption.IGNORE_CASE)

/** Whether a large window of the system interface with that [title] and with parts of those [names] is Samsung's panel, and nothing else. When in doubt it is not. */
internal fun isPanel(title: String, names: List<String>): Boolean {
    if (otherParts.containsMatchIn(title)) return false
    if (names.count { panelParts.containsMatchIn(it) } == 0) {
        val told = title.lowercase().replace(" ", "")
        return names.none { otherParts.containsMatchIn(it) } && ("notificationshade" in told || "quicksettings" in told || "quickpanel" in told || "notificationpanel" in told)
    }
    return names.none { "biometric" in it || "global_action" in it || "credential" in it }
}

/** Whose windows may be sent away right after earbuds have connected. */
private val signers = listOf("com.android.systemui", "com.android.bluetooth", "com.samsung.", "com.sec.")

/** Whether it is a notification that has popped up, and not the bar with the clock, which is there all the time. */
internal fun isPopUp(place: Rect, wide: Int, tall: Int, density: Float): Boolean =
    place.width() > wide * 0.5f && place.top < 90 * density && place.bottom > 66 * density && place.height() < tall * 0.5f

/** Android's Internet window among the windows of the system interface: it has a switch of its own for Wi-Fi or mobile data and a button to be done. */
internal fun internetIn(roots: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? = roots.firstOrNull { root ->
    var switch = false
    var sign = false
    walk(root) { node ->
        val place = node.viewIdResourceName.orEmpty().substringAfter('/')
        if (isSwitch(node)) switch = true
        if (place.startsWith("internet_") || place == "wifi_toggle" || place == "mobile_toggle" || place == "done_button" || node.text?.toString() == "Internet") sign = true
    }
    // The panel itself also has buttons that are switches, but nothing to be done with.
    switch && sign && doneIn(root) != null
}

/** The button that shuts such a window. */
internal fun doneIn(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
    var found: AccessibilityNodeInfo? = null
    walk(root) { node ->
        val place = node.viewIdResourceName.orEmpty().substringAfter('/')
        if (place == "done_button" || (found == null && node.text?.toString().equals("Done", ignoreCase = true))) found = button(node)?.first ?: found
    }
    return found
}

/** The button that agrees, in a question of the system interface that has no switches in it. */
internal fun yesIn(roots: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
    roots.forEach { root ->
        var yes: AccessibilityNodeInfo? = null
        var plain = true
        walk(root) { node ->
            if (isSwitch(node)) plain = false
            if (node.viewIdResourceName == "android:id/button1" && node.isClickable) yes = node
        }
        if (plain && yes != null) return yes
    }
    return null
}

/** The main switch at the top of a page of the phone's settings: the first one that is no part of a list row with another name. */
/** With [named] it has to be the one of that name. */
internal fun mainSwitchIn(roots: List<AccessibilityNodeInfo>, names: List<String>, named: Boolean = false): AccessibilityNodeInfo? {
    var found: AccessibilityNodeInfo? = null
    roots.forEach { root ->
        walk(root) { node ->
            if (found != null || !isSwitch(node)) return@walk
            val said = words(node).trim()
            val plain = said.isEmpty() || said.lowercase().split(' ', ',', '.').all { it.isEmpty() || it in states }
            if (plain && !named || names.any { said.startsWith(plainMarks(it), ignoreCase = true) }) found = button(node)?.first ?: node
        }
    }
    return found
}

/** Whether the button [node] says that it is on, or null where it says nothing about that. */
internal fun stateOf(node: AccessibilityNodeInfo): Boolean? {
    var found: Boolean? = null
    walk(node) { one ->
        if (found != null) return@walk
        val said = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) one.stateDescription?.toString() else null)?.trim()?.lowercase()
        found = when {
            said == "on" || said == "turned on" -> true
            said == "off" || said == "turned off" -> false
            one.isCheckable -> one.isChecked
            // "Secure Folder,On,Button"
            else -> plainMarks(one.contentDescription?.toString().orEmpty()).split(',', '.', ';', '\n').drop(1).map { it.trim().lowercase() }
                .firstNotNullOfOrNull { if (it == "on" || it == "turned on") true else if (it == "off" || it == "turned off") false else null }
        }
    }
    return found
}

/** What each button in [roots] says about being on, by its name. Those that say nothing are left out. */
internal fun statesIn(roots: List<AccessibilityNodeInfo>): Map<String, Boolean> {
    val out = HashMap<String, Boolean>()
    roots.forEach { root ->
        walk(root) { node ->
            val name = tileName(told(node))
            if (!looksLikeTile(name) || name.lowercase() in out) return@walk
            val (button, _) = button(node) ?: return@walk
            stateOf(button)?.let { out[name.lowercase()] = it }
        }
    }
    return out
}

/** The names of all buttons in [roots]. */
internal fun namesIn(roots: List<AccessibilityNodeInfo>): List<String> {
    val out = ArrayList<String>()
    roots.forEach { root ->
        walk(root) { node ->
            val place = node.viewIdResourceName.orEmpty().lowercase()
            val button = isSwitch(node) || "tile" in place || (node.isClickable && node.contentDescription != null)
            val name = tileName(told(node))
            if (button && looksLikeTile(name)) out.add(name)
        }
    }
    return out.distinctBy { it.lowercase() }
}

private val notTiles = setOf(
    "edit", "done", "settings", "power off", "power", "more options", "search", "brightness", "media output", "device control", "clear", "notification settings",
    "battery", "expand", "collapse", "back", "home", "add", "page", "sound", "volume", "together", "separate", "panel settings", "on", "off"
)

/** Whether [name] can be the name of one of the panel's buttons, and not of something else that lies in it. */
fun looksLikeTile(name: String): Boolean =
    name.length in 2..32 && name.lowercase() !in notTiles && name.any { it.isLetter() } && name.count { it.isDigit() } <= 3 && ':' !in name && '%' !in name

/**
 * Presses buttons in Samsung's own Quick Panel, which is the only way to the switches that Android keeps from every app. It is a
 * service of its own because it must be able to read a window, which SKUI Panels cannot. It looks only when a control asks it to,
 * only at windows of the phone's own system interface, and only for the names of buttons. Nothing it reads leaves the phone.
 * If Siri is set to have Bixby answer, it also reads Bixby's window while that is open, see [BixbyMask].
 *
 * None of that is seen. Before Samsung's panel opens, a still picture of the screen is laid over everything, and it is taken away
 * once the panel has shut again, so that what the person touches and looks at is SKUI's from beginning to end.
 */
class PanelHands : AccessibilityService() {

    companion object {
        var running by mutableStateOf<PanelHands?>(null)
            private set

        private const val SYSTEM = "com.android.systemui"
        private const val SETTINGS = "com.android.settings"

        /** The buttons that were there the last time the right one was not, for whoever wants to know why. */
        internal var seen = ""
    }

    private val scope = CoroutineScope(SupervisorJob() + AndroidUiDispatcher.Main)
    private var job: Job? = null
    private var mask: BixbyMask? = null

    /** Has Bixby listen and answer behind Siri. */
    fun callBixby() {
        mask?.call()
    }

    override fun onServiceConnected() {
        LauncherState.init(this)
        running = this
        mask = BixbyMask(this, scope) { shoot() }
    }

    /** Only Bixby's windows are reported here, and only matter when Siri has Bixby answer. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (LauncherState.prefs.siriBrain != 1 || event?.packageName?.startsWith(Bixby.FAMILY) != true) return
        mask?.stir(event.className.takeIf { event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED })
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        stop()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    private fun stop() {
        if (running === this) running = null
        curtain?.let { view -> runCatching { getSystemService(WindowManager::class.java).removeView(view) } }
        curtain = null
        mask?.end()
        mask = null
        scope.cancel()
    }

    /** The windows of the system interface, with [pages] also those of the phone's settings, and of nothing else. */
    private fun roots(pages: Boolean = false): List<AccessibilityNodeInfo> =
        runCatching { windows.filter { ownerOf(it).let { name -> name == SYSTEM || pages && name == SETTINGS } }.mapNotNull { it.root } }.getOrDefault(emptyList())

    /** What the phone itself calls the button [id], in its owner's language. */
    private fun ownNames(id: String): List<String> = ownWords[id].orEmpty().mapNotNull { word ->
        runCatching {
            val system = packageManager.getResourcesForApplication(SYSTEM)
            system.getIdentifier(word, "string", SYSTEM).takeIf { it != 0 }?.let { system.getString(it) }
        }.getOrNull()?.takeIf { it.isNotBlank() && '%' !in it }
    }

    private val ownWords = mapOf(
        "wifi" to listOf("quick_settings_wifi_label", "turn_on_wifi"), "bluetooth" to listOf("quick_settings_bluetooth_label"),
        "data" to listOf("quick_settings_cellular_detail_title", "mobile_data"), "hotspot" to listOf("quick_settings_hotspot_label"),
        "location" to listOf("quick_settings_location_label"), "nfc" to listOf("quick_settings_nfc_label"), "airplane" to listOf("airplane_mode"),
        "dark" to listOf("quick_settings_ui_mode_night_label"), "saver" to listOf("battery_detail_switch_title")
    )

    /** The row of the network called [name] in the same window. */
    private fun network(name: String): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        roots(pages = true).forEach { root -> walk(root) { node -> if (found == null && node.text?.toString() == name) found = button(node)?.first } }
        return found
    }

    // ---- Bixby, on its way out ----

    /** Whether a window of Bixby's is [there], and whether it [hears] Android's Back. */
    internal class Bixbys(val there: Boolean, val hears: Boolean)

    internal suspend fun bixby(): Bixbys = withContext(Dispatchers.Default) {
        val its = runCatching { windows.filter { ownerOf(it)?.startsWith(Bixby.FAMILY) == true } }.getOrDefault(emptyList())
        Bixbys(its.isNotEmpty(), its.any { it.isActive || it.isFocused })
    }

    /** A picture of the app under Bixby, without Bixby. Android gives one since version 14. */
    internal suspend fun underBixby(): Bitmap? {
        if (busy || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        val app = withContext(Dispatchers.Default) {
            runCatching { windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && ownerOf(it)?.startsWith(Bixby.FAMILY) == false }?.id }.getOrNull()
        } ?: return null
        return shoot(app)
    }

    // ---- The still picture in front ----

    private var curtain: View? = null

    /** Whether a control is being pressed out of sight right now. */
    internal val busy: Boolean get() = job?.isActive == true

    /** For Control Center and the status bar over other apps: what is on the screen, to be looked at in memory and dropped. */
    internal suspend fun picture(): Bitmap? = if (busy) null else shoot()

    /** The same of nothing but the app in front, without what SKUI has laid over it already. */
    internal suspend fun appPicture(): Bitmap? {
        if (busy || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        val app = withContext(Dispatchers.Default) {
            runCatching { windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.let { all -> all.firstOrNull { it.isActive } ?: all.maxByOrNull { it.layer } }?.id }.getOrNull()
        } ?: return null
        return shoot(app)
    }

    /** Whether the keyboard is out. Only that it is there is asked. */
    internal suspend fun typing(): Boolean = withContext(Dispatchers.Default) {
        runCatching { windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } }.getOrDefault(true)
    }

    /** The windows of apps that can be seen right now, only as numbers. Nothing is asked about what is in them. */
    internal suspend fun appWindows(): Set<Int> = withContext(Dispatchers.Default) {
        runCatching { windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.map { it.id }.toSet() }.getOrDefault(emptySet())
    }

    /** The app that each window belongs to. */
    private val owners = object : LinkedHashMap<Int, String>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, String>): Boolean = size > 60
    }

    /**
     * The name of the package that [window] belongs to. Android asks the app itself for it. Many apps then begin to keep a list of all their words and buttons,
     * as they would for a screen reader, and are slower from then on until they are closed. So every window is asked once and no more, and only for the
     * outermost part of it, which wakes nothing in the app.
     */
    internal fun ownerOf(window: AccessibilityWindowInfo): String? {
        synchronized(owners) { owners[window.id] }?.let { return it }
        val name = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) window.getRoot(0) else window.root)?.packageName?.toString() ?: return null
        synchronized(owners) { owners[window.id] = name }
        return name
    }

    /** The name of the package that is in front, and nothing else about it. With it the island leaves out what that app shows anyway, however it was opened. */
    internal suspend fun frontApp(): String? = withContext(Dispatchers.Default) {
        runCatching {
            // They come from the top down. While something of the system has the focus, the uppermost app is the one that is seen.
            val apps = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            (apps.firstOrNull { it.isActive || it.isFocused } ?: apps.firstOrNull())?.let { ownerOf(it) }
        }.getOrNull()
    }

    /**
     * The words that stand on the page of [app] now, from the top down. Only ever asked for an app that brings orders, while its owner has that switched on, see
     * [OrderPage]. They are looked through for the order and then forgotten.
     */
    internal suspend fun wordsOn(app: String): List<String>? = withContext(Dispatchers.Default) {
        runCatching {
            val root = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && ownerOf(it) == app }?.root ?: return@runCatching null
            Trace.note(Trace.Kind.Order, app)
            val out = ArrayList<String>()
            var seen = 0
            fun look(node: AccessibilityNodeInfo, depth: Int) {
                if (++seen > 500 || out.size >= 90 || depth > 40) return
                if (!node.isPassword && !node.isEditable) (node.text ?: node.contentDescription)?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 160 }?.let { if (out.lastOrNull() != it) out.add(it) }
                for (at in 0 until node.childCount) node.getChild(at)?.takeIf { it.isVisibleToUser }?.let { look(it, depth + 1) }
            }
            look(root, 0)
            out
        }.getOrNull()
    }

    /** Whether a window of SKUI's own screens can still be seen, perhaps under something small. */
    internal suspend fun homeInSight(): Boolean = withContext(Dispatchers.Default) {
        runCatching { windows.any { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && ownerOf(it) == packageName } }.getOrDefault(false)
    }

    /** A picture of the screen as it is, if this phone gives one. Android gives only a few in a second, so a second one may have to wait. */
    private suspend fun shoot(window: Int? = null): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        Trace.note(Trace.Kind.Screen)
        repeat(4) {
            val shot = CompletableDeferred<Bitmap?>()
            var early = false
            runCatching {
                val told = object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val buffer = screenshot.hardwareBuffer
                        val picture = runCatching { Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace) }.getOrNull()
                        buffer.close()
                        // Nobody waits for it any more.
                        if (!shot.complete(picture)) picture?.recycle()
                    }

                    override fun onFailure(errorCode: Int) {
                        early = errorCode == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT
                        shot.complete(null)
                    }
                }
                if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) takeScreenshotOfWindow(window, mainExecutor, told)
                else takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, told)
            }.onFailure { shot.complete(null) }
            val picture = withTimeoutOrNull(700L) { shot.await() }
            if (picture == null) shot.cancel()
            if (picture != null || !early) return picture
            delay(130L)
        }
        return null
    }

    /** Lays such a picture over everything. False when there is none. */
    private suspend fun cover(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || curtain != null) return curtain != null
        val picture = shoot() ?: return false
        val view = ImageView(this).apply {
            setImageBitmap(picture)
            scaleType = ImageView.ScaleType.FIT_XY
            contentDescription = "One moment"
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        }
        if (runCatching { getSystemService(WindowManager::class.java).addView(view, params) }.isFailure) return false
        curtain = view
        // Two frames, so that it is really there before anything moves behind it.
        delay(40L)
        return true
    }

    private fun uncover() {
        val view = curtain ?: return
        curtain = null
        view.animate().alpha(0f).setDuration(110L).withEndAction { runCatching { getSystemService(WindowManager::class.java).removeView(view) } }.start()
    }

    /**
     * Does [what] behind the picture, for at most [most] milliseconds, since the screen stands still for so long. [over] is told when everything is as it was before, also
     * if the time has run out, so that another way can begin right after it.
     */
    private fun unseen(leave: () -> Unit, most: Long, over: () -> Unit, what: suspend () -> Unit) {
        // One thing at a time. The picture is in the way of any second tap anyway.
        if (job?.isActive == true) return
        Trace.note(Trace.Kind.Panel)
        job = scope.launch {
            // The button that was touched shows what is wanted of it, and the picture should have that, too.
            delay(50L)
            EdgeService.running?.standAside(true)
            // Without a picture SKUI's own panel has to be out of the way, because it lies above Samsung's.
            if (!cover()) {
                leave()
                delay(260L)
            }
            try {
                withTimeoutOrNull(most) { what() }
            } finally {
                // Also when time has run out in the middle of it.
                withContext(NonCancellable) { withTimeoutOrNull(2000L) { tidyUp() } }
                EdgeService.running?.standAside(false)
                uncover()
                over()
            }
        }
    }

    /**
     * Samsung's own windows that lie over the screen right now. Only where they are is asked, not what is in them. Android names a window by the part of it
     * that can be touched, so a panel that is shut has none.
     */
    private fun samsungs(): List<Pair<Rect, AccessibilityWindowInfo>> = runCatching {
        windows.filter { it.type == AccessibilityWindowInfo.TYPE_SYSTEM && ownerOf(it) == SYSTEM }.map { one -> Rect().also { one.getBoundsInScreen(it) } to one }
    }.getOrDefault(emptyList())

    /**
     * Whether Samsung's panel with its buttons or notifications covers the screen. The question for a fingerprint, the power menu and others are as large and
     * come from the system interface, too, and must never be taken for it.
     */
    internal suspend fun shadeOpen(): Boolean = withContext(Dispatchers.Default) {
        samsungs().any { (place, window) -> isShade(place, resources.displayMetrics.heightPixels) && isPanel(window.title?.toString().orEmpty(), namesOf(window.root)) }
    }

    /** The names of the parts of a window, as far as its upper levels go. */
    private fun namesOf(root: AccessibilityNodeInfo?): List<String> {
        val names = ArrayList<String>()
        var level = listOfNotNull(root)
        var left = 90
        while (level.isNotEmpty() && left > 0) {
            level.forEach { node -> node.viewIdResourceName?.let { names.add(it.substringAfter('/')) } }
            left -= level.size
            level = level.take(24).flatMap { node -> (0 until node.childCount.coerceAtMost(12)).mapNotNull { node.getChild(it) } }
        }
        return names
    }

    /** Where Samsung shows a notification that has just come, or null. */
    internal suspend fun popUp(): Rect? = withContext(Dispatchers.Default) {
        samsungs().map { it.first }.firstOrNull { isPopUp(it, resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels, resources.displayMetrics.density) }
    }

    /** The small sign with which Samsung greets earbuds, whichever of its apps that comes from, and what that calls itself. Asked for only right after they have connected. */
    internal suspend fun greeting(): Pair<Rect, String>? = withContext(Dispatchers.Default) {
        val screen = resources.displayMetrics
        runCatching {
            windows.firstNotNullOfOrNull { one ->
                val place = Rect().also { one.getBoundsInScreen(it) }
                if (!isSign(place, screen.widthPixels, screen.heightPixels, screen.density)) return@firstNotNullOfOrNull null
                val from = ownerOf(one) ?: return@firstNotNullOfOrNull null
                if (from == packageName || signers.none { from.startsWith(it) }) null else place to from
            }
        }.getOrNull()
    }

    /** Sends that notification back up, the way a finger would. It stays in the list. Whatever lies over it has to let touches through by then. */
    internal fun flick(place: Rect) {
        val way = Path().apply {
            moveTo(place.exactCenterX(), place.exactCenterY())
            lineTo(place.exactCenterX(), 2f)
        }
        runCatching { dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(way, 0L, 70L)).build(), null, null) }
    }

    /** Leaves nothing of Android's standing that was opened for this. */
    private suspend fun tidyUp() {
        finishInternet()
        if (shadeOpen()) {
            shut()
            delay(240L)
        }
    }

    /** Waits for [look] to find something, for at most [millis]. */
    private suspend fun await(millis: Long, look: () -> AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var waited = 0L
        while (waited < millis) {
            delay(80L)
            waited += 80L
            withContext(Dispatchers.Default) { look() }?.let { return it }
        }
        return null
    }

    /** Turns the panel's page, and tells whether there was one to turn. */
    private fun turn(): Boolean {
        var turned = false
        roots().forEach { root ->
            walk(root) { node ->
                if (!turned && node.isScrollable && "ager" in node.className?.toString().orEmpty() + node.viewIdResourceName.orEmpty()) {
                    turned = node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                }
            }
        }
        return turned
    }

    private fun shut() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) else performGlobalAction(GLOBAL_ACTION_BACK)
    }

    /**
     * Presses the button for [id], called one of [names], in Samsung's panel, out of sight, and tells [done] whether it was there. [leave]
     * puts SKUI's own panel away on a phone where this cannot be hidden, and where the button asks something, which would otherwise wait under that panel. [state]
     * hears what the button says about being on afterwards, or null if it says nothing.
     */
    fun press(id: String, names: List<String>, leave: () -> Unit, state: (Boolean?) -> Unit, done: (Boolean) -> Unit) {
        var pressed = false
        var asks = false
        unseen(leave, 4600L, {
            if (asks) leave()
            done(pressed)
        }) { inPanel(id, names, { asks = true }, state) { pressed = it } }
    }

    /** The windows of apps, and with [all] those of the system, too, that are large enough to ask something. None of SKUI's, and not the keyboard. */
    private fun others(all: Boolean): Set<Int> = runCatching {
        val screen = resources.displayMetrics
        windows.filter { one ->
            val place = Rect().also { one.getBoundsInScreen(it) }
            (one.type == AccessibilityWindowInfo.TYPE_APPLICATION || all && one.type == AccessibilityWindowInfo.TYPE_SYSTEM) &&
                place.width() > screen.widthPixels / 2 && place.height() > 90 * screen.density && ownerOf(one) != packageName
        }.map { it.id }.toSet()
    }.getOrDefault(emptySet())

    private suspend fun inPanel(id: String, names: List<String>, asks: () -> Unit, state: (Boolean?) -> Unit, tell: (Boolean) -> Unit) {
        val apps = withContext(Dispatchers.Default) { others(all = true) }
        val all = (names + ownNames(id)).distinct()
        val met = LinkedHashSet<String>()
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        var button = await(1300L) { tileIn(roots(), all) }
        var pages = 0
        while (button == null && pages < 5) {
            met += withContext(Dispatchers.Default) { namesIn(roots()) }
            if (!withContext(Dispatchers.Default) { turn() }) break
            pages++
            delay(330L)
            button = withContext(Dispatchers.Default) { tileIn(roots(), all) }
        }
        val target = button
        val was = target?.let { withContext(Dispatchers.Default) { stateOf(it) } }
        val pressed = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        tell(pressed)
        if (!pressed) seen += "Looked for $all in Samsung's panel, ${pages + 1} pages. Found: " + met.joinToString().ifEmpty { "nothing at all" }
        val net = id == "data" || id == "wifi"
        if (pressed && target != null) {
            // Until it says something else than before, or has opened something. Some are slow, and some never say anything.
            var now = was
            var waited = 0L
            while (waited < if (was == null || net) 220L else 900L) {
                delay(75L)
                waited += 75L
                now = withContext(Dispatchers.Default) { runCatching { if (target.refresh()) stateOf(target) else null }.getOrNull() }
                if (now != was || !net && withContext(Dispatchers.Default) { (others(all = false) - apps).isNotEmpty() }) break
            }
            if (was != null && now == was) seen += "Pressed $names, which said ${if (was) "on" else "off"} before and after it.\n"
            state(now)
        }
        shut()
        delay(380L)
        // A question that the button has asked, such as whether to hide the Secure Folder. Only the owner can answer that, so it must not lie under SKUI's panel.
        if (pressed && !net && withContext(Dispatchers.Default) { (others(all = true) - apps).isNotEmpty() }) {
            state(null)
            asks()
        }
        // Some buttons do not switch anything but open Android's Internet window, and what was wanted is a switch in there.
        if (pressed && net && internetOpen()) {
            tell(flip(id == "wifi", listOf("Wi-Fi", "WLAN") + ownNames("wifi"), 400L))
            finishInternet()
        }
    }

    /**
     * Asks Android to switch Bluetooth [on] or off. Any app that may see nearby devices can ask that, Android puts the question to the owner, and here it is answered with
     * yes, because that owner has just touched the button. It is a small window that is there at once, and no panel has to be leafed through.
     */
    fun bluetooth(on: Boolean, changed: () -> Boolean, leave: () -> Unit, done: (Boolean) -> Unit) {
        var agreed = false
        unseen(leave, 2600L, { done(agreed) }) {
            fun pages() = runCatching { windows.count { ownerOf(it) == SETTINGS } }.getOrDefault(0)
            val before = withContext(Dispatchers.Default) { pages() }
            val ask = Intent(if (on) BluetoothAdapter.ACTION_REQUEST_ENABLE else "android.bluetooth.adapter.action.REQUEST_DISABLE")
            val asked = runCatching { startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)) }.isSuccess
            var waited = 0L
            while (asked && !agreed && waited < 1700L) {
                delay(70L)
                waited += 70L
                // Some phones do it without asking.
                agreed = changed() || withContext(Dispatchers.Default) { yesIn(roots(pages = true)) }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            }
            if (!agreed) {
                seen += "\nBluetooth, asked of Android: " + if (!asked) "no such question" else "nothing to say yes to"
                // Whatever has come up instead does not stay.
                if (withContext(Dispatchers.Default) { pages() } > before) performGlobalAction(GLOBAL_ACTION_BACK)
            }
            delay(200L)
        }
    }

    /**
     * The same in Android's own Internet window, which every phone has: its switch for Wi-Fi or mobile data, or with [network]
     * that network. If it asks for a password, the window stays and is seen, since only its owner can type that.
     */
    fun net(wifi: Boolean, network: String?, leave: () -> Unit, done: (Boolean) -> Unit) {
        var did = false
        unseen(leave, if (network == null) 4600L else 6500L, { done(did) }) { inNet(wifi, network, leave) { did = it } }
    }

    private suspend fun inNet(wifi: Boolean, network: String?, leave: () -> Unit, tell: (Boolean) -> Unit) {
        val names = listOf("Wi-Fi", "WLAN") + ownNames("wifi")
        val window = Intent(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIFI_SETTINGS)
        val opened = runCatching { startActivity(window.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (network == null) {
            val switched = opened && flip(wifi, names, 1800L)
            tell(switched)
            if (!switched) seen += "\nIn the Internet window: " + if (!opened) "it did not open" else withContext(Dispatchers.Default) { switches(roots(pages = true)) }
            if (opened && !finishInternet()) performGlobalAction(GLOBAL_ACTION_BACK)
            delay(160L)
            return
        }
        val target = if (!opened) null else await(3200L) { network(network) }
        val pressed = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        tell(pressed)
        delay(700L)
        // Joining may have opened a window of another app that asks for the password. Going back would shut that one.
        val ours = roots(pages = true).any { root -> words(root).contains("Internet") || network(network) != null }
        // Only the owner can type a password, so SKUI's panel makes room for that.
        if (opened && ours) performGlobalAction(GLOBAL_ACTION_BACK) else if (opened && pressed) leave()
        delay(320L)
    }

    /** Presses the switch for Wi-Fi or mobile data in Android's Internet window, and says yes if Android asks whether that is really meant. */
    private suspend fun flip(wifi: Boolean, names: List<String>, wait: Long): Boolean {
        val target = await(wait) { netSwitchIn(roots(pages = true), wifi, names) } ?: return false
        if (!target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return false
        // "Turn off mobile data?" comes up the first time, in a small window of its own.
        if (!wifi) await(560L) { yesIn(roots()) }?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        delay(180L)
        return true
    }

    private fun internetOpen(): Boolean = internetIn(roots()) != null

    /** Shuts the Internet window, by its own button or by going back. False if none of its kind was there. */
    private suspend fun finishInternet(): Boolean {
        var met = false
        repeat(5) { turn ->
            val window = withContext(Dispatchers.Default) { internetIn(roots()) } ?: return met
            met = true
            val done = if (turn < 2) doneIn(window) else null
            if (done?.performAction(AccessibilityNodeInfo.ACTION_CLICK) != true) performGlobalAction(GLOBAL_ACTION_BACK)
            delay(240L)
        }
        return met
    }

    /** The last way: the main switch on the phone's own settings page that [page] opens, for a control called one of [names]. */
    fun main(id: String, names: List<String>, page: Intent, named: Boolean, leave: () -> Unit, done: (Boolean) -> Unit) {
        var pressed = false
        unseen(leave, 4400L, { done(pressed) }) { onPage(id, names, page, named) { pressed = it } }
    }

    private suspend fun onPage(id: String, names: List<String>, page: Intent, named: Boolean, tell: (Boolean) -> Unit) {
        val all = (names + ownNames(id)).distinct()
        page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        fun pages() = roots(pages = true).filter { it.packageName?.toString() == SETTINGS }
        val opened = runCatching { startActivity(page) }.isSuccess
        val target = if (!opened) null else await(2400L) { mainSwitchIn(pages(), all, named) }
        val pressed = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        tell(pressed)
        if (!pressed) seen += "\nOn the settings page: " + if (!opened) "it did not open" else withContext(Dispatchers.Default) { switches(pages()) }
        delay(300L)
        // Settings may have had another page open under this one.
        var back = 0
        while (opened && back < 3 && (back == 0 || pages().isNotEmpty())) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            back++
            delay(260L)
        }
    }

    /** What the switches in [roots] say about themselves. No other words, as those could be the names of networks. */
    private fun switches(roots: List<AccessibilityNodeInfo>): String {
        val out = ArrayList<String>()
        roots.forEach { root -> walk(root) { if (isSwitch(it)) out.add("“" + words(it).trim().take(40) + "” " + it.viewIdResourceName.orEmpty().substringAfter('/')) } }
        return "${roots.size} windows, switches: " + out.take(8).joinToString().ifEmpty { "none" }
    }

    /** Leafs through Samsung's panel once, out of sight, and tells the names of all its buttons. */
    fun look(leave: () -> Unit, done: (List<String>, Map<String, Boolean>) -> Unit) {
        val found = LinkedHashSet<String>()
        val states = HashMap<String, Boolean>()
        unseen(leave, 6500L, { done(found.toList(), states) }) { leaf(found, states) }
    }

    private suspend fun leaf(found: LinkedHashSet<String>, states: HashMap<String, Boolean>) {
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        delay(900L)
        var pages = 0
        while (pages < 7) {
            val page = withContext(Dispatchers.Default) { roots().let { namesIn(it) to statesIn(it) } }
            found += page.first
            states += page.second
            if (!withContext(Dispatchers.Default) { turn() }) break
            pages++
            delay(380L)
        }
        shut()
        delay(380L)
    }
}
