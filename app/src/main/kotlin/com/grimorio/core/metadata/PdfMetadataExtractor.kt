package com.grimorio.core.metadata

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.grimorio.core.model.ParsedMetadata
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/**
 * Native zero-dependency PDF metadata & integrity extractor.
 * Uses [PdfRenderer] on a read-only [ParcelFileDescriptor] to validate readability & page count,
 * and scans head/tail 64KB buffers via [java.nio.channels.FileChannel] for `/Title` and `/Author`
 * dictionary or XMP tags without loading the entire PDF into memory.
 */
class PdfMetadataExtractor() {

    fun extract(pfd: ParcelFileDescriptor): ParsedMetadata {
        val pageCount = PdfRenderer(pfd).use { renderer ->
            renderer.pageCount
        }

        var rawTitle: String? = null
        var rawAuthor: String? = null

        runCatching {
            val channel = FileInputStream(pfd.fileDescriptor).channel
            val size = channel.size()
            if (size > 0L) {
                val windowSize = minOf(SCAN_WINDOW_BYTES.toLong(), size).toInt()
                val tailChunk = readAsciiWindow(channel, (size - windowSize).coerceAtLeast(0L), windowSize)
                val headChunk = if (size > windowSize) {
                    readAsciiWindow(channel, 0L, minOf(SCAN_WINDOW_BYTES.toLong(), size).toInt())
                } else {
                    ""
                }
                val combined = "$tailChunk\n$headChunk"
                rawTitle = extractPdfField(combined, "Title")
                rawAuthor = extractPdfField(combined, "Author")
            }
        }

        val cleanTitle = rawTitle
            ?.trim()
            ?.takeIf { candidate ->
                candidate.length in 2..180 &&
                    !JUNK_PDF_TITLE_REGEX.matches(candidate)
            }

        val cleanAuthor = rawAuthor
            ?.trim()
            ?.takeIf { it.length in 2..120 }

        return ParsedMetadata(
            title = cleanTitle.orEmpty(),
            author = cleanAuthor,
            pageCount = pageCount,
        )
    }

    private fun readAsciiWindow(
        channel: java.nio.channels.FileChannel,
        offset: Long,
        length: Int,
    ): String {
        val buffer = ByteBuffer.allocate(length)
        channel.position(offset)
        while (buffer.hasRemaining()) {
            val read = channel.read(buffer)
            if (read <= 0) break
        }
        buffer.flip()
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        return String(bytes, StandardCharsets.ISO_8859_1)
    }

    private fun extractPdfField(content: String, fieldName: String): String? {
        val literalRegex = Regex("""/$fieldName\s*\(([^()\\]*(?:\\.[^()\\]*)*)\)""")
        val literalMatch = literalRegex.find(content)?.groupValues?.getOrNull(1)
        if (!literalMatch.isNullOrBlank()) {
            return unescapePdfLiteral(literalMatch)
        }

        val hexRegex = Regex("""/$fieldName\s*<([0-9A-Fa-f\s]+)>""")
        val hexMatch = hexRegex.find(content)?.groupValues?.getOrNull(1)
        if (!hexMatch.isNullOrBlank()) {
            return decodePdfHexString(hexMatch)
        }
        return null
    }

    private fun unescapePdfLiteral(raw: String): String {
        val bytes = raw
            .replace("\\(", "(")
            .replace("\\)", ")")
            .replace("\\\\", "\\")
            .toByteArray(StandardCharsets.ISO_8859_1)

        return if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        } else {
            String(bytes, StandardCharsets.UTF_8).replace("\u0000", "")
        }
    }

    private fun decodePdfHexString(hex: String): String? {
        val clean = hex.filterNot { it.isWhitespace() }
        if (clean.length < 2 || clean.length % 2 != 0) return null
        val bytes = ByteArray(clean.length / 2) { idx ->
            clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
        return if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        } else {
            String(bytes, StandardCharsets.UTF_8)
        }.trim()
    }

    companion object {
        private const val SCAN_WINDOW_BYTES = 64 * 1024
        private val JUNK_PDF_TITLE_REGEX = Regex(
            """^(?:untitled|senza\s+titolo|microsoft\s+word.*|.*\.indd|.*\.docx?|.*\.pdf)$""",
            RegexOption.IGNORE_CASE,
        )
    }
}
