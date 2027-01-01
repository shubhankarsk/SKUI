package com.example.glasslauncher

import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** What a lock screen shows behind everything. */
enum class Scene(val title: String, val styles: List<String>) {
    /** The photo SKUI already had when lock screens could not be designed yet, which Home shows as well. */
    Home("Wallpaper", listOf("Natural", "Black & White", "Duotone", "Color Wash")),
    Photo("Photo", listOf("Natural", "Black & White", "Duotone", "Color Wash")),
    Shuffle("Photo Shuffle", listOf("Natural", "Black & White", "Duotone", "Color Wash")),
    Tint("Color", listOf("Vibrant", "Deep", "Vapor", "Solid")),
    Emoji("Emoji", listOf("Small Grid", "Medium Grid", "Large Grid", "Rings", "Spiral")),
    Weather("Weather", listOf("Live")),

    /** SKUI's own picture, see [OwnWallpaper]. */
    Own("SKUI", OwnWallpaper.looks);

    val hasPhoto: Boolean get() = this == Home || this == Photo || this == Shuffle
}

/** What goes behind the icons when this lock screen is on. */
enum class HomeSide(val title: String) { Pair("Pair"), Blur("Blur"), Color("Color"), Gradient("Gradient"), Photo("Photos") }

/** The figures the clock counts in. */
enum class Figures(val title: String, val zero: Char) { Western("123", '0'), Arabic("١٢٣", '\u0660'), Devanagari("१२३", '\u0966') }

/** How many pieces of a widget row there are. A round widget takes one, a wide one two. */
const val WIDGET_SLOTS = 4

/** How much of the clock is glass before anybody has chosen. */
internal const val CLOCK_GLASS = 0.6f

