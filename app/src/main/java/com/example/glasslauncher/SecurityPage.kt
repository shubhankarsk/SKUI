package com.example.glasslauncher

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** How one point of the check came out. */
internal enum class Health { Good, Look, Bad }

/** One point of the security check, and where it can be put right. */
internal class Finding(val title: String, val health: Health, val words: String, val fix: Intent? = null)

/** How old Android's own repairs are. Phones get them every month or every quarter. */
internal fun patchHealth(patch: String, today: LocalDate): Pair<Health, String> {
    val day = runCatching { LocalDate.parse(patch) }.getOrNull() ?: return Health.Look to "Your phone does not say when it was last updated."
    val age = ChronoUnit.DAYS.between(day, today)
    val said = day.format(DateTimeFormatter.ofPattern("d MMMM yyyy"))
    return when {
        age <= 120 -> Health.Good to "Android’s security update is from $said."
        age <= 240 -> Health.Look to "Android’s security update is from $said. Look for a newer one."
        else -> Health.Bad to "Android’s security update is from $said, which is long ago. Known holes stay open until you update."
    }
}

private fun Context.nameOf(packageName: String): String = runCatching {
    packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
}.getOrDefault(packageName)

private fun List<String>.said(): String = if (size < 2) firstOrNull().orEmpty() else dropLast(1).joinToString() + " and " + last()

/** Everything SKUI can see that makes this phone easier or harder to get into. It only looks, and asks no other app. */
internal fun Context.checkUp(): List<Finding> {
    val out = ArrayList<Finding>()
    val security = Intent(Settings.ACTION_SECURITY_SETTINGS)
    val access = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    val locked = Guard.ready(this)
    out += Finding(
        "Screen Lock", if (locked) Health.Good else Health.Bad,
        if (locked) "Your phone asks for a PIN, pattern or password." else "Anybody can open this phone, and SKUI has nobody to ask for. Set a PIN first.", security.takeIf { !locked }
    )
    if (locked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val finger = Guard.hasFinger(this)
        out += Finding("Fingerprint", if (finger) Health.Good else Health.Look, if (finger) "SKUI can ask for your fingerprint." else "No fingerprint is set up, so SKUI asks for your PIN.", security.takeIf { !finger })
    }
    val guards = LauncherState.prefs.guards
    val watching = EdgeService.running != null
    if (guards and Area.Installs.bit != 0) out += Finding(
        "Store Watch", if (watching) Health.Good else Health.Bad,
        if (watching) "SKUI asks before Google Play, the Galaxy Store or an installer opens." else "SKUI Panels is off, so stores open without your fingerprint. New apps still wait for it on the Home Screen.",
        access.takeIf { !watching }
    )
    patchHealth(Build.VERSION.SECURITY_PATCH, LocalDate.now()).let { (health, words) ->
        out += Finding("Security Update", health, words, Intent("android.settings.SYSTEM_UPDATE_SETTINGS").takeIf { health != Health.Good })
    }
    fun global(name: String) = runCatching { Settings.Global.getInt(contentResolver, name, 0) }.getOrDefault(0) != 0
    val cable = global(Settings.Global.ADB_ENABLED)
    val air = global("adb_wifi_enabled")
    out += Finding(
        "USB Debugging", if (cable || air) Health.Bad else Health.Good,
        if (cable || air) "It is on${if (air) ", also over Wi-Fi" else ""}. Through it a computer can install apps and read data. Turn it off when you do not need it." else "It is off.",
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).takeIf { cable || air }
    )
    val readers = runCatching {
        getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).map { it.resolveInfo.serviceInfo.packageName }
    }.getOrDefault(emptyList()).filter { it != packageName }.distinct().map { nameOf(it) }
    out += Finding(
        "Apps That Can Read the Screen", if (readers.isEmpty()) Health.Good else Health.Look,
        if (readers.isEmpty()) "Only SKUI’s own services are on." else "${readers.said()} can see and press everything on the screen. Turn off what you do not know.", access.takeIf { readers.isNotEmpty() }
    )
    val listeners = runCatching { Settings.Secure.getString(contentResolver, "enabled_notification_listeners") }.getOrNull().orEmpty().split(':')
        .mapNotNull { ComponentName.unflattenFromString(it)?.packageName }.filter { it != packageName }.distinct()
        .filter { runCatching { packageManager.getApplicationInfo(it, 0).flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0 }.getOrDefault(false) }.map { nameOf(it) }
    if (listeners.isNotEmpty()) out += Finding(
        "Apps That Read Notifications", Health.Look, "${listeners.said()} can read your messages as they arrive.", Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    )
    val admins = runCatching { getSystemService(DevicePolicyManager::class.java).activeAdmins.orEmpty().map { it.packageName } }.getOrDefault(emptyList()).distinct().map { nameOf(it) }
    if (admins.isNotEmpty()) out += Finding("Device Admin Apps", Health.Look, "${admins.said()} may lock or erase this phone. Find My Device and a company’s app are usual here.", security)
    val held = Arrivals.held.size
    if (held > 0) out += Finding(
        "New Apps Waiting", Health.Look, (if (held == 1) "One app" else "$held apps") + " arrived without your fingerprint, and stands on the Home Screen with a padlock."
    )
    return out
}

