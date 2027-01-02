package com.example.glasslauncher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A folder on its way out of its icon and back into it. A finger that pulls it up or down takes it back towards the icon as far as it goes, and what is let go of
 * carries on from there at the finger's speed. It can be turned round at any moment.
 */
internal class FolderLift(private val scope: CoroutineScope, density: Float) {
    /** 0 is the icon and 1 the open folder. */
    val up = Animatable(0f)

    private var id by mutableStateOf<String?>(null)

    /** The folder whose icon is not in its place, because it is what is open. At the very end of the way back the one fades into the other. */
    val away by derivedStateOf { id.takeIf { up.value > MEETS } }
    var turn by mutableIntStateOf(0)
        private set
    /** The app in it that a finger has picked up. Its place there stays empty. */
    var carried by mutableStateOf<String?>(null)
    /** Where the open folder stands, which of its pages is in view, and how large a place on that is. */
    var panel = Rect.Zero
    var page = 0
    var cell = Size.Zero
    private val edge = Offset(SIDE.value, TOP.value) * density
    private val loose = 18f * density

    /** Which of the apps in it has its place at [at], counted from the first page on, or null beside them. */
    fun slotAt(at: Offset): Int? {
        if (up.value < 0.9f || cell.width <= 0f || cell.height <= 0f) return null
        val x = (at.x - panel.left - edge.x) / cell.width
        val y = (at.y - panel.top - edge.y) / cell.height
        return if (x < 0f || x >= 3f || y < 0f || y >= 3f) null else page * PAGE + y.toInt() * 3 + x.toInt()
    }

    /** Where the icon is that stands at [at], [side] pixels wide. */
    fun iconAt(at: Offset, side: Float): Rect? {
        val slot = slotAt(at)?.minus(page * PAGE) ?: return null
        val middle = panel.left + edge.x + (slot % 3 + 0.5f) * cell.width
        val top = panel.top + edge.y + slot / 3 * cell.height
        return Rect(middle - side / 2f, top, middle + side / 2f, top + side)
    }

    /** What is carried rests at the left (-1) or right (1) edge, and wants the page beside this one. */
    var turning by mutableIntStateOf(0)

    fun lean(at: Offset) {
        turning = if (!holds(at)) 0 else if (at.x < panel.left + loose * 1.4f) -1 else if (at.x > panel.right - loose * 1.4f) 1 else 0
    }

    /** Whether something held at [at] is still in the folder. */
    fun holds(at: Offset): Boolean = panel.inflate(loose).contains(at)

    private val far = 300f * density
    private val flick = 420f * density
    private var pull = 0f
    private var from = 1f
    private var speed = 0f

    fun take() {
        pull = 0f
        from = up.value.coerceAtMost(1f)
    }

    fun drag(by: Float) {
        pull += by
        scope.launch(start = CoroutineStart.UNDISPATCHED) { up.snapTo((from - abs(pull) / far).coerceAtLeast(0f)) }
    }

    fun let(velocity: Float, close: () -> Unit) {
        // Out along the way it was pulled closes it, and back opens it, whatever the distance was.
        val out = if (pull < 0f) -velocity else velocity
        speed = -out / far
        val shut = if (abs(out) > flick) out > 0f else up.value < 0.62f
        if (shut) close()
        turn++
    }

    suspend fun go(open: String?) {
        if (open != null) id = open
        val push = if (speed != 0f) speed else up.velocity
        speed = 0f
        up.animateTo(if (open != null) 1f else 0f, if (open != null) iosFloat(0.42f, 0.86f) else Motion.gather(), push)
    }
}

/** How far a folder still is from its icon, as a share of the way, when the two begin to turn into each other. */
private const val MEETS = 0.1f

/** How many apps one page of an open folder holds. */
private const val PAGE = 9