/** One lock screen, with the Home Screen that belongs to it. */
data class LockDesign(
    val id: Long,
    val scene: Scene = Scene.Home,
    /** Names of the photos of this lock screen, one of them or the ones to shuffle through. */
    val photos: List<String> = emptyList(),
    /** When the next photo comes: 0 with a tap, 1 each time the phone is locked, 2 every hour, 3 every day. */
    val every: Int = 1,
    val emoji: String = "",
    /** The color of a color scene, behind emoji, or of a photo in one color. */
    val hue: Int = 0xFF3A7BD5.toInt(),
    val style: Int = 0,
    /** How much larger than the screen the photo is, and where in it the middle of the screen lies, from 0 to 1. */
    val zoom: Float = 1f,
    val panX: Float = 0.5f,
    val panY: Float = 0.5f,
    /** The subject of the photo stands in front of the clock. */
    val depth: Boolean = true,
    val font: Int = 0,
    /** From the thinnest to the boldest the font has. */
    val weight: Float = 0.6f,
    val figures: Figures = Figures.Western,
    val color: Int = WHITE,
    /** From pale to full. */
    val strength: Float = 1f,
    /** From digits of one plain color at 0 to the clearest glass at 1. */
    val glass: Float = CLOCK_GLASS,
    /** How far the clock is pulled down, from 0 to 1. */
    val stretch: Float = 0.36f,
    /** The clock on one line with the day. */
    val tiny: Boolean = false,
    /** What stands beside the day, or nothing. */
    val line: String = "",
    val widgets: List<String> = emptyList(),
    /** The widgets stand over the buttons, not under the clock. */
    val low: Boolean = false,
    val left: String = "torch",
    val right: String = "camera",
    /** Comes up by itself while the phone is on Do Not Disturb. */
    val focus: String = "",
    val home: HomeSide = HomeSide.Pair,
    val homeHue: Int = 0xFF1F3A5F.toInt(),
    val homePhoto: String = "",
    /** Home shows another part of the photo than the lock screen does, or of its own photo: how large it is there, and what lies in the middle. */
    val homeCrop: Boolean = false,
    val homeZoom: Float = 1f,
    val homeX: Float = 0.5f,
    val homeY: Float = 0.5f,
    /** How far out of focus it is there, from 0 to 1, where [HomeSide.Blur] is chosen. */
    val homeSoft: Float = 0.55f,
    /** The font of the clock on one line with the day, or -1 for that of the day. */
    val tinyFont: Int = -1
) {
    /** Everything that its picture depends on, but not what stands on it. */
    fun picture(shown: Int, sky: String, hour: Int = 0): String =
        "$scene|${if (scene == Scene.Shuffle) photos.getOrNull(shown) else photos.firstOrNull()}|$emoji|$hue|$style|$zoom|$panX|$panY" +
            if (scene == Scene.Weather) sky else if (follows) "|$hour" else ""

    /** Its picture changes with the hour. */
    val follows: Boolean get() = scene == Scene.Own && style == OwnWallpaper.DYNAMIC

    /** The photo that is seen behind the icons, as its owner may have cut it for Home. */
    val homeName: String? get() = if (home == HomeSide.Photo) homePhoto.ifEmpty { null } else if (scene.hasPhoto && (home == HomeSide.Pair || home == HomeSide.Blur)) photos.firstOrNull() else null

    /** This design with Home's cut in place of its own. */
    fun cutForHome(): LockDesign = when {
        home == HomeSide.Photo -> copy(scene = Scene.Photo, photos = listOf(homePhoto), style = 0, zoom = homeZoom, panX = homeX, panY = homeY)
        homeCrop && scene.hasPhoto -> copy(zoom = homeZoom, panX = homeX, panY = homeY)
        else -> this
    }

    val canStretch: Boolean get() = font == 0 && figures == Figures.Western && !tiny

    fun text(): String = listOf(
        "id" to id, "scene" to scene.name, "photos" to photos.joinToString("|"), "every" to every, "emoji" to emoji, "hue" to hue, "style" to style, "zoom" to zoom, "panX" to panX, "panY" to panY,
        "depth" to depth, "font" to font, "weight" to weight, "figures" to figures.name, "color" to color, "strength" to strength, "glass" to glass, "stretch" to stretch,
        "tiny" to tiny, "tinyFont" to tinyFont, "line" to line, "widgets" to widgets.joinToString("|"), "low" to low, "left" to left, "right" to right, "focus" to focus, "home" to home.name,
        "homeHue" to homeHue, "homePhoto" to homePhoto, "homeCrop" to homeCrop, "homeZoom" to homeZoom, "homeX" to homeX, "homeY" to homeY, "homeSoft" to homeSoft
    ).joinToString("&") { (name, value) -> name + "=" + URLEncoder.encode(value.toString(), "UTF-8") }

    companion object {
        const val WHITE = -1

        /** Reads what [text] wrote. What is missing or makes no sense is as in a new one, so an old copy still opens. */
        fun of(text: String): LockDesign? {
            val parts = text.split('&').mapNotNull { part ->
                val at = part.indexOf('=')
                if (at < 1) null else part.take(at) to runCatching { URLDecoder.decode(part.drop(at + 1), "UTF-8") }.getOrDefault("")
            }.toMap()
            val d = LockDesign(parts["id"]?.toLongOrNull() ?: return null)
            fun share(name: String, usual: Float, least: Float = 0f, most: Float = 1f) = parts[name]?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(least, most) ?: usual
            fun whole(name: String, usual: Int) = parts[name]?.toIntOrNull() ?: usual
            fun yes(name: String, usual: Boolean) = parts[name]?.toBooleanStrictOrNull() ?: usual
            fun list(name: String) = parts[name].orEmpty().split('|').filter { it.isNotBlank() }
            val scene = Scene.entries.firstOrNull { it.name == parts["scene"] } ?: d.scene
            return d.copy(
                scene = scene, photos = list("photos"), every = whole("every", 1).coerceIn(0, 3), emoji = parts["emoji"].orEmpty(), hue = whole("hue", d.hue),
                style = whole("style", 0).coerceIn(scene.styles.indices), zoom = share("zoom", 1f, 1f, 5f), panX = share("panX", 0.5f), panY = share("panY", 0.5f),
                depth = yes("depth", d.depth), font = whole("font", 0).coerceIn(0, CLOCK_FONTS - 1), weight = share("weight", d.weight),
                figures = Figures.entries.firstOrNull { it.name == parts["figures"] } ?: d.figures, color = whole("color", WHITE), strength = share("strength", 1f),
                glass = share("glass", if (yes("solid", false)) 0f else CLOCK_GLASS), stretch = share("stretch", d.stretch), tiny = yes("tiny", false), tinyFont = whole("tinyFont", -1).coerceIn(-1, CLOCK_FONTS - 1), line = parts["line"].orEmpty(),
                widgets = fitting(list("widgets")), low = yes("low", false), left = parts["left"] ?: d.left, right = parts["right"] ?: d.right, focus = parts["focus"].orEmpty().let { if (it == "true") Focuses.DND else if (it == "false") "" else it },
                home = HomeSide.entries.firstOrNull { it.name == parts["home"] } ?: d.home, homeHue = whole("homeHue", d.homeHue), homePhoto = parts["homePhoto"].orEmpty(),
                homeCrop = yes("homeCrop", false), homeZoom = share("homeZoom", 1f, 1f, 5f), homeX = share("homeX", 0.5f), homeY = share("homeY", 0.5f), homeSoft = share("homeSoft", d.homeSoft)
            )
        }
    }
}

