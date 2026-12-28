package com.grimorio.core.metadata

import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.ParsedMetadata

/**
 * Cleans scene/scanlation filenames such as:
 *   `[Team] Berserk - Vol. 01 (Digital) (danke-Empire).cbz`
 *   `One_Piece_v104_c1055_[Group].cbz`
 *   `Watchmen #03 (of 12) (1986).cbz`
 */
class SmartFilenameParser() {

    fun parse(
        fileName: String,
        folderPath: String = "",
        format: BookFormat? = BookFormat.fromFileName(fileName),
    ): ParsedMetadata {
        val rawBase = fileName.substringBeforeLast('.', missingDelimiterValue = fileName)

        // Replace underscores with spaces when filename uses underscore separators
        val normalized = if (' ' !in rawBase && '_' in rawBase) {
            rawBase.replace('_', ' ')
        } else {
            rawBase
        }

        // Remove bracketed tags: [Team], {Scan}, (Digital), (c2c), (1920x1080), etc.
        val withoutSquareAndCurly = normalized
            .replace(SQUARE_OR_CURLY_TAG_REGEX, " ")
            .replace(NOISE_PAREN_TAG_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

        val workingTitle = withoutSquareAndCurly.ifBlank {
            normalized.replace(MULTI_SPACE_REGEX, " ").trim().ifBlank { rawBase }
        }

        val volumeNumber = extractVolumeOrIssueNumber(workingTitle)
        val seriesName = extractSeriesName(workingTitle)
        val cleanedTitle = workingTitle
            .trim(' ', '-', '–', '—', '_')
            .ifBlank { rawBase }

        val suggestedCategory = inferCategory(
            fileName = fileName,
            folderPath = folderPath,
            format = format,
        )

        return ParsedMetadata(
            title = cleanedTitle,
            author = null,
            seriesName = seriesName,
            volumeNumber = volumeNumber,
            suggestedCategory = suggestedCategory,
        )
    }

    private fun extractVolumeOrIssueNumber(text: String): Float? {
        for (regex in VOLUME_PATTERNS) {
            val match = regex.find(text) ?: continue
            val rawNumber = match.groupValues.getOrNull(1)?.replace(',', '.') ?: continue
            val parsed = rawNumber.toFloatOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun extractSeriesName(text: String): String? {
        val stripped = SERIES_STRIP_REGEX.replace(text, "")
            .trim(' ', '-', '–', '—', ':', '#')
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        return stripped.takeIf { it.isNotBlank() && it.length >= 2 }
    }

    fun inferCategory(
        fileName: String,
        folderPath: String,
        format: BookFormat?,
    ): BookCategory {
        val combinedContext = "$folderPath/$fileName".lowercase()
        return when {
            MANGA_HINT_REGEX.containsMatchIn(combinedContext) -> BookCategory.MANGA
            COMIC_HINT_REGEX.containsMatchIn(combinedContext) -> BookCategory.COMIC
            BOOK_HINT_REGEX.containsMatchIn(combinedContext) -> BookCategory.BOOK
            format == BookFormat.PDF || format == BookFormat.EPUB -> BookCategory.BOOK
            else -> BookCategory.COMIC
        }
    }

    companion object {
        // NOTE: Both '\]' and '\}' MUST be escaped for Android ART's ICU Regex engine
        // (unescaped '}' throws PatternSyntaxException -> ExceptionInInitializerError / NoClassDefFoundError on Android!)
        private val SQUARE_OR_CURLY_TAG_REGEX = Regex("""\[[^\]]*\]|\{[^\}]*\}""")
        private val NOISE_PAREN_TAG_REGEX = Regex(
            """\((?:digital|c2c|f|webrip|scan|hq|hd|raw|ita|eng|jpn|\d{3,4}p|\d{3,4}x\d{3,4}|of\s+\d+|[^)]*empire[^)]*|[^)]*scan[^)]*)\)""",
            RegexOption.IGNORE_CASE,
        )
        private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")

        private val VOLUME_PATTERNS = listOf(
            // Vol. 01, Vol 1.5, Volume 12, Tome 03, v02
            Regex("""(?:\bvol(?:ume)?\.?|\btome\.?|\bv)\s*0*(\d+(?:[.,]\d+)?)\b""", RegexOption.IGNORE_CASE),
            // Issue #01, #12
            Regex("""#\s*0*(\d+(?:[.,]\d+)?)\b"""),
            // Ch. 10, Cap. 05, Chapter 104
            Regex("""(?:\bch(?:apter)?\.?|\bcap(?:itolo)?\.?|\bc)\s*0*(\d+(?:[.,]\d+)?)\b""", RegexOption.IGNORE_CASE),
            // Trailing number after hyphen: "Series - 04"
            Regex("""-\s*0*(\d+(?:[.,]\d+)?)\s*$"""),
        )

        private val SERIES_STRIP_REGEX = Regex(
            """(?:\s*[-–—:]?\s*)(?:\bvol(?:ume)?\.?|\btome\.?|\bv|\bch(?:apter)?\.?|\bcap(?:itolo)?\.?|#)\s*\d+(?:[.,]\d+)?.*$""",
            RegexOption.IGNORE_CASE,
        )

        private val MANGA_HINT_REGEX = Regex("""\b(manga|manhwa|manhua|webtoon|tankobon|shonen|seinen|shojo)\b""")
        private val COMIC_HINT_REGEX = Regex("""\b(comics?|fumett[oi]|marvel|dc|image|bd|graphic\s*novel)\b""")
        private val BOOK_HINT_REGEX = Regex("""\b(books?|libr[oi]|romanzi|novels?|manual[ei]|saggi)\b""")
    }
}
