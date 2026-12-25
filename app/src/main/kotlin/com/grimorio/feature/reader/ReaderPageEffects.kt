package com.grimorio.feature.reader

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.lerp
import com.grimorio.core.preferences.PaperTint

/** Inverted tones keep a hint of light: white → pure black (AMOLED), black ink → light grey. */
private const val INVERT_INK_LEVEL = 0.92f

/** Effective Multiply colour: preset blended with white by [intensity]. */
fun paperTintColor(tint: PaperTint, intensity: Float): Color? =
    if (tint == PaperTint.OFF || intensity <= 0f) null
    else lerp(Color.White, Color(tint.argb), intensity.coerceIn(0f, 1f))

/**
 * Single GPU colour matrix combining Smart Dark inversion and the "Tinta Carta" Multiply tint
 * (per-channel scale == Multiply blend with a solid colour, without touching letterbox areas).
 */
fun pageColorMatrix(invert: Boolean, tint: Color?): ColorMatrix {
    val tr = tint?.red ?: 1f
    val tg = tint?.green ?: 1f
    val tb = tint?.blue ?: 1f
    val k = if (invert) INVERT_INK_LEVEL else 1f
    val sign = if (invert) -1f else 1f
    val off = if (invert) 255f * INVERT_INK_LEVEL else 0f
    return ColorMatrix(
        floatArrayOf(
            sign * k * tr, 0f, 0f, 0f, off * tr,
            0f, sign * k * tg, 0f, 0f, off * tg,
            0f, 0f, sign * k * tb, 0f, off * tb,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}

fun Modifier.pageColorEffects(invert: Boolean, tint: Color?): Modifier {
    if (!invert && tint == null) return this
    return drawWithContent {
        val paint = Paint().apply { colorFilter = ColorFilter.colorMatrix(pageColorMatrix(invert, tint)) }
        drawIntoCanvas { canvas ->
            canvas.saveLayer(Rect(0f, 0f, size.width, size.height), paint)
            drawContent()
            canvas.restore()
        }
    }
}
