package com.grimorio.core.metadata

import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.ParsedMetadata
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SeekableByteChannel
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

data class MobiRecordSlice(
    val offset: Long,
    val length: Int,
)

data class ParsedMobiBook(
    val title: String,
    val author: String?,
    val coverRecordIndex: Int?,
    val firstImageIndex: Int,
    val recordSlices: List<MobiRecordSlice>,
    val htmlText: String,
)

/**
 * 100% offline parser for DRM-free `.mobi` (PalmDOC / MOBI6) and `.azw3` (Kindle Format 8 / KF8
 * standalone & combo) ebooks operating directly over a read-only SAF [SeekableByteChannel].
 *
 * Supports:
 * - Fast header-only metadata extraction (`EXTH` tags 503/100 + MOBI Full Name + PDB fallback).
 * - Fast single-record cover extraction (`EXTH` 201/202 + `firstImageIndex` magic-byte scan).
 * - Uncompressed (`1`), PalmDOC LZ77 (`2`), and HUFF/CDIC (`17480`) text decompression with
 *   `extraDataFlags` trailing-byte stripping and KF8 `BOUNDARY` (`EXTH` 121) section resolution.
 */
class MobiAzw3Parser {

    private data class SectionHeader(
        val sectionRecord0Index: Int,
        val compression: Int,
        val textRecordCount: Int,
        val encryptionType: Int,
        val mobiVersion: Int,
        val charset: Charset,
        val title: String,
        val author: String?,
        val firstImageIndex: Int,
        val coverOffsetExth: Int?,
        val thumbOffsetExth: Int?,
        val kf8BoundaryRecord: Int?,
        val extraDataFlags: Int,
        val huffRecordIndex: Int,
        val huffRecordCount: Int,
    )

    fun parseMetadata(channel: SeekableByteChannel): ParsedMetadata? = runCatching {
        val (pdbName, slices) = readPdbRecordTable(channel) ?: return null
        val primary = parseSectionHeader(channel, slices, record0Index = 0, fallbackTitle = pdbName) ?: return null
        if (primary.encryptionType != 0) return null

        val effective = resolveKf8SectionIfPresent(channel, slices, primary, pdbName) ?: primary
        ParsedMetadata(
            title = effective.title.ifBlank { primary.title }.trim(),
            author = effective.author ?: primary.author,
            suggestedCategory = BookCategory.BOOK,
        )
    }.getOrNull()

    fun extractCoverBytes(channel: SeekableByteChannel): ByteArray? = runCatching {
        val (pdbName, slices) = readPdbRecordTable(channel) ?: return null
        val primary = parseSectionHeader(channel, slices, record0Index = 0, fallbackTitle = pdbName) ?: return null
        if (primary.encryptionType != 0) return null
        val coverIdx = resolveCoverRecordIndex(channel, slices, primary) ?: return null
        readRecordBytes(channel, slices, coverIdx)?.takeIf { isSupportedImageMagic(it) }
    }.getOrNull()

