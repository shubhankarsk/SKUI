package com.example.glasslauncher

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

const val DOCK_SIZE = 4
const val GRID_COLUMNS = 4
const val GRID_ROWS = 6

/** One thing on the Home Screen: an app, a folder of apps, or a widget. */
sealed interface Entry {
    val id: String

    data class App(val key: String) : Entry {
        override val id: String get() = key
    }

    data class Folder(override val id: String, val name: String, val keys: List<String>) : Entry

    /** [widgetId] is Android's number for the widget, or 0 for the card SKUI draws itself for app [key]. */
    data class Widget(
        override val id: String, val widgetId: Int, val key: String, val label: String, val w: Int, val h: Int
    ) : Entry

    /** Nothing to see: whatever comes after it starts on a new page. */
    data class Break(override val id: String) : Entry
}

/** An entry and the cell of its top left corner. */
data class Spot(val entry: Entry, val page: Int, val x: Int, val y: Int)

/**
 * Seats entries in reading order, each in the first free cells that hold it, so apps flow around widgets
 * and fill any gap one leaves, up to the next [Entry.Break]. [reserved] rows at the top of page one stay clear for the clock.
 */
fun packHome(home: List<Entry>, reserved: Int): List<List<Spot>> {
    val taken = ArrayList<BooleanArray>()
    val pages = ArrayList<ArrayList<Spot>>()
    var firstOpen = 0
    fun addPage() {
        val used = if (pages.isEmpty()) reserved * GRID_COLUMNS else 0
        taken.add(BooleanArray(GRID_COLUMNS * GRID_ROWS) { it < used })
        pages.add(ArrayList())
    }
    addPage()
    for (entry in home) {
        if (entry is Entry.Break) {
            // Pages before this one keep their gaps.
            firstOpen = maxOf(firstOpen, pages.indexOfLast { it.isNotEmpty() } + 1)
            continue
        }
        val w = if (entry is Entry.Widget) entry.w.coerceIn(1, GRID_COLUMNS) else 1
        val h = if (entry is Entry.Widget) entry.h.coerceIn(1, GRID_ROWS) else 1
        while (firstOpen < pages.size && taken[firstOpen].all { it }) firstOpen++
        var page = firstOpen
        while (true) {
            if (page == pages.size) addPage()
            val cells = taken[page]
            val at = cells.indices.firstOrNull { cell ->
                val x = cell % GRID_COLUMNS
                val y = cell / GRID_COLUMNS
                x + w <= GRID_COLUMNS && y + h <= GRID_ROWS &&
                    (0 until h).all { dy -> (0 until w).all { dx -> !cells[cell + dy * GRID_COLUMNS + dx] } }
            }
            if (at != null) {
                for (dy in 0 until h) for (dx in 0 until w) cells[at + dy * GRID_COLUMNS + dx] = true
                pages[page].add(Spot(entry, page, at % GRID_COLUMNS, at / GRID_COLUMNS))
                break
            }
            page++
        }
    }
    return pages
}

/** Puts [widget] into the list wherever it ends up seated closest to the wanted cell. */
fun seatWidget(home: List<Entry>, widget: Entry.Widget, page: Int, x: Int, y: Int, reserved: Int): List<Entry> {
    val rest = home.filter { it.id != widget.id }
    var best = rest + widget
    var bestMiss = Int.MAX_VALUE
    for (index in 0..rest.size) {
        val trial = rest.subList(0, index) + widget + rest.subList(index, rest.size)
        val spot = packHome(trial, reserved).flatten().first { it.entry.id == widget.id }
        val miss = abs(spot.page - page) * 100 + abs(spot.y - y) * 2 + abs(spot.x - x)
        if (miss < bestMiss) {
            bestMiss = miss
            best = trial
        }
        if (miss == 0) break
    }
    return best
}

/**
 * The sizes to offer, in cells: the widget's own first, then iOS's small, medium and large where they fit
 * between its limits. A limit of 0 means the app set none.
 */
fun widgetSizes(own: Pair<Int, Int>, least: Pair<Int, Int>, most: Pair<Int, Int>, wide: Boolean, tall: Boolean): List<Pair<Int, Int>> {
    val start = own.first.coerceIn(1, GRID_COLUMNS) to own.second.coerceIn(1, GRID_ROWS)
    val others = listOf(2 to 2, 4 to 2, 4 to 4).filter { (w, h) ->
        (w == start.first || (wide && w >= least.first && (most.first == 0 || w <= most.first))) &&
            (h == start.second || (tall && h >= least.second && (most.second == 0 || h <= most.second)))
    }
    return (listOf(start) + others).distinct()
}

fun sizeName(size: Pair<Int, Int>): String = when (size) {
    2 to 2 -> "Small"
    4 to 2 -> "Medium"
    4 to 4 -> "Large"
    else -> "${size.first} × ${size.second}"
}

/** [away] are apps taken off the Home Screen, which stay in the App Library. */
data class HomeLayout(val home: List<Entry>, val dock: List<Entry>, val away: Set<String> = emptySet()) {

    private fun find(id: String): Entry? = (home + dock).firstOrNull { it.id == id }

