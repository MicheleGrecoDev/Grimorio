package com.grimorio.core.preferences

import androidx.compose.runtime.Immutable

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Palette statiche curate, usate quando il colore dinamico (Monet) è spento o non disponibile. */
enum class AppPalette(val label: String) {
    INDACO("Grimorio Indaco"),
    PERGAMENA("Pergamena & Seppia"),
    FORESTA("Foresta"),
    CREMISI("Cremisi"),
    LAVANDA("Lavanda"),
    MONOCROMO("Monocromo"),
}

/** Preset "Tinta Carta": colore moltiplicato (Multiply) sul bianco digitale. */
enum class PaperTint(val label: String, val argb: Long) {
    OFF("Nessuna", 0xFFFFFFFF),
    AVORIO("Avorio", 0xFFFFF4DC),
    PERGAMENA("Pergamena", 0xFFF0DEB4),
    GRIGIO_CALDO("Grigio caldo", 0xFFDED6CC),
}

/** Preset delle aree di tocco (Tap Zones) nel Reader immersivo. */
enum class TapZonePreset(val label: String, val subtitle: String) {
    STANDARD("Standard (L / R)", "Bordi 24% sfogliano, centro apre menu"),
    KINDLE_L("A forma di L", "Sinistra 18% indietro, fascia bassa e destra avanti"),
    WIDE_EDGES("Bordi ampi (35%)", "Fasce laterali grandi per lettura a una mano"),
    CENTER_ONLY("Solo swipe", "Il tocco apre solo i controlli, niente cambio pagina al tap"),
}

/**
 * Tutte le preferenze utente. Immutabile: ogni modifica passa da
 * [UserPreferencesRepository.update] e si propaga via StateFlow a tutta l'app.
 */
@Immutable
data class UserPreferences(
    // Aspetto
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val amoledBlack: Boolean = false,
    val useDynamicColor: Boolean = true,
    val palette: AppPalette = AppPalette.INDACO,
    val dynamicCoverColors: Boolean = true,

    // Accessibilità: tipografia e contrasto
    val accessibleFont: Boolean = false,
    val highContrast: Boolean = false,

    // Accessibilità: comfort visivo e movimento
    val reduceMotion: Boolean = false,
    val nightDimmerEnabled: Boolean = false,
    /** 0f = nessun oscuramento, 1f = massimo (limitato a 0.85 nell'overlay). */
    val nightDimmerLevel: Float = 0.45f,
    val readerGrayscale: Boolean = false,

    // Reader Next-Gen
    val smartDarkManga: Boolean = false,
    val paperTint: PaperTint = PaperTint.OFF,
    val paperTintIntensity: Float = 0.6f,
    val smartPanelView: Boolean = false,
    val tapZonePreset: TapZonePreset = TapZonePreset.STANDARD,
    val autoFitDoubleSpreads: Boolean = true,
    val shakeToSurprise: Boolean = false,

    // Accessibilità: ergonomia
    val volumeKeysNavigation: Boolean = true,
    val invertVolumeKeys: Boolean = false,
    val keepScreenOn: Boolean = true,

    // Libreria: unica cartella radice SAF
    val rootFolderUri: String? = null,
)
