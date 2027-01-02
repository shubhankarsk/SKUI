package com.example.glasslauncher

import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** How he is just now. */
enum class Mood(val said: String) {
    Rest("Jarvis"), Listen("Jarvis is listening"), Think("Jarvis is thinking"), Speak("Jarvis is speaking"), Glad("Jarvis is glad"), Sleep("Jarvis is asleep"), Care("Jarvis is concerned")
}

/** A point in the room, in radii of his body: to the right, down, and towards the one who looks. */
internal class Place3(val x: Float, val y: Float, val z: Float) {
    /** Turned first sideways by [yaw], then up and down by [pitch], then over by [roll]. */
    fun turned(yaw: Float, pitch: Float, roll: Float): Place3 {
        val x1 = x * cos(yaw) + z * sin(yaw)
        val z1 = -x * sin(yaw) + z * cos(yaw)
        val y2 = y * cos(pitch) + z1 * sin(pitch)
        val z2 = -y * sin(pitch) + z1 * cos(pitch)
        return Place3(x1 * cos(roll) - y2 * sin(roll), x1 * sin(roll) + y2 * cos(roll), z2)
    }
}

/**
 * Jarvis himself: a round body of dark glass with two lights for eyes, a ring of light that goes about him in a room with depth, and two small hands that belong to him
 * without being joined to him. Nothing of it is a film. Every movement is a spring on its way from how he was to how he is now, so he can change his mind in the middle of
 * one, looks where a finger is, and never does the same thing twice in quite the same way.
 */
internal class JarvisPose {
    private val now = FloatArray(COUNT)
    private val pace = FloatArray(COUNT)
    private val goal = FloatArray(COUNT)
    private var mood = Mood.Rest
    private var since = 0f
    private var poked = -10f
    /** Where the light on the ring is, and how far the ring itself has turned. */
    private var light = 0f

    /** Seconds that he has been there. */
    var time = 0f
        private set

    /** Where somebody touches him, from -1 to 1 each way, or null. */
    var finger: Offset? = null

    /** How loud he speaks at this moment, from 0 to 1. */
    var voice = 0f

    init {
        aim()
        goal.copyInto(now)
    }

    operator fun get(what: Int) = now[what]
    val lightAt get() = light

    fun be(next: Mood) {
        if (next == mood) return
        mood = next
        since = time
    }

    /** Somebody has tapped him. */
    fun poke() {
        poked = time
        pace[SQUASH] -= 3f
        pace[YAW] += if (noise(time) > 0f) 5f else -5f
    }

    /** Something between -1 and 1 that is the same for the same [at], and otherwise by chance. */
    private fun noise(at: Float): Float = sin(at * 127.1f + 311.7f).let { it * 43758.547f }.let { (it - floor(it)) * 2f - 1f }

