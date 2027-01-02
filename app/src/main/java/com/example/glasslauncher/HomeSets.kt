package com.example.glasslauncher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

/**
 * The ready ways to lay out Home. SKUI makes each of them from the apps that are on the phone, once, and from then on it is its owner's: whatever is moved in it stays
 * moved, and is there again the next time. Every other app waits in the App Library.
 */
internal enum class HomeSet(val id: String, val title: String, val words: String) {
    Personal("personal", "Personal", "Everyday apps on two pages"),
    Work("work", "Work", "Calendar, mail, documents and calls"),
    Focus("focus", "Focus", "One calm page, nothing that distracts"),
    Sleep("sleep", "Sleep", "Clock, alarm and music"),
    Travel("travel", "Travel", "Weather, maps, rides and tickets"),
    Fitness("fitness", "Fitness", "Health, training and music"),
    Used("used", "Most Used", "The twenty apps you open most"),
    Before("before", "As It Was", "Your Home Screen before SKUI arranged it");

    companion object {
        fun of(id: String): HomeSet? = entries.firstOrNull { it.id == id }
    }
}

/** Finds the app for a purpose. Each of [ways] is the name of a package, or after a "~" what an app's name on the phone looks like. The first that is there counts. */
internal fun List<InstalledApp>.forWays(ways: List<String>): InstalledApp? = ways.firstNotNullOfOrNull { way ->
    if (way.startsWith('~')) Regex(way.drop(1), RegexOption.IGNORE_CASE).let { look -> firstOrNull { it.user == null && (look.containsMatchIn(it.label) || look.containsMatchIn(it.also)) } }
    else firstOrNull { it.user == null && it.packageName == way }
}

