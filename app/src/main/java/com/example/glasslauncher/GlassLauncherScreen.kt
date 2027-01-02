package com.example.glasslauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.RectF
import android.media.AudioManager
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val COLUMNS = GRID_COLUMNS
private const val ROWS = GRID_ROWS
private const val UNLOCK_DONE = 10f

/** How many steps back Undo goes. */
private const val STEPS_BACK = 24

/** One clock drives every icon after an unlock, each at its own pace, rather than 28 timers. */
private class UnlockMotion(val hidden: Boolean, val seconds: () -> Float, val centre: () -> Offset)

/**
 * An app's icon on its way to becoming the whole screen, or coming back from it. [from] is where the
 * icon sits. Going out, it grows into a card that fills the screen, and Android fades the real window in
 * on top. Coming back, it drops from the middle of the screen into its place.
 */
private class LaunchCover(
    val app: InstalledApp, val from: Rect, val homeId: String?, val returning: Boolean,
    /** [from] is the island, which the app comes out of or goes into. */
    val island: Boolean = false,
    /** The cover of the music that it brings along from there. */
    val art: ImageBitmap? = null
)

/** A panel over the Home Screen. A finger can drive [progress] directly, and springs finish the move. */
private class Panel {
    val progress = Animatable(0f)
    var open by mutableStateOf(false)
    val showing by derivedStateOf { open || progress.value > 0.002f }
    /** How far it hangs below its place, from 0 to 1, while a finger pulls it. */
    val tug = Animatable(0f)
}

/**
 * Where App Library cards fly out from, and how far they have flown: 0 in the Dock, 1 in place. On a page
 * that is simply swiped to they never leave their places, and [shown] says how much of it is in view.
 *
 * Opened by a tap, with [open] saying which way, each card is on a spring of its own and only sets off a little later than the one before it, as on
 * iPadOS 27. While a finger has [held] of them they keep to the finger.
 */
private class Flight(
    val progress: () -> Float, val anchor: () -> Offset, val shown: () -> Float = progress, val open: (() -> Boolean)? = null, val held: () -> Boolean = { false }
) {
    /** How far the card at [index] is with everything at one common progress. */
    fun together(index: Int): Float {
        val late = 0.45f * (index % 8) / 7f
        return ((progress() - late) / (1f - late)).coerceIn(0f, 1.08f)
    }
}

/** How much later each card of the App Library sets off than the one before it. */
private const val CARD_AFTER_CARD = 20L

/** Apps of a category fly out of its card in this many milliseconds one after another, the outermost first, and come back in the opposite order. */
private const val APPS_APART = 33f

/** The bottom edge of the Notification Center sheet as it comes down, with the rounded corners of the screen. */
internal data class SheetEdge(val bottom: Float, val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        // The upper corners stay out of sight above the screen.
        Outline.Rounded(RoundRect(0f, -2f * corner, size.width, bottom, CornerRadius(corner)))
}

/** An app whose own menu is open in the App Library, and where it was held. */
private class LibraryPick(val app: InstalledApp, val place: Rect)

private enum class Pull { Controls, Notifications, Search }

/** Slides icons from their old place to their new one after the layout changes under them. */
internal class Reflow(private val scope: CoroutineScope) {
    class Slide {
        var place: Offset? = null
        var round = 0
        var shift by mutableStateOf(Offset.Zero)
        var job: Job? = null
    }

    private val slides = HashMap<String, Slide>()
    private var round = 0
    private var startedAt = 0L

    fun slide(id: String) = slides.getOrPut(id) { Slide() }

    /** Call just before changing the layout. */
    fun begin() {
        round++
        startedAt = SystemClock.uptimeMillis()
    }

    /** What is called [id] comes from [place] in this change, wherever it was before: out of the hand that carried it. */
    fun from(id: String, place: Offset) = slide(id).let { slide ->
        slide.job?.cancel()
        slide.shift = Offset.Zero
        slide.place = place
    }

    fun onPlaced(slide: Slide, place: Offset) {
        val before = slide.place
        slide.place = place
        if (slide.round == round) return
        slide.round = round
        // Later movement comes from page swipes, not from this change.
        if (before == null || SystemClock.uptimeMillis() - startedAt > 120L) return
        val from = before - place + slide.shift
        if (from.getDistance() < 2f) return
        slide.shift = from
        slide.job?.cancel()
        slide.job = scope.launch {
            animate(1f, 0f, animationSpec = iosFloat(0.42f, 0.8f)) { left, _ ->
                slide.shift = from * left
            }
        }
    }
}

/** An app that a second finger has added to the one being carried. It flies from [from] to its place under that one while [way] goes from 0 to 1. */
private class Gathered(val entry: Entry.App, val from: Offset) {
    val way = Animatable(0f)
}

/** Keeps content composed and measured, ready to appear without a hitch, but only shows it on demand. */
internal fun Modifier.placedWhen(shown: () -> Boolean): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { if (shown()) placeable.place(0, 0) }
}

