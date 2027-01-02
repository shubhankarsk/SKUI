package com.example.glasslauncher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

const val ICON_STYLE_DEFAULT = 0
const val ICON_STYLE_DARK = 1
const val ICON_STYLE_TINTED = 2
const val ICON_STYLE_CLEAR = 3

/** Raised when the glass is redesigned, so old saved slider values do not carry over to it. */
private const val GLASS_VERSION = 3

/** What a backup leaves out, because it says something about this phone alone. */
private val ownToThisPhone = setOf(
    "wallpaper_path", "matched_wallpaper", "aims_at_icons", "started_at", "recent_apps", "opened_often",
    // What protects the phone is never changed by a file. Whoever made the file may not be its owner.
    "guards", "guard_strict", "lock_previews", "lock_player", "lock_events", "lock_controls", "siri_locked", "lock_screen", "order_pages", "app_bar", "panel_buttons", "hey_siri", "siri_engine", "siri_voice"
)

private fun String.ownToThisPhone() = this in ownToThisPhone || startsWith("way_")

data class LauncherPreferencesState(
    val darkGlassTint: Boolean = true,
    val showAppLabels: Boolean = true,
    val glassTint: Float = 0.06f,
    val glassBlur: Int = 2,
    val refraction: Float = 0.75f,
    val motionLight: Boolean = true,
    val glassTipDismissed: Boolean = false,
    val wallpaperDim: Float = 0.08f,
    val iconSize: Int = 60,
    val uniformIcons: Boolean = true,
    /** Groblin, its colour, and how the icons were before it: see [Circuit]. */
    val circuit: Boolean = false,
    val circuitHue: Int = 0,
    val circuitBefore: String = "",
    /** A few of the phone's own apps go by the names they have on an iPhone: see [iosName]. */
    val iosNames: Boolean = false,
    /** The app that holds the icon pack in use, or empty for the apps' own icons. */
    val iconPack: String = "",
    val iconStyle: Int = ICON_STYLE_DEFAULT,
    val iconTint: Int = 0xFF64D2FF.toInt(),
    val showDockGlass: Boolean = true,
    val libraryInDock: Boolean = false,
    /** Cards that fly out of the Dock, as on iPad, when the App Library is swiped to. Off, it is a page, as on iPhone. */
    val libraryFlight: Boolean = false,
    val showClock: Boolean = true,
    val clockZoneA: String = "America/New_York",
    val clockZoneB: String = "Europe/Brussels",
    val showIsland: Boolean = true,
    val iosStatusBar: Boolean = true,
    val unlockAnimation: Boolean = true,
    val animationSpeed: Float = 1f,
    val lockScreen: Boolean = true,
    val lockPreviews: Boolean = false,
    val badges: Boolean = false,
    /** Work apps, second copies and repeats on the Home pages too, not only in the App Library. */
    val showCopies: Boolean = false,
    val siriButton: Boolean = false,
    /** Says its answers aloud when it was spoken to. */
    val siriSpeaks: Boolean = true,
    /** Keeps quiet while the phone is on silent or vibrate, as iOS does after its button is pressed. */
    val siriHush: Boolean = true,
    /** A pull down that starts on the island opens Search or Ask. */
    val siriPull: Boolean = true,
    /** Writes down what Siri hears, and what was asked on the card. iOS leaves this off. */
    val siriCaptions: Boolean = false,
    /** Eight suggested apps under Search or Ask instead of four. */
    val searchMore: Boolean = false,
    /** Whether Siri may use the internet for weather, exchange rates and general knowledge. */
    val siriWeb: Boolean = true,
    /** Where the weather is asked about when no place is named. */
    val siriCity: String = "",
    /** The city for the weather is where the phone is. Off until its owner switches it on and Android has asked. */
    val skyHere: Boolean = false,
    /** Who hears and answers what is said to Siri: 0 SKUI, 1 Bixby, out of sight. */
    val siriBrain: Int = 0,
    /** Opens in place of Bixby when Bixby is woken by voice or by its key. */
    val siriTakesOver: Boolean = false,
    /** The speech engine Siri talks with, and which of its voices. Empty means Google's, and its usual American one. */
    val siriEngine: String = "",
    val siriVoice: String = "",
    val siriPace: Float = 1f,
    /** Whether voices that only work over the internet are offered. */
    val siriOnline: Boolean = false,
    /** SKUI listens for "Hey Siri" itself. */
    val heySiri: Boolean = false,
    /** 0 always, 1 while the screen is on or the phone charges, 2 only while it charges, 3 for a moment after the screen lights up or while it charges. */
    val heySiriWhen: Int = 3,
    /** How easily it wakes: 0 seldom by mistake, 1 in between, 2 seldom missed. */
    val heySiriEase: Int = 1,
    /** Whether the phrase works on the locked phone, for what anybody may hear. */
    val siriLocked: Boolean = false,
    /** The assistant app that questions were last passed on to. */
    val siriHelper: String = "",
    val homeTipDismissed: Boolean = false,
    val matchTipDismissed: Boolean = false,
    val behindTipDismissed: Boolean = false,
    /** The lock screen's clock in one small line above the wallpaper. */
    val compactClock: Boolean = false,
    val islandGlass: Boolean = true,
    val islandEverywhere: Boolean = true,
    val edgePanels: Boolean = true,
    /** Notifications come in as SKUI's own banners, over Samsung's. */
    val banners: Boolean = true,
    /** Samsung's panel is shut as soon as it opens, and SKUI's comes instead. */
    val shutSamsung: Boolean = true,
    /** Icons stay where they are put, with gaps between them, as since iOS 18. Off, they close up. */
    val freePlacement: Boolean = true,
    /** Holding an empty spot does not start editing, and nothing can be dragged by accident. */
    val lockLayout: Boolean = false,
    /** New apps get an icon on Home, not only a place in the App Library. */
    val newAppsHome: Boolean = true,
    /** The page of widgets left of the first one. */
    val todayView: Boolean = true,
    /** The Search button over the Dock. Without it the page dots stay there. */
    val searchPill: Boolean = true,
    /** Badges in the App Library as well as on Home. */
    val libraryBadges: Boolean = false,
    /** What a pull down on Home opens: 0 for Search or Ask, 1 for Notification Center, 2 for nothing. */
    val homePull: Int = 0,
    /** What two taps on an empty spot do: 0 for nothing, 1 for locking the phone, 2 for Siri. */
    val doubleTap: Int = 0,
    /** Apps that show nowhere in SKUI but in its Settings. */
    val hiddenApps: Set<String> = emptySet(),
    /** What happens as an app for money opens, see [Banks], and which apps its owner counts among them, or does not. */
    val bankMode: Int = Banks.OFF,
    val bankApps: Set<String> = emptySet(),
    val bankNot: Set<String> = emptySet(),
    /** The wallpaper out of focus behind the icons, as iOS offers for its Home Screen. */
    val wallpaperBlur: Boolean = false,
    val haptics: Boolean = true,
    /** The volume buttons go to SKUI Panels first in every app. Off until its owner wants that. */
    val volumeKeys: Boolean = false,
    /** Jarvis, off until the owner switches him on; what he may speak about, one bit for each; whether up to three times a day instead of once; and how early he warns. */
    val jarvis: Boolean = false,
    val jarvisTopics: Int = 3,
    val jarvisMost: Int = 0,
    val jarvisEarly: Boolean = true,
    /** SKUI's own sounds as the phone locks, charges, or knows a finger. */
    val sounds: Boolean = true,
    /** Its owner says that Samsung's are off, on a phone that does not tell. */
    val soundsAlone: Boolean = false,
    /** An app that is left while it plays or counts goes into the island, not into its icon. */
    val islandTakesApps: Boolean = true,
    /** An app's own activity is left out of the island while that app is on the screen, as on an iPhone. */
    val islandYields: Boolean = true,
    /** The kinds of activity the island leaves out, one bit for each [LiveKind]. */
    val islandHides: Int = 0,
    /** The pages of apps that bring orders may be looked at while they are open, for those that send no notification: see [OrderPage]. */
    val orderPages: Boolean = false,
    /** The announcements it leaves out: 1 for the battery, 2 for headphones, 4 for Focus, 8 for the ring switch. */
    val islandQuiet: Int = 0,
    /** Earbuds that connect are shown on a card at the foot of the screen, turning in the air. */
    val budsCard: Boolean = true,
    /** The card shows the owner's photo of their earbuds, rather than SKUI's drawing. */
    /** What stands on the card of the earbuds: [ART_FILM], [ART_MODEL] or [ART_PHOTO]. */
    val budsArt: Int = ART_FILM,
    /** A tap unfolds the island and holding it goes to the app, the other way round from iOS. */
    val islandTapOpens: Boolean = false,
    /** How long an open island stays open when it is left alone. */
    val islandSeconds: Int = 8,
    val batteryPercent: Boolean = true,
    /** Every notification by itself instead of one stack for each app. */
    val noticeList: Boolean = false,
    /** The lock screen only says how many there are, until it is asked for them. */
    val noticeCount: Boolean = false,
    val recordMic: Boolean = false,
    /** Records at the full resolution of the screen instead of 1080 lines. */
    val recordFull: Boolean = false,
    val recordCountdown: Boolean = true,
    /** Lets the second accessibility service, when it is on, press the buttons of Samsung's own panel. */
    val panelButtons: Boolean = true,
    val panelsTipDismissed: Boolean = false,
    /** SKUI's status bar over other apps: 0 for Samsung's own, 1 on black, 2 in the colours of the app. */
    val appBar: Int = 0,
    val barTipDismissed: Boolean = false,
    /** What needs its owner's fingerprint, one bit for each [Area]. */
    val guards: Int = firstGuards,
    /** Only a fingerprint counts, and not the PIN. */
    val guardStrict: Boolean = false,
    /** What the locked phone still shows and does: music, the names of events, and the buttons in the corners. */
    val lockPlayer: Boolean = true,
    val lockEvents: Boolean = true,
    val lockControls: Boolean = true
)

