package com.lizard.errorpicker

import com.lizard.errorpicker.domain.redcircle.RedShapeClassifier
import com.lizard.errorpicker.domain.redcircle.RingMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class RedShapeClassifierTest {

    private fun grid(n: Int): BooleanArray = BooleanArray(n * n)

    /** 画一个 X（两条对角线） */
    private fun crossGrid(n: Int): BooleanArray {
        val g = grid(n)
        for (i in 0 until n) {
            g[i * n + i] = true
            g[i * n + (n - 1 - i)] = true
        }
        return g
    }

    /** 实心方块 */
    private fun filledGrid(n: Int): BooleanArray = BooleanArray(n * n) { true }

    /** 画一个细圆环（空心），occupies 整个网格边界 */
    private fun ringGrid(n: Int, radius: Float, thickness: Float): BooleanArray {
        val g = grid(n)
        val c = (n - 1) / 2f
        for (y in 0 until n) for (x in 0 until n) {
            val d = hypot(x - c, y - c)
            if (abs(d - radius) <= thickness / 2f) g[y * n + x] = true
        }
        return g
    }

    @Test
    fun lineCoverage_fullAndEmpty() {
        val n = 20
        val full = filledGrid(n)
        assertEquals(1f, RedShapeClassifier.lineCoverage(full, n, n, 0, 0, n - 1, n - 1), 1e-3f)
        val empty = grid(n)
        assertEquals(0f, RedShapeClassifier.lineCoverage(empty, n, n, 0, 0, n - 1, n - 1), 1e-3f)
    }

    @Test
    fun metrics_cross_hasHighDiagLowCenter() {
        val n = 40
        val m = RedShapeClassifier.metrics(crossGrid(n), n, n)
        assertTrue("diag1 高", m.diag1 >= 0.9f)
        assertTrue("diag2 高", m.diag2 >= 0.9f)
        assertTrue("横向中心线低", m.horiz <= 0.4f)
        assertTrue("竖向中心线低", m.vert <= 0.4f)
        assertTrue("solidity 偏低", m.solidity <= 0.65f)
        assertTrue("应判为叉", RedShapeClassifier.looksLikeCross(m))
        assertTrue("叉形得分应显著", RedShapeClassifier.crossScore(m) > 0.3f)
    }

    @Test
    fun metrics_filledSquare_isNotCross() {
        val n = 40
        val m = RedShapeClassifier.metrics(filledGrid(n), n, n)
        assertEquals(1f, m.solidity, 1e-3f)
        assertFalse("实心方块不应判为叉", RedShapeClassifier.looksLikeCross(m))
    }

    @Test
    fun looksLikeCross_rejectsThinDiagonalLine() {
        val n = 40
        val g = grid(n)
        for (i in 0 until n) g[i * n + i] = true
        val m = RedShapeClassifier.metrics(g, n, n)
        assertFalse(RedShapeClassifier.looksLikeCross(m))
    }

    // ---------------- 环形（空心圆）判据 ----------------

    @Test
    fun thinRing_looksLikeRing() {
        val n = 41
        val g = ringGrid(n, radius = 20f, thickness = 1.6f)
        val m = RedShapeClassifier.ringMetricsFromGrid(g, n, n, radiusRatio = 20f / 100f)
        assertTrue(
            "细环应为 ring: circ=${m.circularity} center=${m.centerCoverage} perimeter=${m.perimeterCoverage} aspect=${m.aspect}",
            RedShapeClassifier.looksLikeRing(m)
        )
        assertTrue("中心应为空心", m.centerCoverage <= 0.25f)
        assertTrue("周长应闭合", m.perimeterCoverage >= 0.55f)
    }

    @Test
    fun filledSquare_notRing() {
        val n = 41
        val m = RedShapeClassifier.ringMetricsFromGrid(filledGrid(n), n, n, radiusRatio = 0.2f)
        assertFalse("实心块不是环", RedShapeClassifier.looksLikeRing(m))
        assertTrue("实心块中心覆盖高", m.centerCoverage > 0.25f)
    }

    @Test
    fun jaggedStroke_notRing() {
        val n = 41
        val g = grid(n)
        // 手写状锯齿笔画（横向来回，粗 3px）
        for (x in 5 until 36) {
            val y = if ((x / 4) % 2 == 0) 12 else 28
            for (dy in 0..2) g[(y + dy) * n + x] = true
        }
        val m = RedShapeClassifier.ringMetricsFromGrid(g, n, n, radiusRatio = 0.1f)
        assertFalse("手写锯齿笔画不是环", RedShapeClassifier.looksLikeRing(m))
    }

    @Test
    fun diagonalLine_notRing() {
        val n = 41
        val g = grid(n)
        for (i in 0 until n) g[i * n + i] = true
        val m = RedShapeClassifier.ringMetricsFromGrid(g, n, n, radiusRatio = 0.2f)
        assertFalse("斜线不是环", RedShapeClassifier.looksLikeRing(m))
    }

    @Test
    fun extremeAspect_notRing() {
        val m = RingMetrics(circularity = 0.9f, fillRatio = 0.2f, aspect = 3.0f, centerCoverage = 0.05f, perimeterCoverage = 0.9f, radiusRatio = 0.1f)
        assertFalse("极端长宽比不是环", RedShapeClassifier.looksLikeRing(m))
    }

    @Test
    fun tinyNoise_notRing() {
        val m = RingMetrics(circularity = 0.9f, fillRatio = 0.2f, aspect = 1.0f, centerCoverage = 0.05f, perimeterCoverage = 0.9f, radiusRatio = 0.004f)
        assertFalse("过小噪点不是环", RedShapeClassifier.looksLikeRing(m))
    }
}
