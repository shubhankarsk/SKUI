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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The sheets of the editor. */
private enum class Sheet { None, Clock, Day, Widgets, Left, Right, Colors, Emoji, More, Pair }

/** What a pinch has made of the photo: how large it is and what lies in the middle. */
fun pinched(design: LockDesign, times: Float, movedX: Float, movedY: Float, wide: Float, high: Float, pictureWide: Int, pictureHigh: Int): LockDesign {
    val zoom = (design.zoom * times).coerceIn(1f, 5f)
    val scale = maxOf(wide / pictureWide, high / pictureHigh) * zoom
    // The middle can only go so far that the photo still covers the screen.
    val halfX = (wide / scale / pictureWide / 2f).coerceAtMost(0.5f)
    val halfY = (high / scale / pictureHigh / 2f).coerceAtMost(0.5f)
    val x = design.panX.coerceIn(halfX, 1f - halfX) - movedX / scale / pictureWide
    val y = design.panY.coerceIn(halfY, 1f - halfY) - movedY / scale / pictureHigh
    return design.copy(zoom = zoom, panX = x.coerceIn(halfX, 1f - halfX), panY = y.coerceIn(halfY, 1f - halfY))
}

/**
 * The editor of one lock screen, as iOS 27 has it: a frame around everything that can be changed, swiping through the looks of
 * the photo, pinching to crop it, and a handle on the clock's corner that pulls it taller.
 */
