package com.lizard.errorpicker.domain.redcircle

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.lizard.errorpicker.data.model.RedCircleCandidate
import java.nio.FloatBuffer

/** YOLO 后处理中的原始框（letterbox 像素坐标） */
data class YoloBox(
    val cx: Float,
    val cy: Float,
    val w: Float,
    val h: Float,
    val score: Float,
    val cls: Int
)

/**
 * YOLOv8/v11 后处理纯逻辑（不依赖模型文件，可 JVM 单测）：
 *  - 兼容输出布局 [1, 4+nc, N] 与 [1, N, 4+nc]
 *  - 类别分数若已是 sigmoid（<=1）则不重复激活
 *  - 置信度阈值 + 类别过滤 + NMS + letterbox 反算
 */
object YoloPostProcessor {

    private fun sigmoid(x: Float): Float = (1.0 / (1.0 + Math.exp(-x.toDouble()))).toFloat()

    /**
     * @param flat 模型输出一维数组
     * @param dims 输出形状（可为 [1,C,N] 或 [1,N,C] 或 [C,N]/[N,C]）
     * @param confThreshold 置信度阈值
     * @param keptClasses 允许的类别 id -> isCross（只保留这些）
     * @param sigmoidApplied 类别分数是否已激活
     * @param numClasses 类别数（用于判定布局与截取）
     */
    /** 解析输出张量布局：返回 channels / 锚点数 n / 是否 channels-first */
    private data class OutputLayout(val channels: Int, val n: Int, val channelsFirst: Boolean)

    private fun resolveLayout(dims: LongArray, numClasses: Int): OutputLayout? {
        if (dims.isEmpty()) return null
        val d = dims.map { it.toInt() }
        val channels: Int
        val n: Int
        val channelsFirst: Boolean
        when {
            d.size == 3 && d[1] == 4 + numClasses -> { channels = d[1]; n = d[2]; channelsFirst = true }
            d.size == 3 && d[2] == 4 + numClasses -> { channels = d[2]; n = d[1]; channelsFirst = false }
            d.size == 3 && d[1] <= d[2] -> { channels = d[1]; n = d[2]; channelsFirst = true }
            d.size == 3 -> { channels = d[2]; n = d[1]; channelsFirst = false }
            d.size == 2 && d[0] == 4 + numClasses -> { channels = d[0]; n = d[1]; channelsFirst = true }
            d.size == 2 && d[1] == 4 + numClasses -> { channels = d[1]; n = d[0]; channelsFirst = false }
            d.size == 2 && d[0] <= d[1] -> { channels = d[0]; n = d[1]; channelsFirst = true }
            else -> { channels = d[1]; n = d[0]; channelsFirst = false }
        }
        return OutputLayout(channels, n, channelsFirst)
    }

    /**
     * 判断输出中的类别分数是否已经过 sigmoid（0..1）。
     * 只看类别通道（跳过前 4 个框坐标通道）——框坐标是 letterbox 像素值，可达 640，
     * 若把整个张量一起取 max，会恒 >1 被误判成 logits 再 sigmoid 一次：
     * 已激活的 0 概率被抬到 0.5，几乎全部锚点都越过置信度阈值，产生大量误检。
     */
    fun isSigmoidApplied(flat: FloatArray, dims: LongArray, numClasses: Int): Boolean {
        val layout = resolveLayout(dims, numClasses) ?: return true
        val channels = layout.channels
        val n = layout.n
        if (channels < 4 + numClasses) return true
        var maxV = -Float.MAX_VALUE
        var minV = Float.MAX_VALUE
        for (idx in 0 until n) {
            for (c in 4 until 4 + numClasses) {
                val off = if (layout.channelsFirst) c * n + idx else idx * channels + c
                if (off < 0 || off >= flat.size) continue
                val v = flat[off]
                if (v > maxV) maxV = v
                if (v < minV) minV = v
            }
        }
        if (maxV == -Float.MAX_VALUE) return true
        return maxV <= 1.0001f && minV >= -0.0001f
    }

