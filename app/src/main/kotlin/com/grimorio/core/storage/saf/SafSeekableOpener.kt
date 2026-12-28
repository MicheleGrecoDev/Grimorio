package com.grimorio.core.storage.saf

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Holds a guaranteed-seekable read-only [ParcelFileDescriptor] for a SAF or external [Uri].
 *
 * - For normal local/SAF/MediaStore files (`content://` or `file://`), opens directly via
 *   `contentResolver.openFileDescriptor(uri, "r")` with zero temporary disk copies.
 * - If an external provider (e.g. cloud drive or messaging app via "Open with") supplies a
 *   non-seekable pipe/socket FD where `Os.pread` or `PdfRenderer` would fail with `ESPIPE`,
 *   transparently buffers the stream into a private cache file and deletes it on [close].
 */
class SeekableSafDescriptor(
    val pfd: ParcelFileDescriptor,
    private val tempFile: File? = null,
) : Closeable {

    override fun close() {
        runCatching { pfd.close() }
        tempFile?.let { file ->
            runCatching { file.delete() }
        }
    }

    companion object {
        private const val EXTERNAL_CACHE_DIR = "external_reader_tmp"

        fun open(context: Context, uri: Uri): SeekableSafDescriptor {
            val resolver = context.contentResolver
            val directPfd = runCatching { resolver.openFileDescriptor(uri, "r") }.getOrNull()

            if (directPfd != null) {
                if (isSeekable(directPfd)) {
                    return SeekableSafDescriptor(pfd = directPfd, tempFile = null)
                }
                // Non-seekable pipe/socket FD: stream to a private temp file so ZipFile & PdfRenderer work reliably
                return copyToTempFile(context, directPfd)
            }

            // Some virtual content providers only support openInputStream()
            val stream = resolver.openInputStream(uri)
                ?: throw IOException("Impossibile aprire il file tramite SAF (descrittore nullo).")
            val tempFile = createTempFile(context)
            try {
                stream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                        output.flush()
                    }
                }
                val seekablePfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
                return SeekableSafDescriptor(pfd = seekablePfd, tempFile = tempFile)
            } catch (t: Throwable) {
                runCatching { tempFile.delete() }
                throw t
            }
        }

        private fun copyToTempFile(context: Context, nonSeekablePfd: ParcelFileDescriptor): SeekableSafDescriptor {
            val tempFile = createTempFile(context)
            try {
                ParcelFileDescriptor.AutoCloseInputStream(nonSeekablePfd).use { input ->
                    FileOutputStream(tempFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                        output.flush()
                    }
                }
                val seekablePfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
                return SeekableSafDescriptor(pfd = seekablePfd, tempFile = tempFile)
            } catch (t: Throwable) {
                runCatching { nonSeekablePfd.close() }
                runCatching { tempFile.delete() }
                throw t
            }
        }

        private fun createTempFile(context: Context): File {
            val dir = File(context.cacheDir, EXTERNAL_CACHE_DIR).apply { mkdirs() }
            // Opportunistically clean abandoned files older than 24h
            val cutoff = System.currentTimeMillis() - 86_400_000L
            dir.listFiles()?.forEach { f ->
                if (f.lastModified() < cutoff) runCatching { f.delete() }
            }
            return File.createTempFile("grimorio_ext_", ".tmp", dir)
        }

        private fun isSeekable(pfd: ParcelFileDescriptor): Boolean {
            val fd = pfd.fileDescriptor
            val isReg = runCatching { OsConstants.S_ISREG(Os.fstat(fd).st_mode) }.getOrDefault(false)
            if (isReg) return true
            return runCatching {
                Os.lseek(fd, 0L, OsConstants.SEEK_CUR)
                true
            }.getOrDefault(false)
        }
    }
}
