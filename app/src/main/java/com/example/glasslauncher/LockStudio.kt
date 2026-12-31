package com.example.glasslauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The way into the editor of lock screens. */
object Studio {
    private const val FROM_LOCK = "from_lock"
    private const val PLACE = "place"

    fun open(context: Context, fromLock: Boolean = false, place: String = "") = context.open(
        Intent(context, StudioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION).putExtra(FROM_LOCK, fromLock).putExtra(PLACE, place)
    )

    fun fromLock(intent: Intent?) = intent?.getBooleanExtra(FROM_LOCK, false) == true
    fun place(intent: Intent?) = intent?.getStringExtra(PLACE).orEmpty()
}

/** All lock screens side by side, and the editor for each. It only ever opens on a phone that is open, and is gone once that is locked. */
class StudioActivity : ComponentActivity() {
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    /** It hides the status bar and draws all of the screen itself, so nothing of what SKUI lays over other apps may lie over it. */
    override fun onResume() {
        super.onResume()
        Front.set(this, true)
    }

    override fun onPause() {
        Front.set(this, false)
        super.onPause()
    }

    /** Gone as soon as something else is on the screen, unless that is the choice of a photo. */
    override fun onStop() {
        super.onStop()
        if (photos == null && !busy && !isChangingConfigurations) finish()
    }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        super.onDestroy()
    }

    private var photos: ((List<String>) -> Unit)? = null
    private var busy by mutableStateOf(false)

    private val one = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> take(listOfNotNull(uri)) }
    private val many = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris -> take(uris) }

    private fun take(uris: List<android.net.Uri>) {
        val told = photos ?: return
        photos = null
        if (uris.isEmpty()) return
        busy = true
        thread {
            val names = uris.mapNotNull { LockDesigns.takeIn(it) }
            runOnUiThread {
                busy = false
                if (names.isNotEmpty()) told(names)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LauncherState.init(this)
        enableEdgeToEdge()
        // Android 8.0 alone does not let a see-through screen choose this.
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.O) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.statusBars())
        val fromLock = Studio.fromLock(intent)
        thread { LockDesigns.settle() }
        setContent {
            Feel {
                LockStudio(
                    fromLock = fromLock, place = Studio.place(intent), busy = busy,
                    onPick = { several, done ->
                        photos = done
                        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        if (several) many.launch(request) else one.launch(request)
                    },
                    onClose = {
                        // The gallery has grown back into the lock screen, which has been under it all the time.
                        finish()
                        @Suppress("DEPRECATION")
                        overridePendingTransition(0, if (fromLock) 0 else android.R.anim.fade_out)
                    }
                )
            }
        }
    }
}

/** The picture of [design], [across] pixels wide, first without and then with its subject. Until there is a new one the last stays. */
@Composable
internal fun rememberLook(design: LockDesign, across: Int, search: Boolean = false): LockLook? {
    val name = LockDesigns.name(design, across)
    val look by produceState(LockDesigns.ready(design, across), name, design.scene) {
        val there = LockDesigns.ready(design, across)
        if (there != null) {
            value = there
            return@produceState
        }
        val quick = withContext(Dispatchers.Default) { runCatching { LockDesigns.picture(design, across, search = false) }.getOrNull() }
        value = quick
        if (search && quick != null && quick.cut == null && design.scene.hasPhoto && design.depth) {
            withContext(Dispatchers.Default) { runCatching { LockDesigns.picture(design, across) }.getOrNull() }?.let { value = it }
        }
    }
    return look
}

/** How large the screen is that lock screens are drawn for. */
@Composable
internal fun screenSize(): Pair<Dp, Dp> {
    val wide = pt(Ios.SCREEN)
    return wide to wide * LockDesigns.tall
}

/**
 * A whole lock screen as it will look, on a screen of its full size. [behind] takes the place of its photo, which is [moving] while
 * fingers are on it, [part] puts frames around what can be changed, and [corners] draws the two buttons.
 */
