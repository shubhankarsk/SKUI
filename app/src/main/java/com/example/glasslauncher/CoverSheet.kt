package com.example.glasslauncher

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.view.RoundedCorner
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize

/**
 * The way from the lock screen to what lies under it. An iPhone plays it as one move. Here two windows do: the lock screen
 * carries its sheet away over a photo of its own, and once Android has opened the phone and Home stands ready behind it, that
 * photo goes and Home lets its icons come. Home has the same photo in the same place, so nobody sees the change.
 */
internal object Crossing {
    /** Android has opened the phone, and the lock screen is only still drawn over what is under it. */
    var busy = false
        private set
    private var leftAt = NOT_YET
    private var through: (() -> Unit)? = null
    private var icons: ((Float) -> Unit)? = null
    /** When the icons of Home stand still. */
    private var restAt = 0L

    /** How long that is from now, and 0 when they stand, or when it is not Home that lies there. */
    fun untilRest(): Long = (restAt - SystemClock.uptimeMillis()).coerceAtLeast(0L)

    /** Home is on its way up, and needs a moment more. */
    var homeComes = false
        private set

    fun begin(through: () -> Unit) {
        busy = true
        homeComes = false
        icons = null
        this.through = through
        join()
    }

    /** The sheet has been let go for good. */
    fun left() {
        if (leftAt == NOT_YET) leftAt = SystemClock.uptimeMillis()
        join()
    }

    /** It has come back after all. */
    fun stayed() {
        leftAt = NOT_YET
    }

    fun homeStarts() {
        if (busy) homeComes = true
    }

    /** Home is drawn, with its icons still out of sight. [come] brings them, from so many seconds into their way. */
    fun homeReady(come: (Float) -> Unit) {
        if (!busy) return
        icons = come
        if (through == null) bring() else join()
    }

    /** Under the lock screen lies something else than Home, or Home takes too long. */
    fun waitNoLonger() {
        if (busy && leftAt != NOT_YET) open()
    }

    fun end() {
        busy = false
        homeComes = false
        leftAt = NOT_YET
        through = null
        icons = null
        restAt = 0L
    }

    private fun join() {
        if (busy && leftAt != NOT_YET && icons != null) open()
    }

    private fun open() {
        val way = through ?: return
        through = null
        way()
        bring()
    }

    private fun bring() {
        val come = icons ?: return
        icons = null
        val from = ((SystemClock.uptimeMillis() - leftAt) / 1000f).coerceIn(0f, Unlock.UNSEEN)
        if (LauncherState.prefs.unlockAnimation) restAt = SystemClock.uptimeMillis() + ((Unlock.REST - from) / LauncherState.prefs.animationSpeed * 1000f).toLong()
        come(from)
    }
}

private const val NOT_YET = -1L

