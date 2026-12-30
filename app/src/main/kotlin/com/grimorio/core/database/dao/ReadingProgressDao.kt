package com.grimorio.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.grimorio.core.database.entity.ReadingProgressEntity
import com.grimorio.core.model.ReadingStatus
import kotlinx.coroutines.flow.Flow

data class ItemTotalPagesSnapshot(
    @ColumnInfo(name = "item_id") val itemId: Long,
    @ColumnInfo(name = "total_pages") val totalPages: Int,
)

@Dao
interface ReadingProgressDao {

    @Query("SELECT * FROM reading_progress WHERE item_id = :itemId LIMIT 1")
    fun observeProgress(itemId: Long): Flow<ReadingProgressEntity?>

    @Query("SELECT * FROM reading_progress WHERE item_id = :itemId LIMIT 1")
    suspend fun getProgress(itemId: Long): ReadingProgressEntity?

    @Query("SELECT item_id, total_pages FROM reading_progress")
    suspend fun getAllTotalPagesSnapshots(): List<ItemTotalPagesSnapshot>

    @Upsert
    suspend fun upsertProgress(entity: ReadingProgressEntity)

    @Query("DELETE FROM reading_progress WHERE item_id = :itemId")
    suspend fun clearProgress(itemId: Long)

    @Transaction
    suspend fun markCompleted(
        itemId: Long,
        timestamp: Long = System.currentTimeMillis(),
    ) {
        val existing = getProgress(itemId)
        val total = existing?.totalPages?.takeIf { it > 0 } ?: 1
        upsertProgress(
            ReadingProgressEntity(
                itemId = itemId,
                currentPage = (total - 1).coerceAtLeast(0),
                totalPages = total,
                locatorJson = existing?.locatorJson,
                progressPercent = 1.0f,
                lastReadTimestamp = timestamp,
                status = ReadingStatus.COMPLETED,
            ),
        )
    }

    @Transaction
    suspend fun markUnread(itemId: Long) {
        val existing = getProgress(itemId)
        if (existing != null && existing.totalPages > 0) {
            upsertProgress(
                ReadingProgressEntity(
                    itemId = itemId,
                    currentPage = 0,
                    totalPages = existing.totalPages,
                    locatorJson = null,
                    progressPercent = 0f,
                    lastReadTimestamp = 0L,
                    status = ReadingStatus.UNREAD,
                ),
            )
        } else {
            clearProgress(itemId)
        }
    }

    @Query("UPDATE reading_progress SET status = 'READING' WHERE item_id = :itemId")
    suspend fun setStatusReading(itemId: Long): Int

    /** Manual "In corso": keeps the current page if a progress row exists, otherwise creates one at page 0. */
    @Transaction
    suspend fun markReading(itemId: Long, timestamp: Long = System.currentTimeMillis()) {
        if (setStatusReading(itemId) == 0) {
            upsertProgress(
                ReadingProgressEntity(
                    itemId = itemId,
                    currentPage = 0,
                    totalPages = 0,
                    locatorJson = null,
                    progressPercent = 0f,
                    lastReadTimestamp = timestamp,
                    status = ReadingStatus.READING,
                ),
            )
        }
    }
}
