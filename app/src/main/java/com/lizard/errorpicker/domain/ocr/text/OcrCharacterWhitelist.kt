package com.lizard.errorpicker.domain.ocr.text

/**
 * OCR 输出字符白名单：只保留简体中文、英文/数字/常用标点、数学运算符、常用希腊字母、LaTeX 命令字符；
 * 明确剔除日文假名、韩文谚文、西里尔字母等。日志只统计剔除数量，不打印全文。
 */
object OcrCharacterWhitelist {

    data class Result(val text: String, val removed: Int)

    fun isAllowed(ch: Char): Boolean {
        val c = ch.code
        if (ch == '\n' || ch == '\t' || ch == '\r') return true
        // 明确排除：假名 / 谚文 / 西里尔 / 半角片假名
        if (c in 0x3040..0x30FF) return false
        if (c in 0xAC00..0xD7AF || c in 0x1100..0x11FF || c in 0x3130..0x318F) return false
        if (c in 0x0400..0x04FF) return false
        if (c in 0xFF66..0xFF9F) return false
        return when {
            ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' -> true
            c in 0x4E00..0x9FFF -> true          // CJK 统一表意
            c in 0x3400..0x4DBF -> true          // CJK 扩展A
            c in 0x3000..0x303F -> true          // 中文标点
            c in 0xFF00..0xFFEF -> true          // 全角标点/字母/数字
            c in 0x0370..0x03FF -> true          // 希腊字母
            c in 0x2200..0x22FF -> true          // 数学运算符
            c in 0x2190..0x21FF -> true          // 箭头
            ch in "\\{}_^$&%#~|<>=" -> true      // LaTeX / 运算符号
            ch in "+-*/()[].,;:'\"!?@`" -> true
            ch == ' ' -> true
            else -> false
        }
    }

    fun filter(text: String): Result {
        if (text.isEmpty()) return Result("", 0)
        val sb = StringBuilder(text.length)
        var removed = 0
        for (ch in text) {
            if (isAllowed(ch)) sb.append(ch) else removed++
        }
        return Result(sb.toString(), removed)
    }
}