    fun openBookContent(channel: SeekableByteChannel): ParsedMobiBook {
        val (pdbName, slices) = readPdbRecordTable(channel)
            ?: throw IOException("Intestazione PalmDB non valida per il file MOBI/AZW3.")

        val primary = parseSectionHeader(channel, slices, record0Index = 0, fallbackTitle = pdbName)
            ?: throw IOException("Record 0 MOBI/AZW3 mancante o corrotto.")

        if (primary.encryptionType != 0) {
            throw IOException("Questo ebook MOBI/AZW3 è protetto da DRM e non può essere aperto.")
        }

        val activeSection = resolveKf8SectionIfPresent(channel, slices, primary, pdbName) ?: primary
        if (activeSection.encryptionType != 0) {
            throw IOException("Questo ebook AZW3 (KF8) è protetto da DRM e non può essere aperto.")
        }

        val effectiveFirstImage = when {
            primary.firstImageIndex in 1 until slices.size -> primary.firstImageIndex
            activeSection.firstImageIndex in 1 until slices.size -> activeSection.firstImageIndex
            else -> -1
        }
        val coverIdx = resolveCoverRecordIndex(channel, slices, primary)
            ?: if (activeSection !== primary) resolveCoverRecordIndex(channel, slices, activeSection) else null

        val huffDecoder = if (activeSection.compression == COMPRESSION_HUFF_CDIC) {
            buildHuffCdicDecoder(channel, slices, activeSection)
                ?: throw IOException("Tabelle di compressione HUFF/CDIC non valide nel file MOBI/AZW3.")
        } else {
            null
        }

        val rawTextOut = ByteArrayOutputStream(minOf(slices.size * 4096, 8 * 1024 * 1024))
        val firstTextRec = activeSection.sectionRecord0Index + 1
        val lastTextRec = (activeSection.sectionRecord0Index + activeSection.textRecordCount)
            .coerceAtMost(slices.lastIndex)

        for (recIdx in firstTextRec..lastTextRec) {
            val rawRecord = readRecordBytes(channel, slices, recIdx) ?: continue
            if (rawRecord.isEmpty()) continue
            val trimmedLen = computeTrimmedRecordLength(rawRecord, activeSection.extraDataFlags)
            if (trimmedLen <= 0) continue

            val decompressed = when (activeSection.compression) {
                COMPRESSION_NONE -> rawRecord.copyOfRange(0, trimmedLen)
                COMPRESSION_PALMDOC -> decompressPalmDocLz77(rawRecord, trimmedLen)
                COMPRESSION_HUFF_CDIC -> huffDecoder!!.decompress(rawRecord, trimmedLen)
                else -> throw IOException("Tipo di compressione MOBI/AZW3 non supportato (${activeSection.compression}).")
            }
            rawTextOut.write(decompressed)
        }

        val decodedHtml = String(rawTextOut.toByteArray(), activeSection.charset)
        if (decodedHtml.isBlank()) {
            throw IOException("Nessun contenuto testuale leggibile trovato nell'ebook MOBI/AZW3.")
        }

        return ParsedMobiBook(
            title = activeSection.title.ifBlank { primary.title }.trim(),
            author = activeSection.author ?: primary.author,
            coverRecordIndex = coverIdx,
            firstImageIndex = effectiveFirstImage,
            recordSlices = slices,
            htmlText = decodedHtml,
        )
    }

    fun readImageRecord(
        channel: SeekableByteChannel,
        slices: List<MobiRecordSlice>,
        recordIndex: Int,
    ): ByteArray? {
        if (recordIndex !in slices.indices) return null
        return readRecordBytes(channel, slices, recordIndex)?.takeIf { isSupportedImageMagic(it) }
    }

    private fun resolveKf8SectionIfPresent(
        channel: SeekableByteChannel,
        slices: List<MobiRecordSlice>,
        primary: SectionHeader,
        fallbackTitle: String,
    ): SectionHeader? {
        if (primary.mobiVersion >= 8) return primary
        val boundary = primary.kf8BoundaryRecord ?: return null
        val candidateRec0 = when {
            boundary in 1 until (slices.size - 1) && isBoundaryMagic(channel, slices, boundary) -> boundary + 1
            boundary in 1 until slices.size -> boundary
            else -> return null
        }
        return parseSectionHeader(channel, slices, record0Index = candidateRec0, fallbackTitle = fallbackTitle)
            ?.takeIf { it.textRecordCount > 0 }
    }

    private fun isBoundaryMagic(
        channel: SeekableByteChannel,
        slices: List<MobiRecordSlice>,
        recordIndex: Int,
    ): Boolean {
        val bytes = readRecordBytes(channel, slices, recordIndex, maxBytes = 16) ?: return false
        if (bytes.size < 8) return false
        return String(bytes, 0, 8, StandardCharsets.US_ASCII) == "BOUNDARY"
    }

