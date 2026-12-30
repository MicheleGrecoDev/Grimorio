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
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.grimorio.app.R
import com.grimorio.engine.api.NormalizedRect
import com.grimorio.engine.api.PageDimensions
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal sealed interface VirtualEbookPage<out ImageRef> {
    data class ImagePage<ImageRef>(val imageRef: ImageRef) : VirtualEbookPage<ImageRef>
    data class TextPage(
        val chapterTitle: String?,
        val blocks: List<PlacedTextBlock>,
        val globalPageNumber: Int,
    ) : VirtualEbookPage<Nothing>
}

internal data class EbookContentBlock<out ImageRef>(
    val text: String = "",
    val isHeading: Boolean = false,
    val isQuote: Boolean = false,
    val isPageBreak: Boolean = false,
    val imageRef: ImageRef? = null,
)

internal data class PlacedTextBlock(
    val text: String,
    val isHeading: Boolean,
    val isQuote: Boolean,
    val topLogicalY: Float,
)

/**
 * Shared offline paginator & vector/image renderer for EPUB, MOBI, and AZW3 engines.
 * Eliminates ~450 lines of duplicated pagination, StaticLayout, BitmapRegionDecoder,
 * and HTML entity decoding logic across ebook engines.
 */
internal class EbookPageRenderer(
    private val appContext: Context,
) {
    private val serifRegular: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(appContext, R.font.atkinson_hyperlegible_regular) }
            .getOrNull() ?: Typeface.SERIF
    }

    private val serifBold: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(appContext, R.font.atkinson_hyperlegible_bold) }
            .getOrNull() ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }

    private val serifItalic: Typeface by lazy {
        Typeface.create(serifRegular, Typeface.ITALIC)
    }

    fun <ImageRef> paginateSectionInto(
        blocks: List<EbookContentBlock<ImageRef>>,
        defaultHeading: String?,
        targetPages: MutableList<VirtualEbookPage<ImageRef>>,
        shouldInsertImage: (ImageRef) -> Boolean,
    ) {
        if (blocks.isEmpty()) return

        val bodyPaint = createBodyTextPaint()
        val headingPaint = createHeadingTextPaint()
        val quotePaint = createQuoteTextPaint()
        val contentWidth = (LOGICAL_PAGE_W - MARGIN_H * 2).roundToInt()
        val maxContentBottom = LOGICAL_PAGE_H - MARGIN_BOTTOM

        var activeHeading: String? = blocks.firstOrNull { it.isHeading }?.text?.take(72)
            ?: defaultHeading?.takeIf { it.isNotBlank() }
        val currentPlaced = ArrayList<PlacedTextBlock>()
        var cursorY = MARGIN_TOP

        fun flushCurrentTextPage() {
            if (currentPlaced.isNotEmpty()) {
                targetPages.add(
                    VirtualEbookPage.TextPage(
                        chapterTitle = activeHeading,
                        blocks = currentPlaced.toList(),
                        globalPageNumber = targetPages.size + 1,
                    ),
                )
                currentPlaced.clear()
                cursorY = MARGIN_TOP
            }
        }

        for (block in blocks) {
            if (block.isPageBreak) {
                flushCurrentTextPage()
                continue
            }

            if (block.imageRef != null) {
                if (shouldInsertImage(block.imageRef)) {
                    flushCurrentTextPage()
                    targetPages.add(VirtualEbookPage.ImagePage(block.imageRef))
                }
                continue
            }

            if (block.text.isBlank()) continue
            if (block.isHeading) {
                activeHeading = block.text.take(72)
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

    fun renderTextPage(
        page: VirtualEbookPage.TextPage,
        totalPages: Int,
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

        val footerText = "${page.globalPageNumber} / $totalPages"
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

    fun renderEmbeddedImagePage(
        bytes: ByteArray?,
        maxWidthPx: Int,
        maxHeightPx: Int,
    ): Bitmap {
        if (bytes == null || bytes.isEmpty()) {
            return Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawColor(Color.WHITE)
            }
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

    fun renderEmbeddedImageRegion(
        bytes: ByteArray?,
        cropRect: NormalizedRect,
        targetWidthPx: Int,
        targetHeightPx: Int,
    ): Bitmap {
        if (bytes == null || bytes.isEmpty()) {
            return renderEmbeddedImagePage(null, targetWidthPx, targetHeightPx)
        }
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

        return region ?: renderEmbeddedImagePage(bytes, targetWidthPx, targetHeightPx)
    }

    fun decodeBounds(bytes: ByteArray): PageDimensions {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val w = opts.outWidth.takeIf { it > 0 } ?: LOGICAL_PAGE_W
        val h = opts.outHeight.takeIf { it > 0 } ?: LOGICAL_PAGE_H
        return PageDimensions(w, h)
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
        typeface = serifItalic
    }

    private fun buildStaticLayout(text: String, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, max(120, width))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.34f)
            .setIncludePad(false)
            .build()

    companion object {
        const val LOGICAL_PAGE_W = 1200
        const val LOGICAL_PAGE_H = 1740
        private const val MARGIN_H = 104f
        private const val MARGIN_TOP = 124f
        private const val MARGIN_BOTTOM = 112f
        private const val PARAGRAPH_SPACING_PX = 26f
        private const val HEADING_SPACING_PX = 40f
        private const val QUOTE_INDENT_PX = 42f
        private const val MAX_BITMAP_EDGE_PX = 3072
        private const val MAX_TEXT_ZOOM_SCALE = 4.5f

        val STYLE_OR_SCRIPT_REGEX = Regex("""<(style|script|head)\b[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE)
        val HTML_COMMENT_REGEX = Regex("""<!--[\s\S]*?-->""")
        val BR_TAG_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
        val IMG_TAG_REGEX = Regex("""<(?:img|image)\b[^>]*>""", RegexOption.IGNORE_CASE)
        val HEADING_BLOCK_REGEX = Regex("""<(h[1-6])\b[^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
        val BLOCKQUOTE_REGEX = Regex("""<blockquote\b[^>]*>([\s\S]*?)</blockquote>""", RegexOption.IGNORE_CASE)
        val BLOCK_CLOSE_OR_OPEN_REGEX = Regex("""</?(?:p|div|li|section|article|tr|hr|ul|ol)\b[^>]*>""", RegexOption.IGNORE_CASE)
        val ANY_TAG_REGEX = Regex("""<[^>]+>""")
        val MULTI_WS_REGEX = Regex("""\s+""")
        val PARAGRAPH_SPLIT_REGEX = Regex("""\n{2,}|\r\n\r\n""")
        private val NUMERIC_ENTITY_REGEX = Regex("""&#(x?[0-9a-fA-F]+);""")

        fun decodeHtmlEntities(input: String): String {
            if ('&' !in input) return input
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
    }
}