    fun parse(
        flat: FloatArray,
        dims: LongArray,
        confThreshold: Float,
        keptClasses: Map<Int, Boolean>,
        sigmoidApplied: Boolean,
        numClasses: Int
    ): List<YoloBox> {
        if (flat.isEmpty() || dims.isEmpty()) return emptyList()
        val layout = resolveLayout(dims, numClasses) ?: return emptyList()
        val channels = layout.channels
        val n = layout.n
        val channelsFirst = layout.channelsFirst
        if (channels < 5) return emptyList()
        fun v(c: Int, idx: Int): Float = if (channelsFirst) flat[c * n + idx] else flat[idx * channels + c]
        val boxes = ArrayList<YoloBox>()
        for (idx in 0 until n) {
            if (channelsFirst && (4 * n + idx) >= flat.size) break
            if (!channelsFirst && (idx * channels + channels - 1) >= flat.size) break
            val cx = v(0, idx); val cy = v(1, idx); val w = v(2, idx); val h = v(3, idx)
            var bestScore = -1f; var bestCls = -1
            for (c in 0 until numClasses) {
                val raw = v(4 + c, idx)
                val s = if (sigmoidApplied) raw else sigmoid(raw)
                if (s > bestScore) { bestScore = s; bestCls = c }
            }
            if (bestCls < 0 || bestScore < confThreshold) continue
            if (!keptClasses.containsKey(bestCls)) continue
            boxes.add(YoloBox(cx, cy, w, h, bestScore, bestCls))
        }
        return boxes
    }

    /** 按类别分别做 NMS，返回保留框 */
    fun nms(boxes: List<YoloBox>, iouThreshold: Float): List<YoloBox> {
        val out = ArrayList<YoloBox>()
        for ((cls, group) in boxes.groupBy { it.cls }) {
            val sorted = group.sortedByDescending { it.score }.toMutableList()
            while (sorted.isNotEmpty()) {
                val best = sorted.removeAt(0)
                out.add(best)
                sorted.removeAll { iou(best, it) > iouThreshold }
            }
        }
        return out.sortedByDescending { it.score }
    }

    fun iou(a: YoloBox, b: YoloBox): Float {
        val ax1 = a.cx - a.w / 2; val ax2 = a.cx + a.w / 2
        val ay1 = a.cy - a.h / 2; val ay2 = a.cy + a.h / 2
        val bx1 = b.cx - b.w / 2; val bx2 = b.cx + b.w / 2
        val by1 = b.cy - b.h / 2; val by2 = b.cy + b.h / 2
        val ix = (minOf(ax2, bx2) - maxOf(ax1, bx1)).coerceAtLeast(0f)
        val iy = (minOf(ay2, by2) - maxOf(ay1, by1)).coerceAtLeast(0f)
        val inter = ix * iy
        val union = a.w * a.h + b.w * b.h - inter
        return if (union <= 0f) 0f else inter / union
    }

    /** letterbox 反算：把 letterbox 像素框还原为原图归一化 RedCircleCandidate */
    fun toCandidate(
        box: YoloBox,
        isCross: Boolean,
        scale: Float,
        padX: Float,
        padY: Float,
        imgW: Int,
        imgH: Int
    ): RedCircleCandidate {
        val cx = (box.cx - padX) / scale
        val cy = (box.cy - padY) / scale
        val w = box.w / scale
        val h = box.h / scale
        return RedCircleCandidate(
            centerX = (cx / imgW).coerceIn(0f, 1f),
            centerY = (cy / imgH).coerceIn(0f, 1f),
            radiusX = ((w / 2f) / imgW).coerceIn(0f, 1f),
            radiusY = ((h / 2f) / imgH).coerceIn(0f, 1f),
            confidence = box.score.coerceIn(0f, 1f),
            circularity = 0f,
            isCross = isCross
        )
    }
}

/**
 * 内置预训练 ONNX 红圈/红叉检测器。模型放 assets/models/redcircle_det.onnx（本轮缺失 → isReady()=false，自动回退）。
 * 复用现有 onnxruntime-android；预处理 RGB + letterbox 640 + /255 + NCHW。
 */
class RedCircleOnnxDetector(private val context: Context) : RedCircleDetector {

