package com.example.glasslauncher

import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Which Focus the page in Settings is about. */
internal object FocusPages {
    var about by mutableStateOf<String?>(null)
    val title: String get() = Focuses.of(about)?.name ?: "Focus"
}

@Composable
private fun FocusLine(colors: Palette, focus: Focus, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().sought(focus.name, colors).clickable(onClick = onClick).heightIn(min = ROW).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(32.dp).background(Color(focus.tint), CircleShape)) { FocusSign(focus.sign, 32.dp, Color.White) }
        Text(focus.name, color = colors.text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 14.dp).weight(1f))
        if (value.isNotEmpty()) Text(value, color = colors.secondary, fontSize = 17.sp, maxLines = 1)
        Onward(colors)
    }
}

/** Settings, Focus: all of them, and the others there could be. */
@Composable
internal fun FocusSettings(colors: Palette, onOne: () -> Unit) {
    val context = LocalContext.current
    val allowed = rememberFocusAccess()
    var adding by remember { mutableStateOf(false) }
    fun show(id: String) {
        FocusPages.about = id
        onOne()
    }
    Group(colors) {
        Focuses.all.forEachIndexed { index, focus ->
            if (index > 0) Line(colors, 62.dp)
            FocusLine(colors, focus, if (Focuses.now?.id == focus.id) Focuses.words(context) else focus.times.firstOrNull { it.on }?.let { clock(context, it.from) }.orEmpty()) { show(focus.id) }
        }
    }
    Footer(colors, "A Focus silences calls and notifications, except from the people and apps you choose. Turn it on in Control Center, with Siri, or by a schedule. Only one is on at a time.")
    if (!allowed) {
        AskAccess(colors)
    }
    val rest = moreFocuses.filter { one -> Focuses.all.none { it.id == one.id } }
    Group(colors) {
        ActionRow("Add Focus", colors.link) { adding = !adding }
        if (adding) {
            rest.forEach { focus ->
                Line(colors, 62.dp)
                FocusLine(colors, focus, "") {
                    Focuses.put(focus)
                    adding = false
                    show(focus.id)
                }
            }
            Line(colors, 62.dp)
            FocusLine(colors, Focus("", "Custom", "star", 0xFF8E8E93.toInt()), "") {
                val new = Focus("own_${System.currentTimeMillis()}", "My Focus", "star", tintsOfFocus[4])
                Focuses.put(new)
                adding = false
                show(new.id)
            }
        }
    }
    PhonePage.Quiet.way(context)?.let { way ->
        Group(colors) { NavRow(colors, PhonePage.Quiet.title) { context.open(way) } }
        Footer(colors, "The phone’s own page. Exceptions set there for single apps count in every Focus as well.")
    }
}

private val tintsOfFocus = listOf(0xFF5E5CE6, 0xFFAF52DE, 0xFFFF375F, 0xFFFF453A, 0xFFFF9F0A, 0xFF30D158, 0xFF00B8A9, 0xFF22B8C9, 0xFF0A84FF).map { it.toInt() }

/** What a Focus cannot do without, and the way to it. */
@Composable
private fun AskAccess(colors: Palette) {
    val context = LocalContext.current
    Group(colors) { ActionRow("Allow Do Not Disturb Access", colors.link) { context.openFocusAccess() } }
    Footer(colors, "Android asks for this once. Without it every Focus is plain Do Not Disturb, and your choices of people have no effect.")
}

