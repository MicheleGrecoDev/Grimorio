package com.grimorio.engine.image

import android.graphics.Bitmap
import android.util.LruCache
import com.grimorio.engine.api.NormalizedRect
import com.grimorio.engine.api.ReaderEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max

/**
 * Offline panel ("vignette") detector: recursive XY-cut on a downscaled luminance map.
 *
 * 1. Background = mean luminance of the page border (white or black gutters). If the border is
 *    mid-grey the page is full-bleed art and no panels are returned.
 * 2. A row/column is a gutter when (almost) all its pixels match the background.
 * 3. Regions are split along gutters horizontally first (top→bottom), then vertically
 *    (left→right for LTR, right→left for RTL), recursively; leaves are trimmed to their content.
 *
 * Output is in reading order. Fewer than 2 panels → empty list (page shown normally).
 */
object PanelDetector {

    private const val BG_TOLERANCE = 28
    private const val MAX_NOISE_FRACTION = 0.01f
    private const val MIN_GAP_FRACTION = 0.012f
    private const val MIN_PANEL_FRACTION = 0.06f
    private const val MIN_AREA_FRACTION = 0.015f
    private const val MAX_DEPTH = 8

    fun detect(lum: IntArray, w: Int, h: Int, rtl: Boolean): List<NormalizedRect> {
        if (w < 32 || h < 32 || lum.size < w * h) return emptyList()
        val bg = borderLuminance(lum, w, h)
        if (bg in 70..185) return emptyList()

        val ctx = Ctx(lum, w, h, bg, rtl)
        val out = mutableListOf<IntArray>()
        split(ctx, 0, 0, w, h, 0, out)

        val minArea = MIN_AREA_FRACTION * w * h
        val panels = out
            .filter { (it[2] - it[0]) * (it[3] - it[1]) >= minArea }
            .map { NormalizedRect(it[0] / w.toFloat(), it[1] / h.toFloat(), it[2] / w.toFloat(), it[3] / h.toFloat()) }
        return if (panels.size >= 2) panels else emptyList()
    }

    private class Ctx(val lum: IntArray, val w: Int, val h: Int, val bg: Int, val rtl: Boolean) {
        fun isBg(x: Int, y: Int) = abs(lum[y * w + x] - bg) <= BG_TOLERANCE
        val minGapX = max(2, (w * MIN_GAP_FRACTION).toInt())
        val minGapY = max(2, (h * MIN_GAP_FRACTION).toInt())
        val minRunX = max(4, (w * MIN_PANEL_FRACTION).toInt())
        val minRunY = max(4, (h * MIN_PANEL_FRACTION).toInt())
    }

    private fun split(c: Ctx, x0: Int, y0: Int, x1: Int, y1: Int, depth: Int, out: MutableList<IntArray>) {
        if (x1 - x0 < 4 || y1 - y0 < 4) return

        val rows = runs(y0, y1, c.minGapY, c.minRunY) { y -> rowHasContent(c, y, x0, x1) }
        if (rows.isEmpty()) return
        if (depth < MAX_DEPTH && rows.size > 1) {
            rows.forEach { split(c, x0, it.first, x1, it.last + 1, depth + 1, out) }
            return
        }
        val ty0 = rows.first().first
        val ty1 = rows.last().last + 1

        val cols = runs(x0, x1, c.minGapX, c.minRunX) { x -> colHasContent(c, x, ty0, ty1) }
        if (cols.isEmpty()) return
        if (depth < MAX_DEPTH && cols.size > 1) {
            val ordered = if (c.rtl) cols.reversed() else cols
            ordered.forEach { split(c, it.first, ty0, it.last + 1, ty1, depth + 1, out) }
            return
        }
        out += intArrayOf(cols.first().first, ty0, cols.last().last + 1, ty1)
    }

    private fun rowHasContent(c: Ctx, y: Int, x0: Int, x1: Int): Boolean {
        var n = 0
        for (x in x0 until x1) if (!c.isBg(x, y)) n++
        return n > (x1 - x0) * MAX_NOISE_FRACTION
    }

    private fun colHasContent(c: Ctx, x: Int, y0: Int, y1: Int): Boolean {
        var n = 0
        for (y in y0 until y1) if (!c.isBg(x, y)) n++
        return n > (y1 - y0) * MAX_NOISE_FRACTION
    }

    /** Contiguous content runs separated by gaps >= [minGap]; runs shorter than [minRun] are noise. */
    private fun runs(start: Int, end: Int, minGap: Int, minRun: Int, content: (Int) -> Boolean): List<IntRange> {
        val result = mutableListOf<IntRange>()
        var runStart = -1
        var last = -1
        for (i in start until end) {
            if (!content(i)) continue
            if (runStart < 0) {
                runStart = i
            } else if (i - last - 1 >= minGap) {
                result += runStart..last
                runStart = i
            }
            last = i
        }
        if (runStart >= 0) result += runStart..last
        return result.filter { it.last - it.first + 1 >= minRun }
    }

    private fun borderLuminance(lum: IntArray, w: Int, h: Int): Int {
        val bx = max(1, w / 50)
        val by = max(1, h / 50)
        var sum = 0L
        var n = 0
        for (y in 0 until h) for (x in 0 until w) {
            if (x < bx || x >= w - bx || y < by || y >= h - by) {
                sum += lum[y * w + x]; n++
            }
        }
        return if (n > 0) (sum / n).toInt() else 255
    }
}

/** Renders a ≤400px bitmap in the background, runs [PanelDetector], and memoises per page. */
object PanelCache {
    private const val ANALYSIS_PX = 400
    private val cache = LruCache<String, List<NormalizedRect>>(128)

    suspend fun panelsFor(engine: ReaderEngine, documentKey: String, pageIndex: Int, rtl: Boolean): List<NormalizedRect> {
        val key = "$documentKey:$pageIndex:$rtl"
        cache.get(key)?.let { return it }
        val panels = runCatching {
            val bmp = engine.renderPage(pageIndex, ANALYSIS_PX, ANALYSIS_PX)
            withContext(Dispatchers.Default) { analyze(bmp, rtl) }
        }.getOrDefault(emptyList())
        cache.put(key, panels)
        return panels
    }

    private fun analyze(bmp: Bitmap, rtl: Boolean): List<NormalizedRect> {
        try {
            val w = bmp.width
            val h = bmp.height
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            val lum = IntArray(px.size) { i ->
                val p = px[i]
                (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
            }
            return PanelDetector.detect(lum, w, h, rtl)
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }
}
