package com.example.glasslauncher

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Home as it will look: its picture, and on it the icons of its first page where they stand. */
@Composable
internal fun HomePreview(picture: ImageBitmap?) {
    Box(Modifier.fillMaxSize().background(Color(0xFF1B2433))) {
        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        val saved = LauncherState.store.layoutJson
        HomeIcons(remember(saved) { saved?.let { runCatching { HomeLayout.fromJson(it) }.getOrNull() } })
    }
}

/** What stands on the first page of Home and in the Dock, without names. Where nothing is known of it yet there are blank places. */
@Composable
internal fun HomeIcons(layout: HomeLayout?) {
    val page = remember(layout) { layout?.let { packHome(it.home).firstOrNull() }.orEmpty() }
    val apps = LauncherState.everyApp
    val byKey = remember(apps) { apps.associateBy { it.key } }
    val filter = coverFilter()
    Canvas(Modifier.fillMaxSize()) {
        val unit = size.width / Ios.SCREEN
        val side = Ios.ICON * unit
        val step = (size.width - 2 * 24f * unit - side) / 3f
        val round = CornerRadius(side * 0.26f)
        fun place(entry: Entry, at: Offset) {
            fun icon(key: String, seat: Offset, wide: Float) {
                val app = byKey[key]
                if (app == null) drawRoundRect(Color.White.copy(alpha = 0.3f), seat, Size(wide, wide), CornerRadius(wide * 0.26f))
                else drawImage(app.icon, dstOffset = IntOffset(seat.x.roundToInt(), seat.y.roundToInt()), dstSize = IntSize(wide.roundToInt(), wide.roundToInt()), colorFilter = filter)
            }
            when (entry) {
                is Entry.App -> icon(entry.key, at, side)
                is Entry.Folder -> {
                    drawRoundRect(Color.White.copy(alpha = 0.32f), at, Size(side, side), round)
                    entry.keys.take(4).forEachIndexed { index, key -> icon(key, at + Offset((0.13f + index % 2 * 0.4f) * side, (0.13f + index / 2 * 0.4f) * side), side * 0.34f) }
                }
                is Entry.Widget -> drawRoundRect(
                    Color(0xFF1C1C1E).copy(alpha = 0.62f), at, Size(side + (entry.w - 1) * step, side + (entry.h - 1) * 100f * unit), CornerRadius(22f * unit)
                )
                is Entry.Break, is Entry.Gap -> Unit
            }
        }
        if (layout == null) for (row in 0 until 6) for (column in 0 until 4) drawRoundRect(Color.White.copy(alpha = 0.3f), Offset(24f * unit + column * step, (92f + row * 100f) * unit), Size(side, side), round)
        page.forEach { spot -> place(spot.entry, Offset(24f * unit + spot.x * step, (92f + spot.y * 100f) * unit)) }
        val dock = Size(size.width - 24f * unit, 96f * unit)
        val top = size.height - dock.height - 14f * unit
        drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(12f * unit, top), dock, CornerRadius(36f * unit))
        val low = layout?.dock?.take(4)
        if (low == null) for (column in 0 until 4) drawRoundRect(Color.White.copy(alpha = 0.4f), Offset(27f * unit + column * (step - 2f * unit), top + 16f * unit), Size(side, side), round)
        low?.forEachIndexed { index, entry -> place(entry, Offset(size.width / 2f + (index - low.size / 2f) * (step - 2f * unit) + (step - 2f * unit - side) / 2f, top + 16f * unit)) }
    }
}

/** The part of [photo] that a design cuts out of it, over the whole room. */
private fun DrawScope.cut(photo: ImageBitmap, zoom: Float, x: Float, y: Float) {
    val part = cropOf(photo.width, photo.height, size.width.toInt(), size.height.toInt(), zoom, x, y)
    drawImage(
        photo, IntOffset(part[0].toInt(), part[1].toInt()), IntSize(part[2].toInt().coerceAtLeast(1), part[3].toInt().coerceAtLeast(1)), dstSize = IntSize(size.width.toInt(), size.height.toInt())
    )
}

/**
 * What goes behind the icons with a lock screen: the same picture, the same out of focus, a color, or a photo of its own. A photo is moved with one finger and
 * made larger with two, right where it will stand, with the icons on it. That cut is Home's own, and the lock screen keeps its.
 */
