package com.lizard.errorpicker.domain.redcircle.calibration

import android.graphics.Bitmap
import com.lizard.errorpicker.domain.redcircle.RedMaskThreshold
import com.lizard.errorpicker.domain.redcircle.RedShapeClassifier
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 特征提取（featureVersion=1，纯逻辑可 JVM 单测）：
 * 16×16 红色掩码 256 维 + 红色占比 + 圆度/实心度/长宽比 + 连通域数 + 面积占比 + 中心交叉强度 + 7 个 Hu 矩。
 * 输出固定维度 FEATURE_DIM，均归一化到合理区间。
 */
object RedCircleFeatureExtractor {

    const val FEATURE_VERSION = 1
    private const val GRID = 16
    private const val GRID_DIM = GRID * GRID // 256
    private const val EXTRA = 14 // redRatio, circularity, fill, aspect, ccCount, areaRatio, crossStrength, 7 hu
    const val FEATURE_DIM = GRID_DIM + EXTRA

    /** 从已判定红色掩膜（w*h 布尔网格）提取特征 */
    fun extract(red: BooleanArray, w: Int, h: Int): FloatArray {
        val out = FloatArray(FEATURE_DIM)
        if (w <= 0 || h <= 0 || red.size < w * h) return out
        // 1) 16×16 红色掩码下采样
        for (gy in 0 until GRID) for (gx in 0 until GRID) {
            val x0 = gx * w / GRID; val x1 = max(x0 + 1, (gx + 1) * w / GRID)
            val y0 = gy * h / GRID; val y1 = max(y0 + 1, (gy + 1) * h / GRID)
            var cnt = 0; var tot = 0
            for (y in y0 until min(y1, h)) for (x in x0 until min(x1, w)) { tot++; if (red[y * w + x]) cnt++ }
            out[gy * GRID + gx] = if (tot == 0) 0f else cnt.toFloat() / tot
        }
        var redCount = 0; var minX = w; var maxX = 0; var minY = h; var maxY = 0
        for (y in 0 until h) for (x in 0 until w) {
            if (red[y * w + x]) {
                redCount++
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        val ratio = redCount.toFloat() / (w * h)
        val ring = RedShapeClassifier.ringMetricsFromGrid(red, w, h, radiusRatio = 0.1f)
        val sm = RedShapeClassifier.metrics(red, w, h)
        val cc = countComponents(red, w, h)
        val bboxArea = if (maxX >= minX && maxY >= minY) (maxX - minX + 1) * (maxY - minY + 1) else 0
        val areaRatio = bboxArea.toFloat() / (w * h)
        val crossStrength = (min(sm.diag1, sm.diag2) - max(sm.horiz, sm.vert)).coerceIn(0f, 1f)
        var i = GRID_DIM
        out[i++] = ratio
        out[i++] = ring.circularity.coerceIn(0f, 1f)
        out[i++] = ring.fillRatio.coerceIn(0f, 1f)
        out[i++] = (ring.aspect / 4f).coerceIn(0f, 1f) // 归一
        out[i++] = (cc / 50f).coerceIn(0f, 1f)
        out[i++] = areaRatio.coerceIn(0f, 1f)
        out[i++] = crossStrength
        val hu = huMoments(red, w, h)
        for (k in 0 until 7) {
            out[i++] = (Math.signum(hu[k]).toFloat() * ln(1.0 + abs(hu[k]).toDouble()).toFloat()).coerceIn(-10f, 10f) / 10f
        }
        return out
    }

    /** 从 crop Bitmap 提取（用图像自适应阈值生成红色掩膜） */
    fun extract(bitmap: Bitmap): FloatArray {
        val w = bitmap.width; val h = bitmap.height
        if (w <= 0 || h <= 0) return FloatArray(FEATURE_DIM)
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        val t = RedMaskThreshold.computeThreshold(RedMaskThreshold.buildHistogramFromPixels(px))
        val red = BooleanArray(w * h)
        for (idx in px.indices) {
            val c = px[idx]
            if (RedMaskThreshold.isRed((c ushr 16) and 0xFF, (c ushr 8) and 0xFF, c and 0xFF, t)) red[idx] = true
        }
        return extract(red, w, h)
    }

    private fun countComponents(red: BooleanArray, w: Int, h: Int): Int {
        val visited = BooleanArray(w * h); val stack = IntArray(w * h); var comps = 0
        for (s in 0 until w * h) {
            if (!red[s] || visited[s]) continue
            comps++; var top = 0; stack[top++] = s; visited[s] = true
            while (top > 0) {
                val idx = stack[--top]; val x = idx % w; val y = idx / w
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val xx = x + dx; val yy = y + dy
                    if (xx in 0 until w && yy in 0 until h) {
                        val n = yy * w + xx
                        if (red[n] && !visited[n]) { visited[n] = true; stack[top++] = n }
                    }
                }
            }
        }
        return comps
    }

    /** 二值图 7 个 Hu 矩（未做尺度不变归一，仅作特征） */
    private fun huMoments(red: BooleanArray, w: Int, h: Int): DoubleArray {
        var m00 = 0.0; var mx = 0.0; var my = 0.0
        for (y in 0 until h) for (x in 0 until w) if (red[y * w + x]) { m00 += 1.0; mx += x; my += y }
        if (m00 == 0.0) return DoubleArray(7)
        val cx = mx / m00; val cy = my / m00
        val mu = Array(4) { DoubleArray(4) }
        for (y in 0 until h) for (x in 0 until w) if (red[y * w + x]) {
            val dx = x - cx; val dy = y - cy
            for (p in 0..3) for (q in 0..3 - p) mu[p][q] += Math.pow(dx, p.toDouble()) * Math.pow(dy, q.toDouble())
        }
        fun norm(p: Int, q: Int): Double {
            val g = 1.0 + (p + q) / 2.0
            return mu[p][q] / Math.pow(m00, g)
        }
        val n20 = norm(2, 0); val n02 = norm(0, 2); val n11 = norm(1, 1)
        val n30 = norm(3, 0); val n03 = norm(0, 3); val n21 = norm(2, 1); val n12 = norm(1, 2)
        val h1 = n20 + n02
        val h2 = (n20 - n02) * (n20 - n02) + 4 * n11 * n11
        val h3 = (n30 - 3 * n12) * (n30 - 3 * n12) + (3 * n21 - n03) * (3 * n21 - n03)
        val h4 = (n30 + n12) * (n30 + n12) + (n21 + n03) * (n21 + n03)
        val h5 = (n30 - 3 * n12) * (n30 + n12) * ((n30 + n12) * (n30 + n12) - 3 * (n21 + n03) * (n21 + n03)) +
            (3 * n21 - n03) * (n21 + n03) * (3 * (n30 + n12) * (n30 + n12) - (n21 + n03) * (n21 + n03))
        val h6 = (n20 - n02) * ((n30 + n12) * (n30 + n12) - (n21 + n03) * (n21 + n03)) +
            4 * n11 * (n30 + n12) * (n21 + n03)
        val h7 = (3 * n21 - n03) * (n30 + n12) * ((n30 + n12) * (n30 + n12) - 3 * (n21 + n03) * (n21 + n03)) -
            (n30 - 3 * n12) * (n21 + n03) * (3 * (n30 + n12) * (n30 + n12) - (n21 + n03) * (n21 + n03))
        return doubleArrayOf(h1, h2, h3, h4, h5, h6, h7)
    }
}