/** How many typefaces the clock can have. */
const val CLOCK_FONTS = 8

/** How many of the four pieces of the row the widget [id] takes. */
fun widgetSpan(id: String): Int = if (id.substringBefore(':').endsWith("_wide")) 2 else 1

/** Those of [widgets] that the row has room for, in their order. */
fun fitting(widgets: List<String>): List<String> {
    var used = 0
    return widgets.filter { id ->
        val more = widgetSpan(id)
        (used + more <= WIDGET_SLOTS).also { if (it) used += more }
    }
}

fun roomFor(widgets: List<String>, id: String): Boolean = widgets.sumOf { widgetSpan(it) } + widgetSpan(id) <= WIDGET_SLOTS

/** Turns the figures of [time] into those of [figures]. */
fun inFigures(time: String, figures: Figures): String =
    if (figures == Figures.Western) time else time.map { if (it in '0'..'9') figures.zero + (it - '0') else it }.joinToString("")

/** The colors iOS offers for the clock, after white. */
val clockColors: List<Int> = listOf(
    0xFFFF6B5E, 0xFFFF9F4A, 0xFFFFD35A, 0xFFC5E86C, 0xFF6FDD8B, 0xFF5FE0C8, 0xFF6CD3FF, 0xFF6FA8FF, 0xFF8E8CFF, 0xFFC58BFF, 0xFFFF8AD0, 0xFFE8C9A0, 0xFFB8BCC6, 0xFF1C1C1E
).map { it.toInt() }

/** The colors offered for a lock screen of one color. */
val sceneColors: List<Int> = listOf(
    0xFFE5484D, 0xFFF76B15, 0xFFFFB224, 0xFF9BC53D, 0xFF30A46C, 0xFF12A594, 0xFF0EA5E9, 0xFF3A7BD5, 0xFF5B5BD6, 0xFF8E4EC6, 0xFFD6409F, 0xFFB08968, 0xFF7D8590, 0xFF16181D
).map { it.toInt() }

private fun r(c: Int) = c shr 16 and 0xFF
private fun g(c: Int) = c shr 8 and 0xFF
private fun b(c: Int) = c and 0xFF
private fun rgb(r: Float, g: Float, b: Float): Int =
    (0xFF shl 24) or (r.roundToInt().coerceIn(0, 255) shl 16) or (g.roundToInt().coerceIn(0, 255) shl 8) or b.roundToInt().coerceIn(0, 255)

/** How light a color looks, from 0 to 1. */
fun lightness(c: Int): Float = (r(c) * 0.3f + g(c) * 0.59f + b(c) * 0.11f) / 255f

fun mixed(one: Int, other: Int, share: Float): Int {
    val t = share.coerceIn(0f, 1f)
    return rgb(r(one) + (r(other) - r(one)) * t, g(one) + (g(other) - g(one)) * t, b(one) + (b(other) - b(one)) * t)
}

/** The color the clock is drawn in: [color] at [strength], paler towards white. White itself gets darker instead, as its slider on iOS does. */
fun clockInk(color: Int, strength: Float): Int =
    if (color == LockDesign.WHITE) mixed(0xFF8E8E93.toInt(), LockDesign.WHITE, 0.35f + 0.65f * strength) else mixed(LockDesign.WHITE, color, 0.25f + 0.75f * strength)

/** Turns [c] round the color circle by [turn] of it, and makes it [more] times as colorful and [light] times as light. */
fun turned(c: Int, turn: Float, more: Float = 1f, light: Float = 1f): Int {
    val high = max(r(c), max(g(c), b(c))) / 255f
    val low = min(r(c), min(g(c), b(c))) / 255f
    val span = high - low
    var hue = when {
        span < 1e-4f -> 0f
        high == r(c) / 255f -> (g(c) - b(c)) / 255f / span
        high == g(c) / 255f -> 2f + (b(c) - r(c)) / 255f / span
        else -> 4f + (r(c) - g(c)) / 255f / span
    } / 6f + turn
    hue -= floor(hue)
    return ofHue(hue, ((if (high < 1e-4f) 0f else span / high) * more).coerceIn(0f, 1f), (high * light).coerceIn(0f, 1f))
}