@Composable
internal fun LockEditor(
    start: LockDesign, new: Boolean, facts: LockFacts, onPick: (Boolean, (List<String>) -> Unit) -> Unit, onCancel: () -> Unit, onDone: (LockDesign, Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var draft by remember { mutableStateOf(start) }
    var sheet by remember { mutableStateOf(if (new && start.scene == Scene.Emoji) Sheet.Emoji else if (new && start.scene == Scene.Tint) Sheet.Colors else Sheet.None) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val latest by rememberUpdatedState(draft)
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, iosFloat(0.34f, 1f)) }

    // While two fingers are on the photo it is drawn from the whole of it, and cut and searched again when they are gone.
    var pinching by remember { mutableStateOf(false) }
    val settled = remember { mutableStateOf(start) }
    if (!pinching) settled.value = draft
    val look = rememberLook(settled.value, LockDesigns.wide, search = true)
    val name = if (draft.scene.hasPhoto) draft.photos.firstOrNull() else null
    val whole by produceState<Bitmap?>(null, name, draft.style, draft.hue) {
        value = if (name == null) null else withContext(Dispatchers.Default) { runCatching { LockDesigns.styled(draft, name, 540) }.getOrNull() }
    }

    // One finger to the side goes to the next look. Its picture is uncovered from the side the finger comes from.
    val turn = remember { Animatable(0f) }
    val styles = draft.scene.styles
    var side by remember { mutableStateOf(0) }
    val beside = if (side == 0 || styles.size < 2) null else draft.copy(style = Math.floorMod(draft.style + side, styles.size))
    val besideLook = if (beside == null) null else rememberLook(beside, 540)

    fun cancel() {
        if (sheet != Sheet.None) sheet = Sheet.None else onCancel()
    }
    BackHandler { cancel() }

    var piecesFoot by remember { mutableFloatStateOf(0f) }
    var sheetHigh by remember { mutableIntStateOf(0) }
    val gap = with(LocalDensity.current) { pt(12f).toPx() }
    val room = remember { GlassRoom() }
    val findFoot = Modifier.onGloballyPositioned { piecesFoot = it.placeIn(room).y + it.size.height }

    val latestWhole by rememberUpdatedState(whole)
    val latestStyles by rememberUpdatedState(styles)
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            alpha = rise.value
            scaleX = 0.94f + 0.06f * rise.value
            scaleY = scaleX
        }.background(Color.Black).onSizeChanged { size = it }
    ) {
        val touch = Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val speed = FingerSpeed()
                var way = 0
                var apart = 0f
                var middle = Offset.Zero
                while (true) {
                    val event = awaitPointerEvent()
                    val fingers = event.changes.filter { it.pressed }
                    val photo = latestWhole
                    if (fingers.size >= 2 && way != 1 && photo != null) {
                        val (a, b) = fingers
                        val far = hypot(a.position.x - b.position.x, a.position.y - b.position.y).coerceAtLeast(1f)
                        val centre = (a.position + b.position) / 2f
                        if (way != 2) {
                            way = 2
                            pinching = true
                        } else {
                            val moved = centre - middle
                            // What lies between the fingers stays there while they spread.
                            val fix = centre - Offset(this.size.width / 2f, this.size.height / 2f)
                            val times = (draft.zoom * far / apart).coerceIn(1f, 5f) / draft.zoom
                            draft = pinched(
                                draft, times, moved.x + fix.x * (1f - times), moved.y + fix.y * (1f - times), this.size.width.toFloat(), this.size.height.toFloat(), photo.width, photo.height
                            )
                        }
                        apart = far
                        middle = centre
                        event.changes.forEach { it.consume() }
                    } else if (way != 2) {
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        speed.addPosition(change.uptimeMillis, change.position)
                        val moved = change.position - down.position
                        if (way == 0 && abs(moved.x) > viewConfiguration.touchSlop && abs(moved.x) > abs(moved.y) && latestStyles.size > 1) way = 1
                        if (way == 1) {
                            change.consume()
                            side = if (moved.x < 0f) 1 else -1
                            scope.launch { turn.snapTo((moved.x / this@pointerInput.size.width).coerceIn(-1f, 1f)) }
                        }
                    }
                    if (event.changes.none { it.pressed }) break
                }
                pinching = false
                if (way == 1) {
                    val fast = speed.calculateVelocity().x / this.size.width
                    val far = turn.value + fast * 0.15f
                    val toward = side
                    val goes = far * -toward > 0.3f
                    scope.launch {
                        turn.animateTo(if (goes) -toward.toFloat() else 0f, iosFloat(0.36f, 0.95f), fast)
                        if (goes) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            draft = latest.copy(style = Math.floorMod(latest.style + toward, latestStyles.size))
                        }
                        turn.snapTo(0f)
                        side = 0
                    }
                }
            }
        }
        // What is being changed has to stay in sight over the sheet that changes it.
        val hidden = if (sheet == Sheet.Widgets && sheetHigh > 0) (piecesFoot + sheetHigh + gap - size.height).coerceAtLeast(0f) else 0f
        val moved by animateFloatAsState(hidden, iosFloat(0.4f, 0.95f), label = "out_of_the_sheets_way")
        LockPreview(
            draft, look, facts, Modifier.graphicsLayer { translationY = -moved }, cut = !pinching && side == 0, moving = pinching,
            behind = {
                Box(Modifier.fillMaxSize().onPlaced { room.at = it }.then(touch)) {
                    val photo = whole
                    if (pinching && photo != null) {
                        val image = remember(photo) { photo.asImageBitmap() }
                        Canvas(Modifier.fillMaxSize()) {
                            val part = cropOf(photo.width, photo.height, this.size.width.toInt(), this.size.height.toInt(), draft.zoom, draft.panX, draft.panY)
                            drawImage(
                                image, IntOffset(part[0].toInt(), part[1].toInt()), IntSize(part[2].toInt().coerceAtLeast(1), part[3].toInt().coerceAtLeast(1)),
                                dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt())
                            )
                        }
                    } else {
                        ScenePhoto(look)
                    }
                    if (besideLook != null) Image(
                        besideLook.photo, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().drawWithContent {
                            val shift = turn.value * this.size.width
                            if (shift < 0f) clipRect(left = this.size.width + shift) { this@drawWithContent.drawContent() }
                            else clipRect(right = shift) { this@drawWithContent.drawContent() }
                        }
                    )
                }
            },
            low = { Pieces(draft, facts, sheet == Sheet.Widgets, findFoot, { draft = it }) { sheet = Sheet.Widgets } },
            part = { part, content ->
                when (part) {
                    LockPart.Day -> FrameBox(14f, sheet == Sheet.Day, Modifier.clickable { sheet = Sheet.Day }.semantics { contentDescription = "Change what stands beside the day" }) {
                        Box(Modifier.padding(horizontal = pt(12f), vertical = pt(4f))) { content() }
                    }
                    LockPart.Small -> FrameBox(14f, sheet == Sheet.Clock, Modifier.clickable { sheet = Sheet.Clock }.semantics { contentDescription = "Change the clock" }) {
                        Box(Modifier.padding(horizontal = pt(12f), vertical = pt(4f))) { content() }
                    }
                    LockPart.Clock -> ClockFrame(draft, sheet == Sheet.Clock, { draft = it }, { sheet = Sheet.Clock }, content)
                    LockPart.Widgets -> Pieces(draft, facts, sheet == Sheet.Widgets, findFoot, { draft = it }) { sheet = Sheet.Widgets }
                }
            },
            corners = {
                CornerPair(draft, Modifier.align(Alignment.BottomCenter), badge = { left ->
                    val there = (if (left) draft.left else draft.right).isNotEmpty()
                    if (there) {
                        Badge(Modifier.align(Alignment.TopStart).offset(-pt(7f), -pt(7f)), "Remove") {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            draft = if (left) draft.copy(left = "") else draft.copy(right = "")
                        }
                    } else {
                        Box(
                            Modifier.matchParentSize().clip(CircleShape).background(Color.Black.copy(alpha = 0.25f)).border(1.4.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                                .clickable { sheet = if (left) Sheet.Left else Sheet.Right }.semantics { contentDescription = "Add a button" },
                            contentAlignment = Alignment.Center
                        ) { Icon(Signs.Add, null, Modifier.size(pt(26f)), Color.White) }
                    }
                }, onTap = { sheet = if (it == draft.left) Sheet.Left else Sheet.Right })
            }
        )

        if (sheet == Sheet.None) {
            // The tools for the picture itself stand between the corner buttons.
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = pt(26f)), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(pt(12f)), verticalAlignment = Alignment.CenterVertically) {
                    when {
                        draft.scene.hasPhoto -> RoundSign(Signs.PhotoLibrary, "Choose another photo", side = 40f) {
                            onPick(draft.scene == Scene.Shuffle) { names ->
                                draft = latest.copy(scene = if (latest.scene == Scene.Shuffle) Scene.Shuffle else Scene.Photo, photos = names, zoom = 1f, panX = 0.5f, panY = 0.5f, homeCrop = false)
                            }
                        }
                        draft.scene == Scene.Emoji -> RoundSign(Signs.EmojiEmotions, "Choose emoji", side = 40f) { sheet = Sheet.Emoji }
                        else -> Unit
                    }
                    if (draft.scene == Scene.Tint || draft.scene == Scene.Emoji || (draft.scene.hasPhoto && draft.style > 1) || (draft.scene == Scene.Own && draft.style == OwnWallpaper.COLOR)) {
                        RoundSign(Signs.Palette, "Choose the color", side = 40f) { sheet = Sheet.Colors }
                    }
                    if (draft.scene.hasPhoto) RoundSign(Signs.MoreHoriz, "More", side = 40f) { sheet = Sheet.More }
                }
                if (styles.size > 1) {
                    Spacer(Modifier.height(pt(9f)))
                    Text(styles[draft.style], color = Color.White, fontSize = ptText(13f), lineHeight = ptText(16f), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(pt(5f)))
                    Row(horizontalArrangement = Arrangement.spacedBy(pt(6f))) {
                        styles.indices.forEach { Box(Modifier.size(pt(6f)).background(Color.White.copy(alpha = if (it == draft.style) 1f else 0.35f), CircleShape)) }
                    }
                }
            }
            Text(
                if (draft.scene.hasPhoto && !pinching) "Pinch to Crop" else "", color = Color.White.copy(alpha = 0.7f), fontSize = ptText(13f), lineHeight = ptText(16f),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = pt(if (draft.low) 222f else 122f))
            )
        }
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = pt(18f)).padding(top = editorTop()), horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TopButton("Cancel", false) { onCancel() }
            TopButton(if (new) "Add" else "Done", true) { if (new) sheet = Sheet.Pair else onDone(draft, false) }
        }

        // Beside a sheet a tap puts it away, and the lock screen over it stays in view.
        if (sheet != Sheet.None) Box(Modifier.fillMaxWidth().height(pt(330f)).pointerInput(Unit) { detectTapGestures { sheet = Sheet.None } })
        var last by remember { mutableStateOf(Sheet.None) }
        if (sheet != Sheet.None) last = sheet
        // The sheets are glass over this very picture, and not over Home's.
        val behindSheet = remember(look) { GlassPhoto(look?.backdrop, look?.frosted, look?.light ?: 0.3f, soft = look?.soft) }
        Sheet(sheet != Sheet.None, { sheet = Sheet.None }, dim = 0f) {
            Box(Modifier.imePadding().onSizeChanged { sheetHigh = it.height }) { CompositionLocalProvider(LocalGlassPhoto provides behindSheet) {
                when (last) {
                    Sheet.Clock -> ClockSheet(draft, look?.colors.orEmpty(), { draft = it }) { sheet = Sheet.None }
                    Sheet.Day -> DaySheet(draft, facts, { draft = it }) { sheet = Sheet.None }
                    Sheet.Widgets -> WidgetSheet(draft, facts, { draft = it }) { sheet = Sheet.None }
                    Sheet.Left, Sheet.Right -> ButtonSheet { id ->
                        if (id != null) draft = if (last == Sheet.Left) draft.copy(left = id) else draft.copy(right = id)
                        sheet = Sheet.None
                    }
                    Sheet.Colors -> SheetCard("Color", { sheet = Sheet.None }) {
                        Swatches(sceneColors + look?.colors.orEmpty(), draft.hue) { draft = draft.copy(hue = it) }
                        AnyColor(draft.hue) { draft = draft.copy(hue = it) }
                    }
                    Sheet.Emoji -> EmojiSheet(draft, { draft = it }) { sheet = Sheet.None }
                    Sheet.More -> MoreSheet(draft, look, { draft = it }) { sheet = Sheet.None }
                    Sheet.Pair -> SheetCard("Set as Wallpaper Pair", { sheet = Sheet.None }) {
                        Text("Home can show the same picture, or one of its own.", color = Color.White.copy(alpha = 0.65f), fontSize = ptText(15f), lineHeight = ptText(20f))
                        Spacer(Modifier.height(pt(16f)))
                        PillButton("Set as Wallpaper Pair", Modifier.fillMaxWidth(), Color(0xFF0A84FF)) { onDone(draft.copy(home = HomeSide.Pair), false) }
                        Spacer(Modifier.height(pt(10f)))
                        PillButton("Customize Home Screen", Modifier.fillMaxWidth()) { onDone(draft, true) }
                    }
                    Sheet.None -> Unit
                }
            } }
        }
    }
}

