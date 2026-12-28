package com.example.glasslauncher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class UnlockMotionState(
    val unlockCycle: Int,
    val wallpaperScale: Float,
    val contentAlpha: Float
)

private enum class LauncherRoute {
    Home,
    WeatherDetail,
    AppLibrary
}

fun launchBixbyOrAssistant(context: Context) {
    val bixbyIntent = Intent().apply {
        setClassName(
            "com.samsung.android.bixby.agent",
            "com.samsung.android.bixby.assistanthome.AssistantHomeLauncherActivity"
        )
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(bixbyIntent)
    } catch (_: ActivityNotFoundException) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

private fun triggerFingerprintUnlock(
    activity: FragmentActivity,
    isAuthenticating: Boolean,
    onAuthenticatingChange: (Boolean) -> Unit,
    onAuthFailure: (String) -> Unit,
    onSuccess: () -> Unit
) {
    if (isAuthenticating) return

    val manager = BiometricManager.from(activity)
    val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL

    when (manager.canAuthenticate(authenticators)) {
        BiometricManager.BIOMETRIC_SUCCESS -> Unit
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> {
            onAuthFailure("Biometric hardware unavailable on this device.")
            return
        }
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
            onAuthFailure("Biometric sensor temporarily unavailable.")
            return
        }
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
            onAuthFailure("No fingerprint or device credential enrolled.")
            return
        }
        else -> {
            onAuthFailure("Authentication unavailable; try again.")
            return
        }
    }

    onAuthenticatingChange(true)
    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onAuthenticatingChange(false)
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onAuthenticatingChange(false)
                onAuthFailure(errString.toString().ifBlank { "Authentication cancelled." })
            }

            override fun onAuthenticationFailed() {
                onAuthFailure("Fingerprint not recognized. Try again.")
            }
        }
    )

    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Unlock Glass Launcher")
        .setSubtitle("Use fingerprint or device credential")
        .setAllowedAuthenticators(authenticators)
        .build()

    runCatching {
        prompt.authenticate(info)
    }.onFailure {
        onAuthenticatingChange(false)
        onAuthFailure("Unable to open biometric prompt.")
    }
}

private fun resolveOrderedApps(
    installedApps: List<InstalledApp>,
    pinnedDock: List<String>,
    pinnedGrid: List<String>
): Pair<List<InstalledApp>, List<InstalledApp>> {
    val byPkg = installedApps.associateBy { it.packageName }
    val dock = mutableListOf<InstalledApp>()
    pinnedDock.mapNotNull { byPkg[it] }.forEach { app ->
        if (dock.size < 4 && dock.none { it.packageName == app.packageName }) dock.add(app)
    }
    installedApps.forEach { app ->
        if (dock.size < 4 && dock.none { it.packageName == app.packageName }) dock.add(app)
    }

    val usedInDock = dock.map { it.packageName }.toSet()
    val grid = mutableListOf<InstalledApp>()
    pinnedGrid.mapNotNull { byPkg[it] }.forEach { app ->
        if (app.packageName !in usedInDock && grid.none { it.packageName == app.packageName }) {
            grid.add(app)
        }
    }
    installedApps.forEach { app ->
        if (app.packageName !in usedInDock && grid.none { it.packageName == app.packageName }) {
            grid.add(app)
        }
    }
    return dock to grid
}

