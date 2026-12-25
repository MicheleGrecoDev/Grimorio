package com.grimorio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Protected shelf: files in [folderPath] (and subfolders) are hidden from Home, Search and History. */
@Entity(tableName = "hidden_folders")
data class HiddenFolderEntity(
    @PrimaryKey
    @ColumnInfo(name = "folder_path")
    val folderPath: String,

    @ColumnInfo(name = "is_locked", defaultValue = "1")
    val isLocked: Boolean = true,
)
