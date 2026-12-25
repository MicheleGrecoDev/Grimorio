package com.grimorio.feature.wifidrop

import kotlin.math.abs

/**
 * 100% offline, zero-dependency ISO/IEC 18004 QR Code encoder (Byte Mode, ECC Level L, Versions 1..5).
 * Produces a boolean module matrix (`true` = dark module) ready to draw on a Jetpack Compose Canvas.
 */
object QrCodeGenerator {

    private data class VersionSpec(
        val version: Int,
        val totalDataCodewords: Int,
        val ecCodewordsPerBlock: Int,
        val alignmentCenters: IntArray,
    ) {
        val dimension: Int get() = 17 + version * 4
    }

    // ISO/IEC 18004 ECC Level L (single-block versions 1..5, covering up to 106 UTF-8 bytes)
    private val SPECS = listOf(
        VersionSpec(version = 1, totalDataCodewords = 19, ecCodewordsPerBlock = 7, alignmentCenters = intArrayOf()),
        VersionSpec(version = 2, totalDataCodewords = 34, ecCodewordsPerBlock = 10, alignmentCenters = intArrayOf(6, 18)),
        VersionSpec(version = 3, totalDataCodewords = 55, ecCodewordsPerBlock = 15, alignmentCenters = intArrayOf(6, 22)),
        VersionSpec(version = 4, totalDataCodewords = 80, ecCodewordsPerBlock = 20, alignmentCenters = intArrayOf(6, 26)),
        VersionSpec(version = 5, totalDataCodewords = 108, ecCodewordsPerBlock = 26, alignmentCenters = intArrayOf(6, 30)),
    )

    fun encode(text: String): Array<BooleanArray> {
        val payload = text.toByteArray(Charsets.UTF_8)
        // Byte mode overhead: 4-bit mode (0100) + 8-bit length + payload*8
        val neededBits = 4 + 8 + payload.size * 8
        val spec = SPECS.firstOrNull { it.totalDataCodewords * 8 >= neededBits }
            ?: throw IllegalArgumentException("Testo troppo lungo per QR offline (${payload.size} byte)")

        val dataCodewords = buildDataCodewords(payload, spec.totalDataCodewords)
        val ecCodewords = computeReedSolomonEcc(dataCodewords, spec.ecCodewordsPerBlock)
        val allCodewords = IntArray(dataCodewords.size + ecCodewords.size).apply {
            dataCodewords.copyInto(this, 0)
            ecCodewords.copyInto(this, dataCodewords.size)
        }

        val size = spec.dimension
        val baseModules = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        drawFunctionPatterns(spec, baseModules, isFunction)
        placeDataBits(allCodewords, baseModules, isFunction)

        // Choose optimal mask 0..7 minimizing ISO penalty score
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestMatrix: Array<BooleanArray>? = null

        for (mask in 0..7) {
            val candidate = Array(size) { r -> baseModules[r].clone() }
            applyMask(mask, candidate, isFunction)
            drawFormatBits(eccLevelBits = 0b01, mask = mask, modules = candidate, isFunction = isFunction)
            val penalty = computePenalty(candidate)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestMatrix = candidate
            }
        }

