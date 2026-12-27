package com.lizard.errorpicker

import com.lizard.errorpicker.domain.redcircle.RedMaskThreshold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RedMaskThresholdTest {

    private fun px(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun build(vararg pairs: Pair<Int, Int>): IntArray {
        // pairs: (argb, count)
        val out = ArrayList<Int>()
        for ((c, n) in pairs) repeat(n) { out.add(c) }
        return out.toIntArray()
    }

    @Test
    fun grayImage_thresholdUsesLowerBound() {
        val hist = RedMaskThreshold.buildHistogramFromPixels(build(px(190, 190, 193) to 1000))
        // d = -3, mad = 0 → T = max(LOWER, -3) = 8
        assertEquals(RedMaskThreshold.LOWER, RedMaskThreshold.computeThreshold(hist))
    }

    @Test
    fun warmPaper_raisesThresholdAbovePaper() {
        // 暖色纸：d 中位 10、MAD 2 → T = 10 + 6*2 = 22
        val pixels = build(
            px(200, 190, 175) to 400, // d=10
            px(198, 190, 175) to 300, // d=8
            px(202, 190, 175) to 300  // d=12
        )
        val hist = RedMaskThreshold.buildHistogramFromPixels(pixels)
        val t = RedMaskThreshold.computeThreshold(hist)
        assertTrue("暖色纸 T 应被抬高到纸张红度之上: T=$t", t >= 22)
        // 暖色纸像素本身在自适应 T 下应判为“非红”
        assertTrue(!RedMaskThreshold.isRed(200, 190, 175, t))
    }

    @Test
    fun denseRedStrokes_thresholdStaysAtLowerBound() {
        // 背景灰(d=0) + 少量浓红(d=180)：中位/ MAD 均为 0 → T=下限
        val pixels = build(px(180, 180, 180) to 900, px(220, 40, 40) to 100)
        val hist = RedMaskThreshold.buildHistogramFromPixels(pixels)
        assertEquals(RedMaskThreshold.LOWER, RedMaskThreshold.computeThreshold(hist))
    }

    @Test
    fun isRed_boundaries() {
        val t = 8
        assertTrue("样例淡红墨迹(183,154,165,d=18)应为红", RedMaskThreshold.isRed(183, 154, 165, t))
        assertTrue(!RedMaskThreshold.isRed(190, 190, 193, t)) // 背景灰 d=-3
        assertTrue(!RedMaskThreshold.isRed(180, 180, 180, t)) // d=0
        assertEquals(18, RedMaskThreshold.redness(183, 154, 165))
        assertEquals(-3, RedMaskThreshold.redness(190, 190, 193))
    }

    @Test
    fun safetyValve_limitsMaskFraction() {
        // 30% 像素 d=15，70% 像素 d=-3 → 若 T=8 则占比 30%>20%，应被抬高
        val pixels = build(px(180, 165, 165) to 300, px(190, 193, 190) to 700)
        val hist = RedMaskThreshold.buildHistogramFromPixels(pixels)
        val t = RedMaskThreshold.computeThreshold(hist)
        assertTrue("安全阀应抬高阈值 > 15: T=$t", t > 15)
        assertTrue("掩膜占比应被压回 ≤20%", RedMaskThreshold.fractionAtLeast(hist, t) <= 0.20f)
    }

    @Test
    fun fractionAtLeast_basic() {
        val hist = RedMaskThreshold.buildHistogramFromPixels(build(px(190, 190, 193) to 50, px(220, 40, 40) to 50))
        // d 两桶：-3 与 180
        assertTrue(RedMaskThreshold.fractionAtLeast(hist, 8) in 0.49f..0.51f)
        assertTrue(RedMaskThreshold.fractionAtLeast(hist, 100) in 0.49f..0.51f)
        assertEquals(0f, RedMaskThreshold.fractionAtLeast(hist, 250), 1e-6f)
    }
}
