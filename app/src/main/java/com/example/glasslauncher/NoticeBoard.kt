package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Lets an upward drag lift a full-screen cover away. It starts when [canLift] says the list has
 * nothing more to scroll, or from the bottom edge, and leaves every other touch alone.
 */
fun Modifier.liftable(
    canLift: () -> Boolean, onStart: () -> Unit, onLift: (Float) -> Unit, onRelease: (Float) -> Unit
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val allowed = canLift() || down.position.y > size.height * 0.88f
        val tracker = VelocityTracker()
        var claimed = false
        var from = 0f
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            val moved = change.position - down.position
            if (!claimed) {
                if (!allowed || !change.pressed || moved.y > viewConfiguration.touchSlop ||
                    (abs(moved.x) > viewConfiguration.touchSlop && abs(moved.x) > -moved.y)
                ) return@awaitEachGesture
                if (-moved.y <= viewConfiguration.touchSlop) continue
                claimed = true
                from = change.position.y
                onStart()
            }
            tracker.addPosition(change.uptimeMillis, change.position)
            change.consume()
            if (change.pressed) onLift(change.position.y - from) else onRelease(tracker.calculateVelocity().y)
            if (!change.pressed) break
        }
    }
}

/** Opens the App Info page, where Android keeps "Allow restricted settings". */
fun Context.openAppInfo() =
    open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

fun Context.openNotificationAccess() = open(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))

fun Context.openOverlayAccess() =
    open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))

/**
 * The big clock, the music card and the notifications, stacked by app. Notification Center and the
 * lock screen both show this. While [locked], message contents stay hidden unless Settings says otherwise.
 */
@Composable
fun NoticeBoard(
    topInset: Dp,
    bottomInset: Dp,
    locked: Boolean,
    active: Boolean,
    state: LazyListState,
    onOpen: (Notice) -> Unit,
    onAction: (() -> Unit) -> Unit
) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val minute = rememberMinute()
    var spread by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(active) { if (!active) spread = emptySet() }
    val previews = !locked || LauncherState.prefs.lockPreviews
    val all = PhoneFeed.notices
    val singly = LauncherState.prefs.noticeList
    val groups = remember(all, locked, singly) {
        val seen = if (locked) all.filter { !it.secret } else all
        if (singly) seen.sortedByDescending { it.time }.map { listOf(it) } else groupNotices(seen)
    }
    val media = PhoneFeed.media

    val nothing = locked && groups.isEmpty() && media == null && PhoneFeed.connected
    // With nothing below it, the clock on the lock screen reaches down, and draws up as something arrives.
    val tall = animateFloatAsState(if (nothing) 1f else 0f, iosFloat(0.5f, 0.9f), label = "clock_height")
    val side = pt(Ios.CARD_SIDE)

    LazyColumn(
        state = state,
        flingBehavior = iosFling(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = side, end = side, top = maxOf(pt(Ios.CLOCK_TOP - 13f), topInset + 10.dp), bottom = bottomInset
        ),
        verticalArrangement = Arrangement.spacedBy(pt(Ios.CARD_GAP))
    ) {
        item(key = "clock") { BigClock(minute) { tall.value } }
        if (!PhoneFeed.connected) item(key = "access") { AccessCard() }
        if (media != null) item(key = "music") {
            // Set apart from the notifications, as its own thing.
            Box(Modifier.padding(bottom = pt(Ios.CARD_GAP))) { SongCard(media, audio, active) }
        }
        if (!locked && groups.isNotEmpty()) {
            item(key = "title") {
                Row(
                    Modifier.fillMaxWidth().padding(start = pt(10f)),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notification Center", color = Color.White, fontSize = ptText(26f), fontWeight = FontWeight.Medium, maxLines = 1)
                    RoundButton("Clear all notifications") { PhoneFeed.clear(PhoneFeed.notices) }
                }
            }
        }
        items(groups, key = { if (singly) it.first().key else it.first().owner }) { group ->
            val name = group.first().owner
            NoticeGroup(
                group, minute * 60000L, previews, locked, name in spread, Modifier.animateItem(),
                onSpread = { spread = if (name in spread) spread - name else spread + name },
                onOpen = onOpen, onAction = onAction
            )
        }
        if (PhoneFeed.connected && groups.isEmpty() && !locked) {
            item(key = "empty") {
                Text(
                    "No Notifications", color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 30.dp)
                )
            }
        }
    }
}

/** The day as iOS writes it, such as "Tue 29 Dec", in the phone's own order and language. */
private fun shortDate(): String {
    val today = LocalDate.now()
    return runCatching {
        today.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMM")))
    }.getOrElse { today.format(DateTimeFormatter.ofPattern("EEE d MMM")) }.replace(",", "")
}

