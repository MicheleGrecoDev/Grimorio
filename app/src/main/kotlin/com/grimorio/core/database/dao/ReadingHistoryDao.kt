package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.grimorio.core.database.entity.DailyReadingStat
import com.grimorio.core.database.entity.HistoryListRow
import com.grimorio.core.database.entity.ReadingHistoryEntity
import com.grimorio.core.database.entity.ReadingSpeedStat
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingHistoryDao {

    @Insert
    suspend fun insertSession(entity: ReadingHistoryEntity): Long

    /** One row per item (its most recent session), newest first. Protected folders excluded. */
    @Query(
        """
        SELECT li.*,
               h.timestamp AS session_timestamp,
               h.pages_read_in_session AS session_pages,
               h.duration_millis AS session_duration,
               rp.current_page AS current_page,
               rp.total_pages AS total_pages,
               rp.progress_percent AS progress_percent,
               rp.status AS status
        FROM (
            SELECT item_id, MAX(timestamp) AS max_ts FROM reading_history GROUP BY item_id
        ) AS latest
        INNER JOIN reading_history AS h
            ON h.item_id = latest.item_id AND h.timestamp = latest.max_ts
        INNER JOIN library_items AS li ON li.id = h.item_id
        LEFT JOIN reading_progress AS rp ON rp.item_id = li.id
        WHERE $NOT_IN_HIDDEN_FOLDER
        GROUP BY li.id
        ORDER BY h.timestamp DESC
        """,
    )
    fun observeHistoryList(): Flow<List<HistoryListRow>>

    @Query("SELECT COUNT(*) FROM reading_history")
    fun observeSessionCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(duration_millis), 0) FROM reading_history WHERE item_id = :itemId")
    fun observeTotalDurationForItem(itemId: Long): Flow<Long>

    @Query("DELETE FROM reading_history WHERE item_id = :itemId")
    suspend fun clearHistoryForItem(itemId: Long)

    @Query("DELETE FROM reading_history")
    suspend fun clearAllHistory()

    @Query("DELETE FROM reading_progress WHERE item_id = :itemId")
    suspend fun resetProgressForItem(itemId: Long)

    /** Level 1: remove the item from history only. Level 2 (also resets the page) via [resetProgress]=true. */
    @Transaction
    suspend fun deleteItemHistory(itemId: Long, resetProgress: Boolean) {
        clearHistoryForItem(itemId)
        if (resetProgress) resetProgressForItem(itemId)
    }

    // ---- Statistics -------------------------------------------------------------------------

    @Query(
        """
        SELECT strftime('%Y-%m-%d', timestamp / 1000, 'unixepoch', 'localtime') AS day,
               SUM(pages_read_in_session) AS pages,
               SUM(duration_millis) AS duration_millis
        FROM reading_history
        WHERE timestamp >= :sinceMillis
        GROUP BY day
        ORDER BY day ASC
        """,
    )
    fun observeDailyStats(sinceMillis: Long): Flow<List<DailyReadingStat>>

    /** Global speed sample: ignores degenerate sessions (< 5 s) that would skew pages/hour. */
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
