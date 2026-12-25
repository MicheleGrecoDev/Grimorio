package com.grimorio.core.model.util

import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ReadingStatus

/** Readable SAF location, e.g. `Libreria / Manga / Berserk / Vol_01.cbz`. */
fun LibraryItem.readableLocation(): String =
    (listOf("Libreria") + folderPath.split('/').filter { it.isNotBlank() } + fileName)
        .joinToString(" / ")

fun ReadingStatus.italianLabel(): String = when (this) {
    ReadingStatus.UNREAD -> "Da iniziare"
    ReadingStatus.READING -> "In corso"
    ReadingStatus.COMPLETED -> "Terminato"
}

/** "<1 min", "18 min", "1 h 05 min". */
fun formatDurationShort(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 1 -> "<1 min"
        minutes < 60 -> "$minutes min"
        else -> "${minutes / 60} h ${(minutes % 60).toString().padStart(2, '0')} min"
    }
}
