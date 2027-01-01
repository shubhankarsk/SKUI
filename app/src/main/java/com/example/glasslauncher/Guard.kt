package com.example.glasslauncher

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What SKUI asks its owner's fingerprint for, as iOS does for the App Store, the Hidden folder and its own settings. */
internal enum class Area(val title: String, val about: String) {
    Installs("Installing Apps", "Install apps on this phone"),
    Hidden("Hidden Apps", "See your hidden apps"),
    Settings("Security Settings & Backups", "Change what protects this phone"),
    Deletes("Deleting Apps", "Delete an app"),
    System("Android's Settings", "Open the phone's settings");

    val bit: Int get() = 1 shl ordinal
}

/** On from the start: what iOS checks too. The other two are a choice, since iOS leaves them open. */
internal val firstGuards = Area.Installs.bit or Area.Hidden.bit or Area.Settings.bit

/**
 * One look at the owner's finger, and for how long it counts: as long as the place it opened is being used, [away] after it was left,
 * and never longer than [idle] without a sign of use. Times are in milliseconds on any clock that only goes forward.
 */
internal class Pass(private val idle: Long, private val away: Long) {
    private var last = NEVER
    private var gone = NEVER

    fun give(now: Long) {
        last = now
        gone = NEVER
    }

    fun take() {
        last = NEVER
        gone = NEVER
    }

    /** The place was left. Only the first word about it counts. */
    fun left(now: Long) {
        if (last != NEVER && gone == NEVER) gone = now
    }

    fun holds(now: Long): Boolean = last != NEVER && now - last in 0..idle && (gone == NEVER || now - gone in 0..away)

    /** The place is in front again. Tells whether the pass still counts, and if so begins its time anew. */
    fun seen(now: Long): Boolean {
        val good = holds(now)
        if (good) give(now) else take()
        return good
    }

    private companion object {
        const val NEVER = Long.MIN_VALUE / 2
    }
}

/** How the check that is on the screen stands, for the island. */
internal enum class Sign { None, Asking, Passed, Failed }

/**
 * Asks for the owner's fingerprint, or the phone's PIN where that is allowed. Android does the asking and SKUI only hears the outcome:
 * no fingerprint and no PIN ever reaches it. Without a screen lock on the phone there is nobody to ask, and nothing is held back.
 */
internal object Guard {
    private val main = Handler(Looper.getMainLooper())
    private val passes = Area.entries.associateWith {
        when (it) {
            // As long as the store is used, and a minute for a look at something else.
            Area.Installs -> Pass(5 * 60_000L, 45_000L)
            Area.System -> Pass(5 * 60_000L, 30_000L)
            // Until the page or the folder is left.
            Area.Hidden, Area.Settings -> Pass(3 * 60_000L, 0L)
            // Long enough for Android's own question to come up and be answered.
            Area.Deletes -> Pass(15_000L, 0L)
        }
    }

    var sign by mutableStateOf(Sign.None)
        private set
    private var asking = false
    private var stop: CancellationSignal? = null

    private fun now() = SystemClock.elapsedRealtime()

    /** Whether the phone has a lock at all. */
    fun ready(context: Context): Boolean = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun wants(context: Context, area: Area): Boolean = LauncherState.prefs.guards and area.bit != 0 && ready(context)

    /** Whether [area] may be used right now without asking. */
    fun open(context: Context, area: Area): Boolean = !wants(context, area) || passes.getValue(area).holds(now())

    /** Like [open], from a place that is in use, which keeps it open. */
    fun used(context: Context, area: Area): Boolean = !wants(context, area) || passes.getValue(area).seen(now())

    fun left(area: Area) = passes.getValue(area).left(now())

    fun lock(area: Area) = passes.getValue(area).take()

    /** The screen went off, or the phone was locked: nothing stays open. */
    fun lockAll() {
        passes.values.forEach { it.take() }
        stop?.cancel()
    }

    /** Runs [then] once the owner has been recognised, or at once where nothing has to be asked. [no] runs if it was not the owner, or they thought better of it. */
    fun pass(context: Context, area: Area, words: String = area.about, no: () -> Unit = {}, then: () -> Unit) {
        if (open(context, area)) return then()
        ask(context, area.title, words, strict = LauncherState.prefs.guardStrict && area != Area.System) { yes ->
            if (yes) {
                passes.getValue(area).give(now())
                then()
            } else {
                no()
            }
        }
    }

