package com.example.glasslauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/** Where the page carried from [from] ends up among [count], two to a row, when it has been moved by ([x], [y]) cells. */
fun pageSlot(from: Int, x: Float, y: Float, count: Int): Int {
    val column = (from % 2 + x).roundToInt().coerceIn(0, 1)
    val row = (from / 2 + y).roundToInt().coerceAtLeast(0)
    return (row * 2 + column).coerceIn(0, (count - 1).coerceAtLeast(0))
}

/** [list] with the thing at [from] taken out and put back at [to]. */
fun <T> moved(list: List<T>, from: Int, to: Int): List<T> = list.toMutableList().apply { add(to.coerceIn(0, size - 1), removeAt(from)) }

/**
 * Every page of the Home Screen, small. A tap on the mark under one hides it or brings it back, holding one and pulling it
 * changes the order, and a tap on a page goes there.
 */
@Composable
internal fun PageEditor(
    layout: HomeLayout, apps: Map<String, InstalledApp>, current: Int, onChange: (HomeLayout) -> Unit, onClose: (Int?) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val pages = remember(layout) { layout.pages() }
    val hidden = remember(layout) { layout.shelf.map { packHome(it).flatten().filter { spot -> spot.entry !is Entry.Gap } } }
    val latest by rememberUpdatedState(layout)
    var from by remember { mutableIntStateOf(-1) }
    var pull by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).pointerInput(Unit) { detectTapGestures { onClose(null) } }
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(top = 8.dp)) {
            val wide = (maxWidth - 72.dp) / 2
            val tall = wide * 1.72f
            val pitchX = wide + 24.dp
            val pitchY = tall + 58.dp
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Pages", color = Color.White, fontSize = ptText(28f), fontWeight = FontWeight.Bold)
                    Text(
                        "Done", color = Color(0xFF0A84FF), fontSize = ptText(17f), fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { onClose(null) }.padding(8.dp)
                    )
                }
                Text(
                    "Hold a page and pull it to change the order. The mark hides it.", color = Color.White.copy(alpha = 0.6f), fontSize = ptText(14f),
                    modifier = Modifier.padding(bottom = 14.dp)
                )
                val count = pages.size + hidden.size
                Box(Modifier.fillMaxWidth().height(pitchY * ((count + 1) / 2) + 20.dp)) {
                    pages.forEachIndexed { index, spots ->
                        key(spots.firstOrNull()?.entry?.id ?: index) {
                            Card(
                                spots, apps, wide, tall, shown = true, here = index == current, lifted = from == index, pull = if (from == index) pull else Offset.Zero,
                                modifier = Modifier.offset(x = pitchX * (index % 2), y = pitchY * (index / 2)).zIndex(if (from == index) 1f else 0f),
                                carry = Modifier.pointerInput(index, pages.size) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            from = index
                                            pull = Offset.Zero
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDragCancel = { from = -1 },
                                        onDragEnd = {
                                            val to = pageSlot(index, pull.x / pitchX.toPx(), pull.y / pitchY.toPx(), pages.size)
                                            from = -1
                                            if (to != index) onChange(latest.sorted(moved(pages.indices.toList(), index, to)))
                                        }
                                    ) { change, amount ->
                                        change.consume()
                                        pull += amount
                                    }
                                },
                                onOpen = { onClose(index) },
                                onMark = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onChange(latest.hide(index))
                                }
                            )
                        }
                    }
                    hidden.forEachIndexed { index, spots ->
                        val at = pages.size + index
                        key("hidden" + (spots.firstOrNull()?.entry?.id ?: index)) {
                            Card(
                                spots, apps, wide, tall, shown = false, here = false, lifted = false, pull = Offset.Zero,
                                modifier = Modifier.offset(x = pitchX * (at % 2), y = pitchY * (at / 2)), carry = Modifier, onOpen = { onChange(latest.show(index)) },
                                onMark = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onChange(latest.show(index))
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Card(
    spots: List<Spot>, apps: Map<String, InstalledApp>, wide: Dp, tall: Dp, shown: Boolean, here: Boolean, lifted: Boolean, pull: Offset, modifier: Modifier,
    carry: Modifier, onOpen: () -> Unit, onMark: () -> Unit
) {
    Column(
        modifier.graphicsLayer {
            translationX = pull.x
            translationY = pull.y
            scaleX = if (lifted) 1.05f else 1f
            scaleY = if (lifted) 1.05f else 1f
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val shape = RoundedCornerShape(26.dp)
        Box(
            Modifier.size(wide, tall).clip(shape).background(Color.White.copy(alpha = if (shown) 0.16f else 0.07f))
                .border(if (here) 2.dp else 0.7.dp, Color.White.copy(alpha = if (here) 0.8f else 0.25f), shape).then(carry).clickable(onClick = onOpen).padding(10.dp)
        ) {
            val cellWide = (wide - 20.dp) / GRID_COLUMNS
            val cellTall = (tall - 20.dp) / GRID_ROWS
            val side = cellWide * 0.76f
            spots.forEach { spot ->
                val entry = spot.entry
                val w = if (entry is Entry.Widget) entry.w else 1
                val h = if (entry is Entry.Widget) entry.h else 1
                Box(
                    Modifier.offset(x = cellWide * spot.x, y = cellTall * spot.y).size(cellWide * w, cellTall * h).graphicsLayer { alpha = if (shown) 1f else 0.4f },
                    contentAlignment = Alignment.Center
                ) {
                    when (entry) {
                        is Entry.App -> apps[entry.key]?.let { AppArt(it, side) }
                        is Entry.Folder -> Box(Modifier.size(side).background(Color.White.copy(alpha = 0.35f), RoundedCornerShape(side * 0.24f)))
                        is Entry.Widget -> Box(
                            Modifier.fillMaxSize().padding(3.dp).background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center
                        ) { Text(entry.label, color = Color.White, fontSize = ptText(10f), maxLines = 1) }
                        is Entry.Break, is Entry.Gap -> Unit
                    }
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(if (shown) Color(0xFF0A84FF) else Color.Transparent)
                .border(1.5.dp, if (shown) Color(0xFF0A84FF) else Color.White.copy(alpha = 0.6f), CircleShape).clickable(onClick = onMark)
                .semantics { contentDescription = if (shown) "Hide this page" else "Show this page" },
            contentAlignment = Alignment.Center
        ) { if (shown) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), Color.White) }
    }
}
