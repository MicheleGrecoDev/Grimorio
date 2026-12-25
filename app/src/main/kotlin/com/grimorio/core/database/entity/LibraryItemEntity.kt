package com.grimorio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.BookFormat

@Entity(
    tableName = "library_items",
    indices = [
        Index(value = ["uri"], unique = true),
        Index(value = ["partial_hash"]),
        Index(value = ["folder_path"]),
        Index(value = ["category"]),
    ],
)
data class LibraryItemEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "uri")
    val uri: String,

    @ColumnInfo(name = "partial_hash")
    val partialHash: String,

    @ColumnInfo(name = "file_name")
    val fileName: String,

    @ColumnInfo(name = "file_size")
    val fileSize: Long,

    @ColumnInfo(name = "last_modified")
    val lastModified: Long,

    @ColumnInfo(name = "format")
    val format: BookFormat,

    @ColumnInfo(name = "folder_path")
    val folderPath: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "author")
    val author: String? = null,

    @ColumnInfo(name = "series_name")
    val seriesName: String? = null,

    @ColumnInfo(name = "volume_number")
    val volumeNumber: Float? = null,

    @ColumnInfo(name = "category")
    val category: BookCategory,

    @ColumnInfo(name = "cover_cache_path")
    val coverCachePath: String? = null,

    @ColumnInfo(name = "is_user_edited", defaultValue = "0")
    val isUserEdited: Boolean = false,

    @ColumnInfo(name = "has_error", defaultValue = "0")
    val hasError: Boolean = false,
)