@Composable
fun IosExactLauncherScreen(
    everyApp: List<InstalledApp>,
    defaultDockPackages: List<String>,
    unlockCycle: Int,
    /** How many seconds of the unlock had already passed when Home was let into it. */
    unlockFrom: Float,
    screenWasOff: Boolean,
    homeSignal: Int,
    returnSignal: Int,
    siri: SiriHost,
    onLaunchApp: (InstalledApp, android.graphics.Rect?) -> Unit,
    onAddWidget: (WidgetOffer, (Int) -> Unit) -> Unit,
    onConfigureWidget: (Int) -> Unit,
    onDismissSystemBar: () -> Unit,
    onPickWallpaper: () -> Unit
) {
    val context = LocalContext.current
    val prefs = LauncherState.prefs
    // Hidden apps are nowhere but in SKUI Settings.
    val installedApps = remember(everyApp, prefs.hiddenApps) { if (prefs.hiddenApps.isEmpty()) everyApp else everyApp.filter { it.key !in prefs.hiddenApps } }
    val wallpaper = LauncherState.wallpaper
    val frosted = LauncherState.frosted

    // How far a pull for Search has dragged the icons down, in pixels.
    val dip = remember { Animatable(0f) }
    val controls = remember { Panel() }
    val drawer = remember { Panel() }
    // Left of the first page, as on iOS.
    val today = remember { Panel() }
    var todayEditing by remember { mutableStateOf(false) }
    // The widget being chosen in the gallery is for Today View.
    var forToday by remember { mutableStateOf(false) }
    val notices = remember { Panel() }
    val noticeList = rememberLazyListState()
    val island = remember { mutableStateOf(false) }
    LaunchedEffect(returnSignal, wallpaper) { LauncherState.checkPhoneWallpaper(context) }
    val keyboardOwner = LocalFocusManager.current
    // True while Android is showing its own status bar after a pull from the very top.
    var systemBarUp by remember { mutableStateOf(false) }
    var libraryButton by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var editing by remember { mutableStateOf(false) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var menuId by remember { mutableStateOf<String?>(null) }
    // An app in the open folder whose menu is shown.
    var folderPick by remember { mutableStateOf<LibraryPick?>(null) }
    var widgetsTidied by remember { mutableStateOf(false) }
    // The widget sheet, for one app or, with an empty key, for all of them.
    var galleryKey by remember { mutableStateOf<String?>(null) }
    var editMenu by remember { mutableStateOf(false) }
    val grids = remember { HashMap<Int, LayoutCoordinates>() }
    // Pictures of the widgets, so that a carried widget looks like itself.
    val widgetLayers = remember { HashMap<String, GraphicsLayer>() }
    val lastTouch = remember { arrayOf(Offset.Zero) }
    // How much of the pages is there while one arrangement gives way to another.
    val swap = remember { Animatable(1f) }
    var layout by remember { mutableStateOf(LauncherState.store.layoutJson?.let { saved ->
        HomeLayout.load(saved, if (prefs.showClock) OwnWidget.Clock.entry(4 to 2, ClockSet(listOf(prefs.clockZoneA, prefs.clockZoneB)).text()) else null)
    }) }
    // What it was before each change since editing began, and what was undone.
    var undo by remember { mutableStateOf<List<HomeLayout>>(emptyList()) }
    var redo by remember { mutableStateOf<List<HomeLayout>>(emptyList()) }
    // How things lay when the icon now under the finger was picked up.
    var held by remember { mutableStateOf<HomeLayout?>(null) }
    var widgetToEdit by remember { mutableStateOf<String?>(null) }
    var pageEditor by remember { mutableStateOf(false) }
    var styling by remember { mutableStateOf(false) }

    var dragId by remember { mutableStateOf<String?>(null) }
    var mergeId by remember { mutableStateOf<String?>(null) }
    var dragPosition by remember { mutableStateOf(Offset.Zero) }
    var edgeDirection by remember { mutableIntStateOf(0) }
    // Apps carried along under it, in the order they were tapped, and how everything lay before any of this.
    var flock by remember { mutableStateOf<List<Gathered>>(emptyList()) }
    var before by remember { mutableStateOf<HomeLayout?>(null) }
    // An empty page after the last one, there while an icon is being carried to it.
    var spare by remember { mutableStateOf(false) }
    val places = remember { HashMap<String, LayoutCoordinates>() }
    var dockPlace by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }

    val appsByKey = remember(installedApps) { installedApps.associateBy { it.key } }
    val appOf by rememberUpdatedState(appsByKey)
    val dockGap = rememberDockGap()
    val iconPx = with(LocalDensity.current) { iconSide().toPx() }
    val latestIconPx by rememberUpdatedState(iconPx)
    val labelPx = with(LocalDensity.current) { pt(Ios.LABEL_WIDTH).toPx() }
    val onHomePages = remember(installedApps, prefs.showCopies) { homeApps(installedApps, prefs.showCopies) }

    fun widgetIds(of: HomeLayout?): Set<Int> =
        (of?.home.orEmpty() + of?.shelf.orEmpty().flatten() + of?.today.orEmpty()).filterIsInstance<Entry.Widget>().map { it.widgetId }.filter { it != 0 }.toSet()

    // Which of the saved layouts is shown here. Another one may have taken its place since, and that must not be written over.
    val loaded = remember { intArrayOf(LauncherState.layoutLoads) }
    fun save(next: HomeLayout) {
        layout = next
        if (loaded[0] != LauncherState.layoutLoads) return
        LauncherState.store.layoutJson = next.toJson()
    }

    /** Keeps a change. [from] is what Undo goes back to, when that is not simply what is shown now. */
    fun commit(wanted: HomeLayout, from: HomeLayout? = layout) {
        val next = wanted.tidy(LauncherState.prefs.freePlacement)
        if (editing && from != null && from != next) {
            undo = (undo + from).takeLast(STEPS_BACK)
            redo = emptyList()
        }
        // While editing, a widget that was removed can still come back.
        if (!editing) (widgetIds(layout) - widgetIds(next)).let { gone -> if (gone.isNotEmpty()) gone - HomeSets.widgetIds() else gone }.forEach { Widgets.delete(it) }
        save(next)
    }
    LaunchedEffect(editing) {
        if (editing || (undo.isEmpty() && redo.isEmpty())) return@LaunchedEffect
        val kept = widgetIds(layout)
        (undo + redo).flatMap { widgetIds(it) }.toSet().filter { it !in kept && it !in HomeSets.widgetIds() }.forEach { Widgets.delete(it) }
        undo = emptyList()
        redo = emptyList()
    }
    val placement = prefs.freePlacement
    LaunchedEffect(placement) { layout?.let { if (!placement) commit(it) } }

    // Never reconcile against the empty list shown while apps are still loading.
    LaunchedEffect(onHomePages) {
        // The first time, Home is arranged for its owner. That is then read from where it is kept, as any other change is.
        if (installedApps.isNotEmpty() && !HomeSets.begin(installedApps)) {
            val current = layout ?: HomeLayout.initial(onHomePages, defaultDockPackages)
            val since = LauncherState.store.startedAt
            // Told to, new apps wait in the App Library.
            val shy = if (HomeSets.closed) onHomePages.map { it.key }.toSet() else if (LauncherState.prefs.newAppsHome) emptySet() else onHomePages.filter { it.user == null && it.installedAt > since }.map { it.key }.toSet()
            commit(current.reconcile(onHomePages.map { it.key }, everyApp.map { it.key }, shy))
            if (!widgetsTidied) {
                widgetsTidied = true
                Widgets.keepOnly(widgetIds(layout) + HomeSets.widgetIds())
                withContext(Dispatchers.IO) { runCatching { PhotoPicks.tidy(context, listOfNotNull(layout?.toJson()) + HomeSet.entries.mapNotNull { HomeSets.layoutOf(it) }) } }
            }
        }
    }
    val resetsAtStart = remember { LauncherState.layoutResets }
    LaunchedEffect(LauncherState.layoutResets) {
        if (LauncherState.layoutResets != resetsAtStart && installedApps.isNotEmpty()) {
            commit(HomeLayout.initial(onHomePages, defaultDockPackages))
        }
    }

    val home = layout?.home.orEmpty()
    val dock = layout?.dock.orEmpty()
    val pages = remember(home, spare, dragId) {
        val packed = packHome(home).map { page -> page.filter { it.entry !is Entry.Gap } }
        // One empty page more to carry things to, until something else lies on it.
        packed + if (spare && packed.lastOrNull().orEmpty().any { it.entry.id != dragId }) listOf(emptyList()) else emptyList()
    }
    val latestPages by rememberUpdatedState(pages)
    val libraryPage = pages.size
    val latestLibraryPage by rememberUpdatedState(libraryPage)
    val pagerState = rememberPagerState(pageCount = { latestLibraryPage + 1 })
    val unlockClock = remember { Animatable(UNLOCK_DONE) }
    var playedCycle by remember { mutableIntStateOf(unlockCycle) }
    LaunchedEffect(unlockCycle) {
        if (playedCycle == unlockCycle) return@LaunchedEffect
        if (LauncherState.prefs.unlockAnimation) {
            unlockClock.snapTo(unlockFrom)
            // Most of it is over in a quarter of a second, so it must not start in the frames that waking up drops.
            withFrameNanos { }
            playedCycle = unlockCycle
            val length = (Unlock.LENGTH - unlockFrom) / LauncherState.prefs.animationSpeed
            unlockClock.animateTo(Unlock.LENGTH, tween((length * 1000).toInt(), easing = LinearEasing))
        }
        playedCycle = unlockCycle
        unlockClock.snapTo(UNLOCK_DONE)
    }
    // Zero until the clock has really started, so the finished screen never flashes first.
    val motion = remember(unlockCycle, screenWasOff, prefs.unlockAnimation) {
        UnlockMotion(
            hidden = screenWasOff && prefs.unlockAnimation,
            seconds = { if (playedCycle != unlockCycle && prefs.unlockAnimation) 0f else unlockClock.value },
            centre = { Offset(rootSize.width / 2f, rootSize.height / 2f) }
        )
    }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val taps = LocalTaps.current
    val density = LocalDensity.current.density
    val reflow = remember { Reflow(scope) }
    val pullTravel = with(LocalDensity.current) { 300.dp.toPx() }

    // The same for a panel of SKUI Panels, which is no part of this.
    LaunchedEffect(HomeFace.covered) { if (HomeFace.covered) keyboardOwner.clearFocus() }

    /** [velocity] is in panel lengths per second, so a flick carries straight into the spring. */
    fun show(panel: Panel, open: Boolean, velocity: Float = 0f) {
        // A page that is swiped to makes no sign.
        if (panel.open != open && panel !== today) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        // A keyboard left open by a search would cover the panel that is arriving.
        if (open) keyboardOwner.clearFocus()
        panel.open = open
        val speed = LauncherState.prefs.animationSpeed
        val motion = when {
            // Long enough to see the cards travel, with just a hint of overshoot on the way in.
            // What lies behind the cards, which themselves are each on their own way.
            panel === drawer -> if (open) iosFloat(0.42f, 1f, speed) else iosFloat(0.5f, 1f, speed)
            panel === today -> Motion.page()
            panel === controls -> if (open) Motion.appear() else Motion.vanish()
            open -> Motion.arrive()
            else -> Motion.leave()
        }
        scope.launch { panel.progress.animateTo(if (open) 1f else 0f, motion, velocity) }
        scope.launch { panel.tug.animateTo(0f, Motion.recoil()) }
    }

    // 0 on the icon pages, 1 on the App Library.
    val swiped = {
        (pagerState.currentPage + pagerState.currentPageOffsetFraction - (latestLibraryPage - 1)).coerceIn(0f, 1f)
    }

    // The same, whether the App Library was swiped to or opened from the Dock.
    val library = { maxOf(swiped(), drawer.progress.value).coerceIn(0f, 1f) }
    val dockCorner = {
        val button = libraryButton?.takeIf { it.isAttached }
        if (button != null) {
            button.positionInRoot() + Offset(button.size.width / 2f, button.size.height / 2f)
        } else {
            Offset(rootSize.width * 0.5f, rootSize.height * 0.93f)
        }
    }
    // On iPhone the App Library is one more page. The cards only fly in from a swipe if Settings asks for iPad's way.
    val flies = prefs.libraryFlight
    // Whatever is behind the icon pages: one's own place for apps, where nothing of Home is to be found.
    fun elsewhere() = drawer.open || today.open || pagerState.currentPage >= latestLibraryPage
    val todayPull = remember {
        TodayPull(
            first = { pagerState.currentPage == 0 && !editing && LauncherState.prefs.todayView }, far = { today.progress.value }, width = { rootSize.width.toFloat() },
            move = { to -> scope.launch(start = CoroutineStart.UNDISPATCHED) { today.progress.snapTo(to) } },
            settle = { speed -> show(today, today.progress.value + speed * 0.2f > 0.5f, speed) }
        )
    }
    val swipeFlight = remember(flies) { if (flies) Flight({ swiped() }, { dockCorner() }) else Flight({ 1f }, { dockCorner() }, { swiped() }) }
    var drawerHeld by remember { mutableStateOf(false) }
    LaunchedEffect(drawerHeld) {
        // Let go of and staying open, they are free again once they are all back in place.
        if (drawerHeld) snapshotFlow { drawer.open && drawer.progress.targetValue == 1f && drawer.progress.value > 0.998f || !drawer.showing }.first { it }
        drawerHeld = false
    }
    val drawerFlight = remember { Flight({ drawer.progress.value }, { dockCorner() }, open = { drawer.open }, held = { drawerHeld }) }

    // 1 while an app is opening over the Home Screen, springing back to 0 on return.
    val recede = remember { Animatable(0f) }
    // How far it is out of focus meanwhile. It comes back into focus sooner than into its place, and at once if an icon is seen flying home.
    val haze = remember { Animatable(0f) }
    // The wallpaper is a little larger behind an app, and draws back last.
    val paper = remember { Animatable(0f) }
    val grow = remember { Animatable(0f) }
    var cover by remember { mutableStateOf<LaunchCover?>(null) }
    val latestCover by rememberUpdatedState(cover)
    // What was opened last, once its card has been taken back although nobody has said yet whether it lies over all of Home.
    var parted by remember { mutableStateOf<LaunchCover?>(null) }
    val latestParted by rememberUpdatedState(parted)
    suspend fun Animatable<Float, AnimationVector1D>.rest() = animateTo(0f, if (this === haze) Motion.focus() else Motion.home())
    fun comeBack() {
        scope.launch { recede.rest() }
        scope.launch { haze.rest() }
        scope.launch { paper.animateTo(0f, Motion.drawsBack()) }
    }
    /** From where Home stands by the time it is let through behind a window that is closing: on its way back already, as the picture that stood in for it had it. */
    suspend fun standBack() {
        recede.snapTo(if (Voyage.home != null) 0.68f else 1f)
        haze.snapTo(if (Voyage.home != null) 0f else 1f)
        paper.snapTo(Voyage.home?.let { (Motion.paper((SystemClock.uptimeMillis() - it.born).toFloat()) - 1f) / Motion.PAPER } ?: 1f)
        comeBack()
    }
    var libraryPick by remember { mutableStateOf<LibraryPick?>(null) }
    var removing by remember { mutableStateOf<InstalledApp?>(null) }
    LaunchedEffect(returnSignal) { if (returnSignal > 0) standBack() }
    // Whatever becomes of the window that draws it, no icon stays away for longer than its flight.
    val landing = Voyage.home
    LaunchedEffect(landing) {
        if (landing == null) return@LaunchedEffect
        delay(1000L)
        if (Voyage.home === landing) Voyage.settle()
    }
    LaunchedEffect(unlockCycle) {
        cover = null
        parted = null
        grow.snapTo(0f)
        // The phone was locked over an app, so nobody has brought Home forward again.
        Voyage.settle()
        recede.snapTo(0f)
        haze.snapTo(0f)
        paper.snapTo(0f)
    }

    val folderLift = remember { FolderLift(scope, density) }
    // Read only while drawing, so moving a panel never rebuilds the screen. All of Home, wallpaper and Dock
    // included, goes out of focus behind an app, Control Center, Search or a folder.
    val covered = { maxOf(folderLift.up.value, haze.value, controls.progress.value).coerceIn(0f, 1f) }
    // The softened copy takes over early, while the difference is too small to see.
    val veil = { (covered() * 4f).coerceIn(0f, 1f) }
    // Behind the full blur, and behind Notification Center once it is down, nothing of Home can be seen. Its picture is kept up to date for the blur, but is not painted.
    val unseen by remember {
        derivedStateOf {
            LauncherState.wallpaper != null && (veil() >= 1f || (notices.progress.value >= 1f && controls.progress.value <= 0f))
        }
    }
    // Behind an app it also draws back a little.
    val sunk = { recede.value.coerceIn(0f, 1f) }
    val tipFits by remember {
        derivedStateOf { covered() < 0.01f && today.progress.value < 0.01f && notices.progress.value < 0.01f && menuId == null && pagerState.currentPage < latestLibraryPage && !editing }
    }

    // For the windows that lie over Home's status bar and have to match what is behind it.
    val plain by remember {
        derivedStateOf {
            covered() < 0.01f && notices.progress.value < 0.01f && library() < 0.01f && today.progress.value < 0.01f && drawer.progress.value < 0.01f && !editing && !siri.shown && galleryKey == null &&
                !pageEditor && !styling && removing == null && menuId == null
        }
    }
    val barTall = rememberTopInset()
    LaunchedEffect(plain, barTall) {
        HomeFace.bar = barTall
        HomeFace.plain = plain
    }
    val noted by remember { derivedStateOf { notices.progress.value > 0.985f } }
    // Whether the island lies on something nearly black, and needs a line around it to be seen.
    val dusk by produceState(false, wallpaper, prefs.wallpaperDim) {
        value = wallpaper?.let { picture -> withContext(Dispatchers.Default) { runCatching { darkAbove(LauncherState.smallWallpaper ?: picture.asAndroidBitmap()) * (1f - prefs.wallpaperDim) < NEARLY_BLACK }.getOrDefault(false) } } ?: false
    }
    LaunchedEffect(noted) { HomeFace.noted = noted }

    fun boundsOf(id: String): Rect? = places[id]?.takeIf { it.isAttached }?.boundsInRoot()

    /** Where the icon itself is, without its label, if it can be seen. */
    fun iconRect(id: String): Rect? {
        val place = places[id]?.takeIf { it.isAttached && it.size.width > 0 } ?: return null
        val half = latestIconPx / 2f
        // The icon stands at the top of its cell. Asked this way the answer is right also while Home is drawn smaller.
        val centre = place.localToRoot(Offset(place.size.width / 2f, half))
        return if (centre.x > 0f && centre.x < rootSize.width) Rect(centre.x - half, centre.y - half, centre.x + half, centre.y + half) else null
    }

    /** Home is drawn back a little while an app covers it. This is where something that is seen at [spot] now will come to rest. */
    fun atRest(spot: Offset): Offset {
        val middle = Offset(rootSize.width / 2f, rootSize.height / 2f)
        return middle + (spot - middle) * (1f / (1f - Motion.SINK * recede.value.coerceIn(0f, 1f)))
    }

    /** Where the island takes a window in: a little wider than it is empty, around the camera. */
    fun islandSeat(): Rect {
        val now = IslandRoom.bounds
        val wide = 63f * density
        val middle = rootSize.width / 2f
        val top = if (now.height > 0f) now.top else 6f * density
        return Rect(middle - wide, top, middle + wide, top + 36f * density)
    }

    /**
     * Brings the icon back from an app that has just been left, or from one that never opened. Android takes its time, up to several seconds, before it says that
     * Home is covered. Until 0.29.2 whatever was left sooner than that counted as never opened, and its icon had no way home. So [left] says that something was in front.
     */
    fun retreat(left: Boolean) {
        val out = cover ?: return
        if (!out.returning && !left) {
            // The app never covered Home, so the card simply shrinks back the way it came.
            IslandGate.inFront = null
            Voyage.settle()
            comeBack()
            scope.launch {
                grow.animateTo(0f, Motion.focus())
                if (cover === out) {
                    cover = null
                    parted = out
                }
            }
            return
        }
        // Only a Home that was stopped is sent on its way back by its own window.
        fun comesBack() {
            if (out.returning) comeBack() else scope.launch { standBack() }
        }
        if (Voyage.home != null) {
            // Its icon is on the way already, from where the window was let go.
            cover = null
            if (!out.returning) {
                comesBack()
                scope.launch { grow.snapTo(0f) }
            }
            return
        }
        // What it goes on doing takes it into the island, as on an iPhone. The phone shrinks the window itself, and a second
        // thing flying up beside it would only show that there are two hands at work.
        val inside = if (out.app.user == null) IslandGate.activityOf(out.app.packageName) else null
        if (inside != null) {
            IslandGate.take(inside)
            cover = null
            scope.launch { grow.snapTo(0f) }
            comesBack()
            return
        }
        // One UI does not always ask where to, and then says nothing of its window either. After a swipe there is one all the same, and it goes the same way. After the
        // Home button there is none to follow, and the icon sets off from the middle.
        val swiped = Settings.Secure.getInt(context.contentResolver, "navigation_mode", 0) == 2
        val target = out.homeId?.let { id -> iconRect(id)?.let { it.translate(atRest(it.center) - it.center) } }
            ?: out.from.takeIf { out.homeId == null && elsewhere() }
        cover = null
        if (target != null) Voyage.land(
            out.app, out.homeId,
            Landing(target, Size(rootSize.width.toFloat(), rootSize.height.toFloat()), led = swiped, LauncherState.prefs.animationSpeed, late = if (swiped) Landing.UNTOLD else 0f),
            listed = out.homeId == null && Spots.chosen?.key == out.app.key
        )
        comesBack()
        scope.launch { grow.snapTo(0f) }
    }

    /** Where the window of a closing app belongs: its icon, or the folder it is in, on the page in view. */
    fun homeOf(packageName: String, work: Boolean): Triple<InstalledApp, String?, Rect>? {
        fun mine(key: String) = key.substringBefore('/') == packageName && (appsByKey[key]?.user != null) == work
        val opened = cover
        if (elsewhere()) return opened?.takeIf { mine(it.app.key) }?.let { Triple(it.app, null, it.from) }
        val spots = (layout?.home.orEmpty() + layout?.dock.orEmpty()).filter { entry ->
            when (entry) {
                is Entry.App -> mine(entry.key)
                is Entry.Folder -> entry.keys.any { mine(it) }
                is Entry.Widget, is Entry.Break, is Entry.Gap -> false
            }
        }
        // The very icon that opened it first, for apps that have more than one.
        val (spot, seen) = spots.sortedByDescending { it.id == opened?.homeId }.firstNotNullOfOrNull { one -> iconRect(one.id)?.let { one to it } } ?: return null
        val app = when (spot) {
            is Entry.App -> appsByKey[spot.key]
            is Entry.Folder -> spot.keys.firstOrNull { mine(it) }?.let { appsByKey[it] }
            else -> null
        } ?: return null
        // The window should land where the icon will come to rest.
        val centre = atRest(seen.center)
        // In a folder it is as small as the pictures there are.
        val half = latestIconPx / if (spot is Entry.Folder) 7f else 2f
        return Triple(app, spot.id.takeIf { spot is Entry.App }, Rect(centre.x - half, centre.y - half, centre.x + half, centre.y + half))
    }
    val latestHomeOf by rememberUpdatedState(::homeOf)
    val latestIslandSeat by rememberUpdatedState(::islandSeat)
    DisposableEffect(Unit) {
        val answer: (ComponentName, UserHandle) -> RectF? = { app, user ->
            val work = user != Process.myUserHandle()
            val inside = if (work) null else IslandGate.activityOf(app.packageName)
            val home = if (inside != null) null else latestHomeOf(app.packageName, work)
            val seat = if (inside != null) latestIslandSeat().also { IslandGate.take(inside) } else home?.let { (whose, id, place) ->
                Voyage.land(
                    whose, id, Landing(place, Size(rootSize.width.toFloat(), rootSize.height.toFloat()), led = true, LauncherState.prefs.animationSpeed),
                    listed = id == null && elsewhere() && Spots.chosen?.key == whose.key
                )
                place
            }
            // Its icon is on another page, or nowhere. The window has no place to go to then, and Home comes up over it at once, before the phone lets it through.
            if (inside == null && home == null && !elsewhere()) Voyage.land(null, null, null)
            // One UI asks for this place and then goes its own way. Should it ever keep to it, its window and the icon end in the same place.
            seat?.let { RectF(it.left, it.top, it.right, it.bottom) }
        }
        Homecoming.placeOf = answer
        onDispose { if (Homecoming.placeOf === answer) Homecoming.placeOf = null }
    }

    // The phone stops drawing Home once an app covers it, so the way back is made ready then.
    val owner = LocalLifecycleOwner.current

    val loadsAtStart = remember { LauncherState.layoutLoads }
    LaunchedEffect(LauncherState.layoutLoads) {
        if (LauncherState.layoutLoads == loadsAtStart || installedApps.isEmpty()) return@LaunchedEffect
        // Another app's widget belongs to the phone it was put on, so a backup brings back only SKUI's own.
        val alive = (widgetIds(layout) + HomeSets.widgetIds()).filter { Widgets.info(it) != null }.toSet()
        // Another arrangement comes up softly where the one before was.
        val moves = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (moves) swap.animateTo(0f, tween(150)) else swap.snapTo(0f)
        loaded[0] = LauncherState.layoutLoads
        undo = emptyList()
        redo = emptyList()
        scope.launch { swap.animateTo(1f, tween(if (moves) 260 else 1)) }
        LauncherState.store.layoutJson?.let { HomeLayout.fromJson(it) }?.let { back ->
            fun whole(list: List<Entry>) = list.map { if (it is Entry.Widget && it.widgetId != 0 && it.widgetId !in alive) Entry.Gap("gap:" + it.id) else it }
            commit(back.copy(home = whole(back.home), shelf = back.shelf.map { whole(it) }).reconcile(onHomePages.map { it.key }, everyApp.map { it.key }, if (HomeSets.now.isEmpty()) emptySet() else onHomePages.map { it.key }.toSet()))
            if (pagerState.currentPage > 0 && pagerState.currentPage < latestLibraryPage) pagerState.scrollToPage(0)
        }
    }

    val latestRetreat by rememberUpdatedState(::retreat)
    DisposableEffect(owner) {
        val watcher = LifecycleEventObserver { _, event ->
            val out = latestCover
            if (event == Lifecycle.Event.ON_STOP) {
                // Nothing pulled down over Home is still there on the way back.
                island.value = false
                listOf(controls, notices).filter { it.showing }.forEach { panel ->
                    panel.open = false
                    scope.launch {
                        panel.progress.snapTo(0f)
                        panel.tug.snapTo(0f)
                    }
                }
            }
            if (event == Lifecycle.Event.ON_STOP) {
                (out ?: latestParted)?.let { cover = LaunchCover(it.app, it.from, it.homeId, returning = true, island = it.island) }
                parted = null
            } else if (event == Lifecycle.Event.ON_RESUME) {
                if (out != null) latestRetreat(true) else if (latestParted != null && Voyage.home != null) scope.launch { standBack() }
                parted = null
                // Whatever has happened meanwhile, a Home that is in front does not stay out of focus. Usually the way back has
                // begun by the second frame, and then there is nothing left to do.
                scope.launch {
                    repeat(2) { withFrameNanos { } }
                    if ((recede.targetValue != 0f || haze.targetValue != 0f) && cover?.returning != false) comeBack()
                }
            }
        }
        owner.lifecycle.addObserver(watcher)
        onDispose { owner.lifecycle.removeObserver(watcher) }
    }

    /** Opens [app] from its icon, from under the finger, or, with [go] as the way there, out of the island. */
    fun launch(app: InstalledApp, underFinger: Boolean = false, go: (() -> Unit)? = null, cleared: Boolean = false) {
        if (app.coming) return
        // One that came without its owner's finger waits for it, and only then grows out of its icon.
        if (Arrivals.asks(context, app)) {
            Arrivals.open(context, app) { launch(app, underFinger, go) }
            return
        }
        // One for money opens once SKUI's services are out of its way. Should Android not let go of them in time, it opens all the same.
        if (!cleared && Banks.stops(app.packageName, app.label)) {
            Banks.clear(context, app.packageName, app.label) { launch(app, underFinger, go, cleared = true) }
            return
        }
        val onHome = !elsewhere() && !controls.open && !notices.open && openFolderId == null
        val seat = if (onHome && !underFinger && go == null) iconRect(app.key) else null
        val half = latestIconPx / 2f
        // Opened from a list or a folder, it grows out of its icon there, or else from under the finger.
        val from = if (go != null) IslandRoom.bounds.takeIf { it.width > 0f } ?: islandSeat() else
            seat ?: Spots.choose(app.key, lastTouch[0]) ?: Rect(lastTouch[0].x - half, lastTouch[0].y - half, lastTouch[0].x + half, lastTouch[0].y + half)
        keyboardOwner.clearFocus()
        openFolderId = null
        menuId = null
        libraryPick = null
        folderPick = null
        val inLibrary = elsewhere()
        val art = if (go != null && app.user == null) PhoneFeed.media?.takeIf { it.packageName == app.packageName }?.art else null
        val card = LaunchCover(app, from, if (go == null && (seat != null || !inLibrary)) app.key else null, returning = false, island = go != null, art = art)
        cover = card
        parted = null
        HomePicture.empty = if (go == null && !inLibrary) from else null
        Splash.prepare(context, app)
        Gauge.begin(context)
        val opening = Motion.open()
        scope.launch { recede.animateTo(1f, opening) }
        scope.launch { haze.animateTo(1f, opening) }
        scope.launch { paper.animateTo(1f, opening) }
        scope.launch {
            grow.snapTo(0f)
            // Android 14 and later play their own animation for a new app, whatever a launcher asks for. SKUI's card stays over
            // that until the app has come to rest under it. Without SKUI Panels nothing of SKUI's can lie over another app, but the
            // app starts once the card fills most of the screen, which leaves little of the second animation to see.
            val above = Voyage.open(app, from, go != null, art) { grow.value }
            var started = false
            fun start() {
                if (started) return
                started = true
                above?.asked = SystemClock.uptimeMillis()
                IslandGate.inFront = app.packageName.takeIf { app.user == null }
                Splash.told(context, app)?.let { EdgeService.running?.expect(it) }
                if (go != null) go() else onLaunchApp(app, android.graphics.Rect(from.left.toInt(), from.top.toInt(), from.right.toInt(), from.bottom.toInt()))
            }
            // Android takes a quarter of a second at least until the app is there. With the card above everything it may begin with that right away.
            val soon = if (above != null) 0.1f else 0.62f
            grow.animateTo(1f, opening) { if (value > soon) start() }
            start()
            // Still on show after this long means a small window opened, or nothing did. Or Android has not said yet that Home is covered, and then nobody sees this.
            delay(1500L)
            if (cover === card && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) retreat(left = false)
        }
    }

    val latestLaunch by rememberUpdatedState<(InstalledApp) -> Unit> { launch(it, underFinger = true) }
    // The same one all the time, since whatever reads it would be drawn anew with each change.
    val opener = remember<(InstalledApp) -> Unit> { { app -> latestLaunch(app) } }

    /** Seats a new widget on the page being looked at, or as near to it as it fits. */
    fun addWidget(offer: WidgetOffer, size: Pair<Int, Int>, id: Int, toToday: Boolean) {
        val current = layout ?: return
        val widget = offer.own?.entry(size) ?: Entry.Widget("widget:" + UUID.randomUUID(), id, offer.key, offer.appName, size.first, size.second)
        if (toToday) {
            commit(current.today { it + widget })
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            return
        }
        val page = pagerState.currentPage.coerceIn(0, latestPages.lastIndex.coerceAtLeast(0))
        reflow.begin()
        // On a page with free cells it takes those. On a full one the icons make room for it at the top.
        val near = placeOn(current.home, widget, page)
        val fits = packHome(near).flatten().firstOrNull { it.entry.id == widget.id }?.page == page
        val next = current.copy(home = if (fits) near else placeAt(current.home, widget, page, 0, 0)).tidy(LauncherState.prefs.freePlacement)
        commit(next)
        val seat = packHome(next.home).flatten().first { it.entry.id == widget.id }
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            delay(80L)
            if (seat.page != pagerState.currentPage) pagerState.animateScrollToPage(seat.page)
        }
    }

    fun open(entry: Entry) {
        when (entry) {
            is Entry.Folder -> openFolderId = entry.id
            is Entry.App -> if (!editing) appsByKey[entry.key]?.let { launch(it) }
            is Entry.Widget -> if (!editing) appsByKey[entry.key]?.let { launch(it, underFinger = true) }
            is Entry.Break, is Entry.Gap -> Unit
        }
    }

    fun entryAt(position: Offset, except: String? = null): String? {
        val current = layout ?: return null
        return (current.home + current.dock)
            .map { it.id }
            .firstOrNull { it != except && boundsOf(it)?.contains(position) == true }
    }

    /** Whether a touch while editing is on the corner that resizes a widget. */
    fun onGrip(id: String, position: Offset): Boolean {
        val widget = layout?.find(id) as? Entry.Widget ?: return false
        if (sizesOf(context, widget).size < 2) return false
        val place = boundsOf(id) ?: return false
        val near = 50f * density
        return position.x > place.right - near && position.y > place.bottom - near - 14f * density
    }

    /** Where in the Dock an icon let go at [position] belongs, or null when that is not over the Dock. */
    fun dockIndex(position: Offset, others: Int): Int? {
        val place = dockPlace?.takeIf { it.isAttached }?.boundsInRoot() ?: return null
        if (!place.contains(position) || drawer.open || pagerState.currentPage >= latestLibraryPage) return null
        val slots = (others + 1).coerceAtMost(DOCK_SIZE)
        return ((position.x - place.left) / place.width.coerceAtLeast(1f) * slots).toInt().coerceIn(0, slots - 1)
    }

    /** What everything would look like if the thing carried were let go at [position], or null when it has no place there. */
    fun seatedAt(id: String, position: Offset): HomeLayout? {
        val base = held ?: return null
        val entry = base.find(id) ?: return null
        if (entry !is Entry.Widget) {
            val others = base.dock.count { it.id != id }
            dockIndex(position, others)?.let { return base.toDock(id, it) }
        }
        val page = pagerState.currentPage
        val grid = grids[page]?.takeIf { it.isAttached }?.boundsInRoot() ?: return null
        if (page >= latestLibraryPage || grid.width <= 0f || grid.height <= 0f) return null
        val w = if (entry is Entry.Widget) entry.w else 1
        val h = if (entry is Entry.Widget) entry.h else 1
        val x = ((position.x - grid.left) / grid.width * COLUMNS - w / 2f).roundToInt().coerceIn(0, (COLUMNS - w).coerceAtLeast(0))
        val y = ((position.y - grid.top) / grid.height * ROWS - h / 2f).roundToInt().coerceIn(0, (ROWS - h).coerceAtLeast(0))
        val next = base.place(id, page, x, y)
        return if (LauncherState.prefs.freePlacement) next else next.tidy(free = false)
    }

    /** A second finger has tapped the app [id] while another is being carried: it leaves its place and goes along, as on iOS. */
    fun gather(id: String) {
        val base = held ?: return
        val app = base.find(id) as? Entry.App ?: return
        val carried = dragId?.let { base.find(it) } ?: return
        if (carried is Entry.Widget || id == dragId) return
        val one = Gathered(app, iconRect(id)?.center ?: dragPosition)
        if (mergeId == id) mergeId = null
        val left = base.without(id)
        held = left
        flock = flock + one
        reflow.begin()
        layout = if (LauncherState.prefs.freePlacement) (layout ?: left).without(id) else seatedAt(carried.id, dragPosition) ?: left
        // The page stays, even with nothing left on it.
        if (packHome(layout?.home.orEmpty()).size <= pagerState.currentPage) spare = true
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch { one.way.animateTo(1f, iosFloat(0.42f, 0.82f)) }
    }

    /** What a folder made of these two would be called. */
    fun newFolder(vararg keys: String): String {
        val kinds = keys.mapNotNull { appsByKey[it] }.map { categoryOf(it.packageName, it.label, it.category) }
        return folderName(kinds, (layout?.home.orEmpty() + layout?.dock.orEmpty()).filterIsInstance<Entry.Folder>().map { it.name }.toSet())
    }

    fun drop(position: Offset) {
        val id = dragId ?: return
        val base = held
        val merging = mergeId
        val others = flock.map { it.entry }
        val was = before ?: base
        edgeDirection = 0
        mergeId = null
        val next = if (merging != null) base?.merge(id, merging, newFolder(merging, id)) else seatedAt(id, position)
        dragId = null
        held = null
        before = null
        flock = emptyList()
        spare = false
        if (base == null) return
        taps.play(Tap.Drop)
        reflow.begin()
        // They leave the finger for their places, instead of being there at once.
        val half = Offset(labelPx / 2f, latestIconPx / 2f)
        if (base.find(id) !is Entry.Widget) (others.map { it.id } + id).forEach { reflow.from(it, position - half) }
        commit((next ?: layout ?: base).follow(id, others), from = was)
        // A page that this left empty is gone, so the one being looked at may have another number now.
        val seat = layout?.let { packHome(it.home) }?.flatten()?.firstOrNull { it.entry.id == id }
        if (seat != null && seat.page != pagerState.currentPage && pagerState.currentPage < latestLibraryPage) scope.launch { pagerState.scrollToPage(seat.page) }
    }

    // A page that a finger has turned comes into its place with a light tap. One that turns by itself does so without.
    LaunchedEffect(Unit) {
        var turned = false
        launch { pagerState.interactionSource.interactions.collect { if (it is DragInteraction.Start) turned = true } }
        snapshotFlow { pagerState.settledPage }.drop(1).collect {
            if (turned) taps.play(Tap.Page)
            turned = false
        }
    }

    // While something is carried, the rest makes room for it as it would lie, or a folder starts to form under it.
    LaunchedEffect(dragId) {
        val id = dragId ?: return@LaunchedEffect
        val widget = held?.find(id) is Entry.Widget
        val app = held?.find(id) is Entry.App
        var hovering: String? = null
        var since = 0L
        var last = dragPosition
        while (true) {
            delay(24L)
            if (edgeDirection != 0 || pagerState.isScrollInProgress) {
                hovering = null
                mergeId = null
                continue
            }
            val now = SystemClock.uptimeMillis()
            val targetId = if (widget) null else entryAt(dragPosition, id)
            val target = targetId?.let { layout?.find(it) }
            // As on iOS most of an icon takes what is held over it into a folder, and only from its rim on does it step aside. A folder that has begun to form holds on a
            // little farther out than that. Until 0.29.2 it took a third of this, measured from the middle of the icon and its name together.
            val icon = targetId?.let { iconRect(it) }
            val reach = if (icon == null) 0f else icon.width * (if (mergeId == targetId) 0.62f else 0.44f)
            val onCentre = app && target != null && target !is Entry.Widget && icon != null && (dragPosition - icon.center).getDistance() < reach
            val wanted = if (onCentre) null else seatedAt(id, dragPosition)
            val spot = if (onCentre) "on $targetId" else wanted?.let { next ->
                val seat = packHome(next.home).flatten().firstOrNull { it.entry.id == id }
                if (seat == null) "dock ${next.dock.indexOfFirst { it.id == id }}" else "${seat.page} ${seat.x} ${seat.y}"
            }
            if (spot != hovering) {
                hovering = spot
                since = now
                mergeId = null
                continue
            }
            // What is only passed on the way to somewhere else stays where it is.
            val quick = (dragPosition - last).getDistance() > 9f * density
            last = dragPosition
            if (quick && target != null && since != 0L && mergeId == null) since = now
            if (spot == null || since == 0L) continue
            if (onCentre) {
                if (now - since > 260L && mergeId == null && targetId != null && held?.merge(id, targetId) != held) {
                    mergeId = targetId
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                continue
            }
            // Free cells are taken at once. Others step aside only for a finger that means it.
            if (now - since < (if (widget) 150L else if (target != null) 220L else 40L)) continue
            since = 0L
            if (wanted != null && wanted != layout) {
                reflow.begin()
                layout = wanted
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            val somethingOpen = HomeFace.wasCovered || controls.open || drawer.open || notices.open || today.open ||
                openFolderId != null || menuId != null || libraryPick != null || folderPick != null || removing != null || galleryKey != null || editing || widgetToEdit != null || pageEditor
            if (controls.open) show(controls, false)
            if (drawer.open) show(drawer, false)
            if (today.open) show(today, false)
            todayEditing = false
            if (notices.open) show(notices, false)
            openFolderId = null
            menuId = null
            libraryPick = null
            folderPick = null
            removing = null
            galleryKey = null
            widgetToEdit = null
            pageEditor = false
            editing = false
            if (!somethingOpen) pagerState.animateScrollToPage(0)
        }
    }

    // Holding a dragged icon at a screen edge turns the page.
    LaunchedEffect(edgeDirection) {
        while (edgeDirection != 0) {
            delay(650L)
            val next = pagerState.currentPage + edgeDirection
            // Past the last page lies a new one, unless this icon already has the last page to itself.
            val others = latestPages.lastOrNull().orEmpty().count { it.entry.id != dragId }
            if (next == latestLibraryPage && !spare && others > 0) {
                spare = true
                repeat(2) { withFrameNanos { } }
            }
            if (next !in 0 until latestLibraryPage) continue
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            // Runs on its own, because a finger that leaves the edge must not stop the page halfway.
            scope.launch { pagerState.animateScrollToPage(next, animationSpec = Motion.page()) }.join()
        }
    }

    DisposableEffect(siri) {
        siri.launch = { app, from ->
            // Without an icon to grow from, the app comes out of the drop.
            lastTouch[0] = from ?: Offset(rootSize.width / 2f, rootSize.width * 0.17f)
            launch(app, underFinger = from != null)
        }
        onDispose { siri.launch = null }
    }
    val latestApps by rememberUpdatedState(installedApps)
    DisposableEffect(Unit) {
        val open: (String, () -> Unit) -> Boolean = { packageName, go ->
            val app = latestApps.firstOrNull { it.packageName == packageName && it.user == null }
            // Over a panel there is nothing of Home for it to grow over.
            if (app == null || controls.showing || notices.showing) false else {
                launch(app, go = go)
                true
            }
        }
        IslandGate.release = open
        onDispose { if (IslandGate.release === open) IslandGate.release = null }
    }

    // Always handle Back so that a launcher never closes itself.
    BackHandler {
        when {
            widgetToEdit != null -> widgetToEdit = null
            pageEditor -> pageEditor = false
            styling -> styling = false
            galleryKey != null -> galleryKey = null
            removing != null -> removing = null
            libraryPick != null -> libraryPick = null
            notices.open -> show(notices, false)
            menuId != null -> menuId = null
            folderPick != null -> folderPick = null
            openFolderId != null -> openFolderId = null
            controls.open -> show(controls, false)
            drawer.open -> show(drawer, false)
            todayEditing -> todayEditing = false
            today.open -> show(today, false)
            editing -> editing = false
            pagerState.currentPage != 0 -> scope.launch { pagerState.animateScrollToPage(0) }
        }
    }

    // The bar's full height even while SKUI hides it, so the layout never jumps.
    val topInset = rememberTopInset()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { rootSize = it }
            .then(if (prefs.circuit) Modifier.feltByCircuit() else Modifier)
            .pointerInput(Unit) {
                // One place decides every downward pull, and sees the touch before the island or the
                // icons do. It commits early, ahead of the point where Android shows its own bar.
                val topStrip = 60.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (siri.shown) return@awaitEachGesture
                    val top = down.position.y < topStrip
                    lastTouch[0] = down.position
                    // Nobody has to wait for an icon that is still on its way.
                    if (Voyage.home != null) Voyage.settle()
                    entryAt(down.position)?.let { appOf[it] }?.let { Splash.prepare(context, it) }
                    // As on iOS 27, a pull that starts on the island itself is for Siri.
                    val onIsland = LauncherState.prefs.siriPull && down.position.y < 44.dp.toPx() && abs(down.position.x - size.width / 2f) < 58.dp.toPx()
                    // A live widget may scroll, so pulls that begin on one belong to it.
                    if (galleryKey != null || widgetToEdit != null || pageEditor || removing != null || libraryPick != null || (!top && !editing && (entryAt(down.position)?.let { id ->
                            (layout?.home?.firstOrNull { it.id == id } as? Entry.Widget)?.widgetId ?: 0
                        } ?: 0) > 0 && !controls.open && !drawer.open && !today.open && !notices.open)
                    ) return@awaitEachGesture
                    // Touching anything else folds an open island away. What happens on it is its own business.
                    if (island.value) {
                        if (IslandRoom.bounds.contains(down.position)) return@awaitEachGesture
                        // Over Control Center the dial and the flashlight stay, also while the panel is put away behind them.
                        if (!controls.showing) island.value = false
                    }
                    if (editing || controls.open || notices.open || openFolderId != null || menuId != null ||
                        ((drawer.open || today.open || pagerState.currentPage == latestLibraryPage) && !top)
                    ) return@awaitEachGesture

                    // A pull on a stack of widgets turns it.
                    if (!top && StackRoom.at(down.position)) return@awaitEachGesture
                    val right = down.position.x > size.width / 2
                    val pull = when {
                        right && (top || down.position.y < size.height * 0.3f) -> Pull.Controls
                        top -> Pull.Notifications
                        LauncherState.prefs.homePull == 1 -> Pull.Notifications
                        LauncherState.prefs.homePull == 2 -> return@awaitEachGesture
                        else -> Pull.Search
                    }
                    if (pull == Pull.Search) {
                        // As on iOS 27: the page comes down with the finger, and after a little way the island opens into the field of Search or Ask, with the
                        // finger still down. The page then slides on, until the Dock has left the screen. Once the finger lets go it springs back, and what
                        // the field suggests unfolds over it, with the keyboard.
                        val speeds = FingerSpeed()
                        var start = Float.NaN
                        var out = false
                        var far = 0f
                        try { while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                            val moved = change.position - down.position
                            if (start.isNaN()) {
                                // A long press or a sideways swipe owns this touch instead.
                                if (!change.pressed || editing || menuId != null || moved.y < -viewConfiguration.touchSlop ||
                                    (abs(moved.x) > viewConfiguration.touchSlop && abs(moved.x) > moved.y)
                                ) return@awaitEachGesture
                                if (moved.y <= viewConfiguration.touchSlop) continue
                                start = change.position.y
                            }
                            val taken = !change.pressed && change.isConsumed
                            speeds.addPosition(change.uptimeMillis, change.position)
                            change.consume()
                            val pulled = (change.position.y - start).coerceAtLeast(0f)
                            far = pulled
                            // If Android takes the touch away in the middle of a pull, the pull still counts.
                            if (!change.pressed) {
                                if (!out && pulled > 10.dp.toPx() && (taken || speeds.calculateVelocity().y > 420.dp.toPx())) siri.begin(typed = true)
                                break
                            }
                            if (!out && pulled > 62.dp.toPx()) {
                                out = true
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                siri.begin(typed = true, byPull = true)
                            }
                            if (out) scope.launch { dip.animateTo(112.dp.toPx() + rubber(pulled - 62.dp.toPx(), 44.dp.toPx()), iosFloat(0.3f, 0.9f)) }
                            else scope.launch { dip.snapTo(rubber(pulled, 130.dp.toPx())) }
                        } } finally {
                            // Also if the touch is taken away: the page never stays down, and the field never waits for a finger that has gone.
                            // Pushed back up again, it was not meant.
                            if (out) if (far < 20.dp.toPx()) siri.end() else siri.let()
                            if (!start.isNaN()) scope.launch { dip.animateTo(0f, iosFloat(0.44f, 0.84f)) }
                        }
                        return@awaitEachGesture
                    }
                    val panel = if (pull == Pull.Controls) controls else notices
                    // The notification cover stays under the finger; the others arrive over a shorter pull.
                    val travel = if (pull == Pull.Notifications) size.height.toFloat() else pullTravel
                    val tracker = FingerSpeed()
                    var claimed = false
                    var from = 0f
                    var base = 0f
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial)
                            .changes.firstOrNull { it.id == down.id } ?: break
                        val moved = change.position - down.position
                        if (!claimed) {
                            // A long press or a sideways swipe owns this touch instead.
                            if (!change.pressed || editing || menuId != null ||
                                moved.y < -viewConfiguration.touchSlop ||
                                (abs(moved.x) > viewConfiguration.touchSlop && abs(moved.x) > moved.y)
                            ) return@awaitEachGesture
                            if (moved.y <= viewConfiguration.touchSlop) continue
                            if (onIsland) {
                                change.consume()
                                context.openSiri(typed = true)
                                do {
                                    val rest = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                                    rest?.consume()
                                } while (rest?.pressed == true)
                                if (LauncherState.prefs.iosStatusBar) onDismissSystemBar()
                                return@awaitEachGesture
                            }
                            claimed = true
                            from = change.position.y
                            // Catches a panel that is still closing, instead of jumping back to the start.
                            base = panel.progress.value
                            if (top) systemBarUp = true
                            keyboardOwner.clearFocus()
                        }
                        val cancelled = !change.pressed && change.isConsumed
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        val reached = (base + (change.position.y - from) / travel).coerceAtLeast(0f)
                        val shown = reached.coerceAtMost(1f)
                        if (change.pressed) {
                            scope.launch {
                                panel.progress.snapTo(shown)
                                panel.tug.snapTo(tugFor((change.position.y - from) / travel))
                            }
                        } else {
                            val speed = if (cancelled) 0f else tracker.calculateVelocity().y / travel
                            // If Android takes the touch away mid-pull, the pull still counts.
                            val far = (reached - base) * travel / density
                            show(panel, cancelled || (if (base < 0.05f) pullOpens(far, speed * travel / density) else reached + speed * 0.2f > 0.3f), speed)
                        }
                        if (!change.pressed) break
                    }
                    if (systemBarUp) {
                        scope.launch {
                            onDismissSystemBar()
                            delay(450L)
                            systemBarUp = false
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                val edge = 28.dp.toPx()
                val tappedAt = longArrayOf(0L)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (siri.shown || controls.open || drawer.open || today.showing || notices.open || menuId != null || folderPick != null ||
                        galleryKey != null || widgetToEdit != null || pageEditor || pagerState.currentPage == latestLibraryPage ||
                        // Holding the island opens the island, not the editing of icons.
                        (LauncherState.prefs.showIsland && IslandRoom.bounds.contains(down.position))
                    ) return@awaitEachGesture

                    val within = openFolderId
                    val inside = (within?.let { layout?.find(it) } as? Entry.Folder)?.let { folder -> folderLift.slotAt(down.position)?.let { folder.keys.getOrNull(it) } }
                    if (within != null && (inside == null || LauncherState.prefs.lockLayout)) return@awaitEachGesture
                    val pressedId = if (within != null) inside else entryAt(down.position)
                    val wasEditing = editing
                    if (LauncherState.prefs.lockLayout && pressedId == null) return@awaitEachGesture
                    if (wasEditing && within == null && pressedId != null && onGrip(pressedId, down.position)) return@awaitEachGesture
                    var dragging = false

                    if (!wasEditing || within != null) {
                        // Wait for a long press; a swipe or a tap ends the gesture early. In a folder that is being edited a swipe still turns its page.
                        val released = withTimeoutOrNull(if (wasEditing) 150L else viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val change = awaitPointerEvent(PointerEventPass.Initial)
                                    .changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed || change.isConsumed ||
                                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                                ) break
                            }
                            true
                        }
                        if (released == true) {
                            // Two quick taps on an empty spot.
                            val up = currentEvent.changes.firstOrNull { it.id == down.id }
                            val tapped = pressedId == null && up != null && !up.pressed && (up.position - down.position).getDistance() < viewConfiguration.touchSlop
                            val again = tapped && down.uptimeMillis - tappedAt[0] < 320L
                            tappedAt[0] = if (tapped && !again) down.uptimeMillis else 0L
                            if (again) when (LauncherState.prefs.doubleTap) {
                                1 -> PhoneControls.act(context, "lock", false, context.getSystemService(AudioManager::class.java)) { }
                                2 -> context.openSiri()
                            }
                            return@awaitEachGesture
                        }
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (within != null && !wasEditing) {
                            // Held in an open folder it shows its menu, as on Home. It comes off as soon as the finger moves.
                            folderPick = appsByKey[inside]?.let { app -> folderLift.iconAt(down.position, latestIconPx)?.let { LibraryPick(app, it) } }
                        } else if (within != null) {
                            // While everything jiggles it comes off at once, to another place there or out onto Home.
                            editing = true
                            before = layout
                            dragPosition = down.position
                            folderLift.carried = inside
                        } else {
                            // Like iOS: holding an app shows its menu, holding empty space starts editing.
                            if (pressedId != null) menuId = pressedId else editing = true
                        }
                    } else if (pressedId == null) {
                        // As on iOS, a tap between the icons ends the editing.
                        val inGrid = grids[pagerState.currentPage]?.takeIf { it.isAttached }?.boundsInRoot()?.contains(down.position) == true
                        val up = waitForUpOrCancellation(PointerEventPass.Final)
                        if (up != null && inGrid && !editMenu && up.uptimeMillis - down.uptimeMillis < 300L) editing = false
                        return@awaitEachGesture
                    }

                    // Where other fingers came down while this one carries something, and those that have turned a page.
                    val others = HashMap<PointerId, Offset>()
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (within != null && inside != null && folderLift.carried != null) {
                            event.changes.forEach { it.consume() }
                            dragPosition = change.position
                            if (!change.pressed) break
                            folderLift.lean(change.position)
                            if (folderLift.holds(change.position)) {
                                val next = folderLift.slotAt(change.position)?.let { layout?.arrange(within, inside, it) }
                                if (next != null && next != layout) {
                                    layout = next
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            } else {
                                // Out of the folder, which shuts behind it, and on over Home in the same movement.
                                reflow.begin()
                                layout = layout?.removeFromFolder(within, inside)
                                held = layout
                                flock = emptyList()
                                folderLift.carried = null
                                folderLift.turning = 0
                                openFolderId = null
                                dragId = inside
                                dragging = true
                            }
                            continue
                        }
                        val moved = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        if (within != null && !dragging) {
                            change.consume()
                            if (!change.pressed) break
                            if (moved) {
                                folderPick = null
                                editing = true
                                before = layout
                                dragPosition = change.position
                                folderLift.carried = inside
                            }
                            continue
                        }
                        if (!dragging && moved && pressedId != null && change.pressed && !LauncherState.prefs.lockLayout) {
                            dragging = true
                            menuId = null
                            editing = true
                            held = layout
                            before = layout
                            flock = emptyList()
                            dragId = pressedId
                        }
                        // As on iOS, a second finger adds apps to the one being carried with a tap, and turns the page with a swipe.
                        if (dragging) event.changes.forEach { other ->
                            if (other.id == down.id) return@forEach
                            if (other.pressed && !other.previousPressed) others[other.id] = other.position
                            val start = others[other.id]
                            if (start != null) {
                                val gone = other.position - start
                                if (abs(gone.x) > 40.dp.toPx() && abs(gone.x) > abs(gone.y)) {
                                    others.remove(other.id)
                                    val next = pagerState.currentPage + if (gone.x < 0f) 1 else -1
                                    if (next in 0 until latestLibraryPage) scope.launch { pagerState.animateScrollToPage(next, animationSpec = Motion.page()) }
                                } else if (!other.pressed) {
                                    others.remove(other.id)
                                    if (gone.getDistance() < viewConfiguration.touchSlop * 2f) entryAt(start, dragId)?.let { gather(it) }
                                }
                            }
                            other.consume()
                        }
                        // Consuming stops the pager scrolling and the icon being clicked.
                        if (dragging || !wasEditing) change.consume()
                        if (dragging) {
                            dragPosition = change.position
                            edgeDirection = when {
                                change.position.x < edge -> -1
                                change.position.x > size.width - edge -> 1
                                else -> 0
                            }
                        }
                        if (!change.pressed) break
                    }
                    folderLift.turning = 0
                    if (folderLift.carried != null) {
                        folderLift.carried = null
                        val was = before
                        before = null
                        taps.play(Tap.Drop)
                        layout?.let { commit(it, from = was) }
                    }
                    if (dragging) drop(dragPosition)
                }
            }
    ) {
        // The Home Screen is recorded as it draws. Panels blur that recording and bend it in their glass.
        val homeLayer = rememberGraphicsLayer()
        // Light runs in Groblin only while Home itself is looked at.
        val isHomeSeen by remember { derivedStateOf { covered() < 0.01f && !elsewhere() && Voyage.out == null } }
        val circuitDue = Circuit.due
        if (circuitDue != 0) LaunchedEffect(circuitDue) {
            snapshotFlow { isHomeSeen }.first { it }
            while (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) delay(60L)
            delay(300L)
            Circuit.play(context)
        }
        // Without the wallpaper, for the picture that stands in for Home while an app closes, see [HomePicture].
        val iconLayer = rememberGraphicsLayer()
        val standing by remember { derivedStateOf { if (elsewhere()) -1 else pagerState.currentPage } }
        val latestMotion by rememberUpdatedState(motion)
        LaunchedEffect(standing, layout, appsByKey) { HomePicture.shot = null }
        // An icon flies to a place on one page. If Home turns to another one meanwhile, as it does with the Home button, there is nothing for it to land on.
        LaunchedEffect(landing) {
            if (landing?.landing == null) return@LaunchedEffect
            val page = pagerState.currentPage
            snapshotFlow { pagerState.currentPage != page || abs(pagerState.currentPageOffsetFraction) > 0.03f }.first { it }
            if (Voyage.home === landing) Voyage.settle()
        }
        DisposableEffect(homeLayer) {
            val free = {
                !(siri.shown || galleryKey != null || widgetToEdit != null || pageEditor || styling || removing != null || libraryPick != null || editing || controls.showing || notices.showing ||
                    openFolderId != null || menuId != null || island.value || cover != null)
            }
            val whole: suspend () -> ImageBitmap? = { runCatching { homeLayer.toImageBitmap() }.getOrNull() }
            HomeFace.free = free
            HomeFace.whole = whole
            onDispose {
                if (HomeFace.free === free) HomeFace.free = null
                if (HomeFace.whole === whole) HomeFace.whole = null
            }
        }
        LaunchedEffect(standing, layout, appsByKey, prefs, wallpaper, returnSignal, unlockCycle) {
            if (standing < 0 || wallpaper == null) return@LaunchedEffect
            fun still() = plain && !pagerState.isScrollInProgress && Voyage.home == null && Voyage.out == null && cover == null && !latestMotion.hidden && latestMotion.seconds() >= UNLOCK_DONE
            do {
                snapshotFlow { still() }.first { it }
                // Long enough that nobody is about to do the next thing, and that the last spring has come to rest.
                delay(700L)
            } while (!still() || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
            val here = layout?.let { packHome(it.home) }?.flatten().orEmpty().filter { it.page == standing && it.entry is Entry.Widget }
            val icons = runCatching { iconLayer.toImageBitmap() }.getOrNull() ?: return@LaunchedEffect
            HomePicture.shot = HomePicture.Shot(icons, here.mapNotNull { boundsOf(it.entry.id) }, dockPlace?.takeIf { it.isAttached }?.boundsInRoot())
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Over the phone's own wallpaper the sharp icons must fade out from under the blur.
                    alpha = if (LauncherState.wallpaper == null) 1f - veil() else 1f
                }
                .drawWithContent {
                    homeLayer.record { this@drawWithContent.drawContent() }
                    if (!unseen) drawLayer(homeLayer)
                }
        ) {
            // With no photo chosen in SKUI Settings, the window shows the phone's own wallpaper.
            val closing = prefs.circuit && Circuit.due != 0
            if (closing) {
                Circuit.plain?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                if (wallpaper != null && wallpaper !== Circuit.plain) CircuitRise(wallpaper) { Circuit.far() }
            } else if (wallpaper != null) {
                Image(
                    bitmap = wallpaper,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val size = 1f + Motion.PAPER * paper.value.coerceIn(0f, 1f)
                        scaleX = size
                        scaleY = size
                    }
                )
            }
            if (frosted != null) {
                val frost = remember(frosted) { frosted.asImageBitmap() }
                Image(
                    bitmap = frost,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (LauncherState.prefs.wallpaperBlur) 1f else maxOf(library(), today.progress.value.coerceIn(0f, 1f)) }
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val libraryDim = (if (frosted == null) 0.45f else frostDim()) * maxOf(library(), today.progress.value.coerceIn(0f, 1f))
                        drawRect(Color.Black.copy(alpha = 1f - (1f - LauncherState.prefs.wallpaperDim.coerceIn(0f, 0.9f)) * (1f - libraryDim)))
                    }
            )
            if (prefs.circuit) CircuitLayer(
                Modifier.graphicsLayer { alpha = 1f - maxOf(library(), today.progress.value.coerceIn(0f, 1f)) }, lively = isHomeSeen && !editing && circuitDue == 0
            )
            if (prefs.circuit && circuitDue == 0) CircuitReadings(Modifier.graphicsLayer { alpha = 1f - maxOf(library(), today.progress.value.coerceIn(0f, 1f)) })

            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val scale = 1f - Motion.SINK * sunk()
                    scaleX = scale
                    scaleY = scale
                    translationY = dip.value
                }.drawWithContent {
                    iconLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(iconLayer)
                }
            ) {
                // Moves by placement, so that the glass keeps lining up with what is behind it.
                Bouncy(Modifier.fillMaxSize().offset { IntOffset((today.progress.value * rootSize.width).roundToInt(), 0) }, vertical = false) { HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    flingBehavior = PagerDefaults.flingBehavior(pagerState, snapAnimationSpec = Motion.page()),
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(todayPull)
                        .graphicsLayer {
                            // Pages sink back while the App Library opens over them from the Dock.
                            val p = drawer.progress.value.coerceIn(0f, 1f)
                            alpha = (1f - 2.2f * p).coerceIn(0f, 1f) * swap.value
                            scaleX = 1f - 0.12f * p
                            scaleY = 1f - 0.12f * p
                        }
                ) { page ->
                    val cell: @Composable (Spot, Dp, Dp) -> Unit = { spot, width, height ->
                        val entry = spot.entry
                        if (entry is Entry.Widget) CompositionLocalProvider(LocalLaunch provides opener) {
                            WidgetSeat(
                                entry, appsByKey[entry.key], width, height, editing,
                                hidden = dragId == entry.id, reflow = reflow, places = places, layers = widgetLayers,
                                onOpen = { open(entry) },
                                onRemove = {
                                    reflow.begin()
                                    layout?.let { now -> commit(now.without(entry.id)) }
                                },
                                onSize = { size ->
                                    val now = layout
                                    if (now != null && (size.first != entry.w || size.second != entry.h)) {
                                        reflow.begin()
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        commit(now.change(entry.id, entry.copy(w = size.first, h = size.second)))
                                    }
                                }
                            )
                        } else EntryIcon(
                            entry = entry,
                            appsByKey = appsByKey,
                            showLabel = prefs.showAppLabels,
                            editing = editing,
                            hidden = dragId == entry.id,
                            merging = mergeId == entry.id,
                            reflow = reflow,
                            places = places,
                            launched = cover?.homeId == entry.id || Voyage.away == entry.id || folderLift.away == entry.id,
                            onRemove = { (entry as? Entry.App)?.let { removing = appsByKey[it.key] } },
                            onClick = { open(entry) }
                        )
                    }
                    val pagePadding = Modifier
                        .fillMaxSize()
                        .padding(
                            start = pt(Ios.HOME_SIDE), end = pt(Ios.HOME_SIDE),
                            top = maxOf(topInset + 14.dp, pt(Ios.HOME_TOP)), bottom = dockGap + pt(Ios.HOME_BOTTOM)
                        )
                    when (page) {
                        libraryPage -> Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (!flies) return@graphicsLayer
                                    // Holds still while the pages slide, because the cards fly in instead.
                                    val p = swiped()
                                    if (p > 0f && p < 1f) translationX = -(1f - p) * size.width
                                    alpha = (p * 4f).coerceIn(0f, 1f)
                                }
                                .padding(top = maxOf(topInset + 12.dp, pt(Ios.LIBRARY_TOP)))
                        ) {
                            AppLibraryPage(installedApps, swipeFlight, onHold = { app -> libraryPick = LibraryPick(app, touched(lastTouch[0], latestIconPx)) }) { launch(it) }
                        }
                        else -> Box(pagePadding.onGloballyPositioned { grids[page] = it }) {
                            DisposableEffect(page) { onDispose { grids.remove(page) } }
                            IconGrid(pages.getOrElse(page) { emptyList() }, motion, cell)
                        }
                    }
                } }

                if (drawer.showing) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            // The last card is in the Dock before this has gone.
                            .graphicsLayer { alpha = (drawer.progress.value * 14f).coerceIn(0f, 1f) }
                            .pointerInput(Unit) { detectTapGestures { show(drawer, false) } }
                            .pointerInput(Unit) {
                                // Swiping right gathers the cards back into the Dock, under the finger.
                                val tracker = FingerSpeed()
                                detectHorizontalDragGestures(
                                    onDragStart = { tracker.resetTracking() },
                                    onDragEnd = {
                                        val speed = -tracker.calculateVelocity().x / size.width
                                        show(drawer, drawer.progress.value + speed * 0.2f > 0.7f, speed)
                                    },
                                    onDragCancel = { show(drawer, true) }
                                ) { change, amount ->
                                    tracker.addPosition(change.uptimeMillis, change.position)
                                    change.consume()
                                    drawerHeld = true
                                    scope.launch {
                                        drawer.progress.snapTo((drawer.progress.value - amount / size.width).coerceIn(0f, 1f))
                                    }
                                }
                            }
                            .padding(top = maxOf(topInset + 12.dp, pt(Ios.LIBRARY_TOP)))
                    ) {
                        AppLibraryPage(installedApps, drawerFlight, onHold = { app -> libraryPick = LibraryPick(app, touched(lastTouch[0], latestIconPx)) }) { launch(it) }
                    }
                }

                if (today.showing) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            // Watched from where it does not move along with the finger.
                            .pointerInput(Unit) {
                                val tracker = FingerSpeed()
                                detectHorizontalDragGestures(
                                    onDragStart = { tracker.resetTracking() },
                                    onDragEnd = {
                                        val speed = tracker.calculateVelocity().x / size.width
                                        show(today, today.progress.value + speed * 0.2f > 0.5f, speed)
                                    },
                                    onDragCancel = { show(today, true) }
                                ) { change, amount ->
                                    tracker.addPosition(change.uptimeMillis, change.position)
                                    change.consume()
                                    scope.launch { today.progress.snapTo((today.progress.value + amount / size.width).coerceIn(0f, 1f)) }
                                }
                            }
                            .offset { IntOffset(((today.progress.value - 1f) * rootSize.width).roundToInt(), 0) }
                    ) {
                        val head = maxOf(topInset + 14.dp, pt(Ios.HOME_TOP))
                        val foot = dockGap + pt(Ios.HOME_BOTTOM)
                        CompositionLocalProvider(LocalLaunch provides opener, LocalGlassOnFrost provides (frosted != null)) { TodayPage(
                            layout?.today.orEmpty(), appsByKey, todayEditing, inset = topInset, top = head, bottom = dockGap + pt(26f),
                            row = with(LocalDensity.current) { ((rootSize.height.toDp() - head - foot) / ROWS).coerceAtLeast(60.dp) },
                            onSearch = { siri.begin(typed = true) }, onEditing = { todayEditing = it }, onChange = { by -> layout?.let { commit(it.today(by)) } },
                            onAdd = {
                                forToday = true
                                galleryKey = ""
                            },
                            onConfigure = { widget -> if (widget.widgetId == 0) { if (OwnWidget.of(widget.key)?.editable == true) widgetToEdit = widget.id } else if (Widgets.canEdit(widget.widgetId)) onConfigureWidget(widget.widgetId) },
                            onOpen = opener
                        ) }
                    }
                }

                val unitPx = with(LocalDensity.current) { pt(1f).toPx() }
                // The Dock slides off with the last page. Where the cards fly, it stays as the place they fly from
                // and only then clears away.
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .graphicsLayer {
                            // After an unlock it comes up from below the screen, while the icons close in.
                            val drop = if (motion.seconds() >= UNLOCK_DONE) 0f else Unlock.dock(motion.seconds()) * unitPx
                            val gone = if (flies) library() else drawer.progress.value.coerceIn(0f, 1f)
                            translationX = (if (flies) 0f else -swiped() * size.width) + today.progress.value * size.width
                            translationY = if (gone > 0.96f) 240.dp.toPx() else drop
                            alpha = if (motion.hidden) 0f else (1f - 1.5f * gone).coerceIn(0f, 1f)
                        }
                        .padding(bottom = dockGap)
                ) {
                    PageIndicator(
                        pager = pagerState,
                        count = libraryPage + 1,
                        editing = editing,
                        onSearch = { if (!editing) siri.begin(typed = true) }
                    )
                    val dockModifier = Modifier
                        .fillMaxWidth()
                        .padding(start = pt(Ios.DOCK_SIDE), end = pt(Ios.DOCK_SIDE), top = pt(Ios.SEARCH_TO_DOCK))
                        .onGloballyPositioned { dockPlace = it }
                    val dockIcons: @Composable () -> Unit = {
                        Row(
                            Modifier.fillMaxWidth().height(pt(Ios.DOCK_HEIGHT)).padding(horizontal = pt(Ios.DOCK_INSET)),
                            verticalAlignment = Alignment.CenterVertically) {
                            dock.forEach { entry ->
                                key(entry.id) {
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                        EntryIcon(
                                            entry = entry,
                                            appsByKey = appsByKey,
                                            showLabel = false,
                                            editing = editing,
                                            hidden = dragId == entry.id,
                                            merging = mergeId == entry.id,
                                            reflow = reflow,
                                            places = places,
                                            launched = cover?.homeId == entry.id || Voyage.away == entry.id || folderLift.away == entry.id,
                                            onRemove = { (entry as? Entry.App)?.let { removing = appsByKey[it.key] } },
                                            onClick = { open(entry) }
                                        )
                                    }
                                }
                            }
                            if (prefs.libraryInDock) {
                                Box(Modifier.width(1.dp).height(44.dp).background(Color.White.copy(alpha = 0.25f)))
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    LibraryButton(
                                        installedApps,
                                        Modifier.onGloballyPositioned { libraryButton = it }
                                    ) { if (!editing) show(drawer, true) }
                                }
                            }
                        }
                    }
                    if (prefs.showDockGlass) {
                        Box(dockModifier.glass(pt(Ios.DOCK_CORNER), airy = true)) { dockIcons() }
                    } else {
                        Box(dockModifier) { dockIcons() }
                    }
                }
            }
        }

        val mist = remember { Mist() }
        Fog(homeLayer, mist, covered, veil)

        val tipPlace = Modifier
            .align(Alignment.BottomCenter)
            .padding(start = 18.dp, end = 18.dp, bottom = dockGap + pt(Ios.HOME_BOTTOM))
        val isHome = remember(returnSignal) { context.isDefaultHome() }
        // With the right to it, SKUI has just turned them on again itself, and only says something if that came to nothing.
        var patient by remember(returnSignal) { mutableStateOf(PhoneControls.trusted(context)) }
        LaunchedEffect(returnSignal) {
            if (patient) delay(5000L)
            patient = false
        }
        var putAway by remember(returnSignal) { mutableStateOf(false) }
        // Looked at again as each of the two comes back, and then there is nothing more to say.
        val bank = if (patient || putAway) null else remember(returnSignal, EdgeService.running, PanelHands.running) { Banks.pausedFor(context) }
        if (tipFits && layout != null && bank != null) {
            TipCard(
                "Turn SKUI On Again",
                "It stepped back for $bank. Swipe up with two fingers from the bottom edge and turn these on, one by one:\n" +
                    Banks.parts(context).joinToString("\n") { (name, on) -> "$name: " + if (on) "on" else "off" },
                "Turn On",
                onChoose = { context.openAccess() },
                onDismiss = {
                    Banks.forget(context)
                    putAway = true
                },
                modifier = tipPlace
            )
        } else if (tipFits && layout != null && HomeSets.asks) {
            TipCard(
                "Your New Home Screen",
                "Two pages with the apps you chose, and every other app in the App Library, one swipe further. Work, Sleep and other Focuses bring their own. " +
                    "All of it is under Settings, Home Screen, Arrangements.",
                "Keep",
                onChoose = { HomeSets.answer() },
                onDismiss = { HomeSets.use(HomeSet.Before) },
                modifier = tipPlace, other = "Put It Back"
            )
        } else if (tipFits && layout != null && !isHome && !prefs.homeTipDismissed) {
            TipCard(
                "Make SKUI your Home",
                "Right now the Home gesture and unlocking go to Samsung's Home Screen, so the unlock animation can't play.",
                "Set as Default",
                onChoose = { context.openSkuiSettings(SettingsPage.Root) },
                onDismiss = { LauncherState.update(prefs.copy(homeTipDismissed = true)) },
                modifier = tipPlace
            )
        } else if (tipFits && layout != null && !prefs.panelsTipDismissed && (EdgeService.running == null || !LockScreen.allowed(context))) {
            TipCard(
                "Replace Samsung's panels too",
                "Being the default Home only changes the Home Screen. With one more permission SKUI's quick panel, " +
                    "notifications, island and lock screen come first in every app.",
                "Set Up",
                onChoose = { context.openSkuiSettings(SettingsPage.Notices) },
                onDismiss = { LauncherState.update(prefs.copy(panelsTipDismissed = true)) },
                modifier = tipPlace
            )
        } else if (tipFits && layout != null && prefs.appBar == 0 && !prefs.barTipDismissed && EdgeService.running != null && PanelHands.running != null) {
            TipCard(
                "SKUI's status bar in every app",
                "Android draws its own there, so SKUI lays its bar over it. To match each app's color it looks at a picture of the screen after you " +
                    "touch it and every few seconds. The picture stays in memory for a moment and is never stored or sent.",
                "Turn On",
                onChoose = { LauncherState.update(prefs.copy(appBar = 2, barTipDismissed = true)) },
                onDismiss = { LauncherState.update(prefs.copy(barTipDismissed = true)) },
                modifier = tipPlace
            )
        } else if (tipFits && layout != null && wallpaper != null && !LauncherState.homeBehind && !prefs.behindTipDismissed && context.isDefaultHome()) {
            TipCard(
                "Keep Home in sight",
                "When you leave an app, your phone shows a bare wallpaper for up to half a second. SKUI has a wallpaper with your photo and your icons on it, so that " +
                    "Home is there at once. Choose Home screen only.",
                "Set Wallpaper",
                onChoose = { HomeWallpaper.choose(context) },
                onDismiss = { LauncherState.update(prefs.copy(behindTipDismissed = true)) },
                modifier = tipPlace
            )
        } else if (tipFits && layout != null && !LauncherState.phoneMatches && !prefs.matchTipDismissed) {
            TipCard(
                "Match your phone's wallpaper",
                "Your phone's own wallpaper still flashes when you leave an app. Use the SKUI photo there and on the lock screen too?",
                "Use Same Photo",
                onChoose = { LauncherState.applyToPhone(context) { } },
                onDismiss = { LauncherState.update(prefs.copy(matchTipDismissed = true)) },
                modifier = tipPlace
            )
        } else if (wallpaper == null && !prefs.glassTipDismissed && tipFits && layout != null) {
            TipCard(
                "Turn on Liquid Glass",
                "Android won't let SKUI see your phone's wallpaper. Choose the same photo here and the glass can bend it.",
                "Choose Photo",
                onChoose = onPickWallpaper,
                onDismiss = { LauncherState.update(prefs.copy(glassTipDismissed = true)) },
                modifier = tipPlace
            )
        }

        val dragged = (home + dock).firstOrNull { it.id == dragId }
        val carried = widgetLayers[dragged?.id]
        if (dragged is Entry.Widget && carried != null) {
            Canvas(Modifier.fillMaxSize()) {
                val half = Offset(carried.size.width / 2f, carried.size.height / 2f)
                translate(dragPosition.x - half.x, dragPosition.y - half.y) {
                    scale(1.04f, 1.04f, half) { drawLayer(carried) }
                }
            }
        } else if (dragged != null) {
            // What goes along lies under it like a hand of cards, the last one on top.
            flock.forEachIndexed { index, one ->
                key(one.entry.id) {
                    val deep = flock.size - index
                    val lies = animateFloatAsState(minOf(deep, 3).toFloat(), iosFloat(0.3f, 0.9f), label = "pile")
                    Box(
                        Modifier
                            .offset {
                                val end = dragPosition + Offset(5.dp.toPx() * lies.value, 6.dp.toPx() * lies.value)
                                val at = one.from + (end - one.from) * one.way.value
                                IntOffset((at.x - 40.dp.toPx()).roundToInt(), (at.y - 40.dp.toPx()).roundToInt())
                            }
                            .size(80.dp)
                            .graphicsLayer {
                                val size = 1f + (0.15f - 0.05f * lies.value) * one.way.value
                                scaleX = size
                                scaleY = size
                                rotationZ = 4f * lies.value * one.way.value * (if (index % 2 == 0) 1f else -1f)
                                // Further down than three cards there is nothing more to see.
                                alpha = if (deep > 4) 1f - one.way.value else 1f
                            },
                        contentAlignment = Alignment.Center
                    ) { EntryArt(one.entry, appsByKey) }
                }
            }
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (dragPosition.x - 40.dp.toPx()).roundToInt(),
                            (dragPosition.y - 40.dp.toPx()).roundToInt()
                        )
                    }
                    .size(80.dp)
                    .graphicsLayer {
                        scaleX = 1.15f
                        scaleY = 1.15f
                    },
                contentAlignment = Alignment.Center
            ) {
                EntryArt(dragged, appsByKey)
                if (flock.isNotEmpty()) Box(
                    Modifier.align(Alignment.TopEnd).size(23.dp).background(Color(0xFF0A84FF), CircleShape).semantics { contentDescription = "${flock.size + 1} apps" },
                    contentAlignment = Alignment.Center
                ) { Text("${flock.size + 1}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
        }

        if (editing) {
            Row(
                // Beside the island, where the clock and battery were, so no icon is covered.
                Modifier
                    .fillMaxWidth()
                    .padding(top = if (prefs.iosStatusBar) rememberIslandTop() else topInset)
                    .height(ISLAND_REST)
                    .padding(horizontal = pt(36f)),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                EditPill(Signs.Brush, "Edit") { editMenu = !editMenu }
                EditPill(Signs.Check, "Done") { editing = false }
            }
        }

        LaunchedEffect(editing) {
            editMenu = false
            if (!editing) styling = false
        }
        EditMenu(
            editing && editMenu,
            onWidgets = {
                editMenu = false
                galleryKey = ""
            },
            onCustomize = {
                editMenu = false
                styling = true
            },
            // As on iOS, to the gallery that has the lock screen and Home side by side.
            onWallpaper = {
                editing = false
                Studio.open(context)
            },
            onPages = {
                editMenu = false
                pageEditor = true
            },
            onSets = {
                editing = false
                context.openSkuiSettings(SettingsPage.Sets)
            },
            onUndo = if (undo.isEmpty()) null else {
                {
                    layout?.let { redo = redo + it }
                    val back = undo.last()
                    undo = undo.dropLast(1)
                    reflow.begin()
                    save(back)
                }
            },
            onRedo = if (redo.isEmpty()) null else {
                {
                    layout?.let { undo = undo + it }
                    val again = redo.last()
                    redo = redo.dropLast(1)
                    reflow.begin()
                    save(again)
                }
            },
            onClose = { editMenu = false },
            modifier = Modifier.padding(start = pt(20f), top = topInset + 10.dp)
        )

        // Both pull-down panels are built shortly after start and kept ready, so the first pull does not stutter.
        var controlsReady by remember { mutableStateOf(false) }
        var noticesReady by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            suspend fun calm(wait: Long) {
                do {
                    snapshotFlow { pagerState.isScrollInProgress || Voyage.home != null || Voyage.out != null || island.value || siri.shown }.first { !it }
                    delay(wait)
                } while (pagerState.isScrollInProgress || Voyage.home != null || Voyage.out != null)
            }
            delay(1200L)
            // One at a time, and not while anything moves: each of them takes longer than a picture on the screen lasts.
            calm(300L)
            controlsReady = true
            calm(700L)
            noticesReady = true
        }
        CompositionLocalProvider(LocalGlassSource provides homeLayer) {
        FolderStage(
            (home + dock).filterIsInstance<Entry.Folder>().firstOrNull { it.id == openFolderId }, folderLift, seat = { iconRect(it) }, appsByKey = appsByKey,
            onRename = { folder, name -> layout?.let { commit(it.rename(folder.id, name)) } }, onClose = { openFolderId = null }
        ) { app ->
            AppIcon(app, true, LauncherState.prefs.badges, jiggles = editing) { if (!editing) launch(app) }
        }
        // Above the folder, also while that shuts behind it.
        val lifted = folderLift.carried ?: dragId.takeIf { folderLift.away != null }
        lifted?.let { appsByKey[it] }?.let { app ->
            Box(
                Modifier.offset { IntOffset((dragPosition.x - 40.dp.toPx()).roundToInt(), (dragPosition.y - 40.dp.toPx()).roundToInt()) }.size(80.dp).graphicsLayer {
                    scaleX = 1.15f
                    scaleY = 1.15f
                },
                contentAlignment = Alignment.Center
            ) { AppArt(app, iconSide()) }
        }

        // Worked out once for each time a menu opens, so that nothing going on behind can restart it.
        val ask = remember(menuId, libraryPick, folderPick) {
            val pick = libraryPick
            val held = folderPick
            val entry = (home + dock).firstOrNull { it.id == menuId }
            val place = menuId?.let { boundsOf(it) }
            when {
                entry != null && place != null -> MenuAsk(entry, place, inLibrary = false)
                pick != null -> MenuAsk(Entry.App(pick.app.key), pick.place, inLibrary = true)
                held != null -> MenuAsk(Entry.App(held.app.key), held.place, inLibrary = false, inFolder = true)
                else -> null
            }
        }
        // Keeps drawing the menu while it leaves.
        var lastAsk by remember { mutableStateOf<MenuAsk?>(null) }
        LaunchedEffect(ask) { if (ask != null) lastAsk = ask }
        AnimatedVisibility(visible = ask != null, enter = fadeIn(tween(1)), exit = fadeOut(tween(90))) {
            (ask ?: lastAsk)?.let { shown ->
                fun leave() {
                    menuId = null
                    libraryPick = null
                    folderPick = null
                }
                QuickActions(
                    ask = shown,
                    // One out of the Hidden folder is on none of the lists that Home works with.
                    app = (shown.entry as? Entry.App)?.let { entry -> appsByKey[entry.key] ?: LauncherState.everyApp.firstOrNull { it.key == entry.key } },
                    leaving = ask == null,
                    rootSize = rootSize,
                    onHome = (shown.entry as? Entry.App)?.let { it.key !in layout?.away.orEmpty() } ?: true,
                    onBringBack = { app ->
                        leave()
                        layout?.let { commit(it.bringBack(app.key)) }
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onEdit = {
                        leave()
                        editing = true
                    },
                    onSize = { size ->
                        leave()
                        val now = layout
                        val next = when (val entry = shown.entry) {
                            is Entry.Widget -> entry.copy(w = size.first, h = size.second)
                            // An app turns into SKUI's own card of that size.
                            is Entry.App -> appsByKey[entry.key]?.let {
                                Entry.Widget("widget:" + UUID.randomUUID(), 0, entry.key, it.label, size.first, size.second)
                            }
                            else -> null
                        }
                        if (now != null && next != null) {
                            reflow.begin()
                            val seat = packHome(now.home).flatten().firstOrNull { it.entry.id == shown.entry.id }
                            // The icon itself moves aside, so that nothing is lost.
                            commit(
                                if (next.id == shown.entry.id) now.change(next.id, next) else now.copy(
                                    home = placeAt(
                                        now.home, next, seat?.page ?: pagerState.currentPage.coerceIn(0, latestPages.lastIndex.coerceAtLeast(0)),
                                        (seat?.x ?: 0).coerceAtMost(COLUMNS - next.w), seat?.y ?: 0
                                    )
                                )
                            )
                        }
                    },
                    onWidgets = { key ->
                        leave()
                        galleryKey = key
                    },
                    onConfigure = { widget ->
                        leave()
                        if (widget.widgetId == 0) widgetToEdit = widget.id else onConfigureWidget(widget.widgetId)
                    },
                    onHide = { app ->
                        leave()
                        // As on iOS, whoever hides an app has to be able to find it again.
                        // Shown again from inside the folder, which the finger has opened already.
                        if (app.key in LauncherState.prefs.hiddenApps) LauncherState.update(LauncherState.prefs.copy(hiddenApps = LauncherState.prefs.hiddenApps - app.key))
                        else Guard.pass(context, Area.Hidden, "Hide “${app.label}”") {
                            Guard.lock(Area.Hidden)
                            LauncherState.update(LauncherState.prefs.copy(hiddenApps = LauncherState.prefs.hiddenApps + app.key))
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    },
                    locked = prefs.lockLayout,
                    onRemoveApp = {
                        leave()
                        removing = it
                    },
                    onRemoveWidget = { id ->
                        leave()
                        reflow.begin()
                        layout?.let { now -> commit(now.without(id)) }
                    },
                    onClose = { leave() }
                )
            }
        }

        // The question iOS asks before an app goes, from the menu and from the minus on its icon.
        var lastRemoving by remember { mutableStateOf<InstalledApp?>(null) }
        LaunchedEffect(removing) { removing?.let { lastRemoving = it } }
        AnimatedVisibility(
            visible = removing != null, enter = fadeIn(tween(140)) + scaleIn(iosFloat(0.3f, 0.9f), 1.12f), exit = fadeOut(tween(140))
        ) {
            (removing ?: lastRemoving)?.let { app ->
                val here = app.key !in layout?.away.orEmpty() && (home + dock).any { it is Entry.App && it.key == app.key }
                RemoveAlert(
                    app, here,
                    onDelete = {
                        removing = null
                        context.deleteApp(app)
                    },
                    onTakeAway = {
                        removing = null
                        reflow.begin()
                        layout?.let { commit(it.takeAway(app.key)) }
                    },
                    onCancel = { removing = null }
                )
            }
        }

        // Dims the whole screen by itself, so its edges never show while the controls grow into place.
        Box(
            Modifier.fillMaxSize().placedWhen { controls.showing }.graphicsLayer {
                alpha = controls.progress.value.coerceIn(0f, 1f)
            }.background(Color.Black.copy(alpha = if (LauncherState.backdrop == null) 0.5f else Ios.panelDim))
        )
        if (controlsReady || controls.showing) {
            CompositionLocalProvider(
                LocalGlassPresence provides { controls.progress.value }, LocalGlassModule provides true, LocalMist provides mist, LocalInUse provides remember { { controls.showing } }
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .placedWhen { controls.showing }
                        .controlsArrival({ controls.progress.value }, { controls.tug.value })
                ) {
                    ControlCenter(
                        apps = installedApps,
                        onLaunchApp = {
                            show(controls, false)
                            launch(it)
                        },
                        topInset = topInset,
                        visible = controls.showing,
                        onClose = { show(controls, false) },
                        onDrag = { amount ->
                            scope.launch {
                                controls.progress.snapTo((controls.progress.value + amount / pullTravel).coerceIn(0f, 1f))
                            }
                        },
                        onRelease = { speed ->
                            val flick = speed / pullTravel
                            show(controls, controls.progress.value + flick * 0.2f > 0.72f, flick)
                        },
                        tug = { controls.tug.value }
                    )
                }
            }
        }
        }

        // Notification Center comes down as a pane of glass, and Home stays as it is under it.
        if (noticesReady || notices.showing) CompositionLocalProvider(LocalInUse provides remember { { notices.showing } }) {
            NoticeCurtain(
                { notices.progress.value }, notices.showing, noticeList, topInset,
                onOpen = { notice ->
                    show(notices, false)
                    PhoneFeed.open(context, notice)
                },
                onCamera = {
                    show(notices, false)
                    context.open(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                },
                Modifier
                    .placedWhen { notices.showing }
                    .liftable(
                        canLift = { !noticeList.canScrollForward },
                        onStart = { },
                        onLift = { dy ->
                            scope.launch { notices.progress.snapTo((1f + dy / rootSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)) }
                        },
                        onRelease = { speed ->
                            val flick = speed / rootSize.height.coerceAtLeast(1)
                            show(notices, notices.progress.value + flick * 0.2f > 0.8f, flick)
                        }
                    ),
                scene = { drawLayer(homeLayer) }
            )
        }

        // The sheet keeps its last page while it slides away.
        var lastGallery by remember { mutableStateOf("") }
        LaunchedEffect(galleryKey) { galleryKey?.let { lastGallery = it } ?: run { forToday = false } }
        Sheet(galleryKey != null, { galleryKey = null }, source = homeLayer) {
            WidgetGallery(
                installedApps, (galleryKey ?: lastGallery).ifEmpty { null },
                onAdd = { offer, size ->
                    galleryKey = null
                    val there = forToday
                    if (offer.info == null) addWidget(offer, size, 0, there) else onAddWidget(offer) { id -> addWidget(offer, size, id, there) }
                },
                onClose = { galleryKey = null }
            )
        }

        DisposableEffect(Unit) {
            val edit: (String) -> Unit = { widgetToEdit = it }
            PhotoPicks.edit = edit
            onDispose { if (PhotoPicks.edit === edit) PhotoPicks.edit = null }
        }
        val edited = widgetToEdit?.let { id -> layout?.find(id) as? Entry.Widget ?: layout?.today?.firstOrNull { it.id == id } }
        var lastEdited by remember { mutableStateOf<Entry.Widget?>(null) }
        LaunchedEffect(edited) { if (edited != null) lastEdited = edited }
        Sheet(edited != null, { widgetToEdit = null }, source = homeLayer) {
            (edited ?: lastEdited)?.let { widget ->
                WidgetEditor(
                    widget, onChange = { set ->
                        layout?.let { now ->
                            commit(now.copy(home = now.home.map { if (it.id == widget.id && it is Entry.Widget) it.copy(set = set) else it }, today = now.today.map { if (it.id == widget.id) it.copy(set = set) else it }))
                        }
                    },
                    onClose = { widgetToEdit = null }
                )
            }
        }
        AnimatedVisibility(visible = pageEditor, enter = fadeIn(tween(200)) + scaleIn(iosFloat(0.36f, 0.9f), 1.08f), exit = fadeOut(tween(160)) + scaleOut(tween(200), 1.08f)) {
            layout?.let { now ->
                PageEditor(
                    now, appsByKey, current = pagerState.currentPage, onChange = { commit(it) },
                    onClose = { page ->
                        pageEditor = false
                        if (page != null) scope.launch { pagerState.scrollToPage(page) }
                    }
                )
            }
        }

        Sheet(styling, { styling = false }, dim = 0f, source = homeLayer) {
            HomeStyleSheet(
                installedApps.firstOrNull(), onClose = { styling = false },
                onMore = {
                    styling = false
                    editing = false
                    context.openSkuiSettings(SettingsPage.Icons)
                }
            )
        }

        cover?.let { AppCover(it) { grow.value } }
        landing?.takeIf { !it.above }?.let { LandingArt(it) }

        if (prefs.iosStatusBar && !editing && !systemBarUp) {
            HomeStatus(
                topInset, notices = { notices.progress.value }, controls = { controls.progress.value },
                // As on an iPhone, a touch up here opens nothing. The two panels are pulled down.
                onNotifications = { if (notices.open) show(notices, false) }, onControls = { if (notices.open) show(notices, false) },
                modifier = Modifier.align(Alignment.TopCenter)
                    .graphicsLayer { alpha = if (motion.hidden) 0f else Unlock.bar(motion.seconds()) }
            )
        }
        if (prefs.showIsland) {
            CompositionLocalProvider(LocalGlassSource provides homeLayer) { DynamicIsland(
                Modifier.align(Alignment.TopCenter).padding(top = rememberIslandTop())
                    .graphicsLayer { alpha = if (siri.covering) 0f else 1f },
                // While editing it draws back to the camera, to leave room for Edit and Done. For Siri it does so
                // because the drop pours out of the empty island.
                island, quiet = editing || siri.shown, dusk = dusk
            ) }
        }
        SiriStage(siri, if (LauncherState.wallpaper == null) null else homeLayer, rememberIslandTop())
    }
}

/**
 * Home out of focus: a quarter-size copy whose blur deepens as something covers it. The copy is made once and
 * follows Home by itself, and nothing of it exists while Home is in the clear. It is a function of its own, so
 * that its coming and going does not rebuild the whole screen in the middle of an animation.
 */
@Composable
private fun Fog(home: GraphicsLayer, mist: Mist, covered: () -> Float, veil: () -> Float) =
    Soften(home, mist, covered, veil) { scale(0.25f, 0.25f, Offset.Zero) { drawLayer(home) } }

/** The same for a [picture] of another app, which Control Center lies over there. */
@Composable
internal fun AppFog(picture: ImageBitmap, mist: Mist, covered: () -> Float, veil: () -> Float) = Soften(picture, mist, covered, veil) {
    drawImage(picture, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
}

@Composable
private fun Soften(what: Any, mist: Mist, covered: () -> Float, veil: () -> Float, draw: DrawScope.() -> Unit) {
    val needed by remember { derivedStateOf { covered() > 0.002f } }
    if (!needed) return
    DisposableEffect(what) { onDispose { mist.clear() } }
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val small = IntSize(ceil(size.width / 4f).toInt().coerceAtLeast(1), ceil(size.height / 4f).toInt().coerceAtLeast(1))
            val copy = obtainGraphicsLayer().apply { record(size = small) { draw() } }
            val soft = mist.take(this, copy, small)
            // At a quarter of the size this is four times as much, enough to melt icons into colour.
            val most = 18.dp.toPx()
            onDrawBehind {
                // In quarter steps, so that the slow end of a spring reuses the last result.
                val radius = maxOf(1f, (most * GlassMix.soften() * covered() * 4f).roundToInt() / 4f)
                copy.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                soft.alpha = veil()
                scale(4f, 4f, Offset.Zero) { drawLayer(soft) }
            }
        }
    )
}