    private fun resolveCoverRecordIndex(
        channel: SeekableByteChannel,
        slices: List<MobiRecordSlice>,
        header: SectionHeader,
    ): Int? {
        val baseImg = header.firstImageIndex
        if (baseImg in 1 until slices.size) {
            val preferredOffsets = listOfNotNull(header.coverOffsetExth, header.thumbOffsetExth)
            for (off in preferredOffsets) {
                if (off >= 0) {
                    val idx = baseImg + off
                    val probe = readRecordBytes(channel, slices, idx, maxBytes = 16)
                    if (probe != null && isSupportedImageMagic(probe)) {
                        return idx
                    }
                }
            }
            // Fallback: inspect first few image records starting at firstImageIndex
            val maxProbe = minOf(slices.lastIndex, baseImg + 8)
            for (idx in baseImg..maxProbe) {
                val probe = readRecordBytes(channel, slices, idx, maxBytes = 16)
                if (probe != null && isSupportedImageMagic(probe)) {
                    return idx
                }
            }
        }
        return null
    }

    private fun readPdbRecordTable(channel: SeekableByteChannel): Pair<String, List<MobiRecordSlice>>? {
        val totalSize = channel.size()
        if (totalSize < 86L) return null

        val headerBytes = readExactAt(channel, 0L, 78) ?: return null
        val typeCreator = String(headerBytes, 60, 8, StandardCharsets.US_ASCII)
        if (typeCreator != "BOOKMOBI" && typeCreator != "TEXtREAd") {
            return null
        }

        val rawNameEnd = (0 until 32).firstOrNull { headerBytes[it] == 0.toByte() } ?: 32
        val pdbName = String(headerBytes, 0, rawNameEnd, StandardCharsets.UTF_8)
            .replace('_', ' ')
            .trim()

        val numRecords = readUInt16BE(headerBytes, 76)
        if (numRecords < 2 || 78L + numRecords * 8L > totalSize) return null

        val tableBytes = readExactAt(channel, 78L, numRecords * 8) ?: return null
        val offsets = LongArray(numRecords) { idx ->
            readUInt32BE(tableBytes, idx * 8)
        }

        val slices = ArrayList<MobiRecordSlice>(numRecords)
        for (i in 0 until numRecords) {
            val start = offsets[i]
            val end = if (i + 1 < numRecords) offsets[i + 1] else totalSize
            val len = (end - start).coerceIn(0L, MAX_SINGLE_RECORD_BYTES.toLong()).toInt()
            if (start < 0L || start > totalSize) return null
            slices.add(MobiRecordSlice(offset = start, length = len))
        }
        return pdbName to slices
    }

