package com.example.glasslauncher

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.glasslauncher.jarvis.Reply
import com.example.glasslauncher.jarvis.Word
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A notification that has just come, or [jarvis] with something to say. [turn] tells two of the same apart. */
internal class Banner(val notice: Notice, val turn: Int, val jarvis: Word? = null)

/** The notification that is shown over whatever is on the screen, until it goes by itself, is sent away or is opened. */
internal object Banners {
    var now by mutableStateOf<Banner?>(null)
        private set
    private var turns = 0

    /** SKUI can lay them over Samsung's, and see how large those are. Two of the same would be worse than none, so without both there are none. */
    val ready: Boolean get() = EdgeService.running != null && PanelHands.running != null && LauncherState.prefs.edgePanels

    fun show(notice: Notice) {
        unanswered()
        // As with Android's, more of the same conversation changes the words and does not come in anew.
        now = Banner(notice, if (now?.notice?.key == notice.key) turns else ++turns)
    }

    /** Jarvis goes without having been answered, pushed away or not. Whoever does that may only be busy. If he was answered before, that is what counts. */
    private fun unanswered() = now?.jarvis?.let { Jarvis.replied(it, Reply.Silence) }

    /** Jarvis says something. He waits for nobody: if a notification is there already, he says nothing. */
    fun say(word: Word, text: String): Boolean {
        if (now != null) return false
        now = Banner(Notice("jarvis", "", "Jarvis", null, "Jarvis", text, System.currentTimeMillis(), null, null, emptyList(), true, false, false), ++turns, word)
        return true
    }

    fun gone(key: String? = null) {
        if (key != null && now?.notice?.key != key) return
        unanswered()
        now = null
    }
}

/** What Home looks like behind the status bar right now, for the windows that lie over it and have to match. */
internal object HomeFace {
    /** Only the wallpaper is there: nothing is open, softened or being edited. */
    var plain by mutableStateOf(false)
    /** Its Notification Center covers all of it, with the picture of the lock screen. */
    var noted by mutableStateOf(false)
    /** How high its status bar is. */
    var bar by mutableStateOf(36.dp)

    /** Whether a pull from the top may open a panel over Home right now, and what Home looks like at this moment. Set while there is a Home. */
    var free: (() -> Boolean)? = null
    var whole: (suspend () -> ImageBitmap?)? = null

    /** A panel of SKUI Panels lies over Home. */
    var covered by mutableStateOf(false)
        private set
    private var uncoveredAt = -10_000L

    fun cover(on: Boolean) {
        if (covered && !on) uncoveredAt = SystemClock.uptimeMillis()
        covered = on
    }

    /** The Home button only puts such a panel away. By the time Home hears of it, the panel may have gone already. */
    val wasCovered: Boolean get() = covered || SystemClock.uptimeMillis() - uncoveredAt < 700L
}

private const val STAYS = 5200L

/** He asks something, and that takes longer to read and to answer. */
private const val JARVIS_STAYS = 12_000L

/**
 * The banner of iOS 27: it slides in from the left, waits a few seconds and goes up again. Pushed up or to the right it goes at once, and pulled down it opens
 * up for an answer. [least] is how high it has to be to cover Samsung's, and [covering] whether that one is still there. [screen] is the size of the whole screen.
 */
