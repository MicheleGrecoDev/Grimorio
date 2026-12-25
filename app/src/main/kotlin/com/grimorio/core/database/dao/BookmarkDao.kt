package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.grimorio.core.database.entity.BookmarkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {

    @Query("SELECT * FROM bookmarks WHERE item_id = :itemId ORDER BY page_index ASC")
    fun observeBookmarksForItem(itemId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT page_index FROM bookmarks WHERE item_id = :itemId ORDER BY page_index ASC")
    fun observeBookmarkedPageIndices(itemId: Long): Flow<List<Int>>

    @Query("SELECT * FROM bookmarks WHERE item_id = :itemId AND page_index = :pageIndex LIMIT 1")
    suspend fun getBookmarkAtPage(itemId: Long, pageIndex: Int): BookmarkEntity?

    @Upsert
    suspend fun upsertBookmark(entity: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE item_id = :itemId AND page_index = :pageIndex")
    suspend fun deleteBookmarkAtPage(itemId: Long, pageIndex: Int)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmarkById(id: Long)

    /**
     * Atomically toggles a bookmark on [pageIndex].
     * @return `true` if the bookmark was added, `false` if it was removed.
     */
    @Transaction
    suspend fun toggleBookmark(
        itemId: Long,
        pageIndex: Int,
        note: String? = null,
        createdAt: Long = System.currentTimeMillis(),
    ): Boolean {
        val existing = getBookmarkAtPage(itemId, pageIndex)
        return if (existing != null) {
            deleteBookmarkById(existing.id)
            false
        } else {
            upsertBookmark(
                BookmarkEntity(
                    itemId = itemId,
                    pageIndex = pageIndex,
                    note = note,
                    createdAt = createdAt,
                ),
            )
            true
        }
    }
}
