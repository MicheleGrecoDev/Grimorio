package com.grimorio.engine.comic

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import com.grimorio.core.model.util.NaturalSortComparator
import com.grimorio.core.model.util.isArchiveImageEntry
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/**
 * Native NDK/JNI `libarchive` reader operating directly over a seekable read-only SAF
 * [ParcelFileDescriptor] (`archive_read_open_fd` with native C `lseek` + `read`) without
 * unpacking the entire archive to temporary disk storage.
 *
 * Supports `.cbr` (both RAR4 and RAR5!), `.cb7` (7-Zip LZMA/LZMA2/BCJ/PPMd/BZip2), and
 * non-standard `.cbz`/`.zip` codecs (Zstd/LZMA/BZip2).
 */
object LibArchiveSafReader {

    private const val READ_BLOCK_SIZE = 64L * 1024L
    private const val CHUNK_BUFFER_BYTES = 64 * 1024
    private const val MAX_SINGLE_ENTRY_BYTES = 64 * 1024 * 1024

    /**
     * Lists all valid image entry pathnames inside [pfd], sorted deterministically
     * with [NaturalSortComparator]. Skips entry payloads via native `lseek`.
     */
    fun listSortedImagePaths(pfd: ParcelFileDescriptor): List<String> {
        val rawPaths = ArrayList<String>()
        withOpenArchive(pfd) { archivePtr ->
            while (true) {
                val entryPtr = Archive.readNextHeader(archivePtr)
                if (entryPtr == 0L) break

                if (ArchiveEntry.isEncrypted(entryPtr)) {
                    throw IOException("Questo archivio è protetto da password e non può essere aperto.")
                }

                if (isRegularFile(entryPtr)) {
                    val rawName = resolvePathname(entryPtr)
                    val normalized = rawName.replace('\\', '/')
                    if (normalized.isNotBlank() && isArchiveImageEntry(normalized)) {
                        rawPaths.add(rawName)
                    }
                }
                Archive.readDataSkip(archivePtr)
            }
        }

        return rawPaths
            .distinct()
            .sortedWith { a, b ->
                NaturalSortComparator.compare(
                    a.replace('\\', '/'),
                    b.replace('\\', '/'),
                )
            }
    }

    /**
     * Extracts one or more wanted entries (mapped from raw pathname -> pageIndex) in a single
     * forward pass, stopping immediately once all requested entries have been read.
     */
    fun extractEntries(
        pfd: ParcelFileDescriptor,
        wantedRawPathsToIndex: Map<String, Int>,
    ): Map<Int, ByteArray> {
        if (wantedRawPathsToIndex.isEmpty()) return emptyMap()
        val extracted = HashMap<Int, ByteArray>(wantedRawPathsToIndex.size)
        val directBuf = ByteBuffer.allocateDirect(CHUNK_BUFFER_BYTES)
        val transferArray = ByteArray(CHUNK_BUFFER_BYTES)

        withOpenArchive(pfd) { archivePtr ->
            while (extracted.size < wantedRawPathsToIndex.size) {
                val entryPtr = Archive.readNextHeader(archivePtr)
                if (entryPtr == 0L) break

                val rawName = resolvePathname(entryPtr)
                val targetIdx = wantedRawPathsToIndex[rawName]
                if (targetIdx == null || !isRegularFile(entryPtr)) {
                    Archive.readDataSkip(archivePtr)
                    continue
                }

                if (ArchiveEntry.isEncrypted(entryPtr)) {
                    throw IOException("Questo archivio è protetto da password e non può essere aperto.")
                }

                val declaredSize = if (ArchiveEntry.sizeIsSet(entryPtr)) {
                    ArchiveEntry.size(entryPtr).coerceIn(1024L, 16L * 1024L * 1024L).toInt()
                } else {
                    128 * 1024
                }
                val out = ByteArrayOutputStream(declaredSize)
                while (true) {
                    directBuf.clear()
                    Archive.readData(archivePtr, directBuf)
                    val bytesRead = directBuf.position()
                    if (bytesRead <= 0) break
                    if (out.size() + bytesRead > MAX_SINGLE_ENTRY_BYTES) {
                        throw IOException("Immagine nell'archivio troppo grande (> 64 MB).")
                    }
                    directBuf.flip()
                    directBuf.get(transferArray, 0, bytesRead)
                    out.write(transferArray, 0, bytesRead)
                }
                extracted[targetIdx] = out.toByteArray()
            }
        }
        return extracted
    }

