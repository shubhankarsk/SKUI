package com.example.glasslauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** English as it is spoken where the phone is, since that is the language Siri understands here. */
internal fun spokenLocale(): Locale {
    val here = Locale.getDefault()
    val known = setOf("IN", "US", "GB", "AU", "CA", "IE", "NZ", "SG", "ZA")
    return Locale("en", if (here.country in known) here.country else if (here.language == "en") "US" else "IN")
}

/** Holds other sounds back for as long as Siri listens or speaks. */
private class Quiet(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var held: AudioFocusRequest? = null

    fun hold(listening: Boolean) {
        release()
        val gain = if (listening) AudioManager.AUDIOFOCUS_GAIN_TRANSIENT else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        val request = AudioFocusRequest.Builder(gain).setAudioAttributes(speech).build()
        held = request
        runCatching { audio.requestAudioFocus(request) }
    }

    fun release() {
        held?.let { runCatching { audio.abandonAudioFocusRequest(it) } }
        held = null
    }

    companion object {
        val speech: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    }
}

/** Why nothing was understood. */
internal enum class Deaf { Silence, Offline, NoMicrophone, NoEngine, Trouble }

/**
 * The phone's own speech recognition, Google's or Samsung's, whichever it has. Words arrive while they are
 * still being spoken. If one engine cannot do it the next is tried, without the listener noticing.
 */
internal class Ear(
    private val context: Context,
    private val onLevel: (Float) -> Unit,
    private val onWords: (String) -> Unit,
    private val onDone: (String) -> Unit,
    private val onDeaf: (Deaf) -> Unit
) : RecognitionListener {
    private val main = Handler(Looper.getMainLooper())
    private val side = Handler(Looper.getMainLooper())
    private val quiet = Quiet(context)
    private var recognizer: SpeechRecognizer? = null
    private var engines: List<ComponentName?> = emptyList()
    private var engine = 0
    private var plainEnglish = false
    private var retried = false
    private var words = ""
    private var hints: List<String> = emptyList()
    private var startedAt = 0L
    private var breath: Breath? = null
    var listening = false
        private set

    /** With [breath] the first words have been said already, and the recognizer gets them from there. */
    fun start(hints: List<String>, breath: Breath? = null) {
        stop()
        this.hints = hints
        this.breath = breath
        words = ""
        engine = 0
        plainEnglish = false
        retried = false
        // The phone's chosen engine first, then every other one it has.
        val others = runCatching {
            context.packageManager.queryIntentServices(Intent("android.speech.RecognitionService"), 0)
                .mapNotNull { it.serviceInfo }.sortedByDescending { it.packageName.startsWith("com.google") }
                .map { ComponentName(it.packageName, it.name) }
        }.getOrDefault(emptyList())
        engines = (if (SpeechRecognizer.isRecognitionAvailable(context)) listOf(null) else emptyList<ComponentName?>()) + others
        if (engines.isEmpty()) {
            drop()
            return onDeaf(Deaf.NoEngine)
        }
        listening = true
        quiet.hold(listening = true)
        open()
    }

    private fun open() {
        recognizer?.let { runCatching { it.destroy() } }
        startedAt = SystemClock.elapsedRealtime()
        val name = engines[engine]
        val made = runCatching {
            if (name == null) SpeechRecognizer.createSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context, name)
        }.getOrNull() ?: return next(Deaf.NoEngine)
        recognizer = made
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (plainEnglish) "en-US" else spokenLocale().toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        // Names of apps are not in any dictionary, so the engine is told about them.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && hints.isNotEmpty()) {
            ask.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(hints.take(200)))
        }
        val source = breath?.source()
        if (source == null) drop() else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ask.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, source)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RATE)
            follow()
        }
        runCatching {
            made.setRecognitionListener(this)
            made.startListening(ask)
            Trace.note(Trace.Kind.Microphone, "Siri")
        }.onFailure { return next(Deaf.Trouble) }
        watch(9000L)
    }

    private fun drop() {
        breath?.close()
        breath = null
    }

    /**
     * Not every recognizer takes sound from an app. One that does not opens the microphone itself, and then this one has
     * to let go of it. One that says nothing although somebody speaks is asked again in the ordinary way.
     */
    private fun follow() {
        val audio = context.getSystemService(AudioManager::class.java)
        val task = object : Runnable {
            override fun run() {
                val mine = breath ?: return
                if (!listening) return
                val other = runCatching { audio.activeRecordingConfigurations.any { it.clientAudioSessionId != mine.session } }.getOrDefault(false)
                when {
                    other -> drop()
                    words.isEmpty() && mine.voiced > 25 -> {
                        drop()
                        open()
                    }
                    else -> {
                        onLevel(mine.loud)
                        side.postDelayed(this, 60L)
                    }
                }
            }
        }
        side.removeCallbacksAndMessages(null)
        side.postDelayed(task, 60L)
    }

    /** Engines are supposed to notice silence by themselves. This is for when they do not. */
    private fun watch(patience: Long) {
        main.removeCallbacksAndMessages(null)
        main.postDelayed({
            if (listening) {
                if (words.isBlank()) deaf(Deaf.Silence) else done(words)
            }
        }, patience)
    }

    /** Takes what has been heard so far as the whole of it. */
    fun finish() {
        if (!listening) return
        if (words.isBlank()) deaf(Deaf.Silence) else done(words)
    }

    private fun done(text: String) {
        stop()
        onDone(text)
    }

    private fun deaf(why: Deaf) {
        stop()
        onDeaf(why)
    }

    private fun next(why: Deaf) {
        if (!listening) return
        drop()
        if (engine < engines.lastIndex) {
            engine++
            main.postDelayed({ if (listening) open() }, 60L)
        } else {
            deaf(why)
        }
    }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        side.removeCallbacksAndMessages(null)
        listening = false
        drop()
        quiet.release()
        recognizer?.let { old ->
            recognizer = null
            runCatching { old.cancel() }
            runCatching { old.destroy() }
        }
    }

    override fun onRmsChanged(rmsdB: Float) {
        // Engines report roughly -2 for silence to 10 for a raised voice.
        if (listening && breath == null) onLevel(((rmsdB + 1f) / 10f).coerceIn(0f, 1f))
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        if (!listening || text.isBlank() || text == words) return
        words = text
        onWords(text)
        watch(3500L)
    }

    override fun onResults(results: Bundle?) {
        if (!listening) return
        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().ifBlank { words }
        if (text.isBlank()) deaf(Deaf.Silence) else done(text)
    }

    override fun onError(error: Int) {
        if (!listening) return
        if (words.isNotBlank()) return done(words)
        // It could not use what it was handed. The same engine gets the microphone instead.
        if (breath != null) {
            drop()
            if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) return open()
        }
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> deaf(Deaf.Silence)
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> next(Deaf.NoMicrophone)
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> next(Deaf.Offline)
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> if (retried) next(Deaf.Trouble) else {
                retried = true
                main.postDelayed({ if (listening) open() }, 350L)
            }
            // The language is not there: the same engine in American English, before another engine.
            LANGUAGE_NOT_SUPPORTED, LANGUAGE_UNAVAILABLE -> if (plainEnglish) next(Deaf.NoEngine) else {
                plainEnglish = true
                open()
            }
            else -> next(Deaf.Trouble)
        }
    }

    override fun onReadyForSpeech(params: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() = onLevel(0f)
    override fun onEvent(eventType: Int, params: Bundle?) = Unit

    private companion object {
        const val LANGUAGE_NOT_SUPPORTED = 12
        const val LANGUAGE_UNAVAILABLE = 13
    }
}

