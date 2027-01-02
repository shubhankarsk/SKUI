package com.example.glasslauncher

import android.content.Context
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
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
fun Cover(media: Media?, corner: Dp, modifier: Modifier, bare: Boolean = false) {
    val shape = cut(corner)
    val art = media?.art
    if (art != null) {
        Image(art, "Album cover", modifier.clip(shape), contentScale = ContentScale.Crop)
    } else {
        Box(modifier.clip(shape).background(Color.White.copy(alpha = if (bare) 0.1f else 0.16f)), contentAlignment = Alignment.Center) {
            if (!bare) Icon(Signs.MusicNote, null, Modifier.fillMaxSize(0.55f), Color.White.copy(alpha = 0.8f))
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

/** How tall bar [index] of the six stands [seconds] into a song, from 0 to 1. The outer ones stay lower. */
fun barHeight(index: Int, seconds: Float): Float {
    val outer = abs(index - 2.5f) / 2.5f
    val slow = sin(2.0 * PI * (seconds * (0.9 + 0.23 * (index * 5 % 6)) + index * 0.37)).toFloat()
    val quick = sin(2.0 * PI * (seconds * (2.1 + 0.31 * (index * 7 % 6)) + index * 0.61)).toFloat()
    return ((0.62f + 0.24f * slow + 0.2f * quick) * (1f - 0.38f * outer * outer)).coerceIn(0.16f, 1f)
}

/** The six fine bars iOS shows while something plays. They sink to dots when it stops. */
@Composable
fun SoundBars(playing: Boolean, color: Color, modifier: Modifier) {
    var seconds by remember { mutableFloatStateOf(0f) }
    val power = LocalContext.current.getSystemService(PowerManager::class.java)
    val seen = rememberSeen()
    LaunchedEffect(playing, seen) {
        var last = 0L
        var frames = 0
        while (playing) {
            if (!seen()) last = 0L
            seen.awaited()
            // Twenty-five times a second looks smooth at this size. It waits here while nobody can see it. While the phone saves power the bars stand still.
            if (frames++ % 120 == 0) while (power?.isPowerSaveMode == true) {
                last = 0L
                delay(5000L)
            }
            delay(32L)
            withFrameNanos { now ->
                if (last != 0L) seconds = (seconds + ((now - last) / 1e9f).coerceAtMost(0.1f)) % 600f
                last = now
            }
        }
    }
    val awake = animateFloatAsState(if (playing) 1f else 0f, tween(260), label = "bars")
    Canvas(modifier) {
        val count = 6
        // As wide as the gaps between them, and a little more.
        val wide = size.width / (count + (count - 1) * 0.86f)
        repeat(count) { index ->
            val tall = wide * 1.1f + (size.height * barHeight(index, seconds) - wide * 1.1f).coerceAtLeast(0f) * awake.value
            drawRoundRect(
                color, Offset(index * wide * 1.86f, (size.height - tall) / 2f), Size(wide, tall), CornerRadius(wide / 2f)
            )
        }
    }
}

/** Where the song is, which follows the real player and can be dragged. */
@Composable
fun Scrubber(media: Media, active: Boolean = true, inline: Boolean = false) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var held by remember { mutableStateOf<Float?>(null) }
    val latest by rememberUpdatedState(media)
    val seen = rememberSeen()
    LaunchedEffect(media.playing, media.measuredAt, active, seen) {
        now = SystemClock.elapsedRealtime()
        while (media.playing && active) {
            seen.awaited()
            delay(500L)
            withFrameNanos { }
            now = SystemClock.elapsedRealtime()
        }
    }
    val place = media.positionAt(now)
    val part = held ?: if (media.length > 0L) place / media.length.toFloat() else 0f
    val seconds = if (held != null) (part * media.length).toLong() else place
    val swell = animateFloatAsState(if (held != null) 11f else if (inline) 6.7f else 6f, iosFloat(0.28f, 0.8f), label = "line")
    val line = @Composable { room: Modifier ->
        Canvas(
            room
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
            val tall = swell.value.dp.toPx()
            val top = (size.height - tall) / 2f
            val round = CornerRadius(tall / 2f)
            // In the island what has played is only a lighter grey, until a finger takes hold of it.
            val ink = if (inline && held == null) 0.66f else 1f
            drawRoundRect(Color.White.copy(alpha = if (inline) 0.17f else 0.28f), Offset(0f, top), Size(size.width, tall), round)
            clipPath(Path().apply { addRoundRect(RoundRect(0f, top, size.width, top + tall, round)) }) {
                drawRect(Color.White.copy(alpha = ink), Offset(0f, top), Size(size.width * part.coerceIn(0f, 1f), tall))
            }
        }
    }
    if (inline) {
        // As in the island: the times stand at either end of the line.
        val digits = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (media.length > 0L) Text(clock(seconds), color = Dim, fontSize = ptText(11.4f), maxLines = 1, style = digits)
            line(Modifier.weight(1f).padding(horizontal = pt(8f)))
            if (media.length > 0L) Text("-" + clock(media.length - seconds), color = Dim, fontSize = ptText(11.4f), maxLines = 1, style = digits)
        }
        return
    }
    Column {
        line(Modifier.fillMaxWidth())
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
            maxLines = if (media == null) 2 else 1, overflow = TextOverflow.Ellipsis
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
    // With nothing to play the place of the cover stays empty.
    val idle = media == null && !playing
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
                Cover(media, 9.dp, Modifier.size(42.dp), bare = idle)
                Spacer(Modifier.width(8.dp))
                SongName(media, playing, 13, Modifier.weight(1f))
                PlayButton(audio, playing, 26.dp)
            }

            rows == 1 -> Row(
                Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Cover(media, 10.dp, Modifier.size(48.dp), bare = idle)
                Spacer(Modifier.width(12.dp))
                SongName(media, playing, 15, Modifier.weight(1f))
                Box(Modifier.width(132.dp)) { MediaControls(audio, playing, 28.dp, dull = idle) }
            }

            columns == 2 -> Column(
                Modifier.fillMaxSize().padding(pt(13.5f)), verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Cover(media, pt(10f), Modifier.size(pt(53.5f)), bare = idle)
                    OutputButton(pt(40.5f))
                }
                SongName(media, playing, 15)
                // They stand lower than their own room to be touched would let them.
                MediaControls(audio, playing, pt(32.5f), Arrangement.SpaceBetween, Modifier.fillMaxWidth().height(pt(25f)).requiredHeight(pt(42f)), dull = idle)
            }

            else -> Column(
                Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(media, 12.dp, Modifier.size(56.dp), bare = idle)
                    Spacer(Modifier.width(12.dp))
                    SongName(media, playing, 16, Modifier.weight(1f))
                    OutputButton(pt(40.5f))
                }
                if (media != null) Scrubber(media, visible)
                MediaControls(audio, playing, 32.dp, dull = idle)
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
            IosSlider(volume, "Volume", onChange = onVolume)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Open ${media.appName.ifEmpty { "App" }}",
                    color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.18f))
                        .clickable(onClick = onOpenApp).padding(horizontal = 16.dp, vertical = 9.dp)
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    OutputMark(Modifier.clip(CircleShape).clickable { context.chooseOutput() }.padding(8.dp), 26.dp, Color.White)
                }
            }
        }
    }
}

