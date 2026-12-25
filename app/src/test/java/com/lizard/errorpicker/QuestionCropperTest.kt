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
        assertTrue(c.top <= 0.10f)
        assertTrue(c.bottom <= 0.40f)
        assertTrue(c.bottom > c.top)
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
    fun locate_circleInsideLineIntervalAssociatesToNumber() {
        // 红圈 centerY=0.135 落在题号行区间 [0.10,0.14] 内（离 top 较远），应仍关联到第 1 题
        val lay = LayoutResult(
            lines = listOf(
                OcrTextLine("1. 题目一", 0.1f, 0.10f, 0.9f, 0.14f),
                OcrTextLine("2. 题目二", 0.1f, 0.40f, 0.9f, 0.44f)
            ),
            columnCount = 1
        )
        val crops = QuestionCropper.locate(lay, listOf(RedCircleCandidate(0.5f, 0.135f, 0.05f, 0.03f, 0.9f, 0.9f)))
        assertEquals(1, crops.size)
        assertEquals("1", crops[0].numberText)
    }

    @Test
    fun locate_multipleCirclesSameQuestion_dedupesToOneCrop() {
        val circles = listOf(
            RedCircleCandidate(0.5f, 0.11f, 0.05f, 0.03f, 0.9f, 0.9f),
            RedCircleCandidate(0.5f, 0.13f, 0.05f, 0.03f, 0.8f, 0.8f)
        )
        val crops = QuestionCropper.locate(layout(), circles)
        assertEquals(1, crops.size)
        assertEquals("1", crops[0].numberText)
    }

    @Test
    fun locate_prefersNumberAssociationOverFallback() {
        val crops = QuestionCropper.locate(layout(), listOf(RedCircleCandidate(0.5f, 0.12f, 0.05f, 0.03f, 0.9f, 0.9f)))
        assertEquals(1, crops.size)
        assertEquals("1", crops[0].numberText)
        // 正常题号关联 confidence 应高于兜底上限 0.55
        assertTrue(crops[0].confidence > 0.55f)
    }

    @Test
    fun locate_noNumbers_fallsBackToNearestLine() {
        // 只有一行无题号文本，红圈与其同高 → 兜底生成 1 条低置信候选
        val lay = LayoutResult(lines = listOf(OcrTextLine("正文", 0.1f, 0.1f, 0.9f, 0.12f)), columnCount = 1)
        val crops = QuestionCropper.locate(lay, listOf(RedCircleCandidate(0.5f, 0.1f, 0.05f, 0.03f, 0.9f, 0.9f)))
        assertEquals(1, crops.size)
        assertEquals("", crops[0].numberText)
        assertTrue(crops[0].stem.contains("正文"))
        assertTrue(crops[0].confidence < 0.75f)
    }

    @Test
    fun locate_circleFarFromAllLines_returnsEmpty() {
        val lay = LayoutResult(lines = listOf(OcrTextLine("正文", 0.1f, 0.1f, 0.9f, 0.12f)), columnCount = 1)
        val crops = QuestionCropper.locate(lay, listOf(RedCircleCandidate(0.5f, 0.9f, 0.05f, 0.03f, 0.9f, 0.9f)))
        assertTrue(crops.isEmpty())
    }
}
