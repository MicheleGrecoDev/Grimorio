package com.grimorio.core.storage.sync

import android.content.Context
import android.net.Uri
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.dao.ReadingProgressDao
import com.grimorio.core.database.entity.LibraryItemEntity
import com.grimorio.core.database.entity.LibraryScanSnapshot
import com.grimorio.core.database.entity.ReadingProgressEntity
import com.grimorio.core.metadata.MetadataExtractor
import com.grimorio.core.metadata.SmartFilenameParser
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.storage.cover.CoverCacheManager
import com.grimorio.core.storage.hash.PartialFileHasher
import com.grimorio.core.storage.preferences.LibraryPreferencesRepository
import com.grimorio.core.storage.saf.SafFastScanner
import com.grimorio.core.storage.saf.ScannedSafDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class ScanProgressUpdate(
    val processedCount: Int,
    val totalCount: Int,
    val currentFileName: String,
)

data class DifferentialScanSummary(
    val totalDiscovered: Int,
    val unchangedSkipped: Int,
    val insertedCount: Int,
    val updatedCount: Int,
    val relinkedMovedCount: Int,
    val removedCount: Int,
    val corruptedCount: Int,
)

/**
 * Non-destructive differential library synchronizer executing on `Dispatchers.IO`.
 *
 * Inserts/updates Room rows immediately per file so Home updates reactively in real time.
 */
