package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.grimorio.core.database.entity.ReadingHistoryEntity
import com.grimorio.core.database.entity.ReadingSpeedStat
import kotlinx.coroutines.flow.Flow

/**
 * Lightweight session recorder used exclusively to calculate elapsed and estimated
 * reading time on a single content's detail screen.
 */
@Dao
interface ReadingHistoryDao {

    @Insert
    suspend fun insertSession(entity: ReadingHistoryEntity): Long

    @Query("SELECT COALESCE(SUM(duration_millis), 0) FROM reading_history WHERE item_id = :itemId")
    fun observeTotalDurationForItem(itemId: Long): Flow<Long>

    /** Reading pace sample: ignores degenerate sessions (< 5 s) that would skew pages/hour. */
    @Query(
        """
        SELECT COALESCE(SUM(pages_read_in_session), 0) AS total_pages,
               COALESCE(SUM(duration_millis), 0) AS total_duration_millis
        FROM reading_history
        WHERE duration_millis >= 5000 AND pages_read_in_session > 0
        """,
    )
    fun observeReadingSpeed(): Flow<ReadingSpeedStat>
}
