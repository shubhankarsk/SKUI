package com.example.glasslauncher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A piece of Home with one of each kind of glass on it, so that whoever moves a slider sees at once what it does to all of them. */
@Composable
internal fun GlassPreview() {
    val room = remember { GlassRoom() }
    val state = LauncherState
    val photo = remember(state.backdrop, state.soft, state.frosted, state.prefs.wallpaperDim) {
        GlassPhoto(state.backdrop, state.frosted, state.light, room, dim = state.prefs.wallpaperDim, soft = state.soft)
    }
    Box(Modifier.fillMaxWidth().height(224.dp).clip(RoundedCornerShape(20.dp)).onGloballyPositioned { room.at = it }) {
        state.wallpaper?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Box(Modifier.fillMaxSize().background(Color(0xFF3A5A78)))
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = state.prefs.wallpaperDim.coerceIn(0f, 0.9f))))
        CompositionLocalProvider(LocalGlassPhoto provides photo) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    Modifier.fillMaxWidth().glass(pt(Ios.CARD_CORNER), gel = false, frost = true).cardFilm(glassLight()).padding(13.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(38.dp).clip(ContinuousShape(9.dp)).background(Color(0xFF5E5CE6)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.BlurOn, null, Modifier.size(24.dp), Color.White)
                    }
                    Spacer(Modifier.width(11.dp))
                    Column {
                        Text("Liquid Glass", color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text("Notifications, menus and widgets", color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(Modifier.glass(17.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(15.dp), Color.White)
                    Spacer(Modifier.width(4.dp))
                    Text("Search", color = Color.White, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                }
                Row(Modifier.fillMaxWidth().glass(32.dp).padding(9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Round(Icons.Rounded.FlashlightOn)
                    Round(Icons.Rounded.PhotoCamera)
                }
            }
        }
    }
}

@Composable
private fun Round(sign: ImageVector) {
    Box(Modifier.size(46.dp).glass(23.dp), contentAlignment = Alignment.Center) { Icon(sign, null, Modifier.size(22.dp), Color.White) }
}
