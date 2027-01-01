package com.example.glasslauncher

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Apps for money. Many of them refuse to open while any app has an accessibility service on, and rightly so, because such a service can see and press things. SKUI
 * has two of them, so it steps back before one of these apps opens: it switches both services off for good, as their owner could in Android's settings, and not
 * only out of sight. Android lets no app switch its own services on again, so that takes the owner's finger, for which Home offers a button.
 */
internal object Banks {
    /** What SKUI does as one of them opens: nothing, take its windows away, or switch its services off. */
    const val STAY = 0
    const val HIDE = 1
    const val OFF = 2
    val choices = listOf("Nothing", "Hide SKUI", "Turn Off SKUI Panels")

    private val known = setOf(
        "com.phonepe.app", "net.one97.paytm", "com.google.android.apps.nbu.paisa.user", "in.org.npci.upiapp", "com.dreamplug.androidapp", "com.sbi.lotusintouch", "com.sbi.upi",
        "com.snapwork.hdfc", "com.csam.icici.bank.imobile", "com.axis.mobile", "com.msf.kbank.mobile", "com.mobikwik_new", "com.paypal.android.p2pmobile", "com.revolut.revolut"
    )
    private val words = Regex("""\b(net ?)?bank(ing)?\b|\bupi\b|\bbhim\b|\bpassbook\b""", RegexOption.IGNORE_CASE)
    private val others = Regex("""\b(blood|power|food|word|question|memory|piggy|data)[ -]?bank""", RegexOption.IGNORE_CASE)
    private val parts = Regex("""(^|\.)[a-z]*bank(ing)?[a-z]*(\.|$)""")

    /** Whether an app looks like one, by its name. Its owner has the last word. */
    fun looksLikeOne(packageName: String, label: String): Boolean =
        packageName in known || !others.containsMatchIn(label) && (words.containsMatchIn(label) || parts.containsMatchIn(packageName.lowercase()))

    fun isOne(packageName: String, label: String, prefs: LauncherPreferencesState = LauncherState.prefs): Boolean =
        packageName in prefs.bankApps || packageName !in prefs.bankNot && looksLikeOne(packageName, label)

    private val main = Handler(Looper.getMainLooper())
    private var store: SharedPreferences? = null
    private fun store(context: Context) = store ?: context.applicationContext.getSharedPreferences("skui_banks", Context.MODE_PRIVATE).also { store = it }

    private val serving: Boolean get() = EdgeService.running != null || PanelHands.running != null

    /** Whether something has to happen before this app opens. */
    fun stops(packageName: String, label: String): Boolean = LauncherState.prefs.bankMode != STAY && serving && isOne(packageName, label)

    /** Runs [go], with SKUI's services out of the way first if this is an app for money. */
    fun clear(context: Context, packageName: String, label: String, go: () -> Unit) {
        if (!stops(packageName, label)) return go()
        if (LauncherState.prefs.bankMode == HIDE) {
            EdgeService.running?.hush()
            return go()
        }
        store(context).edit().putString("for", label).putBoolean("edge", EdgeService.running != null).putBoolean("hands", PanelHands.running != null).apply()
        // The one with windows last, so that nothing flickers while the other goes.
        runCatching { PanelHands.running?.disableSelf() }
        runCatching { EdgeService.running?.disableSelf() }
        val since = SystemClock.uptimeMillis()
        fun look() {
            if (!serving || SystemClock.uptimeMillis() - since > PATIENCE) go() else main.postDelayed(::look, 20L)
        }
        look()
    }

    /** The app for which SKUI's services were switched off, while they still are. */
    fun pausedFor(context: Context): String? {
        val kept = store(context)
        val name = kept.getString("for", null) ?: return null
        val back = (!kept.getBoolean("edge", false) || EdgeService.running != null) && (!kept.getBoolean("hands", false) || PanelHands.running != null)
        if (back) forget(context)
        return name.takeUnless { back }
    }

    /** What was on before, with the name Android has for it, and whether it is on again. */
    fun parts(context: Context): List<Pair<String, Boolean>> = store(context).let { kept ->
        buildList {
            if (kept.getBoolean("edge", false)) add("SKUI Panels" to (EdgeService.running != null))
            if (kept.getBoolean("hands", false)) add("SKUI Quick Panel Buttons" to (PanelHands.running != null))
        }
    }

