package com.example.glasslauncher

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.math.max

/** The strip of the screen a subject may stand in front of the clock in, as shares of its height. */
const val CUT_TOP = 0.06f
const val CUT_FOOT = 0.62f
/** Where the second look at a photo begins. */
private const val NEAR_TOP = 0.12f

/** The picture of a lock screen, cut to this screen, and what the glass on it needs. */
class LockLook(
    val of: String, val photo: ImageBitmap, val backdrop: Bitmap, val soft: Bitmap, val frosted: Bitmap, val light: Float,
    /** The subject alone, from [CUT_TOP] to [CUT_FOOT] of the screen, where the photo has one that may stand in front of the clock. */
    val cut: ImageBitmap?,
    /** The colors that stand out in it. */
    val colors: List<Int>
)

/** All lock screens, which of them is on, and their pictures. */
object LockDesigns {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences

    var all by mutableStateOf(listOf(LockDesign(1L)))
        private set
    private var chosen by mutableLongStateOf(1L)
    /** Which photo of a shuffled lock screen is up. */
    private var turn by mutableIntStateOf(0)
    private var turnedAt = 0L

    /** The one that is on. A Focus may have one of its own. */
    val now: LockDesign get() = Focuses.now?.let { on -> all.firstOrNull { it.focus == on.id } } ?: all.firstOrNull { it.id == chosen } ?: all.first()

    /** The picture of [now], or nothing while it is made and where the phone's own wallpaper shows. */
    var look by mutableStateOf<LockLook?>(null)
        private set

    /** What Home's picture was made from. */
    private var onHome by mutableStateOf("")

    /** Home shows the very picture of the lock screen by now. */
    val sameOnHome: Boolean get() = LauncherState.wallpaper != null && now.home == HomeSide.Pair && !(now.homeCrop && now.scene.hasPhoto) && (now.scene == Scene.Home || onHome == homeKey(now))