    private fun parseSectionHeader(
        channel: SeekableByteChannel,
        slices: List<MobiRecordSlice>,
        record0Index: Int,
        fallbackTitle: String,
    ): SectionHeader? {
        val rec0 = readRecordBytes(channel, slices, record0Index) ?: return null
        if (rec0.size < 16) return null

        val compression = readUInt16BE(rec0, 0)
        val textRecordCount = readUInt16BE(rec0, 8)
        val encryptionType = readUInt16BE(rec0, 12)

        val hasMobiMagic = rec0.size >= 36 &&
            String(rec0, 16, 4, StandardCharsets.US_ASCII) == "MOBI"

        if (!hasMobiMagic) {
            return SectionHeader(
                sectionRecord0Index = record0Index,
                compression = compression,
                textRecordCount = textRecordCount,
                encryptionType = encryptionType,
                mobiVersion = 1,
                charset = StandardCharsets.ISO_8859_1,
                title = fallbackTitle,
                author = null,
                firstImageIndex = -1,
                coverOffsetExth = null,
                thumbOffsetExth = null,
                kf8BoundaryRecord = null,
                extraDataFlags = 0,
                huffRecordIndex = -1,
                huffRecordCount = 0,
            )
        }

        val mobiHeaderLen = readUInt32BE(rec0, 20).toInt()
        val textEncoding = readUInt32BE(rec0, 28).toInt()
        val mobiVersion = if (rec0.size >= 40) readUInt32BE(rec0, 36).toInt() else 6
        val charset = when (textEncoding) {
            65001 -> StandardCharsets.UTF_8
            1252 -> runCatching { Charset.forName("windows-1252") }.getOrDefault(StandardCharsets.ISO_8859_1)
            else -> StandardCharsets.UTF_8
        }

        val fullNameOffset = if (rec0.size >= 88) readUInt32BE(rec0, 84).toInt() else 0
        val fullNameLength = if (rec0.size >= 92) readUInt32BE(rec0, 88).toInt() else 0
        val mobiFullName = if (
            fullNameOffset > 0 &&
            fullNameLength in 1..512 &&
            fullNameOffset + fullNameLength <= rec0.size
        ) {
            String(rec0, fullNameOffset, fullNameLength, charset).trim('\u0000', ' ', '\t', '\r', '\n')
        } else {
            ""
        }

        val rawFirstImg = if (rec0.size >= 112) readUInt32BE(rec0, 108) else 0xFFFFFFFFL
        val resolvedFirstImg = if (rawFirstImg in 1L until slices.size.toLong()) {
            (record0Index + rawFirstImg.toInt()).takeIf { it in slices.indices } ?: rawFirstImg.toInt()
        } else {
            -1
        }

        val huffIdx = if (rec0.size >= 116) readUInt32BE(rec0, 112).toInt() else -1
        val huffCnt = if (rec0.size >= 120) readUInt32BE(rec0, 116).toInt() else 0

        val exthFlags = if (rec0.size >= 132) readUInt32BE(rec0, 128).toInt() else 0
        val extraDataFlags = if (mobiHeaderLen >= 244 && rec0.size >= 244) {
            readUInt16BE(rec0, 242)
        } else {
            0
        }

        var exthTitle: String? = null
        val exthAuthors = ArrayList<String>()
        var coverOff: Int? = null
        var thumbOff: Int? = null
        var kf8Boundary: Int? = null

        val exthStart = 16 + mobiHeaderLen
        if ((exthFlags and 0x40) != 0 && exthStart + 12 <= rec0.size &&
            String(rec0, exthStart, 4, StandardCharsets.US_ASCII) == "EXTH"
        ) {
            val exthCount = readUInt32BE(rec0, exthStart + 8).toInt()
            var cursor = exthStart + 12
            var parsed = 0
            while (parsed < exthCount && cursor + 8 <= rec0.size) {
                val recType = readUInt32BE(rec0, cursor).toInt()
                val recLen = readUInt32BE(rec0, cursor + 4).toInt()
                if (recLen < 8 || cursor + recLen > rec0.size) break
                val payloadLen = recLen - 8
                val payloadOff = cursor + 8

                when (recType) {
                    100 -> {
                        val a = String(rec0, payloadOff, payloadLen, charset).trim('\u0000', ' ')
                        if (a.isNotBlank()) exthAuthors.add(a)
                    }
                    503 -> {
                        val t = String(rec0, payloadOff, payloadLen, charset).trim('\u0000', ' ')
                        if (t.isNotBlank()) exthTitle = t
                    }
                    201 -> if (payloadLen == 4) {
                        val v = readUInt32BE(rec0, payloadOff)
                        if (v < slices.size.toLong()) coverOff = v.toInt()
                    }
                    202 -> if (payloadLen == 4) {
                        val v = readUInt32BE(rec0, payloadOff)
                        if (v < slices.size.toLong()) thumbOff = v.toInt()
                    }
                    121 -> if (payloadLen == 4) {
                        val v = readUInt32BE(rec0, payloadOff)
                        if (v in 1L until slices.size.toLong()) kf8Boundary = v.toInt()
                    }
                }
                cursor += recLen
                parsed++
            }
        }

        val bestTitle = exthTitle?.takeIf { it.isNotBlank() }
            ?: mobiFullName.takeIf { it.isNotBlank() }
            ?: fallbackTitle

        return SectionHeader(
            sectionRecord0Index = record0Index,
            compression = compression,
            textRecordCount = textRecordCount,
            encryptionType = encryptionType,
            mobiVersion = mobiVersion,
            charset = charset,
            title = bestTitle,
            author = exthAuthors.distinct().joinToString(", ").takeIf { it.isNotBlank() },
            firstImageIndex = resolvedFirstImg,
            coverOffsetExth = coverOff,
            thumbOffsetExth = thumbOff,
            kf8BoundaryRecord = kf8Boundary,
            extraDataFlags = extraDataFlags,
            huffRecordIndex = if (huffIdx > 0) record0Index + huffIdx else -1,
            huffRecordCount = huffCnt,
        )
    }

