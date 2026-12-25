package com.lizard.errorpicker

import com.lizard.errorpicker.data.model.OcrTextLine
import com.lizard.errorpicker.domain.layout.LayoutAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LayoutAnalyzerTest {

    @Test
    fun extractNumber_supportsAllStyles() {
        assertEquals("1", LayoutAnalyzer.extractNumber("1. 计算下面各题"))
        assertEquals("2", LayoutAnalyzer.extractNumber("2、填空"))
        assertEquals("3", LayoutAnalyzer.extractNumber("(3) 判断"))
        assertEquals("4", LayoutAnalyzer.extractNumber("（4）选择"))
        assertEquals("三", LayoutAnalyzer.extractNumber("三、解答题"))
        assertNull(LayoutAnalyzer.extractNumber("这是正文没有题号"))
    }

    @Test
    fun extractNumber_extendedStyles() {
        // 全角数字
        assertEquals("1", LayoutAnalyzer.extractNumber("１．题目"))
        assertEquals("1", LayoutAnalyzer.extractNumber("１、题目"))
        // 只有右括号
        assertEquals("1", LayoutAnalyzer.extractNumber("1) 题目"))
        assertEquals("1", LayoutAnalyzer.extractNumber("1） 题目"))
        // 其它分隔符
        assertEquals("1", LayoutAnalyzer.extractNumber("1：题目"))
        assertEquals("1", LayoutAnalyzer.extractNumber("1: 题目"))
        assertEquals("1", LayoutAnalyzer.extractNumber("1，选项"))
        assertEquals("1", LayoutAnalyzer.extractNumber("1, foo"))
        assertEquals("1", LayoutAnalyzer.extractNumber("1。题目"))
        assertEquals("1", LayoutAnalyzer.extractNumber("1·题目"))
        // 第N题
        assertEquals("3", LayoutAnalyzer.extractNumber("第3题"))
        assertEquals("3", LayoutAnalyzer.extractNumber("第 3 题 计算"))
        // 圈数字 / 行首噪声
        assertEquals("1", LayoutAnalyzer.extractNumber("①"))
        assertEquals("1", LayoutAnalyzer.extractNumber("○1. 题目"))
        assertEquals("2", LayoutAnalyzer.extractNumber("·2、填空"))
        // 纯数字行
        assertEquals("1", LayoutAnalyzer.extractNumber("1"))
        assertEquals("2", LayoutAnalyzer.extractNumber("2."))
        // 不应误判
        assertNull(LayoutAnalyzer.extractNumber("3.14"))
        assertNull(LayoutAnalyzer.extractNumber("2024年"))
        assertNull(LayoutAnalyzer.extractNumber("这是正文"))
        assertNull(LayoutAnalyzer.extractNumber("(完)"))
    }

    @Test
    fun parseQuestionNumbers_returnsAnchors() {
        val lines = listOf(
            OcrTextLine("1. 第一题", 0.1f, 0.10f, 0.9f, 0.14f),
            OcrTextLine("正文内容", 0.1f, 0.15f, 0.9f, 0.18f),
            OcrTextLine("2、第二题", 0.1f, 0.40f, 0.9f, 0.44f),
            OcrTextLine("（3）第三题", 0.1f, 0.70f, 0.9f, 0.74f)
        )
        val nums = LayoutAnalyzer.parseQuestionNumbers(lines)
        assertEquals(3, nums.size)
        assertEquals("1", nums[0].number)
        assertEquals("2", nums[1].number)
        assertEquals("3", nums[2].number)
    }

    @Test
    fun detectColumns_singleColumn() {
        val lines = listOf(
            OcrTextLine("a", 0.1f, 0.1f, 0.6f, 0.12f),
            OcrTextLine("b", 0.1f, 0.2f, 0.6f, 0.22f),
            OcrTextLine("c", 0.1f, 0.3f, 0.6f, 0.32f),
            OcrTextLine("d", 0.1f, 0.4f, 0.6f, 0.42f)
        )
        val (cols, _) = LayoutAnalyzer.detectColumns(lines)
        assertEquals(1, cols)
    }

    @Test
    fun detectColumns_twoColumns() {
        val lines = listOf(
            OcrTextLine("a", 0.05f, 0.1f, 0.45f, 0.12f),
            OcrTextLine("b", 0.55f, 0.1f, 0.95f, 0.12f),
            OcrTextLine("c", 0.05f, 0.2f, 0.45f, 0.22f),
            OcrTextLine("d", 0.55f, 0.2f, 0.95f, 0.22f)
        )
        val (cols, _) = LayoutAnalyzer.detectColumns(lines)
        assertEquals(2, cols)
    }
}