/** The player card on the lock screen and in Notification Center. */
@Composable
fun SongCard(media: Media, audio: AudioManager, active: Boolean, onCover: (() -> Unit)? = null) {
    // The same glass and corners as the notifications below it.
    Box(Modifier.fillMaxWidth().glass(pt(Ios.CARD_CORNER), gel = false, frost = true, cast = 2.dp)) {
        Box(Modifier.matchParentSize().cardFilm(glassLight()))
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(media, 12.dp, Modifier.size(58.dp).then(if (onCover != null && media.art != null) Modifier.clip(cut(12.dp)).clickable(onClickLabel = "Fill the screen", onClick = onCover) else Modifier))
                Spacer(Modifier.width(12.dp))
                SongName(media, media.playing, 16, Modifier.weight(1f))
                // At rest they were six dots that looked like a part of the title.
                if (media.playing) SoundBars(active, Color.White.copy(alpha = 0.85f), Modifier.padding(start = 10.dp).width(22.dp).height(20.dp))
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
    ) { Icon(PanelSigns.output, "Choose speaker or earbuds", Modifier.size(size), Color.White) }
}

/** The same without a button around it, as the open island has it. */
@Composable
internal fun OutputSign(size: Dp) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
    val context = LocalContext.current
    OutputMark(Modifier.clip(CircleShape).clickable { context.chooseOutput() }.padding(pt(5f)), size, Color.White.copy(alpha = 0.6f))
}

/** The sign by itself, as large as [size]. It is drawn for a round about twice as large. */
@Composable
private fun OutputMark(modifier: Modifier, size: Dp, color: Color) = Box(modifier.size(size), contentAlignment = Alignment.Center) {
    Icon(PanelSigns.output, "Choose speaker or earbuds", Modifier.requiredSize(size * 1.95f), color)
}

/** Android's own speaker and earbud picker. */
internal fun Context.chooseOutput() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        runCatching { MediaRouter2.getInstance(this).showSystemOutputSwitcher() }
    }
}

/**
 * The cover of what plays over the whole lock screen, as wide as that, with its own colours above and below it. It comes and goes with a tap on the small one and stays away while
 * nothing plays.
 */
@Composable
internal fun LargeCover(media: Media?, modifier: Modifier = Modifier) {
    val art = media?.art
    val there = remember { Animatable(0f) }
    LaunchedEffect(LockScreen.largeCover && art != null) { there.animateTo(if (LockScreen.largeCover && art != null) 1f else 0f, iosSpring(0.42f, 1f)) }
    // It is drawn until it has gone.
    var last by remember { mutableStateOf(media) }
    LaunchedEffect(media) { if (art != null) last = media }
    val shown by remember { derivedStateOf { there.value > 0.002f } }
    val song = (if (art != null) media else last)?.takeIf { shown } ?: return
    val picture = song.art ?: return
    Box(modifier.fillMaxSize().graphicsLayer { alpha = there.value.coerceIn(0f, 1f) }.background(Color.Black)) {
        song.haze?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
        Image(
            picture, "Album cover, large", contentScale = ContentScale.Crop,
            modifier = Modifier.align(BiasAlignment(0f, -0.12f)).fillMaxWidth().aspectRatio(1f).graphicsLayer {
                val size = 0.9f + 0.1f * there.value
                scaleX = size
                scaleY = size
                compositingStrategy = CompositingStrategy.Offscreen
            }.drawWithContent {
                drawContent()
                // Its upper and lower edges melt into its own colours.
                drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.14f to Color.Black, 0.80f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            }
        )
    }
}
