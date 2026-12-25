package com.grimorio.engine.comic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.grimorio.core.model.util.NaturalSortComparator
import com.grimorio.core.model.util.asNonClosingChannel
import com.grimorio.core.model.util.isArchiveImageEntry
import com.grimorio.engine.api.NormalizedRect
import com.grimorio.engine.api.PageDimensions
import com.grimorio.engine.api.ReaderEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.FileInputStream
import java.nio.channels.SeekableByteChannel
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Random-access CBZ/ZIP [ReaderEngine] backed by Apache Commons Compress [ZipFile] over a SAF
 * read-only [ParcelFileDescriptor] & [SeekableByteChannel].
 *
 * Key guarantees:
 * - Zero temp archive copies on disk.
 * - Mandatory [NaturalSortComparator] ordering of archive image entries (`2.jpg` < `10.jpg`).
 * - Subsampled full-page decoding + [BitmapRegionDecoder] sub-region tiling to avoid OOM on
 *   ultra-high-resolution double-page spreads.
 */
class ComicReaderEngine(
    private val appContext: Context,
) : ReaderEngine {

    private val archiveMutex = Mutex()

    private var pfd: ParcelFileDescriptor? = null
    private var zipFile: ZipFile? = null
    private var sortedEntries: List<ZipArchiveEntry> = emptyList()
    private val dimensionsCache = ConcurrentHashMap<Int, PageDimensions>()

    // 16 MB in-memory LRU cache of compressed single-page bytes for zero-I/O pinch-to-zoom tiling
    private val compressedPageCache = object : LruCache<Int, ByteArray>(COMPRESSED_CACHE_BYTES) {
        override fun sizeOf(key: Int, value: ByteArray): Int = value.size
    }

    @Volatile
    private var isClosed: Boolean = false

    override suspend fun open(uri: Uri) = withContext(Dispatchers.IO) {
        archiveMutex.withLock {
            closeInternal()
            isClosed = false

            val descriptor = appContext.contentResolver.openFileDescriptor(uri, "r")
                ?: throw IllegalStateException("Impossibile aprire il file CBZ/ZIP in lettura: $uri")

            try {
                val rawChannel = FileInputStream(descriptor.fileDescriptor).channel
                rawChannel.position(0L)

                val openedZip = ZipFile.Builder()
                    .setSeekableByteChannel(rawChannel.asNonClosingChannel())
                    .setUseUnicodeExtraFields(true)
                    .setIgnoreLocalFileHeader(true)
                    .get()

                val pages = ArrayList<ZipArchiveEntry>()
                val enumeration = openedZip.entries
                while (enumeration.hasMoreElements()) {
                    val entry = enumeration.nextElement()
                    if (!entry.isDirectory && isArchiveImageEntry(entry.name)) {
                        pages.add(entry)
                    }
                }

                // Mandatory Natural Sort (e.g., "2.jpg" before "10.jpg", "ch01/2.png" before "ch01/10.png")
                pages.sortWith { a, b ->
                    NaturalSortComparator.compare(a.name, b.name)
                }

                if (pages.isEmpty()) {
                    openedZip.close()
                    throw IllegalStateException("Nessuna pagina immagine valida trovata nell'archivio")
                }

                pfd = descriptor
                zipFile = openedZip
                sortedEntries = pages
            } catch (t: Throwable) {
                runCatching { descriptor.close() }
                throw t
            }
        }
    }

    override fun getPageCount(): Int = sortedEntries.size

    override suspend fun getPageDimensions(pageIndex: Int): PageDimensions = withContext(Dispatchers.IO) {
        dimensionsCache[pageIndex]?.let { return@withContext it }

        val bytes = readCompressedEntryBytes(pageIndex)
        val bounds = decodeBounds(bytes)
        dimensionsCache[pageIndex] = bounds
        bounds
    }

    override suspend fun renderPage(
        pageIndex: Int,
        maxWidthPx: Int,
        maxHeightPx: Int,
    ): Bitmap = withContext(Dispatchers.IO) {
        val bytes = readCompressedEntryBytes(pageIndex)
        val bounds = dimensionsCache.getOrPut(pageIndex) { decodeBounds(bytes) }

        val safeMaxW = maxWidthPx.coerceIn(256, MAX_BITMAP_EDGE_PX)
        val safeMaxH = maxHeightPx.coerceIn(256, MAX_BITMAP_EDGE_PX)

        val sampleSize = computePowerOfTwoSampleSize(
            srcWidth = bounds.width,
            srcHeight = bounds.height,
            maxWidth = safeMaxW,
            maxHeight = safeMaxH,
        )

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: throw IllegalStateException("Impossibile decodificare la pagina #${pageIndex + 1}")
    }

    override suspend fun renderPageRegion(
        pageIndex: Int,
        cropRect: NormalizedRect,
        targetWidthPx: Int,
        targetHeightPx: Int,
    ): Bitmap = withContext(Dispatchers.IO) {
        val bytes = readCompressedEntryBytes(pageIndex)
        val bounds = dimensionsCache.getOrPut(pageIndex) { decodeBounds(bytes) }
        val clamped = cropRect.clamped()

        val leftPx = (clamped.left * bounds.width).roundToInt().coerceIn(0, max(0, bounds.width - 1))
        val topPx = (clamped.top * bounds.height).roundToInt().coerceIn(0, max(0, bounds.height - 1))
        val rightPx = (clamped.right * bounds.width).roundToInt().coerceIn(leftPx + 1, max(1, bounds.width))
        val bottomPx = (clamped.bottom * bounds.height).roundToInt().coerceIn(topPx + 1, max(1, bounds.height))
        val srcRect = Rect(leftPx, topPx, rightPx, bottomPx)

        val safeTargetW = targetWidthPx.coerceIn(128, MAX_TILE_EDGE_PX)
        val safeTargetH = targetHeightPx.coerceIn(128, MAX_TILE_EDGE_PX)

        val sampleSize = computePowerOfTwoSampleSize(
            srcWidth = srcRect.width(),
            srcHeight = srcRect.height(),
            maxWidth = safeTargetW,
            maxHeight = safeTargetH,
        )

        // Primary path: hardware-backed sub-region decoding via BitmapRegionDecoder (no full-page allocation)
        val regionBitmap = runCatching {
            val decoder = createRegionDecoder(bytes)
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                decoder.decodeRegion(srcRect, opts)
            } finally {
                decoder.recycle()
            }
        }.getOrNull()

        if (regionBitmap != null) {
            return@withContext regionBitmap
        }

        // Fallback for formats unsupported by BitmapRegionDecoder (e.g. GIF / BMP)
        val fullFallback = renderPage(pageIndex, safeTargetW, safeTargetH)
        val fbLeft = (clamped.left * fullFallback.width).roundToInt().coerceIn(0, max(0, fullFallback.width - 1))
        val fbTop = (clamped.top * fullFallback.height).roundToInt().coerceIn(0, max(0, fullFallback.height - 1))
        val fbWidth = ((clamped.right - clamped.left) * fullFallback.width).roundToInt()
            .coerceIn(1, fullFallback.width - fbLeft)
        val fbHeight = ((clamped.bottom - clamped.top) * fullFallback.height).roundToInt()
            .coerceIn(1, fullFallback.height - fbTop)

        val cropped = Bitmap.createBitmap(fullFallback, fbLeft, fbTop, fbWidth, fbHeight)
        if (cropped !== fullFallback) {
            fullFallback.recycle()
        }
        cropped
    }

    override fun close() {
        isClosed = true
        runBlocking {
            archiveMutex.withLock {
                closeInternal()
            }
        }
    }

    private suspend fun readCompressedEntryBytes(pageIndex: Int): ByteArray {
        synchronized(compressedPageCache) {
            compressedPageCache.get(pageIndex)
        }?.let { return it }

        val readBytes = archiveMutex.withLock {
            check(!isClosed) { "ComicReaderEngine è già stato chiuso" }
            val activeZip = zipFile ?: throw IllegalStateException("Archivio non aperto")
            val entry = sortedEntries.getOrNull(pageIndex)
                ?: throw IndexOutOfBoundsException("Indice pagina $pageIndex fuori range (0..${sortedEntries.lastIndex})")

            activeZip.getInputStream(entry).use { stream ->
                stream.readBytes()
            }
        }

        if (readBytes.size <= MAX_SINGLE_CACHED_ENTRY_BYTES) {
            synchronized(compressedPageCache) {
                compressedPageCache.put(pageIndex, readBytes)
            }
        }
        return readBytes
    }

    private fun decodeBounds(bytes: ByteArray): PageDimensions {
        val opts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val w = opts.outWidth.takeIf { it > 0 } ?: 1200
        val h = opts.outHeight.takeIf { it > 0 } ?: 1700
        return PageDimensions(width = w, height = h)
    }

    private fun createRegionDecoder(bytes: ByteArray): BitmapRegionDecoder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
        } else {
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
        } ?: throw IllegalStateException("BitmapRegionDecoder non disponibile per questo formato")
    }

    private fun computePowerOfTwoSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        maxWidth: Int,
        maxHeight: Int,
    ): Int {
        var sample = 1
        while (srcWidth / sample > maxWidth || srcHeight / sample > maxHeight) {
            sample *= 2
        }
        return max(1, sample)
    }

    private fun closeInternal() {
        synchronized(compressedPageCache) {
            compressedPageCache.evictAll()
        }
        dimensionsCache.clear()
        sortedEntries = emptyList()
        runCatching { zipFile?.close() }
        zipFile = null
        runCatching { pfd?.close() }
        pfd = null
    }

    companion object {
        private const val COMPRESSED_CACHE_BYTES = 16 * 1024 * 1024 // 16 MB
        private const val MAX_SINGLE_CACHED_ENTRY_BYTES = 8 * 1024 * 1024 // 8 MB
        private const val MAX_BITMAP_EDGE_PX = 3072
        private const val MAX_TILE_EDGE_PX = 2560
    }
}
