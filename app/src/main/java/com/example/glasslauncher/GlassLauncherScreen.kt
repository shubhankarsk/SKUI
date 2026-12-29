package com.example.glasslauncher

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.RectF
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val COLUMNS = GRID_COLUMNS
private const val ROWS = GRID_ROWS
private const val WIDGET_ROWS = 2
private const val UNLOCK_DONE = 10f

/** Rows at the top of page one that belong to the clock widget when it is on. */
private fun clockRows() = if (LauncherState.prefs.showClock) WIDGET_ROWS else 0

/** One clock drives every icon after an unlock, so they move as a single sheet rather than 28 timers. */
private class UnlockMotion(val hidden: Boolean, val seconds: () -> Float, val centre: () -> Offset)

/** How far a spring released at time zero still has to travel: 1 at the start, settling to 0. */
fun landing(seconds: Float, response: Float = Motion.UNLOCK, damping: Float = 1f): Float {
    if (seconds <= 0f) return 1f
    val speed = 6.2831855f / response
    if (damping >= 1f) return exp(-speed * seconds) * (1f + speed * seconds)
    val swing = speed * sqrt(1f - damping * damping)
    val fade = exp(-damping * speed * seconds)
    return fade * (cos(swing * seconds) + damping * speed / swing * sin(swing * seconds))
}

/**
 * An app's icon on its way to becoming the whole screen, or coming back from it. [from] is where the
 * icon sits. Going out, it grows into a card that fills the screen, and Android fades the real window in
 * on top. Coming back, it drops from the middle of the screen into its place.
 */
private class LaunchCover(val app: InstalledApp, val from: Rect, val homeId: String?, val returning: Boolean)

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
 */
private class Flight(val progress: () -> Float, val anchor: () -> Offset, val shown: () -> Float = progress)

/** The bottom edge of the Notification Center sheet as it comes down, with the rounded corners of the screen. */
private data class SheetEdge(val bottom: Float, val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        // The upper corners stay out of sight above the screen.
        Outline.Rounded(RoundRect(0f, -2f * corner, size.width, bottom, CornerRadius(corner)))
}

/** An app whose own menu is open in the App Library, and where it was held. */
private class LibraryPick(val app: InstalledApp, val place: Rect)

private enum class Pull { Controls, Notifications, Search }

/** Slides icons from their old place to their new one after the layout changes under them. */
private class Reflow(private val scope: CoroutineScope) {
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

/** Keeps content composed and measured, ready to appear without a hitch, but only shows it on demand. */
private fun Modifier.placedWhen(shown: () -> Boolean): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { if (shown()) placeable.place(0, 0) }
}

