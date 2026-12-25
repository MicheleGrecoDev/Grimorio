package com.grimorio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Relation

data class LibraryItemWithProgressRelation(
    @Embedded
    val item: LibraryItemEntity,

    @Relation(
        parentColumn = "id",
        entityColumn = "item_id",
    )
    val progress: ReadingProgressEntity?,
)

/**
 * Lightweight projection used by the Differential SAF Scanner to compare
 * thousands of files in memory in O(1) without hydrating full rows.
 */
data class LibraryScanSnapshot(
    @ColumnInfo(name = "id")
    val id: Long,
    @ColumnInfo(name = "uri")
    val uri: String,
    @ColumnInfo(name = "partial_hash")
    val partialHash: String,
    @ColumnInfo(name = "file_size")
    val fileSize: Long,
    @ColumnInfo(name = "last_modified")
    val lastModified: Long,
    @ColumnInfo(name = "cover_cache_path")
    val coverCachePath: String?,
    @ColumnInfo(name = "is_user_edited")
    val isUserEdited: Boolean,
    @ColumnInfo(name = "has_error")
    val hasError: Boolean,
)
