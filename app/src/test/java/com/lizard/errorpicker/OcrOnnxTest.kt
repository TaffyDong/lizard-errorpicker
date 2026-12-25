package com.lizard.errorpicker

import com.lizard.errorpicker.domain.ocr.onnx.DetPost
import com.lizard.errorpicker.domain.ocr.onnx.GrayImage
import com.lizard.errorpicker.domain.ocr.onnx.ImageOps
import com.lizard.errorpicker.domain.ocr.onnx.LineCrop
import com.lizard.errorpicker.domain.ocr.onnx.MathReader
import com.lizard.errorpicker.domain.ocr.onnx.RecPreproc
import com.lizard.errorpicker.domain.ocr.onnx.Vocab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrOnnxTest {

    @Test
    fun vocab_fromJson_and_decode() {
        val v = Vocab.fromJson("""{"blank":0,"chars":["a","b","c"]}""")
        assertEquals("abc", v.decode(listOf(1, 2, 3)))
        assertEquals("b", v.decode(listOf(2)))
        assertEquals("ab", v.decode(listOf(1, 0, 2))) // id 0 = blank skipped
        assertEquals(3, v.chars.size)
    }

    @Test
    fun detPost_decode_findsBlock() {
        val h = 8; val w = 8
        val core = FloatArray(h * w) { -10f }
        // 在中间画一个 3x3 高置信区域
        for (y in 3..5) for (x in 3..5) core[y * w + x] = 10f
        val top = FloatArray(h * w) { 0.5f }
        val bot = FloatArray(h * w) { 0.5f }
        val boxes = DetPost.decode(core, top, bot, h, w, thresh = 0.5f, minArea = 2)
        assertTrue("应检测到至少一个框", boxes.isNotEmpty())
        val b = boxes[0]
        assertTrue(b.x0 < b.x1)
        assertTrue(b.y0 < b.y1)
        assertTrue(b.score > 0.5f)
    }

    @Test
    fun connectedComponents_countsBlobs() {
        val w = 5; val h = 5
        val mask = ByteArray(w * h)
        mask[0] = 1               // 单像素
        mask[2 * w + 4] = 1       // 另一个独立像素
        val cc = ImageOps.connectedComponents(mask, w, h)
        assertEquals(3, cc.count) // 背景 + 2 个连通域
        assertEquals(2, cc.count - 1)
    }

    @Test
    fun recPreproc_padBatch_padsToMultipleOf8() {
        val a = LineCrop(FloatArray(32 * 5) { 0f }, 32, 5)
        val b = LineCrop(FloatArray(32 * 7) { 0f }, 32, 7)
        val padded = RecPreproc.padBatch(listOf(a, b))
        assertEquals(2, padded.batchSize)
        assertEquals(32, padded.height)
        assertEquals(8, padded.maxWidth) // 7 -> 8
        assertEquals(5L, padded.widths[0])
        assertEquals(7L, padded.widths[1])
        assertEquals(2 * 32 * 8, padded.data.size)
    }

    @Test
    fun recPreproc_widthBatches_respectsMaxBatch() {
        val widths = IntArray(10) { 40 }
        val batches = RecPreproc.widthBatches(widths, maxBatch = 4)
        assertTrue(batches.all { it.size <= 4 })
        assertEquals(10, batches.sumOf { it.size })
    }

    @Test
    fun mathReader_detokenize_groupsDollarMath() {
        val toks = listOf("x", "=", "$", "\\frac", "{", "a", "}", "{", "b", "}", "$")
        val s = MathReader.detokenize(toks)
        assertTrue(s.startsWith("x="))
        assertTrue(s.contains("\\frac"))
        assertTrue(s.contains("$"))
    }

    @Test
    fun grayImage_rejectsInvalidSize() {
        var threw = false
        try { GrayImage(2, 2, ByteArray(3)) } catch (e: IllegalArgumentException) { threw = true }
        assertTrue(threw)
    }
}
