package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

internal const val GOOGLE_VOICES = "com.google.android.tts"

/** One voice of a speech engine. [country] is the accent it speaks English with. */
internal data class VoiceChoice(val name: String, val country: String, val quality: Int, val online: Boolean)

/** What iOS calls the accents of English. */
internal fun variety(country: String): String = when (country) {
    "US" -> "American"
    "GB" -> "British"
    "AU" -> "Australian"
    "IN" -> "Indian"
    "IE" -> "Irish"
    "ZA" -> "South African"
    "CA" -> "Canadian"
    "NZ" -> "New Zealand"
    "NG" -> "Nigerian"
    "KE" -> "Kenyan"
    "PH" -> "Philippine"
    "SG" -> "Singaporean"
    "HK" -> "Hong Kong"
    "" -> "English"
    else -> Locale("en", country).displayCountry
}

/**
 * The voices worth offering, clearest first within each accent. An engine lists many of them twice, once for use on the phone and
 * once over the internet, and has a nameless one per language that is only a copy of another.
 */
internal fun worthOffering(all: List<VoiceChoice>, online: Boolean): List<VoiceChoice> =
    all.filter { (online || !it.online) && !it.name.endsWith("-language") }.distinctBy { it.name }
        .sortedWith(compareBy<VoiceChoice> { variety(it.country) }.thenBy { it.online }.thenByDescending { it.quality }.thenBy { it.name })

internal fun TextToSpeech.english(): List<VoiceChoice> = runCatching {
    voices.orEmpty().filter { it.locale.language in setOf("en", "eng") && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
        .map { VoiceChoice(it.name, it.locale.country.let { land -> if (land == "USA") "US" else if (land == "GBR") "GB" else land }, it.quality, it.isNetworkConnectionRequired) }
}.getOrDefault(emptyList())

/**
 * Gives an engine the voice chosen in Settings. With none chosen it is the engine's own American one: Google rebuilt that voice
 * from newer recordings, and it is clearer than the others.
 */
internal fun TextToSpeech.dress(choice: String, pace: Float) {
    val chosen: Voice? = if (choice.isEmpty()) null else runCatching { voices?.firstOrNull { it.name == choice } }.getOrNull()
    if (chosen == null || setVoice(chosen) != TextToSpeech.SUCCESS) {
        if (setLanguage(Locale.US) < TextToSpeech.LANG_AVAILABLE) setLanguage(spokenLocale())
    }
    setSpeechRate(pace)
    setPitch(1f)
}

/** The voices of one engine, for Settings to list and to try out. */
internal class VoiceBox(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null

    var voices by mutableStateOf<List<VoiceChoice>>(emptyList())
        private set
    var ready by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    /** What speaks when nothing was chosen. */
    var usual by mutableStateOf("")
        private set

    /** The voice being tried out right now. */
    var playing by mutableStateOf<String?>(null)
        private set

    fun open(name: String) {
        close()
        failed = false
        var made: TextToSpeech? = null
        made = TextToSpeech(context.applicationContext, { status ->
            main.post {
                val mine = made
                if (mine == null || engine !== mine) return@post
                if (status != TextToSpeech.SUCCESS) {
                    failed = true
                    return@post
                }
                runCatching {
                    mine.dress("", 1f)
                    usual = mine.voice?.name.orEmpty()
                    mine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit
                        override fun onDone(utteranceId: String?) = over(utteranceId)

                        @Deprecated("Android still asks for it")
                        override fun onError(utteranceId: String?) = over(utteranceId)
                    })
                }
                voices = mine.english()
                ready = true
            }
        }, name)
        engine = made
    }

    private fun over(id: String?) {
        main.post { if (playing == id) playing = null }
    }

    /** Says what iPhone says there. */
    fun play(choice: String, pace: Float) {
        val now = engine ?: return
        runCatching {
            now.dress(choice, pace)
            playing = choice
            if (now.speak("Hi, I’m Siri. Choose the voice you’d like me to use.", TextToSpeech.QUEUE_FLUSH, null, choice) != TextToSpeech.SUCCESS) playing = null
        }
    }

    fun close() {
        ready = false
        voices = emptyList()
        playing = null
        runCatching { engine?.shutdown() }
        engine = null
    }

    companion object {
        /** Every speech engine on the phone that lets other apps use it: its package and its name. */
        fun engines(context: Context): List<Pair<String, String>> = runCatching {
            val manager = context.packageManager
            manager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0)
                .map { it.serviceInfo.packageName to it.serviceInfo.applicationInfo.loadLabel(manager).toString() }.distinctBy { it.first }
                .sortedByDescending { it.first == GOOGLE_VOICES }
        }.getOrDefault(emptyList())
    }
}
