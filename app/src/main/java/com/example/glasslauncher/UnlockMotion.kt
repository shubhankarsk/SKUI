package com.example.glasslauncher

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

private const val TURN = 6.2831855f

/** How far a spring released at time zero still has to travel: 1 at the start, settling to 0. */
fun landing(seconds: Float, response: Float, damping: Float = 1f): Float {
    if (seconds <= 0f) return 1f
    val speed = TURN / response
    if (damping >= 1f) return exp(-speed * seconds) * (1f + speed * seconds)
    val swing = speed * sqrt(1f - damping * damping)
    val fade = exp(-damping * speed * seconds)
    return fade * (cos(swing * seconds) + damping * speed / swing * sin(swing * seconds))
}

/**
 * The second after the lock screen of an iPhone is let go, measured on a recording of one at 60 pictures a second. All
 * times are in seconds from the moment the finger leaves. The photo behind it all stands still.
 */
object Unlock {
    /** After this everything is in its place. */
    const val LENGTH = 1.15f
    /** And after this nobody sees anything move any more. */
    const val REST = 0.78f
    /** Until here nothing of Home can be seen yet, so a Home that is late may begin here. */
    const val UNSEEN = 0.085f

    /** The sheet with the clock and the notifications, thrown on with the speed of the finger. */
    const val SHEET = 0.374f
    const val SHEET_GIVE = 0.95f

    /**
     * How long an icon takes. The farther it sits from the middle of the screen, in columns and rows of the grid, the
     * slower it is, which is what makes the icons arrive as a wave from the middle outwards.
     */
    fun pace(columns: Float, rows: Float): Float {
        val far = (columns * columns + rows * rows).coerceAtMost(8f)
        return 0.419f + 0.0101f * far + 0.003f * far * far
    }

    /**
     * How many times too large an icon is, and as many times too far from the middle. It comes in at full speed from far in
     * front of the screen, ends up three hundredths too small, and grows back into its place.
     */
    fun zoom(seconds: Float, pace: Float): Float {
        val turned = TURN / pace * seconds.coerceAtLeast(0f)
        return 1f + exp(-turned) * (22f - 5.25f * turned)
    }

    /** Hides an icon near the middle while it is so large that it would fill the screen. */
    fun shown(zoom: Float): Float = ((6f - zoom) / 2f).coerceIn(0f, 1f)

    /** How far below its place the Dock is, in points. It only slides, goes 15 too high, and sinks back. */
    fun dock(seconds: Float): Float = 473f * landing(seconds, 0.555f, 0.738f)

    /** How much of Home's status bar shows. It does not move. */
    fun bar(seconds: Float): Float = ((seconds - 0.15f) / 0.04f).coerceIn(0f, 1f)

    /** How dark the photo is below the sheet, while [left] of the screen is still covered by it. */
    fun shade(left: Float): Float {
        val part = (left / 0.8f).coerceIn(0f, 1f)
        return 0.37f * part * part * (3f - 2f * part)
    }
}