/** Where the two buttons at the top begin: below the island and whatever else belongs to the top edge. */
@Composable
internal fun editorTop() = maxOf(rememberTopInset() + 3.dp, pt(38f))

@Composable
internal fun TopButton(words: String, main: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(pt(36f)).clip(CircleShape).background(if (main) Color.White else Color.Black.copy(alpha = 0.4f)).clickable(onClick = onClick).padding(horizontal = pt(16f)),
        contentAlignment = Alignment.Center
    ) { Text(words, color = if (main) Color.Black else Color.White, fontSize = ptText(16f), lineHeight = ptText(20f), fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/** The small minus on something that can be taken away. */
@Composable
private fun Badge(modifier: Modifier, label: String, onClick: () -> Unit) {
    Box(
        modifier.size(pt(24f)).clip(CircleShape).background(Color(0xFFD8D8DC)).clickable(onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center
    ) { Icon(Signs.Remove, null, Modifier.size(pt(17f)), Color.Black) }
}

/** The clock in its frame. The first font has a handle in the lower right corner that pulls it taller. */
@Composable
private fun ClockFrame(design: LockDesign, chosen: Boolean, onChange: (LockDesign) -> Unit, onTap: () -> Unit, content: @Composable () -> Unit) {
    val latest by rememberUpdatedState(design)
    val reach = with(LocalDensity.current) { pt(Ios.CLOCK_REACH).toPx() }
    Box {
        FrameBox(24f, chosen, Modifier.fillMaxWidth().clickable(onClick = onTap).semantics { contentDescription = "Change the clock" }) {
            Box(Modifier.padding(horizontal = pt(10f), vertical = pt(12f))) { content() }
        }
        if (design.canStretch) Canvas(
            Modifier.align(Alignment.BottomEnd).offset(pt(5f), pt(5f)).size(pt(44f)).semantics { contentDescription = "Size of the clock" }.pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val from = latest.stretch
                    var moved = 0f
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        // The handle moves along with the clock, so only the steps count, not where the finger is on it.
                        moved += change.position.y - change.previousPosition.y
                        change.consume()
                        onChange(latest.copy(stretch = (from + moved / reach).coerceIn(0f, 1f)))
                        if (!change.pressed) break
                    }
                }
            }
        ) {
            val line = 5f * density
            val arc = Size(this.size.width * 0.86f, this.size.height * 0.86f)
            drawArc(Color.White, 12f, 66f, false, Offset(this.size.width * 0.02f, this.size.height * 0.02f), arc, style = Stroke(line, cap = StrokeCap.Round))
        }
    }
}