/** One Focus: who and what may be heard, what the screens look like meanwhile, and when it comes on by itself. */
@Composable
internal fun OneFocus(colors: Palette, onGone: () -> Unit) {
    val focus = Focuses.of(FocusPages.about)
    // Deleted, or none was meant.
    if (focus == null) return LaunchedEffect(Unit) { onGone() }
    val context = LocalContext.current
    fun set(next: Focus) = Focuses.put(next)
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).background(Color(focus.tint), CircleShape)) { FocusSign(focus.sign, 72.dp, Color.White) }
        Text(
            if (Focuses.now?.id == focus.id) Focuses.words(context) else "Off", color = colors.secondary, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp)
        )
    }
    if (focus.id.startsWith("own_")) {
        Group(colors) {
            FieldRow(colors, "Name", focus.name, "Name") { if (it.isNotEmpty()) Focuses.of(focus.id)?.let { now -> set(now.copy(name = it.take(24))) } }
            Line(colors)
            Picks(FocusSigns.names, focus.sign, { it }) { name, chosen ->
                Box(Modifier.size(40.dp).background(if (chosen) Color(focus.tint) else colors.line, CircleShape)) { FocusSign(name, 40.dp, if (chosen) Color.White else colors.text) }
            }.let { pick -> if (pick != null) set(focus.copy(sign = pick)) }
            Line(colors)
            Picks(tintsOfFocus, focus.tint, { "Color ${tintsOfFocus.indexOf(it) + 1}" }) { tint, chosen ->
                Box(Modifier.size(40.dp).then(if (chosen) Modifier.border(2.5.dp, Color(tint), CircleShape) else Modifier), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(30.dp).background(Color(tint), CircleShape))
                }
            }.let { pick -> if (pick != null) set(focus.copy(tint = pick)) }
        }
    }
    GroupTitle(colors, "Allow Notifications")
    // Without the right to it none of these would do anything.
    if (!rememberFocusAccess()) AskAccess(colors) else {
        Group(colors) {
            StepRow(colors, "Calls From", Who.entries.map { it.title }, focus.calls.ordinal) { set(focus.copy(calls = Who.entries[it])) }
            Line(colors)
            StepRow(colors, "Messages From", Who.entries.map { it.title }, focus.messages.ordinal) { set(focus.copy(messages = Who.entries[it])) }
            Line(colors)
            SwitchRow(colors, "Allow Repeated Calls", focus.repeats) { set(focus.copy(repeats = it)) }
        }
        Footer(
            colors,
            "Favorites are the contacts with a star. A second call from the same person within 15 minutes counts as repeated. Alarms are always heard. Android lets SKUI choose only between these four, so a single " +
                "person is added by giving them a star in Contacts. Messages are those from your SMS app and from apps that tell Android who wrote."
        )
    }
    AllowedApps(colors, focus) { set(it) }
    GroupTitle(colors, "Customize Screens")
    Group(colors) {
        NavRow(colors, "Lock Screen", if (LockDesigns.all.any { it.focus == focus.id }) "Linked" else "None") { context.open(Intent(context, StudioActivity::class.java)) }
        Line(colors)
        val sets = listOf("") + HomeSet.entries.filter { it != HomeSet.Before || HomeSets.layoutOf(it) != null }.map { it.id }
        StepRow(colors, "Home Screen", sets.map { HomeSet.of(it)?.title ?: "No Change" }, sets.indexOf(focus.home).coerceAtLeast(0)) { set(focus.copy(home = sets[it])) }
        // There is nothing to hide where SKUI shows none at all.
        if (LauncherState.prefs.badges) {
            Line(colors)
            SwitchRow(colors, "Hide Notification Badges", !focus.badges) { set(focus.copy(badges = !it)) }
        }
    }
    Footer(colors, "To link a Lock Screen, touch the moon below it. It then comes up by itself, together with its Home Screen photo, while ${focus.name} is on.")
    GroupTitle(colors, "Set a Schedule")
    Times(colors, focus) { set(it) }
    if (focus.id != Focuses.DND) Group(colors) {
        // The page closes by itself once there is nothing left for it to show.
        ActionRow("Delete Focus", colors.danger) { Focuses.remove(focus.id) }
    }
}

/** A few rounds to choose from, as many in a row as there is room for. Gives back what has just been touched. */
@Composable
private fun <T> Picks(some: List<T>, chosen: T, told: (T) -> String, one: @Composable (T, Boolean) -> Unit): T? {
    var touched by remember { mutableStateOf<T?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        some.chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { item ->
                    Box(
                        Modifier.weight(1f).clickable { touched = item }.semantics { contentDescription = told(item) + if (item == chosen) ", chosen" else "" }, contentAlignment = Alignment.Center
                    ) { one(item, item == chosen) }
                }
                repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    val pick = touched?.takeIf { it != chosen }
    LaunchedEffect(chosen, touched) { touched = null }
    return pick
}

/** The apps that are heard all the same. */
@Composable
private fun AllowedApps(colors: Palette, focus: Focus, onSet: (Focus) -> Unit) {
    val context = LocalContext.current
    var choosing by remember(focus.id) { mutableStateOf(false) }
    val apps = remember(LauncherState.everyApp) { LauncherState.everyApp.distinctBy { ownerOf(it.key) }.sortedBy { it.label.lowercase() } }
    val shown = if (choosing) apps else apps.filter { ownerOf(it.key) in focus.apps }
    GroupTitle(colors, "Allowed Apps")
    Group(colors) {
        shown.forEachIndexed { index, app ->
            if (index > 0) Line(colors, 62.dp)
            val owner = ownerOf(app.key)
            Row(Modifier.fillMaxWidth().heightIn(min = ROW).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                AppArt(app, 32.dp)
                Text(app.label, color = colors.text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 14.dp).weight(1f))
                IosSwitch(owner in focus.apps, "Allow ${app.label}") { onSet(focus.copy(apps = if (it) focus.apps + owner else focus.apps - owner)) }
            }
        }
        if (shown.isNotEmpty()) Line(colors)
        if (PhoneFeed.connected) ActionRow(if (choosing) "Done" else "Add Apps", colors.link) { choosing = !choosing }
        else ActionRow("Allow Notification Access", colors.link) { context.openNotificationAccess() }
    }
    Footer(
        colors,
        "Android lets no app lift the silence for another. So SKUI itself plays the sound of an allowed app and shows its banner. That needs Notification Access and SKUI Banners. SKUI cannot vibrate for them, and " +
            "a call in such an app is not one of its notifications."
    )
}