@Composable
private fun BigClock(minute: Long, tall: () -> Float) {
    val context = LocalContext.current
    val soft = Shadow(Color.Black.copy(alpha = 0.2f), Offset(0f, 1f), 10f)
    val date = remember(minute) { shortDate() }
    val time = remember(minute) {
        LocalTime.now().format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm"))
    }
    val haptics = LocalHapticFeedback.current
    val small = LauncherState.prefs.compactClock
    // Holding the clock makes it small, and large again.
    val hold = Modifier.pointerInput(small) {
        detectTapGestures(onLongPress = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            LauncherState.update(LauncherState.prefs.copy(compactClock = !small))
        })
    }
    if (small) {
        // The compact lock screen of iOS 27: one line, and the rest is left to the wallpaper.
        Row(hold.fillMaxWidth().padding(top = pt(2f), bottom = pt(22f)), horizontalArrangement = Arrangement.Center) {
            listOf(time, date).forEachIndexed { index, words ->
                Text(
                    words, color = Color.White, fontSize = ptText(17f), lineHeight = ptText(22f), fontWeight = FontWeight.SemiBold, style = TextStyle(shadow = soft),
                    modifier = Modifier.padding(start = if (index == 0) 0.dp else pt(14f))
                )
            }
        }
        return
    }
    Column(
        hold.fillMaxWidth().padding(bottom = pt(20f)), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            date, color = Color.White, fontSize = ptText(21f), lineHeight = ptText(26f), fontWeight = FontWeight.SemiBold,
            style = TextStyle(shadow = soft)
        )
        Spacer(Modifier.height(pt(10f)))
        GlassClock(time, tall)
    }
}

/** The flashlight and camera in the bottom corners, on the lock screen and in Notification Center. */
@Composable
fun CornerButtons(modifier: Modifier = Modifier, onCamera: () -> Unit) {
    val torch = rememberTorch()
    val side = pt(Ios.CORNER_BUTTON)
    Row(
        modifier.fillMaxWidth().padding(
            start = pt(Ios.CORNER_SIDE) - side / 2, end = pt(Ios.CORNER_SIDE) - side / 2, bottom = pt(Ios.CORNER_UP) - side / 2
        ),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        CornerButton(Icons.Rounded.FlashlightOn, "Flashlight", torch.on) { torch.toggle() }
        CornerButton(Icons.Rounded.PhotoCamera, "Camera", false, onCamera)
    }
}

@Composable
private fun CornerButton(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val side = pt(Ios.CORNER_BUTTON)
    Box(Modifier.size(side).glass(side / 2), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().background(if (on) Color.White else Color.Black.copy(alpha = 0.3f * LauncherState.light))
                .clickable(onClick = onClick).semantics { contentDescription = if (on) "$label, on" else label },
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, Modifier.size(side * 0.46f), if (on) Color(0xFF5E5CE6) else Color.White) }
    }
}

/** The line at the very bottom that the screen is swiped away by. */
@Composable
fun HomeBar(modifier: Modifier = Modifier) {
    Box(modifier.padding(bottom = pt(8f)).width(pt(141f)).height(pt(5f)).background(Color.White, CircleShape))
}

/** Opens Android's page with everything one app may notify about. */
private fun Context.openNoticeSettings(packageName: String) = open(
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
)

/** Android guards notification access behind two screens when an app came from outside a store. */
@Composable
private fun AccessCard() {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth().clip(ContinuousShape(pt(Ios.CARD_CORNER))).background(Color(0xE61C1C1E)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Show your notifications here", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "SKUI needs Notification Access for notifications, song details and badges. If the switch is greyed out, open " +
                "App Info, tap ⋮, choose Allow restricted settings, then try again.",
            color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, lineHeight = 18.sp
        )
        listOf<Pair<String, () -> Unit>>(
            "Turn On Notification Access" to { context.openNotificationAccess() },
            "Open App Info" to { context.openAppInfo() },
            "Open Samsung's Notifications" to { context.openNotifications() }
        ).forEach { (label, action) ->
            Text(
                label, color = Color(0xFF0A84FF), fontSize = 16.sp,
                modifier = Modifier.fillMaxWidth().clickable(onClick = action).padding(vertical = 7.dp)
            )
        }
    }
}

@Composable
private fun RoundButton(label: String, onClick: () -> Unit) {
    val side = pt(34f)
    Box(Modifier.size(side).glass(side / 2), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().cardFilm().clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, label, Modifier.size(side * 0.56f), Color.White)
        }
    }
}

