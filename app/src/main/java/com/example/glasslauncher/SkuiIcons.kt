package com.example.glasslauncher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import java.io.InputStream
import java.time.LocalDate
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/**
 * What an icon pack says about its pictures: which of them belongs to which app. Icon packs are apps that hold nothing but icons, made by many people, and
 * nearly all launchers read them in the same way: a file called appfilter has a line for every app, with the name of a picture in the pack.
 */
internal class PackList(private val exact: Map<String, String>, private val days: Map<String, String>) {
    /** For an app whose maker has renamed its first screen since the pack was made. */
    private val byApp: Map<String, String> = HashMap<String, String>().apply { exact.forEach { (key, picture) -> putIfAbsent(key.substringBefore('/'), picture) } }
    private val daysByApp: Map<String, String> = HashMap<String, String>().apply { days.forEach { (key, picture) -> putIfAbsent(key.substringBefore('/'), picture) } }

    val size: Int get() = exact.size

    /** The pictures to try for the app called [name], with its first screen where that is known. A calendar has one for each [day] of the month. */
    fun picturesFor(name: String, screen: String?, day: Int): List<String> {
        val key = "$name/$screen"
        return listOfNotNull((days[key] ?: daysByApp[name])?.let { it + day }, exact[key], byApp[name]).distinct()
    }

    companion object {
        /** A pack that lists more than this is read no further. The largest have about twenty thousand. */
        private const val MOST = 60_000

        /** "ComponentInfo{app/screen}" as "app/screen", with the screen's name written out. */
        fun keyOf(component: String): String? {
            val inside = component.substringAfter('{', "").substringBefore('}').trim()
            val name = inside.substringBefore('/')
            val screen = inside.substringAfter('/', "")
            if (name.isEmpty() || screen.isEmpty()) return null
            return name + "/" + if (screen.startsWith('.')) name + screen else screen
        }

        fun read(from: XmlPullParser): PackList {
            val exact = HashMap<String, String>()
            val days = HashMap<String, String>()
            var event = from.eventType
            while (event != XmlPullParser.END_DOCUMENT && exact.size < MOST) {
                if (event == XmlPullParser.START_TAG && (from.name == "item" || from.name == "calendar")) {
                    val key = from.getAttributeValue(null, "component")?.let(::keyOf)
                    val picture = from.getAttributeValue(null, if (from.name == "item") "drawable" else "prefix")
                    // Only what can be the name of a picture.
                    if (key != null && picture != null && picture.length < 200 && picture.all { it.isLetterOrDigit() || it == '_' }) {
                        (if (from.name == "item") exact else days).putIfAbsent(key, picture)
                    }
                }
                event = from.next()
            }
            return PackList(exact, days)
        }
    }
}

/** An icon pack that is in use. */
internal class IconPack(private val name: String, private val from: Resources, private val list: PackList) {
    fun icon(app: String, screen: String?): Drawable? = list.picturesFor(app, screen, LocalDate.now().dayOfMonth).firstNotNullOfOrNull { picture ->
        val id = from.getIdentifier(picture, "drawable", name)
        if (id == 0) null else runCatching { from.getDrawable(id, null) }.getOrNull()
    }
}

/** The icon packs on this phone. SKUI brings no icons for other apps itself: each app shows its own, or the one its owner's pack has for it. */
internal object IconPacks {
    /** What packs say they are to the launchers that began with this. */
    private val signs = listOf(
        "com.novalauncher.THEME", "org.adw.launcher.THEMES", "org.adw.ActivityStarter.THEMES", "com.anddoes.launcher.THEME", "com.gau.go.launcherex.theme", "com.teslacoilsw.launcher.THEME"
    )

    /** Every pack by the name of its app, and what it calls itself. */
    fun all(context: Context): List<Pair<String, String>> {
        val manager = context.packageManager
        return signs.flatMap { sign -> runCatching { manager.queryIntentActivities(Intent(sign), 0) }.getOrDefault(emptyList()) }
            .map { it.activityInfo.packageName }.distinct()
            .mapNotNull { name -> runCatching { name to manager.getApplicationLabel(manager.getApplicationInfo(name, 0)).toString() }.getOrNull() }
            .sortedBy { it.second.lowercase() }
    }

    private var kept: Pair<String, IconPack?>? = null

    /** The pack its owner has chosen, or null when there is none or it has gone. The first call reads it, so not on the main thread. */
    @Synchronized
    fun now(context: Context): IconPack? {
        val name = LauncherState.prefs.iconPack
        if (name.isEmpty()) return null
        val manager = context.packageManager
        // An update of the pack is read anew.
        val key = name + runCatching { manager.getPackageInfo(name, 0).lastUpdateTime }.getOrDefault(0L)
        kept?.let { if (it.first == key) return it.second }
        return runCatching { open(manager, name) }.getOrNull().also { kept = key to it }
    }

    private fun open(manager: PackageManager, name: String): IconPack? {
        val from = manager.getResourcesForApplication(name)
        val id = from.getIdentifier("appfilter", "xml", name)
        val list = if (id != 0) from.getXml(id).use { PackList.read(it) } else from.assets.open("appfilter.xml").use { PackList.read(parser(it)) }
        return if (list.size == 0) null else IconPack(name, from, list)
    }

    private fun parser(from: InputStream): XmlPullParser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(from, null) }
}

/** The icon of the app called [name]: the one its owner's icon pack has for it, or its own. */
internal fun Context.iconsOf(name: String, screen: String?, uniform: Boolean, style: Int, own: () -> Drawable): IconArt {
    val chosen = runCatching { IconPacks.now(this)?.icon(name, screen) }.getOrNull()
    return chosen?.let { runCatching { it.toIcons(uniform, style, drawn = true) }.getOrNull() } ?: own().toIcons(uniform, style)
}
