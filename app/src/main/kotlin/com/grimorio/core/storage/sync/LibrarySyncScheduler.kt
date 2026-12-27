package com.grimorio.core.storage.sync

import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Immutable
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

@Immutable
data class LibrarySyncStatus(
    val isScanning: Boolean = false,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val currentFileName: String? = null,
    val lastDiscoveredCount: Int? = null,
    val lastError: String? = null,
    val needsFolderPermission: Boolean = false,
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
                ?: run {
                    _syncStatusFlow.value = LibrarySyncStatus(
                        isScanning = false,
                        needsFolderPermission = true,
                        lastError = "Nessuna cartella libreria selezionata.",
                    )
                    return@launch
                }

            if (!preferencesRepository.hasValidReadPermission(resolvedUri)) {
                _syncStatusFlow.value = LibrarySyncStatus(
                    isScanning = false,
                    needsFolderPermission = true,
                    lastError = "Permesso di accesso alla cartella revocato dal sistema. Seleziona nuovamente la cartella libreria.",
                )
                return@launch
            }

            _syncStatusFlow.value = LibrarySyncStatus(isScanning = true)

            try {
                if (clearOutsideNewRoot) {
                    libraryDao.deleteItemsOutsideTree(resolvedUri.toString())
                }

                val summary = scannerProvider().synchronize(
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
                _syncStatusFlow.value = LibrarySyncStatus(
                    isScanning = false,
                    processedCount = summary.totalDiscovered,
                    totalCount = summary.totalDiscovered,
                    lastDiscoveredCount = summary.totalDiscovered,
                    lastError = null,
                    needsFolderPermission = false,
                )
            } catch (ce: CancellationException) {
                _syncStatusFlow.value = _syncStatusFlow.value.copy(isScanning = false)
                throw ce
            } catch (se: SecurityException) {
                Log.e(TAG, "SAF permission error during library sync for $resolvedUri", se)
                _syncStatusFlow.value = LibrarySyncStatus(
                    isScanning = false,
                    needsFolderPermission = true,
                    lastError = se.localizedMessage
                        ?: "Permesso di accesso alla cartella mancante o revocato. Riconferma la cartella libreria.",
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Unexpected error during library sync for $resolvedUri", t)
                _syncStatusFlow.value = LibrarySyncStatus(
                    isScanning = false,
                    needsFolderPermission = false,
                    lastError = t.localizedMessage
                        ?: "Errore durante la scansione della cartella libreria.",
                )
            }
        }
    }

    companion object {
        private const val TAG = "LibrarySyncScheduler"
    }
}
