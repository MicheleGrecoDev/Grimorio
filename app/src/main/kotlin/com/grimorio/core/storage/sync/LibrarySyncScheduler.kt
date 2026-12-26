package com.grimorio.core.storage.sync

import android.net.Uri
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.storage.preferences.LibraryPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LibrarySyncStatus(
    val isScanning: Boolean = false,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val currentFileName: String? = null,
)

/**
 * Direct in-process background scan coordinator running on `Dispatchers.IO`.
 *
 * Eliminates WorkManager expedition/R8 delays so scanning starts instantaneously:
 * 1. When the single root folder is chosen or changed.
 * 2. Automatically at app startup.
 * 3. On manual refresh / pull-to-refresh in Home.
 */
class LibrarySyncScheduler(
    private val applicationScope: CoroutineScope,
    private val preferencesRepository: LibraryPreferencesRepository,
    private val libraryDao: LibraryDao,
    private val scannerProvider: () -> DifferentialLibraryScanner,
) {
    private val _syncStatusFlow = MutableStateFlow(LibrarySyncStatus())
    val syncStatusFlow: StateFlow<LibrarySyncStatus> = _syncStatusFlow.asStateFlow()

    @Volatile
    private var activeScanJob: Job? = null

    fun enqueueImmediateSync(
        treeUri: Uri? = null,
        replaceExisting: Boolean = false,
        clearOutsideNewRoot: Boolean = false,
    ) {
        val currentJob = activeScanJob
        if (currentJob != null && currentJob.isActive && !replaceExisting) {
            return
        }

        val previousJob = activeScanJob
        activeScanJob = applicationScope.launch(Dispatchers.IO) {
            if (replaceExisting && previousJob != null && previousJob.isActive) {
                runCatching { previousJob.cancelAndJoin() }
            }

            val resolvedUri: Uri = treeUri
                ?: preferencesRepository.getRootFolderUri()?.let { runCatching { Uri.parse(it) }.getOrNull() }
                ?: return@launch

            _syncStatusFlow.value = LibrarySyncStatus(isScanning = true)

            try {
                if (clearOutsideNewRoot) {
                    libraryDao.deleteItemsOutsideTree(resolvedUri.toString())
                }

                scannerProvider().synchronize(
                    treeUri = resolvedUri,
                    onProgress = { progress ->
                        _syncStatusFlow.value = LibrarySyncStatus(
                            isScanning = true,
                            processedCount = progress.processedCount,
                            totalCount = progress.totalCount,
                            currentFileName = progress.currentFileName,
                        )
                    },
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep existing healthy records intact if root permission was temporarily unavailable
            } finally {
                _syncStatusFlow.value = LibrarySyncStatus(isScanning = false)
            }
        }
    }
}
