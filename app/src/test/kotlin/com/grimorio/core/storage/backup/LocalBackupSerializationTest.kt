package com.grimorio.core.storage.backup

import com.grimorio.core.preferences.AnimationStyle
import com.grimorio.core.preferences.AppPalette
import com.grimorio.core.preferences.HomeCardDensity
import com.grimorio.core.preferences.HomeClickBehavior
import com.grimorio.core.preferences.PaperTint
import com.grimorio.core.preferences.TapZonePreset
import com.grimorio.core.preferences.ThemeMode
import com.grimorio.core.preferences.UiTextScale
import com.grimorio.core.preferences.UserPreferences
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalBackupSerializationTest {

    @Test
    fun `round-trips BackupManifestDto preferences and remaps item override targets cleanly`() {
        val prefs = UserPreferences(
            themeMode = ThemeMode.DARK,
            amoledBlack = true,
            useDynamicColor = false,
            palette = AppPalette.CREMISI,
            animationStyle = AnimationStyle.ESSENTIAL,
            homeCardDensity = HomeCardDensity.SPACIOUS,
            showHomeFormatBadges = false,
            showHomeProgressBars = true,
            uiTextScale = UiTextScale.LARGE,
            accessibleFont = true,
            autoFullScreenReader = true,
            customReaderBrightnessEnabled = true,
            customReaderBrightness = 0.65f,
            paperTint = PaperTint.PERGAMENA,
            tapZonePreset = TapZonePreset.KINDLE_L,
            readerPageTurnDepth = false,
            readerHapticFeedback = false,
            confirmExitReader = true,
            homeClickBehavior = HomeClickBehavior.OPEN_READER,
            autoScanOnStartup = false,
        )
        val manifest = BackupManifestDto(
            createdAtMillis = 1766650000000L,
            appVersionName = "1.0.0",
            preferences = prefs.toBackupDto(),
            items = listOf(
                BackupLibraryItemDto(
                    id = 42L,
                    partialHash = "abc123hash",
                    fileName = "Berserk_v01.cbz",
                    fileSize = 52_000_000L,
                    lastModified = 100L,
                    format = "CBZ",
                    folderPath = "Manga/Berserk",
                    title = "Berserk Vol. 1",
                    category = "MANGA",
                    isUserEdited = true,
                ),
            ),
            seriesNotes = listOf(
                BackupSeriesNoteDto("Manga/Berserk", "Gatsu", "Lo Spadaccino Nero", 200L),
            ),
        )

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val encoded = json.encodeToString(manifest)
        val decoded = json.decodeFromString<BackupManifestDto>(encoded)

        assertEquals(prefs, decoded.preferences.toDomain())
        assertEquals(1, decoded.items.size)
        assertEquals("Berserk Vol. 1", decoded.items.first().title)
        assertEquals("item:99", LocalBackupManager.remapOverrideTargetId("item:42", mapOf(42L to 99L)))
        assertNull(LocalBackupManager.remapOverrideTargetId("item:404", mapOf(42L to 99L)))
        assertEquals(
            "folder:Manga/Berserk",
            LocalBackupManager.remapOverrideTargetId("folder:Manga/Berserk", emptyMap()),
        )
    }
}
