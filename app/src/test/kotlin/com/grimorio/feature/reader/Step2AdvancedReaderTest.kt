package com.grimorio.feature.reader

import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.util.NextVolumeResolver
import com.grimorio.engine.pdf.PdfOfflineTextExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.charset.StandardCharsets
import java.util.zip.Deflater

class Step2AdvancedReaderTest {

    private fun testItem(
        id: Long,
        fileName: String,
        category: BookCategory,
        folderPath: String = "Grimorio/Test",
        title: String = fileName.substringBeforeLast('.'),
    ): LibraryItem = LibraryItem(
        id = id,
        uri = "content://test/$id",
        partialHash = "hash_$id",
        fileName = fileName,
        fileSize = 1024L,
        lastModified = 0L,
        format = BookFormat.fromFileName(fileName) ?: BookFormat.CBZ,
        folderPath = folderPath,
        title = title,
        author = null,
        seriesName = null,
        volumeNumber = null,
        category = category,
        coverCachePath = null,
        isUserEdited = false,
        hasError = false,
        progress = null,
    )

    @Test
    fun doublePageSpreadLayout_offsetCoverTrue_keepsFirstPageSingleAndAlignsSpreads() {
        val spreads = DoublePageSpreadLayout.buildSpreads(
            totalPages = 6,
            offsetCoverPage = true,
        )
        assertEquals(
            listOf(listOf(0), listOf(1, 2), listOf(3, 4), listOf(5)),
            spreads.map { it.pages },
        )
        assertEquals(0, DoublePageSpreadLayout.spreadIndexForPage(spreads, 0))
        assertEquals(1, DoublePageSpreadLayout.spreadIndexForPage(spreads, 1))
        assertEquals(1, DoublePageSpreadLayout.spreadIndexForPage(spreads, 2))
        assertEquals(2, DoublePageSpreadLayout.spreadIndexForPage(spreads, 4))
        assertEquals(3, DoublePageSpreadLayout.spreadIndexForPage(spreads, 5))
    }

    @Test
    fun doublePageSpreadLayout_offsetCoverFalse_pairsFromCover() {
        val spreads = DoublePageSpreadLayout.buildSpreads(
            totalPages = 5,
            offsetCoverPage = false,
        )
        assertEquals(
            listOf(listOf(0, 1), listOf(2, 3), listOf(4)),
            spreads.map { it.pages },
        )
    }

    @Test
    fun nextVolumeResolver_mangaAlwaysUsesNaturalSortInSameFolder() {
        val ch1 = testItem(1, "Berserk Ch. 1.cbz", BookCategory.MANGA)
        val ch2 = testItem(2, "Berserk Ch. 2.cbz", BookCategory.MANGA)
        val ch10 = testItem(3, "Berserk Ch. 10.cbz", BookCategory.MANGA)
        val bonus = testItem(4, "Berserk Extra Gaiden.cbz", BookCategory.MANGA)

        // Even out-of-order DB list resolves via NaturalSortComparator (Ch. 2 -> Ch. 10, not Ch. 1 -> Ch. 10)
        val siblings = listOf(ch10, bonus, ch1, ch2)
        assertEquals(ch2, NextVolumeResolver.resolveNextVolume(ch1, siblings))
        assertEquals(ch10, NextVolumeResolver.resolveNextVolume(ch2, siblings))
        assertEquals(bonus, NextVolumeResolver.resolveNextVolume(ch10, siblings))
        assertNull(NextVolumeResolver.resolveNextVolume(bonus, siblings))
    }

