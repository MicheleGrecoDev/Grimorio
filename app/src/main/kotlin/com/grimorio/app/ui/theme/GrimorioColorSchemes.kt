package com.grimorio.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.grimorio.core.preferences.AppPalette

/** Parametri OKLCH che definiscono una palette completa (primario, secondario, terziario, neutri). */
private data class PaletteSpec(
    val hue: Float,
    val primaryChroma: Float,
    val secondaryChroma: Float,
    val tertiaryHueShift: Float,
    val tertiaryChroma: Float,
    val neutralChroma: Float,
    val neutralVariantChroma: Float,
)

private val ERROR_PALETTE = OklchTonalPalette(hueDegrees = 29f, chroma = 0.20f)

private fun AppPalette.spec(): PaletteSpec = when (this) {
    AppPalette.INDACO -> PaletteSpec(270f, 0.165f, 0.045f, 55f, 0.100f, 0.010f, 0.020f)
    AppPalette.PERGAMENA -> PaletteSpec(68f, 0.120f, 0.045f, 60f, 0.090f, 0.014f, 0.026f)
    AppPalette.FORESTA -> PaletteSpec(155f, 0.120f, 0.040f, 60f, 0.085f, 0.010f, 0.018f)
    AppPalette.CREMISI -> PaletteSpec(18f, 0.185f, 0.050f, 55f, 0.100f, 0.012f, 0.022f)
    AppPalette.LAVANDA -> PaletteSpec(305f, 0.130f, 0.045f, 55f, 0.095f, 0.012f, 0.022f)
    AppPalette.MONOCROMO -> PaletteSpec(0f, 0f, 0f, 0f, 0f, 0f, 0f)
}

/** Coppia di colori per i cerchi bicolore "stile Material You" del selettore palette. */
data class PaletteSwatch(val primary: Color, val secondary: Color, val container: Color)

object GrimorioColorSchemes {

    fun swatchFor(palette: AppPalette, dark: Boolean): PaletteSwatch {
        val spec = palette.spec()
        val p = OklchTonalPalette(spec.hue, spec.primaryChroma)
        val t = OklchTonalPalette(spec.hue + spec.tertiaryHueShift, spec.tertiaryChroma.coerceAtLeast(spec.primaryChroma * 0.7f))
        val s = OklchTonalPalette(spec.hue, spec.secondaryChroma)
        return if (dark) {
            PaletteSwatch(primary = p.tone(80), secondary = t.tone(80), container = s.tone(30))
        } else {
            PaletteSwatch(primary = p.tone(40), secondary = t.tone(40), container = s.tone(90))
        }
    }

    fun build(
        palette: AppPalette,
        dark: Boolean,
        highContrast: Boolean,
        amoled: Boolean,
    ): ColorScheme {
        val spec = palette.spec()
        val p = OklchTonalPalette(spec.hue, spec.primaryChroma)
        val s = OklchTonalPalette(spec.hue, spec.secondaryChroma)
        val t = OklchTonalPalette(spec.hue + spec.tertiaryHueShift, spec.tertiaryChroma)
        val n = OklchTonalPalette(spec.hue, spec.neutralChroma)
        val nv = OklchTonalPalette(spec.hue, spec.neutralVariantChroma)
        val e = ERROR_PALETTE

        val scheme = if (dark) darkScheme(p, s, t, n, nv, e, highContrast)
        else lightScheme(p, s, t, n, nv, e, highContrast)

        return if (dark && amoled) scheme.withAmoledSurfaces() else scheme
    }