@Composable
internal fun BannerStage(
    banner: Banner?, overHome: Boolean, least: Dp, covering: () -> Boolean, screen: IntSize, onTall: (Int) -> Unit, onLarge: (Boolean) -> Unit, onOpen: (Notice) -> Unit, onGone: (Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf<Banner?>(null) }
    val large = remember { mutableStateOf(false) }
    // Jarvis has had his answer.
    var heard by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    // In widths of the screen, and in pixels.
    val across = remember { Animatable(-1.1f) }
    val pulled = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var tall by remember { mutableStateOf(0) }
    val latestGone by rememberUpdatedState(onGone)
    val latestCovering by rememberUpdatedState(covering)

    suspend fun up() {
        pulled.animateTo(Offset(pulled.value.x, -(tall + 60f)), iosSpring(0.34f, 1f))
        shown = null
    }
    LaunchedEffect(banner?.turn, banner == null) {
        if (banner == null) {
            if (shown != null) up()
            return@LaunchedEffect
        }
        large.value = false
        heard = false
        // On a phone that lies on its side its window is no wider than the banner, so it comes from above there.
        val lying = screen.width > screen.height
        across.snapTo(if (lying) 0f else -1.1f)
        pulled.snapTo(if (lying) Offset(0f, -screen.height * 0.4f) else Offset.Zero)
        shown = banner
        if (lying) pulled.animateTo(Offset.Zero, iosSpring(0.42f, 0.86f)) else across.animateTo(0f, iosSpring(0.42f, 0.86f))
    }
    LaunchedEffect(banner) { if (banner != null && shown?.turn == banner.turn) shown = banner }
    LaunchedEffect(large.value) { onLarge(large.value) }
    LaunchedEffect(shown?.turn, held, large.value, heard) {
        if (shown == null || held || large.value || heard) return@LaunchedEffect
        val jarvis = shown?.jarvis
        delay(if (jarvis != null) JARVIS_STAYS else STAYS)
        // Samsung's may stay longer than usual, and must not come to light.
        var more = 0
        while (jarvis == null && latestCovering() && more++ < 28) delay(150L)
        up()
        latestGone(false)
    }
    val one = shown ?: return
    val density = LocalDensity.current
    val room = remember { GlassRoom() }
    val photo = remember(LauncherState.backdrop, LauncherState.soft, LauncherState.prefs.wallpaperDim) {
        GlassPhoto(LauncherState.backdrop, LauncherState.frosted, LauncherState.light, room, dim = LauncherState.prefs.wallpaperDim, soft = LauncherState.soft)
    }
    Box(Modifier.fillMaxSize()) {
        // Stands for the whole screen, so that the glass knows which part of the wallpaper is behind it.
        Box(
            with(density) {
                Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset(y = -BannerPlace.top).requiredSize(screen.width.toDp(), screen.height.toDp()).onGloballyPositioned { room.at = it }
            }
        )
        CompositionLocalProvider(
            LocalGlassPhoto provides (if (overHome) photo else null)
        ) {
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 9.dp)
                    .onSizeChanged {
                        tall = it.height
                        onTall(it.height)
                    }
                    .offset { IntOffset((across.value * screen.width + pulled.value.x).roundToInt(), pulled.value.y.roundToInt()) }
                    .semantics { contentDescription = if (one.jarvis != null) "Jarvis" else "Notification from ${one.notice.appName}" }
                    .pointerInput(Unit) {
                        val speeds = FingerSpeed()
                        var gone = Offset.Zero
                        fun back() = scope.launch { pulled.animateTo(Offset.Zero, iosSpring(0.36f, 0.82f)) }
                        detectDragGestures(
                            onDragStart = {
                                speeds.resetTracking()
                                gone = Offset.Zero
                                held = true
                            },
                            onDragCancel = {
                                held = false
                                back()
                            },
                            onDragEnd = {
                                held = false
                                val speed = speeds.calculateVelocity()
                                val far = gone + Offset(speed.x, speed.y) * 0.12f
                                when {
                                    far.y < -26.dp.toPx() && abs(far.y) > abs(far.x) -> scope.launch {
                                        up()
                                        latestGone(true)
                                    }
                                    far.x > 96.dp.toPx() && far.x > abs(far.y) -> scope.launch {
                                        pulled.animateTo(Offset(size.width * 1.15f, 0f), tween(170))
                                        shown = null
                                        latestGone(true)
                                    }
                                    else -> {
                                        if (far.y > 24.dp.toPx() && far.y > abs(far.x) && shown?.jarvis == null) large.value = true
                                        back()
                                    }
                                }
                            }
                        ) { change, amount ->
                            speeds.addPosition(change.uptimeMillis, change.position)
                            change.consume()
                            gone += amount
                            // It gives freely only where it can go.
                            val x = if (gone.x > 0f) gone.x else rubber(gone.x, size.width * 0.5f)
                            val y = if (gone.y < 0f) gone.y else rubber(gone.y, 120.dp.toPx())
                            scope.launch { pulled.snapTo(if (abs(gone.x) > abs(gone.y)) Offset(x, 0f) else Offset(0f, y)) }
                        }
                    }
            ) {
                val solid = if (overHome && LauncherState.backdrop != null) null else Color(0xFF2C2C2F)
                if (one.jarvis != null) JarvisCard(
                    one.jarvis, one.notice.text, solid,
                    onReply = {
                        heard = true
                        Jarvis.replied(one.jarvis, it)
                    },
                    onDone = {
                        scope.launch {
                            up()
                            latestGone(false)
                        }
                    }
                ) else NoticeCard(
                    one.notice, System.currentTimeMillis(), previews = true, count = 1, actions = true, onTap = { onOpen(one.notice) }, onAction = { act ->
                        act()
                        onGone(true)
                    }, opened = large, least = least,
                    solid = solid
                )
            }
        }
    }
}

/**
 * SKUI's own status bar once more, over Samsung's, for the moments in which Android draws something of its own there although Home has asked for that bar to
 * be away: the pill that fills as the phone begins to charge, and the clock that comes along with a notification. Behind it stands the very part of the
 * wallpaper that is there anyway, and the island keeps its place between the two halves.
 */
@Composable
internal fun BarCover(picture: ImageBitmap, screen: IntSize, dim: Float, height: Dp, noted: Boolean = false) {
    var frame by remember { mutableLongStateOf(0L) }
    // The island may be on its way to another size.
    LaunchedEffect(Unit) { while (true) withFrameNanos { frame = it } }
    fun ContentDrawScope.half(from: Float, to: Float, content: ContentDrawScope.() -> Unit) = clipRect(from, 0f, to, size.height) {
        val scale = maxOf(screen.width / picture.width.toFloat(), screen.height / picture.height.toFloat())
        drawImage(
            picture, dstOffset = IntOffset(((screen.width - picture.width * scale) / 2f).roundToInt(), ((screen.height - picture.height * scale) / 2f).roundToInt()),
            dstSize = IntSize((picture.width * scale).roundToInt(), (picture.height * scale).roundToInt())
        )
        drawRect(Color.Black.copy(alpha = dim))
        this@half.content()
    }
    Box(
        Modifier.fillMaxWidth().fillMaxHeight().graphicsLayer { alpha = if (HomeFace.plain || HomeFace.noted || LockScreen.still) 1f else 0f }.drawWithContent {
            if (frame < 0L) return@drawWithContent
            val hole = IslandRoom.bounds.takeIf { it.width > 0f } ?: Rect(size.width / 2f, 0f, size.width / 2f, 0f)
            half(0f, hole.left - 1f) { drawContent() }
            half(hole.right + 1f, size.width) { drawContent() }
        }
    ) {
        IosStatusBar(height, onNotifications = { }, onControls = { }, lead = if (noted) StatusLead.Network else StatusLead.Time)
    }
}