/** When a Focus comes on by itself. */
@Composable
private fun Times(colors: Palette, focus: Focus, onSet: (Focus) -> Unit) {
    val context = LocalContext.current
    var open by remember(focus.id) { mutableStateOf(-1) }
    Group(colors) {
        focus.times.forEachIndexed { index, time ->
            if (index > 0) Line(colors)
            fun set(next: FocusTime?) = onSet(focus.copy(times = focus.times.mapIndexedNotNull { at, one -> if (at == index) next else one }))
            Row(
                Modifier.fillMaxWidth().clickable { open = if (open == index) -1 else index }.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${clock(context, time.from)} – ${clock(context, time.to)}", color = colors.text, fontSize = 17.sp)
                    Text(daysOf(time.days), color = colors.secondary, fontSize = 14.sp, lineHeight = 18.sp)
                }
                IosSwitch(time.on, "Schedule ${index + 1}") { set(time.copy(on = it)) }
            }
            if (open == index) {
                Line(colors)
                TimeRow(colors, "From", time.from) { set(time.copy(from = it)) }
                Line(colors)
                TimeRow(colors, "To", time.to) { set(time.copy(to = it)) }
                Line(colors)
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)) {
                    listOf("M" to "Monday", "T" to "Tuesday", "W" to "Wednesday", "T" to "Thursday", "F" to "Friday", "S" to "Saturday", "S" to "Sunday").forEachIndexed { day, (letter, name) ->
                        val on = time.days shr day and 1 == 1
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(36.dp).clip(CircleShape).background(if (on) colors.link else colors.line).clickable { set(time.copy(days = time.days xor (1 shl day))) }
                                    .semantics { contentDescription = name + if (on) ", on" else "" }, contentAlignment = Alignment.Center
                            ) { Text(letter, color = if (on) Color.White else colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
                Line(colors)
                ActionRow("Delete Schedule", colors.danger) {
                    open = -1
                    set(null)
                }
            }
        }
        if (focus.times.isNotEmpty()) Line(colors)
        ActionRow("Add Schedule", colors.link) {
            val new = if (focus.id == "sleep") FocusTime(0b1111111, 22 * 60 + 30, 7 * 60, on = false) else FocusTime(0b0011111, 9 * 60, 17 * 60, on = false)
            open = focus.times.size
            onSet(focus.copy(times = focus.times + new))
        }
    }
    Footer(
        colors,
        "A new schedule is off until you switch it on. Turned off early, ${focus.name} stays off until its next time. Without one more permission Android wakes apps only roughly, so with the screen dark it may begin or end " +
            "a few minutes late."
    )
}

/** A row with a time, which opens the two wheels to set it. */
@Composable
private fun TimeRow(colors: Palette, label: String, minute: Int, onSet: (Int) -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { open = !open }.heightIn(min = ROW).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
        Box(Modifier.clip(cut(8.dp)).background(colors.line).padding(horizontal = 11.dp, vertical = 6.dp)) { Text(clock(context, minute), color = if (open) colors.link else colors.text, fontSize = 17.sp) }
    }
    if (open) Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        val latest by rememberUpdatedState(minute)
        val whole = DateFormat.is24HourFormat(context)
        Wheel(colors, 24, minute / 60, "$label, hour", { if (whole) "$it" else "${(it + 11) % 12 + 1}" }) { onSet(it * 60 + latest % 60) }
        Text(":", color = colors.text, fontSize = 21.sp, fontWeight = FontWeight.Medium)
        Wheel(colors, 60, minute % 60, "$label, minute", { "%02d".format(it) }) { onSet(latest / 60 * 60 + it) }
        if (!whole) HalfWheel(colors, minute >= 720, label) { onSet(latest % 720 + if (it) 720 else 0) }
    }
}

