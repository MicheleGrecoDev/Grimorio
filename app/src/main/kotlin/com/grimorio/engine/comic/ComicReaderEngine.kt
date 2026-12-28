package com.grimorio.engine.comic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import android.util.LruCache
import com.github.junrar.Archive
import com.grimorio.core.model.util.NaturalSortComparator
import com.grimorio.core.model.util.asNonClosingChannel
import com.grimorio.core.model.util.isArchiveImageEntry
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
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Random-access CBZ / ZIP / CBR [ReaderEngine] operating strictly via SAF
 * `ContentResolver.openFileDescriptor(uri, "r")` and GC-safe [PfdSeekableByteChannel] (`Os.pread`).
 *
 * Key guarantees:
 * - Never uses `java.io.File(uri.path)`.
 * - Zero temporary archive copies on disk.
 * - Mandatory [NaturalSortComparator] ordering of archive image entries (`2.jpg` < `10.jpg`).
 * - Supports standard ZIP/CBZ archives, ZIP-disguised `.cbr` archives, and RAR4 `.cbr` archives.
 */
class ComicReaderEngine(
    private val appContext: Context,
) : ReaderEngine {

    private enum class ArchiveBackend { NONE, ZIP, RAR4 }

    private val archiveMutex = Mutex()

    private var safDescriptor: SeekableSafDescriptor? = null
    private var pfd: ParcelFileDescriptor? = null
    private var pfdChannel: PfdSeekableByteChannel? = null
    private var zipFile: ZipFile? = null
    private var backend: ArchiveBackend = ArchiveBackend.NONE
    private var sortedZipEntries: List<ZipArchiveEntry> = emptyList()
    private var sortedRarEntryNames: List<String> = emptyList()
    private val dimensionsCache = ConcurrentHashMap<Int, PageDimensions>()

    // 24 MB in-memory LRU cache of compressed single-page bytes for zero-I/O pinch-to-zoom tiling
    private val compressedPageCache = object : LruCache<Int, ByteArray>(COMPRESSED_CACHE_BYTES) {
        override fun sizeOf(key: Int, value: ByteArray): Int = value.size
    }

    @Volatile
    private var isClosed: Boolean = false

    override suspend fun open(uri: Uri) = withContext(Dispatchers.IO) {
        archiveMutex.withLock {
            closeInternal()
            isClosed = false

            val openedSaf = SeekableSafDescriptor.open(appContext, uri)
            val descriptor = openedSaf.pfd

            try {
                val seekChannel = PfdSeekableByteChannel(descriptor, closePfdOnClose = false)
                val magic = ByteBuffer.allocate(8)
                seekChannel.position(0L)
                val magicRead = seekChannel.read(magic)

                val isRar = magicRead >= 7 &&
                    magic.get(0) == 0x52.toByte() && // 'R'
                    magic.get(1) == 0x61.toByte() && // 'a'
                    magic.get(2) == 0x72.toByte() && // 'r'
                    magic.get(3) == 0x21.toByte() && // '!'
                    magic.get(4) == 0x1A.toByte() &&
                    magic.get(5) == 0x07.toByte()

                if (isRar) {
                    val isRar5 = magicRead >= 8 && magic.get(6) == 0x01.toByte() && magic.get(7) == 0x00.toByte()
                    if (isRar5) {
                        throw IOException(
                            "Questo archivio .cbr utilizza il formato proprietario RAR5. Convertilo in .cbz o .zip per la lettura diretta.",
                        )
                    }

                    val rarPages = ParcelFileDescriptor.dup(descriptor.fileDescriptor).use { dup ->
                        runCatching { Os.lseek(dup.fileDescriptor, 0L, OsConstants.SEEK_SET) }
                        ParcelFileDescriptor.AutoCloseInputStream(dup).use { stream ->
                            Archive(stream).use { rar ->
                                rar.fileHeaders
                                    .filter { !it.isDirectory && isArchiveImageEntry(it.fileName.replace('\\', '/')) }
                                    .map { it.fileName }
                                    .distinct()
                                    .sortedWith { a, b ->
                                        NaturalSortComparator.compare(
                                            a.replace('\\', '/'),
                                            b.replace('\\', '/'),
                                        )
                                    }
                            }
                        }
                    }

                    if (rarPages.isEmpty()) {
                        throw IOException("Nessuna pagina immagine valida trovata nell'archivio CBR.")
                    }

                    safDescriptor = openedSaf
                    pfd = descriptor
                    pfdChannel = seekChannel
                    backend = ArchiveBackend.RAR4
                    sortedRarEntryNames = rarPages
                } else {
                    val openedZip = runCatching {
                        seekChannel.position(0L)
                        ZipFile.Builder()
                            .setSeekableByteChannel(seekChannel.asNonClosingChannel())
                            .setUseUnicodeExtraFields(true)
                            .setIgnoreLocalFileHeader(true)
                            .get()
                    }.getOrElse {
                        seekChannel.position(0L)
                        ZipFile.Builder()
                            .setSeekableByteChannel(seekChannel.asNonClosingChannel())
                            .setUseUnicodeExtraFields(true)
                            .setIgnoreLocalFileHeader(false)
                            .get()
                    }

                    val pages = ArrayList<ZipArchiveEntry>()
                    val enumeration = openedZip.entries
                    while (enumeration.hasMoreElements()) {
                        val entry = enumeration.nextElement()
                        if (!entry.isDirectory && isArchiveImageEntry(entry.name)) {
                            pages.add(entry)
                        }
                    }

                    pages.sortWith { a, b ->
                        NaturalSortComparator.compare(a.name, b.name)
                    }

                    if (pages.isEmpty()) {
                        openedZip.close()
                        throw IOException("Nessuna pagina immagine valida trovata nell'archivio CBZ/ZIP.")
                    }

                    safDescriptor = openedSaf
                    pfd = descriptor
                    pfdChannel = seekChannel
                    zipFile = openedZip
                    backend = ArchiveBackend.ZIP
                    sortedZipEntries = pages
                }
            } catch (t: Throwable) {
                runCatching { openedSaf.close() }
                throw t
            }
        }
    }

    override fun getPageCount(): Int = when (backend) {
        ArchiveBackend.ZIP -> sortedZipEntries.size
        ArchiveBackend.RAR4 -> sortedRarEntryNames.size
        ArchiveBackend.NONE -> 0
    }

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
            ?: throw IOException("Impossibile decodificare l'immagine della pagina #${pageIndex + 1}.")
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
            when (backend) {
                ArchiveBackend.ZIP -> {
                    val activeZip = zipFile ?: throw IOException("Archivio CBZ/ZIP non aperto")
                    val entry = sortedZipEntries.getOrNull(pageIndex)
                        ?: throw IndexOutOfBoundsException("Pagina $pageIndex fuori range")
                    activeZip.getInputStream(entry).use { stream ->
                        stream.readBytes()
                    }
                }
                ArchiveBackend.RAR4 -> {
                    val activePfd = pfd ?: throw IOException("Archivio CBR non aperto")
                    val targetName = sortedRarEntryNames.getOrNull(pageIndex)
                        ?: throw IndexOutOfBoundsException("Pagina $pageIndex fuori range")
                    extractRarPageAndPrefetchNeighbors(activePfd, pageIndex, targetName)
                }
                ArchiveBackend.NONE -> throw IOException("Nessun archivio aperto")
            }
        }

        if (readBytes.size <= MAX_SINGLE_CACHED_ENTRY_BYTES) {
            synchronized(compressedPageCache) {
                compressedPageCache.put(pageIndex, readBytes)
            }
        }
        return readBytes
    }

    private fun extractRarPageAndPrefetchNeighbors(
        activePfd: ParcelFileDescriptor,
        targetIndex: Int,
        targetName: String,
    ): ByteArray {
        val wantedIndices = setOf(targetIndex, targetIndex + 1, targetIndex + 2)
            .filter { it in sortedRarEntryNames.indices }
        val nameToIndex = wantedIndices.associateBy { sortedRarEntryNames[it] }
        var targetBytes: ByteArray? = null

        ParcelFileDescriptor.dup(activePfd.fileDescriptor).use { dup ->
            // CRITICAL: dup() shares the open file description offset in POSIX; seek back to 0 before reading RAR!
            runCatching { Os.lseek(dup.fileDescriptor, 0L, OsConstants.SEEK_SET) }
            ParcelFileDescriptor.AutoCloseInputStream(dup).use { stream ->
                Archive(stream).use { rar ->
                    var foundCount = 0
                    for (header in rar.fileHeaders) {
                        val matchedIdx = nameToIndex[header.fileName] ?: continue
                        val baos = ByteArrayOutputStream()
                        rar.extractFile(header, baos)
                        val extracted = baos.toByteArray()
                        if (matchedIdx == targetIndex) {
                            targetBytes = extracted
                        } else if (extracted.size <= MAX_SINGLE_CACHED_ENTRY_BYTES) {
                            synchronized(compressedPageCache) {
                                compressedPageCache.put(matchedIdx, extracted)
                            }
                        }
                        foundCount++
                        if (foundCount >= nameToIndex.size) break
                    }
                }
            }
        }
        return targetBytes ?: throw IOException("Impossibile estrarre la pagina #${targetIndex + 1} dall'archivio CBR")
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
        val decoder: BitmapRegionDecoder? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
        } else {
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
        }
        return decoder ?: throw IOException("BitmapRegionDecoder non disponibile per questo formato")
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
        sortedZipEntries = emptyList()
        sortedRarEntryNames = emptyList()
        backend = ArchiveBackend.NONE
        runCatching { zipFile?.close() }
        zipFile = null
        runCatching { pfdChannel?.close() }
        pfdChannel = null
        runCatching { safDescriptor?.close() }
        safDescriptor = null
        pfd = null
    }

    companion object {
        private const val COMPRESSED_CACHE_BYTES = 24 * 1024 * 1024 // 24 MB
        private const val MAX_SINGLE_CACHED_ENTRY_BYTES = 10 * 1024 * 1024 // 10 MB
        private const val MAX_BITMAP_EDGE_PX = 3072
        private const val MAX_TILE_EDGE_PX = 2560
    }
}
