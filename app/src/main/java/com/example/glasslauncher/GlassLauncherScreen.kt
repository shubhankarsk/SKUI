package com.example.glasslauncher

import android.content.ComponentName
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlin.math.sqrt
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.gestures.detectTapGestures
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val COLUMNS = 4
private const val ROWS = 6
private const val WIDGET_ROWS = 2
private const val PAGE_APPS = COLUMNS * ROWS
private const val BOTTOM_AREA = 162
private const val UNLOCK_DONE = 10f

/** Apps that fit on page one, which gives up rows to the clock widget when it is on. */
private fun firstPageApps() = if (LauncherState.prefs.showClock) COLUMNS * (ROWS - WIDGET_ROWS) else PAGE_APPS

/** One clock drives every icon after an unlock, so they move as a single sheet rather than 28 timers. */
private class UnlockMotion(val hidden: Boolean, val seconds: () -> Float, val centre: () -> Offset)

/** How far a spring released at time zero still has to travel: 1 at the start, settling to 0. */
fun landing(seconds: Float, response: Float = 0.58f, damping: Float = 0.8f): Float {
    if (seconds <= 0f) return 1f
    val speed = 6.2831855f / response
    val swing = speed * sqrt(1f - damping * damping)
    val fade = exp(-damping * speed * seconds)
    return fade * (cos(swing * seconds) + damping * speed / swing * sin(swing * seconds))
}

/** The app whose icon grows into, and settles back out of, its window. */
private class LaunchMotion(val key: String?, val amount: () -> Float)

/** A panel over the Home Screen. A finger can drive [progress] directly, and springs finish the move. */
private class Panel {
    val progress = Animatable(0f)
    var open by mutableStateOf(false)
    val showing by derivedStateOf { open || progress.value > 0.002f }
}