private val NOTCH = 34.dp

/** A wheel with [count] numbers that goes round without an end. It follows the finger, runs on, and comes to rest on a number. */
@Composable
internal fun Wheel(colors: Palette, count: Int, at: Int, told: String, words: (Int) -> String, width: Dp = 76.dp, onRest: (Int) -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val turn = remember { Animatable(at.toFloat()) }
    val rest by rememberUpdatedState(onRest)
    fun number(of: Int) = Math.floorMod(of, count)
    // Set by something else, such as AM and PM, which leaves the same numbers to be seen.
    LaunchedEffect(at) {
        val stands = turn.targetValue.roundToInt()
        if (number(stands) != at) turn.snapTo((stands + number(at - number(stands))).toFloat())
    }
    Box(
        Modifier.width(width).height(NOTCH * 5).clipToBounds().semantics { contentDescription = "$told, ${words(number(turn.targetValue.roundToInt()))}" }
            // A touch above or below the middle brings that number there.
            .pointerInput(count) {
                detectTapGestures { at ->
                    val goal = (turn.value + (at.y - size.height / 2f) / NOTCH.toPx()).roundToInt()
                    rest(number(goal))
                    scope.launch { turn.animateTo(goal.toFloat(), iosFloat(0.36f, 1f)) }
                }
            }
            .pointerInput(count) {
                val notch = NOTCH.toPx()
                var speed = VelocityTracker()
                var value = 0f
                fun let() {
                    val fast = -speed.calculateVelocity().y / notch
                    val goal = (value + fast * 0.22f).roundToInt()
                    rest(number(goal))
                    scope.launch { turn.animateTo(goal.toFloat(), iosFloat(0.42f, 1f), fast) }
                }
                detectVerticalDragGestures(
                    onDragStart = {
                        speed = VelocityTracker()
                        value = turn.value
                    },
                    onDragEnd = { let() }, onDragCancel = { let() }
                ) { change, by ->
                    change.consume()
                    speed.addPosition(change.uptimeMillis, change.position)
                    val felt = value.roundToInt()
                    value -= by / notch
                    if (value.roundToInt() != felt) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val now = value
                    scope.launch { turn.snapTo(now) }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.fillMaxWidth().height(NOTCH).background(colors.line.copy(alpha = 0.55f), cut(8.dp)))
        val middle = turn.value.roundToInt()
        for (of in middle - 3..middle + 3) {
            Text(
                words(number(of)), color = colors.text, fontSize = 21.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().graphicsLayer {
                    val away = of - turn.value
                    translationY = away * NOTCH.toPx()
                    rotationX = (-away * 20f).coerceIn(-80f, 80f)
                    alpha = (1f - abs(away) * 0.34f).coerceIn(0f, 1f)
                }
            )
        }
    }
}

/** The half of the day: the two below each other, as on a wheel with no more than these. */
@Composable
private fun HalfWheel(colors: Palette, late: Boolean, told: String, onSet: (Boolean) -> Unit) {
    val stands by animateFloatAsState(if (late) 1f else 0f, iosFloat(0.36f, 1f), label = "half")
    val set by rememberUpdatedState(onSet)
    val now by rememberUpdatedState(late)
    Box(
        Modifier.width(62.dp).height(NOTCH * 5).clipToBounds().semantics { contentDescription = "$told, ${if (late) "PM" else "AM"}" }
            .pointerInput(Unit) { detectTapGestures { set(!now) } }
            .pointerInput(Unit) {
                var gone = 0f
                detectVerticalDragGestures(onDragStart = { gone = 0f }) { change, by ->
                    change.consume()
                    gone += by
                    if (abs(gone) > NOTCH.toPx() * 0.4f && now != gone < 0f) set(gone < 0f)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.fillMaxWidth().height(NOTCH).background(colors.line.copy(alpha = 0.55f), cut(8.dp)))
        listOf("AM", "PM").forEachIndexed { of, words ->
            Text(
                words, color = colors.text, fontSize = 19.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().graphicsLayer {
                    translationY = (of - stands) * NOTCH.toPx()
                    alpha = 1f - abs(of - stands) * 0.66f
                }
            )
        }
    }
}
