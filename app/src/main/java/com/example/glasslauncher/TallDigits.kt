package com.example.glasslauncher

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min

/**
 * The digits of the large clock, at any height. Each is drawn with one pen of the same width all the way, as straight lines and round bows, and only the straight
 * lines grow with it. A font that is pulled taller gets kinks in its bows and strokes of uneven weight, which the owner saw on his lock screen.
 *
 * The proportions are those of the clock in his recording of an iPhone: a digit 3.7 times as wide as its stroke, bows that are half circles, the waist of the 8
 * a little above its middle, and the dots at three and seven tenths of the height. The drawing is SKUI's own.
 */
internal class TallDigits(private val time: String, private val high: Float, weight: Float) {
    private val pen = high * (0.075f + 0.165f * weight.coerceIn(0f, 1f))
    private val wide = high * 0.56f + pen * 0.5f
    /** As wide as the whole time is at its smallest. */
    val width: Float = time.indices.sumOf { (room(time[it]) + if (it == time.lastIndex) 0f else gap(it)).toDouble() }.toFloat()

    private fun room(letter: Char): Float = when (letter) {
        '1' -> wide * 0.5f + pen * 0.45f
        in '0'..'9' -> wide
        else -> pen * DOT
    }

    private fun gap(at: Int): Float = if (time[at].isDigit() && time[at + 1].isDigit()) wide * 0.15f else wide * 0.14f

    /** The outline of the time, [zoom] times as large and then [extra] taller, from [left] on. */
    fun trace(into: Path, zoom: Float, extra: Float, left: Float) {
        into.reset()
        // Lines that were united do not say which of them is a hole.
        into.fillType = Path.FillType.EVEN_ODD
        var x = left
        time.forEachIndexed { at, letter ->
            val one = digit(letter, room(letter) * zoom, high * zoom + extra, pen * zoom)
            one.offset(x, 0f)
            into.addPath(one)
            x += (room(letter) + if (at == time.lastIndex) 0f else gap(at)) * zoom
        }
    }