/** Where App Library cards fly out from, and how far they have flown: 0 in the Dock, 1 in place. */
private class Flight(val progress: () -> Float, val anchor: () -> Offset)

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
            animate(1f, 0f, animationSpec = spring(dampingRatio = 0.78f, stiffness = 340f)) { left, _ ->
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
    onLaunchApp: (InstalledApp, android.graphics.Rect?) -> Unit,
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
    var layout by remember { mutableStateOf(LauncherState.store.layoutJson?.let { HomeLayout.fromJson(it) }) }

    var dragId by remember { mutableStateOf<String?>(null) }
    var mergeId by remember { mutableStateOf<String?>(null) }
    var dragPosition by remember { mutableStateOf(Offset.Zero) }
    var edgeDirection by remember { mutableIntStateOf(0) }
    val places = remember { HashMap<String, LayoutCoordinates>() }
    var dockPlace by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var folderOrigin by remember { mutableStateOf(TransformOrigin.Center) }

    val appsByKey = remember(installedApps) { installedApps.associateBy { it.key } }

    fun commit(next: HomeLayout) {
        layout = next
        LauncherState.store.layoutJson = next.toJson()
    }

    // Never reconcile against the empty list shown while apps are still loading.
    LaunchedEffect(installedApps) {
        if (installedApps.isNotEmpty()) {
            val current = layout ?: HomeLayout.initial(installedApps, defaultDockPackages)
            commit(current.reconcile(installedApps.map { it.key }))
        }
    }
    val resetsAtStart = remember { LauncherState.layoutResets }
    LaunchedEffect(LauncherState.layoutResets) {
        if (LauncherState.layoutResets != resetsAtStart && installedApps.isNotEmpty()) {
            commit(HomeLayout.initial(installedApps, defaultDockPackages))
        }
    }

    val home = layout?.home.orEmpty()
    val dock = layout?.dock.orEmpty()
    val morePages = home.drop(firstPageApps()).chunked(PAGE_APPS)
    val libraryPage = 1 + morePages.size
    val latestLibraryPage by rememberUpdatedState(libraryPage)
    val pagerState = rememberPagerState(pageCount = { latestLibraryPage + 1 })
    val unlockClock = remember { Animatable(UNLOCK_DONE) }
    var playedCycle by remember { mutableIntStateOf(unlockCycle) }
    LaunchedEffect(unlockCycle) {
        if (playedCycle == unlockCycle) return@LaunchedEffect
        if (LauncherState.prefs.unlockAnimation) {
            unlockClock.snapTo(0f)
            playedCycle = unlockCycle
            val length = 1.5f / LauncherState.prefs.animationSpeed
            unlockClock.animateTo(1.5f, tween((length * 1000).toInt(), easing = LinearEasing))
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
    val reflow = remember { Reflow(scope) }
    val pullTravel = with(LocalDensity.current) { 300.dp.toPx() }

    /** [velocity] is in panel lengths per second, so a flick carries straight into the spring. */
    fun show(panel: Panel, open: Boolean, velocity: Float = 0f) {
        if (panel.open != open) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        // A keyboard left open by a search would cover the panel that is arriving.
        if (open && panel !== search) keyboardOwner.clearFocus()
        panel.open = open
        val speed = LauncherState.prefs.animationSpeed
        val motion = if (panel === drawer) {
            // Long enough to see the cards travel, with just a hint of overshoot on the way in.
            spring<Float>(dampingRatio = if (open) 0.86f else 0.95f, stiffness = (if (open) 95f else 130f) * speed * speed)
        } else if (open) {
            spring<Float>(dampingRatio = 0.78f, stiffness = 260f * speed * speed)
        } else {
            spring<Float>(dampingRatio = 1f, stiffness = 380f * speed * speed)
        }
        scope.launch { panel.progress.animateTo(if (open) 1f else 0f, motion, velocity) }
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
    val swipeFlight = remember { Flight({ swiped() }, { dockCorner() }) }
    val drawerFlight = remember { Flight({ drawer.progress.value }, { dockCorner() }) }

    // 1 while an app is opening over the Home Screen, springing back to 0 on return.
    val recede = remember { Animatable(0f) }
    var launchedKey by remember { mutableStateOf<String?>(null) }
    val launchMotion = remember(launchedKey) { LaunchMotion(launchedKey) { recede.value } }
    val settle = spring<Float>(dampingRatio = 0.8f, stiffness = 240f * prefs.animationSpeed * prefs.animationSpeed)
    LaunchedEffect(returnSignal) {
        if (returnSignal > 0) {
            recede.snapTo(1f)
            recede.animateTo(0f, settle)
        }
    }

    val popup = animateFloatAsState(
        targetValue = if (openFolderId != null || menuId != null) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 380f),
        label = "popup"
    )
    // Read only while drawing, so moving a panel never rebuilds the screen.
    val covered = { maxOf(popup.value, controls.progress.value, search.progress.value, notices.progress.value).coerceIn(0f, 1f) }
    val tipFits by remember {
        derivedStateOf { covered() < 0.01f && pagerState.currentPage < latestLibraryPage && !editing }
    }

    fun boundsOf(id: String): Rect? = places[id]?.takeIf { it.isAttached }?.boundsInRoot()

    fun launch(app: InstalledApp) {
        val from = boundsOf(app.key)?.takeIf { it.width > 0f && !drawer.open }?.let {
            android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
        }
        if (search.open) show(search, false)
        keyboardOwner.clearFocus()
        openFolderId = null
        menuId = null
        launchedKey = app.key
        onLaunchApp(app, from)
        scope.launch {
            recede.animateTo(1f, tween(220))
            // Frames stop while the app is in front, so this only undoes a launch that never covered us.
            delay(900L)
            recede.animateTo(0f, settle)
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
        }
    }

    fun entryAt(position: Offset, except: String? = null): String? {
        val current = layout ?: return null
        return (current.home + current.dock)
            .map { it.id }
            .firstOrNull { it != except && boundsOf(it)?.contains(position) == true }
    }

    fun drop(position: Offset) {
        val id = dragId ?: return
        dragId = null
        edgeDirection = 0
        val current = layout ?: return
        val merging = mergeId
        mergeId = null
        val targetId = entryAt(position, except = id)
        val overDock = dockPlace?.takeIf { it.isAttached }?.boundsInRoot()?.contains(position) == true
        val next = when {
            merging != null -> current.merge(id, merging)
            overDock && current.dock.none { it.id == id } -> {
                val index = current.dock.count { (boundsOf(it.id)?.center?.x ?: Float.MAX_VALUE) < position.x }
                current.move(id, true, index)
            }
            // The icons have usually parted already, and the gap under the finger is this icon's own.
            overDock || boundsOf(id)?.contains(position) == true -> current
            targetId != null -> {
                val index = current.home.indexOfFirst { it.id == targetId }
                if (index < 0) current else current.move(id, false, index)
            }
            pagerState.currentPage < latestLibraryPage -> {
                val pageEnd = firstPageApps() + pagerState.currentPage * PAGE_APPS - 1
                current.move(id, false, pageEnd)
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
            val targetId = if (edgeDirection != 0 || pagerState.isScrollInProgress) null else entryAt(dragPosition, id)
            val bounds = targetId?.let { boundsOf(it) }
            if (targetId == null || bounds == null) {
                hovering = null
                mergeId = null
                continue
            }
            val onCentre = (dragPosition - bounds.center).getDistance() < bounds.width * 0.24f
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
                openFolderId != null || menuId != null || editing
            if (search.open) show(search, false)
            if (controls.open) show(controls, false)
            if (drawer.open) show(drawer, false)
            if (notices.open) show(notices, false)
            openFolderId = null
            menuId = null
            editing = false
            if (!somethingOpen) pagerState.animateScrollToPage(0)
        }
    }

    // Holding a dragged icon at a screen edge turns the page.
    LaunchedEffect(edgeDirection) {
        while (edgeDirection != 0) {
            delay(650L)
            val next = pagerState.currentPage + edgeDirection
            if (next in 0 until latestLibraryPage) pagerState.animateScrollToPage(next)
        }
    }

    // Always handle Back so that a launcher never closes itself.
    BackHandler {
        when {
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
                    val top = down.position.y < topStrip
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
                        val shown = if (reached <= 1f) reached else 1f + 0.12f * (1f - exp(1f - reached))
                        if (change.pressed) {
                            scope.launch { panel.progress.snapTo(shown) }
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
                    if (search.open || controls.open || drawer.open || notices.open || openFolderId != null || menuId != null ||
                        pagerState.currentPage == latestLibraryPage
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
        val blurLayer = rememberGraphicsLayer()
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Over the phone's own wallpaper the sharp icons must fade out from under the blur.
                    alpha = if (LauncherState.wallpaper == null) 1f - covered() else 1f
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
                        val zoom = 1f + 0.22f * landing(motion.seconds(), response = 0.9f, damping = 0.99f) + 0.05f * recede.value.coerceAtLeast(0f)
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
                        val libraryDim = (if (frosted == null) 0.45f else 0.2f) * library()
                        drawRect(Color.Black.copy(alpha = (LauncherState.prefs.wallpaperDim + libraryDim).coerceAtMost(0.9f)))
                    }
            )

            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val scale = 1f - 0.12f * recede.value - 0.05f * covered()
                    scaleX = scale
                    scaleY = scale
                }
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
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
                    val cell: @Composable (Entry) -> Unit = { entry ->
                        EntryIcon(
                            entry = entry,
                            appsByKey = appsByKey,
                            showLabel = prefs.showAppLabels,
                            editing = editing,
                            hidden = dragId == entry.id,
                            merging = mergeId == entry.id,
                            reflow = reflow,
                            places = places,
                            launchMotion = launchMotion,
                            onClick = { open(entry) }
                        )
                    }
                    val pagePadding = Modifier
                        .fillMaxSize()
                        .padding(top = topInset + 26.dp)
                        .navigationBarsPadding()
                        .padding(start = 14.dp, end = 14.dp, bottom = BOTTOM_AREA.dp)
                    when (page) {
                        libraryPage -> Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    // Holds still while the pages slide, because the cards fly in instead.
                                    val p = swiped()
                                    if (p > 0f && p < 1f) translationX = -(1f - p) * size.width
                                    alpha = (p * 4f).coerceIn(0f, 1f)
                                }
                                .padding(top = topInset + 12.dp)
                        ) {
                            AppLibraryPage(installedApps, swipeFlight) { launch(it) }
                        }
                        0 -> Column(pagePadding) {
                            if (prefs.showClock) {
                                FlyIn(motion, Modifier.weight(WIDGET_ROWS.toFloat()).fillMaxWidth()) {
                                    ClockWidget {
                                        if (!editing) context.open(Intent(AlarmClock.ACTION_SHOW_ALARMS))
                                    }
                                }
                            }
                            val start = if (prefs.showClock) WIDGET_ROWS else 0
                            IconRows(home.take(firstPageApps()), ROWS - start, motion, cell)
                        }
                        else -> Column(pagePadding) {
                            IconRows(morePages.getOrElse(page - 1) { emptyList() }, ROWS, motion, cell)
                        }
                    }
                }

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
                            .padding(top = topInset + 12.dp)
                    ) {
                        AppLibraryPage(installedApps, drawerFlight) { launch(it) }
                    }
                }

                // The dock stays put as the target the App Library flies from, and only then clears away.
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .graphicsLayer {
                            val rising = if (motion.hidden) 1f else landing(motion.seconds() - 0.06f)
                            translationY = if (library() > 0.96f) 240.dp.toPx() else rising * 190.dp.toPx()
                            alpha = (1f - 1.5f * library()).coerceIn(0f, 1f)
                        }
                        .navigationBarsPadding()
                ) {
                    PageIndicator(
                        pager = pagerState,
                        count = libraryPage + 1,
                        editing = editing,
                        onSearch = { if (!editing) show(search, true) }
                    )
                    val dockModifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .onGloballyPositioned { dockPlace = it }
                    val dockIcons: @Composable () -> Unit = {
                        Row(Modifier.fillMaxWidth().height(94.dp), verticalAlignment = Alignment.CenterVertically) {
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
                                            launchMotion = launchMotion,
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
                        GlassCard(38, dockModifier) { dockIcons() }
                    } else {
                        Box(dockModifier) { dockIcons() }
                    }
                }
            }
        }

        // The blur is drawn once at quarter size and faded in, which costs far less than animating a
        // full-size blur on every frame.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = covered() }
                .drawBehind {
                    val small = IntSize((size.width / 4f).roundToInt(), (size.height / 4f).roundToInt())
                    if (small.width == 0 || small.height == 0) return@drawBehind
                    blurLayer.record(small) {
                        scale(0.25f, 0.25f, Offset.Zero) { drawLayer(homeLayer) }
                    }
                    val radius = 6.dp.toPx()
                    blurLayer.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                    scale(4f, 4f, Offset.Zero) { drawLayer(blurLayer) }
                }
        )

        val tipPlace = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = BOTTOM_AREA.dp)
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
        if (dragged != null) {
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
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                EditPill("Customize") {
                    editing = false
                    context.openSkuiSettings()
                }
                EditPill("Done") { editing = false }
            }
        }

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
                scaleIn(spring(dampingRatio = 0.8f, stiffness = 320f), initialScale = 0.15f, transformOrigin = folderOrigin),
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

        val menuEntry = (home + dock).firstOrNull { it.id == menuId }
        val menuBounds = menuId?.let { boundsOf(it) }
        if (menuEntry != null && menuBounds != null) {
            QuickActions(
                entry = menuEntry,
                appsByKey = appsByKey,
                anchor = menuBounds,
                rootSize = rootSize,
                onEdit = {
                    menuId = null
                    editing = true
                },
                onClose = { menuId = null }
            )
        }

        if (search.showing) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val p = search.progress.value
                    alpha = (p * 1.4f).coerceIn(0f, 1f)
                    translationY = (p - 1f) * 48.dp.toPx()
                }
            ) {
                SearchOverlay(
                    installedApps, topInset, active = search.open,
                    onLaunch = { launch(it) }, onClose = { show(search, false) }
                )
            }
        }

        // Dims the whole screen by itself, so its edges never show while the controls grow into place.
        Box(
            Modifier.fillMaxSize().placedWhen { controls.showing }.graphicsLayer {
                alpha = controls.progress.value.coerceIn(0f, 1f)
            }.background(Color.Black.copy(alpha = if (LauncherState.backdrop == null) 0.5f else 0.18f))
        )
        if (panelsReady || controls.showing) {
            CompositionLocalProvider(LocalGlassPresence provides { controls.progress.value }) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .placedWhen { controls.showing }
                        .graphicsLayer {
                            val p = controls.progress.value
                            alpha = (p * 1.6f).coerceIn(0f, 1f)
                            scaleX = 0.82f + 0.18f * p
                            scaleY = 0.72f + 0.28f * p
                            transformOrigin = TransformOrigin(0.85f, 0f)
                        }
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
                                controls.progress.snapTo((controls.progress.value + amount / pullTravel).coerceIn(0f, 1.05f))
                            }
                        },
                        onRelease = { speed ->
                            val flick = speed / pullTravel
                            show(controls, controls.progress.value + flick * 0.2f > 0.72f, flick)
                        }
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
                    .drawWithContent {
                        clipRect(bottom = size.height * notices.progress.value.coerceAtLeast(0f)) {
                            this@drawWithContent.drawContent()
                        }
                    }
            ) {
                if (wallpaper != null) {
                    Image(wallpaper, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (wallpaper == null) 0.55f else 0.18f)))
                Box(
                    Modifier.fillMaxSize().offset {
                        IntOffset(0, ((notices.progress.value.coerceAtMost(1f) - 1f) * rootSize.height).roundToInt())
                    }
                ) {
                    NoticeBoard(
                        topInset = topInset, bottomInset = 90.dp, locked = false, active = notices.showing, state = noticeList,
                        onOpen = { notice ->
                            show(notices, false)
                            PhoneFeed.open(context, notice)
                        },
                        onAction = { it() }
                    )
                }
                Box(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 10.dp)
                        .width(140.dp).height(5.dp).background(Color.White.copy(alpha = 0.8f), CircleShape)
                )
            }
        }

        if (prefs.iosStatusBar && !editing && !systemBarUp) {
            IosStatusBar(
                height = topInset,
                onNotifications = { show(notices, !notices.open) },
                onControls = { show(controls, !controls.open) },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
        if (prefs.showIsland) {
            DynamicIsland(
                Modifier.align(Alignment.TopCenter).padding(top = ((topInset - 34.dp) / 2).coerceAtLeast(2.dp)),
                island
            )
        }
    }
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
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 7.dp)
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
            modifier.size(size).clip(RoundedCornerShape(size * 0.26f)).background(Color.White.copy(alpha = 0.16f))
        } else {
            modifier.size(size).glass(size * 0.26f)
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
    val size = LauncherState.prefs.iconSize.dp
    when (entry) {
        is Entry.App -> appsByKey[entry.key]?.let { AppArt(it, size) }
        is Entry.Folder -> GlassCard((size.value * 0.26f).roundToInt(), Modifier.size(size)) {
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
    launchMotion: LaunchMotion,
    onClick: () -> Unit
) {
    val label = when (entry) {
        is Entry.App -> appsByKey[entry.key]?.label.orEmpty()
        is Entry.Folder -> entry.name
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
    val isLaunching = launchMotion.key == entry.id
    val slide = remember(entry.id) { reflow.slide(entry.id) }
    // Presses sink at once and spring back; an app hovering above makes its target swell into a folder.
    val pop = animateFloatAsState(
        targetValue = if (merging) 1.18f else if (pressed && !editing) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 520f),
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
                .width(82.dp)
                .graphicsLayer {
                    rotationZ = wiggle?.value ?: 0f
                    translationX = slide.shift.x
                    translationY = slide.shift.y
                    val grow = pop.value * if (isLaunching) 1f + 0.7f * launchMotion.amount() else 1f
                    scaleX = grow
                    scaleY = grow
                    alpha = if (hidden) 0f else if (pressed) 0.75f else 1f
                }
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .semantics { contentDescription = label }
        ) {
            Box {
                EntryArt(entry, appsByKey)
                if (LauncherState.prefs.badges && !editing) Badge(entry, Modifier.align(Alignment.TopEnd))
            }
            if (showLabel) {
                Spacer(Modifier.height(5.dp))
                IconLabel(label)
            }
        }
    }
}

/** The red count of waiting notifications. A folder adds up the apps inside it. */
@Composable
private fun Badge(entry: Entry, modifier: Modifier) {
    val keys = when (entry) {
        is Entry.App -> listOf(entry.key)
        is Entry.Folder -> entry.keys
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
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 6f)),
        maxLines = 1,
        textAlign = TextAlign.Center,
        overflow = TextOverflow.Ellipsis
    )
}

