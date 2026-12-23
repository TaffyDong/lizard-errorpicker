package com.lizard.errorpicker

import com.lizard.errorpicker.data.model.LayoutResult
import com.lizard.errorpicker.data.model.OcrTextLine
import com.lizard.errorpicker.data.model.RedCircleCandidate
import com.lizard.errorpicker.domain.crop.QuestionCropper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionCropperTest {

    private fun layout(): LayoutResult = LayoutResult(
        lines = listOf(
            OcrTextLine("1. 题目一", 0.1f, 0.10f, 0.9f, 0.14f),
            OcrTextLine("第一题的选项", 0.1f, 0.18f, 0.9f, 0.22f),
            OcrTextLine("2. 题目二", 0.1f, 0.40f, 0.9f, 0.44f),
            OcrTextLine("第二题内容", 0.1f, 0.48f, 0.9f, 0.52f),
            OcrTextLine("3. 题目三", 0.1f, 0.70f, 0.9f, 0.74f)
        ),
        columnCount = 1
    )

    @Test
    fun mergeOverlapping_dedupesNearCircles() {
        val circles = listOf(
            RedCircleCandidate(0.5f, 0.12f, 0.05f, 0.03f, 0.9f, 0.9f),
            RedCircleCandidate(0.51f, 0.12f, 0.05f, 0.03f, 0.7f, 0.8f)
        )
        val merged = QuestionCropper.mergeOverlapping(circles)
        assertEquals(1, merged.size)
        assertEquals(0.9f, merged[0].confidence, 1e-4f)
    }

    @Test
    fun locate_singleCircleMapsToWholeQuestion() {
        val circle = RedCircleCandidate(0.5f, 0.12f, 0.05f, 0.03f, 0.9f, 0.9f)
        val crops = QuestionCropper.locate(layout(), listOf(circle))
        assertEquals(1, crops.size)
        val c = crops[0]
        assertEquals("1", c.numberText)
        // 起始约在题号行上方，结束早于下一题号(0.40)
        assertTrue(c.top <= 0.10f)
        assertTrue(c.bottom <= 0.40f)
        assertTrue(c.bottom > c.top)
        // 包含题干与选项文本
        assertTrue(c.stem.contains("题目一"))
        assertTrue(c.stem.contains("选项"))
    }

    @Test
    fun locate_twoCirclesReadingOrder() {
        val circles = listOf(
            RedCircleCandidate(0.5f, 0.42f, 0.05f, 0.03f, 0.9f, 0.9f),
            RedCircleCandidate(0.5f, 0.12f, 0.05f, 0.03f, 0.9f, 0.9f)
        )
        val crops = QuestionCropper.locate(layout(), circles)
        assertEquals(2, crops.size)
        assertEquals("1", crops[0].numberText)
        assertEquals("2", crops[1].numberText)
    }

    @Test
    fun locate_noNumbersReturnsEmpty() {
        val emptyLayout = LayoutResult(lines = listOf(OcrTextLine("正文", 0.1f, 0.1f, 0.9f, 0.12f)), columnCount = 1)
        val crops = QuestionCropper.locate(emptyLayout, listOf(RedCircleCandidate(0.5f, 0.1f, 0.05f, 0.03f, 0.9f, 0.9f)))
        assertTrue(crops.isEmpty())
    }
}