@Composable
fun IosExactLauncherScreen(
    installedApps: List<InstalledApp>,
    defaultDockPackages: List<String>,
    unlockCycle: Int,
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
    val wallpaper = LauncherState.wallpaper
    val frosted = LauncherState.frosted

    val search = remember { Panel() }
    val controls = remember { Panel() }
    val drawer = remember { Panel() }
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
    var widgetsTidied by remember { mutableStateOf(false) }
    // The widget sheet, for one app or, with an empty key, for all of them.
    var galleryKey by remember { mutableStateOf<String?>(null) }
    var editMenu by remember { mutableStateOf(false) }
    val grids = remember { HashMap<Int, LayoutCoordinates>() }
    // Pictures of the widgets, so that a carried widget looks like itself.
    val widgetLayers = remember { HashMap<String, GraphicsLayer>() }
    val lastTouch = remember { arrayOf(Offset.Zero) }
    var layout by remember { mutableStateOf(LauncherState.store.layoutJson?.let { HomeLayout.fromJson(it) }) }

    var dragId by remember { mutableStateOf<String?>(null) }
    var mergeId by remember { mutableStateOf<String?>(null) }
    var dragPosition by remember { mutableStateOf(Offset.Zero) }
    var edgeDirection by remember { mutableIntStateOf(0) }
    // An empty page after the last one, there while an icon is being carried to it.
    var spare by remember { mutableStateOf(false) }
    val places = remember { HashMap<String, LayoutCoordinates>() }
    var dockPlace by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var folderOrigin by remember { mutableStateOf(TransformOrigin.Center) }

    val appsByKey = remember(installedApps) { installedApps.associateBy { it.key } }
    val dockGap = rememberDockGap()
    val iconPx = with(LocalDensity.current) { iconSide().toPx() }
    val latestIconPx by rememberUpdatedState(iconPx)
    val onHomePages = remember(installedApps, prefs.showCopies) { homeApps(installedApps, prefs.showCopies) }

    fun commit(wanted: HomeLayout) {
        val next = wanted.tidy()
        fun widgets(of: HomeLayout?) = of?.home.orEmpty().filterIsInstance<Entry.Widget>().map { it.widgetId }.toSet()
        (widgets(layout) - widgets(next)).filter { it != 0 }.forEach { Widgets.delete(it) }
        layout = next
        LauncherState.store.layoutJson = next.toJson()
    }

    // Never reconcile against the empty list shown while apps are still loading.
    LaunchedEffect(onHomePages) {
        if (installedApps.isNotEmpty()) {
            val current = layout ?: HomeLayout.initial(onHomePages, defaultDockPackages)
            commit(current.reconcile(onHomePages.map { it.key }, installedApps.map { it.key }))
            if (!widgetsTidied) {
                widgetsTidied = true
                Widgets.keepOnly(layout?.home.orEmpty().filterIsInstance<Entry.Widget>().map { it.widgetId }.toSet())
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
    val reserved = clockRows()
    val pages = remember(home, reserved, spare) { packHome(home, reserved) + if (spare) listOf(emptyList()) else emptyList() }
    val latestPages by rememberUpdatedState(pages)
    val libraryPage = pages.size
    val latestLibraryPage by rememberUpdatedState(libraryPage)
    val pagerState = rememberPagerState(pageCount = { latestLibraryPage + 1 })
    val unlockClock = remember { Animatable(UNLOCK_DONE) }
    var playedCycle by remember { mutableIntStateOf(unlockCycle) }
    LaunchedEffect(unlockCycle) {
        if (playedCycle == unlockCycle) return@LaunchedEffect
        if (LauncherState.prefs.unlockAnimation) {
            unlockClock.snapTo(0f)
            // It is over in a quarter of a second, so it must not start in the frames that waking up drops.
            repeat(2) { withFrameNanos { } }
            playedCycle = unlockCycle
            val length = 0.7f / LauncherState.prefs.animationSpeed
            unlockClock.animateTo(0.7f, tween((length * 1000).toInt(), easing = LinearEasing))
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
    val density = LocalDensity.current.density
    val reflow = remember { Reflow(scope) }
    val pullTravel = with(LocalDensity.current) { 300.dp.toPx() }

    /** [velocity] is in panel lengths per second, so a flick carries straight into the spring. */
    fun show(panel: Panel, open: Boolean, velocity: Float = 0f) {
        if (panel.open != open) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        // A keyboard left open by a search would cover the panel that is arriving.
        if (open && panel !== search) keyboardOwner.clearFocus()
        panel.open = open
        val speed = LauncherState.prefs.animationSpeed
        val motion = when {
            // Long enough to see the cards travel, with just a hint of overshoot on the way in.
            panel === drawer -> if (open) iosFloat(0.6f, 0.86f, speed) else iosFloat(0.5f, 0.95f, speed)
            panel === search -> Motion.search(open)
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
    val swipeFlight = remember(flies) { if (flies) Flight({ swiped() }, { dockCorner() }) else Flight({ 1f }, { dockCorner() }, { swiped() }) }
    val drawerFlight = remember { Flight({ drawer.progress.value }, { dockCorner() }) }

    // 1 while an app is opening over the Home Screen, springing back to 0 on return.
    val recede = remember { Animatable(0f) }
    val grow = remember { Animatable(0f) }
    var cover by remember { mutableStateOf<LaunchCover?>(null) }
    val latestCover by rememberUpdatedState(cover)
    val settle = remember(prefs.animationSpeed) { Motion.focus() }
    var libraryPick by remember { mutableStateOf<LibraryPick?>(null) }
    var removing by remember { mutableStateOf<InstalledApp?>(null) }
    var searchPill by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(returnSignal) {
        if (returnSignal > 0) {
            // By the time Home is let through behind a window that is closing, it is halfway back already.
            recede.snapTo(if (Homecoming.aimed) 0.5f else 1f)
            Homecoming.aimed = false
            recede.animateTo(0f, settle)
        }
    }
    LaunchedEffect(unlockCycle) {
        cover = null
        grow.snapTo(0f)
    }

    val popup = animateFloatAsState(
        targetValue = if (openFolderId != null) 1f else 0f,
        animationSpec = iosFloat(0.34f, 1f),
        label = "popup"
    )
    // Read only while drawing, so moving a panel never rebuilds the screen. All of Home, wallpaper and Dock
    // included, goes out of focus behind an app, Control Center, Search or a folder.
    val covered = { maxOf(popup.value, recede.value, controls.progress.value, search.progress.value).coerceIn(0f, 1f) }
    // The softened copy takes over early, while the difference is too small to see.
    val veil = { (covered() * 4f).coerceIn(0f, 1f) }
    // Behind an app and Search it also draws back a little.
    val sunk = { maxOf(recede.value, search.progress.value).coerceIn(0f, 1f) }
    // Notification Center has the icons fly apart toward the viewer as it comes down over them.
    val scattered = { notices.progress.value.coerceIn(0f, 1f) }
    val tipFits by remember {
        derivedStateOf { covered() < 0.01f && scattered() < 0.01f && menuId == null && pagerState.currentPage < latestLibraryPage && !editing }
    }

    fun boundsOf(id: String): Rect? = places[id]?.takeIf { it.isAttached }?.boundsInRoot()

    /** Where the icon itself is, without its label, if it can be seen. */
    fun iconRect(id: String): Rect? {
        val place = boundsOf(id) ?: return null
        val side = latestIconPx
        val left = place.center.x - side / 2f
        val seen = place.center.x > 0f && place.center.x < rootSize.width
        return if (seen && place.width > 0f) Rect(left, place.top, left + side, place.top + side) else null
    }

    /** Brings the icon back from the app that has just closed, or from one that never opened. */
    fun retreat() {
        val out = cover ?: return
        if (!out.returning) {
            // The app never covered Home, so the card simply shrinks back the way it came.
            scope.launch { recede.animateTo(0f, settle) }
            scope.launch {
                grow.animateTo(0f, settle)
                cover = null
            }
            return
        }
        if (Homecoming.aimed) {
            // The window itself shrinks into the icon.
            cover = null
            return
        }
        val target = out.homeId?.let { iconRect(it) }
            ?: out.from.takeIf { out.homeId == null && (drawer.open || pagerState.currentPage >= latestLibraryPage) }
        if (target == null) {
            cover = null
        } else {
            cover = LaunchCover(out.app, target, out.homeId, returning = true)
        }
        scope.launch { recede.animateTo(0f, settle) }
        scope.launch {
            grow.snapTo(1f)
            grow.animateTo(0f, Motion.close())
            cover = null
        }
    }

    /** Where the window of a closing app belongs: its icon, or the folder it is in, on the page in view. */
    fun homeOf(packageName: String, work: Boolean): Rect? {
        fun mine(key: String) = key.substringBefore('/') == packageName && (appsByKey[key]?.user != null) == work
        val opened = cover
        val inLibrary = drawer.open || pagerState.currentPage >= latestLibraryPage
        if (inLibrary) return opened?.takeIf { mine(it.app.key) }?.from
        val spots = (layout?.home.orEmpty() + layout?.dock.orEmpty()).filter { entry ->
            when (entry) {
                is Entry.App -> mine(entry.key)
                is Entry.Folder -> entry.keys.any { mine(it) }
                is Entry.Widget, is Entry.Break -> false
            }
        }
        // The very icon that opened it first, for apps that have more than one.
        val seen = spots.sortedByDescending { it.id == opened?.homeId }.firstNotNullOfOrNull { iconRect(it.id) } ?: return null
        // Home is drawn back a little while an app covers it. The window should land where the icon will come to rest.
        val scale = 1f - Motion.SINK * recede.value.coerceIn(0f, 1f)
        val middle = Offset(rootSize.width / 2f, rootSize.height / 2f)
        val centre = middle + (seen.center - middle) * (1f / scale)
        val half = latestIconPx / 2f
        return Rect(centre.x - half, centre.y - half, centre.x + half, centre.y + half)
    }
    val latestHomeOf by rememberUpdatedState(::homeOf)
    DisposableEffect(Unit) {
        val answer: (ComponentName, UserHandle) -> RectF? = { app, user ->
            latestHomeOf(app.packageName, user != Process.myUserHandle())?.let { RectF(it.left, it.top, it.right, it.bottom) }
        }
        Homecoming.placeOf = answer
        onDispose { if (Homecoming.placeOf === answer) Homecoming.placeOf = null }
    }

    // The phone stops drawing Home once an app covers it, so the way back is made ready then.
    val owner = LocalLifecycleOwner.current
    val latestRetreat by rememberUpdatedState(::retreat)
    DisposableEffect(owner) {
        val watcher = LifecycleEventObserver { _, event ->
            val out = latestCover
            if (event == Lifecycle.Event.ON_STOP) {
                // Nothing pulled down over Home is still there on the way back.
                island.value = false
                listOf(controls, notices, search).filter { it.showing }.forEach { panel ->
                    panel.open = false
                    scope.launch {
                        panel.progress.snapTo(0f)
                        panel.tug.snapTo(0f)
                    }
                }
            }
            if (event == Lifecycle.Event.ON_STOP && out != null) {
                cover = LaunchCover(out.app, out.from, out.homeId, returning = true)
            } else if (event == Lifecycle.Event.ON_RESUME && out != null) {
                latestRetreat()
            }
        }
        owner.lifecycle.addObserver(watcher)
        onDispose { owner.lifecycle.removeObserver(watcher) }
    }

    fun launch(app: InstalledApp, underFinger: Boolean = false) {
        val onHome = !drawer.open && !search.open && !controls.open && !notices.open && openFolderId == null &&
            pagerState.currentPage < latestLibraryPage
        val seat = if (onHome && !underFinger) iconRect(app.key) else null
        val half = latestIconPx / 2f
        // Opened from a list or a folder, it grows from under the finger.
        val from = seat ?: Rect(lastTouch[0].x - half, lastTouch[0].y - half, lastTouch[0].x + half, lastTouch[0].y + half)
        if (search.open) show(search, false)
        keyboardOwner.clearFocus()
        openFolderId = null
        menuId = null
        libraryPick = null
        val inLibrary = drawer.open || pagerState.currentPage >= latestLibraryPage
        cover = LaunchCover(app, from, if (seat != null || !inLibrary) app.key else null, returning = false)
        val opening = Motion.open()
        scope.launch { recede.animateTo(1f, opening) }
        scope.launch {
            grow.snapTo(0f)
            // Android 14 and later play their own animation for a new app, whatever a launcher asks for. Starting
            // it a tenth of a second in, once the icon fills most of the screen, leaves almost none of that to see.
            var started = false
            fun start() {
                if (started) return
                started = true
                onLaunchApp(app, android.graphics.Rect(from.left.toInt(), from.top.toInt(), from.right.toInt(), from.bottom.toInt()))
            }
            grow.animateTo(1f, opening) { if (value > 0.62f) start() }
            start()
            // Still on show after this long means a small window opened, or nothing did.
            delay(1500L)
            if (cover?.returning == false && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) retreat()
        }
    }

    /** Seats a new widget on the page being looked at, or as near to it as it fits. */
    fun addWidget(offer: WidgetOffer, size: Pair<Int, Int>, id: Int) {
        val current = layout ?: return
        val widget = Entry.Widget("widget:" + UUID.randomUUID(), id, offer.key, offer.appName, size.first, size.second)
        val page = pagerState.currentPage.coerceAtMost(latestPages.lastIndex)
        reflow.begin()
        val next = current.copy(home = seatWidget(current.home, widget, page, 0, 0, clockRows()))
        commit(next)
        val seat = packHome(next.home, clockRows()).flatten().first { it.entry.id == widget.id }
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            delay(80L)
            if (seat.page != pagerState.currentPage) pagerState.animateScrollToPage(seat.page)
        }
    }

    fun open(entry: Entry) {
        when (entry) {
            is Entry.Folder -> {
                val centre = boundsOf(entry.id)?.center
                folderOrigin = if (centre != null && rootSize.width > 0) {
                    TransformOrigin(centre.x / rootSize.width, centre.y / rootSize.height)
                } else {
                    TransformOrigin.Center
                }
                openFolderId = entry.id
            }
            is Entry.App -> if (!editing) appsByKey[entry.key]?.let { launch(it) }
            is Entry.Widget -> if (!editing) appsByKey[entry.key]?.let { launch(it, underFinger = true) }
            is Entry.Break -> Unit
        }
    }

    fun entryAt(position: Offset, except: String? = null): String? {
        val current = layout ?: return null
        return (current.home + current.dock)
            .map { it.id }
            .firstOrNull { it != except && boundsOf(it)?.contains(position) == true }
    }

    /** The layout with a carried widget seated under the finger, or null when that changes nothing. */
    fun seatedAt(id: String, position: Offset): HomeLayout? {
        val current = layout ?: return null
        val widget = current.home.firstOrNull { it.id == id } as? Entry.Widget ?: return null
        val page = pagerState.currentPage
        val grid = grids[page]?.takeIf { it.isAttached }?.boundsInRoot() ?: return null
        if (page >= latestLibraryPage || grid.width <= 0f || grid.height <= 0f) return null
        val x = ((position.x - grid.left) / grid.width * COLUMNS - widget.w / 2f).roundToInt().coerceIn(0, COLUMNS - widget.w)
        val top = if (page == 0) clockRows() else 0
        val y = ((position.y - grid.top) / grid.height * ROWS - widget.h / 2f).roundToInt()
            .coerceIn(top, (ROWS - widget.h).coerceAtLeast(top))
        val now = latestPages.flatten().firstOrNull { it.entry.id == id }
        if (now != null && now.page == page && now.x == x && now.y == y) return null
        val home = seatWidget(current.home, widget, page, x, y, clockRows())
        return if (home == current.home) null else current.copy(home = home)
    }

    fun drop(position: Offset) {
        val id = dragId ?: return
        dragId = null
        edgeDirection = 0
        val current = layout ?: return
        val merging = mergeId
        mergeId = null
        if (current.home.firstOrNull { it.id == id } is Entry.Widget) {
            reflow.begin()
            commit(seatedAt(id, position) ?: current)
            return
        }
        val targetId = entryAt(position, except = id)
        val page = pagerState.currentPage
        val alone = page in 1 until latestLibraryPage && latestPages.getOrNull(page).orEmpty().none { it.entry.id != id }
        spare = false
        val overDock = dockPlace?.takeIf { it.isAttached }?.boundsInRoot()?.contains(position) == true
        val next = when {
            merging != null -> current.merge(id, merging)
            overDock && current.dock.none { it.id == id } -> {
                val index = current.dock.count { (boundsOf(it.id)?.center?.x ?: Float.MAX_VALUE) < position.x }
                current.move(id, true, index)
            }
            alone -> current.toNewPage(id)
            // The icons have usually parted already, and the gap under the finger is this icon's own.
            overDock || boundsOf(id)?.contains(position) == true -> current
            targetId != null -> {
                val index = current.home.indexOfFirst { it.id == targetId }
                if (index < 0) current else current.move(id, false, index)
            }
            pagerState.currentPage < latestLibraryPage -> {
                val last = latestPages.getOrNull(pagerState.currentPage)?.lastOrNull { it.entry.id != id }?.entry?.id
                val others = current.home.filter { it.id != id }
                current.move(id, false, if (last == null) others.size else others.indexOfFirst { it.id == last } + 1)
            }
            else -> current
        }
        reflow.begin()
        commit(next)
    }

    // While an icon is carried, the others part to make room, or a folder starts to form under it.
    LaunchedEffect(dragId) {
        val id = dragId ?: return@LaunchedEffect
        var hovering: String? = null
        var since = 0L
        while (true) {
            delay(40L)
            val current = layout ?: continue
            if (current.home.firstOrNull { it.id == id } is Entry.Widget) {
                // A widget waits for the finger to settle, then the icons make room for all of it.
                val still = SystemClock.uptimeMillis()
                val place = "${(dragPosition.x / 90f).toInt()} ${(dragPosition.y / 90f).toInt()} ${pagerState.currentPage}"
                if (place != hovering) {
                    hovering = place
                    since = still
                } else if (since != 0L && still - since > 180L && edgeDirection == 0 && !pagerState.isScrollInProgress) {
                    since = 0L
                    seatedAt(id, dragPosition)?.let {
                        reflow.begin()
                        layout = it
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
                continue
            }
            val targetId = if (edgeDirection != 0 || pagerState.isScrollInProgress) null else entryAt(dragPosition, id)
            val bounds = targetId?.let { boundsOf(it) }
            if (targetId == null || bounds == null) {
                hovering = null
                mergeId = null
                continue
            }
            val overWidget = current.home.firstOrNull { it.id == targetId } is Entry.Widget
            val onCentre = !overWidget && (dragPosition - bounds.center).getDistance() < bounds.width * 0.24f
            val now = SystemClock.uptimeMillis()
            val spot = "$targetId $onCentre"
            if (spot != hovering) {
                hovering = spot
                since = now
                mergeId = null
                continue
            }
            if (now - since < (if (onCentre) 320L else 150L)) continue
            if (onCentre) {
                if (mergeId == null && current.merge(id, targetId) != current) {
                    mergeId = targetId
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                continue
            }
            val dockIndex = current.dock.indexOfFirst { it.id == targetId }
            val homeIndex = current.home.indexOfFirst { it.id == targetId }
            val next = when {
                homeIndex >= 0 -> current.move(id, false, homeIndex)
                current.dock.any { it.id == id } -> current.move(id, true, dockIndex)
                else -> current
            }
            if (next != current) {
                reflow.begin()
                layout = next
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            hovering = null
        }
    }

    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            val somethingOpen = search.open || controls.open || drawer.open || notices.open ||
                openFolderId != null || menuId != null || libraryPick != null || removing != null || galleryKey != null || editing
            if (search.open) show(search, false)
            if (controls.open) show(controls, false)
            if (drawer.open) show(drawer, false)
            if (notices.open) show(notices, false)
            openFolderId = null
            menuId = null
            libraryPick = null
            removing = null
            galleryKey = null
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
            if (next == latestLibraryPage && !spare && others > 0 && (layout?.home?.firstOrNull { it.id == dragId } !is Entry.Widget)) {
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
        siri.launch = { app ->
            // Without an icon on this page to grow from, the app comes out of the drop.
            lastTouch[0] = Offset(rootSize.width / 2f, rootSize.width * 0.17f)
            launch(app)
        }
        onDispose { siri.launch = null }
    }

    // Always handle Back so that a launcher never closes itself.
    BackHandler {
        when {
            galleryKey != null -> galleryKey = null
            removing != null -> removing = null
            libraryPick != null -> libraryPick = null
            notices.open -> show(notices, false)
            menuId != null -> menuId = null
            openFolderId != null -> openFolderId = null
            search.open -> show(search, false)
            controls.open -> show(controls, false)
            drawer.open -> show(drawer, false)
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
            .pointerInput(Unit) {
                // One place decides every downward pull, and sees the touch before the island or the
                // icons do. It commits early, ahead of the point where Android shows its own bar.
                val topStrip = 60.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (siri.shown) return@awaitEachGesture
                    val top = down.position.y < topStrip
                    lastTouch[0] = down.position
                    // As on iOS 27, a pull that starts on the island itself is for Siri.
                    val onIsland = LauncherState.prefs.siriPull && down.position.y < 44.dp.toPx() && abs(down.position.x - size.width / 2f) < 58.dp.toPx()
                    // A live widget may scroll, so pulls that begin on one belong to it.
                    if (galleryKey != null || removing != null || libraryPick != null || (!top && !editing && (entryAt(down.position)?.let { id ->
                            (layout?.home?.firstOrNull { it.id == id } as? Entry.Widget)?.widgetId ?: 0
                        } ?: 0) > 0 && !search.open && !controls.open && !drawer.open && !notices.open)
                    ) return@awaitEachGesture
                    // Touching anything else folds an open island away.
                    if (island.value && down.position.y > 230.dp.toPx()) island.value = false
                    if (editing || controls.open || search.open || notices.open || openFolderId != null || menuId != null ||
                        ((drawer.open || pagerState.currentPage == latestLibraryPage) && !top)
                    ) return@awaitEachGesture

                    val right = down.position.x > size.width / 2
                    val pull = when {
                        right && (top || down.position.y < size.height * 0.3f) -> Pull.Controls
                        top -> Pull.Notifications
                        else -> Pull.Search
                    }
                    val panel = when (pull) {
                        Pull.Controls -> controls
                        Pull.Notifications -> notices
                        Pull.Search -> search
                    }
                    // The notification cover stays under the finger; the others arrive over a shorter pull.
                    val travel = if (pull == Pull.Notifications) size.height.toFloat() else pullTravel
                    val tracker = VelocityTracker()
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
                            if (pull != Pull.Search) keyboardOwner.clearFocus()
                        }
                        val cancelled = !change.pressed && change.isConsumed
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        val reached = (base + (change.position.y - from) / travel).coerceAtLeast(0f)
                        // Past the end the panel still gives a little, like stretched rubber.
                        val shown = if (reached <= 1f || pull != Pull.Search) reached.coerceAtMost(1f) else 1f + 0.12f * (1f - exp(1f - reached))
                        if (change.pressed) {
                            scope.launch {
                                panel.progress.snapTo(shown)
                                panel.tug.snapTo(tugFor((change.position.y - from) / travel))
                            }
                        } else {
                            val speed = if (cancelled) 0f else tracker.calculateVelocity().y / travel
                            // If Android takes the touch away mid-pull, the pull still counts.
                            show(panel, cancelled || reached + speed * 0.2f > 0.3f, speed)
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
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (siri.shown || search.open || controls.open || drawer.open || notices.open || openFolderId != null || menuId != null ||
                        galleryKey != null || pagerState.currentPage == latestLibraryPage
                    ) return@awaitEachGesture

                    val pressedId = entryAt(down.position)
                    val wasEditing = editing
                    var dragging = false

                    if (!wasEditing) {
                        // Wait for a long press; a swipe or a tap ends the gesture early.
                        val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val change = awaitPointerEvent(PointerEventPass.Initial)
                                    .changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed || change.isConsumed ||
                                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                                ) break
                            }
                            true
                        }
                        if (released == true) return@awaitEachGesture
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        // Like iOS: holding an app shows its menu, holding empty space starts editing.
                        if (pressedId != null) menuId = pressedId else editing = true
                    } else if (pressedId == null) {
                        return@awaitEachGesture
                    }

                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial)
                            .changes.firstOrNull { it.id == down.id } ?: break
                        val moved = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        if (!dragging && moved && pressedId != null && change.pressed) {
                            dragging = true
                            menuId = null
                            editing = true
                            dragId = pressedId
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
                    if (dragging) drop(dragPosition)
                }
            }
    ) {
        // The Home Screen is recorded as it draws. Panels blur that recording and bend it in their glass.
        val homeLayer = rememberGraphicsLayer()
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Over the phone's own wallpaper the sharp icons must fade out from under the blur.
                    alpha = if (LauncherState.wallpaper == null) 1f - veil() else 1f
                }
                .drawWithContent {
                    homeLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(homeLayer)
                }
        ) {
            // With no photo chosen in SKUI Settings, the window shows the phone's own wallpaper.
            if (wallpaper != null) {
                Image(
                    bitmap = wallpaper,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val zoom = 1f + 0.05f * landing(motion.seconds(), response = 0.5f)
                        scaleX = zoom
                        scaleY = zoom
                    }
                )
            }
            if (frosted != null) {
                val frost = remember(frosted) { frosted.asImageBitmap() }
                Image(
                    bitmap = frost,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = library() }
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val libraryDim = (if (frosted == null) 0.45f else 0.08f) * library()
                        drawRect(Color.Black.copy(alpha = (LauncherState.prefs.wallpaperDim + libraryDim).coerceAtMost(0.9f)))
                    }
            )

            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val scale = (1f - Motion.SINK * sunk()) * (1f + 0.55f * scattered())
                    scaleX = scale
                    scaleY = scale
                    alpha = (1f - 1.7f * scattered()).coerceIn(0f, 1f)
                }
            ) {
                Bouncy(Modifier.fillMaxSize(), vertical = false) { HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    flingBehavior = PagerDefaults.flingBehavior(pagerState, snapAnimationSpec = Motion.page()),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // Pages sink back while the App Library opens over them from the Dock.
                            val p = drawer.progress.value.coerceIn(0f, 1f)
                            alpha = (1f - 2.2f * p).coerceIn(0f, 1f)
                            scaleX = 1f - 0.12f * p
                            scaleY = 1f - 0.12f * p
                        }
                ) { page ->
                    val cell: @Composable (Spot, Dp, Dp) -> Unit = { spot, width, height ->
                        val entry = spot.entry
                        if (entry is Entry.Widget) {
                            WidgetSeat(
                                entry, appsByKey[entry.key], width, height, editing,
                                hidden = dragId == entry.id, reflow = reflow, places = places, layers = widgetLayers,
                                onOpen = { open(entry) },
                                onRemove = {
                                    reflow.begin()
                                    layout?.let { now -> commit(now.copy(home = now.home.filter { it.id != entry.id })) }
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
                            launched = cover?.homeId == entry.id,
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
                            IconGrid(pages.getOrElse(page) { emptyList() }, motion, cell)
                            if (page == 0 && prefs.showClock) {
                                FlyIn(motion, Modifier.fillMaxWidth().fillMaxHeight(WIDGET_ROWS / ROWS.toFloat())) {
                                    ClockWidget {
                                        if (!editing) context.open(Intent(AlarmClock.ACTION_SHOW_ALARMS))
                                    }
                                }
                            }
                        }
                    }
                } }

                if (drawer.showing) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = (drawer.progress.value * 4f).coerceIn(0f, 1f) }
                            .pointerInput(Unit) { detectTapGestures { show(drawer, false) } }
                            .pointerInput(Unit) {
                                // Swiping right gathers the cards back into the Dock, under the finger.
                                val tracker = VelocityTracker()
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

                // The Dock slides off with the last page. Where the cards fly, it stays as the place they fly from
                // and only then clears away.
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .graphicsLayer {
                            // After an unlock it closes in from the middle of the screen, in one piece with the icons.
                            val left = if (motion.hidden) 1f else landing(motion.seconds())
                            val near = 1f + Motion.UNLOCK_ZOOM * left
                            scaleX = near
                            scaleY = near
                            val tall = size.height.coerceAtLeast(1f)
                            transformOrigin = TransformOrigin(0.5f, (tall - rootSize.height / 2f) / tall)
                            val gone = if (flies) library() else drawer.progress.value.coerceIn(0f, 1f)
                            translationX = if (flies) 0f else -swiped() * size.width
                            translationY = if (gone > 0.96f) 240.dp.toPx() else 0f
                            alpha = (1f - 1.5f * gone).coerceIn(0f, 1f) * (if (motion.hidden) 0f else ((1f - left) * 3f).coerceIn(0f, 1f))
                        }
                        .padding(bottom = dockGap)
                ) {
                    PageIndicator(
                        pager = pagerState,
                        count = libraryPage + 1,
                        editing = editing,
                        away = { search.progress.value },
                        onPlaced = { searchPill = it },
                        onSearch = { if (!editing) show(search, true) }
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
                                            launched = cover?.homeId == entry.id,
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
                        Box(dockModifier.glass(pt(Ios.DOCK_CORNER))) { dockIcons() }
                    } else {
                        Box(dockModifier) { dockIcons() }
                    }
                }
            }
        }

        Fog(homeLayer, covered, veil)

        val tipPlace = Modifier
            .align(Alignment.BottomCenter)
            .padding(start = 18.dp, end = 18.dp, bottom = dockGap + pt(Ios.HOME_BOTTOM))
        val isHome = remember(returnSignal) { context.isDefaultHome() }
        if (tipFits && layout != null && !isHome && !prefs.homeTipDismissed) {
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
            }
        }

        if (editing) {
            Row(
                // Beside the island, where the clock and battery were, so no icon is covered.
                Modifier
                    .fillMaxWidth()
                    .padding(top = if (prefs.iosStatusBar) ((topInset - 32.dp) / 2).coerceAtLeast(2.dp) else topInset)
                    .padding(horizontal = pt(36f)),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                EditPill("Edit") { editMenu = !editMenu }
                EditPill("Done") { editing = false }
            }
        }

        LaunchedEffect(editing) { editMenu = false }
        EditMenu(
            editing && editMenu,
            onWidgets = {
                editMenu = false
                galleryKey = ""
            },
            onCustomize = {
                editing = false
                context.openSkuiSettings()
            },
            onClose = { editMenu = false },
            modifier = Modifier.padding(start = pt(20f), top = topInset + 10.dp)
        )

        // Both pull-down panels are built shortly after start and kept ready, so the first pull does not stutter.
        var panelsReady by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            delay(1500L)
            panelsReady = true
        }
        CompositionLocalProvider(LocalGlassSource provides homeLayer) {
        // Keeps drawing the folder while its closing animation runs.
        val folder = (home + dock).filterIsInstance<Entry.Folder>().firstOrNull { it.id == openFolderId }
        var lastFolder by remember { mutableStateOf<Entry.Folder?>(null) }
        LaunchedEffect(folder) { if (folder != null) lastFolder = folder }
        AnimatedVisibility(
            visible = folder != null,
            enter = fadeIn(tween(140)) +
                scaleIn(iosFloat(0.42f, 0.82f), initialScale = 0.15f, transformOrigin = folderOrigin),
            exit = fadeOut(tween(200)) + scaleOut(tween(220), targetScale = 0.15f, transformOrigin = folderOrigin)
        ) {
            (folder ?: lastFolder)?.let { shown ->
                FolderOverlay(
                    folder = shown,
                    appsByKey = appsByKey,
                    editing = editing,
                    onRename = { name -> layout?.let { commit(it.rename(shown.id, name)) } },
                    onApp = { app ->
                        if (editing) {
                            layout?.let { commit(it.removeFromFolder(shown.id, app.key)) }
                        } else {
                            launch(app)
                        }
                    },
                    onClose = { openFolderId = null }
                )
            }
        }

        // Worked out once for each time a menu opens, so that nothing going on behind can restart it.
        val ask = remember(menuId, libraryPick) {
            val pick = libraryPick
            val entry = (home + dock).firstOrNull { it.id == menuId }
            val place = menuId?.let { boundsOf(it) }
            when {
                entry != null && place != null -> MenuAsk(entry, place, inLibrary = false)
                pick != null -> MenuAsk(Entry.App(pick.app.key), pick.place, inLibrary = true)
                else -> null
            }
        }
        // Keeps drawing the menu while it leaves.
        var lastAsk by remember { mutableStateOf<MenuAsk?>(null) }
        LaunchedEffect(menuId, libraryPick) { if (ask != null) lastAsk = ask }
        AnimatedVisibility(visible = ask != null, enter = fadeIn(tween(1)), exit = fadeOut(tween(90))) {
            (ask ?: lastAsk)?.let { shown ->
                fun leave() {
                    menuId = null
                    libraryPick = null
                }
                QuickActions(
                    ask = shown,
                    app = (shown.entry as? Entry.App)?.let { appsByKey[it.key] },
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
                        val seat = latestPages.flatten().firstOrNull { it.entry.id == shown.entry.id }
                        val now = layout
                        val next = when (val entry = shown.entry) {
                            is Entry.Widget -> entry.copy(w = size.first, h = size.second)
                            // An app gains SKUI's own card of that size, in its place.
                            is Entry.App -> appsByKey[entry.key]?.let {
                                Entry.Widget("widget:" + UUID.randomUUID(), 0, entry.key, it.label, size.first, size.second)
                            }
                            else -> null
                        }
                        if (now != null && next != null) {
                            reflow.begin()
                            commit(now.copy(home = seatWidget(
                                now.home, next, seat?.page ?: pagerState.currentPage.coerceAtMost(latestPages.lastIndex),
                                (seat?.x ?: 0).coerceAtMost(COLUMNS - next.w), seat?.y ?: 0, clockRows()
                            )))
                        }
                    },
                    onWidgets = { key ->
                        leave()
                        galleryKey = key
                    },
                    onConfigure = { id ->
                        leave()
                        onConfigureWidget(id)
                    },
                    onRemoveApp = {
                        leave()
                        removing = it
                    },
                    onRemoveWidget = { id ->
                        leave()
                        reflow.begin()
                        layout?.let { now -> commit(now.copy(home = now.home.filter { it.id != id })) }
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

        if (search.showing) {
            // Over a Home Screen already out of focus a lens would only smear the icons, so this glass is flat.
            CompositionLocalProvider(LocalGlassModule provides true) {
                SearchOverlay(
                    installedApps, topInset, active = search.open, progress = { search.progress.value },
                    from = { searchPill?.takeIf { it.isAttached }?.boundsInRoot() },
                    onLaunch = { launch(it) }, onClose = { show(search, false) }
                )
            }
        }

        // Dims the whole screen by itself, so its edges never show while the controls grow into place.
        Box(
            Modifier.fillMaxSize().placedWhen { controls.showing }.graphicsLayer {
                alpha = controls.progress.value.coerceIn(0f, 1f)
            }.background(Color.Black.copy(alpha = if (LauncherState.backdrop == null) 0.5f else Ios.panelDim))
        )
        if (panelsReady || controls.showing) {
            CompositionLocalProvider(
                LocalGlassPresence provides { controls.progress.value }, LocalGlassModule provides true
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

        // Notification Center comes down like a curtain: the photo behind it stays still and only its
        // edge moves, so the glass on the cards always lines up with it.
        if (panelsReady || notices.showing) {
            Box(
                Modifier
                    .fillMaxSize()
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
                    )
                    .graphicsLayer {
                        val p = notices.progress.value.coerceIn(0f, 1f)
                        clip = true
                        // At the very end the rounded corners pass below the screen.
                        val corner = 55.dp.toPx()
                        shape = SheetEdge(size.height * p + corner * ((p - 0.9f) * 10f).coerceIn(0f, 1f), corner)
                    }
                    .drawWithContent {
                        drawContent()
                        // Its lower edge is thick glass that catches the light.
                        val p = notices.progress.value.coerceIn(0f, 1f)
                        if (p < 1f) {
                            val edge = size.height * p
                            val corner = 55.dp.toPx()
                            drawRoundRect(
                                Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.6f)), edge - corner, edge
                                ),
                                Offset(0f, -2f * corner), Size(size.width, edge + 2f * corner), CornerRadius(corner), style = Stroke(3.dp.toPx())
                            )
                        }
                    }
            ) {
                if (wallpaper != null) {
                    Image(wallpaper, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                val shade = if (wallpaper == null) 0.55f else (0.5f * LauncherState.light - 0.08f).coerceIn(0f, 0.4f)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = shade)))
                Box(
                    Modifier.fillMaxSize().offset {
                        IntOffset(0, ((notices.progress.value.coerceAtMost(1f) - 1f) * rootSize.height).roundToInt())
                    }
                ) {
                    NoticeBoard(
                        topInset = topInset, bottomInset = pt(Ios.CORNER_UP + 50f), locked = false, active = notices.showing, state = noticeList,
                        onOpen = { notice ->
                            show(notices, false)
                            PhoneFeed.open(context, notice)
                        },
                        onAction = { it() }
                    )
                    CornerButtons(Modifier.align(Alignment.BottomCenter)) {
                        show(notices, false)
                        context.open(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                    }
                    HomeBar(Modifier.align(Alignment.BottomCenter))
                }
            }
        }

        // The sheet keeps its last page while it slides away.
        var lastGallery by remember { mutableStateOf("") }
        LaunchedEffect(galleryKey) { galleryKey?.let { lastGallery = it } }
        AnimatedVisibility(
            visible = galleryKey != null,
            enter = fadeIn(tween(160)) + slideInVertically(spring(dampingRatio = 0.9f, stiffness = 330f)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(220)) { it / 2 }
        ) {
            WidgetGallery(
                installedApps, (galleryKey ?: lastGallery).ifEmpty { null },
                onAdd = { offer, size ->
                    galleryKey = null
                    if (offer.info == null) addWidget(offer, size, 0) else onAddWidget(offer) { id -> addWidget(offer, size, id) }
                },
                onClose = { galleryKey = null }
            )
        }

        cover?.let { AppCover(it) { grow.value } }

        if (prefs.iosStatusBar && !editing && !systemBarUp) {
            HomeStatus(
                topInset, notices = { notices.progress.value }, controls = { controls.progress.value },
                onNotifications = { show(notices, !notices.open) }, onControls = { show(controls, !controls.open) },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
        if (prefs.showIsland) {
            CompositionLocalProvider(LocalGlassSource provides homeLayer) { DynamicIsland(
                Modifier.align(Alignment.TopCenter).padding(top = ((topInset - 34.dp) / 2).coerceAtLeast(2.dp))
                    .graphicsLayer { alpha = if (siri.covering) 0f else 1f },
                // While editing it draws back to the camera, to leave room for Edit and Done. For Siri it does so
                // because the drop pours out of the empty island.
                island, quiet = editing || siri.shown
            ) }
        }
        SiriStage(siri, if (LauncherState.wallpaper == null) null else homeLayer, ((topInset - 34.dp) / 2).coerceAtLeast(2.dp))
    }
}

/**
 * Home out of focus: a quarter-size copy whose blur deepens as something covers it. The copy is made once and
 * follows Home by itself, and nothing of it exists while Home is in the clear. It is a function of its own, so
 * that its coming and going does not rebuild the whole screen in the middle of an animation.
 */
@Composable
private fun Fog(home: GraphicsLayer, covered: () -> Float, veil: () -> Float) {
    val needed by remember { derivedStateOf { covered() > 0.002f } }
    if (!needed) return
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val small = IntSize(ceil(size.width / 4f).toInt().coerceAtLeast(1), ceil(size.height / 4f).toInt().coerceAtLeast(1))
            val copy = obtainGraphicsLayer().apply {
                record(size = small) { scale(0.25f, 0.25f, Offset.Zero) { drawLayer(home) } }
            }
            // At a quarter of the size this is four times as much, enough to melt icons into colour.
            val most = 18.dp.toPx()
            onDrawBehind {
                // In quarter steps, so that the slow end of a spring reuses the last result.
                val radius = maxOf(1f, (most * covered() * 4f).roundToInt() / 4f)
                copy.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                copy.alpha = veil()
                scale(4f, 4f, Offset.Zero) { drawLayer(copy) }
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
    title: String, words: String, action: String, onChoose: () -> Unit, onDismiss: () -> Unit, modifier: Modifier
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xF21C1C1E))
            .padding(18.dp)
    ) {
        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            words,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 14.sp
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "Not Now", color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp,
                modifier = Modifier.clickable(onClick = onDismiss).padding(vertical = 8.dp)
            )
            Text(
                action, color = Color(0xFF0A84FF), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onChoose).padding(vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun EditPill(label: String, onClick: () -> Unit) {
    GlassCard(20, Modifier) {
        Text(
            label,
            color = Color.White,
            fontSize = ptText(15f),
            lineHeight = ptText(18f),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable(onClick = onClick).padding(horizontal = pt(16f), vertical = pt(6f))
        )
    }
}

/** App icon with the Default, Dark, Clear or Tinted style from Settings. */
@Composable
internal fun AppArt(app: InstalledApp, size: Dp, modifier: Modifier = Modifier) {
    val style = LauncherState.prefs.iconStyle
    val tint = LauncherState.prefs.iconTint
    val glyph = app.glyph
    if (style == ICON_STYLE_CLEAR && glyph != null) {
        // Tiny icons inside folders sit on glass already, so they only need a faint tile.
        val tile = if (size < 32.dp) {
            modifier.size(size).clip(ContinuousShape(size * Ios.ICON_CORNER)).background(Color.White.copy(alpha = 0.16f))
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
    val filter = remember(style, tint) { iconFilter(style, tint) }
    Image(
        bitmap = app.icon,
        contentDescription = null,
        colorFilter = filter,
        filterQuality = FilterQuality.Medium,
        modifier = modifier.size(size)
    )
}

private fun iconFilter(style: Int, tint: Int): ColorFilter? = when (style) {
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
        is Entry.Widget, is Entry.Break -> Unit
        is Entry.Folder -> Box(Modifier.size(size).glass(size * Ios.ICON_CORNER)) {
            val small = size * 0.23f
            Column(Modifier.padding(size * 0.1f), verticalArrangement = Arrangement.spacedBy(size * 0.05f)) {
                entry.keys.take(9).chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(size * 0.05f)) {
                        row.forEach { key -> appsByKey[key]?.let { AppArt(it, small) } }
                    }
                }
            }
        }
    }
}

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
        is Entry.Break -> ""
    }
    val wiggle = if (editing) {
        val transition = rememberInfiniteTransition(label = "jiggle")
        transition.animateFloat(
            initialValue = -1.8f,
            targetValue = 1.8f,
            animationSpec = infiniteRepeatable(
                tween(120 + abs(entry.id.hashCode() % 40), easing = LinearEasing),
                RepeatMode.Reverse
            ),
            label = "jiggle_angle"
        )
    } else {
        null
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val slide = remember(entry.id) { reflow.slide(entry.id) }
    // Presses sink at once and spring back; an app hovering above makes its target swell into a folder.
    val pop = animateFloatAsState(
        targetValue = if (merging) 1.18f else if (pressed && !editing) 0.9f else 1f,
        animationSpec = iosFloat(0.3f, 0.62f),
        label = "icon_pop"
    )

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
                    // While the icon is out being an app, its place stays empty.
                    alpha = if (hidden || launched) 0f else if (pressed) 0.75f else 1f
                }
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .semantics { contentDescription = label }
        ) {
            Box {
                EntryArt(entry, appsByKey)
                if (LauncherState.prefs.badges) Badge(entry, Modifier.align(Alignment.TopEnd))
                if (entry is Entry.App) MinusCorner(editing, "Remove $label", Modifier.align(Alignment.TopStart), onRemove)
            }
            if (showLabel) {
                Spacer(Modifier.height(5.dp))
                IconLabel(label)
            }
        }
    }
}