/** The status bar over Home. Notification Center puts the network where the time was, and Control Center has its own. */
@Composable
private fun HomeStatus(
    height: Dp, notices: () -> Float, controls: () -> Float, onNotifications: () -> Unit, onControls: () -> Unit, modifier: Modifier
) {
    val under by remember { derivedStateOf { notices() > 0.5f } }
    IosStatusBar(
        height = height,
        onNotifications = onNotifications,
        onControls = onControls,
        modifier = modifier.placedWhen { controls() < 0.5f }.graphicsLayer { alpha = (1f - 2f * controls()).coerceIn(0f, 1f) },
        lead = if (under) StatusLead.Network else StatusLead.Time,
        grabber = under
    )
}

/** A setup step worth doing, shown on the Home Screen until it is done or dismissed. */
@Composable
private fun TipCard(
    title: String, words: String, action: String, onChoose: () -> Unit, onDismiss: () -> Unit, modifier: Modifier, other: String = "Not Now"
) {
    Column(
        modifier
            .fillMaxWidth()
            .glass(28.dp, gel = false, frost = true, cast = 4.dp)
            .background(Color.Black.copy(alpha = GlassMix.under(0.5f)))
            .padding(18.dp)
    ) {
        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            words,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 14.sp
        )
        // Both in white: blue words cannot be read over every wallpaper that may lie behind the glass.
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                other, color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp,
                modifier = Modifier.clickable(onClick = onDismiss).padding(vertical = 8.dp)
            )
            Text(
                action, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).clickable(onClick = onChoose).padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

