package com.lizard.errorpicker.domain.crop

import com.lizard.errorpicker.data.model.CropResult
import com.lizard.errorpicker.data.model.LayoutResult
import com.lizard.errorpicker.data.model.RedCircleCandidate
import com.lizard.errorpicker.domain.layout.LayoutAnalyzer
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 题目边界定位与整题裁剪框计算。
 * 规则（TASK.md 5.1）：
 *  - 起始 = 题号行
 *  - 结束 = 下一题号 / 下一红圈题号 / 分栏边界 / 页底，取最早的纵向位置
 *  - 左右 = 单栏取整行；双栏取对应栏
 * 红圈只作为锚点关联题号，裁剪范围覆盖整道题（题号+题干+选项+图形/公式+上下文）。
 */
object QuestionCropper {

    /** 合并重叠红圈、同题多红圈去重：中心距小于半径和的 0.8 视为同一圈，保留置信度高者 */
    fun mergeOverlapping(circles: List<RedCircleCandidate>): List<RedCircleCandidate> {
        if (circles.size <= 1) return circles
        val sorted = circles.sortedByDescending { it.confidence }
        val kept = mutableListOf<RedCircleCandidate>()
        for (c in sorted) {
            val dup = kept.any { k ->
                val dist = hypot(c.centerX - k.centerX, c.centerY - k.centerY)
                val r = (c.radiusX + c.radiusY) / 2f + (k.radiusX + k.radiusY) / 2f
                dist < r * 0.8f
            }
            if (!dup) kept.add(c)
        }
        return kept
    }

    /**
     * 红圈 -> 题号关联 -> 题目边界。
     * @return 按阅读顺序（自上而下、从左到右）排序的裁剪框
     */
    fun locate(layout: LayoutResult, circles: List<RedCircleCandidate>): List<CropResult> {
        val numbers = LayoutAnalyzer.parseQuestionNumbers(layout.lines)
        if (numbers.isEmpty()) return emptyList()

        // 每个红圈关联纵向最近的题号行
        val assoc = LinkedHashMap<Int, MutableList<RedCircleCandidate>>()
        for (c in circles) {
            var best = -1
            var bestD = Float.MAX_VALUE
            numbers.forEachIndexed { i, n ->
                val d = abs(n.top - c.centerY)
                if (d < bestD) { bestD = d; best = i }
            }
            if (best >= 0 && bestD <= 0.20f) {
                assoc.getOrPut(best) { mutableListOf() }.add(c)
            }
        }
        if (assoc.isEmpty()) return emptyList()

        val targetIdx = assoc.keys.sorted()
        val results = mutableListOf<CropResult>()
        for (i in targetIdx) {
            val n = numbers[i]
            val startTop = (n.top - 0.012f).coerceIn(0f, 1f)
            // 结束 = 下一题号 / 页底 取最早
            var endTop = 1f
            if (i + 1 < numbers.size) endTop = (numbers[i + 1].top - 0.004f).coerceIn(0f, 1f)
            if (endTop <= startTop + 0.01f) endTop = 1f

            val (left, right) = columnRange(layout, layout.lines.getOrNull(n.lineIndex)?.centerX ?: 0.5f)
            val stem = LayoutAnalyzer.textInRegion(layout.lines, startTop, endTop, left, right)

            val circleConf = assoc[i]!!.maxOf { it.confidence }
            val confidence = (circleConf * (if (stem.isBlank()) 0.55f else 1f)).coerceIn(0f, 1f)
            results.add(
                CropResult(
                    numberText = n.number,
                    stem = stem,
                    left = left,
                    top = startTop,
                    right = right,
                    bottom = endTop,
                    confidence = confidence,
                    ocrText = stem
                )
            )
        }
        // 阅读顺序：先按 top 再按 left
        return results.sortedWith(compareBy({ it.top }, { it.left }))
    }

    private fun columnRange(layout: LayoutResult, centerX: Float): Pair<Float, Float> {
        if (layout.columnCount <= 1 || layout.columnBoundaries.isEmpty()) return 0f to 1f
        val mid = layout.columnBoundaries.first()
        return if (centerX < mid) 0f to (mid + 0.02f).coerceAtMost(1f)
        else (mid - 0.02f).coerceAtLeast(0f) to 1f
    }
}