@Composable
fun IosExactLauncherScreen(
    activity: FragmentActivity,
    installedApps: List<InstalledApp>,
    initialPrefs: LauncherPreferencesState = LauncherPreferencesState(),
    initialWallpaper: ImageBitmap? = null,
    onBindWallpaperCallback: (((ImageBitmap?, String?) -> Unit) -> Unit)? = null,
    onPickWallpaper: () -> Unit = {},
    onResetWallpaper: () -> Unit = {},
    onSavePrefs: (LauncherPreferencesState) -> Unit = {},
    onLaunchPackage: (String) -> Unit,
    onLaunchAssistant: () -> Unit,
    onRequestDefaultLauncher: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val pagerState = rememberPagerState(pageCount = { 2 })

    var epochSec by remember { mutableLongStateOf(Instant.now().epochSecond) }
    var isLocked by remember { mutableStateOf(true) }
    var isAuthenticating by remember { mutableStateOf(false) }
    var authStatusMessage by remember { mutableStateOf<String?>(null) }
    var unlockCycle by remember { mutableIntStateOf(0) }
    var route by remember { mutableStateOf(LauncherRoute.Home) }
    var showControlCenter by remember { mutableStateOf(false) }
    var islandExpanded by remember { mutableStateOf(false) }

    var prefsState by remember { mutableStateOf(initialPrefs) }
    var wallpaperBitmap by remember { mutableStateOf(initialWallpaper) }
    var darkGlassTint by remember { mutableStateOf(initialPrefs.darkGlassTint) }
    var showAppLabels by remember { mutableStateOf(initialPrefs.showAppLabels) }
    var showBadges by remember { mutableStateOf(initialPrefs.showBadges) }
    var torchBeamFocus by remember { mutableFloatStateOf(initialPrefs.torchBeamFocus) }

    DisposableEffect(onBindWallpaperCallback) {
        onBindWallpaperCallback?.invoke { bitmap, path ->
            wallpaperBitmap = bitmap
            prefsState = prefsState.copy(wallpaperPath = path)
        }
        onDispose { onBindWallpaperCallback?.invoke { _, _ -> } }
    }

    val (dockApps, gridApps) = remember(installedApps, prefsState.pinnedDockPackages, prefsState.pinnedGridPackages) {
        resolveOrderedApps(installedApps, prefsState.pinnedDockPackages, prefsState.pinnedGridPackages)
    }

    fun persistPrefs(
        nextDarkTint: Boolean = darkGlassTint,
        nextLabels: Boolean = showAppLabels,
        nextBadges: Boolean = showBadges,
        nextTorch: Float = torchBeamFocus
    ) {
        val updated = prefsState.copy(
            darkGlassTint = nextDarkTint,
            showAppLabels = nextLabels,
            showBadges = nextBadges,
            torchBeamFocus = nextTorch,
            pinnedDockPackages = dockApps.map { it.packageName },
            pinnedGridPackages = gridApps.take(20).map { it.packageName }
        )
        prefsState = updated
        onSavePrefs(updated)
    }

    val wallpaperScale = remember { Animatable(1.15f) }
    val contentAlpha = remember { Animatable(0f) }

    fun triggerOutsideInUnlock() {
        unlockCycle += 1
    }

    fun requestUnlock() {
        triggerFingerprintUnlock(
            activity = activity,
            isAuthenticating = isAuthenticating,
            onAuthenticatingChange = { isAuthenticating = it },
            onAuthFailure = { msg -> authStatusMessage = msg },
            onSuccess = {
                authStatusMessage = null
                isLocked = false
                triggerOutsideInUnlock()
            }
        )
    }

    LaunchedEffect(unlockCycle) {
        if (unlockCycle == 0) return@LaunchedEffect
        wallpaperScale.snapTo(1.15f)
        contentAlpha.snapTo(0f)
        launch {
            wallpaperScale.animateTo(
                targetValue = 1.0f,
                animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
            )
        }
        launch {
            contentAlpha.animateTo(
                targetValue = 1.0f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
            )
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                isLocked = true
                isAuthenticating = false
                route = LauncherRoute.Home
                showControlCenter = false
                islandExpanded = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val shouldTickClock = (!isLocked && route == LauncherRoute.Home && pagerState.currentPage == 0) || isLocked
    LaunchedEffect(shouldTickClock) {
        while (shouldTickClock) {
            epochSec = Instant.now().epochSecond
            delay(1000L)
        }
    }

    val fallbackWallpaper = Brush.verticalGradient(
        colors = if (darkGlassTint) {
            listOf(Color(0xFF141A26), Color(0xFF0C1018), Color(0xFF05070B))
        } else {
            listOf(Color(0xFF4A433D), Color(0xFF2B2623), Color(0xFF141210))
        }
    )

    val motion = UnlockMotionState(
        unlockCycle = unlockCycle,
        wallpaperScale = if (unlockCycle == 0) 1.0f else wallpaperScale.value,
        contentAlpha = if (unlockCycle == 0) 1.0f else contentAlpha.value
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = motion.wallpaperScale
                    scaleY = motion.wallpaperScale
                }
        ) {
            val activeBitmap = wallpaperBitmap
            if (activeBitmap != null) {
                Image(
                    bitmap = activeBitmap,
                    contentDescription = "Custom wallpaper",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Color.Black.copy(alpha = if (darkGlassTint) 0.34f else 0.16f)
                        )
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(fallbackWallpaper)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .graphicsLayer { alpha = motion.contentAlpha }
        ) {
            Spacer(Modifier.height(44.dp))

            AnimatedContent(
                targetState = route,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically { it / 10 }) togetherWith
                        (fadeOut(tween(180)) + slideOutVertically { -it / 12 })
                },
                label = "ios_route_transition"
            ) { currentRoute ->
                when (currentRoute) {
                    LauncherRoute.WeatherDetail -> {
                        WeatherDetailPushView(
                            darkTint = darkGlassTint,
                            onBack = { route = LauncherRoute.Home }
                        )
                    }

                    LauncherRoute.AppLibrary -> {
                        AppLibrarySheetView(
                            apps = installedApps,
                            darkTint = darkGlassTint,
                            showLabels = showAppLabels,
                            onLaunchPackage = onLaunchPackage,
                            onBack = { route = LauncherRoute.Home }
                        )
                    }

                    LauncherRoute.Home -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                pageSpacing = 18.dp
                            ) { page ->
                                if (page == 0) {
                                    HomePageOne(
                                        gridApps = gridApps.take(8),
                                        epochSec = epochSec,
                                        motion = motion,
                                        isCurrentPage = pagerState.currentPage == 0,
                                        darkTint = darkGlassTint,
                                        showLabels = showAppLabels,
                                        showBadges = showBadges,
                                        onLaunchPackage = onLaunchPackage,
                                        onOpenControlCenter = { showControlCenter = true }
                                    )
                                } else {
                                    HomePageTwo(
                                        gridApps = gridApps.drop(8).take(12),
                                        motion = motion,
                                        isCurrentPage = pagerState.currentPage == 1,
                                        showLabels = showAppLabels,
                                        showBadges = showBadges,
                                        onLaunchPackage = onLaunchPackage,
                                        onLaunchAssistant = onLaunchAssistant,
                                        onOpenWeatherDetail = { route = LauncherRoute.WeatherDetail }
                                    )
                                }
                            }

                            Surface(
                                onClick = { route = LauncherRoute.AppLibrary },
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = if (darkGlassTint) 0.12f else 0.16f),
                                border = BorderStroke(
                                    1.dp,
                                    Brush.verticalGradient(
                                        listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.06f))
                                    )
                                ),
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(bottom = 8.dp)
                                    .semantics {
                                        contentDescription = "Open App Library"
                                        role = Role.Button
                                    }
                            ) {
                                Text(
                                    text = "Search • Library",
                                    color = Color.White.copy(alpha = 0.92f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                repeat(2) { idx ->
                                    val active = pagerState.currentPage == idx
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp)
                                            .size(if (active) 7.dp else 6.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (active) Color.White else Color.White.copy(alpha = 0.35f)
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            IosDock(
                dockApps = dockApps,
                motion = motion,
                darkTint = darkGlassTint,
                onLaunchPackage = onLaunchPackage,
                onLaunchAssistant = onLaunchAssistant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        DynamicIslandPill(
            expanded = islandExpanded,
            isLocked = isLocked,
            onToggle = { islandExpanded = !islandExpanded },
            onBixbyClick = {
                islandExpanded = false
                onLaunchAssistant()
            },
            onControlCenterClick = {
                islandExpanded = false
                showControlCenter = true
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 6.dp)
        )

        AnimatedVisibility(
            visible = showControlCenter && !isLocked,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            ControlCenterModal(
                darkGlassTint = darkGlassTint,
                showAppLabels = showAppLabels,
                showBadges = showBadges,
                hasCustomWallpaper = wallpaperBitmap != null,
                torchBeamFocus = torchBeamFocus,
                onToggleDarkTint = {
                    darkGlassTint = it
                    persistPrefs(nextDarkTint = it)
                },
                onToggleLabels = {
                    showAppLabels = it
                    persistPrefs(nextLabels = it)
                },
                onToggleBadges = {
                    showBadges = it
                    persistPrefs(nextBadges = it)
                },
                onPickWallpaper = {
                    showControlCenter = false
                    onPickWallpaper()
                },
                onResetWallpaper = {
                    onResetWallpaper()
                },
                onTorchBeamChange = {
                    torchBeamFocus = it
                    persistPrefs(nextTorch = it)
                },
                onCancel = { showControlCenter = false },
                onRequestDefaultLauncher = {
                    showControlCenter = false
                    onRequestDefaultLauncher()
                },
                onReplayUnlock = {
                    showControlCenter = false
                    triggerOutsideInUnlock()
                },
                onLockNow = {
                    showControlCenter = false
                    isLocked = true
                }
            )
        }

        AnimatedVisibility(
            visible = isLocked,
            exit = slideOutVertically(targetOffsetY = { -it / 2 }) + fadeOut()
        ) {
            LockScreenOverlay(
                epochSec = epochSec,
                isAuthenticating = isAuthenticating,
                statusMessage = authStatusMessage,
                onUnlock = ::requestUnlock,
                onRequestDefaultLauncher = onRequestDefaultLauncher
            )
        }
    }
}

@Composable
private fun DynamicIslandPill(
    expanded: Boolean,
    isLocked: Boolean,
    onToggle: () -> Unit,
    onBixbyClick: () -> Unit,
    onControlCenterClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isLocked) return

    val width by animateDpAsState(
        targetValue = if (expanded) 336.dp else 124.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
        label = "island_w"
    )
    val height by animateDpAsState(
        targetValue = if (expanded) 78.dp else 32.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
        label = "island_h"
    )

    Surface(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onToggle)
            .semantics { contentDescription = "Dynamic Island" },
        shape = RoundedCornerShape(999.dp),
        color = Color.Black,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = if (expanded) 0.28f else 0.14f), Color.White.copy(alpha = 0.03f))
            )
        ),
        shadowElevation = if (expanded) 16.dp else 4.dp
    ) {
        AnimatedContent(
            targetState = expanded,
            transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(100)) },
            label = "island_body"
        ) { isExp ->
            if (!isExp) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF64D2FF))
                    )
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFBF5AF2))
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "SKUI Liquid Glass",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Ready",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 11.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            onClick = onControlCenterClick,
                            shape = RoundedCornerShape(999.dp),
                            color = Color.White.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "Controls",
                                color = Color.White,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        Surface(
                            onClick = onBixbyClick,
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xFF64D2FF).copy(alpha = 0.24f)
                        ) {
                            Text(
                                text = "Bixby",
                                color = Color(0xFF9BEFFF),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppLibrarySheetView(
    apps: List<InstalledApp>,
    darkTint: Boolean,
    showLabels: Boolean,
    onLaunchPackage: (String) -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "< Home",
                color = Color(0xFF64D2FF),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clickable(onClick = onBack)
                    .padding(vertical = 8.dp)
                    .semantics { role = Role.Button }
            )
            Text(
                text = "App Library",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${apps.size}",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 13.sp
            )
        }

        GlassCard(
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 28.dp,
            darkTint = darkTint
        ) {
            if (apps.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No launchable apps found", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(apps, key = { it.packageName }) { app ->
                        SystemIconTile(
                            app = app,
                            badge = null,
                            showLabel = showLabels,
                            onClick = { onLaunchPackage(app.packageName) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlCenterModal(
    darkGlassTint: Boolean,
    showAppLabels: Boolean,
    showBadges: Boolean,
    hasCustomWallpaper: Boolean,
    torchBeamFocus: Float,
    onToggleDarkTint: (Boolean) -> Unit,
    onToggleLabels: (Boolean) -> Unit,
    onToggleBadges: (Boolean) -> Unit,
    onPickWallpaper: () -> Unit,
    onResetWallpaper: () -> Unit,
    onTorchBeamChange: (Float) -> Unit,
    onCancel: () -> Unit,
    onRequestDefaultLauncher: () -> Unit,
    onReplayUnlock: () -> Unit,
    onLockNow: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(top = 42.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            color = Color(0xFF16181D),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Cancel",
                        color = Color(0xFF64D2FF),
                        fontSize = 16.sp,
                        modifier = Modifier
                            .clickable(onClick = onCancel)
                            .padding(vertical = 8.dp)
                            .semantics { role = Role.Button }
                    )
                    Text(
                        text = "Control Center",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Lock",
                        color = Color(0xFFFF453A),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable(onClick = onLockNow)
                            .padding(vertical = 8.dp)
                            .semantics { role = Role.Button }
                    )
                }

                ToggleRow("Dark Glass Tint", darkGlassTint, onToggleDarkTint)
                ToggleRow("Show App Labels", showAppLabels, onToggleLabels)
                ToggleRow("Notification Badges", showBadges, onToggleBadges)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = onPickWallpaper,
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Choose Wallpaper",
                            color = Color.White,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    if (hasCustomWallpaper) {
                        Surface(
                            onClick = onResetWallpaper,
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFFFF453A).copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = "Reset",
                                color = Color(0xFFFF6961),
                                fontSize = 14.sp,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Flashlight Beam Width: ${(torchBeamFocus * 100).toInt()}%",
                            color = Color.White,
                            fontSize = 14.sp
                        )
                        Slider(
                            value = torchBeamFocus,
                            onValueChange = onTorchBeamChange,
                            modifier = Modifier.semantics { contentDescription = "Flashlight Beam Width" }
                        )
                    }
                }

                Surface(
                    onClick = onRequestDefaultLauncher,
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Set as Default Home App",
                        color = Color.White,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }

                Surface(
                    onClick = onReplayUnlock,
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Replay Outside-In Unlock",
                        color = Color.White,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White.copy(alpha = 0.08f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = Color.White, fontSize = 15.sp)
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.semantics { contentDescription = label }
            )
        }
    }
}

