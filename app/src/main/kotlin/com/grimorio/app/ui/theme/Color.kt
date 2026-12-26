package com.grimorio.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.grimorio.core.preferences.AppPalette

// ───────────────────── Figma "Grimorio" Canonical Palette ─────────────────────

/** Sfondo principale bianco/lavanda chiarissimo (#FAF8FF). */
val GrimorioSurfaceLight = Color(0xFFFAF8FF)

/** Card standard lavanda molto tenue (#F2ECF9). */
val GrimorioSurfaceContainerLowLight = Color(0xFFF2ECF9)

/** Contenitori in evidenza e Card Informazioni (#EAE0F8). */
val GrimorioSurfaceContainerLight = Color(0xFFEAE0F8)

/** Contenitori elevati (#E4D8F6 / #DCD0F2). */
val GrimorioSurfaceContainerHighLight = Color(0xFFE4D8F6)
val GrimorioSurfaceContainerHighestLight = Color(0xFFDCD0F2)

/** Accento rosa-lavanda tenue per la sezione "I miei comics" (#F6E8F6). */
val GrimorioComicsRoseLavenderLight = Color(0xFFF6E8F6)

/** Cerchi TopBar (40.dp) e pillole secondarie (#EFE8FA). */
val GrimorioTopBarCircleLight = Color(0xFFEFE8FA)

/** Primario viola vibrante per CTA, pillole attive e progress bar (#6B3FD1 / #673AB7). */
val GrimorioPrimaryPurple = Color(0xFF6B3FD1)
val GrimorioPrimaryDeepPurple = Color(0xFF673AB7)

/** Card Hero "In lettura" (Dark Accent #2E1A5E) e miniatura copertina (#4A3480). */
val GrimorioHeroIndigo = Color(0xFF2E1A5E)
val GrimorioHeroCoverPurple = Color(0xFF4A3480)

/** Testi: primario viola-nero profondo (#1D162B), secondario grigio-lavanda (#6A627A). */
val GrimorioTextPrimaryLight = Color(0xFF1D162B)
val GrimorioTextSecondaryLight = Color(0xFF6A627A)

/** Token scuri coordinati per il tema Dark Indaco. */
val GrimorioSurfaceDark = Color(0xFF120E1D)
val GrimorioSurfaceContainerLowDark = Color(0xFF1B152B)
val GrimorioSurfaceContainerDark = Color(0xFF221B35)
val GrimorioSurfaceContainerHighDark = Color(0xFF2B2342)
val GrimorioSurfaceContainerHighestDark = Color(0xFF352B50)
val GrimorioPrimaryDark = Color(0xFFCBB6FF)
val GrimorioOnPrimaryDark = Color(0xFF2E1A5E)
val GrimorioComicsRoseLavenderDark = Color(0xFF2B1C2F)
val GrimorioTopBarCircleDark = Color(0xFF271F3B)
val GrimorioTextPrimaryDark = Color(0xFFF3EEFF)
val GrimorioTextSecondaryDark = Color(0xFFB5ACC9)

/**
 * Token semantici estesi del design Figma "Grimorio", derivati automaticamente per supportare
 * Tema Chiaro, Tema Scuro, Nero Puro AMOLED, Alto Contrasto, Monet (Dynamic Color) e Palette OKLCH.
 */
@Immutable
data class GrimorioExtendedColors(
    val heroContainer: Color,
    val onHeroContainer: Color,
    val heroCoverContainer: Color,
    val comicsContainer: Color,
    val onComicsContainer: Color,
    val mangaContainer: Color,
    val onMangaContainer: Color,
    val topBarCircleContainer: Color,
    val onTopBarCircleContainer: Color,
    val iconCircleContainer: Color,
    val onIconCircleContainer: Color,
    val infoCardContainer: Color,
    val onInfoCardContainer: Color,
)

val LocalGrimorioExtendedColors = staticCompositionLocalOf {
    GrimorioExtendedColors(
        heroContainer = GrimorioHeroIndigo,
        onHeroContainer = Color.White,
        heroCoverContainer = GrimorioHeroCoverPurple,
        comicsContainer = GrimorioComicsRoseLavenderLight,
        onComicsContainer = GrimorioTextPrimaryLight,
        mangaContainer = GrimorioSurfaceContainerLowLight,
        onMangaContainer = GrimorioTextPrimaryLight,
        topBarCircleContainer = GrimorioTopBarCircleLight,
        onTopBarCircleContainer = GrimorioTextPrimaryLight,
        iconCircleContainer = GrimorioSurfaceContainerLight,
        onIconCircleContainer = GrimorioPrimaryPurple,
        infoCardContainer = GrimorioSurfaceContainerLight,
        onInfoCardContainer = GrimorioTextPrimaryLight,
    )
}

