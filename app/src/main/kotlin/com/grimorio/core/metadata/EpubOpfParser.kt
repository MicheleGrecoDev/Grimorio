package com.grimorio.core.metadata

import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.ParsedMetadata
import com.grimorio.core.model.util.asNonClosingChannel
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.nio.channels.SeekableByteChannel
import java.nio.charset.StandardCharsets
import javax.xml.parsers.DocumentBuilderFactory

data class EpubManifestItem(
    val id: String,
    val href: String,
    val resolvedZipPath: String,
    val mediaType: String,
    val properties: Set<String>,
)

data class EpubPackageStructure(
    val opfZipPath: String,
    val opfBaseDir: String,
    val metadata: ParsedMetadata,
    val coverZipPath: String?,
    val manifestById: Map<String, EpubManifestItem>,
    val spineItems: List<EpubManifestItem>,
)

/**
 * 100% offline random-access EPUB 2 / EPUB 3 package (`.opf`) parser over [SeekableByteChannel].
 * Extracts Dublin Core metadata, Calibre/EPUB3 series tags, embedded cover path, and reading spine
 * without copying the `.epub` archive to temporary storage.
 */
class EpubOpfParser {

    fun parseFromChannel(channel: SeekableByteChannel): ParsedMetadata? {
        channel.position(0L)
        ZipFile.Builder()
            .setSeekableByteChannel(channel.asNonClosingChannel())
            .setUseUnicodeExtraFields(true)
            .setIgnoreLocalFileHeader(true)
            .get()
            .use { zipFile ->
                return parsePackageStructure(zipFile)?.metadata
            }
    }

    fun extractCoverBytes(channel: SeekableByteChannel): ByteArray? {
        channel.position(0L)
        ZipFile.Builder()
            .setSeekableByteChannel(channel.asNonClosingChannel())
            .setUseUnicodeExtraFields(true)
            .setIgnoreLocalFileHeader(true)
            .get()
            .use { zipFile ->
                val pkg = parsePackageStructure(zipFile) ?: return null
                val coverPath = pkg.coverZipPath ?: return null
                val entry = findZipEntryCaseInsensitive(zipFile, coverPath) ?: return null
                return zipFile.getInputStream(entry).use { it.readBytes() }
            }
    }

    fun parsePackageStructure(zipFile: ZipFile): EpubPackageStructure? {
        val opfEntry = locateOpfEntry(zipFile) ?: return null
        val opfBytes = zipFile.getInputStream(opfEntry).use { it.readBytes() }
        val opfPath = normalizeZipPath(opfEntry.name)
        return parseOpfBytes(opfBytes = opfBytes, opfZipPath = opfPath, zipFile = zipFile)
    }