@Composable
internal fun HomeEditor(start: LockDesign, onPick: (Boolean, (List<String>) -> Unit) -> Unit, onCancel: () -> Unit, onDone: (LockDesign) -> Unit) {
    val scope = rememberCoroutineScope()
    // Until Home has a cut of its own it goes on from that of the lock screen.
    var draft by remember { mutableStateOf(if (start.homeCrop || start.home == HomeSide.Photo) start else start.copy(homeZoom = start.zoom, homeX = start.panX, homeY = start.panY)) }
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, iosFloat(0.34f, 1f)) }
    BackHandler { onCancel() }
    fun pick() = onPick(false) { names -> draft = draft.copy(home = HomeSide.Photo, homePhoto = names.first(), homeCrop = true, homeZoom = 1f, homeX = 0.5f, homeY = 0.5f) }

    val name = draft.homeName
    val style = if (draft.home == HomeSide.Photo) 0 else draft.style
    val whole by produceState<Bitmap?>(null, name, style, draft.hue) {
        value = null
        value = if (name == null) null else withContext(Dispatchers.Default) { runCatching { LockDesigns.styled(draft.copy(style = style), name, 720) }.getOrNull() }
    }
    val latestWhole by rememberUpdatedState(whole)

    // While a finger is on it, it is drawn from the whole photo. The final one is made once it has been let go.
    var touching by remember { mutableStateOf(false) }
    var made by remember { mutableStateOf<Pair<String, ImageBitmap>?>(null) }
    val key = LockDesigns.homeKey(draft)
    LaunchedEffect(key, touching) {
        if (touching || made?.first == key) return@LaunchedEffect
        delay(if (made == null) 0L else 90L)
        val asked = draft
        withContext(Dispatchers.Default) { runCatching { LockDesigns.homePicture(asked, LockDesigns.wide)?.asImageBitmap() }.getOrNull() }?.let { made = key to it }
    }

    /** Takes what a pinch has made of the photo. */
    fun take(times: Float, movedX: Float, movedY: Float, wide: Float, high: Float) {
        val photo = latestWhole ?: return
        val now = draft
        val next = pinched(LockDesign(0L, zoom = now.homeZoom, panX = now.homeX, panY = now.homeY), times, movedX, movedY, wide, high, photo.width, photo.height)
        draft = now.copy(homeCrop = true, homeZoom = next.zoom, homeX = next.panX, homeY = next.panY)
    }
    val zoomer = remember { Animatable(1f) }

    Box(
        Modifier.fillMaxSize().graphicsLayer {
            alpha = rise.value
            scaleX = 0.94f + 0.06f * rise.value
            scaleY = scaleX
        }.background(Color.Black)
    ) {
        Box(
            Modifier.fillMaxSize().semantics { contentDescription = "Home Screen photo. Pinch to crop, drag to move" }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { spot ->
                        val photo = latestWhole ?: return@detectTapGestures
                        val from = draft.homeZoom
                        val to = if (from > 1.05f) 1f else 2f
                        val room = Size(size.width.toFloat(), size.height.toFloat())
                        if (photo.width < 2) return@detectTapGestures
                        scope.launch {
                            touching = true
                            try {
                                zoomer.snapTo(from)
                                // What was tapped stays under the finger as far as the photo reaches.
                                val fix = spot - Offset(room.width / 2f, room.height / 2f)
                                zoomer.animateTo(to, iosFloat(0.34f, 1f)) {
                                    val times = value / draft.homeZoom
                                    take(times, fix.x * (1f - times), fix.y * (1f - times), room.width, room.height)
                                }
                            } finally {
                                touching = false
                            }
                        }
                    })
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var apart = 0f
                        var middle = Offset.Zero
                        var moved = Offset.Zero
                        var on = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val fingers = event.changes.filter { it.pressed }
                                if (fingers.isEmpty()) break
                                if (latestWhole == null) continue
                                val wide = this.size.width.toFloat()
                                val high = this.size.height.toFloat()
                                if (fingers.size >= 2) {
                                    val (a, b) = fingers
                                    val far = hypot(a.position.x - b.position.x, a.position.y - b.position.y).coerceAtLeast(1f)
                                    val centre = (a.position + b.position) / 2f
                                    if (apart > 0f) {
                                        // What lies between the fingers stays there while they spread.
                                        val fix = centre - Offset(wide / 2f, high / 2f)
                                        val times = (draft.homeZoom * far / apart).coerceIn(1f, 5f) / draft.homeZoom
                                        val way = centre - middle
                                        take(times, way.x + fix.x * (1f - times), way.y + fix.y * (1f - times), wide, high)
                                    }
                                    apart = far
                                    middle = centre
                                    on = true
                                    touching = true
                                    event.changes.forEach { it.consume() }
                                } else {
                                    apart = 0f
                                    val way = fingers.first().positionChange()
                                    moved += way
                                    if (!on && moved.getDistance() > viewConfiguration.touchSlop) {
                                        on = true
                                        touching = true
                                    }
                                    if (on) {
                                        take(1f, way.x, way.y, wide, high)
                                        fingers.first().consume()
                                    }
                                }
                            }
                        } finally {
                            if (on) touching = false
                        }
                    }
                }
        ) {
            val done = made?.takeIf { it.first == key && !touching }?.second
            val photo = whole
            when {
                done != null -> Image(done, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                photo != null && name != null -> {
                    val image = remember(photo) { photo.asImageBitmap() }
                    val soft = if (draft.home == HomeSide.Blur) (4f + 26f * draft.homeSoft) else 0f
                    Canvas(Modifier.fillMaxSize().graphicsLayer {
                        renderEffect = if (soft > 0f) BlurEffect(soft.dp.toPx(), soft.dp.toPx(), TileMode.Clamp) else null
                    }) { cut(image, draft.homeZoom, draft.homeX, draft.homeY) }
                }
                else -> made?.let { Image(it.second, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            // The icons give way a little, so that the photo can be judged.
            val icons = animateFloatAsState(if (touching) 0.45f else 1f, label = "icons")
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = icons.value }) {
                val saved = LauncherState.store.layoutJson
                HomeIcons(remember(saved) { saved?.let { runCatching { HomeLayout.fromJson(it) }.getOrNull() } })
            }
        }
        val away = animateFloatAsState(if (touching) 1f else 0f, iosFloat(0.34f, 0.95f), label = "tools")
        Row(
            Modifier.align(Alignment.TopCenter).graphicsLayer { alpha = 1f - away.value }.fillMaxWidth().padding(horizontal = pt(18f)).padding(top = editorTop()),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TopButton("Cancel", false, onCancel)
            TopButton("Done", true) { onDone(draft) }
        }
        val behind = made?.second
        val soft by produceState<Bitmap?>(null, behind) {
            value = behind?.let { all ->
                withContext(Dispatchers.Default) {
                    runCatching { blurred(Bitmap.createScaledBitmap(all.asAndroidBitmap(), SOFT_WIDE, (SOFT_WIDE * all.height / all.width).coerceAtLeast(1), true), softFor(LauncherState.prefs.glassBlur)) }.getOrNull()
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).graphicsLayer {
                translationY = size.height * away.value
                alpha = 1f - away.value * 0.5f
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (name != null) {
                Text(
                    "Pinch to Crop", color = Color.White, fontSize = ptText(13f), lineHeight = ptText(16f), fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = pt(10f)).clip(CircleShape).background(Color.Black.copy(alpha = 0.36f)).padding(horizontal = pt(12f), vertical = pt(5f))
                )
            }
            CompositionLocalProvider(LocalGlassPhoto provides remember(soft) { GlassPhoto(soft, soft, 0.4f) }) {
                SheetCard("Home Screen", onCancel) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        HomeSide.entries.forEach { side -> SideButton(side, draft, { if (side == HomeSide.Photo && (draft.homePhoto.isEmpty() || draft.home == side)) pick() else draft = draft.copy(home = side) }) }
                    }
                    if (draft.home == HomeSide.Color || draft.home == HomeSide.Gradient) {
                        Spacer(Modifier.height(pt(16f)))
                        Swatches(sceneColors, draft.homeHue) { draft = draft.copy(homeHue = it) }
                        AnyColor(draft.homeHue) { draft = draft.copy(homeHue = it) }
                    }
                    if (draft.home == HomeSide.Blur) {
                        Spacer(Modifier.height(pt(16f)))
                        IosSlider(draft.homeSoft, "How far out of focus") { draft = draft.copy(homeSoft = it) }
                    }
                    if (draft.homeCrop && name != null && draft.home != HomeSide.Photo) Text(
                        "Same as Lock Screen", color = Color(0xFF0A84FF), fontSize = ptText(16f), lineHeight = ptText(21f),
                        modifier = Modifier.padding(top = pt(14f)).clickable { draft = draft.copy(homeCrop = false, homeZoom = draft.zoom, homeX = draft.panX, homeY = draft.panY) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SideButton(side: HomeSide, draft: LockDesign, onChoose: () -> Unit) {
    val on = draft.home == side
    Column(
        Modifier.width(pt(64f)).clickable(onClick = onChoose).semantics { contentDescription = side.title + if (on) ", chosen" else "" }, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val fill = when (side) {
            HomeSide.Color -> SolidColor(Color(draft.homeHue))
            HomeSide.Gradient -> Brush.verticalGradient(listOf(Color(turned(draft.homeHue, 0.02f, 0.86f, 1.16f)), Color(turned(draft.homeHue, -0.03f, 1.08f, 0.6f))))
            else -> SolidColor(Color.White.copy(alpha = 0.16f))
        }
        Box(Modifier.size(pt(50f)).clip(CircleShape).background(fill).border(2.dp, if (on) Color.White else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
            if (side == HomeSide.Photo) Icon(Signs.PhotoLibrary, null, Modifier.size(pt(22f)), Color.White)
            if (side == HomeSide.Pair) Pairs(1f)
            if (side == HomeSide.Blur) Pairs(0.45f)
        }
        Text(
            side.title, color = Color.White, fontSize = ptText(12f), lineHeight = ptText(15f), fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(top = pt(6f)), maxLines = 1
        )
    }
}

/** Two small screens, one behind the other. */
@Composable
private fun Pairs(strength: Float) {
    Canvas(Modifier.size(pt(26f))) {
        val card = Size(size.width * 0.5f, size.height * 0.92f)
        val round = CornerRadius(size.width * 0.12f)
        drawRoundRect(Color.White.copy(alpha = 0.45f * strength), Offset(size.width * 0.48f, size.height * 0.04f), card, round)
        drawRoundRect(Color.White.copy(alpha = strength), Offset(size.width * 0.02f, size.height * 0.04f), card, round)
    }
}

/** Any color at all: on the first line which one, on the second how dark it is. */
@Composable
internal fun AnyColor(color: Int, onChange: (Int) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val hue = hueOf(color)
    val light = maxOf(color shr 16 and 255, color shr 8 and 255, color and 255) / 255f
    val latest by rememberUpdatedState(hue to light)
    Spacer(Modifier.height(pt(16f)))
    Strip(hue, "Color", List(13) { Color(ofHue(it / 12f, 0.62f, 0.92f)) }) { change(ofHue(it.coerceIn(0f, 0.999f), 0.62f, latest.second.coerceAtLeast(0.25f))) }
    Spacer(Modifier.height(pt(12f)))
    Strip((light - 0.12f) / 0.88f, "Brightness", listOf(Color(ofHue(hue, 0.62f, 0.12f)), Color(ofHue(hue, 0.62f, 1f)))) { change(ofHue(latest.first, 0.62f, 0.12f + 0.88f * it)) }
}

/** The place of a color on the color circle, from 0 to 1. */
internal fun hueOf(c: Int): Float {
    val r = (c shr 16 and 255) / 255f
    val g = (c shr 8 and 255) / 255f
    val b = (c and 255) / 255f
    val high = maxOf(r, g, b)
    val span = high - minOf(r, g, b)
    if (span < 1e-4f) return 0f
    val six = when (high) {
        r -> (g - b) / span
        g -> 2f + (b - r) / span
        else -> 4f + (r - g) / span
    }
    return ((six / 6f) + 1f) % 1f
}

@Composable
private fun Strip(value: Float, label: String, colors: List<Color>, onChange: (Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    Canvas(
        Modifier.fillMaxWidth().height(pt(30f)).semantics { contentDescription = label }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val knob = size.height / 2f
                fun tell(x: Float) = change(((x - knob) / (size.width - 2f * knob)).coerceIn(0f, 1f))
                tell(down.position.x)
                down.consume()
                while (true) {
                    val at = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!at.pressed) break
                    tell(at.position.x)
                    at.consume()
                }
            }
        }
    ) {
        val round = CornerRadius(size.height / 2f)
        drawRoundRect(Brush.horizontalGradient(colors, startX = size.height / 2f, endX = size.width - size.height / 2f), cornerRadius = round)
        val knob = size.height / 2f
        val at = Offset(knob + (size.width - 2f * knob) * value.coerceIn(0f, 1f), knob)
        drawCircle(Color.Black.copy(alpha = 0.18f), knob * 0.92f, at)
        drawCircle(Color.White, knob * 0.84f, at)
        val part = value.coerceIn(0f, 1f) * (colors.size - 1)
        val low = part.toInt().coerceAtMost(colors.size - 2)
        drawCircle(androidx.compose.ui.graphics.lerp(colors[low], colors[low + 1], part - low), knob * 0.66f, at)
    }
}