class LauncherPrefsStore(context: Context) {
    private val prefs = context.notes("skui_launcher_prefs")

    fun load(): LauncherPreferencesState {
        val d = LauncherPreferencesState()
        val glassSaved = prefs.getInt("glass_version", 1) == GLASS_VERSION
        return LauncherPreferencesState(
            darkGlassTint = prefs.getBoolean("dark_glass_tint", d.darkGlassTint),
            showAppLabels = prefs.getBoolean("show_app_labels", d.showAppLabels),
            glassTint = if (glassSaved) prefs.getFloat("glass_tint", d.glassTint) else d.glassTint,
            glassBlur = if (glassSaved) prefs.getInt("glass_blur", d.glassBlur) else d.glassBlur,
            refraction = if (glassSaved) prefs.getFloat("refraction", d.refraction) else d.refraction,
            motionLight = prefs.getBoolean("motion_light", d.motionLight),
            glassTipDismissed = prefs.getBoolean("glass_tip_dismissed", d.glassTipDismissed),
            wallpaperDim = prefs.getFloat("wallpaper_dim", d.wallpaperDim),
            iconSize = prefs.getInt("icon_size", d.iconSize),
            uniformIcons = prefs.getBoolean("uniform_icons", d.uniformIcons),
            iconPack = prefs.getString("icon_pack", d.iconPack) ?: d.iconPack,
            iosNames = prefs.getBoolean("ios_names", d.iosNames),
            circuit = prefs.getBoolean("circuit", d.circuit),
            circuitHue = prefs.getInt("circuit_hue", d.circuitHue),
            circuitBefore = prefs.getString("circuit_before", null) ?: d.circuitBefore,
            iconStyle = prefs.getInt("icon_style", d.iconStyle),
            iconTint = prefs.getInt("icon_tint", d.iconTint),
            showDockGlass = prefs.getBoolean("dock_glass", d.showDockGlass),
            libraryInDock = prefs.getBoolean("dock_library", d.libraryInDock),
            libraryFlight = prefs.getBoolean("library_flight", d.libraryFlight),
            showClock = prefs.getBoolean("show_clock", d.showClock),
            clockZoneA = prefs.getString("clock_a", null) ?: d.clockZoneA,
            clockZoneB = prefs.getString("clock_b", null) ?: d.clockZoneB,
            showIsland = prefs.getBoolean("show_island", d.showIsland),
            iosStatusBar = prefs.getBoolean("ios_status_bar", d.iosStatusBar),
            unlockAnimation = prefs.getBoolean("unlock_animation", d.unlockAnimation),
            animationSpeed = pace(d.animationSpeed),
            lockScreen = prefs.getBoolean("lock_screen", d.lockScreen),
            lockPreviews = prefs.getBoolean("lock_previews", d.lockPreviews),
            // Under new names, so that both start out the iOS way after this update.
            badges = prefs.getBoolean("icon_badges", d.badges),
            showCopies = prefs.getBoolean("show_copies", d.showCopies),
            siriButton = prefs.getBoolean("siri_orb", d.siriButton),
            siriSpeaks = prefs.getBoolean("siri_speaks", d.siriSpeaks),
            siriHush = prefs.getBoolean("siri_hush", d.siriHush),
            siriPull = prefs.getBoolean("siri_pull", d.siriPull),
            siriCaptions = prefs.getBoolean("siri_captions", d.siriCaptions),
            searchMore = prefs.getBoolean("search_more", d.searchMore),
            siriWeb = prefs.getBoolean("siri_web", d.siriWeb),
            siriCity = prefs.getString("siri_city", null) ?: d.siriCity,
            skyHere = prefs.getBoolean("sky_here", d.skyHere),
            siriBrain = prefs.getInt("siri_brain", d.siriBrain),
            siriTakesOver = prefs.getBoolean("siri_takes_over", d.siriTakesOver),
            siriEngine = prefs.getString("siri_engine", null) ?: d.siriEngine,
            siriVoice = prefs.getString("siri_voice", null) ?: d.siriVoice,
            siriPace = prefs.getFloat("siri_pace", d.siriPace),
            siriOnline = prefs.getBoolean("siri_online", d.siriOnline),
            heySiri = prefs.getBoolean("hey_siri", d.heySiri),
            // The microphone used to stay open for as long as the screen was on. Who never chose that is spared it.
            heySiriWhen = prefs.getInt("hey_siri_when", d.heySiriWhen).let { if (it == 1 && prefs.getInt("hey_siri_rest", 0) < 1) 3 else it },
            heySiriEase = prefs.getInt("hey_siri_ease", d.heySiriEase),
            siriLocked = prefs.getBoolean("siri_locked", d.siriLocked),
            siriHelper = prefs.getString("siri_helper", null) ?: d.siriHelper,
            homeTipDismissed = prefs.getBoolean("home_tip_dismissed", d.homeTipDismissed),
            matchTipDismissed = prefs.getBoolean("match_tip_dismissed", d.matchTipDismissed),
            behindTipDismissed = prefs.getBoolean("behind_tip_dismissed", d.behindTipDismissed),
            compactClock = prefs.getBoolean("compact_clock", d.compactClock),
            islandGlass = prefs.getBoolean("island_edge", d.islandGlass),
            islandEverywhere = prefs.getBoolean("island_everywhere", d.islandEverywhere),
            edgePanels = prefs.getBoolean("edge_panels", d.edgePanels),
            banners = prefs.getBoolean("banners", d.banners),
            shutSamsung = prefs.getBoolean("shut_samsung", d.shutSamsung),
            freePlacement = prefs.getBoolean("free_placement", d.freePlacement),
            lockLayout = prefs.getBoolean("lock_layout", d.lockLayout),
            newAppsHome = prefs.getBoolean("new_apps_home", d.newAppsHome),
            todayView = prefs.getBoolean("today_view", d.todayView),
            searchPill = prefs.getBoolean("search_pill", d.searchPill),
            libraryBadges = prefs.getBoolean("library_badges", d.libraryBadges),
            homePull = prefs.getInt("home_pull", d.homePull),
            doubleTap = prefs.getInt("double_tap", d.doubleTap),
            hiddenApps = prefs.getStringSet("hidden_apps", null)?.toSet() ?: d.hiddenApps,
            bankMode = prefs.getInt("bank_mode", d.bankMode).coerceIn(Banks.STAY, Banks.OFF),
            bankApps = prefs.getStringSet("bank_apps", null)?.toSet() ?: d.bankApps,
            bankNot = prefs.getStringSet("bank_not", null)?.toSet() ?: d.bankNot,
            wallpaperBlur = prefs.getBoolean("wallpaper_blur", d.wallpaperBlur),
            haptics = prefs.getBoolean("haptics", d.haptics),
            volumeKeys = prefs.getBoolean("volume_keys", d.volumeKeys),
            jarvis = prefs.getBoolean("jarvis", d.jarvis),
            jarvisTopics = prefs.getInt("jarvis_topics", d.jarvisTopics),
            jarvisMost = prefs.getInt("jarvis_most", d.jarvisMost),
            jarvisEarly = prefs.getBoolean("jarvis_early", d.jarvisEarly),
            sounds = prefs.getBoolean("sounds", d.sounds),
            soundsAlone = prefs.getBoolean("sounds_alone", d.soundsAlone),
            islandTakesApps = prefs.getBoolean("island_takes_apps", d.islandTakesApps),
            islandYields = prefs.getBoolean("island_yields", d.islandYields),
            islandHides = prefs.getInt("island_hides", d.islandHides),
            orderPages = prefs.getBoolean("order_pages", d.orderPages),
            islandQuiet = prefs.getInt("island_quiet", d.islandQuiet),
            budsCard = prefs.getBoolean("buds_card", d.budsCard),
            budsArt = prefs.getInt("buds_art", d.budsArt),
            islandTapOpens = prefs.getBoolean("island_tap_opens", d.islandTapOpens),
            islandSeconds = prefs.getInt("island_seconds", d.islandSeconds),
            batteryPercent = prefs.getBoolean("battery_percent", d.batteryPercent),
            noticeList = prefs.getBoolean("notice_list", d.noticeList),
            noticeCount = prefs.getBoolean("notice_count", d.noticeCount),
            recordMic = prefs.getBoolean("record_mic", d.recordMic),
            recordFull = prefs.getBoolean("record_full", d.recordFull),
            recordCountdown = prefs.getBoolean("record_countdown", d.recordCountdown),
            panelButtons = prefs.getBoolean("panel_buttons", d.panelButtons),
            panelsTipDismissed = prefs.getBoolean("panels_tip_dismissed", d.panelsTipDismissed),
            appBar = prefs.getInt("app_bar", d.appBar),
            barTipDismissed = prefs.getBoolean("bar_tip_dismissed", d.barTipDismissed),
            guards = prefs.getInt("guards", d.guards),
            guardStrict = prefs.getBoolean("guard_strict", d.guardStrict),
            lockPlayer = prefs.getBoolean("lock_player", d.lockPlayer),
            lockEvents = prefs.getBoolean("lock_events", d.lockEvents),
            lockControls = prefs.getBoolean("lock_controls", d.lockControls)
        )
    }