    /** Asks in any case, also when it was asked a moment ago. With [strict] only a fingerprint counts, and not the PIN, which others may have seen. */
    fun ask(context: Context, title: String, words: String, strict: Boolean, done: (Boolean) -> Unit) {
        if (!ready(context)) return done(true)
        if (asking) return done(false)
        // Android shows the question only over a screen of the app that asks.
        if (context.activity() == null) return GuardActivity.host(context, title, words, strict, done)
        asking = true
        show(Sign.Asking)
        fun end(yes: Boolean, tried: Boolean = true) {
            if (!asking) return
            asking = false
            stop = null
            show(if (yes) Sign.Passed else if (tried) Sign.Failed else Sign.None)
            if (yes && title == Area.Installs.title) Chimes.play(context, Chime.Done)
            main.postDelayed({ if (!asking) show(Sign.None) }, 1100L)
            done(yes)
        }
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> runCatching { prompt(context, title, words, strict, ::end) }.onFailure {
                // No question about the finger can be put on this phone. Its PIN still can, so that nobody is locked out of their own store.
                if (strict && hasFinger(context)) end(yes = false) else runCatching { GuardActivity.credential(context, title, words) { yes -> end(yes) } }.onFailure { end(yes = false) }
            }
            else -> GuardActivity.credential(context, title, words) { end(it) }
        }
    }

    private fun show(next: Sign) {
        sign = next
    }

    /** Whether this phone knows a fingerprint that is safe enough to be the only key. */
    fun hasFinger(context: Context): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        context.getSystemService(BiometricManager::class.java)?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    @RequiresApi(Build.VERSION_CODES.P)
    private fun prompt(context: Context, title: String, words: String, strict: Boolean, end: (Boolean, Boolean) -> Unit) {
        val cancel = CancellationSignal()
        stop = cancel
        val onlyFinger = strict && hasFinger(context)
        val told = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = end(true, true)

            /** Final, unlike a finger that was not recognised, after which Android lets one try again. */
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                val chosen = errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                end(false, !chosen)
            }
        }
        val builder = BiometricPrompt.Builder(context).setTitle(title).setDescription(words)
        val no = DialogInterface.OnClickListener { _, _ -> end(false, false) }
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                val strong = BiometricManager.Authenticators.BIOMETRIC_STRONG
                if (onlyFinger) builder.setAllowedAuthenticators(strong).setNegativeButton("Cancel", context.mainExecutor, no)
                else builder.setAllowedAuthenticators(strong or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                builder.setConfirmationRequired(false)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
                builder.setConfirmationRequired(false)
            }
            // Android 9 knows no way from the fingerprint to the PIN, so a second button leads there.
            else -> builder.setNegativeButton("Use PIN", context.mainExecutor) { _, _ -> GuardActivity.credential(context, title, words) { end(it, true) } }
        }
        builder.build().authenticate(cancel, context.mainExecutor, told)
    }
}

/** The apps and windows through which apps come onto the phone, and the phone's own settings. */
internal object Shops {
    val stores = setOf("com.android.vending", "com.sec.android.app.samsungapps")
    val installers = setOf("com.google.android.packageinstaller", "com.samsung.android.packageinstaller", "com.android.packageinstaller")
    const val SETTINGS = "com.android.settings"

    /**
     * What the window [screen] of the app [name] has to do with, or null when it is nothing to ask about. A question whether one likes an app, which
     * Google Play shows in other apps, is no store, and the installer also takes apps away.
     */
    fun areaOf(name: String?, screen: String?): Area? {
        val what = screen.orEmpty().lowercase()
        return when (name) {
            in stores -> if ("review" in what || "toast" in what) null else Area.Installs
            in installers -> if ("uninstall" in what || "delete" in what) Area.Deletes else Area.Installs
            // The page on which Android asks for the PIN belongs to its settings, and is a check itself.
            SETTINGS -> if ("confirm" in what) null else Area.System
            else -> null
        }
    }