/** Up to four of the app's own shortcuts. Android only shares them with the default Home app. */
private fun shortcutsFor(context: Context, app: InstalledApp): List<ShortcutInfo> = runCatching {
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

/** The long-press menu: the app's own shortcuts, then edit, info and delete. */
@Composable
private fun QuickActions(
    entry: Entry,
    appsByKey: Map<String, InstalledApp>,
    anchor: Rect,
    rootSize: IntSize,
    onEdit: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val app = (entry as? Entry.App)?.let { appsByKey[it.key] }
    val shortcuts = remember(entry.id) { app?.let { shortcutsFor(context, it) }.orEmpty() }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 420f)) }
    val below = anchor.center.y < rootSize.height * 0.5f

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.25f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
    ) {
        val iconSize = LauncherState.prefs.iconSize.dp
        Box(
            Modifier
                .offset {
                    IntOffset((anchor.center.x - iconSize.toPx() / 2f).roundToInt(), anchor.top.roundToInt())
                }
                .graphicsLayer {
                    scaleX = 1f + 0.12f * shown.value
                    scaleY = 1f + 0.12f * shown.value
                }
        ) {
            EntryArt(entry, appsByKey)
        }
        GlassCard(
            radius = 22,
            modifier = Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    val margin = 16.dp.roundToPx()
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        val x = (anchor.center.x - placeable.width / 2f).roundToInt()
                            .coerceIn(margin, (constraints.maxWidth - placeable.width - margin).coerceAtLeast(margin))
                        val y = if (below) {
                            (anchor.top + (iconSize + 18.dp).toPx()).roundToInt()
                        } else {
                            (anchor.top - placeable.height - 14.dp.toPx()).roundToInt()
                        }
                        placeable.place(x, y)
                    }
                }
                .graphicsLayer {
                    alpha = shown.value.coerceIn(0f, 1f)
                    scaleX = 0.4f + 0.6f * shown.value
                    scaleY = 0.4f + 0.6f * shown.value
                    transformOrigin = TransformOrigin(0.5f, if (below) 0f else 1f)
                }
                .width(250.dp)
        ) {
            Column(Modifier.background(Color.Black.copy(alpha = 0.3f))) {
                shortcuts.forEach { shortcut ->
                    MenuRow(shortcut.shortLabel?.toString().orEmpty()) {
                        onClose()
                        runCatching {
                            context.getSystemService(LauncherApps::class.java).startShortcut(shortcut, null, null)
                        }
                    }
                }
                MenuRow("Edit Home Screen", onClick = onEdit)
                if (app != null) {
                    val target = Uri.parse("package:${app.packageName}")
                    MenuRow("App Info") {
                        onClose()
                        if (app.user == null) {
                            context.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, target))
                        } else {
                            runCatching {
                                context.getSystemService(LauncherApps::class.java).startAppDetailsActivity(
                                    ComponentName(app.packageName, app.activityName), app.user, null, null
                                )
                            }
                        }
                    }
                    // Work apps belong to the company, which decides what can be removed.
                    if (app.user == null) {
                        MenuRow("Delete App", Color(0xFFFF6961)) {
                            onClose()
                            context.open(Intent(Intent.ACTION_DELETE, target))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, color: Color = Color.White, onClick: () -> Unit) {
    Text(
        label,
        color = color,
        fontSize = 16.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 13.dp)
    )
}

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
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    items(folder.keys, key = { it }) { key ->
                        appsByKey[key]?.let { app ->
                            Box(contentAlignment = Alignment.Center) {
                                AppIcon(app, true) { onApp(app) }
                            }
                        }
                    }
                }
            }
            if (editing) {
                Text("Tap an app to take it out of the folder", color = Color.White, fontSize = 13.sp)
            }
        }
    }
}