@Composable
private fun WeatherDetailPushView(
    darkTint: Boolean,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "< Home",
                color = Color(0xFF64D2FF),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clickable(onClick = onBack)
                    .padding(vertical = 8.dp)
                    .semantics { role = Role.Button }
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "Wakod",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.weight(1f))
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 28.dp,
            darkTint = darkTint
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("23°", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Light)
                Text(
                    "Higher temperature is expected tomorrow.",
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 14.sp
                )
                listOf(
                    "Mon" to "30° / 19°",
                    "Tue" to "32° / 19°",
                    "Wed" to "32° / 20°",
                    "Thu" to "33° / 20°"
                ).forEach { (day, temps) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(day, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(temps, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LockScreenOverlay(
    epochSec: Long,
    isAuthenticating: Boolean,
    statusMessage: String?,
    onUnlock: () -> Unit,
    onRequestDefaultLauncher: () -> Unit
) {
    val density = LocalDensity.current
    val unlockThresholdPx = with(density) { 96.dp.toPx() }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    val zdt = remember(epochSec) {
        Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault())
    }
    val timeText = remember(zdt) {
        zdt.format(DateTimeFormatter.ofPattern("H:mm", Locale.getDefault()))
    }
    val dateText = remember(zdt) {
        zdt.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xCC0D1017), Color(0xE807090E), Color(0xF5040507))
                )
            )
            .pointerInput(isAuthenticating) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, dragAmount ->
                        if (!isAuthenticating && dragAmount < 0) {
                            dragOffset = (dragOffset + dragAmount).coerceAtLeast(-unlockThresholdPx * 2f)
                        }
                    },
                    onDragEnd = {
                        if (!isAuthenticating && dragOffset <= -unlockThresholdPx) {
                            onUnlock()
                        }
                        dragOffset = 0f
                    },
                    onDragCancel = { dragOffset = 0f }
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 28.dp)
            .semantics { contentDescription = "Lock Screen" }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(dateText, color = Color.White.copy(alpha = 0.82f), fontSize = 16.sp)
            Text(timeText, color = Color.White, fontSize = 86.sp, fontWeight = FontWeight.Thin)
            if (statusMessage != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = statusMessage,
                    color = Color(0xFFFF9F0A),
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onRequestDefaultLauncher,
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .size(50.dp)
                        .semantics { contentDescription = "Set as Default Home App" }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("H", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Surface(
                    onClick = onUnlock,
                    enabled = !isAuthenticating,
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = if (isAuthenticating) 0.08f else 0.16f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = if (isAuthenticating) "Authenticating..." else "Fingerprint / Swipe Up",
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp)
                    )
                }
                Spacer(modifier = Modifier.size(50.dp))
            }
        }
    }
}