/** "Today, 5:32 PM" for the usage log. */
internal fun usedAt(then: Long, now: Long, zone: ZoneId): String {
    if (then == 0L) return "Not used"
    val at = Instant.ofEpochMilli(then).atZone(zone)
    val days = ChronoUnit.DAYS.between(at.toLocalDate(), Instant.ofEpochMilli(now).atZone(zone).toLocalDate())
    val hour = at.format(DateTimeFormatter.ofPattern("h:mm a"))
    return when (days) {
        0L -> "Today, $hour"
        1L -> "Yesterday, $hour"
        else -> at.format(DateTimeFormatter.ofPattern("EEEE")) + ", " + hour
    }
}

@Composable
internal fun ColumnScope.SecuritySettings(colors: Palette) {
    val context = LocalContext.current
    val prefs = LauncherState.prefs
    var round by remember { mutableIntStateOf(0) }
    val found by produceState<List<Finding>?>(null, round, prefs.guards) {
        while (true) {
            value = withContext(Dispatchers.IO) { context.checkUp() }
            delay(3000L)
        }
    }
    val ready = Guard.ready(context)

    /** Anything that makes the phone easier to get into needs the finger, and whatever makes it harder does not. */
    fun loosen(change: () -> Unit) = Guard.pass(context, Area.Settings, then = change)

    if (!ready) {
        Group(colors) { ActionRow("Set a Screen Lock First", colors.danger) { context.open(Intent(Settings.ACTION_SECURITY_SETTINGS)) } }
        Footer(colors, "Without a PIN, pattern or password on the phone there is nothing to check a finger against, and nothing below has any effect.")
    }
    GroupTitle(colors, "USE FINGERPRINT FOR")
    Group(colors) {
        Area.entries.forEachIndexed { index, area ->
            if (index > 0) Line(colors)
            val on = prefs.guards and area.bit != 0
            SwitchRow(colors, area.title, on) { wanted ->
                val next = { LauncherState.update(LauncherState.prefs.let { it.copy(guards = if (wanted) it.guards or area.bit else it.guards and area.bit.inv()) }) }
                if (wanted) next() else loosen(next)
            }
        }
    }
    Footer(
        colors,
        "As on an iPhone, getting apps, opening hidden ones and changing what protects the phone need you. Installing covers Google Play, the Galaxy Store and files, and asks once for each " +
            "visit. An app that arrives any other way gets a padlock until you allow it. Android’s own settings are the way around all of this, since SKUI could be switched off there, so guard them, too, if others use this phone."
    )
    Group(colors) {
        SwitchRow(colors, "Fingerprint Only, No PIN", prefs.guardStrict) { if (it) LauncherState.update(prefs.copy(guardStrict = true)) else loosen { LauncherState.update(LauncherState.prefs.copy(guardStrict = false)) } }
    }
    Footer(
        colors,
        "For the case that somebody has watched you type your PIN, like Stolen Device Protection on an iPhone. After too many wrong tries, lock the phone and open it with your PIN. Samsung has more of this: " +
            "Settings, Security and privacy, Lost device protection, Theft protection, Identity check."
    )
    GroupTitle(colors, "ALLOW ACCESS WHEN LOCKED")
    Group(colors) {
        @Composable
        fun allow(label: String, on: Boolean, set: (LauncherPreferencesState, Boolean) -> LauncherPreferencesState) = SwitchRow(colors, label, on) { wanted ->
            val next = { LauncherState.update(set(LauncherState.prefs, wanted)) }
            if (wanted) loosen(next) else next()
        }
        allow("Notification Previews", prefs.lockPreviews) { p, on -> p.copy(lockPreviews = on) }
        Line(colors)
        allow("Siri", prefs.siriLocked) { p, on -> p.copy(siriLocked = on) }
        Line(colors)
        allow("Music Controls", prefs.lockPlayer) { p, on -> p.copy(lockPlayer = on) }
        Line(colors)
        allow("Event Names in Widgets", prefs.lockEvents) { p, on -> p.copy(lockEvents = on) }
        Line(colors)
        allow("Controls in the Corners", prefs.lockControls) { p, on -> p.copy(lockControls = on) }
    }
    Footer(colors, "The flashlight and the camera always work, as on an iPhone. The camera shows no older pictures until the phone is unlocked.")

    GroupTitle(colors, "SECURITY CHECK")
    Group(colors) {
        val list = found
        if (list == null) Text("Looking…", color = colors.secondary, fontSize = 17.sp, modifier = Modifier.padding(16.dp)) else list.forEachIndexed { index, one ->
            if (index > 0) Line(colors)
            FindingRow(colors, one) {
                one.fix?.let { context.open(it) }
                round++
            }
        }
    }
    Footer(colors, "SKUI looks at these again while this page is open. Nothing of it leaves the phone.")

    GroupTitle(colors, "WHAT SKUI USED IN THE LAST 7 DAYS")
    var cleared by remember { mutableIntStateOf(0) }
    val uses = remember(cleared, round) { Trace.Kind.entries.map { it to Trace.of(it) } }
    Group(colors) {
        uses.forEachIndexed { index, (kind, use) ->
            if (index > 0) Line(colors)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
                Row {
                    Text(kind.title, color = colors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Text(if (use.times == 0) "Not used" else if (use.times == 1) "Once" else "${use.times} times", color = colors.secondary, fontSize = 17.sp)
                }
                if (use.times > 0) Text(
                    usedAt(use.last, System.currentTimeMillis(), ZoneId.systemDefault()) + if (use.with.isEmpty()) "" else ". " + use.with.joinToString(), color = colors.secondary, fontSize = 13.sp, lineHeight = 17.sp
                )
            }
        }
        Line(colors)
        ActionRow("Clear This List", colors.link) {
            Trace.clear()
            cleared++
        }
    }
    Footer(colors, "SKUI writes this down itself as it uses something, and keeps it on this phone only.")
}

