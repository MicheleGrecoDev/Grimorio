package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.grimorio.core.database.entity.ReaderSettingsOverrideEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReaderSettingsOverrideDao {

    @Query("SELECT * FROM reader_settings_overrides WHERE target_id = :targetId LIMIT 1")
    fun observeOverride(targetId: String): Flow<ReaderSettingsOverrideEntity?>

    @Query("SELECT * FROM reader_settings_overrides WHERE target_id = :targetId LIMIT 1")
    suspend fun getOverride(targetId: String): ReaderSettingsOverrideEntity?

    /**
     * Observes both the item-specific override and the folder-level override so the caller
     * can resolve precedence: item override > folder override > category default.
     */
    @Query(
        """
        SELECT * FROM reader_settings_overrides
        WHERE target_id IN (:itemTargetId, :folderTargetId)
        """,
    )
    fun observeItemAndFolderOverrides(
        itemTargetId: String,
        folderTargetId: String,
    ): Flow<List<ReaderSettingsOverrideEntity>>

    @Upsert
    suspend fun upsertOverride(entity: ReaderSettingsOverrideEntity)

    @Query("DELETE FROM reader_settings_overrides WHERE target_id = :targetId")
    suspend fun deleteOverride(targetId: String)
}
