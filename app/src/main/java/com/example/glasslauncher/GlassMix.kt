package com.example.glasslauncher

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What the sliders of Liquid Glass mean for each kind of glass. Everything in SKUI that is made of it asks here, the Dock as well as the cards of the App
 * Library, Control Center, notifications, menus, sheets and Search, so that one slider changes all of it. The numbers are chosen so that at the first
 * settings (a tint of 6%, a frost of 2 and a refraction of 75%) each of them looks as it was measured on an iPhone.
 */
internal object GlassMix {
    /** A tint of this much is the end of the slider from Clear to Tinted. Fine tuning goes a little further. */
    const val FULL = 0.5f

    private val prefs get() = LauncherState.prefs

    /** Where the slider has a dot under it: a little clear, as it is at first, and nearly solid. */
    val marks = listOf(0.06f, 0.5f, 0.94f)

    private val first = LauncherPreferencesState()

    /** Where the one slider for everything stands. In its middle the glass is as it was at first, to the left of that it gets clearer and to the right more solid. */
    fun slide(tint: Float = prefs.glassTint): Float =
        if (tint <= first.glassTint) tint / first.glassTint * 0.5f else (0.5f + 0.5f * sqrt((tint - first.glassTint) / (FULL - first.glassTint))).coerceAtMost(1f)

    /** The glass for a [slide] like that. Close to the middle it takes that. */
    fun at(slide: Float): LauncherPreferencesState {
        val to = if (abs(slide - 0.5f) < 0.025f) 0.5f else slide.coerceIn(0f, 1f)
        val more = ((to - 0.5f) * 2f).coerceAtLeast(0f)
        return prefs.copy(
            glassTint = if (to <= 0.5f) first.glassTint * to * 2f else first.glassTint + (FULL - first.glassTint) * more * more,
            glassBlur = if (to <= 0.5f) (1f + (first.glassBlur - 1) * to * 2f).roundToInt() else (first.glassBlur + (10 - first.glassBlur) * more).roundToInt()
        )
    }

    /** What Settings calls the glass one has chosen. */
    fun name(): String = slide().let { if (it < 0.25f) "More Clear" else if (it < 0.47f) "Clear" else if (it < 0.53f) "Default" else if (it < 0.75f) "Tinted" else "More Tinted" }

    /** 0 is clear and 1 tinted. */
    fun density(tint: Float = prefs.glassTint): Float = (tint / FULL).coerceIn(0f, 1f)

    /** What the glass is coloured with. */
    val base: Color get() = if (prefs.darkGlassTint) Color(0xFF0B0E14) else Color.White

    /** How much softer or sharper than at first the glass shows what is behind it. */
    fun soften(frost: Int = prefs.glassBlur): Float = if (frost <= 2) 0.4f + 0.3f * frost else 1f + 0.15f * (frost - 2)

    /** How much of the wallpaper out of focus is mixed into glass that shows it sharp. Without frost there is none. */
    fun share(frost: Int = prefs.glassBlur): Float = 1f - exp(-0.25f * frost.coerceAtLeast(0))

    /** The same for the Dock, folders and the Search button, which have no words lying on the photo. As long as the glass is clear an iPhone's hardly softens what is behind them. */
    fun airy(): Float = share() * (density() / 0.5f).coerceIn(0f, 1f).let { it * it }

    /** How strong the line of light is on Home, as a share of what it is elsewhere. */
    const val CALM = 0.6f

    /**
     * How much light the body of glass adds to what is behind it. An iPhone's adds 18 to 22 of 255 in the App Library, and 15 in the Dock, whatever is behind it:
     * a film of white would do much to dark places and nothing to bright ones. It gives way to the tint.
     */
    fun body(onFrost: Boolean): Float = (if (onFrost) 0.078f else 0.055f) * (1f - 0.8f * density())

    /** Over the soft background of the App Library the tint is a little weaker. */
    fun onFrost(): Color = base.copy(alpha = prefs.glassTint.coerceIn(0f, 0.8f) * 0.85f)

    /** Glass over live icons is a little denser, so that words on it can be read. */
    fun live(): Color = base.copy(alpha = (prefs.glassTint * 1.5f + 0.1f).coerceAtMost(0.8f))

    /**
     * How much of its own colour a widget lays over its glass, where [usual] is what an iPhone's does. At the clear end hardly any is left and the widget is glass, and at the
     * tinted end nothing is seen through it.
     */
    fun coat(usual: Float): Float = (usual * (0.16f + 0.9f * sqrt(density()))).coerceIn(0f, 1f)

    /** How much is seen through a widget with a [coat] like this, from 0 to 1. */
    fun seen(coat: Float): Float = ((0.95f - coat) / 0.8f).coerceIn(0f, 1f)

    /** The dark under white words in Search, in menus and in sheets, where [usual] is what it is at the first settings. */
    fun under(usual: Float): Float = (if (density() < 0.12f) usual * (0.3f + 0.7f * density() / 0.12f) else usual + (density() - 0.12f) * 0.42f).coerceIn(0f, 0.95f)

    /** How much of what is behind Control Center comes through its modules. */
    fun through(): Float = if (prefs.darkGlassTint) 1.036f - 0.3f * density() else 1.018f - 0.15f * density()

    /** And how much light they add, as a share of white. */
    fun lift(): Float = if (prefs.darkGlassTint) 0.206f - 0.134f * density() else 0.182f + 0.17f * density()

    /** The film where there is nothing to look through to, from what it [usual]ly is. */
    fun film(usual: Float): Float = (usual * lift() / 0.19f).coerceIn(0f, 1f)

    /** How strongly light catches the rim, which is what bending more or less light looks like on glass over something blurred. */
    fun rim(): Float = 0.4f + 0.8f * prefs.refraction.coerceIn(0f, 1f)
}

/** How far the wallpaper is softened for glass with words on it, in its smaller copy [SOFT_WIDE] pixels wide. */
internal fun softFor(frost: Int): Int = (frost * 3 - 1).coerceIn(1, 24)

/** The same for the soft background of the App Library, in a copy [FROST_WIDE] wide. */
internal fun frostFor(frost: Int): Int = (frost + 3).coerceIn(3, 13)

internal const val SOFT_WIDE = 240
internal const val FROST_WIDE = 120
