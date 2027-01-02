package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.roundToInt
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
        val tracker = FingerSpeed()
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
internal fun NoticeBoard(
    topInset: Dp,
    bottomInset: Dp,
    locked: Boolean,
    active: Boolean,
    state: LazyListState,
    onOpen: (Notice) -> Unit,
    onAction: (() -> Unit) -> Unit,
    /** Words that stand where the day usually does. */
    line: String? = null,
    /** How much of the clock shows. */
    clock: () -> Float = { 1f },
    shelf: Shelf = remember { Shelf() },
    /** The phone lies on its side: the clock stands on the left, and the list beside it. */
    lying: Boolean = false,
    /** The widgets stand at the foot of the screen, below all of this. */
    low: Boolean = false,
    /** Nothing but their number is to be seen, somewhere else, until a finger brings them up. */
    counted: Boolean = false,
    /** The cover of what plays was tapped. */
    onCover: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val minute = rememberMinute()
    var spread by remember { mutableStateOf(emptySet<String>()) }
    // The pile that is opening or closing. What lies below it hangs on to its lower edge meanwhile, and does not run after it.
    var moving by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(active) {
        if (active) return@LaunchedEffect
        spread = emptySet()
        moving = null
    }
    val previews = !locked || LauncherState.prefs.lockPreviews
    val all = PhoneFeed.notices
    val singly = LauncherState.prefs.noticeList
    // What has come since Notification Center was last open stands above its name, and everything else below, as on iOS.
    // On the lock screen new is what has come since the phone was last put down, and the rest waits out of sight for a finger that goes up.
    val seenUntil = remember(active) { PhoneFeed.seenUntil }
    val since = if (counted) Long.MAX_VALUE else if (locked) PhoneFeed.leftAt else seenUntil
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active) opened = true else if (opened && !locked) PhoneFeed.seenUntil = System.currentTimeMillis()
    }
    val (fresh, older) = remember(all, locked, singly, since) {
        val seen = if (locked) all.filter { !it.secret } else all
        fun piles(of: List<Notice>) = if (singly) of.sortedByDescending { it.time }.map { listOf(it) } else groupNotices(of)
        val (new, old) = seen.partition { it.time > since }
        if (!locked && (new.isEmpty() || old.isEmpty())) emptyList<List<Notice>>() to piles(seen) else piles(new) to piles(old)
    }
    val media = PhoneFeed.playing.takeIf { !locked || LauncherState.prefs.lockPlayer }
    // Over another app there is only the dark film behind the words.
    val plain = LocalGlassPlain.current
    val design = LockDesigns.now.let { if (plain) it.copy(color = LockDesign.WHITE, strength = 1f, glass = it.glass.coerceAtLeast(0.5f)) else it }
    val facts = rememberLockFacts(remember(design) { listOf(design) })

    val side = pt(Ios.CARD_SIDE)
    val gap = pt(Ios.CARD_GAP)
    val headTop = maxOf(pt(Ios.CLOCK_TOP - 13f), topInset + 10.dp)
    var view by remember { mutableIntStateOf(0) }
    fun nameOf(group: List<Notice>, new: Boolean) = (if (singly) group.first().key else group.first().owner) + if (new) "/new" else ""
    val keys = buildList<Any> {
        if (!PhoneFeed.connected) add("access")
        if (media != null) add("music")
        fresh.forEach { add(nameOf(it, true)) }
        if (older.isNotEmpty()) add("title")
        older.forEach { add(nameOf(it, false)) }
        if (locked && older.isEmpty() && isNotEmpty()) add("none")
    }
    val two = !lying
    // What stands on the lock screen before anybody touches it.
    val shows = if (locked) keys.indexOfFirst { it == "title" || it == "none" }.let { if (it < 0) keys.size else it } else -1
    with(LocalDensity.current) {
        ShelfKeeper(shelf, state, keys, view, headTop.roundToPx(), (if (lying) NOTICES_FOOT else bottomInset).roundToPx(), gap.roundToPx(), low = pt(206f).roundToPx(), two = two, active = active, least = pt(74f).roundToPx(), shows = shows)
    }

    val head: @Composable (Modifier) -> Unit = { modifier ->
        val under = design.widgets.isNotEmpty() && !low
        // The figure stands in front of the clock alone. Widgets under it stay on top of both, unlike on an iPhone, where they end the effect.
        val cut = if (plain || lying) null else LockDesigns.look?.cut
        LockHead(
            design, facts, line, { if (two) shelf.clock(state) else 0f }, cut,
            modifier.padding(bottom = pt(if (under) 6f else 12f)).graphicsLayer { alpha = clock() }, under
        )
    }
    // Nothing of the older ones looks out before the finger has begun to bring them up.
    val shy: (() -> Float)? = if (locked && two) with(LocalDensity.current) { pt(22f).toPx() }.let { way -> { if (shelf.extra <= 0) 1f else soft(shelf.scrolled(state) / way) } } else null
    val cards: LazyListScope.() -> Unit = {
        fun piles(groups: List<List<Notice>>, new: Boolean, from: Int) = itemsIndexed(groups, key = { _, group -> nameOf(group, new) }) { index, group ->
            val name = nameOf(group, new)
            NoticeGroup(
                group, minute * 60000L, previews, locked, name in spread, shelf, if (new) null else shy,
                Modifier.zIndex(-(from + index).toFloat()).animateItem(tween(200), if (moving == null) Motion.pile<IntOffset>() else null, tween(160)),
                onSpread = {
                    moving = name
                    spread = if (name in spread) spread - name else spread + name
                },
                onRest = { if (moving == name) moving = null },
                onOpen = onOpen, onAction = onAction
            )
        }
        if (!PhoneFeed.connected) item(key = "access") { AccessCard() }
        if (media != null) item(key = "music") {
            // Set apart from the notifications, as its own thing.
            Box(Modifier.onShelf(shelf, gap).padding(bottom = gap)) {
                // As since iOS 27 it can be put away, and what it plays goes on.
                Swipeable(clearable = true, onOptions = null, onGone = { PhoneFeed.putAway() }) { SongCard(media, audio, active, onCover) }
            }
        }
        piles(fresh, new = true, from = 1)
        if (older.isNotEmpty()) {
            item(key = "title") {
                Row(
                    Modifier.fillMaxWidth().overShelf(shelf) { shelf.sizes[nameOf(older.first(), false)]?.toFloat() ?: 0f }.padding(start = pt(10f), top = pt(4f), bottom = pt(2f)),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notification Center", color = Color.White, fontSize = ptText(26f), lineHeight = ptText(31f), fontWeight = FontWeight.Normal, maxLines = 1)
                    RoundButton("Clear all notifications") { PhoneFeed.clear(if (locked) older.flatten() else PhoneFeed.notices) }
                }
            }
        }
        piles(older, new = false, from = 1 + fresh.size)
        if (locked && older.isEmpty() && keys.isNotEmpty()) item(key = "none") {
            Text(
                "No Older Notifications", color = Color.White.copy(alpha = 0.9f), fontSize = ptText(17f), textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().overShelf(shelf).padding(top = pt(18f), bottom = pt(8f))
            )
        }
        if (PhoneFeed.connected && older.isEmpty() && !locked) {
            item(key = "empty") {
                Text(
                    "No Notifications", color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 30.dp)
                )
            }
        }
    }
    val fling = remember(shelf, state) { ShelfFling(shelf, state, iosFling()) }
    shelf.list = state
    val place = Modifier.onPlaced { shelf.root = it }.onSizeChanged { view = it.height }.graphicsLayer { alpha = if (two && !shelf.ready) 0f else 1f }
    if (lying) Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(0.46f).fillMaxHeight().padding(start = side, end = side, top = maxOf(topInset, 26.dp)), contentAlignment = Alignment.TopCenter) { head(Modifier) }
        LazyColumn(
            state = state, flingBehavior = fling, modifier = Modifier.weight(0.54f).fillMaxHeight().then(place),
            contentPadding = PaddingValues(start = 4.dp, end = maxOf(side, 24.dp), top = 26.dp, bottom = NOTICES_FOOT), verticalArrangement = Arrangement.spacedBy(gap), content = cards
        )
        return
    }
    LazyColumn(
        state = state, flingBehavior = fling, userScrollEnabled = !locked || keys.isNotEmpty(), modifier = Modifier.fillMaxSize().then(place),
        contentPadding = PaddingValues(start = side, end = side, top = headTop, bottom = bottomInset), verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        item(key = "clock") { Box(if (two) Modifier.shelfHead(shelf, state) else Modifier) { head(Modifier) } }
        cards()
        if (two) item(key = "end") { Spacer(Modifier.shelfEnd(shelf)) }
    }
}