/** The minus that grows on the corner of an icon while the Home Screen is being edited. */
@Composable
private fun MinusCorner(shown: Boolean, label: String, modifier: Modifier, onClick: () -> Unit) {
    AnimatedVisibility(
        visible = shown, modifier = modifier.offset(x = -pt(11f), y = -pt(11f)),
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
        is Entry.Widget, is Entry.Break -> emptyList()
    }
    val counts = PhoneFeed.counts
    val total = keys.map { ownerOf(it) }.distinct().sumOf { counts[it] ?: 0 }
    if (total == 0) return
    Box(
        modifier.offset(x = 8.dp, y = (-8).dp).height(23.dp).widthIn(min = 23.dp)
            .background(Color(0xFFFF3B30), CircleShape).padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(if (total > 99) "99+" else "$total", color = Color.White, fontSize = 14.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun IconLabel(label: String) {
    Text(
        text = label,
        color = Color.White,
        fontSize = ptText(Ios.LABEL),
        fontWeight = FontWeight.Medium,
        style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 6f)),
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
private fun FolderOverlay(
    folder: Entry.Folder,
    appsByKey: Map<String, InstalledApp>,
    editing: Boolean,
    onRename: (String) -> Unit,
    onApp: (InstalledApp) -> Unit,
    onClose: () -> Unit
) {
    // The field keeps its own copy so that saving on every keystroke cannot disturb the cursor.
    var name by remember(folder.id) { mutableStateOf(folder.name) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (LauncherState.backdrop == null) 0.4f else 0.15f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
            .imePadding()
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            BasicTextField(
                value = name,
                onValueChange = {
                    name = it
                    onRename(it)
                },
                singleLine = true,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Folder name" }
            )
            GlassCard(38, Modifier.fillMaxWidth().height(340.dp)) {
                Bouncy(Modifier.fillMaxSize()) { LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    flingBehavior = iosFling(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(folder.keys, key = { it }) { key ->
                        appsByKey[key]?.let { app ->
                            Box(contentAlignment = Alignment.Center) {
                                AppIcon(app, true) { onApp(app) }
                            }
                        }
                    }
                } }
            }
            if (editing) {
                Text("Tap an app to take it out of the folder", color = Color.White, fontSize = 13.sp)
            }
        }
    }
}

/**
 * Spotlight. The field grows out of the Search pill, whose place [from] tells, and rises with the keyboard,
 * while the suggestions appear on one card of glass. Go opens the first result.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchOverlay(
    apps: List<InstalledApp>,
    topInset: Dp,
    active: Boolean,
    progress: () -> Float,
    from: () -> Rect?,
    onLaunch: (InstalledApp) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var more by remember { mutableStateOf(true) }
    val focus = remember { FocusRequester() }
    val recent = LauncherState.recent
    val wanted = query.trim()
    val matches = remember(apps, wanted, recent, more) {
        // Like Spotlight: a few likely apps until something is typed.
        if (wanted.isEmpty()) {
            return@remember LauncherState.suggested(homeApps(apps, LauncherState.prefs.showCopies), (if (more) 2 else 1) * COLUMNS)
        }
        apps.filter { it.label.contains(wanted, ignoreCase = true) }
            // Personal apps before the work copies of the same name.
            .sortedWith(compareBy({ !it.label.startsWith(wanted, ignoreCase = true) }, { it.user != null }))
    }
    fun searchWeb() {
        onClose()
        context.open(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, wanted))
    }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(active) { if (active) focus.requestFocus() else focusManager.clearFocus() }
    // One swipe back leaves Search, rather than one for the keyboard and another for the rest.
    val keyboard = WindowInsets.isImeVisible
    var typed by remember { mutableStateOf(false) }
    LaunchedEffect(keyboard) {
        if (keyboard) typed = true else if (typed && active && query.isBlank()) onClose()
    }
    val dim = if (LauncherState.backdrop == null) 0.5f else Ios.panelDim * 0.8f
    val seat = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val start = remember { from() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black.copy(alpha = dim * progress().coerceIn(0f, 1f))) }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
            .navigationBarsPadding()
            .imePadding()
            .padding(start = pt(12f), end = pt(12f), top = topInset + 10.dp, bottom = pt(9f))
    ) {
        Column(
            Modifier.weight(1f).padding(horizontal = pt(4f)).graphicsLayer {
                // Follows once Home is out of focus, drifting up the last few points.
                val p = ((progress() - 0.3f) / 0.7f).coerceIn(0f, 1f)
                alpha = p
                translationY = (1f - p) * 14.dp.toPx()
            }
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = pt(4f), vertical = pt(10f)), horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val style = FontWeight.SemiBold
                Text(if (wanted.isEmpty()) "Siri Suggestions" else "Apps", color = Color.White, fontSize = ptText(15f), fontWeight = style)
                if (wanted.isEmpty()) {
                    Text(
                        if (more) "Show Less" else "Show More", color = Color.White.copy(alpha = 0.85f), fontSize = ptText(15f), fontWeight = style,
                        modifier = Modifier.clickable { more = !more }
                    )
                }
            }
            if (matches.isNotEmpty()) {
                GlassCard(28, Modifier.fillMaxWidth().weight(1f, fill = false).animateContentSize(iosSpring(0.36f, 0.95f)), gel = false) {
                    Bouncy(Modifier.clipToBounds()) { LazyVerticalGrid(
                        columns = GridCells.Fixed(COLUMNS),
                        verticalArrangement = Arrangement.spacedBy(pt(14f)),
                        contentPadding = PaddingValues(top = pt(15f), bottom = pt(13f), start = pt(3f), end = pt(3f)),
                        flingBehavior = iosFling()
                    ) {
                        items(matches, key = { it.key }) { app ->
                            Box(contentAlignment = Alignment.Center) {
                                AppIcon(app, true) { onLaunch(app) }
                            }
                        }
                    } }
                }
            }
            if (wanted.isNotEmpty()) {
                Spacer(Modifier.height(pt(10f)))
                GlassCard(22, Modifier.fillMaxWidth(), gel = false) {
                    MenuRow("Search the web for “$wanted”", Icons.Rounded.Search) { searchWeb() }
                }
            }
        }
        Spacer(Modifier.height(pt(9f)))
        Box(
            Modifier.onGloballyPositioned { seat[0] = it }.graphicsLayer {
                val p = progress()
                val here = seat[0]?.takeIf { it.isAttached }?.boundsInRoot()
                if (here != null && start != null && here.width > 0f && start.width > 0f) {
                    val left = 1f - p
                    scaleX = 1f - left * (1f - start.width / here.width)
                    scaleY = 1f - left * (1f - start.height / here.height)
                    translationX = (start.center.x - here.center.x) * left
                    translationY = (start.center.y - here.center.y) * left
                }
                alpha = (p * 5f).coerceIn(0f, 1f)
            }
        ) {
            SearchField(
                query = query,
                hint = "Search",
                onChange = { query = it },
                onGo = { matches.firstOrNull()?.let(onLaunch) ?: searchWeb() },
                modifier = Modifier.focusRequester(focus),
                onTalk = if (LauncherState.prefs.siriButton) {
                    {
                        onClose()
                        context.openSiri()
                    }
                } else {
                    null
                }
            )
        }
    }
}

@Composable
internal fun SearchField(
    query: String, hint: String, onChange: (String) -> Unit, onGo: () -> Unit, modifier: Modifier = Modifier,
    centred: Boolean = false, onTalk: (() -> Unit)? = null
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
            textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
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
                        Icon(Icons.Rounded.Search, null, Modifier.size(21.dp), ink)
                        Spacer(Modifier.width(7.dp))
                        if (query.isEmpty()) Text(hint, color = ink, fontSize = if (centred) 19.sp else 17.sp, maxLines = 1)
                    }
                    Box(Modifier.padding(start = 28.dp, end = if (onTalk != null) 30.dp else 0.dp).fillMaxWidth()) { field() }
                    if (onTalk != null) {
                        Icon(
                            Icons.Rounded.Mic, "Speak", Modifier.align(Alignment.CenterEnd).size(22.dp).clip(CircleShape).clickable(onClick = onTalk),
                            Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
            }
        )
    }
}

/**
 * After an unlock its content arrives from in front of the screen: three times as large, spread out past
 * the edges, and closing in on its place with everything else as one sheet.
 */
@Composable
private fun FlyIn(motion: UnlockMotion, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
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
                val left = landing(seconds)
                val near = 1f + Motion.UNLOCK_ZOOM * left
                translationX = out.x * (near - 1f)
                translationY = out.y * (near - 1f)
                scaleX = near
                scaleY = near
                alpha = ((1f - left) * 3f).coerceIn(0f, 1f)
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
                FlyIn(motion, Modifier.offset(x = wide * spot.x, y = tall * spot.y).size(width, height)) {
                    cell(spot, width, height)
                }
            }
        }
    }
}

