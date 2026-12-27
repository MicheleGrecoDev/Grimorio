package com.grimorio.core.model

import androidx.compose.runtime.Immutable

@Immutable
data class Bookmark(
    val id: Long = 0L,
    val itemId: Long,
    val pageIndex: Int,
    val note: String?,
    val createdAt: Long,
)

data class ParsedMetadata(
    val title: String,
    val author: String? = null,
    val seriesName: String? = null,
    val volumeNumber: Float? = null,
    val suggestedCategory: BookCategory? = null,
    val pageCount: Int? = null,
)