/** The same where the buttons do not stand under the list. */
private val NOTICES_FOOT = 30.dp

/** What a corner button does without the phone's owner. Everything else first has the phone opened. */
private val harmless = setOf("torch", "focus", "ringer", "mute", "dark", "assistant")

/** The two buttons in the bottom corners, on the lock screen and in Notification Center. [guarded] opens the phone before it runs something. */
@Composable
internal fun CornerButtons(modifier: Modifier = Modifier, guarded: (() -> Unit) -> Unit = { it() }, onCamera: () -> Unit) {
    val design = LockDesigns.now
    val torch = rememberTorch()
    // Only the two every phone starts with are known without asking Android each second how everything else stands.
    val others = listOf(design.left, design.right).any { it != "torch" && it != "camera" && it.isNotEmpty() }
    val controls = if (others) rememberControls(true, { }, { }) else null
    CornerPair(design, modifier, on = { if (it == "torch") torch.on else controls?.on?.invoke(it) == true }) { id ->
        when (id) {
            "torch" -> torch.toggle()
            "camera" -> onCamera()
            else -> if (id in harmless && LauncherState.prefs.lockControls) controls?.act?.invoke(id) else guarded { controls?.act?.invoke(id) }
        }
    }
}

/** The corner buttons as they look, also in the editor, which puts its own signs on them with [badge]. */
@Composable
internal fun CornerPair(
    design: LockDesign, modifier: Modifier = Modifier, on: (String) -> Boolean = { false }, badge: @Composable BoxScope.(Boolean) -> Unit = { }, onTap: ((String) -> Unit)?
) {
    val side = pt(Ios.CORNER_BUTTON)
    Row(
        modifier.fillMaxWidth().padding(
            start = pt(Ios.CORNER_SIDE) - side / 2, end = pt(Ios.CORNER_SIDE) - side / 2, bottom = pt(Ios.CORNER_UP) - side / 2
        ),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        listOf(design.left, design.right).forEachIndexed { index, id ->
            Box(Modifier.size(side)) {
                val kind = if (id.isEmpty()) null else kindOf(id)
                if (kind != null) CornerButton(kind.icon, kind.label, on(id), onTap?.let { tap -> { tap(id) } })
                badge(index == 0)
            }
        }
    }
}