    internal fun parseOpfBytes(
        opfBytes: ByteArray,
        opfZipPath: String,
        zipFile: ZipFile? = null,
    ): EpubPackageStructure? {
        val doc = parseXmlSecurely(opfBytes) ?: return null
        val opfBaseDir = opfZipPath.substringBeforeLast('/', missingDelimiterValue = "")

        val root = doc.documentElement ?: return null
        val packageDir = root.getAttribute("dir").lowercase()

        var title: String? = null
        val creators = ArrayList<String>()
        val subjects = ArrayList<String>()
        var seriesName: String? = null
        var seriesIndex: Float? = null
        var epub2CoverMetaId: String? = null
        var pageProgressionRtl = packageDir == "rtl"

        val collectionsById = HashMap<String, String>()
        val groupPositionsByRefines = HashMap<String, Float>()

        val metadataElements = findElementsByLocalName(root, "metadata")
        val metadataRoot = metadataElements.firstOrNull() ?: root

        val childNodes = metadataRoot.childNodes
        for (i in 0 until childNodes.length) {
            val node = childNodes.item(i) as? Element ?: continue
            val local = localTagName(node)
            val text = node.textContent?.trim().orEmpty()

            when (local) {
                "title" -> if (title.isNullOrBlank() && text.isNotBlank()) title = text
                "creator" -> if (text.isNotBlank()) creators.add(text)
                "subject" -> if (text.isNotBlank()) subjects.add(text)
                "meta" -> {
                    val metaName = node.getAttribute("name").trim()
                    val metaContent = node.getAttribute("content").trim()
                    val property = node.getAttribute("property").trim()
                    val idAttr = node.getAttribute("id").trim()
                    val refines = node.getAttribute("refines").trim().removePrefix("#")

                    when {
                        metaName.equals("cover", ignoreCase = true) && metaContent.isNotBlank() ->
                            epub2CoverMetaId = metaContent
                        metaName.equals("calibre:series", ignoreCase = true) && metaContent.isNotBlank() ->
                            seriesName = metaContent
                        metaName.equals("calibre:series_index", ignoreCase = true) && metaContent.isNotBlank() ->
                            seriesIndex = metaContent.replace(',', '.').toFloatOrNull()
                        property.equals("belongs-to-collection", ignoreCase = true) && text.isNotBlank() -> {
                            if (seriesName.isNullOrBlank()) seriesName = text
                            if (idAttr.isNotBlank()) collectionsById[idAttr] = text
                        }
                        property.equals("group-position", ignoreCase = true) && text.isNotBlank() -> {
                            val parsed = text.replace(',', '.').toFloatOrNull()
                            if (parsed != null) {
                                if (seriesIndex == null) seriesIndex = parsed
                                if (refines.isNotBlank()) groupPositionsByRefines[refines] = parsed
                            }
                        }
                    }
                }
            }
        }

        if (collectionsById.isNotEmpty() && seriesIndex == null) {
            for ((colId, colName) in collectionsById) {
                val pos = groupPositionsByRefines[colId]
                if (pos != null) {
                    seriesName = colName
                    seriesIndex = pos
                    break
                }
            }
        }

        // Parse <manifest>
        val manifestById = LinkedHashMap<String, EpubManifestItem>()
        val manifestRoot = findElementsByLocalName(root, "manifest").firstOrNull()
        if (manifestRoot != null) {
            val items = findElementsByLocalName(manifestRoot, "item")
            for (el in items) {
                val id = el.getAttribute("id").trim()
                val rawHref = el.getAttribute("href").trim()
                if (id.isBlank() || rawHref.isBlank()) continue
                val mediaType = el.getAttribute("media-type").trim().lowercase()
                val props = el.getAttribute("properties")
                    .split(Regex("""\s+"""))
                    .mapNotNull { p -> p.trim().lowercase().takeIf { it.isNotEmpty() } }
                    .toSet()

                val cleanHref = decodeHref(rawHref.substringBefore('#').substringBefore('?'))
                val resolvedPath = resolveRelativeZipPath(opfBaseDir, cleanHref)
                manifestById[id] = EpubManifestItem(
                    id = id,
                    href = cleanHref,
                    resolvedZipPath = resolvedPath,
                    mediaType = mediaType,
                    properties = props,
                )
            }
        }

        // Parse <spine page-progression-direction="...">
        val spineItems = ArrayList<EpubManifestItem>()
        val spineRoot = findElementsByLocalName(root, "spine").firstOrNull()
        if (spineRoot != null) {
            if (spineRoot.getAttribute("page-progression-direction").equals("rtl", ignoreCase = true)) {
                pageProgressionRtl = true
            }
            val itemRefs = findElementsByLocalName(spineRoot, "itemref")
            for (ref in itemRefs) {
                if (ref.getAttribute("linear").equals("no", ignoreCase = true)) continue
                val idref = ref.getAttribute("idref").trim()
                val item = manifestById[idref] ?: continue
                spineItems.add(item)
            }
        }

        // Resolve cover image path (EPUB 3 properties="cover-image" -> EPUB 2 meta cover -> heuristic)
        val coverManifestItem = manifestById.values.firstOrNull {
            "cover-image" in it.properties && it.mediaType.startsWith("image/")
        } ?: epub2CoverMetaId?.let { id ->
            manifestById[id]?.takeIf { it.mediaType.startsWith("image/") }
                ?: manifestById.values.firstOrNull {
                    it.href.equals(id, ignoreCase = true) && it.mediaType.startsWith("image/")
                }
        } ?: manifestById.values.firstOrNull { item ->
            item.mediaType.startsWith("image/") &&
                (item.id.contains("cover", ignoreCase = true) ||
                    item.href.substringAfterLast('/').contains("cover", ignoreCase = true))
        }

        val resolvedCoverPath = coverManifestItem?.resolvedZipPath
            ?: zipFile?.let { findFallbackCoverEntryInZip(it) }

        val subjectJoined = subjects.joinToString(" ").lowercase()
        val suggestedCategory = when {
            pageProgressionRtl || subjectJoined.contains("manga") -> BookCategory.MANGA
            subjectJoined.contains("comic") || subjectJoined.contains("graphic novel") -> BookCategory.COMIC
            else -> BookCategory.BOOK
        }

        val parsedMetadata = ParsedMetadata(
            title = title.orEmpty(),
            author = creators.distinct().joinToString(", ").takeIf { it.isNotBlank() },
            seriesName = seriesName?.takeIf { it.isNotBlank() },
            volumeNumber = seriesIndex,
            suggestedCategory = suggestedCategory,
            pageCount = spineItems.size.takeIf { it > 0 },
        )

        return EpubPackageStructure(
            opfZipPath = opfZipPath,
            opfBaseDir = opfBaseDir,
            metadata = parsedMetadata,
            coverZipPath = resolvedCoverPath,
            manifestById = manifestById,
            spineItems = spineItems,
        )
    }