/** Spotlight-style search with the field above the keyboard. Go opens the first result. */
@Composable
private fun SearchOverlay(
    apps: List<InstalledApp>,
    topInset: Dp,
    active: Boolean,
    onLaunch: (InstalledApp) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val recent = LauncherState.recent
    val matches = remember(apps, query, recent) {
        val wanted = query.trim()
        // Like Spotlight: a few likely apps until something is typed.
        if (wanted.isEmpty()) return@remember LauncherState.suggested(apps, 2 * COLUMNS)
        apps.filter { it.label.contains(wanted, ignoreCase = true) }
            .sortedBy { !it.label.startsWith(wanted, ignoreCase = true) }
    }
    fun searchWeb() {
        onClose()
        context.open(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query.trim()))
    }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(active) { if (active) focus.requestFocus() else focusManager.clearFocus() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (LauncherState.backdrop == null) 0.5f else 0.22f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
            .navigationBarsPadding()
            .imePadding()
            .padding(start = 16.dp, end = 16.dp, top = topInset + 14.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            if (query.isBlank()) "Suggestions" else "Apps", color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp, top = 6.dp)
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(COLUMNS),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(matches, key = { it.key }) { app ->
                Box(contentAlignment = Alignment.Center) {
                    AppIcon(app, true) { onLaunch(app) }
                }
            }
        }
        if (query.isNotBlank()) {
            GlassCard(22, Modifier.fillMaxWidth()) { MenuRow("Search the web for “${query.trim()}”") { searchWeb() } }
        }
        SearchField(
            query = query,
            hint = "Search",
            onChange = { query = it },
            onGo = { matches.firstOrNull()?.let(onLaunch) ?: searchWeb() },
            modifier = Modifier.focusRequester(focus)
        )
    }
}

