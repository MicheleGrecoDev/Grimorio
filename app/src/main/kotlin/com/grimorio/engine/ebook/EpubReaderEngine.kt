package com.grimorio.engine.ebook

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.grimorio.core.metadata.EpubOpfParser
import com.grimorio.core.model.util.asNonClosingChannel
import com.grimorio.core.storage.saf.PfdSeekableByteChannel
import com.grimorio.core.storage.saf.SeekableSafDescriptor
import com.grimorio.engine.api.NormalizedRect
import com.grimorio.engine.api.PageDimensions
import com.grimorio.engine.api.TextCapableReaderEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.zip.ZipFile

/**
 * 100% offline random-access EPUB [TextCapableReaderEngine] operating directly over a read-only SAF
 * [ParcelFileDescriptor] & [java.nio.channels.SeekableByteChannel] without copying the `.epub`
 * archive to temporary disk storage.
 */
class EpubReaderEngine(
    appContext: Context,
    private val opfParser: EpubOpfParser = EpubOpfParser(),
) : TextCapableReaderEngine {

    private val appContext = appContext.applicationContext
    private val renderer = EbookPageRenderer(this.appContext)
    private val engineMutex = Mutex()
    private var safDescriptor: SeekableSafDescriptor? = null
    private var pfdChannel: PfdSeekableByteChannel? = null
    private var zipFile: ZipFile? = null
    private var pages: List<VirtualEbookPage<String>> = emptyList()
    private var bookTitle: String = ""

    private val imageBytesCache = object : LruCache<String, ByteArray>(IMAGE_CACHE_BYTES) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    @Volatile
    private var isClosed: Boolean = false

    override suspend fun open(uri: Uri) = withContext(Dispatchers.IO) {
        engineMutex.withLock {
            closeInternal()
            isClosed = false

            val openedSaf = SeekableSafDescriptor.open(appContext, uri)
            val descriptor = openedSaf.pfd

            try {
                val rawChannel = PfdSeekableByteChannel(descriptor, closePfdOnClose = false)
                val openedZip = runCatching {
                    rawChannel.position(0L)
                    ZipFile.Builder()
                        .setSeekableByteChannel(rawChannel.asNonClosingChannel())
                        .setUseUnicodeExtraFields(true)
                        .setIgnoreLocalFileHeader(true)
                        .get()
                }.getOrElse {
                    rawChannel.position(0L)
                    ZipFile.Builder()
                        .setSeekableByteChannel(rawChannel.asNonClosingChannel())
                        .setUseUnicodeExtraFields(true)
                        .setIgnoreLocalFileHeader(false)
                        .get()
                }

                val pkg = opfParser.parsePackageStructure(openedZip)
                    ?: run {
                        openedZip.close()
                        throw IllegalStateException("Struttura pacchetto EPUB (.opf) non valida")
                    }

                bookTitle = pkg.metadata.title
                val builtPages = buildVirtualPages(openedZip, pkg.coverZipPath, pkg.spineItems.map { it.resolvedZipPath })

                if (builtPages.isEmpty()) {
                    openedZip.close()
                    throw IllegalStateException("Nessun capitolo leggibile trovato nell'EPUB")
                }

                safDescriptor = openedSaf
                pfdChannel = rawChannel
                zipFile = openedZip
                pages = builtPages
            } catch (t: Throwable) {
                runCatching { openedSaf.close() }
                throw t
            }
        }
    }

    override fun getPageCount(): Int = pages.size

    override suspend fun extractPageTextBlocks(pageIndex: Int): List<String> = withContext(Dispatchers.IO) {
        when (val page = pages.getOrNull(pageIndex)) {
            is VirtualEbookPage.TextPage -> page.blocks
                .map { it.text.trim() }
                .filter { it.isNotEmpty() }
            else -> emptyList()
        }
    }

    override suspend fun getPageDimensions(pageIndex: Int): PageDimensions = withContext(Dispatchers.IO) {
        when (val page = pages.getOrNull(pageIndex)) {
            is VirtualEbookPage.ImagePage -> {
                val bytes = readZipBytes(page.imageRef)
                if (bytes != null) renderer.decodeBounds(bytes) else PageDimensions(EbookPageRenderer.LOGICAL_PAGE_W, EbookPageRenderer.LOGICAL_PAGE_H)
            }
            else -> PageDimensions(EbookPageRenderer.LOGICAL_PAGE_W, EbookPageRenderer.LOGICAL_PAGE_H)
        }
    }

    override suspend fun renderPage(
        pageIndex: Int,
        maxWidthPx: Int,
        maxHeightPx: Int,
    ): Bitmap = withContext(Dispatchers.IO) {
        val page = pages.getOrNull(pageIndex)
            ?: throw IndexOutOfBoundsException("Pagina EPUB $pageIndex fuori range (0..${pages.lastIndex})")

        when (page) {
            is VirtualEbookPage.ImagePage -> renderer.renderEmbeddedImagePage(readZipBytes(page.imageRef), maxWidthPx, maxHeightPx)
            is VirtualEbookPage.TextPage -> renderer.renderTextPage(
                page = page,
                totalPages = pages.size,
                cropRect = NormalizedRect(0f, 0f, 1f, 1f),
                maxWidthPx = maxWidthPx,
                maxHeightPx = maxHeightPx,
            )
        }
    }

    override suspend fun renderPageRegion(
        pageIndex: Int,
        cropRect: NormalizedRect,
        targetWidthPx: Int,
        targetHeightPx: Int,
    ): Bitmap = withContext(Dispatchers.IO) {
        val page = pages.getOrNull(pageIndex)
            ?: throw IndexOutOfBoundsException("Pagina EPUB $pageIndex fuori range (0..${pages.lastIndex})")

        when (page) {
            is VirtualEbookPage.ImagePage -> renderer.renderEmbeddedImageRegion(
                bytes = readZipBytes(page.imageRef),
                cropRect = cropRect,
                targetWidthPx = targetWidthPx,
                targetHeightPx = targetHeightPx,
            )
            is VirtualEbookPage.TextPage -> renderer.renderTextPage(
                page = page,
                totalPages = pages.size,
                cropRect = cropRect.clamped(),
                maxWidthPx = targetWidthPx,
                maxHeightPx = targetHeightPx,
            )
        }
    }

    override fun close() {
        isClosed = true
        runBlocking {
            engineMutex.withLock {
                closeInternal()
            }
        }
    }

    private fun buildVirtualPages(
        openedZip: ZipFile,
        coverZipPath: String?,
        spinePaths: List<String>,
    ): List<VirtualEbookPage<String>> {
        val result = ArrayList<VirtualEbookPage<String>>()
        var addedCoverPath: String? = null

        if (!coverZipPath.isNullOrBlank() && EpubOpfParser.findZipEntryCaseInsensitive(openedZip, coverZipPath) != null) {
            result.add(VirtualEbookPage.ImagePage(coverZipPath))
            addedCoverPath = EpubOpfParser.normalizeZipPath(coverZipPath)
        }

        for (spinePath in spinePaths) {
            val entry = EpubOpfParser.findZipEntryCaseInsensitive(openedZip, spinePath) ?: continue
            val lower = entry.name.lowercase()
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")) {
                val normalized = EpubOpfParser.normalizeZipPath(entry.name)
                if (!normalized.equals(addedCoverPath, ignoreCase = true)) {
                    result.add(VirtualEbookPage.ImagePage(normalized))
                }
                continue
            }

            val rawHtml = runCatching {
                openedZip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrNull() ?: continue

            val chapterBaseDir = EpubOpfParser.normalizeZipPath(entry.name)
                .substringBeforeLast('/', missingDelimiterValue = "")
            val blocks = extractBlocksFromXhtml(rawHtml, chapterBaseDir)
            renderer.paginateSectionInto(
                blocks = blocks,
                defaultHeading = bookTitle,
                targetPages = result,
                shouldInsertImage = { imgPath ->
                    val normalizedImg = EpubOpfParser.normalizeZipPath(imgPath)
                    EpubOpfParser.findZipEntryCaseInsensitive(openedZip, normalizedImg) != null &&
                        !(result.size == 1 && normalizedImg.equals(addedCoverPath, ignoreCase = true))
                },
            )
        }

        return result
    }

    private suspend fun readZipBytes(zipEntryPath: String): ByteArray? {
        imageBytesCache.get(zipEntryPath)?.let { return it }
        val loaded = engineMutex.withLock {
            if (isClosed) return@withLock null
            val activeZip = zipFile ?: return@withLock null
            val entry = EpubOpfParser.findZipEntryCaseInsensitive(activeZip, zipEntryPath) ?: return@withLock null
            activeZip.getInputStream(entry).use { it.readBytes() }
        }
        if (loaded != null && loaded.size <= MAX_CACHED_IMAGE_BYTES) {
            imageBytesCache.put(zipEntryPath, loaded)
        }
        return loaded
    }

    private fun extractBlocksFromXhtml(rawHtml: String, chapterBaseDir: String): List<EbookContentBlock<String>> {
        val withoutNoise = rawHtml
            .replace(EbookPageRenderer.STYLE_OR_SCRIPT_REGEX, " ")
            .replace(EbookPageRenderer.HTML_COMMENT_REGEX, " ")

        val bodyContent = BODY_CONTENT_REGEX.find(withoutNoise)?.groupValues?.getOrNull(1) ?: withoutNoise

        val normalized = bodyContent
            .replace(EbookPageRenderer.BR_TAG_REGEX, "\n")
            .replace(EbookPageRenderer.IMG_TAG_REGEX) { match ->
                val src = SRC_OR_HREF_ATTR_REGEX.find(match.value)?.groupValues?.getOrNull(1)
                    ?.substringBefore('#')?.substringBefore('?')
                if (!src.isNullOrBlank()) {
                    val resolved = EpubOpfParser.resolveRelativeZipPath(chapterBaseDir, EpubOpfParser.decodeHref(src))
                    "\n@@EPUB_IMG:$resolved@@\n"
                } else {
                    " "
                }
            }
            .replace(EbookPageRenderer.HEADING_BLOCK_REGEX) { m ->
                val clean = EbookPageRenderer.decodeHtmlEntities(m.groupValues[2].replace(EbookPageRenderer.ANY_TAG_REGEX, " "))
                "\n@@EPUB_H:$clean@@\n"
            }
            .replace(EbookPageRenderer.BLOCKQUOTE_REGEX) { m ->
                val clean = EbookPageRenderer.decodeHtmlEntities(m.groupValues[1].replace(EbookPageRenderer.ANY_TAG_REGEX, " "))
                "\n@@EPUB_Q:$clean@@\n"
            }
            .replace(EbookPageRenderer.BLOCK_CLOSE_OR_OPEN_REGEX, "\n\n")
            .replace(EbookPageRenderer.ANY_TAG_REGEX, "")

        val blocks = ArrayList<EbookContentBlock<String>>()
        for (rawParagraph in normalized.split(EbookPageRenderer.PARAGRAPH_SPLIT_REGEX)) {
            for (line in rawParagraph.lines()) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                when {
                    trimmed.startsWith("@@EPUB_IMG:") && trimmed.endsWith("@@") -> {
                        val path = trimmed.removePrefix("@@EPUB_IMG:").removeSuffix("@@").trim()
                        if (path.isNotEmpty()) blocks.add(EbookContentBlock(imageRef = path))
                    }
                    trimmed.startsWith("@@EPUB_H:") && trimmed.endsWith("@@") -> {
                        val h = trimmed.removePrefix("@@EPUB_H:").removeSuffix("@@").replace(EbookPageRenderer.MULTI_WS_REGEX, " ").trim()
                        if (h.isNotEmpty()) blocks.add(EbookContentBlock(text = h, isHeading = true))
                    }
                    trimmed.startsWith("@@EPUB_Q:") && trimmed.endsWith("@@") -> {
                        val q = trimmed.removePrefix("@@EPUB_Q:").removeSuffix("@@").replace(EbookPageRenderer.MULTI_WS_REGEX, " ").trim()
                        if (q.isNotEmpty()) blocks.add(EbookContentBlock(text = q, isQuote = true))
                    }
                    else -> {
                        val clean = EbookPageRenderer.decodeHtmlEntities(trimmed).replace(EbookPageRenderer.MULTI_WS_REGEX, " ").trim()
                        if (clean.isNotEmpty()) blocks.add(EbookContentBlock(text = clean))
                    }
                }
            }
        }
        return blocks
    }

    private fun closeInternal() {
        imageBytesCache.evictAll()
        pages = emptyList()
        runCatching { zipFile?.close() }
        zipFile = null
        runCatching { pfdChannel?.close() }
        pfdChannel = null
        runCatching { safDescriptor?.close() }
        safDescriptor = null
    }

    companion object {
        private const val IMAGE_CACHE_BYTES = 8 * 1024 * 1024
        private const val MAX_CACHED_IMAGE_BYTES = 4 * 1024 * 1024
        private val BODY_CONTENT_REGEX = Regex("""<body\b[^>]*>([\s\S]*?)</body>""", RegexOption.IGNORE_CASE)
        private val SRC_OR_HREF_ATTR_REGEX = Regex("""(?:src|xlink:href|href)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    }
}