private val purposes: Map<String, List<String>> = mapOf(
    "store" to listOf("com.android.vending"), "settings" to listOf("com.android.settings"), "maps" to listOf("com.google.android.apps.maps", "~^maps$"),
    "weather" to listOf("com.sec.android.daemonapp", "~weather"), "measure" to listOf("~measure|ruler"), "find" to listOf("com.samsung.android.app.find", "com.google.android.apps.adm", "~^find( my| hub)?$"),
    "tips" to listOf("com.samsung.android.app.tips", "~^tips$"), "recorder" to listOf("com.sec.android.app.voicenote", "com.google.android.apps.recorder", "~recorder"),
    "notes" to listOf("com.samsung.android.app.notes", "com.google.android.keep", "~\\bnotes?$"), "mail" to listOf("~^mail$", "com.google.android.gm", "com.samsung.android.email.provider", "com.microsoft.office.outlook"),
    "tv" to listOf("~apple ?tv", "~netflix|hotstar|prime video"), "calculator" to listOf("com.sec.android.app.popupcalculator", "com.google.android.calculator", "~calculator"),
    "youtube" to listOf("~^youtube$", "com.google.android.youtube", "app.revanced.android.youtube"), "hackertube" to listOf("~hacker ?tube"),
    "music" to listOf("com.apple.android.music", "com.spotify.music", "~music"), "files" to listOf("com.sec.android.app.myfiles", "com.google.android.apps.nbu.files", "~files"),
    "google" to listOf("com.google.android.googlequicksearchbox"), "siri" to listOf("~^(siri|bixby)$", "com.samsung.android.bixby.agent"),
    "photos" to listOf("com.sec.android.gallery3d", "com.google.android.apps.photos", "~gallery|photos"),
    "toing" to listOf("~^toing"), "blinkit" to listOf("com.grofers.customerapp", "~blinkit"), "zomato" to listOf("com.application.zomato", "~zomato"),
    "penup" to listOf("com.sec.penup", "~penup"), "care" to listOf("com.samsung.android.lool", "~device care"), "theme" to listOf("~theme ?park"), "pulse" to listOf("~health monitor", "~samsung health"),
    "ola" to listOf("com.olacabs.customer", "~^ola"), "clock" to listOf("com.sec.android.app.clockpackage", "com.google.android.deskclock", "~^clock$"), "nibble" to listOf("~nibble"),
    "gpay" to listOf("com.google.android.apps.nbu.paisa.user", "~^(gpay|google pay)"),
    "contacts" to listOf("com.samsung.android.app.contacts", "com.google.android.contacts", "~^contacts$"), "messages" to listOf("com.google.android.apps.messaging", "com.samsung.android.messaging", "~^messages$"),
    "phone" to listOf("com.samsung.android.dialer", "com.google.android.dialer", "~^phone$"), "camera" to listOf("com.sec.android.app.camera", "com.google.android.GoogleCamera", "~^camera$"),
    "calendar" to listOf("com.samsung.android.calendar", "com.google.android.calendar", "~calendar"), "reminders" to listOf("com.samsung.android.app.reminder", "~reminder|to ?do|tasks"),
    "browser" to listOf("com.android.chrome", "com.sec.android.app.sbrowser", "com.brave.browser", "~chrome|brave|firefox|browser"), "drive" to listOf("com.google.android.apps.docs", "com.microsoft.skydrive", "~drive"),
    "docs" to listOf("com.google.android.apps.docs.editors.docs", "com.microsoft.office.word", "~^docs$|\\bword$"), "sheets" to listOf("com.google.android.apps.docs.editors.sheets", "com.microsoft.office.excel", "~^sheets$|excel"),
    "office" to listOf("com.microsoft.office.officehubrow", "com.google.android.apps.docs.editors.slides", "~office|powerpoint|slides"), "outlook" to listOf("com.microsoft.office.outlook"),
    "teams" to listOf("com.microsoft.teams", "~teams"), "slack" to listOf("com.Slack", "~slack"), "meet" to listOf("com.google.android.apps.tachyon", "com.google.android.apps.meetings", "us.zoom.videomeetings", "~^meet$|zoom"),
    "linkedin" to listOf("com.linkedin.android", "~linkedin"), "whatsapp" to listOf("com.whatsapp.w4b", "com.whatsapp", "~whatsapp"), "ai" to listOf("com.anthropic.claude", "com.openai.chatgpt", "~claude|chatgpt|gemini"),
    "reader" to listOf("com.adobe.reader", "~acrobat|pdf"), "paper" to listOf("~the hindu|times|news"), "book" to listOf("com.amazon.kindle", "~kindle|books?$"), "study" to listOf("~rodha|class|learn|academy"),
    "serene" to listOf("~serene|calm|headspace|sleep"), "health" to listOf("com.sec.android.app.shealth", "~samsung health$|health"), "strava" to listOf("com.strava", "~strava|runkeeper|nike run"),
    "watch" to listOf("com.samsung.android.app.watchmanager", "~wearable|watch"), "uber" to listOf("com.ubercab", "~^uber"), "rapido" to listOf("com.rapido.passenger", "~rapido"),
    "train" to listOf("~irctc|railone|where is my train|railway"), "flight" to listOf("~indigo|air india|makemytrip|flights?"), "stay" to listOf("~agoda|booking|airbnb|goibibo"), "translate" to listOf("com.google.android.apps.translate", "~translate|interpreter")
)

internal object HomeSets {
    /** Which one is on Home, or empty as long as SKUI has arranged nothing. */
    var now by mutableStateOf("")
        private set

    /** Which one is there while no Focus brings one of its own. */
    var always by mutableStateOf("")
        private set

    /** Home has just been arranged for the first time, and its owner has not said yet whether that is to stay. */
    var asks by mutableStateOf(false)
        private set

    /** Goes up with every change of these, for pages that show them. */
    var turn by mutableIntStateOf(0)
        private set

    private val store get() = LauncherState.store

    fun init() {
        now = store.setNow
        always = store.setAlways
        asks = now.isNotEmpty() && store.setAsks
    }

    /** Whether new apps may only ever go to the App Library: nobody wants a game on the page for work. */
    val closed: Boolean get() = now.isNotEmpty() && now != HomeSet.Personal.id && now != HomeSet.Before.id

    /** The widgets of other apps that stand in any of them. Those keep their numbers also while another one is on Home. */
    fun widgetIds(): Set<Int> = HomeSet.entries.filter { it.id != now }.mapNotNull { store.setLayout(it.id) }.flatMap { idsIn(it) }.toSet()

    private fun idsIn(json: String): List<Int> = HomeLayout.fromJson(json)?.let { (it.home + it.shelf.flatten() + it.today).filterIsInstance<Entry.Widget>().map { one -> one.widgetId } }.orEmpty().filter { it != 0 }

