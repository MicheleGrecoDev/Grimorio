package com.grimorio.core.model

enum class BookFormat(val extensions: Set<String>) {
    CBZ(setOf("cbz")),
    ZIP(setOf("zip")),
    PDF(setOf("pdf")),
    EPUB(setOf("epub")),
    CBR(setOf("cbr"));

    val isComicArchive: Boolean
        get() = this == CBZ || this == ZIP || this == CBR

    val isEbook: Boolean
        get() = this == EPUB

    companion object {
        fun fromExtension(extension: String): BookFormat? {
            val normalized = extension.trim().trimStart('.').lowercase()
            return entries.firstOrNull { normalized in it.extensions }
        }

        fun fromFileName(fileName: String): BookFormat? {
            val trimmed = fileName.trim()
            val ext = trimmed.substringAfterLast('.', missingDelimiterValue = "")
            return if (ext.isEmpty()) null else fromExtension(ext)
        }
    }
}
