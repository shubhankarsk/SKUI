package com.example.glasslauncher

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

const val DOCK_SIZE = 4
const val GRID_COLUMNS = 4
const val GRID_ROWS = 6
private const val CELLS = GRID_COLUMNS * GRID_ROWS

/** More than this many icons leaving at once is a change of setting, not an app or two being removed. */
private const val MANY = 3

/** One thing on the Home Screen: an app, a folder of apps, or a widget. */
sealed interface Entry {
    val id: String

    data class App(val key: String) : Entry {
        override val id: String get() = key
    }

    data class Folder(override val id: String, val name: String, val keys: List<String>) : Entry

    /** [widgetId] is Android's number for the widget, or 0 for the card SKUI draws itself for app [key]. */
    data class Widget(
        override val id: String, val widgetId: Int, val key: String, val label: String, val w: Int, val h: Int,
        /** What was chosen in Edit Widget, for the widgets SKUI makes itself; see [OwnWidget]. */
        val set: String = ""
    ) : Entry

    /** Nothing to see: whatever comes after it starts on a new page. */
    data class Break(override val id: String) : Entry

    /** One empty cell that stays empty. */
    data class Gap(override val id: String) : Entry
}

/** An entry and the cell of its top left corner. */
data class Spot(val entry: Entry, val page: Int, val x: Int, val y: Int)

/**
 * Seats entries in reading order, each in the first free cells that hold it, so apps flow around widgets
 * and fill any gap one leaves, up to the next [Entry.Break]. An [Entry.Gap] takes its cell and is seated like the rest.
 */
