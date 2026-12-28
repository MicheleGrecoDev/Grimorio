package com.grimorio.core.storage.saf

import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.ClosedChannelException
import java.nio.channels.NonWritableChannelException
import java.nio.channels.SeekableByteChannel
import kotlin.math.min

/**
 * GC-safe, thread-safe read-only [SeekableByteChannel] directly backed by an Android SAF
 * [ParcelFileDescriptor] using POSIX `Os.pread` and `Os.fstat`.
 *
 * Eliminates `FileInputStream(pfd.fileDescriptor).channel` so ART's Garbage Collector can NEVER
 * finalize a temporary `FileInputStream` and close the underlying `FileChannel` mid-read.
 */
class PfdSeekableByteChannel(
    private val pfd: ParcelFileDescriptor,
    private val closePfdOnClose: Boolean = false,
) : SeekableByteChannel {

    @Volatile
    private var open: Boolean = true
    private var logicalPosition: Long = 0L

    private val cachedSize: Long by lazy {
        val statSize = runCatching { Os.fstat(pfd.fileDescriptor).st_size }.getOrDefault(-1L)
        when {
            statSize >= 0L -> statSize
            pfd.statSize >= 0L -> pfd.statSize
            else -> 0L
        }
    }

    override fun isOpen(): Boolean = open

    @Synchronized
    override fun position(): Long {
        ensureOpen()
        return logicalPosition
    }

    @Synchronized
    override fun position(newPosition: Long): SeekableByteChannel {
        ensureOpen()
        if (newPosition < 0L) {
            throw IllegalArgumentException("Posizione negativa: $newPosition")
        }
        logicalPosition = newPosition
        return this
    }

    override fun size(): Long {
        ensureOpen()
        return cachedSize
    }

    @Synchronized
    override fun read(dst: ByteBuffer): Int {
        ensureOpen()
        if (!dst.hasRemaining()) return 0
        if (cachedSize > 0L && logicalPosition >= cachedSize) return -1

        return try {
            val readBytes = if (dst.hasArray()) {
                val arr = dst.array()
                val off = dst.arrayOffset() + dst.position()
                val len = dst.remaining()
                val n = Os.pread(pfd.fileDescriptor, arr, off, len, logicalPosition)
                if (n > 0) {
                    dst.position(dst.position() + n)
                }
                n
            } else {
                val temp = ByteArray(min(dst.remaining(), 64 * 1024))
                val n = Os.pread(pfd.fileDescriptor, temp, 0, temp.size, logicalPosition)
                if (n > 0) {
                    dst.put(temp, 0, n)
                }
                n
            }

            when {
                readBytes < 0 -> -1
                readBytes == 0 -> -1
                else -> {
                    logicalPosition += readBytes
                    readBytes
                }
            }
        } catch (e: ErrnoException) {
            if (e.errno == OsConstants.ESPIPE) {
                throw IOException(
                    "Il provider SAF selezionato non supporta l'accesso diretto al file (usa una cartella nella memoria del dispositivo o scheda SD).",
                    e,
                )
            }
            throw IOException("Errore I/O durante la lettura SAF (errno=${e.errno})", e)
        }
    }

    override fun write(src: ByteBuffer): Int = throw NonWritableChannelException()

    override fun truncate(size: Long): SeekableByteChannel = throw NonWritableChannelException()

    @Synchronized
    override fun close() {
        if (!open) return
        open = false
        if (closePfdOnClose) {
            runCatching { pfd.close() }
        }
    }

    private fun ensureOpen() {
        if (!open) throw ClosedChannelException()
    }
}
