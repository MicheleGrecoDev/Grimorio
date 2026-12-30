package com.grimorio.core.storage.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.grimorio.app.BuildConfig
import com.grimorio.core.database.GrimorioDatabase
import com.grimorio.core.database.dao.BackupDao
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.entity.BookmarkEntity
import com.grimorio.core.database.entity.LibraryItemEntity
import com.grimorio.core.database.entity.PinnedReferenceEntity
import com.grimorio.core.database.entity.ReaderSettingsOverrideEntity
import com.grimorio.core.database.entity.ReadingHistoryEntity
import com.grimorio.core.database.entity.ReadingProgressEntity
import com.grimorio.core.database.entity.SeriesNoteEntity
import com.grimorio.core.database.entity.TextHighlightEntity
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.core.model.ReadingDirection
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.preferences.AnimationStyle
import com.grimorio.core.preferences.AppPalette
import com.grimorio.core.preferences.HomeCardDensity
import com.grimorio.core.preferences.HomeClickBehavior
import com.grimorio.core.preferences.PaperTint
import com.grimorio.core.preferences.TapZonePreset
import com.grimorio.core.preferences.ThemeMode
import com.grimorio.core.preferences.UiTextScale
import com.grimorio.core.preferences.UserPreferences
import com.grimorio.core.preferences.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class BackupPreferencesDto(
    val themeMode: String = ThemeMode.DARK.name,
    val amoledBlack: Boolean = false,
    val useDynamicColor: Boolean = false,
    val palette: String = AppPalette.INDACO.name,
    val animationStyle: String = AnimationStyle.FANTASY_FLUID.name,
    val homeCardDensity: String = HomeCardDensity.BALANCED.name,
    val showHomeFormatBadges: Boolean = true,
    val showHomeProgressBars: Boolean = true,
    val uiTextScale: String = UiTextScale.DEFAULT.name,
    val accessibleFont: Boolean = false,
    val highContrast: Boolean = false,
    val reduceMotion: Boolean = false,
    val autoFullScreenReader: Boolean = false,
    val customReaderBrightnessEnabled: Boolean = false,
    val customReaderBrightness: Float = 0.72f,
    val nightDimmerEnabled: Boolean = false,
    val nightDimmerLevel: Float = 0.45f,
    val readerGrayscale: Boolean = false,
    val smartDarkManga: Boolean = false,
    val paperTint: String = PaperTint.OFF.name,
    val paperTintIntensity: Float = 0.6f,
    val smartPanelView: Boolean = false,
    val tapZonePreset: String = TapZonePreset.STANDARD.name,
    val autoFitDoubleSpreads: Boolean = true,
    val offsetCoverPage: Boolean = true,
    val readerPageTurnDepth: Boolean = true,
    val volumeKeysNavigation: Boolean = true,
    val invertVolumeKeys: Boolean = false,
    val keepScreenOn: Boolean = true,
    val readerHapticFeedback: Boolean = true,
    val confirmExitReader: Boolean = false,
    val homeClickBehavior: String = HomeClickBehavior.OPEN_DETAILS.name,
    val autoScanOnStartup: Boolean = true,
)

@Serializable
data class BackupLibraryItemDto(
    val id: Long,
    val partialHash: String,
    val fileName: String,
    val fileSize: Long,
    val lastModified: Long,
    val format: String,
    val folderPath: String,
    val title: String,
    val author: String? = null,
    val seriesName: String? = null,
    val volumeNumber: Float? = null,
    val category: String,
    val isUserEdited: Boolean,
    val customCoverZipEntry: String? = null,
)

@Serializable
data class BackupProgressDto(
    val itemId: Long,
    val currentPage: Int,
    val totalPages: Int,
    val locatorJson: String? = null,
    val progressPercent: Float,
    val lastReadTimestamp: Long,
    val status: String,
)

@Serializable
data class BackupReaderOverrideDto(
    val targetId: String,
    val readingDirection: String,
    val scaleType: String,
    val autoCrop: Boolean = false,
    val keepScreenOn: Boolean = true,
)

@Serializable
data class BackupBookmarkDto(
    val itemId: Long,
    val pageIndex: Int,
    val note: String? = null,
    val createdAt: Long,
)

@Serializable
data class BackupHistoryDto(
    val itemId: Long,
    val timestamp: Long,
    val pagesReadInSession: Int,
    val durationMillis: Long,
    val lastPageReached: Int,
)

@Serializable
data class BackupSeriesNoteDto(
    val seriesFolderPath: String,
    val title: String,
    val content: String,
    val updatedAt: Long,
)