@Composable
private fun OutsideInFlyWrapper(
    cycle: Int,
    active: Boolean,
    startOffsetX: Float,
    startOffsetY: Float,
    delayMillis: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val tx = remember { Animatable(0f) }
    val ty = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    val alpha = remember { Animatable(1f) }

    LaunchedEffect(cycle, active) {
        if (cycle == 0 || !active) {
            tx.snapTo(0f)
            ty.snapTo(0f)
            scale.snapTo(1f)
            alpha.snapTo(1f)
            return@LaunchedEffect
        }
        tx.snapTo(startOffsetX)
        ty.snapTo(startOffsetY)
        scale.snapTo(1.18f)
        alpha.snapTo(0f)

        delay(delayMillis.toLong())
        launch { tx.animateTo(0f, animationSpec = spring(dampingRatio = 1.0f, stiffness = 402f)) }
        launch { ty.animateTo(0f, animationSpec = spring(dampingRatio = 0.9f, stiffness = 175f)) }
        launch { scale.animateTo(1f, animationSpec = spring(dampingRatio = 1.0f, stiffness = 274f)) }
        launch { alpha.animateTo(1f, animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)) }
    }

    Box(
        modifier = modifier.graphicsLayer {
            translationX = tx.value
            translationY = ty.value
            scaleX = scale.value
            scaleY = scale.value
            this.alpha = alpha.value
        }
    ) {
        content()
    }
}

