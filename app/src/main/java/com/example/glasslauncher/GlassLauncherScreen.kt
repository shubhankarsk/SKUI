package com.example.glasslauncher

import android.content.Context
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
private const val DOCK_SIZE = 4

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
    onLaunchApp: (InstalledApp) -> Unit,
    onLaunchAssistant: () -> Unit,
    onRequestDefaultLauncher: () -> Unit,
    onReplayUnlock: () -> Unit
) {
    var prefs by remember { mutableStateOf(initialPrefs) }
    var showSettings by remember { mutableStateOf(false) }
    var islandExpanded by remember { mutableStateOf(false) }

    val dockApps = remember(installedApps, defaultDockPackages, prefs.pinnedDockPackages) {
        val preferred = (prefs.pinnedDockPackages + defaultDockPackages)
            .mapNotNull { pkg -> installedApps.firstOrNull { it.packageName == pkg } }
        (preferred + installedApps).distinctBy { it.key }.take(DOCK_SIZE)
    }
    val homeApps = remember(installedApps, dockApps) {
        val docked = dockApps.map { it.key }.toSet()
        installedApps.filter { it.key !in docked }
    }
    val morePages = remember(homeApps) { homeApps.drop(FIRST_PAGE_APPS).chunked(PAGE_APPS) }
    val libraryPage = 1 + morePages.size
    val pagerState = rememberPagerState(pageCount = { libraryPage + 1 })
    val motion = UnlockMotion(unlockCycle, screenWasOff)
    val scope = rememberCoroutineScope()

    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            showSettings = false
            islandExpanded = false
            pagerState.animateScrollToPage(0)
        }
    }

    // Always handle Back so that a launcher never closes itself.
    BackHandler {
        when {
            showSettings -> showSettings = false
            islandExpanded -> islandExpanded = false
        }
    }

    fun update(next: LauncherPreferencesState) {
        prefs = next
        onSavePrefs(next)
    }

    Box(modifier = Modifier.fillMaxSize()) {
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
                .imePadding()
        ) {
            Spacer(Modifier.height(48.dp))

            HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
                when (page) {
                    libraryPage -> AppLibraryPage(installedApps, prefs, onLaunchApp)
                    0 -> Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                        FlyIn(motion, 1.5f, 0.5f, Modifier.weight(WIDGET_ROWS.toFloat()).fillMaxWidth()) {
                            ClockWidget(prefs.darkGlassTint) { showSettings = true }
                        }
                        IconRows(
                            homeApps.take(FIRST_PAGE_APPS), ROWS - WIDGET_ROWS, WIDGET_ROWS,
                            prefs.showAppLabels, motion, onLaunchApp
                        )
                    }
                    else -> Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                        IconRows(
                            morePages.getOrElse(page - 1) { emptyList() }, ROWS, 0,
                            prefs.showAppLabels, motion, onLaunchApp
                        )
                    }
                }
            }

            PageIndicator(
                count = libraryPage + 1,
                current = pagerState.currentPage,
                swiping = pagerState.isScrollInProgress,
                onSearch = { scope.launch { pagerState.animateScrollToPage(libraryPage) } }
            )

            GlassCard(
                darkTint = prefs.darkGlassTint,
                radius = 38,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                    dockApps.forEachIndexed { index, app ->
                        FlyIn(motion, index.toFloat(), 6f, Modifier.weight(1f)) {
                            AppIcon(app, showLabel = false) { onLaunchApp(app) }
                        }
                    }
                }
            }
        }

        DynamicIslandPill(
            expanded = islandExpanded,
            onToggle = { islandExpanded = !islandExpanded },
            onSettings = {
                islandExpanded = false
                showSettings = true
            },
            onAssistant = {
                islandExpanded = false
                onLaunchAssistant()
            },
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 6.dp)
        )

        AnimatedVisibility(
            visible = showSettings,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            SettingsSheet(
                prefs = prefs,
                hasCustomWallpaper = wallpaper != null,
                onChange = ::update,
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
                onClose = { showSettings = false }
            )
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
    val fromCentreX = column - 1.5f
    val fromCentreY = row - 2.5f

    LaunchedEffect(motion.cycle, motion.hidden) {
        if (motion.hidden) {
            progress.snapTo(0f)
        } else if (motion.cycle > 0) {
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
    apps: List<InstalledApp>,
    rows: Int,
    firstRow: Int,
    showLabels: Boolean,
    motion: UnlockMotion,
    onLaunchApp: (InstalledApp) -> Unit
) {
    repeat(rows) { r ->
        Row(Modifier.weight(1f).fillMaxWidth()) {
            repeat(COLUMNS) { c ->
                val app = apps.getOrNull(r * COLUMNS + c)
                if (app == null) {
                    Spacer(Modifier.weight(1f))
                } else {
                    FlyIn(motion, c.toFloat(), (r + firstRow).toFloat(), Modifier.weight(1f)) {
                        AppIcon(app, showLabels) { onLaunchApp(app) }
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
            Text(
                text = app.label,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 6f)),
                maxLines = 1,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis
            )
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

@Composable
private fun AppLibraryPage(
    apps: List<InstalledApp>,
    prefs: LauncherPreferencesState,
    onLaunchApp: (InstalledApp) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val matches = remember(apps, query) { apps.filter { it.label.contains(query.trim(), ignoreCase = true) } }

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
        LazyVerticalGrid(
            columns = GridCells.Fixed(COLUMNS),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(matches, key = { it.key }) { app ->
                Box(contentAlignment = Alignment.Center) {
                    AppIcon(app, prefs.showAppLabels) { onLaunchApp(app) }
                }
            }
        }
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
    GlassCard(
        darkTint = darkTint,
        radius = 28,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = "World clocks. Opens launcher settings." }
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnalogClock("New York", "America/New_York", epochSecond)
            AnalogClock("Brussels", "Europe/Brussels", epochSecond)
        }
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
        Canvas(Modifier.size(96.dp)) {
            val radius = size.minDimension / 2f
            drawCircle(Color.Black, radius)
            fun hand(turn: Float, length: Float, width: Float, color: Color) {
                val angle = Math.toRadians(turn * 360.0 - 90.0)
                val end = Offset(
                    center.x + cos(angle).toFloat() * radius * length,
                    center.y + sin(angle).toFloat() * radius * length
                )
                drawLine(color, center, end, width.dp.toPx(), StrokeCap.Round)
            }
            hand((time.hour % 12 + time.minute / 60f) / 12f, 0.5f, 3f, Color.White)
            hand((time.minute + time.second / 60f) / 60f, 0.75f, 2f, Color.White)
            hand(time.second / 60f, 0.82f, 1f, Color(0xFFFF9F0A))
        }
        Spacer(Modifier.height(6.dp))
        Text(city, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(offsetLabel, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
    }
}

@Composable
private fun DynamicIslandPill(
    expanded: Boolean,
    onToggle: () -> Unit,
    onSettings: () -> Unit,
    onAssistant: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(999.dp),
        color = Color.Black,
        modifier = modifier
            .animateContentSize(spring(dampingRatio = 0.82f, stiffness = 360f))
            .semantics { contentDescription = "Dynamic Island" }
    ) {
        if (expanded) {
            Row(
                modifier = Modifier.width(300.dp).padding(14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                PillButton("Settings", onSettings)
                PillButton("Assistant", onAssistant)
            }
        } else {
            Spacer(Modifier.width(120.dp).height(34.dp))
        }
    }
}

@Composable
private fun PillButton(label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(999.dp), color = Color.White.copy(alpha = 0.16f)) {
        Text(label, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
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
