package com.example.glasslauncher

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val COLUMNS = 4
private const val ROWS = 6
private const val WIDGET_ROWS = 2
private const val FIRST_PAGE_APPS = COLUMNS * (ROWS - WIDGET_ROWS)
private const val PAGE_APPS = COLUMNS * ROWS

/** State shared by every item that takes part in the unlock fly-in. */
private data class UnlockMotion(val cycle: Int, val hidden: Boolean)

fun launchBixbyOrAssistant(context: Context) {
    val bixby = Intent()
        .setClassName(
            "com.samsung.android.bixby.agent",
            "com.samsung.android.bixby.assistanthome.AssistantHomeLauncherActivity"
        )
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(bixby) }.isFailure) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

@Composable
fun IosExactLauncherScreen(
    installedApps: List<InstalledApp>,
    defaultDockPackages: List<String>,
    initialPrefs: LauncherPreferencesState,
    wallpaper: ImageBitmap?,
    unlockCycle: Int,
    screenWasOff: Boolean,
    homeSignal: Int,
    onPickWallpaper: () -> Unit,
    onResetWallpaper: () -> Unit,
    onSavePrefs: (LauncherPreferencesState) -> Unit,
    savedLayout: String?,
    onSaveLayout: (String) -> Unit,
    onLaunchApp: (InstalledApp, android.graphics.Rect?) -> Unit,
    onLaunchAssistant: () -> Unit,
    onRequestDefaultLauncher: () -> Unit,
    onReplayUnlock: () -> Unit
) {
    var prefs by remember { mutableStateOf(initialPrefs) }
    var showSettings by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var layout by remember { mutableStateOf(savedLayout?.let { HomeLayout.fromJson(it) }) }

    var dragId by remember { mutableStateOf<String?>(null) }
    var dragPosition by remember { mutableStateOf(Offset.Zero) }
    var edgeDirection by remember { mutableIntStateOf(0) }
    val bounds = remember { HashMap<String, Rect>() }
    var dockBounds by remember { mutableStateOf(Rect.Zero) }

    val appsByKey = remember(installedApps) { installedApps.associateBy { it.key } }

    // Never reconcile against the empty list shown while apps are still loading.
    LaunchedEffect(installedApps) {
        if (installedApps.isNotEmpty()) {
            val current = layout ?: HomeLayout.initial(installedApps, defaultDockPackages)
            val next = current.reconcile(installedApps.map { it.key })
            layout = next
            onSaveLayout(next.toJson())
        }
    }

    fun commit(next: HomeLayout) {
        layout = next
        onSaveLayout(next.toJson())
    }

    val home = layout?.home.orEmpty()
    val dock = layout?.dock.orEmpty()
    val morePages = home.drop(FIRST_PAGE_APPS).chunked(PAGE_APPS)
    val libraryPage = 1 + morePages.size
    val latestLibraryPage by rememberUpdatedState(libraryPage)
    val pagerState = rememberPagerState(pageCount = { latestLibraryPage + 1 })
    val motion = UnlockMotion(unlockCycle, screenWasOff)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    fun launch(app: InstalledApp) {
        val from = bounds[app.key]?.let {
            android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
        }
        showSearch = false
        openFolderId = null
        onLaunchApp(app, from)
    }

    fun entryAt(position: Offset, except: String? = null): String? {
        val current = layout ?: return null
        return (current.home + current.dock)
            .map { it.id }
            .firstOrNull { it != except && bounds[it]?.contains(position) == true }
    }

    fun drop(position: Offset) {
        val id = dragId ?: return
        dragId = null
        edgeDirection = 0
        val current = layout ?: return
        val targetId = entryAt(position, except = id)
        val target = targetId?.let { bounds[it] }
        val onCentre = target != null &&
            (position - target.center).getDistance() < target.width * 0.3f
        val next = when {
            targetId != null && onCentre && current.merge(id, targetId) != current ->
                current.merge(id, targetId)
            dockBounds.contains(position) -> {
                val index = current.dock.count {
                    it.id != id && (bounds[it.id]?.center?.x ?: Float.MAX_VALUE) < position.x
                }
                current.move(id, true, index)
            }
            targetId != null -> {
                val index = current.home.indexOfFirst { it.id == targetId }
                if (index < 0) current else current.move(id, false, index)
            }
            pagerState.currentPage < latestLibraryPage -> {
                val pageEnd = FIRST_PAGE_APPS + pagerState.currentPage * PAGE_APPS - 1
                current.move(id, false, pageEnd)
            }
            else -> current
        }
        commit(next)
    }

    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            showSettings = false
            showSearch = false
            showControls = false
            openFolderId = null
            editing = false
            pagerState.animateScrollToPage(0)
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
            openFolderId != null -> openFolderId = null
            showSearch -> showSearch = false
            showControls -> showControls = false
            showSettings -> showSettings = false
            editing -> editing = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val edge = 28.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (showSettings || showSearch || showControls || openFolderId != null ||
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
                        editing = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    } else if (pressedId == null) {
                        return@awaitEachGesture
                    }

                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial)
                            .changes.firstOrNull { it.id == down.id } ?: break
                        val moved = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        if (!dragging && moved && pressedId != null && change.pressed) {
                            dragging = true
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
        // With no custom wallpaper the window shows the phone's own wallpaper.
        if (wallpaper != null) {
            Image(
                bitmap = wallpaper,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (prefs.darkGlassTint) 0.12f else 0f))
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Box(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 18.dp)) {
                if (editing) {
                    Surface(
                        onClick = { editing = false },
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier.align(Alignment.CenterEnd)
                    ) {
                        Text(
                            "Done",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .weight(1f)
                    .pointerInput(Unit) {
                        var pulled = 0f
                        var startX = 0f
                        detectVerticalDragGestures(
                            onDragStart = {
                                pulled = 0f
                                startX = it.x
                            },
                            onDragEnd = {
                                if (pulled > 70.dp.toPx() && !editing) {
                                    if (startX > size.width / 2) showControls = true else showSearch = true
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
                        bounds = bounds,
                        onClick = {
                            when (entry) {
                                is Entry.Folder -> openFolderId = entry.id
                                is Entry.App -> if (!editing) appsByKey[entry.key]?.let { launch(it) }
                            }
                        }
                    )
                }
                when (page) {
                    libraryPage -> AppLibraryPage(installedApps, prefs) { launch(it) }
                    0 -> Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                        FlyIn(motion, 1.5f, 0.5f, Modifier.weight(WIDGET_ROWS.toFloat()).fillMaxWidth()) {
                            ClockWidget(prefs.darkGlassTint) { if (!editing) showSettings = true }
                        }
                        IconRows(home.take(FIRST_PAGE_APPS), ROWS - WIDGET_ROWS, WIDGET_ROWS, motion, cell)
                    }
                    else -> Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                        IconRows(morePages.getOrElse(page - 1) { emptyList() }, ROWS, 0, motion, cell)
                    }
                }
            }

            PageIndicator(
                count = libraryPage + 1,
                current = pagerState.currentPage,
                swiping = pagerState.isScrollInProgress || editing,
                onSearch = { if (!editing) showSearch = true }
            )

            GlassCard(
                darkTint = prefs.darkGlassTint,
                radius = 38,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .onGloballyPositioned { dockBounds = it.boundsInRoot() }
            ) {
                Row(Modifier.fillMaxWidth().height(92.dp), verticalAlignment = Alignment.CenterVertically) {
                    dock.forEachIndexed { index, entry ->
                        key(entry.id) {
                            FlyIn(motion, index.toFloat(), 6f, Modifier.weight(1f)) {
                                EntryIcon(
                                    entry = entry,
                                    appsByKey = appsByKey,
                                    showLabel = false,
                                    editing = editing,
                                    hidden = dragId == entry.id,
                                    bounds = bounds,
                                    onClick = {
                                        when (entry) {
                                            is Entry.Folder -> openFolderId = entry.id
                                            is Entry.App ->
                                                if (!editing) appsByKey[entry.key]?.let { launch(it) }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        DynamicIsland(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 2.dp))

        val dragged = (home + dock).firstOrNull { it.id == dragId }
        if (dragged != null) {
            Box(
                Modifier.offset {
                    IntOffset(
                        (dragPosition.x - 40.dp.toPx()).roundToInt(),
                        (dragPosition.y - 40.dp.toPx()).roundToInt()
                    )
                }.size(80.dp).graphicsLayer {
                    scaleX = 1.15f
                    scaleY = 1.15f
                },
                contentAlignment = Alignment.Center
            ) {
                EntryArt(dragged, appsByKey)
            }
        }

        val folder = (home + dock).filterIsInstance<Entry.Folder>().firstOrNull { it.id == openFolderId }
        if (folder != null) {
            FolderOverlay(
                folder = folder,
                appsByKey = appsByKey,
                editing = editing,
                onRename = { name -> layout?.let { commit(it.rename(folder.id, name)) } },
                onApp = { app ->
                    if (editing) {
                        layout?.let { commit(it.removeFromFolder(folder.id, app.key)) }
                    } else {
                        launch(app)
                    }
                },
                onClose = { openFolderId = null }
            )
        }

        if (showSearch) {
            SearchOverlay(installedApps, onLaunch = { launch(it) }, onClose = { showSearch = false })
        }

        AnimatedVisibility(visible = showControls, enter = fadeIn(), exit = fadeOut()) {
            ControlCenter(onClose = { showControls = false })
        }

        AnimatedVisibility(
            visible = showSettings,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            SettingsSheet(
                prefs = prefs,
                hasCustomWallpaper = wallpaper != null,
                onChange = { next ->
                    prefs = next
                    onSavePrefs(next)
                },
                onPickWallpaper = {
                    showSettings = false
                    onPickWallpaper()
                },
                onResetWallpaper = onResetWallpaper,
                onSetDefault = {
                    showSettings = false
                    onRequestDefaultLauncher()
                },
                onReplay = {
                    showSettings = false
                    onReplayUnlock()
                },
                onAssistant = {
                    showSettings = false
                    onLaunchAssistant()
                },
                onClose = { showSettings = false }
            )
        }
    }
}

@Composable
private fun EntryArt(entry: Entry, appsByKey: Map<String, InstalledApp>) {
    when (entry) {
        is Entry.App -> appsByKey[entry.key]?.let {
            Image(bitmap = it.icon, contentDescription = null, modifier = Modifier.size(60.dp))
        }
        is Entry.Folder -> Column(
            modifier = Modifier
                .size(60.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(Color.White.copy(alpha = 0.28f))
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            entry.keys.take(9).chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    row.forEach { key ->
                        appsByKey[key]?.let {
                            Image(bitmap = it.icon, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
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
    bounds: HashMap<String, Rect>,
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

    DisposableEffect(entry.id) {
        onDispose { bounds.remove(entry.id) }
    }

    Box(
        modifier = Modifier.onGloballyPositioned { bounds[entry.id] = it.boundsInRoot() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(78.dp)
                .graphicsLayer {
                    rotationZ = wiggle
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

@Composable
private fun FolderOverlay(
    folder: Entry.Folder,
    appsByKey: Map<String, InstalledApp>,
    editing: Boolean,
    onRename: (String) -> Unit,
    onApp: (InstalledApp) -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f))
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
                value = folder.name,
                onValueChange = onRename,
                singleLine = true,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Folder name" }
            )
            GlassCard(darkTint = false, radius = 36, modifier = Modifier.fillMaxWidth().height(340.dp)) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(18.dp),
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

@Composable
private fun SearchOverlay(
    apps: List<InstalledApp>,
    onLaunch: (InstalledApp) -> Unit,
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val matches = remember(apps, query) {
        apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        GlassCard(darkTint = false, radius = 18, modifier = Modifier.fillMaxWidth()) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .padding(16.dp)
                    .semantics { contentDescription = "Search apps" },
                decorationBox = { field ->
                    if (query.isEmpty()) {
                        Text("Search", color = Color.White.copy(alpha = 0.6f), fontSize = 18.sp)
                    }
                    field()
                }
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(COLUMNS),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(matches, key = { it.key }) { app ->
                Box(contentAlignment = Alignment.Center) {
                    AppIcon(app, true) { onLaunch(app) }
                }
            }
        }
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
            progress.snapTo(0f)
            delay(((abs(fromCentreX) + abs(fromCentreY)) * 28f).toLong())
            progress.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 210f))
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
        Image(
            bitmap = app.icon,
            contentDescription = null,
            modifier = Modifier.size(60.dp)
        )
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
        Surface(
            onClick = onSearch,
            shape = RoundedCornerShape(999.dp),
            color = Color.White.copy(alpha = 0.22f),
            modifier = Modifier
                .animateContentSize()
                .semantics { contentDescription = "Search apps" }
        ) {
            Row(
                modifier = Modifier.height(28.dp).padding(horizontal = 14.dp),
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
                    Canvas(Modifier.size(11.dp)) {
                        val stroke = 1.5.dp.toPx()
                        drawCircle(
                            Color.White,
                            radius = size.width * 0.32f,
                            center = Offset(size.width * 0.4f, size.height * 0.4f),
                            style = Stroke(stroke)
                        )
                        drawLine(
                            Color.White,
                            Offset(size.width * 0.64f, size.height * 0.64f),
                            Offset(size.width * 0.95f, size.height * 0.95f),
                            stroke,
                            StrokeCap.Round
                        )
                    }
                    Spacer(Modifier.width(4.dp))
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

/** App Library: category cards at rest, an alphabetical list while searching. */
@Composable
private fun AppLibraryPage(
    apps: List<InstalledApp>,
    prefs: LauncherPreferencesState,
    onLaunchApp: (InstalledApp) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var openCategory by remember { mutableStateOf<String?>(null) }
    val groups = remember(apps) {
        apps.groupBy { categoryName(it.category) }.toList().sortedBy { if (it.first == "Other") "~" else it.first }
    }
    val opened = groups.firstOrNull { it.first == openCategory }?.second
    val listed = if (query.isBlank()) opened else apps.filter { it.label.contains(query.trim(), ignoreCase = true) }

    BackHandler(enabled = openCategory != null || query.isNotEmpty()) {
        openCategory = null
        query = ""
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GlassCard(darkTint = prefs.darkGlassTint, radius = 18, modifier = Modifier.fillMaxWidth()) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .semantics { contentDescription = "Search App Library" },
                decorationBox = { field ->
                    if (query.isEmpty()) {
                        Text("App Library", color = Color.White.copy(alpha = 0.6f), fontSize = 17.sp)
                    }
                    field()
                }
            )
        }
        if (listed != null) {
            if (query.isBlank()) {
                Text(
                    text = "‹  $openCategory",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { openCategory = null }.padding(8.dp)
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(COLUMNS),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(listed, key = { it.key }) { app ->
                    Box(contentAlignment = Alignment.Center) {
                        AppIcon(app, prefs.showAppLabels) { onLaunchApp(app) }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(groups, key = { it.first }) { (name, members) ->
                    CategoryCard(name, members, prefs.darkGlassTint, onLaunchApp) { openCategory = name }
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
    darkTint: Boolean,
    onLaunchApp: (InstalledApp) -> Unit,
    onOpen: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        GlassCard(darkTint = darkTint, radius = 28, modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                repeat(2) { row ->
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        repeat(2) { column ->
                            val index = row * 2 + column
                            Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                                if (index == 3 && apps.size > 4) {
                                    Column(
                                        modifier = Modifier.clickable(onClick = onOpen),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        apps.drop(3).take(4).chunked(2).forEach { pair ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                pair.forEach {
                                                    Image(it.icon, "Open $name", Modifier.size(27.dp))
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    apps.getOrNull(index)?.let { app ->
                                        Image(
                                            app.icon,
                                            app.label,
                                            Modifier.size(58.dp).clickable { onLaunchApp(app) }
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
private fun ClockWidget(darkTint: Boolean, onClick: () -> Unit) {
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
    GlassCard(
        darkTint = darkTint,
        radius = 24,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .aspectRatio(2.14f)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = "World clocks. Opens launcher settings." }
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnalogClock("New York", "America/New_York", epochSecond)
            AnalogClock("Brussels", "Europe/Brussels", epochSecond)
        }
    }
    Spacer(Modifier.height(5.dp))
    Text("Clock", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AnalogClock(city: String, zone: String, epochSecond: Long) {
    val instant = Instant.ofEpochSecond(epochSecond)
    val time = instant.atZone(ZoneId.of(zone))
    val local = instant.atZone(ZoneId.systemDefault())
    val minutes = (time.offset.totalSeconds - local.offset.totalSeconds) / 60
    val sign = if (minutes < 0) "-" else "+"
    val offsetLabel = "$sign${abs(minutes) / 60} h ${abs(minutes) % 60} m"

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(84.dp)) {
            val radius = size.minDimension / 2f
            drawCircle(Color.White, radius)
            repeat(12) { tick ->
                val angle = Math.toRadians(tick * 30.0)
                val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                drawLine(
                    Color.Black,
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
            hand((time.hour % 12 + time.minute / 60f) / 12f, 0.5f, 3.5f, Color.Black)
            hand((time.minute + time.second / 60f) / 60f, 0.74f, 2.5f, Color.Black)
            hand(time.second / 60f, 0.82f, 1f, Color(0xFFFF9F0A))
        }
        Spacer(Modifier.height(6.dp))
        Text(city, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(offsetLabel, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
    }
}

@Composable
private fun SettingsSheet(
    prefs: LauncherPreferencesState,
    hasCustomWallpaper: Boolean,
    onChange: (LauncherPreferencesState) -> Unit,
    onPickWallpaper: () -> Unit,
    onResetWallpaper: () -> Unit,
    onSetDefault: () -> Unit,
    onReplay: () -> Unit,
    onAssistant: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        color = Color(0xF21C1C1E),
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(top = 40.dp)
    ) {
        Column(
            modifier = Modifier.navigationBarsPadding().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SheetButton("Done", onClose)
            ToggleRow("Dark tint", prefs.darkGlassTint) { onChange(prefs.copy(darkGlassTint = it)) }
            ToggleRow("App labels", prefs.showAppLabels) { onChange(prefs.copy(showAppLabels = it)) }
            SheetButton("Choose wallpaper", onPickWallpaper)
            if (hasCustomWallpaper) SheetButton("Use phone wallpaper", onResetWallpaper)
            SheetButton("Set as default Home app", onSetDefault)
            SheetButton("Replay unlock animation", onReplay)
            SheetButton("Open assistant", onAssistant)
        }
    }
}

@Composable
private fun SheetButton(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.1f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(16.dp))
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = 0.1f)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = Color.White, fontSize = 16.sp)
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.semantics { contentDescription = label }
            )
        }
    }
}

@Composable
private fun GlassCard(
    darkTint: Boolean,
    radius: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val base = if (darkTint) Color(0xFF10141C) else Color.White
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(radius.dp),
        color = base.copy(alpha = if (darkTint) 0.46f else 0.22f),
        border = BorderStroke(
            1.dp,
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.05f)))
        ),
        content = content
    )
}
