package com.grimorio.engine.ebook

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.grimorio.app.R
import com.grimorio.core.metadata.EpubOpfParser
import com.grimorio.core.model.util.asNonClosingChannel
import com.grimorio.core.storage.saf.PfdSeekableByteChannel
import com.grimorio.core.storage.saf.SeekableSafDescriptor
import com.grimorio.engine.api.NormalizedRect
import com.grimorio.engine.api.PageDimensions
import com.grimorio.engine.api.ReaderEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.FileInputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 100% offline random-access EPUB [ReaderEngine] operating directly over a read-only SAF
 * [ParcelFileDescriptor] & [java.nio.channels.SeekableByteChannel] without copying the `.epub`
 * archive to temporary disk storage.
 *
 * Supports both:
 * - Reflowed XHTML literary chapters paginated cleanly via Android [StaticLayout] and rendered
 *   vector-sharp at arbitrary zoom levels via affine [Canvas] scaling.
 * - Full-page embedded illustrations / fixed-layout image spine pages decoded via [BitmapRegionDecoder].
 */
class EpubReaderEngine(
    private val appContext: Context,
    private val opfParser: EpubOpfParser = EpubOpfParser(),
) : ReaderEngine {

    private sealed interface VirtualEpubPage {
        data class ImagePage(val zipEntryPath: String) : VirtualEpubPage
        data class TextPage(
            val chapterTitle: String?,
            val blocks: List<PlacedTextBlock>,
            val globalPageNumber: Int,
        ) : VirtualEpubPage
    }

    private data class EpubContentBlock(
        val text: String = "",
        val isHeading: Boolean = false,
        val isQuote: Boolean = false,
        val imageZipPath: String? = null,
    )

    private data class PlacedTextBlock(
        val text: String,
        val isHeading: Boolean,
        val isQuote: Boolean,
        val topLogicalY: Float,
    )

    private val engineMutex = Mutex()
    private var safDescriptor: SeekableSafDescriptor? = null
    private var pfd: ParcelFileDescriptor? = null
    private var pfdChannel: PfdSeekableByteChannel? = null
    private var zipFile: ZipFile? = null
    private var pages: List<VirtualEpubPage> = emptyList()
    private var bookTitle: String = ""

    @Volatile
    private var isClosed: Boolean = false

    private val serifRegular: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(appContext, R.font.atkinson_hyperlegible_regular) }
            .getOrNull() ?: Typeface.SERIF
    }

    private val serifBold: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(appContext, R.font.atkinson_hyperlegible_bold) }
            .getOrNull() ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }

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
                pfd = descriptor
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

    override suspend fun getPageDimensions(pageIndex: Int): PageDimensions = withContext(Dispatchers.IO) {
        when (val page = pages.getOrNull(pageIndex)) {
            is VirtualEpubPage.ImagePage -> {
                val bytes = readZipBytes(page.zipEntryPath)
                if (bytes != null) decodeBounds(bytes) else PageDimensions(LOGICAL_PAGE_W, LOGICAL_PAGE_H)
            }
            else -> PageDimensions(LOGICAL_PAGE_W, LOGICAL_PAGE_H)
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
            is VirtualEpubPage.ImagePage -> renderEmbeddedImagePage(page.zipEntryPath, maxWidthPx, maxHeightPx)
            is VirtualEpubPage.TextPage -> renderTextPage(
                page = page,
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
            is VirtualEpubPage.ImagePage -> renderEmbeddedImageRegion(
                zipPath = page.zipEntryPath,
                cropRect = cropRect,
                targetWidthPx = targetWidthPx,
                targetHeightPx = targetHeightPx,
            )
            is VirtualEpubPage.TextPage -> renderTextPage(
                page = page,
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
    ): List<VirtualEpubPage> {
        val result = ArrayList<VirtualEpubPage>()
        var addedCoverPath: String? = null

        // Include cover image as page 0 if present and valid in archive
        if (!coverZipPath.isNullOrBlank() && EpubOpfParser.findZipEntryCaseInsensitive(openedZip, coverZipPath) != null) {
            result.add(VirtualEpubPage.ImagePage(coverZipPath))
            addedCoverPath = EpubOpfParser.normalizeZipPath(coverZipPath)
        }

        val bodyPaint = createBodyTextPaint()
        val headingPaint = createHeadingTextPaint()
        val quotePaint = createQuoteTextPaint()
        val contentWidth = (LOGICAL_PAGE_W - MARGIN_H * 2).roundToInt()
        val maxContentBottom = LOGICAL_PAGE_H - MARGIN_BOTTOM

        for (spinePath in spinePaths) {
            val entry = EpubOpfParser.findZipEntryCaseInsensitive(openedZip, spinePath) ?: continue
            val lower = entry.name.lowercase()
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")) {
                val normalized = EpubOpfParser.normalizeZipPath(entry.name)
                if (!normalized.equals(addedCoverPath, ignoreCase = true)) {
                    result.add(VirtualEpubPage.ImagePage(normalized))
                }
                continue
            }

            val rawHtml = runCatching {
                openedZip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrNull() ?: continue

            val chapterBaseDir = EpubOpfParser.normalizeZipPath(entry.name)
                .substringBeforeLast('/', missingDelimiterValue = "")
            val blocks = extractBlocksFromXhtml(rawHtml, chapterBaseDir)
            if (blocks.isEmpty()) continue

            var chapterHeading: String? = blocks.firstOrNull { it.isHeading }?.text?.take(72)
            val currentPlaced = ArrayList<PlacedTextBlock>()
            var cursorY = MARGIN_TOP

            fun flushCurrentTextPage() {
                if (currentPlaced.isNotEmpty()) {
                    result.add(
                        VirtualEpubPage.TextPage(
                            chapterTitle = chapterHeading ?: bookTitle.takeIf { it.isNotBlank() },
                            blocks = currentPlaced.toList(),
                            globalPageNumber = result.size + 1,
                        ),
                    )
                    currentPlaced.clear()
                    cursorY = MARGIN_TOP
                }
            }

            for (block in blocks) {
                if (block.imageZipPath != null) {
                    val normalizedImg = EpubOpfParser.normalizeZipPath(block.imageZipPath)
                    val exists = EpubOpfParser.findZipEntryCaseInsensitive(openedZip, normalizedImg) != null
                    if (exists && !(result.size == 1 && normalizedImg.equals(addedCoverPath, ignoreCase = true))) {
                        flushCurrentTextPage()
                        result.add(VirtualEpubPage.ImagePage(normalizedImg))
                    }
                    continue
                }

                if (block.text.isBlank()) continue
                if (block.isHeading && chapterHeading.isNullOrBlank()) {
                    chapterHeading = block.text.take(72)
                }

                val paint = when {
                    block.isHeading -> headingPaint
                    block.isQuote -> quotePaint
                    else -> bodyPaint
                }
                val blockWidth = if (block.isQuote) contentWidth - QUOTE_INDENT_PX.roundToInt() else contentWidth
                val spacingAfter = if (block.isHeading) HEADING_SPACING_PX else PARAGRAPH_SPACING_PX
                val layout = buildStaticLayout(block.text, paint, blockWidth)
                val totalHeight = layout.height.toFloat()

                if (cursorY + totalHeight <= maxContentBottom) {
                    currentPlaced.add(
                        PlacedTextBlock(
                            text = block.text,
                            isHeading = block.isHeading,
                            isQuote = block.isQuote,
                            topLogicalY = cursorY,
                        ),
                    )
                    cursorY += totalHeight + spacingAfter
                } else {
                    // Split very long paragraphs cleanly across page boundaries line-by-line
                    var startLine = 0
                    while (startLine < layout.lineCount) {
                        val remainingSpace = maxContentBottom - cursorY
                        val firstLineHeight = (layout.getLineBottom(startLine) - layout.getLineTop(startLine)).toFloat()
                        if (remainingSpace < firstLineHeight && currentPlaced.isNotEmpty()) {
                            flushCurrentTextPage()
                            continue
                        }

                        val baseTop = layout.getLineTop(startLine)
                        var endLine = startLine
                        while (endLine + 1 < layout.lineCount &&
                            (layout.getLineBottom(endLine + 1) - baseTop) <= (maxContentBottom - cursorY)
                        ) {
                            endLine++
                        }

                        val charStart = layout.getLineStart(startLine)
                        val charEnd = layout.getLineEnd(endLine)
                        val slice = block.text.substring(charStart, charEnd).trim()
                        if (slice.isNotEmpty()) {
                            val sliceLayout = buildStaticLayout(slice, paint, blockWidth)
                            currentPlaced.add(
                                PlacedTextBlock(
                                    text = slice,
                                    isHeading = block.isHeading,
                                    isQuote = block.isQuote,
                                    topLogicalY = cursorY,
                                ),
                            )
                            cursorY += sliceLayout.height + spacingAfter
                        }
                        startLine = endLine + 1
                        if (startLine < layout.lineCount) {
                            flushCurrentTextPage()
                        }
                    }
                }
            }
            flushCurrentTextPage()
        }

        return result
    }

    private fun renderTextPage(
        page: VirtualEpubPage.TextPage,
        cropRect: NormalizedRect,
        maxWidthPx: Int,
        maxHeightPx: Int,
    ): Bitmap {
        val regionLogicalW = (cropRect.widthFraction * LOGICAL_PAGE_W).coerceAtLeast(1f)
        val regionLogicalH = (cropRect.heightFraction * LOGICAL_PAGE_H).coerceAtLeast(1f)

        val safeMaxW = maxWidthPx.coerceIn(256, MAX_BITMAP_EDGE_PX)
        val safeMaxH = maxHeightPx.coerceIn(256, MAX_BITMAP_EDGE_PX)

        val scale = min(
            safeMaxW.toFloat() / regionLogicalW,
            safeMaxH.toFloat() / regionLogicalH,
        ).coerceIn(0.35f, MAX_TEXT_ZOOM_SCALE)

        val outW = (regionLogicalW * scale).roundToInt().coerceIn(1, MAX_BITMAP_EDGE_PX)
        val outH = (regionLogicalH * scale).roundToInt().coerceIn(1, MAX_BITMAP_EDGE_PX)

        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        canvas.save()
        canvas.scale(outW.toFloat() / regionLogicalW, outH.toFloat() / regionLogicalH)
        canvas.translate(-cropRect.left * LOGICAL_PAGE_W, -cropRect.top * LOGICAL_PAGE_H)

        val bodyPaint = createBodyTextPaint()
        val headingPaint = createHeadingTextPaint()
        val quotePaint = createQuoteTextPaint()
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(115, 115, 122)
            textSize = 24f
            typeface = serifRegular
        }
        val quoteBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(180, 180, 192)
            strokeWidth = 5f
        }

        // Running header
        page.chapterTitle?.takeIf { it.isNotBlank() }?.let { header ->
            val trimmed = if (header.length > 54) header.take(53) + "…" else header
            canvas.drawText(trimmed, MARGIN_H, 68f, metaPaint)
        }

        val contentWidth = (LOGICAL_PAGE_W - MARGIN_H * 2).roundToInt()
        for (placed in page.blocks) {
            val paint = when {
                placed.isHeading -> headingPaint
                placed.isQuote -> quotePaint
                else -> bodyPaint
            }
            val xOffset = if (placed.isQuote) MARGIN_H + QUOTE_INDENT_PX else MARGIN_H
            val width = if (placed.isQuote) contentWidth - QUOTE_INDENT_PX.roundToInt() else contentWidth
            val layout = buildStaticLayout(placed.text, paint, width)

            if (placed.isQuote) {
                canvas.drawLine(
                    MARGIN_H + 10f,
                    placed.topLogicalY + 4f,
                    MARGIN_H + 10f,
                    placed.topLogicalY + layout.height - 4f,
                    quoteBarPaint,
                )
            }

            canvas.save()
            canvas.translate(xOffset, placed.topLogicalY)
            layout.draw(canvas)
            canvas.restore()
        }

        // Page footer
        val footerText = "${page.globalPageNumber} / ${pages.size}"
        val footerW = metaPaint.measureText(footerText)
        canvas.drawText(
            footerText,
            (LOGICAL_PAGE_W - footerW) / 2f,
            LOGICAL_PAGE_H - 48f,
            metaPaint,
        )

        canvas.restore()
        return bitmap
    }

    private suspend fun renderEmbeddedImagePage(
        zipPath: String,
        maxWidthPx: Int,
        maxHeightPx: Int,
    ): Bitmap {
        val bytes = readZipBytes(zipPath)
            ?: return Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawColor(Color.WHITE)
            }
        val bounds = decodeBounds(bytes)
        val safeMaxW = maxWidthPx.coerceIn(256, MAX_BITMAP_EDGE_PX)
        val safeMaxH = maxHeightPx.coerceIn(256, MAX_BITMAP_EDGE_PX)
        var sample = 1
        while (bounds.width / sample > safeMaxW || bounds.height / sample > safeMaxH) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
    }

    private suspend fun renderEmbeddedImageRegion(
        zipPath: String,
        cropRect: NormalizedRect,
        targetWidthPx: Int,
        targetHeightPx: Int,
    ): Bitmap {
        val bytes = readZipBytes(zipPath) ?: return renderEmbeddedImagePage(zipPath, targetWidthPx, targetHeightPx)
        val bounds = decodeBounds(bytes)
        val clamped = cropRect.clamped()
        val leftPx = (clamped.left * bounds.width).roundToInt().coerceIn(0, max(0, bounds.width - 1))
        val topPx = (clamped.top * bounds.height).roundToInt().coerceIn(0, max(0, bounds.height - 1))
        val rightPx = (clamped.right * bounds.width).roundToInt().coerceIn(leftPx + 1, max(1, bounds.width))
        val bottomPx = (clamped.bottom * bounds.height).roundToInt().coerceIn(topPx + 1, max(1, bounds.height))
        val srcRect = Rect(leftPx, topPx, rightPx, bottomPx)

        var sample = 1
        while (srcRect.width() / sample > targetWidthPx || srcRect.height() / sample > targetHeightPx) {
            sample *= 2
        }

        val region = runCatching {
            val decoder: BitmapRegionDecoder? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
            } else {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
            }
            val validDecoder = decoder ?: return@runCatching null
            try {
                validDecoder.decodeRegion(
                    srcRect,
                    BitmapFactory.Options().apply {
                        inSampleSize = max(1, sample)
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    },
                )
            } finally {
                validDecoder.recycle()
            }
        }.getOrNull()

        return region ?: renderEmbeddedImagePage(zipPath, targetWidthPx, targetHeightPx)
    }

    private suspend fun readZipBytes(zipEntryPath: String): ByteArray? = engineMutex.withLock {
        if (isClosed) return@withLock null
        val activeZip = zipFile ?: return@withLock null
        val entry = EpubOpfParser.findZipEntryCaseInsensitive(activeZip, zipEntryPath) ?: return@withLock null
        activeZip.getInputStream(entry).use { it.readBytes() }
    }

    private fun extractBlocksFromXhtml(rawHtml: String, chapterBaseDir: String): List<EpubContentBlock> {
        val withoutNoise = rawHtml
            .replace(STYLE_OR_SCRIPT_REGEX, " ")
            .replace(HTML_COMMENT_REGEX, " ")

        val bodyContent = BODY_CONTENT_REGEX.find(withoutNoise)?.groupValues?.getOrNull(1) ?: withoutNoise

        // Tokenize headings, blockquotes, images, and paragraph boundaries cleanly
        val normalized = bodyContent
            .replace(BR_TAG_REGEX, "\n")
            .replace(IMG_TAG_REGEX) { match ->
                val attrs = match.value
                val src = SRC_OR_HREF_ATTR_REGEX.find(attrs)?.groupValues?.getOrNull(1)
                    ?.substringBefore('#')?.substringBefore('?')
                if (!src.isNullOrBlank()) {
                    val resolved = EpubOpfParser.resolveRelativeZipPath(chapterBaseDir, EpubOpfParser.decodeHref(src))
                    "\n@@EPUB_IMG:$resolved@@\n"
                } else {
                    " "
                }
            }
            .replace(HEADING_BLOCK_REGEX) { m ->
                val clean = decodeHtmlEntities(m.groupValues[2].replace(ANY_TAG_REGEX, " "))
                "\n@@EPUB_H:$clean@@\n"
            }
            .replace(BLOCKQUOTE_REGEX) { m ->
                val clean = decodeHtmlEntities(m.groupValues[1].replace(ANY_TAG_REGEX, " "))
                "\n@@EPUB_Q:$clean@@\n"
            }
            .replace(BLOCK_CLOSE_OR_OPEN_REGEX, "\n\n")
            .replace(ANY_TAG_REGEX, "")

        val blocks = ArrayList<EpubContentBlock>()
        for (rawParagraph in normalized.split(Regex("""\n{2,}|\r\n\r\n"""))) {
            for (line in rawParagraph.lines()) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                when {
                    trimmed.startsWith("@@EPUB_IMG:") && trimmed.endsWith("@@") -> {
                        val path = trimmed.removePrefix("@@EPUB_IMG:").removeSuffix("@@").trim()
                        if (path.isNotEmpty()) blocks.add(EpubContentBlock(imageZipPath = path))
                    }
                    trimmed.startsWith("@@EPUB_H:") && trimmed.endsWith("@@") -> {
                        val h = trimmed.removePrefix("@@EPUB_H:").removeSuffix("@@").replace(MULTI_WS_REGEX, " ").trim()
                        if (h.isNotEmpty()) blocks.add(EpubContentBlock(text = h, isHeading = true))
                    }
                    trimmed.startsWith("@@EPUB_Q:") && trimmed.endsWith("@@") -> {
                        val q = trimmed.removePrefix("@@EPUB_Q:").removeSuffix("@@").replace(MULTI_WS_REGEX, " ").trim()
                        if (q.isNotEmpty()) blocks.add(EpubContentBlock(text = q, isQuote = true))
                    }
                    else -> {
                        val clean = decodeHtmlEntities(trimmed).replace(MULTI_WS_REGEX, " ").trim()
                        if (clean.isNotEmpty()) blocks.add(EpubContentBlock(text = clean))
                    }
                }
            }
        }
        return blocks
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&nbsp;", " ")
            .replace("&#160;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
            .replace("&lsquo;", "‘")
            .replace("&rsquo;", "’")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»")
            .replace(NUMERIC_ENTITY_REGEX) { m ->
                val rawCode = m.groupValues[1]
                val codePoint = if (rawCode.startsWith("x", ignoreCase = true)) {
                    rawCode.drop(1).toIntOrNull(16)
                } else {
                    rawCode.toIntOrNull(10)
                }
                if (codePoint != null && codePoint in 32..0x10FFFF) {
                    String(Character.toChars(codePoint))
                } else {
                    m.value
                }
            }
    }

    private fun createBodyTextPaint(): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = Color.rgb(22, 22, 26)
        textSize = 38f
        typeface = serifRegular
    }

    private fun createHeadingTextPaint(): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = Color.rgb(12, 12, 16)
        textSize = 52f
        typeface = serifBold
    }

    private fun createQuoteTextPaint(): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = Color.rgb(62, 62, 72)
        textSize = 35f
        typeface = Typeface.create(serifRegular, Typeface.ITALIC)
    }

    private fun buildStaticLayout(text: String, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, max(120, width))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.34f)
            .setIncludePad(false)
            .build()

    private fun decodeBounds(bytes: ByteArray): PageDimensions {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val w = opts.outWidth.takeIf { it > 0 } ?: LOGICAL_PAGE_W
        val h = opts.outHeight.takeIf { it > 0 } ?: LOGICAL_PAGE_H
        return PageDimensions(w, h)
    }

    private fun closeInternal() {
        pages = emptyList()
        runCatching { zipFile?.close() }
        zipFile = null
        runCatching { pfdChannel?.close() }
        pfdChannel = null
        runCatching { safDescriptor?.close() }
        safDescriptor = null
        pfd = null
    }

    companion object {
        private const val LOGICAL_PAGE_W = 1200
        private const val LOGICAL_PAGE_H = 1740
        private const val MARGIN_H = 104f
        private const val MARGIN_TOP = 124f
        private const val MARGIN_BOTTOM = 112f
        private const val PARAGRAPH_SPACING_PX = 26f
        private const val HEADING_SPACING_PX = 40f
        private const val QUOTE_INDENT_PX = 42f
        private const val MAX_BITMAP_EDGE_PX = 3072
        private const val MAX_TEXT_ZOOM_SCALE = 4.5f

        private val STYLE_OR_SCRIPT_REGEX = Regex("""<(style|script|head)\b[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE)
        private val HTML_COMMENT_REGEX = Regex("""<!--[\s\S]*?-->""")
        private val BODY_CONTENT_REGEX = Regex("""<body\b[^>]*>([\s\S]*?)</body>""", RegexOption.IGNORE_CASE)
        private val BR_TAG_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
        private val IMG_TAG_REGEX = Regex("""<(?:img|image)\b[^>]*>""", RegexOption.IGNORE_CASE)
        private val SRC_OR_HREF_ATTR_REGEX = Regex("""(?:src|xlink:href|href)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val HEADING_BLOCK_REGEX = Regex("""<(h[1-6])\b[^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
        private val BLOCKQUOTE_REGEX = Regex("""<blockquote\b[^>]*>([\s\S]*?)</blockquote>""", RegexOption.IGNORE_CASE)
        private val BLOCK_CLOSE_OR_OPEN_REGEX = Regex("""</?(?:p|div|li|section|article|tr|hr|ul|ol)\b[^>]*>""", RegexOption.IGNORE_CASE)
        private val ANY_TAG_REGEX = Regex("""<[^>]+>""")
        private val MULTI_WS_REGEX = Regex("""\s+""")
        private val NUMERIC_ENTITY_REGEX = Regex("""&#(x?[0-9a-fA-F]+);""")
    }
}
