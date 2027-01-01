package com.example.glasslauncher

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** One layer of a picture: a shape and what it is painted with. With [line] only its outline is drawn, so wide. */
private class Coat(shape: String, val paint: Brush, val line: Float = 0f) {
    val path: Path = addPathNodes(shape).toPath()
}

private fun along(x: Float, y: Float, toX: Float, toY: Float, vararg stops: Pair<Float, Long>): Brush =
    Brush.linearGradient(*stops.map { (at, colour) -> at to Color(colour) }.toTypedArray(), start = Offset(x, y), end = Offset(toX, toY))

private fun round(x: Float, y: Float, reach: Float, vararg stops: Pair<Float, Long>): Brush =
    Brush.radialGradient(*stops.map { (at, colour) -> at to Color(colour) }.toTypedArray(), center = Offset(x, y), radius = reach)

/**
 * What brings an order, and what one is driven in: a scooter with a box and a car, seen from the side and on their way to the right. Both are drawn for SKUI, in layers
 * of shapes and not of pixels, so that they are sharp at every size. [wide] and [high] are their measures, and [nose] is where they end in front.
 */
enum class Ride(val words: String, val wide: Float, val high: Float, val nose: Float) {
    Car("Car", 300f, 108f, 290f), Bike("Scooter", 236f, 172f, 214f);

    private val coats: List<Coat> by lazy(LazyThreadSafetyMode.PUBLICATION) { if (ordinal == 0) car() else bike() }

    /** Stands on the lower edge of [scope], [left] from its side, with one of its own measures as large as [unit]. */
    internal fun draw(scope: DrawScope, left: Float, unit: Float) = with(scope) {
        translate(left, size.height - high * unit) {
            scale(unit, unit, Offset.Zero) {
                coats.forEach { if (it.line > 0f) drawPath(it.path, it.paint, style = Stroke(it.line, cap = StrokeCap.Round, join = StrokeJoin.Round)) else drawPath(it.path, it.paint) }
            }
        }
    }

