package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.grimorio.core.database.entity.LibraryItemEntity
import com.grimorio.core.database.entity.LibraryItemWithProgressRelation
import com.grimorio.core.database.entity.LibraryScanSnapshot
import com.grimorio.core.model.BookCategory
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {

    @Transaction
    @Query(
        """
        SELECT * FROM library_items
        ORDER BY title COLLATE NOCASE ASC
        """,
    )
    fun observeAllItemsWithProgress(): Flow<List<LibraryItemWithProgressRelation>>

    @Transaction
    @Query(
        """
        SELECT li.* FROM library_items AS li
        INNER JOIN reading_progress AS rp ON rp.item_id = li.id
        WHERE rp.status = 'READING' AND li.has_error = 0
        ORDER BY rp.last_read_timestamp DESC
        LIMIT :limit
        """,
    )
    fun observeContinueReading(limit: Int = 15): Flow<List<LibraryItemWithProgressRelation>>

    @Transaction
    @Query("SELECT * FROM library_items WHERE id = :id LIMIT 1")
    fun observeItemWithProgressById(id: Long): Flow<LibraryItemWithProgressRelation?>

    @Transaction
    @Query("SELECT * FROM library_items WHERE id = :id LIMIT 1")
    suspend fun getItemWithProgressById(id: Long): LibraryItemWithProgressRelation?

    @Transaction
    @Query("SELECT * FROM library_items WHERE folder_path = :folderPath AND has_error = 0")
    suspend fun getItemsWithProgressInFolder(folderPath: String): List<LibraryItemWithProgressRelation>

    @Query("SELECT * FROM library_items WHERE id = :id LIMIT 1")
    suspend fun getItemById(id: Long): LibraryItemEntity?

    @Query("SELECT COUNT(*) FROM library_items")
    fun observeTotalCount(): Flow<Int>

    @Query(
        """
        SELECT id, uri, partial_hash, file_size, last_modified,
               cover_cache_path, is_user_edited, has_error
        FROM library_items
        """,
    )
    suspend fun getAllScanSnapshots(): List<LibraryScanSnapshot>

    @Query("SELECT * FROM library_items WHERE uri = :uri LIMIT 1")
    suspend fun findByUri(uri: String): LibraryItemEntity?

    @Query("SELECT * FROM library_items WHERE partial_hash = :partialHash")
    suspend fun findByPartialHash(partialHash: String): List<LibraryItemEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItem(entity: LibraryItemEntity): Long

    /**
     * Updates file location and low-level system attributes (used when a file is moved/renamed
     * or when `is_user_edited = 1`). Never overwrites user-edited title, author, series,
     * volume, category, or existing cover path.
     */
    @Query(
        """
        UPDATE library_items
        SET uri = :uri,
            partial_hash = :partialHash,
            file_name = :fileName,
            file_size = :fileSize,
            last_modified = :lastModified,
            folder_path = :folderPath,
            cover_cache_path = COALESCE(cover_cache_path, :fallbackCoverCachePath),
            has_error = :hasError
        WHERE id = :id
        """,
    )
    suspend fun updateSystemAttributesPreservingEdits(
        id: Long,
        uri: String,
        partialHash: String,
        fileName: String,
        fileSize: Long,
        lastModified: Long,
        folderPath: String,
        fallbackCoverCachePath: String?,
        hasError: Boolean,
    )

    /**
     * Updates both system and extracted metadata ONLY if `is_user_edited = 0`.
     */
    @Query(
        """
        UPDATE library_items
        SET uri = :uri,
            partial_hash = :partialHash,
            file_name = :fileName,
            file_size = :fileSize,
            last_modified = :lastModified,
            folder_path = :folderPath,
            title = :title,
            author = :author,
            series_name = :seriesName,
            volume_number = :volumeNumber,
            category = :category,
            cover_cache_path = COALESCE(:coverCachePath, cover_cache_path),
            has_error = :hasError
        WHERE id = :id AND is_user_edited = 0
        """,
    )
    suspend fun updateScannedItemIfUnedited(
        id: Long,
        uri: String,
        partialHash: String,
        fileName: String,
        fileSize: Long,
        lastModified: Long,
        folderPath: String,
        title: String,
        author: String?,
        seriesName: String?,
        volumeNumber: Float?,
        category: BookCategory,
        coverCachePath: String?,
        hasError: Boolean,
    )

    /**
     * Non-destructive user metadata override: locks `is_user_edited = 1` so future
     * background SAF scans never overwrite user customizations.
     */
    @Query(
        """
        UPDATE library_items
        SET title = :title,
            author = :author,
            series_name = :seriesName,
            volume_number = :volumeNumber,
            category = :category,
            cover_cache_path = COALESCE(:coverCachePath, cover_cache_path),
            is_user_edited = 1
        WHERE id = :id
        """,
    )
    suspend fun updateUserMetadata(
        id: Long,
        title: String,
        author: String?,
        seriesName: String?,
        volumeNumber: Float?,
        category: BookCategory,
        coverCachePath: String?,
    )

    /**
     * Sets a custom cover (either picked from gallery or rendered from a Reader page)
     * and marks `is_user_edited = 1` to protect it across future scans.
     */
    @Query(
        """
        UPDATE library_items
        SET cover_cache_path = :coverCachePath,
            is_user_edited = 1
        WHERE id = :id
        """,
    )
    suspend fun updateCustomCover(
        id: Long,
        coverCachePath: String,
    )

    @Query("UPDATE library_items SET has_error = :hasError WHERE id = :id")
    suspend fun markItemError(id: Long, hasError: Boolean = true)

    @Query("DELETE FROM library_items WHERE id IN (:ids)")
    suspend fun deleteByIdsBatch(ids: List<Long>)

    /**
     * Immediately removes records belonging to a previous root folder when the user switches
     * `rootFolderUri` in Settings (while keeping pending backup placeholders if not yet linked).
     */
    @Query("DELETE FROM library_items WHERE uri NOT LIKE :newTreePrefix || '%' AND uri NOT LIKE 'grimorio-backup://%'")
    suspend fun deleteItemsOutsideTree(newTreePrefix: String)

    @Transaction
    suspend fun deleteItemsSafely(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        // Chunked to 500 to stay well below SQLite's 999 bind parameter limit on API 26+
        ids.chunked(500).forEach { batch ->
            deleteByIdsBatch(batch)
        }
    }
}
