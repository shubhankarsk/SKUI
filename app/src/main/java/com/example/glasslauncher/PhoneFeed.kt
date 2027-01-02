package com.example.glasslauncher

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.os.UserManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

/** One notification, ready to draw. */
class Notice(
    val key: String,
    val packageName: String,
    val appName: String,
    val icon: ImageBitmap?,
    val title: String,
    val text: String,
    val time: Long,
    val picture: ImageBitmap?,
    val open: PendingIntent?,
    val actions: List<Pair<String, PendingIntent>>,
    val clearable: Boolean,
    val closesOnOpen: Boolean,
    /** The app asked for this never to appear on a lock screen. */
    val secret: Boolean,
    /** The package, plus its profile for a work app; see [ownerOf]. */
    val owner: String = packageName,
    /** Set for calls, timers, directions and the like, which the Dynamic Island shows as they happen. */
    val live: LiveInfo? = null,
    /** The app keeps this one up for as long as something is going on. */
    val lasting: Boolean = false,
    /** Set when it can be answered with typed words, right where it stands. */
    val reply: ReplyWay? = null
)

/** Where typed words have to go for the app behind a notification to take them as an answer. */
class ReplyWay(val label: String, internal val intent: PendingIntent, internal val inputs: Array<RemoteInput>, internal val key: String)

/** How long from [now] until eight in the morning of the next day. */
internal fun untilMorning(now: ZonedDateTime): Long = Duration.between(now, now.toLocalDate().plusDays(1).atTime(8, 0).atZone(now.zone)).toMillis()

/** One song that is still to come. */
internal class QueueLine(val id: Long, val title: String, val artist: String, val art: ImageBitmap?)

/** What the phone is playing. [position] was true at [measuredAt], on the time-since-boot clock. */
data class Media(
    val packageName: String,
    val appName: String,
    val title: String,
    val artist: String,
    val art: ImageBitmap?,
    /** The cover blurred to a wash of colour, drawn behind the controls. */
    val haze: ImageBitmap?,
    /** The cover's own colour, light enough to stand on black. The bars beside the camera take it. */
    val tint: Int,
    val length: Long,
    val position: Long,
    val measuredAt: Long,
    val speed: Float,
    val playing: Boolean,
    val canSeek: Boolean,
    /** The player's own button for liking a song, when it offers one: what to send it, and what it is called. */
    val like: Pair<String, String>? = null,
    val liked: Boolean = false
) {
    fun positionAt(now: Long): Long {
        val moved = if (playing) ((now - measuredAt) * speed).toLong() else 0L
        return if (length > 0L) (position + moved).coerceIn(0L, length) else (position + moved).coerceAtLeast(0L)
    }
}

/** How long a player has to do what a touch has asked of it. After that its own word counts again. */
private const val WISH_LASTS = 2500L

/** The colour of a player without a cover. */
const val PLAIN_TINT = 0xFFF2F2F7.toInt()

/**
 * The colour a cover is remembered by: its livelier parts count for more than its greys. It is then made light and
 * a little pale, so that it can be seen on the black of the island.
 */
fun coverTint(pixels: IntArray): Int {
    var red = 0.0
    var green = 0.0
    var blue = 0.0
    var all = 0.0
    var lively = 0.0
    pixels.forEach { pixel ->
        val r = pixel shr 16 and 255
        val g = pixel shr 8 and 255
        val b = pixel and 255
        val most = maxOf(r, g, b)
        val least = minOf(r, g, b)
        val vivid = if (most == 0) 0.0 else (most - least) / most.toDouble()
        val weight = (vivid * vivid + 0.02) * (most / 255.0)
        red += r * weight
        green += g * weight
        blue += b * weight
        all += weight
        lively += vivid * most / 255.0
    }
    if (all <= 0.0 || pixels.isEmpty()) return PLAIN_TINT
    val most = maxOf(red, green, blue)
    if (most <= 0.0) return PLAIN_TINT
    // A cover of greys gives nearly white.
    val pale = (1.0 - (lively / pixels.size * 3.0).coerceAtMost(1.0)).coerceIn(0.3, 1.0)
    fun part(value: Double): Int = ((value / most * (1.0 - pale) + pale) * 246.0).toInt().coerceIn(0, 255)
    return (255 shl 24) or (part(red) shl 16) or (part(green) shl 8) or part(blue)
}