    /**
     * Strips trailing extra-data fields appended to compressed PalmDOC records according
     * to `extraDataFlags` (bits 1..15 = variable-length trailing entries, bit 0 = multibyte overlap).
     */
    private fun computeTrimmedRecordLength(record: ByteArray, extraDataFlags: Int): Int {
        if (extraDataFlags == 0 || record.isEmpty()) return record.size
        var end = record.size

        var flags = extraDataFlags ushr 1
        while (flags != 0 && end > 0) {
            if ((flags and 1) != 0) {
                var size = 0
                var shift = 0
                var pos = end - 1
                while (pos >= 0 && shift < 28) {
                    val b = record[pos].toInt() and 0xFF
                    size = size or ((b and 0x7F) shl shift)
                    pos--
                    shift += 7
                    if ((b and 0x80) != 0) break
                }
                if (size in 1..end) {
                    end -= size
                }
            }
            flags = flags ushr 1
        }

        if ((extraDataFlags and 1) != 0 && end > 0) {
            val multibyteTrailing = (record[end - 1].toInt() and 0x03) + 1
            if (multibyteTrailing < end) {
                end -= multibyteTrailing
            }
        }
        return end.coerceAtLeast(0)
    }

    internal fun decompressPalmDocLz77(src: ByteArray, srcLen: Int = src.size): ByteArray {
        val out = ByteArrayOutputStream(srcLen * 2)
        // Maintain random-access history buffer for fast O(1) LZ77 back-references
        var buf = ByteArray(maxOf(4096, srcLen * 2))
        var outPos = 0

        fun ensureCapacity(extra: Int) {
            if (outPos + extra > buf.size) {
                buf = buf.copyOf(maxOf(buf.size * 2, outPos + extra))
            }
        }

        var i = 0
        while (i < srcLen) {
            val b = src[i].toInt() and 0xFF
            i++
            when {
                b == 0x00 -> {
                    ensureCapacity(1)
                    buf[outPos++] = 0
                }
                b in 0x01..0x08 -> {
                    val count = minOf(b, srcLen - i)
                    ensureCapacity(count)
                    System.arraycopy(src, i, buf, outPos, count)
                    outPos += count
                    i += count
                }
                b in 0x09..0x7F -> {
                    ensureCapacity(1)
                    buf[outPos++] = b.toByte()
                }
                b in 0x80..0xBF -> {
                    if (i >= srcLen) break
                    val b2 = src[i].toInt() and 0xFF
                    i++
                    val pair = ((b shl 8) or b2) and 0x3FFF
                    val distance = pair ushr 3
                    val length = (pair and 0x07) + 3
                    if (distance in 1..outPos) {
                        ensureCapacity(length)
                        var srcIdx = outPos - distance
                        repeat(length) {
                            buf[outPos++] = buf[srcIdx++]
                        }
                    }
                }
                else -> {
                    // 0xC0..0xFF: ' ' followed by (b xor 0x80)
                    ensureCapacity(2)
                    buf[outPos++] = ' '.code.toByte()
                    buf[outPos++] = (b xor 0x80).toByte()
                }
            }
        }
        out.write(buf, 0, outPos)
        return out.toByteArray()
    }

