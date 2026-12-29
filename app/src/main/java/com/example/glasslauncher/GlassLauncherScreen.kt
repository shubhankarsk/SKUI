package com.example.glasslauncher

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Process
import android.provider.AlarmClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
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
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val COLUMNS = 4
private const val ROWS = 6
private const val WIDGET_ROWS = 2
private const val PAGE_APPS = COLUMNS * ROWS
private const val BOTTOM_AREA = 162

/** Apps that fit on page one, which gives up rows to the clock widget when it is on. */
private fun firstPageApps() = if (LauncherState.prefs.showClock) COLUMNS * (ROWS - WIDGET_ROWS) else PAGE_APPS

/** State shared by every item that takes part in the unlock fly-in. */
private data class UnlockMotion(val cycle: Int, val hidden: Boolean)

/** The app whose icon grows into, and settles back out of, its window. */
private class LaunchMotion(val key: String?, val amount: () -> Float)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IosExactLauncherScreen(
    installedApps: List<InstalledApp>,
    defaultDockPackages: List<String>,
    unlockCycle: Int,
    screenWasOff: Boolean,
    homeSignal: Int,
    returnSignal: Int,
    onLaunchApp: (InstalledApp, android.graphics.Rect?) -> Unit
) {
    val context = LocalContext.current
    val prefs = LauncherState.prefs
    val wallpaper = LauncherState.wallpaper
    val backdrop = LauncherState.backdrop

    var showSearch by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var menuId by remember { mutableStateOf<String?>(null) }
    var layout by remember { mutableStateOf(LauncherState.store.layoutJson?.let { HomeLayout.fromJson(it) }) }

    var dragId by remember { mutableStateOf<String?>(null) }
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
    val motion = if (prefs.unlockAnimation) UnlockMotion(unlockCycle, screenWasOff) else UnlockMotion(0, false)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    // 0 on the icon pages, 1 on the App Library.
    val library = {
        (pagerState.currentPage + pagerState.currentPageOffsetFraction - (latestLibraryPage - 1)).coerceIn(0f, 1f)
    }

    // 1 while an app is opening over the Home Screen, springing back to 0 on return.
    val recede = remember { Animatable(0f) }
    var launchedKey by remember { mutableStateOf<String?>(null) }
    val launchMotion = LaunchMotion(launchedKey) { recede.value }
    val settle = spring<Float>(dampingRatio = 0.8f, stiffness = 240f * prefs.animationSpeed * prefs.animationSpeed)
    LaunchedEffect(returnSignal) {
        if (returnSignal > 0) {
            recede.snapTo(1f)
            recede.animateTo(0f, settle)
        }
    }

    val wallpaperZoom = remember { Animatable(0f) }
    LaunchedEffect(motion.cycle) {
        if (motion.cycle > 0) {
            wallpaperZoom.snapTo(1f)
            wallpaperZoom.animateTo(0f, tween((900 / prefs.animationSpeed).toInt(), easing = FastOutSlowInEasing))
        }
    }

    val covered by animateFloatAsState(
        targetValue = if (showSearch || showControls || openFolderId != null || menuId != null) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 380f),
        label = "covered"
    )

    fun boundsOf(id: String): Rect? = places[id]?.takeIf { it.isAttached }?.boundsInRoot()

    fun launch(app: InstalledApp) {
        val from = boundsOf(app.key)?.takeIf { it.width > 0f }?.let {
            android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
        }
        showSearch = false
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
        val targetId = entryAt(position, except = id)
        val target = targetId?.let { boundsOf(it) }
        val onCentre = target != null &&
            (position - target.center).getDistance() < target.width * 0.3f
        val overDock = dockPlace?.takeIf { it.isAttached }?.boundsInRoot()?.contains(position) == true
        val next = when {
            targetId != null && onCentre && current.merge(id, targetId) != current ->
                current.merge(id, targetId)
            overDock -> {
                val index = current.dock.count {
                    it.id != id && (boundsOf(it.id)?.center?.x ?: Float.MAX_VALUE) < position.x
                }
                current.move(id, true, index)
            }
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
        commit(next)
    }

    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            val somethingOpen = showSearch || showControls || openFolderId != null || menuId != null || editing
            showSearch = false
            showControls = false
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
            menuId != null -> menuId = null
            openFolderId != null -> openFolderId = null
            showSearch -> showSearch = false
            showControls -> showControls = false
            editing -> editing = false
            pagerState.currentPage != 0 -> scope.launch { pagerState.animateScrollToPage(0) }
        }
    }

    // The bar's full height even while SKUI hides it, so the layout never jumps.
    val topInset = maxOf(
        WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding(), 36.dp
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { rootSize = it }
            .pointerInput(Unit) {
                val edge = 28.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (showSearch || showControls || openFolderId != null || menuId != null ||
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
        // Everything in this box blurs together behind folders, menus, Search and Control Center.
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val radius = 26.dp.toPx() * covered
                renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Clamp) else null
            }
        ) {
            // With no photo chosen in SKUI Settings, the window shows the phone's own wallpaper.
            if (wallpaper != null) {
                Image(
                    bitmap = wallpaper,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val zoom = 1f + 0.18f * wallpaperZoom.value + 0.05f * recede.value.coerceAtLeast(0f)
                        scaleX = zoom
                        scaleY = zoom
                    }
                )
            }
            if (backdrop != null) {
                val frosted = remember(backdrop) { backdrop.asImageBitmap() }
                Image(
                    bitmap = frosted,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = library() }
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val libraryDim = (if (backdrop == null) 0.45f else 0.2f) * library()
                        drawRect(Color.Black.copy(alpha = (LauncherState.prefs.wallpaperDim + libraryDim).coerceAtMost(0.9f)))
                    }
            )

            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val scale = 1f - 0.12f * recede.value - 0.05f * covered
                    scaleX = scale
                    scaleY = scale
                }
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            var pulled = 0f
                            var start = Offset.Zero
                            detectVerticalDragGestures(
                                onDragStart = {
                                    pulled = 0f
                                    start = it
                                },
                                onDragEnd = {
                                    if (pulled > 60.dp.toPx() && !editing && pagerState.currentPage != latestLibraryPage) {
                                        when {
                                            start.y > size.height * 0.22f -> showSearch = true
                                            start.x > size.width / 2 -> showControls = true
                                            else -> context.openNotifications()
                                        }
                                    }
                                }
                            ) { _, amount -> pulled += amount }
                        }
                ) { page ->
                    val cell: @Composable (Entry) -> Unit = { entry ->
                        EntryIcon(
                            entry = entry,
                            appsByKey = appsByKey,
                            showLabel = prefs.showAppLabels,
                            editing = editing,
                            hidden = dragId == entry.id,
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
                                    val p = library()
                                    alpha = p
                                    scaleX = 0.8f + 0.2f * p
                                    scaleY = 0.8f + 0.2f * p
                                }
                                .padding(top = topInset + 12.dp)
                        ) {
                            AppLibraryPage(installedApps) { launch(it) }
                        }
                        0 -> Column(pagePadding) {
                            if (prefs.showClock) {
                                FlyIn(motion, 1.5f, 0.5f, Modifier.weight(WIDGET_ROWS.toFloat()).fillMaxWidth()) {
                                    ClockWidget {
                                        if (!editing) context.open(Intent(AlarmClock.ACTION_SHOW_ALARMS))
                                    }
                                }
                            }
                            val start = if (prefs.showClock) WIDGET_ROWS else 0
                            IconRows(home.take(firstPageApps()), ROWS - start, start, motion, cell)
                        }
                        else -> Column(pagePadding) {
                            IconRows(morePages.getOrElse(page - 1) { emptyList() }, ROWS, 0, motion, cell)
                        }
                    }
                }

                // Search pill and dock slide away as the App Library comes in.
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .graphicsLayer {
                            translationY = library() * 240.dp.toPx()
                            alpha = 1f - library()
                        }
                        .navigationBarsPadding()
                ) {
                    PageIndicator(
                        count = libraryPage + 1,
                        current = pagerState.currentPage,
                        swiping = pagerState.isScrollInProgress || editing,
                        onSearch = { if (!editing) showSearch = true }
                    )
                    val dockModifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .onGloballyPositioned { dockPlace = it }
                    val dockIcons: @Composable () -> Unit = {
                        Row(Modifier.fillMaxWidth().height(94.dp), verticalAlignment = Alignment.CenterVertically) {
                            dock.forEachIndexed { index, entry ->
                                key(entry.id) {
                                    FlyIn(motion, index.toFloat(), 6f, Modifier.weight(1f)) {
                                        EntryIcon(
                                            entry = entry,
                                            appsByKey = appsByKey,
                                            showLabel = false,
                                            editing = editing,
                                            hidden = dragId == entry.id,
                                            places = places,
                                            launchMotion = launchMotion,
                                            onClick = { open(entry) }
                                        )
                                    }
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
                Modifier.fillMaxWidth().padding(top = topInset).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                EditPill("Customize") {
                    editing = false
                    context.openSkuiSettings()
                }
                EditPill("Done") { editing = false }
            }
        }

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

        AnimatedVisibility(
            visible = showSearch,
            enter = fadeIn(tween(200)) + slideInVertically(spring(dampingRatio = 0.9f, stiffness = 300f)) { -it / 12 },
            exit = fadeOut(tween(160))
        ) {
            SearchOverlay(installedApps, topInset, onLaunch = { launch(it) }, onClose = { showSearch = false })
        }

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(tween(180)) + scaleIn(
                spring(dampingRatio = 0.78f, stiffness = 300f), initialScale = 0.7f, transformOrigin = TransformOrigin(1f, 0f)
            ),
            exit = fadeOut(tween(160)) + scaleOut(
                tween(200), targetScale = 0.8f, transformOrigin = TransformOrigin(1f, 0f)
            )
        ) {
            ControlCenter(topInset, onClose = { showControls = false })
        }

        if (prefs.iosStatusBar) IosStatusBar(topInset, Modifier.align(Alignment.TopCenter))
        if (prefs.showIsland) {
            DynamicIsland(
                Modifier.align(Alignment.TopCenter).padding(top = ((topInset - 34.dp) / 2).coerceAtLeast(2.dp))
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

/** App icon with the Default, Dark or Tinted style from Settings. */
@Composable
private fun AppArt(app: InstalledApp, size: Dp, modifier: Modifier = Modifier) {
    val style = LauncherState.prefs.iconStyle
    val tint = LauncherState.prefs.iconTint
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
        val angle by transition.animateFloat(
            initialValue = -1.8f,
            targetValue = 1.8f,
            animationSpec = infiniteRepeatable(
                tween(120 + abs(entry.id.hashCode() % 40), easing = LinearEasing),
                RepeatMode.Reverse
            ),
            label = "jiggle_angle"
        )
        angle
    } else {
        0f
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val isLaunching = launchMotion.key == entry.id

    DisposableEffect(entry.id) {
        onDispose { places.remove(entry.id) }
    }

    Box(
        modifier = Modifier.onGloballyPositioned { places[entry.id] = it },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(82.dp)
                .graphicsLayer {
                    rotationZ = wiggle
                    val grow = if (isLaunching) 1f + 0.7f * launchMotion.amount() else 1f
                    scaleX = grow
                    scaleY = grow
                    alpha = if (hidden) 0f else if (pressed) 0.6f else 1f
                }
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .semantics { contentDescription = label }
        ) {
            EntryArt(entry, appsByKey)
            if (showLabel) {
                Spacer(Modifier.height(5.dp))
                IconLabel(label)
            }
        }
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
private fun shortcutsFor(context: Context, packageName: String): List<ShortcutInfo> = runCatching {
    val launcher = context.getSystemService(LauncherApps::class.java)
    if (!launcher.hasShortcutHostPermission()) return emptyList()
    val query = LauncherApps.ShortcutQuery()
        .setPackage(packageName)
        .setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
        )
    launcher.getShortcuts(query, Process.myUserHandle()).orEmpty()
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
    val shortcuts = remember(entry.id) { app?.let { shortcutsFor(context, it.packageName) }.orEmpty() }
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
                        context.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, target))
                    }
                    MenuRow("Delete App", Color(0xFFFF6961)) {
                        onClose()
                        context.open(Intent(Intent.ACTION_DELETE, target))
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
    onLaunch: (InstalledApp) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val matches = remember(apps, query) {
        val wanted = query.trim()
        apps.filter { it.label.contains(wanted, ignoreCase = true) }
            .sortedBy { !it.label.startsWith(wanted, ignoreCase = true) }
    }
    fun searchWeb() {
        onClose()
        context.open(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query.trim()))
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (LauncherState.backdrop == null) 0.6f else 0.3f))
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
private fun SearchField(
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

/** Flies its content in from the screen edges after each unlock. */
@Composable
private fun FlyIn(
    motion: UnlockMotion,
    column: Float,
    row: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(1f) }
    val cycleAtStart = remember { motion.cycle }
    val fromCentreX = column - 1.5f
    val fromCentreY = row - 2.5f

    LaunchedEffect(motion.cycle, motion.hidden) {
        if (motion.hidden) {
            progress.snapTo(0f)
        } else if (motion.cycle > cycleAtStart) {
            val speed = LauncherState.prefs.animationSpeed
            progress.snapTo(0f)
            delay(((abs(fromCentreX) + abs(fromCentreY)) * 28f / speed).toLong())
            progress.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 210f * speed * speed))
        } else {
            progress.snapTo(1f)
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            val remaining = 1f - progress.value
            translationX = remaining * fromCentreX * 130.dp.toPx()
            translationY = remaining * fromCentreY * 110.dp.toPx()
            scaleX = 1f + remaining * 0.6f
            scaleY = 1f + remaining * 0.6f
            alpha = if (motion.hidden) 0f else progress.value.coerceIn(0f, 1f)
        },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** A fixed iOS-style grid: icons fill from the top left and never scroll vertically. */
@Composable
private fun ColumnScope.IconRows(
    entries: List<Entry>,
    rows: Int,
    firstRow: Int,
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
                        FlyIn(motion, c.toFloat(), (r + firstRow).toFloat(), Modifier.weight(1f)) {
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

/** iOS shows a Search pill at rest and page dots while the pages are moving. */
@Composable
private fun PageIndicator(count: Int, current: Int, swiping: Boolean, onSearch: () -> Unit) {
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
        GlassCard(15, Modifier) {
            Row(
                modifier = Modifier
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
private fun AppLibraryPage(apps: List<InstalledApp>, onLaunchApp: (InstalledApp) -> Unit) {
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var openCategory by remember { mutableStateOf<String?>(null) }
    var origin by remember { mutableStateOf(TransformOrigin.Center) }
    val focusManager = LocalFocusManager.current
    val groups = remember(apps) {
        val recent = "Recently Added" to apps.sortedByDescending { it.installedAt }.take(16)
        listOf(recent) + apps.groupBy { categoryName(it.category) }.toList()
            .sortedBy { if (it.first == "Other") "~" else it.first }
    }
    val leaveSearch = {
        query = ""
        focusManager.clearFocus()
    }

    BackHandler(enabled = openCategory != null || searching || query.isNotEmpty()) {
        if (searching || query.isNotEmpty()) leaveSearch() else openCategory = null
    }

    Column(
        modifier = Modifier.fillMaxSize().imePadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(Modifier.padding(horizontal = 18.dp)) {
            SearchField(
                query = query,
                hint = "App Library",
                onChange = { query = it },
                onGo = {
                    apps.firstOrNull { it.label.contains(query.trim(), ignoreCase = true) }?.let(onLaunchApp)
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
                    contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 60.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(groups, key = { it.first }) { (name, members) ->
                        CategoryCard(name, members, onLaunchApp) {
                            origin = it
                            openCategory = name
                        }
                    }
                }

                "search" -> {
                    val matches = apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
                    LazyColumn(
                        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 60.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(matches, key = { it.key }) { app ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onLaunchApp(app) }.padding(vertical = 8.dp),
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
                                AppIcon(app, true) { onLaunchApp(app) }
                            }
                        }
                    }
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
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        GlassCard(
            30,
            Modifier.fillMaxWidth().aspectRatio(1f).onGloballyPositioned { place = it }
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