/** Notifications grouped by app, newest group first and newest notice first within it. */
fun groupNotices(notices: List<Notice>): List<List<Notice>> =
    notices.sortedByDescending { it.time }.groupBy { it.owner }.values.toList()

/** The words of a notification without the holes that some apps leave in them for Android's own layout: "Download complete •" and, on a line of its own, "      5.03 MB". */
internal fun tidied(words: String): String {
    val lines = words.lines().map { line -> line.trim().replace(Regex("[ \\t\u00A0\u200B]{2,}"), " ") }.filter { it.isNotEmpty() }
    return buildString {
        lines.forEach { line ->
            if (isNotEmpty()) append(if (last() in "•·,–-" || line.first() in "•·") ' ' else '\n')
            append(line)
        }
    }
}

/** "now", "5m ago", and then the time itself: "1:56 PM" for today, "Mon, 6:51 PM" for this week and "24 Dec" for what is older, as iOS 27 writes it. */
fun ago(now: Long, then: Long, hours24: Boolean = false, zone: ZoneId = ZoneId.systemDefault()): String {
    val minutes = (now - then) / 60000L
    if (minutes < 1L) return "now"
    if (minutes < 60L) return "${minutes}m ago"
    val at = Instant.ofEpochMilli(then).atZone(zone)
    val days = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay() - at.toLocalDate().toEpochDay()
    val time = at.format(DateTimeFormatter.ofPattern(if (hours24) "H:mm" else "h:mm a", Locale.ENGLISH))
    return when {
        days <= 0L -> time
        days == 1L -> "Yesterday, $time"
        days < 7L -> at.format(DateTimeFormatter.ofPattern("EEE, ", Locale.ENGLISH)) + time
        else -> at.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
    }
}

/**
 * Live notifications and music, filled in by [SkuiNotificationService] while it has the user's
 * permission. Nothing here is written to storage or leaves the phone.
 */
object PhoneFeed {
    var connected by mutableStateOf(false)
        internal set
    var notices by mutableStateOf<List<Notice>>(emptyList())
        internal set
    var media by mutableStateOf<Media?>(null)
        private set

    /** The player that its owner has put away, by its app. It goes on playing, and shows again once it is started anew or another one plays. */
    var cleared by mutableStateOf<String?>(null)
        private set

    /** The player as it is to be shown, if it is. */
    val playing: Media? get() = media?.takeIf { it.packageName != cleared }

    internal fun play(now: Media?) {
        val was = media
        if (now != null && (now.packageName != cleared || now.playing && was?.playing == false)) cleared = null
        media = now
    }

    /** Takes the player off the lock screen and out of the island, as Clear does on iOS 27. The music is left alone. */
    fun putAway() {
        cleared = media?.packageName
    }

    /** When SKUI's Notification Center was last put away. What came later is new. */
    var seenUntil by mutableLongStateOf(0L)

    /** When the phone was last put down after it had been in use. On the lock screen, what came before that waits out of sight. */
    var leftAt by mutableLongStateOf(System.currentTimeMillis())

    /** How many notifications each app has, for the red badges. */
    var counts by mutableStateOf<Map<String, Int>>(emptyMap())
        internal set

    internal var service: SkuiNotificationService? = null
    internal var controller: MediaController? = null

    /** What the player will play after this, for as far as its app tells. */
    internal fun upNext(most: Int): List<QueueLine> = runCatching {
        val now = controller ?: return emptyList()
        val all = now.queue.orEmpty()
        val at = all.indexOfFirst { it.queueId == now.playbackState?.activeQueueItemId }
        all.drop(at + 1).take(most).mapNotNull { one ->
            val told = one.description
            val title = told.title?.toString()?.ifBlank { null } ?: return@mapNotNull null
            QueueLine(one.queueId, title, told.subtitle?.toString().orEmpty(), told.iconBitmap?.asImageBitmap())
        }
    }.getOrDefault(emptyList())

    internal fun playQueued(id: Long) {
        controller?.transportControls?.skipToQueueItem(id)
    }

    fun clear(notice: Notice) {
        notices = notices.filter { it.key != notice.key }
        runCatching { service?.cancelNotification(notice.key) }
    }

    /** Takes them away and has Android bring them back after [millis], here and in Samsung's own list. */
    fun later(group: List<Notice>, millis: Long) = group.filter { it.clearable }.forEach { notice ->
        notices = notices.filter { it.key != notice.key }
        runCatching { service?.snoozeNotification(notice.key, millis) }
    }

