package com.example.glasslauncher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Lets a swipe to the right on the first page draw Today View in beside it, as one more page. What the pages themselves cannot use of the swipe comes here.
 * [far] is how much of it is to be seen, from 0 to 1.
 */
internal class TodayPull(
    private val first: () -> Boolean, private val far: () -> Float, private val width: () -> Float, private val move: (Float) -> Unit, private val settle: (Float) -> Unit
) : NestedScrollConnection {

    private fun take(amount: Float): Offset {
        val wide = width().coerceAtLeast(1f)
        val was = far()
        val now = (was + amount / wide).coerceIn(0f, 1f)
        if (now == was) return Offset.Zero
        move(now)
        return Offset((now - was) * wide, 0f)
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && far() > 0f && available.x != 0f) take(available.x) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && available.x > 0f && first()) take(available.x) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (far() <= 0f) return Velocity.Zero
        settle(available.x / width().coerceAtLeast(1f))
        return available
    }
}

/** Where a widget that is held over another one goes: into the place of that one. */
internal fun movedOnto(list: List<Entry.Widget>, id: String, target: String): List<Entry.Widget> {
    val one = list.firstOrNull { it.id == id } ?: return list
    val to = list.indexOfFirst { it.id == target }
    if (to < 0 || id == target) return list
    return list.filter { it.id != id }.toMutableList().also { it.add(to, one) }
}