    private fun aim() {
        val glad = mood == Mood.Glad || time - poked < 1.3f
        val t = time
        val run = t - since
        // At rest he looks about: at one thing for a few seconds, then at another, and now and then straight ahead.
        val look = floor(t / 2.7f)
        val awayX = if (noise(look) > 0.1f) noise(look + 0.3f) * 0.34f else 0f
        val awayY = if (noise(look) > 0.1f) noise(look + 0.7f) * 0.16f else 0f
        goal[OPEN] = 1f
        goal[BEND] = 0f
        goal[ROLL] = 0f
        goal[GLOW] = 0.5f
        goal[WIDE] = 1f
        goal[TILT] = 1.16f + 0.07f * sin(t * 0.5f)
        goal[LEAN] = 0.26f + 0.05f * sin(t * 0.37f)
        goal[SPIN] = 1.1f
        goal[HIGH] = -0.045f * sin(t * 1.5f)
        goal[SQUASH] = 0.012f * sin(t * 1.5f + 1.2f)
        hands(-1.34f, 0.52f, 0.25f, 1.34f, 0.52f, 0.25f)
        when {
            glad -> {
                goal[YAW] = 0.1f * sin(t * 7f)
                goal[PITCH] = -0.1f
                goal[OPEN] = 0.24f
                goal[BEND] = 1f
                goal[GLOW] = 1f
                goal[SPIN] = 3.4f
                goal[HIGH] = -0.16f * abs(sin(t * 5.6f))
                goal[SQUASH] = 0.05f * cos(t * 11.2f)
                hands(-1.28f, -0.62f + 0.16f * sin(t * 11f), 0.35f, 1.28f, -0.62f + 0.16f * sin(t * 11f + 1.4f), 0.35f)
            }
            mood == Mood.Listen -> {
                goal[YAW] = 0.16f
                goal[PITCH] = -0.05f
                goal[ROLL] = 0.13f
                goal[OPEN] = 1.16f
                goal[GLOW] = 0.72f
                goal[WIDE] = 1.06f + 0.03f * sin(t * 3.1f)
                goal[SPIN] = 1.7f
                // One hand behind what would be his ear.
                hands(-1.2f, 0.6f, 0.3f, 1.14f, -0.14f, 0.34f)
            }
            mood == Mood.Think -> {
                goal[YAW] = 0.42f + 0.08f * sin(t * 0.9f)
                goal[PITCH] = -0.34f
                goal[ROLL] = -0.07f
                goal[OPEN] = 0.78f
                goal[GLOW] = 0.85f
                goal[SPIN] = 5.2f
                goal[TILT] = 1.0f + 0.3f * sin(t * 1.3f)
                goal[LEAN] = 0.5f * sin(t * 0.8f)
                goal[WIDE] = 0.97f
                // And here at his chin.
                hands(-1.22f, 0.66f, 0.2f, 0.34f + 0.03f * sin(t * 4f), 0.86f, 0.98f)
            }
            mood == Mood.Speak -> {
                goal[YAW] = 0.13f * sin(t * 1.1f)
                goal[PITCH] = -0.03f - 0.07f * voice
                goal[ROLL] = 0.05f * sin(t * 1.9f)
                goal[OPEN] = 1f - 0.16f * voice
                goal[BEND] = 0.1f
                goal[GLOW] = 0.6f + 0.4f * voice
                goal[SPIN] = 2f
                goal[HIGH] = -0.03f - 0.07f * voice
                goal[SQUASH] = 0.04f * voice
                // They talk along.
                hands(-1.22f, 0.3f - 0.32f * voice * max(0f, sin(t * 2.3f)), 0.52f, 1.22f, 0.3f - 0.32f * voice * max(0f, -sin(t * 2.3f)), 0.52f)
            }
            mood == Mood.Sleep -> {
                goal[YAW] = 0f
                goal[PITCH] = 0.24f
                goal[ROLL] = 0.12f
                goal[OPEN] = 0.07f
                goal[GLOW] = 0.16f
                goal[SPIN] = 0.35f
                goal[WIDE] = 0.94f
                goal[HIGH] = 0.07f + 0.03f * sin(t * 0.9f)
                goal[SQUASH] = 0.022f * sin(t * 0.9f)
                hands(-0.92f, 0.94f, 0.3f, 0.92f, 0.94f, 0.3f)
            }
            mood == Mood.Care -> {
                goal[YAW] = 0f
                goal[PITCH] = 0.07f
                goal[ROLL] = -0.1f
                goal[OPEN] = 0.8f
                goal[BEND] = -0.5f
                goal[GLOW] = 0.45f
                hands(-0.52f, 0.9f, 0.8f, 0.52f, 0.9f, 0.8f)
            }
            else -> {
                goal[YAW] = awayX
                goal[PITCH] = awayY
                goal[ROLL] = awayX * 0.16f
                // He says hello when he comes.
                if (run < 2.1f && time < 2.6f) hands(-1.34f, 0.52f, 0.25f, 1.3f + 0.12f * sin(t * 13f), -0.5f, 0.4f)
            }
        }
        finger?.let {
            goal[YAW] = it.x * 0.62f
            goal[PITCH] = it.y * 0.5f
        }
        // Nobody keeps his eyes open for long.
        if (!glad && mood != Mood.Sleep) {
            val round = floor(t / 3.4f)
            val at = t - round * 3.4f - (1f + noise(round + 0.11f))
            val twice = noise(round + 0.47f) > 0.55f
            if (at in 0f..0.11f || twice && at in 0.24f..0.34f) goal[OPEN] = 0.03f
        }
    }