    companion object {
        private const val TAG = "RedCircleOnnx"
        const val MODEL_ASSET = "models/redcircle_det.onnx"
        const val SHA_ASSET = "models/redcircle_det.onnx.sha256"
        private const val INPUT_SIZE = 640
        private const val CONF = 0.25f
        private const val IOU = 0.45f
        // 无 metadata 时的显式类别配置（0=circle,1=cross）；优先使用 ONNX metadata names
        private val FALLBACK_NAMES = mapOf(0 to "cuo", 1 to "xie", 2 to "bandui", 3 to "wenhao", 4 to "yuanquan")

        /**
         * 类别名 → 业务类型：true=红叉/错号，false=红圈，null=忽略（丢弃）。
         * 训练集类别名为拼音：cuo(错号) / xie(斜线) / bandui(半对) / wenhao(问号) / yuanquan(圆圈)。
         * 必须精确匹配拼音名，避免 "xie" 之类的名字被子串规则误判成叉。
         */
        internal fun classifyClassName(name: String): Boolean? {
            val n = name.lowercase().trim()
            return when (n) {
                "cuo", "cuohao", "cha", "cross", "x", "叉", "错号", "错" -> true
                "yuanquan", "quan", "circle", "圈", "圆圈" -> false
                "xie", "bandui", "wenhao", "slash", "半对", "斜线", "问号" -> null
                else -> when {
                    n.contains("cross") || n.contains("叉") || n.contains("错号") -> true
                    n.contains("circle") || n.contains("圈") -> false
                    else -> null
                }
            }
        }
    }

    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var inputName: String = "images"
    private var numClasses: Int = 2
    private var keptClasses: Map<Int, Boolean> = mapOf(0 to false, 1 to true)
    private var loadState = 0 // 0=uninit,1=ready,2=failed
    private var lastInputW = 0
    private var lastInputH = 0

    fun isReady(): Boolean = ensureInit()