/** A widget in its cells, with the app's name underneath as on iOS. */
@Composable
private fun WidgetSeat(
    entry: Entry.Widget, app: InstalledApp?, width: Dp, height: Dp, editing: Boolean, hidden: Boolean,
    reflow: Reflow, places: HashMap<String, LayoutCoordinates>, layers: HashMap<String, GraphicsLayer>,
    onOpen: () -> Unit, onRemove: () -> Unit
) {
    val slide = remember(entry.id) { reflow.slide(entry.id) }
    val picture = rememberGraphicsLayer()
    val label = LauncherState.prefs.showAppLabels
    val shape = ContinuousShape(pt(Ios.WIDGET_CORNER))
    // Ends where the icons above and below it end.
    val side = pt(Ios.ICON_GAP / 2f)
    val innerWidth = width - side * 2
    val innerHeight = height - if (label) 34.dp else 14.dp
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
                .fillMaxSize()
                .graphicsLayer {
                    translationX = slide.shift.x
                    translationY = slide.shift.y
                    rotationZ = sway?.value ?: 0f
                    alpha = if (hidden) 0f else 1f
                }
                .padding(horizontal = side, vertical = 7.dp)
        ) {
            Box(
                Modifier.size(innerWidth, innerHeight).drawWithContent {
                    picture.record { this@drawWithContent.drawContent() }
                    drawLayer(picture)
                }
            ) {
                if (entry.widgetId != 0) {
                    HostedWidget(entry.widgetId, innerWidth, innerHeight, Modifier.fillMaxSize().clip(shape))
                } else if (app != null) {
                    AppCard(app, wide = entry.w > 2, enabled = !editing, onOpen = onOpen)
                }
                // While editing, touches move the widget instead of using it.
                if (editing) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } })
            }
            if (label) {
                Spacer(Modifier.height(5.dp))
                IconLabel(entry.label)
            }
        }
        MinusCorner(
            editing && !hidden, "Remove widget", Modifier.padding(start = side, top = 7.dp).offset(x = pt(2f), y = pt(2f)), onRemove
        )
    }
}

