package com.lizard.errorpicker.domain.ocr

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.lizard.errorpicker.data.model.LayoutResult
import com.lizard.errorpicker.domain.ocr.onnx.OnnxOcrEngine
import com.lizard.errorpicker.domain.ocr.plugin.FallbackOcrEngine
import com.lizard.errorpicker.domain.ocr.plugin.HighPrecisionOcrEngine
import com.lizard.errorpicker.domain.ocr.plugin.OcrPluginStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 本地中文印刷体 OCR 可插拔接口。
 * 模型统一放在 app/src/main/assets/ocr_models/ 下（Indra v1.2.0 ONNX）。
 * 未放置/损坏模型时 isAvailable() 返回 false，recognize() 返回空版面——不臆造识别能力，交由人工确认/套索/手动录入。
 */
interface OcrEngine {
    suspend fun recognize(bitmap: Bitmap): LayoutResult
    fun name(): String
    fun isAvailable(): Boolean
}

/**
 * 本地 OCR（默认）。懒加载真实 ONNX 引擎（det + rec_cjk + math）。
 * 任何失败（缺失/损坏/SHA 校验失败/算子异常）都捕获并返回空版面，保持“诚实降级”。
 * @param enableOnnx 置 false 可切回空实现（便于回滚/关闭 OCR）。
 */
class LocalOcrEngine(
    private val context: Context,
    private val enableOnnx: Boolean = true,
) : OcrEngine {

    private val backend: OnnxOcrEngine? by lazy {
        if (enableOnnx) OnnxOcrEngine(context) else null
    }

    override fun name(): String = "LocalOcr/Indra1.2.0"

    override fun isAvailable(): Boolean = runCatching { backend?.isReady() == true }.getOrDefault(false)

    override suspend fun recognize(bitmap: Bitmap): LayoutResult = withContext(Dispatchers.Default) {
        val b = backend ?: return@withContext LayoutResult(lines = emptyList(), columnCount = 1)
        if (!runCatching { b.isReady() }.getOrDefault(false)) {
            return@withContext LayoutResult(lines = emptyList(), columnCount = 1)
        }
        runCatching { b.recognize(bitmap) }.getOrElse { e ->
            Log.w("LocalOcrEngine", "recognize 异常，降级为空识别：${e.javaClass.simpleName}: ${e.message}")
            LayoutResult(lines = emptyList(), columnCount = 1)
        }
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
    fun local(context: Context): OcrEngine {
        val store = OcrPluginStore(context)
        val high = if (store.isEnabled() && store.modelFile().exists()) HighPrecisionOcrEngine(context) else null
        val local = LocalOcrEngine(context)
        return if (high != null) FallbackOcrEngine(high, local) else local
    }
    fun cloud(): OcrEngine = CloudOcrEngine()
}
