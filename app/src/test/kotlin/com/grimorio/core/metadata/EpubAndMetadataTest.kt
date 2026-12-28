package com.grimorio.core.metadata

import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.util.SafPathFormatter
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class EpubAndMetadataTest {

    private val parser = EpubOpfParser()

    @Test
    fun `parses EPUB3 container, OPF metadata, cover-image property, and spine paths`() {
        val fakeCoverBytes = byteArrayOf(1, 2, 3, 4, 5, 6)
        val epubBytes = buildInMemoryEpub(
            opfPath = "OEBPS/content.opf",
            opfXml = """
                <?xml version="1.0" encoding="utf-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Il Nome della Rosa</dc:title>
                    <dc:creator>Umberto Eco</dc:creator>
                    <meta property="belongs-to-collection" id="c1">Classici</meta>
                    <meta refines="#c1" property="group-position">1</meta>
                  </metadata>
                  <manifest>
                    <item id="cov" href="images/cover%20art.jpg" media-type="image/jpeg" properties="cover-image"/>
                    <item id="ch1" href="text/ch01.xhtml" media-type="application/xhtml+xml"/>
                    <item id="ch2" href="text/ch02.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine>
                    <itemref idref="ch1"/>
                    <itemref idref="ch2"/>
                  </spine>
                </package>
            """.trimIndent(),
            extraEntries = mapOf(
                "OEBPS/images/cover art.jpg" to fakeCoverBytes,
                "OEBPS/text/ch01.xhtml" to "<html><body><h1>Capitolo Primo</h1><p>Testo.</p></body></html>".toByteArray(),
            ),
        )

        val channel = SeekableInMemoryByteChannel(epubBytes)
        val metadata = parser.parseFromChannel(channel)
        assertNotNull(metadata)
        assertEquals("Il Nome della Rosa", metadata!!.title)
        assertEquals("Umberto Eco", metadata.author)
        assertEquals("Classici", metadata.seriesName)
        assertEquals(1f, metadata.volumeNumber)
        assertEquals(BookCategory.BOOK, metadata.suggestedCategory)
        assertEquals(2, metadata.pageCount)

        val extractedCover = parser.extractCoverBytes(channel)
        assertNotNull(extractedCover)
        assertArrayEquals(fakeCoverBytes, extractedCover)
    }

    @Test
    fun `parses EPUB2 meta cover and RTL manga progression`() {
        val epubBytes = buildInMemoryEpub(
            opfPath = "OPS/package.opf",
            opfXml = """
                <?xml version="1.0" encoding="utf-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Berserk Vol. 1</dc:title>
                    <dc:creator>Kentaro Miura</dc:creator>
                    <meta name="calibre:series" content="Berserk"/>
                    <meta name="calibre:series_index" content="1.0"/>
                    <meta name="cover" content="cover-img"/>
                  </metadata>
                  <manifest>
                    <item id="cover-img" href="../cover.png" media-type="image/png"/>
                    <item id="p1" href="page1.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine page-progression-direction="rtl">
                    <itemref idref="p1"/>
                  </spine>
                </package>
            """.trimIndent(),
            extraEntries = mapOf("cover.png" to byteArrayOf(9, 8, 7)),
        )

        val channel = SeekableInMemoryByteChannel(epubBytes)
        val metadata = parser.parseFromChannel(channel)
        assertNotNull(metadata)
        assertEquals("Berserk Vol. 1", metadata!!.title)
        assertEquals("Kentaro Miura", metadata.author)
        assertEquals("Berserk", metadata.seriesName)
        assertEquals(1.0f, metadata.volumeNumber)
        assertEquals(BookCategory.MANGA, metadata.suggestedCategory)
        assertArrayEquals(byteArrayOf(9, 8, 7), parser.extractCoverBytes(channel))
    }

    @Test
    fun `BookFormat recognizes cbz zip pdf epub and cbr extensions case-insensitively`() {
        assertEquals(BookFormat.EPUB, BookFormat.fromFileName("Dune - Frank Herbert.epub"))
        assertEquals(BookFormat.EPUB, BookFormat.fromExtension(".EPUB"))
        assertEquals(BookFormat.CBZ, BookFormat.fromFileName("Berserk Vol 01.CBZ"))
        assertEquals(BookFormat.ZIP, BookFormat.fromFileName("OnePiece_104.Zip"))
        assertEquals(BookFormat.PDF, BookFormat.fromFileName("Manuale.PDF"))
        assertEquals(BookFormat.CBR, BookFormat.fromFileName("Dylan_Dog_01.CBR"))

        assertEquals(BookFormat.PDF, BookFormat.fromExplicitMimeType("application/pdf"))
        assertEquals(BookFormat.EPUB, BookFormat.fromExplicitMimeType("application/epub+zip"))
        assertEquals(BookFormat.CBZ, BookFormat.fromExplicitMimeType("application/vnd.comicbook+zip"))
        assertEquals(BookFormat.CBZ, BookFormat.fromExplicitMimeType("application/x-cbz"))
        assertEquals(BookFormat.CBR, BookFormat.fromExplicitMimeType("application/vnd.comicbook-rar"))
        assertEquals(BookFormat.CBR, BookFormat.fromExplicitMimeType("application/x-cbr"))
        assertEquals(null, BookFormat.fromExplicitMimeType("application/octet-stream"))
        assertEquals(null, BookFormat.fromExplicitMimeType("application/zip"))
        assertEquals(BookFormat.ZIP, BookFormat.fromMimeType("application/zip"))
        assertEquals(BookFormat.CBR, BookFormat.fromMimeType("application/vnd.rar"))
    }

    @Test
    fun `SmartFilenameParser parses square and curly tags without Android ICU regex syntax errors`() {
        val filenameParser = SmartFilenameParser()
        val manga = filenameParser.parse(
            fileName = "[Team] {Scan} Berserk - Vol. 01 (Digital).cbz",
            folderPath = "Manga/Berserk",
            format = BookFormat.CBZ,
        )
        assertEquals("Berserk - Vol. 01", manga.title)
        assertEquals("Berserk", manga.seriesName)
        assertEquals(1f, manga.volumeNumber)
        assertEquals(BookCategory.MANGA, manga.suggestedCategory)

        val pdfBook = filenameParser.parse(
            fileName = "Manuale_Architettura.pdf",
            folderPath = "",
            format = BookFormat.PDF,
        )
        assertEquals("Manuale Architettura", pdfBook.title)
        assertEquals(BookCategory.BOOK, pdfBook.suggestedCategory)

        // Verify all Regex fields in SmartFilenameParser Companion satisfy Android ART's strict ICU rules
        // (no unescaped '}' outside valid '{n,m}' quantifiers)
        val unescapedClosingBrace = Regex("""(?<!\\)\}(?<![{]\d{1,3}(?:,\d{0,3})?\})""")
        for (field in SmartFilenameParser::class.java.declaredFields) {
            field.isAccessible = true
            val value = field.get(null)
            val regexes: List<Regex> = when (value) {
                is Regex -> listOf(value)
                is List<*> -> value.filterIsInstance<Regex>()
                else -> emptyList()
            }
            for (r in regexes) {
                org.junit.Assert.assertFalse(
                    "Android ICU-incompatible unescaped '}' found in pattern: ${r.pattern}",
                    unescapedClosingBrace.containsMatchIn(r.pattern),
                )
            }
        }
    }

    @Test
    fun `LibraryPreferencesRepository normalizes SAF tree URI percent-encoding case`() {
        assertEquals(
            com.grimorio.core.storage.preferences.LibraryPreferencesRepository.normalizeTreeUriKey(
                "content://com.android.externalstorage.documents/tree/primary%3AGrimorio",
            ),
            com.grimorio.core.storage.preferences.LibraryPreferencesRepository.normalizeTreeUriKey(
                "content://com.android.externalstorage.documents/tree/primary%3aGrimorio/",
            ),
        )
    }

    @Test
    fun `SafPathFormatter formats primary and SD tree URIs into readable Italian paths`() {
        assertEquals(
            "Archivio interno / Grimorio",
            SafPathFormatter.toReadableTreePath("content://com.android.externalstorage.documents/tree/primary%3AGrimorio"),
        )
        assertEquals(
            "Scheda SD (1A2B-3C4D) / Manga / Berserk",
            SafPathFormatter.toReadableTreePath("content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AManga%2FBerserk"),
        )
    }

    private fun buildInMemoryEpub(
        opfPath: String,
        opfXml: String,
        extraEntries: Map<String, ByteArray>,
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipArchiveOutputStream(baos).use { zos ->
            fun put(path: String, bytes: ByteArray) {
                zos.putArchiveEntry(ZipArchiveEntry(path))
                zos.write(bytes)
                zos.closeArchiveEntry()
            }
            put(
                "META-INF/container.xml",
                """
                <?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="$opfPath" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
                """.trimIndent().toByteArray(),
            )
            put(opfPath, opfXml.toByteArray())
            extraEntries.forEach { (k, v) -> put(k, v) }
        }
        return baos.toByteArray()
    }
}