    private companion object {
        fun car() = listOf(
            Coat("M20 99C20 95 80 93 150 93C220 93 282 95 282 99C282 103 220 105.500 150 105.500C80 105.500 20 103 20 99Z", round(150f, 99f, 140f, 0f to 0xB0000000, 0.7f to 0x70000000, 1f to 0x00000000)),
            Coat("M40 60L262 60L262 92L40 92Z", along(0f, 60f, 0f, 92f, 0f to 0xFF0B0C0E, 1f to 0xFF050506)),
            Coat("M13 80C9 77 8.5 69 10 61C11.5 52.5 17 48.6 29 46.6L60 42.4C77 28 98 16.4 128 14.6C161 12.8 184 18.6 206 38.6L211 42.4C241 44.4 268 50 281 59.5C289 65.5 291 73 290 80.5C289.4 85 286 87 280 87L255.5 87A23.5 23.5 0 0 0 208.5 87L91.5 87A23.5 23.5 0 0 0 44.500 87L21 87C16.500 87 14 84.500 13 80Z", along(0f, 14f, 0f, 87f, 0f to 0xFFFFFFFF, 0.34f to 0xFFF1F3F7, 0.44f to 0xFFFFFFFF, 0.6f to 0xFFD6DAE2, 0.8f to 0xFFA9AFBB, 1f to 0xFF7C828E)),
            Coat("M22 53C60 47 140 45 206 47C238 48 266 53 280 62C262 57 236 54 206 53C140 50.500 70 52 22 58Z", along(20f, 0f, 280f, 0f, 0f to 0x00FFFFFF, 0.3f to 0xE0FFFFFF, 0.75f to 0xD0FFFFFF, 1f to 0x00FFFFFF)),
            Coat("M91.500 87L208.500 87L206.500 80L93.500 80Z", along(0f, 80f, 0f, 87f, 0f to 0xFF5E646F, 1f to 0xFF2A2D33)),
            Coat("M71 42.600C86 30 104 22.400 128 21C157 19.500 176 24 195.500 40.500L196.800 43.600L73 45.600Z", along(0f, 20f, 0f, 46f, 0f to 0xFF3A4250, 0.5f to 0xFF1B2029, 1f to 0xFF0D1015)),
            Coat("M84 35C97 27 111 23 128 22C137 21.600 145 21.700 152 22.400L118 45L74 45.500Z", along(74f, 22f, 140f, 46f, 0f to 0x10FFFFFF, 0.6f to 0x42FFFFFF, 1f to 0x08FFFFFF)),
            Coat("M126 20.500L133 20.200L135.500 44.800L127.500 45Z", along(0f, 20f, 0f, 45f, 0f to 0xFF15181D, 1f to 0xFF0A0C0F)),
            Coat("M176 25.500L181 28L190 43.900L183.500 44Z", along(0f, 25f, 0f, 45f, 0f to 0xFF15181D, 1f to 0xFF0A0C0F)),
            Coat("M131.500 45L132.500 79M74 46C78 56 88 62 92.500 79M191 44.200C197 54 199 66 206.500 79", along(0f, 45f, 0f, 80f, 0f to 0xFF6B717C, 1f to 0xFF4D525C), 0.9f),
            Coat("M104 54.500L118 54.200C119.500 54.200 119.500 57 118 57L104 57.300C102.500 57.300 102.500 54.500 104 54.500ZM160 53.600L174 53.500C175.500 53.500 175.500 56.300 174 56.300L160 56.400C158.500 56.400 158.500 53.600 160 53.600Z", along(0f, 53f, 0f, 58f, 0f to 0xFFFFFFFF, 1f to 0xFF7E8490)),
            Coat("M187 41C187 36.500 190 35 194 35.500L198 36.500C200 37.200 200.500 42 198.500 44L190 44.500C188 44.500 187 43 187 41Z", along(0f, 35f, 0f, 45f, 0f to 0xFFFFFFFF, 1f to 0xFFA3A9B5)),
            Coat("M262 58.500C271 59.500 280 62.500 285.500 67.500C284 70 278 70.500 272 69C267 67.500 263 63 262 58.500Z", along(262f, 58f, 286f, 70f, 0f to 0xFFDDEBFF, 0.5f to 0xFFFFFFFF, 1f to 0xFF9CC4FF)),
            Coat("M10.500 58.500C16 55.500 24 54 31 54C31 58 28.500 61.500 23.500 62.500L10.200 64.500Z", along(10f, 54f, 31f, 65f, 0f to 0xFFFF6A5E, 0.6f to 0xFFE3261C, 1f to 0xFF8F120C)),
            Coat("M271 77L289.500 76C289 80 287 82 283 82.300L273 82.600Z", along(0f, 76f, 0f, 83f, 0f to 0xFF3A3E46, 1f to 0xFF1A1C20)),
            Coat("M49.50 81.50A18.50 18.50 0 1 1 86.50 81.50A18.50 18.50 0 1 1 49.50 81.50Z", round(68f, 81.5f, 18.5f, 0f to 0xFF2B2D32, 0.8f to 0xFF1D1F23, 0.93f to 0xFF2E3036, 1f to 0xFF0C0D0F)),
            Coat("M55.05 81.50A12.95 12.95 0 1 1 80.95 81.50A12.95 12.95 0 1 1 55.05 81.50Z", along(55.05f, 68.55f, 80.95f, 94.45f, 0f to 0xFF5B6069, 1f to 0xFF22242A)),
            Coat("M66.06 79.65L65.22 68.94L70.78 68.94L69.94 79.65ZM69.16 79.08L79.09 74.98L80.80 80.26L70.36 82.78ZM70.66 81.85L77.63 90.03L73.14 93.29L67.52 84.14ZM68.48 84.14L62.86 93.29L58.37 90.03L65.34 81.85ZM65.64 82.78L55.20 80.26L56.91 74.98L66.84 79.08Z", along(55.05f, 68.55f, 75.77f, 94.45f, 0f to 0xFFFFFFFF, 0.55f to 0xFFC9CDD5, 1f to 0xFF8A909B)),
            Coat("M55.24 81.50A12.76 12.76 0 1 1 80.76 81.50A12.76 12.76 0 1 1 55.24 81.50Z", along(55.05f, 68.55f, 80.95f, 94.45f, 0f to 0xFFFFFFFF, 0.5f to 0xFFB4B9C3, 1f to 0xFF6F757F), 1.39f),
            Coat("M65.22 81.50A2.77 2.77 0 1 1 70.78 81.50A2.77 2.77 0 1 1 65.22 81.50Z", along(68f, 78.72f, 68f, 84.28f, 0f to 0xFFF6F7F9, 1f to 0xFF8B909A)),
            Coat("M213.50 81.50A18.50 18.50 0 1 1 250.50 81.50A18.50 18.50 0 1 1 213.50 81.50Z", round(232f, 81.5f, 18.5f, 0f to 0xFF2B2D32, 0.8f to 0xFF1D1F23, 0.93f to 0xFF2E3036, 1f to 0xFF0C0D0F)),
            Coat("M219.05 81.50A12.95 12.95 0 1 1 244.95 81.50A12.95 12.95 0 1 1 219.05 81.50Z", along(219.05f, 68.55f, 244.95f, 94.45f, 0f to 0xFF5B6069, 1f to 0xFF22242A)),
            Coat("M230.06 79.65L229.22 68.94L234.78 68.94L233.94 79.65ZM233.16 79.08L243.09 74.98L244.80 80.26L234.36 82.78ZM234.66 81.85L241.63 90.03L237.14 93.29L231.52 84.14ZM232.48 84.14L226.86 93.29L222.37 90.03L229.34 81.85ZM229.64 82.78L219.20 80.26L220.91 74.98L230.84 79.08Z", along(219.05f, 68.55f, 239.77f, 94.45f, 0f to 0xFFFFFFFF, 0.55f to 0xFFC9CDD5, 1f to 0xFF8A909B)),
            Coat("M219.24 81.50A12.76 12.76 0 1 1 244.76 81.50A12.76 12.76 0 1 1 219.24 81.50Z", along(219.05f, 68.55f, 244.95f, 94.45f, 0f to 0xFFFFFFFF, 0.5f to 0xFFB4B9C3, 1f to 0xFF6F757F), 1.39f),
            Coat("M229.22 81.50A2.77 2.77 0 1 1 234.78 81.50A2.77 2.77 0 1 1 229.22 81.50Z", along(232f, 78.72f, 232f, 84.28f, 0f to 0xFFF6F7F9, 1f to 0xFF8B909A))
        )

        fun bike() = listOf(
            Coat("M22 163C22 159 70 157 118 157C166 157 212 159 212 163C212 167 166 169.500 118 169.500C70 169.500 22 167 22 163Z", round(118f, 163f, 104f, 0f to 0xB0000000, 0.7f to 0x70000000, 1f to 0x00000000)),
            Coat("M31.00 140.00A21.00 21.00 0 1 1 73.00 140.00A21.00 21.00 0 1 1 31.00 140.00Z", round(52f, 140f, 21f, 0f to 0xFF2B2D32, 0.8f to 0xFF1D1F23, 0.93f to 0xFF2E3036, 1f to 0xFF0C0D0F)),
            Coat("M37.30 140.00A14.70 14.70 0 1 1 66.70 140.00A14.70 14.70 0 1 1 37.30 140.00Z", along(37.3f, 125.3f, 66.7f, 154.7f, 0f to 0xFF5B6069, 1f to 0xFF22242A)),
            Coat("M49.80 137.90L48.85 125.74L55.15 125.74L54.20 137.90ZM52.72 137.04L62.77 130.14L65.92 135.60L54.92 140.86ZM54.92 139.14L65.92 144.40L62.77 149.86L52.72 142.96ZM54.20 142.10L55.15 154.26L48.85 154.26L49.80 142.10ZM51.28 142.96L41.23 149.86L38.08 144.40L49.08 139.14ZM49.08 140.86L38.08 135.60L41.23 130.14L51.28 137.04Z", along(37.3f, 125.3f, 60.82f, 154.7f, 0f to 0xFFFFFFFF, 0.55f to 0xFFC9CDD5, 1f to 0xFF8A909B)),
            Coat("M37.52 140.00A14.48 14.48 0 1 1 66.48 140.00A14.48 14.48 0 1 1 37.52 140.00Z", along(37.3f, 125.3f, 66.7f, 154.7f, 0f to 0xFFFFFFFF, 0.5f to 0xFFB4B9C3, 1f to 0xFF6F757F), 1.57f),
            Coat("M48.85 140.00A3.15 3.15 0 1 1 55.15 140.00A3.15 3.15 0 1 1 48.85 140.00Z", along(52f, 136.85f, 52f, 143.15f, 0f to 0xFFF6F7F9, 1f to 0xFF8B909A)),
            Coat("M167.00 140.00A21.00 21.00 0 1 1 209.00 140.00A21.00 21.00 0 1 1 167.00 140.00Z", round(188f, 140f, 21f, 0f to 0xFF2B2D32, 0.8f to 0xFF1D1F23, 0.93f to 0xFF2E3036, 1f to 0xFF0C0D0F)),
            Coat("M173.30 140.00A14.70 14.70 0 1 1 202.70 140.00A14.70 14.70 0 1 1 173.30 140.00Z", along(173.3f, 125.3f, 202.7f, 154.7f, 0f to 0xFF5B6069, 1f to 0xFF22242A)),
            Coat("M185.79 137.90L184.85 125.74L191.15 125.74L190.21 137.90ZM188.72 137.04L198.77 130.14L201.92 135.60L190.92 140.86ZM190.92 139.14L201.92 144.40L198.77 149.86L188.72 142.96ZM190.21 142.10L191.15 154.26L184.85 154.26L185.79 142.10ZM187.28 142.96L177.23 149.86L174.08 144.40L185.08 139.14ZM185.08 140.86L174.08 135.60L177.23 130.14L187.28 137.04Z", along(173.3f, 125.3f, 196.82f, 154.7f, 0f to 0xFFFFFFFF, 0.55f to 0xFFC9CDD5, 1f to 0xFF8A909B)),
            Coat("M173.52 140.00A14.48 14.48 0 1 1 202.48 140.00A14.48 14.48 0 1 1 173.52 140.00Z", along(173.3f, 125.3f, 202.7f, 154.7f, 0f to 0xFFFFFFFF, 0.5f to 0xFFB4B9C3, 1f to 0xFF6F757F), 1.57f),
            Coat("M184.85 140.00A3.15 3.15 0 1 1 191.15 140.00A3.15 3.15 0 1 1 184.85 140.00Z", along(188f, 136.85f, 188f, 143.15f, 0f to 0xFFF6F7F9, 1f to 0xFF8B909A)),
            Coat("M48 134L98 122L106 132L56 144.500C50 145.500 46 137 48 134Z", along(0f, 122f, 0f, 145f, 0f to 0xFF7A808B, 1f to 0xFF3A3E46)),
            Coat("M163 92L171 90L190.500 138L184 141.500Z", along(163f, 90f, 190f, 140f, 0f to 0xFFF4F5F8, 1f to 0xFF7E8590)),
            Coat("M26 122C22 102 36 88 62 86L118 85C124 90 124 104 117 117C114 123 110 127 104 130L84 130C82 116 70 108 54 109.500C41 111 34 117 31 125.500C28.500 126 26.500 125 26 122Z", along(0f, 85f, 0f, 130f, 0f to 0xFFFFFFFF, 0.35f to 0xFFEDEFF4, 0.7f to 0xFFBFC5D0, 1f to 0xFF858B97)),
            Coat("M37 101C48 92 70 90 114 89.500C115 93 114 97 112 99C80 97 56 98 37 101Z", along(37f, 0f, 114f, 0f, 0f to 0x00FFFFFF, 0.4f to 0xF0FFFFFF, 1f to 0x40FFFFFF)),
            Coat("M98 124L136 124C147 122 150 110 147 92L141 56C141 50 150 46 158 50C163 53 166 60 168 68L178 104C178 112 170 118 165 128C162 134 156 137 149 137L104 137C96 137 94 126 98 124Z", along(0f, 48f, 0f, 137f, 0f to 0xFFFFFFFF, 0.45f to 0xFFF0F2F6, 0.75f to 0xFFBEC4CF, 1f to 0xFF7F8591)),
            Coat("M155 54C160 58 163 66 165.500 76L173 104C172 108 168 112 165 116C164 100 160 76 152 54Z", along(152f, 54f, 174f, 116f, 0f to 0xFFFFFFFF, 1f to 0x10FFFFFF)),
            Coat("M102 126L140 126C143 125.500 146 123.500 148 121L150 125C147 129.500 143 131 139 131L102 131Z", along(0f, 121f, 0f, 131f, 0f to 0xFF4A4F58, 1f to 0xFF24272C)),
            Coat("M164 134C163 119 174 110 189 111.500C203 113 212 122 213.500 134C213.700 137 209 138 207.500 135.500C203 126 196 121.500 187 121.500C178 121.500 172 127 170 135C168.500 138.500 164.300 137.500 164 134Z", along(0f, 111f, 0f, 138f, 0f to 0xFFFFFFFF, 0.5f to 0xFFDDE1E9, 1f to 0xFF8D939F)),
            Coat("M52 86C52 78 60 75 72 75.500L112 78C121 79 124 84 121 88C119 90.500 114 90.500 108 90L60 90.500C55 90.500 52 89.500 52 86Z", along(0f, 75f, 0f, 91f, 0f to 0xFF5A5F69, 0.4f to 0xFF2A2D33, 1f to 0xFF121316)),
            Coat("M150 54L143 36", along(143f, 36f, 150f, 54f, 0f to 0xFFC9CED8, 1f to 0xFF8A909C), 5f),
            Coat("M129 40C134 36 142 34.500 150 34", along(129f, 0f, 150f, 0f, 0f to 0xFF1B1D21, 1f to 0xFF565B65), 5.6f),
            Coat("M146 34L139 19", along(139f, 19f, 146f, 34f, 0f to 0xFF8A909C, 1f to 0xFF5B606A), 2f),
            Coat("M131 12C137 9.500 144 11 146 15.500C147 19.500 143 22.500 138 22C133 21.500 129.500 15 131 12Z", along(131f, 10f, 146f, 22f, 0f to 0xFF6C727D, 1f to 0xFF1E2025)),
            Coat("M148 33C156 30.500 165 33 168 40C170 46 166 51 160 51C152 51 146 44 146 38C146 35.500 146.500 33.500 148 33Z", along(146f, 31f, 169f, 51f, 0f to 0xFFFFFFFF, 0.6f to 0xFFD9DDE5, 1f to 0xFF989EAA)),
            Coat("M160 34.500C166 36 169.500 41 168.500 46C167.500 49.500 163.500 50 160.500 47.500C157.500 44.500 157 37 160 34.500Z", along(158f, 34f, 169f, 50f, 0f to 0xFFFFFFFF, 1f to 0xFFA9CCFF)),
            Coat("M26 103C31 98 36 96.500 40 96.500C40 101 36 106.500 27.500 109.500Z", along(26f, 96f, 40f, 110f, 0f to 0xFFFF7468, 1f to 0xFFA3160F)),
            Coat("M22 30C22 23.500 26 20 32 20L80 20C86 20 90 23.500 90 30L90 66C90 72.500 86 76 80 76L32 76C26 76 22 72.500 22 66Z", along(22f, 20f, 90f, 76f, 0f to 0xFF4BE874, 0.45f to 0xFF30D158, 1f to 0xFF168A38)),
            Coat("M22 38L22 30C22 23.500 26 20 32 20L80 20C86 20 90 23.500 90 30L90 38Z", along(0f, 20f, 0f, 38f, 0f to 0xFF8CF7A8, 1f to 0xFF3FDB68)),
            Coat("M22 37L90 37L90 40L22 40Z", along(0f, 37f, 0f, 40f, 0f to 0xFF0F6B2B, 1f to 0xFF1B9A42)),
            Coat("M50 33L62 33C63.500 33 64 34 64 35L64 43C64 45 62.500 46 61 46L51 46C49.500 46 48 45 48 43L48 35C48 34 48.500 33 50 33Z", along(0f, 33f, 0f, 46f, 0f to 0xFFF4F5F8, 1f to 0xFFA9AFBA)),
            Coat("M27 45L31 45L31 69L27 66Z", along(0f, 45f, 0f, 69f, 0f to 0x50FFFFFF, 1f to 0x08FFFFFF))
        )
    }
}

@Composable
internal fun RideArt(ride: Ride, modifier: Modifier) {
    Canvas(modifier.semantics { contentDescription = ride.words }) { ride.draw(this, 0f, minOf(size.width / ride.wide, size.height / ride.high)) }
}
