package com.example.glasslauncher

import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Words a request begins with, rather than the name of something. */
private val starters = setOf(
    "what", "what's", "whats", "who", "who's", "whos", "when", "when's", "where", "where's", "why", "how", "how's", "which", "whose", "is", "are",
    "was", "were", "do", "does", "did", "can", "could", "will", "would", "should", "tell", "show", "call", "text", "message", "send", "whatsapp",
    "remind", "set", "start", "stop", "cancel", "pause", "resume", "play", "turn", "switch", "open", "launch", "convert", "calculate", "translate",
    "navigate", "directions", "take", "wake", "add", "create", "write", "find", "read", "skip", "next", "increase", "decrease", "mute"
)
private val share = Regex("""^\d[\d.,]*\s*(?:%|percent)\s+of\b""", RegexOption.IGNORE_CASE)
private val sum = Regex("""^[\d\s.,()%+\-*/x×÷^]*\d[\d\s.,()%+\-*/x×÷^]*$""")

/**
 * Whether [text] is something to ask Siri rather than something to look for. The name of an app always wins, or
 * typing "Call" would never find the app called that.
 */
fun soundsLikeRequest(text: String, apps: List<String>): Boolean {
    val line = text.trim()
    if (line.isEmpty() || apps.any { it.startsWith(line, ignoreCase = true) }) return false
    if (line.endsWith("?")) return true
    if (share.containsMatchIn(line)) return true
    if (sum.matches(line)) return line.any { it in "+-*/x×÷^%" } && line.count { it.isDigit() } > 1
    val words = line.lowercase().replace('’', '\'').split(' ').filter { it.isNotEmpty() }
    return (words.size > 1 && words[0] in starters) || words.size > 3
}

/** The apps [text] may mean: those whose name begins with it, then those with a word that does, then the rest. */
fun <T> found(text: String, all: List<T>, name: (T) -> String): List<T> {
    val line = text.trim()
    if (line.isEmpty()) return emptyList()
    fun rank(label: String): Int = when {
        label.startsWith(line, ignoreCase = true) -> 0
        label.split(' ', '-', '.').any { it.startsWith(line, ignoreCase = true) } -> 1
        line.length > 1 && label.contains(line, ignoreCase = true) -> 2
        else -> 3
    }
    return all.filter { rank(name(it)) < 3 }.sortedBy { rank(name(it)) }
}

/** What has been typed into Search or Ask, and what that leads to. It outlives the field, which melts away after it. */
internal class Asking {
    var text by mutableStateOf("")

    /** Whether the results were asked for, although Siri would answer. */
    var results by mutableStateOf(false)

    fun clear() {
        text = ""
        results = false
    }
}

private class Finds(val apps: List<InstalledApp>, val request: Boolean)

@Composable
private fun rememberFinds(asking: Asking): Finds {
    val all = LauncherState.apps
    val wanted = asking.text.trim()
    val recent = LauncherState.recent
    val eight = LauncherState.prefs.searchMore
    return remember(all, wanted, recent, eight) {
        if (wanted.isEmpty()) {
            Finds(LauncherState.suggested(homeApps(all, LauncherState.prefs.showCopies), if (eight) 8 else 4), false)
        } else {
            // Personal apps before the work copies of the same name.
            Finds(found(wanted, all.sortedBy { it.user != null }) { it.label }.take(8), soundsLikeRequest(wanted, all.map { it.label }))
        }
    }
}

/**
 * The field of "Search or Ask" on the body of Siri: large words on black, what Return will do with them in grey
 * behind, and the microphone at the end of the line.
 */
