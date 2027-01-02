package com.example.glasslauncher

import android.content.Context
import java.io.File

/**
 * What SKUI keeps on the phone: photos for the lock screens and Home, a film of the earbuds, and some small things. Photos are made smaller as they come in, and what no lock screen
 * shows any more goes by itself. Should it come to more than [MOST] all the same, no further photo or film is taken in until something has been removed.
 */
internal object Stored {
    const val MOST = 300L * 1024 * 1024

    private fun size(of: File?): Long = of?.walkBottomUp()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L

    /** In bytes, without Jarvis's language model, which its owner has asked for by itself. It looks at every file, so not on the main thread. */
    fun now(context: Context): Long = runCatching { size(context.filesDir) + size(context.cacheDir) + size(context.externalCacheDir) - Brain.size(context) }.getOrDefault(0L)

    fun full(context: Context): Boolean = now(context) >= MOST

    fun words(bytes: Long): String = if (bytes < 1024 * 1024) "less than 1 MB" else "${(bytes + 512 * 1024) / (1024 * 1024)} MB"
}
