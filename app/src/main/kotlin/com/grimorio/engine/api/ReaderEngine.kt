package com.grimorio.engine.api

import android.graphics.Bitmap
import android.net.Uri
import java.io.Closeable

data class PageDimensions(
    val width: Int,
    val height: Int,
) {
    val aspectRatio: Float
        get() = if (height > 0) width.toFloat() / height.toFloat() else DEFAULT_PAGE_ASPECT_RATIO

    val isDoublePageSpread: Boolean
        get() = width > height * 1.15f

    companion object {
        const val DEFAULT_PAGE_ASPECT_RATIO = 0.707f // Standard B5/A4 book ratio (~1 : 1.414)
    }
}

/**
 * Normalized crop rectangle in `[0f, 1f]` page coordinates for high-resolution zoomed tile rendering.
 */
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun clamped(): NormalizedRect {
        val cl = left.coerceIn(0f, 1f)
        val ct = top.coerceIn(0f, 1f)
        val cr = right.coerceIn(cl, 1f)
        val cb = bottom.coerceIn(ct, 1f)
        return NormalizedRect(cl, ct, cr, cb)
    }

    val widthFraction: Float
        get() = (right - left).coerceAtLeast(0.001f)

    val heightFraction: Float
        get() = (bottom - top).coerceAtLeast(0.001f)
}

/**
 * Common random-access contract for all Grimorio document engines (CBZ/ZIP, PDF, and future EPUB).
 *
 * Implementations MUST operate directly on a read-only SAF [android.os.ParcelFileDescriptor] /
 * [java.nio.channels.SeekableByteChannel] without copying the full archive or document to disk.
 */
interface ReaderEngine : Closeable {

    /**
     * Opens the document at [uri] in read-only random-access mode and indexes its pages.
     */
    suspend fun open(uri: Uri)

    /**
     * Total number of pages available in the currently open document.
     */
    fun getPageCount(): Int

    /**
     * Intrinsic pixel/point dimensions of [pageIndex] (0-based), used for aspect-ratio layout
     * in Continuous Vertical Webtoon mode and double-page spread detection without full decode.
     */
    suspend fun getPageDimensions(pageIndex: Int): PageDimensions

    /**
     * Renders full [pageIndex] downsampled safely within `[maxWidthPx x maxHeightPx]` to prevent OOM.
     */
    suspend fun renderPage(
        pageIndex: Int,
        maxWidthPx: Int = DEFAULT_VIEWPORT_MAX_PX,
        maxHeightPx: Int = DEFAULT_VIEWPORT_MAX_PX,
    ): Bitmap

    /**
     * Renders a high-resolution sub-region [cropRect] of [pageIndex] at `[targetWidthPx x targetHeightPx]`
     * for crisp pinch-to-zoom without allocating a full-resolution bitmap on double-page spreads.
     */
    suspend fun renderPageRegion(
        pageIndex: Int,
        cropRect: NormalizedRect,
        targetWidthPx: Int,
        targetHeightPx: Int,
    ): Bitmap

    /**
     * Releases open file descriptors, channels, and native renderers.
     */
    override fun close()

    companion object {
        const val DEFAULT_VIEWPORT_MAX_PX = 2048
    }
}

/**
 * Extended contract for offline text-bearing engines (EPUB, PDF, MOBI, AZW3) supporting
 * local Text-To-Speech (`android.speech.tts.TextToSpeech`), interactive text selection,
 * Room highlights, and offline system dictionary lookup.
 */
interface TextCapableReaderEngine : ReaderEngine {

    /**
     * Extracts readable paragraphs/blocks for [pageIndex] (0-based), 100% offline.
     * Returns an empty list if the page contains only illustrations or scanned bitmaps without text.
     */
    suspend fun extractPageTextBlocks(pageIndex: Int): List<String>
}
