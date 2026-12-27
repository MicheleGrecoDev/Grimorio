package com.grimorio.core.model

import androidx.compose.runtime.Immutable

@Immutable
data class LibraryItem(
    val id: Long,
    val uri: String,
    val partialHash: String,
    val fileName: String,
    val fileSize: Long,
    val lastModified: Long,
    val format: BookFormat,
    val folderPath: String,
    val title: String,
    val author: String?,
    val seriesName: String?,
    val volumeNumber: Float?,
    val category: BookCategory,
    val coverCachePath: String?,
    val isUserEdited: Boolean,
    val hasError: Boolean,
    val progress: ReadingProgress? = null,
) {
    val readingStatus: ReadingStatus
        get() = progress?.status ?: ReadingStatus.UNREAD

    val progressPercent: Float
        get() = progress?.progressPercent ?: 0f

    val displayFolderName: String
        get() = folderPath
            .trim('/')
            .substringAfterLast('/', missingDelimiterValue = folderPath.trim('/'))
            .ifBlank { "Libreria Principale" }

    /** Descrizione dinamica completa per TalkBack (es. "Berserk Volume 1, Manga, letto al 45%"). */
    fun talkBackDescription(): String {
        val baseTitle = if (volumeNumber != null && !title.contains("vol", ignoreCase = true)) {
            val volClean = if (volumeNumber == volumeNumber.toInt().toFloat()) {
                volumeNumber.toInt().toString()
            } else {
                volumeNumber.toString()
            }
            "$title Volume $volClean"
        } else {
            title
        }
        val categoryLabel = when (category) {
            BookCategory.MANGA -> "Manga"
            BookCategory.COMIC -> "Comic"
            BookCategory.BOOK -> "Libro"
        }
        val stateLabel = when {
            hasError -> "file illeggibile"
            readingStatus == ReadingStatus.COMPLETED -> "completato"
            progressPercent > 0f -> "letto al ${(progressPercent * 100).toInt()}%"
            else -> "da leggere"
        }
        return "$baseTitle, $categoryLabel, $stateLabel"
    }
}

@Immutable
data class LibraryFolderGroup(
    val folderPath: String,
    val displayName: String,
    val itemCount: Int,
    val completedCount: Int,
    val previewCoverPaths: List<String>,
    val dominantCategory: BookCategory,
    val items: List<LibraryItem>,
)
