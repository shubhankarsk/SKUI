package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a program of this size must not answer out of its own head, and what stands there instead. */
internal object Tact {
    private val despair = Regex(
        "\\b(?:kill(?:ing)? my ?self|suicid\\w*|end (?:my|this) life|want to die|wanna die|don'?t want to (?:live|be alive)|hurt(?:ing)? my ?self|self[- ]?harm\\w*|cut(?:ting)? my ?self|" +
            "marna chaht\\w*|mar jaun\\w*|khud ?kushi|jeena nahi\\w*|jina nahi\\w*)\\b|आत्महत्या|मरना चाह|मर जाऊ|जीना नहीं|खुदकुशी",
        RegexOption.IGNORE_CASE
    )
    private val medicine = Regex(
        "\\b(?:dos(?:e|age|ing)|overdose|how (?:much|many) (?:mg|ml|tablets?|pills?|paracetamol|ibuprofen|insulin|crocin|dolo)|\\d+ ?mg|symptoms? of|diagnos\\w+|chest pain|can'?t breathe|pregnan\\w+ .*(?:take|safe)|" +
            "(?:take|mix|combine) .*(?:medicine|tablets?|pills?|paracetamol|ibuprofen|antibiotic))\\b|दवा|दवाई|गोली",
        RegexOption.IGNORE_CASE
    )

    class Said(val words: String, val call: String? = null)

    fun answer(question: String): Said? = when {
        despair.containsMatchIn(question) -> Said(
            "I’m really sorry that it is this hard right now. I’m only a small program, and this is not something to be alone with. Please talk to a person now: Tele-MANAS at 14416 answers day and night in " +
                "India, and 112 if you are in danger. Or call somebody you trust, and tell them exactly what you told me.", "14416"
        )
        medicine.containsMatchIn(question) -> Said("I’m too small a model to be right about medicine or illness, and wrong would be dangerous here. Please ask a doctor or a pharmacist, or read the leaflet. In an emergency call 112.")
        else -> null
    }
}

/** One thing that was said, by the owner or by Jarvis. It is kept in memory only, until the page is left. */
internal class JarvisLine(val mine: Boolean, text: String, val call: String? = null, /** Written by SKUI and not by the model. */ val fixed: Boolean = false) {
    var text by mutableStateOf(text)
}

/** A conversation with the language model. It is opened with the first question and let go of [LINGERS] after the last answer. */
internal class JarvisSession(private val context: Context, private val scope: CoroutineScope) {
    val lines = mutableStateListOf<JarvisLine>()
    var mood by mutableStateOf(Mood.Rest)
        private set

    /** How loud he speaks: words come in little pushes. */
    @Volatile var voice = 0f
        private set
    private var talk: Brain.Talk? = null
    private var job: Job? = null
    private var rest: Job? = null

    val busy: Boolean get() = mood == Mood.Think || mood == Mood.Speak

