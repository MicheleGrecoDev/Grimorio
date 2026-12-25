package com.grimorio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.grimorio.core.model.ReadingStatus

@Entity(
    tableName = "reading_progress",
    foreignKeys = [
        ForeignKey(
            entity = LibraryItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["last_read_timestamp"]),
        Index(value = ["status"]),
    ],
)
data class ReadingProgressEntity(
    @PrimaryKey
    @ColumnInfo(name = "item_id")
    val itemId: Long,

    @ColumnInfo(name = "current_page")
    val currentPage: Int,

    @ColumnInfo(name = "total_pages")
    val totalPages: Int,

    @ColumnInfo(name = "locator_json")
    val locatorJson: String? = null,

    @ColumnInfo(name = "progress_percent")
    val progressPercent: Float,

    @ColumnInfo(name = "last_read_timestamp")
    val lastReadTimestamp: Long,

    @ColumnInfo(name = "status")
    val status: ReadingStatus,
)