/** A brush on the left and a tick on the right, where iOS 26 still had words. */
@Composable
private fun EditPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    // On the middle line of the island and a little lower than it, so that their rims stay clear of the edge of the screen. The camera of this phone sits higher
    // than an iPhone's. A finger may miss them by a little.
    Box(Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        GlassCard(14, Modifier) {
            Box(Modifier.height(27.dp).padding(horizontal = pt(17f)), contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(pt(17.5f)), Color.White) }
        }
    }
}

/** An app's icon wherever it is shown: with a padlock while it waits for its owner's finger, and filling up while it is being installed. */
@Composable
internal fun AppArt(app: InstalledApp, size: Dp, modifier: Modifier = Modifier, style: Int = LauncherState.prefs.iconStyle) {
    val locked = app.owner in Arrivals.held && LauncherState.prefs.guards and Area.Installs.bit != 0
    val progress = Downloads.progressOf(app)
    if (!locked && progress == null) return PlainArt(app, size, modifier, style)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        PlainArt(app, size, Modifier, style)
        Box(Modifier.fillMaxSize().clip(cut(size * Ios.ICON_CORNER)).background(Color.Black.copy(alpha = 0.48f)))
        if (locked) Icon(Signs.Lock, "Waits for your fingerprint", Modifier.size(size * 0.44f), Color.White) else {
            val now by animateFloatAsState(progress ?: 0f, tween(400), label = "download")
            Canvas(Modifier.size(size * 0.56f).semantics { contentDescription = "Installing, ${((progress ?: 0f) * 100).roundToInt()} percent" }) {
                // iOS's sign for it: a ring, and a slice in it that grows around the clock.
                val line = this.size.width * 0.08f
                drawCircle(Color.White, this.size.width / 2f - line / 2f, style = Stroke(line))
                val room = line * 2.1f
                drawArc(Color.White, -90f, 360f * now.coerceIn(0.01f, 1f), true, Offset(room, room), Size(this.size.width - 2 * room, this.size.height - 2 * room))
            }
        }
    }
}