    fun save(state: LauncherPreferencesState) {
        prefs.edit()
            .putBoolean("dark_glass_tint", state.darkGlassTint)
            .putBoolean("show_app_labels", state.showAppLabels)
            .putFloat("glass_tint", state.glassTint)
            .putInt("glass_blur", state.glassBlur)
            .putFloat("refraction", state.refraction)
            .putInt("glass_version", GLASS_VERSION)
            .putBoolean("motion_light", state.motionLight)
            .putBoolean("glass_tip_dismissed", state.glassTipDismissed)
            .putFloat("wallpaper_dim", state.wallpaperDim)
            .putInt("icon_size", state.iconSize)
            .putBoolean("uniform_icons", state.uniformIcons)
            .putString("icon_pack", state.iconPack)
            .putBoolean("ios_names", state.iosNames)
            .putBoolean("circuit", state.circuit)
            .putInt("circuit_hue", state.circuitHue)
            .putString("circuit_before", state.circuitBefore)
            .putInt("icon_style", state.iconStyle)
            .putInt("icon_tint", state.iconTint)
            .putBoolean("dock_glass", state.showDockGlass)
            .putBoolean("dock_library", state.libraryInDock)
            .putBoolean("library_flight", state.libraryFlight)
            .putBoolean("show_clock", state.showClock)
            .putString("clock_a", state.clockZoneA)
            .putString("clock_b", state.clockZoneB)
            .putBoolean("show_island", state.showIsland)
            .putBoolean("ios_status_bar", state.iosStatusBar)
            .putBoolean("unlock_animation", state.unlockAnimation)
            .putFloat("animation_speed", state.animationSpeed)
            .putBoolean("lock_screen", state.lockScreen)
            .putBoolean("lock_previews", state.lockPreviews)
            .putBoolean("icon_badges", state.badges)
            .putBoolean("show_copies", state.showCopies)
            .putBoolean("siri_orb", state.siriButton)
            .putBoolean("siri_speaks", state.siriSpeaks)
            .putBoolean("siri_hush", state.siriHush)
            .putBoolean("siri_pull", state.siriPull)
            .putBoolean("siri_captions", state.siriCaptions)
            .putBoolean("search_more", state.searchMore)
            .putBoolean("siri_web", state.siriWeb)
            .putString("siri_city", state.siriCity)
            .putBoolean("sky_here", state.skyHere)
            .putInt("siri_brain", state.siriBrain)
            .putBoolean("siri_takes_over", state.siriTakesOver)
            .putString("siri_engine", state.siriEngine)
            .putString("siri_voice", state.siriVoice)
            .putFloat("siri_pace", state.siriPace)
            .putBoolean("siri_online", state.siriOnline)
            .putBoolean("hey_siri", state.heySiri)
            .putInt("hey_siri_when", state.heySiriWhen)
            .putInt("hey_siri_rest", 1)
            .putInt("hey_siri_ease", state.heySiriEase)
            .putBoolean("siri_locked", state.siriLocked)
            .putString("siri_helper", state.siriHelper)
            .putBoolean("home_tip_dismissed", state.homeTipDismissed)
            .putBoolean("match_tip_dismissed", state.matchTipDismissed)
            .putBoolean("behind_tip_dismissed", state.behindTipDismissed)
            .putBoolean("compact_clock", state.compactClock)
            .putBoolean("island_edge", state.islandGlass)
            .putBoolean("island_everywhere", state.islandEverywhere)
            .putBoolean("edge_panels", state.edgePanels)
            .putBoolean("banners", state.banners)
            .putBoolean("shut_samsung", state.shutSamsung)
            .putBoolean("free_placement", state.freePlacement)
            .putBoolean("lock_layout", state.lockLayout)
            .putBoolean("new_apps_home", state.newAppsHome)
            .putBoolean("today_view", state.todayView)
            .putBoolean("search_pill", state.searchPill)
            .putBoolean("library_badges", state.libraryBadges)
            .putInt("home_pull", state.homePull)
            .putInt("double_tap", state.doubleTap)
            .putStringSet("hidden_apps", state.hiddenApps)
            .putInt("bank_mode", state.bankMode)
            .putStringSet("bank_apps", state.bankApps)
            .putStringSet("bank_not", state.bankNot)
            .putBoolean("wallpaper_blur", state.wallpaperBlur)
            .putBoolean("haptics", state.haptics)
            .putBoolean("volume_keys", state.volumeKeys)
            .putBoolean("jarvis", state.jarvis)
            .putInt("jarvis_topics", state.jarvisTopics)
            .putInt("jarvis_most", state.jarvisMost)
            .putBoolean("jarvis_early", state.jarvisEarly)
            .putBoolean("sounds", state.sounds)
            .putBoolean("sounds_alone", state.soundsAlone)
            .putBoolean("island_takes_apps", state.islandTakesApps)
            .putBoolean("island_yields", state.islandYields)
            .putInt("island_hides", state.islandHides)
            .putBoolean("order_pages", state.orderPages)
            .putInt("island_quiet", state.islandQuiet)
            .putBoolean("buds_card", state.budsCard)
            .putInt("buds_art", state.budsArt)
            .putBoolean("island_tap_opens", state.islandTapOpens)
            .putInt("island_seconds", state.islandSeconds)
            .putBoolean("battery_percent", state.batteryPercent)
            .putBoolean("notice_list", state.noticeList)
            .putBoolean("notice_count", state.noticeCount)
            .putBoolean("record_mic", state.recordMic)
            .putBoolean("record_full", state.recordFull)
            .putBoolean("record_countdown", state.recordCountdown)
            .putBoolean("panel_buttons", state.panelButtons)
            .putBoolean("panels_tip_dismissed", state.panelsTipDismissed)
            .putInt("app_bar", state.appBar)
            .putBoolean("bar_tip_dismissed", state.barTipDismissed)
            .putInt("guards", state.guards)
            .putBoolean("guard_strict", state.guardStrict)
            .putBoolean("lock_player", state.lockPlayer)
            .putBoolean("lock_events", state.lockEvents)
            .putBoolean("lock_controls", state.lockControls)
            .apply()
    }

