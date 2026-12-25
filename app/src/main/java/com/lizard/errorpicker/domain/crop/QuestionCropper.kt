package com.lizard.errorpicker.domain.crop

import com.lizard.errorpicker.data.model.CropResult
import com.lizard.errorpicker.data.model.LayoutResult
import com.lizard.errorpicker.data.model.OcrTextLine
import com.lizard.errorpicker.data.model.QuestionNumber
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
 *
 * 共享材料（完形填空/阅读理解短文）：当某题自身区间只有选项行（无独立题干）时，
 * 向上收集非题号/非选项的连续文本行作为材料并入题干，并把裁剪 top 上扩到材料顶部；
 * 同组后续小题可继承前一组已找到的材料。
 */
object QuestionCropper {

    private const val MIN_FALLBACK_GAP = 0.12f
    private const val MATERIAL_GAP = 0.05f          // 材料块相邻行允许的最大垂直间距
    private const val MATERIAL_TOP_PAD = 0.012f     // 裁剪 top 相对材料顶再上扩

    private data class MaterialBlock(val top: Float, val text: String)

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

    private fun sameColumn(layout: LayoutResult, aCenterX: Float, bCenterX: Float): Boolean {
        if (layout.columnCount <= 1 || layout.columnBoundaries.isEmpty()) return true
        val mid = layout.columnBoundaries.first()
        return (aCenterX < mid) == (bCenterX < mid)
    }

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

        // 共享材料状态（按题号顺序处理）
        var currentMaterial: MaterialBlock? = null
        var lastOptionOnlyNumberIdx: Int? = null

        for (i in numberAssoc.keys.sorted()) {
            val n = numbers[i]
            val startTop = (n.top - 0.012f).coerceIn(0f, 1f)
            var endTop = 1f
            if (i + 1 < numbers.size) endTop = (numbers[i + 1].top - 0.004f).coerceIn(0f, 1f)
            if (endTop <= startTop + 0.01f) endTop = 1f
            val (left, right) = columnRange(layout, layout.lines.getOrNull(n.lineIndex)?.centerX ?: 0.5f)
            val selfText = LayoutAnalyzer.textInRegion(layout.lines, startTop, endTop, left, right)

            var material: MaterialBlock? = null
            var top = startTop
            if (LayoutAnalyzer.isOptionOnly(selfText)) {
                val found = findMaterialFor(layout, numbers, i)
                if (found != null) {
                    material = found
                    currentMaterial = found
                    lastOptionOnlyNumberIdx = i
                } else if (currentMaterial != null && lastOptionOnlyNumberIdx != null && i == lastOptionOnlyNumberIdx!! + 1) {
                    // 同组后续小题继承前面已找到的材料（题号连续、中间未被打断）
                    material = currentMaterial
                    lastOptionOnlyNumberIdx = i
                } else {
                    currentMaterial = null
                    lastOptionOnlyNumberIdx = i
                }
            } else {
                // 有实质题干：清空材料分组
                currentMaterial = null
                lastOptionOnlyNumberIdx = null
            }

            val stem = if (material != null) joinNonEmpty(material.text, selfText) else selfText
            if (material != null) top = (material.top - MATERIAL_TOP_PAD).coerceIn(0f, 1f)

            val circleConf = numberAssoc[i]!!.maxOf { circles[it].confidence }
            val confidence = (circleConf * (if (stem.isBlank()) 0.55f else 1f)).coerceIn(0f, 1f)
            results.add(CropResult(n.number, stem, left, top, right, endTop, confidence, stem))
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

    private fun joinNonEmpty(a: String, b: String): String =
        listOf(a.trim(), b.trim()).filter { it.isNotEmpty() }.joinToString("\n")

    /**
     * 从题号行向上寻找共享材料块：收集非题号行、非选项行的连续文本行。
     * 停止：页顶 / 上一个题号行 / 选项行 / 跨栏 / 与下方行间距过大。
     */
    private fun findMaterialFor(layout: LayoutResult, numbers: List<QuestionNumber>, numberIdx: Int): MaterialBlock? {
        val n = numbers[numberIdx]
        val numLine = layout.lines.getOrNull(n.lineIndex) ?: return null
        val numberLineIndices = numbers.map { it.lineIndex }.toHashSet()
        val collected = mutableListOf<OcrTextLine>()
        var lowerTop = numLine.top
        var k = n.lineIndex - 1
        while (k >= 0) {
            val line = layout.lines[k]
            if (!sameColumn(layout, line.centerX, numLine.centerX)) break
            if (k in numberLineIndices) break                 // 撞到上一个题号行
            if (LayoutAnalyzer.isOptionLine(line.text)) break   // 撞到选项行（不吞上一题选项）
            val lineH = max(line.bottom - line.top, 0.008f)
            val gapThreshold = max(lineH * 2f, MATERIAL_GAP)
            val gap = lowerTop - line.bottom
            if (gap > gapThreshold) break                       // 明显大间距
            collected.add(line)
            lowerTop = line.top
            k--
        }
        if (collected.isEmpty()) return null
        val top = collected.minOf { it.top }
        val text = collected.sortedBy { it.top }.joinToString("\n") { it.text.trim() }.trim()
        if (text.isEmpty()) return null
        return MaterialBlock(top, text)
    }

    /** 为红圈挑选最近的题号行索引（失败返回 -1）。距离按到行区间；分栏时优先同侧。 */
    private fun bestNumberIndex(layout: LayoutResult, numbers: List<QuestionNumber>, c: RedCircleCandidate): Int {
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
            val thresh = max(0.045f, lineH * 2.5f) // 放宽以提升一次识别成功率
            if (gap <= thresh && gap < bestGap) { bestGap = gap; best = idx }
        }
        return best
    }

    /** 关联不上的兜底：锚到纵向最近的文本行（gap<=0.08），低置信。 */
    private fun fallbackCrop(
        layout: LayoutResult,
        numbers: List<QuestionNumber>,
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