@Composable
private fun NoticeGroup(
    group: List<Notice>, now: Long, previews: Boolean, locked: Boolean, spread: Boolean, modifier: Modifier,
    onSpread: () -> Unit, onOpen: (Notice) -> Unit, onAction: (() -> Unit) -> Unit
) {
    val context = LocalContext.current
    val first = group.first()
    val stacked = group.size > 1 && !spread
    Column(modifier.fillMaxWidth().animateContentSize(iosSpring(0.36f, 0.9f))) {
        if (group.size > 1 && spread) {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 8.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    first.appName, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, modifier = Modifier.weight(1f)
                )
                Text(
                    "Show Less", color = Color.White, fontSize = 14.sp,
                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.22f))
                        .clickable(onClick = onSpread).padding(horizontal = 12.dp, vertical = 6.dp)
                )
                Spacer(Modifier.width(8.dp))
                RoundButton("Clear ${first.appName}") { PhoneFeed.clear(group) }
            }
        }
        val shown = if (stacked) listOf(first) else group
        shown.forEachIndexed { index, notice ->
            key(notice.key) {
                if (index > 0) Spacer(Modifier.height(pt(Ios.CARD_GAP)))
                Swipeable(
                    clearable = if (stacked) group.any { it.clearable } else notice.clearable,
                    onOptions = { onAction { context.openNoticeSettings(notice.packageName) } },
                    onGone = { if (stacked) PhoneFeed.clear(group) else PhoneFeed.clear(notice) }
                ) {
                    NoticeCard(
                        notice, now, previews, count = if (stacked) group.size else 1, actions = !locked && previews,
                        onTap = { if (stacked) onSpread() else onOpen(notice) }, onAction = onAction
                    )
                }
            }
        }
        if (stacked) {
            // The rest of the stack peeks out underneath, each card as the lit edge of its glass.
            repeat(minOf(group.size - 1, 2)) { depth ->
                val corner = pt(Ios.CARD_CORNER)
                Canvas(Modifier.fillMaxWidth().padding(horizontal = pt(12f + depth * 13f)).height(pt(8.6f))) {
                    // The bottom edge of a whole card of the same corners, whose top is hidden.
                    val tall = corner.toPx() * 3f
                    val at = Offset(0f, size.height - tall)
                    val card = Size(size.width, tall)
                    clipRect {
                        drawRoundRect(Color.White.copy(alpha = 0.1f - depth * 0.03f), at, card, CornerRadius(corner.toPx()))
                        drawRoundRect(
                            Color.White.copy(alpha = 0.34f - depth * 0.1f), at + Offset(0.5f, -1f), Size(card.width - 1f, card.height),
                            CornerRadius(corner.toPx()), style = Stroke(1.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}

/**
 * Pulling a card left uncovers Options and Clear beside it, as on iOS; pulling it all the way clears it.
 * One that Android will not let anyone clear only has Options.
 */
@Composable
private fun Swipeable(clearable: Boolean, onOptions: () -> Unit, onGone: () -> Unit, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val shift = remember { Animatable(0f) }
    var uncovered by remember { mutableStateOf(false) }
    val latestGone by rememberUpdatedState(onGone)
    val latestClearable by rememberUpdatedState(clearable)
    val gap = pt(Ios.CARD_GAP)
    val button = pt(74f)
    val room = with(LocalDensity.current) { ((button + gap) * (if (clearable) 2 else 1)).toPx() }
    val latestRoom by rememberUpdatedState(room)

    fun rest(open: Boolean, speed: Float = 0f) {
        uncovered = open
        scope.launch { shift.animateTo(if (open) -latestRoom else 0f, iosSpring(0.36f, 0.86f), speed) }
    }

    fun leave() {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        uncovered = false
        scope.launch {
            shift.animateTo(shift.lowerBound ?: -2000f, tween(190))
            latestGone()
            // Also brings back a card that Android refused to clear.
            delay(600L)
            shift.animateTo(0f, iosSpring(0.36f, 0.9f))
        }
    }
    Box(
        Modifier
            .onSizeChanged { shift.updateBounds(-1.2f * it.width.coerceAtLeast(1), 60f) }
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = {
                        val speed = tracker.calculateVelocity().x
                        val going = shift.value + speed * 0.15f
                        when {
                            latestClearable && going < -size.width * 0.72f -> leave()
                            going < -latestRoom * 0.5f -> rest(true, speed)
                            else -> rest(false, speed)
                        }
                    },
                    onDragCancel = { rest(false) }
                ) { change, amount ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    // Pulls that lead nowhere meet resistance.
                    val past = shift.value + amount > 0f || (!latestClearable && shift.value < -latestRoom)
                    scope.launch { shift.snapTo(shift.value + amount * (if (past) 0.25f else 1f)) }
                }
            }
    ) {
        Row(
            Modifier.matchParentSize().graphicsLayer {
                // Comes in behind the card's edge, and never lies under its glass.
                translationX = (latestRoom + shift.value).coerceAtLeast(0f)
                alpha = (-shift.value / latestRoom).coerceIn(0f, 1f) * (1f + (shift.value + latestRoom) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
            },
            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.End)
        ) {
            SwipeButton("Options", Modifier.width(button).fillMaxHeight(), uncovered) {
                rest(false)
                onOptions()
            }
            if (clearable) SwipeButton("Clear", Modifier.width(button).fillMaxHeight(), uncovered) { leave() }
        }
        Box(
            Modifier.graphicsLayer {
                translationX = shift.value
                // Only on its way out for good does the card fade.
                alpha = (1f + (shift.value + latestRoom).coerceAtMost(0f) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
            }
        ) {
            content()
            if (uncovered) Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { rest(false) } })
        }
    }
}

@Composable
private fun SwipeButton(label: String, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    Box(modifier.glass(pt(Ios.CARD_CORNER), gel = false), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().cardFilm().clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
            Text(label, color = Color.White, fontSize = ptText(14f), fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
private fun NoticeCard(
    notice: Notice, now: Long, previews: Boolean, count: Int, actions: Boolean,
    onTap: () -> Unit, onAction: (() -> Unit) -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val latestTap by rememberUpdatedState(onTap)
    val canOpenUp by rememberUpdatedState(actions && count == 1)
    var large by remember { mutableStateOf(false) }
    val iconShape = ContinuousShape(pt(Ios.CARD_ICON * Ios.ICON_CORNER))
    val iconPlace = Modifier.size(pt(Ios.CARD_ICON)).clip(iconShape)
    val shape = ContinuousShape(pt(Ios.CARD_CORNER))
    Box(
        Modifier.fillMaxWidth().glass(pt(Ios.CARD_CORNER), gel = false).rim(shape).pointerInput(Unit) {
            detectTapGestures(
                onLongPress = {
                    if (canOpenUp) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        large = !large
                    }
                },
                onTap = { latestTap() }
            )
        }
    ) {
        Box(Modifier.matchParentSize().cardFilm())
        Column(Modifier.padding(start = pt(Ios.CARD_INSET), end = pt(15f), top = pt(13.5f), bottom = pt(13.5f))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    val icon = notice.icon
                    if (icon != null) {
                        Image(icon, null, iconPlace, contentScale = ContentScale.Crop)
                    } else {
                        Box(iconPlace.background(Color.White.copy(alpha = 0.2f)))
                    }
                    if (count > 1) {
                        // How many are stacked here, on the corner of the icon.
                        Box(
                            Modifier.align(Alignment.TopEnd).offset(x = pt(4.5f), y = -pt(4.5f)).height(pt(18f)).widthIn(min = pt(18f))
                                .background(Color.White, CircleShape).padding(horizontal = pt(4f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (count > 99) "99+" else "$count", color = Color(0xFF6C6C70), fontSize = ptText(11.5f),
                                lineHeight = ptText(14f), fontWeight = FontWeight.Medium, maxLines = 1
                            )
                        }
                    }
                }
                Spacer(Modifier.width(pt(12f)))
                val picture = notice.picture?.takeIf { previews }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (previews) notice.title.ifBlank { notice.appName } else notice.appName,
                            color = Color.White, fontSize = ptText(15f), lineHeight = ptText(18f), fontWeight = FontWeight.SemiBold,
                            maxLines = if (large) 3 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            ago(now, notice.time), color = Color.White.copy(alpha = 0.6f), fontSize = ptText(13f),
                            lineHeight = ptText(18f), maxLines = 1
                        )
                    }
                    Row {
                        val words = if (previews) notice.text else if (count > 1) "$count Notifications" else "Notification"
                        Text(
                            words, color = Color.White.copy(alpha = 0.95f), fontSize = ptText(15f), lineHeight = ptText(18f),
                            maxLines = if (large) 14 else if (count > 1) 2 else 4, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        // Under the time, in the bottom corner.
                        if (picture != null) {
                            Spacer(Modifier.width(pt(10f)))
                            Image(
                                picture, null, Modifier.align(Alignment.Bottom).padding(top = pt(2f)).size(pt(32f)).clip(ContinuousShape(pt(7f))),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
            }
            if (large && actions) {
                notice.actions.forEach { (label, intent) ->
                    Text(
                        label, color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth().padding(top = 9.dp).clip(ContinuousShape(14.dp))
                            .background(Color.White.copy(alpha = 0.18f))
                            .clickable { onAction { PhoneFeed.send(context, intent) } }
                            .padding(vertical = 10.dp)
                    )
                }
            }
        }
    }
}
