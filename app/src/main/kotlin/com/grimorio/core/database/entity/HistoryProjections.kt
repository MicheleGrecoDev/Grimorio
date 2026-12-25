package com.grimorio.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded

/** A history row: the latest session of an item joined with item + progress, for the Cronologia list. */
data class HistoryListRow(
    @Embedded
    val item: LibraryItemEntity,
    @ColumnInfo(name = "session_timestamp")
    val sessionTimestamp: Long,
    @ColumnInfo(name = "session_pages")
    val sessionPages: Int,
    @ColumnInfo(name = "session_duration")
    val sessionDurationMillis: Long,
    @ColumnInfo(name = "current_page")
    val currentPage: Int?,
    @ColumnInfo(name = "total_pages")
    val totalPages: Int?,
    @ColumnInfo(name = "progress_percent")
    val progressPercent: Float?,
    @ColumnInfo(name = "status")
    val status: com.grimorio.core.model.ReadingStatus?,
)

data class DailyReadingStat(
    /** Local-day key "yyyy-MM-dd". */
    @ColumnInfo(name = "day")
    val day: String,
    @ColumnInfo(name = "pages")
    val pages: Int,
    @ColumnInfo(name = "duration_millis")
    val durationMillis: Long,
)

data class ReadingSpeedStat(
    @ColumnInfo(name = "total_pages")
    val totalPages: Int,
    @ColumnInfo(name = "total_duration_millis")
    val totalDurationMillis: Long,
)
