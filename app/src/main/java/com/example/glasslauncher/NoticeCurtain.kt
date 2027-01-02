package com.example.glasslauncher

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * The edge of a pane of clear glass as large as the screen, whose foot is at size.y. In the middle it is as clear as air and nothing is drawn. Along its foot and
 * its sides it curves away, stretches what is behind it and shows it mirrored at the very rim, with a trace of colour, as Notification Center does on iPadOS 27.
 */
private const val PANE_SOURCE = """
uniform shader content;
uniform float2 size;
uniform float corner;
uniform float rim;
uniform float bend;

float away(float2 p) {
    float2 q = float2(abs(p.x - size.x * 0.5) - size.x * 0.5, p.y - size.y) + float2(corner);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - corner;
}

half4 main(float2 p) {
    float d = away(p);
    float edge = clamp(1.0 + d / rim, 0.0, 1.0);
    if (d > 0.5 || edge <= 0.0) return half4(0.0);
    float2 slope = float2(
        away(p + float2(1.0, 0.0)) - away(p - float2(1.0, 0.0)),
        away(p + float2(0.0, 1.0)) - away(p - float2(0.0, 1.0)));
    float2 shift = slope / max(length(slope), 0.0001) * bend * (1.0 - sqrt(max(1.0 - edge * edge, 0.0)));
    float3 color = float3(content.eval(p - shift).rgb);
    color.r = float(content.eval(p - shift * 0.98).r);
    color.b = float(content.eval(p - shift * 1.02).b);
    float hairline = smoothstep(-2.8, -0.8, d);
    color = min(color + float3(0.05 * edge + 0.2 * hairline), float3(1.0));
    float solid = smoothstep(0.0, 0.2, edge) * clamp(0.5 - d, 0.0, 1.0);
    return half4(half3(color * solid), half(solid));
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class PaneLens {
    private val shader = RuntimeShader(PANE_SOURCE)

    /** Has [layer], a picture of the whole screen, show only what the edge of the pane makes of it. */
    fun set(layer: GraphicsLayer, size: Size, foot: Float, corner: Float, rim: Float, bend: Float) {
        shader.setFloatUniform("size", size.width, foot)
        shader.setFloatUniform("corner", corner)
        shader.setFloatUniform("rim", rim)
        shader.setFloatUniform("bend", bend)
        layer.renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}

/**
 * Notification Center as it comes down, over Home and over any other app: a pane of clear glass under which everything stays where it is and sharp, only darker. On
 * its way the lock screen's own picture comes up on it, and the clock and the cards ride down on it. [progress] is 1 when it is all the way down. [scene] draws
 * what is behind it, for its edge to bend, where that is known.
 */
@Composable
internal fun NoticeCurtain(
    progress: () -> Float, showing: Boolean, list: LazyListState, topInset: Dp, onOpen: (Notice) -> Unit, onCamera: () -> Unit, modifier: Modifier,
    scene: (DrawScope.() -> Unit)? = null,
    /** How dark it is where there is no picture at all. */
    bare: Float = 0.55f
) {
    var room by remember { mutableStateOf(IntSize(1, 2)) }
    val lying = room.width > room.height
    val shelf = remember { Shelf() }
    val context = LocalContext.current
    // The list of Focuses is open.
    var focusing by remember { mutableStateOf(false) }
    LaunchedEffect(showing) { if (!showing) focusing = false }
    val pane = rememberGraphicsLayer()
    val lens = remember { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { PaneLens() }.getOrNull() else null }
    val lock = LockDesigns.look
    val cover = lock?.photo ?: LauncherState.wallpaper
    val shade = if (cover == null) bare else (0.5f * (lock?.light ?: LauncherState.light) - 0.08f).coerceIn(0f, 0.4f)

    /** How much of the lock screen's picture stands on the pane. Over an app, whose words would shine through, it is there much sooner. */
    fun painted(): Float = progress().coerceIn(0f, 1f).let { p -> if (scene != null) soft((p - 0.4f) / 0.52f) else soft((p - 0.04f) / 0.36f) }
    Box(
        Modifier.fillMaxSize().then(modifier).onSizeChanged { if (it.width > 0 && it.height > 0) room = it }
            // What is still free of it gets a little darker as well.
            .drawBehind { drawRect(Color.Black, alpha = 0.16f * soft(progress() * 2.5f)) }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress().coerceIn(0f, 1f)
                    clip = true
                    // At the very end the rounded corners pass below the screen.
                    val corner = 55.dp.toPx()
                    shape = SheetEdge(size.height * p + corner * ((p - 0.9f) * 10f).coerceIn(0f, 1f), corner)
                }
                .drawBehind {
                    val p = progress().coerceIn(0f, 1f)
                    val left = 1f - painted()
                    if (left <= 0.004f || p <= 0.001f) return@drawBehind
                    if (scene != null && lens != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val foot = size.height * p
                        val rim = minOf(PANE_RIM.toPx(), foot * 0.8f).coerceAtLeast(1f)
                        pane.record(IntSize(size.width.roundToInt(), size.height.roundToInt())) { scene() }
                        lens.set(pane, size, foot, 55.dp.toPx(), rim, rim * 1.5f * LauncherState.prefs.refraction)
                        drawLayer(pane)
                    }
                    drawRect(Color.Black, alpha = 0.45f * soft(p * 3.5f) * left)
                }
                .drawWithContent {
                    drawContent()
                    // Its lower edge is thick glass that catches the light.
                    val p = progress().coerceIn(0f, 1f)
                    if (p < 1f) {
                        val edge = size.height * p
                        val corner = 55.dp.toPx()
                        drawRoundRect(
                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.55f)), edge - corner, edge),
                            Offset(0f, -2f * corner), Size(size.width, edge + 2f * corner), CornerRadius(corner), style = Stroke(2.dp.toPx())
                        )
                    }
                }
        ) {
            // Notification Center is the lock screen come down again, with the lock screen's own picture. The higher the list stands, the darker that is.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = painted() }) {
                if (cover != null) Image(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (LauncherState.prefs.circuit) CircuitLayer(lively = showing)
                Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 1f - (1f - shade) * (1f - 0.12f * (1f - shelf.low(list)))) })
            }
            val lockGlass = remember(lock, shade) { lock?.let { GlassPhoto(it.backdrop, it.frosted, it.light, shade = shade, dim = 0.06f, soft = it.soft) } }
            Box(Modifier.fillMaxSize().offset { IntOffset(0, ((progress().coerceAtMost(1f) - 1f) * room.height).roundToInt()) }) {
                CompositionLocalProvider(LocalGlassPhoto provides lockGlass) {
                    val design = LockDesigns.now
                    val low = design.low && design.widgets.isNotEmpty() && !lying
                    NoticeBoard(
                        topInset = topInset, bottomInset = pt(noticesEnd(low)), locked = false, active = showing, state = list, onOpen = onOpen, onAction = { it() }, shelf = shelf, lying = lying, low = low
                    )
                    if (low) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = pt(Ios.WIDGETS_LOW))) {
                        WidgetRow(design.widgets, rememberLockFacts(remember(design) { listOf(design) }), Color(clockInk(design.color, design.strength)))
                    }
                    CornerButtons(if (lying) Modifier.align(Alignment.BottomStart).fillMaxWidth(0.46f) else Modifier.align(Alignment.BottomCenter), onCamera = onCamera)
                    if (!lying) HomeBar(Modifier.align(Alignment.BottomCenter))
                    if (!lying) FocusChip(Modifier.align(Alignment.BottomCenter)) { focusing = true }
                    FocusSheet(focusing, { focusing = false }) { page ->
                        focusing = false
                        page(context)
                    }
                }
            }
        }
    }
}

/** How wide the part of the pane is that bends. */
private val PANE_RIM = 43.dp

/** From the foot of the screen to the last card above the corner buttons. Two more look out below that, and end just above the buttons. */
internal const val NOTICES_END = Ios.CORNER_UP + Ios.CORNER_BUTTON / 2f + 26f

/** The same, and above the widgets where those stand at the foot of the lock screen. */
internal fun noticesEnd(low: Boolean): Float = if (low) Ios.WIDGETS_LOW + Ios.PIECE + 34f else NOTICES_END
