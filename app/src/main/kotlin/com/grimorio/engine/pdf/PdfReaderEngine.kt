package com.grimorio.engine.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import com.grimorio.core.storage.saf.PfdSeekableByteChannel
import com.grimorio.core.storage.saf.SeekableSafDescriptor
import com.grimorio.engine.api.NormalizedRect
import com.grimorio.engine.api.PageDimensions
import com.grimorio.engine.api.ReaderEngine
import com.grimorio.engine.api.TextCapableReaderEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Zero-overhead native PDF [ReaderEngine] powered by [PdfRenderer] over a read-only SAF
 * [ParcelFileDescriptor].
 *
 * Key guarantees:
 * - Strictly serialized via [rendererMutex] because Android's native [PdfRenderer] forbids
 *   concurrent `openPage()` calls.
 * - Vector-sharp zoomed sub-region rendering via affine [Matrix] transformation without allocating
 *   giant full-page bitmaps.
 */
class PdfReaderEngine(
    private val appContext: Context,
) : TextCapableReaderEngine {

    private val rendererMutex = Mutex()

    private var safDescriptor: SeekableSafDescriptor? = null
    private var pfd: ParcelFileDescriptor? = null
    private var textDupChannel: PfdSeekableByteChannel? = null
    private var offlineTextExtractor: PdfOfflineTextExtractor? = null
    private var pdfRenderer: PdfRenderer? = null
    private var cachedPageCount: Int = 0
    private val dimensionsCache = ConcurrentHashMap<Int, PageDimensions>()
    private val extractedTextCache = ConcurrentHashMap<Int, List<String>>()

    @Volatile
    private var isClosed: Boolean = false

    override suspend fun open(uri: Uri) = withContext(Dispatchers.IO) {
        rendererMutex.withLock {
            closeInternal()
            isClosed = false

            val openedSaf = SeekableSafDescriptor.open(appContext, uri)
            val descriptor = openedSaf.pfd
            val dupForText = runCatching { ParcelFileDescriptor.dup(descriptor.fileDescriptor) }.getOrNull()

            try {
                val renderer = PdfRenderer(descriptor)
                if (renderer.pageCount <= 0) {
                    renderer.close()
                    runCatching { dupForText?.close() }
                    throw IllegalStateException("Il documento PDF non contiene pagine")
                }
                val dupChannel = dupForText?.let { PfdSeekableByteChannel(it, closePfdOnClose = true) }
                safDescriptor = openedSaf
                pfd = descriptor
                textDupChannel = dupChannel
                offlineTextExtractor = dupChannel?.let(::PdfOfflineTextExtractor)
                pdfRenderer = renderer
                cachedPageCount = renderer.pageCount
            } catch (t: Throwable) {
                runCatching { dupForText?.close() }
                runCatching { openedSaf.close() }
                throw t
            }
        }
    }

    override fun getPageCount(): Int = cachedPageCount

    override suspend fun extractPageTextBlocks(pageIndex: Int): List<String> = withContext(Dispatchers.IO) {
        extractedTextCache[pageIndex]?.let { return@withContext it }

        val extracted = rendererMutex.withLock {
            extractedTextCache[pageIndex]?.let { return@withLock it }
            if (isClosed || pageIndex !in 0 until cachedPageCount) return@withLock emptyList()

            val nativeBlocks = if (Build.VERSION.SDK_INT >= 35) {
                runCatching {
                    val renderer = requireActiveRenderer()
                    renderer.openPage(pageIndex).use { page ->
                        val rawJoined = page.textContents
                            .mapNotNull { it.text.trim().takeIf(String::isNotEmpty) }
                            .joinToString("\n\n")
                        PdfOfflineTextExtractor.normalizeIntoParagraphs(rawJoined)
                    }
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }

            val resolved = if (nativeBlocks.isNotEmpty()) {
                nativeBlocks
            } else {
                runCatching {
                    offlineTextExtractor?.extractPageParagraphs(pageIndex).orEmpty()
                }.getOrDefault(emptyList())
            }

            extractedTextCache[pageIndex] = resolved
            resolved
        }
        extracted
    }

    override suspend fun getPageDimensions(pageIndex: Int): PageDimensions = withContext(Dispatchers.IO) {
        dimensionsCache[pageIndex]?.let { return@withContext it }

        rendererMutex.withLock {
            dimensionsCache[pageIndex]?.let { return@withLock it }
            val renderer = requireActiveRenderer()
            validatePageIndex(pageIndex)

            val dims = renderer.openPage(pageIndex).use { page ->
                // Multiply PDF 72-DPI points by 2 for sensible pixel baseline dimensions
                PageDimensions(
                    width = (page.width * 2).coerceAtLeast(1),
                    height = (page.height * 2).coerceAtLeast(1),
                )
            }
            dimensionsCache[pageIndex] = dims
            dims
        }
    }

    override suspend fun renderPage(
        pageIndex: Int,
        maxWidthPx: Int,
        maxHeightPx: Int,
    ): Bitmap = withContext(Dispatchers.IO) {
        rendererMutex.withLock {
            val renderer = requireActiveRenderer()
            validatePageIndex(pageIndex)

            renderer.openPage(pageIndex).use { page ->
                val pageW = page.width.coerceAtLeast(1)
                val pageH = page.height.coerceAtLeast(1)
                dimensionsCache.putIfAbsent(
                    pageIndex,
                    PageDimensions(width = pageW * 2, height = pageH * 2),
                )

                val safeMaxW = maxWidthPx.coerceIn(256, MAX_BITMAP_EDGE_PX)
                val safeMaxH = maxHeightPx.coerceIn(256, MAX_BITMAP_EDGE_PX)

                val scale = min(
                    safeMaxW.toFloat() / pageW.toFloat(),
                    safeMaxH.toFloat() / pageH.toFloat(),
                ).coerceIn(0.25f, MAX_PDF_SCALE)

                val outW = (pageW * scale).roundToInt().coerceAtLeast(1)
                val outH = (pageH * scale).roundToInt().coerceAtLeast(1)

                val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }

    override suspend fun renderPageRegion(
        pageIndex: Int,
        cropRect: NormalizedRect,
        targetWidthPx: Int,
        targetHeightPx: Int,
    ): Bitmap = withContext(Dispatchers.IO) {
        rendererMutex.withLock {
            val renderer = requireActiveRenderer()
            validatePageIndex(pageIndex)
            val clamped = cropRect.clamped()

            renderer.openPage(pageIndex).use { page ->
                val pageW = page.width.coerceAtLeast(1).toFloat()
                val pageH = page.height.coerceAtLeast(1).toFloat()

                val regionPtsW = (clamped.widthFraction * pageW).coerceAtLeast(1f)
                val regionPtsH = (clamped.heightFraction * pageH).coerceAtLeast(1f)

                val safeMaxW = targetWidthPx.coerceIn(128, MAX_TILE_EDGE_PX)
                val safeMaxH = targetHeightPx.coerceIn(128, MAX_TILE_EDGE_PX)

                val scale = min(
                    safeMaxW.toFloat() / regionPtsW,
                    safeMaxH.toFloat() / regionPtsH,
                ).coerceIn(0.5f, MAX_ZOOM_PDF_SCALE)

                val outW = (regionPtsW * scale).roundToInt().coerceIn(1, MAX_TILE_EDGE_PX)
                val outH = (regionPtsH * scale).roundToInt().coerceIn(1, MAX_TILE_EDGE_PX)

                val matrix = Matrix().apply {
                    postTranslate(-clamped.left * pageW, -clamped.top * pageH)
                    postScale(outW.toFloat() / regionPtsW, outH.toFloat() / regionPtsH)
                }

                val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }

    override fun close() {
        isClosed = true
        runBlocking {
            rendererMutex.withLock {
                closeInternal()
            }
        }
    }

    private fun requireActiveRenderer(): PdfRenderer {
        check(!isClosed) { "PdfReaderEngine è già stato chiuso" }
        return pdfRenderer ?: throw IllegalStateException("PdfRenderer non inizializzato")
    }

    private fun validatePageIndex(pageIndex: Int) {
        if (pageIndex !in 0 until cachedPageCount) {
            throw IndexOutOfBoundsException("Indice pagina PDF $pageIndex fuori range (0..${cachedPageCount - 1})")
        }
    }

    private fun closeInternal() {
        dimensionsCache.clear()
        extractedTextCache.clear()
        cachedPageCount = 0
        offlineTextExtractor = null
        runCatching { textDupChannel?.close() }
        textDupChannel = null
        // Note: PdfRenderer.close() also closes the underlying ParcelFileDescriptor,
        // and we guard pfd.close() with runCatching for idempotency.
        runCatching { pdfRenderer?.close() }
        pdfRenderer = null
        runCatching { safDescriptor?.close() }
        safDescriptor = null
        pfd = null
    }

    companion object {
        private const val MAX_BITMAP_EDGE_PX = 3072
        private const val MAX_TILE_EDGE_PX = 2560
        private const val MAX_PDF_SCALE = 4.0f
        private const val MAX_ZOOM_PDF_SCALE = 12.0f
    }
}
