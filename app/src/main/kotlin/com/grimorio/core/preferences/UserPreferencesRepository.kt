package com.grimorio.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Persistenza reattiva delle preferenze su Jetpack DataStore (Preferences).
 * [preferences] è uno StateFlow: la UI si ricompone all'istante, senza riavviare l'Activity.
 */
class UserPreferencesRepository(
    private val dataStore: DataStore<Preferences>,
    scope: CoroutineScope,
) {

    val preferences: StateFlow<UserPreferences> = dataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { it.toUserPreferences() }
        .stateIn(scope, SharingStarted.Eagerly, UserPreferences())

    val rootFolderUriFlow = dataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs -> prefs[Keys.rootFolderUri]?.takeIf { it.isNotBlank() } }

    /** Attende la prima lettura da disco (evita il lampo di tema sbagliato all'avvio). */
    suspend fun awaitLoaded(): UserPreferences = dataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .first()
        .toUserPreferences()

    /** Aggiornamento atomico: legge, trasforma e riscrive in un'unica transazione. */
    suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        dataStore.edit { prefs ->
            prefs.write(transform(prefs.toUserPreferences()))
        }
    }

    /** Salva l'unica cartella radice SAF (`rootFolderUri`) in DataStore. */
    suspend fun setRootFolderUri(uriString: String?) {
        dataStore.edit { prefs ->
            val clean = uriString?.trim()?.takeIf { it.isNotEmpty() }
            if (clean != null) {
                prefs[Keys.rootFolderUri] = clean
            } else {
                prefs.remove(Keys.rootFolderUri)
            }
        }
    }

    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val amoledBlack = booleanPreferencesKey("amoled_black")
        val useDynamicColor = booleanPreferencesKey("use_dynamic_color")
        val palette = stringPreferencesKey("palette")
        val dynamicCoverColors = booleanPreferencesKey("dynamic_cover_colors")
        val accessibleFont = booleanPreferencesKey("accessible_font")
        val highContrast = booleanPreferencesKey("high_contrast")
        val reduceMotion = booleanPreferencesKey("reduce_motion")
        val nightDimmerEnabled = booleanPreferencesKey("night_dimmer_enabled")
        val nightDimmerLevel = floatPreferencesKey("night_dimmer_level")
        val readerGrayscale = booleanPreferencesKey("reader_grayscale")
        val smartDarkManga = booleanPreferencesKey("smart_dark_manga")
        val paperTint = stringPreferencesKey("paper_tint")
        val paperTintIntensity = floatPreferencesKey("paper_tint_intensity")
        val smartPanelView = booleanPreferencesKey("smart_panel_view")
        val tapZonePreset = stringPreferencesKey("tap_zone_preset")
        val autoFitDoubleSpreads = booleanPreferencesKey("auto_fit_double_spreads")
        val shakeToSurprise = booleanPreferencesKey("shake_to_surprise")
        val volumeKeysNavigation = booleanPreferencesKey("volume_keys_navigation")
        val invertVolumeKeys = booleanPreferencesKey("invert_volume_keys")
        val keepScreenOn = booleanPreferencesKey("keep_screen_on")
        val rootFolderUri = stringPreferencesKey("root_folder_uri")
    }

    private fun Preferences.toUserPreferences(): UserPreferences {
        val d = UserPreferences()
        return UserPreferences(
            themeMode = this[Keys.themeMode].toEnum(d.themeMode),
            amoledBlack = this[Keys.amoledBlack] ?: d.amoledBlack,
            useDynamicColor = this[Keys.useDynamicColor] ?: d.useDynamicColor,
            palette = this[Keys.palette].toEnum(d.palette),
            dynamicCoverColors = this[Keys.dynamicCoverColors] ?: d.dynamicCoverColors,
            accessibleFont = this[Keys.accessibleFont] ?: d.accessibleFont,
            highContrast = this[Keys.highContrast] ?: d.highContrast,
            reduceMotion = this[Keys.reduceMotion] ?: d.reduceMotion,
            nightDimmerEnabled = this[Keys.nightDimmerEnabled] ?: d.nightDimmerEnabled,
            nightDimmerLevel = (this[Keys.nightDimmerLevel] ?: d.nightDimmerLevel).coerceIn(0f, 1f),
            readerGrayscale = this[Keys.readerGrayscale] ?: d.readerGrayscale,
            smartDarkManga = this[Keys.smartDarkManga] ?: d.smartDarkManga,
            paperTint = this[Keys.paperTint].toEnum(d.paperTint),
            paperTintIntensity = (this[Keys.paperTintIntensity] ?: d.paperTintIntensity).coerceIn(0f, 1f),
            smartPanelView = this[Keys.smartPanelView] ?: d.smartPanelView,
            tapZonePreset = this[Keys.tapZonePreset].toEnum(d.tapZonePreset),
            autoFitDoubleSpreads = this[Keys.autoFitDoubleSpreads] ?: d.autoFitDoubleSpreads,
            shakeToSurprise = this[Keys.shakeToSurprise] ?: d.shakeToSurprise,
            volumeKeysNavigation = this[Keys.volumeKeysNavigation] ?: d.volumeKeysNavigation,
            invertVolumeKeys = this[Keys.invertVolumeKeys] ?: d.invertVolumeKeys,
            keepScreenOn = this[Keys.keepScreenOn] ?: d.keepScreenOn,
            rootFolderUri = this[Keys.rootFolderUri]?.takeIf { it.isNotBlank() },
        )
    }

    private fun MutablePreferences.write(p: UserPreferences) {
        this[Keys.themeMode] = p.themeMode.name
        this[Keys.amoledBlack] = p.amoledBlack
        this[Keys.useDynamicColor] = p.useDynamicColor
        this[Keys.palette] = p.palette.name
        this[Keys.dynamicCoverColors] = p.dynamicCoverColors
        this[Keys.accessibleFont] = p.accessibleFont
        this[Keys.highContrast] = p.highContrast
        this[Keys.reduceMotion] = p.reduceMotion
        this[Keys.nightDimmerEnabled] = p.nightDimmerEnabled
        this[Keys.nightDimmerLevel] = p.nightDimmerLevel.coerceIn(0f, 1f)
        this[Keys.readerGrayscale] = p.readerGrayscale
        this[Keys.smartDarkManga] = p.smartDarkManga
        this[Keys.paperTint] = p.paperTint.name
        this[Keys.paperTintIntensity] = p.paperTintIntensity.coerceIn(0f, 1f)
        this[Keys.smartPanelView] = p.smartPanelView
        this[Keys.tapZonePreset] = p.tapZonePreset.name
        this[Keys.autoFitDoubleSpreads] = p.autoFitDoubleSpreads
        this[Keys.shakeToSurprise] = p.shakeToSurprise
        this[Keys.volumeKeysNavigation] = p.volumeKeysNavigation
        this[Keys.invertVolumeKeys] = p.invertVolumeKeys
        this[Keys.keepScreenOn] = p.keepScreenOn
        val cleanRoot = p.rootFolderUri?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanRoot != null) {
            this[Keys.rootFolderUri] = cleanRoot
        } else {
            this.remove(Keys.rootFolderUri)
        }
    }

    private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
        this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default
}