@Composable
internal fun AskLine(host: SiriFace, asking: Asking) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // The keyboard comes once the field has nearly opened, so that the two do not fight over the frames.
        delay(170L)
        runCatching { focus.requestFocus() }
    }
    val finds = rememberFinds(asking)
    val wanted = asking.text.trim()
    val first = finds.apps.firstOrNull()?.takeIf { wanted.isNotEmpty() && !finds.request && it.label.startsWith(wanted, ignoreCase = true) }
    fun send() {
        when {
            wanted.isEmpty() -> Unit
            first != null -> host.start(first)
            else -> host.submit(wanted, typed = true)
        }
    }
    val after = if (wanted.isEmpty()) "" else if (first != null) "— Open" else "— Ask Siri"
    val style = TextStyle(color = Color.White, fontSize = ptText(20f), lineHeight = ptText(23.5f))
    val measurer = rememberTextMeasurer()
    var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    var room by remember { mutableIntStateOf(0) }
    val space = pt(6f)
    Row(Modifier.fillMaxWidth().padding(start = pt(37.5f), end = pt(33f), top = pt(42f), bottom = pt(38f)), verticalAlignment = Alignment.Top) {
        BasicTextField(
            value = asking.text,
            onValueChange = {
                host.touch()
                // Some keyboards write a line break instead of sending.
                if ('\n' in it) send() else {
                    asking.text = it
                    asking.results = false
                }
            },
            textStyle = style, cursorBrush = SolidColor(Color.White), maxLines = 4, onTextLayout = { laid = it },
            keyboardOptions = KeyboardOptions(imeAction = if (first != null) ImeAction.Go else ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }, onGo = { send() }),
            modifier = Modifier.weight(1f).focusRequester(focus).onSizeChanged { room = it.width }.semantics { contentDescription = "Search or Ask" },
            decorationBox = { field ->
                val now = laid
                val last = (now?.lineCount ?: 1) - 1
                val end = if (now == null || asking.text.isEmpty()) 0f else now.getLineRight(last)
                val wide = remember(after, style) { if (after.isEmpty()) 0 else measurer.measure(after, style).size.width }
                // It follows the words where there is room for it, and otherwise begins a line of its own.
                val below = after.isNotEmpty() && room > 0 && end + wide + 12f > room
                Column {
                    Box(contentAlignment = Alignment.TopStart) {
                        if (asking.text.isEmpty()) Text("Search or Ask", color = Color.White.copy(alpha = 0.42f), style = style, maxLines = 1)
                        field()
                        if (after.isNotEmpty() && !below && now != null) {
                            Text(
                                after, color = Color.White.copy(alpha = 0.5f), style = style, maxLines = 1,
                                modifier = Modifier.offset { IntOffset(end.roundToInt() + space.roundToPx(), now.getLineTop(last).roundToInt()) }
                            )
                        }
                    }
                    if (below) Text(after, color = Color.White.copy(alpha = 0.5f), style = style, maxLines = 1)
                }
            }
        )
        Spacer(Modifier.width(pt(8f)))
        Icon(
            Icons.Rounded.Mic, "Speak to Siri", Modifier.clip(CircleShape).clickable { host.listen() }.size(pt(25f)), Color.White.copy(alpha = 0.62f)
        )
    }
}

/**
 * What stands under the field: apps and things they can do, or, when the words are for Siri, only the way to the
 * results. [live] is the Home Screen, for the dark glass to soften.
 */
@Composable
internal fun SearchResults(host: SiriFace, asking: Asking, live: GraphicsLayer?, modifier: Modifier) {
    val finds = rememberFinds(asking)
    CompositionLocalProvider(LocalGlassSource provides live, LocalGlassPlain provides (live == null), LocalGlassModule provides (live == null)) {
        Box(modifier, contentAlignment = Alignment.TopCenter) {
            if (finds.request && !asking.results) {
                Row(
                    Modifier.glass(pt(21f), gel = false, haze = 20.dp).background(Color.Black.copy(alpha = GlassMix.under(0.56f))).clickable { asking.results = true }
                        .height(pt(42f)).padding(start = pt(12f), end = pt(16f)),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(pt(8f))
                ) {
                    val icons = finds.apps.take(2)
                    if (icons.isEmpty()) Icon(Icons.Rounded.Search, null, Modifier.size(pt(20f)), Color.White) else Box(Modifier.width(pt(if (icons.size > 1) 36f else 24f))) {
                        icons.reversed().forEachIndexed { at, app ->
                            Image(app.icon, null, Modifier.padding(start = if (icons.size > 1 && at == 0) pt(12f) else 0.dp).size(pt(24f)))
                        }
                    }
                    Text("Show Results", color = Color.White, fontSize = ptText(16.5f), fontWeight = FontWeight.Medium, maxLines = 1)
                }
            } else {
                Box(
                    Modifier.fillMaxWidth().glass(pt(40f), gel = false, haze = 24.dp).background(Color.Black.copy(alpha = GlassMix.under(0.58f)))
                        // Touches between the rows stay here, rather than closing it all.
                        .pointerInput(Unit) { detectTapGestures { } }
                        .animateContentSize(iosSpring(0.36f, 0.95f))
                ) { Results(host, asking, finds) }
            }
        }
    }
}

