package com.grimorio.core.metadata

import android.util.Xml
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.ParsedMetadata
import com.grimorio.core.model.util.asNonClosingChannel
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.nio.channels.SeekableByteChannel

class ComicInfoXmlParser {

    fun parseFromChannel(channel: SeekableByteChannel): ParsedMetadata? {
        channel.position(0L)
        ZipFile.Builder()
            .setSeekableByteChannel(channel.asNonClosingChannel())
            .setUseUnicodeExtraFields(true)
            .setIgnoreLocalFileHeader(true)
            .get()
            .use { zipFile ->
                val entries = zipFile.entries
                var comicInfoEntry: ZipArchiveEntry? = null
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (!entry.isDirectory &&
                        entry.name.substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true)
                    ) {
                        comicInfoEntry = entry
                        break
                    }
                }
                val targetEntry = comicInfoEntry ?: return null
                zipFile.getInputStream(targetEntry).use { stream ->
                    return parseXmlStream(stream)
                }
            }
    }

    fun parseXmlStream(inputStream: InputStream): ParsedMetadata? {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(inputStream, null)

        var title: String? = null
        var series: String? = null
        var number: String? = null
        var volume: String? = null
        var writer: String? = null
        var penciller: String? = null
        var mangaFlag: String? = null
        var pageCount: Int? = null

        var currentTag: String? = null
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> currentTag = parser.name
                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (text.isNotEmpty() && currentTag != null) {
                        when (currentTag.lowercase()) {
                            "title" -> title = text
                            "series" -> series = text
                            "number" -> number = text
                            "volume" -> volume = text
                            "writer" -> writer = text
                            "penciller" -> penciller = text
                            "manga" -> mangaFlag = text
                            "pagecount" -> pageCount = text.toIntOrNull()
                        }
                    }
                }
                XmlPullParser.END_TAG -> currentTag = null
            }
            eventType = parser.next()
        }

        if (title == null && series == null && writer == null && penciller == null && mangaFlag == null) {
            return null
        }

        val resolvedNumber = number?.replace(',', '.')?.toFloatOrNull()
            ?: volume?.replace(',', '.')?.toFloatOrNull()?.takeIf { it >= 0f }

        val resolvedTitle = when {
            !title.isNullOrBlank() && !series.isNullOrBlank() && !title.contains(series, ignoreCase = true) ->
                "$series - $title"
            !title.isNullOrBlank() -> title
            !series.isNullOrBlank() && resolvedNumber != null ->
                "$series - Vol. ${formatVolumeNumber(resolvedNumber)}"
            !series.isNullOrBlank() -> series
            else -> ""
        }

        val resolvedAuthor = listOfNotNull(
            writer?.takeIf { it.isNotBlank() },
            penciller?.takeIf { it.isNotBlank() && !it.equals(writer, ignoreCase = true) },
        ).joinToString(", ").takeIf { it.isNotBlank() }

        val suggestedCategory = when (mangaFlag?.lowercase()) {
            "yes", "yesandrighttoleft", "true" -> BookCategory.MANGA
            "no" -> BookCategory.COMIC
            else -> null
        }

        return ParsedMetadata(
            title = resolvedTitle,
            author = resolvedAuthor,
            seriesName = series?.takeIf { it.isNotBlank() },
            volumeNumber = resolvedNumber,
            suggestedCategory = suggestedCategory,
            pageCount = pageCount,
        )
    }

    private fun formatVolumeNumber(number: Float): String {
        val asInt = number.toInt()
        return if (number == asInt.toFloat()) asInt.toString() else number.toString()
    }
}