@Composable
internal fun LockPreview(
    design: LockDesign, look: LockLook?, facts: LockFacts, modifier: Modifier = Modifier, cut: Boolean = true, moving: Boolean = false, behind: (@Composable BoxScope.() -> Unit)? = null,
    low: (@Composable () -> Unit)? = null, part: @Composable (LockPart, @Composable () -> Unit) -> Unit = { _, content -> content() },
    corners: @Composable BoxScope.() -> Unit = { CornerPair(design, Modifier.align(Alignment.BottomCenter), onTap = null) }
) {
    val room = remember { GlassRoom() }
    val shade = shadeOf(look, design)
    val photo = remember(look, shade, moving) { GlassPhoto(look?.backdrop?.takeIf { !moving }, look?.frosted?.takeIf { !moving }, look?.light ?: 0.3f, room, shade, soft = look?.soft?.takeIf { !moving }) }
    Box(modifier.fillMaxSize().onPlaced { room.at = it }) {
        if (behind != null) behind() else ScenePhoto(look)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = shade)))
        CompositionLocalProvider(LocalGlassPhoto provides photo) {
            val under = !design.low && (design.widgets.isNotEmpty() || low != null)
            LockHead(
                design, facts, null, { 1f }, if (cut && design.depth && (design.widgets.isEmpty() || design.low)) look?.cut else null,
                Modifier.padding(start = pt(Ios.CARD_SIDE), end = pt(Ios.CARD_SIDE), top = maxOf(pt(Ios.CLOCK_TOP - 13f), rememberTopInset() + 10.dp)), under, part
            )
            if (design.low) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = pt(Ios.WIDGETS_LOW))) {
                if (low != null) low() else if (design.widgets.isNotEmpty()) WidgetRow(design.widgets, facts, Color(clockInk(design.color, design.strength)))
            }
            corners()
            HomeBar(Modifier.align(Alignment.BottomCenter))
        }
    }
}

/** How much darker the photo is made behind the words, on the lock screen itself just as here. */
internal fun shadeOf(look: LockLook?, design: LockDesign): Float {
    val words = if (look == null) 0.15f else (0.5f * look.light - 0.08f).coerceIn(0f, 0.4f)
    val home = LauncherState.prefs
    // Where Home has the same photo, that is already a little darker.
    return if (design.home == HomeSide.Pair && !home.wallpaperBlur) 1f - (1f - words) * (1f - home.wallpaperDim) else words
}

@Composable
internal fun ScenePhoto(look: LockLook?) {
    if (look != null) Image(look.photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    // The phone's own wallpaper, which Android shows to no app, or a picture that is still being made.
    else Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3E5573), Color(0xFF1B2433)))))
}

/** Home as it will look: its picture, with places for icons and a Dock. */
@Composable
internal fun HomePreview(picture: ImageBitmap?) {
    Box(Modifier.fillMaxSize().background(Color(0xFF1B2433))) {
        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Canvas(Modifier.fillMaxSize()) {
            val unit = size.width / Ios.SCREEN
            val side = Ios.ICON * unit
            val step = (size.width - 2 * 24f * unit - side) / 3f
            val round = CornerRadius(side * 0.26f)
            for (row in 0 until 6) for (column in 0 until 4) {
                drawRoundRect(Color.White.copy(alpha = 0.3f), Offset(24f * unit + column * step, (92f + row * 100f) * unit), Size(side, side), round)
            }
            val dock = Size(size.width - 24f * unit, 96f * unit)
            val top = size.height - dock.height - 14f * unit
            drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(12f * unit, top), dock, CornerRadius(36f * unit))
            for (column in 0 until 4) drawRoundRect(Color.White.copy(alpha = 0.4f), Offset(27f * unit + column * (step - 2f * unit), top + 16f * unit), Size(side, side), round)
        }
    }
}

@Composable
internal fun rememberHomePicture(design: LockDesign, across: Int): ImageBitmap? {
    val picture by produceState<ImageBitmap?>(null, LockDesigns.name(design, across), design.home, design.homeHue, design.homePhoto) {
        value = withContext(Dispatchers.Default) { runCatching { LockDesigns.homePicture(design, across)?.asImageBitmap() }.getOrNull() }
    }
    return picture
}

/** Something drawn for the whole screen, shown [wide] across. */
@Composable
internal fun Mini(wide: Dp, modifier: Modifier = Modifier, round: Dp = wide * 0.13f, content: @Composable () -> Unit) {
    val (full, high) = screenSize()
    val scale = wide / full
    Box(modifier.size(wide, high * scale).clip(RoundedCornerShape(round))) {
        Box(
            Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).size(full, high).graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        ) { content() }
    }
}

