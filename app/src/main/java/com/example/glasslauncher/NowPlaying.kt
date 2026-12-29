package com.example.glasslauncher

import android.content.Context
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay

private val Dim = Color.White.copy(alpha = 0.65f)

/** Minutes and seconds, with hours only when they are needed. */
fun clock(millis: Long): String {
    val seconds = millis / 1000L
    val tail = (seconds % 60L).toString().padStart(2, '0')
    return if (seconds < 3600L) "${seconds / 60L}:$tail" else "${seconds / 3600L}:${(seconds / 60L % 60L).toString().padStart(2, '0')}:$tail"
}

/** The album cover, or a music note until there is one. */
@Composable
fun Cover(media: Media?, corner: Dp, modifier: Modifier) {
    val shape = ContinuousShape(corner)
    val art = media?.art
    if (art != null) {
        Image(art, "Album cover", modifier.clip(shape), contentScale = ContentScale.Crop)
    } else {
        Box(modifier.clip(shape).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, Modifier.fillMaxSize(0.55f), Color.White.copy(alpha = 0.8f))
        }
    }
}

/** The song's own colours behind its controls, darkened enough to read white text on. */
@Composable
fun Haze(media: Media?, modifier: Modifier = Modifier) {
    val haze = media?.haze
    Box(modifier) {
        if (haze != null) Image(haze, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.85f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (haze != null) 0.34f else 0.26f)))
    }
}

/** Bars that dance while music plays and rest when it stops. */
@Composable
fun SoundBars(playing: Boolean, color: Color, modifier: Modifier) {
    // A few steps a second is enough, and lets the screen rest in between.
    var beat by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        while (playing) {
            delay(70L)
            // Waits here while the screen is off or another app is in front.
            withFrameNanos { }
            beat = (beat + 0.05f) % 1f
        }
    }
    Canvas(modifier) {
        val count = 5
        val wide = size.width / (count * 2 - 1)
        repeat(count) { index ->
            val turn = 2.0 * PI * (beat * (index % 3 + 1) + index * 0.23)
            val tall = if (!playing) wide * 1.2f else size.height * (0.55f + 0.4f * sin(turn).toFloat())
            drawRoundRect(
                color,
                topLeft = Offset(index * wide * 2f, (size.height - tall) / 2f),
                size = Size(wide, tall),
                cornerRadius = CornerRadius(wide / 2f)
            )
        }
    }
}

/** Where the song is, which follows the real player and can be dragged. */
@Composable
fun Scrubber(media: Media, active: Boolean = true) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var held by remember { mutableStateOf<Float?>(null) }
    val latest by rememberUpdatedState(media)
    LaunchedEffect(media.playing, media.measuredAt, active) {
        now = SystemClock.elapsedRealtime()
        while (media.playing && active) {
            delay(500L)
            withFrameNanos { }
            now = SystemClock.elapsedRealtime()
        }
    }
    val place = media.positionAt(now)
    val part = held ?: if (media.length > 0L) place / media.length.toFloat() else 0f
    val seconds = if (held != null) (part * media.length).toLong() else place
    Column {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                .semantics { contentDescription = "Song position" }
                .pointerInput(media.canSeek) {
                    if (!media.canSeek) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val start = latest.positionAt(SystemClock.elapsedRealtime()) / latest.length.coerceAtLeast(1L).toFloat()
                        var at = start
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val pulled = change.position.x - down.position.x
                            if (held != null || abs(pulled) > viewConfiguration.touchSlop) {
                                at = (start + pulled / size.width).coerceIn(0f, 1f)
                                held = at
                            }
                            change.consume()
                            if (!change.pressed) break
                        }
                        if (held != null) PhoneFeed.seek((at * latest.length).toLong())
                        held = null
                    }
                }
        ) {
            val tall = (if (held != null) 11.dp else 6.dp).toPx()
            val top = (size.height - tall) / 2f
            val round = CornerRadius(tall / 2f)
            drawRoundRect(Color.White.copy(alpha = 0.28f), Offset(0f, top), Size(size.width, tall), round)
            drawRoundRect(Color.White, Offset(0f, top), Size(maxOf(tall, size.width * part.coerceIn(0f, 1f)), tall), round)
        }
        if (media.length > 0L) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(clock(seconds), color = Dim, fontSize = 12.sp)
                Text("-" + clock(media.length - seconds), color = Dim, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun SongName(media: Media?, playing: Boolean, size: Int, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            media?.title ?: if (playing) "Now Playing" else "Not Playing",
            color = Color.White, fontSize = size.sp, lineHeight = (size + 3).sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        val under = media?.artist ?: if (playing && !PhoneFeed.connected) "Tap for song details" else ""
        if (under.isNotEmpty()) {
            Text(
                under, color = Dim, fontSize = (size - 2).sp, lineHeight = (size + 1).sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** The Control Center tile. It fits itself to 2x1, 2x2, 4x1 and 4x2 cells; tap or hold to open the player. */
@Composable
fun MediaTile(columns: Int, rows: Int, audio: AudioManager, playing: Boolean, visible: Boolean, onOpen: () -> Unit) {
    val media = PhoneFeed.media
    val latestOpen by rememberUpdatedState(onOpen)
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(onLongPress = { latestOpen() }, onTap = { latestOpen() })
        }
    ) {
        when {
            rows == 1 && columns == 2 -> Row(
                Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Cover(media, 9.dp, Modifier.size(42.dp))
                Spacer(Modifier.width(8.dp))
                SongName(media, playing, 13, Modifier.weight(1f))
                PlayButton(audio, playing, 26.dp)
            }

            rows == 1 -> Row(
                Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Cover(media, 10.dp, Modifier.size(48.dp))
                Spacer(Modifier.width(12.dp))
                SongName(media, playing, 15, Modifier.weight(1f))
                Box(Modifier.width(132.dp)) { MediaControls(audio, playing, 28.dp) }
            }

            columns == 2 -> Column(
                Modifier.fillMaxSize().padding(pt(13.5f)), verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Cover(media, pt(10f), Modifier.size(pt(53.5f)))
                    OutputButton(pt(40.5f))
                }
                SongName(media, playing, 15)
                MediaControls(audio, playing, pt(25f), Arrangement.SpaceBetween)
            }

            else -> Column(
                Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(media, 12.dp, Modifier.size(56.dp))
                    Spacer(Modifier.width(12.dp))
                    SongName(media, playing, 16, Modifier.weight(1f))
                    OutputButton(pt(40.5f))
                }
                if (media != null) Scrubber(media, visible)
                MediaControls(audio, playing, 32.dp)
            }
        }
    }
}

