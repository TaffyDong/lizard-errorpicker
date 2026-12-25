package com.lizard.errorpicker

import com.lizard.errorpicker.domain.redcircle.RedShapeClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun looksLikeCircle_predicate() {
        assertTrue(RedShapeClassifier.looksLikeCircle(0.85f, 0.7f, 1.0f))
        assertFalse(RedShapeClassifier.looksLikeCircle(0.3f, 0.7f, 1.0f))  // 圆度不足
        assertFalse(RedShapeClassifier.looksLikeCircle(0.85f, 0.2f, 1.0f)) // 填充不足
        assertFalse(RedShapeClassifier.looksLikeCircle(0.85f, 0.7f, 3.0f)) // 长宽比异常
    }

    @Test
    fun looksLikeCross_rejectsThinDiagonalLine() {
        // 仅一条对角线（斜线）不应当作叉（缺少另一条对角）
        val n = 40
        val g = grid(n)
        for (i in 0 until n) g[i * n + i] = true
        val m = RedShapeClassifier.metrics(g, n, n)
        assertFalse(RedShapeClassifier.looksLikeCross(m))
    }

    @Test
    fun looksLikeCircle_relaxedBoundary() {
        // 放宽后的边界（含端点）
        assertTrue(RedShapeClassifier.looksLikeCircle(0.40f, 0.30f, 0.40f))
        assertTrue(RedShapeClassifier.looksLikeCircle(0.55f, 0.35f, 2.3f))
        // 仍拒绝明显非圆
        assertFalse(RedShapeClassifier.looksLikeCircle(0.39f, 0.8f, 1.0f))
        assertFalse(RedShapeClassifier.looksLikeCircle(0.8f, 0.29f, 1.0f))
        assertFalse(RedShapeClassifier.looksLikeCircle(0.8f, 0.8f, 2.5f))
        assertFalse(RedShapeClassifier.looksLikeCircle(0.35f, 0.5f, 1.0f))
    }
}
