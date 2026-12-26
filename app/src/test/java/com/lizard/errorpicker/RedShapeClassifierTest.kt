package com.lizard.errorpicker

import com.lizard.errorpicker.domain.redcircle.RedShapeClassifier
import com.lizard.errorpicker.domain.redcircle.RingMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

class RedShapeClassifierTest {

    private data class Bmp(val g: BooleanArray, val w: Int, val h: Int)

    private fun grid(n: Int): BooleanArray = BooleanArray(n * n)

    private fun filledGrid(n: Int): BooleanArray = BooleanArray(n * n) { true }

    private fun paintDisk(g: BooleanArray, n: Int, cx: Float, cy: Float, r: Float) {
        val x0 = floor(cx - r).toInt().coerceAtLeast(0)
        val x1 = floor(cx + r).toInt().coerceAtMost(n - 1)
        val y0 = floor(cy - r).toInt().coerceAtLeast(0)
        val y1 = floor(cy + r).toInt().coerceAtMost(n - 1)
        val r2 = r * r
        for (y in y0..y1) for (x in x0..x1) {
            val dx = x - cx; val dy = y - cy
            if (dx * dx + dy * dy <= r2) g[y * n + x] = true
        }
    }

    private fun cropBBox(g: BooleanArray, n: Int): Bmp {
        var minX = n; var maxX = -1; var minY = n; var maxY = -1
        for (y in 0 until n) for (x in 0 until n) {
            if (g[y * n + x]) {
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (maxX < 0) return Bmp(BooleanArray(0), 0, 0)
        val w = maxX - minX + 1; val h = maxY - minY + 1
        val out = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) out[y * w + x] = g[(y + minY) * n + (x + minX)]
        return Bmp(out, w, h)
    }

    /** 合成手写圈：径向抖动 + 厚度 + 角度缺口（gap 为缺失角度占比） */
    private fun handwritingRing(n: Int = 131, R: Float = 54f, thickness: Float = 4f, jitter: Float = 0.06f, gap: Float = 0.02f): Bmp {
        val g = grid(n)
        val c = (n - 1) / 2f
        val steps = 8000
        for (i in 0 until steps) {
            val t = i.toFloat() / steps
            if (t < gap) continue
            val ang = 2.0 * PI * t
            val j = 1f + jitter * sin(t * 211.0).toFloat() * 0.9f + jitter * 0.1f * sin(t * 997.0).toFloat()
            val x = c + R * j * cos(ang).toFloat()
            val y = c + R * j * sin(ang).toFloat()
            paintDisk(g, n, x, y, thickness / 2f)
        }
        return cropBBox(g, n)
    }

    /** 合成叉：rot 旋转 + 臂厚 + 抖动；single=true 只画一条对角线 */
    private fun crossShape(n: Int = 141, armFrac: Float = 0.42f, thickness: Float = 5f, rot: Float = 0f, jitter: Float = 0f, single: Boolean = false): Bmp {
        val g = grid(n)
        val c = (n - 1) / 2f
        val len = n * armFrac
        val a1 = PI.toFloat() / 4 + rot
        val a2 = 3 * PI.toFloat() / 4 + rot
        val steps = 700
        for (k in 0..steps) {
            val u = (k.toFloat() / steps * 2f - 1f) * len
            val jit = if (jitter > 0f) 1f + jitter * sin(k * 0.7f).toFloat() else 1f
            paintDisk(g, n, c + cos(a1) * u * jit, c + sin(a1) * u * jit, thickness / 2f)
            if (!single) paintDisk(g, n, c + cos(a2) * u, c + sin(a2) * u, thickness / 2f)
        }
        return cropBBox(g, n)
    }

    @Test
    fun lineCoverage_fullAndEmpty() {
        val n = 20
        assertEquals(1f, RedShapeClassifier.lineCoverage(filledGrid(n), n, n, 0, 0, n - 1, n - 1), 1e-3f)
        assertEquals(0f, RedShapeClassifier.lineCoverage(grid(n), n, n, 0, 0, n - 1, n - 1), 1e-3f)
    }

    // ---------------- 叉形（手写鲁棒） ----------------

    @Test
    fun standardCross_looksLikeCross() {
        val b = crossShape()
        val m = RedShapeClassifier.metrics(b.g, b.w, b.h)
        assertTrue("标准 X 应为叉: d1=${m.diag1} d2=${m.diag2} h=${m.horiz} v=${m.vert} sol=${m.solidity}",
            RedShapeClassifier.looksLikeCross(m))
        assertTrue(RedShapeClassifier.crossScore(m) > 0.2f)
    }

    @Test
    fun rotatedHandwritingCross_looksLikeCross() {
        val b = crossShape(rot = 0.20f, thickness = 5f, jitter = 0.04f)
        val m = RedShapeClassifier.metrics(b.g, b.w, b.h)
        assertTrue("旋转手写叉应为叉: d1=${m.diag1} d2=${m.diag2} h=${m.horiz} v=${m.vert} sol=${m.solidity}",
            RedShapeClassifier.looksLikeCross(m))
    }

    @Test
    fun filledSquare_isNotCross() {
        val n = 40
        val m = RedShapeClassifier.metrics(filledGrid(n), n, n)
        assertFalse(RedShapeClassifier.looksLikeCross(m))
    }

    @Test
    fun singleDiagonal_isNotCross() {
        val b = crossShape(single = true)
        val m = RedShapeClassifier.metrics(b.g, b.w, b.h)
        assertFalse(RedShapeClassifier.looksLikeCross(m))
    }

    // ---------------- 环形（手写鲁棒） ----------------

    @Test
    fun thinCleanRing_looksLikeRing() {
        val b = handwritingRing(R = 45f, thickness = 1.6f, jitter = 0f, gap = 0f)
        val m = RedShapeClassifier.ringMetricsFromGrid(b.g, b.w, b.h, radiusRatio = 0.06f)
        assertTrue("细环应为 ring: ringCov=${m.ringCoverage} center=${m.centerCoverage} fill=${m.fillRatio} aspect=${m.aspect}",
            RedShapeClassifier.looksLikeRing(m))
        assertTrue(m.ringCoverage >= 0.9f)
        assertTrue(m.centerCoverage <= 0.25f)
    }

    @Test
    fun handwritingRingWithJitterAndGap_looksLikeRing() {
        val b = handwritingRing(R = 54f, thickness = 4f, jitter = 0.06f, gap = 0.02f)
        val m = RedShapeClassifier.ringMetricsFromGrid(b.g, b.w, b.h, radiusRatio = 0.06f)
        assertTrue("手写圈（抖动+2%缺口）应为 ring: ringCov=${m.ringCoverage} center=${m.centerCoverage} fill=${m.fillRatio} aspect=${m.aspect}",
            RedShapeClassifier.looksLikeRing(m))
    }

    @Test
    fun solidSquare_isNotRing() {
        val n = 60
        val m = RedShapeClassifier.ringMetricsFromGrid(filledGrid(n), n, n, radiusRatio = 0.2f)
        assertFalse("实心块不是环", RedShapeClassifier.looksLikeRing(m))
        assertTrue("实心块中心覆盖高", m.centerCoverage > 0.25f)
    }

    @Test
    fun jaggedStroke_isNotRing() {
        val n = 60
        val g = grid(n)
        for (x in 8 until 52) {
            val y = if ((x / 6) % 2 == 0) 18 else 40
            for (dy in 0..3) g[(y + dy) * n + x] = true
        }
        val b = cropBBox(g, n)
        val m = RedShapeClassifier.ringMetricsFromGrid(b.g, b.w, b.h, radiusRatio = 0.1f)
        assertFalse("手写锯齿笔画不是环", RedShapeClassifier.looksLikeRing(m))
    }

    @Test
    fun diagonalLine_isNotRing() {
        val n = 60
        val g = grid(n)
        for (i in 0 until n) g[i * n + i] = true
        val b = cropBBox(g, n)
        val m = RedShapeClassifier.ringMetricsFromGrid(b.g, b.w, b.h, radiusRatio = 0.1f)
        assertFalse("斜线不是环", RedShapeClassifier.looksLikeRing(m))
    }

    @Test
    fun extremeAspect_isNotRing() {
        val m = RingMetrics(circularity = 0.9f, fillRatio = 0.1f, aspect = 3.0f, centerCoverage = 0.05f, ringCoverage = 0.95f, radiusRatio = 0.1f)
        assertFalse("极端长宽比不是环", RedShapeClassifier.looksLikeRing(m))
    }

    @Test
    fun tinyNoise_isNotRing() {
        val m = RingMetrics(circularity = 0.9f, fillRatio = 0.1f, aspect = 1.0f, centerCoverage = 0.05f, ringCoverage = 0.95f, radiusRatio = 0.003f)
        assertFalse("过小噪点不是环", RedShapeClassifier.looksLikeRing(m))
    }

    @Test
    fun ringCoverage_dropsForHalfArc() {
        val full = handwritingRing(R = 50f, thickness = 4f, jitter = 0f, gap = 0f)
        val half = handwritingRing(R = 50f, thickness = 4f, jitter = 0f, gap = 0.5f)
        val fullCov = RedShapeClassifier.ringCoverage(full.g, full.w, full.h)
        val halfCov = RedShapeClassifier.ringCoverage(half.g, half.w, half.h)
        assertTrue("完整环覆盖率应高: $fullCov", fullCov >= 0.9f)
        assertTrue("半圈环覆盖率应低: $halfCov", halfCov < 0.8f)
    }
}
