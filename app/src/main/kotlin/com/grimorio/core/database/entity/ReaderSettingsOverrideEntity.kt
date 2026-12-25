package com.grimorio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.core.model.ReadingDirection

@Entity(tableName = "reader_settings_overrides")
data class ReaderSettingsOverrideEntity(
    @PrimaryKey
    @ColumnInfo(name = "target_id")
    val targetId: String,

    @ColumnInfo(name = "reading_direction")
    val readingDirection: ReadingDirection,

    @ColumnInfo(name = "scale_type")
    val scaleType: ReaderScaleType,

    @ColumnInfo(name = "auto_crop", defaultValue = "0")
    val autoCrop: Boolean = false,

    @ColumnInfo(name = "keep_screen_on", defaultValue = "1")
    val keepScreenOn: Boolean = true,
)