        return bestMatrix ?: baseModules.also {
            applyMask(bestMask, it, isFunction)
            drawFormatBits(0b01, bestMask, it, isFunction)
        }
    }

    private fun buildDataCodewords(payload: ByteArray, totalDataCodewords: Int): IntArray {
        val capacityBits = totalDataCodewords * 8
        val bits = ArrayList<Int>(capacityBits)

        fun appendBits(value: Int, len: Int) {
            for (i in len - 1 downTo 0) {
                bits.add((value ushr i) and 1)
            }
        }

        appendBits(0b0100, 4) // Byte mode indicator
        appendBits(payload.size, 8)
        for (b in payload) {
            appendBits(b.toInt() and 0xFF, 8)
        }

        // Terminator (up to 4 zeros)
        repeat(minOf(4, capacityBits - bits.size)) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)

        // Alternating pad bytes 0xEC, 0x11
        val padBytes = intArrayOf(0xEC, 0x11)
        var padIdx = 0
        while (bits.size < capacityBits) {
            appendBits(padBytes[padIdx % 2], 8)
            padIdx++
        }

        return IntArray(totalDataCodewords) { idx ->
            var byteVal = 0
            for (bit in 0 until 8) {
                byteVal = (byteVal shl 1) or bits[idx * 8 + bit]
            }
            byteVal
        }
    }

    private fun computeReedSolomonEcc(data: IntArray, degree: Int): IntArray {
        val generator = buildGeneratorPolynomial(degree)
        val remainder = IntArray(degree)
        for (b in data) {
            val factor = b xor remainder[0]
            for (i in 0 until degree - 1) {
                remainder[i] = remainder[i + 1] xor gfMultiply(generator[i], factor)
            }
            remainder[degree - 1] = gfMultiply(generator[degree - 1], factor)
        }
        return remainder
    }

    private fun buildGeneratorPolynomial(degree: Int): IntArray {
        var poly = intArrayOf(1)
        var root = 1
        repeat(degree) {
            val next = IntArray(poly.size + 1)
            for (i in poly.indices) {
                next[i] = next[i] xor poly[i]
                next[i + 1] = next[i + 1] xor gfMultiply(poly[i], root)
            }
            poly = next
            root = gfMultiply(root, 0x02)
        }
        // Drop leading x^degree coefficient (always 1)
        return poly.copyOfRange(1, poly.size)
    }

    private fun gfMultiply(x: Int, y: Int): Int {
        var a = x
        var b = y
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((b ushr i) and 1) * a)
        }
        return z and 0xFF
    }

    private fun drawFunctionPatterns(
        spec: VersionSpec,
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
    ) {
        val size = spec.dimension

        fun setFunction(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                modules[y][x] = dark
                isFunction[y][x] = true
            }
        }

        // Timing patterns
        for (i in 0 until size) {
            setFunction(6, i, i % 2 == 0)
            setFunction(i, 6, i % 2 == 0)
        }

        // 3 Finder patterns + white separators
        fun drawFinder(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val dist = maxOf(abs(dx), abs(dy))
                    setFunction(cx + dx, cy + dy, dist != 2 && dist != 4)
                }
            }
        }
        drawFinder(3, 3)
        drawFinder(size - 4, 3)
        drawFinder(3, size - 4)

        // Alignment patterns (version >= 2)
        val centers = spec.alignmentCenters
        for (ay in centers) {
            for (ax in centers) {
                val overlapsFinder = (ax == 6 && ay == 6) ||
                    (ax == 6 && ay == centers.last()) ||
                    (ax == centers.last() && ay == 6)
                if (overlapsFinder) continue
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        setFunction(ax + dx, ay + dy, maxOf(abs(dx), abs(dy)) != 1)
                    }
                }
            }
        }

        // Reserve format info bits + dark module
        drawFormatBits(0b01, 0, modules, isFunction)
    }

    private fun drawFormatBits(
        eccLevelBits: Int,
        mask: Int,
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
    ) {
        val size = modules.size
        val data = (eccLevelBits shl 3) or mask
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        fun setFmt(x: Int, y: Int, bitIndex: Int) {
            modules[y][x] = ((bits ushr bitIndex) and 1) != 0
            isFunction[y][x] = true
        }

        // Top-left around finder
        for (i in 0..5) setFmt(8, i, i)
        setFmt(8, 7, 6)
        setFmt(8, 8, 7)
        setFmt(7, 8, 8)
        for (i in 9..14) setFmt(14 - i, 8, i)

        // Top-right & bottom-left
        for (i in 0..7) setFmt(size - 1 - i, 8, i)
        for (i in 8..14) setFmt(8, size - 15 + i, i)

        // Always-dark module
        modules[size - 8][8] = true
        isFunction[size - 8][8] = true
    }

    private fun placeDataBits(
        codewords: IntArray,
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
    ) {
        val size = modules.size
        var bitIdx = 0
        val totalBits = codewords.size * 8

        var right = size - 1
        var upward = true
        while (right >= 1) {
            if (right == 6) right = 5 // Skip vertical timing column
            for (step in 0 until size) {
                val y = if (upward) size - 1 - step else step
                for (j in 0..1) {
                    val x = right - j
                    if (!isFunction[y][x]) {
                        val dark = if (bitIdx < totalBits) {
                            ((codewords[bitIdx ushr 3] ushr (7 - (bitIdx and 7))) and 1) != 0
                        } else {
                            false
                        }
                        modules[y][x] = dark
                        bitIdx++
                    }
                }
            }
            upward = !upward
            right -= 2
        }
    }

    private fun applyMask(
        mask: Int,
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
    ) {
        val size = modules.size
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (isFunction[y][x]) continue
                val invert = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (y / 2 + x / 3) % 2 == 0
                    5 -> (x * y) % 2 + (x * y) % 3 == 0
                    6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
                    else -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
                }
                if (invert) modules[y][x] = !modules[y][x]
            }
        }
    }

    private fun computePenalty(modules: Array<BooleanArray>): Int {
        val size = modules.size
        var penalty = 0

        // Rule 1: runs of >= 5 identical modules in rows/cols
        for (y in 0 until size) {
            var runColor = modules[y][0]
            var runLen = 1
            for (x in 1 until size) {
                if (modules[y][x] == runColor) {
                    runLen++
                    if (runLen == 5) penalty += 3 else if (runLen > 5) penalty += 1
                } else {
                    runColor = modules[y][x]
                    runLen = 1
                }
            }
        }
        for (x in 0 until size) {
            var runColor = modules[0][x]
            var runLen = 1
            for (y in 1 until size) {
                if (modules[y][x] == runColor) {
                    runLen++
                    if (runLen == 5) penalty += 3 else if (runLen > 5) penalty += 1
                } else {
                    runColor = modules[y][x]
                    runLen = 1
                }
            }
        }

        // Rule 2: 2x2 solid blocks
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = modules[y][x]
                if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) {
                    penalty += 3
                }
            }
        }
        return penalty
    }
}
