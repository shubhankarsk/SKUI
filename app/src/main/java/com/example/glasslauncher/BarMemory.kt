package com.example.glasslauncher

import android.content.Context
import android.content.SharedPreferences

/**
 * The colour each app had right under the status bar when it was open the last time, in light and in dark, so that the bar over it has it from the first moment on. It is
 * kept on the phone for the eighty apps used last, and is no more than a name and a colour.
 */
internal object BarMemory {
    private const val MOST = 80
    private var prefs: SharedPreferences? = null
    private val known = LinkedHashMap<String, IntArray>(32, 0.75f, true)

    private fun name(app: String, dark: Boolean) = if (dark) "$app dark" else app

    private fun store(context: Context): SharedPreferences = prefs ?: context.getSharedPreferences("bars", Context.MODE_PRIVATE).also { found ->
        prefs = found
        read(found.getString("known", "").orEmpty()).forEach { (app, colours) -> known[app] = colours }
    }

    fun of(context: Context, app: String?, dark: Boolean): IntArray? {
        if (app == null) return null
        store(context)
        return known[name(app, dark)]
    }

    fun keep(context: Context, app: String, dark: Boolean, colours: IntArray) {
        val store = store(context)
        val name = name(app, dark)
        if (sameColours(known[name], colours)) return
        known[name] = colours
        while (known.size > MOST) known.remove(known.keys.first())
        store.edit().putString("known", write(known)).apply()
    }

    /** One line for each app: its name, and one colour if they are all the same. */
    internal fun write(all: Map<String, IntArray>): String = all.entries.joinToString("\n") { (app, colours) ->
        app + "\t" + (if (colours.all { it == colours.first() }) "${colours.size}*${colours.first()}" else colours.joinToString(","))
    }

    internal fun read(text: String): List<Pair<String, IntArray>> = text.lines().mapNotNull { line ->
        val (app, told) = line.split('\t').takeIf { it.size == 2 } ?: return@mapNotNull null
        runCatching {
            app to if ('*' in told) told.split('*').let { (count, colour) -> IntArray(count.toInt().coerceIn(1, 64)) { colour.toInt() } } else told.split(',').map { it.toInt() }.toIntArray()
        }.getOrNull()
    }
}