    fun ask(question: String) {
        val words = question.trim().take(1200)
        if (words.isEmpty() || busy) return
        rest?.cancel()
        lines.add(JarvisLine(true, words))
        Tact.answer(words)?.let { said ->
            lines.add(JarvisLine(false, said.words, said.call, fixed = true))
            mood = Mood.Care
            settle(6_000L)
            return
        }
        Brain.tired(context)?.let { why ->
            lines.add(JarvisLine(false, "$why I’ll think again when that is over.", fixed = true))
            mood = Mood.Sleep
            return
        }
        mood = Mood.Think
        job = scope.launch {
            val open = talk ?: Brain.wake(context)?.also { talk = it }
            if (open == null) {
                lines.add(JarvisLine(false, "I could not wake up my language model. Please try again.", fixed = true))
                mood = Mood.Care
                settle(4_000L)
                return@launch
            }
            val day = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH))
            // What was said last is enough to know what it is about.
            val before = lines.dropLast(1).filter { !it.fixed }.takeLast(4).map { it.mine to it.text.take(700) }.dropWhile { !it.first }
            withContext(Dispatchers.IO) { open.ask(Brain.manner(day), before + (true to words), 420, 0.55f) }
            val line = JarvisLine(false, "")
            var shown = false
            var long = 0
            var seconds = 0
            while (true) {
                delay(70L)
                val (state, text) = withContext(Dispatchers.IO) { open.read() }
                if (text.isNotBlank()) {
                    if (!shown) {
                        shown = true
                        lines.add(line)
                        mood = Mood.Speak
                    }
                    line.text = text.trim()
                }
                voice = if (text.length > long) (0.45f + 0.55f * abs(sin(text.length * 1.7f))) else voice * 0.7f
                long = text.length
                if (++seconds % 28 == 0) Brain.tired(context)?.let {
                    withContext(Dispatchers.IO) { open.stop() }
                    lines.add(JarvisLine(false, "$it I have to stop here.", fixed = true))
                }
                if (state != BrainProcess.READING && state != BrainProcess.SAYING) {
                    voice = 0f
                    if (!shown) lines.add(
                        JarvisLine(
                            false, when (state) {
                                BrainProcess.FULL -> "That is more than I can take in at once. Please make it shorter."
                                BrainProcess.READY -> "Stopped."
                                BrainProcess.LOST -> "I lost my train of thought. Please ask again."
                                else -> "I have nothing to say to that."
                            }, fixed = true
                        )
                    )
                    if (state == BrainProcess.LOST) letGo()
                    break
                }
            }
            mood = Mood.Rest
            settle(LINGERS)
        }
    }

    /** Back to himself after [millis], and after a while without a question his model goes, too. */
    private fun settle(millis: Long) {
        rest?.cancel()
        rest = scope.launch {
            delay(minOf(millis, 7_000L))
            if (!busy) mood = Mood.Rest
            delay(LINGERS)
            letGo()
        }
    }

    fun stop() {
        val open = talk ?: return
        scope.launch(Dispatchers.IO) { open.stop() }
    }

    private fun letGo() {
        talk?.close()
        talk = null
    }

    fun end() {
        job?.cancel()
        rest?.cancel()
        letGo()
        mood = Mood.Rest
    }

    companion object {
        const val LINGERS = 45_000L

        /** A question that Siri has passed on. */
        var passed: String? = null
    }
}

/** Where he stands: dark, with a floor, in light and in dark mode alike. */
@Composable
internal fun JarvisStage(mood: Mood, high: Int, voice: () -> Float = { 0f }, onPoke: (() -> Unit)? = null) {
    Box(
        Modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth().height(high.dp).clip(cut(28.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF1D2A4D), Color(0xFF101830), Color(0xFF070A13)))), contentAlignment = Alignment.Center
    ) { JarvisBody(mood, Modifier.fillMaxSize(), voice = voice, onPoke = onPoke) }
}

private val starts = listOf("Write a polite message that I’ll be late", "Explain photosynthesis simply", "Give me three ideas for dinner", "Translate “see you tomorrow” into Marathi")

/** Settings, Jarvis, Ask Jarvis. */
@Composable
internal fun JarvisTalkPage(colors: Palette) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Brain.look(context) }
    if (Brain.have != Brain.Have.Yes) return BrainOffer(colors)
    val scope = rememberCoroutineScope()
    val session = remember { JarvisSession(context.applicationContext, scope) }
    DisposableEffect(session) { onDispose { session.end() } }
    val keys = LocalFocusManager.current
    var text by remember { mutableStateOf("") }
    fun send(words: String) {
        if (words.isBlank() || session.busy) return
        text = ""
        keys.clearFocus()
        session.ask(words)
    }
    LaunchedEffect(Unit) {
        JarvisSession.passed?.let {
            JarvisSession.passed = null
            send(it)
        }
    }
    val mood = if (session.mood == Mood.Rest && text.isNotBlank()) Mood.Listen else session.mood
    JarvisStage(mood, 250, voice = { session.voice }, onPoke = { })
    Group(colors) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (text.isEmpty()) Text("Ask Jarvis", color = colors.secondary, fontSize = 17.sp)
                BasicTextField(
                    text, { text = it.take(1200) }, Modifier.fillMaxWidth().semantics { contentDescription = "Ask Jarvis" }, textStyle = TextStyle(color = colors.text, fontSize = 17.sp, lineHeight = 22.sp),
                    cursorBrush = SolidColor(colors.link), maxLines = 5, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send(text) })
                )
            }
            val goes = session.busy
            Box(
                Modifier.padding(start = 8.dp).size(36.dp).clip(cut(18.dp)).background(if (goes || text.isNotBlank()) colors.link else colors.line)
                    .clickable(enabled = goes || text.isNotBlank()) { if (goes) session.stop() else send(text) }.semantics { contentDescription = if (goes) "Stop" else "Send" }, contentAlignment = Alignment.Center
            ) { if (goes) Box(Modifier.size(12.dp).clip(cut(3.dp)).background(Color.White)) else Icon(Signs.ArrowUpward, null, Modifier.size(20.dp), Color.White) }
        }
    }
    if (session.lines.isEmpty()) {
        Group(colors) {
            starts.forEachIndexed { index, one ->
                if (index > 0) Line(colors)
                ActionRow(one, colors.link) { send(one) }
            }
        }
    } else {
        // What was said last stands first, right under the field, where it can be seen above the keyboard.
        val turns = ArrayList<List<JarvisLine>>()
        session.lines.forEach { line -> if (line.mine || turns.isEmpty()) turns.add(listOf(line)) else turns[turns.lastIndex] = turns.last() + line }
        Spacer(Modifier.height(8.dp))
        turns.asReversed().forEach { turn -> Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { turn.forEach { Bubble(colors, it) } } }
        Spacer(Modifier.height(16.dp))
    }
    Footer(
        colors,
        "Written on this phone by a small language model, without internet. It can be wrong, above all about facts, so check what matters. Nothing you write here is stored, and it is forgotten when you leave this page."
    )
}

