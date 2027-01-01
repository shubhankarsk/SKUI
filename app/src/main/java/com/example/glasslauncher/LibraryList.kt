package com.example.glasslauncher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** The letter an app is listed under. Anything that does not begin with one goes under # at the end. */
fun letterOf(label: String): String {
    val first = label.trim().firstOrNull()?.uppercaseChar() ?: return "#"
    return if (first.isLetter()) first.toString() else "#"
}

/** A line of the list: a letter, or the app at that place. */
class LibraryLine(val letter: String, val app: InstalledApp? = null)

/** [apps] in order, with a line for each letter before the apps that begin with it. */
fun libraryLines(apps: List<InstalledApp>): List<LibraryLine> =
    apps.groupBy { letterOf(it.label) }.toList()
        .sortedWith(compareBy({ it.first == "#" }, { it.first }))
        .flatMap { (letter, members) -> listOf(LibraryLine(letter)) + members.sortedBy { it.label.lowercase() }.map { LibraryLine(letter, it) } }

/** Which of [count] letters a finger [y] down an index [height] tall is on. */
fun letterAt(y: Float, height: Float, count: Int): Int =
    if (height <= 0f || count <= 0) 0 else (y / height * count).toInt().coerceIn(0, count - 1)

/** Every app from A to Z, as the App Library lists them while its search field is in use. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryList(apps: List<InstalledApp>, top: Dp = 0.dp, onHold: (InstalledApp) -> Unit, onLaunch: (InstalledApp) -> Unit) {
    val lines = remember(apps) { libraryLines(apps) }
    val letters = remember(lines) { lines.filter { it.app == null }.map { it.letter } }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val icon = pt(47f)
    Box(Modifier.fillMaxSize()) {
        Bouncy(Modifier.fillMaxSize()) { LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = pt(Ios.LIBRARY_SIDE), end = pt(34f), top = top + 8.dp, bottom = 40.dp),
            flingBehavior = iosFling(),
            modifier = Modifier.fillMaxSize()
        ) {
            items(lines, key = { it.app?.key ?: ("letter " + it.letter) }) { line ->
                val app = line.app
                if (app == null) {
                    Text(
                        line.letter, color = Color.White, fontSize = ptText(15f), fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 2.dp, top = pt(14f), bottom = pt(5f))
                    )
                } else {
                    Column(Modifier.fillMaxWidth().combinedClickable(onLongClick = { onHold(app) }) { onLaunch(app) }) {
                        Row(Modifier.padding(vertical = pt(5f)), verticalAlignment = Alignment.CenterVertically) {
                            AppArt(app, icon, Modifier.spot(app.key))
                            Spacer(Modifier.width(pt(13f)))
                            Text(app.label, color = Color.White, fontSize = ptText(17f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box(Modifier.padding(start = icon + pt(13f)).fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.22f)))
                    }
                }
            }
        } }
        if (letters.size > 3) {
            // The index along the edge: a finger sliding down it runs through the letters.
            val latest by rememberUpdatedState(letters)
            val rows by rememberUpdatedState(lines)
            Column(
                Modifier.align(Alignment.CenterEnd).width(pt(24f)).pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        var last = -1
                        fun go(y: Float) {
                            val next = letterAt(y, size.height.toFloat(), latest.size)
                            if (next == last) return
                            last = next
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val at = rows.indexOfFirst { it.app == null && it.letter == latest[next] }
                            if (at >= 0) scope.launch { list.scrollToItem(at) }
                        }
                        go(down.position.y)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                            go(change.position.y)
                        }
                    }
                },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                letters.forEach {
                    Text(it, color = Color.White, fontSize = ptText(10.5f), lineHeight = ptText(12.5f), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