/** A round button of dark glass, or a longer one with words. */
@Composable
internal fun PillButton(words: String, modifier: Modifier = Modifier, fill: Color = Color.White.copy(alpha = 0.18f), ink: Color = Color.White, onClick: () -> Unit) {
    Box(
        modifier.height(pt(44f)).clip(CircleShape).background(fill).clickable(onClick = onClick).padding(horizontal = pt(20f)), contentAlignment = Alignment.Center
    ) { Text(words, color = ink, fontSize = ptText(17f), lineHeight = ptText(22f), fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

@Composable
internal fun RoundSign(icon: ImageVector, label: String, modifier: Modifier = Modifier, side: Float = 44f, fill: Color = Color.White.copy(alpha = 0.18f), ink: Color = Color.White, onClick: () -> Unit) {
    Box(
        modifier.size(pt(side)).clip(CircleShape).background(fill).clickable(onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center
    ) { Icon(icon, null, Modifier.size(pt(side * 0.5f)), ink) }
}

private const val CARD = 0.68f

/** What the studio shows: the row of cards, or something that lies over it. */
private sealed interface Place {
    data object Cards : Place
    data object Adding : Place
    class Lock(val design: LockDesign, val new: Boolean) : Place
    class Home(val design: LockDesign) : Place
}

/**
 * The gallery that holding the lock screen opens on iOS: the lock screen shrinks to a card, with its neighbors beside it.
 * Swiping goes through them, a tap takes one, swiping one up deletes it, Customize edits it, and + makes another.
 */
@Composable
internal fun LockStudio(fromLock: Boolean, place: String, busy: Boolean, onPick: (Boolean, (List<String>) -> Unit) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val designs = LockDesigns.all
    val facts = rememberLockFacts(designs)
    var over by remember { mutableStateOf<Place>(if (place == "add") Place.Adding else Place.Cards) }
    // 0 is a lock screen that fills the screen, 1 the row of cards.
    val apart = remember { Animatable(if (fromLock) 0f else 1f) }
    val at = remember { Animatable(designs.indexOfFirst { it.id == LockDesigns.now.id }.coerceAtLeast(0).toFloat()) }
    // How far the card in the middle has been pushed up, as a share of the button that waits under it.
    val rise = remember { Animatable(0f) }
    // Customize has taken the card apart into its Lock Screen and its Home Screen.
    val split = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    var focusing by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val (full, high) = screenSize()
    val density = LocalDensity.current
    val step = with(density) { (full * CARD + pt(18f)).toPx() }
    val lifted = with(density) { pt(104f).toPx() }
    val current = at.value.roundToInt().coerceIn(designs.indices)
    val latest by rememberUpdatedState(designs)

    LaunchedEffect(Unit) {
        // Its first frames are the lock screen itself.
        withFrameNanos { }
        if (fromLock) apart.animateTo(1f, iosFloat(0.42f, 0.84f))
    }

    fun back() {
        when {
            over != Place.Cards -> over = Place.Cards
            focusing -> focusing = false
            split.value > 0.5f -> scope.launch { split.animateTo(0f, iosFloat(0.4f, 0.86f)) }
            rise.value > 0.5f -> scope.launch { rise.animateTo(0f, iosFloat(0.35f, 0.86f)) }
            fromLock -> closing = true
            else -> {
                // Settings lies under this, so there is no lock screen to grow back into.
                LockDesigns.choose(latest[at.value.roundToInt().coerceIn(latest.indices)].id)
                onClose()
            }
        }
    }
    BackHandler { back() }
    LaunchedEffect(closing) {
        if (!closing) return@LaunchedEffect
        val index = at.value.roundToInt().coerceIn(latest.indices)
        LockDesigns.choose(latest[index].id)
        launch { at.animateTo(index.toFloat(), iosFloat(0.3f, 0.9f)) }
        apart.animateTo(0f, iosFloat(0.4f, 0.9f))
        onClose()
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).onSizeChanged {
            size = it
            LockDesigns.measured(it.width, it.height)
        }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (closing || split.value > 0.5f || apart.value < 0.5f || over != Place.Cards || focusing) return@awaitEachGesture
                val from = at.value
                val rose = rise.value
                val speed = VelocityTracker()
                var way = 0
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    speed.addPosition(change.uptimeMillis, change.position)
                    val moved = change.position - down.position
                    if (way == 0 && moved.getDistance() > viewConfiguration.touchSlop) {
                        way = if (abs(moved.x) > abs(moved.y)) 1 else if (latest.size > 1) 2 else 3
                    }
                    if (way != 0) change.consume()
                    if (way == 1) {
                        val wanted = from - moved.x / step
                        val most = (latest.size - 1).toFloat()
                        // Past the first and the last it only gives a little.
                        val held = if (wanted < 0f) wanted * 0.35f else if (wanted > most) most + (wanted - most) * 0.35f else wanted
                        scope.launch { at.snapTo(held) }
                    } else if (way == 2) {
                        val wanted = rose - moved.y / lifted
                        scope.launch { rise.snapTo(if (wanted > 1f) 1f + (wanted - 1f) * 0.3f else wanted.coerceAtLeast(-0.12f)) }
                    }
                    if (!change.pressed) break
                }
                val fling = speed.calculateVelocity()
                if (way == 1) {
                    val target = (at.value - fling.x / step * 0.18f).roundToInt().coerceIn(from.roundToInt() - 1, from.roundToInt() + 1).coerceIn(latest.indices)
                    scope.launch { rise.animateTo(0f, iosFloat(0.35f, 0.9f)) }
                    scope.launch { at.animateTo(target.toFloat(), iosFloat(0.42f, 0.86f), -fling.x / step) }
                } else if (way == 2) {
                    val open = rise.value - fling.y / lifted * 0.12f > 0.5f
                    scope.launch { rise.animateTo(if (open) 1f else 0f, iosFloat(0.36f, 0.82f), -fling.y / lifted) }
                }
            }
        }
    ) {
        designs.forEachIndexed { index, design ->
            // Only the card in the middle and its neighbors can be seen.
            if (abs(index - at.value) > 1.6f) return@forEachIndexed
            key(design.id) {
                val look = rememberLook(design, if (index == current) LockDesigns.wide else 540)
                Box(
                    Modifier.align(Alignment.Center).wrapContentSize(unbounded = true).size(full, high).graphicsLayer {
                        val open = apart.value
                        val mine = index == current
                        val far = index - at.value
                        val small = 1f + (CARD - 1f) * open
                        val pair = if (mine) split.value else 0f
                        val scale = small + (0.44f - small) * pair
                        scaleX = scale
                        scaleY = scale
                        translationX = far * (step + (1f - open) * (this.size.width * 0.45f)) - pair * this.size.width * 0.235f
                        translationY = -high.toPx() * 0.028f * open - (if (mine) rise.value * lifted else 0f) + pair * high.toPx() * 0.02f
                        shape = RoundedCornerShape(pt55 * open.coerceIn(0f, 1f))
                        clip = open > 0.001f
                        alpha = if (mine) 1f else (open - split.value).coerceIn(0f, 1f)
                    }.pointerInput(design.id) {
                        detectTapGestures {
                            if (closing || apart.value < 0.5f) return@detectTapGestures
                            if (split.value > 0.5f) {
                                over = Place.Lock(design, false)
                                return@detectTapGestures
                            }
                            if (rise.value > 0.5f) {
                                scope.launch { rise.animateTo(0f, iosFloat(0.35f, 0.86f)) }
                                return@detectTapGestures
                            }
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (index != at.value.roundToInt()) scope.launch { at.animateTo(index.toFloat(), iosFloat(0.42f, 0.86f)) } else closing = true
                        }
                    }.semantics { contentDescription = "Lock Screen ${index + 1}, ${design.scene.title}" }
                ) { LockPreview(design, look, facts) }
            }
        }

        // The Home Screen that belongs to the card comes out from behind it.
        val shown = designs[current]
        if (split.value > 0.01f) {
            val picture = rememberHomePicture(shown, 540)
            Box(
                Modifier.align(Alignment.Center).wrapContentSize(unbounded = true).size(full, high).graphicsLayer {
                    scaleX = 0.44f
                    scaleY = 0.44f
                    translationX = this.size.width * 0.235f * split.value
                    translationY = high.toPx() * (-0.028f + 0.02f)
                    shape = RoundedCornerShape(pt55)
                    clip = true
                    alpha = split.value.coerceIn(0f, 1f)
                }.pointerInput(shown.id) { detectTapGestures { if (split.value > 0.5f) over = Place.Home(shown) } }.semantics { contentDescription = "Customize Home Screen" }
            ) { HomePreview(picture) }
        }

        val chrome = Modifier.graphicsLayer { alpha = ((apart.value - 0.4f) / 0.5f).coerceIn(0f, 1f) }
        val whole by animateFloatAsState(if (split.value > 0.5f) 1f else 0f, iosFloat(0.3f, 1f), label = "pair_words")
        Text(
            shown.scene.title.uppercase(), color = Color.White.copy(alpha = 0.75f * (1f - whole) * (1f - rise.value).coerceIn(0f, 1f)), fontSize = ptText(13f), fontWeight = FontWeight.SemiBold, maxLines = 1,
            modifier = chrome.align(Alignment.TopCenter).padding(top = maxOf(rememberTopInset(), pt(44f)) + pt(8f))
        )
        Column(chrome.align(Alignment.TopCenter).graphicsLayer { alpha = whole }.padding(top = maxOf(rememberTopInset(), pt(44f)) + pt(56f)), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Customize Wallpaper", color = Color.White, fontSize = ptText(22f), lineHeight = ptText(28f), fontWeight = FontWeight.Bold)
            Text("Tap the Lock Screen or the Home Screen", color = Color.White.copy(alpha = 0.65f), fontSize = ptText(15f), lineHeight = ptText(20f))
        }
        if (split.value > 0.5f) Row(chrome.align(Alignment.BottomCenter).padding(bottom = pt(38f))) { PillButton("Cancel") { back() } }

        if (split.value < 0.5f && !closing && apart.value > 0.5f) {
            // Waits under the card that is pushed up.
            RoundSign(
                Icons.Rounded.Delete, "Delete this Lock Screen",
                chrome.align(Alignment.BottomCenter).padding(bottom = pt(112f)).graphicsLayer {
                    alpha = rise.value.coerceIn(0f, 1f)
                    scaleX = 0.5f + 0.5f * rise.value.coerceIn(0f, 1f)
                    scaleY = scaleX
                }, 58f, Color(0xFFFF453A)
            ) {
                if (rise.value < 0.5f) return@RoundSign
                val gone = latest[at.value.roundToInt().coerceIn(latest.indices)].id
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch {
                    rise.animateTo(9f, iosFloat(0.4f, 1f))
                    LockDesigns.remove(gone)
                    at.snapTo(at.value.coerceIn(0f, (LockDesigns.all.size - 1).toFloat()))
                    rise.snapTo(0f)
                }
            }
            Box(chrome.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = pt(26f)).padding(bottom = pt(38f))) {
                RoundSign(
                    Icons.Rounded.DarkMode, if (shown.focus) "Comes with Do Not Disturb, on" else "Comes with Do Not Disturb", Modifier.align(Alignment.CenterStart),
                    fill = if (shown.focus) Color(0xFF5E5CE6) else Color.White.copy(alpha = 0.18f)
                ) { focusing = true }
                PillButton("Customize", Modifier.align(Alignment.Center)) {
                    scope.launch { rise.animateTo(0f, iosFloat(0.3f, 0.9f)) }
                    scope.launch { split.animateTo(1f, iosFloat(0.42f, 0.84f)) }
                }
                RoundSign(Icons.Rounded.Add, "Add a new Lock Screen", Modifier.align(Alignment.CenterEnd), fill = Color(0xFF0A84FF)) { over = Place.Adding }
            }
        }

        if (fromLock && apart.value < 0.4f) {
            // What stands over every lock screen leaves as the card comes off, and is there again when it lies flat.
            val inset = rememberTopInset()
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - apart.value * 3f).coerceIn(0f, 1f) }) {
                IosStatusBar(inset, onNotifications = { }, onControls = { }, lead = StatusLead.Network, grabber = true)
                if (LauncherState.prefs.showIsland) DynamicIsland(Modifier.align(Alignment.TopCenter).padding(top = ((inset - 34.dp) / 2).coerceAtLeast(2.dp)), locked = true)
            }
        }

        if (focusing) FocusCard(shown, Modifier.align(Alignment.BottomCenter)) { focusing = false }

        val top = over
        Rising(top == Place.Adding) {
            AddScreen(facts, busy, onPick, onClose = { over = Place.Cards }) { over = Place.Lock(it, true) }
        }
        if (top is Place.Lock) key(top.design.id) {
            LockEditor(top.design, top.new, facts, onPick, onCancel = { over = if (top.new) Place.Adding else Place.Cards }) { done, home ->
                LockDesigns.put(done, on = true)
                scope.launch {
                    split.snapTo(0f)
                    at.snapTo(LockDesigns.all.indexOfFirst { it.id == done.id }.coerceAtLeast(0).toFloat())
                }
                over = if (home) Place.Home(done) else Place.Cards
            }
        }
        if (top is Place.Home) key(top.design.id) {
            HomeEditor(top.design, onPick, onCancel = { over = Place.Cards }) { done ->
                LockDesigns.put(done, on = LockDesigns.now.id == done.id)
                scope.launch { split.animateTo(0f, iosFloat(0.4f, 0.86f)) }
                over = Place.Cards
            }
        }
        if (LauncherState.prefs.showIsland && (!fromLock || apart.value >= 0.4f)) RestingIsland(Modifier.align(Alignment.TopCenter))
    }
}

