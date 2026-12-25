package com.grimorio.core.storage.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.grimorio.app.BuildConfig
import com.grimorio.core.database.GrimorioDatabase
import com.grimorio.core.database.dao.BackupDao
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.entity.BookmarkEntity
import com.grimorio.core.database.entity.HiddenFolderEntity
import com.grimorio.core.database.entity.LibraryItemEntity
import com.grimorio.core.database.entity.PinnedReferenceEntity
import com.grimorio.core.database.entity.ReaderSettingsOverrideEntity
import com.grimorio.core.database.entity.ReadingHistoryEntity
import com.grimorio.core.database.entity.ReadingOrderEntity
import com.grimorio.core.database.entity.ReadingOrderItemCrossRef
import com.grimorio.core.database.entity.ReadingProgressEntity
import com.grimorio.core.database.entity.ScrapbookEntryEntity
import com.grimorio.core.database.entity.SeriesNoteEntity
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.core.model.ReadingDirection
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.model.ScrapbookEntryType
import com.grimorio.core.preferences.AppPalette
import com.grimorio.core.preferences.PaperTint
import com.grimorio.core.preferences.TapZonePreset
import com.grimorio.core.preferences.ThemeMode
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
    val themeMode: String = ThemeMode.SYSTEM.name,
    val amoledBlack: Boolean = false,
    val useDynamicColor: Boolean = true,
    val palette: String = AppPalette.INDACO.name,
    val dynamicCoverColors: Boolean = true,
    val accessibleFont: Boolean = false,
    val highContrast: Boolean = false,
    val reduceMotion: Boolean = false,
    val nightDimmerEnabled: Boolean = false,
    val nightDimmerLevel: Float = 0.45f,
    val readerGrayscale: Boolean = false,
    val smartDarkManga: Boolean = false,
    val paperTint: String = PaperTint.OFF.name,
    val paperTintIntensity: Float = 0.6f,
    val smartPanelView: Boolean = false,
    val tapZonePreset: String = TapZonePreset.STANDARD.name,
    val autoFitDoubleSpreads: Boolean = true,
    val shakeToSurprise: Boolean = false,
    val volumeKeysNavigation: Boolean = true,
    val invertVolumeKeys: Boolean = false,
    val keepScreenOn: Boolean = true,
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
data class BackupOrderDto(
    val orderId: Long,
    val name: String,
    val description: String? = null,
    val createdAt: Long,
)

@Serializable
data class BackupOrderItemDto(
    val orderId: Long,
    val itemId: Long,
    val positionIndex: Int,
)

