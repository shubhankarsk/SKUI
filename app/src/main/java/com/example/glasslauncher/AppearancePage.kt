package com.example.glasslauncher

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Light and Dark, each as a small phone with the owner's photo, as iOS lets one choose between them. */
@Composable
internal fun AppearanceChoice(colors: Palette, dark: Boolean, onChoose: (Boolean) -> Unit) {
    GroupTitle(colors, "Appearance")
    Group(colors) {
        Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.spacedBy(52.dp, Alignment.CenterHorizontally)) {
            listOf(false to "Light", true to "Dark").forEach { (night, name) ->
                val on = night == dark
                Column(
                    Modifier.sought(name, colors).clickable(remember { MutableInteractionSource() }, indication = null) { if (!on) onChoose(night) }
                        .semantics { contentDescription = name + if (on) ", chosen" else "" },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    SmallPhone(night)
                    Spacer(Modifier.height(10.dp))
                    Text(name, color = colors.text, fontSize = 16.sp, lineHeight = 21.sp)
                    Spacer(Modifier.height(7.dp))
                    Box(
                        Modifier.size(22.dp).then(if (on) Modifier.background(colors.link, CircleShape) else Modifier.border(1.5.dp, colors.secondary, CircleShape)),
                        contentAlignment = Alignment.Center
                    ) { if (on) Icon(Signs.Check, null, Modifier.size(16.dp), Color.White) }
                }
            }
        }
    }
}

@Composable
private fun SmallPhone(night: Boolean) {
    val photo = LauncherState.wallpaper
    Box(Modifier.size(70.dp, 148.dp).clip(ContinuousShape(12.dp)).background(if (night) Color(0xFF1B2433) else Color(0xFF9DB8D6)), contentAlignment = Alignment.TopCenter) {
        if (photo != null) Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Canvas(Modifier.fillMaxSize()) {
            drawRect(if (night) Color.Black.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.10f))
            val glass = if (night) Color(0xFF1C1C1E).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.55f)
            val side = size.width * 0.07f
            for (row in 0..1) {
                val at = Offset(side, size.height * (0.46f + 0.135f * row))
                val card = Size(size.width - 2 * side, size.height * 0.115f)
                drawRoundRect(glass, at, card, CornerRadius(card.height * 0.38f))
                drawRoundRect(Color.White.copy(alpha = 0.22f), at, card, CornerRadius(card.height * 0.38f), Stroke(0.6f * density), blendMode = BlendMode.Plus)
            }
        }
        Text("9:41", color = Color.White, fontSize = 19.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 19.dp))
    }
}

/** What the look of the icons is called. */
internal fun iconLook(prefs: LauncherPreferencesState): String = when (prefs.iconStyle) {
    ICON_STYLE_DARK -> "Dark"
    ICON_STYLE_CLEAR -> "Clear"
    ICON_STYLE_TINTED -> "Tinted"
    else -> "Default"
}

/** Two panes, one over the other: clear ones, or [solid] ones. They stand at the two ends of the slider for Liquid Glass. */
@Composable
internal fun PaneSign(color: Color, solid: Boolean) {
    Canvas(Modifier.size(24.dp, 20.dp)) {
        val pane = Size(size.width * 0.70f, size.height * 0.66f)
        val round = CornerRadius(pane.height * 0.32f)
        val back = Offset(size.width * 0.02f, size.height * 0.04f)
        val front = Offset(size.width * 0.27f, size.height * 0.29f)
        if (solid) {
            drawRoundRect(color.copy(alpha = color.alpha * 0.45f), back, pane, round)
            drawRoundRect(color, front, pane, round)
        } else {
            val line = Stroke(1.5f * density)
            drawRoundRect(color, back, pane, round, line)
            drawRoundRect(color, front, pane, round, line)
        }
    }
}

// ---- The page under the glass ----

/** One of the pictures of the page in Liquid Glass, drawn here: full of colour, and with edges one can see bend. */
private enum class Vista { Dunes, Lake, Night }

