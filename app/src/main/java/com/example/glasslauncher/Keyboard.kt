package com.example.glasslauncher

import android.app.Activity
import android.view.inputmethod.InputMethodManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

internal fun Activity.hideKeyboard() {
    runCatching { WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime()) }
}

/**
 * Android remembers that a window has had its keyboard out and brings it back with the window, also when the field it was for is long gone. Its owner recorded it standing over Home
 * on 1 January 2027. So whenever Home gets the focus, a keyboard that nothing is being written with is sent away again.
 */
internal fun Activity.dropStrayKeyboard() {
    val view = window.decorView
    for (wait in longArrayOf(30L, 180L, 450L, 900L)) view.postDelayed({
        val out = ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        if (out && view.hasWindowFocus() && getSystemService(InputMethodManager::class.java)?.isAcceptingText == false) hideKeyboard()
    }, wait)
}
