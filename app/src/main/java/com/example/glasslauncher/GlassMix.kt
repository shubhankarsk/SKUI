package com.example.glasslauncher

import androidx.compose.ui.graphics.Color

/**
 * What the sliders of Liquid Glass mean for each kind of glass. Everything in SKUI that is made of it asks here, the Dock as well as the cards of the App
 * Library, Control Center, notifications, menus, sheets and Search, so that one slider changes all of it. The numbers are chosen so that at the first
 * settings (a tint of 6%, a frost of 2 and a refraction of 75%) each of them looks as it was measured on an iPhone.
 */
internal object GlassMix {
    /** A tint of this much is the end of the slider from Clear to Tinted. Fine tuning goes a little further. */
    const val FULL = 0.5f

    private val prefs get() = LauncherState.prefs

    /** 0 is clear and 1 tinted. */
    fun density(tint: Float = prefs.glassTint): Float = (tint / FULL).coerceIn(0f, 1f)

    /** What the glass is coloured with. */
    val base: Color get() = if (prefs.darkGlassTint) Color(0xFF0B0E14) else Color.White

    /** How much softer or sharper than at first the glass shows what is behind it. */
    fun soften(frost: Int = prefs.glassBlur): Float = if (frost <= 2) 0.4f + 0.3f * frost else 1f + 0.15f * (frost - 2)

    /** Over the soft background of the App Library: a light body of its own, which gives way to the tint. */
    fun onFrost(): Color {
        val body = 0.165f * (1f - 0.7f * density())
        val tint = prefs.glassTint.coerceIn(0f, 0.8f) * 0.85f
        val all = 1f - (1f - body) * (1f - tint)
        if (all <= 0f) return Color.Transparent
        val own = body * (1f - tint)
        val from = base
        return Color((own + from.red * tint) / all, (own + from.green * tint) / all, (own + from.blue * tint) / all, all)
    }

    /** Glass over live icons is a little denser, so that words on it can be read. */
    fun live(): Color = base.copy(alpha = (prefs.glassTint + 0.2f).coerceAtMost(0.8f))

    /** The dark under white words in Search, in menus and in sheets, where [usual] is what it is at the first settings. */
    fun under(usual: Float): Float = (usual + (density() - 0.12f) * if (density() < 0.12f) 1.1f else 0.34f).coerceIn(0f, 0.95f)

    /** How much of what is behind Control Center comes through its modules. */
    fun through(): Float = if (prefs.darkGlassTint) 1.036f - 0.3f * density() else 1.018f - 0.15f * density()

    /** And how much light they add, as a share of white. */
    fun lift(): Float = if (prefs.darkGlassTint) 0.206f - 0.134f * density() else 0.182f + 0.07f * density()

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