/** A color from its place on the color circle, how colorful and how light it is, each from 0 to 1. */
fun ofHue(hue: Float, colorful: Float, light: Float): Int {
    val six = (hue - floor(hue)) * 6f
    val part = six - floor(six)
    val p = light * (1f - colorful)
    val q = light * (1f - colorful * part)
    val t = light * (1f - colorful * (1f - part))
    val (r, g, b) = when (six.toInt() % 6) {
        0 -> Triple(light, t, p)
        1 -> Triple(q, light, p)
        2 -> Triple(p, light, t)
        3 -> Triple(p, q, light)
        4 -> Triple(t, p, light)
        else -> Triple(light, p, q)
    }
    return rgb(r * 255f, g * 255f, b * 255f)
}

/** Changes a photo into the [style] of that number, in place: black and white, two colors, or a wash of one. */
fun restyle(pixels: IntArray, style: Int, hue: Int) {
    if (style !in 1..3) return
    val dark = turned(hue, 0f, 1.1f, 0.22f)
    val pale = mixed(hue, LockDesign.WHITE, 0.72f)
    for (i in pixels.indices) {
        val c = pixels[i]
        val light = lightness(c)
        // A little more contrast, or it looks like a photocopy.
        val firm = (light + (light - 0.5f) * 0.12f).coerceIn(0f, 1f)
        pixels[i] = when (style) {
            1 -> rgb(firm * 255f, firm * 255f, firm * 255f)
            2 -> if (firm < 0.5f) mixed(dark, hue, firm * 2f) else mixed(hue, pale, firm * 2f - 1f)
            else -> rgb(firm * (90f + r(hue) * 0.65f), firm * (90f + g(hue) * 0.65f), firm * (90f + b(hue) * 0.65f))
        }
    }
}