    @Synchronized
    private fun ensureInit(): Boolean {
        if (loadState != 0) return loadState == 1
        return try {
            val bytes = readAsset(MODEL_ASSET) ?: run {
                Log.i(TAG, "未内置 $MODEL_ASSET，回退 OpenCV（记录位置：$SHA_ASSET）")
                loadState = 2; return false
            }
            // 可选 SHA256 校验（若存在 sha 文件）
            readAsset(SHA_ASSET)?.let { shaBytes ->
                val expected = String(shaBytes, Charsets.UTF_8).trim().split(Regex("\\s+")).firstOrNull().orEmpty()
                val actual = sha256(bytes)
                if (expected.isNotBlank() && !actual.equals(expected, true)) {
                    Log.w(TAG, "红圈模型 SHA256 不匹配，回退 OpenCV")
                    loadState = 2; return false
                }
            }
            val e = OrtEnvironment.getEnvironment()
            env = e
            val opts = OrtSession.SessionOptions()
            runCatching { opts.setIntraOpNumThreads(2) }
            val s = e.createSession(bytes, opts)
            session = s
            inputName = s.inputNames.firstOrNull() ?: "images"
            // 尝试从 metadata.names 读取类别映射
            val names = runCatching { s.metadata.customMetadata["names"] }.getOrNull()
            val idToName = parseNames(names) ?: FALLBACK_NAMES
            if (names == null) Log.w(TAG, "ONNX 无 names metadata，使用显式类别配置 $FALLBACK_NAMES")
            numClasses = idToName.size.coerceAtLeast(2)
            // 仅保留圈/叉/错号类别；斜线/半对/问号等类别丢弃
            val filtered = idToName.entries.mapNotNull { e ->
                classifyClassName(e.value)?.let { e.key to it }
            }
            if (filtered.isNotEmpty()) keptClasses = filtered.toMap()
            loadState = 1
            Log.i(TAG, "红圈 ONNX 加载完成 classes=$idToName kept=$keptClasses")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "红圈 ONNX 初始化失败，回退 OpenCV：${t.message}")
            loadState = 2
            false
        }
    }

    override fun name(): String = if (isReady()) "ONNX" else "ONNX(unavailable)"

    override fun detect(bitmap: Bitmap): List<RedCircleCandidate> {
        if (!ensureInit()) return emptyList()
        val e = env ?: return emptyList()
        val s = session ?: return emptyList()
        return try {
            val w = bitmap.width
            val h = bitmap.height
            lastInputW = w; lastInputH = h
            val scale = minOf(INPUT_SIZE.toFloat() / w, INPUT_SIZE.toFloat() / h)
            val nw = (w * scale).toInt().coerceAtLeast(1)
            val nh = (h * scale).toInt().coerceAtLeast(1)
            val padX = (INPUT_SIZE - nw) / 2f
            val padY = (INPUT_SIZE - nh) / 2f
            val resized = Bitmap.createScaledBitmap(bitmap, nw, nh, true)
            val px = IntArray(nw * nh)
            resized.getPixels(px, 0, nw, 0, 0, nw, nh)
            if (resized !== bitmap) resized.recycle()
            val plane = INPUT_SIZE * INPUT_SIZE
            val data = FloatArray(3 * plane)
            for (y in 0 until nh) for (x in 0 until nw) {
                val c = px[y * nw + x]
                val r = ((c ushr 16) and 0xFF) / 255f
                val g = ((c ushr 8) and 0xFF) / 255f
                val b = (c and 0xFF) / 255f
                val idx = (y + padY.toInt()) * INPUT_SIZE + (x + padX.toInt())
                data[idx] = r
                data[plane + idx] = g
                data[2 * plane + idx] = b
            }
            OnnxTensor.createTensor(e, FloatBuffer.wrap(data), longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())).use { tensor ->
                s.run(mapOf(inputName to tensor)).use { res ->
                    val out = res[0] as OnnxTensor
                    val dims = out.info.shape
                    val flat = FloatArray(out.floatBuffer.remaining())
                    out.floatBuffer.get(flat)
                    // 判断是否已 sigmoid：只看类别通道（框坐标是像素值，不能参与判断）
                    val sigmoidApplied = YoloPostProcessor.isSigmoidApplied(flat, dims, numClasses)
                    val boxes = YoloPostProcessor.parse(flat, dims, CONF, keptClasses, sigmoidApplied, numClasses)
                    val kept = YoloPostProcessor.nms(boxes, IOU)
                    kept.mapNotNull { b ->
                        val isCross = keptClasses[b.cls] ?: return@mapNotNull null
                        YoloPostProcessor.toCandidate(b, isCross, scale, padX, padY, w, h)
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "红圈 ONNX 推理失败，回退 OpenCV：${t.message}")
            emptyList()
        }
    }

    private fun readAsset(name: String): ByteArray? =
        runCatching { context.assets.open(name).use { it.readBytes() } }.getOrNull()

    private fun sha256(bytes: ByteArray): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    private fun parseNames(raw: String?): Map<Int, String>? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            // 常见格式：{0: 'circle', 1: 'cross'}
            val map = LinkedHashMap<Int, String>()
            Regex("(\\d+)\\s*:\\s*['\"]([^'\"]+)['\"]").findAll(raw).forEach { m ->
                map[m.groupValues[1].toInt()] = m.groupValues[2]
            }
            if (map.isEmpty()) null else map
        }.getOrNull()
    }

}

/** 检测回退链：ONNX（可用时）→ OpenCV → Pixel；任何异常自动降级，不崩溃。 */
class FallbackChainRedCircleDetector(
    private val onnx: RedCircleOnnxDetector,
    private val opencv: RedCircleDetector?,
    private val pixel: RedCircleDetector
) : RedCircleDetector {
    override fun name(): String = when {
        onnx.isReady() -> "ONNX→OpenCV"
        opencv != null -> "OpenCV"
        else -> "Pixel"
    }

    override fun detect(bitmap: Bitmap): List<RedCircleCandidate> {
        if (onnx.isReady()) {
            try {
                val r = onnx.detect(bitmap)
                if (r.isNotEmpty()) return r
                // 空结果仍给 OpenCV 一次召回机会（模型漏检时兜底）
            } catch (t: Throwable) {
                Log.w("RedCircleDetection", "ONNX detect 失败，回退 OpenCV：${t.message}")
            }
        }
        opencv?.let { try { return it.detect(bitmap) } catch (t: Throwable) { Log.w("RedCircleDetection", "OpenCV 失败，回退 Pixel：${t.message}") } }
        return pixel.detect(bitmap)
    }
}
