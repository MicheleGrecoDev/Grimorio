package com.grimorio.core.metadata

import android.os.ParcelFileDescriptor
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.ParsedMetadata
import java.io.FileInputStream

/**
 * Unified facade that combines archive/document embedded metadata (`ComicInfo.xml` or PDF `/Info`)
 * with [SmartFilenameParser] fallbacks and folder-context category detection.
 */
class MetadataExtractor(
    private val smartFilenameParser: SmartFilenameParser,
    private val comicInfoXmlParser: ComicInfoXmlParser,
    private val pdfMetadataExtractor: PdfMetadataExtractor,
    private val epubOpfParser: EpubOpfParser = EpubOpfParser(),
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

        val embedded: ParsedMetadata? = when (format) {
            BookFormat.CBZ, BookFormat.ZIP -> {
                val channel = FileInputStream(pfd.fileDescriptor).channel
                comicInfoXmlParser.parseFromChannel(channel)
            }
            BookFormat.PDF -> {
                // Dup the descriptor because PdfRenderer closes the ParcelFileDescriptor passed to it!
                ParcelFileDescriptor.dup(pfd.fileDescriptor).use { dupPfd ->
                    pdfMetadataExtractor.extract(dupPfd)
                }
            }
            BookFormat.EPUB -> {
                val channel = FileInputStream(pfd.fileDescriptor).channel
                epubOpfParser.parseFromChannel(channel)
            }
        }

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
}
