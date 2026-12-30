package com.grimorio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "text_highlights",
    foreignKeys = [
        ForeignKey(
            entity = LibraryItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["item_id"]),
        Index(value = ["item_id", "page_index"]),
    ],
)
data class TextHighlightEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "item_id")
    val itemId: Long,

    @ColumnInfo(name = "page_index")
    val pageIndex: Int,

    @ColumnInfo(name = "selected_text")
    val selectedText: String,

    @ColumnInfo(name = "start_offset")
    val startOffset: Int,

    @ColumnInfo(name = "end_offset")
    val endOffset: Int,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