@Composable
private fun CornerButton(icon: ImageVector, label: String, on: Boolean, onClick: (() -> Unit)?) {
    val side = pt(Ios.CORNER_BUTTON)
    val light = glassLight()
    Box(Modifier.size(side).glass(side / 2), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().background(if (on) Color.White else Color.Black.copy(alpha = 0.3f * light))
                .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)).semantics { contentDescription = if (on) "$label, on" else label },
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
        Modifier.fillMaxWidth().glass(pt(Ios.CARD_CORNER), gel = false, frost = true, cast = 2.dp).background(Color.Black.copy(alpha = GlassMix.under(0.42f))).padding(18.dp),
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
                label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().clickable(onClick = action).padding(vertical = 7.dp)
            )
        }
    }
}

@Composable
private fun RoundButton(label: String, onClick: () -> Unit) {
    val side = pt(Ios.NOTICE_BUTTON)
    Box(Modifier.size(side).glass(side / 2, frost = true, cast = 2.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().cardFilm(glassLight()).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(Signs.Close, label, Modifier.size(side * 0.52f), Color.White)
        }
    }
}

@Composable
private fun NoticeGroup(
    group: List<Notice>, now: Long, previews: Boolean, locked: Boolean, spread: Boolean, shelf: Shelf, shy: (() -> Float)?, modifier: Modifier,
    onSpread: () -> Unit, onRest: () -> Unit, onOpen: (Notice) -> Unit, onAction: (() -> Unit) -> Unit
) {
    val context = LocalContext.current
    val first = group.first()
    val stacked = group.size > 1 && !spread
    // From a pile (0) to a list (1). As on iPadOS 27 every card slides out from behind the first, all of them on this one spring.
    val apart = remember { Animatable(if (spread) 1f else 0f) }
    LaunchedEffect(spread) {
        apart.animateTo(if (spread) 1f else 0f, Motion.pile())
        onRest()
    }
    val open by remember { derivedStateOf { apart.value > 0.002f } }
    val piled by remember { derivedStateOf { apart.value < 0.998f } }
    // The card whose Options are open, by its key.
    var asking by remember { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxWidth()) {
        if (group.size > 1 && (spread || open)) {
            Row(
                Modifier.fillMaxWidth().drawer { apart.value }.graphicsLayer { alpha = ((apart.value - 0.1f) * 1.6f).coerceIn(0f, 1f) }.overShelf(shelf)
                    .padding(start = pt(10f), bottom = pt(8f), top = pt(6f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    first.appName, color = Color.White, fontSize = ptText(20f), lineHeight = ptText(25f), fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                val high = pt(Ios.NOTICE_BUTTON)
                Box(Modifier.height(high).glass(high / 2, frost = true, cast = 2.dp)) {
                    Row(
                        Modifier.fillMaxHeight().cardFilm(glassLight()).clickable(onClick = onSpread).padding(start = pt(8f), end = pt(12f)), verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Signs.KeyboardArrowDown, null, Modifier.size(pt(18f)), Color.White)
                        Text("Show Less", color = Color.White, fontSize = ptText(14.5f), lineHeight = ptText(18f), fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(start = pt(3f)))
                    }
                }
                Spacer(Modifier.width(pt(8f)))
                RoundButton("Clear ${first.appName}") { PhoneFeed.clear(group) }
            }
        }
        val shown = if (stacked && !open) listOf(first) else group
        shown.forEachIndexed { index, notice ->
            key(notice.key) {
                val spot = remember { arrayOfNulls<LayoutCoordinates>(1) }
                LaunchedEffect(asking == notice.key) { if (asking == notice.key) shelf.reveal { spot[0] } }
                Column(Modifier.fillMaxWidth().onPlaced { spot[0] = it }.zIndex(-index.toFloat()).then(if (index == 0) Modifier else Modifier.outOfPile(index, pt(Ios.CARD_GAP), pt(8.6f)) { apart.value })
                    .onShelf(shelf, pt(Ios.CARD_GAP), shy).animateContentSize(iosSpring(0.36f, 0.95f))) {
                    Swipeable(
                        clearable = if (stacked) group.any { it.clearable } else notice.clearable,
                        onOptions = { asking = if (asking == notice.key) null else notice.key },
                        onGone = { if (stacked) PhoneFeed.clear(group) else PhoneFeed.clear(notice) }
                    ) {
                        NoticeCard(
                            notice, now, previews, count = if (stacked && index == 0) group.size else 1, actions = !locked && previews,
                            onTap = { if (stacked) onSpread() else onOpen(notice) }, onAction = onAction
                        )
                    }
                    if (asking == notice.key) NoticeOptions(
                        notice, later = (if (stacked) group else listOf(notice)).filter { it.clearable }, onSettings = { onAction { context.openNoticeSettings(notice.packageName) } }
                    ) { asking = null }
                }
            }
        }
        if (group.size > 1 && (stacked || piled)) {
            // The rest of the stack peeks out underneath, each card as the lit edge of its glass.
            repeat(minOf(group.size - 1, 2)) { depth ->
                val corner = pt(Ios.CARD_CORNER)
                Canvas(
                    Modifier.fillMaxWidth().drawer { 1f - apart.value }.overShelf(shelf).padding(horizontal = pt(12f + depth * 13f)).height(pt(8.6f))
                        .graphicsLayer { alpha = (1f - apart.value * 5f).coerceIn(0f, 1f) }
                ) {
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

/** Takes up the part [open] of its height, and shows as much, from the top. */
private fun Modifier.drawer(open: () -> Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, (placeable.height * open().coerceAtLeast(0f)).roundToInt()) { placeable.place(0, 0) }
}

/**
 * A card of a pile, the [index]th from the front. With [open] at 0 it lies behind the one in front, narrower, and only its lower edge looks out by [peek]. At 1
 * it has a place of its own, [gap] below the card before it.
 */
private fun Modifier.outOfPile(index: Int, gap: Dp, peek: Dp, open: () -> Float): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val p = open()
        val space = gap.toPx()
        val hidden = peek.toPx() * minOf(index, 2) - placeable.height
        layout(placeable.width, ((placeable.height + space) * p.coerceAtLeast(0f)).roundToInt()) { placeable.place(0, (hidden + (space - hidden) * p).roundToInt()) }
    }
    .graphicsLayer {
        val p = open()
        val narrow = 1f - (0.03f + 0.035f * minOf(index, 2)) * (1f - p)
        scaleX = narrow
        scaleY = narrow
        transformOrigin = TransformOrigin(0.5f, 1f)
        alpha = (p * 5f).coerceIn(0f, 1f)
    }

/** What iOS offers behind Options. Later means later everywhere: Android itself keeps the notification back and brings it again. */
@Composable
private fun NoticeOptions(notice: Notice, later: List<Notice>, onSettings: () -> Unit, onDone: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = pt(Ios.CARD_GAP)).glass(pt(Ios.CARD_CORNER), gel = false, frost = true, cast = 2.dp).cardFilm(glassLight())) {
        buildList<Pair<String, () -> Unit>> {
            if (later.isNotEmpty()) {
                add("Remind Me in 1 Hour" to { PhoneFeed.later(later, 60 * 60_000L) })
                add("Remind Me Tomorrow Morning" to { PhoneFeed.later(later, untilMorning(ZonedDateTime.now())) })
            }
            add("${notice.appName} Notification Settings" to onSettings)
        }.forEachIndexed { index, (words, act) ->
            if (index > 0) Box(Modifier.fillMaxWidth().padding(start = pt(18f)).height(pt(0.5f)).background(Color.White.copy(alpha = 0.22f)))
            Text(
                words, color = Color.White, fontSize = ptText(16f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clickable {
                    onDone()
                    act()
                }.padding(horizontal = pt(18f), vertical = pt(13f))
            )
        }
    }
}

/** A line to answer in, as an iPhone's opened notification has. */
@Composable
private fun ReplyField(way: ReplyWay, onSent: () -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var words by remember { mutableStateOf("") }
    var state by remember { mutableStateOf<Boolean?>(null) }
    fun send() {
        val typed = words.trim()
        if (typed.isEmpty() || state == true) return
        state = PhoneFeed.reply(context, way, typed)
        if (state == true) focus.clearFocus()
    }
    LaunchedEffect(state) {
        if (state != true) return@LaunchedEffect
        delay(1100L)
        onSent()
    }
    if (state == true) {
        Text("Sent", color = Color.White.copy(alpha = 0.7f), fontSize = ptText(14f), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = pt(12f)))
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(top = pt(11f)).clip(RoundedCornerShape(pt(20f))).background(Color.White.copy(alpha = 0.16f)).padding(start = pt(14f), end = pt(4f), top = pt(4f), bottom = pt(4f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f).padding(vertical = pt(5f))) {
            if (words.isEmpty()) Text(way.label.ifBlank { "Message" }, color = Color.White.copy(alpha = 0.5f), fontSize = ptText(16f), lineHeight = ptText(20f), maxLines = 1)
            BasicTextField(
                words, { words = it.take(2000) }, Modifier.fillMaxWidth().semantics { contentDescription = "Reply" }, textStyle = TextStyle(fontFamily = Inter, color = Color.White, fontSize = ptText(16f), lineHeight = ptText(20f)),
                maxLines = 5, cursorBrush = SolidColor(Color(0xFF0A84FF)), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() })
            )
        }
        val ready = words.isNotBlank()
        Box(
            Modifier.size(pt(32f)).clip(CircleShape).background(if (ready) Color(0xFF0A84FF) else Color.White.copy(alpha = 0.14f)).clickable(enabled = ready) { send() },
            contentAlignment = Alignment.Center
        ) { Icon(Signs.ArrowUpward, "Send", Modifier.size(pt(20f)), Color.White.copy(alpha = if (ready) 1f else 0.5f)) }
    }
    if (state == false) Text("${way.label.ifBlank { "The answer" }} did not go through. Open the app instead.", color = Color(0xFFFF6961), fontSize = ptText(13f), modifier = Modifier.padding(top = pt(6f)))
}