fun packHome(home: List<Entry>): List<List<Spot>> {
    val taken = ArrayList<BooleanArray>()
    val pages = ArrayList<ArrayList<Spot>>()
    var firstOpen = 0
    fun addPage() {
        taken.add(BooleanArray(CELLS))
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

private val Entry.across: Int get() = if (this is Entry.Widget) w.coerceIn(1, GRID_COLUMNS) else 1
private val Entry.down: Int get() = if (this is Entry.Widget) h.coerceIn(1, GRID_ROWS) else 1

/** One page as cells. Everything knows its top left cell, and a cell knows what lies on it. */
private class Board(spots: List<Spot> = emptyList()) {
    val cells = arrayOfNulls<Entry>(CELLS)
    val seats = LinkedHashMap<String, Int>()

    init {
        spots.forEach { if (it.entry !is Entry.Gap) put(it.entry, it.y * GRID_COLUMNS + it.x) }
    }

    private fun area(entry: Entry, at: Int) =
        (0 until entry.down).flatMap { dy -> (0 until entry.across).map { dx -> at + dy * GRID_COLUMNS + dx } }

    fun fits(entry: Entry, at: Int) = at % GRID_COLUMNS + entry.across <= GRID_COLUMNS && at / GRID_COLUMNS + entry.down <= GRID_ROWS

    fun isFree(entry: Entry, at: Int) = fits(entry, at) && area(entry, at).all { cells[it] == null }

    fun put(entry: Entry, at: Int) {
        seats[entry.id] = at
        area(entry, at).forEach { cells[it] = entry }
    }

    fun take(entry: Entry) {
        seats.remove(entry.id)
        for (cell in 0 until CELLS) if (cells[cell]?.id == entry.id) cells[cell] = null
    }

    fun under(entry: Entry, at: Int): List<Entry> = area(entry, at).mapNotNull { cells[it] }.distinctBy { it.id }

    /** The cells that no widget covers, in reading order. */
    fun lane(): List<Int> = (0 until CELLS).filter { cells[it] !is Entry.Widget }

    fun entries(): List<Pair<Entry, Int>> = seats.entries.mapNotNull { (_, at) -> cells[at]?.let { it to at } }.sortedBy { it.second }
}

private fun apart(a: Int, b: Int) = abs(a % GRID_COLUMNS - b % GRID_COLUMNS) + abs(a / GRID_COLUMNS - b / GRID_COLUMNS) * 1.2f

private fun boardsOf(home: List<Entry>): ArrayList<Board> = packHome(home).mapTo(ArrayList()) { Board(it) }

/**
 * Writes boards down so that [packHome] seats everything in the very same cells: what is empty between things becomes gaps, and a
 * page that is not full ends in a break. [keep] keeps empty pages too, while something is being carried about.
 */
private fun written(boards: List<Board>, keep: Boolean): List<Entry> {
    val out = ArrayList<Entry>()
    var page = 0
    boards.forEach { board ->
        val seats = board.entries().associate { (entry, at) -> at to entry }
        val last = board.cells.indexOfLast { it != null }
        if (last < 0 && !keep) return@forEach
        for (cell in 0..maxOf(last, 0)) {
            val entry = seats[cell]
            if (entry != null) out.add(entry) else if (board.cells[cell] == null) out.add(Entry.Gap("gap:$page.$cell"))
        }
        if (maxOf(last, 0) < CELLS - 1) out.add(Entry.Break("break:$page"))
        page++
    }
    if (out.lastOrNull() is Entry.Break) out.removeAt(out.lastIndex)
    return out
}

/** The same pages with nothing left empty between the icons, as iOS had it before it let them lie anywhere. */
private fun closedUp(boards: List<Board>): List<Entry> {
    val out = ArrayList<Entry>()
    var page = 0
    boards.forEach { board ->
        var order = board.entries().map { it.first }
        if (order.isEmpty()) return@forEach
        // Moving up changes what comes first, so it is done until nothing moves any more.
        for (turn in 0 until 8) {
            val packed = packHome(order)
            if (packed.size > 1) break
            val next = Board(packed[0]).entries().map { it.first }
            if (next == order) break
            order = next
        }
        // Large widgets may not fit in another order. Such a page stays as it is.
        val whole = packHome(order).size == 1
        if (whole) out.addAll(order) else out.addAll(written(listOf(board), keep = false))
        val last = if (whole) order.sumOf { it.across * it.down } < CELLS else board.cells[CELLS - 1] == null
        if (last) out.add(Entry.Break("break:$page"))
        page++
    }
    if (out.lastOrNull() is Entry.Break) out.removeAt(out.lastIndex)
    return out
}

/** Seats one icon at [cell]. The icons there move up into the nearest free cell, and past the end of a full page onto the next. */
private fun insert(boards: ArrayList<Board>, page: Int, cell: Int, entry: Entry) {
    while (boards.size <= page) boards.add(Board())
    val board = boards[page]
    if (board.cells[cell] == null) return board.put(entry, cell)
    val lane = board.lane()
    val open = lane.filter { board.cells[it] == null }
    // Nothing can step aside for an icon dropped on a widget, so it goes beside it.
    if (cell !in lane) {
        val beside = open.minByOrNull { apart(it, cell) }
        if (beside != null) board.put(entry, beside) else insert(boards, page + 1, 0, entry)
        return
    }
    val at = lane.indexOf(cell)
    val after = open.filter { it > cell }.minOrNull()?.let { lane.indexOf(it) }
    val before = open.filter { it < cell }.maxOrNull()?.let { lane.indexOf(it) }
    var pushed: Entry? = null
    val forward = after != null && (before == null || after - at <= at - before)
    val to = if (forward) after!! else before ?: lane.lastIndex
    if (after == null && before == null) pushed = board.cells[lane.last()]?.also { board.take(it) }
    val path = if (to >= at) (to downTo at + 1).map { it to it - 1 } else (to until at).map { it to it + 1 }
    path.forEach { (into, from) ->
        val moving = board.cells[lane[from]] ?: return@forEach
        board.take(moving)
        board.put(moving, lane[into])
    }
    board.put(entry, cell)
    pushed?.let { insert(boards, page + 1, 0, it) }
}

/** The nearest free cells for [entry] on [page], or on the first page after it that has room. */
private fun seatNear(boards: ArrayList<Board>, page: Int, near: Int, entry: Entry) {
    var number = page
    while (true) {
        while (boards.size <= number) boards.add(Board())
        val board = boards[number]
        val at = (0 until CELLS).filter { board.isFree(entry, it) }.minByOrNull { apart(it, if (number == page) near else 0) }
        if (at != null) return board.put(entry, at)
        number++
    }
}

/**
 * Puts [entry] with its top left corner at column [x] and row [y] of [page], and leaves the cells it came from empty. An icon
 * squeezes in between others; a widget sends whatever lies under it to the nearest free cells.
 */
fun placeAt(home: List<Entry>, entry: Entry, page: Int, x: Int, y: Int): List<Entry> {
    val boards = boardsOf(home)
    boards.forEach { it.take(entry) }
    while (boards.size <= page) boards.add(Board())
    val column = x.coerceIn(0, GRID_COLUMNS - entry.across)
    val cell = y.coerceIn(0, GRID_ROWS - entry.down) * GRID_COLUMNS + column
    if (entry !is Entry.Widget) insert(boards, page, cell, entry) else {
        val board = boards[page]
        val aside = board.under(entry, cell).map { it to (board.seats[it.id] ?: cell) }
        aside.forEach { board.take(it.first) }
        board.put(entry, cell)
        aside.sortedByDescending { it.first.across * it.first.down }.forEach { (other, was) -> seatNear(boards, page, was, other) }
    }
    return written(boards, keep = true)
}

/** Puts [entry] on [page] where it fits without moving anything, starting from the top, or on the first later page that has room. */
fun placeOn(home: List<Entry>, entry: Entry, page: Int, near: Int = 0): List<Entry> {
    val boards = boardsOf(home)
    boards.forEach { it.take(entry) }
    seatNear(boards, page, near, entry)
    return written(boards, keep = false)
}

/**
 * The sizes to offer, in cells: the widget's own first, then iOS's small, medium, large and the whole page where they fit
 * between its limits. A limit of 0 means the app set none.
 */
fun widgetSizes(own: Pair<Int, Int>, least: Pair<Int, Int>, most: Pair<Int, Int>, wide: Boolean, tall: Boolean): List<Pair<Int, Int>> {
    val start = own.first.coerceIn(1, GRID_COLUMNS) to own.second.coerceIn(1, GRID_ROWS)
    val others = listOf(2 to 2, 4 to 2, 4 to 4, 4 to 6).filter { (w, h) ->
        (w == start.first || (wide && w >= least.first && (most.first == 0 || w <= most.first))) &&
            (h == start.second || (tall && h >= least.second && (most.second == 0 || h <= most.second)))
    }
    return (listOf(start) + others).distinct()
}

fun sizeName(size: Pair<Int, Int>): String = when (size) {
    2 to 2 -> "Small"
    4 to 2 -> "Medium"
    4 to 4 -> "Large"
    4 to 6 -> "Full Screen"
    else -> "${size.first} × ${size.second}"
}

/** What Today View shows until it is edited. */
internal val firstToday = listOf(OwnWidget.Apps to (4 to 2), OwnWidget.Weather to (4 to 2), OwnWidget.Calendar to (2 to 2), OwnWidget.Battery to (2 to 2), OwnWidget.Music to (4 to 2))
    .map { (kind, size) -> Entry.Widget("today:" + kind.name.lowercase(), 0, kind.key, kind.title, size.first, size.second) }

/**
 * Seats widgets one after the other in a column that is as wide as the Home Screen and as long as it has to be. A small one stands beside the small one
 * before it, and everything keeps the order it was given.
 */
fun packToday(widgets: List<Entry.Widget>): List<Spot> {
    val out = ArrayList<Spot>()
    // How far down each column is filled.
    val foot = IntArray(GRID_COLUMNS)
    var line = 0
    widgets.forEach { widget ->
        val w = widget.w.coerceIn(1, GRID_COLUMNS)
        val h = widget.h.coerceIn(1, GRID_ROWS)
        fun top(x: Int) = (x until x + w).maxOf { foot[it] }.coerceAtLeast(line)
        val x = (0..GRID_COLUMNS - w).minByOrNull { top(it) * GRID_COLUMNS + it } ?: 0
        val y = top(x)
        // Nothing goes back up past what came before it.
        line = y
        for (column in x until x + w) foot[column] = y + h
        out.add(Spot(widget, 0, x, y))
    }
    return out
}

/**
 * [away] are apps taken off the Home Screen, which stay in the App Library. [shelf] holds the pages that are hidden, and [today] the widgets left of the
 * first page.
 */
data class HomeLayout(
    val home: List<Entry>, val dock: List<Entry>, val away: Set<String> = emptySet(), val shelf: List<List<Entry>> = emptyList(),
    val today: List<Entry.Widget> = firstToday
) {

    fun find(id: String): Entry? = (home + dock).firstOrNull { it.id == id }

    /** [home] without the entry [id], its cells left empty. */
    private fun hole(id: String): List<Entry> {
        if (home.none { it.id == id }) return home
        val boards = boardsOf(home)
        boards.forEach { board -> board.entries().firstOrNull { it.first.id == id }?.let { board.take(it.first) } }
        return written(boards, keep = true)
    }

    fun without(id: String): HomeLayout = copy(home = hole(id), dock = dock.filter { it.id != id })

    /**
     * Lays the apps that were carried along with [first] beside it, which has its place already: into its folder, next to it in the Dock while there is
     * room, or into the cells after it.
     */
    fun follow(first: String, others: List<Entry.App>): HomeLayout {
        if (others.isEmpty()) return this
        fun into(list: List<Entry>) = list.map { if (it is Entry.Folder && first in it.keys) it.copy(keys = (it.keys + others.map { one -> one.key }).distinct()) else it }
        if ((home + dock).any { it is Entry.Folder && first in it.keys }) return copy(home = into(home), dock = into(dock))
        var next = this
        var last = first
        others.forEach { one ->
            val slot = next.dock.indexOfFirst { it.id == last }
            val seat = packHome(next.home).flatten().firstOrNull { it.entry.id == last }
            next = when {
                slot >= 0 && next.dock.size < DOCK_SIZE -> next.copy(dock = next.dock.toMutableList().also { it.add(slot + 1, one) })
                seat != null -> {
                    val cell = seat.y * GRID_COLUMNS + seat.x + 1
                    val page = seat.page + cell / CELLS
                    next.copy(home = placeAt(next.home, one, page, cell % GRID_COLUMNS, cell % CELLS / GRID_COLUMNS))
                }
                else -> next.copy(home = placeOn(next.home, one, 0))
            }
            last = one.id
        }
        return next
    }

    /** Changes the widgets of Today View. */
    fun today(change: (List<Entry.Widget>) -> List<Entry.Widget>): HomeLayout = copy(today = change(today))

    /** Puts an entry, wherever it is now, at a cell of a page. */
    fun place(id: String, page: Int, x: Int, y: Int): HomeLayout {
        val entry = find(id) ?: return this
        return copy(home = placeAt(home, entry, page, x, y), dock = dock.filter { it.id != id })
    }

    /** Swaps an entry for another of its kind, such as a widget for the same widget in another size, in the same place. */
    fun change(id: String, next: Entry): HomeLayout {
        val seat = packHome(home).flatten().firstOrNull { it.entry.id == id } ?: return this
        return copy(home = placeAt(hole(id), next, seat.page, seat.x, seat.y))
    }

    /** Moves an entry to [index] in the dock. What a full dock has no room for goes to the place the entry came from. */
    fun toDock(id: String, index: Int): HomeLayout {
        val entry = find(id) ?: return this
        if (entry is Entry.Widget) return this
        val next = dock.filter { it.id != id }.toMutableList()
        if (next.size < DOCK_SIZE) {
            next.add(index.coerceIn(0, next.size), entry)
            return copy(home = hole(id), dock = next)
        }
        val out = next.set(index.coerceIn(0, DOCK_SIZE - 1), entry)
        return copy(home = home.map { if (it.id == id) out else it }, dock = next)
    }

    /** Forgets empty pages and empty ends. With [free] every gap between things stays; without it the icons close up. */
    fun tidy(free: Boolean = true): HomeLayout {
        val boards = boardsOf(home)
        val next = if (free) written(boards, keep = false) else closedUp(boards)
        return if (next == home) this else copy(home = next)
    }

    /**
     * The weather and a clock at the head of the first page, as a new iPhone has them. Those that are there already move up, and everything else follows in its
     * order. Cells left empty on that page are used up first, so that as little as possible has to leave it.
     */
    fun widgetsOnTop(city: String): HomeLayout {
        fun own(kind: OwnWidget) = home.firstOrNull { it is Entry.Widget && it.key == kind.key } as Entry.Widget?
        val weather = (own(OwnWidget.Weather) ?: OwnWidget.Weather.entry(4 to 2, city)).copy(w = 4, h = 2)
        val clock = (own(OwnWidget.Clock) ?: OwnWidget.Clock.entry(2 to 2)).copy(w = 2, h = 2)
        val first = home.indexOfFirst { it is Entry.Break }.let { if (it < 0) home.size else it }
        val rest = home.filterIndexed { at, entry -> entry.id != weather.id && entry.id != clock.id && !(entry is Entry.Gap && at < first) }
        return copy(home = listOf(weather, clock) + rest)
    }

    /** The pages as they lie, for the page editor. */
    fun pages(): List<List<Spot>> = boardsOf(home).mapIndexed { page, board ->
        board.entries().map { (entry, at) -> Spot(entry, page, at % GRID_COLUMNS, at / GRID_COLUMNS) }
    }.filter { it.isNotEmpty() }

    /** Puts the pages into the order of [order], which names each by where it was. */
    fun sorted(order: List<Int>): HomeLayout {
        val boards = boardsOf(home).filter { it.seats.isNotEmpty() }
        if (order.sorted() != boards.indices.toList()) return this
        return copy(home = written(order.map { boards[it] }, keep = false))
    }

    /** Takes a page out of sight with everything on it. The last page in sight stays. */
    fun hide(page: Int): HomeLayout {
        val boards = boardsOf(home).filter { it.seats.isNotEmpty() }
        if (boards.size < 2 || page !in boards.indices) return this
        return copy(
            home = written(boards.filterIndexed { index, _ -> index != page }, keep = false), shelf = shelf + listOf(written(listOf(boards[page]), keep = false))
        )
    }

    /** Brings a hidden page back as the last one. */
    fun show(hidden: Int): HomeLayout {
        val page = shelf.getOrNull(hidden) ?: return this
        return copy(home = written(boardsOf(home).filter { it.seats.isNotEmpty() } + boardsOf(page), keep = false), shelf = shelf.filterIndexed { index, _ -> index != hidden })
    }

    /** Takes an app off the Home Screen but keeps it in the App Library. */
    fun takeAway(key: String): HomeLayout {
        val left = without(key)
        fun apply(list: List<Entry>) = list.map { entry ->
            if (entry is Entry.Folder && key in entry.keys) {
                val rest = entry.keys - key
                if (rest.size == 1) Entry.App(rest.first()) else entry.copy(keys = rest)
            } else {
                entry
            }
        }
        return copy(home = apply(left.home), dock = apply(left.dock), away = away + key)
    }

    /** Puts an app from the App Library back at the end of the Home Screen. */
    fun bringBack(key: String): HomeLayout = copy(home = home + Entry.App(key), away = away - key)

    /** Drops an app onto another app (new folder, called [name]) or onto a folder (adds to it). */
    fun merge(dragId: String, targetId: String, name: String = "Folder"): HomeLayout {
        val dragged = find(dragId) as? Entry.App ?: return this
        val target = find(targetId) ?: return this
        if (dragId == targetId) return this
        val merged = when (target) {
            is Entry.App -> Entry.Folder(
                "folder:" + UUID.randomUUID(), name, listOf(target.key, dragged.key)
            )
            is Entry.Folder -> target.copy(keys = target.keys + dragged.key)
            is Entry.Widget, is Entry.Break, is Entry.Gap -> return this
        }
        val left = without(dragId)
        fun apply(list: List<Entry>) = list.map { if (it.id == targetId) merged else it }
        return copy(home = apply(left.home), dock = apply(left.dock))
    }

    fun rename(folderId: String, name: String): HomeLayout {
        fun apply(list: List<Entry>) = list.map {
            if (it is Entry.Folder && it.id == folderId) it.copy(name = name) else it
        }
        return copy(home = apply(home), dock = apply(dock))
    }

    /** Moves an app of a folder to the place [to] in it. */
    fun arrange(folderId: String, key: String, to: Int): HomeLayout {
        fun apply(list: List<Entry>) = list.map {
            if (it is Entry.Folder && it.id == folderId && key in it.keys) it.copy(keys = (it.keys - key).toMutableList().apply { add(to.coerceIn(0, size), key) }) else it
        }
        return copy(home = apply(home), dock = apply(dock))
    }

    /** Takes an app out of a folder and puts it into the nearest free place on Home. As on iOS a folder may hold a single app. Only the last one takes the folder's own place. */
    fun removeFromFolder(folderId: String, key: String): HomeLayout {
        val folder = find(folderId) as? Entry.Folder ?: return this
        if (key !in folder.keys) return this
        val rest = folder.keys - key
        fun apply(list: List<Entry>) = list.map { if (it.id != folderId) it else if (rest.isEmpty()) Entry.App(key) else folder.copy(keys = rest) }
        if (rest.isEmpty()) return copy(home = apply(home), dock = apply(dock))
        val seat = packHome(home).flatten().firstOrNull { it.entry.id == folderId }
        return copy(
            home = placeOn(apply(home), Entry.App(key), seat?.page ?: 0, seat?.let { it.y * GRID_COLUMNS + it.x } ?: 0), dock = apply(dock)
        )
    }

    /**
     * Drops apps that are no longer [installed] and appends new ones. Widgets stay while their app is [present]. New apps that
     * are [shy] stay in the App Library.
     */
    fun reconcile(installed: List<String>, present: List<String> = installed, shy: Set<String> = emptySet()): HomeLayout {
        val available = installed.toSet()
        val here = present.toSet()
        val seen = mutableSetOf<String>()
        fun clean(entry: Entry): Entry? = when (entry) {
            is Entry.Break, is Entry.Gap -> entry
            is Entry.App -> {
                // An app that was still on its way has no screen in its name. Once it is there, it takes the place that was kept for it.
                val key = if (entry.key.endsWith("/") && entry.key !in available) installed.firstOrNull { it.startsWith(entry.key) } ?: entry.key else entry.key
                Entry.App(key).takeIf { key in available && seen.add(key) }
            }
            // Some widgets come from packages with no app to open; their key names no screen.
            is Entry.Widget -> entry.takeIf { it.key in here || it.key.startsWith(OWN_WIDGET) || it.key.substringBefore('#').endsWith("/") }
            is Entry.Folder -> {
                val keys = entry.keys.filter { it in available && seen.add(it) }
                if (keys.isEmpty()) null else entry.copy(keys = keys)
            }
        }
        /** What goes leaves its cells empty, so that nothing else moves. Only where many go at once does the rest close up. */
        fun cleanPages(list: List<Entry>): List<Entry> {
            var gone = 0
            val boards = packHome(list).map { page ->
                Board(page.mapNotNull { spot ->
                    val kept = clean(spot.entry)
                    if (kept == null) gone++
                    kept?.let { spot.copy(entry = it) }
                })
            }
            return if (gone > MANY) closedUp(boards) else written(boards, keep = false)
        }
        val newDock = dock.mapNotNull { clean(it) }
        val newHome = cleanPages(home)
        val newShelf = shelf.map { cleanPages(it) }.filter { page -> page.any { it !is Entry.Gap && it !is Entry.Break } }
        // An app that has gone from the phone is forgotten, so that it is new again if it returns.
        val left = away.filter { it in here && it !in seen }.toSet() + shy.filter { it in here && it !in seen }
        return HomeLayout(newHome + installed.filter { it !in seen && it !in left }.map { Entry.App(it) }, newDock, left, newShelf, today.filter { clean(it) != null })
    }

    fun toJson(): String {
        fun array(list: List<Entry>) = JSONArray().also { out ->
            list.forEach { entry ->
                when (entry) {
                    is Entry.App -> out.put(entry.key)
                    is Entry.Break -> out.put(JSONObject().put("break", entry.id))
                    is Entry.Gap -> out.put(JSONObject().put("gap", entry.id))
                    is Entry.Widget -> out.put(
                        JSONObject()
                            .put("id", entry.id)
                            .put("widget", entry.widgetId)
                            .put("app", entry.key)
                            .put("name", entry.label)
                            .put("w", entry.w)
                            .put("h", entry.h)
                            .put("set", entry.set)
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
        return JSONObject().put("home", array(home)).put("dock", array(dock)).put("away", JSONArray(away.toList()))
            .put("shelf", JSONArray().also { out -> shelf.forEach { out.put(array(it)) } }).put("today", array(today)).toString()
    }

    companion object {
        fun fromJson(text: String): HomeLayout? = runCatching {
            fun list(array: JSONArray): List<Entry> = (0 until array.length()).map { i ->
                val item = array.get(i)
                if (item is JSONObject && item.has("break")) {
                    Entry.Break(item.getString("break"))
                } else if (item is JSONObject && item.has("gap")) {
                    Entry.Gap(item.getString("gap"))
                } else if (item is JSONObject && item.has("widget")) {
                    Entry.Widget(
                        item.getString("id"), item.getInt("widget"), item.getString("app"),
                        item.getString("name"), item.getInt("w"), item.getInt("h"), item.optString("set")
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
            val shelf = root.optJSONArray("shelf")
            HomeLayout(
                list(root.getJSONArray("home")), list(root.getJSONArray("dock")),
                if (away == null) emptySet() else (0 until away.length()).map { away.getString(it) }.toSet(),
                if (shelf == null) emptyList() else (0 until shelf.length()).map { list(shelf.getJSONArray(it)) },
                // Layouts from before 0.24 have none.
                root.optJSONArray("today")?.let { list(it).filterIsInstance<Entry.Widget>() } ?: firstToday
            )
        }.getOrNull()

        /**
         * Reads a saved layout. Up to SKUI 0.19 the two clocks were fixed to the top of page one; [clock] takes their place as
         * a widget like any other, unless they were switched off.
         */
        fun load(text: String, clock: Entry.Widget?): HomeLayout? {
            val saved = fromJson(text) ?: return null
            val old = "\"shelf\"" !in text
            return if (old && clock != null) saved.copy(home = listOf(clock) + saved.home) else saved
        }

        /** First run: the phone's default apps go in the dock, the rest are alphabetical. */
        fun initial(apps: List<InstalledApp>, defaultDock: List<String>): HomeLayout {
            val preferred = defaultDock.mapNotNull { pkg -> apps.firstOrNull { it.packageName == pkg } }
            val dock = (preferred + apps).distinctBy { it.key }.take(DOCK_SIZE)
            val docked = dock.map { it.key }.toSet()
            return HomeLayout(
                home = listOf(OwnWidget.Clock.entry(4 to 2)) + apps.filter { it.key !in docked }.map { Entry.App(it.key) },
                dock = dock.map { Entry.App(it.key) }
            )
        }
    }
}
