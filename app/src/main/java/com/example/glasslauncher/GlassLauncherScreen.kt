package com.example.glasslauncher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
    onSuccess: () -> Unit
) {
    val manager = BiometricManager.from(activity)
    val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL

    if (manager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
        onSuccess()
        return
    }

    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }
        }
    )

    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Unlock Glass Launcher")
        .setSubtitle("Use fingerprint or device credential")
        .setAllowedAuthenticators(authenticators)
        .build()

    prompt.authenticate(info)
}

@Composable
fun IosExactLauncherScreen(
    activity: FragmentActivity,
    installedApps: List<InstalledApp>,
    onLaunchPackage: (String) -> Unit,
    onLaunchAssistant: () -> Unit,
    onRequestDefaultLauncher: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val pagerState = rememberPagerState(pageCount = { 2 })

    var epochSec by remember { mutableLongStateOf(Instant.now().epochSecond) }
    var isLocked by remember { mutableStateOf(true) }
    var unlockCycle by remember { mutableIntStateOf(0) }

    val wallpaperScale = remember { Animatable(1.15f) }
    val contentAlpha = remember { Animatable(0f) }

    fun triggerOutsideInUnlock() {
        unlockCycle += 1
    }

    LaunchedEffect(unlockCycle) {
        wallpaperScale.snapTo(1.15f)
        contentAlpha.snapTo(0f)
        launch {
            wallpaperScale.animateTo(
                targetValue = 1.0f,
                animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing)
            )
        }
        launch {
            contentAlpha.animateTo(
                targetValue = 1.0f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
            )
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                isLocked = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            epochSec = Instant.now().epochSecond
        }
    }

    val wallpaper = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF4A433D),
            Color(0xFF2B2623),
            Color(0xFF141210)
        )
    )

    val motion = UnlockMotionState(
        unlockCycle = unlockCycle,
        wallpaperScale = wallpaperScale.value,
        contentAlpha = contentAlpha.value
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
                .background(wallpaper)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .graphicsLayer { alpha = motion.contentAlpha }
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                pageSpacing = 18.dp
            ) { page ->
                if (page == 0) {
                    HomePageOne(
                        apps = installedApps,
                        epochSec = epochSec,
                        motion = motion,
                        onLaunchPackage = onLaunchPackage
                    )
                } else {
                    HomePageTwo(
                        apps = installedApps,
                        motion = motion,
                        onLaunchPackage = onLaunchPackage,
                        onLaunchAssistant = onLaunchAssistant
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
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

            IosDock(
                apps = installedApps,
                motion = motion,
                onLaunchPackage = onLaunchPackage,
                onLaunchAssistant = { launchBixbyOrAssistant(context) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        AnimatedVisibility(
            visible = isLocked,
            exit = slideOutVertically(targetOffsetY = { -it / 2 }) + fadeOut()
        ) {
            LockScreenOverlay(
                epochSec = epochSec,
                onUnlock = {
                    triggerFingerprintUnlock(activity) {
                        isLocked = false
                        triggerOutsideInUnlock()
                    }
                },
                onRequestDefaultLauncher = onRequestDefaultLauncher
            )
        }
    }
}

@Composable
private fun LockScreenOverlay(
    epochSec: Long,
    onUnlock: () -> Unit,
    onRequestDefaultLauncher: () -> Unit
) {
    var dragOffset by remember { mutableStateOf(0f) }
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
                    listOf(Color(0xCC12141C), Color(0xE6090B10), Color(0xF2050608))
                )
            )
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, dragAmount ->
                        if (dragAmount < 0) dragOffset += dragAmount
                    },
                    onDragEnd = {
                        if (dragOffset < -140f) onUnlock()
                        dragOffset = 0f
                    }
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(dateText, color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp)
            Text(timeText, color = Color.White, fontSize = 78.sp, fontWeight = FontWeight.Thin)
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                onClick = onUnlock,
                shape = RoundedCornerShape(999.dp),
                color = Color.White.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f))
            ) {
                Text(
                    text = "Fingerprint Unlock / Swipe Up",
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
            Surface(
                onClick = onRequestDefaultLauncher,
                shape = RoundedCornerShape(999.dp),
                color = Color.White.copy(alpha = 0.08f)
            ) {
                Text(
                    text = "Set as Default Home App",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun OutsideInFlyWrapper(
    cycle: Int,
    startOffsetX: Float,
    startOffsetY: Float,
    delayMillis: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val tx = remember { Animatable(startOffsetX) }
    val ty = remember { Animatable(startOffsetY) }
    val scale = remember { Animatable(1.18f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(cycle) {
        tx.snapTo(startOffsetX)
        ty.snapTo(startOffsetY)
        scale.snapTo(1.18f)
        alpha.snapTo(0f)

        delay(delayMillis.toLong())
        launch {
            tx.animateTo(
                0f,
                animationSpec = spring(dampingRatio = 1.0f, stiffness = 402f)
            )
        }
        launch {
            ty.animateTo(
                0f,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 175f)
            )
        }
        launch {
            scale.animateTo(
                1f,
                animationSpec = spring(dampingRatio = 1.0f, stiffness = 274f)
            )
        }
        launch {
            alpha.animateTo(
                1f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
            )
        }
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
    apps: List<InstalledApp>,
    epochSec: Long,
    motion: UnlockMotionState,
    onLaunchPackage: (String) -> Unit
) {
    val gridApps = apps.drop(4).take(8)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OutsideInFlyWrapper(
            cycle = motion.unlockCycle,
            startOffsetX = 0f,
            startOffsetY = -170f,
            delayMillis = 0
        ) {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp),
                cornerRadius = 28.dp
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
                startOffsetX = -190f,
                startOffsetY = -60f,
                delayMillis = 35,
                modifier = Modifier.weight(1f)
            ) {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(166.dp),
                    cornerRadius = 28.dp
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
                startOffsetX = 190f,
                startOffsetY = -60f,
                delayMillis = 45,
                modifier = Modifier.weight(1f)
            ) {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(166.dp),
                    cornerRadius = 28.dp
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
                        startOffsetX = dx,
                        startOffsetY = dy,
                        delayMillis = 55 + (rIdx * 4 + cIdx) * 18
                    ) {
                        SystemIconTile(
                            app = app,
                            badge = if (rIdx == 0 && cIdx == 0) 2 else null,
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
    apps: List<InstalledApp>,
    motion: UnlockMotionState,
    onLaunchPackage: (String) -> Unit,
    onLaunchAssistant: () -> Unit
) {
    val gridApps = apps.drop(12).take(12)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OutsideInFlyWrapper(
            cycle = motion.unlockCycle,
            startOffsetX = 0f,
            startOffsetY = -170f,
            delayMillis = 0
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp),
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
                            "Higher temperature is expected tomorr...",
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
                        startOffsetX = dx,
                        startOffsetY = dy,
                        delayMillis = 55 + (rIdx * 4 + cIdx) * 18
                    ) {
                        if (rIdx == 2 && cIdx == 2) {
                            SiriOrbTile(onClick = onLaunchAssistant)
                        } else {
                            SystemIconTile(
                                app = app,
                                badge = if (rIdx == 0 && cIdx == 0) 2 else null,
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
    apps: List<InstalledApp>,
    motion: UnlockMotionState,
    onLaunchPackage: (String) -> Unit,
    onLaunchAssistant: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dockApps = apps.take(4)
    OutsideInFlyWrapper(
        cycle = motion.unlockCycle,
        startOffsetX = 0f,
        startOffsetY = 180f,
        delayMillis = 70,
        modifier = modifier
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 34.dp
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
                        startOffsetX = dockDx,
                        startOffsetY = 120f,
                        delayMillis = 85 + index * 20
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onLaunchPackage(app.packageName) }
                        ) {
                            Image(
                                bitmap = app.icon,
                                contentDescription = app.label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
                if (dockApps.size < 4) {
                    Surface(
                        onClick = onLaunchAssistant,
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier.size(62.dp)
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
    ) {
        Box {
            Image(
                bitmap = app.icon,
                contentDescription = app.label,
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

@Composable
private fun SiriOrbTile(onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(74.dp)
            .clickable(onClick = onClick)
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
        Spacer(Modifier.height(5.dp))
        Text("Siri", color = Color.White, fontSize = 11.sp, maxLines = 1)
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

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
            .background(color),
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}

@Composable
private fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = Color(0xFF3E352F).copy(alpha = 0.74f),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.05f))
            )
        ),
        content = content
    )
}