    /** When SKUI first ran here, which tells new apps from those that were there before it. */
    val startedAt: Long
        get() {
            val known = prefs.getLong("started_at", 0L)
            if (known > 0L) return known
            return System.currentTimeMillis().also { prefs.edit().putLong("started_at", it).apply() }
        }

    /** What is kept as text of its own beside the settings. */
    private val texts = setOf("layout_v1", "controls_v2", "panel_tiles", "focuses")

    /** Everything that is worth keeping when the phone is reset or changed, as text. */
    fun toBackup(): String {
        val all = JSONObject()
        prefs.all.forEach { (name, value) ->
            if (name.ownToThisPhone()) return@forEach
            when (value) {
                is Set<*> -> all.put(name, JSONObject().put("set", JSONArray(value.toList())))
                is Boolean -> all.put(name, JSONObject().put("yes", value))
                is Int -> all.put(name, JSONObject().put("whole", value))
                is Long -> all.put(name, JSONObject().put("long", value))
                is Float -> all.put(name, JSONObject().put("part", value.toDouble()))
                is String -> all.put(name, JSONObject().put("text", value))
            }
        }
        return JSONObject().put("skui", 1).put("saved", all).toString()
    }

    /** Puts a backup back. Returns false, and changes nothing, when [text] is not one. */
    fun fromBackup(text: String): Boolean {
        val all = runCatching { JSONObject(text).takeIf { it.optInt("skui") == 1 }?.getJSONObject("saved") }.getOrNull() ?: return false
        // Every setting is written once, so that what kind of thing belongs where is known. A file may only fill places that exist, each with its own
        // kind, and anything else in it is left out. Whoever made it may not be this phone's owner.
        save(load())
        val before = prefs.all.toMap()
        fun fits(name: String, value: JSONObject): Boolean = when (before[name]) {
            is Set<*> -> value.has("set")
            is Boolean -> value.has("yes")
            is Int -> value.has("whole")
            is Long -> value.has("long")
            is Float -> value.has("part")
            is String -> value.has("text")
            else -> name in texts && value.has("text")
        }
        val edit = prefs.edit()
        val worked = runCatching {
            all.keys().forEach { name ->
                val value = all.getJSONObject(name)
                if (name.ownToThisPhone() || !fits(name, value)) return@forEach
                when {
                    value.has("set") -> value.getJSONArray("set").let { list -> edit.putStringSet(name, (0 until list.length()).map { list.getString(it) }.toSet()) }
                    value.has("yes") -> edit.putBoolean(name, value.getBoolean("yes"))
                    value.has("whole") -> edit.putInt(name, value.getInt("whole"))
                    value.has("long") -> edit.putLong(name, value.getLong("long"))
                    value.has("part") -> edit.putFloat(name, value.getDouble("part").toFloat())
                    value.has("text") -> edit.putString(name, value.getString("text"))
                }
            }
        }.isSuccess
        if (worked) edit.apply()
        return worked && runCatching { load() }.isSuccess
    }