internal fun smooth(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** A lock screen of one color, [wide] by [high], in the look of that number. */
fun colorScene(wide: Int, high: Int, hue: Int, style: Int): IntArray {
    val out = IntArray(wide * high)
    val near = turned(hue, 0.02f, 0.86f, 1.16f)
    val far = turned(hue, -0.03f, 1.08f, 0.6f)
    val deep = turned(hue, 0.02f, 1.1f, 0.16f)
    val pale = mixed(hue, LockDesign.WHITE, 0.55f)
    val other = mixed(turned(hue, 0.12f, 0.9f, 1.15f), LockDesign.WHITE, 0.4f)
    for (y in 0 until high) {
        val v = y / (high - 1f)
        for (x in 0 until wide) {
            val u = x / (wide - 1f)
            // The same bow on every one of them, so that they read as a family.
            val bow = v + 0.16f * sin(u * 2.6f + 0.4f) - 0.08f
            out[y * wide + x] = when (style) {
                0 -> if (bow < 0.5f) mixed(near, hue, smooth(0f, 0.5f, bow)) else mixed(hue, far, smooth(0.5f, 1f, bow))
                1 -> mixed(mixed(hue, deep, 0.25f), deep, smooth(0.05f, 0.85f, bow + 0.12f * (u - 0.5f)))
                2 -> {
                    val cloud = smooth(0f, 0.62f, sqrt((u - 0.25f) * (u - 0.25f) + (v - 0.3f) * (v - 0.3f) * 2.4f))
                    val second = smooth(0f, 0.75f, sqrt((u - 0.85f) * (u - 0.85f) + (v - 0.78f) * (v - 0.78f) * 2.2f))
                    mixed(other, mixed(hue, pale, second), cloud)
                }
                else -> hue
            }
        }
    }
    return out
}

/** Where one emoji goes: its middle, as a share of the width, its size likewise, and how far it is turned, in degrees. */
class EmojiSpot(val x: Float, val y: Float, val size: Float, val turn: Float)

/** Places emoji over a screen [tall] times as high as it is wide, in the arrangement of that number. */
fun emojiSpots(tall: Float, style: Int): List<EmojiSpot> {
    val out = ArrayList<EmojiSpot>()
    if (style <= 2) {
        val across = intArrayOf(7, 5, 3)[style.coerceIn(0, 2)]
        val step = 1f / across
        val rows = (tall / step).toInt() + 2
        for (row in 0 until rows) for (column in 0..across) {
            // Every other row stands between the ones above.
            val x = (column + if (row % 2 == 0) 0.5f else 0f) * step
            if (x > 1f + step * 0.5f) continue
            out.add(EmojiSpot(x, (row + 0.35f) * step * 0.95f, step * 0.72f, if ((row + column) % 2 == 0) -12f else 12f))
        }
        return out
    }
    val middle = tall * 0.56f
    if (style == 3) {
        for (ring in 0..9) {
            val far = ring * 0.155f
            val count = if (ring == 0) 1 else (far * 6.2831855f / 0.15f).toInt()
            for (k in 0 until count) {
                val angle = k * 6.2831855f / count + ring * 0.35f
                out.add(EmojiSpot(0.5f + far * cos(angle), middle + far * sin(angle), 0.105f, Math.toDegrees(angle.toDouble()).toFloat() + 90f))
            }
        }
    } else {
        for (k in 0 until 260) {
            // The angle that leaves no gaps, as in a sunflower.
            val angle = k * 2.3999631f
            val far = 0.082f * sqrt(k.toFloat())
            out.add(EmojiSpot(0.5f + far * cos(angle), middle + far * sin(angle), 0.05f + 0.052f * min(1f, far / 0.7f), Math.toDegrees(angle.toDouble()).toFloat()))
        }
    }
    return out.filter { it.x in -0.1f..1.1f && it.y > -0.1f && it.y < tall + 0.1f }
}

/** What the sky looks like for a weather code by day or by night, [wide] by [high]. The same place and hour always give the same picture. */
fun skyScene(wide: Int, high: Int, code: Int, day: Boolean): IntArray {
    val wet = code in 51..67 || code in 80..82 || code >= 95
    val snow = code in 71..77 || code == 85 || code == 86
    val cover = when {
        code == 0 -> 0f
        code == 1 -> 0.25f
        code == 2 -> 0.55f
        code == 45 || code == 48 -> 0.75f
        else -> 1f
    }
    val clearTop = if (day) 0xFF2E7BD6.toInt() else 0xFF070B1E.toInt()
    val clearFoot = if (day) 0xFF9CCBF2.toInt() else 0xFF2A2F5B.toInt()
    val greyTop = if (day) (if (wet) 0xFF4A5A6E else 0xFF6D8096).toInt() else 0xFF12151F.toInt()
    val greyFoot = if (day) (if (wet) 0xFF7E8D9E else 0xFFB4C2D0).toInt() else 0xFF2B303D.toInt()
    val top = mixed(clearTop, greyTop, cover)
    val foot = mixed(clearFoot, greyFoot, cover)
    val out = IntArray(wide * high)
    val cloud = if (day) (if (wet) 0xFFA9B4C1 else 0xFFFFFFFF).toInt() else 0xFF4A5063.toInt()
    fun noise(x: Int, y: Int): Float {
        var n = x * 374761393 + y * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        return ((n xor (n ushr 16)) and 0xFFFF) / 65535f
    }
    fun soft(x: Float, y: Float): Float {
        val a = floor(x).toInt()
        val c = floor(y).toInt()
        val u = smooth(0f, 1f, x - a)
        val v = smooth(0f, 1f, y - c)
        val above = noise(a, c) + (noise(a + 1, c) - noise(a, c)) * u
        val under = noise(a, c + 1) + (noise(a + 1, c + 1) - noise(a, c + 1)) * u
        return above + (under - above) * v
    }
    for (y in 0 until high) for (x in 0 until wide) {
        val v = y / (high - 1f)
        val u = x / (wide - 1f)
        var c = mixed(top, foot, v.pow(0.85f))
        if (cover < 0.9f) {
            if (day) {
                // The sun, high on the right, and its light around it.
                val far = sqrt((u - 0.8f) * (u - 0.8f) + (v * high / wide - 0.42f).let { it * it })
                c = mixed(c, 0xFFFFF3C4.toInt(), (1f - cover) * (0.9f * (1f - smooth(0.07f, 0.1f, far)) + 0.35f * (1f - smooth(0f, 0.75f, far))).coerceAtMost(1f))
            } else if (noise(x / 2, y / 2) > 0.9975f && v < 0.8f) {
                c = mixed(c, LockDesign.WHITE, (1f - cover) * (0.35f + 0.6f * noise(x / 2 + 7, y / 2)))
            }
        }
        if (cover > 0f) {
            // Broad banks that lie flat, with finer edges the smaller they are looked at.
            val sx = u * 1.7f + 0.35f * soft(u * 5f + 3f, v * 11f)
            val sy = v * high / wide * 3.1f
            val puff = 0.5f * soft(sx, sy) + 0.25f * soft(sx * 2.3f + 5f, sy * 2.2f) + 0.14f * soft(sx * 5.1f, sy * 4.7f + 9f) + 0.07f * soft(sx * 11f + 2f, sy * 9f) + 0.04f * soft(sx * 23f, sy * 19f)
            val lies = if (code == 45 || code == 48) 1f else 1f - 0.55f * v
            c = mixed(c, cloud, smooth(0.66f - 0.32f * cover, 1f - 0.24f * cover, puff) * 0.8f * lies)
        }
        out[y * wide + x] = c
    }
    if (wet || snow) {
        val scale = wide / 360f
        val drops = if (code == 65 || code == 67 || code == 82 || code >= 95) 420 else if (snow) 260 else 230
        for (k in 0 until drops) {
            val x = noise(k, 3) * wide
            val y = noise(k, 11) * high
            if (snow) {
                val size = (1.2f + 2.6f * noise(k, 5)) * scale
                for (dy in -size.toInt() - 1..size.toInt() + 1) for (dx in -size.toInt() - 1..size.toInt() + 1) {
                    val at = (y + dy).toInt() * wide + (x + dx).toInt()
                    if ((x + dx) < 0 || (x + dx) >= wide || at !in out.indices) continue
                    out[at] = mixed(out[at], LockDesign.WHITE, 0.8f * (1f - smooth(size - 1f, size + 0.6f, sqrt((dx * dx + dy * dy).toFloat()))))
                }
            } else {
                val long = ((14f + 20f * noise(k, 7)) * scale).toInt()
                for (d in 0 until long) {
                    val at = (y + d).toInt() * wide + (x - d * 0.12f).toInt()
                    if ((x - d * 0.12f) < 0 || at !in out.indices) continue
                    out[at] = mixed(out[at], 0xFFDCE8F5.toInt(), 0.42f * d / long)
                }
            }
        }
    }
    return out
}

/** Which part of a picture of [pictureWide] by [pictureHigh] fills a screen of [wide] by [high]: its left, top, width and height. */
fun cropOf(pictureWide: Int, pictureHigh: Int, wide: Int, high: Int, zoom: Float, panX: Float, panY: Float): FloatArray {
    val scale = max(wide / pictureWide.toFloat(), high / pictureHigh.toFloat()) * zoom.coerceAtLeast(1f)
    val w = wide / scale
    val h = high / scale
    return floatArrayOf((panX * pictureWide - w / 2f).coerceIn(0f, max(0f, pictureWide - w)), (panY * pictureHigh - h / 2f).coerceIn(0f, max(0f, pictureHigh - h)), w, h)
}

/** The colors that stand out in a photo, the strongest first, made light enough to be read on it. */
fun outstanding(pixels: IntArray, most: Int): List<Int> {
    val votes = FloatArray(24)
    val sums = Array(24) { FloatArray(3) }
    for (c in pixels) {
        val high = max(r(c), max(g(c), b(c)))
        val low = min(r(c), min(g(c), b(c)))
        if (high < 40 || high - low < 28) continue
        val span = (high - low).toFloat()
        var hue = when (high) {
            r(c) -> (g(c) - b(c)) / span
            g(c) -> 2f + (b(c) - r(c)) / span
            else -> 4f + (r(c) - g(c)) / span
        } / 6f
        if (hue < 0f) hue += 1f
        val at = (hue * 24f).toInt().coerceIn(0, 23)
        val worth = span / high * (high / 255f)
        votes[at] += worth
        sums[at][0] += r(c) * worth
        sums[at][1] += g(c) * worth
        sums[at][2] += b(c) * worth
    }
    val all = votes.sum()
    if (all <= 0f) return emptyList()
    val out = ArrayList<Int>()
    val taken = ArrayList<Int>()
    for (at in votes.indices.sortedByDescending { votes[it] }) {
        if (out.size == most || votes[at] < all * 0.03f) break
        // Neighbours on the color circle look the same.
        if (taken.any { min(abs(it - at), 24 - abs(it - at)) < 3 }) continue
        taken.add(at)
        val plain = rgb(sums[at][0] / votes[at], sums[at][1] / votes[at], sums[at][2] / votes[at])
        val high = max(r(plain), max(g(plain), b(plain))) / 255f
        out.add(turned(plain, 0f, 1.15f, 0.96f / high.coerceAtLeast(0.2f)))
    }
    return out
}

/** How dark the lock screen has to be behind white words, going by how light the photo is there. */
fun shadeFor(light: Float): Float = (0.55f * light - 0.12f).coerceIn(0f, 0.4f)