/** Reads answers aloud, in the voice chosen in Settings. Samsung keeps its own voices from other apps, so Google's come first. */
internal class Speaker(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val quiet = Quiet(context)
    private var engine: TextToSpeech? = null
    private var ready = false
    private var waiting: String? = null
    private var after: (() -> Unit)? = null
    private var turn = 0

    fun prepare() {
        if (engine == null) open(LauncherState.prefs.siriEngine.ifEmpty { GOOGLE_VOICES })
    }

    private fun open(name: String?) {
        ready = false
        var made: TextToSpeech? = null
        made = TextToSpeech(context, { status ->
            main.post {
                val mine = made
                if (mine == null || engine !== mine) return@post
                if (status == TextToSpeech.SUCCESS) tune(mine) else {
                    runCatching { mine.shutdown() }
                    engine = null
                    if (name != null) open(null) else finished()
                }
            }
        }, name)
        engine = made
    }

    private fun tune(voice: TextToSpeech) {
        ready = true
        runCatching {
            voice.setAudioAttributes(Quiet.speech)
            voice.dress(LauncherState.prefs.siriVoice, LauncherState.prefs.siriPace)
            voice.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) = ended(utteranceId)

                @Deprecated("Android still asks for it")
                override fun onError(utteranceId: String?) = ended(utteranceId)
            })
        }
        waiting?.let { speak(it) }
    }

    private fun ended(id: String?) {
        main.post { if (id == turn.toString()) finished() }
    }

    private fun finished() {
        main.removeCallbacksAndMessages(null)
        quiet.release()
        waiting = null
        val next = after
        after = null
        next?.invoke()
    }

    /** Says [text], then runs [then], also when this phone turns out to have no voice. */
    fun say(text: String, then: () -> Unit) {
        hush()
        prepare()
        after = then
        waiting = text
        // Nothing may wait for ever for a voice that never comes.
        main.postDelayed({ finished() }, 2500L + text.length * 110L)
        if (ready) speak(text)
    }

    private fun speak(text: String) {
        waiting = null
        turn++
        quiet.hold(listening = false)
        val asked = engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, turn.toString())
        if (asked != TextToSpeech.SUCCESS) finished()
    }

    fun hush() {
        main.removeCallbacksAndMessages(null)
        after = null
        waiting = null
        turn++
        runCatching { engine?.stop() }
        quiet.release()
    }

    fun end() {
        hush()
        runCatching { engine?.shutdown() }
        engine = null
        ready = false
    }
}
