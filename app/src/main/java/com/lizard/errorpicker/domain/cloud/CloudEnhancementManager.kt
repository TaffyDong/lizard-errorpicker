package com.lizard.errorpicker.domain.cloud

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.data.model.RedCircleCandidate
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** 云端红圈结果融合（纯逻辑，可单测） */
object CloudRedCircleFusion {
    data class CloudBox(val rect: NormRect, val isCross: Boolean, val confidence: Float)

    fun iou(a: NormRect, b: NormRect): Float {
        val ix = (minOf(a.right, b.right) - maxOf(a.left, b.left)).coerceAtLeast(0f)
        val iy = (minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)).coerceAtLeast(0f)
        val inter = ix * iy
        val union = a.width * a.height + b.width * b.height - inter
        return if (union <= 0f) 0f else inter / union
    }

    fun rectOf(c: RedCircleCandidate): NormRect = NormRect(
        (c.centerX - c.radiusX).coerceIn(0f, 1f), (c.centerY - c.radiusY).coerceIn(0f, 1f),
        (c.centerX + c.radiusX).coerceIn(0f, 1f), (c.centerY + c.radiusY).coerceIn(0f, 1f)
    )

    /**
     * 与本地候选 IoU 匹配：云端补漏检；冲突时本地高置信（>=strongLocal，视为 ONNX 高置信）优先，
     * 否则用云端结果覆盖。
     */
    fun fuse(local: List<RedCircleCandidate>, cloud: List<CloudBox>, strongLocal: Float = 0.85f, iouThreshold: Float = 0.3f): List<RedCircleCandidate> {
        val result = local.toMutableList()
        for (cb in cloud) {
            var bestIdx = -1; var bestIou = 0f
            result.forEachIndexed { i, c ->
                val v = iou(rectOf(c), cb.rect)
                if (v > bestIou) { bestIou = v; bestIdx = i }
            }
            val cloudCand = RedCircleCandidate(
                centerX = (cb.rect.left + cb.rect.right) / 2f,
                centerY = (cb.rect.top + cb.rect.bottom) / 2f,
                radiusX = cb.rect.width / 2f,
                radiusY = cb.rect.height / 2f,
                confidence = cb.confidence.coerceIn(0f, 1f),
                circularity = 0f, isCross = cb.isCross
            )
            if (bestIdx >= 0 && bestIou >= iouThreshold) {
                if (result[bestIdx].confidence < strongLocal) result[bestIdx] = cloudCand
                // 否则保留本地高置信
            } else {
                result.add(cloudCand)
            }
        }
        return result
    }
}

/**
 * 云端增强管理器：默认关闭；失败/超时/401/非 JSON 全部回退本地。
 */
class CloudEnhancementManager(context: Context) {

    private val store = CloudEnhancementStore(context)

    fun config(): CloudEnhancementConfig = store.load()
    fun saveConfig(c: CloudEnhancementConfig) = store.save(c)
    fun clearConfig() = store.clear()

    /** 测试连接：发一个极小文本请求 */
    suspend fun testConnection(): Result<String> {
        val cfg = store.load()
        val c = if (cfg.apiKey.isBlank() || cfg.baseUrl.isBlank()) return Result.failure(IllegalStateException("未配置"))
        else cfg.copy(enabled = true)
        return HttpOpenAiCompatibleClient(c, connectTimeoutMs = 8000, readTimeoutMs = 8000)
            .chatVision(onePixelJpeg(), "ping", jsonMode = false).map { "连接成功" }
    }

    /**
     * 拉取服务端可用模型列表：使用传入的当前配置（无需先保存），仅需 baseUrl + apiKey。
     * 调用 OpenAI 兼容的 GET {baseUrl}/models，解析 data[].id。
     */
    suspend fun fetchModels(cfg: CloudEnhancementConfig = store.load()): Result<List<String>> {
        if (cfg.baseUrl.isBlank() || cfg.apiKey.isBlank())
            return Result.failure(IllegalStateException("请先填写 Base URL 和 API Key"))
        return HttpOpenAiCompatibleClient(cfg.copy(enabled = true), connectTimeoutMs = 10000, readTimeoutMs = 10000)
            .listModels()
    }

    suspend fun enhanceRedCircles(local: List<RedCircleCandidate>, bitmap: Bitmap): List<RedCircleCandidate> {
        val cfg = store.load()
        if (!cfg.usable || !cfg.enhanceRedCircle) return local
        return runCatching {
            val b64 = compressToBase64(bitmap)
            val prompt = "只检测图片中的红圈和红叉，输出 JSON：{\"circles\":[{\"bbox\":[x1,y1,x2,y2],\"confidence\":0.9}],\"crosses\":[...]}，坐标为相对原图归一化 0~1，不要输出多余文字。"
            val content = HttpOpenAiCompatibleClient(cfg).chatVision(b64, prompt, jsonMode = true).getOrThrow()
            val json = JSONObject(CloudJsonUtil.extractJsonObject(content))
            val cloud = ArrayList<CloudRedCircleFusion.CloudBox>()
            fun parse(key: String, isCross: Boolean) {
                val arr = json.optJSONArray(key) ?: return
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val b = o.optJSONArray("bbox") ?: continue
                    if (b.length() < 4) continue
                    val l = b.optDouble(0).toFloat(); val t = b.optDouble(1).toFloat()
                    val r = b.optDouble(2).toFloat(); val bo = b.optDouble(3).toFloat()
                    if (r <= l || bo <= t) continue
                    cloud.add(CloudRedCircleFusion.CloudBox(NormRect(l, t, r, bo), isCross, o.optDouble("confidence", 0.8).toFloat()))
                }
            }
            parse("circles", false); parse("crosses", true)
            CloudRedCircleFusion.fuse(local, cloud)
        }.getOrElse {
            Log.w("CloudEnhance", "红圈增强失败，回退本地：${it.javaClass.simpleName}")
            local
        }
    }

    suspend fun enhanceOcrText(crop: Bitmap, localText: String): String {
        val cfg = store.load()
        if (!cfg.usable || !cfg.enhanceOcr) return localText
        return runCatching {
            val b64 = compressToBase64(crop)
            val prompt = "只识别图片中的中文、英文和数学公式，忽略其他语言；公式用 LaTeX。只输出 JSON：{\"text\":\"...\"}"
            val content = HttpOpenAiCompatibleClient(cfg).chatVision(b64, prompt, jsonMode = true).getOrThrow()
            val json = JSONObject(CloudJsonUtil.extractJsonObject(content))
            val t = json.optString("text", "")
            if (t.isBlank()) localText else t
        }.getOrElse {
            Log.w("CloudEnhance", "OCR 增强失败，回退本地：${it.javaClass.simpleName}")
            localText
        }
    }

    private fun compressToBase64(bitmap: Bitmap): String {
        val maxSide = 1280
        val scale = minOf(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) else bitmap
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 80, bos)
        if (bmp !== bitmap) bmp.recycle()
        return Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    }

    private fun onePixelJpeg(): String {
        val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val bos = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.JPEG, 80, bos)
        return Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    }
}
