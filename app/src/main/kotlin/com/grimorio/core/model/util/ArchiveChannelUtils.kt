package com.grimorio.core.model.util

import java.nio.channels.SeekableByteChannel

private val ARCHIVE_IMAGE_EXTENSIONS = setOf(
    "jpg", "jpeg", "png", "webp", "bmp", "gif", "avif", "heic", "heif",
)

/**
 * Shared utility that wraps a [SeekableByteChannel] so `ZipFile.close()` does not prematurely
 * close the underlying [android.os.ParcelFileDescriptor].
 */
fun SeekableByteChannel.asNonClosingChannel(): SeekableByteChannel =
    object : SeekableByteChannel by this {
        override fun close() = Unit
    }

/**
 * Shared check for valid comic image entries inside CBZ/ZIP archives (ignores `__MACOSX/` and dotfiles).
 */
fun isArchiveImageEntry(entryName: String): Boolean {
    if (entryName.startsWith("__MACOSX/", ignoreCase = true)) return false
    val simpleName = entryName.substringAfterLast('/')
    if (simpleName.isBlank() || simpleName.startsWith('.')) return false
    val ext = simpleName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
    return ext in ARCHIVE_IMAGE_EXTENSIONS
}
