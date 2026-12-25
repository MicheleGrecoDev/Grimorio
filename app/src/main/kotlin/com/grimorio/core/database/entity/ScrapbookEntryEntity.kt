package com.grimorio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.grimorio.core.model.ScrapbookEntryType

@Entity(
    tableName = "scrapbook_entries",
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
        Index(value = ["created_at"]),
    ],
)
data class ScrapbookEntryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "item_id")
    val itemId: Long,

    @ColumnInfo(name = "type")
    val type: ScrapbookEntryType,

    /** Derived image stored in app cache (never the original SAF file). */
    @ColumnInfo(name = "image_cache_path")
    val imageCachePath: String? = null,

    @ColumnInfo(name = "quote_text")
    val quoteText: String? = null,

    @ColumnInfo(name = "page_index")
    val pageIndex: Int,

    @ColumnInfo(name = "note")
    val note: String? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