@Composable
private fun FindingRow(colors: Palette, one: Finding, onFix: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(if (one.fix != null) Modifier.clickable(onClick = onFix) else Modifier).padding(horizontal = 16.dp, vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val (icon, tint, said) = when (one.health) {
            Health.Good -> Triple(Icons.Rounded.CheckCircle, Color(0xFF30D158), "Good")
            Health.Look -> Triple(Icons.Rounded.Warning, Color(0xFFFF9F0A), "Worth a look")
            Health.Bad -> Triple(Icons.Rounded.Error, colors.danger, "Needs fixing")
        }
        Icon(icon, said, Modifier.padding(top = 1.dp).size(20.dp), tint)
        Column(Modifier.weight(1f)) {
            Text(one.title, color = colors.text, fontSize = 17.sp)
            Text(one.words, color = colors.secondary, fontSize = 13.sp, lineHeight = 17.sp)
            if (one.fix != null) Text("Open Settings", color = colors.link, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** Asks for the password of a backup, twice for a new one. [onDone] gets it once nothing is wrong with it. */
@Composable
internal fun PasswordSheet(colors: Palette, new: Boolean, wrong: Boolean, busy: Boolean, onCancel: () -> Unit, onDone: (String) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    val fault = if (new) Vault.fault(first, second) else if (first.isEmpty()) "Type the password of this backup." else null
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(250L)
        runCatching { focus.requestFocus() }
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(enabled = !busy, onClick = onCancel).imePadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.width(300.dp).clip(RoundedCornerShape(28.dp)).background(colors.group).clickable(enabled = false) { }.padding(20.dp)) {
            Text(if (new) "Encrypt This Backup" else "Encrypted Backup", color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (new) "Without this password nobody can open the file, and nobody can get the password back, SKUI neither." else "Enter the password you gave it.",
                color = colors.secondary, fontSize = 14.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
            )
            Secret(colors, "Password", first, Modifier.focusRequester(focus)) { first = it }
            if (new) {
                Spacer(Modifier.height(8.dp))
                Secret(colors, "Password again", second) { second = it }
            }
            val said = if (busy) (if (new) "Encrypting…" else "Opening…") else if (wrong && !tried) "That is not the password, or the file is damaged." else if (tried) fault else null
            Text(said.orEmpty(), color = if (busy) colors.secondary else colors.danger, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp).height(18.dp))
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Cancel" to false, (if (new) "Save" else "Restore") to true).forEach { (words, go) ->
                    Text(
                        words, color = if (go) Color.White else colors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(if (go) colors.link else colors.line).clickable(enabled = !busy) {
                            if (!go) onCancel() else if (fault == null) onDone(first) else tried = true
                        }.padding(vertical = 11.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun Secret(colors: Palette, hint: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.page).padding(horizontal = 12.dp, vertical = 11.dp)) {
        if (value.isEmpty()) Text(hint, color = colors.secondary, fontSize = 16.sp)
        BasicTextField(
            value, { if (it.length <= 128) onChange(it) }, modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = TextStyle(color = colors.text, fontSize = 16.sp),
            singleLine = true, cursorBrush = SolidColor(colors.link), visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
        )
    }
}