    /** The first time: Home as it is now is kept under [HomeSet.Before], and the everyday pages take its place. Does nothing where too few of their apps are there. */
    fun begin(apps: List<InstalledApp>): Boolean {
        if (store.setsBegun || apps.isEmpty()) return false
        store.setsBegun = true
        val before = store.layoutJson
        val first = build(HomeSet.Personal, apps, before?.let { HomeLayout.fromJson(it) })
        if (first.home.count { it is Entry.App } < 6) return false
        before?.let { store.setLayout(HomeSet.Before.id, it) }
        store.layoutJson = first.toJson()
        mark(HomeSet.Personal.id, HomeSet.Personal.id)
        asks = before != null
        store.setAsks = asks
        // What is installed from now on waits in the App Library, too. Settings, Home Screen changes that.
        LauncherState.update(LauncherState.prefs.copy(newAppsHome = false, iosNames = true))
        Focuses.arrange()
        LauncherState.reloadLayout()
        heed()
        return true
    }

    private fun mark(next: String, rest: String) {
        now = next
        always = rest
        store.setNow = next
        store.setAlways = rest
        turn++
    }

    /** Puts [set] on Home, and lets it stay there. */
    fun use(set: HomeSet) {
        answer()
        overruled = Focuses.now?.id
        if (show(set)) mark(set.id, set.id)
    }

    /** The owner has looked at the first arrangement. */
    fun answer() {
        if (!asks) return
        asks = false
        store.setAsks = false
    }

    /** The Focus during which another one was put there by hand. Until it ends it has no say. */
    private var overruled: String? = null

    /** A Focus has come on or gone. */
    fun heed() {
        if (now.isEmpty()) return
        val focus = Focuses.now?.id
        if (focus != overruled) overruled = null
        if (focus != null && focus == overruled) return
        val wanted = Focuses.now?.home?.ifEmpty { null } ?: always
        if (wanted == now) return
        val set = HomeSet.of(wanted) ?: return
        if (show(set)) mark(set.id, always)
    }

    private fun show(set: HomeSet): Boolean {
        if (set.id == now) return true
        val next = store.setLayout(set.id) ?: run {
            // SKUI's apps are only known once Home has been there. Until then the one before stays.
            val apps = LauncherState.everyApp
            if (apps.isEmpty() || set == HomeSet.Before) return false
            build(set, apps, null).toJson()
        }
        store.layoutJson?.let { store.setLayout(now.ifEmpty { HomeSet.Before.id }, it) }
        store.layoutJson = next
        LauncherState.reloadLayout()
        return true
    }

    /** Makes [set] anew from the apps that are there now. */
    fun again(set: HomeSet) {
        if (set == HomeSet.Before) return
        val apps = LauncherState.everyApp.ifEmpty { return }
        val made = build(set, apps, null).toJson()
        if (set.id == now) {
            store.layoutJson = made
            LauncherState.reloadLayout()
        } else store.setLayout(set.id, made)
        turn++
    }

    /** How [set] lies now, or null while it has not been made. */
    fun layoutOf(set: HomeSet): String? = if (set.id == now) store.layoutJson else store.setLayout(set.id)

    /** A backup has been restored. The widgets of other apps in it belong to the phone it was made on, and only [alive] are this one's. */
    fun restored(alive: Set<Int>) {
        fun clean(list: List<Entry>) = list.map { if (it is Entry.Widget && it.widgetId != 0 && it.widgetId !in alive) Entry.Gap("gap:" + it.id) else it }
        HomeSet.entries.forEach { set ->
            val kept = store.setLayout(set.id)?.let { HomeLayout.fromJson(it) } ?: return@forEach
            store.setLayout(set.id, kept.copy(home = clean(kept.home), shelf = kept.shelf.map { clean(it) }, today = kept.today.filter { it.widgetId == 0 || it.widgetId in alive }).toJson())
        }
        init()
    }

    // ---- Making them ----