    /**
     * Once back on Home, switches on again what SKUI itself switched off, if its owner has given it the right to change protected settings. That is given by hand,
     * outside of SKUI, and without it this does nothing.
     */
    fun restore(context: Context) {
        pausedFor(context) ?: return
        if (!PhoneControls.trusted(context)) return
        val kept = store(context)
        val mine = buildList {
            if (kept.getBoolean("edge", false)) add(ComponentName(context, EdgeService::class.java).flattenToString())
            if (kept.getBoolean("hands", false)) add(ComponentName(context, PanelHands::class.java).flattenToString())
        }
        runCatching {
            val resolver = context.contentResolver
            val there = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').filter { it.isNotBlank() }
            Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (there + mine).distinct().joinToString(":"))
            Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        }
    }

    fun forget(context: Context) = store(context).edit().clear().apply()

    /** Android takes a moment to let go of a service. An app that waits longer than this would seem not to have been tapped. */
    private const val PATIENCE = 900L
}

/** The one line that gives SKUI the right to change protected settings, for an app that may run it. */
internal fun Context.copyGrant() {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("SKUI", "pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"))
    Toast.makeText(this, "Command copied", Toast.LENGTH_SHORT).show()
}

@Composable
internal fun BankSettings(colors: Palette) {
    val context = LocalContext.current
    val prefs = LauncherState.prefs
    var choosing by remember { mutableStateOf(false) }
    GroupTitle(colors, "When a Bank App Opens")
    Group(colors) {
        Banks.choices.forEachIndexed { index, words ->
            if (index > 0) Line(colors)
            Row(
                Modifier.fillMaxWidth().clickable { LauncherState.update(prefs.copy(bankMode = index)) }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp)
                    .semantics { contentDescription = words + if (prefs.bankMode == index) ", chosen" else "" },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(words, color = colors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                if (prefs.bankMode == index) Icon(Signs.Check, null, Modifier.size(22.dp), colors.link)
            }
        }
    }
    Footer(
        colors,
        "Bank apps may refuse to open while an accessibility service is on. SKUI can turn its own off by itself, but Android lets only you turn them on again. Home then shows a button for that. " +
            "Until you do, the island and the panels stay out of other apps, and stores open without asking for your fingerprint. Hide SKUI only takes its windows away, which is enough for some " +
            "of these apps. It works for apps you open from SKUI." + if (PhoneControls.trusted(context)) " You have given SKUI Protected Settings, so it turns them on again by itself once you are back on Home." else ""
    )
    if (prefs.bankMode == Banks.OFF && !PhoneControls.trusted(context)) {
        GroupTitle(colors, "Turn On Again by Itself")
        Group(colors) { ActionRow("Copy the Command", colors.link) { context.copyGrant() } }
        Footer(
            colors,
            "SKUI can do that, too, once you have given it a right that Android has no button for. It works without a computer, on Wi-Fi:\n" +
                "1. Settings, About phone, Software information: tap Build number seven times.\n" +
                "2. Settings, Developer options: turn on Wireless debugging.\n" +
                "3. Install Shizuku, tap Pairing, and type in the code from Pair device with pairing code. Then tap Start.\n" +
                "4. Install aShell, allow it in Shizuku, paste the command and run it.\n" +
                "5. Turn Developer options off again, or some bank apps will not open.\n" +
                "The right lets SKUI change protected settings of the phone. It stays until you uninstall SKUI."
        )
    }
    val apps = remember(LauncherState.everyApp, choosing) { LauncherState.everyApp.filter { it.user == null }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() } }
    val shown = if (choosing) apps else apps.filter { Banks.isOne(it.packageName, it.label, prefs) || it.packageName in prefs.bankNot }
    GroupTitle(colors, "Bank Apps")
    Group(colors) {
        shown.forEachIndexed { index, app ->
            if (index > 0) Line(colors, 62.dp)
            val on = Banks.isOne(app.packageName, app.label, prefs)
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                AppArt(app, 32.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) { Text(app.label, color = colors.text, fontSize = 17.sp, maxLines = 1) }
                IosSwitch(on, "Bank app, ${app.label}") { wanted ->
                    val name = app.packageName
                    val alike = Banks.looksLikeOne(name, app.label)
                    LauncherState.update(
                        if (wanted) prefs.copy(bankApps = if (alike) prefs.bankApps else prefs.bankApps + name, bankNot = prefs.bankNot - name)
                        else prefs.copy(bankApps = prefs.bankApps - name, bankNot = if (alike) prefs.bankNot + name else prefs.bankNot)
                    )
                }
            }
        }
        if (shown.isNotEmpty()) Line(colors)
        ActionRow(if (choosing) "Show Only Bank Apps" else "Choose Other Apps", colors.link) { choosing = !choosing }
    }
    if (Banks.pausedFor(context) != null) Group(colors) { ActionRow("Turn SKUI Panels On Again", colors.link) { context.openAccess() } }
}
