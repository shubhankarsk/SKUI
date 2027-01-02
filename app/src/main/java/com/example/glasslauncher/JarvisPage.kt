package com.example.glasslauncher

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.glasslauncher.jarvis.Mind
import com.example.glasslauncher.jarvis.Topic
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
private fun Fact(colors: Palette, label: String, value: String) = Row(
    Modifier.fillMaxWidth().heightIn(min = ROW).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically
) {
    Text(label, color = colors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
    Text(value, color = colors.secondary, fontSize = 17.sp, maxLines = 1)
}

/** Jarvis's page: whether he is there, what he may speak about, what he has learned, and why he was stopped if he was. */
@Composable
internal fun JarvisPage(colors: Palette, onTalk: () -> Unit = { }) {
    val context = LocalContext.current
    val prefs = LauncherState.prefs
    remember { Jarvis.init(context) }
    val why = Jarvis.stopped
    var liked by remember { mutableStateOf(false) }
    LaunchedEffect(liked) {
        delay(1400L)
        liked = false
    }
    JarvisStage(if (why != null) Mood.Care else if (!prefs.jarvis) Mood.Sleep else if (liked) Mood.Glad else Mood.Rest, 210, onPoke = { liked = true })
    BrainRows(colors) { onTalk() }
    if (why != null) {
        Group(colors) {
            ActionRow("Let Jarvis Go On", colors.danger) {
                // Without a lock on the phone there is nobody to prove anything, and he stays where he is.
                if (Guard.ready(context)) Guard.ask(context, "Let Jarvis Go On", "He was stopped. ${why.said}", strict = Guard.hasFinger(context)) { Jarvis.release(it) }
            }
        }
        Footer(colors, "Jarvis has been stopped. ${why.said} He does nothing until your fingerprint lets him go on." + if (Guard.ready(context)) "" else " For that, the phone needs a screen lock.")
    }
    Group(colors) {
        SwitchRow(colors, "Jarvis", prefs.jarvis) { LauncherState.update(LauncherState.prefs.copy(jarvis = it)) }
        if (prefs.jarvis && EdgeService.running == null) {
            Line(colors)
            ActionRow("Turn On SKUI Panels", colors.danger) { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
        }
    }
    Footer(
        colors,
        "He learns how your days go and speaks up when that is of use. For his first ${Mind.LEARNS} days he only watches. " +
            "He is told when you pick up the phone and put it down, how full the battery is, when your next alarm rings and what kind of app is open, such as a game, never which one. " +
            "He thinks in a process of his own. Android gives it no internet, no files and no permissions, and nothing he knows leaves this phone."
    )
    if (prefs.jarvis) {
        GroupTitle(colors, "May Speak About")
        Group(colors) {
            fun topic(one: Topic, on: Boolean) = LauncherState.update(LauncherState.prefs.run { copy(jarvisTopics = if (on) jarvisTopics or (1 shl one.ordinal) else jarvisTopics and (1 shl one.ordinal).inv()) })
            SwitchRow(colors, "Battery Won’t Last", prefs.jarvisTopics and 1 != 0) { topic(Topic.Battery, it) }
            Line(colors)
            SwitchRow(colors, "No Alarm for Tomorrow", prefs.jarvisTopics and 2 != 0) { topic(Topic.Alarm, it) }
            Line(colors)
            StepRow(colors, "At Most", listOf("Once a Day", "3 Times a Day"), prefs.jarvisMost) { LauncherState.update(prefs.copy(jarvisMost = it)) }
            Line(colors)
            StepRow(colors, "Battery Warnings", listOf("Early", "Careful"), if (prefs.jarvisEarly) 0 else 1) { LauncherState.update(prefs.copy(jarvisEarly = it == 0)) }
        }
        Footer(
            colors,
            "He never speaks during calls, in games, while you type, in Focus or when the phone lies on its side. Early sees more bad days coming and is wrong more often. " +
                "“Never This” on his card switches a topic off here. He sets an alarm only when you touch the button that names its time, and your clock app keeps it."
        )
        GroupTitle(colors, "What He Has Learned")
        val known = Jarvis.report
        val whole = context.wholeDay()
        Group(colors) {
            Fact(colors, "Days Watched", "${known?.days ?: 0}")
            Line(colors)
            Fact(colors, "Tomorrow, Usually Up", known?.up?.takeIf { it >= 0 }?.let { clockWords(it, whole) } ?: "Not Yet")
            Line(colors)
            Fact(colors, "Tonight, Usually Down", known?.down?.takeIf { it >= 0 }?.let { clockWords(it, whole) } ?: "Not Yet")
            Line(colors)
            Fact(colors, "Battery per Hour", known?.pace?.takeIf { it > 0f }?.let { "About ${(it * 10).roundToInt() / 10f}%" } ?: "Not Yet")
            Line(colors)
            Fact(colors, "Said to You", known?.said?.takeIf { it > 0 }?.let { "$it, ${known.helped} Helpful" } ?: "Nothing Yet")
        }
        var sure by remember { mutableStateOf(false) }
        Group(colors) {
            ActionRow(if (sure) "Tap Again to Forget Everything" else "Forget Everything", colors.danger) {
                if (sure) Jarvis.forget()
                sure = !sure
            }
        }
        Footer(colors, "He begins anew, as he came. He was trained on made-up owners, so nobody else’s life is in him either.")
    }
    Spacer(Modifier.height(8.dp))
}
