package com.grimorio.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class ReadingProgress(
    val itemId: Long,
    val currentPage: Int,
    val totalPages: Int,
    val locatorJson: String? = null,
    val progressPercent: Float,
    val lastReadTimestamp: Long,
    val status: ReadingStatus,
) {
    companion object {
        fun computePercent(currentPage: Int, totalPages: Int): Float {
            if (totalPages <= 0) return 0f
            return ((currentPage + 1).toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
        }

        fun resolveStatus(currentPage: Int, totalPages: Int): ReadingStatus {
            if (totalPages <= 0) return ReadingStatus.UNREAD
            return when {
                currentPage >= totalPages - 1 -> ReadingStatus.COMPLETED
                currentPage > 0 -> ReadingStatus.READING
                else -> ReadingStatus.READING
            }
        }
    }
}