@Composable
private fun Picture(view: Vista, modifier: Modifier) = Canvas(modifier) {
    fun hill(base: Float, high: Float, waves: Float, shift: Float, top: Color, foot: Color) {
        val line = androidx.compose.ui.graphics.Path()
        line.moveTo(0f, size.height)
        for (step in 0..48) {
            val x = step / 48f
            line.lineTo(x * size.width, size.height * (base - high * kotlin.math.sin(x * waves + shift)))
        }
        line.lineTo(size.width, size.height)
        line.close()
        drawPath(line, Brush.verticalGradient(listOf(top, foot), startY = size.height * (base - high), endY = size.height))
    }
    fun ball(x: Float, y: Float, r: Float, color: Color) = drawCircle(color, size.height * r, Offset(size.width * x, size.height * y))
    when (view) {
        Vista.Dunes -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF3FA9F5), Color(0xFFBFE6FF), Color(0xFFFFE3B8))))
            ball(0.74f, 0.27f, 0.11f, Color(0xFFFFF4C9))
            hill(0.58f, 0.10f, 5.2f, 0.4f, Color(0xFFF3A24B), Color(0xFFB45F22))
            hill(0.74f, 0.13f, 4.1f, 2.2f, Color(0xFFFFC56B), Color(0xFFC46A28))
            hill(0.95f, 0.13f, 3.3f, 4.6f, Color(0xFFE07B32), Color(0xFF7A3514))
        }
        Vista.Lake -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF1E6FD9), Color(0xFF8FD0FF), Color(0xFFE9F7FF)), endY = size.height * 0.56f))
            ball(0.20f, 0.20f, 0.07f, Color.White.copy(alpha = 0.9f))
            ball(0.28f, 0.22f, 0.09f, Color.White.copy(alpha = 0.9f))
            ball(0.37f, 0.23f, 0.06f, Color.White.copy(alpha = 0.9f))
            hill(0.52f, 0.17f, 6.3f, 1.0f, Color(0xFF2E8B57), Color(0xFF145A3A))
            drawRect(Brush.verticalGradient(listOf(Color(0xFF39B8E6), Color(0xFF0B4E94)), startY = size.height * 0.56f), Offset(0f, size.height * 0.56f))
            for (i in 0 until 9) drawRoundRect(
                Color.White.copy(alpha = 0.30f), Offset(size.width * (0.06f + 0.11f * ((i * 5) % 9)), size.height * (0.61f + 0.042f * i)), Size(size.width * 0.13f, 2f * density), CornerRadius(density)
            )
        }
        Vista.Night -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF2B1055), Color(0xFF7597DE), Color(0xFFFF7EB3))))
            ball(0.30f, 0.30f, 0.13f, Color(0xFFFFF1D6))
            for (i in 0 until 5) drawArc(
                listOf(Color(0xFFFF4D6D), Color(0xFFFF9F1C), Color(0xFFFFE45E), Color(0xFF2EC4B6), Color(0xFF5E60CE))[i], 180f, 180f, false,
                Offset(size.width * (0.34f + 0.022f * i), size.height * (0.30f + 0.05f * i)), Size(size.width * (0.62f - 0.044f * i), size.height * (1.3f - 0.10f * i)), style = Stroke(size.height * 0.052f)
            )
            hill(0.90f, 0.09f, 5.0f, 0.2f, Color(0xFF3A2C72), Color(0xFF120A33))
        }
    }
}

/** A page of pictures and words to scroll under the glass, as iOS 27 has one on this screen. The first picture is the owner's own. */
@Composable
internal fun GlassStory(colors: Palette, modifier: Modifier) {
    val photo = LauncherState.wallpaper
    Column(modifier) {
        if (photo != null) Image(photo, null, Modifier.fillMaxWidth().height(300.dp), contentScale = ContentScale.Crop) else Picture(Vista.Lake, Modifier.fillMaxWidth().height(300.dp))
        Column(Modifier.padding(horizontal = 16.dp)) {
            @Composable
            fun words(title: String, text: String, size: Int = 20) {
                Spacer(Modifier.height(18.dp))
                Text(title, color = colors.text, fontSize = size.sp, lineHeight = (size + 5).sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(text, color = colors.text, fontSize = 16.sp, lineHeight = 21.sp)
                Spacer(Modifier.height(14.dp))
            }
            val picture = Modifier.fillMaxWidth().height(172.dp).clip(ContinuousShape(18.dp))
            words("Look Through It", "Scroll this page and watch the two buttons. Glass takes on what lies beneath it, and never quite hides it.", 24)
            Picture(Vista.Dunes, picture)
            words("Over Something Bright", "Over warm, bright colors, clear glass nearly disappears. Move the slider toward Tinted, and the words on it stand out again.")
            Picture(Vista.Lake, picture)
            words("Over Something Busy", "Small shapes melt into soft color behind glass, so that nothing competes with what is written on it.")
            Picture(Vista.Night, picture)
            words("Over Something Dark", "In the dark, only the light along its upper and lower edges shows where glass begins.")
            Spacer(Modifier.height(64.dp))
        }
    }
}