@Composable
internal fun SearchField(
    query: String, hint: String, onChange: (String) -> Unit, onGo: () -> Unit, modifier: Modifier = Modifier
) {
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
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .semantics { contentDescription = hint },
            decorationBox = { field ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), Color.White.copy(alpha = 0.7f))
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(hint, color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp)
                        }
                        field()
                    }
                }
            }
        )
    }
}

/**
 * After an unlock its content arrives from in front of the screen: large, spread out past the edges
 * and closing in on its place in true perspective, the middle of the screen landing first.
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
                val reach = (out.getDistance() / motion.centre().getDistance().coerceAtLeast(1f)).coerceAtMost(1f)
                val left = landing(seconds - 0.03f - 0.12f * reach)
                val near = 1f + 1.7f * left
                translationX = out.x * (near - 1f)
                translationY = out.y * (near - 1f)
                scaleX = near
                scaleY = near
                alpha = ((1f - left) * 2.4f).coerceIn(0f, 1f)
            },
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

/** A fixed iOS-style grid: icons fill from the top left and never scroll vertically. */
@Composable
private fun ColumnScope.IconRows(
    entries: List<Entry>,
    rows: Int,
    motion: UnlockMotion,
    cell: @Composable (Entry) -> Unit
) {
    repeat(rows) { r ->
        Row(Modifier.weight(1f).fillMaxWidth()) {
            repeat(COLUMNS) { c ->
                val entry = entries.getOrNull(r * COLUMNS + c)
                if (entry == null) {
                    Spacer(Modifier.weight(1f))
                } else {
                    key(entry.id) {
                        FlyIn(motion, Modifier.weight(1f)) {
                            cell(entry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppIcon(app: InstalledApp, showLabel: Boolean, onClick: () -> Unit) {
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
            .width(78.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = app.label }
    ) {
        AppArt(app, 60.dp)
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            IconLabel(app.label)
        }
    }
}

/** iOS shows a Search pill at rest and page dots while the pages move. Sliding along it flicks through pages. */
@Composable
private fun PageIndicator(pager: PagerState, count: Int, editing: Boolean, onSearch: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val latestCount by rememberUpdatedState(count)
    var scrubbing by remember { mutableStateOf(false) }
    val current = pager.currentPage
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
        modifier = Modifier.fillMaxWidth().height(40.dp),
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
        GlassCard(15, Modifier) {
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
                    .animateContentSize()
                    .height(30.dp)
                    .padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showDots) {
                    repeat(count) { index ->
                        Box(
                            Modifier
                                .padding(horizontal = 4.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = if (index == current) 1f else 0.4f))
                        )
                    }
                } else {
                    Icon(Icons.Rounded.Search, null, Modifier.size(15.dp), Color.White)
                    Spacer(Modifier.width(3.dp))
                    Text("Search", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

private fun categoryName(category: Int): String = when (category) {
    0 -> "Games"
    1 -> "Music"
    2 -> "Video"
    3 -> "Photos"
    4 -> "Social"
    5 -> "News"
    6 -> "Travel"
    7 -> "Productivity"
    8 -> "Utilities"
    else -> "Other"
}

/** App Library: category cards that zoom open, and an alphabetical list while searching. */
@Composable
private fun AppLibraryPage(apps: List<InstalledApp>, flight: Flight, onLaunchApp: (InstalledApp) -> Unit) {
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var openCategory by remember { mutableStateOf<String?>(null) }
    var origin by remember { mutableStateOf(TransformOrigin.Center) }
    val focusManager = LocalFocusManager.current
    val opened = LauncherState.recent
    val groups = remember(apps, opened) {
        val first = listOf(
            "Suggestions" to LauncherState.suggested(apps, 4),
            "Recently Added" to apps.sortedByDescending { it.installedAt }.take(16),
            "Work" to apps.filter { it.user != null }
        ).filter { it.second.isNotEmpty() }
        first + apps.filter { it.user == null }.groupBy { categoryName(it.category) }.toList()
            .sortedBy { if (it.first == "Other") "~" else it.first }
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
        snapshotFlow { flight.progress() < 0.01f }.collect { away ->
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
        Box(
            Modifier
                .graphicsLayer {
                    val p = flight.progress().coerceIn(0f, 1f)
                    alpha = (p * 2f - 1f).coerceIn(0f, 1f)
                    translationY = -(1f - p) * 60.dp.toPx()
                }
                .padding(horizontal = 18.dp)
        ) {
            SearchField(
                query = query,
                hint = "App Library",
                onChange = { query = it },
                onGo = {
                    apps.firstOrNull { it.label.contains(query.trim(), ignoreCase = true) }?.let(launchApp)
                },
                modifier = Modifier.onFocusChanged { searching = it.isFocused }
            )
        }
        val view = if (searching || query.isNotEmpty()) "search" else openCategory.orEmpty()
        AnimatedContent(
            targetState = view,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val zoom = spring<Float>(dampingRatio = 0.82f, stiffness = 300f)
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
                "" -> LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 60.dp),
                    modifier = Modifier.fillMaxSize().fadeTop()
                ) {
                    itemsIndexed(groups, key = { _, group -> group.first }) { index, (name, members) ->
                        CategoryCard(name, members, index, flight, launchApp) {
                            origin = it
                            openCategory = name
                        }
                    }
                }

                "search" -> {
                    val matches = apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
                    LazyColumn(
                        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 60.dp),
                        modifier = Modifier.fillMaxSize().fadeTop()
                    ) {
                        items(matches, key = { it.key }) { app ->
                            Row(
                                Modifier.fillMaxWidth().clickable { launchApp(app) }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppArt(app, 44.dp)
                                Spacer(Modifier.width(14.dp))
                                Text(app.label, color = Color.White, fontSize = 17.sp, maxLines = 1)
                            }
                        }
                    }
                }

                else -> Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                    Text(
                        text = "‹  $shown",
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { openCategory = null }.padding(8.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(COLUMNS),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                        contentPadding = PaddingValues(bottom = 60.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(groups.firstOrNull { it.first == shown }?.second.orEmpty(), key = { it.key }) { app ->
                            Box(contentAlignment = Alignment.Center) {
                                AppIcon(app, true) { launchApp(app) }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

/** Lets scrolling content dissolve under the search field instead of being cut off in a straight line. */
private fun Modifier.fadeTop(): Modifier = this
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
    val size = LauncherState.prefs.iconSize.dp
    val newest = remember(apps) { apps.sortedByDescending { it.installedAt }.take(4) }
    GlassCard((size.value * 0.26f).roundToInt(), modifier.size(size)) {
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
@Composable
private fun CategoryCard(
    name: String,
    apps: List<InstalledApp>,
    index: Int,
    flight: Flight,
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
        GlassCard(
            30,
            Modifier.fillMaxWidth().aspectRatio(1f).onGloballyPositioned { place = it },
            gel = false
        ) {
            Column(Modifier.fillMaxSize().clickable(onClick = ::openFromHere).padding(12.dp)) {
                repeat(2) { row ->
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        repeat(2) { column ->
                            val index = row * 2 + column
                            Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                                if (index == 3 && apps.size > 4) {
                                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        apps.drop(3).take(4).chunked(2).forEach { pair ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                pair.forEach { AppArt(it, 26.dp) }
                                            }
                                        }
                                    }
                                } else {
                                    apps.getOrNull(index)?.let { app ->
                                        AppArt(
                                            app,
                                            58.dp,
                                            Modifier
                                                .clickable { onLaunchApp(app) }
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
        GlassCard(26, Modifier.fillMaxWidth().padding(horizontal = 8.dp).weight(1f, fill = false).aspectRatio(2.14f)) {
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