private fun edgeVectorForSlot(col: Int, row: Int, totalCols: Int = 4): Pair<Float, Float> {
    val dx = when {
        col == 0 -> -210f
        col == totalCols - 1 -> 210f
        col == 1 -> -85f
        else -> 85f
    }
    val dy = when {
        row <= 0 -> -150f
        row >= 2 -> 190f
        else -> 40f
    }
    return dx to dy
}

@Composable
private fun HomePageOne(
    gridApps: List<InstalledApp>,
    epochSec: Long,
    motion: UnlockMotionState,
    isCurrentPage: Boolean,
    darkTint: Boolean,
    showLabels: Boolean,
    showBadges: Boolean,
    onLaunchPackage: (String) -> Unit,
    onOpenControlCenter: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OutsideInFlyWrapper(
            cycle = motion.unlockCycle,
            active = isCurrentPage,
            startOffsetX = 0f,
            startOffsetY = -170f,
            delayMillis = 0
        ) {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .clickable(onClick = onOpenControlCenter)
                    .semantics { contentDescription = "World Clocks and Control Center" },
                cornerRadius = 28.dp,
                darkTint = darkTint
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnalogClockTile(
                        city = "New York",
                        offsetLabel = "-10 h 30 m",
                        zoneId = "America/New_York",
                        epochSec = epochSec
                    )
                    AnalogClockTile(
                        city = "Brussels",
                        offsetLabel = "-4 h 30 m",
                        zoneId = "Europe/Brussels",
                        epochSec = epochSec
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OutsideInFlyWrapper(
                cycle = motion.unlockCycle,
                active = isCurrentPage,
                startOffsetX = -190f,
                startOffsetY = -60f,
                delayMillis = 35,
                modifier = Modifier.weight(1f)
            ) {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(166.dp),
                    cornerRadius = 28.dp,
                    darkTint = darkTint
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MiniPod(Color(0xFFFF453A), "N")
                            MiniPod(Color(0xFF0A84FF), "T")
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MiniPod(Color(0xFF32ADE6), "~")
                            MiniPod(Color(0xFFBF5AF2), "●")
                        }
                    }
                }
            }

            OutsideInFlyWrapper(
                cycle = motion.unlockCycle,
                active = isCurrentPage,
                startOffsetX = 190f,
                startOffsetY = -60f,
                delayMillis = 45,
                modifier = Modifier.weight(1f)
            ) {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(166.dp)
                        .clickable(onClick = onOpenControlCenter)
                        .semantics { contentDescription = "Lock Screen Preview and Control Center" },
                    cornerRadius = 28.dp,
                    darkTint = darkTint
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            modifier = Modifier
                                .width(86.dp)
                                .fillMaxSize(),
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF132934),
                            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.25f))
                        ) {
                            Column(
                                modifier = Modifier.padding(top = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "6:24",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        gridApps.chunked(4).forEachIndexed { rIdx, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                row.forEachIndexed { cIdx, app ->
                    val (dx, dy) = edgeVectorForSlot(cIdx, rIdx + 1)
                    OutsideInFlyWrapper(
                        cycle = motion.unlockCycle,
                        active = isCurrentPage,
                        startOffsetX = dx,
                        startOffsetY = dy,
                        delayMillis = 55 + (rIdx * 4 + cIdx) * 18
                    ) {
                        SystemIconTile(
                            app = app,
                            badge = if (showBadges && rIdx == 0 && cIdx == 0) 2 else null,
                            showLabel = showLabels,
                            onClick = { onLaunchPackage(app.packageName) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomePageTwo(
    gridApps: List<InstalledApp>,
    motion: UnlockMotionState,
    isCurrentPage: Boolean,
    showLabels: Boolean,
    showBadges: Boolean,
    onLaunchPackage: (String) -> Unit,
    onLaunchAssistant: () -> Unit,
    onOpenWeatherDetail: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OutsideInFlyWrapper(
            cycle = motion.unlockCycle,
            active = isCurrentPage,
            startOffsetX = 0f,
            startOffsetY = -170f,
            delayMillis = 0
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clickable(onClick = onOpenWeatherDetail)
                    .semantics { contentDescription = "Weather forecast detail" },
                shape = RoundedCornerShape(28.dp),
                color = Color(0xFF1C355E).copy(alpha = 0.90f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("23°", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Light)
                        Text(
                            "Higher temperature is expected tomorrow.",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp,
                            maxLines = 2
                        )
                        Text("Wakod", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1.25f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "Mon" to "30° 19°",
                            "Tue" to "32° 19°",
                            "Wed" to "32° 20°",
                            "Thu" to "33° 20°"
                        ).forEach { (day, temps) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(day, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(temps, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }

        gridApps.chunked(4).forEachIndexed { rIdx, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                row.forEachIndexed { cIdx, app ->
                    val (dx, dy) = edgeVectorForSlot(cIdx, rIdx + 1)
                    OutsideInFlyWrapper(
                        cycle = motion.unlockCycle,
                        active = isCurrentPage,
                        startOffsetX = dx,
                        startOffsetY = dy,
                        delayMillis = 55 + (rIdx * 4 + cIdx) * 18
                    ) {
                        if (rIdx == 2 && cIdx == 2) {
                            SiriOrbTile(showLabel = showLabels, onClick = onLaunchAssistant)
                        } else {
                            SystemIconTile(
                                app = app,
                                badge = if (showBadges && rIdx == 0 && cIdx == 0) 2 else null,
                                showLabel = showLabels,
                                onClick = { onLaunchPackage(app.packageName) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IosDock(
    dockApps: List<InstalledApp>,
    motion: UnlockMotionState,
    darkTint: Boolean,
    onLaunchPackage: (String) -> Unit,
    onLaunchAssistant: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutsideInFlyWrapper(
        cycle = motion.unlockCycle,
        active = true,
        startOffsetX = 0f,
        startOffsetY = 180f,
        delayMillis = 70,
        modifier = modifier
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 34.dp,
            darkTint = darkTint
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                dockApps.forEachIndexed { index, app ->
                    val dockDx = when (index) {
                        0 -> -110f
                        1 -> -35f
                        2 -> 35f
                        else -> 110f
                    }
                    OutsideInFlyWrapper(
                        cycle = motion.unlockCycle,
                        active = true,
                        startOffsetX = dockDx,
                        startOffsetY = 120f,
                        delayMillis = 85 + index * 20
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onLaunchPackage(app.packageName) }
                                .semantics { contentDescription = app.label }
                        ) {
                            Image(
                                bitmap = app.icon,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
                repeat((4 - dockApps.size).coerceAtLeast(0)) {
                    Surface(
                        onClick = onLaunchAssistant,
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier
                            .size(62.dp)
                            .semantics { contentDescription = "Voice Assistant" }
                    ) {}
                }
            }
        }
    }
}

@Composable
private fun SystemIconTile(
    app: InstalledApp,
    badge: Int?,
    showLabel: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "ios_icon_scale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(74.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = app.label }
    ) {
        Box {
            Image(
                bitmap = app.icon,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(62.dp)
                    .clip(RoundedCornerShape(16.dp))
            )
            if (badge != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 5.dp, y = (-5).dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF3B30)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(badge.toString(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = app.label,
                color = Color.White,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SiriOrbTile(showLabel: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(74.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Assistant" }
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF9BF6FF), Color(0xFF5E5CE6), Color(0xFF14141C))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
            )
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            Text("Siri", color = Color.White, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun AnalogClockTile(
    city: String,
    offsetLabel: String,
    zoneId: String,
    epochSec: Long
) {
    val zdt = remember(epochSec, zoneId) {
        Instant.ofEpochSecond(epochSec).atZone(ZoneId.of(zoneId))
    }
    val secAngle = (zdt.second * 6f) - 90f
    val minAngle = (zdt.minute * 6f + zdt.second * 0.1f) - 90f
    val hrAngle = ((zdt.hour % 12) * 30f + zdt.minute * 0.5f) - 90f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.semantics { contentDescription = "$city clock, $offsetLabel" }
    ) {
        Canvas(modifier = Modifier.size(88.dp)) {
            drawCircle(color = Color.Black, radius = size.minDimension / 2f)
            val r = size.minDimension / 2f - 8f
            val c = center
            drawLine(
                Color.White,
                c,
                Offset(
                    c.x + cos(Math.toRadians(hrAngle.toDouble())).toFloat() * r * 0.52f,
                    c.y + sin(Math.toRadians(hrAngle.toDouble())).toFloat() * r * 0.52f
                ),
                strokeWidth = 6f,
                cap = StrokeCap.Round
            )
            drawLine(
                Color.White,
                c,
                Offset(
                    c.x + cos(Math.toRadians(minAngle.toDouble())).toFloat() * r * 0.78f,
                    c.y + sin(Math.toRadians(minAngle.toDouble())).toFloat() * r * 0.78f
                ),
                strokeWidth = 4f,
                cap = StrokeCap.Round
            )
            drawLine(
                Color(0xFFFF453A),
                c,
                Offset(
                    c.x + cos(Math.toRadians(secAngle.toDouble())).toFloat() * r * 0.86f,
                    c.y + sin(Math.toRadians(secAngle.toDouble())).toFloat() * r * 0.86f
                ),
                strokeWidth = 2.5f,
                cap = StrokeCap.Round
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(city, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(offsetLabel, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
    }
}

@Composable
private fun MiniPod(color: Color, symbol: String) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(color)
            .semantics { contentDescription = "Utility shortcut $symbol" },
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}

@Composable
private fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp,
    darkTint: Boolean = true,
    content: @Composable () -> Unit
) {
    val cardColor = if (darkTint) {
        Color(0xFF1A202B).copy(alpha = 0.76f)
    } else {
        Color(0xFF3E352F).copy(alpha = 0.74f)
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = cardColor,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.05f))
            )
        ),
        content = content
    )
}
