package com.lizard.errorpicker.domain.redcircle

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** 形状度量（均归一化到 0—1，除 aspect） */
data class ShapeMetrics(
    val diag1: Float,   // 主对角线覆盖率（左上→右下）
    val diag2: Float,   // 副对角线覆盖率（右上→左下）
    val horiz: Float,   // 中心水平线覆盖率
    val vert: Float,    // 中心竖直线覆盖率
    val solidity: Float,// 红色像素占外接矩形比例
    val aspect: Float   // 宽/高
)

/** 环形（空心圆）度量 */
data class RingMetrics(
    val circularity: Float,        // 基于“填洞后外轮廓”的圆度 4πA/P²
    val fillRatio: Float,          // 红色像素占外接矩形比例（空环较低）
    val aspect: Float,             // 宽/高
    val centerCoverage: Float,     // 中心区域（默认 35% 半径）红色占比（空环低）
    val perimeterCoverage: Float,  // 沿外接椭圆周长采样红色覆盖率（闭合环高）
    val radiusRatio: Float         // 半径 / 图像短边（尺寸下限，防噪点）
)

/**
 * 纯 Kotlin 红笔形状分类（不依赖 Android/OpenCV，便于单元测试）。
 * 关键：contourArea 对外圈轮廓算填充面积，空环圆度也≈1，**必须靠 centerCoverage 区分空环 vs 实心块**。
 */
object RedShapeClassifier {

