package com.example.glasslauncher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val looks = listOf(ICON_STYLE_DEFAULT to "Default", ICON_STYLE_DARK to "Dark", ICON_STYLE_CLEAR to "Clear", ICON_STYLE_TINTED to "Tinted")

/** Icons with labels, or larger ones without, as iOS has them. Any other size comes from SKUI Settings. */
internal fun sizeChoice(size: Int, labels: Boolean): Int = if (size == 60 && labels) 0 else if (size == 66 && !labels) 1 else -1

/** What Customize opens in the edit menu: the look and the size of the icons, at the foot of the Home Screen, which changes as one chooses. */
@Composable
internal fun HomeStyleSheet(sample: InstalledApp?, onClose: () -> Unit, onMore: () -> Unit) {
    val prefs = LauncherState.prefs
    val haptics = LocalHapticFeedback.current
    SheetCard("Customize", onClose) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            looks.forEach { (style, name) ->
                val on = prefs.iconStyle == style
                Column(
                    Modifier.weight(1f).clickable(remember { MutableInteractionSource() }, indication = null) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        LauncherState.update(prefs.copy(iconStyle = style))
                    }.semantics { contentDescription = name + if (on) ", chosen" else "" },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.border(2.dp, if (on) Color.White else Color.Transparent, ContinuousShape(pt(19f))).padding(pt(5f)), contentAlignment = Alignment.Center
                    ) { if (sample == null) Spacer(Modifier.size(pt(56f))) else if (style == ICON_STYLE_CLEAR) ClearSample(sample) else AppArt(sample, pt(56f), style = style) }
                    Spacer(Modifier.height(pt(5f)))
                    Text(
                        name, color = Color.White.copy(alpha = if (on) 1f else 0.7f), fontSize = ptText(13f), lineHeight = ptText(16f),
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1
                    )
                }
            }
        }
        if (prefs.iconStyle == ICON_STYLE_TINTED) {
            Spacer(Modifier.height(pt(16f)))
            Swatches(tintChoices, prefs.iconTint) { LauncherState.update(prefs.copy(iconTint = it)) }
        }
        Spacer(Modifier.height(pt(18f)))
        Choice(listOf("Small", "Large"), sizeChoice(prefs.iconSize, prefs.showAppLabels)) {
            LauncherState.update(prefs.copy(iconSize = if (it == 0) 60 else 66, showAppLabels = it == 0))
        }
        // Only when there is a choice.
        val context = LocalContext.current
        val packs by produceState(emptyList<Pair<String, String>>()) { value = withContext(Dispatchers.IO) { IconPacks.all(context) } }
        val pack = packs.firstOrNull { it.first == prefs.iconPack } ?: packs.firstOrNull()
        if (pack != null) {
            Spacer(Modifier.height(pt(10f)))
            Choice(listOf("Original", pack.second), if (prefs.iconPack == pack.first) 1 else 0) { LauncherState.update(prefs.copy(iconPack = if (it == 1) pack.first else "")) }
        }
        Spacer(Modifier.height(pt(14f)))
        Text(
            "More in SKUI Settings", color = Color(0xFF0A84FF), fontSize = ptText(15.5f), fontWeight = FontWeight.Medium,
            modifier = Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).clickable(onClick = onMore).padding(horizontal = pt(14f), vertical = pt(6f))
        )
    }
}

/** Clear icons are only drawn once they are chosen, so this shows the app's usual one without its colour, on glass. */
@Composable
private fun ClearSample(app: InstalledApp) {
    val grey = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }
    Box(Modifier.size(pt(56f)).clip(ContinuousShape(pt(56f * Ios.ICON_CORNER))).background(Color.White.copy(alpha = 0.22f))) {
        Image(app.icon, null, Modifier.size(pt(56f)).alpha(0.45f), colorFilter = grey)
    }
}