    private fun digit(letter: Char, w: Float, h: Float, pen: Float): Path {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = pen
        paint.strokeCap = Paint.Cap.BUTT
        paint.strokeJoin = Paint.Join.MITER
        val whole = Path()
        fun draw(line: Path) {
            val body = Path()
            paint.getFillPath(line, body)
            whole.op(body, Path.Op.UNION)
        }
        val half = pen / 2f
        val l = half
        val r = w - half
        val t = half
        val b = h - half
        val bow = (r - l) / 2f
        fun bowIn(space: Float) = min(bow, space)

        /** A half circle over ([a], y) and ([c], y), its crown up or down. */
        fun Path.over(a: Float, c: Float, y: Float, tall: Float, from: Float, by: Float) = arcTo(RectF(min(a, c), y - tall, max(a, c), y + tall), from, by)
        fun ring(a: Float, top: Float, c: Float, foot: Float) = Path().apply {
            val tall = min((c - a) / 2f, (foot - top) / 2f)
            moveTo(a, top + tall)
            over(a, c, top + tall, tall, 180f, 180f)
            lineTo(c, foot - tall)
            over(a, c, foot - tall, tall, 0f, 180f)
            close()
        }
        fun boxed() {
            val box = Path()
            box.addRect(0f, 0f, w, h, Path.Direction.CW)
            whole.op(box, Path.Op.INTERSECT)
        }

        when (letter) {
            '0' -> draw(ring(l, t, r, b))
            '1' -> {
                draw(Path().apply { moveTo(r, 0f); lineTo(r, h) })
                draw(Path().apply { moveTo(r, half * 0.557f); lineTo(-pen, half * 0.557f + (r + pen) * 0.62f) })
                boxed()
            }
            '2' -> {
                val tall = bowIn((b - t) * 0.34f)
                val turn = t + tall + (b - t - tall) * 0.1f
                draw(Path().apply {
                    moveTo(l, max(t + tall, h * 0.285f))
                    lineTo(l, t + tall)
                    over(l, r, t + tall, tall, 180f, 180f)
                    lineTo(r, turn)
                    val x = l + (r - l) * 0.78f
                    val y = turn + (b - turn) * 0.38f
                    cubicTo(r, turn + (y - turn) * 0.5f, x + (x - l) * 0.16f, y - (b - y) * 0.16f, x, y)
                    // Its edge meets the corner of the line it stands on. It goes on below, and is cut off there.
                    val foot = half * 1.04f
                    val fall = h - pen - y
                    lineTo(foot - (x - foot) * pen / fall, h)
                })
                draw(Path().apply { moveTo(0f, b); lineTo(w * 0.985f, b) })
                boxed()
            }
            '3' -> {
                val waist = t + (b - t) * 0.475f
                val up = bowIn((waist - t) / 2f)
                val low = bowIn((b - waist) / 2f)
                val c = r - w * 0.025f
                val mid = (l + r) / 2f
                draw(Path().apply {
                    moveTo(l, max(t + up, h * 0.285f))
                    lineTo(l, t + up)
                    over(l, c, t + up, up, 180f, 180f)
                    lineTo(c, waist - up)
                    over(l, c, waist - up, up, 0f, 90f)
                    lineTo(w * 0.36f, waist)
                })
                draw(Path().apply {
                    moveTo(w * 0.36f, waist)
                    lineTo(mid, waist)
                    over(l, r, waist + low, low, 270f, 90f)
                    lineTo(r, b - low)
                    over(l, r, b - low, low, 0f, 180f)
                    lineTo(l, min(b - low, h * 0.715f))
                })
            }
            '4' -> {
                val bar = h * 0.745f
                val stem = w * 0.745f
                draw(Path().apply { moveTo(stem, 0f); lineTo(stem, h) })
                draw(Path().apply { moveTo(0f, bar); lineTo(w, bar) })
                val foot = half * 1.02f
                val head = stem - pen * 0.18f
                val more = (head - foot) / (bar - half)
                draw(Path().apply { moveTo(head + more * pen, -pen); lineTo(foot - more * half * 0.6f, bar - half * 0.4f) })
                boxed()
            }
            '5' -> {
                val shoulder = t + (b - t) * 0.355f
                val tall = bowIn((b - shoulder) / 2f)
                val end = max(h * 0.565f, shoulder + tall * 0.86f)
                draw(Path().apply { moveTo(w * 0.955f, t); lineTo(l + w * 0.055f, t); lineTo(l + w * 0.01f, end) })
                draw(Path().apply {
                    arcTo(RectF(l, shoulder, r, shoulder + 2f * tall), 208f, 152f)
                    lineTo(r, b - tall)
                    over(l, r, b - tall, tall, 0f, 180f)
                    lineTo(l, min(b - tall, h * 0.7f))
                })
            }
            '6', '9' -> {
                val under = t + (b - t) * 0.63f
                val tall = bowIn((under - t) / 2f)
                draw(ring(l, t, r, under))
                draw(Path().apply {
                    moveTo(r, t + tall)
                    lineTo(r, b - tall)
                    over(l, r, b - tall, tall, 0f, 180f)
                    lineTo(l, min(b - tall, h * 0.705f))
                })
                if (letter == '6') whole.transform(Matrix().apply { setScale(-1f, -1f, w / 2f, h / 2f) })
            }
            '7' -> {
                val foot = w * 0.36f
                val slope = (r - half * 0.2f - foot) / (h - t)
                draw(Path().apply { moveTo(0f, t); lineTo(r - half * 0.2f, t); lineTo(foot - slope * pen, h + pen) })
                boxed()
            }
            '8' -> {
                val waist = t + (b - t) * 0.47f
                draw(ring(l + w * 0.03f, t, r - w * 0.03f, waist))
                draw(ring(l, waist, r, b))
            }
            else -> {
                whole.addCircle(w / 2f, h * 0.295f, w / 2f, Path.Direction.CW)
                whole.addCircle(w / 2f, h * 0.71f, w / 2f, Path.Direction.CW)
            }
        }
        return whole
    }

    private companion object {
        /** How much wider the dots are than the strokes. */
        const val DOT = 1.16f
    }
}