    /**
     * How fast everything moves. Since 0.25 every spring is as fast as the one measured on iPadOS 27, so what was chosen to
     * make up for the older ones starts out at 1 again, once. After that it is whatever Settings says.
     */
    private fun pace(usual: Float): Float {
        if (prefs.getBoolean("measured_pace", false)) return prefs.getFloat("animation_speed", usual)
        prefs.edit().putBoolean("measured_pace", true).putFloat("animation_speed", usual).apply()
        return usual
    }

    /** The ready layouts of Home, see [HomeSets]: which is there now, which while no Focus has its own, whether its owner was asked, and how each lies. */
    var setNow: String
        get() = prefs.getString("set_now", null).orEmpty()
        set(value) = prefs.edit().putString("set_now", value).apply()
    var setAlways: String
        get() = prefs.getString("set_always", null).orEmpty()
        set(value) = prefs.edit().putString("set_always", value).apply()
    var setsBegun: Boolean
        get() = prefs.getBoolean("sets_begun", false)
        set(value) = prefs.edit().putBoolean("sets_begun", value).apply()
    var setAsks: Boolean
        get() = prefs.getBoolean("set_asks", false)
        set(value) = prefs.edit().putBoolean("set_asks", value).apply()

    fun setLayout(id: String): String? = prefs.getString("layout_set_$id", null)
    fun setLayout(id: String, json: String) = prefs.edit().putString("layout_set_$id", json).apply()

