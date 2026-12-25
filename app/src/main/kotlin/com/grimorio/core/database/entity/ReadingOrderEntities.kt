package com.grimorio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "reading_orders")
data class ReadingOrderEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "order_id")
    val orderId: Long = 0L,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "description")
    val description: String? = null,

    @ColumnInfo(name = "cover_cache_path")
    val coverCachePath: String? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)

/** Bridge table; [positionIndex] is the drag-and-drop ordering (0-based, dense). */
@Entity(
    tableName = "reading_order_items",
    primaryKeys = ["order_id", "item_id"],
    foreignKeys = [
        ForeignKey(
            entity = ReadingOrderEntity::class,
            parentColumns = ["order_id"],
            childColumns = ["order_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = LibraryItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["item_id"]),
        Index(value = ["order_id", "position_index"]),
    ],
)
data class ReadingOrderItemCrossRef(
    @ColumnInfo(name = "order_id")
    val orderId: Long,

    @ColumnInfo(name = "item_id")
    val itemId: Long,

    @ColumnInfo(name = "position_index")
    val positionIndex: Int,
)

data class ReadingOrderWithCount(
    @Embedded
    val order: ReadingOrderEntity,
    @ColumnInfo(name = "item_count")
    val itemCount: Int,
    @ColumnInfo(name = "completed_count")
    val completedCount: Int,
)
