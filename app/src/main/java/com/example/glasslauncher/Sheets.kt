package com.example.glasslauncher

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * Carries a sheet up and down. Under a finger it goes exactly where the finger goes, and let go of it carries on at the finger's speed. It can be caught on its
 * way in either direction.
 */
internal class Lift(private val scope: CoroutineScope, private val density: Float) : NestedScrollConnection {
    /** 0 is out of sight and 1 in place. */
    val up = Animatable(0f)
    var tall = 1f
    var close: () -> Unit = { }

    /** Goes up each time a finger lets go, for the sheet to find its way from there. */
    var turn by mutableIntStateOf(0)
        private set
    private var pull = 0f
    private var speed = 0f
    private var held = false

    /** How far it stands below its place, in pixels. */
    val down: Float get() = (1f - up.value) * tall

    fun drag(by: Float) {
        if (!held) {
            held = true
            pull = if (down >= 0f) down else unrubber(down, tall * 0.4f)
        }
        pull += by
        val shown = if (pull >= 0f) pull else rubber(pull, tall * 0.4f)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { up.snapTo(1f - shown / tall) }
    }

    /** The finger is gone, at [velocity] pixels a second. A flick goes by its direction, and a slow pull by how far it went. */
    fun let(velocity: Float) {
        if (!held) return
        held = false
        speed = -velocity / tall
        val goes = velocity / density
        val shut = if (goes > 420f) true else if (goes < -420f) false else down > tall * 0.38f
        if (shut) close()
        turn++
    }

    suspend fun go(shown: Boolean) {
        val push = speed
        speed = 0f
        up.animateTo(if (shown) 1f else 0f, Motion.sheet(), push)
    }

    /** Under a finger that comes down on it, it stands still. */
    fun catch(): Boolean {
        if (!up.isRunning) return false
        scope.launch(start = CoroutineStart.UNDISPATCHED) { up.stop() }
        return true
    }

    fun release() {
        if (!held) turn++
    }

    // What a list in it has no use for. A pull at its top takes the sheet along, and pushing back puts the sheet in place before the list moves again.

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y >= 0f || down < 0.5f) return Offset.Zero
        val part = maxOf(available.y, -down)
        drag(part)
        return Offset(0f, part)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        drag(available.y)
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (!held) return Velocity.Zero
        val used = down > 0.5f
        let(available.y)
        return if (used) available else Velocity.Zero
    }
}

/**
 * Something that slides up over the screen and can be pulled down again. The dark behind it goes with it and not by a clock of its own. [source] is the live
 * picture that its glass lies over, where there is one.
 */
@Composable
internal fun Sheet(
    shown: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier, dim: Float = Ios.SHEET_DIM, source: GraphicsLayer? = null, content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val lift = remember { Lift(scope, density) }
    val close by rememberUpdatedState(onClose)
    lift.close = { close() }
    LaunchedEffect(shown, lift.turn) { lift.go(shown) }
    val there by remember { derivedStateOf { lift.up.value > 0.002f } }
    if (!shown && !there) return
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        if (dim > 0f) Box(
            Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = dim * lift.up.value.coerceIn(0f, 1f)) }
                .then(if (shown) Modifier.pointerInput(Unit) { detectTapGestures { close() } } else Modifier)
        )
        Box(
            Modifier.onSizeChanged { lift.tall = it.height.toFloat().coerceAtLeast(1f) }
                // Moves by placement, so that its glass keeps lining up with what is behind it.
                .offset { IntOffset(0, lift.down.roundToInt()) }
                .nestedScroll(lift)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val caught = lift.catch()
                        while (awaitPointerEvent(PointerEventPass.Final).changes.any { it.pressed }) Unit
                        if (caught) lift.release()
                    }
                }
                .pointerInput(Unit) {
                    val finger = FingerSpeed()
                    detectVerticalDragGestures(
                        onDragStart = { finger.resetTracking() }, onDragEnd = { lift.let(finger.calculateVelocity().y) }, onDragCancel = { lift.let(0f) }
                    ) { change, amount ->
                        // On the screen and not on the sheet, which moves with the finger.
                        finger.addPosition(change.uptimeMillis, change.position + Offset(0f, lift.down))
                        change.consume()
                        lift.drag(amount)
                    }
                }
        ) {
            if (source == null) content() else CompositionLocalProvider(LocalGlassSource provides source, content = content)
        }
    }
}

/**
 * The one material of everything that slides up: the glass of the Dock and the menus, darker, so that white words on it can be read over a bright sky as well as
 * over dark leaves.
 */
@Composable
internal fun Modifier.sheetGlass(corner: Dp = Ios.SHEET_CORNER): Modifier =
    glass(corner, gel = false, haze = 24.dp, frost = true).background(Color(0xFF161618).copy(alpha = GlassMix.under(0.66f)))

/**
 * A sheet of dark glass at the foot of the screen, with a cross and its name. [high] is a share of the screen for one that holds a list of its own. Without it the
 * sheet is as high as what is in it, and scrolls when that is more than [most].
 */
@Composable
internal fun SheetCard(
    title: String, onClose: () -> Unit, most: Float = 460f, high: Float? = null, onBack: (() -> Unit)? = null, extra: @Composable () -> Unit = { },
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier.padding(horizontal = pt(8f)).padding(bottom = pt(8f)).fillMaxWidth().then(if (high != null) Modifier.fillMaxHeight(high) else Modifier).sheetGlass()
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(top = pt(16f), bottom = if (high == null) pt(22f) else 0.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = pt(16f)), verticalAlignment = Alignment.CenterVertically) {
            RoundSign(if (onBack != null) Signs.ChevronLeft else Signs.Close, if (onBack != null) "Back" else "Close", side = 40f, onClick = onBack ?: onClose)
            Text(
                title, color = Color.White, fontSize = ptText(20f), lineHeight = ptText(25f), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(horizontal = pt(12f)),
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            extra()
        }
        if (high != null) Column(Modifier.fillMaxWidth().weight(1f).padding(top = pt(14f)), content = content)
        else Column(Modifier.fillMaxWidth().heightIn(max = pt(most)).verticalScroll(rememberScrollState()).padding(horizontal = pt(20f)).padding(top = pt(16f)), content = content)
    }
}