    /** How often each app was opened. */
    var opened: Map<String, Float>
        get() = prefs.getString("opened_often", null).orEmpty().lines().mapNotNull { line -> line.substringAfterLast('\t', "").toFloatOrNull()?.let { line.substringBeforeLast('\t') to it } }.toMap()
        set(value) = prefs.edit().putString("opened_often", value.entries.joinToString("\n") { it.key + "\t" + it.value }).apply()

    var layoutJson: String?
        get() = prefs.getString("layout_v1", null)
        set(value) = prefs.edit().putString("layout_v1", value).apply()

    /** The way that last led to the control [id] in Samsung's panel or around it, or -1. */
    fun wayTo(id: String): Int = prefs.getInt("way_$id", -1)

    fun setWayTo(id: String, way: Int) = prefs.edit().putInt("way_$id", way).apply()

    var controlsJson: String?
        get() = prefs.getString("controls_v2", null)
        set(value) = prefs.edit().putString("controls_v2", value).apply()

    /** What each Focus is called, looks like and lets through. */
    var focusJson: String?
        get() = prefs.getString("focuses", null)
        set(value) = prefs.edit().putString("focuses", value).apply()

    /** What the buttons of Samsung's panel are called, as last read there. */
    var tiles: List<String>
        get() = prefs.getString("panel_tiles", null).orEmpty().split('\n').filter { it.isNotEmpty() }
        set(value) = prefs.edit().putString("panel_tiles", value.joinToString("\n")).apply()

    var recent: List<String>
        get() = prefs.getString("recent_apps", null).orEmpty().split('\n').filter { it.isNotEmpty() }
        set(value) = prefs.edit().putString("recent_apps", value.joinToString("\n")).apply()

    /** Whose window it was, and where, that was sent away the last time earbuds connected. Shown in SKUI Settings, and nowhere else. */
    var sign: String
        get() = prefs.getString("buds_sign", null).orEmpty()
        set(value) = prefs.edit().putString("buds_sign", value).apply()

    /** The phone wallpaper's number just after SKUI set it. Any later change gives it a new number. */
    var matchedWallpaper: Int
        get() = prefs.getInt("matched_wallpaper", -1)
        set(value) = prefs.edit().putInt("matched_wallpaper", value).apply()

    var wallpaperPath: String?
        get() = prefs.getString("wallpaper_path", null)?.takeIf { File(it).exists() }
        set(value) = prefs.edit().putString("wallpaper_path", value).apply()
}

/** Settings and wallpaper shared by the Home Screen and the SKUI Settings app, so edits apply live. */
object LauncherState {
    var prefs by mutableStateOf(LauncherPreferencesState())
        private set
    var wallpaper by mutableStateOf<ImageBitmap?>(null)
        private set

    /** Lightly softened copy of the wallpaper that every glass surface bends. */
    var backdrop by mutableStateOf<Bitmap?>(null)
        private set

    /** Softer than that, for glass with words on it. */
    var soft by mutableStateOf<Bitmap?>(null)
        private set

    /** Heavily blurred copy that fills the screen behind the App Library. */
    var frosted by mutableStateOf<Bitmap?>(null)
        private set

    /** How bright the wallpaper is overall, from 0 to 1, which decides how glass keeps text readable. */
    var light by mutableFloatStateOf(0.35f)
        private set

    /** What Control Center shows, in order. */
    var controls by mutableStateOf(defaultControls)
        private set
    /** Every app, as last loaded by the Home Screen, for the panels that open over other apps. */
    var everyApp by mutableStateOf<List<InstalledApp>>(emptyList())
        internal set

    /** Without those that were hidden, for everything that lists or finds apps. */
    val apps: List<InstalledApp> by derivedStateOf { everyApp.filter { it.key !in prefs.hiddenApps } }

    /** Apps opened from SKUI, latest first, for the suggestions in Search and the App Library. */
    var recent by mutableStateOf<List<String>>(emptyList())
        private set

    /** False while the phone's own wallpaper differs from the SKUI photo, which shows as a flash between them. */
    var phoneMatches by mutableStateOf(true)
        private set

    /** The phone's wallpaper is SKUI's own, with Home on it. */
    var homeBehind by mutableStateOf(false)
        private set
    var layoutResets by mutableIntStateOf(0)
        private set

    /** Set by Settings; the Home Screen plays the unlock animation when it next appears. */
    var replayPending = false

    lateinit var store: LauncherPrefsStore
        private set
    private var clearWallpaper: Bitmap? = null

    /** The wallpaper made small, for whoever wants to read its dots. */
    internal val smallWallpaper: Bitmap? get() = clearWallpaper

    private var blurRequest = 0
    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context

    fun init(context: Context) {
        if (::store.isInitialized) return
        app = context.applicationContext
        store = LauncherPrefsStore(app)
        prefs = store.load()
        controls = store.controlsJson?.let { controlsFromJson(it) } ?: defaultControls
        recent = store.recent
        opened = store.opened
        tiles = store.tiles
        HomeSets.init()
        // Which lock screen is up, and how Home is laid, may depend on the Focus.
        Focuses.init(context)
        LockDesigns.init(context)
        if (store.wallpaperPath != null || prefs.circuit) thread { showWallpaper(store.wallpaperPath) }
        Arrivals.init(context)
        Trace.init(context)
        BudsFilm.init(context)
        Whereabouts.init(context)
    }

