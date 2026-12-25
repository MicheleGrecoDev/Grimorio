package com.grimorio.engine.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelAndColorTest {

    private fun grid(w: Int, h: Int): IntArray {
        val px = IntArray(w * h) { 255 }
        fun box(x0: Int, y0: Int, x1: Int, y1: Int) {
            for (y in y0 until y1) for (x in x0 until x1) px[y * w + x] = 40
        }
        box(10, 10, 95, 95); box(105, 10, 190, 95)
        box(10, 105, 95, 190); box(105, 105, 190, 190)
        return px
    }

    @Test fun detectsFourPanels_ltr() {
        val p = PanelDetector.detect(grid(200, 200), 200, 200, rtl = false)
        assertEquals(4, p.size)
        assertTrue(p[0].left < 0.1f && p[0].top < 0.1f)      // top-left first
        assertTrue(p[1].left > 0.5f && p[1].top < 0.1f)      // then top-right
        assertTrue(p[2].left < 0.1f && p[2].top > 0.5f)      // bottom-left
    }

    @Test fun detectsFourPanels_rtl() {
        val p = PanelDetector.detect(grid(200, 200), 200, 200, rtl = true)
        assertEquals(4, p.size)
        assertTrue(p[0].left > 0.5f && p[0].top < 0.1f)      // top-right first
        assertTrue(p[1].left < 0.1f && p[1].top < 0.1f)
    }

    @Test fun fullBleedPageHasNoPanels() {
        val px = IntArray(200 * 200) { 128 }
        assertTrue(PanelDetector.detect(px, 200, 200, false).isEmpty())
    }

    @Test fun singlePanelReturnsEmpty() {
        val px = IntArray(200 * 200) { 255 }
        for (y in 20 until 180) for (x in 20 until 180) px[y * 200 + x] = 30
        assertTrue(PanelDetector.detect(px, 200, 200, false).isEmpty())
    }

    @Test fun monochromeDetection() {
        val bw = IntArray(4096) { if (it % 3 == 0) 0xFF202020.toInt() else 0xFFF2EAD0.toInt() } // yellowed scan
        assertTrue(PageColorAnalyzer.isMonochrome(bw))
        val color = IntArray(4096) { if (it % 4 == 0) 0xFFE02020.toInt() else 0xFF2060D0.toInt() }
        assertTrue(!PageColorAnalyzer.isMonochrome(color))
    }
}
