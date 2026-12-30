package com.grimorio.core.model.util

import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.LibraryItem

/**
 * Resolves the immediate next volume to suggest on the End-of-Volume screen according to
 * Grimorio's category-aware rules:
 * - **Manga ([BookCategory.MANGA])**: Always active for volumes in the same folder ordered via [NaturalSortComparator].
 * - **Comics & Books ([BookCategory.COMIC], [BookCategory.BOOK])**: Active **EXCLUSIVELY** when the next file
 *   shares the exact same normalized base title (excluding number/extension) AND exhibits clear numeric
 *   sequentiality (e.g. `Titolo Vol. 01` -> `Titolo Vol. 02`, `Titolo #1` -> `Titolo #2`).
 *   Independent or non-sequential files return `null`.
 */
object NextVolumeResolver {

    data class ExtractedSeriesSequence(
        val normalizedBaseTitle: String,
        val number: Float,
    )

    fun resolveNextVolume(
        current: LibraryItem,
        folderSiblings: List<LibraryItem>,
    ): LibraryItem? {
        if (folderSiblings.size < 2) return null

        val validSiblings = folderSiblings.filter { item ->
            item.id == current.id || (!item.hasError && !item.uri.startsWith("grimorio-backup://pending/"))
        }
        if (validSiblings.size < 2) return null

        val sorted = validSiblings.sortedWith { a, b ->
            val cmp = NaturalSortComparator.compare(a.fileName, b.fileName)
            if (cmp != 0) cmp else a.id.compareTo(b.id)
        }

        val currentIdx = sorted.indexOfFirst { it.id == current.id }
        if (currentIdx < 0 || currentIdx + 1 >= sorted.size) return null

        val candidate = sorted[currentIdx + 1]

        return when (current.category) {
            BookCategory.MANGA -> candidate
            BookCategory.COMIC, BookCategory.BOOK -> {
                if (areStrictlySequentialVolumes(current, candidate)) candidate else null
            }
        }
    }

    internal fun areStrictlySequentialVolumes(
        current: LibraryItem,
        candidate: LibraryItem,
    ): Boolean {
        val currentSeq = extractSequence(current.fileName)
            ?: if (current.isUserEdited && !current.seriesName.isNullOrBlank() && current.volumeNumber != null) {
                ExtractedSeriesSequence(normalizeBaseTitle(current.seriesName), current.volumeNumber)
            } else {
                null
            }
        val candidateSeq = extractSequence(candidate.fileName)
            ?: if (candidate.isUserEdited && !candidate.seriesName.isNullOrBlank() && candidate.volumeNumber != null) {
                ExtractedSeriesSequence(normalizeBaseTitle(candidate.seriesName), candidate.volumeNumber)
            } else {
                null
            }

        if (currentSeq == null || candidateSeq == null) return false
        if (currentSeq.normalizedBaseTitle.isBlank() || candidateSeq.normalizedBaseTitle.isBlank()) return false
        if (currentSeq.normalizedBaseTitle != candidateSeq.normalizedBaseTitle) return false

        val delta = candidateSeq.number - currentSeq.number
        return delta > 0.0001f && delta <= 1.001f
    }

    internal fun extractSequence(fileName: String): ExtractedSeriesSequence? {
        val rawWithoutExt = fileName.substringBeforeLast('.', missingDelimiterValue = fileName).trim()
        if (rawWithoutExt.isBlank()) return null

        val spaceNormalized = if (' ' !in rawWithoutExt && '_' in rawWithoutExt) {
            rawWithoutExt.replace('_', ' ')
        } else {
            rawWithoutExt.replace('_', ' ')
        }

        val cleaned = spaceNormalized
            .replace(BRACKET_TAG_REGEX, " ")
            .replace(PAREN_NOISE_OR_YEAR_REGEX, " ")
            .replace(MULTI_WS_REGEX, " ")
            .trim()

        if (cleaned.isBlank()) return null

        // 1. Explicit volume / issue / book / chapter marker (e.g. "Titolo Vol. 01", "Titolo #2", "Titolo - Libro 1 - Sottotitolo")
        val explicitMatches = EXPLICIT_SEQ_MARKER_REGEX.findAll(cleaned).toList()
        if (explicitMatches.isNotEmpty()) {
            // Prefer the last explicit sequence marker so e.g. "Spider-Man v1 #05" uses "#05" with base "spider man v1"
            val match = explicitMatches.last()
            val prefix = cleaned.substring(0, match.range.first)
            val normBase = normalizeBaseTitle(prefix)
            val parsedNum = match.groupValues[1].replace(',', '.').toFloatOrNull()
            if (normBase.isNotBlank() && parsedNum != null) {
                return ExtractedSeriesSequence(normBase, parsedNum)
            }
        }

        // 2. Clear trailing or hyphen-separated number (e.g. "Saga 01", "Dune - 02", "Titolo 01 - Sottotitolo")
        val trailingMatch = TRAILING_NUMBER_REGEX.matchEntire(cleaned)
        if (trailingMatch != null) {
            val prefix = trailingMatch.groupValues[1]
            val rawNum = trailingMatch.groupValues[2].replace(',', '.')
            val parsedNum = rawNum.toFloatOrNull()
            val normBase = normalizeBaseTitle(prefix)
            // Exclude bare 4-digit years like "Dune 1965" unless 0-padded (e.g. "0001")
            val looksLikeYear = rawNum.length == 4 && !rawNum.startsWith("0") && parsedNum != null && parsedNum in 1900f..2099f
            if (normBase.isNotBlank() && parsedNum != null && !looksLikeYear) {
                return ExtractedSeriesSequence(normBase, parsedNum)
            }
        }

        return null
    }

    internal fun normalizeBaseTitle(raw: String): String {
        return raw
            .lowercase()
            .replace(NON_ALNUM_UNICODE_REGEX, " ")
            .replace(MULTI_WS_REGEX, " ")
            .trim()
    }

    // Escape both '\]' and '\}' for Android ART ICU regex compatibility
    private val BRACKET_TAG_REGEX = Regex("""\[[^\]]*\]|\{[^\}]*\}""")
    private val PAREN_NOISE_OR_YEAR_REGEX = Regex("""\([^)]*\)""")
    private val MULTI_WS_REGEX = Regex("""\s+""")
    private val NON_ALNUM_UNICODE_REGEX = Regex("""[^\p{L}\p{N}]+""")

    private val EXPLICIT_SEQ_MARKER_REGEX = Regex(
        """(?:^|[\s\-–—:.,])(?:\bvol(?:ume)?\.?|\btome\.?|\btomo\.?|\blibro\b|\bbook\b|\bpart(?:e)?\b|\bch(?:apter)?\.?|\bcap(?:itolo)?\.?|\bissue\b|\bnum(?:ero)?\.?|\bn\.|\bv|#)\s*0*(\d+(?:[.,]\d+)?)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val TRAILING_NUMBER_REGEX = Regex(
        """^(.+?)(?:\s*[-–—:]\s*|\s+)0*(\d+(?:[.,]\d+)?)(?:\s*[-–—:]\s*.+)?$""",
    )
}
