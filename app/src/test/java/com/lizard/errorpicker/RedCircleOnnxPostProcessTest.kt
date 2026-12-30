package com.lizard.errorpicker

import com.lizard.errorpicker.domain.redcircle.RedCircleOnnxDetector
import com.lizard.errorpicker.domain.redcircle.YoloPostProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RedCircleOnnxPostProcessTest {

    private val kept = mapOf(0 to false, 1 to true) // 0=circle,1=cross
    private val numClasses = 2
    private val C = 4 + numClasses // 6

    /** 构造 channels-first [1,C,N] 的 flat */
    private fun buildCF(records: List<FloatArray>): Pair<FloatArray, LongArray> {
        val n = records.size
        val flat = FloatArray(C * n)
        records.forEachIndexed { idx, r ->
            for (c in 0 until C) flat[c * n + idx] = r[c]
        }
        return flat to longArrayOf(1, C.toLong(), n.toLong())
    }

    /** 构造 channels-last [1,N,C] 的 flat */
    private fun buildNCF(records: List<FloatArray>): Pair<FloatArray, LongArray> {
        val n = records.size
        val flat = FloatArray(n * C)
        records.forEachIndexed { idx, r ->
            for (c in 0 until C) flat[idx * C + c] = r[c]
        }
        return flat to longArrayOf(1, n.toLong(), C.toLong())
    }

    private fun rec(cx: Float, cy: Float, w: Float, h: Float, s0: Float, s1: Float) =
        floatArrayOf(cx, cy, w, h, s0, s1)

    @Test
    fun parse_channelsFirst_layout() {
        val (flat, dims) = buildCF(listOf(
            rec(100f, 120f, 40f, 40f, 0.9f, 0.1f),
            rec(300f, 200f, 50f, 50f, 0.2f, 0.8f),
            rec(500f, 500f, 30f, 30f, 0.1f, 0.1f)
        ))
        val boxes = YoloPostProcessor.parse(flat, dims, 0.5f, kept, sigmoidApplied = true, numClasses = numClasses)
        assertEquals(2, boxes.size)
        assertTrue(boxes.any { it.cls == 0 })
        assertTrue(boxes.any { it.cls == 1 })
    }

    @Test
    fun parse_channelsLast_layout() {
        val (flat, dims) = buildNCF(listOf(
            rec(100f, 120f, 40f, 40f, 0.9f, 0.1f),
            rec(300f, 200f, 50f, 50f, 0.2f, 0.8f)
        ))
        val boxes = YoloPostProcessor.parse(flat, dims, 0.5f, kept, sigmoidApplied = true, numClasses = numClasses)
        assertEquals(2, boxes.size)
    }

    @Test
    fun parse_appliesSigmoidWhenNeeded() {
        // 非 sigmoid 的 logits：class0=10 -> 0.9999, class1=-10
        val (flat, dims) = buildCF(listOf(rec(100f, 100f, 20f, 20f, 10f, -10f)))
        val boxes = YoloPostProcessor.parse(flat, dims, 0.5f, kept, sigmoidApplied = false, numClasses = numClasses)
        assertEquals(1, boxes.size)
        assertTrue(boxes[0].score > 0.9f)
        assertEquals(0, boxes[0].cls)
    }

    @Test
    fun isSigmoidApplied_ignoresBoxCoordinateChannels() {
        // 类别分数已是 sigmoid（0..1），但框坐标是 letterbox 像素值（可达 640+）。
        // 判定时若把框坐标一起算 max，会恒 >1 误判为 logits 再 sigmoid 一次：
        // 0 概率被抬到 0.5，几乎全部锚点越过阈值 → 一张无红圈的图也会输出大量误检。
        val (flat, dims) = buildCF(listOf(
            rec(708.9f, 100f, 40f, 40f, 0.84f, 0.01f),
            rec(300f, 200f, 50f, 50f, 0f, 0f)
        ))
        assertTrue(YoloPostProcessor.isSigmoidApplied(flat, dims, numClasses))
    }

    @Test
    fun isSigmoidApplied_detectsLogits() {
        val (flat, dims) = buildCF(listOf(
            rec(100f, 120f, 40f, 40f, 5.0f, -3.2f),
            rec(300f, 200f, 50f, 50f, -1.0f, 0.2f)
        ))
        assertEquals(false, YoloPostProcessor.isSigmoidApplied(flat, dims, numClasses))
    }

    @Test
    fun nms_suppressesOverlapSameClass_keepsDifferentClass() {
        val a = com.lizard.errorpicker.domain.redcircle.YoloBox(100f, 100f, 40f, 40f, 0.9f, 0)
        val b = com.lizard.errorpicker.domain.redcircle.YoloBox(104f, 102f, 40f, 40f, 0.8f, 0) // 高度重叠同类
        val c = com.lizard.errorpicker.domain.redcircle.YoloBox(100f, 100f, 40f, 40f, 0.7f, 1) // 同类位置不同类
        val keptBoxes = YoloPostProcessor.nms(listOf(a, b, c), 0.45f)
        assertEquals(2, keptBoxes.size) // a 与 c 保留，b 被抑制
        assertTrue(keptBoxes.any { it.cls == 0 && it.score == 0.9f })
        assertTrue(keptBoxes.any { it.cls == 1 })
    }

    @Test
    fun iou_identicalIsOne() {
        val a = com.lizard.errorpicker.domain.redcircle.YoloBox(100f, 100f, 40f, 40f, 0.9f, 0)
        assertEquals(1f, YoloPostProcessor.iou(a, a), 1e-4f)
    }

    @Test
    fun reverseLetterbox_mapsBackToOriginal() {
        // 原图 1000x800，scale=0.5，padX=10，padY=20；原图中心 (500,400) -> letterbox (260,220)，框 100x100 -> 50x50
        val box = com.lizard.errorpicker.domain.redcircle.YoloBox(260f, 220f, 50f, 50f, 0.9f, 0)
        val cand = YoloPostProcessor.toCandidate(box, isCross = false, scale = 0.5f, padX = 10f, padY = 20f, imgW = 1000, imgH = 800)
        assertEquals(0.5f, cand.centerX, 1e-3f)
        assertEquals(0.5f, cand.centerY, 1e-3f)
        assertEquals(0.05f, cand.radiusX, 1e-3f) // 原半径 50 / 1000
        assertEquals(0.0625f, cand.radiusY, 1e-3f) // 原半径 50 / 800
        assertEquals(0.9f, cand.confidence, 1e-4f)
    }

    @Test
    fun classNameMapping_pinyinClasses() {
        // 训练集拼音类别名：cuo=错号(叉)，yuanquan=圆圈，xie/bandui/wenhao 丢弃
        assertEquals(true, RedCircleOnnxDetector.classifyClassName("cuo"))
        assertEquals(false, RedCircleOnnxDetector.classifyClassName("yuanquan"))
        assertEquals(null, RedCircleOnnxDetector.classifyClassName("xie"))
        assertEquals(null, RedCircleOnnxDetector.classifyClassName("bandui"))
        assertEquals(null, RedCircleOnnxDetector.classifyClassName("wenhao"))
        // 英文/中文类别名同样兼容；xie 不得被 "x" 子串规则误判为叉
        assertEquals(true, RedCircleOnnxDetector.classifyClassName("cross"))
        assertEquals(true, RedCircleOnnxDetector.classifyClassName("x"))
        assertEquals(false, RedCircleOnnxDetector.classifyClassName("circle"))
        assertEquals(true, RedCircleOnnxDetector.classifyClassName("错号"))
        assertEquals(false, RedCircleOnnxDetector.classifyClassName("圆圈"))
    }
}
