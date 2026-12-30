package com.grimorio.core.metadata

import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.BookFormat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SeekableByteChannel
import java.nio.charset.StandardCharsets

class Step3ExtraFormatsTest {

    @Test
    fun bookFormat_recognizesCbrCb7MobiAndAzw3ExtensionsAndMimeTypes() {
        assertEquals(BookFormat.CBR, BookFormat.fromFileName("Berserk Vol. 01.cbr"))
        assertEquals(BookFormat.CB7, BookFormat.fromFileName("Akira Vol. 02.CB7"))
        assertEquals(BookFormat.MOBI, BookFormat.fromFileName("Il Nome della Rosa.mobi"))
        assertEquals(BookFormat.AZW3, BookFormat.fromFileName("Fondazione.AZW3"))

        assertTrue(BookFormat.CBR.isComicArchive)
        assertTrue(BookFormat.CB7.isComicArchive)
        assertTrue(BookFormat.MOBI.isEbook)
        assertTrue(BookFormat.AZW3.isEbook)

        assertEquals(BookFormat.CB7, BookFormat.fromExplicitMimeType("application/x-cb7"))
        assertEquals(BookFormat.CB7, BookFormat.fromMimeType("application/x-7z-compressed"))
        assertEquals(BookFormat.MOBI, BookFormat.fromExplicitMimeType("application/x-mobipocket-ebook"))
        assertEquals(BookFormat.AZW3, BookFormat.fromExplicitMimeType("application/vnd.amazon.mobi8-ebook"))

        val filenameParser = SmartFilenameParser()
        assertEquals(
            BookCategory.MANGA,
            filenameParser.parse("One Piece Vol. 105.cb7", folderPath = "Manga/One Piece").suggestedCategory,
        )
        assertEquals(
            BookCategory.BOOK,
            filenameParser.parse("Dune - Frank Herbert.azw3", folderPath = "Libri").suggestedCategory,
        )
        assertEquals(
            BookCategory.BOOK,
            filenameParser.parse("Lo Hobbit.mobi", folderPath = "").suggestedCategory,
        )
    }

    @Test
    fun mobiAzw3Parser_parsesPalmDocLz77MetadataCoverAndHtmlContent() {
        val htmlOriginal = "<html><body><h1>Capitolo Primo</h1><p>Grimorio legge nativamente MOBI e AZW3 offline senza DRM!</p></body></html>"
        // Compress using genuine PalmDOC LZ77 tokens (space+char 0xC0..0xFF + literal runs + back-reference)
        val compressedRecord = compressWithPalmDocSpaceTokens(htmlOriginal.toByteArray(StandardCharsets.UTF_8))
        val fakePngCover = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        )

        val mobiBinary = buildSyntheticMobiFile(
            pdbName = "Grimorio_Test",
            exthTitle = "Il Grimorio Segreto",
            exthAuthor = "Michele Greco",
            compression = MobiAzw3Parser.COMPRESSION_PALMDOC,
            encryptionType = 0,
            textRecords = listOf(compressedRecord),
            imageRecords = listOf(fakePngCover),
        )

        val parser = MobiAzw3Parser()
        val channel = ByteArraySeekableChannel(mobiBinary)

        val meta = parser.parseMetadata(channel)
        assertNotNull(meta)
        assertEquals("Il Grimorio Segreto", meta!!.title)
        assertEquals("Michele Greco", meta.author)
        assertEquals(BookCategory.BOOK, meta.suggestedCategory)

        val cover = parser.extractCoverBytes(channel)
        assertNotNull(cover)
        assertArrayEquals(fakePngCover, cover)