/**
 * Draws the icon that is becoming an app, or the app that is becoming an icon again. On the iPhone the icon
 * is stretched to the shape of the app while the two change places, so on the way back it starts out tall.
 */
@Composable
private fun AppCover(cover: LaunchCover, progress: () -> Float) {
    val card = if (isSystemInDarkTheme()) Color(0xFF1A1A1A) else Color(0xFFF7F7F8)
    val style = LauncherState.prefs.iconStyle
    val tint = LauncherState.prefs.iconTint
    val filter = remember(style, tint) { iconFilter(style, tint) }
    Canvas(Modifier.fillMaxSize()) {
        val p = progress()
        val from = cover.from
        fun between(a: Float, b: Float) = a + (b - a) * p
        val wide: Float
        val high: Float
        val centre: Offset
        val strength: Float
        if (cover.returning) {
            wide = between(from.width, from.width * 2f).coerceAtLeast(1f)
            high = between(from.width, from.width * 3.1f).coerceAtLeast(1f)
            centre = Offset(between(from.center.x, size.width / 2f), between(from.center.y, size.height * 0.45f))
            strength = ((1f - p) * 9f).coerceIn(0f, 1f)
        } else {
            val left = between(from.left, 0f)
            val top = between(from.top, 0f)
            val right = between(from.right, size.width)
            val bottom = between(from.bottom, size.height)
            // Keeps the round corners of a small card almost until it fills the screen.
            val corner = from.width * 0.225f + (48.dp.toPx() - from.width * 0.225f) * (p * 4f).coerceAtMost(1f)
            drawRoundRect(
                card.copy(alpha = (p * 9f).coerceIn(0f, 1f)), Offset(left, top), Size(right - left, bottom - top),
                CornerRadius(minOf(corner, (right - left) / 2f))
            )
            // Android 12 and later open every app with its icon at about this size, so the two meet.
            wide = between(from.width, 108.dp.toPx())
            high = wide
            centre = Offset((left + right) / 2f, (top + bottom) / 2f)
            strength = 1f
        }
        translate(centre.x - wide / 2f, centre.y - high / 2f) {
            scale(wide / cover.app.icon.width, high / cover.app.icon.height, Offset.Zero) {
                drawImage(cover.app.icon, Offset.Zero, alpha = strength, colorFilter = filter)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppIcon(app: InstalledApp, showLabel: Boolean, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "icon_press"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(pt(Ios.LABEL_WIDTH))
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .combinedClickable(interactionSource = interaction, indication = null, onLongClick = onHold, onClick = onClick)
            .semantics { contentDescription = app.label }
    ) {
        AppArt(app, iconSide())
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            IconLabel(app.label)
        }
    }
}

/** iOS shows a Search pill at rest and page dots while the pages move. Sliding along it flicks through pages. */
@Composable
private fun PageIndicator(
    pager: PagerState, count: Int, editing: Boolean, away: () -> Float, onPlaced: (LayoutCoordinates) -> Unit, onSearch: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val latestCount by rememberUpdatedState(count)
    var scrubbing by remember { mutableStateOf(false) }
    val swiping = pager.isScrollInProgress || editing || scrubbing
    var showDots by remember { mutableStateOf(false) }
    LaunchedEffect(swiping) {
        if (swiping) {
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
        // While Search is open the pill has become its field.
        GlassCard(15, Modifier.onGloballyPositioned(onPlaced).graphicsLayer { alpha = (1f - 6f * away()).coerceIn(0f, 1f) }) {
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
                    .padding(horizontal = 12.dp),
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
                    Icon(Icons.Rounded.Search, null, Modifier.size(15.dp), Color.White)
                    Spacer(Modifier.width(3.dp))
                    Text("Search", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
    var origin by remember { mutableStateOf(TransformOrigin.Center) }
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

    CompositionLocalProvider(LocalGlassOnFrost provides true) {
    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        val listing = searching || query.isNotEmpty()
        Row(
            Modifier
                .graphicsLayer {
                    val p = flight.progress().coerceIn(0f, 1f)
                    alpha = (p * 2f - 1f).coerceIn(0f, 1f)
                    translationY = -(1f - p) * 60.dp.toPx()
                }
                .padding(horizontal = pt(Ios.LIBRARY_SIDE)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) { SearchField(
                query = query,
                hint = "App Library",
                centred = true,
                onChange = { query = it },
                onGo = {
                    apps.firstOrNull { it.label.contains(query.trim(), ignoreCase = true) }?.let(launchApp)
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
        val view = if (listing) "search" else openCategory.orEmpty()
        AnimatedContent(
            targetState = view,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val zoom = iosFloat(0.42f, 0.84f)
                when {
                    targetState == "search" || initialState == "search" ->
                        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                    targetState.isNotEmpty() ->
                        (fadeIn(tween(200)) + scaleIn(zoom, initialScale = 0.3f, transformOrigin = origin)) togetherWith
                            (fadeOut(tween(180)) + scaleOut(tween(260), targetScale = 1.25f, transformOrigin = origin))
                    else ->
                        (fadeIn(tween(220)) + scaleIn(zoom, initialScale = 1.25f, transformOrigin = origin)) togetherWith
                            (fadeOut(tween(160)) + scaleOut(tween(240), targetScale = 0.3f, transformOrigin = origin))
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
                        top = pt(Ios.LIBRARY_FIRST), bottom = 60.dp
                    ),
                    flingBehavior = iosFling(),
                    modifier = Modifier.fillMaxSize().fadeTop()
                ) {
                    itemsIndexed(groups, key = { _, group -> group.first }) { index, (name, members) ->
                        CategoryCard(name, members, index, flight, onHold, launchApp) {
                            origin = it
                            openCategory = name
                        }
                    }
                } }

                "search" -> LibraryList(
                    remember(apps, query) { apps.filter { it.label.contains(query.trim(), ignoreCase = true) } },
                    onHold = {
                        focusManager.clearFocus()
                        onHold(it)
                    },
                    onLaunch = launchApp
                )

                else -> Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                    Text(
                        text = "‹  $shown",
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { openCategory = null }.padding(8.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Bouncy(Modifier.fillMaxSize()) { LazyVerticalGrid(
                        columns = GridCells.Fixed(COLUMNS),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                        flingBehavior = iosFling(),
                        contentPadding = PaddingValues(bottom = 60.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(groups.firstOrNull { it.first == shown }?.second.orEmpty(), key = { it.key }) { app ->
                            Box(contentAlignment = Alignment.Center) {
                                AppIcon(app, true, onHold = { onHold(app) }) { launchApp(app) }
                            }
                        }
                    } }
                }
            }
        }
    }
    }
}

/** Lets scrolling content dissolve under the search field instead of being cut off in a straight line. */
internal fun Modifier.fadeTop(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = 22.dp.toPx()),
            blendMode = BlendMode.DstIn
        )
    }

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
    onOpen: (TransformOrigin) -> Unit
) {
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    fun openFromHere() {
        val here = place?.takeIf { it.isAttached }
        onOpen(
            if (here == null) {
                TransformOrigin.Center
            } else {
                val root = here.findRootCoordinates().size
                val centre = here.boundsInRoot().center
                TransformOrigin(centre.x / root.width, centre.y / root.height)
            }
        )
    }
    var seat by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(Modifier.onGloballyPositioned { seat = it }) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.graphicsLayer {
            // Each card leaves the Dock a moment after the one before it, and returns in reverse.
            val late = 0.45f * (index % 8) / 7f
            val t = ((flight.progress() - late) / (1f - late)).coerceIn(0f, 1.08f)
            if (t != 1f) {
                val here = seat?.takeIf { it.isAttached }
                if (here != null) {
                    val from = flight.anchor() - here.positionInRoot() - Offset(size.width / 2f, size.height / 2f)
                    translationX = from.x * (1f - t)
                    // Rising faster than it spreads gives the path a slight arc.
                    translationY = from.y * (1f - t) * (1f - 0.25f * t)
                }
                val grown = 0.14f + 0.86f * t
                scaleX = grown
                scaleY = grown
                alpha = (t * 5f).coerceIn(0f, 1f)
            }
        }
    ) {
        val big = pt(Ios.LIBRARY_ICON)
        val mini = pt(Ios.LIBRARY_MINI)
        BoxWithConstraints(
            Modifier.fillMaxWidth().aspectRatio(1f).onGloballyPositioned { place = it }
                .glass(pt(Ios.LIBRARY_CORNER), gel = false)
        ) {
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
                                        AppArt(
                                            app,
                                            big,
                                            Modifier
                                                .combinedClickable(onLongClick = { onHold(app) }) { onLaunchApp(app) }
                                                .semantics { contentDescription = app.label }
                                        )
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

@Composable
private fun ClockWidget(onClick: () -> Unit) {
    val prefs = LauncherState.prefs
    var epochSecond by remember { mutableLongStateOf(Instant.now().epochSecond) }
    LaunchedEffect(Unit) {
        while (true) {
            epochSecond = Instant.now().epochSecond
            delay(1000L)
        }
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // A medium iOS widget: as wide as the four icons under it, 338 by 158 points.
        Box(
            Modifier.fillMaxWidth().padding(horizontal = pt(Ios.ICON_GAP / 2f)).weight(1f, fill = false).aspectRatio(2.14f)
                .glass(pt(Ios.WIDGET_CORNER))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = onClick)
                    .semantics { contentDescription = "World clocks" }
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnalogClock(prefs.clockZoneA, epochSecond)
                AnalogClock(prefs.clockZoneB, epochSecond)
            }
        }
        Spacer(Modifier.height(5.dp))
        IconLabel("Clock")
    }
}

/** White face by day and black by night, like the iOS world clock. */
@Composable
private fun AnalogClock(zone: String, epochSecond: Long) {
    val instant = Instant.ofEpochSecond(epochSecond)
    val time = instant.atZone(ZoneId.of(zone))
    val local = instant.atZone(ZoneId.systemDefault())
    val minutes = (time.offset.totalSeconds - local.offset.totalSeconds) / 60
    val hours = abs(minutes) / 60
    val rest = abs(minutes) % 60
    val sign = if (minutes < 0) "−" else "+"
    val offsetLabel = if (rest == 0) "$sign$hours h" else "$sign$hours h $rest m"
    val day = time.hour in 6..17
    val face = if (day) Color.White else Color(0xFF1C1C1E)
    val ink = if (day) Color.Black else Color.White

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(84.dp)) {
            val radius = size.minDimension / 2f
            drawCircle(face, radius)
            repeat(12) { tick ->
                val angle = Math.toRadians(tick * 30.0)
                val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                drawLine(
                    ink,
                    center + direction * (radius * 0.82f),
                    center + direction * (radius * 0.92f),
                    1.5.dp.toPx(),
                    StrokeCap.Round
                )
            }
            fun hand(turn: Float, length: Float, width: Float, color: Color) {
                val angle = Math.toRadians(turn * 360.0 - 90.0)
                val end = Offset(
                    center.x + cos(angle).toFloat() * radius * length,
                    center.y + sin(angle).toFloat() * radius * length
                )
                drawLine(color, center, end, width.dp.toPx(), StrokeCap.Round)
            }
            hand((time.hour % 12 + time.minute / 60f) / 12f, 0.5f, 3.5f, ink)
            hand((time.minute + time.second / 60f) / 60f, 0.74f, 2.5f, ink)
            hand(time.second / 60f, 0.82f, 1f, Color(0xFFFF9F0A))
        }
        Spacer(Modifier.height(5.dp))
        Text(zoneCity(zone), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(offsetLabel, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
    }
}