/** The full player that the tile grows into. */
@Composable
fun FullPlayer(media: Media, audio: AudioManager, volume: Float, onVolume: (Float) -> Unit, onOpenApp: () -> Unit) {
    val context = LocalContext.current
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(42.dp)).background(Color(0xFF17171A))) {
        Haze(media, Modifier.matchParentSize())
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Cover(media, 24.dp, Modifier.fillMaxWidth().aspectRatio(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SongName(media, media.playing, 20, Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                SoundBars(media.playing, Color.White.copy(alpha = 0.85f), Modifier.width(24.dp).height(20.dp))
            }
            Scrubber(media)
            MediaControls(audio, media.playing, 44.dp)
            IosSlider(volume, "Volume", onVolume)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Open ${media.appName.ifEmpty { "App" }}",
                    color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.18f))
                        .clickable(onClick = onOpenApp).padding(horizontal = 16.dp, vertical = 9.dp)
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    Icon(
                        Icons.Rounded.Speaker, "Choose speaker or earbuds",
                        Modifier.clip(CircleShape).clickable { context.chooseOutput() }.padding(8.dp).size(26.dp), Color.White
                    )
                }
            }
        }
    }
}

/** The player card on the lock screen and in Notification Center. */
@Composable
fun SongCard(media: Media, audio: AudioManager, active: Boolean) {
    // The same glass and corners as the notifications below it.
    Box(Modifier.fillMaxWidth().glass(pt(Ios.CARD_CORNER), gel = false)) {
        Box(Modifier.matchParentSize().cardFilm())
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(media, 12.dp, Modifier.size(58.dp))
                Spacer(Modifier.width(12.dp))
                SongName(media, media.playing, 16, Modifier.weight(1f))
                SoundBars(media.playing && active, Color.White.copy(alpha = 0.85f), Modifier.width(22.dp).height(20.dp))
            }
            Scrubber(media, active)
            MediaControls(audio, media.playing, 36.dp)
        }
    }
}

/** Where iOS has AirPlay. */
@Composable
private fun OutputButton(size: Dp) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
    val context = LocalContext.current
    Box(
        Modifier.size(size).clip(CircleShape).background(Ios.moduleButton).clickable { context.chooseOutput() },
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Rounded.Speaker, "Choose speaker or earbuds", Modifier.size(size * 0.5f), Color.White) }
}

/** Android's own speaker and earbud picker. */
private fun Context.chooseOutput() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        runCatching { MediaRouter2.getInstance(this).showSystemOutputSwitcher() }
    }
}