    /** Lays out [set] from [apps]. What its owner has set for SKUI's widgets is taken over from [old]. */
    fun build(set: HomeSet, apps: List<InstalledApp>, old: HomeLayout?): HomeLayout {
        val from = old ?: store.layoutJson?.let { HomeLayout.fromJson(it) }
        val mine = apps.filter { it.user == null && !it.coming }
        val used = HashSet<String>()
        fun take(what: String): Entry.App? = mine.filter { it.key !in used }.forWays(purposes.getValue(what))?.let {
            used += it.key
            Entry.App(it.key)
        }
        fun some(vararg what: String) = what.mapNotNull { take(it) }
        fun folder(name: String, vararg what: String): List<Entry> = some(*what).let { all ->
            if (all.size < 2) all else listOf(Entry.Folder("folder:" + UUID.randomUUID(), name, all.map { it.key }))
        }
        fun own(kind: OwnWidget, size: Pair<Int, Int>, fallback: String = "") =
            kind.entry(size, (from?.home.orEmpty() + from?.shelf.orEmpty().flatten()).firstOrNull { it is Entry.Widget && it.key == kind.key && it.set.isNotEmpty() }?.let { (it as Entry.Widget).set } ?: fallback)
        /** Up to [most] more that belong there by what they are for. */
        fun alike(most: Int, vararg kinds: String) = mine.filter { it.key !in used && categoryOf(it.packageName, it.label, it.category) in kinds }.sortedBy { it.label.lowercase() }.take(most.coerceAtLeast(0)).map {
            used += it.key
            Entry.App(it.key)
        }
        fun page(widgets: List<Entry.Widget>, icons: List<Entry>): List<Entry> = widgets + icons
        fun apart() = listOf(Entry.Break("break:" + UUID.randomUUID()))
        val city = LauncherState.prefs.siriCity

        // The Dock is the same in all of them, as on an iPhone. The everyday one has its own.
        val kept = if (set == HomeSet.Personal) null else (if (now == HomeSet.Personal.id) store.layoutJson else store.setLayout(HomeSet.Personal.id))?.let { HomeLayout.fromJson(it) }?.dock ?: from?.dock
        val there = mine.map { it.key }.toSet()
        val dock = kept?.filter { it is Entry.App && it.key in there || it is Entry.Folder }?.take(DOCK_SIZE)?.ifEmpty { null } ?: some("contacts", "messages", "phone", "camera")
        dock.forEach { if (it is Entry.App) used += it.key else if (it is Entry.Folder) used += it.keys }

        val home: List<Entry> = when (set) {
            HomeSet.Personal, HomeSet.Before -> page(
                listOf(own(OwnWidget.Weather, 4 to 2, city)),
                some("store", "settings", "maps") + folder("Essentials", "weather", "measure", "find", "tips") + some("recorder", "notes", "mail", "tv", "calculator", "youtube", "hackertube", "music", "files", "google", "siri", "photos")
            ) + apart() + page(
                listOf(
                    own(OwnWidget.Clock, 4 to 2, ClockSet(listOf("America/New_York", "Europe/Brussels")).text()), notesWidget() ?: OwnWidget.Apps.entry(2 to 2), OwnWidget.Photo.entry(2 to 2)
                ),
                some("toing", "blinkit", "zomato") + folder("Device", "penup", "care", "theme", "pulse") + some("ola", "clock", "nibble", "gpay")
            )
            HomeSet.Work -> some(
                "mail", "calendar", "notes", "reminders", "browser", "drive", "docs", "sheets", "teams", "slack", "meet", "linkedin", "whatsapp", "ai", "files", "calculator"
            ).let { page(listOf(OwnWidget.Calendar.entry(4 to 2)), it + alike(16 - it.size, "Productivity & Finance")) }
            HomeSet.Focus -> some("notes", "reminders", "calendar", "clock", "calculator", "files", "music", "book", "paper", "study", "ai", "reader").let { found ->
                page(listOf(OwnWidget.Clock.entry(2 to 2), OwnWidget.Calendar.entry(2 to 2)), (found + alike(8 - found.size, "Education", "Information & Reading")).take(12))
            }
            HomeSet.Sleep -> page(listOf(OwnWidget.Clock.entry(4 to 2, ClockSet(emptyList(), hands = false).text())), some("clock", "music", "serene", "book", "health", "weather", "settings"))
            HomeSet.Travel -> some("maps", "ola", "uber", "rapido", "train", "flight", "stay", "translate", "photos", "gpay", "weather", "zomato", "browser", "notes").let {
                page(listOf(own(OwnWidget.Weather, 4 to 2, city)), it + alike(16 - it.size, "Travel"))
            }
            HomeSet.Fitness -> some("health", "strava", "watch", "music", "clock", "maps", "camera", "weather").let {
                page(listOf(OwnWidget.Music.entry(2 to 2), OwnWidget.Weather.entry(2 to 2, city)), it + alike(8 - it.size, "Health & Fitness"))
            }
            HomeSet.Used -> LauncherState.often(mine.filter { it.key !in used }, 20 - dock.size).let { most ->
                page(listOf(own(OwnWidget.Weather, 2 to 2, city), OwnWidget.Calendar.entry(2 to 2)), most.map { Entry.App(it.key) })
            }
        }
        val seen = (home + dock).flatMap { if (it is Entry.App) listOf(it.key) else if (it is Entry.Folder) it.keys else emptyList() }.toSet()
        return HomeLayout(home, dock, apps.map { it.key }.toSet() - seen, emptyList(), from?.today ?: firstToday)
    }