    /**
     * Extracts the first sorted image bytes (cover) and total image page count from [pfd].
     */
    fun extractFirstSortedImageAndCount(pfd: ParcelFileDescriptor): Pair<ByteArray?, Int?> {
        val sortedPaths = listSortedImagePaths(pfd)
        if (sortedPaths.isEmpty()) return null to null
        val firstPath = sortedPaths.first()
        val extracted = extractEntries(pfd, mapOf(firstPath to 0))[0]
        return extracted to sortedPaths.size
    }

    /**
     * Extracts the first archive entry matching [predicate] (e.g. `ComicInfo.xml`), or `null` if absent.
     */
    fun extractFirstMatchingEntry(
        pfd: ParcelFileDescriptor,
        maxBytes: Int = 2 * 1024 * 1024,
        predicate: (normalizedPath: String) -> Boolean,
    ): ByteArray? {
        val directBuf = ByteBuffer.allocateDirect(16 * 1024)
        val transferArray = ByteArray(16 * 1024)
        var foundBytes: ByteArray? = null

        withOpenArchive(pfd) { archivePtr ->
            while (foundBytes == null) {
                val entryPtr = Archive.readNextHeader(archivePtr)
                if (entryPtr == 0L) break

                if (!isRegularFile(entryPtr) || ArchiveEntry.isEncrypted(entryPtr)) {
                    Archive.readDataSkip(archivePtr)
                    continue
                }

                val normalized = resolvePathname(entryPtr).replace('\\', '/')
                if (!predicate(normalized)) {
                    Archive.readDataSkip(archivePtr)
                    continue
                }

                val out = ByteArrayOutputStream(8192)
                var overflow = false
                while (true) {
                    directBuf.clear()
                    Archive.readData(archivePtr, directBuf)
                    val bytesRead = directBuf.position()
                    if (bytesRead <= 0) break
                    if (out.size() + bytesRead > maxBytes) {
                        overflow = true
                        break
                    }
                    directBuf.flip()
                    directBuf.get(transferArray, 0, bytesRead)
                    out.write(transferArray, 0, bytesRead)
                }
                if (!overflow) {
                    foundBytes = out.toByteArray()
                }
                break
            }
        }
        return foundBytes
    }

    private inline fun <R> withOpenArchive(
        pfd: ParcelFileDescriptor,
        block: (archivePtr: Long) -> R,
    ): R {
        return ParcelFileDescriptor.dup(pfd.fileDescriptor).use { dup ->
            // dup() shares the POSIX file description offset; rewind to 0 before libarchive inspects headers
            runCatching { Os.lseek(dup.fileDescriptor, 0L, OsConstants.SEEK_SET) }
            val archivePtr = try {
                Archive.readNew()
            } catch (e: ArchiveException) {
                throw IOException("Impossibile inizializzare il motore nativo libarchive.", e)
            }

            try {
                Archive.readSupportFilterAll(archivePtr)
                Archive.readSupportFormatAll(archivePtr)
                Archive.readOpenFd(archivePtr, dup.fd, READ_BLOCK_SIZE)
                block(archivePtr)
            } catch (e: ArchiveException) {
                throw IOException(
                    "Archivio CBR/CB7 corrotto o formato non supportato (${e.localizedMessage ?: "errore libarchive"}).",
                    e,
                )
            } finally {
                runCatching { Archive.readFree(archivePtr) }
            }
        }
    }

    private fun isRegularFile(entryPtr: Long): Boolean {
        val ft = ArchiveEntry.filetype(entryPtr) and ArchiveEntry.AE_IFMT
        return ft != ArchiveEntry.AE_IFDIR
    }

    private fun resolvePathname(entryPtr: Long): String {
        val utf8 = ArchiveEntry.pathnameUtf8(entryPtr)
        if (!utf8.isNullOrEmpty()) return utf8
        val raw = ArchiveEntry.pathname(entryPtr) ?: return ""
        return String(raw, StandardCharsets.UTF_8)
    }
}