/** Bends the photo along the lower edge of the sheet, and leaves the rest of the sheet as clear as air. */
private const val SHEET_SOURCE = """
uniform shader photo;
uniform float2 size;
uniform float2 offset;
uniform float scale;
uniform float corner;
uniform float rim;
uniform float bend;
uniform float dim;

float away(float2 p) {
    float2 q = float2(abs(p.x - size.x * 0.5) - size.x * 0.5, p.y - size.y) + float2(corner);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - corner;
}

float3 look(float2 at) {
    return float3(photo.eval((at - offset) / scale).rgb);
}

half4 main(float2 p) {
    float d = away(p);
    // The sides run along the edge of the screen, where there is nothing to see round.
    float low = smoothstep(size.y - corner - rim, size.y - corner * 0.8, p.y);
    float edge = clamp(1.0 + d / rim, 0.0, 1.0) * low;
    if (d > 0.5 || edge <= 0.0) return half4(0.0);
    float2 slope = float2(
        away(p + float2(1.0, 0.0)) - away(p - float2(1.0, 0.0)),
        away(p + float2(0.0, 1.0)) - away(p - float2(0.0, 1.0)));
    float2 shift = slope / max(length(slope), 0.0001) * bend * (1.0 - sqrt(max(1.0 - edge * edge, 0.0)));
    float3 color = look(p - shift);
    color.r = look(p - shift * 0.97).r;
    color.b = look(p - shift * 1.03).b;
    color *= 1.0 - dim;
    float hairline = smoothstep(-2.6, -0.8, d) * low;
    color = min(color + float3(0.05 * edge + 0.22 * hairline), float3(1.0));
    float solid = smoothstep(0.0, 0.3, edge) * clamp(0.5 - d, 0.0, 1.0);
    return half4(half3(color * solid), half(solid));
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class SheetLens {
    private val shader = RuntimeShader(SHEET_SOURCE)
    private var source: Bitmap? = null

    fun brush(photo: Bitmap, root: IntSize, edge: Float, corner: Float, rim: Float, bend: Float, dim: Float): Brush {
        if (source !== photo) {
            source = photo
            val input = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            input.filterMode = BitmapShader.FILTER_MODE_LINEAR
            shader.setInputShader("photo", input)
        }
        val scale = coverScale(root, photo)
        val offset = coverOffset(root, photo, scale)
        shader.setFloatUniform("size", root.width.toFloat(), edge)
        shader.setFloatUniform("offset", offset.x, offset.y)
        shader.setFloatUniform("scale", scale)
        shader.setFloatUniform("corner", corner)
        shader.setFloatUniform("rim", rim)
        shader.setFloatUniform("bend", bend)
        shader.setFloatUniform("dim", dim)
        return ShaderBrush(shader)
    }
}

/**
 * Everything behind the words of the lock screen: the photo as Home shows it, darker below the sheet, and the sheet itself,
 * a pane of clear glass with the lock screen's own look on it. [lift] is how much of the screen the sheet has given free,
 * [look] how much of the lock screen's look is left, and with [bare] the photo is Home's own. [dusk] is how much darker the open notifications make it.
 */
@Composable
internal fun CoverSheet(lift: () -> Float, look: () -> Float, bare: () -> Boolean, dusk: () -> Float = { 0f }) {
    val prefs = LauncherState.prefs
    val photo = LauncherState.wallpaper
    val own = LockDesigns.look
    val frosted = if (prefs.wallpaperBlur) LauncherState.frosted else null
    val unit = with(LocalDensity.current) { pt(1f).toPx() }
    val view = LocalView.current
    val lens = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { SheetLens() }.getOrNull() else null
    }
    val path = remember { Path() }
    // At rest its corners are the screen's, so that nothing of it shows. Once it moves they are an iPhone's.
    val screenCorner = remember(view) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) 0f
        else view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius?.toFloat() ?: 0f
    }
    fun cornerAt(up: Float): Float = screenCorner + (55f * unit - screenCorner) * (up / (36f * unit)).coerceIn(0f, 1f)
    fun shape(wide: Float, high: Float): Path {
        val up = lift() * high
        val corner = CornerRadius(cornerAt(up))
        path.reset()
        path.addRoundRect(RoundRect(0f, -high, wide, high - up, CornerRadius.Zero, CornerRadius.Zero, corner, corner))
        return path
    }
    val face = own?.photo ?: photo
    val shade = if (face == null) 0.3f else (0.5f * (own?.light ?: LauncherState.light) - 0.08f).coerceIn(0f, 0.4f)
    // Where Home shows something else than the lock screen, that lies under the sheet.
    val differs = own != null && !LockDesigns.sameOnHome || frosted != null
    val home = Modifier.fillMaxSize().graphicsLayer { alpha = if (bare()) 0f else 1f }

    if (photo != null) Image(photo, null, home, contentScale = ContentScale.Crop)
    if (photo != null && frosted != null) {
        val frost = remember(frosted) { frosted.asImageBitmap() }
        Image(frost, null, home, contentScale = ContentScale.Crop)
    }
    Box(home.drawBehind { drawRect(Color.Black.copy(alpha = prefs.wallpaperDim.coerceAtMost(0.9f))) })
    // Where Home has the photo blurred or another one, the lock screen has its own on the sheet.
    if (face != null && differs) Image(
        face, null, contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (own != null && !LockDesigns.sameOnHome) 1f else look() }.drawWithContent {
            clipPath(shape(size.width, size.height)) { this@drawWithContent.drawContent() }
        }
    )
    Box(
        Modifier.fillMaxSize().drawBehind {
            val now = lift()
            val up = now * size.height
            val sheet = shape(size.width, size.height)
            if (look() > 0.004f) clipPath(sheet) { drawRect(Color.Black.copy(alpha = (1f - (1f - shade) * (1f - dusk())) * look())) }
            if (up < 0.5f) return@drawBehind
            clipPath(sheet, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = Unlock.shade(1f - now))) }
            val edge = size.height - up
            if (edge < 1f) return@drawBehind
            if (lens != null && face != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val rim = 30f * unit
                val dim = (1f - (1f - shade) * (1f - dusk())) * look() + prefs.wallpaperDim * (1f - look())
                // The glass begins to bend as it lifts off, so that it does not show before.
                val bend = rim * 2.4f * prefs.refraction * (up / (70f * unit)).coerceIn(0f, 1f)
                val seen = frosted?.takeIf { look() < 0.5f && LockDesigns.sameOnHome } ?: face.asAndroidBitmap()
                val top = (edge - cornerAt(up) - rim).coerceAtLeast(0f)
                drawRect(
                    lens.brush(seen, IntSize(size.width.toInt(), size.height.toInt()), edge, cornerAt(up), rim, bend, dim),
                    topLeft = Offset(0f, top), size = Size(size.width, edge - top + 1f)
                )
            } else {
                clipPath(sheet) { drawRect(Color.White.copy(alpha = 0.05f * (up / (70f * unit)).coerceIn(0f, 1f))) }
            }
        }
    )
}