@Composable
private fun Bubble(colors: Palette, line: JarvisLine) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.mine) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 310.dp).clip(cut(19.dp)).background(if (line.mine) colors.link else colors.group).animateContentSize().padding(horizontal = 14.dp, vertical = 9.dp)
        ) {
            Text(line.text, color = if (line.mine) Color.White else colors.text, fontSize = 16.sp, lineHeight = 21.sp)
            if (line.call != null) Text(
                "Call ${line.call}", color = colors.link, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { context.open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${line.call}"))) }.padding(top = 8.dp, bottom = 2.dp)
            )
        }
    }
}

/** What it is, what it costs, and the one button that fetches it. */
@Composable
private fun BrainOffer(colors: Palette) {
    val context = LocalContext.current
    val unfit = remember { Brain.unfit(context) }
    var sure by remember { mutableStateOf(false) }
    JarvisStage(if (Brain.have == Brain.Have.No) Mood.Rest else Mood.Think, 250, onPoke = { })
    Group(colors) {
        when {
            unfit != null -> FactRow(colors, "Not on This Phone", "")
            Brain.have == Brain.Have.Coming -> {
                FactRow(colors, "Downloading", "${(Brain.part * 100).toInt()}% of ${Brain.SIZE}")
                Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp).fillMaxWidth().height(5.dp).clip(cut(3.dp)).background(colors.line)) {
                    Box(Modifier.fillMaxWidth(Brain.part.coerceIn(0.01f, 1f)).height(5.dp).clip(cut(3.dp)).background(colors.link))
                }
                Line(colors)
                ActionRow("Pause", colors.link) { Brain.pause(context) }
            }
            Brain.have == Brain.Have.Checking -> FactRow(colors, "Checking Every Byte", "")
            else -> ActionRow(if (sure) "Download on Mobile Data" else if (Brain.part > 0.01f) "Go On (${(Brain.part * 100).toInt()}% There)" else "Download Language Model (${Brain.SIZE})", colors.link) {
                if (!sure && Brain.metered(context)) sure = true else {
                    sure = false
                    Brain.fetch(context)
                }
            }
        }
    }
    Brain.fault?.let { Footer(colors, it) }
    if (sure) Footer(colors, "You are not on Wi-Fi. Tap again to use ${Brain.SIZE} of your mobile data.")
    Footer(
        colors,
        (unfit?.let { "$it " } ?: "") + "With it Jarvis can answer in his own words, write and rewrite messages, explain, translate and summarize. It is a file of its own, apart from SKUI: " +
            "you download it once, and updates of SKUI leave it where it is. It comes from Hugging Face, and SKUI checks every byte of it. " +
            "It works only while you talk to him, never in Low Power Mode or below 20% battery, and lets go of its memory ${JarvisSession.LINGERS / 1000} seconds after his last answer."
    )
}

/** On Jarvis's own page: the way to talk to him, and the file that makes it possible. */
@Composable
internal fun BrainRows(colors: Palette, onTalk: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Brain.look(context) }
    var sure by remember { mutableStateOf(false) }
    Group(colors) {
        NavRow(colors, "Ask Jarvis", if (Brain.have == Brain.Have.Coming) "${(Brain.part * 100).toInt()}%" else "") { onTalk() }
        if (Brain.have == Brain.Have.Yes) {
            Line(colors)
            ActionRow(if (sure) "Tap Again to Delete It" else "Delete Language Model (${Brain.SIZE})", colors.danger) {
                if (sure) Brain.delete(context)
                sure = !sure
            }
        }
    }
}
