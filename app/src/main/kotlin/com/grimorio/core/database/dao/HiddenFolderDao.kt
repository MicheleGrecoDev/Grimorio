package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import com.grimorio.core.database.entity.LibraryItemWithProgressRelation
import androidx.room.Upsert
import com.grimorio.core.database.entity.HiddenFolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HiddenFolderDao {

    @Query("SELECT * FROM hidden_folders ORDER BY folder_path ASC")
    fun observeAll(): Flow<List<HiddenFolderEntity>>

    @Upsert
    suspend fun upsert(folder: HiddenFolderEntity)

    @Query("DELETE FROM hidden_folders WHERE folder_path = :folderPath")
    suspend fun delete(folderPath: String)

    /** Distinct folders present in the library, used by the picker to choose what to protect. */
    @Query("SELECT DISTINCT folder_path FROM library_items ORDER BY folder_path COLLATE NOCASE ASC")
    fun observeLibraryFolders(): Flow<List<String>>

    /** Files living in protected folders (shown only behind the biometric gate). */
    @Transaction
    @Query(
        """
        SELECT li.* FROM library_items AS li
        WHERE EXISTS (
            SELECT 1 FROM hidden_folders AS hf
            WHERE li.folder_path = hf.folder_path
               OR substr(li.folder_path, 1, length(hf.folder_path) + 1) = hf.folder_path || '/'
        )
        ORDER BY li.title COLLATE NOCASE ASC
        """,
    )
    fun observeHiddenItems(): Flow<List<LibraryItemWithProgressRelation>>
}