    /** How high this screen is for its width. */
    var tall by mutableFloatStateOf(2.17f)
        private set
    /** How many pixels wide the pictures for the whole screen are. */
    var wide = 1080
        private set

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        app = context.applicationContext
        prefs = app.notes("skui_lock")
        measure(app)
        val saved = prefs.getString("all", null)?.split('\n')?.mapNotNull { LockDesign.of(it) }.orEmpty()
        // The compact clock was a setting of its own before.
        all = saved.ifEmpty { listOf(LockDesign(1L, tiny = LauncherState.prefs.compactClock)) }
        chosen = prefs.getLong("chosen", all.first().id)
        turn = prefs.getInt("turn", 0)
        turnedAt = prefs.getLong("turned", 0L)
        onHome = prefs.getString("home", "").orEmpty()
        lastSky = prefs.getString("sky", null) ?: lastSky
        refresh()
        thread {
            // Photos that no lock screen shows any more.
            val used = used()
            folder().listFiles()?.forEach {
                // What was seen on a second look belongs to a photo as it lies on the screen. It is small, and goes after a month.
                val old = System.currentTimeMillis() - it.lastModified()
                if (if (it.name.endsWith(".near")) old > 30L * 86_400_000L else it.name.removeSuffix(".who") !in used && old > 3_600_000L) it.delete()
            }
        }
    }

    private fun used() = all.flatMap { it.photos + it.homePhoto }.toSet()

    fun measure(context: Context) {
        val screen = context.resources.displayMetrics
        val across = minOf(screen.widthPixels, screen.heightPixels)
        // On the lock screen the bars belong to the picture, so what Android calls the screen may be a little short.
        val down = maxOf(screen.widthPixels, screen.heightPixels)
        if (across <= 0) return
        wide = across.coerceAtMost(1440)
        tall = maxOf(down / across.toFloat(), 1.2f)
    }

    /** Tells how large the screen turned out to be. */
    fun measured(width: Int, height: Int) {
        if (width <= 0 || height <= width) return
        val ratio = height / width.toFloat()
        if (kotlin.math.abs(ratio - tall) < 0.004f && wide == width.coerceAtMost(1440)) return
        tall = ratio
        wide = width.coerceAtMost(1440)
        refresh()
    }

    private fun save() = prefs.edit().putString("all", all.joinToString("\n") { it.text() }).putLong("chosen", chosen).apply()

    /** Looks whether a Focus asks for another lock screen, or the weather for another picture. */
    fun heed() {
        if (!::prefs.isInitialized) return
        toHome()
        refresh()
    }

    /** The phone has been locked: a shuffled lock screen may turn to its next photo. */
    fun locked() {
        val one = now
        if (one.scene != Scene.Shuffle) return
        val hour = 3_600_000L
        val due = when (one.every) {
            1 -> true
            2 -> System.currentTimeMillis() / hour != turnedAt / hour
            3 -> java.time.LocalDate.now().toEpochDay() != turnedAt
            else -> false
        }
        if (due) next()
    }

    /** A tap on the lock screen. Says whether it meant anything. */
    fun tapped(): Boolean {
        val one = now
        if (one.scene != Scene.Shuffle || one.every != 0) return false
        next()
        return true
    }

    private fun next() {
        val one = now
        if (one.photos.size < 2) return
        turn = (turn + 1) % one.photos.size
        turnedAt = if (one.every == 3) java.time.LocalDate.now().toEpochDay() else System.currentTimeMillis()
        prefs.edit().putInt("turn", turn).putLong("turned", turnedAt).apply()
        if (one.home == HomeSide.Pair || one.home == HomeSide.Blur) toHome()
        refresh()
    }

    fun put(design: LockDesign, on: Boolean) {
        val next = if (all.any { it.id == design.id }) all.map { if (it.id == design.id) design else it } else all + design
        // Only one can belong to a Focus.
        all = if (design.focus.isNotEmpty()) next.map { if (it.id != design.id && it.focus == design.focus) it.copy(focus = "") else it } else next
        if (on) chosen = design.id
        save()
        toHome()
        refresh()
    }

    fun choose(id: Long) {
        if (all.none { it.id == id }) return
        chosen = id
        save()
        toHome()
        refresh()
    }

    /** The last one stays, as there always has to be one. */
    fun remove(id: Long) {
        if (all.size < 2) return
        val gone = all.firstOrNull { it.id == id } ?: return
        all = all.filter { it.id != id }
        if (chosen == id) chosen = all.first().id
        save()
        toHome()
        refresh()
        val used = used()
        (gone.photos + gone.homePhoto).filter { it.isNotEmpty() && it !in used }.forEach { name ->
            photo(name).delete()
            File(folder(), "$name.who").delete()
        }
    }

    private fun folder() = File(app.filesDir, "lock").apply { mkdirs() }
    private fun photo(name: String) = File(folder(), name)

    /** Before there is a second lock screen the first has to own its photo, or it would change along with Home's. Not for the main thread. */
    fun settle() {
        val old = all.firstOrNull { it.scene == Scene.Home } ?: return
        val path = LauncherState.store.wallpaperPath ?: return
        val name = UUID.randomUUID().toString() + ".jpg"
        if (runCatching { File(path).copyTo(photo(name), overwrite = true) }.isFailure) return
        val own = old.copy(scene = Scene.Photo, photos = listOf(name))
        main.post {
            if (all.none { it.id == old.id && it.scene == Scene.Home }) return@post
            all = all.map { if (it.id == old.id) own else it }
            // Home has this photo already.
            if (now.id == own.id) {
                onHome = homeKey(own)
                prefs.edit().putString("home", onHome).apply()
            }
            save()
            refresh()
        }
    }

    /** Takes a photo in, upright and no larger than needed, and says its name. Not for the main thread. */
    fun takeIn(uri: Uri): String? = if (Stored.full(app)) null else runCatching {
        // Enough to be made half as large again on this screen, but never more than ten million points.
        fun shrink(w: Int, h: Int): Double =
            minOf(max(1.5 * wide / w, 1.5 * wide * tall / h), kotlin.math.sqrt(1.0e7 / (w.toDouble() * h)), 1.0)
        val picture = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val by = shrink(info.size.width, info.size.height)
                if (by < 1.0) decoder.setTargetSize((info.size.width * by).toInt().coerceAtLeast(1), (info.size.height * by).toInt().coerceAtLeast(1))
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            app.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
            val options = BitmapFactory.Options().apply { inSampleSize = (1.0 / shrink(bounds.outWidth, bounds.outHeight)).toInt().coerceAtLeast(1) }
            val lying = app.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) }!!
            val turned = app.contentResolver.openInputStream(uri)!!.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
            val degrees = when (turned) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees == 0f) lying else Bitmap.createBitmap(lying, 0, 0, lying.width, lying.height, Matrix().apply { postRotate(degrees) }, true)
        }
        val name = UUID.randomUUID().toString() + ".jpg"
        FileOutputStream(photo(name)).use { picture.compress(Bitmap.CompressFormat.JPEG, 93, it) }
        name
    }.getOrNull()

    /** The whole photo of that name with nothing cut off, not much larger than [across] by [high] needs. Not for the main thread. */
    fun whole(name: String, across: Int, high: Int): Bitmap? = decode(photo(name).path, across, high)

    private fun decode(path: String, across: Int, high: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val times = minOf(bounds.outWidth / across.coerceAtLeast(1), bounds.outHeight / high.coerceAtLeast(1)).coerceAtLeast(1)
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit(times) })
    }.getOrNull()

    /** [whole] in the style of [design]. */
    fun styled(design: LockDesign, name: String, across: Int): Bitmap? {
        val plain = whole(name, across, (across * tall).toInt()) ?: return null
        if (design.style == 0) return plain
        val pixels = IntArray(plain.width * plain.height)
        plain.getPixels(pixels, 0, plain.width, 0, 0, plain.width, plain.height)
        restyle(pixels, design.style, design.hue)
        return Bitmap.createBitmap(pixels, plain.width, plain.height, Bitmap.Config.ARGB_8888)
    }

    /** The weather as the last answer had it, which also stands for the next one until that comes. */
    private fun sky(): String {
        val now = Skies.last(LauncherState.prefs.siriCity)?.let { "${it.code}|${it.daylight}" } ?: return lastSky
        if (now != lastSky) {
            lastSky = now
            prefs.edit().putString("sky", now).apply()
        }
        return now
    }

    private var lastSky = "2|true"

    private fun hourNow() = java.time.LocalTime.now().hour

    /** Home is in sight again. A picture that goes with the time of day may be of another hour by now. */
    fun hourly() {
        if (!::prefs.isInitialized || !now.follows) return
        toHome()
        refresh()
    }

    private fun keyOf(design: LockDesign) = design.picture(turn % max(1, design.photos.size), sky(), hourNow())

    /** Pictures that were made lately, the one used last at the end. */
    private val kept = LinkedHashMap<String, LockLook>(8, 0.75f, true)

    private fun keep(look: LockLook) = synchronized(kept) {
        kept[look.of] = look
        fun bytes(of: LockLook) = 4L * (of.photo.width * of.photo.height + of.backdrop.width * of.backdrop.height + (of.cut?.let { it.width * it.height } ?: 0))
        while (kept.size > 1 && kept.values.sumOf { bytes(it) } > 64_000_000L) kept.remove(kept.keys.first())
    }

    /** Gives back all of them but the one that is shown, when the phone needs the room. They are made again when they are asked for. */
    fun ease() = synchronized(kept) { kept.values.removeAll { it !== look } }

    /** Groblin floods every lock screen. */
    private fun flooded() = if (LauncherState.prefs.circuit) LauncherState.prefs.circuitHue else -1

    fun name(design: LockDesign, across: Int): String = "$across|${design.depth}|${LauncherState.prefs.glassBlur}|${flooded()}|${keyOf(design)}"

    fun ready(design: LockDesign, across: Int): LockLook? = synchronized(kept) { kept[name(design, across)] }

    /**
     * Makes the picture of [design], [across] pixels wide. It takes a moment, and with [search] a few seconds more the first time
     * a photo is looked at for its subject. Not for the main thread.
     */
    fun picture(design: LockDesign, across: Int, search: Boolean = true): LockLook? {
        val of = name(design, across)
        synchronized(kept) { kept[of] }?.let { return it }
        val high = (across * tall).toInt()
        val flooded = LauncherState.prefs.circuit
        val scene = (if (flooded) Circuit.skin(app, across) else draw(design, across, high)) ?: return null
        fun scaled(width: Int) = Bitmap.createScaledBitmap(scene, width, (width * tall).toInt().coerceAtLeast(1), true)
        val frost = LauncherState.prefs.glassBlur
        val frosted = blurred(scaled(FROST_WIDE), frostFor(frost))
        val few = IntArray(frosted.width * frosted.height)
        frosted.getPixels(few, 0, frosted.width, 0, 0, frosted.width, frosted.height)
        val plain = scaled(FROST_WIDE)
        val clear = IntArray(few.size)
        plain.getPixels(clear, 0, plain.width, 0, 0, plain.width, plain.height)
        val name = shownPhoto(design)
        val mask = if (design.scene.hasPhoto && design.depth && name != null && !flooded) who(name, search) else null
        val done = LockLook(
            of, scene.asImageBitmap(), blurred(scaled(minOf(540, across)), frost), blurred(scaled(SOFT_WIDE), softFor(frost)), frosted, averageLight(few),
            if (design.scene.hasPhoto && design.depth && !flooded) cut(design, scene, mask, name, search) else null, if (design.scene.hasPhoto) outstanding(clear, 4) else emptyList()
        )
        // One without its subject, because nobody has looked for it yet, is not the final picture.
        if (done.cut != null || search || flooded || !design.scene.hasPhoto || !design.depth) keep(done)
        return done
    }

    private fun shownPhoto(design: LockDesign): String? =
        if (design.scene == Scene.Shuffle) design.photos.getOrNull(turn % max(1, design.photos.size)) else design.photos.firstOrNull()

    private fun draw(design: LockDesign, across: Int, high: Int): Bitmap? {
        val out = Bitmap.createBitmap(across, high, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        fun spread(pixels: IntArray, w: Int, h: Int) =
            canvas.drawBitmap(Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888), null, Rect(0, 0, across, high), smooth)
        val w = across / 2
        val h = high / 2
        when (design.scene) {
            Scene.Home, Scene.Photo, Scene.Shuffle -> {
                val name = shownPhoto(design)
                val path = if (name != null) photo(name).path else LauncherState.store.wallpaperPath ?: return null
                val photo = decode(path, (across * design.zoom).toInt(), (high * design.zoom).toInt()) ?: return null
                val part = cropOf(photo.width, photo.height, across, high, design.zoom, design.panX, design.panY)
                canvas.drawBitmap(
                    photo, Rect(part[0].toInt(), part[1].toInt(), (part[0] + part[2]).toInt().coerceAtMost(photo.width), (part[1] + part[3]).toInt().coerceAtMost(photo.height)),
                    Rect(0, 0, across, high), smooth
                )
                if (design.style > 0) {
                    val pixels = IntArray(across * high)
                    out.getPixels(pixels, 0, across, 0, 0, across, high)
                    restyle(pixels, design.style, design.hue)
                    out.setPixels(pixels, 0, across, 0, 0, across, high)
                }
            }
            Scene.Own -> spread(OwnWallpaper.paint(w, h, OwnWallpaper.light(design.style, design.hue, hourNow())), w, h)
            Scene.Tint -> spread(colorScene(w, h, design.hue, design.style), w, h)
            Scene.Weather -> {
                val (code, day) = sky().split('|')
                spread(skyScene(w, h, code.toIntOrNull() ?: 2, day == "true"), w, h)
            }
            Scene.Emoji -> {
                spread(colorScene(w, h, mixed(design.hue, LockDesign.WHITE, 0.28f), 0), w, h)
                val each = emojiOf(design.emoji).ifEmpty { listOf("🙂") }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
                emojiSpots(high / across.toFloat(), design.style).forEachIndexed { index, spot ->
                    paint.textSize = spot.size * across
                    val x = spot.x * across
                    val y = spot.y * across
                    canvas.save()
                    canvas.rotate(spot.turn, x, y)
                    canvas.drawText(each[index % each.size], x, y - (paint.ascent() + paint.descent()) / 2f, paint)
                    canvas.restore()
                }
            }
        }
        return out
    }

    /** Where the subject of a photo is, 320 by 320 over the whole of it, looked for once and then kept. */
    private fun who(name: String, search: Boolean): FloatArray? {
        val side = SubjectFinder.SIDE
        val file = File(folder(), "$name.who")
        runCatching { file.readBytes() }.getOrNull()?.takeIf { it.size == side * side }?.let { bytes ->
            return FloatArray(bytes.size) { (bytes[it].toInt() and 0xFF) / 255f }
        }
        if (!search) return null
        // Two at a time would only take each other's time.
        synchronized(finding) {
            if (file.exists()) return who(name, false)
            return runCatching {
                val photo = whole(name, side, side)!!
                val finder = app.assets.open("subject.bin").use { SubjectFinder(it) }
                fun find(across: Int): FloatArray {
                    val pixels = IntArray(across * across)
                    Bitmap.createScaledBitmap(photo, across, across, true).getPixels(pixels, 0, across, 0, 0, across, across)
                    return finder.find(pixels, across)
                }
                // It needs about 100 MB for a moment. A phone that cannot spare that looks at half as many points.
                val found = runCatching { find(side) }.getOrElse { enlarged(find(224), 224, side) }
                file.writeBytes(ByteArray(found.size) { (found[it] * 255f + 0.5f).toInt().toByte() })
                found
            }.getOrNull()
        }
    }

    private val finding = Any()

    /**
     * Looks again, only at the part of the screen where the clock stands. In a wide view a tower or a tree is too small beside everything else to be what the photo is
     * of, but there it is. Kept like the first, for this photo as it lies on the screen.
     */
    private fun near(design: LockDesign, scene: Bitmap, name: String?, search: Boolean): FloatArray? {
        val side = SubjectFinder.SIDE
        val own = name ?: LauncherState.store.wallpaperPath?.let { it + File(it).lastModified() } ?: return null
        val key = "$own|${design.zoom}|${design.panX}|${design.panY}|${scene.height * 100 / scene.width}".hashCode().toUInt().toString(16)
        val file = File(folder(), "$key.near")
        val top = (scene.height * NEAR_TOP).toInt()
        val high = minOf(scene.width, scene.height - top)
        val found = if (file.exists()) runCatching { file.readBytes() }.getOrNull()?.takeIf { it.size == side * side } else if (!search) null else synchronized(finding) {
            runCatching {
                val pixels = IntArray(side * side)
                Bitmap.createScaledBitmap(Bitmap.createBitmap(scene, 0, top, scene.width, high), side, side, true).getPixels(pixels, 0, side, 0, 0, side, side)
                val looked = app.assets.open("subject.bin").use { SubjectFinder(it) }.find(pixels, side)
                ByteArray(looked.size) { (looked[it] * 255f + 0.5f).toInt().toByte() }.also { file.writeBytes(it) }
            }.getOrNull()
        }
        if (found == null) return null
        val w = scene.width / 3
        val h = scene.height / 3
        return FloatArray(w * h) { i ->
            val y = (i / w + 0.5f) * 3f - top
            if (y < 0f || y >= high) 0f else {
                val row = (y / high * side).toInt().coerceIn(0, side - 1)
                val value = (found[row * side + ((i % w + 0.5f) / w * side).toInt().coerceIn(0, side - 1)].toInt() and 0xFF) / 255f
                // What is only half recognised from afar is taken for whole, and it ends softly at the foot of the part that was looked at.
                (value * 1.7f).coerceAtMost(1f) * ((high - y) / (high * 0.12f)).coerceIn(0f, 1f)
            }
        }
    }

    private fun cut(design: LockDesign, scene: Bitmap, mask: FloatArray?, name: String?, search: Boolean): ImageBitmap? {
        val side = SubjectFinder.SIDE
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        if (name != null) BitmapFactory.decodeFile(photo(name).path, bounds)
        val part = cropOf(bounds.outWidth.coerceAtLeast(1), bounds.outHeight.coerceAtLeast(1), scene.width, scene.height, design.zoom, design.panX, design.panY)
        // The mask of what is on the screen, at a third of its size.
        val w = scene.width / 3
        val h = scene.height / 3
        val seen = if (mask == null || name == null) null else FloatArray(w * h) { i ->
            val u = (part[0] + (i % w + 0.5f) / w * part[2]) / bounds.outWidth * side - 0.5f
            val v = (part[1] + (i / w + 0.5f) / h * part[3]) / bounds.outHeight * side - 0.5f
            val a = u.toInt().coerceIn(0, side - 2)
            val b = v.toInt().coerceIn(0, side - 2)
            val s = (u - a).coerceIn(0f, 1f)
            val t = (v - b).coerceIn(0f, 1f)
            val above = mask[b * side + a] * (1f - s) + mask[b * side + a + 1] * s
            val under = mask[(b + 1) * side + a] * (1f - s) + mask[(b + 1) * side + a + 1] * s
            above * (1f - t) + under * t
        }
        val small = Bitmap.createScaledBitmap(scene, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        // Where the photo is of nothing in particular, or of something far below the clock, it may still be a skyline, or have a tower that reaches into it.
        val front = seen?.takeIf { standsInFront(it, w, h) } ?: skylineMask(pixels, w, h)?.takeIf { standsInFront(it, w, h) }
            ?: near(design, scene, name, search)?.takeIf { standsInFront(it, w, h, 0.003f) } ?: return null
        val fine = refinedMask(front, w, h, pixels, w, h, max(3, w / 45))
        val top = (scene.height * CUT_TOP).toInt()
        val rows = (scene.height * (CUT_FOOT - CUT_TOP)).toInt()
        val out = IntArray(scene.width * rows)
        scene.getPixels(out, 0, scene.width, 0, top, scene.width, rows)
        for (y in 0 until rows) {
            val v = ((y + top + 0.5f) / 3f - 0.5f).coerceIn(0f, h - 1.001f)
            val b = v.toInt()
            for (x in 0 until scene.width) {
                val u = ((x + 0.5f) / 3f - 0.5f).coerceIn(0f, w - 1.001f)
                val a = u.toInt()
                val above = fine[b * w + a] + (fine[b * w + minOf(a + 1, w - 1)] - fine[b * w + a]) * (u - a)
                val low = minOf(b + 1, h - 1)
                val under = fine[low * w + a] + (fine[low * w + minOf(a + 1, w - 1)] - fine[low * w + a]) * (u - a)
                val alpha = ((above + (under - above) * (v - b)) * 255f).toInt().coerceIn(0, 255)
                val i = y * scene.width + x
                out[i] = (alpha shl 24) or (out[i] and 0xFFFFFF)
            }
        }
        return Bitmap.createBitmap(out, scene.width, rows, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    private var asked = 0
    private var wanted = ""

    /** The glass has been set differently. Whoever moves a slider changes it many times in a row, so it waits for the last. */
    fun reglaze() {
        if (!::prefs.isInitialized) return
        main.removeCallbacks(glaze)
        main.postDelayed(glaze, 350L)
    }

    private val glaze = Runnable { refresh() }

    /** Makes the picture of what is on, if it is not there yet. */
    fun refresh() {
        val design = now
        val key = "$wide|$tall|${LauncherState.prefs.glassBlur}|${flooded()}|${design.depth}|${design.id}|${keyOf(design)}|${LauncherState.store.wallpaperPath}"
        if (key == wanted) return
        wanted = key
        val request = ++asked
        val there = ready(design, wide)
        if (there != null) {
            look = there
            return
        }
        thread {
            // First the picture, then its subject, which takes longer to find.
            val quick = runCatching { picture(design, wide, search = false) }.getOrNull()
            main.post { if (request == asked) look = quick }
            if (quick == null || quick.cut != null || !design.scene.hasPhoto || !design.depth) return@thread
            val full = runCatching { picture(design, wide) }.getOrNull()
            main.post { if (request == asked && full != null) look = full }
        }
    }

    internal fun homeKey(design: LockDesign): String = when (design.home) {
        HomeSide.Pair -> "pair|" + keyOf(design.cutForHome())
        HomeSide.Blur -> "blur|${design.homeSoft}|" + keyOf(design.cutForHome())
        HomeSide.Color -> "color|" + design.homeHue
        HomeSide.Gradient -> "gradient|" + design.homeHue
        HomeSide.Photo -> "photo|" + keyOf(design.cutForHome())
    }

    /** What Home shows with [design], [across] pixels wide. Not for the main thread. */
    fun homePicture(design: LockDesign, across: Int): Bitmap? {
        val high = (across * tall).toInt()
        return when (design.home) {
            HomeSide.Pair -> draw(design.cutForHome(), across, high)
            HomeSide.Blur -> draw(design.cutForHome(), across, high)?.let { sharp ->
                val soft = blurred(Bitmap.createScaledBitmap(sharp, 180, (180 * tall).toInt(), true), 1 + (design.homeSoft * 11f).toInt())
                Bitmap.createScaledBitmap(soft, across, high, true)
            }
            HomeSide.Color -> Bitmap.createBitmap(across, high, Bitmap.Config.ARGB_8888).apply { eraseColor(design.homeHue) }
            HomeSide.Gradient -> {
                val w = across / 2
                Bitmap.createScaledBitmap(Bitmap.createBitmap(colorScene(w, high / 2, design.homeHue, 0), w, high / 2, Bitmap.Config.ARGB_8888), across, high, true)
            }
            HomeSide.Photo -> draw(design.cutForHome(), across, high)
        }
    }

    /** What Home is being given at the moment. */
    private var going = ""

    /** Gives Home the picture that goes with the lock screen that is on. */
    private fun toHome() {
        val design = now
        // What was there before lock screens could be designed stays as it is.
        if (design.scene == Scene.Home && design.home == HomeSide.Pair && !design.homeCrop) return
        val key = homeKey(design)
        if (onHome == key || going == key) return
        going = key
        thread {
            val picture = runCatching { homePicture(design, wide) }.getOrNull()
            if (picture == null) {
                main.post { going = "" }
                return@thread
            }
            val file = File(app.filesDir, "skui_home_${System.currentTimeMillis()}.jpg")
            if (runCatching { FileOutputStream(file).use { picture.compress(Bitmap.CompressFormat.JPEG, 95, it) } }.isFailure) return@thread
            main.post {
                if (now.id != design.id || homeKey(now) != key) {
                    file.delete()
                    going = ""
                    toHome()
                    return@post
                }
                prefs.edit().putString("home", key).apply()
                LauncherState.showOnHome(app, file, lasting = design.scene != Scene.Shuffle && design.scene != Scene.Weather && !design.follows) {
                    onHome = key
                    going = ""
                }
            }
        }
    }

    /** Back to the wallpaper of the phone, which Android does not let SKUI read, on the lock screen that is on and on Home. */
    fun setNone() {
        prefs.edit().remove("home").apply()
        onHome = ""
        val one = now
        put(one.copy(scene = Scene.Home, photos = emptyList(), style = 0, home = HomeSide.Pair, homeCrop = false), on = false)
    }

    /** One photo for both screens, on the lock screen that is on. This is what choosing a wallpaper in Settings does. */
    fun setPhoto(name: String) {
        val one = now
        put(one.copy(scene = Scene.Photo, photos = listOf(name), style = 0, zoom = 1f, panX = 0.5f, panY = 0.5f, home = HomeSide.Pair, homeCrop = false), on = false)
    }
}

/** The single emoji in [text], each with all that belongs to it, such as a skin tone. */
fun emojiOf(text: String): List<String> {
    val out = ArrayList<String>()
    val breaks = java.text.BreakIterator.getCharacterInstance()
    breaks.setText(text)
    var from = breaks.first()
    var to = breaks.next()
    while (to != java.text.BreakIterator.DONE) {
        val piece = text.substring(from, to)
        val first = piece.codePointAt(0)
        val joins = out.isNotEmpty() && (first == 0x200D || first == 0xFE0F || first in 0x1F3FB..0x1F3FF || out.last().endsWith("\u200D"))
        if (joins) out[out.size - 1] = out.last() + piece else if (first > 0x2000 || piece.length > 1) out.add(piece)
        from = to
        to = breaks.next()
    }
    return out.take(6)
}