/** The column of widgets left of the first page, with the search above it. [row] is as high as a row of icons on Home. */
@Composable
internal fun TodayPage(
    widgets: List<Entry.Widget>, appsByKey: Map<String, InstalledApp>, editing: Boolean, inset: Dp, top: Dp, bottom: Dp, row: Dp, onSearch: () -> Unit, onEditing: (Boolean) -> Unit,
    onChange: ((List<Entry.Widget>) -> List<Entry.Widget>) -> Unit, onAdd: () -> Unit, onConfigure: (Entry.Widget) -> Unit, onOpen: (InstalledApp) -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reflow = remember { Reflow(scope) }
    val places = remember { HashMap<String, LayoutCoordinates>() }
    val layers = remember { HashMap<String, GraphicsLayer>() }
    val scroll = rememberScrollState()
    var carried by remember { mutableStateOf<String?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    // The order while one of them is being carried, which is kept only when it is let go.
    var order by remember { mutableStateOf<List<Entry.Widget>?>(null) }
    val shown = order ?: widgets
    val latest by rememberUpdatedState(shown)
    val latestEditing by rememberUpdatedState(editing)
    val change by rememberUpdatedState(onChange)
    val configure by rememberUpdatedState(onConfigure)
    val edit by rememberUpdatedState(onEditing)

    fun at(point: Offset, but: String? = null): Entry.Widget? =
        latest.firstOrNull { it.id != but && places[it.id]?.takeIf { place -> place.isAttached }?.boundsInRoot()?.contains(point) == true }

    LaunchedEffect(carried) {
        val id = carried ?: return@LaunchedEffect
        var over: String? = null
        var since = 0
        while (true) {
            delay(16L)
            val tall = scroll.viewportSize.toFloat()
            // Near the upper or lower edge the column comes along.
            val pace = when {
                finger.y < tall * 0.16f -> -(tall * 0.16f - finger.y)
                finger.y > tall * 0.86f -> finger.y - tall * 0.86f
                else -> 0f
            }
            if (pace != 0f) scroll.scrollBy(pace * 0.09f)
            val target = at(finger, id)?.id
            if (target != over) {
                over = target
                since = 0
            } else if (target != null && ++since == 8) {
                reflow.begin()
                order = movedOnto(latest, id, target)
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val one = at(down.position) ?: return@awaitEachGesture
                val place = places[one.id]?.takeIf { it.isAttached }?.boundsInRoot() ?: return@awaitEachGesture
                val was = latestEditing
                val corner = 46.dp.toPx()
                val onMinus = down.position.x < place.left + corner && down.position.y < place.top + corner
                val onGrip = down.position.x > place.right - corner && down.position.y > place.bottom - corner - 14.dp.toPx() && sizesOf(context, one).size > 1
                if (was && (onMinus || onGrip)) return@awaitEachGesture
                // Held for a moment it comes along with the finger. Moved before that, the column scrolls.
                var tapped = false
                val ended = withTimeoutOrNull(if (was) 170L else viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val now = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        if ((now.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                        if (!now.pressed) {
                            tapped = true
                            break
                        }
                    }
                    true
                }
                if (ended == true) {
                    if (tapped && was) configure(one)
                    return@awaitEachGesture
                }
                if (!was) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    edit(true)
                }
                while (true) {
                    val now = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    now.consume()
                    if (carried == null && now.pressed && (now.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        order = latest
                        carried = one.id
                    }
                    finger = now.position
                    if (!now.pressed) break
                }
                if (carried != null) {
                    val done = order.orEmpty()
                    val half = Offset(place.width / 2f, place.height / 2f)
                    reflow.begin()
                    reflow.from(one.id, finger - half)
                    carried = null
                    // By name, since a widget may have been changed meanwhile.
                    change { now -> done.mapNotNull { old -> now.firstOrNull { it.id == old.id } } + now.filter { new -> done.none { it.id == new.id } } }
                    order = null
                }
            }
        }
    ) {
        // What scrolls up dissolves before it reaches the clock and the island.
        Bouncy(Modifier.fillMaxSize().fadeTop((inset - 6.dp).coerceAtLeast(0.dp))) {
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll, flingBehavior = iosFling()).padding(start = pt(Ios.HOME_SIDE), end = pt(Ios.HOME_SIDE), top = top, bottom = bottom),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = pt(Ios.ICON_GAP / 2f)).height(pt(40f)).glass(pt(20f)).clickable(onClick = onSearch).semantics { contentDescription = "Search" }
                        .padding(horizontal = pt(13f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(pt(20f)), Color.White.copy(alpha = 0.85f))
                    Spacer(Modifier.width(pt(6f)))
                    Text("Search", color = Color.White.copy(alpha = 0.85f), fontSize = ptText(17f))
                }
                Spacer(Modifier.height(pt(10f)))
                val spots = packToday(shown)
                val rows = spots.maxOfOrNull { it.y + (it.entry as Entry.Widget).h } ?: 0
                if (rows == 0) Text(
                    "No Widgets", color = Color.White.copy(alpha = 0.7f), fontSize = ptText(20f), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = pt(70f))
                )
                BoxWithConstraints(Modifier.fillMaxWidth().height(row * rows)) {
                    val wide = maxWidth / GRID_COLUMNS
                    spots.forEach { spot ->
                        val widget = spot.entry as Entry.Widget
                        key(widget.id) {
                            val width = wide * widget.w
                            val height = row * widget.h
                            Box(Modifier.offset(x = wide * spot.x, y = row * spot.y).size(width, height)) {
                                WidgetSeat(
                                    widget, appsByKey[widget.key], width, height, editing, hidden = carried == widget.id, reflow = reflow, places = places, layers = layers,
                                    onOpen = { appsByKey[widget.key]?.let(onOpen) },
                                    onRemove = {
                                        reflow.begin()
                                        onChange { now -> now.filter { it.id != widget.id } }
                                    },
                                    onSize = { size ->
                                        if (size.first != widget.w || size.second != widget.h) {
                                            reflow.begin()
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onChange { now -> now.map { if (it.id == widget.id) it.copy(w = size.first, h = size.second) else it } }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(pt(14f)))
                Row(horizontalArrangement = Arrangement.spacedBy(pt(12f))) {
                    if (editing) TodayButton("Add Widget", onAdd)
                    TodayButton(if (editing) "Done" else "Edit") { onEditing(!editing) }
                }
            }
        }
        val picture = layers[carried]
        if (carried != null && picture != null) Canvas(Modifier.fillMaxSize()) {
            val half = Offset(picture.size.width / 2f, picture.size.height / 2f)
            translate(finger.x - half.x, finger.y - half.y) { scale(1.04f, 1.04f, half) { drawLayer(picture) } }
        }
    }
}

@Composable
private fun TodayButton(label: String, onClick: () -> Unit) = Box(
    // Plain, since the photo behind is soft here and glass would show it sharp again.
    Modifier.height(pt(36f)).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)).clickable(onClick = onClick).padding(horizontal = pt(20f)), contentAlignment = Alignment.Center
) { Text(label, color = Color.White, fontSize = ptText(15f), fontWeight = FontWeight.SemiBold) }
