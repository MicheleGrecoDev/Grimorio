package com.grimorio.core.preferences

import androidx.compose.runtime.Immutable

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Palette statiche curate, usate quando il colore dinamico (Monet) è spento o non disponibile. */
enum class AppPalette(val label: String) {
    INDACO("Grimorio Viola"),
    PERGAMENA("Pergamena & Oro"),
    FORESTA("Foresta"),
    CREMISI("Cremisi"),
    LAVANDA("Lavanda"),
    MONOCROMO("Monocromo"),
}

/** Stile globale delle animazioni e micro-interazioni dell'interfaccia. */
enum class AnimationStyle(val label: String, val subtitle: String) {
    FANTASY_FLUID("Fantasy Fluido", "Molle morbide, parallasse e bagliore incantato tenue"),
    ESSENTIAL("Essenziale", "Transizioni pulite e rapide senza effetti decorativi"),
    REDUCED("Ridotte (0ms)", "Passaggi istantanei per massima reattività e accessibilità"),
}

/** Densità visiva delle card nella schermata Home. */
enum class HomeCardDensity(val label: String) {
    COMPACT("Compatta"),
    BALANCED("Bilanciata"),
    SPACIOUS("Ampia"),
}

/** Scala dimensionale del testo dell'interfaccia utente. */
enum class UiTextScale(val label: String, val factor: Float) {
    SMALL("Compatta", 0.92f),
    DEFAULT("Predefinita", 1.00f),
    LARGE("Grande", 1.10f),
    EXTRA_LARGE("Molto grande", 1.20f),
}

/** Comportamento al tocco di un contenuto nella Home. */
enum class HomeClickBehavior(val label: String, val subtitle: String) {
    OPEN_DETAILS("Apri Scheda Contenuto", "Mostra pagine, tempo stimato e stato prima di leggere"),
    OPEN_READER("Apri subito nel Lettore", "Entra direttamente nella pagina salvata del volume"),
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
    // Sezione A — Aspetto & Estetica (Default prima accensione: Scuro + Grimorio Viola)
    val themeMode: ThemeMode = ThemeMode.DARK,
    val amoledBlack: Boolean = false,
    val useDynamicColor: Boolean = false,
    val palette: AppPalette = AppPalette.INDACO,
    val animationStyle: AnimationStyle = AnimationStyle.FANTASY_FLUID,
    val homeCardDensity: HomeCardDensity = HomeCardDensity.BALANCED,
    val showHomeFormatBadges: Boolean = true,
    val showHomeProgressBars: Boolean = true,
    val uiTextScale: UiTextScale = UiTextScale.DEFAULT,
    val accessibleFont: Boolean = false,
    val highContrast: Boolean = false,
    val reduceMotion: Boolean = false,

    // Sezione B — Lettura & Quality of Life (QoL)
    val autoFullScreenReader: Boolean = false,
    val customReaderBrightnessEnabled: Boolean = false,
    val customReaderBrightness: Float = 0.72f,
    val nightDimmerEnabled: Boolean = false,
    /** 0f = nessun oscuramento, 1f = massimo (limitato a 0.85 nell'overlay). */
    val nightDimmerLevel: Float = 0.45f,
    val readerGrayscale: Boolean = false,
    val smartDarkManga: Boolean = false,
    val paperTint: PaperTint = PaperTint.OFF,
    val paperTintIntensity: Float = 0.6f,
    val smartPanelView: Boolean = false,
    val tapZonePreset: TapZonePreset = TapZonePreset.STANDARD,
    val autoFitDoubleSpreads: Boolean = true,
    val offsetCoverPage: Boolean = true,
    val readerPageTurnDepth: Boolean = true,
    val keepScreenOn: Boolean = true,
    val volumeKeysNavigation: Boolean = true,
    val invertVolumeKeys: Boolean = false,
    val readerHapticFeedback: Boolean = true,
    val confirmExitReader: Boolean = false,

    // Sezione C — Libreria & Utilizzo
    val rootFolderUri: String? = null,
    val homeClickBehavior: HomeClickBehavior = HomeClickBehavior.OPEN_DETAILS,
    val autoScanOnStartup: Boolean = true,
    val hasCompletedOnboarding: Boolean = false,
) {
    val isMotionReduced: Boolean
        get() = reduceMotion || animationStyle == AnimationStyle.REDUCED

    val isFantasyEffectsEnabled: Boolean
        get() = !isMotionReduced && animationStyle == AnimationStyle.FANTASY_FLUID
}