@Serializable
data class BackupPinDto(
    val itemId: Long,
    val pageIndex: Int,
    val label: String,
)

@Serializable
data class BackupHighlightDto(
    val itemId: Long,
    val pageIndex: Int,
    val selectedText: String,
    val startOffset: Int,
    val endOffset: Int,
    val createdAt: Long,
)

@Serializable
data class BackupManifestDto(
    val formatVersion: Int = 2,
    val createdAtMillis: Long,
    val appVersionName: String,
    val preferences: BackupPreferencesDto,
    val items: List<BackupLibraryItemDto> = emptyList(),
    val progress: List<BackupProgressDto> = emptyList(),
    val readerOverrides: List<BackupReaderOverrideDto> = emptyList(),
    val bookmarks: List<BackupBookmarkDto> = emptyList(),
    val history: List<BackupHistoryDto> = emptyList(),
    val seriesNotes: List<BackupSeriesNoteDto> = emptyList(),
    val pins: List<BackupPinDto> = emptyList(),
    val highlights: List<BackupHighlightDto> = emptyList(),
)

data class BackupRestoreSummary(
    val restoredItemsCount: Int,
    val restoredProgressCount: Int,
    val restoredNotesAndClipsCount: Int,
)

/**
 * 100% offline `.zip` backup and restore engine for Grimorio.
 */
