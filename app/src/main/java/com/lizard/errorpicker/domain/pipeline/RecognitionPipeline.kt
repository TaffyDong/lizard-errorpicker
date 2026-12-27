package com.lizard.errorpicker.domain.pipeline

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.lizard.errorpicker.data.model.LayoutResult
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.data.model.QualityReport
import com.lizard.errorpicker.data.model.RedCircleCandidate
import com.lizard.errorpicker.domain.crop.QuestionCropper
import com.lizard.errorpicker.domain.layout.LayoutAnalyzer
import com.lizard.errorpicker.domain.ocr.OcrEngineFactory
import com.lizard.errorpicker.domain.ocr.text.OcrCharacterWhitelist
import com.lizard.errorpicker.domain.cloud.CloudEnhancementManager
import com.lizard.errorpicker.domain.crop.BitmapCropper
import com.lizard.errorpicker.domain.quality.QualityChecker
import com.lizard.errorpicker.domain.redcircle.RedCircleDetection
import com.lizard.errorpicker.domain.redcircle.calibration.RedCircleCalibrationManager

/** 单题草稿（待确认） */
data class DraftQuestion(
    val numberText: String,
    val stem: String,
    val crop: NormRect,
    val confidence: Float,
    val lowConfidence: Boolean,
    val redCircles: List<RedCircleCandidate> = emptyList()
)

/** 识别整页结果 */
data class RecognitionResult(
    val quality: QualityReport,
    val drafts: List<DraftQuestion>,
    val circleCount: Int,
    val needsManual: Boolean,
    val message: String,
    val layout: LayoutResult,
    val detectorName: String
)

/**
 * 识别流水线：质量检测 -> 整页 OCR/版面 -> 红圈检测 -> 红圈关联题号 -> 题目边界 -> 整题裁剪框。
 * 低置信度一律标记 lowConfidence，交由人工确认，绝不静默入库。
 */
class RecognitionPipeline(private val context: Context) {

    companion object {
        private const val TAG = "RecognitionPipeline"
    }

    suspend fun process(bitmap: Bitmap): RecognitionResult {
        val quality = QualityChecker.check(bitmap)
        val ocr = OcrEngineFactory.local(context)
        val rawLines = ocr.recognize(bitmap).lines
        var removedChars = 0
        val filteredLines = rawLines.mapNotNull { l ->
            val f = OcrCharacterWhitelist.filter(l.text)
            removedChars += f.removed
            if (f.text.isBlank() && l.text.isNotBlank()) null else l.copy(text = f.text)
        }
        if (removedChars > 0) Log.i(TAG, "OCR 字符白名单剔除 $removedChars 个字符")
        val layout = LayoutAnalyzer.buildLayout(filteredLines)
        val detector = RedCircleDetection.get(context)
        val rawCircles = detector.detect(bitmap)
        // 6.7 个人本地校准：未启用/异常时原样返回主检测结果
        val calibrated = runCatching {
            RedCircleCalibrationManager(context).enhance(rawCircles, bitmap)
        }.getOrElse { rawCircles }
        // 7.4 云端红圈增强：默认关闭；未启用/失败/超时自动回退本地结果
        val cloudCircles = runCatching {
            CloudEnhancementManager(context).enhanceRedCircles(calibrated, bitmap)
        }.getOrElse { calibrated }
        val circles = QuestionCropper.mergeOverlapping(cloudCircles)

        if (layout.lines.isEmpty()) {
            return RecognitionResult(
                quality = quality,
                drafts = emptyList(),
                circleCount = circles.size,
                needsManual = true,
                message = "未能识别题目文字（本地 OCR 模型未就绪）。可重试、用套索圈选或手动录入。",
                layout = layout,
                detectorName = detector.name()
            )
        }
        if (circles.isEmpty()) {
            return RecognitionResult(
                quality = quality,
                drafts = emptyList(),
                circleCount = 0,
                needsManual = true,
                message = "未检测到红圈或红叉。请在错题题号前画红圈或红叉，或用套索/手动录入。",
                layout = layout,
                detectorName = detector.name()
            )
        }

        val crops = QuestionCropper.locate(layout, circles)
        // 7.5 云端 OCR 增强：默认关闭；失败/空内容保持本地文本
        val cloudMgr = runCatching { CloudEnhancementManager(context) }.getOrNull()
        val drafts = crops.map { c ->
            val cropRect = NormRect(c.left, c.top, c.right, c.bottom)
            var stem = c.stem
            if (cloudMgr != null) {
                val enhanced = runCatching {
                    val crop = BitmapCropper.cropRect(bitmap, cropRect)
                    val t = cloudMgr.enhanceOcrText(crop, stem)
                    if (crop !== bitmap) crop.recycle()
                    t
                }.getOrNull()
                if (!enhanced.isNullOrBlank()) stem = enhanced
            }
            val low = c.confidence < 0.55f || stem.isBlank()
            DraftQuestion(
                numberText = c.numberText,
                stem = stem,
                crop = cropRect,
                confidence = c.confidence,
                lowConfidence = low,
                redCircles = circles.filter { circleAssociatesTo(it, c.top) }
            )
        }
        val numbers = LayoutAnalyzer.parseQuestionNumbers(layout.lines).size
        Log.i(TAG, "ocrLines=${layout.lines.size} numbers=$numbers circles=${circles.size} drafts=${drafts.size}")
        layout.lines.take(12).forEach { Log.i(TAG, "ocrLine: " + it.text.replace('\n', ' ').take(30)) }
        val needsManual = drafts.isEmpty() || drafts.any { it.lowConfidence } || quality.hasProblem
        val msg = when {
            drafts.isEmpty() -> "红圈检测到了，但未能关联到题号（OCR 识别 ${layout.lines.size} 行、红圈 ${circles.size} 个）。请套索或手动录入。"
            drafts.any { it.lowConfidence } -> "部分题目识别置信度较低，请逐题确认。"
            else -> "已识别 ${drafts.size} 道错题，请确认后保存。"
        }
        return RecognitionResult(
            quality = quality,
            drafts = drafts,
            circleCount = circles.size,
            needsManual = needsManual,
            message = msg,
            layout = layout,
            detectorName = detector.name()
        )
    }

    private fun circleAssociatesTo(c: RedCircleCandidate, top: Float): Boolean =
        c.centerY >= top - 0.08f && c.centerY <= top + 0.30f
}
