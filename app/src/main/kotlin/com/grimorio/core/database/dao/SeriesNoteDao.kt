package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.grimorio.core.database.entity.SeriesNoteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SeriesNoteDao {

    @Query("SELECT * FROM series_notes WHERE series_folder_path = :folderPath ORDER BY title COLLATE NOCASE ASC")
    fun observeForSeries(folderPath: String): Flow<List<SeriesNoteEntity>>

    @Upsert
    suspend fun upsert(note: SeriesNoteEntity): Long

    @Query("DELETE FROM series_notes WHERE id = :id")
    suspend fun delete(id: Long)
}