    private fun hands(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float) {
        goal[LEFT] = x1
        goal[LEFT + 1] = y1
        goal[LEFT + 2] = z1
        goal[RIGHT] = x2
        goal[RIGHT + 1] = y2
        goal[RIGHT + 2] = z2
    }

    /** Goes on by [seconds]. */
    fun step(seconds: Float) {
        var left = seconds.coerceIn(0f, 0.1f)
        while (left > 0f) {
            val dt = minOf(left, 0.008f)
            left -= dt
            time += dt
            aim()
            for (i in 0 until COUNT) {
                val (stiff, damp) = springs[i]
                pace[i] += (stiff * (goal[i] - now[i]) - damp * pace[i]) * dt
                now[i] += pace[i] * dt
            }
            light += now[SPIN] * dt
        }
    }

    companion object {
        const val YAW = 0
        const val PITCH = 1
        const val ROLL = 2
        /** How far his eyes are open, and how much they are bent: 1 for a smile. */
        const val OPEN = 3
        const val BEND = 4
        const val GLOW = 5
        /** The ring: how wide it is, how far it leans towards the one who looks, how far to the side, and how fast its light goes round. */
        const val WIDE = 6
        const val TILT = 7
        const val LEAN = 8
        const val SPIN = 9
        /** How high he floats, and how much he is pressed flat. */
        const val HIGH = 10
        const val SQUASH = 11
        const val LEFT = 12
        const val RIGHT = 15
        private const val COUNT = 18

        /** How hard each of them is pulled and how much it is held back. The eyes are quick, the hands trail a little. */
        private val springs = Array(COUNT) { i ->
            when (i) {
                OPEN -> 900f to 46f
                BEND -> 260f to 26f
                YAW, PITCH, ROLL -> 90f to 14f
                SQUASH -> 240f to 11f
                HIGH -> 160f to 20f
                in LEFT..RIGHT + 2 -> 110f to 13.5f
                else -> 30f to 10f
            }
        }
    }
}

private val GlassDark = Color(0xFF0A0F1B)
private val GlassMid = Color(0xFF26345A)
private val GlassLit = Color(0xFF7C97DC)
private val Beam = Color(0xFFBFD9FF)

/** Draws him as [pose] has him, with a body of [radius] pixels round [middle]. */
internal class JarvisArtist {
    private val path = Path()

    /** Where a point of the room is seen. What is nearer is larger and further out. */
    private fun DrawScope.seen(p: Place3, middle: Offset, radius: Float): Offset {
        val near = 5.2f / (5.2f - p.z)
        return Offset(middle.x + p.x * radius * near, middle.y + p.y * radius * near)
    }