    private class HuffCdicDecoder(
        private val dict1: IntArray,
        private val minCodes: LongArray,
        private val maxCodes: LongArray,
        private val slices: List<Pair<ByteArray, IntArray>>,
        private val entryBits: Int,
    ) {
        fun decompress(data: ByteArray, length: Int): ByteArray {
            val out = ByteArrayOutputStream(4096)
            decodeBits(data, length, out, depth = 0)
            return out.toByteArray()
        }

        private fun decodeBits(data: ByteArray, length: Int, out: ByteArrayOutputStream, depth: Int) {
            if (depth > 32 || length <= 0) return
            val totalBits = length * 8
            var bitPos = 0

            while (bitPos < totalBits) {
                val x = read32BitsAt(data, length, bitPos)
                val top8 = (x ushr 24).toInt() and 0xFF
                val d1 = dict1[top8]
                var codeLen = d1 and 0x1F
                if (codeLen == 0) break
                var maxCode = (d1 ushr 8).toLong()
                val term = (d1 and 0x80) != 0
                var code = x ushr (32 - codeLen)

                if (!term) {
                    while (codeLen < 32 && code < minCodes[codeLen]) {
                        codeLen++
                        code = x ushr (32 - codeLen)
                    }
                    maxCode = maxCodes[codeLen]
                }

                bitPos += codeLen
                if (bitPos > totalBits) break

                val r = (maxCode - code).toInt()
                val sliceIdx = r ushr entryBits
                val entryIdx = r and ((1 shl entryBits) - 1)
                val slice = slices.getOrNull(sliceIdx) ?: break
                if (entryIdx !in slice.second.indices) break

                val off = slice.second[entryIdx]
                val cdicBytes = slice.first
                if (off + 2 > cdicBytes.size) break
                val blenField = ((cdicBytes[off].toInt() and 0xFF) shl 8) or (cdicBytes[off + 1].toInt() and 0xFF)
                val sliceLen = blenField and 0x7FFF
                val isLeaf = (blenField and 0x8000) != 0
                if (off + 2 + sliceLen > cdicBytes.size) break

                if (isLeaf) {
                    out.write(cdicBytes, off + 2, sliceLen)
                } else {
                    val nested = cdicBytes.copyOfRange(off + 2, off + 2 + sliceLen)
                    decodeBits(nested, nested.size, out, depth + 1)
                }
            }
        }

        private fun read32BitsAt(data: ByteArray, length: Int, bitPos: Int): Long {
            val byteIdx = bitPos ushr 3
            val bitOff = bitPos and 7
            var acc = 0L
            for (k in 0..4) {
                val b = if (byteIdx + k < length) (data[byteIdx + k].toLong() and 0xFFL) else 0L
                acc = (acc shl 8) or b
            }
            return (acc ushr (8 - bitOff)) and 0xFFFFFFFFL
        }
    }

