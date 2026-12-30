package com.example.glasslauncher

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke

/** The signs of a player as iOS draws them. Each is measured in fortieths of the square it stands in. */
enum class PlayerSign { Previous, Play, Pause, Next }

@Composable
fun PlayerGlyph(sign: PlayerSign, modifier: Modifier, color: Color = Color.White) {
    Canvas(modifier) {
        val u = size.minDimension / 40f
        val middle = Offset(size.width / 2f, size.height / 2f)
        when (sign) {
            PlayerSign.Next -> listOf(-16.5f, 0.2f).forEach { triangle(middle + Offset(it * u, 0f), 16.3f * u, 19f * u, 1.9f * u, color) }
            PlayerSign.Previous -> listOf(16.5f, -0.2f).forEach { triangle(middle + Offset(it * u, 0f), -16.3f * u, 19f * u, 1.9f * u, color) }
            // A triangle looks centred only when it stands a little to the right.
            PlayerSign.Play -> triangle(middle + Offset(-11.6f * u, 0f), 26.4f * u, 30f * u, 2.5f * u, color)
            PlayerSign.Pause -> listOf(-11.8f, 1.9f).forEach { left ->
                drawRoundRect(color, middle + Offset(left * u, -15f * u), Size(9.9f * u, 30f * u), CornerRadius(2.5f * u))
            }
        }
    }
}

/** Points right from [flat], the middle of its upright side, or left when [wide] is negative. Its corners are [round]. */
private fun DrawScope.triangle(flat: Offset, wide: Float, tall: Float, round: Float, color: Color) {
    val way = if (wide < 0f) -1f else 1f
    // A thick round line about a smaller triangle gives soft corners.
    val path = Path().apply {
        moveTo(flat.x + way * round, flat.y - tall / 2f + round * 1.5f)
        lineTo(flat.x + wide - way * round * 1.6f, flat.y)
        lineTo(flat.x + way * round, flat.y + tall / 2f - round * 1.5f)
        close()
    }
    drawPath(path, color, style = Fill)
    drawPath(path, color, style = Stroke(round * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