    private fun lightScheme(
        p: OklchTonalPalette, s: OklchTonalPalette, t: OklchTonalPalette,
        n: OklchTonalPalette, nv: OklchTonalPalette, e: OklchTonalPalette,
        hc: Boolean,
    ): ColorScheme = lightColorScheme(
        primary = p.tone(if (hc) 30 else 40),
        onPrimary = p.tone(100),
        primaryContainer = p.tone(if (hc) 85 else 90),
        onPrimaryContainer = p.tone(if (hc) 5 else 10),
        inversePrimary = p.tone(80),
        secondary = s.tone(if (hc) 30 else 40),
        onSecondary = s.tone(100),
        secondaryContainer = s.tone(if (hc) 85 else 90),
        onSecondaryContainer = s.tone(if (hc) 5 else 10),
        tertiary = t.tone(if (hc) 30 else 40),
        onTertiary = t.tone(100),
        tertiaryContainer = t.tone(if (hc) 85 else 90),
        onTertiaryContainer = t.tone(if (hc) 5 else 10),
        background = n.tone(98),
        onBackground = n.tone(if (hc) 0 else 10),
        surface = n.tone(98),
        onSurface = n.tone(if (hc) 0 else 10),
        surfaceVariant = nv.tone(90),
        onSurfaceVariant = nv.tone(if (hc) 15 else 30),
        surfaceTint = p.tone(40),
        inverseSurface = n.tone(20),
        inverseOnSurface = n.tone(95),
        error = e.tone(if (hc) 30 else 40),
        onError = e.tone(100),
        errorContainer = e.tone(90),
        onErrorContainer = e.tone(if (hc) 5 else 10),
        outline = nv.tone(if (hc) 25 else 50),
        outlineVariant = nv.tone(if (hc) 45 else 80),
        scrim = Color.Black,
        surfaceBright = n.tone(98),
        surfaceDim = n.tone(87),
        surfaceContainerLowest = n.tone(100),
        surfaceContainerLow = n.tone(96),
        surfaceContainer = n.tone(94),
        surfaceContainerHigh = n.tone(92),
        surfaceContainerHighest = n.tone(90),
    )

    private fun darkScheme(
        p: OklchTonalPalette, s: OklchTonalPalette, t: OklchTonalPalette,
        n: OklchTonalPalette, nv: OklchTonalPalette, e: OklchTonalPalette,
        hc: Boolean,
    ): ColorScheme = darkColorScheme(
        primary = p.tone(if (hc) 90 else 80),
        onPrimary = p.tone(if (hc) 10 else 20),
        primaryContainer = p.tone(if (hc) 25 else 30),
        onPrimaryContainer = p.tone(if (hc) 98 else 90),
        inversePrimary = p.tone(40),
        secondary = s.tone(if (hc) 90 else 80),
        onSecondary = s.tone(if (hc) 10 else 20),
        secondaryContainer = s.tone(if (hc) 25 else 30),
        onSecondaryContainer = s.tone(if (hc) 98 else 90),
        tertiary = t.tone(if (hc) 90 else 80),
        onTertiary = t.tone(if (hc) 10 else 20),
        tertiaryContainer = t.tone(if (hc) 25 else 30),
        onTertiaryContainer = t.tone(if (hc) 98 else 90),
        background = n.tone(6),
        onBackground = n.tone(if (hc) 100 else 90),
        surface = n.tone(6),
        onSurface = n.tone(if (hc) 100 else 90),
        surfaceVariant = nv.tone(30),
        onSurfaceVariant = nv.tone(if (hc) 95 else 80),
        surfaceTint = p.tone(80),
        inverseSurface = n.tone(90),
        inverseOnSurface = n.tone(20),
        error = e.tone(if (hc) 90 else 80),
        onError = e.tone(20),
        errorContainer = e.tone(30),
        onErrorContainer = e.tone(90),
        outline = nv.tone(if (hc) 85 else 60),
        outlineVariant = nv.tone(if (hc) 65 else 30),
        scrim = Color.Black,
        surfaceBright = n.tone(24),
        surfaceDim = n.tone(6),
        surfaceContainerLowest = n.tone(4),
        surfaceContainerLow = n.tone(10),
        surfaceContainer = n.tone(12),
        surfaceContainerHigh = n.tone(17),
        surfaceContainerHighest = n.tone(22),
    )
}

/** Nero puro per spegnere i pixel OLED, con grigi scurissimi per distinguere le superfici. */
fun ColorScheme.withAmoledSurfaces(): ColorScheme = copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceDim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF0E0E0E),
    surfaceContainerHigh = Color(0xFF161616),
    surfaceContainerHighest = Color(0xFF1E1E1E),
    surfaceBright = Color(0xFF2A2A2A),
)

/** Alto contrasto applicabile anche ai colori dinamici (Monet): testo e contorni al massimo. */
fun ColorScheme.withHighContrast(dark: Boolean): ColorScheme = if (dark) {
    copy(
        onBackground = Color.White,
        onSurface = Color.White,
        onSurfaceVariant = Color(0xFFF0F0F0),
        outline = Color(0xFFD9D9D9),
        outlineVariant = Color(0xFFA6A6A6),
    )
} else {
    copy(
        onBackground = Color.Black,
        onSurface = Color.Black,
        onSurfaceVariant = Color(0xFF1A1A1A),
        outline = Color(0xFF3D3D3D),
        outlineVariant = Color(0xFF6E6E6E),
    )
}
