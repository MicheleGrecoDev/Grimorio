package com.grimorio.core.model

enum class BookFormat(val extensions: Set<String>) {
    CBZ(setOf("cbz")),
    ZIP(setOf("zip")),
    PDF(setOf("pdf")),
    EPUB(setOf("epub")),
    CBR(setOf("cbr")),
    CB7(setOf("cb7")),
    MOBI(setOf("mobi")),
    AZW3(setOf("azw3"));

    val isComicArchive: Boolean
        get() = this == CBZ || this == ZIP || this == CBR || this == CB7

    val isEbook: Boolean
        get() = this == EPUB || this == MOBI || this == AZW3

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
                "application/x-cb7", "application/vnd.comicbook+7z" -> CB7
                "application/x-mobipocket-ebook" -> MOBI
                "application/vnd.amazon.mobi8-ebook", "application/vnd.amazon.ebook" -> AZW3
                else -> null
            }
        }

        /**
         * Matches all supported book/archive MIME types (including ZIP/RAR/7Z),
         * used when resolving external "Open with Grimorio" intents.
         */
        fun fromMimeType(mimeType: String?): BookFormat? {
            fromExplicitMimeType(mimeType)?.let { return it }
            val normalized = mimeType?.substringBefore(';')?.trim()?.lowercase() ?: return null
            return when (normalized) {
                "application/zip", "application/x-zip-compressed" -> ZIP
                "application/x-rar-compressed", "application/vnd.rar" -> CBR
                "application/x-7z-compressed" -> CB7
                else -> null
            }
        }
    }
}
