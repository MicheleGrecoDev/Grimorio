package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.grimorio.core.database.entity.BookmarkEntity
import com.grimorio.core.database.entity.LibraryItemEntity
import com.grimorio.core.database.entity.PinnedReferenceEntity
import com.grimorio.core.database.entity.ReaderSettingsOverrideEntity
import com.grimorio.core.database.entity.ReadingHistoryEntity
import com.grimorio.core.database.entity.ReadingProgressEntity
import com.grimorio.core.database.entity.SeriesNoteEntity
import com.grimorio.core.database.entity.TextHighlightEntity

/**
 * Bulk export & idempotent restore queries spanning the active Grimorio Room tables.
 */
@Dao
interface BackupDao {

    @Query("SELECT * FROM library_items ORDER BY id ASC")
    suspend fun getAllLibraryItemsRaw(): List<LibraryItemEntity>

    @Query("SELECT * FROM reading_progress ORDER BY item_id ASC")
    suspend fun getAllReadingProgress(): List<ReadingProgressEntity>

    @Query("SELECT * FROM reader_settings_overrides ORDER BY target_id ASC")
    suspend fun getAllReaderOverrides(): List<ReaderSettingsOverrideEntity>

    @Query("SELECT * FROM bookmarks ORDER BY id ASC")
    suspend fun getAllBookmarks(): List<BookmarkEntity>

    @Query("SELECT * FROM reading_history ORDER BY id ASC")
    suspend fun getAllReadingHistory(): List<ReadingHistoryEntity>

    @Query("SELECT * FROM series_notes ORDER BY id ASC")
    suspend fun getAllSeriesNotes(): List<SeriesNoteEntity>

    @Query("SELECT * FROM pinned_references ORDER BY id ASC")
    suspend fun getAllPinnedReferences(): List<PinnedReferenceEntity>

    @Query("SELECT * FROM text_highlights ORDER BY id ASC")
    suspend fun getAllTextHighlights(): List<TextHighlightEntity>

    // ---- Restore Helpers ----

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPendingLibraryItem(entity: LibraryItemEntity): Long

    @Upsert
    suspend fun upsertProgress(entity: ReadingProgressEntity)

    @Upsert
    suspend fun upsertReaderOverride(entity: ReaderSettingsOverrideEntity)

    @Query("SELECT COUNT(*) FROM bookmarks WHERE item_id = :itemId AND page_index = :pageIndex")
    suspend fun countBookmark(itemId: Long, pageIndex: Int): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBookmark(entity: BookmarkEntity): Long

    @Query("SELECT COUNT(*) FROM reading_history WHERE item_id = :itemId AND timestamp = :timestamp")
    suspend fun countHistorySession(itemId: Long, timestamp: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHistorySession(entity: ReadingHistoryEntity): Long

    @Query("SELECT id FROM series_notes WHERE series_folder_path = :folderPath AND title = :title LIMIT 1")
    suspend fun findSeriesNoteId(folderPath: String, title: String): Long?

    @Upsert
    suspend fun upsertSeriesNote(entity: SeriesNoteEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPinnedReference(entity: PinnedReferenceEntity): Long

    @Query("SELECT COUNT(*) FROM text_highlights WHERE item_id = :itemId AND page_index = :pageIndex AND start_offset = :startOffset AND end_offset = :endOffset")
    suspend fun countTextHighlight(itemId: Long, pageIndex: Int, startOffset: Int, endOffset: Int): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTextHighlight(entity: TextHighlightEntity): Long
}
