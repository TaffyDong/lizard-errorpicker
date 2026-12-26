package com.lizard.errorpicker.domain.redcircle

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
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

/**
 * 环形（空心圆）度量。
 * 关键：ringCoverage 用「径向带 + 角度分箱」对手写圈（抖动/粗细不均/小缺口）鲁棒；
 * centerCoverage 区分空环 vs 实心块。circularity 仅作展示（对缺口敏感，不参与判定）。
 */
data class RingMetrics(
    val circularity: Float,     // 填洞后 4πA/P²，仅展示
    val fillRatio: Float,       // 红像素占外接矩形比例
    val aspect: Float,          // 宽/高
    val centerCoverage: Float,  // 中心 35% 半径区域红占比（空环低）
    val ringCoverage: Float,    // 径向带角度分箱覆盖率（闭合环高）
    val radiusRatio: Float      // 半径 / 图像短边（尺寸下限）
)

/**
 * 纯 Kotlin 红笔形状分类（不依赖 Android/OpenCV，便于单元测试）。
 */
object RedShapeClassifier {

    /**
     * 沿线段采样红色覆盖率；采样点做 ±tol 方形邻域以容忍手写抖动/粗细。
     * @param tol 邻域半径（像素）；默认 1。叉形请用按 bbox 尺寸自适应的 tol。
     */
    fun lineCoverage(red: BooleanArray, w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int, tol: Int = 1): Float {
        if (w <= 0 || h <= 0 || red.size < w * h) return 0f
        val t = tol.coerceAtLeast(0)
        val steps = maxOf(abs(x1 - x0), abs(y1 - y0), 1)
        var hit = 0
        var total = 0
        for (i in 0..steps) {
            val f = i.toFloat() / steps
            val x = (x0 + (x1 - x0) * f).roundToInt()
            val y = (y0 + (y1 - y0) * f).roundToInt()
            total++
            var isRed = false
            for (dy in -t..t) for (dx in -t..t) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h && red[yy * w + xx]) isRed = true
            }
            if (isRed) hit++
        }
        return if (total == 0) 0f else hit.toFloat() / total
    }

    /** 叉形度量：对角线/中心线用按 bbox 尺寸自适应的容差 tol=max(1, round(0.07*min(w,h))) */
    fun metrics(red: BooleanArray, w: Int, h: Int): ShapeMetrics {
        require(red.size == w * h) { "red size ${red.size} != ${w * h}" }
        var count = 0
        for (b in red) if (b) count++
        val solidity = if (w * h == 0) 0f else count.toFloat() / (w * h)
        val aspect = w.toFloat() / h.coerceAtLeast(1)
        val tol = max(1, (0.07f * minOf(w, h)).roundToInt())
        val diag1 = lineCoverage(red, w, h, 0, 0, w - 1, h - 1, tol)
        val diag2 = lineCoverage(red, w, h, w - 1, 0, 0, h - 1, tol)
        val horiz = lineCoverage(red, w, h, 0, h / 2, w - 1, h / 2, tol)
        val vert = lineCoverage(red, w, h, w / 2, 0, w / 2, h - 1, tol)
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

    /**
     * 径向带 + 角度分箱覆盖率：对每个红像素算归一化 rho 与角度；只统计 rho∈[rhoMin,rhoMax]，
     * 角度分 bins 个箱，返回命中箱数/bins。手写圈（抖动/断笔/粗细不均）≈1；文字团块低。
     */
    fun ringCoverage(red: BooleanArray, w: Int, h: Int, bins: Int = 72, rhoMin: Float = 0.55f, rhoMax: Float = 1.30f): Float {
        if (w <= 1 || h <= 1 || red.size < w * h) return 0f
        val cx = (w - 1) / 2f
        val cy = (h - 1) / 2f
        val rx = (w - 1) / 2f
        val ry = (h - 1) / 2f
        if (rx <= 0f || ry <= 0f) return 0f
        val hit = BooleanArray(bins)
        for (y in 0 until h) for (x in 0 until w) {
            if (!red[y * w + x]) continue
            val nx = (x - cx) / rx
            val ny = (y - cy) / ry
            val rho = hypot(nx, ny)
            if (rho < rhoMin || rho > rhoMax) continue
            val ang = atan2(ny, nx) // [-PI, PI]
            val bin = (((ang + PI) / (2 * PI)) * bins).toInt().coerceIn(0, bins - 1)
            hit[bin] = true
        }
        var c = 0
        for (b in hit) if (b) c++
        return c.toFloat() / bins
    }

    /** 填洞后的面积 + 外轮廓周长（用于空环也能得到≈1 的圆度，仅展示） */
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

    private fun dilate3(red: BooleanArray, w: Int, h: Int): BooleanArray {
        val out = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var any = false
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h && red[yy * w + xx]) any = true
            }
            out[y * w + x] = any
        }
        return out
    }

    private fun erode3(red: BooleanArray, w: Int, h: Int): BooleanArray {
        val out = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var all = true
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                val inside = xx in 0 until w && yy in 0 until h
                if (!inside || !red[yy * w + xx]) all = false
            }
            out[y * w + x] = all
        }
        return out
    }

    /** 由网格计算环形度量 */
    fun ringMetricsFromGrid(red: BooleanArray, w: Int, h: Int, radiusRatio: Float): RingMetrics {
        require(red.size == w * h) { "red size ${red.size} != ${w * h}" }
        var count = 0
        for (b in red) if (b) count++
        val fillRatio = if (w * h == 0) 0f else count.toFloat() / (w * h)
        val aspect = w.toFloat() / h.coerceAtLeast(1)
        val center = centerCoverage(red, w, h)
        val ringCov = ringCoverage(red, w, h)
        // 圆度仅展示：先 3x3 闭运算再填洞，降低小缺口敏感度
        val closed = erode3(dilate3(red, w, h), w, h)
        val (filled, per) = filledAreaOuterPerimeter(closed, w, h)
        val circ = if (per > 0) (4.0 * PI * filled / (per.toDouble() * per)).toFloat().coerceIn(0f, 1f) else 0f
        return RingMetrics(circ, fillRatio, aspect, center, ringCov, radiusRatio)
    }

    /**
     * 环形判据（对手写鲁棒）：角度分箱覆盖高（闭合环）+ 中心空心 + 长宽比适中 + 填充率合理 + 尺寸下限。
     */
    fun looksLikeRing(m: RingMetrics): Boolean =
        // ringCoverage 取 0.85：拒绝边缘断续弧（样例图最低真实环 0.94，伪弧 0.82），手写圈通常≥0.9
        m.ringCoverage >= 0.85f &&
            m.centerCoverage <= 0.25f &&
            m.aspect in 0.60f..1.65f &&
            m.fillRatio in 0.02f..0.40f &&
            m.radiusRatio >= 0.005f

    fun looksLikeCross(m: ShapeMetrics): Boolean =
        m.aspect in 0.5f..2.0f &&
            minOf(m.diag1, m.diag2) >= 0.55f &&
            maxOf(m.horiz, m.vert) <= 0.55f &&
            m.solidity <= 0.65f

    /** 叉形得分：对角线覆盖率 - 中心横竖线覆盖率，越大越像 X */
    fun crossScore(m: ShapeMetrics): Float =
        (((m.diag1 + m.diag2) / 2f) - ((m.horiz + m.vert) / 2f)).coerceIn(0f, 1f)
}
