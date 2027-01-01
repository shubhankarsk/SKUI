package com.example.glasslauncher

import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window

/**
 * Asks for the smoothest pace the screen has, wherever something of SKUI's moves. Since Android 15 a window that does not ask is often drawn at 60 pictures a second,
 * also on a screen that shows 120. Nothing is asked for while nothing changes: the phone counts only what is being drawn, and has the last word.
 */
internal fun Window.swift() {
    attributes = attributes.apply { preferredRefreshRate = 120f }
    decorView.swift()
}

/** [on] or, for something that is nearly always there and moves only now and then, back to what the phone thinks is right. */
internal fun View.swift(on: Boolean = true) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
    fun ask(one: View) {
        one.requestedFrameRate = if (on) View.REQUESTED_FRAME_RATE_CATEGORY_HIGH else View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
        if (one is ViewGroup) for (i in 0 until one.childCount) ask(one.getChildAt(i))
    }
    ask(this)
    // What Compose draws in is only there once the window is.
    post { ask(this) }
}
