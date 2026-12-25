package com.lizard.errorpicker.domain.crop

import com.lizard.errorpicker.data.model.CropResult
import com.lizard.errorpicker.data.model.LayoutResult
import com.lizard.errorpicker.data.model.RedCircleCandidate
import com.lizard.errorpicker.domain.layout.LayoutAnalyzer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * 题目边界定位与整题裁剪框计算。
 * 规则（TASK.md 5.1）：
 *  - 起始 = 题号行
 *  - 结束 = 下一题号 / 下一红圈题号 / 分栏边界 / 页底，取最早的纵向位置
 *  - 左右 = 单栏取整行；双栏取对应栏
 * 红圈只作为锚点关联题号；关联不上时回退到“最近的 OCR 文本行”生成低置信候选（不死路）。
 */
object QuestionCropper {

    private const val MIN_FALLBACK_GAP = 0.08f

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

    /** 纵向点到行区间的距离 */
    private fun verticalGap(top: Float, bottom: Float, y: Float): Float =
        if (y in top..bottom) 0f else min(abs(y - top), abs(y - bottom))

    /**
     * 红圈 -> 题号关联 -> 题目边界；关联不上时回退到最近文本行生成低置信候选。
     * @return 按阅读顺序（自上而下、从左到右）排序的裁剪框
     */
    fun locate(layout: LayoutResult, circles: List<RedCircleCandidate>): List<CropResult> {
        if (circles.isEmpty()) return emptyList()
        val numbers = LayoutAnalyzer.parseQuestionNumbers(layout.lines)
        val results = mutableListOf<CropResult>()

        // 红圈 -> 题号（按行区间距离 + 分栏优先）
        val numberAssoc = LinkedHashMap<Int, MutableList<Int>>()
        circles.forEachIndexed { ci, c ->
            val bi = bestNumberIndex(layout, numbers, c)
            if (bi >= 0) numberAssoc.getOrPut(bi) { mutableListOf() }.add(ci)
        }

        for (i in numberAssoc.keys.sorted()) {
            val n = numbers[i]
            val startTop = (n.top - 0.012f).coerceIn(0f, 1f)
            var endTop = 1f
            if (i + 1 < numbers.size) endTop = (numbers[i + 1].top - 0.004f).coerceIn(0f, 1f)
            if (endTop <= startTop + 0.01f) endTop = 1f
            val (left, right) = columnRange(layout, layout.lines.getOrNull(n.lineIndex)?.centerX ?: 0.5f)
            val stem = LayoutAnalyzer.textInRegion(layout.lines, startTop, endTop, left, right)
            val circleConf = numberAssoc[i]!!.maxOf { circles[it].confidence }
            val confidence = (circleConf * (if (stem.isBlank()) 0.55f else 1f)).coerceIn(0f, 1f)
            results.add(CropResult(n.number, stem, left, startTop, right, endTop, confidence, stem))
        }

        // 未关联到任何题号的红圈：回退到纵向最近的 OCR 文本行，生成低置信候选
        val matched = numberAssoc.values.flatten().toSet()
        circles.forEachIndexed { ci, c ->
            if (ci in matched) return@forEachIndexed
            val fallback = fallbackCrop(layout, numbers, c)
            if (fallback != null) results.add(fallback)
        }

        return results.sortedWith(compareBy({ it.top }, { it.left }))
    }

    /** 为红圈挑选最近的题号行索引（失败返回 -1）。距离按到行区间；分栏时优先同侧。 */
    private fun bestNumberIndex(layout: LayoutResult, numbers: List<com.lizard.errorpicker.data.model.QuestionNumber>, c: RedCircleCandidate): Int {
        if (numbers.isEmpty()) return -1
        var candidates = numbers.indices.toList()
        if (layout.columnCount > 1 && layout.columnBoundaries.isNotEmpty()) {
            val mid = layout.columnBoundaries.first()
            val sameSide = numbers.indices.filter { idx ->
                val lineCx = layout.lines.getOrNull(numbers[idx].lineIndex)?.centerX ?: 0.5f
                (c.centerX < mid) == (lineCx < mid)
            }
            if (sameSide.isNotEmpty()) candidates = sameSide
        }
        var best = -1
        var bestGap = Float.MAX_VALUE
        for (idx in candidates) {
            val n = numbers[idx]
            val line = layout.lines.getOrNull(n.lineIndex)
            val top = line?.top ?: n.top
            val bottom = line?.bottom ?: n.top
            val lineH = max(bottom - top, 0.008f)
            val gap = verticalGap(top, bottom, c.centerY)
            val thresh = max(0.02f, lineH * 1.5f)
            if (gap <= thresh && gap < bestGap) { bestGap = gap; best = idx }
        }
        return best
    }

    /** 关联不上的兜底：锚到纵向最近的文本行（gap<=0.08），低置信。 */
    private fun fallbackCrop(
        layout: LayoutResult,
        numbers: List<com.lizard.errorpicker.data.model.QuestionNumber>,
        c: RedCircleCandidate
    ): CropResult? {
        if (layout.lines.isEmpty()) return null
        var bestLine = -1
        var bestGap = Float.MAX_VALUE
        layout.lines.forEachIndexed { li, line ->
            val gap = verticalGap(line.top, line.bottom, c.centerY)
            if (gap < bestGap) { bestGap = gap; bestLine = li }
        }
        if (bestLine < 0 || bestGap > MIN_FALLBACK_GAP) return null

        val line = layout.lines[bestLine]
        val startTop = (line.top - 0.012f).coerceIn(0f, 1f)
        // bottom：下一题号 / 下一文本行 / 页底，取最早且合理的（> startTop + 0.01）
        val nextNumTop = numbers.map { it.top }.filter { it > line.top + 1e-4f }.minOrNull()
        val nextLineTop = layout.lines.map { it.top }.filter { it > line.top + 1e-4f }.minOrNull()
        val endTop = listOfNotNull(nextNumTop, nextLineTop, 1f)
            .filter { it > startTop + 0.01f }
            .minOrNull() ?: 1f

        val (left, right) = columnRange(layout, line.centerX)
        val stem = LayoutAnalyzer.textInRegion(layout.lines, startTop, endTop, left, right)
        val numberText = LayoutAnalyzer.extractNumber(line.text.trim()) ?: ""
        val confidence = min(c.confidence, 0.55f)
        return CropResult(numberText, stem, left, startTop, right, endTop, confidence, stem)
    }

    private fun columnRange(layout: LayoutResult, centerX: Float): Pair<Float, Float> {
        if (layout.columnCount <= 1 || layout.columnBoundaries.isEmpty()) return 0f to 1f
        val mid = layout.columnBoundaries.first()
        return if (centerX < mid) 0f to (mid + 0.02f).coerceAtMost(1f)
        else (mid - 0.02f).coerceAtLeast(0f) to 1f
    }
}