    fun update(next: LauncherPreferencesState) {
        val blurChanged = next.glassBlur != prefs.glassBlur
        prefs = next
        store.save(next)
        if (blurChanged) reblur(next.glassBlur)
        if (blurChanged) LockDesigns.reglaze()
    }

    private fun reblur(radius: Int) {
        val source = clearWallpaper ?: return
        val request = ++blurRequest
        thread {
            val glass = blurred(source, radius)
            val words = blurred(source.scaledTo(SOFT_WIDE), softFor(radius))
            val frost = blurred(source.scaledTo(FROST_WIDE), frostFor(radius))
            main.post {
                if (request != blurRequest) return@post
                backdrop = glass
                soft = words
                frosted = frost
            }
        }
    }

    fun updateControls(next: List<ControlSlot>) {
        controls = next
        store.controlsJson = controlsToJson(next)
    }

    /** The buttons found in Samsung's own panel. */
    var tiles by mutableStateOf<List<String>>(emptyList())
        private set

    fun updateTiles(next: List<String>) {
        if (next.isEmpty()) return
        tiles = next
        store.tiles = next
    }

    fun noteLaunch(key: String) {
        Arrivals.opened(key)
        recent = (listOf(key) + recent.filter { it != key }).take(24)
        store.recent = recent
        // What was opened long ago counts less and less, so that a new habit shows within a few weeks.
        val next = HashMap(opened)
        if ((next[key] ?: 0f) > 400f) next.keys.toList().forEach { next[it] = next.getValue(it) * 0.5f }
        next[key] = (next[key] ?: 0f) + 1f
        opened = next.filterValues { it >= 0.5f }
        store.opened = opened
    }

    /** How often each app was opened from SKUI. */
    private var opened: Map<String, Float> = emptyMap()

    /** The [count] of [apps] that are opened most. Those opened lately come next, and then the newest. */
    fun often(apps: List<InstalledApp>, count: Int): List<InstalledApp> =
        (apps.filter { (opened[it.key] ?: 0f) >= 2f }.sortedByDescending { opened[it.key] } + suggested(apps, count)).distinctBy { it.key }.take(count)

    private fun widgetIdsIn(json: String?): Set<Int> =
        json?.let { HomeLayout.fromJson(it) }?.let { (it.home + it.shelf.flatten() + it.today).filterIsInstance<Entry.Widget>().map { one -> one.widgetId } }.orEmpty().filter { it != 0 }.toSet()

    /** What was opened lately, topped up with the newest apps. */
    fun suggested(apps: List<InstalledApp>, count: Int): List<InstalledApp> {
        val byKey = apps.associateBy { it.key }
        return (recent.mapNotNull { byKey[it] } + apps.sortedByDescending { it.installedAt }).distinctBy { it.key }.take(count)
    }

    fun checkPhoneWallpaper(context: Context) {
        val now = runCatching { WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(-1)
        homeBehind = HomeWallpaper.chosen(context)
        phoneMatches = store.wallpaperPath == null || homeBehind || (now > 0 && now == store.matchedWallpaper)
    }

    fun resetLayout() {
        layoutResets++
    }

    /** Goes up when the saved layout was replaced by a backup, and the Home Screen has to read it again. */
    var layoutLoads by mutableIntStateOf(0)
        private set

    /** Has the Home Screen read its layout again, which somebody else has changed. */
    fun reloadLayout() {
        layoutLoads++
    }

    /** How the Home Screen was laid before [widgetsOnTop], for as long as SKUI runs. */
    var layoutBefore by mutableStateOf<String?>(null)
        private set

    /** Lays the first page like that of a new iPhone, or puts back what was there before. */
    fun widgetsOnTop() {
        val before = layoutBefore
        val now = store.layoutJson ?: return
        if (before != null) {
            store.layoutJson = before
            layoutBefore = null
        } else {
            store.layoutJson = HomeLayout.fromJson(now)?.widgetsOnTop(prefs.siriCity)?.toJson() ?: return
            layoutBefore = now
        }
        layoutLoads++
    }

    fun restore(text: String): Boolean {
        val alive = HomeSets.widgetIds() + widgetIdsIn(store.layoutJson)
        if (!store.fromBackup(text)) return false
        HomeSets.restored(alive)
        update(store.load())
        controls = store.controlsJson?.let { controlsFromJson(it) } ?: defaultControls
        tiles = store.tiles
        Focuses.reload()
        layoutLoads++
        return true
    }

    /** One photo for the lock screen that is on and for Home. */
    fun importWallpaper(uri: Uri) {
        thread {
            val name = LockDesigns.takeIn(uri) ?: return@thread
            main.post { LockDesigns.setPhoto(name) }
        }
    }

    /**
     * Shows [file] behind the icons in place of what was there. If the phone itself had the same picture it gets this one too, unless
     * another will soon follow: Android colors the whole phone anew each time.
     */
    fun showOnHome(context: Context, file: File, lasting: Boolean, onShown: () -> Unit) {
        val old = store.wallpaperPath
        val matched = phoneMatches && old != null
        store.wallpaperPath = file.absolutePath
        store.matchedWallpaper = -1
        checkPhoneWallpaper(context)
        thread {
            showWallpaper(file.absolutePath)
            main.post(onShown)
            if (old != null && old != file.absolutePath) File(old).delete()
        }
        if (matched && lasting) applyToPhone(context) { }
    }

    /** Also puts the SKUI photo on the phone, so app and lock transitions match the Home Screen. */
    fun applyToPhone(context: Context, onDone: (Boolean) -> Unit) {
        val app = context.applicationContext
        val path = store.wallpaperPath ?: return onDone(false)
        // That one shows the photo already, and would be replaced by it.
        if (HomeWallpaper.chosen(app)) return onDone(true)
        thread {
            val worked = runCatching {
                val manager = WallpaperManager.getInstance(app)
                File(path).inputStream().use { manager.setStream(it) }
                store.matchedWallpaper = manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
            }.isSuccess
            main.post {
                checkPhoneWallpaper(app)
                onDone(worked)
            }
        }
    }

    fun resetWallpaper() {
        store.wallpaperPath?.let { File(it).delete() }
        store.wallpaperPath = null
        if (prefs.circuit) thread { showWallpaper(null) } else bareWallpaper()
        LockDesigns.setNone()
    }

    private fun bareWallpaper() {
        blurRequest++
        clearWallpaper = null
        wallpaper = null
        backdrop = null
        soft = null
        frosted = null
        light = 0.35f
    }

    /** A photo lies behind SKUI's icons, and not the phone's own wallpaper. */
    val hasPhoto: Boolean get() = store.wallpaperPath != null

    /** Home's photo as it is without Groblin. Not for the main thread. */
    fun unpainted(): ImageBitmap? = store.wallpaperPath?.let { decode(it) }?.onChip()?.asImageBitmap()

    /** Groblin has come or gone or has another colour. A phone that shows SKUI's photo too gets the same picture, or an app that closes would show the old one for a moment. */
    fun repaint(context: Context) {
        val app = context.applicationContext
        val path = store.wallpaperPath
        val matched = phoneMatches && path != null && !HomeWallpaper.chosen(app)
        LockDesigns.refresh()
        thread {
            val painted = showWallpaper(path)
            if (!matched) return@thread
            if (prefs.circuit && painted != null) {
                runCatching {
                    val manager = WallpaperManager.getInstance(app)
                    manager.setBitmap(painted)
                    store.matchedWallpaper = manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
                }
                main.post { checkPhoneWallpaper(app) }
            } else if (!prefs.circuit) main.post { applyToPhone(app) { } }
        }
    }

    /** Puts the photo at [path] behind the icons, and gives back how it was painted over, if it was. */
    private fun showWallpaper(path: String?): Bitmap? {
        val painted = if (prefs.circuit) Circuit.skin(app, LockDesigns.wide) else null
        val full = painted ?: path?.let { decode(it) }
        if (full == null) {
            if (path == null) main.post { bareWallpaper() }
            return null
        }
        val clear = full.scaledTo(540)
        val glass = blurred(clear, prefs.glassBlur)
        val words = blurred(full.scaledTo(SOFT_WIDE), softFor(prefs.glassBlur))
        val frost = blurred(full.scaledTo(FROST_WIDE), frostFor(prefs.glassBlur))
        val shine = brightness(frost)
        val shown = full.onChip()
        main.post {
            light = shine
            blurRequest++
            clearWallpaper = clear
            wallpaper = shown.asImageBitmap()
            backdrop = glass
            soft = words
            frosted = frost
        }
        return painted
    }

    private fun decode(path: String): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        val options = BitmapFactory.Options().apply { inSampleSize = (longest / 2400).coerceAtLeast(1) }
        BitmapFactory.decodeFile(path, options)
    }.getOrNull()
}