    /** Hands [words] to the app as if they had been typed into Android's own notification. Returns whether Android took them. */
    fun reply(context: Context, way: ReplyWay, words: String): Boolean = runCatching {
        val filled = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        RemoteInput.addResultsToIntent(way.inputs, filled, Bundle().apply { putCharSequence(way.key, words) })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) RemoteInput.setResultsSource(filled, RemoteInput.SOURCE_FREE_FORM_INPUT)
        way.intent.send(context, 0, filled)
    }.isSuccess

    fun clear(group: List<Notice>) = group.filter { it.clearable }.forEach { clear(it) }

    fun open(context: Context, notice: Notice) {
        notice.open?.let { there -> Banks.clear(context, notice.packageName, notice.appName) { send(context, there) } }
        if (notice.closesOnOpen && notice.clearable) clear(notice)
    }

    fun send(context: Context, intent: PendingIntent) {
        // From Android 14 the app that fires a PendingIntent must say it may open a screen.
        val options = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        }
        runCatching { intent.send(context, 0, null, null, null, null, options.toBundle()) }
    }

    fun playPause(audio: AudioManager) {
        val now = controller
        val current = media
        if (now == null || current == null) return key(audio, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        val play = !current.playing
        if (play) now.transportControls.play() else now.transportControls.pause()
        // As on an iPhone everything changes with the touch. Some players take half a second and more until they say that they have heard it.
        wish = Wish(current.packageName, play, SystemClock.elapsedRealtime())
        media = current.copy(playing = play, position = current.positionAt(SystemClock.elapsedRealtime()), measuredAt = SystemClock.elapsedRealtime())
        recheck?.invoke(WISH_LASTS + 50L)
    }

    private class Wish(val packageName: String, val play: Boolean, val at: Long)

    private var wish: Wish? = null

    /** Has the player looked at again after that many milliseconds. */
    internal var recheck: ((Long) -> Unit)? = null

    /** What to show for a player that says it is [playing]: what has just been asked of it, until it agrees or has had its time. */
    internal fun shown(packageName: String, playing: Boolean): Boolean {
        val asked = wish?.takeIf { it.packageName == packageName } ?: return playing
        if (asked.play == playing || SystemClock.elapsedRealtime() - asked.at > WISH_LASTS) {
            wish = null
            return playing
        }
        return asked.play
    }

    fun next(audio: AudioManager) =
        controller?.transportControls?.skipToNext() ?: key(audio, KeyEvent.KEYCODE_MEDIA_NEXT)

    fun previous(audio: AudioManager) =
        controller?.transportControls?.skipToPrevious() ?: key(audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    /** Presses the player's own like button. The player answers with its new state. */
    fun like() {
        val action = media?.like?.first ?: return
        controller?.transportControls?.sendCustomAction(action, null)
    }

    fun seek(to: Long) {
        controller?.transportControls?.seekTo(to)
        // Shown at once; the player confirms it a moment later.
        media = media?.copy(position = to, measuredAt = SystemClock.elapsedRealtime())
    }

    private fun key(audio: AudioManager, code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}

private val likeWords = Regex("like|favou?rite|heart|love|thumb.?up|save|add to (?:your )?(?:library|collection)|starred", RegexOption.IGNORE_CASE)
private val unlikeWords = Regex("unlike|un.?favou?rite|unheart|unsave|remove|liked\\b|un.?star", RegexOption.IGNORE_CASE)
private val voiceRecorders = setOf("com.sec.android.app.voicenote", "com.google.android.apps.recorder")
private val recorders = setOf("com.samsung.android.app.smartcapture", "com.samsung.android.app.screenrecorder")

/**
 * Whether Android lets a notification pop up over the screen. The same rules as its own, so that SKUI's banner is there whenever Samsung's is, and only then.
 * Calls and alarms are left to Samsung: one that did not show would be missed. [group] says that it belongs to a group, and [alert] which of a group may speak up.
 */
internal fun popsUp(
    importance: Int, muted: Int, heard: Boolean, flags: Int, category: String?, fullScreen: Boolean, group: Boolean, alert: Int, known: Boolean, music: Boolean
): Boolean {
    val summary = flags and Notification.FLAG_GROUP_SUMMARY != 0
    return importance >= NotificationManager.IMPORTANCE_HIGH && muted and NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK == 0 && heard && !fullScreen && !music &&
        category != Notification.CATEGORY_CALL && category != Notification.CATEGORY_ALARM &&
        !(known && flags and Notification.FLAG_ONLY_ALERT_ONCE != 0) &&
        !(group && summary && alert == Notification.GROUP_ALERT_CHILDREN) && !(group && !summary && alert == Notification.GROUP_ALERT_SUMMARY)
}

/** Kinds of permanent notification worth showing, much as iOS shows Live Activities. */
private val liveKinds = setOf(
    Notification.CATEGORY_CALL, Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_PROGRESS
)

/** Android binds this while "Notification access" is on for SKUI, and that also keeps SKUI running. */
class SkuiNotificationService : NotificationListenerService() {

    private val work = Executors.newSingleThreadExecutor { task ->
        Thread {
            // Drawing a clock app's own view, to read the time in it, expects a thread that can take messages.
            Looper.prepare()
            task.run()
        }
    }
    private val main = Handler(Looper.getMainLooper())
    private val icons = HashMap<String, Pair<String, ImageBitmap?>>()
    private val built = HashMap<String, Pair<Long, Notice>>()
    private var refreshQueued = false
    private var sessions: MediaSessionManager? = null
    private var watched = emptyList<Player>()
    private var artKey = ""
    private var art: ImageBitmap? = null
    private var haze: ImageBitmap? = null
    private var tint = PLAIN_TINT

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON) LockScreen.showAgain(context) else LockScreen.show(context)
        }
    }

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }

    /**
     * One open player. What it tells is kept: to ask it again is a call to another process, and the answer brings the whole cover along. Some players say several times a
     * second how far they are.
     */
    private inner class Player(val controller: MediaController) : MediaController.Callback() {
        var state: PlaybackState? = controller.playbackState
        var data: MediaMetadata? = controller.metadata

        override fun onPlaybackStateChanged(now: PlaybackState?) {
            state = now
            readMedia()
        }

        override fun onMetadataChanged(now: MediaMetadata?) {
            data = now
            readMedia()
        }
    }

    /** Asks all of them once more how they stand, in case one has kept something to itself. */
    private val look = Runnable {
        watched.forEach { it.state = it.controller.playbackState }
        readMedia()
    }

    override fun onCreate() {
        super.onCreate()
        LauncherState.init(this)
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) })
    }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        stopFeed()
        work.shutdown()
        super.onDestroy()
    }

    override fun onListenerConnected() {
        PhoneFeed.service = this
        PhoneFeed.connected = true
        runCatching {
            val now = activeNotifications.orEmpty()
            here.addAll(now.map { it.key })
            now.firstOrNull { ofBuds(it.packageName) }?.let { hearBuds(it) }
        }
        refresh()
        val manager = getSystemService(MediaSessionManager::class.java)
        val self = ComponentName(this, SkuiNotificationService::class.java)
        runCatching {
            manager.addOnActiveSessionsChangedListener(sessionsChanged, self)
            sessions = manager
            watch(manager.getActiveSessions(self))
        }
    }

    override fun onListenerDisconnected() = stopFeed()

    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()

    override fun onNotificationPosted(sbn: StatusBarNotification?, order: RankingMap?) {
        if (sbn != null) runCatching {
            if (ofBuds(sbn.packageName)) hearBuds(sbn)
            pop(sbn, order)
        }
        refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null) {
            here.remove(sbn.key)
            Banners.gone(sbn.key)
            if (ofBuds(sbn.packageName)) Earbuds.hear("")
        }
        refresh()
    }

    /** Samsung's own app for earbuds writes how full they are, for those that do not tell Android. */
    private fun hearBuds(sbn: StatusBarNotification) {
        val said = sbn.notification.extras
        Earbuds.hear(
            listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT).mapNotNull { said.getCharSequence(it) }.joinToString(" ") + " " +
                said.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty().joinToString(" ")
        )
    }

    /** What has been there before, since Android pops some up only the first time. */
    private val here = HashSet<String>()

    private fun Ranking.isSuspendedNow() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && isSuspended

    /** Shows it as a banner if Samsung would now let it pop up. */
    private fun pop(sbn: StatusBarNotification, order: RankingMap?) {
        val known = !here.add(sbn.key)
        if (sbn.packageName == packageName) return
        val owner = ownerName(sbn.packageName, sbn.user.takeIf { it != Process.myUserHandle() })
        if (owner in LauncherState.prefs.hiddenApps.map { ownerOf(it) }) return
        val rank = Ranking()
        if (order?.getRanking(sbn.key, rank) != true) return
        val note = sbn.notification
        // The Focus that is on silences it, but its owner lets this app be heard. Then SKUI is the one who says so.
        val let = !rank.matchesInterruptionFilter() && Focuses.lets(owner)
        if (let && rank.importance >= NotificationManager.IMPORTANCE_DEFAULT && !rank.isSuspendedNow() && popsUp(
                NotificationManager.IMPORTANCE_HIGH, 0, true, note.flags, note.category, false, note.group != null, note.groupAlertBehavior, known, note.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
            )
        ) Focuses.ring(rank.channel?.sound)
        if (!LauncherState.prefs.banners || !Banners.ready) return
        val pops = popsUp(
            rank.importance, if (let) 0 else rank.suppressedVisualEffects, !rank.isAmbient && (let || rank.matchesInterruptionFilter()) && !rank.isSuspendedNow(),
            note.flags, note.category, note.fullScreenIntent != null, note.group != null, note.groupAlertBehavior, known, note.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        )
        if (!pops || getSystemService(KeyguardManager::class.java).isKeyguardLocked || !getSystemService(PowerManager::class.java).isInteractive) return
        val secret = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && rank.lockscreenVisibilityOverride == Notification.VISIBILITY_SECRET
        runCatching {
            work.execute {
                // Work apps may keep their words to themselves. Samsung then shows the name alone, and so does SKUI, or Samsung's would be the only one there.
                val notice = runCatching { build(sbn, secret, silent = "Notification") }.getOrNull() ?: return@execute
                // What Samsung says about earbuds that have just connected is on SKUI's card already.
                main.post { if (!(BudsCard.fresh && ofBuds(sbn.packageName))) Banners.show(notice) }
            }
        }
    }

    private fun stopFeed() {
        runCatching { sessions?.removeOnActiveSessionsChangedListener(sessionsChanged) }
        sessions = null
        watch(emptyList())
        PhoneFeed.service = null
        PhoneFeed.connected = false
        PhoneFeed.notices = emptyList()
        PhoneFeed.counts = emptyMap()
    }

    /** Bursts, such as a download ticking up, are folded into one update. */
    private fun refresh() {
        if (refreshQueued) return
        refreshQueued = true
        main.postDelayed({
            refreshQueued = false
            runCatching { work.execute { load() } }
        }, 120L)
    }

    private fun load() {
        val active = runCatching { activeNotifications.orEmpty().toList() }.getOrDefault(emptyList())
        val order = runCatching { currentRanking }.getOrNull()
        val hiddenOwners = LauncherState.prefs.hiddenApps.map { ownerOf(it) }.toSet()
        val children = active.filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            .map { it.groupKey }.toSet()
        val shown = active.mapNotNull { sbn ->
            // As on iOS, an app that is hidden does not show itself here either.
            if (hiddenOwners.isNotEmpty() && ownerName(sbn.packageName, sbn.user.takeIf { it != Process.myUserHandle() }) in hiddenOwners) return@mapNotNull null
            // SKUI's own recording is in the island already.
            if (sbn.packageName == packageName && sbn.isOngoing) return@mapNotNull null
            val note = sbn.notification
            val summary = note.flags and Notification.FLAG_GROUP_SUMMARY != 0
            val music = note.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
            val rank = Ranking()
            val ranked = order?.getRanking(sbn.key, rank) == true
            if ((summary && sbn.groupKey in children) || music || (ranked && rank.isAmbient)) return@mapNotNull null
            val secret = ranked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                rank.lockscreenVisibilityOverride == Notification.VISIBILITY_SECRET
            val before = built[sbn.key]
            if (before != null && before.first == sbn.postTime) return@mapNotNull before.second
            runCatching { build(sbn, secret) }
                .getOrNull()?.also { built[sbn.key] = sbn.postTime to it }
        }.filter { (it.title.isNotBlank() || it.text.isNotBlank() || it.live != null) && (!it.lasting || it.live != null) }
        built.keys.retainAll(active.map { it.key }.toSet())
        main.post {
            if (PhoneFeed.connected) {
                PhoneFeed.notices = shown.sortedByDescending { it.time }
                PhoneFeed.counts = shown.filter { it.clearable }.groupingBy { it.owner }.eachCount()
            }
        }
    }

    /** [silent] is what it says if the app has put no words into it at all. */
    private fun build(sbn: StatusBarNotification, hidden: Boolean, silent: String = ""): Notice {
        val note = sbn.notification
        val extras = note.extras
        val user = sbn.user.takeIf { it != Process.myUserHandle() }
        val (name, icon) = appArt(sbn.packageName, user)
        val title = tidied(extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty())
        val body = extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT)
        return Notice(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = name,
            icon = icon ?: draw(note.smallIcon?.loadDrawable(this)),
            title = title,
            text = tidied(body?.toString().orEmpty()).ifEmpty { if (title.isEmpty()) silent else "" },
            time = if (note.`when` > 0L) note.`when` else sbn.postTime,
            picture = draw(note.getLargeIcon()?.loadDrawable(this)),
            open = note.contentIntent,
            reply = note.actions.orEmpty().firstNotNullOfOrNull { button ->
                val typed = button.remoteInputs?.firstOrNull { it.allowFreeFormInput }
                if (typed == null || button.actionIntent == null) null else ReplyWay(button.title?.toString().orEmpty(), button.actionIntent, button.remoteInputs, typed.resultKey)
            },
            // The button that wants typed words has a field of its own instead.
            actions = note.actions.orEmpty().filter { it.remoteInputs.isNullOrEmpty() && it.actionIntent != null }
                .take(3).map { it.title.toString() to it.actionIntent },
            clearable = sbn.isClearable,
            closesOnOpen = note.flags and Notification.FLAG_AUTO_CANCEL != 0,
            secret = hidden || note.visibility == Notification.VISIBILITY_SECRET,
            owner = ownerName(sbn.packageName, user),
            lasting = sbn.isOngoing,
            // A paused timer may be one that can be swiped away, but it is still a timer.
            live = liveInfo(note, sbn, name)?.takeIf {
                sbn.isOngoing || it.kind == LiveKind.Delivery || it.kind == LiveKind.Alarm || (it.kind == LiveKind.Timer && (it.base > 0L || (it.frozen ?: 0L) > 0L))
            }
        )
    }

    /** Reads the clock, progress and call buttons an app put in its notification, or null if it has none. */
    @Suppress("DEPRECATION")
    private fun liveInfo(note: Notification, sbn: StatusBarNotification, name: String): LiveInfo? {
        val packageName = sbn.packageName
        val extras = note.extras
        // Timers first: Samsung's say nothing about themselves in Android's own fields.
        readClock(this, note, packageName)?.let { face ->
            return LiveInfo(LiveKind.Timer, face.base, face.countsDown, null, null, null, face.frozen, face.stopwatch)
        }
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val buttons = note.actions.orEmpty().map { it.title?.toString().orEmpty() }
        if (alarmRings(packageName, note.category, note.channelId.orEmpty(), note.fullScreenIntent != null, title, extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(), buttons)) {
            return LiveInfo(LiveKind.Alarm, 0L, false, null, null, null)
        }
        if (packageName in recorders || (note.category == Notification.CATEGORY_NAVIGATION && "recording" in title.lowercase())) {
            // The recorder files itself under directions and writes its time out once a second.
            val time = listOf(Notification.EXTRA_TEXT, Notification.EXTRA_TITLE)
                .firstNotNullOfOrNull { name -> extras.getCharSequence(name)?.let { readClockText(it.toString()) } }
            return LiveInfo(LiveKind.Record, 0L, false, null, null, null, time)
        }
        val ticking = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) && note.`when` > 0L
        if (packageName in voiceRecorders) {
            val time = if (ticking) null else listOf(Notification.EXTRA_TEXT, Notification.EXTRA_TITLE)
                .firstNotNullOfOrNull { name -> extras.getCharSequence(name)?.let { readClockText(it.toString()) } }
            return LiveInfo(LiveKind.Record, if (ticking) note.`when` else 0L, false, null, null, null, time, voice = true)
        }
        val most = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val known = most > 0 && !extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        // An order or a ride, which says so in words only.
        val carrier = Deliveries.carries(packageName, name)
        if ((carrier || sbn.isOngoing) && packageName !in clockApps && note.category !in setOf(Notification.CATEGORY_CALL, Notification.CATEGORY_ALARM, Notification.CATEGORY_TRANSPORT) &&
            // Some send everything as a message. One that can be answered is from a person.
            (note.category != Notification.CATEGORY_MESSAGE || carrier && note.actions.orEmpty().all { it.remoteInputs.isNullOrEmpty() })
        ) {
            val words = if (carrier) Deliveries.wordsOf(this, note) else "$title. " + extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            val errand = Deliveries.read(words, sbn.postTime, System.currentTimeMillis(), carrier, sbn.isOngoing)
            if (carrier) OrderPage.hear(packageName, sbn.postTime, words, errand != null)
            if (errand != null) {
                return LiveInfo(
                    LiveKind.Delivery, errand.due, true, if (known) extras.getInt(Notification.EXTRA_PROGRESS, 0) / most.toFloat() else null, null, null, stage = errand.stage,
                    until = sbn.postTime + Deliveries.LASTS, ride = Deliveries.rideOf(packageName, name, words)
                )
            }
        }
        val kind = when {
            note.category == Notification.CATEGORY_CALL -> LiveKind.Call
            note.category == Notification.CATEGORY_NAVIGATION -> LiveKind.Route
            // Only a clock app's own timer counts as a timer, and those were read above. An upcoming alarm is not one.
            packageName in clockApps || note.category == Notification.CATEGORY_ALARM -> return null
            ticking || known || note.category in liveKinds -> LiveKind.Progress
            else -> return null
        }
        fun button(name: String): PendingIntent? = runCatching { extras.getParcelable<PendingIntent>(name) }.getOrNull()
        return LiveInfo(
            kind = kind,
            base = if (ticking) note.`when` else 0L,
            countsDown = extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false),
            progress = if (known) extras.getInt(Notification.EXTRA_PROGRESS, 0) / most.toFloat() else null,
            answer = button("android.answerIntent"),
            hangUp = button("android.hangUpIntent") ?: button("android.declineIntent")
        )
    }

    private fun ownerName(name: String, user: UserHandle?): String =
        if (user == null) name else name + "#" + getSystemService(UserManager::class.java).getSerialNumberForUser(user)

    private fun appArt(name: String, user: UserHandle? = null): Pair<String, ImageBitmap?> = synchronized(icons) {
        icons.getOrPut(ownerName(name, user)) {
            runCatching {
                val info = if (user == null) {
                    packageManager.getApplicationInfo(name, 0)
                } else {
                    getSystemService(LauncherApps::class.java).getApplicationInfo(name, 0, user)
                }
                // The very picture the Home Screen uses, when the app has one there.
                val known = LauncherState.everyApp.firstOrNull { ownerOf(it.key) == ownerName(name, user) }?.icon
                packageManager.getApplicationLabel(info).toString() to (known ?: run {
                    val icon = iconsOf(name, null, LauncherState.prefs.uniformIcons, ICON_STYLE_DEFAULT) { packageManager.getApplicationIcon(info) }.day
                    (if (user == null) icon else icon.withWorkBadge()).asImageBitmap()
                })
            }.getOrElse { name.substringAfterLast('.') to null }
        }
    }

    private fun draw(drawable: Drawable?): ImageBitmap? =
        runCatching { drawable?.toIcon(false)?.asImageBitmap() }.getOrNull()

    /** Follows every open player, because which one is playing can change without the list changing. */
    private fun watch(next: List<MediaController>) {
        // Android tells of the same players again whenever one of them starts or stops.
        val known = watched.associateBy { it.controller.sessionToken }
        val now = next.map { known[it.sessionToken] ?: Player(it).also { new -> new.controller.registerCallback(new, main) } }
        watched.forEach { if (it !in now) it.controller.unregisterCallback(it) }
        watched = now
        PhoneFeed.recheck = { wait ->
            main.removeCallbacks(look)
            main.postDelayed(look, wait)
        }
        readMedia()
    }

    private fun readMedia() {
        val player = watched.firstOrNull { it.state.isRunning() }
            ?: watched.firstOrNull { it.controller.packageName == PhoneFeed.media?.packageName && it.data != null }
            ?: watched.firstOrNull { it.data != null }
        val current = player?.controller
        PhoneFeed.controller = current
        val data = player?.data
        val title = data?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: data?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        if (current == null || data == null || title.isNullOrBlank()) {
            PhoneFeed.play(null)
            return
        }
        val state = player.state
        val real = state.isRunning()
        val playing = PhoneFeed.shown(current.packageName, real)
        // Until the player agrees with what has been asked of it, its time is that of before, too.
        val held = PhoneFeed.media?.takeIf { playing != real && it.packageName == current.packageName && it.title == title }
        val artist = data.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: data.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE).orEmpty()
        val cover = data.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: data.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: data.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val wanted = "${current.packageName}|$title|$artist|${cover != null}"
        val sameSong = wanted == artKey
        val like = state?.customActions.orEmpty().firstOrNull { likeWords.containsMatchIn(it.action + " " + it.name) }
        val name = current.packageName
        PhoneFeed.play(Media(
            packageName = name,
            appName = PhoneFeed.media?.takeIf { it.packageName == name }?.appName.orEmpty(),
            title = title,
            artist = artist,
            art = if (sameSong) art else null,
            haze = if (sameSong) haze else null,
            tint = if (sameSong) tint else PLAIN_TINT,
            length = data.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L),
            position = held?.position ?: state?.position?.coerceAtLeast(0L) ?: 0L,
            measuredAt = held?.measuredAt ?: state?.lastPositionUpdateTime?.takeIf { it > 0L } ?: SystemClock.elapsedRealtime(),
            speed = state?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            playing = playing,
            canSeek = (state?.actions ?: 0L) and PlaybackState.ACTION_SEEK_TO != 0L,
            like = like?.let { it.action to it.name.toString() },
            // Once a song is liked, the button offers to take that back.
            liked = like != null && unlikeWords.containsMatchIn(like.action + " " + like.name)
        ))
        if (sameSong) return
        artKey = wanted
        art = null
        haze = null
        tint = PLAIN_TINT
        val link = data.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI) ?: data.getString(MediaMetadata.METADATA_KEY_ART_URI)
        runCatching {
            work.execute {
                val label = appArt(name).first
                val picture = runCatching { cover?.fitted() ?: linked(link) ?: fromNotification(name) }.getOrNull()
                val wash = runCatching {
                    picture?.let { blurred(Bitmap.createScaledBitmap(it, 48, 48, true), 4) }
                }.getOrNull()
                val colour = runCatching {
                    picture?.let {
                        val small = Bitmap.createScaledBitmap(it, 24, 24, true)
                        IntArray(24 * 24).also { all -> small.getPixels(all, 0, 24, 0, 0, 24, 24) }
                    }?.let { coverTint(it) }
                }.getOrNull() ?: PLAIN_TINT
                main.post {
                    if (artKey == wanted) {
                        art = picture?.asImageBitmap()
                        tint = colour
                        haze = wash?.asImageBitmap()
                        PhoneFeed.play(PhoneFeed.media?.copy(appName = label, art = art, haze = haze, tint = tint))
                    }
                }
            }
        }
    }

    private fun PlaybackState?.isRunning() =
        this?.state == PlaybackState.STATE_PLAYING || this?.state == PlaybackState.STATE_BUFFERING

    /** A readable copy at most 640 pixels across; covers are often stored where code cannot read them. */
    private fun Bitmap.fitted(): Bitmap {
        val plain = copy(Bitmap.Config.ARGB_8888, false)
        val longest = maxOf(plain.width, plain.height)
        if (longest <= 640) return plain
        return Bitmap.createScaledBitmap(plain, plain.width * 640 / longest, plain.height * 640 / longest, true)
    }

    /** Only covers already on the phone. Nothing is fetched for them. */
    private fun linked(link: String?): Bitmap? {
        if (link == null || !link.startsWith("content:")) return null
        return contentResolver.openInputStream(Uri.parse(link))?.use { BitmapFactory.decodeStream(it) }?.fitted()
    }

    private fun fromNotification(name: String): Bitmap? = activeNotifications.orEmpty()
        .firstOrNull { it.packageName == name && it.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) }
        ?.notification?.getLargeIcon()?.loadDrawable(this)?.toIcon(false)
}

/** Whether an app with that [name] is one of those that look after Samsung's earbuds and watches. */
internal fun ofBuds(name: String): Boolean = name.startsWith("com.samsung.accessory") || name.startsWith("com.samsung.android.app.watchmanager") || "galaxybuds" in name
