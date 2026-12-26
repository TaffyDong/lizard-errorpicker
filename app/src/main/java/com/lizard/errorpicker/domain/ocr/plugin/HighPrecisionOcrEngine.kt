package com.lizard.errorpicker.domain.ocr.plugin

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.lizard.errorpicker.data.model.LayoutResult
import com.lizard.errorpicker.domain.ocr.LocalOcrEngine
import com.lizard.errorpicker.domain.ocr.OcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream

private const val TAG = "HighPrecisionOcr"

/** 高精度引擎单例持有者：按需加载 filesDir/ocr_plugin/model.litertlm，禁用/删除时 release()。 */
object OcrPluginEngineHolder {
    @Volatile
    private var engine: Engine? = null

    @Volatile
    private var loadedPath: String? = null

    @Synchronized
    fun get(context: Context): Engine? {
        val f = OcrPluginStore(context).modelFile()
        if (!f.exists()) return null
        val path = f.absolutePath
        engine?.let { if (loadedPath == path) return it }
        releaseInternal()
        return runCatching {
            val cfg = EngineConfig(modelPath = path, backend = Backend.CPU())
            val e = Engine(cfg)
            e.initialize()
            engine = e; loadedPath = path
            e
        }.getOrElse {
            Log.w(TAG, "engine init failed: ${it.message}")
            null
        }
    }

    @Synchronized
    fun release() { releaseInternal() }

    private fun releaseInternal() {
        runCatching { engine?.close() }
        engine = null
        loadedPath = null
    }
}

/**
 * 高精度 OCR（PaddleOCR-VL-1.6 + LiteRT-LM）。组合式：高精度出文本，轻量引擎出 bbox。
 * 行数一致才逐行替换文本（confidence=0.95）；否则/初始化失败/异常/超时/空 → 回退轻量结果。
 */
class HighPrecisionOcrEngine(private val context: Context) : OcrEngine {

    private val local = LocalOcrEngine(context)

    override fun name(): String = "HighPrecisionOcr/PaddleOCR-VL-1.6"

    override fun isAvailable(): Boolean = runCatching { OcrPluginEngineHolder.get(context) != null }.getOrDefault(false)

    override suspend fun recognize(bitmap: Bitmap): LayoutResult = withContext(Dispatchers.Default) {
        val localRes = local.recognize(bitmap)
        val highText = runCatching { withTimeout(90_000L) { runHigh(bitmap) } }.getOrElse {
            Log.w(TAG, "high ocr failed, fallback local: ${it.message}")
            null
        }
        if (highText.isNullOrBlank()) return@withContext localRes
        val highLines = highText.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (highLines.isNotEmpty() && highLines.size == localRes.lines.size) {
            LayoutResult(
                lines = localRes.lines.mapIndexed { i, l -> l.copy(text = highLines[i], confidence = 0.95f) },
                columnCount = localRes.columnCount,
                columnBoundaries = localRes.columnBoundaries
            )
        } else {
            Log.w(TAG, "line mismatch high=${highLines.size} local=${localRes.lines.size}, fallback local")
            localRes
        }
    }

    private fun runHigh(bitmap: Bitmap): String? {
        val engine = OcrPluginEngineHolder.get(context) ?: return null
        val bytes = ByteArrayOutputStream().use { bos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, bos)
            bos.toByteArray()
        }
        val conv = engine.createConversation(ConversationConfig())
        return conv.use { c ->
            val msg = c.sendMessage(Contents.of(Content.Text("OCR:"), Content.ImageBytes(bytes)))
            msg.contents.contents.mapNotNull { (it as? Content.Text)?.text }.joinToString("\n")
        }
    }
}

/** 回退包装：高精度缺失/异常时整体回退轻量引擎。 */
class FallbackOcrEngine(private val high: OcrEngine?, private val local: OcrEngine) : OcrEngine {
    override fun name(): String = if (high?.isAvailable() == true) high.name() else local.name()
    override fun isAvailable(): Boolean = local.isAvailable() || (high?.isAvailable() == true)
    override suspend fun recognize(bitmap: Bitmap): LayoutResult {
        val h = high ?: return local.recognize(bitmap)
        return try {
            h.recognize(bitmap)
        } catch (e: Throwable) {
            Log.w(TAG, "fallback to local: ${e.message}")
            local.recognize(bitmap)
        }
    }
}