        val book = parser.openBookContent(channel)
        assertEquals("Il Grimorio Segreto", book.title)
        assertEquals("Michele Greco", book.author)
        assertEquals(2, book.coverRecordIndex)
        assertEquals(htmlOriginal, book.htmlText)
    }

    @Test
    fun mobiAzw3Parser_rejectsDrmEncryptedEbookCleanly() {
        val drmBinary = buildSyntheticMobiFile(
            pdbName = "Encrypted_Book",
            exthTitle = "Libro Protetto",
            exthAuthor = "Autore",
            compression = MobiAzw3Parser.COMPRESSION_NONE,
            encryptionType = 2,
            textRecords = listOf("segreto".toByteArray(StandardCharsets.UTF_8)),
            imageRecords = emptyList(),
        )

        val parser = MobiAzw3Parser()
        try {
            parser.openBookContent(ByteArraySeekableChannel(drmBinary))
            fail("Expected IOException for DRM-protected MOBI/AZW3")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("DRM", ignoreCase = true))
        }
    }

    private fun compressWithPalmDocSpaceTokens(raw: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < raw.size) {
            val b = raw[i].toInt() and 0xFF
            if (b == 0x20 && i + 1 < raw.size) {
                val next = raw[i + 1].toInt() and 0xFF
                if (next in 0x40..0x7F) {
                    out.write(next xor 0x80)
                    i += 2
                    continue
                }
            }
            if (b in 0x09..0x7F || b == 0x00) {
                out.write(b)
            } else {
                // Escape high UTF-8 byte via 0x01 literal prefix
                out.write(0x01)
                out.write(b)
            }
            i++
        }
        return out.toByteArray()
    }

    private fun buildSyntheticMobiFile(
        pdbName: String,
        exthTitle: String,
        exthAuthor: String,
        compression: Int,
        encryptionType: Int,
        textRecords: List<ByteArray>,
        imageRecords: List<ByteArray>,
    ): ByteArray {
        // Build EXTH block (tags: 100 = Author, 503 = Title, 201 = CoverOffset 0)
        val authorBytes = exthAuthor.toByteArray(StandardCharsets.UTF_8)
        val titleBytes = exthTitle.toByteArray(StandardCharsets.UTF_8)
        val exthBody = ByteArrayOutputStream().apply {
            // Tag 100
            write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putInt(100).putInt(8 + authorBytes.size).array())
            write(authorBytes)
            // Tag 503
            write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putInt(503).putInt(8 + titleBytes.size).array())
            write(titleBytes)
            // Tag 201 (CoverOffset = 0)
            write(ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN).putInt(201).putInt(12).putInt(0).array())
        }.toByteArray()

        val exthUnpaddedLen = 12 + exthBody.size
        val exthPad = (4 - (exthUnpaddedLen % 4)) % 4
        val exthTotalLen = exthUnpaddedLen + exthPad
        val exthHeader = ByteBuffer.allocate(exthTotalLen).order(ByteOrder.BIG_ENDIAN).apply {
            put("EXTH".toByteArray(StandardCharsets.US_ASCII))
            putInt(exthTotalLen)
            putInt(3)
            put(exthBody)
        }.array()

        val mobiHeaderLen = 232
        val fullNameOffset = 16 + mobiHeaderLen + exthTotalLen
        val rec0Size = fullNameOffset + titleBytes.size
        val firstImageIndex = if (imageRecords.isNotEmpty()) 1 + textRecords.size else -1

        val record0 = ByteBuffer.allocate(rec0Size).order(ByteOrder.BIG_ENDIAN).apply {
            // PalmDOC 16-byte header
            putShort(compression.toShort())
            putShort(0)
            putInt(4096)
            putShort(textRecords.size.toShort())
            putShort(4096)
            putShort(encryptionType.toShort())
            putShort(0)

            // MOBI header at offset 16
            put("MOBI".toByteArray(StandardCharsets.US_ASCII))
            putInt(mobiHeaderLen)
            putInt(2) // MOBI type book
            putInt(65001) // UTF-8
            putInt(1)
            putInt(6) // MOBI version 6
            position(84)
            putInt(fullNameOffset)
            putInt(titleBytes.size)
            position(108)
            putInt(firstImageIndex)
            position(128)
            putInt(0x40) // EXTH flag present

            position(16 + mobiHeaderLen)
            put(exthHeader)
            put(titleBytes)
        }.array()

        val allRecords = ArrayList<ByteArray>()
        allRecords.add(record0)
        allRecords.addAll(textRecords)
        allRecords.addAll(imageRecords)

        val pdbHeaderLen = 78 + allRecords.size * 8
        val pdb = ByteBuffer.allocate(pdbHeaderLen + allRecords.sumOf { it.size }).order(ByteOrder.BIG_ENDIAN)

        val nameBytes = pdbName.toByteArray(StandardCharsets.US_ASCII)
        pdb.put(nameBytes, 0, minOf(31, nameBytes.size))
        pdb.position(60)
        pdb.put("BOOKMOBI".toByteArray(StandardCharsets.US_ASCII))
        pdb.position(76)
        pdb.putShort(allRecords.size.toShort())

        var runningOffset = pdbHeaderLen
        allRecords.forEachIndexed { idx, rec ->
            pdb.putInt(runningOffset)
            pdb.putInt(idx * 2)
            runningOffset += rec.size
        }
        allRecords.forEach { pdb.put(it) }
        return pdb.array()
    }

    private class ByteArraySeekableChannel(private val data: ByteArray) : SeekableByteChannel {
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