    /** Samsung Notes has a small widget with its four ways to begin a note. It can only be put there if Android lets SKUI add widgets without asking. */
    private fun notesWidget(): Entry.Widget? = runCatching { Widgets.ready("com.samsung.android.app.notes", Regex("shortcut|quick|create|launch|tool", RegexOption.IGNORE_CASE), 2 to 2) }.getOrNull()
}

/** Settings, Home Screen, Arrangements. */
@Composable
internal fun SetSettings(colors: Palette) {
    HomeSets.turn
    var sure by remember { mutableStateOf<HomeSet?>(null) }
    val shown = HomeSet.entries.filter { it != HomeSet.Before || HomeSets.layoutOf(it) != null }
    val picture = LauncherState.wallpaper
    shown.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            row.forEach { set -> SetTile(colors, set, picture, Modifier.weight(1f)) { HomeSets.use(set) } }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    Spacer(Modifier.height(14.dp))
    Footer(colors, "Tap one to put it on your Home Screen. Move, add and remove things there as you like: each arrangement keeps what you do in it. All other apps are in the App Library.")
    GroupTitle(colors, "By Focus")
    Group(colors) {
        val choices = listOf("") + shown.map { it.id }
        Focuses.all.forEachIndexed { index, focus ->
            if (index > 0) Line(colors)
            StepRow(colors, focus.name, choices.map { HomeSet.of(it)?.title ?: "No Change" }, choices.indexOf(focus.home).coerceAtLeast(0)) { Focuses.put(focus.copy(home = choices[it])) }
        }
    }
    Footer(colors, "While a Focus is on, its arrangement is on the Home Screen. When it ends, the one from before comes back.")
    val made = HomeSet.of(HomeSets.now)?.takeIf { it != HomeSet.Before }
    if (made != null) {
        Group(colors) {
            ActionRow(if (sure == made) "Tap Again to Replace “${made.title}”" else "Arrange “${made.title}” Again", if (sure == made) colors.danger else colors.link) {
                if (sure == made) HomeSets.again(made)
                sure = if (sure == made) null else made
            }
        }
        Footer(colors, "Makes it anew from the apps that are on the phone now. What you moved in it is lost.")
    }
}

@Composable
private fun SetTile(colors: Palette, set: HomeSet, picture: ImageBitmap?, modifier: Modifier, onUse: () -> Unit) {
    val on = HomeSets.now == set.id
    Column(modifier.clickable(onClick = onUse).semantics { contentDescription = set.title + if (on) ", on your Home Screen" else "" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth(0.74f).aspectRatio(0.47f).then(if (on) Modifier.border(3.dp, colors.link, cut(24.dp)) else Modifier).padding(if (on) 5.dp else 2.dp).clip(cut(20.dp)).background(Color(0xFF1B2433))
        ) {
            if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            val saved = HomeSets.layoutOf(set)
            val apps = LauncherState.everyApp
            val plan = remember(saved, apps) { if (saved != null) HomeLayout.fromJson(saved) else if (apps.isEmpty()) null else runCatching { HomeSets.build(set, apps, null) }.getOrNull() }
            HomeIcons(plan)
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(set.title, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (on) Icon(Signs.Check, null, Modifier.padding(start = 4.dp).size(17.dp), colors.link)
        }
        Text(set.words, color = colors.secondary, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.Center, maxLines = 2)
    }
}