@Composable
private fun Results(host: SiriFace, asking: Asking, finds: Finds) {
    val context = LocalContext.current
    val wanted = asking.text.trim()
    val prefs = LauncherState.prefs
    // Only the default Home app may see what other apps offer to do. For anyone else these rows are not there.
    val source = if (wanted.isEmpty()) finds.apps.take(4) else finds.apps.take(1)
    val doings by produceState(emptyList<Pair<InstalledApp, ShortcutInfo>>(), source.map { it.key }) {
        value = withContext(Dispatchers.IO) {
            if (wanted.isEmpty()) source.mapNotNull { app -> shortcutsFor(context, app).firstOrNull()?.let { app to it } }.take(2)
            else source.flatMap { app -> shortcutsFor(context, app).take(3).map { app to it } }
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        if (finds.apps.isNotEmpty()) {
            Column(
                Modifier.padding(start = pt(16f), end = pt(16f), top = pt(21f), bottom = pt(11f)), verticalArrangement = Arrangement.spacedBy(pt(15f))
            ) {
                finds.apps.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        repeat(4) { at ->
                            val app = row.getOrNull(at)
                            if (app == null) Spacer(Modifier.weight(1f)) else FoundApp(
                                app, Modifier.weight(1f), onOpen = { host.start(app, it) },
                                // As on iOS, holding one of them switches between four and eight.
                                onHold = if (wanted.isEmpty()) ({ LauncherState.update(prefs.copy(searchMore = !prefs.searchMore)) }) else null
                            )
                        }
                    }
                }
            }
        }
        val rows = buildList<@Composable () -> Unit> {
            doings.forEach { (app, doing) ->
                add {
                    FoundRow(doing.shortLabel?.toString().orEmpty(), { Image(app.icon, null, Modifier.size(pt(30f))) }, rememberShortcutArt(doing)) {
                        host.end()
                        Arrivals.open(context, app) { runCatching { context.getSystemService(LauncherApps::class.java).startShortcut(doing, null, null) } }
                    }
                }
            }
            if (wanted.isNotEmpty()) {
                add { FoundRow("Ask Siri “$wanted”", { SiriOrb(pt(28f)) }) { host.submit(wanted, typed = true) } }
                add { FoundRow("Search the Web for “$wanted”", { RowSign(Icons.Rounded.Language, Color(0xFF0A84FF)) }) { host.search(wanted) } }
                add {
                    FoundRow("Search Play Store for “$wanted”", { RowSign(Icons.Rounded.Shop, Color(0xFF34A853)) }) {
                        host.open(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${Uri.encode(wanted)}&c=apps")))
                    }
                }
            }
        }
        rows.forEachIndexed { at, row ->
            if (at > 0) Box(Modifier.fillMaxWidth().padding(start = pt(68f), end = pt(22f)).height(0.5.dp).background(Color.White.copy(alpha = 0.18f)))
            row()
        }
        Spacer(Modifier.height(pt(if (rows.isEmpty()) 9f else 7f)))
    }
}

@Composable
private fun RowSign(icon: ImageVector, color: Color) {
    Box(Modifier.size(pt(30f)).clip(ContinuousShape(pt(7.5f))).background(color), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(pt(19f)), Color.White)
    }
}

@Composable
private fun FoundApp(app: InstalledApp, modifier: Modifier, onOpen: (Offset?) -> Unit, onHold: (() -> Unit)?) {
    val haptics = LocalHapticFeedback.current
    val open by rememberUpdatedState(onOpen)
    val hold by rememberUpdatedState(onHold)
    val seat = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var down by remember { mutableStateOf(false) }
    val press = animateFloatAsState(if (down) 0.9f else 1f, iosFloat(0.26f, 0.8f), label = "press")
    Column(
        modifier.pointerInput(app.key) {
            detectTapGestures(
                onPress = {
                    down = true
                    tryAwaitRelease()
                    down = false
                },
                onLongPress = {
                    hold?.let {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        it()
                    }
                },
                onTap = { open(seat[0]?.takeIf { it.isAttached }?.boundsInRoot()?.center) }
            )
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            app.icon, app.label,
            Modifier.size(pt(62f)).onGloballyPositioned { seat[0] = it }.graphicsLayer {
                scaleX = press.value
                scaleY = press.value
            }
        )
        Spacer(Modifier.height(pt(6f)))
        Text(app.label, color = Color.White, fontSize = ptText(12.5f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FoundRow(words: String, sign: @Composable () -> Unit, art: ImageBitmap? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).height(pt(58f)).padding(start = pt(23f), end = pt(22f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(pt(30f)), contentAlignment = Alignment.Center) { sign() }
        Text(
            words, color = Color.White, fontSize = ptText(17f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = pt(15f), end = pt(10f))
        )
        if (art != null) Image(art, null, Modifier.size(pt(22f)).clip(CircleShape))
    }
}
