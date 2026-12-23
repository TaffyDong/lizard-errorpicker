package com.lizard.errorpicker.domain.ocr

import android.content.Context
import android.graphics.Bitmap
import com.lizard.errorpicker.data.model.LayoutResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 本地中文印刷体 OCR 可插拔接口。
 * 模型统一放在 app/src/main/assets/ocr_models/ 下（如 *.tflite / det / rec 等）。
 * 未放置模型时 isAvailable() 返回 false，识别返回空版面——不臆造识别能力，交由人工确认/套索/手动录入。
 */
interface OcrEngine {
    suspend fun recognize(bitmap: Bitmap): LayoutResult
    fun name(): String
    fun isAvailable(): Boolean
}

/** 本地 OCR（默认）。检测 ocr_models 目录下是否存在模型文件，存在则可由具体实现接管推理。 */
class LocalOcrEngine(private val context: Context) : OcrEngine {

    override fun name(): String = "LocalOcr"

    override fun isAvailable(): Boolean = runCatching {
        val dir = File(context.filesDir, "ocr_models")
        val assetList = context.assets.list("ocr_models") ?: emptyArray()
        assetList.any { it.endsWith(".tflite") || it.endsWith(".onnx") } ||
            (dir.exists() && dir.listFiles()?.any { it.name.endsWith(".tflite") } == true)
    }.getOrDefault(false)

    override suspend fun recognize(bitmap: Bitmap): LayoutResult = withContext(Dispatchers.Default) {
        // 预留：接入 PaddleOCR-Mobile / Tesseract 等本地中文印刷体模型。
        // 无模型时返回空版面（低置信度 -> 人工确认）。
        LayoutResult(lines = emptyList(), columnCount = 1)
    }
}

/** 云端 OCR/LLM：仅预留接口，默认关闭，不纳入 MVP。 */
class CloudOcrEngine : OcrEngine {
    override fun name(): String = "CloudOcr(disabled)"
    override fun isAvailable(): Boolean = false
    override suspend fun recognize(bitmap: Bitmap): LayoutResult =
        LayoutResult(lines = emptyList(), columnCount = 1)
}

object OcrEngineFactory {
    fun local(context: Context): OcrEngine = LocalOcrEngine(context)
    fun cloud(): OcrEngine = CloudOcrEngine()
}
