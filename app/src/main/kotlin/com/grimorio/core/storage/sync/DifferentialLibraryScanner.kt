package com.grimorio.core.storage.sync

import android.content.Context
import android.net.Uri
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.entity.LibraryItemEntity
import com.grimorio.core.database.entity.LibraryScanSnapshot
import com.grimorio.core.metadata.MetadataExtractor
import com.grimorio.core.metadata.SmartFilenameParser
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
 * Non-destructive differential library synchronizer.
 *
 * Rules enforced:
 * 1. Compares `(uri, fileSize, lastModified)` to skip unchanged healthy files in O(1) with zero archive I/O.
 * 2. Matches moved/renamed files via `partialHash` (64KB head + 64KB tail + size) against missing URIs,
 *    preserving `id`, reading progress, bookmarks, and settings overrides.
 * 3. Never overwrites `title`, `author`, `seriesName`, `volumeNumber`, `category`, or custom cover
 *    when `isUserEdited = true`.
 * 4. Marks corrupted/unreadable files with `hasError = true` without aborting the scan.
 */
class DifferentialLibraryScanner(
    private val context: Context,
    private val safFastScanner: SafFastScanner,
    private val partialFileHasher: PartialFileHasher,
    private val metadataExtractor: MetadataExtractor,
    private val smartFilenameParser: SmartFilenameParser,
    private val coverCacheManager: CoverCacheManager,
    private val libraryDao: LibraryDao,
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

            // Pool of snapshots whose previous URI is no longer present — candidates for moved/renamed relinking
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
                if (matchedByUri != null) {
                    retainedSnapshotIds.add(matchedByUri.id)
                    val needsExternalUpgrade = !matchedByUri.isUserEdited &&
                        preferExternalCover != null &&
                        matchedByUri.coverCachePath != preferExternalCover
                    val isUnchanged = matchedByUri.fileSize == doc.fileSize &&
                        matchedByUri.lastModified == doc.lastModified &&
                        !matchedByUri.hasError &&
                        !needsExternalUpgrade &&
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
            }

            // Remove DB entries for files that disappeared and were not moved anywhere in the tree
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

    private suspend fun processModifiedExistingDocument(
        doc: ScannedSafDocument,
        existing: LibraryScanSnapshot,
        fallbackFolderCoverPath: String?,
        preferExternalCoverPath: String?,
    ): Boolean {
        return runCatching {
            context.contentResolver.openFileDescriptor(doc.uri, "r")?.use { pfd ->
                val hash = partialFileHasher.compute(pfd, fallbackSize = doc.fileSize)

                if (existing.isUserEdited) {
                    // User-edited item: verify integrity & only generate fallback cover if missing
                    val fallbackCover = if (coverCacheManager.isCoverCached(existing.coverCachePath)) {
                        existing.coverCachePath
                    } else {
                        coverCacheManager.extractAndCacheAutoCover(
                            pfd = pfd,
                            partialHash = hash,
                            format = doc.format,
                            fallbackCoverPath = fallbackFolderCoverPath,
                        )
                    }
                    // Validate file structure if fallback cover was already cached
                    if (fallbackCover == existing.coverCachePath) {
                        metadataExtractor.extract(pfd, doc.fileName, doc.folderPath, doc.format)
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
                    val metadata = metadataExtractor.extract(pfd, doc.fileName, doc.folderPath, doc.format)
                    val coverPath = coverCacheManager.extractAndCacheAutoCover(
                        pfd = pfd,
                        partialHash = hash,
                        format = doc.format,
                        fallbackCoverPath = fallbackFolderCoverPath,
                        preferExternalCoverPath = preferExternalCoverPath,
                    )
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
                        coverCachePath = coverPath,
                        hasError = false,
                    )
                }
                false
            } ?: run {
                libraryDao.markItemError(existing.id, hasError = true)
                true
            }
        }.getOrElse {
            libraryDao.markItemError(existing.id, hasError = true)
            true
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
        var computedHash = ""
        var relinkedSnapshot: LibraryScanSnapshot? = null

        return runCatching {
            val pfd = context.contentResolver.openFileDescriptor(doc.uri, "r")
                ?: throw IllegalStateException("Cannot open file descriptor for ${doc.uriString}")

            pfd.use { descriptor ->
                computedHash = partialFileHasher.compute(descriptor, fallbackSize = doc.fileSize)
                relinkedSnapshot = missingCandidatesByHash[computedHash]?.removeFirstOrNull()

                val movedTarget = relinkedSnapshot
                if (movedTarget != null) {
                    if (movedTarget.isUserEdited) {
                        val fallbackCover = if (coverCacheManager.isCoverCached(movedTarget.coverCachePath)) {
                            movedTarget.coverCachePath
                        } else {
                            coverCacheManager.extractAndCacheAutoCover(
                                pfd = descriptor,
                                partialHash = computedHash,
                                format = doc.format,
                                fallbackCoverPath = fallbackFolderCoverPath,
                            )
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
                        val metadata = metadataExtractor.extract(descriptor, doc.fileName, doc.folderPath, doc.format)
                        val coverPath = if (preferExternalCoverPath == null && coverCacheManager.isCoverCached(movedTarget.coverCachePath)) {
                            movedTarget.coverCachePath
                        } else {
                            coverCacheManager.extractAndCacheAutoCover(
                                pfd = descriptor,
                                partialHash = computedHash,
                                format = doc.format,
                                fallbackCoverPath = fallbackFolderCoverPath,
                                preferExternalCoverPath = preferExternalCoverPath,
                            )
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
                    NewOrMovedOutcome(relinkedSnapshotId = movedTarget.id, hasError = false)
                } else {
                    val metadata = metadataExtractor.extract(descriptor, doc.fileName, doc.folderPath, doc.format)
                    val coverPath = coverCacheManager.extractAndCacheAutoCover(
                        pfd = descriptor,
                        partialHash = computedHash,
                        format = doc.format,
                        fallbackCoverPath = fallbackFolderCoverPath,
                        preferExternalCoverPath = preferExternalCoverPath,
                    )
                    val category = metadata.suggestedCategory
                        ?: smartFilenameParser.inferCategory(doc.fileName, doc.folderPath, doc.format)

                    libraryDao.insertItem(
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
                            coverCachePath = coverPath,
                            isUserEdited = false,
                            hasError = false,
                        ),
                    )
                    NewOrMovedOutcome(relinkedSnapshotId = null, hasError = false)
                }
            }
        }.getOrElse {
            val movedTarget = relinkedSnapshot
            if (movedTarget != null) {
                libraryDao.updateSystemAttributesPreservingEdits(
                    id = movedTarget.id,
                    uri = doc.uriString,
                    partialHash = computedHash.ifBlank { movedTarget.partialHash },
                    fileName = doc.fileName,
                    fileSize = doc.fileSize,
                    lastModified = doc.lastModified,
                    folderPath = doc.folderPath,
                    fallbackCoverCachePath = movedTarget.coverCachePath,
                    hasError = true,
                )
                NewOrMovedOutcome(relinkedSnapshotId = movedTarget.id, hasError = true)
            } else {
                val fallback = smartFilenameParser.parse(doc.fileName, doc.folderPath, doc.format)
                val category = fallback.suggestedCategory
                    ?: smartFilenameParser.inferCategory(doc.fileName, doc.folderPath, doc.format)

                libraryDao.insertItem(
                    LibraryItemEntity(
                        uri = doc.uriString,
                        partialHash = computedHash,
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
                        coverCachePath = null,
                        isUserEdited = false,
                        hasError = true,
                    ),
                )
                NewOrMovedOutcome(relinkedSnapshotId = null, hasError = true)
            }
        }
    }
}
