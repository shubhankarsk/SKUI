package com.example.glasslauncher

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * A file of settings that never holds up a picture. Android promises that whatever an app has written down is on the phone's storage before one of its screens is put away,
 * and lets that screen's own thread wait for it. SKUI notes each app that is opened, and Home is put away right then: so every opening waited for the storage, which at
 * that moment is busy with the new app, and the more there is going on, the longer. Here everything counts at once, as it did before, and a thread of its own writes it
 * down a little later. Nobody waits.
 */
internal class CalmPrefs(private val file: SharedPreferences, private val writer: ScheduledExecutorService = shared, private val rest: Long = REST) : SharedPreferences {
    private val now = HashMap<String, Any?>(file.all)
    /** What has been changed and is not in the file yet. Null stands for what has been taken out. */
    private var open = LinkedHashMap<String, Any?>()
    private var wiped = false
    private var due = false
    private val ears = ArrayList<SharedPreferences.OnSharedPreferenceChangeListener>()

    private inline fun <reified T> read(key: String?, fallback: T): T = synchronized(now) { if (now.containsKey(key)) now[key] as T else fallback }

    override fun getAll(): MutableMap<String, *> = synchronized(now) { HashMap(now) }
    override fun getString(key: String?, defValue: String?): String? = read(key, defValue)
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = (synchronized(now) { now[key] } as Set<String>?)?.toMutableSet() ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = read(key, defValue)
    override fun getLong(key: String?, defValue: Long): Long = read(key, defValue)
    override fun getFloat(key: String?, defValue: Float): Float = read(key, defValue)
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = read(key, defValue)
    override fun contains(key: String?): Boolean = synchronized(now) { now.containsKey(key) }
    override fun edit(): SharedPreferences.Editor = Pen()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        synchronized(now) { ears.add(listener) }
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        synchronized(now) { ears.remove(listener) }
    }

    /** Puts what has been changed into the file, and tells whether that worked. Not for the main thread. */
    private fun write(): Boolean {
        val (all, next) = synchronized(now) {
            due = false
            val taken = wiped to open
            wiped = false
            open = LinkedHashMap()
            taken
        }
        if (!all && next.isEmpty()) return true
        val pen = file.edit()
        if (all) pen.clear()
        next.forEach { (key, value) ->
            @Suppress("UNCHECKED_CAST")
            when (value) {
                null -> pen.remove(key)
                is String -> pen.putString(key, value)
                is Int -> pen.putInt(key, value)
                is Long -> pen.putLong(key, value)
                is Float -> pen.putFloat(key, value)
                is Boolean -> pen.putBoolean(key, value)
                is Set<*> -> pen.putStringSet(key, (value as Set<String>).toMutableSet())
            }
        }
        // This is the thread that may wait.
        return runCatching { pen.commit() }.getOrDefault(false)
    }

    private inner class Pen : SharedPreferences.Editor {
        private val mine = LinkedHashMap<String, Any?>()
        private var all = false

        private fun put(key: String?, value: Any?): SharedPreferences.Editor {
            if (key != null) mine[key] = value
            return this
        }

        override fun putString(key: String?, value: String?) = put(key, value)
        override fun putStringSet(key: String?, values: MutableSet<String>?) = put(key, values?.toSet())
        override fun putInt(key: String?, value: Int) = put(key, value)
        override fun putLong(key: String?, value: Long) = put(key, value)
        override fun putFloat(key: String?, value: Float) = put(key, value)
        override fun putBoolean(key: String?, value: Boolean) = put(key, value)
        override fun remove(key: String?) = put(key, null)
        override fun clear(): SharedPreferences.Editor {
            all = true
            return this
        }

        /** Makes it count, and tells whether anything is other than before. */
        private fun take(): Boolean {
            val changed = ArrayList<String>()
            val told = synchronized(now) {
                if (all) {
                    changed += now.keys
                    now.clear()
                    open.clear()
                    wiped = true
                }
                mine.forEach { (key, value) ->
                    if (value == null && !now.containsKey(key) || value != null && now[key] == value) return@forEach
                    if (value == null) now.remove(key) else now[key] = value
                    open[key] = value
                    changed += key
                }
                ears.toList()
            }
            mine.clear()
            all = false
            told.forEach { ear -> changed.forEach { ear.onSharedPreferenceChanged(this@CalmPrefs, it) } }
            return changed.isNotEmpty()
        }

        override fun commit(): Boolean {
            take()
            return write()
        }

        override fun apply() {
            if (!take()) return
            synchronized(now) {
                if (due) return
                due = true
            }
            runCatching { writer.schedule({ write() }, rest, TimeUnit.MILLISECONDS) }
        }
    }

    companion object {
        /** Long enough for the first rush of an app that is being opened. */
        private const val REST = 600L
        private val shared: ScheduledExecutorService by lazy { Executors.newSingleThreadScheduledExecutor { work -> Thread(work, "SKUI notes").apply { priority = Thread.MIN_PRIORITY + 1 } } }
        private val files = HashMap<String, SharedPreferences>()

        /** Set where something wants to look into the files themselves. */
        internal var plain = false

        fun of(context: Context, name: String): SharedPreferences {
            val app = context.applicationContext ?: context
            if (plain) return app.getSharedPreferences(name, Context.MODE_PRIVATE)
            return synchronized(files) { files.getOrPut(name) { CalmPrefs(app.getSharedPreferences(name, Context.MODE_PRIVATE)) } }
        }
    }
}

/** The settings file called [name], see [CalmPrefs]. */
internal fun Context.notes(name: String): SharedPreferences = CalmPrefs.of(this, name)
