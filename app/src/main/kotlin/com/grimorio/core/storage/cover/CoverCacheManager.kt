package com.grimorio.core.storage.cover

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import com.github.junrar.Archive
import com.github.junrar.rarfile.FileHeader
import com.grimorio.core.metadata.EpubOpfParser
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.util.NaturalSortComparator
import com.grimorio.core.model.util.asNonClosingChannel
import com.grimorio.core.model.util.isArchiveImageEntry
import com.grimorio.core.storage.saf.PfdSeekableByteChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

data class CoverAndPagesResult(
    val coverCachePath: String?,
    val detectedPageCount: Int?,
)

/**
 * Manages compressed WebP cover thumbnails stored in private app storage (`filesDir/covers`).
 * Uses GC-safe [PfdSeekableByteChannel] (`Os.pread`) and also reports total page count during scan.
 */
class CoverCacheManager(
    private val context: Context,
    private val epubOpfParser: EpubOpfParser = EpubOpfParser(),
) {
    private val coversDir: File by lazy {
        File(context.filesDir, COVERS_DIR_NAME).apply { mkdirs() }
    }

    fun isCoverCached(path: String?): Boolean =
        !path.isNullOrBlank() && File(path).let { it.exists() && it.length() > 0L }

    fun getCachedFolderCoverPath(folderPath: String): String? {
        if (folderPath.isBlank()) return null
        val file = folderCoverTargetFile(folderPath)
        return file.absolutePath.takeIf { file.exists() && file.length() > 0L }
    }

    fun cacheExternalFolderCover(folderPath: String, coverUri: Uri): String? {
        val targetFile = folderCoverTargetFile(folderPath)
        val bytes = runCatching {
            context.contentResolver.openInputStream(coverUri)?.use { it.readBytes() }
        }.getOrNull() ?: return getCachedFolderCoverPath(folderPath)

        val bitmap = decodeDownsampledBitmap(bytes) ?: return getCachedFolderCoverPath(folderPath)
        return try {
            writeWebp(bitmap, targetFile)
            targetFile.absolutePath
        } finally {
            bitmap.recycle()
        }
    }

    fun extractAndCacheAutoCover(
        pfd: ParcelFileDescriptor,
        partialHash: String,
        format: BookFormat,
        fallbackCoverPath: String? = null,
        preferExternalCoverPath: String? = null,
    ): String? = extractCoverAndPageCount(
        pfd = pfd,
        partialHash = partialHash,
        format = format,
        fallbackCoverPath = fallbackCoverPath,
        preferExternalCoverPath = preferExternalCoverPath,
    ).coverCachePath

    fun extractCoverAndPageCount(
        pfd: ParcelFileDescriptor,
        partialHash: String,
        format: BookFormat,
        fallbackCoverPath: String? = null,
        preferExternalCoverPath: String? = null,
    ): CoverAndPagesResult {
        val targetFile = File(coversDir, "auto_$partialHash.webp")
        val alreadyCachedCover = when {
            !preferExternalCoverPath.isNullOrBlank() && isCoverCached(preferExternalCoverPath) -> preferExternalCoverPath
            targetFile.exists() && targetFile.length() > 0L -> targetFile.absolutePath
            else -> null
        }

        if (alreadyCachedCover != null) {
            val countOnly = runCatching { inspectPageCountQuickly(pfd, format) }.getOrNull()
            return CoverAndPagesResult(
                coverCachePath = alreadyCachedCover,
                detectedPageCount = countOnly,
            )
        }

        val decodedPair: Pair<Bitmap?, Int?> = runCatching {
            when (format) {
                BookFormat.CBZ, BookFormat.ZIP -> decodeFirstArchiveImage(pfd)
                BookFormat.CBR -> decodeFirstCbrImage(pfd)
                BookFormat.PDF -> renderPdfFirstPage(pfd)
                BookFormat.EPUB -> decodeEpubCover(pfd) to null
            }
        }.getOrDefault(null to null)

        val bitmap = decodedPair.first
        val pageCount = decodedPair.second

        if (bitmap == null) {
            return CoverAndPagesResult(
                coverCachePath = fallbackCoverPath?.takeIf { isCoverCached(it) },
                detectedPageCount = pageCount,
            )
        }

        val writtenPath = try {
            writeWebp(bitmap, targetFile)
            targetFile.absolutePath
        } finally {
            bitmap.recycle()
        }
        return CoverAndPagesResult(
            coverCachePath = writtenPath,
            detectedPageCount = pageCount,
        )
    }

    fun inspectPageCountQuickly(pfd: ParcelFileDescriptor, format: BookFormat): Int? = when (format) {
        BookFormat.CBZ, BookFormat.ZIP -> countZipImageEntries(pfd)
        BookFormat.PDF -> ParcelFileDescriptor.dup(pfd.fileDescriptor).use { dup ->
            PdfRenderer(dup).use { it.pageCount.takeIf { c -> c > 0 } }
        }
        BookFormat.CBR -> {
            val channel = PfdSeekableByteChannel(pfd, closePfdOnClose = false)
            if (isZipMagic(channel)) countZipImageEntries(pfd) else countRarImageEntries(pfd)
        }
        BookFormat.EPUB -> null
    }

    suspend fun saveCustomCoverFromUri(
        itemId: Long,
        sourceUri: Uri,
        previousCoverPath: String? = null,
    ): String? = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
            ?: return@withContext null
        val bitmap = decodeDownsampledBitmap(bytes) ?: return@withContext null
        try {
            saveCustomCoverBitmapInternal(itemId, bitmap, previousCoverPath)
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun saveCustomCoverFromBitmap(
        itemId: Long,
        pageBitmap: Bitmap,
        previousCoverPath: String? = null,
    ): String = withContext(Dispatchers.IO) {
        val scaled = scaleDownIfNeeded(pageBitmap)
        try {
            saveCustomCoverBitmapInternal(itemId, scaled, previousCoverPath)
        } finally {
            if (scaled !== pageBitmap) {
                scaled.recycle()
            }
        }
    }

    fun deleteAutoCoverIfOrphan(coverPath: String?) {
        if (coverPath.isNullOrBlank()) return
        val file = File(coverPath)
        if (file.parentFile == coversDir && file.name.startsWith("auto_")) {
            file.delete()
        }
    }

    /** Computes total disk space occupied by automatic cover cache thumbnails (`auto_*` & `folder_*`). */
    suspend fun computeAutoCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        coversDir.listFiles()
            ?.filter { it.isFile && (it.name.startsWith("auto_") || it.name.startsWith("folder_") || it.name.endsWith(".tmp")) }
            ?.sumOf { it.length() }
            ?: 0L
    }

    /** Deletes automatic cover cache thumbnails (preserving user-set `custom_*` covers) and returns deleted file count. */
    suspend fun clearAutoCoverCache(): Int = withContext(Dispatchers.IO) {
        var deleted = 0
        coversDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.startsWith("auto_") || file.name.startsWith("folder_") || file.name.endsWith(".tmp"))) {
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    deleted++
                }
            }
        }
        deleted
    }

    private fun saveCustomCoverBitmapInternal(
        itemId: Long,
        bitmap: Bitmap,
        previousCoverPath: String?,
    ): String {
        val targetFile = File(coversDir, "custom_${itemId}_${System.currentTimeMillis()}.webp")
        writeWebp(bitmap, targetFile)

        if (!previousCoverPath.isNullOrBlank() && previousCoverPath != targetFile.absolutePath) {
            val prev = File(previousCoverPath)
            if (prev.parentFile == coversDir && prev.name.startsWith("custom_${itemId}_")) {
                prev.delete()
            }
        }
        return targetFile.absolutePath
    }

    private fun decodeEpubCover(pfd: ParcelFileDescriptor): Bitmap? {
        val rawChannel = PfdSeekableByteChannel(pfd, closePfdOnClose = false)
        val coverBytes = epubOpfParser.extractCoverBytes(rawChannel) ?: return null
        return decodeDownsampledBitmap(coverBytes)
    }

    private fun folderCoverTargetFile(folderPath: String): File {
        val normalized = folderPath.trim('/').lowercase()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        return File(coversDir, "folder_$digest.webp")
    }

    private fun countZipImageEntries(pfd: ParcelFileDescriptor): Int? {
        val rawChannel = PfdSeekableByteChannel(pfd, closePfdOnClose = false)
        ZipFile.Builder()
            .setSeekableByteChannel(rawChannel.asNonClosingChannel())
            .setUseUnicodeExtraFields(true)
            .setIgnoreLocalFileHeader(true)
            .get()
            .use { zipFile ->
                var count = 0
                val entries = zipFile.entries
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (!entry.isDirectory && isArchiveImageEntry(entry.name)) count++
                }
                return count.takeIf { it > 0 }
            }
    }

    private fun decodeFirstArchiveImage(pfd: ParcelFileDescriptor): Pair<Bitmap?, Int?> {
        val rawChannel = PfdSeekableByteChannel(pfd, closePfdOnClose = false)
        ZipFile.Builder()
            .setSeekableByteChannel(rawChannel.asNonClosingChannel())
            .setUseUnicodeExtraFields(true)
            .setIgnoreLocalFileHeader(true)
            .get()
            .use { zipFile ->
                val imageEntries = ArrayList<ZipArchiveEntry>()
                val entries = zipFile.entries
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (!entry.isDirectory && isArchiveImageEntry(entry.name)) {
                        imageEntries.add(entry)
                    }
                }
                if (imageEntries.isEmpty()) return null to null

                imageEntries.sortWith { a, b ->
                    NaturalSortComparator.compare(a.name, b.name)
                }

                val firstEntry = imageEntries.first()
                val bytes = zipFile.getInputStream(firstEntry).use { it.readBytes() }
                return decodeDownsampledBitmap(bytes) to imageEntries.size
            }
    }

    private fun decodeFirstCbrImage(pfd: ParcelFileDescriptor): Pair<Bitmap?, Int?> {
        val rawChannel = PfdSeekableByteChannel(pfd, closePfdOnClose = false)
        if (isZipMagic(rawChannel)) {
            return decodeFirstArchiveImage(pfd)
        }
        return ParcelFileDescriptor.dup(pfd.fileDescriptor).use { dupPfd ->
            runCatching { Os.lseek(dupPfd.fileDescriptor, 0L, OsConstants.SEEK_SET) }
            ParcelFileDescriptor.AutoCloseInputStream(dupPfd).use { inputStream ->
                Archive(inputStream).use { archive ->
                    val headers = archive.fileHeaders
                        .filter { !it.isDirectory && isArchiveImageEntry(it.fileName.replace('\\', '/')) }
                        .sortedWith { a, b ->
                            NaturalSortComparator.compare(
                                a.fileName.replace('\\', '/'),
                                b.fileName.replace('\\', '/'),
                            )
                        }
                    if (headers.isEmpty()) return@use null to null
                    val firstHeader: FileHeader = headers.first()
                    val baos = ByteArrayOutputStream()
                    archive.extractFile(firstHeader, baos)
                    decodeDownsampledBitmap(baos.toByteArray()) to headers.size
                }
            }
        }
    }

    private fun countRarImageEntries(pfd: ParcelFileDescriptor): Int? = runCatching {
        ParcelFileDescriptor.dup(pfd.fileDescriptor).use { dupPfd ->
            runCatching { Os.lseek(dupPfd.fileDescriptor, 0L, OsConstants.SEEK_SET) }
            ParcelFileDescriptor.AutoCloseInputStream(dupPfd).use { inputStream ->
                Archive(inputStream).use { archive ->
                    archive.fileHeaders
                        .count { !it.isDirectory && isArchiveImageEntry(it.fileName.replace('\\', '/')) }
                        .takeIf { it > 0 }
                }
            }
        }
    }.getOrNull()

    private fun isZipMagic(channel: PfdSeekableByteChannel): Boolean {
        val buf = ByteBuffer.allocate(4)
        channel.position(0L)
        if (channel.read(buf) < 4) return false
        return buf.get(0) == 0x50.toByte() && buf.get(1) == 0x4B.toByte()
    }

    private fun renderPdfFirstPage(pfd: ParcelFileDescriptor): Pair<Bitmap?, Int?> {
        return ParcelFileDescriptor.dup(pfd.fileDescriptor).use { dupPfd ->
            PdfRenderer(dupPfd).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) return null to null
                renderer.openPage(0).use { page ->
                    val srcW = page.width.coerceAtLeast(1)
                    val srcH = page.height.coerceAtLeast(1)
                    val scale = minOf(
                        MAX_COVER_WIDTH.toFloat() / srcW.toFloat(),
                        MAX_COVER_HEIGHT.toFloat() / srcH.toFloat(),
                        2.0f,
                    )
                    val targetW = (srcW * scale).roundToInt().coerceAtLeast(1)
                    val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)

                    val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    Canvas(bitmap).drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap to count
                }
            }
        }
    }

    private fun decodeDownsampledBitmap(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty()) return null
        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        var sampleSize = 1
        while (
            boundsOpts.outWidth / (sampleSize * 2) >= MAX_COVER_WIDTH &&
            boundsOpts.outHeight / (sampleSize * 2) >= MAX_COVER_HEIGHT
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
        val scaled = scaleDownIfNeeded(decoded)
        if (scaled !== decoded) {
            decoded.recycle()
        }
        return scaled
    }

    private fun scaleDownIfNeeded(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= MAX_COVER_WIDTH && h <= MAX_COVER_HEIGHT) return source
        val ratio = minOf(
            MAX_COVER_WIDTH.toFloat() / w.toFloat(),
            MAX_COVER_HEIGHT.toFloat() / h.toFloat(),
        )
        val targetW = max(1, (w * ratio).roundToInt())
        val targetH = max(1, (h * ratio).roundToInt())
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    private fun writeWebp(bitmap: Bitmap, targetFile: File) {
        val tempFile = File(coversDir, "${targetFile.name}.tmp")
        FileOutputStream(tempFile).use { out ->
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            bitmap.compress(format, WEBP_QUALITY, out)
            out.flush()
        }
        tempFile.renameTo(targetFile)
    }

    companion object {
        private const val COVERS_DIR_NAME = "covers"
        private const val MAX_COVER_WIDTH = 600
        private const val MAX_COVER_HEIGHT = 900
        private const val WEBP_QUALITY = 82
    }
}