/** App icon with the Default, Dark, Clear or Tinted style from Settings. */
@Composable
private fun PlainArt(app: InstalledApp, size: Dp, modifier: Modifier = Modifier, style: Int = LauncherState.prefs.iconStyle) {
    if (Circuit.on && style == ICON_STYLE_DARK) return CircuitIcon(app, size, modifier)
    val tint = LauncherState.prefs.iconTint
    val glyph = app.glyph
    if (style == ICON_STYLE_CLEAR && glyph != null) {
        // Tiny icons inside folders sit on glass already, so they only need a faint tile.
        val tile = if (size < 32.dp) {
            modifier.size(size).clip(cut(size * Ios.ICON_CORNER)).background(Color.White.copy(alpha = 0.16f))
        } else {
            modifier.size(size).glass(size * Ios.ICON_CORNER)
        }
        Box(tile) {
            Image(
                bitmap = glyph,
                contentDescription = null,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }
    if (style == ICON_STYLE_TINTED && glyph != null) {
        // As on iOS: a dark tile, with the symbol on it in the chosen colour.
        Box(modifier.size(size).clip(cut(size * Ios.ICON_CORNER)).background(nightTile)) {
            Image(glyph, null, Modifier.fillMaxSize(), filterQuality = FilterQuality.Medium, colorFilter = remember(tint) { iconFilter(ICON_STYLE_TINTED, tint) })
        }
        return
    }
    val night = app.night.takeIf { style == ICON_STYLE_DARK }
    val filter = remember(style, tint, night) { if (night != null) null else iconFilter(style, tint) }
    Image(
        bitmap = night ?: app.icon,
        contentDescription = null,
        colorFilter = filter,
        filterQuality = FilterQuality.Medium,
        modifier = modifier.size(size)
    )
}

private val nightTile = Brush.verticalGradient(listOf(Color(nightAt(0f)), Color(nightAt(1f))))

/** For icons that were not made for a style, or not yet: the next best thing. */
internal fun iconFilter(style: Int, tint: Int): ColorFilter? = when (style) {
    ICON_STYLE_DARK -> ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(0.68f, 0.68f, 0.72f, 1f) })
    ICON_STYLE_TINTED -> {
        // Brightness is kept and every hue is replaced by the chosen one.
        val color = Color(tint)
        fun row(channel: Float) = floatArrayOf(0.3f * channel, 0.59f * channel, 0.11f * channel, 0f, 0f)
        ColorFilter.colorMatrix(
            ColorMatrix(row(color.red) + row(color.green) + row(color.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f))
        )
    }
    else -> null
}

