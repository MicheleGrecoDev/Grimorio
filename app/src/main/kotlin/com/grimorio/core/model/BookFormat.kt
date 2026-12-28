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

        /**
         * Matches explicit book/comic MIME types only (never generic zip/octet-stream).
         * Used as a secondary fallback in SAF scanning if a provider strips file extensions.
         */
        fun fromExplicitMimeType(mimeType: String?): BookFormat? {
            val normalized = mimeType?.substringBefore(';')?.trim()?.lowercase() ?: return null
            return when (normalized) {
                "application/pdf" -> PDF
                "application/epub+zip", "application/epub" -> EPUB
                "application/vnd.comicbook+zip", "application/x-cbz" -> CBZ
                "application/vnd.comicbook-rar", "application/x-cbr" -> CBR
                else -> null
            }
        }

        /**
         * Matches all supported book/archive MIME types (including ZIP/RAR),
         * used when resolving external "Open with Grimorio" intents.
         */
        fun fromMimeType(mimeType: String?): BookFormat? {
            fromExplicitMimeType(mimeType)?.let { return it }
            val normalized = mimeType?.substringBefore(';')?.trim()?.lowercase() ?: return null
            return when (normalized) {
                "application/zip", "application/x-zip-compressed" -> ZIP
                "application/x-rar-compressed", "application/vnd.rar" -> CBR
                else -> null
            }
        }
    }
}
