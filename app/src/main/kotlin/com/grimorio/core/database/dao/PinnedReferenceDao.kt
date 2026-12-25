package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.grimorio.core.database.entity.PinnedReferenceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PinnedReferenceDao {

    @Query("SELECT * FROM pinned_references WHERE item_id = :itemId ORDER BY page_index ASC")
    fun observeForItem(itemId: Long): Flow<List<PinnedReferenceEntity>>

    /** Re-pinning the same page just updates its label. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun pin(ref: PinnedReferenceEntity): Long

    @Query("DELETE FROM pinned_references WHERE item_id = :itemId AND page_index = :pageIndex")
    suspend fun unpin(itemId: Long, pageIndex: Int)

    @Query("DELETE FROM pinned_references WHERE id = :id")
    suspend fun delete(id: Long)
}
