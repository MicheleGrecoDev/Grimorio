package com.grimorio.engine.pdf

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater
import kotlin.math.abs

/**
 * Pure-Kotlin 100% offline PDF content-stream text extractor operating over a read-only
 * [SeekableByteChannel]. Used on Android 8–14 (API 26–34) and as fallback whenever native
 * `PdfRenderer.Page.getTextContents()` (API 35+) is unavailable.
 *
 * Supports:
 * - Uncompressed and `/FlateDecode` streams (zlib & raw deflate), including `/ObjStm` object streams.
 * - Hierarchical `/Pages` -> `/Kids` traversal with `/Resources` `/Font` inheritance.
 * - `/ToUnicode` CMap decoding (`beginbfchar` / `beginbfrange`) plus UTF-16BE / WinAnsi fallback.
 * - `BT ... ET` text operators (`Tj`, `TJ`, `'`, `"`, `Td`, `TD`, `Tm`, `T*`).
 */
class PdfOfflineTextExtractor(
    private val channel: SeekableByteChannel,
) {
    private data class PdfObjSlice(
        val dictHeader: String,
        val streamBytes: ByteArray?,
    )

    private data class PageEntry(
        val objNum: Int,
        val inheritedResourcesDict: String?,
    )

    private var indexedObjects: Map<Int, PdfObjSlice>? = null
    private var orderedPages: List<PageEntry>? = null
    private val fontCMapCache = HashMap<Int, Map<Int, String>>()

    @Synchronized
    fun extractPageParagraphs(pageIndex: Int): List<String> {
        ensureIndexed()
        val pages = orderedPages ?: return emptyList()
        val entry = pages.getOrNull(pageIndex) ?: return emptyList()
        val objs = indexedObjects ?: return emptyList()
        val pageObj = objs[entry.objNum] ?: return emptyList()

        val fontMap = resolvePageFonts(pageObj.dictHeader, entry.inheritedResourcesDict, objs)
        val contentStreams = resolvePageContentStreams(pageObj.dictHeader, pageObj.streamBytes, objs)
        if (contentStreams.isEmpty()) return emptyList()

        val combinedText = StringBuilder()
        for (stream in contentStreams) {
            val piece = parseContentStreamText(stream, fontMap)
            if (piece.isNotBlank()) {
                if (combinedText.isNotEmpty()) combinedText.append('\n')
                combinedText.append(piece)
            }
        }

        return normalizeIntoParagraphs(combinedText.toString())
    }

    private fun ensureIndexed() {
        if (indexedObjects != null) return
        val fileSize = runCatching { channel.size() }.getOrDefault(0L)
        if (fileSize <= 16L || fileSize > MAX_PARSEABLE_PDF_BYTES) {
            indexedObjects = emptyMap()
            orderedPages = emptyList()
            return
        }

        val rawBytes = ByteArray(fileSize.toInt())
        channel.position(0L)
        val buf = ByteBuffer.wrap(rawBytes)
        while (buf.hasRemaining()) {
            val r = channel.read(buf)
            if (r <= 0) break
        }

        val latin = String(rawBytes, StandardCharsets.ISO_8859_1)
        val map = HashMap<Int, PdfObjSlice>()

        for (match in TOP_LEVEL_OBJ_REGEX.findAll(latin)) {
            val objNum = match.groupValues[1].toIntOrNull() ?: continue
            val bodyStart = match.range.last + 1
            val endIdx = latin.indexOf("endobj", bodyStart)
            if (endIdx <= bodyStart) continue

            val streamKeywordIdx = findStreamKeyword(latin, bodyStart, endIdx)
            if (streamKeywordIdx < 0) {
                val dict = latin.substring(bodyStart, endIdx).trim()
                map[objNum] = PdfObjSlice(dictHeader = dict, streamBytes = null)
            } else {
                val dict = latin.substring(bodyStart, streamKeywordIdx).trim()
                var dataStart = streamKeywordIdx + 6
                if (dataStart < endIdx && rawBytes[dataStart] == '\r'.code.toByte()) dataStart++
                if (dataStart < endIdx && rawBytes[dataStart] == '\n'.code.toByte()) dataStart++

                val endStreamIdx = latin.lastIndexOf("endstream", endIdx)
                if (endStreamIdx > dataStart && !NON_TEXT_STREAM_REGEX.containsMatchIn(dict)) {
                    var dataEnd = endStreamIdx
                    if (dataEnd > dataStart && rawBytes[dataEnd - 1] == '\n'.code.toByte()) dataEnd--
                    if (dataEnd > dataStart && rawBytes[dataEnd - 1] == '\r'.code.toByte()) dataEnd--
                    val rawSlice = rawBytes.copyOfRange(dataStart, dataEnd)
                    val decoded = decodeStreamIfNeeded(dict, rawSlice)
                    map[objNum] = PdfObjSlice(dictHeader = dict, streamBytes = decoded)
                } else {
                    map[objNum] = PdfObjSlice(dictHeader = dict, streamBytes = null)
                }
            }
        }

        // Unpack PDF 1.5+ compressed Object Streams (/Type /ObjStm)
        val objStms = map.values.filter { OBJ_STM_TYPE_REGEX.containsMatchIn(it.dictHeader) && it.streamBytes != null }
        for (stm in objStms) {
            val firstOffset = FIRST_INT_REGEX.find(stm.dictHeader)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: continue
            val count = N_INT_REGEX.find(stm.dictHeader)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: continue
            val data = stm.streamBytes ?: continue
            if (firstOffset <= 0 || firstOffset > data.size) continue
            val headerStr = String(data, 0, firstOffset, StandardCharsets.ISO_8859_1)
            val nums = INT_TOKEN_REGEX.findAll(headerStr).mapNotNull { it.value.toIntOrNull() }.toList()
            val pairs = ArrayList<Pair<Int, Int>>(count)
            var i = 0
            while (i + 1 < nums.size && pairs.size < count) {
                pairs.add(nums[i] to (firstOffset + nums[i + 1]))
                i += 2
            }
            for (idx in pairs.indices) {
                val (innerObjNum, startOff) = pairs[idx]
                val endOff = if (idx + 1 < pairs.size) pairs[idx + 1].second else data.size
                if (startOff in 0 until endOff && endOff <= data.size && !map.containsKey(innerObjNum)) {
                    val innerDict = String(data, startOff, endOff - startOff, StandardCharsets.ISO_8859_1).trim()
                    map[innerObjNum] = PdfObjSlice(dictHeader = innerDict, streamBytes = null)
                }
            }
        }

        indexedObjects = map
        orderedPages = buildPageList(map)
    }

    private fun findStreamKeyword(latin: String, start: Int, end: Int): Int {
        var idx = latin.indexOf("stream", start)
        while (idx in start until end) {
            val prevOk = idx == 0 || !latin[idx - 1].isLetter()
            val afterIdx = idx + 6
            val nextOk = afterIdx < end && (latin[afterIdx] == '\n' || latin[afterIdx] == '\r')
            if (prevOk && nextOk) return idx
            idx = latin.indexOf("stream", idx + 6)
        }
        return -1
    }

    private fun decodeStreamIfNeeded(dict: String, raw: ByteArray): ByteArray? {
        if (raw.isEmpty()) return raw
        val isFlate = FLATE_FILTER_REGEX.containsMatchIn(dict)
        if (!isFlate) return raw
        return inflateBytes(raw, nowrap = false) ?: inflateBytes(raw, nowrap = true)
    }

    private fun inflateBytes(raw: ByteArray, nowrap: Boolean): ByteArray? = runCatching {
        val inflater = Inflater(nowrap)
        try {
            inflater.setInput(raw)
            val out = ByteArrayOutputStream(minOf(raw.size * 3, 256 * 1024))
            val buf = ByteArray(8192)
            var guard = 0
            while (!inflater.finished() && guard < 2048) {
                guard++
                val count = inflater.inflate(buf)
                if (count > 0) {
                    out.write(buf, 0, count)
                } else if (inflater.needsInput() || inflater.needsDictionary()) {
                    break
                }
            }
            out.toByteArray().takeIf { it.isNotEmpty() }
        } finally {
            inflater.end()
        }
    }.getOrNull()

    private fun buildPageList(objs: Map<Int, PdfObjSlice>): List<PageEntry> {
        val catalogEntry = objs.entries.firstOrNull { CATALOG_TYPE_REGEX.containsMatchIn(it.value.dictHeader) }
        val rootPagesRef = catalogEntry?.let {
            PAGES_REF_REGEX.find(it.value.dictHeader)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }

        val result = ArrayList<PageEntry>()
        val visited = HashSet<Int>()

        fun walk(nodeNum: Int, inheritedRes: String?) {
            if (!visited.add(nodeNum)) return
            val obj = objs[nodeNum] ?: return
            val dict = obj.dictHeader
            val ownRes = extractResourcesDict(dict, objs) ?: inheritedRes
            if (PAGE_LEAF_TYPE_REGEX.containsMatchIn(dict)) {
                result.add(PageEntry(objNum = nodeNum, inheritedResourcesDict = ownRes))
                return
            }
            val kidsBlock = extractArrayContent(dict, "/Kids") ?: return
            for (refMatch in INDIRECT_REF_REGEX.findAll(kidsBlock)) {
                val childId = refMatch.groupValues[1].toIntOrNull() ?: continue
                walk(childId, ownRes)
            }
        }

        if (rootPagesRef != null) {
            walk(rootPagesRef, null)
        }
        if (result.isEmpty()) {
            objs.keys.sorted().forEach { num ->
                val obj = objs[num] ?: return@forEach
                if (PAGE_LEAF_TYPE_REGEX.containsMatchIn(obj.dictHeader)) {
                    val res = extractResourcesDict(obj.dictHeader, objs)
                    result.add(PageEntry(num, res))
                }
            }
        }
        return result
    }

    private fun extractResourcesDict(dict: String, objs: Map<Int, PdfObjSlice>): String? {
        val refMatch = RESOURCES_REF_REGEX.find(dict)
        if (refMatch != null) {
            val id = refMatch.groupValues[1].toIntOrNull()
            if (id != null) return objs[id]?.dictHeader
        }
        val idx = dict.indexOf("/Resources")
        if (idx >= 0) {
            return extractBalancedDict(dict, idx + 10)
        }
        return null
    }

    private fun resolvePageFonts(
        pageDict: String,
        inheritedResDict: String?,
        objs: Map<Int, PdfObjSlice>,
    ): Map<String, Map<Int, String>> {
        val resDict = extractResourcesDict(pageDict, objs) ?: inheritedResDict ?: return emptyMap()
        val fontSubDict = run {
            val refMatch = FONT_REF_REGEX.find(resDict)
            if (refMatch != null) {
                val id = refMatch.groupValues[1].toIntOrNull()
                if (id != null) objs[id]?.dictHeader else null
            } else {
                val fIdx = resDict.indexOf("/Font")
                if (fIdx >= 0) extractBalancedDict(resDict, fIdx + 5) else null
            }
        } ?: return emptyMap()

        val result = HashMap<String, Map<Int, String>>()
        for (m in FONT_ENTRY_REF_REGEX.findAll(fontSubDict)) {
            val fontTag = m.groupValues[1]
            val fontObjId = m.groupValues[2].toIntOrNull() ?: continue
            val cmap = fontCMapCache.getOrPut(fontObjId) {
                val fontObj = objs[fontObjId]
                val toUniId = fontObj?.let {
                    TO_UNICODE_REF_REGEX.find(it.dictHeader)?.groupValues?.getOrNull(1)?.toIntOrNull()
                }
                val cmapBytes = toUniId?.let { objs[it]?.streamBytes }
                if (cmapBytes != null) parseToUnicodeCMap(cmapBytes) else emptyMap()
            }
            result[fontTag] = cmap
        }
        return result
    }

    private fun parseToUnicodeCMap(bytes: ByteArray): Map<Int, String> {
        val text = String(bytes, StandardCharsets.ISO_8859_1)
        val map = HashMap<Int, String>()

        for (block in BFCHAR_BLOCK_REGEX.findAll(text)) {
            for (pair in HEX_PAIR_REGEX.findAll(block.groupValues[1])) {
                val src = pair.groupValues[1].toIntOrNull(16) ?: continue
                val dst = decodeUtf16Hex(pair.groupValues[2])
                if (dst.isNotEmpty()) map[src] = dst
            }
        }

        for (block in BFRANGE_BLOCK_REGEX.findAll(text)) {
            val lines = block.groupValues[1].lines()
            for (line in lines) {
                val arrayMatch = BFRANGE_ARRAY_REGEX.find(line)
                if (arrayMatch != null) {
                    val start = arrayMatch.groupValues[1].toIntOrNull(16) ?: continue
                    val end = arrayMatch.groupValues[2].toIntOrNull(16) ?: continue
                    val targets = HEX_TOKEN_REGEX.findAll(arrayMatch.groupValues[3]).map { it.groupValues[1] }.toList()
                    for (offset in 0..minOf(end - start, targets.lastIndex)) {
                        val dst = decodeUtf16Hex(targets[offset])
                        if (dst.isNotEmpty()) map[start + offset] = dst
                    }
                    continue
                }
                val rangeMatch = BFRANGE_SIMPLE_REGEX.find(line)
                if (rangeMatch != null) {
                    val start = rangeMatch.groupValues[1].toIntOrNull(16) ?: continue
                    val end = rangeMatch.groupValues[2].toIntOrNull(16) ?: continue
                    val baseTarget = rangeMatch.groupValues[3].toIntOrNull(16) ?: continue
                    if (end >= start && (end - start) <= 1024) {
                        for (offset in 0..(end - start)) {
                            val cp = baseTarget + offset
                            if (cp in 32..0x10FFFF) {
                                map[start + offset] = String(Character.toChars(cp))
                            }
                        }
                    }
                }
            }
        }
        return map
    }

    private fun decodeUtf16Hex(hex: String): String {
        val clean = hex.filterNot { it.isWhitespace() }
        if (clean.isEmpty() || clean.length % 2 != 0) return ""
        val bytes = ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return if (bytes.size >= 2 && bytes.size % 2 == 0) {
            String(bytes, StandardCharsets.UTF_16BE).replace("\u0000", "")
        } else {
            String(bytes, StandardCharsets.ISO_8859_1)
        }
    }

    private fun resolvePageContentStreams(
        pageDict: String,
        inlineStream: ByteArray?,
        objs: Map<Int, PdfObjSlice>,
    ): List<ByteArray> {
        if (inlineStream != null && inlineStream.isNotEmpty()) return listOf(inlineStream)
        val arrayBody = extractArrayContent(pageDict, "/Contents")
        if (arrayBody != null) {
            return INDIRECT_REF_REGEX.findAll(arrayBody)
                .mapNotNull { m -> m.groupValues[1].toIntOrNull()?.let { objs[it]?.streamBytes } }
                .filter { it.isNotEmpty() }
                .toList()
        }
        val singleRef = CONTENTS_REF_REGEX.find(pageDict)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val bytes = singleRef?.let { objs[it]?.streamBytes }
        return if (bytes != null && bytes.isNotEmpty()) listOf(bytes) else emptyList()
    }

    private fun parseContentStreamText(
        streamBytes: ByteArray,
        fontMap: Map<String, Map<Int, String>>,
    ): String {
        val s = String(streamBytes, StandardCharsets.ISO_8859_1)
        val out = StringBuilder()
        var activeCMap: Map<Int, String> = emptyMap()
        var lastTmY: Float? = null

        var i = 0
        val len = s.length
        val operandTokens = ArrayList<String>(8)

        fun decodeRawToken(token: String): String {
            if (token.startsWith("(") && token.endsWith(")")) {
                val rawBytes = unescapePdfLiteralBytes(token.substring(1, token.length - 1))
                return applyCMapOrFallback(rawBytes, activeCMap)
            }
            if (token.startsWith("<") && token.endsWith(">")) {
                val hex = token.substring(1, token.length - 1).filterNot { it.isWhitespace() }
                if (hex.isEmpty()) return ""
                val padded = if (hex.length % 2 == 0) hex else "${hex}0"
                val rawBytes = ByteArray(padded.length / 2) { idx ->
                    padded.substring(idx * 2, idx * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
                }
                return applyCMapOrFallback(rawBytes, activeCMap)
            }
            return ""
        }

        fun decodeTjArray(arrayToken: String): String {
            val sb = StringBuilder()
            var k = 1
            val end = arrayToken.length - 1
            while (k < end) {
                val ch = arrayToken[k]
                when {
                    ch.isWhitespace() -> k++
                    ch == '(' -> {
                        val litEnd = findClosingParen(arrayToken, k)
                        sb.append(decodeRawToken(arrayToken.substring(k, litEnd + 1)))
                        k = litEnd + 1
                    }
                    ch == '<' -> {
                        val hexEnd = arrayToken.indexOf('>', k + 1).takeIf { it > k } ?: (end - 1)
                        sb.append(decodeRawToken(arrayToken.substring(k, hexEnd + 1)))
                        k = hexEnd + 1
                    }
                    ch == '-' || ch == '+' || ch == '.' || ch.isDigit() -> {
                        val numStart = k
                        k++
                        while (k < end && (arrayToken[k].isDigit() || arrayToken[k] == '.')) k++
                        val kern = arrayToken.substring(numStart, k).toFloatOrNull() ?: 0f
                        if (kern < -165f && sb.isNotEmpty() && !sb.last().isWhitespace()) {
                            sb.append(' ')
                        }
                    }
                    else -> k++
                }
            }
            return sb.toString()
        }

        while (i < len) {
            val c = s[i]
            when {
                c.isWhitespace() -> i++
                c == '%' -> {
                    while (i < len && s[i] != '\n' && s[i] != '\r') i++
                }
                c == '(' -> {
                    val close = findClosingParen(s, i)
                    operandTokens.add(s.substring(i, close + 1))
                    i = close + 1
                }
                c == '<' && i + 1 < len && s[i + 1] == '<' -> {
                    i += 2
                }
                c == '>' && i + 1 < len && s[i + 1] == '>' -> {
                    i += 2
                }
                c == '<' -> {
                    val close = s.indexOf('>', i + 1).takeIf { it > i } ?: (len - 1)
                    operandTokens.add(s.substring(i, close + 1))
                    i = close + 1
                }
                c == '[' -> {
                    val close = findClosingBracket(s, i)
                    operandTokens.add(s.substring(i, close + 1))
                    i = close + 1
                }
                c == '/' -> {
                    val start = i
                    i++
                    while (i < len && !s[i].isWhitespace() && s[i] !in PDF_DELIMITERS) i++
                    operandTokens.add(s.substring(start, i))
                }
                else -> {
                    val start = i
                    while (i < len && !s[i].isWhitespace() && s[i] !in PDF_DELIMITERS) i++
                    val token = s.substring(start, i)
                    if (token.firstOrNull()?.let { it.isDigit() || it == '-' || it == '+' || it == '.' } == true) {
                        operandTokens.add(token)
                    } else {
                        // PDF Operator
                        when (token) {
                            "BT" -> {
                                lastTmY = null
                                if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
                            }
                            "ET" -> {
                                if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
                            }
                            "Tf" -> {
                                val fontName = operandTokens.firstOrNull { it.startsWith("/") }?.removePrefix("/")
                                if (fontName != null) {
                                    activeCMap = fontMap[fontName].orEmpty()
                                }
                            }
                            "Td", "TD" -> {
                                if (operandTokens.size >= 2) {
                                    val ty = operandTokens[operandTokens.size - 1].toFloatOrNull() ?: 0f
                                    val tx = operandTokens[operandTokens.size - 2].toFloatOrNull() ?: 0f
                                    if (abs(ty) > 1.5f) {
                                        if (abs(ty) > 18f) out.append("\n\n") else out.append('\n')
                                    } else if (tx > 4f && out.isNotEmpty() && !out.last().isWhitespace()) {
                                        out.append(' ')
                                    }
                                }
                            }
                            "Tm" -> {
                                if (operandTokens.size >= 6) {
                                    val newY = operandTokens[operandTokens.size - 1].toFloatOrNull()
                                    val prevY = lastTmY
                                    if (newY != null && prevY != null) {
                                        val dy = abs(newY - prevY)
                                        if (dy > 18f) {
                                            out.append("\n\n")
                                        } else if (dy > 2.5f) {
                                            out.append('\n')
                                        } else if (out.isNotEmpty() && !out.last().isWhitespace()) {
                                            out.append(' ')
                                        }
                                    }
                                    lastTmY = newY
                                }
                            }
                            "T*" -> out.append('\n')
                            "Tj" -> {
                                val strTok = operandTokens.lastOrNull()
                                if (strTok != null) out.append(decodeRawToken(strTok))
                            }
                            "'" -> {
                                out.append('\n')
                                val strTok = operandTokens.lastOrNull()
                                if (strTok != null) out.append(decodeRawToken(strTok))
                            }
                            "\"" -> {
                                out.append('\n')
                                val strTok = operandTokens.lastOrNull()
                                if (strTok != null) out.append(decodeRawToken(strTok))
                            }
                            "TJ" -> {
                                val arrTok = operandTokens.lastOrNull { it.startsWith("[") }
                                if (arrTok != null) out.append(decodeTjArray(arrTok))
                            }
                        }
                        operandTokens.clear()
                    }
                }
            }
        }
        return out.toString()
    }

    private fun applyCMapOrFallback(raw: ByteArray, cmap: Map<Int, String>): String {
        if (raw.isEmpty()) return ""
        if (cmap.isNotEmpty()) {
            val sb = StringBuilder()
            val hasTwoByteKeys = cmap.keys.any { it > 0xFF }
            if (hasTwoByteKeys && raw.size % 2 == 0) {
                var idx = 0
                while (idx + 1 < raw.size) {
                    val code = ((raw[idx].toInt() and 0xFF) shl 8) or (raw[idx + 1].toInt() and 0xFF)
                    val mapped = cmap[code]
                    if (mapped != null) {
                        sb.append(mapped)
                    } else if (code in 32..126) {
                        sb.append(code.toChar())
                    }
                    idx += 2
                }
                if (sb.isNotEmpty()) return sb.toString()
            }
            for (b in raw) {
                val code = b.toInt() and 0xFF
                val mapped = cmap[code]
                if (mapped != null) {
                    sb.append(mapped)
                } else if (code >= 32) {
                    sb.append(code.toChar())
                }
            }
            return sb.toString()
        }

        if (raw.size >= 2 && raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte()) {
            return String(raw, 2, raw.size - 2, StandardCharsets.UTF_16BE)
        }
        return String(raw, StandardCharsets.ISO_8859_1)
            .filter { it == '\n' || it == '\t' || it.code >= 32 }
    }

    private fun unescapePdfLiteralBytes(raw: String): ByteArray {
        val out = ByteArrayOutputStream(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                val next = raw[i + 1]
                when {
                    next == 'n' -> { out.write('\n'.code); i += 2 }
                    next == 'r' -> { out.write('\r'.code); i += 2 }
                    next == 't' -> { out.write('\t'.code); i += 2 }
                    next == 'b' -> { i += 2 }
                    next == 'f' -> { i += 2 }
                    next == '(' || next == ')' || next == '\\' -> { out.write(next.code); i += 2 }
                    next == '\r' -> {
                        i += if (i + 2 < raw.length && raw[i + 2] == '\n') 3 else 2
                    }
                    next == '\n' -> { i += 2 }
                    next in '0'..'7' -> {
                        var oct = "" + next
                        var step = 2
                        while (step <= 3 && i + step < raw.length && raw[i + step] in '0'..'7') {
                            oct += raw[i + step]
                            step++
                        }
                        out.write(oct.toInt(8) and 0xFF)
                        i += step
                    }
                    else -> { out.write(next.code); i += 2 }
                }
            } else {
                out.write(c.code and 0xFF)
                i++
            }
        }
        return out.toByteArray()
    }

    private fun findClosingParen(s: String, openIdx: Int): Int {
        var depth = 0
        var i = openIdx
        while (i < s.length) {
            val c = s[i]
            if (c == '\\') {
                i += 2
                continue
            }
            if (c == '(') depth++
            if (c == ')') {
                depth--
                if (depth <= 0) return i
            }
            i++
        }
        return s.lastIndex
    }

    private fun findClosingBracket(s: String, openIdx: Int): Int {
        var depth = 0
        var i = openIdx
        while (i < s.length) {
            when (s[i]) {
                '(' -> i = findClosingParen(s, i)
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth <= 0) return i
                }
            }
            i++
        }
        return s.lastIndex
    }

    private fun extractArrayContent(dict: String, key: String): String? {
        val idx = dict.indexOf(key)
        if (idx < 0) return null
        val bracketStart = dict.indexOf('[', idx + key.length)
        if (bracketStart < 0) return null
        val nextKeyCheck = dict.substring(idx + key.length, bracketStart)
        if (nextKeyCheck.contains('/')) return null
        val bracketEnd = findClosingBracket(dict, bracketStart)
        return if (bracketEnd > bracketStart) dict.substring(bracketStart + 1, bracketEnd) else null
    }

    private fun extractBalancedDict(s: String, fromIndex: Int): String? {
        val open = s.indexOf("<<", fromIndex)
        if (open < 0) return null
        var depth = 0
        var i = open
        while (i + 1 < s.length) {
            if (s[i] == '<' && s[i + 1] == '<') {
                depth++
                i += 2
                continue
            }
            if (s[i] == '>' && s[i + 1] == '>') {
                depth--
                i += 2
                if (depth <= 0) return s.substring(open, i)
                continue
            }
            i++
        }
        return s.substring(open)
    }

    companion object {
        private const val MAX_PARSEABLE_PDF_BYTES = 24L * 1024L * 1024L
        private const val PDF_DELIMITERS = "()<>[]{}/%"

        private val TOP_LEVEL_OBJ_REGEX = Regex("""(?m)(?:^|\s)(\d+)\s+\d+\s+obj\b""")
        private val NON_TEXT_STREAM_REGEX = Regex("""/Subtype\s*/Image\b|/Type\s*/XRef\b|/FontFile[23]?\b|/Filter\s*(?:\[\s*)?/(?:DCTDecode|JPXDecode|JBIG2Decode|CCITTFaxDecode)\b""")
        private val FLATE_FILTER_REGEX = Regex("""/Filter\s*(?:\[\s*)?/FlateDecode\b""")
        private val OBJ_STM_TYPE_REGEX = Regex("""/Type\s*/ObjStm\b""")
        private val CATALOG_TYPE_REGEX = Regex("""/Type\s*/Catalog\b""")
        private val PAGE_LEAF_TYPE_REGEX = Regex("""/Type\s*/Page\b(?!s)""")
        private val PAGES_REF_REGEX = Regex("""/Pages\s+(\d+)\s+\d+\s+R\b""")
        private val RESOURCES_REF_REGEX = Regex("""/Resources\s+(\d+)\s+\d+\s+R\b""")
        private val FONT_REF_REGEX = Regex("""/Font\s+(\d+)\s+\d+\s+R\b""")
        private val FONT_ENTRY_REF_REGEX = Regex("""/([A-Za-z0-9_.+-]+)\s+(\d+)\s+\d+\s+R\b""")
        private val TO_UNICODE_REF_REGEX = Regex("""/ToUnicode\s+(\d+)\s+\d+\s+R\b""")
        private val CONTENTS_REF_REGEX = Regex("""/Contents\s+(\d+)\s+\d+\s+R\b""")
        private val INDIRECT_REF_REGEX = Regex("""(\d+)\s+\d+\s+R\b""")
        private val FIRST_INT_REGEX = Regex("""/First\s+(\d+)\b""")
        private val N_INT_REGEX = Regex("""/N\s+(\d+)\b""")
        private val INT_TOKEN_REGEX = Regex("""\d+""")

        private val BFCHAR_BLOCK_REGEX = Regex("""beginbfchar([\s\S]*?)endbfchar""")
        private val BFRANGE_BLOCK_REGEX = Regex("""beginbfrange([\s\S]*?)endbfrange""")
        private val HEX_PAIR_REGEX = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f\s]+)>""")
        private val BFRANGE_SIMPLE_REGEX = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>""")
        private val BFRANGE_ARRAY_REGEX = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*\[([^\]]*)\]""")
        private val HEX_TOKEN_REGEX = Regex("""<([0-9A-Fa-f\s]+)>""")
        private val MULTI_SPACE_IN_LINE_REGEX = Regex("""[ \t]{2,}""")

        internal fun normalizeIntoParagraphs(rawText: String): List<String> {
            if (rawText.isBlank()) return emptyList()
            val cleaned = rawText
                .replace("\r\n", "\n")
                .replace('\r', '\n')

            val paragraphs = ArrayList<String>()
            val current = StringBuilder()

            for (rawLine in cleaned.lines()) {
                val line = rawLine.replace(MULTI_SPACE_IN_LINE_REGEX, " ").trim()
                if (line.isEmpty()) {
                    if (current.isNotEmpty()) {
                        paragraphs.add(current.toString().trim())
                        current.clear()
                    }
                    continue
                }
                if (current.isEmpty()) {
                    current.append(line)
                } else if (current.endsWith("-") && line.firstOrNull()?.isLowerCase() == true) {
                    current.setLength(current.length - 1)
                    current.append(line)
                } else {
                    current.append(' ').append(line)
                }
            }
            if (current.isNotEmpty()) {
                paragraphs.add(current.toString().trim())
            }
            return paragraphs.filter { it.isNotEmpty() }
        }
    }
}
