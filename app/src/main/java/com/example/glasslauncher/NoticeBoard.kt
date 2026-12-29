package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
    val groups = remember(all, locked) { groupNotices(if (locked) all.filter { !it.secret } else all) }
    val media = PhoneFeed.media

    LazyColumn(
        state = state,
        flingBehavior = iosFling(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = topInset + 14.dp, bottom = bottomInset),
        verticalArrangement = Arrangement.spacedBy(pt(Ios.CARD_GAP))
    ) {
        item(key = "clock") { BigClock(minute) }
        if (!PhoneFeed.connected) item(key = "access") { AccessCard() }
        if (media != null) item(key = "music") {
            // Set apart from the notifications, as its own thing.
            Box(Modifier.padding(bottom = pt(Ios.CARD_GAP))) { SongCard(media, audio, active) }
        }
        if (!locked && groups.isNotEmpty()) {
            item(key = "title") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 6.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notification Center", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    RoundButton("Clear all notifications") { PhoneFeed.clear(PhoneFeed.notices) }
                }
            }
        }
        items(groups, key = { it.first().owner }) { group ->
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

@Composable
private fun BigClock(minute: Long) {
    val context = LocalContext.current
    val soft = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 2f), 14f)
    val date = remember(minute) { LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM")) }
    val time = remember(minute) {
        LocalTime.now().format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm"))
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            date, color = Color.White.copy(alpha = 0.92f), fontSize = 21.sp, fontWeight = FontWeight.SemiBold,
            style = TextStyle(shadow = soft)
        )
        Text(
            time, color = Color.White.copy(alpha = 0.92f), fontSize = 104.sp, lineHeight = 108.sp,
            fontWeight = FontWeight.SemiBold, letterSpacing = (-2).sp, style = TextStyle(shadow = soft)
        )
    }
}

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
    Box(
        Modifier.size(30.dp).background(Color.White.copy(alpha = 0.22f), CircleShape).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Rounded.Close, label, Modifier.size(18.dp), Color.White) }
}

@Composable
private fun NoticeGroup(
    group: List<Notice>, now: Long, previews: Boolean, locked: Boolean, spread: Boolean, modifier: Modifier,
    onSpread: () -> Unit, onOpen: (Notice) -> Unit, onAction: (() -> Unit) -> Unit
) {
    val first = group.first()
    val stacked = group.size > 1 && !spread
    Column(modifier.fillMaxWidth().animateContentSize(spring(dampingRatio = 0.86f, stiffness = 340f))) {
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
                    enabled = if (stacked) group.any { it.clearable } else notice.clearable,
                    onGone = { if (stacked) PhoneFeed.clear(group) else PhoneFeed.clear(notice) }
                ) {
                    NoticeCard(
                        notice, now, previews, more = if (stacked) group.size - 1 else 0, actions = !locked && previews,
                        onTap = { if (stacked) onSpread() else onOpen(notice) }, onAction = onAction
                    )
                }
            }
        }
        if (stacked) {
            // The rest of the stack peeks out underneath.
            repeat(minOf(group.size - 1, 2)) { depth ->
                val corner = pt(Ios.CARD_CORNER)
                Canvas(Modifier.fillMaxWidth().padding(horizontal = pt(12f + depth * 12f)).height(pt(7f))) {
                    // The bottom edge of a whole card of the same corners, whose top is hidden.
                    val tall = corner.toPx() * 3f
                    clipRect {
                        drawRoundRect(
                            Color.White.copy(alpha = 0.2f - depth * 0.08f), Offset(0f, size.height - tall),
                            Size(size.width, tall), CornerRadius(corner.toPx())
                        )
                    }
                }
            }
        }
    }
}

/** Swipe left to clear, with the card following the finger. */
@Composable
private fun Swipeable(enabled: Boolean, onGone: () -> Unit, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val shift = remember { Animatable(0f) }
    val latestGone by rememberUpdatedState(onGone)
    val latestEnabled by rememberUpdatedState(enabled)
    Box(
        Modifier
            .graphicsLayer {
                translationX = shift.value
                alpha = (1f + shift.value / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
            }
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = {
                        val speed = tracker.calculateVelocity().x
                        val away = latestEnabled && shift.value + speed * 0.15f < -size.width * 0.4f
                        scope.launch {
                            if (away) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                shift.animateTo(-size.width * 1.1f, tween(180))
                                latestGone()
                            }
                            // Also brings back a card that Android refused to clear.
                            if (away) delay(600L)
                            shift.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 380f))
                        }
                    },
                    onDragCancel = { scope.launch { shift.animateTo(0f, spring()) } }
                ) { change, amount ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    // Pulls that lead nowhere meet resistance.
                    val give = if (!latestEnabled || shift.value + amount > 0f) 0.25f else 1f
                    scope.launch { shift.snapTo((shift.value + amount * give).coerceAtMost(40f)) }
                }
            }
    ) { content() }
}

@Composable
private fun NoticeCard(
    notice: Notice, now: Long, previews: Boolean, more: Int, actions: Boolean,
    onTap: () -> Unit, onAction: (() -> Unit) -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val latestTap by rememberUpdatedState(onTap)
    val canOpenUp by rememberUpdatedState(actions && more == 0)
    var large by remember { mutableStateOf(false) }
    val iconShape = ContinuousShape(pt(Ios.CARD_ICON * Ios.ICON_CORNER))
    val iconPlace = Modifier.size(pt(Ios.CARD_ICON)).clip(iconShape)
    Box(
        Modifier.fillMaxWidth().glass(pt(Ios.CARD_CORNER), gel = false).pointerInput(Unit) {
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
        // Text has to stay readable over any photo.
        Box(Modifier.matchParentSize().background(Ios.cardShade))
        Column(Modifier.padding(horizontal = 14.dp, vertical = 13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val icon = notice.icon
                if (icon != null) {
                    Image(icon, null, iconPlace, contentScale = ContentScale.Crop)
                } else {
                    Box(iconPlace.background(Color.White.copy(alpha = 0.2f)))
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (previews) notice.title.ifBlank { notice.appName } else notice.appName,
                            color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = if (large) 3 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(ago(now, notice.time), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                    }
                    val words = if (previews) notice.text else if (more > 0) "${more + 1} Notifications" else "Notification"
                    if (words.isNotBlank()) {
                        Text(
                            words, color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp, lineHeight = 19.sp,
                            maxLines = if (large) 14 else if (more > 0) 2 else 4, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (more > 0 && previews) {
                        Text("+$more more", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                    }
                }
                val picture = notice.picture
                if (picture != null && previews) {
                    Spacer(Modifier.width(10.dp))
                    Image(
                        picture, null, iconPlace, contentScale = ContentScale.Crop
                    )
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
