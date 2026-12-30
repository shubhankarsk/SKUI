package com.example.glasslauncher

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign

/**
 * The page that stands in front of a store, the installer or Android's settings until the owner's finger has opened them, and the invisible
 * host for questions that are asked while no screen of SKUI's is in front.
 */
class GuardActivity : ComponentActivity() {

    internal companion object {
        private const val AREA = "area"
        private var hosted: Hosted? = null
        private var question: Question? = null

        /** Stands in front of that place right now, although something else may have been brought forward beside it. */
        var gate: Area? = null
            private set
        private var focused = false

        /** What is guarded is being used next to the page that guards it, in a split screen or a small window. */
        val passedBy: Boolean get() = gate != null && !focused && Guard.sign != Sign.Asking

        fun gate(context: Context, area: Area) = open(context, area)

        /** Asks from a service, which cannot show anything itself. */
        fun host(context: Context, title: String, words: String, strict: Boolean, done: (Boolean) -> Unit) {
            hosted?.done?.invoke(false)
            hosted = Hosted(title, words, strict, done)
            open(context, null)
        }

        /** Asks for the phone's PIN on Android 8 and 9. */
        fun credential(context: Context, title: String, words: String, done: (Boolean) -> Unit) {
            @Suppress("DEPRECATION")
            val ask = context.getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent(title, words) ?: return done(true)
            question = Question(ask, done)
            // The page that guards a store stays where it is, behind the question.
            open(context, gate)
        }

        private fun open(context: Context, area: Area?) = context.open(
            Intent(context, GuardActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS).putExtra(AREA, area?.name.orEmpty())
        )
    }

    private class Hosted(val title: String, val words: String, val strict: Boolean, val done: (Boolean) -> Unit)

    private var area by mutableStateOf<Area?>(null)
    private var asked = false

    private val confirm = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { told ->
        val one = question
        question = null
        one?.done?.invoke(told.resultCode == RESULT_OK)
        if (area == null) vanish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        LauncherState.init(this)
        // Nothing of another app may lie over the question and what it says.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window.setHideOverlayWindows(true)
        read(intent)
        setContent {
            BackHandler { away() }
            area?.let { Feel { GatePage(it, LauncherState.everyApp.firstOrNull { app -> app.packageName in Shops.stores && it == Area.Installs }, onAsk = { ask() }, onHome = { away() }) } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
    }

    private fun read(intent: Intent?) {
        area = Area.entries.firstOrNull { it.name == intent?.getStringExtra(AREA) }
        asked = false
    }

    override fun onResume() {
        super.onResume()
        gate = area
        Front.set(this, true)
        val one = question
        val other = hosted
        when {
            asked -> Unit
            one != null -> {
                asked = true
                runCatching { confirm.launch(one.intent) }.onFailure {
                    question = null
                    one.done(false)
                    vanish()
                }
            }
            other != null -> {
                asked = true
                hosted = null
                Guard.ask(this, other.title, other.words, other.strict) {
                    vanish()
                    other.done(it)
                }
            }
            area != null -> ask()
            else -> vanish()
        }
    }

    private fun ask() {
        val here = area ?: return
        asked = true
        Guard.pass(this, here) { vanish() }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        focused = hasFocus
    }

    override fun onPause() {
        super.onPause()
        Front.set(this, false)
    }

    override fun onStop() {
        super.onStop()
        gate = null
        // Left without an answer. What it stood in front of asks again when it comes back.
        if (question == null && !isChangingConfigurations) vanish()
    }

    override fun onDestroy() {
        gate = null
        Front.set(this, false)
        super.onDestroy()
    }

    private fun away() {
        if (area != null) open(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        vanish()
    }

    private fun vanish() {
        if (isFinishing) return
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}

@Composable
internal fun GatePage(area: Area, store: InstalledApp?, onAsk: () -> Unit, onHome: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color.Black).navigationBarsPadding().padding(horizontal = pt(36f)), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(pt(92f)), contentAlignment = Alignment.Center) {
            if (store != null) AppArt(store, pt(84f)) else Icon(Icons.Rounded.Lock, null, Modifier.size(pt(60f)), Color.White)
        }
        Spacer(Modifier.height(pt(26f)))
        Text(
            when (area) {
                Area.Installs -> "Installing Apps Is Locked"
                Area.Deletes -> "Deleting Apps Is Locked"
                else -> "Settings Are Locked"
            },
            color = Color.White, fontSize = ptText(24f), lineHeight = ptText(29f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(pt(10f)))
        Text(
            "SKUI needs your fingerprint first. Change this in SKUI Settings, Fingerprint & Security.", color = Color.White.copy(alpha = 0.62f), fontSize = ptText(15.5f), lineHeight = ptText(20.5f),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(pt(34f)))
        Box(
            Modifier.fillMaxWidth().height(pt(52f)).clip(CircleShape).background(Color(0xFF0A84FF)).clickable(onClick = onAsk), contentAlignment = Alignment.Center
        ) {
            Text("Use Fingerprint", color = Color.White, fontSize = ptText(17f), fontWeight = FontWeight.SemiBold)
            Icon(Icons.Rounded.Fingerprint, null, Modifier.align(Alignment.CenterStart).padding(start = pt(18f)).size(pt(24f)), Color.White)
        }
        Text(
            "Go Home", color = Color(0xFF0A84FF), fontSize = ptText(17f), modifier = Modifier.padding(top = pt(10f)).clip(CircleShape).clickable(onClick = onHome).padding(horizontal = pt(20f), vertical = pt(10f))
        )
    }
}
