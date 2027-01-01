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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The places whose glass can be looked at here. */
internal val glassPlaces = listOf("Page", "Home", "Widgets", "Library", "Panel")

/** A piece of one of [glassPlaces] with its glass on it, so that whoever moves a slider sees at once what it does there. */
@Composable
internal fun GlassPreview(place: Int = 0) {
    val room = remember { GlassRoom() }
    val state = LauncherState
    val photo = remember(state.backdrop, state.soft, state.frosted, state.prefs.wallpaperDim) {
        GlassPhoto(state.backdrop, state.frosted, state.light, room, dim = state.prefs.wallpaperDim, soft = state.soft)
    }
    if (place == 0) return StoryPreview(photo, room)
    Box(Modifier.fillMaxWidth().height(PREVIEW).clip(ContinuousShape(28.dp)).onGloballyPositioned { room.at = it }) {
        state.wallpaper?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Box(Modifier.fillMaxSize().background(Color(0xFF3A5A78)))
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = state.prefs.wallpaperDim.coerceIn(0f, 0.9f))))
        when (place) {
            1 -> CompositionLocalProvider(LocalGlassPhoto provides photo) { HomeGlass() }
            2 -> CompositionLocalProvider(LocalGlassPhoto provides photo) { WidgetGlass() }
            3 -> {
                val soft = remember(state.frosted) { state.frosted?.asImageBitmap() }
                if (soft != null) Image(soft, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (soft == null) 0.45f else frostDim())))
                // The photo is shown as dark as it is in the App Library, where Home's own dimming lies under its own.
                val shaded = remember(photo, state.light) { GlassPhoto(photo.backdrop, photo.frosted, photo.light, room, dim = 1f - (1f - photo.dim) * (1f - frostDim()), soft = photo.soft) }
                CompositionLocalProvider(LocalGlassPhoto provides shaded, LocalGlassOnFrost provides true) { LibraryGlass() }
            }
            else -> {
                val mist = remember { Mist().apply { whole = true } }
                state.wallpaper?.let { AppFog(it, mist, { 1f }, { 1f }) }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = Ios.panelDim)))
                CompositionLocalProvider(LocalGlassPhoto provides photo, LocalGlassModule provides true, LocalMist provides mist) { PanelGlass() }
            }
        }
    }
}

private val PREVIEW = 290.dp

/** A page that scrolls under two buttons of glass, which see everything on it move. */
@Composable
private fun StoryPreview(photo: GlassPhoto, room: GlassRoom) {
    val colors = Palette(isSystemInDarkTheme())
    val live = rememberGraphicsLayer()
    Box(Modifier.fillMaxWidth().height(PREVIEW).clip(ContinuousShape(28.dp)).onGloballyPositioned { room.at = it }) {
        Box(
            Modifier.fillMaxSize().drawWithContent {
                live.record { this@drawWithContent.drawContent() }
                drawLayer(live)
            }.background(colors.group)
        ) { GlassStory(colors, Modifier.fillMaxWidth().verticalScroll(rememberScrollState(), flingBehavior = iosFling())) }
        CompositionLocalProvider(LocalGlassPhoto provides photo, LocalGlassSource provides live) {
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).glass(22.dp, haze = 5.dp), contentAlignment = Alignment.Center) { Icon(Signs.FilterList, null, Modifier.size(24.dp), Color.White) }
                Row(Modifier.weight(1f).height(44.dp).glass(22.dp, haze = 5.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Signs.Search, null, Modifier.size(21.dp), Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Search", color = Color.White, fontSize = 17.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun HomeGlass() {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.fillMaxWidth().glass(pt(Ios.CARD_CORNER), gel = false, frost = true).cardFilm(glassLight()).padding(13.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(38.dp).clip(ContinuousShape(9.dp)).background(Color(0xFF5E5CE6)), contentAlignment = Alignment.Center) {
                Icon(Signs.BlurOn, null, Modifier.size(24.dp), Color.White)
            }
            Spacer(Modifier.width(11.dp))
            Column {
                Text("Liquid Glass", color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("Notifications and menus", color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.glass(17.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Signs.Search, null, Modifier.size(15.dp), Color.White)
            Spacer(Modifier.width(4.dp))
            Text("Search", color = Color.White, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth().glass(32.dp).padding(9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Round(Signs.FlashlightOn)
            Round(Signs.PhotoCamera)
        }
    }
}

/** Two of SKUI's own widgets, as they are on Home. */
@Composable
private fun WidgetGlass() {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        listOf(OwnWidget.Weather, OwnWidget.Battery).forEach { Box(Modifier.size(158.dp)) { OwnCard(it.entry(2 to 2), enabled = false) } }
    }
}

/** Two cards of the App Library, with what is opened most. */
@Composable
private fun LibraryGlass() {
    val apps = LauncherState.everyApp
    Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        repeat(2) { card ->
            Column(
                Modifier.size(150.dp).glass(pt(Ios.LIBRARY_CORNER), gel = false).padding(13.dp), verticalArrangement = Arrangement.SpaceBetween
            ) {
                repeat(2) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        repeat(2) { at -> apps.getOrNull(card * 4 + row * 2 + at)?.let { AppArt(it, 56.dp) } ?: Spacer(Modifier.size(56.dp)) }
                    }
                }
            }
        }
    }
}

/** A few controls of the Quick Panel. */
@Composable
private fun PanelGlass() {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        listOf(listOf(Signs.Wifi, Signs.AirplanemodeActive), listOf(Signs.FlashlightOn, Signs.PhotoCamera)).forEachIndexed { row, signs ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                signs.forEach { sign -> Box(Modifier.size(64.dp).glass(32.dp), contentAlignment = Alignment.Center) { Icon(sign, null, Modifier.size(28.dp), Color.White) } }
                Row(Modifier.width(142.dp).height(64.dp).glass(32.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (row == 0) Signs.BlurOn else Signs.Search, null, Modifier.size(24.dp), Color.White)
                    Spacer(Modifier.width(10.dp))
                    Text(if (row == 0) "Glass" else "Search", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Round(sign: ImageVector) {
    Box(Modifier.size(46.dp).glass(23.dp), contentAlignment = Alignment.Center) { Icon(sign, null, Modifier.size(22.dp), Color.White) }
}