    /** Moves an entry to [index] on the Home pages or in the dock. A full dock swaps. */
    fun move(id: String, toDock: Boolean, index: Int): HomeLayout {
        val entry = find(id) ?: return this
        if (toDock && entry is Entry.Widget) return this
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
        return copy(home = newHome, dock = newDock)
    }

    /** Puts an entry at the start of a new last page. */
    fun toNewPage(id: String): HomeLayout {
        val entry = find(id) ?: return this
        return copy(
            home = home.filter { it.id != id } + Entry.Break("break:" + UUID.randomUUID()) + entry, dock = dock.filter { it.id != id }
        ).tidy()
    }

    /** Forgets page breaks that no longer part anything. */
    fun tidy(): HomeLayout {
        val out = ArrayList<Entry>()
        home.forEach { if (it !is Entry.Break || (out.isNotEmpty() && out.last() !is Entry.Break)) out.add(it) }
        while (out.lastOrNull() is Entry.Break) out.removeAt(out.lastIndex)
        return if (out.size == home.size) this else copy(home = out)
    }

    /** Takes an app off the Home Screen but keeps it in the App Library. */
    fun takeAway(key: String): HomeLayout {
        fun apply(list: List<Entry>) = list.mapNotNull { entry ->
            when {
                entry is Entry.App && entry.key == key -> null
                entry is Entry.Folder && key in entry.keys -> {
                    val rest = entry.keys - key
                    if (rest.size == 1) Entry.App(rest.first()) else entry.copy(keys = rest)
                }
                else -> entry
            }
        }
        return HomeLayout(apply(home), apply(dock), away + key)
    }

    /** Puts an app from the App Library back at the end of the Home Screen. */
    fun bringBack(key: String): HomeLayout = copy(home = home + Entry.App(key), away = away - key)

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
            is Entry.Widget, is Entry.Break -> return this
        }
        fun apply(list: List<Entry>) = list.filter { it.id != dragId }.map { if (it.id == targetId) merged else it }
        return copy(home = apply(home), dock = apply(dock))
    }

    fun rename(folderId: String, name: String): HomeLayout {
        fun apply(list: List<Entry>) = list.map {
            if (it is Entry.Folder && it.id == folderId) it.copy(name = name) else it
        }
        return copy(home = apply(home), dock = apply(dock))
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
        return copy(home = newHome, dock = apply(dock))
    }

    /** Drops apps that are no longer [installed] and appends new ones. Widgets stay while their app is [present]. */
    fun reconcile(installed: List<String>, present: List<String> = installed): HomeLayout {
        val available = installed.toSet()
        val here = present.toSet()
        val seen = mutableSetOf<String>()
        fun clean(list: List<Entry>): List<Entry> = list.mapNotNull { entry ->
            when (entry) {
                is Entry.Break -> entry
                is Entry.App -> entry.takeIf { it.key in available && seen.add(it.key) }
                // Some widgets come from packages with no app to open; their key names no screen.
                is Entry.Widget -> entry.takeIf { it.key in here || it.key.substringBefore('#').endsWith("/") }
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
        // An app that has gone from the phone is forgotten, so that it is new again if it returns.
        val left = away.filter { it in here && it !in seen }.toSet()
        return HomeLayout(newHome + installed.filter { it !in seen && it !in left }.map { Entry.App(it) }, newDock, left).tidy()
    }

    fun toJson(): String {
        fun array(list: List<Entry>) = JSONArray().also { out ->
            list.forEach { entry ->
                when (entry) {
                    is Entry.App -> out.put(entry.key)
                    is Entry.Break -> out.put(JSONObject().put("break", entry.id))
                    is Entry.Widget -> out.put(
                        JSONObject()
                            .put("id", entry.id)
                            .put("widget", entry.widgetId)
                            .put("app", entry.key)
                            .put("name", entry.label)
                            .put("w", entry.w)
                            .put("h", entry.h)
                    )
                    is Entry.Folder -> out.put(
                        JSONObject()
                            .put("id", entry.id)
                            .put("name", entry.name)
                            .put("apps", JSONArray(entry.keys))
                    )
                }
            }
        }
        return JSONObject().put("home", array(home)).put("dock", array(dock)).put("away", JSONArray(away.toList())).toString()
    }

    companion object {
        fun fromJson(text: String): HomeLayout? = runCatching {
            fun list(array: JSONArray): List<Entry> = (0 until array.length()).map { i ->
                val item = array.get(i)
                if (item is JSONObject && item.has("break")) {
                    Entry.Break(item.getString("break"))
                } else if (item is JSONObject && item.has("widget")) {
                    Entry.Widget(
                        item.getString("id"), item.getInt("widget"), item.getString("app"),
                        item.getString("name"), item.getInt("w"), item.getInt("h")
                    )
                } else if (item is JSONObject) {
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
            val away = root.optJSONArray("away")
            HomeLayout(
                list(root.getJSONArray("home")), list(root.getJSONArray("dock")),
                if (away == null) emptySet() else (0 until away.length()).map { away.getString(it) }.toSet()
            )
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