@Composable
private fun EntryArt(entry: Entry, appsByKey: Map<String, InstalledApp>) {
    val size = iconSide()
    when (entry) {
        is Entry.App -> appsByKey[entry.key]?.let { AppArt(it, size) }
        is Entry.Widget, is Entry.Break, is Entry.Gap -> Unit
        is Entry.Folder -> Box(Modifier.size(size).then(if (Circuit.on) Modifier.soldered(Circuit.hue) else Modifier).glass(size * Ios.ICON_CORNER, airy = true)) {
            val small = size * 0.202f
            Column(Modifier.padding(size * 0.164f), verticalArrangement = Arrangement.spacedBy(size * 0.033f)) {
                entry.keys.take(9).chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(size * 0.033f)) {
                        row.forEach { key -> appsByKey[key]?.let { AppArt(it, small) } }
                    }
                }
            }
        }
    }
}

/** How far an icon leans over while everything can be moved. Each of them goes at its own pace. */
@Composable
private fun rememberJiggle(id: String): State<Float> = rememberInfiniteTransition(label = "jiggle").animateFloat(
    initialValue = -1.8f, targetValue = 1.8f, label = "jiggle_angle",
    animationSpec = infiniteRepeatable(tween(120 + abs(id.hashCode() % 40), easing = LinearEasing), RepeatMode.Reverse)
)

/** An app or folder with its label. It wiggles while the Home Screen is being edited. */
@Composable
private fun EntryIcon(
    entry: Entry,
    appsByKey: Map<String, InstalledApp>,
    showLabel: Boolean,
    editing: Boolean,
    hidden: Boolean,
    merging: Boolean,
    reflow: Reflow,
    places: HashMap<String, LayoutCoordinates>,
    launched: Boolean,
    onRemove: () -> Unit,
    onClick: () -> Unit
) {
    val label = when (entry) {
        is Entry.App -> appsByKey[entry.key]?.label.orEmpty()
        is Entry.Folder -> entry.name
        is Entry.Widget -> entry.label
        is Entry.Break, is Entry.Gap -> ""
    }
    val wiggle = if (editing) rememberJiggle(entry.id) else null
    val interaction = remember { MutableInteractionSource() }
    val touch = remember { Touch() }
    val pressed = touch.down
    val slide = remember(entry.id) { reflow.slide(entry.id) }
    // Presses sink at once and spring back; an app hovering above makes its target swell into a folder.
    val pop = rememberFollowing(
        if (merging && entry is Entry.Folder) 1.18f else if (pressed && !editing) 0.9f else 1f, iosFloat(if (pressed) 0.16f else 0.32f, if (pressed) 0.9f else 0.6f)
    )
    // An app over which another one is held shrinks a little, and the glass of a folder comes up around it.
    val forming = rememberFollowing(if (merging && entry is Entry.App) 1f else 0f, iosFloat(0.34f, 0.78f))
    val forms by remember { derivedStateOf { forming.value > 0.01f } }

    DisposableEffect(entry.id) {
        onDispose { places.remove(entry.id) }
    }

    Box(
        modifier = Modifier.onGloballyPositioned {
            places[entry.id] = it
            reflow.onPlaced(slide, it.positionInRoot())
        },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(pt(Ios.LABEL_WIDTH))
                .graphicsLayer {
                    rotationZ = wiggle?.value ?: 0f
                    translationX = slide.shift.x
                    translationY = slide.shift.y
                    scaleX = pop.value
                    scaleY = pop.value
                    alpha = if (hidden) 0f else 1f
                }
                .touches(touch)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .semantics { contentDescription = label }
        ) {
            // While the icon is out being an app, its place stays empty. Its name stays. A touch darkens it, as on iPadOS 27.
            Box(
                Modifier.graphicsLayer { alpha = if (launched) 0f else 1f }
                    .then(if (pressed && !editing) Modifier.pressedIn() else Modifier)
            ) {
                if (forms) Box(
                    Modifier.matchParentSize().graphicsLayer {
                        scaleX = 1f + 0.24f * forming.value
                        scaleY = scaleX
                        alpha = forming.value.coerceIn(0f, 1f)
                    }.glass(iconSide() * Ios.ICON_CORNER, airy = true)
                )
                Box(
                    if (forms) Modifier.graphicsLayer {
                        scaleX = 1f - 0.26f * forming.value
                        scaleY = scaleX
                    } else Modifier
                ) { EntryArt(entry, appsByKey) }
                if (LauncherState.prefs.badges) Badge(entry, Modifier.align(Alignment.TopEnd))
                if (entry is Entry.App) MinusCorner(editing, "Remove $label", Modifier.align(Alignment.TopStart), onRemove)
            }
            if (showLabel) {
                Spacer(Modifier.height(5.dp))
                IconLabel(label, fresh = entry is Entry.App && ownerOf(entry.key) in Arrivals.unopened)
            }
        }
    }
}

/**
 * A value that springs to [to] whenever that changes, and keeps its speed when it changes again on the way. Unlike `animateFloatAsState` nothing waits in the background
 * while it rests, which counts where there is one of them for every icon.
 */
