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
import java.util.concurrent.atomic.AtomicBoolean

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
 * Eliminates `ON_RESUME` race conditions during `OpenDocumentTree` folder selection via
 * [folderSelectionInFlight], ensuring `ON_RESUME` never triggers a scan against a stale URI
 * before the newly selected `rootFolderUri` is persisted in DataStore.
 */
class LibrarySyncScheduler(
    private val applicationScope: CoroutineScope,
    private val preferencesRepository: LibraryPreferencesRepository,
    private val libraryDao: LibraryDao,
    private val scannerProvider: () -> DifferentialLibraryScanner,
) {
    private val _syncStatusFlow = MutableStateFlow(LibrarySyncStatus())
    val syncStatusFlow: StateFlow<LibrarySyncStatus> = _syncStatusFlow.asStateFlow()

    private val folderSelectionInFlight = AtomicBoolean(false)

    @Volatile
    private var activeScanJob: Job? = null

    /** Prevents `ON_RESUME` from launching a stale-URI scan while `OpenDocumentTree` is active. */
    fun beginFolderSelectionTransition() {
        folderSelectionInFlight.set(true)
    }

    /** Clears the transition guard if the user dismisses `OpenDocumentTree` without selecting a folder. */
    fun cancelFolderSelectionTransition() {
        folderSelectionInFlight.set(false)
    }

    fun enqueueImmediateSync(
        treeUri: Uri? = null,
        replaceExisting: Boolean = false,
        clearOutsideNewRoot: Boolean = false,
    ) {
        if (!replaceExisting && folderSelectionInFlight.get()) {
            return
        }
        if (replaceExisting) {
            folderSelectionInFlight.set(false)
        }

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

            _syncStatusFlow.value = LibrarySyncStatus(isScanning = true)

            try {
                val summary = scannerProvider().synchronize(
                    treeUri = resolvedUri,
                    clearOutsideNewRoot = clearOutsideNewRoot,
                    onProgress = { progress ->
                        _syncStatusFlow.value = LibrarySyncStatus(
                            isScanning = true,
                            processedCount = progress.processedCount,
                            totalCount = progress.totalCount,
                            currentFileName = progress.currentFileName,
                        )
                    },
                )
                Log.i(
                    TAG,
                    "Sync finished for $resolvedUri: discovered=${summary.totalDiscovered}, " +
                        "inserted=${summary.insertedCount}, updated=${summary.updatedCount}, " +
                        "relinked=${summary.relinkedMovedCount}, removed=${summary.removedCount}, " +
                        "corrupted=${summary.corruptedCount}",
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
                val rootCause = t.cause ?: t
                Log.e(TAG, "Unexpected error during library sync for $resolvedUri", t)
                val detail = rootCause.localizedMessage?.takeIf { it.length > 4 }
                    ?: "Errore interno durante l'analisi dei file (${rootCause.javaClass.simpleName})."
                _syncStatusFlow.value = LibrarySyncStatus(
                    isScanning = false,
                    needsFolderPermission = false,
                    lastError = detail,
                )
            }
        }
    }

    companion object {
        private const val TAG = "LibrarySyncScheduler"
    }
}
