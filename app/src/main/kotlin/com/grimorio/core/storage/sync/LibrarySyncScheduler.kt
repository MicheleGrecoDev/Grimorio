package com.grimorio.core.storage.sync

import android.content.Context
import android.net.Uri
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class LibrarySyncStatus(
    val isScanning: Boolean = false,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val currentFileName: String? = null,
)

class LibrarySyncScheduler(
    private val context: Context,
) {
    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    val syncStatusFlow: Flow<LibrarySyncStatus> = workManager
        .getWorkInfosForUniqueWorkFlow(LibrarySyncWorker.UNIQUE_WORK_NAME)
        .map { infos ->
            val active = infos.firstOrNull {
                it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED
            }
            if (active == null) {
                LibrarySyncStatus(isScanning = false)
            } else {
                LibrarySyncStatus(
                    isScanning = true,
                    processedCount = active.progress.getInt(LibrarySyncWorker.KEY_PROCESSED_COUNT, 0),
                    totalCount = active.progress.getInt(LibrarySyncWorker.KEY_TOTAL_COUNT, 0),
                    currentFileName = active.progress.getString(LibrarySyncWorker.KEY_CURRENT_FILE),
                )
            }
        }

    fun enqueueImmediateSync(
        treeUri: Uri? = null,
        replaceExisting: Boolean = false,
    ) {
        val inputBuilder = workDataOf(
            LibrarySyncWorker.KEY_TREE_URI to treeUri?.toString(),
        )
        val request = OneTimeWorkRequestBuilder<LibrarySyncWorker>()
            .setInputData(inputBuilder)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()

        val policy = if (replaceExisting) {
            ExistingWorkPolicy.REPLACE
        } else {
            ExistingWorkPolicy.KEEP
        }
        workManager.enqueueUniqueWork(
            LibrarySyncWorker.UNIQUE_WORK_NAME,
            policy,
            request,
        )
    }
}
