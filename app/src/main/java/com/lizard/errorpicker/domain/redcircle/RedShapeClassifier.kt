package com.lizard.errorpicker.domain.redcircle

import kotlin.math.abs
import kotlin.math.roundToInt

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
 * 纯 Kotlin 的红笔形状分类（不依赖 Android/OpenCV，便于单元测试）：
 *  - 圆形：圆度够高、填充率高、长宽比接近 1
 *  - 叉形（X）：两条对角线红色覆盖率高、中心横/竖线覆盖率低、solidity 偏低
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
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val xx = x + dx
                    val yy = y + dy
                    if (xx in 0 until w && yy in 0 until h && red[yy * w + xx]) { isRed = true }
                }
            }
            if (isRed) hit++
        }
        return if (total == 0) 0f else hit.toFloat() / total
    }

    /** 计算一个连通域（外接矩形内）的形状度量，red 为 w*h 的布尔网格 */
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

    fun looksLikeCircle(circularity: Float, fillRatio: Float, aspect: Float): Boolean =
        circularity >= 0.40f && fillRatio >= 0.30f && aspect in 0.40f..2.4f // 放宽以提升一次识别成功率

    fun looksLikeCross(m: ShapeMetrics): Boolean =
        m.aspect in 0.5f..2.0f &&
            minOf(m.diag1, m.diag2) >= 0.55f &&
            maxOf(m.horiz, m.vert) <= 0.55f &&
            m.solidity <= 0.65f

    /** 叉形得分：对角线覆盖率 - 中心横竖线覆盖率，越大越像 X */
    fun crossScore(m: ShapeMetrics): Float =
        (((m.diag1 + m.diag2) / 2f) - ((m.horiz + m.vert) / 2f)).coerceIn(0f, 1f)
}
