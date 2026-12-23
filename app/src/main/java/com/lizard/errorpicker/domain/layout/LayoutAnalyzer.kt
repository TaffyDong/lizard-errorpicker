package com.lizard.errorpicker.domain.layout

import com.lizard.errorpicker.data.model.LayoutResult
import com.lizard.errorpicker.data.model.OcrTextLine
import com.lizard.errorpicker.data.model.QuestionNumber

/**
 * 版面分析：题号解析 + 分栏检测 + 区域取文本。
 * 支持题号样式：1.  1、  1．  (1)  （1）  一、 etc.
 */
object LayoutAnalyzer {

    // 分组 1：阿拉伯数字 + . 、 ．；分组 2：(n) / （n）；分组 3：中文数字 + 、 . ．
    private val NUMBER_REGEX = Regex(
        "^\\s*(?:(\\(|（)?\\s*([0-9]{1,2})\\s*(\\)|）)?\\s*[.、．]|([0-9]{1,2})\\s*(\\)|）)|([一二三四五六七八九十]{1,3})\\s*[、.．])"
    )

    private val SIMPLE_LEADING = Regex("^\\s*([0-9]{1,2})\\s*[.、．]\\s*")
    private val PAREN_NUM = Regex("^\\s*[(（]\\s*([0-9]{1,2})\\s*[)）]")
    private val CN_NUM = Regex("^\\s*([一二三四五六七八九十]{1,3})\\s*[、.．]")

    /** 解析文本行中的题号；返回题号锚点（按行顺序） */
    fun parseQuestionNumbers(lines: List<OcrTextLine>): List<QuestionNumber> {
        val result = mutableListOf<QuestionNumber>()
        lines.forEachIndexed { idx, line ->
            val raw = line.text.trim()
            val number = extractNumber(raw) ?: return@forEachIndexed
            result.add(QuestionNumber(raw = raw, number = number, lineIndex = idx, top = line.top))
        }
        return result
    }

    /** 从单行文本提取题号数字（中文数字保留原样），无法识别返回 null */
    fun extractNumber(text: String): String? {
        SIMPLE_LEADING.find(text)?.let { return it.groupValues[1] }
        PAREN_NUM.find(text)?.let { return it.groupValues[1] }
        CN_NUM.find(text)?.let { return it.groupValues[1] }
        return null
    }

    /** 检测分栏数量：按文本行中心 x 聚类（简单两栏判定） */
    fun detectColumns(lines: List<OcrTextLine>): Pair<Int, List<Float>> {
        if (lines.isEmpty()) return 1 to emptyList()
        val centers = lines.map { it.centerX }.sorted()
        // 找最大间隔
        var maxGap = 0f
        var gapAt = -1f
        for (i in 1 until centers.size) {
            val gap = centers[i] - centers[i - 1]
            if (gap > maxGap) { maxGap = gap; gapAt = (centers[i] + centers[i - 1]) / 2f }
        }
        val spread = centers.last() - centers.first()
        // 间隔显著且两侧都有足够行，判定为双栏
        val columnCount = if (maxGap > 0.18f && maxGap > spread * 0.35f && centers.size >= 4) 2 else 1
        val boundaries = if (columnCount == 2) listOf(gapAt) else emptyList()
        return columnCount to boundaries
    }

    /** 取纵向区间内、横向区间内的文本，按行拼接 */
    fun textInRegion(
        lines: List<OcrTextLine>,
        top: Float,
        bottom: Float,
        left: Float = 0f,
        right: Float = 1f
    ): String = lines
        .filter { it.top >= top - 0.001f && it.top < bottom && it.centerX in left..right }
        .sortedBy { it.top }
        .joinToString("\n") { it.text.trim() }
        .trim()

    fun buildLayout(lines: List<OcrTextLine>): LayoutResult {
        val (cols, bounds) = detectColumns(lines)
        return LayoutResult(lines = lines, columnCount = cols, columnBoundaries = bounds)
    }
}
