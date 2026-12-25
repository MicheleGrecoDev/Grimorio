package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.grimorio.core.database.entity.ScrapbookEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ScrapbookDao {

    @Query(
        """
        SELECT sb.* FROM scrapbook_entries AS sb
        INNER JOIN library_items AS li ON li.id = sb.item_id
        WHERE $NOT_IN_HIDDEN_FOLDER
        ORDER BY sb.item_id ASC, sb.created_at DESC
        """,
    )
    fun observeAll(): Flow<List<ScrapbookEntryEntity>>

    @Query("SELECT * FROM scrapbook_entries WHERE item_id = :itemId ORDER BY page_index ASC, created_at DESC")
    fun observeForItem(itemId: Long): Flow<List<ScrapbookEntryEntity>>

    @Query("SELECT * FROM scrapbook_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ScrapbookEntryEntity?

    @Insert
    suspend fun insert(entry: ScrapbookEntryEntity): Long

    @Query("UPDATE scrapbook_entries SET note = :note WHERE id = :id")
    suspend fun updateNote(id: Long, note: String?)

    @Query("DELETE FROM scrapbook_entries WHERE id = :id")
    suspend fun delete(id: Long)
}
