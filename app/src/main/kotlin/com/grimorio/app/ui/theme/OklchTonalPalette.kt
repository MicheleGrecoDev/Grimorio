package com.grimorio.app.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Palette tonale Material 3 generata in OKLCH.
 *
 * - Il "tono" (0..100) coincide con la luminanza percettiva L* dei token M3 (T0 nero, T100 bianco).
 * - Il chroma richiesto viene ridotto per ricadere sempre nel gamut sRGB (ricerca binaria),
 *   quindi ogni tono è un colore valido e con tinta costante.
 */
class OklchTonalPalette(private val hueDegrees: Float, private val chroma: Float) {

    private val cache = HashMap<Int, Color>()

    fun tone(tone: Int): Color = cache.getOrPut(tone) { compute(tone.coerceIn(0, 100)) }

    private fun compute(tone: Int): Color {
        if (tone <= 0) return Color.Black
        if (tone >= 100) return Color.White

        val y = toneToLuminance(tone.toDouble())
        val lightness = cbrt(y) // per i grigi OKLab L = cbrt(Y)

        if (chroma <= 0.0001f) return linearToColor(y, y, y)

        var lo = 0.0
        var hi = chroma.toDouble()
        var best = oklchToLinear(lightness, 0.0, hueDegrees.toDouble())
        // Se il chroma pieno è già nel gamut lo usiamo, altrimenti cerchiamo il massimo ammesso.
        val full = oklchToLinear(lightness, hi, hueDegrees.toDouble())
        if (inGamut(full)) return linearToColor(full[0], full[1], full[2])
        repeat(22) {
            val mid = (lo + hi) / 2.0
            val rgb = oklchToLinear(lightness, mid, hueDegrees.toDouble())
            if (inGamut(rgb)) {
                best = rgb
                lo = mid
            } else {
                hi = mid
            }
        }
        return linearToColor(best[0], best[1], best[2])
    }

    private fun toneToLuminance(lstar: Double): Double =
        if (lstar > 8.0) ((lstar + 16.0) / 116.0).pow(3.0) else lstar / 903.2963

    private fun inGamut(rgb: DoubleArray): Boolean =
        rgb.all { it >= -0.0005 && it <= 1.0005 }

    private fun oklchToLinear(l: Double, c: Double, hDeg: Double): DoubleArray {
        val h = Math.toRadians(hDeg)
        val a = c * cos(h)
        val b = c * sin(h)
        val l_ = l + 0.3963377774 * a + 0.2158037573 * b
        val m_ = l - 0.1055613458 * a - 0.0638541728 * b
        val s_ = l - 0.0894841775 * a - 1.2914855480 * b
        val lc = l_ * l_ * l_
        val mc = m_ * m_ * m_
        val sc = s_ * s_ * s_
        return doubleArrayOf(
            +4.0767416621 * lc - 3.3077115913 * mc + 0.2309699292 * sc,
            -1.2684380046 * lc + 2.6097574011 * mc - 0.3413193965 * sc,
            -0.0041960863 * lc - 0.7034186147 * mc + 1.7076147010 * sc,
        )
    }

    private fun linearToColor(r: Double, g: Double, b: Double): Color =
        Color(encode(r), encode(g), encode(b))

    private fun encode(linear: Double): Float {
        val c = linear.coerceIn(0.0, 1.0)
        val s = if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1.0 / 2.4) - 0.055
        return s.toFloat().coerceIn(0f, 1f)
    }
}