/** The row of widgets in its frame, each with a minus while they are being changed. */
@Composable
private fun Pieces(design: LockDesign, facts: LockFacts, chosen: Boolean, modifier: Modifier, onChange: (LockDesign) -> Unit, onTap: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val ink = Color(clockInk(design.color, design.strength))
    FrameBox(20f, chosen, modifier.fillMaxWidth().clickable(onClick = onTap).semantics { contentDescription = "Change the widgets" }) {
        Box(Modifier.height(pt(Ios.PIECE + 20f)), contentAlignment = Alignment.Center) {
            if (design.widgets.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Signs.Add, null, Modifier.size(pt(20f)), Color.White)
                    Text("Add Widgets", color = Color.White, fontSize = ptText(17f), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = pt(6f)))
                }
            } else {
                WidgetRow(design.widgets, facts, ink, whole = true) { id ->
                    if (chosen) Badge(Modifier.offset(-pt(6f), -pt(6f)), "Remove") {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onChange(design.copy(widgets = design.widgets - id))
                    }
                }
            }
        }
    }
}

/** A row of colored dots, the one that is on with a ring around it. */
@Composable
internal fun Swatches(colors: List<Int>, chosen: Int, onChoose: (Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(pt(10f))) {
        colors.distinct().forEach { color ->
            Box(
                Modifier.size(pt(42f)).clip(CircleShape).border(2.dp, if (color == chosen) Color.White else Color.Transparent, CircleShape).clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onChoose(color)
                }.semantics { contentDescription = "Color" + if (color == chosen) ", chosen" else "" },
                contentAlignment = Alignment.Center
            ) { Box(Modifier.size(pt(32f)).background(Color(color), CircleShape)) }
        }
    }
}

