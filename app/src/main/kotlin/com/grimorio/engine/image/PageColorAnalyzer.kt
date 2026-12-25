package com.grimorio.engine.image

import android.graphics.Bitmap
import android.util.LruCache
import com.grimorio.engine.api.ReaderEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Detects black & white pages from a tiny (64x64) thumbnail so Smart Dark Mode can invert
 * manga pages while leaving colour covers/plates untouched.
 *
 * A page is monochrome when almost no pixel is "really coloured": yellowed paper (low chroma)
 * and JPEG noise do not count, a coloured illustration always has several percent of saturated pixels.
 */
object PageColorAnalyzer {

    private const val MIN_CHROMA = 60          // max(rgb) - min(rgb), 0..255
    private const val MIN_SATURATION = 0.35f   // HSV saturation of a "coloured" pixel
    private const val MIN_VALUE = 0.15f        // ignore near-black pixels (saturation unstable)
    private const val MAX_COLORFUL_FRACTION = 0.02f

    /** Average HSV saturation, exposed for diagnostics. */
    fun meanSaturation(pixels: IntArray): Float {
        if (pixels.isEmpty()) return 0f
        var sum = 0f
        for (p in pixels) sum += saturation(p)
        return sum / pixels.size
    }

    fun isMonochrome(pixels: IntArray): Boolean {
        if (pixels.isEmpty()) return true
        var colorful = 0
        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            if (max - min >= MIN_CHROMA && max / 255f >= MIN_VALUE && saturation(p) >= MIN_SATURATION) colorful++
        }
        return colorful.toFloat() / pixels.size < MAX_COLORFUL_FRACTION
    }

    private fun saturation(p: Int): Float {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        val max = maxOf(r, g, b)
        if (max == 0) return 0f
        return (max - minOf(r, g, b)).toFloat() / max
    }
}

/** Renders the 64x64 sample once per page and memoises the verdict. */
object PageColorCache {
    private const val SAMPLE_PX = 64
    private val cache = LruCache<String, Boolean>(256)

    suspend fun isMonochrome(engine: ReaderEngine, documentKey: String, pageIndex: Int): Boolean {
        val key = "$documentKey:$pageIndex"
        cache.get(key)?.let { return it }
        val verdict = runCatching {
            val bmp = engine.renderPage(pageIndex, SAMPLE_PX, SAMPLE_PX)
            withContext(Dispatchers.Default) { analyze(bmp) }
        }.getOrDefault(false) // on failure: keep original colours
        cache.put(key, verdict)
        return verdict
    }

    private fun analyze(bmp: Bitmap): Boolean {
        try {
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            return PageColorAnalyzer.isMonochrome(px)
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }
}