    private fun buildHuffCdicDecoder(
        channel: SeekableByteChannel,
        slices: List<MobiRecordSlice>,
        header: SectionHeader,
    ): HuffCdicDecoder? = runCatching {
        if (header.huffRecordIndex < 0 || header.huffRecordCount < 2) return null
        val huffRec = readRecordBytes(channel, slices, header.huffRecordIndex) ?: return null
        if (huffRec.size < 24 || String(huffRec, 0, 4, StandardCharsets.US_ASCII) != "HUFF") return null

        val off1 = readUInt32BE(huffRec, 16).toInt()
        val off2 = readUInt32BE(huffRec, 20).toInt()
        if (off1 + 256 * 4 > huffRec.size || off2 + 64 * 4 > huffRec.size) return null

        val dict1 = IntArray(256) { idx ->
            ByteBuffer.wrap(huffRec, off1 + idx * 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        }
        val minCodes = LongArray(33)
        val maxCodes = LongArray(33)
        maxCodes[0] = 0L
        for (codelen in 1..32) {
            val base = off2 + (codelen - 1) * 8
            if (base + 8 <= huffRec.size) {
                minCodes[codelen] = readUInt32BE(huffRec, base)
                maxCodes[codelen] = readUInt32BE(huffRec, base + 4)
            }
        }

        var entryBits = 0
        val cdicSlices = ArrayList<Pair<ByteArray, IntArray>>()
        for (k in 1 until header.huffRecordCount) {
            val cdic = readRecordBytes(channel, slices, header.huffRecordIndex + k) ?: continue
            if (cdic.size < 16 || String(cdic, 0, 4, StandardCharsets.US_ASCII) != "CDIC") continue
            val numEntries = readUInt32BE(cdic, 8).toInt()
            val bits = readUInt32BE(cdic, 12).toInt()
            if (entryBits == 0) entryBits = bits
            val countInRecord = minOf(1 shl bits, numEntries - cdicSlices.size * (1 shl bits))
                .coerceAtMost((cdic.size - 16) / 2)
            if (countInRecord <= 0) continue
            val offsets = IntArray(countInRecord) { idx ->
                16 + readUInt16BE(cdic, 16 + idx * 2)
            }
            cdicSlices.add(cdic to offsets)
        }
        if (entryBits <= 0 || cdicSlices.isEmpty()) return null
        HuffCdicDecoder(dict1, minCodes, maxCodes, cdicSlices, entryBits)
    }.getOrNull()

    private fun readRecordBytes(
        channel: SeekableByteChannel,
        slices: List<MobiRecordSlice>,
        index: Int,
        maxBytes: Int = MAX_SINGLE_RECORD_BYTES,
    ): ByteArray? {
        val slice = slices.getOrNull(index) ?: return null
        val toRead = minOf(slice.length, maxBytes)
        if (toRead <= 0) return ByteArray(0)
        return readExactAt(channel, slice.offset, toRead)
    }

    private fun readExactAt(channel: SeekableByteChannel, offset: Long, length: Int): ByteArray? {
        if (length <= 0) return ByteArray(0)
        val out = ByteArray(length)
        val buf = ByteBuffer.wrap(out)
        channel.position(offset)
        while (buf.hasRemaining()) {
            val r = channel.read(buf)
            if (r <= 0) break
        }
        return if (buf.position() == length) out else out.copyOf(buf.position()).takeIf { it.isNotEmpty() }
    }

    companion object {
        const val COMPRESSION_NONE = 1
        const val COMPRESSION_PALMDOC = 2
        const val COMPRESSION_HUFF_CDIC = 17480
        private const val MAX_SINGLE_RECORD_BYTES = 16 * 1024 * 1024

        fun hasMobiMagic(header68Bytes: ByteArray): Boolean {
            if (header68Bytes.size < 68) return false
            val sig = String(header68Bytes, 60, 8, StandardCharsets.US_ASCII)
            return sig == "BOOKMOBI" || sig == "TEXtREAd"
        }

        internal fun isSupportedImageMagic(bytes: ByteArray): Boolean {
            if (bytes.size < 4) return false
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF
            // JPEG (FF D8 FF), PNG (89 50 4E 47), GIF (47 49 46 38), WEBP/RIFF (52 49 46 46), BMP (42 4D)
            return (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) ||
                (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) ||
                (b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38) ||
                (b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46) ||
                (b0 == 0x42 && b1 == 0x4D)
        }

        private fun readUInt16BE(bytes: ByteArray, offset: Int): Int =
            ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

        private fun readUInt32BE(bytes: ByteArray, offset: Int): Long =
            ((bytes[offset].toLong() and 0xFFL) shl 24) or
                ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
                ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
                (bytes[offset + 3].toLong() and 0xFFL)
    }
}