/** The corner of an iPhone's screen, which its cards keep. */
private val pt55 = 53.dp

/** Slides [content] up over everything, and down again. */
@Composable
internal fun BoxScope.Rising(shown: Boolean, content: @Composable BoxScope.() -> Unit) {
    val up = remember { Animatable(0f) }
    LaunchedEffect(shown) { up.animateTo(if (shown) 1f else 0f, iosFloat(0.42f, 0.95f)) }
    if (!shown && up.value < 0.002f) return
    Box(Modifier.matchParentSize().graphicsLayer { translationY = (1f - up.value).coerceAtLeast(0f) * size.height }) { content() }
}

/** Ties a lock screen to Do Not Disturb, as iOS ties one to a Focus. */
@Composable
private fun FocusCard(design: LockDesign, modifier: Modifier, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { onClose() } })
    Column(
        modifier.padding(pt(10f)).fillMaxWidth().clip(RoundedCornerShape(pt(38f))).background(Color(0xFF1C1C1E)).pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = pt(20f), vertical = pt(20f))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Focus", color = Color.White, fontSize = ptText(20f), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            RoundSign(Icons.Rounded.Close, "Close", side = 32f, onClick = onClose)
        }
        Spacer(Modifier.height(pt(14f)))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(pt(22f))).background(Color.White.copy(alpha = 0.09f)).padding(pt(14f)), verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.DarkMode, null, Modifier.size(pt(26f)), Color(0xFF8E8CFF))
            Text("Do Not Disturb", color = Color.White, fontSize = ptText(17f), modifier = Modifier.padding(start = pt(12f)).weight(1f))
            IosSwitch(design.focus, "Comes with Do Not Disturb") { on -> LockDesigns.put(design.copy(focus = on), on = false) }
        }
        Text(
            "This Lock Screen and its Home Screen come up by themselves while Do Not Disturb is on.", color = Color.White.copy(alpha = 0.6f), fontSize = ptText(13.5f),
            lineHeight = ptText(18f), modifier = Modifier.padding(start = pt(6f), top = pt(10f), bottom = pt(14f))
        )
    }
}