/** Two or three words of which one is chosen. */
@Composable
internal fun Choice(options: List<String>, chosen: Int, onChoose: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).padding(pt(3f))) {
        options.forEachIndexed { index, words ->
            Box(
                Modifier.weight(1f).height(pt(32f)).clip(CircleShape).background(if (index == chosen) Color.White.copy(alpha = 0.24f) else Color.Transparent).clickable { onChoose(index) },
                contentAlignment = Alignment.Center
            ) { Text(words, color = Color.White, fontSize = ptText(14f), lineHeight = ptText(18f), fontWeight = if (index == chosen) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1) }
        }
    }
}

/** What a slider goes between, and where it stands, above it. */
@Composable
private fun Ends(least: String, now: String, most: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = pt(4f)), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(least, color = Color.White.copy(alpha = 0.6f), fontSize = ptText(13f), maxLines = 1)
        Text(now, color = Color.White, fontSize = ptText(13f), fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(most, color = Color.White.copy(alpha = 0.6f), fontSize = ptText(13f), maxLines = 1)
    }
}

/** The clock's font, its weight, its figures, how much of it is glass, and its color. */
@Composable
private fun ClockSheet(design: LockDesign, own: List<Int>, onChange: (LockDesign) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    fun set(next: LockDesign) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onChange(next)
    }
    SheetCard("Font & Color", onClose) {
        // The small clock of iOS 27 leaves the photo alone.
        Choice(listOf("Large Clock", "Small Clock"), if (design.tiny) 1 else 0) { set(design.copy(tiny = it == 1)) }
        Spacer(Modifier.height(pt(14f)))
        if (design.tiny) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(pt(9f))) {
                (-1 until clockTypes.size).forEach { font ->
                    val one = LockDesign(0L, font = maxOf(font, 0), weight = design.weight)
                    Tile(design.tinyFont == font && (font < 0 || design.figures == Figures.Western), if (font < 0) "The font of the day" else "Font ${font + 1}", {
                        set(design.copy(tinyFont = font, figures = if (font < 0) design.figures else Figures.Western))
                    }) {
                        Text(
                            "9:41", color = Color.White, fontSize = ptText(18f), maxLines = 1, fontWeight = if (font < 0) FontWeight.SemiBold else null,
                            fontFamily = if (font < 0) null else remember(one) { FontFamily(clockTypeface(context, one)) }
                        )
                    }
                }
                Figures.entries.drop(1).forEach { figures ->
                    Tile(design.figures == figures, "Figures ${figures.title}", { set(design.copy(figures = figures)) }) {
                        Text(figures.title.take(2), color = Color.White, fontSize = ptText(20f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            if (design.tinyFont >= 0 && clockTypes[design.tinyFont].let { it.bold > it.thin }) {
                Spacer(Modifier.height(pt(10f)))
                IosSlider(design.weight, "Thickness") { onChange(design.copy(weight = it)) }
            }
            Spacer(Modifier.height(pt(16f)))
        } else {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(pt(9f))) {
                clockTypes.indices.forEach { font ->
                    val one = LockDesign(0L, font = font, weight = design.weight)
                    val on = design.font == font && design.figures == Figures.Western
                    Tile(on, "Font ${font + 1}", { set(design.copy(font = font, figures = Figures.Western)) }) {
                        Text("12", color = Color.White, fontSize = ptText(26f), fontFamily = remember(one) { FontFamily(clockTypeface(context, one)) }, maxLines = 1)
                    }
                }
                Figures.entries.drop(1).forEach { figures ->
                    Tile(design.figures == figures, "Figures ${figures.title}", { set(design.copy(figures = figures)) }) {
                        Text(figures.title.take(2), color = Color.White, fontSize = ptText(24f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            val type = clockTypes[design.font]
            if (type.bold > type.thin || design.figures != Figures.Western) {
                Spacer(Modifier.height(pt(10f)))
                IosSlider(design.weight, "Thickness") { onChange(design.copy(weight = it)) }
            }
            Spacer(Modifier.height(pt(10f)))
            Ends("Solid", if (design.glass < 0.015f) "No Glass" else "Glass ${(design.glass * 100).roundToInt()}%", "Clear")
            IosSlider(design.glass, "Glass of the clock, from solid to clear", marks = listOf(CLOCK_GLASS)) { onChange(design.copy(glass = it)) }
            Spacer(Modifier.height(pt(16f)))
        }
        Swatches(listOf(LockDesign.WHITE) + own + clockColors, design.color) { onChange(design.copy(color = it)) }
        Spacer(Modifier.height(pt(8f)))
        IosSlider(design.strength, "Strength of the color") { onChange(design.copy(strength = it)) }
    }
}

@Composable
private fun Tile(on: Boolean, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(pt(16f))
    Box(
        Modifier.size(pt(56f)).clip(shape).background(Color.White.copy(alpha = if (on) 0.2f else 0.08f)).border(2.dp, if (on) Color.White else Color.Transparent, shape)
            .clickable(onClick = onClick).semantics { contentDescription = if (on) "$label, chosen" else label },
        contentAlignment = Alignment.Center
    ) { content() }
}

/** The one step that gives a widget something to show. */
@Composable
internal fun NeedButton(need: Need, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val step = need.step ?: return
    Text(
        step, color = Color.White, fontSize = ptText(14f), lineHeight = ptText(18f), fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).clickable { need.meet(context) }.padding(horizontal = pt(14f), vertical = pt(7f))
    )
}

/** One line that can be chosen, with a check mark where it is. */
@Composable
private fun PickRow(words: String, small: String?, on: Boolean, need: Need? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(pt(14f))).clickable(onClick = onClick).padding(horizontal = pt(12f), vertical = pt(10f)), verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(words, color = Color.White, fontSize = ptText(17f), lineHeight = ptText(22f), maxLines = 1)
            if (small != null) Text(small, color = Color.White.copy(alpha = 0.6f), fontSize = ptText(13.5f), lineHeight = ptText(17f), maxLines = 2)
        }
        if (need != null) NeedButton(need, Modifier.padding(start = pt(10f)))
        if (on) Icon(Signs.Check, "Chosen", Modifier.size(pt(22f)), Color(0xFF0A84FF))
    }
}

@Composable
private fun DaySheet(design: LockDesign, facts: LockFacts, onChange: (LockDesign) -> Unit, onClose: () -> Unit) {
    // Everything is looked up while this is open, so that each line can show what it would say.
    val all = rememberLockFacts(remember { dayLines.map { LockDesign(0L, line = it.first) } })
    SheetCard("Beside the Day", onClose) {
        dayLines.forEach { (id, title) ->
            val told = if (id.isEmpty()) shortDate() else besideDay(id, all)
            val need = if (told == null) needOf(id, all) else null
            PickRow(title, told ?: need?.words ?: if (id == "alarm") "No alarm is set." else "Nothing is planned.", design.line == id, need) { onChange(design.copy(line = id)) }
        }
    }
}

@Composable
private fun WidgetSheet(design: LockDesign, facts: LockFacts, onChange: (LockDesign) -> Unit, onClose: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val prefs = LauncherState.prefs
    val offered = remember(prefs.clockZoneA, prefs.clockZoneB) { lockWidgets(listOf(prefs.clockZoneA, prefs.clockZoneB)) }
    val all = rememberLockFacts(remember(offered) { listOf(LockDesign(0L, widgets = offered.map { it.id })) })
    SheetCard("Add Widgets", onClose, most = 400f) {
        Choice(listOf("Under the Clock", "At the Bottom"), if (design.low) 1 else 0) { onChange(design.copy(low = it == 1)) }
        offered.groupBy { it.section }.forEach { (section, list) ->
            Text(section, color = Color.White.copy(alpha = 0.7f), fontSize = ptText(14f), lineHeight = ptText(18f), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = pt(16f), bottom = pt(8f)))
            val lacks = list.firstNotNullOfOrNull { needOf(it.id, all) }?.takeIf { it.step != null }
            if (lacks != null) Row(Modifier.fillMaxWidth().padding(bottom = pt(10f)), verticalAlignment = Alignment.CenterVertically) {
                Text(lacks.words, color = Color.White, fontSize = ptText(14f), lineHeight = ptText(18f), modifier = Modifier.weight(1f))
                NeedButton(lacks, Modifier.padding(start = pt(10f)))
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(pt(10f))) {
                list.forEach { widget ->
                    val has = widget.id in design.widgets
                    val fits = has || roomFor(design.widgets, widget.id)
                    Column(
                        Modifier.clip(RoundedCornerShape(pt(18f))).background(Color.White.copy(alpha = if (has) 0.22f else 0.08f)).clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (has) onChange(design.copy(widgets = design.widgets - widget.id)) else if (fits) onChange(design.copy(widgets = design.widgets + widget.id))
                        }.graphicsLayer { alpha = if (fits) 1f else 0.4f }.padding(pt(10f)),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        WidgetPiece(widget.id, all, Color.White)
                        Text(widget.title, color = Color.White.copy(alpha = 0.8f), fontSize = ptText(11.5f), lineHeight = ptText(14f), maxLines = 1, modifier = Modifier.padding(top = pt(6f)))
                    }
                }
            }
        }
        Text(
            "Four round ones fit, or wide ones in place of two. One with nothing to tell stays away from the Lock Screen until it has.", color = Color.White.copy(alpha = 0.6f), fontSize = ptText(13f), lineHeight = ptText(17f), modifier = Modifier.padding(top = pt(10f))
        )
    }
}