@Serializable
data class BackupScrapbookDto(
    val itemId: Long,
    val type: String,
    val imageZipEntry: String? = null,
    val quoteText: String? = null,
    val pageIndex: Int,
    val note: String? = null,
    val createdAt: Long,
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
data class BackupHiddenFolderDto(
    val folderPath: String,
    val isLocked: Boolean = true,
)

@Serializable
data class BackupManifestDto(
    val formatVersion: Int = 1,
    val createdAtMillis: Long,
    val appVersionName: String,
    val preferences: BackupPreferencesDto,
    val items: List<BackupLibraryItemDto> = emptyList(),
    val progress: List<BackupProgressDto> = emptyList(),
    val readerOverrides: List<BackupReaderOverrideDto> = emptyList(),
    val bookmarks: List<BackupBookmarkDto> = emptyList(),
    val history: List<BackupHistoryDto> = emptyList(),
    val orders: List<BackupOrderDto> = emptyList(),
    val orderItems: List<BackupOrderItemDto> = emptyList(),
    val scrapbook: List<BackupScrapbookDto> = emptyList(),
    val seriesNotes: List<BackupSeriesNoteDto> = emptyList(),
    val pins: List<BackupPinDto> = emptyList(),
    val hiddenFolders: List<BackupHiddenFolderDto> = emptyList(),
)

data class BackupRestoreSummary(
    val restoredItemsCount: Int,
    val restoredProgressCount: Int,
    val restoredNotesAndClipsCount: Int,
)

/**
 * 100% offline `.zip` backup and restore engine for Grimorio.
 *
 * Designed so backups restored either during Onboarding (before SAF folder selection) or from
 * Settings (after SAF folder scan) link seamlessly via `partialHash` without touching user files.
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

            val scrapbookDtos = backupDao.getAllScrapbookEntriesRaw().map { sb ->
                val imgFile = sb.imageCachePath?.let(::File)
                val zipImg = if (imgFile != null && imgFile.exists()) {
                    val zipPath = "scrapbook/${imgFile.name}"
                    mediaToPack[zipPath] = imgFile
                    zipPath
                } else {
                    null
                }
                BackupScrapbookDto(
                    itemId = sb.itemId,
                    type = sb.type.name,
                    imageZipEntry = zipImg,
                    quoteText = sb.quoteText,
                    pageIndex = sb.pageIndex,
                    note = sb.note,
                    createdAt = sb.createdAt,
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
                orders = backupDao.getAllReadingOrders().map {
                    BackupOrderDto(it.orderId, it.name, it.description, it.createdAt)
                },
                orderItems = backupDao.getAllReadingOrderCrossRefs().map {
                    BackupOrderItemDto(it.orderId, it.itemId, it.positionIndex)
                },
                scrapbook = scrapbookDtos,
                seriesNotes = backupDao.getAllSeriesNotes().map {
                    BackupSeriesNoteDto(it.seriesFolderPath, it.title, it.content, it.updatedAt)
                },
                pins = backupDao.getAllPinnedReferences().map {
                    BackupPinDto(it.itemId, it.pageIndex, it.label)
                },
                hiddenFolders = backupDao.getAllHiddenFolders().map {
                    BackupHiddenFolderDto(it.folderPath, it.isLocked)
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
            val scrapbookDir = File(context.filesDir, "scrapbook").apply { mkdirs() }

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
                                cleanName.startsWith("scrapbook/") -> {
                                    val fileName = cleanName.substringAfterLast('/')
                                        .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
                                    if (fileName.isNotBlank()) {
                                        val dest = File(scrapbookDir, fileName)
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

            // 1. Restore user preferences
            userPreferencesRepository.update { manifest.preferences.toDomain() }

            // 2. Transactional database merge & ID remapping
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
                        // Pre-SAF placeholder: DifferentialLibraryScanner automatically relinks it by partialHash!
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

                val orderIdMap = HashMap<Long, Long>()
                for (o in manifest.orders) {
                    val existingOrderId = backupDao.findOrderIdByName(o.name)
                    val targetOrderId = existingOrderId ?: backupDao.insertReadingOrder(
                        ReadingOrderEntity(
                            name = o.name,
                            description = o.description,
                            coverCachePath = null,
                            createdAt = o.createdAt,
                        ),
                    )
                    if (targetOrderId > 0L) {
                        orderIdMap[o.orderId] = targetOrderId
                    }
                }

                for (oi in manifest.orderItems) {
                    val mappedOrder = orderIdMap[oi.orderId] ?: continue
                    val mappedItem = idMap[oi.itemId] ?: continue
                    backupDao.upsertOrderCrossRef(
                        ReadingOrderItemCrossRef(
                            orderId = mappedOrder,
                            itemId = mappedItem,
                            positionIndex = oi.positionIndex,
                        ),
                    )
                }

                for (sb in manifest.scrapbook) {
                    val mappedId = idMap[sb.itemId] ?: continue
                    if (backupDao.countScrapbookEntry(mappedId, sb.createdAt) == 0) {
                        val imgPath = sb.imageZipEntry?.let { restoredMediaPaths[it] }
                        backupDao.insertScrapbookEntry(
                            ScrapbookEntryEntity(
                                itemId = mappedId,
                                type = parseEnumOrDefault(sb.type, ScrapbookEntryType.IMAGE_CROP),
                                imageCachePath = imgPath,
                                quoteText = sb.quoteText,
                                pageIndex = sb.pageIndex,
                                note = sb.note,
                                createdAt = sb.createdAt,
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

                for (hf in manifest.hiddenFolders) {
                    backupDao.upsertHiddenFolder(
                        HiddenFolderEntity(
                            folderPath = hf.folderPath,
                            isLocked = hf.isLocked,
                        ),
                    )
                }
            }

            BackupRestoreSummary(
                restoredItemsCount = idMap.size,
                restoredProgressCount = restoredProgress,
                restoredNotesAndClipsCount = manifest.seriesNotes.size + manifest.scrapbook.size,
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
    dynamicCoverColors = dynamicCoverColors,
    accessibleFont = accessibleFont,
    highContrast = highContrast,
    reduceMotion = reduceMotion,
    nightDimmerEnabled = nightDimmerEnabled,
    nightDimmerLevel = nightDimmerLevel,
    readerGrayscale = readerGrayscale,
    smartDarkManga = smartDarkManga,
    paperTint = paperTint.name,
    paperTintIntensity = paperTintIntensity,
    smartPanelView = smartPanelView,
    tapZonePreset = tapZonePreset.name,
    autoFitDoubleSpreads = autoFitDoubleSpreads,
    shakeToSurprise = shakeToSurprise,
    volumeKeysNavigation = volumeKeysNavigation,
    invertVolumeKeys = invertVolumeKeys,
    keepScreenOn = keepScreenOn,
)

private inline fun <reified E : Enum<E>> String.asBackupEnum(fallback: E): E =
    enumValues<E>().firstOrNull { it.name == this } ?: fallback

internal fun BackupPreferencesDto.toDomain(): UserPreferences {
    return UserPreferences(
        themeMode = themeMode.asBackupEnum(ThemeMode.SYSTEM),
        amoledBlack = amoledBlack,
        useDynamicColor = useDynamicColor,
        palette = palette.asBackupEnum(AppPalette.INDACO),
        dynamicCoverColors = dynamicCoverColors,
        accessibleFont = accessibleFont,
        highContrast = highContrast,
        reduceMotion = reduceMotion,
        nightDimmerEnabled = nightDimmerEnabled,
        nightDimmerLevel = nightDimmerLevel.coerceIn(0f, 1f),
        readerGrayscale = readerGrayscale,
        smartDarkManga = smartDarkManga,
        paperTint = paperTint.asBackupEnum(PaperTint.OFF),
        paperTintIntensity = paperTintIntensity.coerceIn(0f, 1f),
        smartPanelView = smartPanelView,
        tapZonePreset = tapZonePreset.asBackupEnum(TapZonePreset.STANDARD),
        autoFitDoubleSpreads = autoFitDoubleSpreads,
        shakeToSurprise = shakeToSurprise,
        volumeKeysNavigation = volumeKeysNavigation,
        invertVolumeKeys = invertVolumeKeys,
        keepScreenOn = keepScreenOn,
    )
}