    @Test
    fun nextVolumeResolver_comicsAndBooksRequireSameBaseTitleAndClearNumericSequence() {
        // Valid Vol. 01 -> Vol. 02
        val bat1 = testItem(1, "Batman Vol. 01.cbz", BookCategory.COMIC)
        val bat2 = testItem(2, "Batman Vol. 02.cbz", BookCategory.COMIC)
        assertEquals(bat2, NextVolumeResolver.resolveNextVolume(bat1, listOf(bat2, bat1)))

        // Valid #1 -> #2 with parenthetical metadata
        val w1 = testItem(10, "Watchmen #1 (of 12) (1986).cbz", BookCategory.COMIC)
        val w2 = testItem(11, "Watchmen #2 (of 12) (1986).cbz", BookCategory.COMIC)
        assertEquals(w2, NextVolumeResolver.resolveNextVolume(w1, listOf(w1, w2)))

        // Valid Books with volume subtitles ("Titolo Vol. 01 - Sub A" -> "Titolo Vol. 02 - Sub B")
        val book1 = testItem(20, "Cronache Vol. 01 - L'Alba.epub", BookCategory.BOOK)
        val book2 = testItem(21, "Cronache Vol. 02 - Il Tramonto.epub", BookCategory.BOOK)
        assertEquals(book2, NextVolumeResolver.resolveNextVolume(book1, listOf(book1, book2)))

        // Independent unnumbered books/comics -> MUST return null
        val dune = testItem(30, "Dune.epub", BookCategory.BOOK)
        val duneMessiah = testItem(31, "Dune Messiah.epub", BookCategory.BOOK)
        assertNull(NextVolumeResolver.resolveNextVolume(dune, listOf(dune, duneMessiah)))

        // Title starting with a year ("1984.epub") + unrelated book -> MUST return null
        val orwell = testItem(32, "1984.epub", BookCategory.BOOK)
        val bradbury = testItem(33, "Fahrenheit 451.epub", BookCategory.BOOK)
        assertNull(NextVolumeResolver.resolveNextVolume(orwell, listOf(orwell, bradbury)))

        // Different base titles with sequential numbers -> MUST return null
        val sup2 = testItem(34, "Superman Vol. 02.cbz", BookCategory.COMIC)
        assertNull(NextVolumeResolver.resolveNextVolume(bat1, listOf(bat1, sup2)))

        // Same base title but missing intermediate volumes (Vol. 01 -> Vol. 04) -> MUST return null
        val bat4 = testItem(35, "Batman Vol. 04.cbz", BookCategory.COMIC)
        assertNull(NextVolumeResolver.resolveNextVolume(bat1, listOf(bat1, bat4)))
    }

    @Test
    fun pdfOfflineTextExtractor_decodesFlateContentStreamAndParagraphs() {
        val rawStream = """
            BT
            /F1 14 Tf
            72 740 Td
            (Capitolo Primo) Tj
            0 -28 Td
            [(Grimorio ) -220 (legge ) -200 (PDF ) -200 (offline.)] TJ
            ET
        """.trimIndent().toByteArray(StandardCharsets.ISO_8859_1)

        val deflated = deflateZlib(rawStream)
        val pdfHeader = (
            "%PDF-1.4\n" +
                "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n" +
                "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n" +
                "3 0 obj << /Type /Page /Parent 2 0 R /Contents 4 0 R >> endobj\n" +
                "4 0 obj << /Length ${deflated.size} /Filter /FlateDecode >>\nstream\n"
            ).toByteArray(StandardCharsets.ISO_8859_1)
        val pdfFooter = "\nendstream\nendobj\n%%EOF".toByteArray(StandardCharsets.ISO_8859_1)

        val fullPdf = ByteArrayOutputStream().apply {
            write(pdfHeader)
            write(deflated)
            write(pdfFooter)
        }.toByteArray()

        val extractor = PdfOfflineTextExtractor(InMemorySeekableChannel(fullPdf))
        val blocks = extractor.extractPageParagraphs(0)
        assertNotNull(blocks)
        assertTrue("Expected extracted paragraphs, got: $blocks", blocks.size >= 2)
        assertEquals("Capitolo Primo", blocks[0])
        assertEquals("Grimorio legge PDF offline.", blocks[1])
    }

    private fun deflateZlib(input: ByteArray): ByteArray {
        val deflater = Deflater()
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(256)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) out.write(buf, 0, n)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private class InMemorySeekableChannel(private val data: ByteArray) : SeekableByteChannel {
        private var pos = 0
        private var open = true

        override fun read(dst: ByteBuffer): Int {
            if (pos >= data.size) return -1
            val n = minOf(dst.remaining(), data.size - pos)
            dst.put(data, pos, n)
            pos += n
            return n
        }

        override fun write(src: ByteBuffer): Int = throw UnsupportedOperationException()
        override fun position(): Long = pos.toLong()
        override fun position(newPosition: Long): SeekableByteChannel {
            pos = newPosition.toInt().coerceIn(0, data.size)
            return this
        }

        override fun size(): Long = data.size.toLong()
        override fun truncate(size: Long): SeekableByteChannel = throw UnsupportedOperationException()
        override fun isOpen(): Boolean = open
        override fun close() {
            open = false
        }
    }
}
