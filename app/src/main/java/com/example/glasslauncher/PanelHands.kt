package com.example.glasslauncher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

/** The main switch at the top of a page of the phone's settings: the first one that is no part of a list row with another name. */
internal fun mainSwitchIn(roots: List<AccessibilityNodeInfo>, names: List<String>): AccessibilityNodeInfo? {
    var found: AccessibilityNodeInfo? = null
    roots.forEach { root ->
        walk(root) { node ->
            if (found != null || !isSwitch(node)) return@walk
            val said = words(node).trim()
            val plain = said.isEmpty() || said.lowercase().split(' ', ',', '.').all { it.isEmpty() || it in states }
            if (plain || names.any { said.startsWith(plainMarks(it), ignoreCase = true) }) found = button(node)?.first ?: node
        }
    }
    return found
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
        runCatching { windows.mapNotNull { it.root }.filter { it.packageName?.toString().let { name -> name == SYSTEM || pages && name == SETTINGS } } }.getOrDefault(emptyList())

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
        "location" to listOf("quick_settings_location_label"), "nfc" to listOf("quick_settings_nfc_label"),
        "dark" to listOf("quick_settings_ui_mode_night_label"), "saver" to listOf("battery_detail_switch_title")
    )

    /** The row of the network called [name] in the same window. */
    private fun network(name: String): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        roots(pages = true).forEach { root -> walk(root) { node -> if (found == null && node.text?.toString() == name) found = button(node)?.first } }
        return found
    }

    // ---- The still picture in front ----

    private var curtain: View? = null

    /** A picture of the screen as it is, if this phone gives one. */
    private suspend fun shoot(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val shot = CompletableDeferred<Bitmap?>()
        runCatching {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    val buffer = screenshot.hardwareBuffer
                    shot.complete(runCatching { Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace) }.getOrNull())
                    buffer.close()
                }

                override fun onFailure(errorCode: Int) {
                    shot.complete(null)
                }
            })
        }.onFailure { shot.complete(null) }
        return withTimeoutOrNull(700L) { shot.await() }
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

    /** Does [what] behind the picture. Whatever happens, the picture never stays for longer than a few seconds. */
    private fun unseen(leave: () -> Unit, what: suspend () -> Unit) {
        // One thing at a time. The picture is in the way of any second tap anyway.
        if (job?.isActive == true) return
        job = scope.launch {
            // Without a picture SKUI's own panel has to be out of the way, because it lies above Samsung's.
            if (!cover()) {
                leave()
                delay(260L)
            }
            try {
                withTimeoutOrNull(6500L) { what() }
            } finally {
                uncover()
            }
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
     * puts SKUI's own panel away on a phone where this cannot be hidden.
     */
    fun press(id: String, names: List<String>, leave: () -> Unit, done: (Boolean) -> Unit) = unseen(leave) {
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
        val pressed = button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        if (!pressed) seen += "Looked for $all in Samsung's panel, ${pages + 1} pages. Found: " + met.joinToString().ifEmpty { "nothing at all" }
        if (pressed) delay(220L)
        shut()
        delay(380L)
        done(pressed)
    }

    /**
     * The same in Android's own Internet window, which every phone has: its switch for Wi-Fi or mobile data, or with [network]
     * that network. If it asks for a password, the window stays and is seen, since only its owner can type that.
     */
    fun net(wifi: Boolean, network: String?, leave: () -> Unit, done: (Boolean) -> Unit) = unseen(leave) {
        val names = listOf("Wi-Fi", "WLAN") + ownNames("wifi")
        val window = Intent(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIFI_SETTINGS)
        val opened = runCatching { startActivity(window.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        val target = if (!opened) null else await(if (network == null) 1800L else 3200L) {
            if (network == null) netSwitchIn(roots(pages = true), wifi, names) else network(network)
        }
        val pressed = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        if (!pressed && network == null) seen += "\nIn the Internet window: " + if (!opened) "it did not open" else withContext(Dispatchers.Default) { switches(roots(pages = true)) }
        delay(if (network == null) 260L else 700L)
        // Joining may have opened a window of another app that asks for the password. Going back would shut that one.
        val ours = roots(pages = true).any { root -> words(root).contains("Internet") || network(network.orEmpty()) != null }
        if (opened && (network == null || ours)) performGlobalAction(GLOBAL_ACTION_BACK)
        delay(320L)
        done(pressed)
    }

    /** The last way: the main switch on the phone's own settings page that [page] opens, for a control called one of [names]. */
    fun main(id: String, names: List<String>, page: Intent, leave: () -> Unit, done: (Boolean) -> Unit) = unseen(leave) {
        val all = (names + ownNames(id)).distinct()
        page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        fun pages() = roots(pages = true).filter { it.packageName?.toString() == SETTINGS }
        val opened = runCatching { startActivity(page) }.isSuccess
        val target = if (!opened) null else await(2600L) { mainSwitchIn(pages(), all) }
        val pressed = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        if (!pressed) seen += "\nOn the settings page: " + if (!opened) "it did not open" else withContext(Dispatchers.Default) { switches(pages()) }
        delay(300L)
        // Settings may have had another page open under this one.
        var back = 0
        while (opened && back < 3 && (back == 0 || pages().isNotEmpty())) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            back++
            delay(260L)
        }
        done(pressed)
    }

    /** What the switches in [roots] say about themselves. No other words, as those could be the names of networks. */
    private fun switches(roots: List<AccessibilityNodeInfo>): String {
        val out = ArrayList<String>()
        roots.forEach { root -> walk(root) { if (isSwitch(it)) out.add("“" + words(it).trim().take(40) + "” " + it.viewIdResourceName.orEmpty().substringAfter('/')) } }
        return "${roots.size} windows, switches: " + out.take(8).joinToString().ifEmpty { "none" }
    }

    /** Leafs through Samsung's panel once, out of sight, and tells the names of all its buttons. */
    fun look(leave: () -> Unit, done: (List<String>) -> Unit) = unseen(leave) {
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        delay(900L)
        val found = LinkedHashSet<String>()
        var pages = 0
        while (pages < 7) {
            found += withContext(Dispatchers.Default) { namesIn(roots()) }
            if (!withContext(Dispatchers.Default) { turn() }) break
            pages++
            delay(380L)
        }
        shut()
        delay(380L)
        done(found.toList())
    }
}
