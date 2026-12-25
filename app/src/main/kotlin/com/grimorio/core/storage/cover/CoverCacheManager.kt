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
import com.grimorio.core.metadata.EpubOpfParser
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.util.NaturalSortComparator
import com.grimorio.core.model.util.asNonClosingChannel
import com.grimorio.core.model.util.isArchiveImageEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.channels.SeekableByteChannel
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Manages compressed WebP cover thumbnails stored in private app storage (`filesDir/covers`).
 *
 * - Extracts covers from CBZ/ZIP via random-access [SeekableByteChannel] + Natural Sort (zero archive copy).
 * - Extracts covers from PDF via native [PdfRenderer] on page 0.
 * - Saves non-destructive custom user covers (from gallery picker or Reader current page).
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
    ): String? {
        if (!preferExternalCoverPath.isNullOrBlank() && isCoverCached(preferExternalCoverPath)) {
            return preferExternalCoverPath
        }

        val targetFile = File(coversDir, "auto_$partialHash.webp")
        if (targetFile.exists() && targetFile.length() > 0L) {
            return targetFile.absolutePath
        }

        val bitmap: Bitmap? = when (format) {
            BookFormat.CBZ, BookFormat.ZIP -> decodeFirstArchiveImage(pfd)
            BookFormat.PDF -> renderPdfFirstPage(pfd)
            BookFormat.EPUB -> decodeEpubCover(pfd)
        }

        if (bitmap == null) {
            return fallbackCoverPath?.takeIf { isCoverCached(it) }
        }
        return try {
            writeWebp(bitmap, targetFile)
            targetFile.absolutePath
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Saves a custom cover picked by the user from Android Photo Picker / SAF without touching
     * the original book file. Uses a timestamped filename so Coil immediately refreshes UI caches.
     */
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

    /**
     * Saves a rendered Reader page [Bitmap] as the item's custom cover
     * ("Imposta questa pagina come copertina").
     */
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

    private fun saveCustomCoverBitmapInternal(
        itemId: Long,
        bitmap: Bitmap,
        previousCoverPath: String?,
    ): String {
        val targetFile = File(coversDir, "custom_${itemId}_${System.currentTimeMillis()}.webp")
        writeWebp(bitmap, targetFile)

        // Clean up previous custom cover file if replaced
        if (!previousCoverPath.isNullOrBlank() && previousCoverPath != targetFile.absolutePath) {
            val prev = File(previousCoverPath)
            if (prev.parentFile == coversDir && prev.name.startsWith("custom_${itemId}_")) {
                prev.delete()
            }
        }
        return targetFile.absolutePath
    }

    private fun decodeEpubCover(pfd: ParcelFileDescriptor): Bitmap? {
        val rawChannel = FileInputStream(pfd.fileDescriptor).channel
        rawChannel.position(0L)
        val coverBytes = epubOpfParser.extractCoverBytes(rawChannel) ?: return null
        return decodeDownsampledBitmap(coverBytes)
    }

    private fun folderCoverTargetFile(folderPath: String): File {
        val normalized = folderPath.trim('/').lowercase()
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        return File(coversDir, "folder_$digest.webp")
    }

    private fun decodeFirstArchiveImage(pfd: ParcelFileDescriptor): Bitmap? {
        val rawChannel = FileInputStream(pfd.fileDescriptor).channel
        rawChannel.position(0L)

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
                if (imageEntries.isEmpty()) return null

                imageEntries.sortWith { a, b ->
                    NaturalSortComparator.compare(a.name, b.name)
                }

                val firstEntry = imageEntries.first()
                val bytes = zipFile.getInputStream(firstEntry).use { it.readBytes() }
                return decodeDownsampledBitmap(bytes)
            }
    }

    private fun renderPdfFirstPage(pfd: ParcelFileDescriptor): Bitmap? {
        return ParcelFileDescriptor.dup(pfd.fileDescriptor).use { dupPfd ->
            PdfRenderer(dupPfd).use { renderer ->
                if (renderer.pageCount <= 0) return null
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
                    bitmap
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