/** Every control that a small round button is enough for. */
@Composable
private fun ButtonSheet(onChoose: (String?) -> Unit) {
    val groups = remember { controlKinds.filter { (1 to 1) in it.sizes }.groupBy { it.group } }
    SheetCard("Add a Button", { onChoose(null) }, most = 400f) {
        groups.forEach { (group, kinds) ->
            Text(group.title, color = Color.White.copy(alpha = 0.7f), fontSize = ptText(14f), lineHeight = ptText(18f), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = pt(10f), bottom = pt(8f)))
            kinds.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = pt(12f))) {
                    row.forEach { kind ->
                        Column(Modifier.weight(1f).clickable { onChoose(kind.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(pt(52f)).clip(CircleShape).background(Color.White.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
                                Icon(kind.icon, null, Modifier.size(pt(24f)), Color.White)
                            }
                            Text(kind.label, color = Color.White.copy(alpha = 0.8f), fontSize = ptText(11f), lineHeight = ptText(14f), maxLines = 1, modifier = Modifier.padding(top = pt(5f)))
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun EmojiSheet(design: LockDesign, onChange: (LockDesign) -> Unit, onClose: () -> Unit) {
    var typed by remember { mutableStateOf(design.emoji) }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
    SheetCard("Emoji", onClose) {
        BasicTextField(
            value = typed,
            onValueChange = {
                typed = it.take(60)
                onChange(design.copy(emoji = emojiOf(typed).joinToString("")))
            },
            singleLine = true, textStyle = TextStyle(fontFamily = Inter, color = Color.White, fontSize = ptText(30f)), cursorBrush = SolidColor(Color(0xFF0A84FF)),
            modifier = Modifier.fillMaxWidth().focusRequester(field).clip(RoundedCornerShape(pt(16f))).background(Color.White.copy(alpha = 0.1f)).padding(horizontal = pt(16f), vertical = pt(10f))
        )
        Text("Up to six, from your keyboard.", color = Color.White.copy(alpha = 0.6f), fontSize = ptText(13f), lineHeight = ptText(17f), modifier = Modifier.padding(top = pt(8f), bottom = pt(14f)))
        Swatches(sceneColors, design.hue) { onChange(design.copy(hue = it)) }
    }
}

@Composable
private fun MoreSheet(design: LockDesign, look: LockLook?, onChange: (LockDesign) -> Unit, onClose: () -> Unit) {
    SheetCard("Photo", onClose) {
        Row(Modifier.fillMaxWidth().padding(horizontal = pt(12f), vertical = pt(6f)), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Depth Effect", color = Color.White, fontSize = ptText(17f), lineHeight = ptText(22f))
                Text(
                    when {
                        !design.depth -> "Off"
                        look == null -> "Looking at the photo…"
                        look.cut == null -> "Nothing in this photo reaches into the clock"
                        else -> "What the photo shows stands in front of the clock"
                    }, color = Color.White.copy(alpha = 0.6f), fontSize = ptText(13.5f), lineHeight = ptText(17f)
                )
            }
            IosSwitch(design.depth, "Depth effect") { onChange(design.copy(depth = it)) }
        }
        if (design.scene == Scene.Shuffle) {
            Text("Next photo", color = Color.White.copy(alpha = 0.7f), fontSize = ptText(14f), lineHeight = ptText(18f), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = pt(12f), top = pt(12f)))
            listOf("On Tap", "On Lock", "Hourly", "Daily").forEachIndexed { index, words -> PickRow(words, null, design.every == index) { onChange(design.copy(every = index)) } }
        }
    }
}
