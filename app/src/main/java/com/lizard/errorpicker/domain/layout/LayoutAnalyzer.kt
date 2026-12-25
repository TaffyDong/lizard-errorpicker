package com.lizard.errorpicker.domain.layout

import com.lizard.errorpicker.data.model.LayoutResult
import com.lizard.errorpicker.data.model.OcrTextLine
import com.lizard.errorpicker.data.model.QuestionNumber

/**
 * 版面分析：题号解析 + 分栏检测 + 区域取文本。
 * 题号支持：1. / 1、 / 1． / 1) / 1） / 1： / 1· / (1) / （1） / 第1题 / 一、 / ① / 全角数字 / 纯数字行 等。
 */
object LayoutAnalyzer {

    // 行首装饰/序号符号（不含圈数字 ①-⑳，圈数字单独处理）
    private const val DECORATION = "·•○●◎◯◇◆□■△▲※★☆\u2022"

    private val FIRST_SEP = Regex("^([0-9]{1,2})\\s*([.、．。，,：:·)\\]）】])\\s*")
    private val RIGHT_BRACKET = Regex("^([0-9]{1,2})\\s*[)\\]）]")
    private val PAREN_NUM = Regex("^[（(]\\s*([0-9]{1,2})\\s*[)）]")
    private val DI_NUM = Regex("^第\\s*([0-9]{1,2})\\s*题")
    private val CN_NUM = Regex("^([一二三四五六七八九十]{1,3})\\s*[、.．]")
    private val CN_PAREN = Regex("^[（(]\\s*([一二三四五六七八九十]{1,3})\\s*[)）]")
    private val WHOLE_NUM = Regex("^([0-9]{1,2})$")
    private val WHOLE_NUM_DOT = Regex("^([0-9]{1,2})[.、．]$")
    private val LOOKALIKE_ONE = Regex("^[/|lI]\\s*[.、．]\\s*")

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
        // 归一化：全角空格→空格，去首尾空白
        var s = text.replace('\u3000', ' ').trim()
        if (s.isEmpty()) return null
        // 全角数字 ０-９ → ASCII
        val sb = StringBuilder(s.length)
        for (ch in s) sb.append(if (ch in '０'..'９') ('0' + (ch - '０')) else ch)
        s = sb.toString().trim()
        if (s.isEmpty()) return null

        // 圈数字 ①-⑳（含后面跟内容，直接当题号）
        val c0 = s[0]
        if (c0 in '①'..'⑳') return (c0 - '①' + 1).toString()

        // 剥离行首装饰符号（最多 3 个，避免吃掉正文）
        var i = 0
        while (i < s.length && i < 3 && DECORATION.indexOf(s[i]) >= 0) i++
        if (i > 0) {
            s = s.substring(i).trim()
            if (s.isEmpty()) return null
            val c1 = s[0]
            if (c1 in '①'..'⑳') return (c1 - '①' + 1).toString()
        }

        // 1) 数字 + 分隔符（. ． 。 后紧跟数字则不算题号，避免 3.14）
        FIRST_SEP.find(s)?.let { m ->
            val sep = m.groupValues[2]
            if (sep == "." || sep == "．" || sep == "。") {
                val rest = s.substring((m.range.last + 1).coerceAtMost(s.length))
                if (!(rest.isNotEmpty() && rest[0].isDigit())) return m.groupValues[1]
            } else {
                return m.groupValues[1]
            }
        }
        // 2) 只有右括号 1) / 1）
        RIGHT_BRACKET.find(s)?.let { return it.groupValues[1] }
        // 3) 括号式 (1) / （1）
        PAREN_NUM.find(s)?.let { return it.groupValues[1] }
        // 4) 第 N 题
        DI_NUM.find(s)?.let { return it.groupValues[1] }
        // 5) 中文数字
        CN_NUM.find(s)?.let { return it.groupValues[1] }
        CN_PAREN.find(s)?.let { return it.groupValues[1] }
        // 6) 整行仅数字 / 数字+点
        WHOLE_NUM.find(s)?.let { return it.groupValues[1] }
        WHOLE_NUM_DOT.find(s)?.let { return it.groupValues[1] }
        // 7) 行首 / | l I 误识为 1（仅后跟 . 、 等分隔符）
        LOOKALIKE_ONE.find(s)?.let { return "1" }
        return null
    }

    // ---- 选项行 / 共享材料 相关判定 ----
    private val LEADING_NUM_PREFIX = Regex("^\\s*(?:[0-9]{1,2}\\s*[.、．)）】]|[（(]\\s*[0-9]{1,2}\\s*[)）])\\s*")
    private val OPTION_START = Regex("^[A-Da-dＡ-Ｄ]\\s*[.、．)）:：]")
    private val OPTION_MARKER = Regex("(?:^|[\\s；;，,])([A-Da-dＡ-Ｄ])\\s*[.、．)）:：]")

    /** 是否选项行：A. / A、/ A) / A．/ A:，或一行多选项 A. .. B. .. C. ..，可带前导题号 */
    fun isOptionLine(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        val body = t.replace(LEADING_NUM_PREFIX, "").trim()
        if (body.isEmpty()) return false
        if (OPTION_START.containsMatchIn(body)) return true
        val distinct = OPTION_MARKER.findAll(body).map { it.groupValues[1].uppercase() }.toSet()
        return distinct.size >= 2
    }

    /** 是否“纯选项/无实质题干”：所有非空行都是选项行或仅题号行，且至少有一个选项行 */
    fun isOptionOnly(text: String): Boolean {
        val lines = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return false
        var anyOption = false
        for (l in lines) {
            if (isOptionLine(l)) { anyOption = true; continue }
            if (isNumberOnlyLine(l)) continue
            return false
        }
        return anyOption
    }

    private fun isNumberOnlyLine(line: String): Boolean {
        val t = line.trim()
        if (t.isEmpty()) return false
        if (t.length == 1 && t[0] in '①'..'⑳') return true
        val stripped = t.replace(Regex("[0-9０-９\\s.、．)）(（:：·]"), "")
        return stripped.isEmpty() && t.any { it in '0'..'9' || it in '０'..'９' || it in '①'..'⑳' }
    }

    /** 检测分栏数量：按文本行中心 x 聚类（简单两栏判定） */
    fun detectColumns(lines: List<OcrTextLine>): Pair<Int, List<Float>> {
        if (lines.isEmpty()) return 1 to emptyList()
        val centers = lines.map { it.centerX }.sorted()
        var maxGap = 0f
        var gapAt = -1f
        for (i in 1 until centers.size) {
            val gap = centers[i] - centers[i - 1]
            if (gap > maxGap) { maxGap = gap; gapAt = (centers[i] + centers[i - 1]) / 2f }
        }
        val spread = centers.last() - centers.first()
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
