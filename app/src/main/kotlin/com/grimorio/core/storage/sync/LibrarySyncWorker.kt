package com.grimorio.core.storage.sync

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.grimorio.core.storage.preferences.LibraryPreferencesRepository

class LibrarySyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    private val preferencesRepository: LibraryPreferencesRepository,
    private val differentialLibraryScanner: DifferentialLibraryScanner,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val treeUriStr = inputData.getString(KEY_TREE_URI)
            ?: preferencesRepository.getLibraryTreeUri()
            ?: return Result.failure()

        val treeUri = runCatching { Uri.parse(treeUriStr) }.getOrNull()
            ?: return Result.failure()

        return runCatching {
            val summary = differentialLibraryScanner.synchronize(
                treeUri = treeUri,
                onProgress = { progress ->
                    setProgress(
                        workDataOf(
                            KEY_PROCESSED_COUNT to progress.processedCount,
                            KEY_TOTAL_COUNT to progress.totalCount,
                            KEY_CURRENT_FILE to progress.currentFileName,
                        ),
                    )
                },
            )
            Result.success(
                workDataOf(
                    KEY_TOTAL_COUNT to summary.totalDiscovered,
                    KEY_CORRUPTED_COUNT to summary.corruptedCount,
                ),
            )
        }.getOrElse {
            Result.failure()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "grimorio_differential_library_sync"
        const val KEY_TREE_URI = "tree_uri"
        const val KEY_PROCESSED_COUNT = "processed_count"
        const val KEY_TOTAL_COUNT = "total_count"
        const val KEY_CURRENT_FILE = "current_file"
        const val KEY_CORRUPTED_COUNT = "corrupted_count"
    }
}