/**
 * Pulling a card left uncovers Options and Clear beside it, as on iOS; pulling it all the way clears it.
 * One that Android will not let anyone clear only has Options.
 */
@Composable
private fun Swipeable(clearable: Boolean, onOptions: (() -> Unit)?, onGone: () -> Unit, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val shift = remember { Animatable(0f) }
    var uncovered by remember { mutableStateOf(false) }
    val latestGone by rememberUpdatedState(onGone)
    val latestClearable by rememberUpdatedState(clearable)
    val gap = pt(Ios.CARD_GAP)
    val button = pt(74f)
    val room = with(LocalDensity.current) { ((button + gap) * (if (clearable && onOptions != null) 2 else 1)).toPx() }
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
                val tracker = FingerSpeed()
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
            if (onOptions != null) SwipeButton("Options", Modifier.width(button).fillMaxHeight(), uncovered) {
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
    Box(modifier.glass(pt(Ios.CARD_CORNER), gel = false, frost = true, cast = 2.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().cardFilm(glassLight()).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
            Text(label, color = Color.White, fontSize = ptText(14f), fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
internal fun NoticeCard(
    notice: Notice, now: Long, previews: Boolean, count: Int, actions: Boolean,
    onTap: () -> Unit, onAction: (() -> Unit) -> Unit,
    /** Whether it is opened up, if somebody else has a say in that, too. */
    opened: MutableState<Boolean>? = null, least: Dp = 0.dp,
    /** What it is made of where there is no picture for glass to bend. */
    solid: Color? = null
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val latestTap by rememberUpdatedState(onTap)
    val hours24 = remember(now) { DateFormat.is24HourFormat(context) }
    val canOpenUp by rememberUpdatedState(actions && count == 1)
    val own = remember { mutableStateOf(false) }
    var large by (opened ?: own)
    val iconShape = cut(pt(Ios.CARD_ICON * Ios.ICON_CORNER))
    val iconPlace = Modifier.size(pt(Ios.CARD_ICON)).clip(iconShape)
    val shape = cut(pt(Ios.CARD_CORNER))
    Box(
        Modifier.fillMaxWidth().heightIn(min = least).then(if (solid != null) Modifier.clip(shape).background(solid) else Modifier.glass(pt(Ios.CARD_CORNER), gel = false, frost = true, cast = 2.dp)).rim(shape).pointerInput(Unit) {
            detectTapGestures(
                onLongPress = {
                    if (canOpenUp) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        large = !large
                    }
                },
                onTap = { latestTap() }
            )
        },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(Modifier.matchParentSize().cardFilm(glassLight()))
        Column(Modifier.padding(start = pt(Ios.CARD_INSET), end = pt(15f), top = pt(13.5f), bottom = pt(13.5f))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.rings(notice.live?.kind == LiveKind.Alarm)) {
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
                            ago(now, notice.time, hours24), color = Color.White.copy(alpha = 0.6f), fontSize = ptText(13f),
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
                                picture, null, Modifier.align(Alignment.Bottom).padding(top = pt(2f)).size(pt(32f)).clip(cut(pt(7f))),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
            }
            if (large && actions) {
                notice.reply?.let { ReplyField(it) { large = false } }
                notice.actions.forEach { (label, intent) ->
                    Text(
                        label, color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth().padding(top = 9.dp).clip(cut(14.dp))
                            .background(Color.White.copy(alpha = 0.18f))
                            .clickable { onAction { PhoneFeed.send(context, intent) } }
                            .padding(vertical = 10.dp)
                    )
                }
            }
        }
    }
}