    private fun locateOpfEntry(zipFile: ZipFile): ZipArchiveEntry? {
        val containerEntry = findZipEntryCaseInsensitive(zipFile, "META-INF/container.xml")
        if (containerEntry != null) {
            val containerBytes = runCatching {
                zipFile.getInputStream(containerEntry).use { it.readBytes() }
            }.getOrNull()
            if (containerBytes != null) {
                val containerDoc = parseXmlSecurely(containerBytes)
                if (containerDoc != null) {
                    val rootfiles = findElementsByLocalName(containerDoc.documentElement, "rootfile")
                    val fullPath = rootfiles.firstOrNull()
                        ?.getAttribute("full-path")
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                    if (fullPath != null) {
                        findZipEntryCaseInsensitive(zipFile, decodeHref(fullPath))?.let { return it }
                    }
                }
            }
        }

        val entries = zipFile.entries
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (!entry.isDirectory && entry.name.endsWith(".opf", ignoreCase = true)) {
                return entry
            }
        }
        return null
    }

    private fun findFallbackCoverEntryInZip(zipFile: ZipFile): String? {
        val entries = zipFile.entries
        var firstImage: String? = null
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory) continue
            val lower = entry.name.lowercase()
            val isImg = lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".png") || lower.endsWith(".webp")
            if (!isImg) continue
            if (firstImage == null) firstImage = normalizeZipPath(entry.name)
            if (lower.substringAfterLast('/').contains("cover")) {
                return normalizeZipPath(entry.name)
            }
        }
        return firstImage
    }

    companion object {
        fun findZipEntryCaseInsensitive(zipFile: ZipFile, targetPath: String): ZipArchiveEntry? {
            val normalizedTarget = normalizeZipPath(targetPath)
            zipFile.getEntry(normalizedTarget)?.let { return it }
            val entries = zipFile.entries
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.isDirectory &&
                    normalizeZipPath(entry.name).equals(normalizedTarget, ignoreCase = true)
                ) {
                    return entry
                }
            }
            return null
        }

        fun resolveRelativeZipPath(baseDir: String, relativeHref: String): String {
            val combined = if (baseDir.isBlank() || relativeHref.startsWith("/")) {
                relativeHref.trimStart('/')
            } else {
                "$baseDir/$relativeHref"
            }
            return normalizeZipPath(combined)
        }

        fun normalizeZipPath(rawPath: String): String {
            val segments = ArrayDeque<String>()
            for (part in rawPath.replace('\\', '/').split('/')) {
                when {
                    part.isEmpty() || part == "." -> Unit
                    part == ".." -> if (segments.isNotEmpty()) segments.removeLast()
                    else -> segments.addLast(part)
                }
            }
            return segments.joinToString("/")
        }

        fun decodeHref(raw: String): String = runCatching {
            URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrDefault(raw)

        internal fun parseXmlSecurely(bytes: ByteArray): Document? = runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isValidating = false
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            }
            val builder = factory.newDocumentBuilder()
            builder.setEntityResolver { _, _ -> org.xml.sax.InputSource(ByteArrayInputStream(ByteArray(0))) }
            builder.parse(ByteArrayInputStream(bytes))
        }.getOrNull()

        private fun localTagName(element: Element): String =
            (element.localName ?: element.tagName.substringAfterLast(':')).lowercase()

        private fun findElementsByLocalName(root: Element?, targetLocalName: String): List<Element> {
            if (root == null) return emptyList()
            val matches = ArrayList<Element>()
            val all = root.getElementsByTagName("*")
            for (i in 0 until all.length) {
                val el = all.item(i) as? Element ?: continue
                if (localTagName(el) == targetLocalName) {
                    matches.add(el)
                }
            }
            return matches
        }
    }
}
