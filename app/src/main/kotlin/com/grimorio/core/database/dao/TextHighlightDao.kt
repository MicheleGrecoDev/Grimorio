package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.grimorio.core.database.entity.TextHighlightEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TextHighlightDao {

    @Query("SELECT * FROM text_highlights WHERE item_id = :itemId ORDER BY page_index ASC, start_offset ASC, created_at ASC")
    fun observeHighlightsForItem(itemId: Long): Flow<List<TextHighlightEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHighlight(entity: TextHighlightEntity): Long

    @Query("DELETE FROM text_highlights WHERE id = :id")
    suspend fun deleteHighlightById(id: Long)
}
