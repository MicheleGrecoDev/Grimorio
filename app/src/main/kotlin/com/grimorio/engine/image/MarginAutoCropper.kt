package com.grimorio.engine.image

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Fast 100% offline margin auto-cropper for scanned Manga, Comics, and PDFs.
 *
 * Samples pixel luminance on a stride grid to locate uniform white or black page borders,
 * trims dead margins up to [MAX_CROP_PER_SIDE_FRACTION] per edge, and retains a comfortable
 * [BREATHING_PADDING_FRACTION] border so artwork and speech bubbles are never clipped.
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

        val stepX = max(1, w / 160)
        val stepY = max(1, h / 220)
        val bgLum = estimateBorderLuminance(source, w, h, stepX, stepY)
        // Only trim near-white (>= 215) or near-black (<= 40) scanner margins
        if (bgLum in 41..214) return source

        val maxCropX = (w * MAX_CROP_PER_SIDE_FRACTION).roundToInt()
        val maxCropY = (h * MAX_CROP_PER_SIDE_FRACTION).roundToInt()

        var top = 0
        while (top < maxCropY && isRowMargin(source, top, w, stepX, bgLum)) {
            top += stepY
        }

        var bottom = h - 1
        while (h - 1 - bottom < maxCropY && isRowMargin(source, bottom, w, stepX, bgLum)) {
            bottom -= stepY
        }

        var left = 0
        while (left < maxCropX && isColMargin(source, left, top, bottom, stepY, bgLum)) {
            left += stepX
        }

        var right = w - 1
        while (w - 1 - right < maxCropX && isColMargin(source, right, top, bottom, stepY, bgLum)) {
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

    private fun estimateBorderLuminance(bmp: Bitmap, w: Int, h: Int, stepX: Int, stepY: Int): Int {
        var sum = 0L
        var count = 0
        var x = 0
        while (x < w) {
            sum += pixelLum(bmp.getPixel(x, 0))
            sum += pixelLum(bmp.getPixel(x, h - 1))
            count += 2
            x += stepX * 2
        }
        var y = 0
        while (y < h) {
            sum += pixelLum(bmp.getPixel(0, y))
            sum += pixelLum(bmp.getPixel(w - 1, y))
            count += 2
            y += stepY * 2
        }
        return if (count > 0) (sum / count).toInt() else 128
    }

    private fun isRowMargin(bmp: Bitmap, y: Int, w: Int, stepX: Int, bgLum: Int): Boolean {
        var nonBg = 0
        var samples = 0
        var x = 0
        while (x < w) {
            samples++
            if (abs(pixelLum(bmp.getPixel(x, y)) - bgLum) > LUM_TOLERANCE) nonBg++
            x += stepX
        }
        return samples > 0 && nonBg <= samples * NOISE_ALLOWANCE
    }

    private fun isColMargin(bmp: Bitmap, x: Int, y0: Int, y1: Int, stepY: Int, bgLum: Int): Boolean {
        var nonBg = 0
        var samples = 0
        var y = y0
        while (y <= y1) {
            samples++
            if (abs(pixelLum(bmp.getPixel(x, y)) - bgLum) > LUM_TOLERANCE) nonBg++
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
