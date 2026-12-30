package com.grimorio.engine.ebook

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.grimorio.core.metadata.MobiAzw3Parser
import com.grimorio.core.metadata.MobiRecordSlice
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

/**
 * 100% offline random-access `.mobi` & `.azw3` (KF8) [TextCapableReaderEngine] operating
 * directly over a read-only SAF [ParcelFileDescriptor] without unpacking temporary files to disk.
 */
class MobiAzw3ReaderEngine(
    appContext: Context,
    private val mobiParser: MobiAzw3Parser = MobiAzw3Parser(),
) : TextCapableReaderEngine {

    private val appContext = appContext.applicationContext
    private val renderer = EbookPageRenderer(this.appContext)
    private val engineMutex = Mutex()
    private var safDescriptor: SeekableSafDescriptor? = null
    private var pfdChannel: PfdSeekableByteChannel? = null
    private var recordSlices: List<MobiRecordSlice> = emptyList()
    private var pages: List<VirtualEbookPage<Int>> = emptyList()
    private var bookTitle: String = ""

    private val imageBytesCache = object : LruCache<Int, ByteArray>(IMAGE_CACHE_BYTES) {
        override fun sizeOf(key: Int, value: ByteArray): Int = value.size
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
                val parsedBook = mobiParser.openBookContent(rawChannel)
                bookTitle = parsedBook.title

                val builtPages = buildVirtualPages(
                    channel = rawChannel,
                    slices = parsedBook.recordSlices,
                    coverRecordIndex = parsedBook.coverRecordIndex,
                    firstImageIndex = parsedBook.firstImageIndex,
                    rawHtml = parsedBook.htmlText,
                )

                if (builtPages.isEmpty()) {
                    throw IllegalStateException("Nessuna pagina leggibile trovata nell'ebook MOBI/AZW3.")
                }

                safDescriptor = openedSaf
                pfdChannel = rawChannel
                recordSlices = parsedBook.recordSlices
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
                val bytes = readRecordImageBytes(page.imageRef)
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
            ?: throw IndexOutOfBoundsException("Pagina MOBI/AZW3 $pageIndex fuori range (0..${pages.lastIndex})")

        when (page) {
            is VirtualEbookPage.ImagePage -> renderer.renderEmbeddedImagePage(readRecordImageBytes(page.imageRef), maxWidthPx, maxHeightPx)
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
            ?: throw IndexOutOfBoundsException("Pagina MOBI/AZW3 $pageIndex fuori range (0..${pages.lastIndex})")

        when (page) {
            is VirtualEbookPage.ImagePage -> renderer.renderEmbeddedImageRegion(
                bytes = readRecordImageBytes(page.imageRef),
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
        channel: PfdSeekableByteChannel,
        slices: List<MobiRecordSlice>,
        coverRecordIndex: Int?,
        firstImageIndex: Int,
        rawHtml: String,
    ): List<VirtualEbookPage<Int>> {
        val result = ArrayList<VirtualEbookPage<Int>>()
        var addedCoverIdx: Int? = null

        if (coverRecordIndex != null && mobiParser.readImageRecord(channel, slices, coverRecordIndex) != null) {
            result.add(VirtualEbookPage.ImagePage(coverRecordIndex))
            addedCoverIdx = coverRecordIndex
        }

        val blocks = extractBlocksFromMobiHtml(rawHtml, firstImageIndex, slices.size)
        renderer.paginateSectionInto(
            blocks = blocks,
            defaultHeading = bookTitle,
            targetPages = result,
            shouldInsertImage = { imgIdx ->
                mobiParser.readImageRecord(channel, slices, imgIdx) != null &&
                    !(result.size == 1 && imgIdx == addedCoverIdx)
            },
        )
        return result
    }

    private fun extractBlocksFromMobiHtml(
        rawHtml: String,
        firstImageIndex: Int,
        totalRecords: Int,
    ): List<EbookContentBlock<Int>> {
        val withoutNoise = rawHtml
            .replace(EbookPageRenderer.STYLE_OR_SCRIPT_REGEX, " ")
            .replace(EbookPageRenderer.HTML_COMMENT_REGEX, " ")

        val normalized = withoutNoise
            .replace(MOBI_PAGEBREAK_REGEX, "\n@@MOBI_PB@@\n")
            .replace(EbookPageRenderer.BR_TAG_REGEX, "\n")
            .replace(EbookPageRenderer.IMG_TAG_REGEX) { match ->
                val recIdx = resolveImageRecordFromTag(match.value, firstImageIndex, totalRecords)
                if (recIdx != null) "\n@@MOBI_IMG:$recIdx@@\n" else " "
            }
            .replace(EbookPageRenderer.HEADING_BLOCK_REGEX) { m ->
                val clean = EbookPageRenderer.decodeHtmlEntities(m.groupValues[2].replace(EbookPageRenderer.ANY_TAG_REGEX, " "))
                "\n@@MOBI_H:$clean@@\n"
            }
            .replace(EbookPageRenderer.BLOCKQUOTE_REGEX) { m ->
                val clean = EbookPageRenderer.decodeHtmlEntities(m.groupValues[1].replace(EbookPageRenderer.ANY_TAG_REGEX, " "))
                "\n@@MOBI_Q:$clean@@\n"
            }
            .replace(EbookPageRenderer.BLOCK_CLOSE_OR_OPEN_REGEX, "\n\n")
            .replace(EbookPageRenderer.ANY_TAG_REGEX, "")

        val blocks = ArrayList<EbookContentBlock<Int>>()
        for (rawParagraph in normalized.split(EbookPageRenderer.PARAGRAPH_SPLIT_REGEX)) {
            for (line in rawParagraph.lines()) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                when {
                    trimmed == "@@MOBI_PB@@" -> blocks.add(EbookContentBlock(isPageBreak = true))
                    trimmed.startsWith("@@MOBI_IMG:") && trimmed.endsWith("@@") -> {
                        val idx = trimmed.removePrefix("@@MOBI_IMG:").removeSuffix("@@").toIntOrNull()
                        if (idx != null) blocks.add(EbookContentBlock(imageRef = idx))
                    }
                    trimmed.startsWith("@@MOBI_H:") && trimmed.endsWith("@@") -> {
                        val h = trimmed.removePrefix("@@MOBI_H:").removeSuffix("@@").replace(EbookPageRenderer.MULTI_WS_REGEX, " ").trim()
                        if (h.isNotEmpty()) blocks.add(EbookContentBlock(text = h, isHeading = true))
                    }
                    trimmed.startsWith("@@MOBI_Q:") && trimmed.endsWith("@@") -> {
                        val q = trimmed.removePrefix("@@MOBI_Q:").removeSuffix("@@").replace(EbookPageRenderer.MULTI_WS_REGEX, " ").trim()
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

    private fun resolveImageRecordFromTag(
        imgTag: String,
        firstImageIndex: Int,
        totalRecords: Int,
    ): Int? {
        if (firstImageIndex < 1) return null
        val recAttr = RECINDEX_ATTR_REGEX.find(imgTag)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (recAttr != null && recAttr >= 1) {
            val target = firstImageIndex + recAttr - 1
            if (target in 1 until totalRecords) return target
        }
        val embedCode = KINDLE_EMBED_REGEX.find(imgTag)?.groupValues?.getOrNull(1)
        if (!embedCode.isNullOrBlank()) {
            val parsedOff = embedCode.toIntOrNull(32) ?: embedCode.toIntOrNull(16)
            if (parsedOff != null && parsedOff >= 1) {
                val target = firstImageIndex + parsedOff - 1
                if (target in 1 until totalRecords) return target
            }
        }
        return null
    }

    private suspend fun readRecordImageBytes(recordIndex: Int): ByteArray? {
        imageBytesCache.get(recordIndex)?.let { return it }
        val loaded = engineMutex.withLock {
            if (isClosed) return@withLock null
            val activeChannel = pfdChannel ?: return@withLock null
            mobiParser.readImageRecord(activeChannel, recordSlices, recordIndex)
        }
        if (loaded != null && loaded.size <= MAX_CACHED_IMAGE_BYTES) {
            imageBytesCache.put(recordIndex, loaded)
        }
        return loaded
    }

    private fun closeInternal() {
        imageBytesCache.evictAll()
        pages = emptyList()
        recordSlices = emptyList()
        runCatching { pfdChannel?.close() }
        pfdChannel = null
        runCatching { safDescriptor?.close() }
        safDescriptor = null
    }

    companion object {
        private const val IMAGE_CACHE_BYTES = 8 * 1024 * 1024
        private const val MAX_CACHED_IMAGE_BYTES = 4 * 1024 * 1024
        private val MOBI_PAGEBREAK_REGEX = Regex("""<mbp:pagebreak\s*/?>""", RegexOption.IGNORE_CASE)
        private val RECINDEX_ATTR_REGEX = Regex("""recindex\s*=\s*["']?0*(\d+)["']?""", RegexOption.IGNORE_CASE)
        private val KINDLE_EMBED_REGEX = Regex("""kindle:embed:([0-9A-Za-z]+)""", RegexOption.IGNORE_CASE)
    }
}
