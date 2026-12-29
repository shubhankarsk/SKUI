package com.example.glasslauncher

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

const val DOCK_SIZE = 4

/** One thing on the Home Screen: an app, or a folder of apps. */
sealed interface Entry {
    val id: String

    data class App(val key: String) : Entry {
        override val id: String get() = key
    }

    data class Folder(override val id: String, val name: String, val keys: List<String>) : Entry
}

data class HomeLayout(val home: List<Entry>, val dock: List<Entry>) {

    private fun find(id: String): Entry? = (home + dock).firstOrNull { it.id == id }

    /** Moves an entry to [index] on the Home pages or in the dock. A full dock swaps. */
    fun move(id: String, toDock: Boolean, index: Int): HomeLayout {
        val entry = find(id) ?: return this
        val fromHome = home.indexOfFirst { it.id == id }
        val newHome = home.filter { it.id != id }.toMutableList()
        val newDock = dock.filter { it.id != id }.toMutableList()
        if (toDock) {
            if (newDock.size >= DOCK_SIZE) {
                val at = index.coerceIn(0, DOCK_SIZE - 1)
                val displaced = newDock.set(at, entry)
                newHome.add(fromHome.coerceIn(0, newHome.size), displaced)
            } else {
                newDock.add(index.coerceIn(0, newDock.size), entry)
            }
        } else {
            newHome.add(index.coerceIn(0, newHome.size), entry)
        }
        return HomeLayout(newHome, newDock)
    }

    /** Drops an app onto another app (new folder) or onto a folder (adds to it). */
    fun merge(dragId: String, targetId: String): HomeLayout {
        val dragged = find(dragId) as? Entry.App ?: return this
        val target = find(targetId) ?: return this
        if (dragId == targetId) return this
        val merged = when (target) {
            is Entry.App -> Entry.Folder(
                "folder:" + UUID.randomUUID(), "Folder", listOf(target.key, dragged.key)
            )
            is Entry.Folder -> target.copy(keys = target.keys + dragged.key)
        }
        fun apply(list: List<Entry>) = list.filter { it.id != dragId }.map { if (it.id == targetId) merged else it }
        return HomeLayout(apply(home), apply(dock))
    }

    fun rename(folderId: String, name: String): HomeLayout {
        fun apply(list: List<Entry>) = list.map {
            if (it is Entry.Folder && it.id == folderId) it.copy(name = name) else it
        }
        return HomeLayout(apply(home), apply(dock))
    }

    /** Takes an app out of a folder and puts it just after the folder on Home. */
    fun removeFromFolder(folderId: String, key: String): HomeLayout {
        fun apply(list: List<Entry>) = list.map {
            if (it is Entry.Folder && it.id == folderId) {
                val rest = it.keys - key
                if (rest.size == 1) Entry.App(rest.first()) else it.copy(keys = rest)
            } else {
                it
            }
        }
        val newHome = apply(home).toMutableList()
        val at = home.indexOfFirst { it.id == folderId }
        newHome.add(if (at < 0) newHome.size else at + 1, Entry.App(key))
        return HomeLayout(newHome, apply(dock))
    }

    /** Drops uninstalled apps and appends newly installed ones. */
    fun reconcile(installed: List<String>): HomeLayout {
        val available = installed.toSet()
        val seen = mutableSetOf<String>()
        fun clean(list: List<Entry>): List<Entry> = list.mapNotNull { entry ->
            when (entry) {
                is Entry.App -> entry.takeIf { it.key in available && seen.add(it.key) }
                is Entry.Folder -> {
                    val keys = entry.keys.filter { it in available && seen.add(it) }
                    when (keys.size) {
                        0 -> null
                        1 -> Entry.App(keys.first())
                        else -> entry.copy(keys = keys)
                    }
                }
            }
        }
        val newDock = clean(dock)
        val newHome = clean(home)
        return HomeLayout(newHome + installed.filter { it !in seen }.map { Entry.App(it) }, newDock)
    }

    fun toJson(): String {
        fun array(list: List<Entry>) = JSONArray().also { out ->
            list.forEach { entry ->
                when (entry) {
                    is Entry.App -> out.put(entry.key)
                    is Entry.Folder -> out.put(
                        JSONObject()
                            .put("id", entry.id)
                            .put("name", entry.name)
                            .put("apps", JSONArray(entry.keys))
                    )
                }
            }
        }
        return JSONObject().put("home", array(home)).put("dock", array(dock)).toString()
    }

    companion object {
        fun fromJson(text: String): HomeLayout? = runCatching {
            fun list(array: JSONArray): List<Entry> = (0 until array.length()).map { i ->
                val item = array.get(i)
                if (item is JSONObject) {
                    val apps = item.getJSONArray("apps")
                    Entry.Folder(
                        item.getString("id"),
                        item.getString("name"),
                        (0 until apps.length()).map { apps.getString(it) }
                    )
                } else {
                    Entry.App(item.toString())
                }
            }
            val root = JSONObject(text)
            HomeLayout(list(root.getJSONArray("home")), list(root.getJSONArray("dock")))
        }.getOrNull()

        /** First run: the phone's default apps go in the dock, the rest are alphabetical. */
        fun initial(apps: List<InstalledApp>, defaultDock: List<String>): HomeLayout {
            val preferred = defaultDock.mapNotNull { pkg -> apps.firstOrNull { it.packageName == pkg } }
            val dock = (preferred + apps).distinctBy { it.key }.take(DOCK_SIZE)
            val docked = dock.map { it.key }.toSet()
            return HomeLayout(
                home = apps.filter { it.key !in docked }.map { Entry.App(it.key) },
                dock = dock.map { Entry.App(it.key) }
            )
        }
    }
}