@Composable
private fun rememberFollowing(to: Float, spec: AnimationSpec<Float>): Animatable<Float, AnimationVector1D> {
    val scope = rememberCoroutineScope()
    val now = remember { Animatable(to) }
    val asked = remember { floatArrayOf(to) }
    SideEffect {
        if (asked[0] != to) {
            asked[0] = to
            scope.launch { now.animateTo(to, spec) }
        }
    }
    return now
}

/** The minus that grows on the corner of an icon while the Home Screen is being edited. */
@Composable
private fun MinusCorner(shown: Boolean, label: String, modifier: Modifier, onClick: () -> Unit) {
    // Most of the time nobody edits, and then there is nothing of it on any icon.
    val state = remember { MutableTransitionState(false) }
    state.targetState = shown
    if (!shown && !state.currentState && state.isIdle) return
    AnimatedVisibility(
        visibleState = state, modifier = modifier.offset(x = -pt(11f), y = -pt(11f)),
        enter = scaleIn(iosFloat(0.28f, 0.8f), 0.2f) + fadeIn(tween(90)), exit = scaleOut(tween(120), 0.2f) + fadeOut(tween(120))
    ) {
        MinusBadge(label, Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick))
    }
}

/** The red count of waiting notifications. A folder adds up the apps inside it. */
@Composable
private fun Badge(entry: Entry, modifier: Modifier) {
    val keys = when (entry) {
        is Entry.App -> listOf(entry.key)
        is Entry.Folder -> entry.keys
        is Entry.Widget, is Entry.Break, is Entry.Gap -> emptyList()
    }
    val counts = PhoneFeed.counts
    val total = keys.map { ownerOf(it) }.distinct().sumOf { counts[it] ?: 0 }
    // A Focus may have them hidden.
    if (total == 0 || Focuses.now?.badges == false) return
    Box(
        modifier.offset(x = pt(9.8f), y = -pt(9.8f)).height(pt(24.4f)).widthIn(min = pt(24.4f))
            .background(Color(0xFFFF383C), CircleShape).padding(horizontal = pt(4.9f)),
        contentAlignment = Alignment.Center
    ) {
        Text("$total", color = Color.White, fontSize = ptText(15f), lineHeight = ptText(17f), letterSpacing = (-0.4).sp, maxLines = 1)
    }
}

@Composable
private fun IconLabel(label: String, fresh: Boolean = false, archived: Boolean = false) {
    if (archived) return Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(pt(3f))) {
        Icon(Signs.CloudDown, "Archived", Modifier.size(pt(12.5f)), Color.White)
        IconLabel(label)
    }
    if (fresh) return Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(pt(4f))) {
        Box(Modifier.size(pt(7.5f)).background(Color(0xFF0A84FF), CircleShape).semantics { contentDescription = "New" })
        IconLabel(label)
    }
    Text(
        text = label,
        color = Color.White,
        fontSize = ptText(Ios.LABEL),
        fontWeight = FontWeight.Medium,
        style = TextStyle(fontFamily = Inter, shadow = if (Circuit.on) Shadow(Color.Black, Offset.Zero, 11f) else Shadow(Color.Black.copy(alpha = 0.2f), Offset.Zero, 7f)),
        maxLines = 1,
        textAlign = TextAlign.Center,
        overflow = TextOverflow.Ellipsis
    )
}

/** Up to four of the app's own shortcuts. Android only shares them with the default Home app. */
internal fun shortcutsFor(context: Context, app: InstalledApp): List<ShortcutInfo> = runCatching {
    val launcher = context.getSystemService(LauncherApps::class.java)
    if (!launcher.hasShortcutHostPermission()) return emptyList()
    val query = LauncherApps.ShortcutQuery()
        .setPackage(app.packageName)
        .setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
        )
    launcher.getShortcuts(query, app.user ?: Process.myUserHandle()).orEmpty()
        .filter { it.isEnabled }
        .sortedBy { it.rank }
        .take(4)
}.getOrDefault(emptyList())

@Composable
internal fun SearchField(
    query: String, hint: String, onChange: (String) -> Unit, onGo: () -> Unit, modifier: Modifier = Modifier,
    centred: Boolean = false
) {
    // In the App Library the name rests in the middle and slides aside to make room for typing.
    var focused by remember { mutableStateOf(false) }
    val aside = animateFloatAsState(
        if (centred && !focused && query.isEmpty()) 0f else -1f, iosFloat(0.4f, 1f), label = "search_hint"
    )
    GlassCard(26, Modifier.fillMaxWidth()) {
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(fontFamily = Inter, color = Color.White, fontSize = 17.sp),
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onGo() }),
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = pt(15f), vertical = pt(11.5f))
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = hint },
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    val ink = Color.White.copy(alpha = if (centred) 0.92f else 0.7f)
                    Row(Modifier.align(BiasAlignment(aside.value, 0f)), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Signs.Search, null, Modifier.size(21.dp), ink)
                        Spacer(Modifier.width(7.dp))
                        if (query.isEmpty()) Text(hint, color = ink, fontSize = if (centred) 19.sp else 17.sp, maxLines = 1)
                    }
                    Box(Modifier.padding(start = 28.dp).fillMaxWidth()) { field() }
                }
            }
        )
    }
}

/**
 * After an unlock its content arrives from in front of the screen: many times too large, spread out past the edges, and
 * closing in on its place, the ones in the middle first. [wide] and [tall] are the size of one cell of the grid.
 */
@Composable
private fun FlyIn(motion: UnlockMotion, wide: Dp, tall: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val seat = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(modifier.onGloballyPositioned { seat[0] = it }, contentAlignment = Alignment.Center) {
        Box(
            Modifier.graphicsLayer {
                if (motion.hidden) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val seconds = motion.seconds()
                val here = seat[0]?.takeIf { it.isAttached }
                if (seconds >= UNLOCK_DONE || here == null) return@graphicsLayer
                val out = here.positionInRoot() + Offset(here.size.width / 2f, here.size.height / 2f) - motion.centre()
                // The row an iPhone counts from lies a sixth of a row above the middle of the screen.
                val near = Unlock.zoom(seconds, Unlock.pace(out.x / wide.toPx(), out.y / tall.toPx() + 0.16f))
                translationX = out.x * (near - 1f)
                translationY = out.y * (near - 1f)
                scaleX = near
                scaleY = near
                alpha = Unlock.shown(near)
            },
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

/** A fixed iOS-style grid: icons fill from the top left and never scroll vertically. */
@Composable
private fun IconGrid(spots: List<Spot>, motion: UnlockMotion, cell: @Composable (Spot, Dp, Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth / COLUMNS
        val tall = maxHeight / ROWS
        spots.forEach { spot ->
            key(spot.entry.id) {
                val widget = spot.entry as? Entry.Widget
                val width = wide * (widget?.w ?: 1)
                val height = tall * (widget?.h ?: 1)
                FlyIn(motion, wide, tall, Modifier.zIndex(if (Pulled.id == spot.entry.id) 1f else 0f).offset(x = wide * spot.x, y = tall * spot.y).size(width, height)) {
                    cell(spot, width, height)
                }
            }
        }
    }
}

/** The sizes a widget can take. */
internal fun sizesOf(context: Context, widget: Entry.Widget): List<Pair<Int, Int>> {
    val own = OwnWidget.of(widget.key)
    return when {
        own != null -> own.sizes
        widget.widgetId == 0 -> listOf(2 to 2, 4 to 2)
        else -> Widgets.info(widget.widgetId)?.let { Widgets.sizes(context, it) }.orEmpty()
    }
}

/** The widget whose corner is being pulled lies above everything else, because it may reach over its neighbours for a moment. */
internal object Pulled {
    var id by mutableStateOf<String?>(null)
}

/** How far a widget reaches when it is pulled to [wish]: as far as the finger between its smallest and its largest size, and less and less beyond them. */
internal fun reach(wish: Float, least: Float, most: Float): Float {
    val give = 46f
    return when {
        wish < least -> least - give * (1f - 1f / ((least - wish) * 0.55f / give + 1f))
        wish > most -> most + give * (1f - 1f / ((wish - most) * 0.55f / give + 1f))
        else -> wish
    }
}

/**
 * Which of [sizes] a widget takes that has been pulled to [wish], while it has [now]. [faceOf] tells how large each of them is. Another one has to be clearly nearer than
 * the one it has, or it would go to and fro between two of them under a finger that rests.
 */
internal fun sizeAt(wish: Offset, now: Pair<Int, Int>, sizes: List<Pair<Int, Int>>, faceOf: (Pair<Int, Int>) -> Offset): Pair<Int, Int> {
    val best = sizes.minByOrNull { (faceOf(it) - wish).getDistance() } ?: return now
    if (best == now) return now
    val apart = (faceOf(best) - faceOf(now)).getDistance()
    return if ((faceOf(best) - wish).getDistance() < (faceOf(now) - wish).getDistance() - apart * 0.16f) best else now
}

/**
 * The curved grip on a widget's corner while the Home Screen is being edited. Pulled, the widget itself, its [face], follows the finger. As soon as it comes near another
 * of its [sizes], the others make room for that one, and when it is let go it springs into it.
 */
@Composable
private fun SizeGrip(
    size: Pair<Int, Int>, sizes: List<Pair<Int, Int>>, face: Animatable<Offset, AnimationVector2D>, held: MutableState<Boolean>, faceOf: (Pair<Int, Int>) -> Offset, modifier: Modifier,
    onSize: (Pair<Int, Int>) -> Unit
) {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onSize)
    val now by rememberUpdatedState(size)
    val large by rememberUpdatedState(faceOf)
    // The grip moves with the corner it pulls. Only on the screen itself can be told how far the finger has gone.
    val seat = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val grown = animateFloatAsState(if (held.value) 1.25f else 1f, iosFloat(0.24f, 0.7f), label = "grip")
    Canvas(
        modifier.size(44.dp).onGloballyPositioned { seat[0] = it }
            .semantics { contentDescription = "Resize widget" }
            .pointerInput(sizes) {
                fun onScreen(at: Offset): Offset? = seat[0]?.takeIf { it.isAttached }?.localToRoot(at)
                awaitEachGesture {
                    val start = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    start.consume()
                    val origin = onScreen(start.position) ?: return@awaitEachGesture
                    val from = face.value
                    held.value = true
                    var given = now
                    try {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == start.id } ?: break
                            change.consume()
                            val here = onScreen(change.position) ?: break
                            val wish = from + (here - origin) / density
                            val all = sizes.map { large(it) }
                            val shape = Offset(reach(wish.x, all.minOf { it.x }, all.maxOf { it.x }), reach(wish.y, all.minOf { it.y }, all.maxOf { it.y }))
                            scope.launch { face.snapTo(shape) }
                            val next = sizeAt(shape, given, sizes, large)
                            if (next != given) {
                                given = next
                                latest(next)
                            }
                            if (!change.pressed) break
                        }
                    } finally {
                        held.value = false
                    }
                }
            }
    ) {
        val radius = 21.dp.toPx() * grown.value
        val end = Offset(this.size.width - 13.dp.toPx(), this.size.height - 13.dp.toPx())
        val box = Offset(end.x - 2f * radius, end.y - 2f * radius)
        drawArc(Color.Black.copy(alpha = 0.22f), 12f, 66f, false, box, Size(2f * radius, 2f * radius), style = Stroke(7.dp.toPx(), cap = StrokeCap.Round))
        drawArc(Color.White.copy(alpha = 0.92f), 12f, 66f, false, box, Size(2f * radius, 2f * radius), style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** A widget in its cells, with the app's name underneath as on iOS. */
@Composable
internal fun WidgetSeat(
    entry: Entry.Widget, app: InstalledApp?, width: Dp, height: Dp, editing: Boolean, hidden: Boolean,
    reflow: Reflow, places: HashMap<String, LayoutCoordinates>, layers: HashMap<String, GraphicsLayer>,
    onOpen: () -> Unit, onRemove: () -> Unit, onSize: (Pair<Int, Int>) -> Unit
) {
    val context = LocalContext.current
    val slide = remember(entry.id) { reflow.slide(entry.id) }
    val picture = rememberGraphicsLayer()
    val label = LauncherState.prefs.showAppLabels
    val shape = cut(pt(Ios.WIDGET_CORNER))
    // A little wider than the icons above and below it, and a hair lower at the top.
    val side = pt(Ios.ICON_GAP / 2f - Ios.WIDGET_OUT)
    val head = 7.dp + pt(2.1f)
    val foot = (if (label) 34.dp else 14.dp) + pt(2.1f)
    val innerWidth = width - side * 2
    val innerHeight = height - foot
    val across = width / entry.w
    val downward = height / entry.h
    /** How large it is at each of its sizes, in dp. */
    fun faceOf(size: Pair<Int, Int>) = Offset((across * size.first - side * 2).value, (downward * size.second - foot).value)
    // It is as large as its seat, except while its corner is pulled, and then it springs back into it.
    val held = remember(entry.id) { mutableStateOf(false) }
    val goal = Offset(innerWidth.value, innerHeight.value)
    val face = remember(entry.id) { Animatable(goal, Offset.VectorConverter) }
    LaunchedEffect(goal, held.value) {
        if (held.value) Pulled.id = entry.id
        else {
            if (face.value != goal) face.animateTo(goal, iosSpring(0.44f, 0.74f))
            if (Pulled.id == entry.id) Pulled.id = null
        }
    }
    DisposableEffect(entry.id) {
        layers[entry.id] = picture
        onDispose {
            places.remove(entry.id)
            layers.remove(entry.id)
        }
    }
    val sway = if (editing) {
        rememberInfiniteTransition(label = "sway").animateFloat(
            -0.5f, 0.5f, infiniteRepeatable(tween(150 + abs(entry.id.hashCode() % 40), easing = LinearEasing), RepeatMode.Reverse),
            label = "sway_angle"
        )
    } else {
        null
    }
    Box(
        Modifier.fillMaxSize().onGloballyPositioned {
            places[entry.id] = it
            reflow.onPlaced(slide, it.positionInRoot())
        }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .graphicsLayer {
                    translationX = slide.shift.x
                    translationY = slide.shift.y
                    rotationZ = sway?.value ?: 0f
                    alpha = if (hidden) 0f else 1f
                }
                .padding(start = side, end = side, top = head, bottom = 7.dp)
        ) {
            Box(
                Modifier.layout { measurable, _ ->
                    val wide = (face.value.x.dp.roundToPx()).coerceAtLeast(1)
                    val tall = (face.value.y.dp.roundToPx()).coerceAtLeast(1)
                    val placed = measurable.measure(Constraints.fixed(wide, tall))
                    layout(wide, tall) { placed.place(0, 0) }
                }.drawWithContent {
                    picture.record { this@drawWithContent.drawContent() }
                    drawLayer(picture)
                }
            ) {
                if (OwnWidget.of(entry.key) != null) {
                    val large: Density.() -> IntSize = remember(face) { { IntSize(face.value.x.dp.roundToPx().coerceAtLeast(1), face.value.y.dp.roundToPx().coerceAtLeast(1)) } }
                    CompositionLocalProvider(LocalFace provides large) {
                        OwnCard(entry, enabled = !editing) { faceOf(it.w to it.h).let { size -> DpSize(size.x.dp, size.y.dp) } }
                    }
                } else if (entry.widgetId != 0) {
                    HostedWidget(entry.widgetId, innerWidth, innerHeight, Modifier.fillMaxSize().clip(shape))
                } else if (app != null) {
                    AppCard(app, wide = entry.w > 2, enabled = !editing, onOpen = onOpen)
                }
                // While editing, touches move the widget instead of using it.
                if (editing) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } })
            }
            if (label) {
                Spacer(Modifier.height(6.dp))
                IconLabel(entry.label)
            }
        }
        MinusCorner(
            editing && !hidden, "Remove widget", Modifier.padding(start = side, top = head).offset(x = pt(2f), y = pt(2f)), onRemove
        )
        val sizes = remember(entry.widgetId, entry.key, Widgets.changes) { sizesOf(context, entry) }
        if (editing && !hidden && sizes.size > 1) {
            SizeGrip(
                entry.w to entry.h, sizes, face, held, ::faceOf,
                Modifier.offset { IntOffset((side + face.value.x.dp - 35.dp).roundToPx(), (head + face.value.y.dp - 35.dp).roundToPx()) }, onSize
            )
        }
    }
}

/** Darkens what is drawn, and nothing beside it, for as long as a finger rests on it. */
private fun Modifier.pressedIn(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(Color.Black.copy(alpha = 0.34f), blendMode = BlendMode.SrcAtop)
    }

/** Draws the icon that is becoming an app, on Home. */
@Composable
private fun AppCover(cover: LaunchCover, progress: () -> Float) {
    if (cover.returning) return
    val dark = isSystemInDarkTheme()
    val filter = coverFilter()
    Canvas(Modifier.fillMaxSize()) { opening(cover.app, cover.from, progress(), Splash.of(cover.app, dark), cover.island, filter, cover.art) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppIcon(app: InstalledApp, showLabel: Boolean, badge: Boolean, onHold: (() -> Unit)? = null, jiggles: Boolean = false, onClick: () -> Unit) {
    val jiggle = if (jiggles) rememberJiggle(app.key) else null
    val interaction = remember { MutableInteractionSource() }
    val touch = remember { Touch() }
    val pressed = touch.down
    val scale = rememberFollowing(if (pressed) 0.88f else 1f, iosFloat(if (pressed) 0.16f else 0.32f, if (pressed) 0.9f else 0.6f))
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(pt(Ios.LABEL_WIDTH))
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                rotationZ = jiggle?.value ?: 0f
            }
            .touches(touch)
            .combinedClickable(interactionSource = interaction, indication = null, onLongClick = onHold, onClick = onClick)
            .semantics { contentDescription = app.label }
    ) {
        Box {
            AppArt(app, iconSide(), Modifier.spot(app.key))
            if (badge) Badge(Entry.App(app.key), Modifier.align(Alignment.TopEnd))
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            IconLabel(app.label, fresh = app.owner in Arrivals.unopened, archived = app.archived)
        }
    }
}