    fun DrawScope.jarvis(pose: JarvisPose, at: Offset, radius: Float) {
        val high = pose[JarvisPose.HIGH]
        val middle = at + Offset(0f, high * radius)
        val glow = pose[JarvisPose.GLOW].coerceIn(0f, 1.2f)
        // What he stands over gets darker the lower he floats.
        val ground = at + Offset(0f, radius * 1.62f)
        val shade = (0.5f + high).coerceIn(0.2f, 0.7f)
        scale(1f, 0.2f, ground) { drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = shade), Color.Transparent), ground, radius * (1.15f - high * 0.5f)), radius * (1.15f - high * 0.5f), ground) }
        drawCircle(Brush.radialGradient(listOf(Color(0xFF5E8BFF).copy(alpha = 0.34f * glow), Color(0xFF5E8BFF).copy(alpha = 0.1f * glow), Color.Transparent), middle, radius * 2.35f), radius * 2.35f, middle)

        val left = Place3(pose[JarvisPose.LEFT], pose[JarvisPose.LEFT + 1] + high, pose[JarvisPose.LEFT + 2])
        val right = Place3(pose[JarvisPose.RIGHT], pose[JarvisPose.RIGHT + 1] + high, pose[JarvisPose.RIGHT + 2])
        ring(pose, middle, radius, front = false)
        listOf(left, right).filter { it.z < 0f }.forEach { hand(it, at, radius, glow) }
        body(pose, middle, radius, glow)
        ring(pose, middle, radius, front = true)
        listOf(left, right).filter { it.z >= 0f }.sortedBy { it.z }.forEach { hand(it, at, radius, glow) }
    }

    /** The place on the ring at [turn], and where its light is. */
    private fun onRing(pose: JarvisPose, turn: Float): Place3 {
        // It trembles with his voice, in waves that run along it.
        val wave = 1f + 0.036f * pose.voice * sin(turn * 6f + pose.time * 13f)
        val wide = 1.52f * pose[JarvisPose.WIDE] * wave
        return Place3(cos(turn) * wide, sin(turn) * wide, 0f).turned(0f, pose[JarvisPose.TILT], pose[JarvisPose.LEAN])
    }

    /** Where the ring is seen now, from its light backwards, and how near each place is. */
    private val ringX = FloatArray(PARTS * 3 + 1)
    private val ringY = FloatArray(PARTS * 3 + 1)
    private val ringZ = FloatArray(PARTS * 3 + 1)

    /**
     * The part of the ring from its light [far] places back, as one band without a seam, and only what is in front or behind. [thick] says how wide it is at a place.
     */
    private fun band(far: Float, front: Boolean, thick: (Float, Float) -> Float): Boolean {
        path.reset()
        var any = false
        var i = 0
        val last = ceil(far).toInt().coerceAtMost(ringX.size - 1)
        while (i < last) {
            // A run of places on the same side of him.
            while (i < last && (ringZ[i] >= 0f) != front && (ringZ[i + 1] >= 0f) != front) i++
            if (i >= last) break
            var size = 0
            fun add(at: Float) {
                val k = at.toInt().coerceAtMost(last - 1)
                val part = at - k
                edgeX[size] = ringX[k] + (ringX[k + 1] - ringX[k]) * part
                edgeY[size] = ringY[k] + (ringY[k + 1] - ringY[k]) * part
                edgeW[size] = thick(at, ringZ[k] + (ringZ[k + 1] - ringZ[k]) * part) / 2f
                size++
            }
            fun side(k: Int) = k + ringZ[k] / (ringZ[k] - ringZ[k + 1])
            if ((ringZ[i] >= 0f) != front) add(side(i)) else add(i.toFloat())
            i++
            while (i < last && (ringZ[i] >= 0f) == front) { add(i.toFloat()); i++ }
            // It ends where it goes round him, or where the band ends.
            if (i == last && (ringZ[i] >= 0f) == front) add(minOf(far, last.toFloat())) else if ((ringZ[i] >= 0f) != front) add(side(i - 1))
            if (size < 2) continue
            any = true
            for (way in 0 until size * 2) {
                val k = if (way < size) way else size * 2 - 1 - way
                val p = maxOf(0, k - 1)
                val q = minOf(size - 1, k + 1)
                val dx = edgeX[q] - edgeX[p]
                val dy = edgeY[q] - edgeY[p]
                val long = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
                val out = if (way < size) edgeW[k] / long else -edgeW[k] / long
                if (way == 0) path.moveTo(edgeX[k] - dy * out, edgeY[k] + dx * out) else path.lineTo(edgeX[k] - dy * out, edgeY[k] + dx * out)
            }
            path.close()
        }
        return any
    }

    private val edgeX = FloatArray(PARTS * 3 + 4)
    private val edgeY = FloatArray(PARTS * 3 + 4)
    private val edgeW = FloatArray(PARTS * 3 + 4)

    private fun DrawScope.ring(pose: JarvisPose, middle: Offset, radius: Float, front: Boolean) {
        val parts = ringX.size - 1
        val step = 2f * PI.toFloat() / parts
        val glow = pose[JarvisPose.GLOW].coerceIn(0.1f, 1.1f)
        for (i in 0..parts) onRing(pose, pose.lightAt - i * step).let { p ->
            val at = seen(p, middle, radius)
            ringX[i] = at.x
            ringY[i] = at.y
            ringZ[i] = p.z
        }
        fun wide(z: Float) = radius * (0.022f + 0.028f * (0.5f + z / 3f))
        fun strong(z: Float) = (0.16f + 0.26f * (0.5f + z / 3f)) * (0.5f + glow * 0.5f)
        // How near it is changes evenly across the screen, so one gradient shows it. Two places a quarter apart tell which way.
        val x1 = ringX[0] - middle.x
        val y1 = ringY[0] - middle.y
        val x2 = ringX[parts / 4] - middle.x
        val y2 = ringY[parts / 4] - middle.y
        val flat = x1 * y2 - x2 * y1
        val blue = Color(0xFF6F9CF5)
        if (band(parts.toFloat(), front) { _, z -> wide(z) }) {
            if (abs(flat) < radius * radius * 0.05f) drawPath(path, blue.copy(alpha = strong(if (front) 0.8f else -0.8f))) else {
                val gx = (ringZ[0] * y2 - ringZ[parts / 4] * y1) / flat
                val gy = (ringZ[parts / 4] * x1 - ringZ[0] * x2) / flat
                val much = (gx * gx + gy * gy).coerceAtLeast(1e-9f)
                val way = Offset(gx, gy) / much * 1.5f
                drawPath(path, Brush.linearGradient(listOf(blue.copy(alpha = strong(-1.5f)), blue.copy(alpha = strong(1.5f))), middle - way, middle + way))
            }
        }
        // The light draws a tail behind it: coats that reach less and less far back, one over the other.
        val coats = if (radius > LARGE) 30 else 10
        for (coat in 1..coats) {
            val gone = -ln((coat - 0.5f) / coats) / 1.25f
            val over = 1f - (1f - 0.9f * coat / coats) / (1f - 0.9f * (coat - 1f) / coats)
            if (band((gone / step).coerceAtMost(parts.toFloat()), front) { at, z -> wide(z) + radius * 0.03f * exp(-at * step * 1.25f) }) drawPath(path, blue.copy(alpha = over))
        }
        val lamp = onRing(pose, pose.lightAt)
        if (lamp.z >= 0f == front) {
            val spot = seen(lamp, middle, radius)
            val large = radius * (0.4f + 0.1f * lamp.z)
            drawCircle(Brush.radialGradient(listOf(Beam.copy(alpha = 0.85f), Color(0xFF6F9CF5).copy(alpha = 0.28f), Color.Transparent), spot, large), large, spot)
            drawCircle(Color.White, radius * (0.062f + 0.016f * lamp.z), spot)
        }
    }

    private fun DrawScope.body(pose: JarvisPose, middle: Offset, radius: Float, glow: Float) {
        val flat = pose[JarvisPose.SQUASH].coerceIn(-0.3f, 0.3f)
        scale(1f + flat * 0.7f, 1f - flat, middle + Offset(0f, radius)) {
            // Lit from above on the left, dark on the other side.
            drawCircle(
                Brush.radialGradient(0f to GlassLit, 0.22f to Color(0xFF4B62A2), 0.58f to GlassMid, 1f to GlassDark, center = middle + Offset(-radius * 0.36f, -radius * 0.46f), radius = radius * 1.72f), radius, middle
            )
            // The light on the ring shines on him as it goes by.
            val lamp = onRing(pose, pose.lightAt)
            val falls = ((lamp.z + 0.55f) / 1.6f).coerceIn(0f, 1f)
            if (falls > 0.01f) {
                val long = sqrt(lamp.x * lamp.x + lamp.y * lamp.y + lamp.z * lamp.z).coerceAtLeast(0.01f)
                val spot = middle + Offset(lamp.x / long, lamp.y / long) * (radius * 0.84f)
                path.reset()
                path.addOval(Rect(middle.x - radius, middle.y - radius, middle.x + radius, middle.y + radius))
                clipPath(path) { drawCircle(Brush.radialGradient(listOf(Beam.copy(alpha = 0.62f * falls), Color(0xFF6F9CF5).copy(alpha = 0.2f * falls), Color.Transparent), spot, radius * 0.95f), radius * 0.95f, spot) }
            }
            // Glass is brightest where it is looked at from the side.
            drawCircle(Brush.radialGradient(0f to Color.Transparent, 0.78f to Color.Transparent, 0.94f to Color(0xFF8FB2FF).copy(alpha = 0.2f + 0.16f * glow), 1f to Color(0xFFCFE0FF).copy(alpha = 0.42f), center = middle, radius = radius), radius, middle)
            eyes(pose, middle, radius, glow)
            // What it reflects: a soft window above, and the floor below.
            val shine = middle + Offset(-radius * 0.34f, -radius * 0.62f)
            scale(1f, 0.52f, shine) { drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.62f), Color.White.copy(alpha = 0.12f), Color.Transparent), shine, radius * 0.42f), radius * 0.42f, shine) }
            val floor = middle + Offset(radius * 0.18f, radius * 0.86f)
            scale(1f, 0.24f, floor) { drawCircle(Brush.radialGradient(listOf(Color(0xFF9FC0FF).copy(alpha = 0.3f), Color.Transparent), floor, radius * 0.6f), radius * 0.6f, floor) }
        }
    }

    /** They lie on the round of his body and turn with it, so that they get narrower towards its edge. */
    private fun DrawScope.eyes(pose: JarvisPose, middle: Offset, radius: Float, glow: Float) {
        val open = pose[JarvisPose.OPEN].coerceIn(0.03f, 1.3f)
        val bend = pose[JarvisPose.BEND]
        val wide = 0.125f
        val tall = 0.235f * open
        val round = if (radius > LARGE) ROUND * 4 else ROUND
        for (side in intArrayOf(-1, 1)) {
            fun outline(more: Float) {
                path.reset()
                for (i in 0 until round) {
                    val a = i * 2f * PI.toFloat() / round
                    // Something between a circle and a rectangle: upright and round at both ends.
                    fun soft(v: Float) = if (v < 0f) -(-v).pow(0.72f) else v.pow(0.72f)
                    val u = soft(cos(a)) * (wide * (1f + 0.62f * bend.coerceAtLeast(0f)) + more)
                    val v = soft(sin(a)) * (tall + more) - bend * 0.13f * cos((u / (wide * 1.62f + more)).coerceIn(-1f, 1f) * 1.5f)
                    val yaw = side * 0.33f + u
                    val up = -0.03f + v
                    val p = Place3(sin(yaw) * cos(up), sin(up), cos(yaw) * cos(up)).turned(pose[JarvisPose.YAW], pose[JarvisPose.PITCH], pose[JarvisPose.ROLL])
                    val at = Offset(middle.x + p.x * radius, middle.y + p.y * radius)
                    if (i == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
                }
                path.close()
            }
            // Their shine, in so many coats that it fades out softly.
            val coats = if (radius > LARGE) 14 else 4
            for (coat in 0 until coats) {
                val inward = (coat + 1f) / coats
                outline(0.15f * (1f - coat / coats.toFloat()))
                drawPath(path, Color(0xFF86B0FF).copy(alpha = (0.5f + 0.25f * glow) * 2f * inward / coats))
            }
            outline(0f)
            drawPath(path, Brush.verticalGradient(listOf(Color.White, Color(0xFFCFE2FF)), middle.y - radius * 0.35f, middle.y + radius * 0.35f))
        }
    }

    private fun DrawScope.hand(p: Place3, middle: Offset, radius: Float, glow: Float) {
        val near = 5.2f / (5.2f - p.z)
        val spot = seen(p, middle, radius)
        val large = radius * 0.215f * near
        if (p.z > 0.5f) drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.34f), Color.Transparent), spot + Offset(0f, large * 0.4f), large * 1.5f), large * 1.5f, spot + Offset(0f, large * 0.4f))
        drawCircle(Brush.radialGradient(0f to Color(0xFF93ABE8), 0.4f to Color(0xFF3A4E86), 1f to GlassDark, center = spot + Offset(-large * 0.34f, -large * 0.42f), radius = large * 1.6f), large, spot)
        drawCircle(Brush.radialGradient(0f to Color.Transparent, 0.74f to Color.Transparent, 1f to Color(0xFFA9C6FF).copy(alpha = 0.3f + 0.25f * glow), center = spot, radius = large), large, spot)
        drawCircle(Color.White.copy(alpha = 0.6f), large * 0.17f, spot + Offset(-large * 0.36f, -large * 0.46f))
    }

    private companion object {
        const val PARTS = 72
        const val ROUND = 22

        /** From this size of his body on, in pixels. */
        const val LARGE = 130f
    }
}