    /** The apps whose windows Android has to report for what is switched on. SKUI hears of no others. */
    fun watched(guards: Int): Set<String> = buildSet {
        if (guards and Area.Installs.bit != 0) addAll(stores)
        if (guards and (Area.Installs.bit or Area.Deletes.bit) != 0) addAll(installers)
        if (guards and Area.System.bit != 0) add(SETTINGS)
    }
}

/** An app under which SKUI knows it whatever else changes: its package, and which copy of the phone's apps it belongs to. */
internal val InstalledApp.owner: String get() = ownerOf(key)

/**
 * Apps that came onto the phone without its owner's finger: from a website, a computer, another store, or while SKUI was not there to ask. They stand
 * on Home with a padlock and open only once the owner has agreed. Android starts nothing in a new app before it has been opened for the first time.
 */
internal object Arrivals {
    private const val AWAITED = 24 * 60 * 60_000L

    class State(val known: Set<String>?, val held: Set<String>, val awaited: Map<String, Long>)

    var held by mutableStateOf<Set<String>>(emptySet())
        private set
    /** New apps that have not been opened yet. As on iOS, a blue dot stands before their names. */
    var unopened by mutableStateOf<Set<String>>(emptySet())
        private set
    private lateinit var store: SharedPreferences
    private var known: Set<String>? = null
    private var awaited: Map<String, Long> = emptyMap()

    @Synchronized
    fun init(context: Context) {
        if (::store.isInitialized) return
        store = context.applicationContext.getSharedPreferences("skui_guard", Context.MODE_PRIVATE)
        known = store.getStringSet("known", null)?.toSet()
        held = store.getStringSet("held", null)?.toSet().orEmpty()
        unopened = store.getStringSet("unopened", null)?.toSet().orEmpty()
        awaited = store.getStringSet("awaited", null).orEmpty().mapNotNull { one ->
            val at = one.substringAfterLast(' ').toLongOrNull() ?: return@mapNotNull null
            one.substringBeforeLast(' ') to at
        }.toMap()
    }

    /**
     * What follows from the apps that are [here] now. The first time, everything on the phone is taken as the owner's own. [free] says that new apps need no
     * finger at the moment, and [there] whether an app that is not listed may still be on the phone, switched off or paused.
     */
    fun sort(was: State, here: Set<String>, free: Boolean, now: Long, there: (String) -> Boolean): State {
        val known = was.known ?: return State(here, emptySet(), emptyMap())
        val fresh = here - known - was.held
        val good = if (free) fresh else fresh.filter { one -> was.awaited[one.substringBefore('#')]?.let { now - it in 0..AWAITED } == true }.toSet()
        fun stays(one: String) = one in here || there(one)
        return State(
            known.filter(::stays).toSet() + good, was.held.filter(::stays).toSet() + (fresh - good),
            was.awaited.filter { (name, at) -> now - at in 0..AWAITED && name !in good.map { it.substringBefore('#') } }
        )
    }

    /** The list of apps has been read again. */
    @Synchronized
    fun look(context: Context, apps: List<InstalledApp>) {
        init(context)
        if (apps.isEmpty()) return
        val free = !Guard.wants(context, Area.Installs) || Guard.open(context, Area.Installs)
        val before = known
        val next = sort(State(known, held, awaited), apps.map { it.owner }.toSet(), free, System.currentTimeMillis()) { one ->
            // Apps of a work profile that is paused are not listed, and still there.
            '#' in one || runCatching { context.packageManager.getApplicationInfo(one, 0) }.isSuccess
        }
        val here = next.known.orEmpty() + next.held
        dots(if (before == null) emptySet() else unopened.filter { it in here }.toSet() + (next.known.orEmpty() - before) + (next.held - held))
        keep(next)
    }

    /** [name] began to download while the owner was in the store, however long it takes. */
    @Synchronized
    fun expect(context: Context, name: String) {
        init(context)
        keep(State(known, held, awaited + (name to System.currentTimeMillis())))
    }

    private fun dots(next: Set<String>) {
        if (next == unopened) return
        unopened = next
        store.edit().putStringSet("unopened", next).apply()
    }

    /** The app of that [key] is being opened. */
    fun opened(key: String) {
        if (::store.isInitialized) dots(unopened - ownerOf(key))
    }

    @Synchronized
    fun agree(app: InstalledApp) = keep(State(known.orEmpty() + app.owner, held - app.owner, awaited))

