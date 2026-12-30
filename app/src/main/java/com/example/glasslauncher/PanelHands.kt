package com.example.glasslauncher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The name of a button as a person would say it, from what the panel tells a screen reader: "Wi-Fi,On,Home" is "Wi-Fi". */
fun tileName(told: String): String =
    told.replace('\n', ',').split(',', '.', ';').first().trim().removeSuffix(" button").removeSuffix(" Button").trim()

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
 */
class PanelHands : AccessibilityService() {

    companion object {
        var running by mutableStateOf<PanelHands?>(null)
            private set

        private const val SYSTEM = "com.android.systemui"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    override fun onServiceConnected() {
        LauncherState.init(this)
        running = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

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
        scope.cancel()
    }

    /** The windows of the system interface, and of nothing else. */
    private fun roots(): List<AccessibilityNodeInfo> =
        runCatching { windows.mapNotNull { it.root }.filter { it.packageName?.toString() == SYSTEM } }.getOrDefault(emptyList())

    private fun walk(node: AccessibilityNodeInfo, depth: Int = 0, visit: (AccessibilityNodeInfo) -> Unit) {
        if (depth > 28) return
        visit(node)
        for (index in 0 until node.childCount) runCatching { node.getChild(index) }.getOrNull()?.let { walk(it, depth + 1, visit) }
    }

    private fun told(node: AccessibilityNodeInfo): String = (node.contentDescription ?: node.text)?.toString().orEmpty()

    /** The button that goes by one of [names], best the switch itself and not only the word under it, which opens a page. */
    private fun find(names: List<String>): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var worth = 0
        roots().forEach { root ->
            walk(root) { node ->
                val name = tileName(told(node))
                if (names.none { it.equals(name, ignoreCase = true) }) return@walk
                val kind = node.className?.toString().orEmpty()
                var clickable: AccessibilityNodeInfo? = node
                var steps = 0
                while (clickable != null && !clickable.isClickable && steps < 4) {
                    clickable = clickable.parent
                    steps++
                }
                val button = clickable?.takeIf { it.isClickable } ?: return@walk
                val value = 10 - steps * 2 + (if (kind.endsWith("Switch") || kind.endsWith("ToggleButton")) 4 else 0) + if (node.contentDescription != null) 2 else 0
                if (value > worth) {
                    worth = value
                    best = button
                }
            }
        }
        return best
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

    /** Opens Samsung's panel, presses the button and shuts the panel again. If the button is not there, [otherwise] is what happens. */
    fun press(names: List<String>, otherwise: () -> Unit) {
        job?.cancel()
        job = scope.launch {
            // SKUI's own panel has to be out of the way, because it lies above Samsung's.
            delay(260L)
            performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            var button: AccessibilityNodeInfo? = null
            var waited = 0L
            while (button == null && waited < 1500L) {
                delay(90L)
                waited += 90L
                button = withContext(Dispatchers.Default) { find(names) }
            }
            var pages = 0
            while (button == null && pages < 5 && withContext(Dispatchers.Default) { turn() }) {
                pages++
                delay(330L)
                button = withContext(Dispatchers.Default) { find(names) }
            }
            val pressed = button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            delay(if (pressed) 330L else 0L)
            shut()
            if (!pressed) {
                Toast.makeText(this@PanelHands, "Samsung's panel has no ${names.first()} button in it. Add it there and SKUI can press it.", Toast.LENGTH_LONG).show()
                delay(260L)
                otherwise()
            }
        }
    }

    /** Leafs through Samsung's panel once and tells the names of all its buttons. */
    fun look(done: (List<String>) -> Unit) {
        job?.cancel()
        job = scope.launch {
            delay(260L)
            performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            delay(900L)
            val found = LinkedHashSet<String>()
            var pages = 0
            while (pages < 7) {
                found += withContext(Dispatchers.Default) { names() }
                if (!withContext(Dispatchers.Default) { turn() }) break
                pages++
                delay(380L)
            }
            shut()
            done(found.toList())
        }
    }

    private fun names(): List<String> {
        val out = ArrayList<String>()
        roots().forEach { root ->
            walk(root) { node ->
                val kind = node.className?.toString().orEmpty()
                val place = node.viewIdResourceName.orEmpty().lowercase()
                val button = kind.endsWith("Switch") || kind.endsWith("ToggleButton") || "tile" in place || (node.isClickable && node.contentDescription != null)
                val name = tileName(told(node))
                if (button && looksLikeTile(name)) out.add(name)
            }
        }
        return out.distinctBy { it.lowercase() }
    }
}