/** From the edge of an open folder to its first icon, and from one icon to the one below it, beyond the icon itself. */
private val SIDE = 14.dp
private val TOP = 22.dp
private val BELOW = 39.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FolderStage(
    folder: Entry.Folder?, lift: FolderLift, seat: (String) -> Rect?, appsByKey: Map<String, InstalledApp>, onRename: (Entry.Folder, String) -> Unit, onClose: () -> Unit,
    icon: @Composable (InstalledApp) -> Unit
) {
    // It is drawn until it is back in its icon.
    var last by remember { mutableStateOf(folder) }
    LaunchedEffect(folder) { if (folder != null) last = folder }
    LaunchedEffect(folder?.id, lift.turn) {
        lift.go(folder?.id)
    }
    val there by remember { derivedStateOf { lift.up.value > 0.002f } }
    if (folder == null && !there) return
    val shown = folder ?: last ?: return
    val close by rememberUpdatedState(onClose)
    var place by remember { mutableStateOf(Rect.Zero) }
    val dark = if (LauncherState.backdrop == null) 0.4f else 0.15f
    Box(
        Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = dark * lift.up.value.coerceIn(0f, 1f)) }
            .pointerInput(Unit) { detectTapGestures { close() } }
            .pointerInput(Unit) {
                val finger = FingerSpeed()
                detectVerticalDragGestures(
                    onDragStart = {
                        finger.resetTracking()
                        lift.take()
                    }, onDragEnd = { lift.let(finger.calculateVelocity().y) { close() } }, onDragCancel = { lift.let(0f) { close() } }
                ) { change, amount ->
                    finger.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    lift.drag(amount)
                }
            }
            .imePadding().padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // The field keeps its own copy so that saving on every keystroke cannot disturb the cursor.
            var name by remember(shown.id) { mutableStateOf(shown.name) }
            BasicTextField(
                value = name,
                onValueChange = {
                    name = it
                    onRename(shown, it)
                },
                singleLine = true,
                textStyle = TextStyle(fontFamily = Inter, color = Color.White, fontSize = ptText(32f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth().graphicsLayer {
                    alpha = ((lift.up.value - 0.45f) / 0.5f).coerceIn(0f, 1f)
                    translationY = (1f - lift.up.value) * 26.dp.toPx()
                }.semantics { contentDescription = "Folder name" }
            )
            Spacer(Modifier.height(18.dp))
            val pages = shown.keys.chunked(PAGE)
            val pager = rememberPagerState { pages.size }
            val pitch = with(LocalDensity.current) { (iconSide() + BELOW).toPx() }
            val sides = with(LocalDensity.current) { (SIDE * 2).toPx() }
            LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { lift.page = it } }
            val haptics = LocalHapticFeedback.current
            val last = pages.lastIndex
            LaunchedEffect(lift.turning, last) {
                while (lift.turning != 0) {
                    delay(620L)
                    val next = pager.currentPage + lift.turning
                    if (next !in 0..last) break
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    pager.animateScrollToPage(next, animationSpec = Motion.page())
                }
            }
            Box(Modifier.fillMaxWidth().height(344.dp).onGloballyPositioned {
                place = it.boundsInRoot()
                lift.panel = place
                lift.cell = Size((place.width - sides) / 3f, pitch)
            }) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val t = lift.up.value
                        val icon = seat(shown.id)
                        val home = icon ?: Rect(place.center.x - 30f, place.center.y - 30f, place.center.x + 30f, place.center.y + 30f)
                        if (place.width <= 0f) {
                            alpha = 0f
                            return@graphicsLayer
                        }
                        val part = home.width / place.width
                        scaleX = part + (1f - part) * t
                        scaleY = home.height / place.height * (1f - t) + t
                        translationX = (home.center.x - place.center.x) * (1f - t)
                        translationY = (home.center.y - place.center.y) * (1f - t)
                        // Where its icon cannot be seen, it has nothing to go into and fades instead.
                        alpha = (if (icon == null) t else t / MEETS).coerceIn(0f, 1f)
                        // Its corners are those of the icon at first, however small it is drawn.
                        val round = home.width * Ios.ICON_CORNER / scaleX.coerceAtLeast(0.02f)
                        shape = cut((round * (1f - t.coerceIn(0f, 1f)) + 38.dp.toPx() * t.coerceIn(0f, 1f)).toDp())
                        clip = t < 0.999f
                    }.glass(38.dp, gel = false, haze = 24.dp, frost = true)
                ) {
                    HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = lift.carried == null) { page ->
                        Box(Modifier.fillMaxSize().padding(horizontal = SIDE, vertical = TOP)) {
                            pages.getOrNull(page).orEmpty().forEachIndexed { slot, app ->
                                key(app) {
                                    // Each has its place by number, so that one that gets another glides there.
                                    val x = animateFloatAsState((slot % 3).toFloat(), iosFloat(0.34f, 0.86f), label = "slot_x")
                                    val y = animateFloatAsState((slot / 3).toFloat(), iosFloat(0.34f, 0.86f), label = "slot_y")
                                    Box(
                                        Modifier.fillMaxWidth(1f / 3f).graphicsLayer {
                                            translationX = x.value * size.width
                                            translationY = y.value * pitch
                                            alpha = if (lift.carried == app) 0f else 1f
                                        },
                                        contentAlignment = Alignment.TopCenter
                                    ) { appsByKey[app]?.let { icon(it) } }
                                }
                            }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(36.dp).graphicsLayer { alpha = ((lift.up.value - 0.6f) / 0.4f).coerceIn(0f, 1f) }, contentAlignment = Alignment.Center) {
                if (pages.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pages.indices.forEach { Box(Modifier.size(7.dp).background(Color.White.copy(alpha = if (it == pager.currentPage) 0.95f else 0.35f), CircleShape)) }
                }
            }
        }
    }
}
