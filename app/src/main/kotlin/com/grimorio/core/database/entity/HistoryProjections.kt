package com.grimorio.core.database.entity

import androidx.room.ColumnInfo

/** Aggregated reading pace sample used solely to estimate single-file remaining reading time. */
data class ReadingSpeedStat(
    @ColumnInfo(name = "total_pages")
    val totalPages: Int,
    @ColumnInfo(name = "total_duration_millis")
    val totalDurationMillis: Long,
)
