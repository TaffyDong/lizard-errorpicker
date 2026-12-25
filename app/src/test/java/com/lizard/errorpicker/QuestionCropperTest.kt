package com.lizard.errorpicker

import com.lizard.errorpicker.data.model.LayoutResult
import com.lizard.errorpicker.data.model.OcrTextLine
import com.lizard.errorpicker.data.model.RedCircleCandidate
import com.lizard.errorpicker.domain.crop.QuestionCropper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    // ---------- 共享材料（完形填空 / 阅读理解短文） ----------

    @Test
    fun sharedMaterial_clozeSingleQuestion_includesPassageAndTopExpands() {
        val lay = LayoutResult(
            lines = listOf(
                OcrTextLine("完形填空", 0.1f, 0.02f, 0.9f, 0.05f),
                OcrTextLine("Read the passage and choose.", 0.1f, 0.055f, 0.9f, 0.085f),
                OcrTextLine("Many people like fruit very much.", 0.1f, 0.09f, 0.9f, 0.12f),
                OcrTextLine("1. A. apple B. banana C. orange D. pear", 0.1f, 0.135f, 0.9f, 0.175f)
            ),
            columnCount = 1
        )
        val crops = QuestionCropper.locate(lay, listOf(RedCircleCandidate(0.5f, 0.15f, 0.05f, 0.03f, 0.9f, 0.9f)))
        assertEquals(1, crops.size)
        val c = crops[0]
        assertTrue("应包含短文", c.stem.contains("Many people like fruit"))
        assertTrue("应包含选项", c.stem.contains("apple"))
        assertTrue("top 应上扩到材料上方", c.top < 0.09f)
    }

    @Test
    fun sharedMaterial_multipleQuestions_sharePassage() {
        val lay = LayoutResult(
            lines = listOf(
                OcrTextLine("Passage 1", 0.1f, 0.02f, 0.9f, 0.05f),
                OcrTextLine("Shared passage text about animals.", 0.1f, 0.06f, 0.9f, 0.09f),
                OcrTextLine("1. A. cat B. dog C. pig D. cow", 0.1f, 0.135f, 0.9f, 0.175f),
                OcrTextLine("2. A. red B. blue C. green D. black", 0.1f, 0.19f, 0.9f, 0.23f)
            ),
            columnCount = 1
        )
        val circles = listOf(
            RedCircleCandidate(0.5f, 0.15f, 0.05f, 0.03f, 0.9f, 0.9f),
            RedCircleCandidate(0.5f, 0.21f, 0.05f, 0.03f, 0.9f, 0.9f)
        )
        val crops = QuestionCropper.locate(lay, circles)
        assertEquals(2, crops.size)
        assertTrue("第1题应含材料", crops[0].stem.contains("Shared passage text"))
        assertTrue("第2题应继承材料", crops[1].stem.contains("Shared passage text"))
        assertTrue("第1题 top 到材料顶部", crops[0].top < 0.09f)
        assertTrue("第2题 top 到材料顶部", crops[1].top < 0.09f)
    }

    @Test
    fun normalQuestionWithStem_doesNotPullPreviousContent() {
        val lay = LayoutResult(
            lines = listOf(
                OcrTextLine("1. 下列关于X的是（）", 0.1f, 0.10f, 0.9f, 0.14f),
                OcrTextLine("A. 甲 B. 乙 C. 丙 D. 丁", 0.1f, 0.15f, 0.9f, 0.19f),
                OcrTextLine("2. 下面说法正确的是（）", 0.1f, 0.40f, 0.9f, 0.44f)
            ),
            columnCount = 1
        )
        val crops = QuestionCropper.locate(lay, listOf(RedCircleCandidate(0.5f, 0.12f, 0.05f, 0.03f, 0.9f, 0.9f)))
        assertEquals(1, crops.size)
        assertEquals("1", crops[0].numberText)
        assertTrue(crops[0].stem.contains("下列关于X"))
        assertEquals("正常题 top 仍为题号行上方 0.012", 0.088f, crops[0].top, 5e-3f)
    }

    @Test
    fun questionAboveOptionLine_doesNotSwallowPreviousContent() {
        val lay = LayoutResult(
            lines = listOf(
                OcrTextLine("上一题内容段落", 0.1f, 0.02f, 0.9f, 0.05f),
                OcrTextLine("上一题 A. x B. y C. z D. w", 0.1f, 0.08f, 0.9f, 0.12f),
                OcrTextLine("1. A. apple B. banana C. orange D. pear", 0.1f, 0.18f, 0.9f, 0.22f)
            ),
            columnCount = 1
        )
        val crops = QuestionCropper.locate(lay, listOf(RedCircleCandidate(0.5f, 0.20f, 0.05f, 0.03f, 0.9f, 0.9f)))
        assertEquals(1, crops.size)
        assertFalse("不应把上一题内容当材料", crops[0].stem.contains("上一题内容段落"))
        assertEquals(0.168f, crops[0].top, 5e-3f)
    }

    @Test
    fun sharedMaterial_doesNotCrossColumn() {
        val lay = LayoutResult(
            lines = listOf(
                OcrTextLine("Left column passage text", 0.05f, 0.10f, 0.45f, 0.13f),
                OcrTextLine("2. A. x B. y C. z D. w", 0.55f, 0.20f, 0.95f, 0.24f)
            ),
            columnCount = 2,
            columnBoundaries = listOf(0.5f)
        )
        val crops = QuestionCropper.locate(lay, listOf(RedCircleCandidate(0.75f, 0.22f, 0.05f, 0.03f, 0.9f, 0.9f)))
        assertEquals(1, crops.size)
        assertFalse("材料不得跨栏合并", crops[0].stem.contains("Left column passage"))
    }

    @Test
    fun associationDistanceRelaxed_associatesFarButWithinThreshold() {
        // 题号行 [0.10,0.12]（lineH 0.02 -> 阈值 0.05），红圈 centerY=0.16（gap 0.04）应能关联
        val lay = LayoutResult(
            lines = listOf(
                OcrTextLine("1. 题目一", 0.1f, 0.10f, 0.9f, 0.12f),
                OcrTextLine("2. 题目二", 0.1f, 0.40f, 0.9f, 0.42f)
            ),
            columnCount = 1
        )
        val crops = QuestionCropper.locate(lay, listOf(RedCircleCandidate(0.5f, 0.16f, 0.05f, 0.03f, 0.9f, 0.9f)))
        assertEquals(1, crops.size)
        assertEquals("1", crops[0].numberText)
    }

    @Test
    fun fallbackGapRelaxed_producesCandidateWithinExtendedGap() {
        // 无题号，行区间 [0.10,0.12]，红圈 centerY=0.22（gap 0.10 <= 0.12）应生成低置信兜底
        val lay = LayoutResult(lines = listOf(OcrTextLine("正文", 0.1f, 0.10f, 0.9f, 0.12f)), columnCount = 1)
        val crops = QuestionCropper.locate(lay, listOf(RedCircleCandidate(0.5f, 0.22f, 0.05f, 0.03f, 0.9f, 0.9f)))
        assertEquals(1, crops.size)
        assertTrue(crops[0].stem.contains("正文"))
        assertTrue(crops[0].confidence < 0.75f)
    }
}
