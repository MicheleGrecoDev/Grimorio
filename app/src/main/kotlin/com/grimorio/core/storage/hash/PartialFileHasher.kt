package com.grimorio.core.storage.hash

import android.os.ParcelFileDescriptor
import com.grimorio.core.storage.saf.PfdSeekableByteChannel
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.security.MessageDigest

/**
 * Computes a deterministic Partial File Hash (`SHA-256` over `first 64KB + last 64KB + fileSize`)
 * via GC-safe [PfdSeekableByteChannel] (`Os.pread`) without copying or reading the full file.
 */
class PartialFileHasher {

    fun compute(pfd: ParcelFileDescriptor, fallbackSize: Long = 0L): String {
        val channel = PfdSeekableByteChannel(pfd, closePfdOnClose = false)
        val fileSize = channel.size().takeIf { it > 0L } ?: fallbackSize.coerceAtLeast(0L)
        val digest = MessageDigest.getInstance("SHA-256")

        val sizeBytes = ByteBuffer.allocate(Long.SIZE_BYTES).putLong(fileSize).array()
        digest.update(sizeBytes)

        if (fileSize > 0L) {
            val headLen = minOf(CHUNK_SIZE_BYTES.toLong(), fileSize).toInt()
            updateDigestFromChannel(channel, digest, offset = 0L, length = headLen)

            if (fileSize > CHUNK_SIZE_BYTES) {
                val tailOffset = (fileSize - CHUNK_SIZE_BYTES).coerceAtLeast(0L)
                val tailLen = (fileSize - tailOffset).toInt()
                updateDigestFromChannel(channel, digest, offset = tailOffset, length = tailLen)
            }
        }

        return digest.digest().toHexString()
    }

    private fun updateDigestFromChannel(
        channel: SeekableByteChannel,
        digest: MessageDigest,
        offset: Long,
        length: Int,
    ) {
        val buffer = ByteBuffer.allocate(length)
        channel.position(offset)
        while (buffer.hasRemaining()) {
            val read = channel.read(buffer)
            if (read <= 0) break
        }
        buffer.flip()
        digest.update(buffer)
    }

    private fun ByteArray.toHexString(): String {
        val chars = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[v ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }

    companion object {
        private const val CHUNK_SIZE_BYTES = 64 * 1024 // 64 KB
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