/** iOS shows a Search pill at rest and page dots while the pages move. Sliding along it flicks through pages. */
@Composable
private fun PageIndicator(
    pager: PagerState, count: Int, editing: Boolean, onSearch: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val latestCount by rememberUpdatedState(count)
    var scrubbing by remember { mutableStateOf(false) }
    val swiping = pager.isScrollInProgress || editing || scrubbing
    val pill = LauncherState.prefs.searchPill
    var showDots by remember { mutableStateOf(!pill) }
    LaunchedEffect(swiping, pill) {
        if (swiping || !pill) {
            showDots = true
        } else {
            delay(700L)
            showDots = false
        }
    }
    Box(
        modifier = Modifier.fillMaxWidth().height(34.dp),
        contentAlignment = Alignment.Center
    ) {
        if (LauncherState.prefs.siriButton && !editing) {
            val context = LocalContext.current
            GlassCard(17, Modifier.align(Alignment.CenterEnd).padding(end = 24.dp).size(34.dp), Alignment.Center) {
                Box(
                    Modifier.fillMaxSize().clickable { context.openSiri() }.semantics { contentDescription = "Siri" },
                    contentAlignment = Alignment.Center
                ) { SiriOrb(21.dp) }
            }
        }
        Box(Modifier.glass(pt(Ios.SEARCH_HEIGHT / 2f), airy = true)) {
            Row(
                modifier = Modifier
                    .pointerInput(Unit) {
                        val step = 22.dp.toPx()
                        var travelled = 0f
                        detectHorizontalDragGestures(
                            onDragStart = {
                                travelled = 0f
                                scrubbing = true
                            },
                            onDragEnd = { scrubbing = false },
                            onDragCancel = { scrubbing = false }
                        ) { change, amount ->
                            change.consume()
                            travelled += amount
                            val pages = (travelled / step).toInt()
                            if (pages != 0) {
                                travelled -= pages * step
                                val target = (pager.currentPage + pages).coerceIn(0, latestCount - 1)
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch { pager.scrollToPage(target) }
                            }
                        }
                    }
                    .clickable(onClick = onSearch)
                    .semantics { contentDescription = "Search apps" }
                    .height(pt(Ios.SEARCH_HEIGHT))
                    .padding(horizontal = pt(10.8f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedContent(
                    showDots, contentAlignment = Alignment.Center, label = "indicator",
                    transitionSpec = {
                        (fadeIn(tween(200, 60)) + scaleIn(iosFloat(0.36f, 0.86f), 0.8f)) togetherWith
                            (fadeOut(tween(130)) + scaleOut(tween(160), 0.8f)) using
                            SizeTransform(clip = false) { _, _ -> iosSpring(0.38f, 0.84f) }
                    }
                ) { dots -> Row(verticalAlignment = Alignment.CenterVertically) { if (dots) {
                    repeat(count) { index ->
                        Box(
                            Modifier
                                .padding(horizontal = 4.dp)
                                // The App Library at the end is a smaller dot.
                                .size(if (index == count - 1) 5.dp else 7.dp)
                                .graphicsLayer {
                                    // The light passes from dot to dot with the finger, not at the halfway point.
                                    val away = abs(pager.currentPage + pager.currentPageOffsetFraction - index).coerceIn(0f, 1f)
                                    alpha = 1f - 0.6f * away
                                }
                                .background(Color.White, CircleShape)
                        )
                    }
                } else {
                    Icon(Signs.Search, null, Modifier.size(pt(11.6f)), Color.White)
                    Spacer(Modifier.width(pt(3f)))
                    Text("Search", color = Color.White, fontSize = ptText(Ios.LABEL), fontWeight = FontWeight.Medium)
                } } }
            }
        }
    }
}

/** App Library: category cards that zoom open, and an alphabetical list while searching. */
@Composable
private fun AppLibraryPage(
    apps: List<InstalledApp>, flight: Flight, onHold: (InstalledApp) -> Unit, onLaunchApp: (InstalledApp) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var openCategory by remember { mutableStateOf<String?>(null) }
    // The middle of the card that was opened, in the whole screen.
    var hearth by remember { mutableStateOf(Offset.Zero) }
    val focusManager = LocalFocusManager.current
    val opened = LauncherState.recent
    val copies = LauncherState.prefs.showCopies
    val groups = remember(apps, opened, copies) {
        val shown = homeApps(apps, copies)
        val first = listOf(
            "Suggestions" to LauncherState.suggested(shown, 4),
            "Recently Added" to shown.sortedByDescending { it.installedAt }.take(16),
            "Work" to apps.filter { it.user != null }
        ).filter { it.second.isNotEmpty() }
        first + shown.filter { it.user == null }.groupBy { categoryOf(it.packageName, it.label, it.category) }.toList()
            // The fullest first, and the leftovers last.
            .sortedWith(compareBy({ it.first == "Other" }, { -it.second.size }, { it.first }))
    }
    val leaveSearch = {
        query = ""
        focusManager.clearFocus()
    }
    // Coming back from an app finds the library as it was, not the last search with its keyboard.
    val launchApp: (InstalledApp) -> Unit = {
        leaveSearch()
        onLaunchApp(it)
    }

    // Starts fresh each time, so nothing left open here can swallow Back on the Home Screen.
    LaunchedEffect(flight) {
        snapshotFlow { flight.shown() < 0.01f }.collect { away ->
            if (away) {
                openCategory = null
                query = ""
            }
        }
    }
    BackHandler(enabled = openCategory != null || searching || query.isNotEmpty()) {
        if (searching || query.isNotEmpty()) leaveSearch() else openCategory = null
    }
    val context = LocalContext.current
    val everyApp = LauncherState.everyApp
    val hidden = remember(everyApp, LauncherState.prefs.hiddenApps) { everyApp.filter { it.key in LauncherState.prefs.hiddenApps } }
    // As soon as the folder is left, by whatever way, it is shut. The screen going off shuts it as well.
    DisposableEffect(openCategory == HIDDEN) { onDispose { if (openCategory != HIDDEN) Guard.lock(Area.Hidden) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (openCategory == HIDDEN) openCategory = null }

    // The field stays where it is, over everything that scrolls, and what comes up to it dissolves underneath. The fade belongs to the screen and not to the
    // list, so that it does not go along when the list bounces.
    var fieldTall by remember { mutableIntStateOf(0) }
    val field = if (fieldTall > 0) with(LocalDensity.current) { fieldTall.toDp() } else pt(23f) + 24.dp
    CompositionLocalProvider(LocalGlassOnFrost provides true) {
    Box(modifier = Modifier.fillMaxSize().imePadding()) {
        val listing = searching || query.isNotEmpty()
        val view = if (listing) "search" else openCategory.orEmpty()
        AnimatedContent(
            targetState = view,
            modifier = Modifier.fillMaxSize().then(if (view.isEmpty() || listing) Modifier.fadeTop(field * 0.55f, field * 0.45f + 14.dp) else Modifier),
            transitionSpec = {
                when {
                    targetState == "search" || initialState == "search" ->
                        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                    // The apps of a category fly by themselves. The library only gives way to them, and is back before they have landed.
                    targetState.isNotEmpty() -> fadeIn(tween(1)) togetherWith (fadeOut(tween(150, 20)) + scaleOut(tween(220), targetScale = 0.95f))
                    else -> (fadeIn(tween(200, 80)) + scaleIn(Motion.arrive(), initialScale = 0.965f)) togetherWith fadeOut(tween(90, 250))
                }
            },
            label = "library_view"
        ) { shown ->
            when (shown) {
                "" -> Bouncy(Modifier.fillMaxSize()) { LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(pt(Ios.LIBRARY_GAP)),
                    verticalArrangement = Arrangement.spacedBy(pt(Ios.LIBRARY_ROW_GAP)),
                    contentPadding = PaddingValues(
                        start = pt(Ios.LIBRARY_SIDE), end = pt(Ios.LIBRARY_SIDE),
                        top = field + pt(Ios.LIBRARY_FIRST), bottom = 60.dp
                    ),
                    flingBehavior = iosFling(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(groups, key = { _, group -> group.first }) { index, (name, members) ->
                        CategoryCard(name, members, index, flight, onHold, launchApp) {
                            hearth = it
                            openCategory = name
                        }
                    }
                    // Always there, as on iOS, whether anything is in it or not. How much is in it is nobody's business either.
                    item(key = HIDDEN) {
                        CategoryCard(HIDDEN, emptyList(), groups.size, flight, onHold, launchApp) {
                            Guard.pass(context, Area.Hidden) {
                                hearth = it
                                openCategory = HIDDEN
                            }
                        }
                    }
                } }

                "search" -> LibraryList(
                    remember(apps, query) { apps.filter { it.names.contains(query.trim(), ignoreCase = true) } }, top = field,
                    onHold = {
                        focusManager.clearFocus()
                        onHold(it)
                    },
                    onLaunch = launchApp
                )

                else -> Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = field)) {
                    val leaves = openCategory != shown
                    // Whatever is scrolled into view later on was there all along.
                    var settled by remember { mutableStateOf(false) }
                    val words = remember { Animatable(0f) }
                    LaunchedEffect(leaves) {
                        words.animateTo(if (leaves) 0f else 1f, if (leaves) tween(110) else tween(220, 110))
                        settled = true
                    }
                    Text(
                        text = "‹  $shown",
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.graphicsLayer { alpha = words.value }.clickable { openCategory = null }.padding(8.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Bouncy(Modifier.fillMaxSize()) { LazyVerticalGrid(
                        columns = GridCells.Fixed(COLUMNS),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                        flingBehavior = iosFling(),
                        contentPadding = PaddingValues(bottom = 60.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(if (shown == HIDDEN) hidden else groups.firstOrNull { it.first == shown }?.second.orEmpty(), key = { _, app -> app.key }) { index, app ->
                            Box(Modifier.outOfCard(index, leaves, settled) { hearth }, contentAlignment = Alignment.Center) {
                                AppIcon(app, true, LauncherState.prefs.libraryBadges, onHold = { onHold(app) }) { launchApp(app) }
                            }
                        }
                    } }
                }
            }
        }
        Row(
            Modifier
                .graphicsLayer {
                    val p = flight.progress().coerceIn(0f, 1f)
                    alpha = (p * 2f - 1f).coerceIn(0f, 1f)
                    translationY = -(1f - p) * 60.dp.toPx()
                }
                .padding(horizontal = pt(Ios.LIBRARY_SIDE)).onSizeChanged { fieldTall = it.height },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) { SearchField(
                query = query,
                hint = "App Library",
                centred = true,
                onChange = { query = it },
                onGo = {
                    apps.firstOrNull { it.names.contains(query.trim(), ignoreCase = true) }?.let(launchApp)
                },
                modifier = Modifier.onFocusChanged { searching = it.isFocused }
            ) }
            // The field draws in to make room for the way out.
            AnimatedVisibility(
                visible = listing, enter = expandHorizontally(iosSpring(0.34f, 1f)) + fadeIn(tween(160)),
                exit = shrinkHorizontally(iosSpring(0.3f, 1f)) + fadeOut(tween(100))
            ) {
                Text(
                    "Cancel", color = Color.White, fontSize = ptText(16f), fontWeight = FontWeight.Medium, maxLines = 1,
                    modifier = Modifier.padding(start = pt(12f)).clickable { leaveSearch() }
                )
            }
        }
    }
    }
}

/**
 * An app of an open category, the [index]th, on its way out of the card at [hearth] and back into it. As measured on iPadOS 27, each app flies by itself: the outer
 * ones set off first, those in the middle a thirtieth of a second later, and on the way back it is the other way round.
 */
@Composable
private fun Modifier.outOfCard(index: Int, leaves: Boolean, settled: Boolean, hearth: () -> Offset): Modifier {
    val way = remember { Animatable(if (settled) 1f else 0f) }
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(leaves) {
        val column = abs(index % COLUMNS - (COLUMNS - 1) / 2f) / ((COLUMNS - 1) / 2f)
        val row = abs(index / COLUMNS - 1.5f) / 2.5f
        val out = maxOf(column, row).coerceAtMost(1f)
        delay((APPS_APART * (if (leaves) out else 1f - out)).toLong())
        way.animateTo(if (leaves) 0f else 1f, if (leaves) Motion.gather() else Motion.spread())
    }
    return this.onGloballyPositioned { place = it }.graphicsLayer {
        val t = way.value
        if (t == 1f) return@graphicsLayer
        place?.takeIf { it.isAttached }?.let { here ->
            val from = hearth() - here.positionInRoot() - Offset(size.width / 2f, size.height / 2f)
            translationX = from.x * (1f - t)
            translationY = from.y * (1f - t)
        }
        val grown = 0.16f + 0.84f * t
        scaleX = grown
        scaleY = grown
        alpha = (t * 3.2f).coerceIn(0f, 1f)
    }
}

/** Lets scrolling content dissolve under the search field instead of being cut off in a straight line. */
internal fun Modifier.fadeTop(from: Dp = 0.dp, over: Dp = 22.dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = from.toPx(), endY = (from + over).toPx()),
            blendMode = BlendMode.DstIn
        )
    }

/** The folder at the foot of the App Library that only its owner's finger opens. */
private const val HIDDEN = "Hidden"

/** The App Library's place in the Dock, as on iPad, showing the newest apps. */
@Composable
private fun LibraryButton(apps: List<InstalledApp>, modifier: Modifier, onClick: () -> Unit) {
    val size = iconSide()
    val copies = LauncherState.prefs.showCopies
    val newest = remember(apps, copies) { homeApps(apps, copies).sortedByDescending { it.installedAt }.take(4) }
    Box(modifier.size(size).glass(size * Ios.ICON_CORNER)) {
        Column(
            Modifier
                .fillMaxSize()
                .clickable(onClick = onClick)
                .semantics { contentDescription = "App Library" }
                .padding(size * 0.12f),
            verticalArrangement = Arrangement.spacedBy(size * 0.06f)
        ) {
            newest.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(size * 0.06f)) {
                    pair.forEach { AppArt(it, size * 0.35f) }
                }
            }
        }
    }
}

/** Four places without a picture and an eye that is shut. The same whether one app is hidden, or many, or none. */
@Composable
private fun HiddenCard(onOpen: () -> Unit) {
    val big = pt(Ios.LIBRARY_ICON)
    BoxWithConstraints(Modifier.fillMaxSize().clickable(onClick = onOpen).semantics { contentDescription = "Hidden apps" }) {
        val inset = ((maxWidth - big * 2) / 3).coerceAtLeast(4.dp)
        Column(Modifier.fillMaxSize().padding(inset), verticalArrangement = Arrangement.spacedBy(inset)) {
            repeat(2) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(inset)) {
                    repeat(2) {
                        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(big).clip(cut(big * Ios.ICON_CORNER)).background(Color.White.copy(alpha = 0.13f)))
                        }
                    }
                }
            }
        }
        Icon(Signs.VisibilityOff, null, Modifier.align(Alignment.Center).size(pt(34f)), Color.White)
    }
}

/** Three large launchable icons, then a small cluster that opens the whole category. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryCard(
    name: String,
    apps: List<InstalledApp>,
    index: Int,
    flight: Flight,
    onHold: (InstalledApp) -> Unit,
    onLaunchApp: (InstalledApp) -> Unit,
    onOpen: (Offset) -> Unit
) {
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    fun openFromHere() = onOpen(place?.takeIf { it.isAttached }?.boundsInRoot()?.center ?: Offset.Zero)
    var seat by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Sideways and in size it goes a little too far and back, upwards it does not, which bends its way into an arc.
    val still = flight.open == null || flight.progress() > 0.98f
    val across = remember { Animatable(if (still) 1f else 0f) }
    val upward = remember { Animatable(if (still) 1f else 0f) }
    val wing: () -> Pair<Float, Float> = {
        if (flight.open == null) flight.together(index).let { it to it }
        else if (flight.held() && flight.open.invoke()) flight.together(index).let { minOf(it, across.value) to minOf(it, upward.value) }
        else across.value to upward.value
    }
    val goes = flight.open?.invoke()
    LaunchedEffect(goes) {
        if (goes == null) return@LaunchedEffect
        if (goes && across.value == 1f && upward.value == 1f) return@LaunchedEffect
        if (!goes && flight.held()) {
            // From where the finger has let go of it.
            val at = flight.together(index)
            across.snapTo(minOf(at, across.value))
            upward.snapTo(minOf(at, upward.value))
        }
        val turn = index % 8
        delay((CARD_AFTER_CARD * (if (goes) turn else 7 - turn) / LauncherState.prefs.animationSpeed).toLong())
        launch { across.animateTo(if (goes) 1f else 0f, if (goes) Motion.card() else Motion.cardBack()) }
        upward.animateTo(if (goes) 1f else 0f, if (goes) Motion.cardUp() else Motion.cardBack())
    }
    Box(Modifier.onGloballyPositioned { seat = it }) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.graphicsLayer {
            val (t, u) = wing()
            if (t != 1f || u != 1f) {
                val here = seat?.takeIf { it.isAttached }
                if (here != null) {
                    val from = flight.anchor() - here.positionInRoot() - Offset(size.width / 2f, size.height / 2f)
                    translationX = from.x * (1f - t)
                    translationY = from.y * (1f - u)
                }
                val grown = 0.3f + 0.7f * t
                scaleX = grown
                scaleY = grown
                alpha = (t * 6f).coerceIn(0f, 1f)
            }
        }
    ) {
        val big = pt(Ios.LIBRARY_ICON)
        val mini = pt(Ios.LIBRARY_MINI)
        BoxWithConstraints(
            Modifier.fillMaxWidth().aspectRatio(1f).onGloballyPositioned { place = it }
                .glass(pt(Ios.LIBRARY_CORNER), gel = false)
        ) {
            if (name == HIDDEN) {
                HiddenCard(::openFromHere)
                return@BoxWithConstraints
            }
            // The same space around the four icons as between them.
            val inset = ((maxWidth - big * 2) / 3).coerceAtLeast(4.dp)
            Column(
                Modifier.fillMaxSize().clickable(onClick = ::openFromHere).padding(inset),
                verticalArrangement = Arrangement.spacedBy(inset)
            ) {
                repeat(2) { row ->
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(inset)) {
                        repeat(2) { column ->
                            val index = row * 2 + column
                            Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                                if (index == 3 && apps.size > 4) {
                                    val space = pt(Ios.LIBRARY_MINI_GAP)
                                    Column(verticalArrangement = Arrangement.spacedBy(space)) {
                                        apps.drop(3).take(4).chunked(2).forEach { pair ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(space)) {
                                                pair.forEach { AppArt(it, mini) }
                                            }
                                        }
                                    }
                                } else {
                                    apps.getOrNull(index)?.let { app ->
                                        Box {
                                            AppArt(
                                                app,
                                                big,
                                                Modifier.spot(app.key)
                                                    .combinedClickable(onLongClick = { onHold(app) }) { onLaunchApp(app) }
                                                    .semantics { contentDescription = app.label }
                                            )
                                            if (LauncherState.prefs.libraryBadges) Badge(Entry.App(app.key), Modifier.align(Alignment.TopEnd))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        IconLabel(name)
    }
    }
}