class DifferentialLibraryScanner(
    private val context: Context,
    private val safFastScanner: SafFastScanner,
    private val partialFileHasher: PartialFileHasher,
    private val metadataExtractor: MetadataExtractor,
    private val smartFilenameParser: SmartFilenameParser,
    private val coverCacheManager: CoverCacheManager,
    private val libraryDao: LibraryDao,
    private val readingProgressDao: ReadingProgressDao,
    private val preferencesRepository: LibraryPreferencesRepository,
) {
    private val scanMutex = Mutex()

    suspend fun synchronize(
        treeUri: Uri,
        onProgress: suspend (ScanProgressUpdate) -> Unit = {},
    ): DifferentialScanSummary = scanMutex.withLock {
        withContext(Dispatchers.IO) {
            val scanResult = safFastScanner.scanLibraryTreeWithCovers(treeUri)
            val discoveredDocs = scanResult.documents
            val docsPerFolder = discoveredDocs.groupingBy { it.folderPath }.eachCount()
            val cachedFolderCovers = HashMap<String, String>()
            for ((folderPath, coverUri) in scanResult.folderCoverUris) {
                coverCacheManager.cacheExternalFolderCover(folderPath, coverUri)?.let { cachedPath ->
                    cachedFolderCovers[folderPath] = cachedPath
                }
            }

            val allSnapshots = libraryDao.getAllScanSnapshots()
            val presentUris = discoveredDocs.mapTo(HashSet(discoveredDocs.size * 2)) { it.uriString }
            val existingByUri = allSnapshots.associateBy { it.uri }

            val missingCandidatesByHash = HashMap<String, ArrayDeque<LibraryScanSnapshot>>()
            for (snapshot in allSnapshots) {
                if (snapshot.uri !in presentUris && snapshot.partialHash.isNotBlank()) {
                    missingCandidatesByHash
                        .getOrPut(snapshot.partialHash) { ArrayDeque() }
                        .addLast(snapshot)
                }
            }

            val retainedSnapshotIds = HashSet<Long>(allSnapshots.size)
            var unchangedSkipped = 0
            var insertedCount = 0
            var updatedCount = 0
            var relinkedMovedCount = 0
            var corruptedCount = 0

            val total = discoveredDocs.size
            discoveredDocs.forEachIndexed { index, doc ->
                coroutineContext.ensureActive()
                onProgress(
                    ScanProgressUpdate(
                        processedCount = index + 1,
                        totalCount = total,
                        currentFileName = doc.fileName,
                    ),
                )

                val folderCoverPath = cachedFolderCovers[doc.folderPath]
                val preferExternalCover = folderCoverPath?.takeIf { (docsPerFolder[doc.folderPath] ?: 0) == 1 }

                val matchedByUri = existingByUri[doc.uriString]
                try {
                    if (matchedByUri != null) {
                        retainedSnapshotIds.add(matchedByUri.id)
                        val existingProgress = readingProgressDao.getProgress(matchedByUri.id)
                        val missingTotalPages = (existingProgress?.totalPages ?: 0) <= 0
                        val needsExternalUpgrade = !matchedByUri.isUserEdited &&
                            preferExternalCover != null &&
                            matchedByUri.coverCachePath != preferExternalCover
                        val isUnchanged = matchedByUri.fileSize == doc.fileSize &&
                            matchedByUri.lastModified == doc.lastModified &&
                            !matchedByUri.hasError &&
                            !needsExternalUpgrade &&
                            !missingTotalPages &&
                            coverCacheManager.isCoverCached(matchedByUri.coverCachePath)

                        if (isUnchanged) {
                            unchangedSkipped++
                            return@forEachIndexed
                        }

                        val hadError = processModifiedExistingDocument(
                            doc = doc,
                            existing = matchedByUri,
                            fallbackFolderCoverPath = folderCoverPath,
                            preferExternalCoverPath = preferExternalCover,
                        )
                        if (hadError) corruptedCount++
                        updatedCount++
                    } else {
                        val outcome = processNewOrMovedDocument(
                            doc = doc,
                            missingCandidatesByHash = missingCandidatesByHash,
                            fallbackFolderCoverPath = folderCoverPath,
                            preferExternalCoverPath = preferExternalCover,
                        )
                        if (outcome.hasError) corruptedCount++
                        if (outcome.relinkedSnapshotId != null) {
                            retainedSnapshotIds.add(outcome.relinkedSnapshotId)
                            relinkedMovedCount++
                        } else {
                            insertedCount++
                        }
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    // Isolate individual file failures so one unreadable/corrupt file never aborts the whole scan
                    corruptedCount++
                }
            }

            // Clean DB entries for files no longer present anywhere in the active root directory
            val staleSnapshots = allSnapshots.filter { it.id !in retainedSnapshotIds }
            if (staleSnapshots.isNotEmpty()) {
                libraryDao.deleteItemsSafely(staleSnapshots.map { it.id })
                val activeCoverPaths = libraryDao.getAllScanSnapshots()
                    .mapNotNullTo(HashSet()) { it.coverCachePath }
                for (stale in staleSnapshots) {
                    if (stale.coverCachePath != null && stale.coverCachePath !in activeCoverPaths) {
                        coverCacheManager.deleteAutoCoverIfOrphan(stale.coverCachePath)
                    }
                }
            }

            preferencesRepository.recordSyncCompleted()

            DifferentialScanSummary(
                totalDiscovered = total,
                unchangedSkipped = unchangedSkipped,
                insertedCount = insertedCount,
                updatedCount = updatedCount,
                relinkedMovedCount = relinkedMovedCount,
                removedCount = staleSnapshots.size,
                corruptedCount = corruptedCount,
            )
        }
    }

    private suspend fun seedTotalPagesIfMissing(itemId: Long, detectedTotalPages: Int?) {
        val pages = detectedTotalPages?.takeIf { it > 0 } ?: return
        val existing = readingProgressDao.getProgress(itemId)
        if (existing == null) {
            readingProgressDao.upsertProgress(
                ReadingProgressEntity(
                    itemId = itemId,
                    currentPage = 0,
                    totalPages = pages,
                    locatorJson = null,
                    progressPercent = 0f,
                    lastReadTimestamp = 0L,
                    status = ReadingStatus.UNREAD,
                ),
            )
        } else if (existing.totalPages <= 0) {
            readingProgressDao.upsertProgress(existing.copy(totalPages = pages))
        }
    }

    private suspend fun processModifiedExistingDocument(
        doc: ScannedSafDocument,
        existing: LibraryScanSnapshot,
        fallbackFolderCoverPath: String?,
        preferExternalCoverPath: String?,
    ): Boolean {
        val pfd = runCatching { context.contentResolver.openFileDescriptor(doc.uri, "r") }.getOrNull()
        if (pfd == null) {
            libraryDao.markItemError(existing.id, hasError = true)
            return true
        }

        return pfd.use { descriptor ->
            val hash = runCatching {
                partialFileHasher.compute(descriptor, fallbackSize = doc.fileSize)
            }.getOrDefault(existing.partialHash)

            val metadata = runCatching {
                metadataExtractor.extract(descriptor, doc.fileName, doc.folderPath, doc.format)
            }.getOrElse {
                smartFilenameParser.parse(doc.fileName, doc.folderPath, doc.format)
            }

            val coverResult = runCatching {
                coverCacheManager.extractCoverAndPageCount(
                    pfd = descriptor,
                    partialHash = hash,
                    format = doc.format,
                    fallbackCoverPath = fallbackFolderCoverPath,
                    preferExternalCoverPath = preferExternalCoverPath,
                )
            }.getOrNull()

            if (existing.isUserEdited) {
                val fallbackCover = if (coverCacheManager.isCoverCached(existing.coverCachePath)) {
                    existing.coverCachePath
                } else {
                    coverResult?.coverCachePath
                }
                libraryDao.updateSystemAttributesPreservingEdits(
                    id = existing.id,
                    uri = doc.uriString,
                    partialHash = hash,
                    fileName = doc.fileName,
                    fileSize = doc.fileSize,
                    lastModified = doc.lastModified,
                    folderPath = doc.folderPath,
                    fallbackCoverCachePath = fallbackCover,
                    hasError = false,
                )
            } else {
                val category = metadata.suggestedCategory
                    ?: smartFilenameParser.inferCategory(doc.fileName, doc.folderPath, doc.format)

                libraryDao.updateScannedItemIfUnedited(
                    id = existing.id,
                    uri = doc.uriString,
                    partialHash = hash,
                    fileName = doc.fileName,
                    fileSize = doc.fileSize,
                    lastModified = doc.lastModified,
                    folderPath = doc.folderPath,
                    title = metadata.title,
                    author = metadata.author,
                    seriesName = metadata.seriesName,
                    volumeNumber = metadata.volumeNumber,
                    category = category,
                    coverCachePath = coverResult?.coverCachePath,
                    hasError = false,
                )
            }

            seedTotalPagesIfMissing(
                itemId = existing.id,
                detectedTotalPages = coverResult?.detectedPageCount ?: metadata.pageCount,
            )
            false
        }
    }

    private data class NewOrMovedOutcome(
        val relinkedSnapshotId: Long?,
        val hasError: Boolean,
    )

    private suspend fun processNewOrMovedDocument(
        doc: ScannedSafDocument,
        missingCandidatesByHash: HashMap<String, ArrayDeque<LibraryScanSnapshot>>,
        fallbackFolderCoverPath: String?,
        preferExternalCoverPath: String?,
    ): NewOrMovedOutcome {
        val pfd = runCatching { context.contentResolver.openFileDescriptor(doc.uri, "r") }.getOrNull()
        if (pfd == null) {
            val fallback = smartFilenameParser.parse(doc.fileName, doc.folderPath, doc.format)
            val category = fallback.suggestedCategory
                ?: smartFilenameParser.inferCategory(doc.fileName, doc.folderPath, doc.format)
            libraryDao.insertItem(
                LibraryItemEntity(
                    uri = doc.uriString,
                    partialHash = "",
                    fileName = doc.fileName,
                    fileSize = doc.fileSize,
                    lastModified = doc.lastModified,
                    format = doc.format,
                    folderPath = doc.folderPath,
                    title = fallback.title,
                    author = fallback.author,
                    seriesName = fallback.seriesName,
                    volumeNumber = fallback.volumeNumber,
                    category = category,
                    coverCachePath = fallbackFolderCoverPath,
                    isUserEdited = false,
                    hasError = true,
                ),
            )
            return NewOrMovedOutcome(relinkedSnapshotId = null, hasError = true)
        }

        return pfd.use { descriptor ->
            val computedHash = runCatching {
                partialFileHasher.compute(descriptor, fallbackSize = doc.fileSize)
            }.getOrDefault("")

            val movedTarget = if (computedHash.isNotBlank()) {
                missingCandidatesByHash[computedHash]?.removeFirstOrNull()
            } else {
                null
            }

            val metadata = runCatching {
                metadataExtractor.extract(descriptor, doc.fileName, doc.folderPath, doc.format)
            }.getOrElse {
                smartFilenameParser.parse(doc.fileName, doc.folderPath, doc.format)
            }

            val coverResult = runCatching {
                coverCacheManager.extractCoverAndPageCount(
                    pfd = descriptor,
                    partialHash = computedHash.ifBlank { doc.fileName.hashCode().toString() },
                    format = doc.format,
                    fallbackCoverPath = fallbackFolderCoverPath,
                    preferExternalCoverPath = preferExternalCoverPath,
                )
            }.getOrNull()

            val detectedPages = coverResult?.detectedPageCount ?: metadata.pageCount

            if (movedTarget != null) {
                if (movedTarget.isUserEdited) {
                    val fallbackCover = if (coverCacheManager.isCoverCached(movedTarget.coverCachePath)) {
                        movedTarget.coverCachePath
                    } else {
                        coverResult?.coverCachePath
                    }
                    libraryDao.updateSystemAttributesPreservingEdits(
                        id = movedTarget.id,
                        uri = doc.uriString,
                        partialHash = computedHash,
                        fileName = doc.fileName,
                        fileSize = doc.fileSize,
                        lastModified = doc.lastModified,
                        folderPath = doc.folderPath,
                        fallbackCoverCachePath = fallbackCover,
                        hasError = false,
                    )
                } else {
                    val coverPath = if (preferExternalCoverPath == null && coverCacheManager.isCoverCached(movedTarget.coverCachePath)) {
                        movedTarget.coverCachePath
                    } else {
                        coverResult?.coverCachePath
                    }
                    val category = metadata.suggestedCategory
                        ?: smartFilenameParser.inferCategory(doc.fileName, doc.folderPath, doc.format)

                    libraryDao.updateScannedItemIfUnedited(
                        id = movedTarget.id,
                        uri = doc.uriString,
                        partialHash = computedHash,
                        fileName = doc.fileName,
                        fileSize = doc.fileSize,
                        lastModified = doc.lastModified,
                        folderPath = doc.folderPath,
                        title = metadata.title,
                        author = metadata.author,
                        seriesName = metadata.seriesName,
                        volumeNumber = metadata.volumeNumber,
                        category = category,
                        coverCachePath = coverPath,
                        hasError = false,
                    )
                }
                seedTotalPagesIfMissing(movedTarget.id, detectedPages)
                NewOrMovedOutcome(relinkedSnapshotId = movedTarget.id, hasError = false)
            } else {
                val category = metadata.suggestedCategory
                    ?: smartFilenameParser.inferCategory(doc.fileName, doc.folderPath, doc.format)

                val insertedId = libraryDao.insertItem(
                    LibraryItemEntity(
                        uri = doc.uriString,
                        partialHash = computedHash,
                        fileName = doc.fileName,
                        fileSize = doc.fileSize,
                        lastModified = doc.lastModified,
                        format = doc.format,
                        folderPath = doc.folderPath,
                        title = metadata.title,
                        author = metadata.author,
                        seriesName = metadata.seriesName,
                        volumeNumber = metadata.volumeNumber,
                        category = category,
                        coverCachePath = coverResult?.coverCachePath,
                        isUserEdited = false,
                        hasError = false,
                    ),
                )
                seedTotalPagesIfMissing(insertedId, detectedPages)
                NewOrMovedOutcome(relinkedSnapshotId = null, hasError = false)
            }
        }
    }
}