class LocalBackupManager(
    private val context: Context,
    private val database: GrimorioDatabase,
    private val backupDao: BackupDao,
    private val libraryDao: LibraryDao,
    private val userPreferencesRepository: UserPreferencesRepository,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun exportBackupToUri(destinationUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = userPreferencesRepository.awaitLoaded()
            val rawItems = backupDao.getAllLibraryItemsRaw()
            val mediaToPack = LinkedHashMap<String, File>()

            val itemDtos = rawItems.map { entity ->
                val coverFile = entity.coverCachePath?.let(::File)
                val customCoverEntry = if (
                    entity.isUserEdited &&
                    coverFile != null &&
                    coverFile.exists() &&
                    coverFile.name.startsWith("custom_")
                ) {
                    val zipPath = "covers/${coverFile.name}"
                    mediaToPack[zipPath] = coverFile
                    zipPath
                } else {
                    null
                }

                BackupLibraryItemDto(
                    id = entity.id,
                    partialHash = entity.partialHash,
                    fileName = entity.fileName,
                    fileSize = entity.fileSize,
                    lastModified = entity.lastModified,
                    format = entity.format.name,
                    folderPath = entity.folderPath,
                    title = entity.title,
                    author = entity.author,
                    seriesName = entity.seriesName,
                    volumeNumber = entity.volumeNumber,
                    category = entity.category.name,
                    isUserEdited = entity.isUserEdited,
                    customCoverZipEntry = customCoverEntry,
                )
            }

            val manifest = BackupManifestDto(
                createdAtMillis = System.currentTimeMillis(),
                appVersionName = BuildConfig.VERSION_NAME,
                preferences = prefs.toBackupDto(),
                items = itemDtos,
                progress = backupDao.getAllReadingProgress().map {
                    BackupProgressDto(
                        itemId = it.itemId,
                        currentPage = it.currentPage,
                        totalPages = it.totalPages,
                        locatorJson = it.locatorJson,
                        progressPercent = it.progressPercent,
                        lastReadTimestamp = it.lastReadTimestamp,
                        status = it.status.name,
                    )
                },
                readerOverrides = backupDao.getAllReaderOverrides().map {
                    BackupReaderOverrideDto(
                        targetId = it.targetId,
                        readingDirection = it.readingDirection.name,
                        scaleType = it.scaleType.name,
                        autoCrop = it.autoCrop,
                        keepScreenOn = it.keepScreenOn,
                    )
                },
                bookmarks = backupDao.getAllBookmarks().map {
                    BackupBookmarkDto(it.itemId, it.pageIndex, it.note, it.createdAt)
                },
                history = backupDao.getAllReadingHistory().map {
                    BackupHistoryDto(it.itemId, it.timestamp, it.pagesReadInSession, it.durationMillis, it.lastPageReached)
                },
                seriesNotes = backupDao.getAllSeriesNotes().map {
                    BackupSeriesNoteDto(it.seriesFolderPath, it.title, it.content, it.updatedAt)
                },
                pins = backupDao.getAllPinnedReferences().map {
                    BackupPinDto(it.itemId, it.pageIndex, it.label)
                },
                highlights = backupDao.getAllTextHighlights().map {
                    BackupHighlightDto(it.itemId, it.pageIndex, it.selectedText, it.startOffset, it.endOffset, it.createdAt)
                },
            )

            val outStream = context.contentResolver.openOutputStream(destinationUri)
                ?: throw IllegalStateException("Impossibile scrivere il file di backup selezionato")

            outStream.use { rawOut ->
                ZipOutputStream(rawOut.buffered()).use { zos ->
                    zos.putNextEntry(ZipEntry(MANIFEST_ENTRY_NAME))
                    zos.write(json.encodeToString(manifest).toByteArray(Charsets.UTF_8))
                    zos.closeEntry()

                    for ((zipEntryName, srcFile) in mediaToPack) {
                        if (!srcFile.exists()) continue
                        zos.putNextEntry(ZipEntry(zipEntryName))
                        srcFile.inputStream().buffered().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }

            itemDtos.size
        }
    }

    suspend fun importBackupFromUri(sourceUri: Uri): Result<BackupRestoreSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val coversDir = File(context.filesDir, "covers").apply { mkdirs() }

            var manifestJson: String? = null
            val restoredMediaPaths = HashMap<String, String>()

            val inStream = context.contentResolver.openInputStream(sourceUri)
                ?: throw IllegalStateException("Impossibile leggere il file .zip selezionato")

            inStream.use { rawIn ->
                ZipInputStream(rawIn.buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val cleanName = entry.name.replace('\\', '/').trimStart('/')
                            when {
                                cleanName == MANIFEST_ENTRY_NAME -> {
                                    val baos = ByteArrayOutputStream()
                                    zis.copyTo(baos)
                                    manifestJson = baos.toString(Charsets.UTF_8.name())
                                }
                                cleanName.startsWith("covers/") -> {
                                    val fileName = cleanName.substringAfterLast('/')
                                        .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
                                    if (fileName.isNotBlank()) {
                                        val dest = File(coversDir, fileName)
                                        FileOutputStream(dest).use { zis.copyTo(it) }
                                        restoredMediaPaths[cleanName] = dest.absolutePath
                                    }
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            val rawManifest = manifestJson
                ?: throw IllegalArgumentException("Archivio .zip non valido: manifest.json di Grimorio assente")
            val manifest = decodeManifestJson(rawManifest)

            userPreferencesRepository.update { current ->
                manifest.preferences.toDomain().copy(
                    rootFolderUri = current.rootFolderUri,
                    hasCompletedOnboarding = current.hasCompletedOnboarding,
                )
            }

            var restoredProgress = 0
            val idMap = HashMap<Long, Long>()

            database.withTransaction {
                val existingItems = backupDao.getAllLibraryItemsRaw()
                val existingByHash = existingItems
                    .filter { it.partialHash.isNotBlank() }
                    .groupBy { it.partialHash }
                val existingByPath = existingItems.associateBy { "${it.folderPath}/${it.fileName}" }

                for (dto in manifest.items) {
                    val format = parseEnumOrDefault(dto.format, BookFormat.CBZ)
                    val category = parseEnumOrDefault(dto.category, BookCategory.COMIC)
                    val customCoverPath = dto.customCoverZipEntry?.let { restoredMediaPaths[it] }

                    val matched = (if (dto.partialHash.isNotBlank()) existingByHash[dto.partialHash]?.firstOrNull() else null)
                        ?: existingByPath["${dto.folderPath}/${dto.fileName}"]

                    if (matched != null) {
                        idMap[dto.id] = matched.id
                        if (dto.isUserEdited) {
                            libraryDao.updateUserMetadata(
                                id = matched.id,
                                title = dto.title,
                                author = dto.author,
                                seriesName = dto.seriesName,
                                volumeNumber = dto.volumeNumber,
                                category = category,
                                coverCachePath = customCoverPath,
                            )
                        }
                    } else {
                        val placeholderUri = "grimorio-backup://pending/${dto.id}/${dto.partialHash.ifBlank { dto.fileName }}"
                        val insertedId = backupDao.insertPendingLibraryItem(
                            LibraryItemEntity(
                                uri = placeholderUri,
                                partialHash = dto.partialHash,
                                fileName = dto.fileName,
                                fileSize = dto.fileSize,
                                lastModified = dto.lastModified,
                                format = format,
                                folderPath = dto.folderPath,
                                title = dto.title,
                                author = dto.author,
                                seriesName = dto.seriesName,
                                volumeNumber = dto.volumeNumber,
                                category = category,
                                coverCachePath = customCoverPath,
                                isUserEdited = dto.isUserEdited,
                                hasError = false,
                            ),
                        )
                        if (insertedId > 0L) {
                            idMap[dto.id] = insertedId
                        }
                    }
                }

                for (p in manifest.progress) {
                    val mappedId = idMap[p.itemId] ?: continue
                    backupDao.upsertProgress(
                        ReadingProgressEntity(
                            itemId = mappedId,
                            currentPage = p.currentPage,
                            totalPages = p.totalPages,
                            locatorJson = p.locatorJson,
                            progressPercent = p.progressPercent,
                            lastReadTimestamp = p.lastReadTimestamp,
                            status = parseEnumOrDefault(p.status, ReadingStatus.READING),
                        ),
                    )
                    restoredProgress++
                }

                for (ov in manifest.readerOverrides) {
                    val remappedTarget = remapOverrideTargetId(ov.targetId, idMap) ?: continue
                    backupDao.upsertReaderOverride(
                        ReaderSettingsOverrideEntity(
                            targetId = remappedTarget,
                            readingDirection = parseEnumOrDefault(ov.readingDirection, ReadingDirection.LTR),
                            scaleType = parseEnumOrDefault(ov.scaleType, ReaderScaleType.FIT_WIDTH),
                            autoCrop = ov.autoCrop,
                            keepScreenOn = ov.keepScreenOn,
                        ),
                    )
                }

                for (b in manifest.bookmarks) {
                    val mappedId = idMap[b.itemId] ?: continue
                    if (backupDao.countBookmark(mappedId, b.pageIndex) == 0) {
                        backupDao.insertBookmark(
                            BookmarkEntity(
                                itemId = mappedId,
                                pageIndex = b.pageIndex,
                                note = b.note,
                                createdAt = b.createdAt,
                            ),
                        )
                    }
                }

                for (h in manifest.history) {
                    val mappedId = idMap[h.itemId] ?: continue
                    if (backupDao.countHistorySession(mappedId, h.timestamp) == 0) {
                        backupDao.insertHistorySession(
                            ReadingHistoryEntity(
                                itemId = mappedId,
                                timestamp = h.timestamp,
                                pagesReadInSession = h.pagesReadInSession,
                                durationMillis = h.durationMillis,
                                lastPageReached = h.lastPageReached,
                            ),
                        )
                    }
                }

                for (note in manifest.seriesNotes) {
                    val existingNoteId = backupDao.findSeriesNoteId(note.seriesFolderPath, note.title) ?: 0L
                    backupDao.upsertSeriesNote(
                        SeriesNoteEntity(
                            id = existingNoteId,
                            seriesFolderPath = note.seriesFolderPath,
                            title = note.title,
                            content = note.content,
                            updatedAt = note.updatedAt,
                        ),
                    )
                }

                for (pin in manifest.pins) {
                    val mappedId = idMap[pin.itemId] ?: continue
                    backupDao.upsertPinnedReference(
                        PinnedReferenceEntity(
                            itemId = mappedId,
                            pageIndex = pin.pageIndex,
                            label = pin.label,
                        ),
                    )
                }

                for (hl in manifest.highlights) {
                    val mappedId = idMap[hl.itemId] ?: continue
                    if (backupDao.countTextHighlight(mappedId, hl.pageIndex, hl.startOffset, hl.endOffset) == 0) {
                        backupDao.insertTextHighlight(
                            TextHighlightEntity(
                                itemId = mappedId,
                                pageIndex = hl.pageIndex,
                                selectedText = hl.selectedText,
                                startOffset = hl.startOffset,
                                endOffset = hl.endOffset,
                                createdAt = hl.createdAt,
                            ),
                        )
                    }
                }
            }

            BackupRestoreSummary(
                restoredItemsCount = idMap.size,
                restoredProgressCount = restoredProgress,
                restoredNotesAndClipsCount = manifest.seriesNotes.size,
            )
        }
    }

    internal fun encodeManifestJson(manifest: BackupManifestDto): String =
        json.encodeToString(manifest)

    internal fun decodeManifestJson(raw: String): BackupManifestDto =
        json.decodeFromString(raw)

    companion object {
        const val MANIFEST_ENTRY_NAME = "grimorio_backup_manifest.json"

        internal fun remapOverrideTargetId(targetId: String, itemIdMap: Map<Long, Long>): String? {
            return if (targetId.startsWith("item:")) {
                val oldId = targetId.removePrefix("item:").toLongOrNull() ?: return null
                val mapped = itemIdMap[oldId] ?: return null
                "item:$mapped"
            } else {
                targetId
            }
        }

        private inline fun <reified E : Enum<E>> parseEnumOrDefault(raw: String, fallback: E): E =
            enumValues<E>().firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: fallback
    }
}

internal fun UserPreferences.toBackupDto(): BackupPreferencesDto = BackupPreferencesDto(
    themeMode = themeMode.name,
    amoledBlack = amoledBlack,
    useDynamicColor = useDynamicColor,
    palette = palette.name,
    animationStyle = animationStyle.name,
    homeCardDensity = homeCardDensity.name,
    showHomeFormatBadges = showHomeFormatBadges,
    showHomeProgressBars = showHomeProgressBars,
    uiTextScale = uiTextScale.name,
    accessibleFont = accessibleFont,
    highContrast = highContrast,
    reduceMotion = reduceMotion,
    autoFullScreenReader = autoFullScreenReader,
    customReaderBrightnessEnabled = customReaderBrightnessEnabled,
    customReaderBrightness = customReaderBrightness,
    nightDimmerEnabled = nightDimmerEnabled,
    nightDimmerLevel = nightDimmerLevel,
    readerGrayscale = readerGrayscale,
    smartDarkManga = smartDarkManga,
    paperTint = paperTint.name,
    paperTintIntensity = paperTintIntensity,
    smartPanelView = smartPanelView,
    tapZonePreset = tapZonePreset.name,
    autoFitDoubleSpreads = autoFitDoubleSpreads,
    offsetCoverPage = offsetCoverPage,
    readerPageTurnDepth = readerPageTurnDepth,
    volumeKeysNavigation = volumeKeysNavigation,
    invertVolumeKeys = invertVolumeKeys,
    keepScreenOn = keepScreenOn,
    readerHapticFeedback = readerHapticFeedback,
    confirmExitReader = confirmExitReader,
    homeClickBehavior = homeClickBehavior.name,
    autoScanOnStartup = autoScanOnStartup,
)

private inline fun <reified E : Enum<E>> String.asBackupEnum(fallback: E): E =
    enumValues<E>().firstOrNull { it.name == this } ?: fallback

internal fun BackupPreferencesDto.toDomain(): UserPreferences {
    val resolvedAnim = animationStyle.asBackupEnum(
        if (reduceMotion) AnimationStyle.REDUCED else AnimationStyle.FANTASY_FLUID,
    )
    return UserPreferences(
        themeMode = themeMode.asBackupEnum(ThemeMode.DARK),
        amoledBlack = amoledBlack,
        useDynamicColor = useDynamicColor,
        palette = palette.asBackupEnum(AppPalette.INDACO),
        animationStyle = resolvedAnim,
        homeCardDensity = homeCardDensity.asBackupEnum(HomeCardDensity.BALANCED),
        showHomeFormatBadges = showHomeFormatBadges,
        showHomeProgressBars = showHomeProgressBars,
        uiTextScale = uiTextScale.asBackupEnum(UiTextScale.DEFAULT),
        accessibleFont = accessibleFont,
        highContrast = highContrast,
        reduceMotion = reduceMotion || resolvedAnim == AnimationStyle.REDUCED,
        autoFullScreenReader = autoFullScreenReader,
        customReaderBrightnessEnabled = customReaderBrightnessEnabled,
        customReaderBrightness = customReaderBrightness.coerceIn(0.05f, 1f),
        nightDimmerEnabled = nightDimmerEnabled,
        nightDimmerLevel = nightDimmerLevel.coerceIn(0f, 1f),
        readerGrayscale = readerGrayscale,
        smartDarkManga = smartDarkManga,
        paperTint = paperTint.asBackupEnum(PaperTint.OFF),
        paperTintIntensity = paperTintIntensity.coerceIn(0f, 1f),
        smartPanelView = smartPanelView,
        tapZonePreset = tapZonePreset.asBackupEnum(TapZonePreset.STANDARD),
        autoFitDoubleSpreads = autoFitDoubleSpreads,
        offsetCoverPage = offsetCoverPage,
        readerPageTurnDepth = readerPageTurnDepth,
        volumeKeysNavigation = volumeKeysNavigation,
        invertVolumeKeys = invertVolumeKeys,
        keepScreenOn = keepScreenOn,
        readerHapticFeedback = readerHapticFeedback,
        confirmExitReader = confirmExitReader,
        homeClickBehavior = homeClickBehavior.asBackupEnum(HomeClickBehavior.OPEN_DETAILS),
        autoScanOnStartup = autoScanOnStartup,
    )
}
