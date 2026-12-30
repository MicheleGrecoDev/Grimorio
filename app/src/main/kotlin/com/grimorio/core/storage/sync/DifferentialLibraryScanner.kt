package com.grimorio.core.storage.sync

import android.content.Context
import android.net.Uri
import android.util.Log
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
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
 * Uses a fast two-stage pipeline so Home updates almost instantaneously:
 * - Stage 1 (Fast Indexing): Inserts newly discovered documents into Room immediately using
 *   `SmartFilenameParser` (preserving relinking by partial hash when old entries are missing).
 * - Stage 2 (Enrichment): Extracts embedded metadata (`ComicInfo.xml`, PDF `/Info`, EPUB `.opf`),
 *   renders WebP cover thumbnails, and populates total page counts in the background.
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

    private data class PendingEnrichment(
        val itemId: Long,
        val doc: ScannedSafDocument,
        val isUserEdited: Boolean,
        val existingCoverPath: String?,
        val fallbackFolderCoverPath: String?,
        val preferExternalCoverPath: String?,
        val precomputedHash: String?,
    )

    suspend fun synchronize(
        treeUri: Uri,
        clearOutsideNewRoot: Boolean = false,
        onProgress: suspend (ScanProgressUpdate) -> Unit = {},
    ): DifferentialScanSummary = scanMutex.withLock {
        withContext(Dispatchers.IO) {
            val scanResult = safFastScanner.scanLibraryTreeWithCovers(treeUri)
            val discoveredDocs = scanResult.documents
            val docsPerFolder = discoveredDocs.groupingBy { it.folderPath }.eachCount()

            val cachedFolderCovers = HashMap<String, String>()
            for ((folderPath, coverUri) in scanResult.folderCoverUris) {
                runCatching {
                    coverCacheManager.cacheExternalFolderCover(folderPath, coverUri)
                }.getOrNull()?.let { cachedPath ->
                    cachedFolderCovers[folderPath] = cachedPath
                }
            }

            val allSnapshots = libraryDao.getAllScanSnapshots()
            val totalPagesByItemId = readingProgressDao.getAllTotalPagesSnapshots()
                .associate { it.itemId to it.totalPages }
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

            val retainedSnapshotIds = HashSet<Long>(allSnapshots.size + discoveredDocs.size)
            val pendingEnrichments = ArrayList<PendingEnrichment>(discoveredDocs.size)

            var unchangedSkipped = 0
            var insertedCount = 0
            var updatedCount = 0
            var relinkedMovedCount = 0
            var corruptedCount = 0

            val total = discoveredDocs.size

            // ── STAGE 1: Fast Room insertion / relinking so Home populates immediately ──
            for (doc in discoveredDocs) {
                coroutineContext.ensureActive()

                val folderCoverPath = cachedFolderCovers[doc.folderPath]
                val preferExternalCover = folderCoverPath?.takeIf { (docsPerFolder[doc.folderPath] ?: 0) == 1 }
                val matchedByUri = existingByUri[doc.uriString]

                try {
                    if (matchedByUri != null) {
                        retainedSnapshotIds.add(matchedByUri.id)
                        val knownTotalPages = totalPagesByItemId[matchedByUri.id] ?: 0
                        // Reflowable ebooks (EPUB/MOBI/AZW3) determine page count on reader layout, not during SAF scan
                        val missingTotalPages = !doc.format.isEbook && knownTotalPages <= 0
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
                        } else {
                            pendingEnrichments.add(
                                PendingEnrichment(
                                    itemId = matchedByUri.id,
                                    doc = doc,
                                    isUserEdited = matchedByUri.isUserEdited,
                                    existingCoverPath = matchedByUri.coverCachePath,
                                    fallbackFolderCoverPath = folderCoverPath,
                                    preferExternalCoverPath = preferExternalCover,
                                    precomputedHash = matchedByUri.partialHash.takeIf { it.isNotBlank() },
                                ),
                            )
                            updatedCount++
                        }
                    } else {
                        // Only compute quick partial hash upfront if there are missing snapshots to relink
                        val quickHash = if (missingCandidatesByHash.isNotEmpty()) {
                            runCatching {
                                context.contentResolver.openFileDescriptor(doc.uri, "r")?.use { pfd ->
                                    partialFileHasher.compute(pfd, fallbackSize = doc.fileSize)
                                }
                            }.getOrNull().orEmpty()
                        } else {
                            ""
                        }

                        val movedTarget = if (quickHash.isNotBlank()) {
                            missingCandidatesByHash[quickHash]?.removeFirstOrNull()
                        } else {
                            null
                        }

                        if (movedTarget != null) {
                            retainedSnapshotIds.add(movedTarget.id)
                            relinkedMovedCount++
                            // Relink URI immediately so it is clickable right away
                            libraryDao.updateSystemAttributesPreservingEdits(
                                id = movedTarget.id,
                                uri = doc.uriString,
                                partialHash = quickHash,
                                fileName = doc.fileName,
                                fileSize = doc.fileSize,
                                lastModified = doc.lastModified,
                                folderPath = doc.folderPath,
                                fallbackCoverCachePath = preferExternalCover ?: folderCoverPath,
                                hasError = false,
                            )
                            pendingEnrichments.add(
                                PendingEnrichment(
                                    itemId = movedTarget.id,
                                    doc = doc,
                                    isUserEdited = movedTarget.isUserEdited,
                                    existingCoverPath = movedTarget.coverCachePath,
                                    fallbackFolderCoverPath = folderCoverPath,
                                    preferExternalCoverPath = preferExternalCover,
                                    precomputedHash = quickHash,
                                ),
                            )
                        } else {
                            // Insert immediately via SmartFilenameParser so Home renders instantly!
                            val parsed = smartFilenameParser.parse(doc.fileName, doc.folderPath, doc.format)
                            val category = parsed.suggestedCategory
                                ?: smartFilenameParser.inferCategory(doc.fileName, doc.folderPath, doc.format)

                            val existingInDb = libraryDao.findByUri(doc.uriString)
                            val itemId = if (existingInDb != null) {
                                retainedSnapshotIds.add(existingInDb.id)
                                existingInDb.id
                            } else {
                                val newId = libraryDao.insertItem(
                                    LibraryItemEntity(
                                        uri = doc.uriString,
                                        partialHash = quickHash,
                                        fileName = doc.fileName,
                                        fileSize = doc.fileSize,
                                        lastModified = doc.lastModified,
                                        format = doc.format,
                                        folderPath = doc.folderPath,
                                        title = parsed.title,
                                        author = parsed.author,
                                        seriesName = parsed.seriesName,
                                        volumeNumber = parsed.volumeNumber,
                                        category = category,
                                        coverCachePath = preferExternalCover ?: folderCoverPath,
                                        isUserEdited = false,
                                        hasError = false,
                                    ),
                                )
                                retainedSnapshotIds.add(newId)
                                insertedCount++
                                newId
                            }

                            pendingEnrichments.add(
                                PendingEnrichment(
                                    itemId = itemId,
                                    doc = doc,
                                    isUserEdited = existingInDb?.isUserEdited ?: false,
                                    existingCoverPath = existingInDb?.coverCachePath,
                                    fallbackFolderCoverPath = folderCoverPath,
                                    preferExternalCoverPath = preferExternalCover,
                                    precomputedHash = quickHash.takeIf { it.isNotBlank() },
                                ),
                            )
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.e(TAG, "Stage 1 failed for ${doc.fileName} (${doc.uriString})", t)
                    corruptedCount++
                }
            }

            // Clean DB entries for files no longer present anywhere in the active root directory
            // (If clearOutsideNewRoot is true or files were deleted, this removes stale rows safely without SQLite LIKE bugs)
            val staleSnapshots = allSnapshots.filter { snap ->
                snap.id !in retainedSnapshotIds &&
                    (clearOutsideNewRoot || !snap.uri.startsWith("grimorio-backup://"))
            }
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

            // ── STAGE 2: Bounded-parallel metadata, WebP cover & page count enrichment ──
            val enrichTotal = pendingEnrichments.size
            if (enrichTotal > 0) {
                val semaphore = Semaphore(permits = STAGE2_CONCURRENCY)
                val completedCounter = AtomicInteger(0)
                val stage2Errors = AtomicInteger(0)
                coroutineScope {
                    pendingEnrichments.map { task ->
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                coroutineContext.ensureActive()
                                val processed = completedCounter.incrementAndGet()
                                onProgress(
                                    ScanProgressUpdate(
                                        processedCount = processed,
                                        totalCount = enrichTotal,
                                        currentFileName = task.doc.fileName,
                                    ),
                                )
                                try {
                                    if (enrichIndexedDocument(task)) {
                                        stage2Errors.incrementAndGet()
                                    }
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    Log.e(TAG, "Stage 2 enrichment failed for ${task.doc.fileName}", t)
                                    stage2Errors.incrementAndGet()
                                }
                            }
                        }
                    }.awaitAll()
                }
                corruptedCount += stage2Errors.get()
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

    private suspend fun enrichIndexedDocument(task: PendingEnrichment): Boolean {
        val doc = task.doc
        val pfd = runCatching { context.contentResolver.openFileDescriptor(doc.uri, "r") }
            .onFailure { Log.w(TAG, "openFileDescriptor failed for ${doc.fileName}", it) }
            .getOrNull()

        if (pfd == null) {
            libraryDao.markItemError(task.itemId, hasError = true)
            return true
        }

        return pfd.use { descriptor ->
            val computedHash = task.precomputedHash?.takeIf { it.isNotBlank() }
                ?: runCatching {
                    partialFileHasher.compute(descriptor, fallbackSize = doc.fileSize)
                }.getOrDefault("")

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
                    fallbackCoverPath = task.fallbackFolderCoverPath,
                    preferExternalCoverPath = task.preferExternalCoverPath,
                )
            }.onFailure { Log.w(TAG, "Cover extraction failed for ${doc.fileName}", it) }
                .getOrNull()

            if (task.isUserEdited) {
                val fallbackCover = if (coverCacheManager.isCoverCached(task.existingCoverPath)) {
                    task.existingCoverPath
                } else {
                    coverResult?.coverCachePath
                }
                libraryDao.updateSystemAttributesPreservingEdits(
                    id = task.itemId,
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
                val category = metadata.suggestedCategory
                    ?: smartFilenameParser.inferCategory(doc.fileName, doc.folderPath, doc.format)

                val coverPath = if (task.preferExternalCoverPath == null && coverCacheManager.isCoverCached(task.existingCoverPath)) {
                    task.existingCoverPath
                } else {
                    coverResult?.coverCachePath
                }

                libraryDao.updateScannedItemIfUnedited(
                    id = task.itemId,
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

            seedTotalPagesIfMissing(
                itemId = task.itemId,
                detectedTotalPages = coverResult?.detectedPageCount ?: metadata.pageCount,
            )
            false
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

    companion object {
        private const val TAG = "DiffLibraryScanner"
        private const val STAGE2_CONCURRENCY = 3
    }
}