/** A lock screen that does not exist yet. */
private fun fresh(scene: Scene) = LockDesign(System.currentTimeMillis(), scene)

/** The colors and emoji that a new lock screen may begin with. */
private val beginnings: List<Pair<String, List<LockDesign>>> = listOf(
    "Color" to listOf(0xFF3A7BD5 to 0, 0xFFD6409F to 2, 0xFFF76B15 to 0, 0xFF30A46C to 1, 0xFF8E4EC6 to 2, 0xFF12A594 to 0).map { (hue, style) ->
        LockDesign(0L, Scene.Tint, hue = hue.toInt(), style = style)
    },
    "Emoji" to listOf(Triple("🌻🍋", 0xFFFFB224, 1), Triple("🐶🐱🐰", 0xFF0EA5E9, 0), Triple("🍓🫐", 0xFFE5484D, 3), Triple("🌙⭐️", 0xFF5B5BD6, 4), Triple("🌵🌴", 0xFF30A46C, 2)).map { (emoji, hue, style) ->
        LockDesign(0L, Scene.Emoji, emoji = emoji, hue = hue.toInt(), style = style)
    }
)

/** "Add New Wallpaper": the kinds of lock screen on top, and some to begin with below. */
@Composable
private fun AddScreen(facts: LockFacts, busy: Boolean, onPick: (Boolean, (List<String>) -> Unit) -> Unit, onClose: () -> Unit, onMake: (LockDesign) -> Unit) {
    Column(Modifier.fillMaxSize().background(Color(0xFF111113)).pointerInput(Unit) { detectTapGestures { } }.verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().padding(start = pt(20f), end = pt(16f), top = maxOf(rememberTopInset(), pt(44f)) + pt(10f), bottom = pt(16f)), verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Add New Wallpaper", color = Color.White, fontSize = ptText(24f), lineHeight = ptText(30f), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
            RoundSign(Icons.Rounded.Close, "Close", side = 36f, onClick = onClose)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = pt(14f)), horizontalArrangement = Arrangement.SpaceBetween) {
            Kind(Icons.Rounded.PhotoLibrary, "Photos", Color(0xFF0A84FF)) { onPick(false) { names -> onMake(fresh(Scene.Photo).copy(photos = names.take(1))) } }
            Kind(Icons.Rounded.Shuffle, "Photo Shuffle", Color(0xFF5E5CE6)) { onPick(true) { names -> onMake(fresh(Scene.Shuffle).copy(photos = names)) } }
            Kind(Icons.Rounded.EmojiEmotions, "Emoji", Color(0xFFFF9F0A)) { onMake(fresh(Scene.Emoji).copy(emoji = "🌻🍋", hue = 0xFFFFB224.toInt(), style = 1)) }
            Kind(Icons.Rounded.WbSunny, "Weather", Color(0xFF32ADE6)) { onMake(fresh(Scene.Weather)) }
            Kind(Icons.Rounded.Palette, "Color", Color(0xFFFF375F)) { onMake(fresh(Scene.Tint)) }
        }
        Text(
            if (busy) "Getting your photos ready…" else "", color = Color.White.copy(alpha = 0.7f), fontSize = ptText(14f), lineHeight = ptText(18f),
            modifier = Modifier.padding(start = pt(20f), top = pt(12f))
        )
        val weather = LockDesign(0L, Scene.Weather, line = "weather", widgets = listOf("weather", "rain", "sun", "humidity"))
        (listOf("Weather" to listOf(weather)) + beginnings).forEach { (title, list) ->
            Text(title, color = Color.White, fontSize = ptText(20f), lineHeight = ptText(26f), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = pt(20f), top = pt(14f), bottom = pt(10f)))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = pt(20f)), horizontalArrangement = Arrangement.spacedBy(pt(12f))) {
                list.forEach { design ->
                    val look = rememberLook(design, 270)
                    Mini(pt(116f), Modifier.clickable { onMake(design.copy(id = System.currentTimeMillis())) }.semantics { contentDescription = "$title wallpaper" }) {
                        LockPreview(design, look, facts)
                    }
                }
            }
            if (title == "Weather" && LauncherState.prefs.siriCity.isBlank()) Text(
                "For the weather where you are, name your city in SKUI Settings, Siri.", color = Color.White.copy(alpha = 0.6f), fontSize = ptText(13f), lineHeight = ptText(17f),
                modifier = Modifier.padding(start = pt(20f), end = pt(20f), top = pt(8f))
            )
        }
        Spacer(Modifier.height(pt(60f)))
    }
}

@Composable
private fun Kind(icon: ImageVector, name: String, color: Color, onClick: () -> Unit) {
    Column(Modifier.width(pt(70f)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(pt(54f)).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(pt(26f)), color) }
        Spacer(Modifier.height(pt(6f)))
        Text(name, color = Color.White, fontSize = ptText(11.5f), lineHeight = ptText(14f), textAlign = TextAlign.Center, maxLines = 2)
    }
}