fun buildGrimorioExtendedColors(
    colorScheme: ColorScheme,
    dark: Boolean,
    amoled: Boolean,
    isDefaultIndacoPalette: Boolean,
): GrimorioExtendedColors {
    if (!dark && isDefaultIndacoPalette) {
        return GrimorioExtendedColors(
            heroContainer = GrimorioHeroIndigo,
            onHeroContainer = Color.White,
            heroCoverContainer = GrimorioHeroCoverPurple,
            comicsContainer = GrimorioComicsRoseLavenderLight,
            onComicsContainer = colorScheme.onSurface,
            mangaContainer = GrimorioSurfaceContainerLowLight,
            onMangaContainer = colorScheme.onSurface,
            topBarCircleContainer = GrimorioTopBarCircleLight,
            onTopBarCircleContainer = colorScheme.onSurface,
            iconCircleContainer = GrimorioSurfaceContainerLight,
            onIconCircleContainer = colorScheme.primary,
            infoCardContainer = GrimorioSurfaceContainerLight,
            onInfoCardContainer = colorScheme.onSurface,
        )
    }

    if (dark && isDefaultIndacoPalette && !amoled) {
        return GrimorioExtendedColors(
            heroContainer = GrimorioHeroIndigo,
            onHeroContainer = Color.White,
            heroCoverContainer = GrimorioHeroCoverPurple,
            comicsContainer = GrimorioComicsRoseLavenderDark,
            onComicsContainer = colorScheme.onSurface,
            mangaContainer = colorScheme.surfaceContainerLow,
            onMangaContainer = colorScheme.onSurface,
            topBarCircleContainer = GrimorioTopBarCircleDark,
            onTopBarCircleContainer = colorScheme.onSurface,
            iconCircleContainer = colorScheme.surfaceContainerHigh,
            onIconCircleContainer = colorScheme.primary,
            infoCardContainer = colorScheme.surfaceContainer,
            onInfoCardContainer = colorScheme.onSurface,
        )
    }

    // Derivazione armoniosa per Monet, AMOLED puro e le altre palette (Pergamena, Foresta, Cremisi, Lavanda, Monocromo)
    val heroBg = when {
        dark && amoled -> lerp(Color.Black, colorScheme.primaryContainer, 0.55f)
        dark -> lerp(colorScheme.surfaceContainerHigh, colorScheme.primaryContainer, 0.65f)
        else -> lerp(colorScheme.onPrimaryContainer, colorScheme.primary, 0.35f)
    }
    val heroCoverBg = lerp(heroBg, Color.White, 0.16f)
    val comicsBg = if (dark) {
        lerp(colorScheme.surfaceContainerLow, colorScheme.tertiaryContainer, if (amoled) 0.32f else 0.45f)
    } else {
        lerp(colorScheme.surfaceContainerLow, colorScheme.tertiaryContainer, 0.55f)
    }

    return GrimorioExtendedColors(
        heroContainer = heroBg,
        onHeroContainer = Color.White,
        heroCoverContainer = heroCoverBg,
        comicsContainer = comicsBg,
        onComicsContainer = colorScheme.onSurface,
        mangaContainer = colorScheme.surfaceContainerLow,
        onMangaContainer = colorScheme.onSurface,
        topBarCircleContainer = if (dark) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainer,
        onTopBarCircleContainer = colorScheme.onSurface,
        iconCircleContainer = if (dark) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainer,
        onIconCircleContainer = colorScheme.primary,
        infoCardContainer = colorScheme.surfaceContainer,
        onInfoCardContainer = colorScheme.onSurface,
    )
}

internal fun isIndacoStaticScheme(useDynamicColor: Boolean, dynamicSupported: Boolean, palette: AppPalette): Boolean {
    val usingMonet = useDynamicColor && dynamicSupported
    return !usingMonet && palette == AppPalette.INDACO
}