    private fun keep(next: State) {
        known = next.known
        held = next.held
        awaited = next.awaited
        store.edit().putStringSet("known", next.known).putStringSet("held", next.held)
            .putStringSet("awaited", next.awaited.map { it.key + " " + it.value }.toSet()).apply()
    }

    /** Whether something has to be asked before [app] opens. */
    fun asks(context: Context, app: InstalledApp): Boolean =
        (app.owner in held && Guard.wants(context, Area.Installs)) || Shops.areaOf(app.packageName, null)?.let { !Guard.open(context, it) } == true

    /** Runs [go] if [app] may be opened: a store or Android's settings after the finger, so that they are never seen before it, and an app that has just arrived after asking about it. */
    fun open(context: Context, app: InstalledApp, go: () -> Unit) {
        val area = Shops.areaOf(app.packageName, null)
        if (area != null && !Guard.open(context, area)) return Guard.pass(context, area, then = go)
        if (app.owner !in held || !Guard.wants(context, Area.Installs)) return go()
        Guard.ask(context, "Allow “${app.label}”?", "It was installed without your fingerprint. If that was not you, delete it.", LauncherState.prefs.guardStrict) {
            if (it) {
                agree(app)
                go()
            }
        }
    }
}

/** Keeps note of what of the phone's SKUI has used and when, for its owner to look at. It never leaves the phone. */
internal object Trace {
    enum class Kind(val title: String) {
        Microphone("Microphone"), Screen("Pictures of the Screen"), Panel("Samsung’s Buttons"), Place("Location"), Contacts("Contacts"), Calendar("Calendar"), Internet("Internet")
    }

    class Use(val times: Int, val last: Long, val with: List<String>)

    private const val WEEK = 7 * 24 * 60 * 60_000L
    private val since = HashMap<Kind, ArrayDeque<Long>>()
    private val names = HashMap<Kind, LinkedHashMap<String, Long>>()
    private var store: SharedPreferences? = null

    @Synchronized
    fun init(context: Context) {
        if (store != null) return
        val prefs = context.applicationContext.getSharedPreferences("skui_trace", Context.MODE_PRIVATE)
        store = prefs
        Kind.entries.forEach { kind ->
            since[kind] = ArrayDeque(prefs.getString(kind.name, "").orEmpty().split(' ').mapNotNull { it.toLongOrNull() })
            names[kind] = LinkedHashMap(prefs.getStringSet(kind.name + " with", null).orEmpty().mapNotNull { one -> one.substringAfterLast(' ').toLongOrNull()?.let { one.substringBeforeLast(' ') to it } }.toMap())
        }
    }

    /** [kind] is being used now. The same thing within a few seconds counts once. */
    @Synchronized
    fun note(kind: Kind, with: String = "", now: Long = System.currentTimeMillis()) {
        val prefs = store ?: return
        val times = since.getOrPut(kind) { ArrayDeque() }
        val last = times.lastOrNull()
        if (with.isNotEmpty()) names.getOrPut(kind) { LinkedHashMap() }[with] = now
        if (last != null && now - last in 0..5000L) return
        times.addLast(now)
        while (times.isNotEmpty() && (now - times.first() > WEEK || times.size > 400)) times.removeFirst()
        names[kind]?.entries?.removeAll { now - it.value > WEEK }
        prefs.edit().putString(kind.name, times.joinToString(" ")).putStringSet(kind.name + " with", names[kind].orEmpty().map { it.key + " " + it.value }.toSet()).apply()
    }

    @Synchronized
    fun of(kind: Kind, now: Long = System.currentTimeMillis()): Use {
        val times = since[kind].orEmpty().filter { now - it <= WEEK }
        return Use(times.size, times.lastOrNull() ?: 0L, names[kind].orEmpty().filter { now - it.value <= WEEK }.keys.sorted())
    }

    @Synchronized
    fun clear() {
        since.values.forEach { it.clear() }
        names.values.forEach { it.clear() }
        store?.edit()?.clear()?.apply()
    }
}

/** Runs [what] for the activity this context belongs to, if it belongs to one. */
internal tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.activity()
    else -> null
}

/** The question of Android 8 and 9 for the phone's PIN, which only a screen can ask. */
internal class Question(val intent: Intent, val done: (Boolean) -> Unit)
