package com.example.glasslauncher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What a row with the double arrow offers. [spot] is where that row is on the screen. */
internal class Choice(val words: List<String>, val chosen: Int, val spot: Rect, val onPick: (Int) -> Unit)

internal object Choices {
    /** The menu that is open. There is never more than one. */
    var open by mutableStateOf<Choice?>(null)
}

private val WIDE = 250.dp
private val HIGH = 45.dp
private val EDGE = 7.dp

/** The menu of a row with the double arrow: every choice at once, a tick before the one that counts. It grows out of its row, and a touch beside it shuts it. */
@Composable
internal fun ChoiceMenu(colors: Palette) {
    val open = Choices.open
    // What is drawn stays until it has shrunk.
    var shown by remember { mutableStateOf<Choice?>(null) }
    val grown = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (open != null) {
            shown = open
            grown.animateTo(1f, iosFloat(0.34f, 0.8f))
        } else if (shown != null) {
            grown.animateTo(0f, tween(150))
            shown = null
        }
    }
    DisposableEffect(Unit) { onDispose { Choices.open = null } }
    BackHandler(enabled = open != null) { Choices.open = null }

    val menu = open ?: shown ?: return
    val shut = if (open == null) Modifier else Modifier.pointerInput(open) { detectTapGestures { Choices.open = null } }
    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding().then(shut)) {
        val tall = HIGH * menu.words.size + EDGE * 2
        val spot = with(LocalDensity.current) { arrayOf(menu.spot.top.toDp(), menu.spot.right.toDp(), menu.spot.center.y.toDp()) }
        val top = (spot[0] + 4.dp).coerceAtMost(maxHeight - tall - 16.dp).coerceAtLeast(16.dp)
        val left = (spot[1] - WIDE - 6.dp).coerceIn(8.dp, (maxWidth - WIDE - 8.dp).coerceAtLeast(8.dp))
        val from = ((spot[2] - top) / tall).coerceIn(0f, 1f)
        val shape = cut(25.dp)
        Column(
            Modifier.offset(x = left, y = top).width(WIDE)
                .graphicsLayer {
                    val size = 0.2f + 0.8f * grown.value
                    scaleX = size
                    scaleY = size
                    alpha = (grown.value * 1.6f).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(0.94f, from)
                }
                .shadow(22.dp, shape).clip(shape).background(colors.menu).padding(vertical = EDGE)
        ) {
            menu.words.forEachIndexed { index, words ->
                val chosen = index == menu.chosen
                Row(
                    Modifier.fillMaxWidth().height(HIGH).clickable(enabled = open != null) {
                        Choices.open = null
                        if (!chosen) menu.onPick(index)
                    }.semantics { contentDescription = if (chosen) "$words, chosen" else words }.padding(start = 15.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.width(27.dp)) { if (chosen) Icon(Signs.Check, null, Modifier.size(18.dp), colors.text) }
                    Text(words, color = colors.text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
