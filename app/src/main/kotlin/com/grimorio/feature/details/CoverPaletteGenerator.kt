package com.grimorio.feature.details

import android.graphics.BitmapFactory
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Generates an accessible Material 3 tonal [ColorScheme] derived dynamically from a volume's
 * cached WebP cover using [Palette] and HSL tonal adjustments.
 */
object CoverPaletteGenerator {

    data class ExtractedSeedColors(
        val primarySeedArgb: Int,
        val secondarySeedArgb: Int,
    )

    suspend fun extractSeeds(coverCachePath: String?): ExtractedSeedColors? = withContext(Dispatchers.IO) {
        if (coverCachePath.isNullOrBlank()) return@withContext null
        val file = File(coverCachePath)
        if (!file.exists()) return@withContext null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = 2
        }
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@withContext null
        try {
            val palette = Palette.from(bitmap)
                .maximumColorCount(16)
                .generate()

            val primarySwatch = palette.vibrantSwatch
                ?: palette.dominantSwatch
                ?: palette.lightVibrantSwatch
                ?: palette.darkVibrantSwatch
                ?: return@withContext null

            val secondarySwatch = palette.mutedSwatch
                ?: palette.darkMutedSwatch
                ?: palette.lightMutedSwatch
                ?: primarySwatch

            ExtractedSeedColors(
                primarySeedArgb = primarySwatch.rgb,
                secondarySeedArgb = secondarySwatch.rgb,
            )
        } finally {
            bitmap.recycle()
        }
    }

    fun applySeedsToScheme(
        baseScheme: ColorScheme,
        seeds: ExtractedSeedColors,
        isDarkTheme: Boolean,
    ): ColorScheme {
        val pHsl = FloatArray(3)
        val sHsl = FloatArray(3)
        ColorUtils.colorToHSL(seeds.primarySeedArgb, pHsl)
        ColorUtils.colorToHSL(seeds.secondarySeedArgb, sHsl)

        val primarySat = pHsl[1].coerceIn(0.35f, 0.85f)
        val secondarySat = sHsl[1].coerceIn(0.20f, 0.55f)
        val neutralSat = (pHsl[1] * 0.14f).coerceIn(0.04f, 0.16f)

        return if (isDarkTheme) {
            baseScheme.copy(
                primary = hslColor(pHsl[0], primarySat, 0.78f),
                onPrimary = hslColor(pHsl[0], primarySat, 0.16f),
                primaryContainer = hslColor(pHsl[0], primarySat * 0.85f, 0.26f),
                onPrimaryContainer = hslColor(pHsl[0], primarySat, 0.90f),
                secondary = hslColor(sHsl[0], secondarySat, 0.76f),
                onSecondary = hslColor(sHsl[0], secondarySat, 0.18f),
                secondaryContainer = hslColor(sHsl[0], secondarySat, 0.25f),
                onSecondaryContainer = hslColor(sHsl[0], secondarySat, 0.90f),
                background = hslColor(pHsl[0], neutralSat, 0.08f),
                onBackground = hslColor(pHsl[0], neutralSat, 0.93f),
                surface = hslColor(pHsl[0], neutralSat, 0.09f),
                onSurface = hslColor(pHsl[0], neutralSat, 0.93f),
                surfaceContainer = hslColor(pHsl[0], neutralSat * 1.2f, 0.14f),
                surfaceContainerHigh = hslColor(pHsl[0], neutralSat * 1.3f, 0.18f),
            )
        } else {
            baseScheme.copy(
                primary = hslColor(pHsl[0], primarySat, 0.36f),
                onPrimary = Color.White,
                primaryContainer = hslColor(pHsl[0], primarySat * 0.75f, 0.88f),
                onPrimaryContainer = hslColor(pHsl[0], primarySat, 0.14f),
                secondary = hslColor(sHsl[0], secondarySat, 0.38f),
                onSecondary = Color.White,
                secondaryContainer = hslColor(sHsl[0], secondarySat * 0.7f, 0.89f),
                onSecondaryContainer = hslColor(sHsl[0], secondarySat, 0.16f),
                background = hslColor(pHsl[0], neutralSat, 0.97f),
                onBackground = hslColor(pHsl[0], neutralSat, 0.11f),
                surface = hslColor(pHsl[0], neutralSat, 0.97f),
                onSurface = hslColor(pHsl[0], neutralSat, 0.11f),
                surfaceContainer = hslColor(pHsl[0], neutralSat * 1.2f, 0.93f),
                surfaceContainerHigh = hslColor(pHsl[0], neutralSat * 1.3f, 0.89f),
            )
        }
    }

    private fun hslColor(hue: Float, saturation: Float, lightness: Float): Color =
        Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation, lightness)))
}