private fun Bitmap.scaledTo(wide: Int): Bitmap = Bitmap.createScaledBitmap(this, wide, (wide * height / width).coerceAtLeast(1), true)

/** The average brightness of [picture] as the eye sees it, from 0 to 1. */
private fun brightness(picture: Bitmap): Float {
    val pixels = IntArray(picture.width * picture.height)
    picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
    return averageLight(pixels)
}

fun averageLight(pixels: IntArray): Float {
    if (pixels.isEmpty()) return 0f
    val sum = pixels.sumOf { ((it shr 16 and 0xFF) * 0.3 + (it shr 8 and 0xFF) * 0.59 + (it and 0xFF) * 0.11) / 255.0 }
    return (sum / pixels.size).toFloat()
}

/** Three box-blur passes (close to a Gaussian) with the slight saturation boost iOS materials have. */
fun blurred(source: Bitmap, radius: Int): Bitmap {
    val w = source.width
    val h = source.height
    var pixels = IntArray(w * h)
    source.getPixels(pixels, 0, w, 0, 0, w, h)
    repeat(3) {
        pixels = boxBlurTransposed(pixels, w, h, radius)
        pixels = boxBlurTransposed(pixels, h, w, radius)
    }
    for (i in pixels.indices) {
        val c = pixels[i]
        val r = c shr 16 and 0xFF
        val g = c shr 8 and 0xFF
        val b = c and 0xFF
        val luma = 0.3f * r + 0.59f * g + 0.11f * b
        fun boost(v: Int) = (luma + (v - luma) * 1.35f).toInt().coerceIn(0, 255)
        pixels[i] = (0xFF shl 24) or (boost(r) shl 16) or (boost(g) shl 8) or boost(b)
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}

/** Blurs rows and writes the result transposed, so running it twice blurs both directions. */
fun boxBlurTransposed(input: IntArray, w: Int, h: Int, radius: Int): IntArray {
    val output = IntArray(input.size)
    val window = radius * 2 + 1
    for (y in 0 until h) {
        var r = 0
        var g = 0
        var b = 0
        for (k in -radius..radius) {
            val c = input[y * w + k.coerceIn(0, w - 1)]
            r += c shr 16 and 0xFF
            g += c shr 8 and 0xFF
            b += c and 0xFF
        }
        for (x in 0 until w) {
            output[x * h + y] = (0xFF shl 24) or (r / window shl 16) or (g / window shl 8) or (b / window)
            val add = input[y * w + (x + radius + 1).coerceAtMost(w - 1)]
            val drop = input[y * w + (x - radius).coerceAtLeast(0)]
            r += (add shr 16 and 0xFF) - (drop shr 16 and 0xFF)
            g += (add shr 8 and 0xFF) - (drop shr 8 and 0xFF)
            b += (add and 0xFF) - (drop and 0xFF)
        }
    }
    return output
}
