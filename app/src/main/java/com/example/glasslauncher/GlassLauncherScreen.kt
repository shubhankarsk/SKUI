package com.example.glasslauncher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.sin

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

@Composable
fun IosExactLauncherScreen(
    installedApps: List<InstalledApp>,
    onLaunchPackage: (String) -> Unit,
    onLaunchAssistant: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { 2 })
    var epochSec by remember { mutableLongStateOf(Instant.now().epochSecond) }

    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1000L)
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(wallpaper)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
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
                        onLaunchPackage = onLaunchPackage,
                        onLaunchAssistant = onLaunchAssistant
                    )
                } else {
                    HomePageTwo(
                        apps = installedApps,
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
                onLaunchPackage = onLaunchPackage,
                onLaunchAssistant = { launchBixbyOrAssistant(context) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun HomePageOne(
    apps: List<InstalledApp>,
    epochSec: Long,
    onLaunchPackage: (String) -> Unit,
    onLaunchAssistant: () -> Unit
) {
    val gridApps = apps.drop(4).take(8)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GlassCard(
                modifier = Modifier
                    .weight(1f)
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

            GlassCard(
                modifier = Modifier
                    .weight(1f)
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

        gridApps.chunked(4).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                row.forEachIndexed { idx, app ->
                    SystemIconTile(
                        app = app,
                        badge = if (idx == 0) 2 else null,
                        onClick = { onLaunchPackage(app.packageName) }
                    )
                }
            }
        }
    }
}

@Composable
private fun HomePageTwo(
    apps: List<InstalledApp>,
    onLaunchPackage: (String) -> Unit,
    onLaunchAssistant: () -> Unit
) {
    val gridApps = apps.drop(12).take(12)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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

        gridApps.chunked(4).forEachIndexed { rIdx, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                row.forEachIndexed { cIdx, app ->
                    val isSiriSlot = rIdx == 2 && cIdx == 2
                    if (isSiriSlot) {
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

@Composable
private fun IosDock(
    apps: List<InstalledApp>,
    onLaunchPackage: (String) -> Unit,
    onLaunchAssistant: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dockApps = apps.take(4)
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 34.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            dockApps.forEach { app ->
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
                Offset(c.x + cos(Math.toRadians(hrAngle.toDouble())).toFloat() * r * 0.52f,
                    c.y + sin(Math.toRadians(hrAngle.toDouble())).toFloat() * r * 0.52f),
                strokeWidth = 6f,
                cap = StrokeCap.Round
            )
            drawLine(
                Color.White,
                c,
                Offset(c.x + cos(Math.toRadians(minAngle.toDouble())).toFloat() * r * 0.78f,
                    c.y + sin(Math.toRadians(minAngle.toDouble())).toFloat() * r * 0.78f),
                strokeWidth = 4f,
                cap = StrokeCap.Round
            )
            drawLine(
                Color(0xFFFF453A),
                c,
                Offset(c.x + cos(Math.toRadians(secAngle.toDouble())).toFloat() * r * 0.86f,
                    c.y + sin(Math.toRadians(secAngle.toDouble())).toFloat() * r * 0.86f),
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
    cornerRadius: androidx.compose.ui.unit.Dp,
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
