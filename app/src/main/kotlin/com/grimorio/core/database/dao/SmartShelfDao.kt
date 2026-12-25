package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import com.grimorio.core.database.entity.LibraryItemWithProgressRelation
import kotlinx.coroutines.flow.Flow

/** Reactive queries behind Home "Scaffali dinamici" and "Sorprendimi". Protected folders excluded. */
@Dao
interface SmartShelfDao {

    /** Short reads: totalPages <= 60 and not completed. */
    @Transaction
    @Query(
        """
        SELECT li.* FROM library_items AS li
        INNER JOIN reading_progress AS rp ON rp.item_id = li.id
        WHERE rp.total_pages > 0 AND rp.total_pages <= :maxPages AND rp.status != 'COMPLETED'
          AND li.has_error = 0 AND $NOT_IN_HIDDEN_FOLDER
        ORDER BY rp.total_pages ASC, li.title COLLATE NOCASE ASC
        """,
    )
    fun observeShortReads(maxPages: Int = 60): Flow<List<LibraryItemWithProgressRelation>>

    /** Forgotten: READING and last read before [olderThanMillis] (now - 30 days). */
    @Transaction
    @Query(
        """
        SELECT li.* FROM library_items AS li
        INNER JOIN reading_progress AS rp ON rp.item_id = li.id
        WHERE rp.status = 'READING' AND rp.last_read_timestamp < :olderThanMillis
          AND $NOT_IN_HIDDEN_FOLDER
        ORDER BY rp.last_read_timestamp ASC
        """,
    )
    fun observeForgotten(olderThanMillis: Long): Flow<List<LibraryItemWithProgressRelation>>

    /** Recently indexed: ids are autoincrement, so the highest ids are the newest files. */
    @Transaction
    @Query(
        """
        SELECT li.* FROM library_items AS li
        WHERE $NOT_IN_HIDDEN_FOLDER
        ORDER BY li.id DESC
        LIMIT :limit
        """,
    )
    fun observeRecentlyAdded(limit: Int = 15): Flow<List<LibraryItemWithProgressRelation>>

    /** Random unread volume. [category] null = any. Unread = no progress row or status UNREAD. */
    @Transaction
    @Query(
        """
        SELECT li.* FROM library_items AS li
        LEFT JOIN reading_progress AS rp ON rp.item_id = li.id
        WHERE (rp.item_id IS NULL OR rp.status = 'UNREAD')
          AND li.has_error = 0
          AND (:category IS NULL OR li.category = :category)
          AND $NOT_IN_HIDDEN_FOLDER
        ORDER BY RANDOM()
        LIMIT 1
        """,
    )
    suspend fun pickRandomUnread(category: String?): LibraryItemWithProgressRelation?
}