/**
 * Jarvis, as large as there is room. [voice] says how loud he speaks just now. He follows a finger with his eyes, and likes to be tapped. He stands still in Low Power Mode, and
 * whenever he cannot be seen.
 */
@Composable
internal fun JarvisBody(mood: Mood, modifier: Modifier = Modifier, lively: Boolean = true, voice: () -> Float = { 0f }, onPoke: (() -> Unit)? = null) {
    val context = LocalContext.current
    val pose = remember { JarvisPose() }
    val artist = remember { JarvisArtist() }
    var frame by remember { mutableLongStateOf(0L) }
    val loud by rememberUpdatedState(voice)
    val latestPoke by rememberUpdatedState(onPoke)
    val seen = rememberSeen()
    LaunchedEffect(mood) {
        pose.be(mood)
        frame++
    }
    LaunchedEffect(lively) {
        val saves = runCatching { context.getSystemService(PowerManager::class.java).isPowerSaveMode }.getOrDefault(false)
        var before = withFrameNanos { it }
        // Without the life in it there is still the way from one mood to the next.
        while (true) {
            if (!lively || saves) {
                repeat(90) {
                    withFrameNanos { pose.step((it - before) / 1e9f); before = it }
                    frame++
                }
                return@LaunchedEffect
            }
            seen.awaited()
            withFrameNanos { now ->
                pose.voice = loud()
                pose.step((now - before) / 1e9f)
                before = now
            }
            frame++
        }
    }
    Canvas(
        modifier.semantics { contentDescription = mood.said }.then(
            if (onPoke == null) Modifier else Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun look(at: Offset) { pose.finger = Offset((at.x / size.width * 2f - 1f).coerceIn(-1f, 1f), (at.y / size.height * 2f - 1f).coerceIn(-1f, 1f)) }
                    look(down.position)
                    var moved = false
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                        if (!change.pressed) {
                            if (!moved && !change.isConsumed) {
                                pose.poke()
                                latestPoke?.invoke()
                            }
                            break
                        }
                        look(change.position)
                    }
                    pose.finger = null
                }
            }
        )
    ) {
        frame
        // His ring and his hands reach out further than his body does.
        val radius = minOf(size.width / 3.7f, size.height / 3.5f)
        with(artist) { jarvis(pose, Offset(size.width / 2f, size.height * 0.46f), radius) }
    }
}
