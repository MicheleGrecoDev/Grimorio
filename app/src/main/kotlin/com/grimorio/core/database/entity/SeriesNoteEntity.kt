package com.grimorio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Personal glossary entry tied to a series folder ([seriesFolderPath] matches library_items.folder_path). */
@Entity(
    tableName = "series_notes",
    indices = [Index(value = ["series_folder_path"])],
)
data class SeriesNoteEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "series_folder_path")
    val seriesFolderPath: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "content")
    val content: String,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
