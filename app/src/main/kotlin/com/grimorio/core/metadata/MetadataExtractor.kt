package com.grimorio.core.metadata

import android.os.ParcelFileDescriptor
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.ParsedMetadata
import com.grimorio.core.storage.saf.PfdSeekableByteChannel
import com.grimorio.engine.comic.LibArchiveSafReader
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer

/**
 * Unified facade that combines archive/document embedded metadata (`ComicInfo.xml`, `.opf`,
 * MOBI/AZW3 `EXTH`, PDF `/Info`) with [SmartFilenameParser] fallbacks and folder-context category detection.
 */
class MetadataExtractor(
    private val smartFilenameParser: SmartFilenameParser,
    private val comicInfoXmlParser: ComicInfoXmlParser,
    private val pdfMetadataExtractor: PdfMetadataExtractor,
    private val epubOpfParser: EpubOpfParser = EpubOpfParser(),
    private val mobiAzw3Parser: MobiAzw3Parser = MobiAzw3Parser(),
) {

    fun extract(
        pfd: ParcelFileDescriptor,
        fileName: String,
        folderPath: String,
        format: BookFormat,
    ): ParsedMetadata {
        val filenameFallback = smartFilenameParser.parse(
            fileName = fileName,
            folderPath = folderPath,
            format = format,
        )

        val embedded: ParsedMetadata? = runCatching {
            when (format) {
                BookFormat.CBZ, BookFormat.ZIP -> {
                    val channel = PfdSeekableByteChannel(pfd, closePfdOnClose = false)
                    comicInfoXmlParser.parseFromChannel(channel)
                }
                BookFormat.CBR, BookFormat.CB7 -> {
                    val channel = PfdSeekableByteChannel(pfd, closePfdOnClose = false)
                    if (hasZipSignature(channel)) {
                        comicInfoXmlParser.parseFromChannel(channel)
                    } else {
                        val xmlBytes = LibArchiveSafReader.extractFirstMatchingEntry(pfd) { path ->
                            path.substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true)
                        }
                        xmlBytes?.let { comicInfoXmlParser.parseXmlStream(ByteArrayInputStream(it)) }
                    }
                }
                BookFormat.PDF -> {
                    ParcelFileDescriptor.dup(pfd.fileDescriptor).use { dupPfd ->
                        pdfMetadataExtractor.extract(dupPfd)
                    }
                }
                BookFormat.EPUB -> {
                    val channel = PfdSeekableByteChannel(pfd, closePfdOnClose = false)
                    epubOpfParser.parseFromChannel(channel)
                }
                BookFormat.MOBI, BookFormat.AZW3 -> {
                    val channel = PfdSeekableByteChannel(pfd, closePfdOnClose = false)
                    mobiAzw3Parser.parseMetadata(channel)
                }
            }
        }.getOrNull()

        return ParsedMetadata(
            title = embedded?.title?.takeIf { it.isNotBlank() } ?: filenameFallback.title,
            author = embedded?.author?.takeIf { it.isNotBlank() } ?: filenameFallback.author,
            seriesName = embedded?.seriesName?.takeIf { it.isNotBlank() } ?: filenameFallback.seriesName,
            volumeNumber = embedded?.volumeNumber ?: filenameFallback.volumeNumber,
            suggestedCategory = embedded?.suggestedCategory
                ?: filenameFallback.suggestedCategory
                ?: smartFilenameParser.inferCategory(fileName, folderPath, format),
            pageCount = embedded?.pageCount,
        )
    }

    private fun hasZipSignature(channel: PfdSeekableByteChannel): Boolean {
        val buf = ByteBuffer.allocate(4)
        channel.position(0L)
        if (channel.read(buf) < 4) return false
        return buf.get(0) == 0x50.toByte() && buf.get(1) == 0x4B.toByte()
    }
}
