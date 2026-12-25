package com.grimorio.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.grimorio.core.database.entity.LibraryItemEntity
import com.grimorio.core.database.entity.ReadingOrderEntity
import com.grimorio.core.database.entity.ReadingOrderItemCrossRef
import com.grimorio.core.database.entity.ReadingOrderWithCount
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingOrderDao {

    @Query(
        """
        SELECT ro.*,
               (SELECT COUNT(*) FROM reading_order_items AS x WHERE x.order_id = ro.order_id) AS item_count,
               (SELECT COUNT(*) FROM reading_order_items AS x
                  INNER JOIN reading_progress AS rp ON rp.item_id = x.item_id
                  WHERE x.order_id = ro.order_id AND rp.status = 'COMPLETED') AS completed_count
        FROM reading_orders AS ro
        ORDER BY ro.created_at DESC
        """,
    )
    fun observeOrders(): Flow<List<ReadingOrderWithCount>>

    @Query("SELECT * FROM reading_orders WHERE order_id = :orderId LIMIT 1")
    fun observeOrder(orderId: Long): Flow<ReadingOrderEntity?>

    @Query(
        """
        SELECT li.* FROM reading_order_items AS x
        INNER JOIN library_items AS li ON li.id = x.item_id
        WHERE x.order_id = :orderId
        ORDER BY x.position_index ASC
        """,
    )
    fun observeOrderItems(orderId: Long): Flow<List<LibraryItemEntity>>

    /** Next volume after [itemId] in the order, or null when it is the last one / not part of it. */
    @Query(
        """
        SELECT li.* FROM reading_order_items AS x
        INNER JOIN library_items AS li ON li.id = x.item_id
        WHERE x.order_id = :orderId
          AND x.position_index > (
              SELECT position_index FROM reading_order_items
              WHERE order_id = :orderId AND item_id = :itemId
          )
        ORDER BY x.position_index ASC
        LIMIT 1
        """,
    )
    suspend fun getNextInOrder(orderId: Long, itemId: Long): LibraryItemEntity?

    /** Orders containing [itemId] (reader uses this to offer "Prossimo nell'ordine"). */
    @Query("SELECT order_id FROM reading_order_items WHERE item_id = :itemId ORDER BY order_id ASC")
    suspend fun getOrderIdsContaining(itemId: Long): List<Long>

    @Insert
    suspend fun insertOrder(order: ReadingOrderEntity): Long

    @Update
    suspend fun updateOrder(order: ReadingOrderEntity)

    @Query("DELETE FROM reading_orders WHERE order_id = :orderId")
    suspend fun deleteOrder(orderId: Long)

    @Query("SELECT COALESCE(MAX(position_index) + 1, 0) FROM reading_order_items WHERE order_id = :orderId")
    suspend fun nextPosition(orderId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCrossRef(ref: ReadingOrderItemCrossRef): Long

    @Query("DELETE FROM reading_order_items WHERE order_id = :orderId AND item_id = :itemId")
    suspend fun deleteCrossRef(orderId: Long, itemId: Long)

    @Query("UPDATE reading_order_items SET position_index = :position WHERE order_id = :orderId AND item_id = :itemId")
    suspend fun setPosition(orderId: Long, itemId: Long, position: Int)

    @Transaction
    suspend fun addItems(orderId: Long, itemIds: List<Long>) {
        var pos = nextPosition(orderId)
        itemIds.forEach { id ->
            if (insertCrossRef(ReadingOrderItemCrossRef(orderId, id, pos)) != -1L) pos++
        }
    }

    @Transaction
    suspend fun removeItemAndCompact(orderId: Long, itemId: Long, remainingIdsInOrder: List<Long>) {
        deleteCrossRef(orderId, itemId)
        reorder(orderId, remainingIdsInOrder)
    }

    /** Persists a drag-and-drop result: [orderedItemIds] becomes the dense 0..n-1 sequence. */
    @Transaction
    suspend fun reorder(orderId: Long, orderedItemIds: List<Long>) {
        orderedItemIds.forEachIndexed { index, id -> setPosition(orderId, id, index) }
    }
}
