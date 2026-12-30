package com.grimorio.engine.image

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Fast 100% offline margin auto-cropper for scanned Manga, Comics, and PDFs.
 *
 * Uses a single bulk [Bitmap.getPixels] copy instead of thousands of per-pixel JNI `getPixel()` calls,
 * trimming dead uniform white/black margins up to [MAX_CROP_PER_SIDE_FRACTION] per edge while keeping
 * a safe [BREATHING_PADDING_FRACTION] padding around artwork and speech bubbles.
 */
object MarginAutoCropper {

    private const val LUM_TOLERANCE = 24
    private const val NOISE_ALLOWANCE = 0.015f
    private const val MAX_CROP_PER_SIDE_FRACTION = 0.20f
    private const val MIN_MEANINGFUL_CROP_FRACTION = 0.025f
    private const val BREATHING_PADDING_FRACTION = 0.012f

    fun cropIfMarginsDetected(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 96 || h < 96) return source

        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val stepX = max(1, w / 160)
        val stepY = max(1, h / 220)
        val bgLum = estimateBorderLuminance(pixels, w, h, stepX, stepY)
        // Only trim near-white (>= 215) or near-black (<= 40) scanner margins
        if (bgLum in 41..214) return source

        val maxCropX = (w * MAX_CROP_PER_SIDE_FRACTION).roundToInt()
        val maxCropY = (h * MAX_CROP_PER_SIDE_FRACTION).roundToInt()

        var top = 0
        while (top < maxCropY && isRowMargin(pixels, top, w, stepX, bgLum)) {
            top += stepY
        }

        var bottom = h - 1
        while (h - 1 - bottom < maxCropY && isRowMargin(pixels, bottom, w, stepX, bgLum)) {
            bottom -= stepY
        }

        var left = 0
        while (left < maxCropX && isColMargin(pixels, left, top, bottom, w, stepY, bgLum)) {
            left += stepX
        }

        var right = w - 1
        while (w - 1 - right < maxCropX && isColMargin(pixels, right, top, bottom, w, stepY, bgLum)) {
            right -= stepX
        }

        val padX = (w * BREATHING_PADDING_FRACTION).roundToInt()
        val padY = (h * BREATHING_PADDING_FRACTION).roundToInt()

        val finalLeft = max(0, left - padX)
        val finalTop = max(0, top - padY)
        val finalRight = min(w, right + 1 + padX)
        val finalBottom = min(h, bottom + 1 + padY)

        val croppedW = finalRight - finalLeft
        val croppedH = finalBottom - finalTop
        if (croppedW <= w * 0.5f || croppedH <= h * 0.5f) return source

        val horizGain = (w - croppedW).toFloat() / w.toFloat()
        val vertGain = (h - croppedH).toFloat() / h.toFloat()
        if (horizGain < MIN_MEANINGFUL_CROP_FRACTION && vertGain < MIN_MEANINGFUL_CROP_FRACTION) {
            return source
        }

        return runCatching {
            val cropped = Bitmap.createBitmap(source, finalLeft, finalTop, croppedW, croppedH)
            if (cropped !== source) {
                source.recycle()
            }
            cropped
        }.getOrDefault(source)
    }

    private fun estimateBorderLuminance(pixels: IntArray, w: Int, h: Int, stepX: Int, stepY: Int): Int {
        var sum = 0L
        var count = 0
        val bottomRowOff = (h - 1) * w
        var x = 0
        while (x < w) {
            sum += pixelLum(pixels[x])
            sum += pixelLum(pixels[bottomRowOff + x])
            count += 2
            x += stepX * 2
        }
        var y = 0
        while (y < h) {
            val rowOff = y * w
            sum += pixelLum(pixels[rowOff])
            sum += pixelLum(pixels[rowOff + w - 1])
            count += 2
            y += stepY * 2
        }
        return if (count > 0) (sum / count).toInt() else 128
    }

    private fun isRowMargin(pixels: IntArray, y: Int, w: Int, stepX: Int, bgLum: Int): Boolean {
        var nonBg = 0
        var samples = 0
        val rowOff = y * w
        var x = 0
        while (x < w) {
            samples++
            if (abs(pixelLum(pixels[rowOff + x]) - bgLum) > LUM_TOLERANCE) nonBg++
            x += stepX
        }
        return samples > 0 && nonBg <= samples * NOISE_ALLOWANCE
    }

    private fun isColMargin(pixels: IntArray, x: Int, y0: Int, y1: Int, w: Int, stepY: Int, bgLum: Int): Boolean {
        var nonBg = 0
        var samples = 0
        var y = y0
        while (y <= y1) {
            samples++
            if (abs(pixelLum(pixels[y * w + x]) - bgLum) > LUM_TOLERANCE) nonBg++
            y += stepY
        }
        return samples > 0 && nonBg <= samples * NOISE_ALLOWANCE
    }

    private fun pixelLum(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }
}