    /** 沿线段采样红色覆盖率；采样点做 1px 邻域以容忍笔迹粗细/像素化 */
    fun lineCoverage(red: BooleanArray, w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int): Float {
        if (w <= 0 || h <= 0 || red.size < w * h) return 0f
        val steps = maxOf(abs(x1 - x0), abs(y1 - y0), 1)
        var hit = 0
        var total = 0
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = (x0 + (x1 - x0) * t).roundToInt()
            val y = (y0 + (y1 - y0) * t).roundToInt()
            total++
            var isRed = false
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h && red[yy * w + xx]) isRed = true
            }
            if (isRed) hit++
        }
        return if (total == 0) 0f else hit.toFloat() / total
    }

    /** 计算一个连通域（外接矩形内）的叉形度量，red 为 w*h 的布尔网格 */
    fun metrics(red: BooleanArray, w: Int, h: Int): ShapeMetrics {
        require(red.size == w * h) { "red size ${red.size} != ${w * h}" }
        var count = 0
        for (b in red) if (b) count++
        val solidity = if (w * h == 0) 0f else count.toFloat() / (w * h)
        val aspect = w.toFloat() / h.coerceAtLeast(1)
        val diag1 = lineCoverage(red, w, h, 0, 0, w - 1, h - 1)
        val diag2 = lineCoverage(red, w, h, w - 1, 0, 0, h - 1)
        val horiz = lineCoverage(red, w, h, 0, h / 2, w - 1, h / 2)
        val vert = lineCoverage(red, w, h, w / 2, 0, w / 2, h - 1)
        return ShapeMetrics(diag1, diag2, horiz, vert, solidity, aspect)
    }

    /** 中心区域（外接椭圆中心，默认 35% 半径）内红色占比；空环应很低 */
    fun centerCoverage(red: BooleanArray, w: Int, h: Int, fraction: Float = 0.35f): Float {
        if (w <= 0 || h <= 0 || red.size < w * h) return 0f
        val cx = (w - 1) / 2f
        val cy = (h - 1) / 2f
        val rx = (w / 2f) * fraction
        val ry = (h / 2f) * fraction
        if (rx <= 0f || ry <= 0f) return 0f
        var redCount = 0
        var total = 0
        val y0 = ((cy - ry).toInt()).coerceAtLeast(0)
        val y1 = ((cy + ry).toInt()).coerceAtMost(h - 1)
        val x0 = ((cx - rx).toInt()).coerceAtLeast(0)
        val x1 = ((cx + rx).toInt()).coerceAtMost(w - 1)
        for (y in y0..y1) for (x in x0..x1) {
            val nx = (x - cx) / rx
            val ny = (y - cy) / ry
            if (nx * nx + ny * ny <= 1f) {
                total++
                if (red[y * w + x]) redCount++
            }
        }
        return if (total == 0) 0f else redCount.toFloat() / total
    }

    /** 沿外接椭圆周长采样红色覆盖率（1px 邻域），闭合环应较高 */
    fun ellipsePerimeterCoverage(red: BooleanArray, w: Int, h: Int, samples: Int = 72): Float {
        if (w <= 0 || h <= 0 || red.size < w * h) return 0f
        val cx = (w - 1) / 2f
        val cy = (h - 1) / 2f
        val rx = (w - 1) / 2f
        val ry = (h - 1) / 2f
        if (rx <= 0f || ry <= 0f) return 0f
        var hit = 0
        for (i in 0 until samples) {
            val a = 2.0 * PI * i / samples
            val x = (cx + rx * cos(a)).roundToInt()
            val y = (cy + ry * sin(a)).roundToInt()
            var isRed = false
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h && red[yy * w + xx]) isRed = true
            }
            if (isRed) hit++
        }
        return hit.toFloat() / samples
    }

    /** 填洞后的面积 + 外轮廓周长（用于空环也能得到≈1 的圆度） */
    fun filledAreaOuterPerimeter(red: BooleanArray, w: Int, h: Int): Pair<Int, Int> {
        if (w <= 0 || h <= 0 || red.size < w * h) return 0 to 0
        val n = w * h
        val outside = BooleanArray(n)
        val queue = IntArray(n)
        var head = 0; var tail = 0
        fun pushOutside(idx: Int) {
            if (idx in 0 until n && !outside[idx] && !red[idx]) { outside[idx] = true; queue[tail++] = idx }
        }
        for (x in 0 until w) { pushOutside(x); pushOutside((h - 1) * w + x) }
        for (y in 0 until h) { pushOutside(y * w); pushOutside(y * w + (w - 1)) }
        while (head < tail) {
            val idx = queue[head++]
            val x = idx % w; val y = idx / w
            if (x > 0) pushOutside(idx - 1)
            if (x < w - 1) pushOutside(idx + 1)
            if (y > 0) pushOutside(idx - w)
            if (y < h - 1) pushOutside(idx + w)
        }
        var outsideCount = 0
        for (b in outside) if (b) outsideCount++
        val filled = n - outsideCount
        // 外轮廓周长：红色像素且“邻接外部/边界”
        var per = 0
        for (y in 0 until h) for (x in 0 until w) {
            val idx = y * w + x
            if (!red[idx]) continue
            val border = x == 0 || y == 0 || x == w - 1 || y == h - 1
            val adjOutside = border ||
                (x > 0 && outside[idx - 1]) || (x < w - 1 && outside[idx + 1]) ||
                (y > 0 && outside[idx - w]) || (y < h - 1 && outside[idx + w])
            if (adjOutside) per++
        }
        return filled to per
    }

    /** 由网格计算环形度量（circularity 用填洞后面积/外轮廓周长） */
    fun ringMetricsFromGrid(red: BooleanArray, w: Int, h: Int, radiusRatio: Float): RingMetrics {
        require(red.size == w * h) { "red size ${red.size} != ${w * h}" }
        var count = 0
        for (b in red) if (b) count++
        val fillRatio = if (w * h == 0) 0f else count.toFloat() / (w * h)
        val aspect = w.toFloat() / h.coerceAtLeast(1)
        val center = centerCoverage(red, w, h)
        val peri = ellipsePerimeterCoverage(red, w, h)
        val (filled, per) = filledAreaOuterPerimeter(red, w, h)
        val circ = if (per > 0) (4.0 * PI * filled / (per.toDouble() * per)).toFloat().coerceIn(0f, 1.2f) else 0f
        return RingMetrics(circ, fillRatio, aspect, center, peri, radiusRatio)
    }

    /**
     * 环形判据：圆度足够、长宽比接近 1、**中心空心**、**周长闭合**、尺寸下限。
     * 关键区分：空环 centerCoverage 低；实心块 centerCoverage 高 → 拒绝。
     */
    fun looksLikeRing(m: RingMetrics): Boolean =
        m.circularity >= 0.60f &&
            m.aspect in 0.65f..1.55f &&
            m.centerCoverage <= 0.25f &&
            m.perimeterCoverage >= 0.55f &&
            m.radiusRatio >= 0.01f

    fun looksLikeCross(m: ShapeMetrics): Boolean =
        m.aspect in 0.5f..2.0f &&
            minOf(m.diag1, m.diag2) >= 0.55f &&
            maxOf(m.horiz, m.vert) <= 0.55f &&
            m.solidity <= 0.65f

    /** 叉形得分：对角线覆盖率 - 中心横竖线覆盖率，越大越像 X */
    fun crossScore(m: ShapeMetrics): Float =
        (((m.diag1 + m.diag2) / 2f) - ((m.horiz + m.vert) / 2f)).coerceIn(0f, 1f)
}
