package com.example.glasslauncher

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.delay

/**
 * Orders that are only told of on their app's own page. Some of these apps send no notification while they are open, and some send none at all, and then there is nothing
 * for the island to go by. Where its owner has that switched on, SKUI Panels looks at the page while such an app is in front, and takes from it how far the order is and
 * in how many minutes it comes. Nothing else of the page is kept, and nothing of it is written down.
 */
internal object OrderPage {
    /** The order that was seen last, as if its app had told of it, or null. */
    var now by mutableStateOf<Notice?>(null)
        private set

    /** What an app that brings things has said last in a notification, and whether the island could make something of it. In memory only. */
    class Heard(val at: Long, val words: String, val taken: Boolean)

    private val heard = ConcurrentHashMap<String, Heard>()

    fun of(packageName: String): Heard? = heard[packageName]

    /** Called for every notification of such an app. */
    fun hear(packageName: String, at: Long, words: String, taken: Boolean) {
        val before = heard[packageName]
        if (before != null && before.at > at) return
        heard[packageName] = Heard(at, words.replace('\n', ' ').take(90), taken)
        // By the app's own word it has come, or will not.
        if (Deliveries.says(words) && now?.packageName == packageName && at > (now?.time ?: 0L)) now = null
    }

    private fun appOf(packageName: String): InstalledApp? = LauncherState.everyApp.firstOrNull { it.packageName == packageName && it.user == null }

    fun brings(packageName: String): Boolean = Deliveries.carries(packageName, appOf(packageName)?.label.orEmpty())

    /** Takes in [lines], the words on the page of [packageName] at [at]. */
    fun take(context: Context, packageName: String, lines: List<String>, at: Long = System.currentTimeMillis()) {
        val mine = now?.takeIf { it.packageName == packageName }
        val found = Deliveries.onPage(lines, at)
        if (found == null) {
            if (mine != null && Deliveries.cameOnPage(lines)) now = null
            return
        }
        val app = appOf(packageName)
        val name = app?.label ?: packageName
        // The page counts down in whole minutes, as the island does. One that says the same as before is not news.
        val before = mine?.live
        if (before != null && before.stage == found.errand.stage && kotlin.math.abs(before.base - found.errand.due) < 90_000L) return
        val open = context.packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(context, packageName.hashCode(), it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        now = Notice(
            key = "order:$packageName", packageName = packageName, appName = name, icon = app?.icon, title = found.line, text = found.under.ifEmpty { found.line }, time = at, picture = null,
            open = open, actions = emptyList(), clearable = true, closesOnOpen = false, secret = false, lasting = true,
            live = LiveInfo(
                LiveKind.Delivery, found.errand.due, true, null, null, null, stage = found.errand.stage,
                // Nobody tells when it has come, so it goes a while after it should have.
                until = found.errand.due + 25L * 60_000L, ride = Deliveries.rideOf(packageName, name, found.line)
            )
        )
    }

    fun forget() {
        now = null
    }
}

/** What the apps that bring things have said, and whether their pages may be looked at. */
@Composable
internal fun OrderSettings(colors: Palette) {
    val context = LocalContext.current
    val prefs = LauncherState.prefs
    var round by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500L)
            round++
        }
    }
    Group(colors) {
        SwitchRow(colors, "Also Read the Order’s Page", prefs.orderPages) {
            LauncherState.update(prefs.copy(orderPages = it))
            if (!it) OrderPage.forget()
        }
        if (prefs.orderPages && PanelHands.running == null) {
            Line(colors)
            ActionRow("Needs SKUI Buttons", colors.link) { context.openAccess() }
        }
    }
    Footer(
        colors,
        "An order appears in the island when its app sends a notification about it. Some send none while they are open, or none at all. With this on, SKUI looks at the page of " +
            "the apps below while one of them is on the screen, and takes the minutes and the state of the order from it, nothing else. It is not stored and never leaves the phone. " +
            "No other app is read."
    )
    val apps = remember(LauncherState.everyApp) { LauncherState.everyApp.filter { it.user == null && Deliveries.carries(it.packageName, it.label) }.distinctBy { it.packageName } }
    if (apps.isEmpty()) return
    GroupTitle(colors, "Last Heard")
    Group(colors) {
        apps.forEachIndexed { index, app ->
            if (index > 0) Line(colors, 62.dp)
            val last = remember(round, app.packageName) { OrderPage.of(app.packageName) }
            Row(
                Modifier.fillMaxWidth().clickable { context.open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName)) }
                    .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppArt(app, 32.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(app.label, color = colors.text, fontSize = 17.sp, maxLines = 1)
                    Text(heardWords(last), color = colors.secondary, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    Footer(colors, "Tap an app to see whether it may send notifications. What they said is forgotten when SKUI restarts.")
}

internal fun heardWords(last: OrderPage.Heard?, zone: ZoneId = ZoneId.systemDefault()): String {
    if (last == null) return "No notification since SKUI started"
    val at = Instant.ofEpochMilli(last.at).atZone(zone)
    return "%d:%02d, %s: “%s”".format(at.hour, at.minute, if (last.taken) "shown in the island" else "not an order", last.words)
}
