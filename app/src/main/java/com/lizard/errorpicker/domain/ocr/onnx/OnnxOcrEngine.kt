// Orchestrator for Indra v1.2.0 on-device OCR (det + rec_cjk + math), adapted to
// com.lizard.errorpicker OcrEngine contract. Engine code ported from
// radianceskills-dev/ocr (Apache-2.0); weights OpenRAIL-M (see NOTICE.txt / MODEL_LICENSES.md).
package com.lizard.errorpicker.domain.ocr.onnx

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.lizard.errorpicker.data.model.LayoutResult
import com.lizard.errorpicker.data.model.OcrTextLine
import org.json.JSONObject
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest
import kotlin.math.max

/**
 * Real on-device OCR engine (100% offline). Lazily loads ONNX sessions; verifies model SHA256.
 * Any failure (missing/corrupt/checksum mismatch/op error) -> degrade to empty layout (no crash, no fake).
 */
class OnnxOcrEngine(private val context: Context) : AutoCloseable {

    companion object {
        const val TAG = "LocalOcrEngine"
        const val MODEL_VERSION = "Indra v1.2.0"
        private const val ASSET_DIR = "ocr_models"
        private const val MIN_CONF = 0.25f
        private const val MAX_INPUT_SIDE = 2000
    }

    private data class LineOut(val text: String, val latex: String?, val conf: Float, val box: FloatArray)

    private val env: OrtEnvironment? = runCatching { OrtEnvironment.getEnvironment() }.getOrNull()
    private var det: OrtSession? = null
    private var rec: OrtSession? = null
    private var mathReader: MathReader? = null
    private var vocab: Vocab? = null
    private var longSide = 1024
    private var recHeight = 32

    @Volatile
    private var state = 0 // 0=uninit, 1=ready, 2=failed

    fun isReady(): Boolean = ensureInit()

    @Synchronized
    private fun ensureInit(): Boolean {
        if (state != 0) return state == 1
        val t0 = System.currentTimeMillis()
        return try {
            initAll()
            state = 1
            Log.i(TAG, "模型加载完成 $MODEL_VERSION，用时 ${System.currentTimeMillis() - t0}ms")
            true
        } catch (e: Throwable) {
            state = 2
            Log.w(TAG, "模型加载失败，降级为空识别：${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    private fun initAll() {
        val e = env ?: error("ONNX Runtime 环境不可用")
        verifyAssets(listOf("det.onnx", "rec_cjk.onnx", "meta.json"))
        val opts = OrtSession.SessionOptions().apply {
            runCatching { setIntraOpNumThreads(max(1, Runtime.getRuntime().availableProcessors().coerceAtMost(4))) }
            runCatching { setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT) }
        }
        det = e.createSession(readAsset("det.onnx"), opts)
        rec = e.createSession(readAsset("rec_cjk.onnx"), opts)
        val meta = JSONObject(String(readAsset("meta.json"), Charsets.UTF_8))
        vocab = Vocab.fromJson(meta.getString("vocab_cjk"))
        longSide = meta.optInt("det_long_side", 1024)
        recHeight = meta.optInt("rec_height", 32)

        val mathFiles = listOf("mathcls.onnx", "math_enc.onnx", "math_dec_init.onnx", "math_dec_step.onnx", "math_meta.json")
        if (mathFiles.all { hasAsset(it) }) {
            try {
                val cls = e.createSession(readAsset("mathcls.onnx"), opts)
                val enc = e.createSession(readAsset("math_enc.onnx"), opts)
                val init = e.createSession(readAsset("math_dec_init.onnx"), opts)
                val step = e.createSession(readAsset("math_dec_step.onnx"), opts)
                mathReader = MathReader.create(e, String(readAsset("math_meta.json"), Charsets.UTF_8), cls, enc, init, step)
                Log.i(TAG, "公式模块已加载（math_enc + math_dec_init/step）")
            } catch (t: Throwable) {
                Log.w(TAG, "公式模块加载失败，仅启用文本识别：${t.message}")
                mathReader = null
            }
        }
    }

    /** Blocking inference (call from Dispatchers.Default). Returns empty layout on any failure. */
    fun recognize(bitmap: Bitmap): LayoutResult {
        if (!ensureInit()) return LayoutResult(emptyList())
        val e = env!!
        val detSession = det!!
        val recSession = rec!!
        val vcb = vocab!!
        return try {
            val gray = prepareGray(bitmap)
            val boxes = detect(gray, detSession, e)
            if (boxes.isEmpty()) {
                Log.i(TAG, "未检测到文本行（det boxes=0）")
                return LayoutResult(emptyList())
            }
            val outs = recognizeLines(gray, boxes, recSession, vcb, e)
            val w = gray.width.toFloat()
            val h = gray.height.toFloat()
            val sorted = outs
                .filter { it.text.isNotBlank() || !it.latex.isNullOrBlank() }
                .sortedWith(compareBy({ it.box[1] }, { it.box[0] }))
            val lines = sorted.map { r ->
                OcrTextLine(
                    text = r.text,
                    left = (r.box[0] / w).coerceIn(0f, 1f),
                    top = (r.box[1] / h).coerceIn(0f, 1f),
                    right = (r.box[2] / w).coerceIn(0f, 1f),
                    bottom = (r.box[3] / h).coerceIn(0f, 1f),
                    confidence = r.conf,
                    latex = r.latex,
                    isFormula = !r.latex.isNullOrBlank()
                )
            }
            Log.i(TAG, "识别 ${lines.size} 行（公式 ${lines.count { it.isFormula }}），${gray.width}x${gray.height}")
            LayoutResult(lines = lines)
        } catch (t: Throwable) {
            Log.w(TAG, "推理失败，降级为空识别：${t.javaClass.simpleName}: ${t.message}")
            LayoutResult(emptyList())
        }
    }

    private fun prepareGray(bitmap: Bitmap): GrayImage {
        val w = bitmap.width
        val h = bitmap.height
        val m = max(w, h)
        val bmp = if (m > MAX_INPUT_SIDE) {
            val s = MAX_INPUT_SIDE.toFloat() / m
            Bitmap.createScaledBitmap(bitmap, (w * s).toInt().coerceAtLeast(1), (h * s).toInt().coerceAtLeast(1), true)
        } else bitmap
        return try {
            ImageOps.bitmapToGray(bmp)
        } finally {
            if (bmp !== bitmap) bmp.recycle()
        }
    }

    private fun detect(gray: GrayImage, detSession: OrtSession, e: OrtEnvironment): List<FloatArray> {
        val input = DetPost.pageToInput(gray, longSide)
        OnnxTensor.createTensor(
            e, FloatBuffer.wrap(input.data),
            longArrayOf(1, 1, input.height.toLong(), input.width.toLong())
        ).use { tensor ->
            detSession.run(mapOf("x" to tensor)).use { res ->
                val out = res[0] as OnnxTensor
                val shape = out.info.shape // [1, C, h, w]
                val oh = shape[2].toInt()
                val ow = shape[3].toInt()
                val plane = oh * ow
                val buf = out.floatBuffer
                val core = FloatArray(plane); val top = FloatArray(plane); val bot = FloatArray(plane)
                buf.position(0); buf.get(core)
                buf.position(plane); buf.get(top)
                buf.position(2 * plane); buf.get(bot)
                val boxes = DetPost.decode(core, top, bot, oh, ow)
                val gw = gray.width.toFloat(); val gh = gray.height.toFloat()
                return boxes.map { b ->
                    floatArrayOf(
                        (b.x0 / input.scale).coerceIn(0f, gw),
                        (b.y0 / input.scale).coerceIn(0f, gh),
                        (b.x1 / input.scale).coerceIn(0f, gw),
                        (b.y1 / input.scale).coerceIn(0f, gh)
                    )
                }
            }
        }
    }

    private fun recognizeLines(
        gray: GrayImage,
        boxes: List<FloatArray>,
        recSession: OrtSession,
        vcb: Vocab,
        e: OrtEnvironment,
    ): List<LineOut> {
        val n = boxes.size
        val crops = boxes.map { RecPreproc.cropLine(gray, it, height = recHeight, window = 1) }
        val outs = arrayOfNulls<LineOut>(n)

        // 1) text recognition on all boxes (rec_cjk + CTC)
        val widths = IntArray(crops.size) { crops[it].width }
        val textReq = setOf("ids", "logits", "lengths")
        for (part in RecPreproc.widthBatches(widths)) {
            val padded = RecPreproc.padBatch(part.map { crops[it] })
            OnnxTensor.createTensor(
                e, FloatBuffer.wrap(padded.data),
                longArrayOf(padded.batchSize.toLong(), 1, padded.height.toLong(), padded.maxWidth.toLong())
            ).use { xTensor ->
                OnnxTensor.createTensor(e, LongBuffer.wrap(padded.widths), longArrayOf(padded.batchSize.toLong())).use { wTensor ->
                    recSession.run(mapOf("x" to xTensor, "widths" to wTensor), textReq).use result@{ res ->
                        val named = HashMap<String, OnnxTensor>()
                        for (entry in res) named[entry.key] = entry.value as OnnxTensor
                        val idsT = named["ids"] ?: return@result
                        val lenT = named["lengths"] ?: return@result
                        val logitsT = named["logits"]
                        val maxT = idsT.info.shape[1].toInt()
                        val idsBuf = idsT.longBuffer
                        val lenBuf = lenT.longBuffer
                        val vocabSize = logitsT?.info?.shape?.getOrNull(2)?.toInt() ?: 0
                        val logitsBuf = logitsT?.floatBuffer
                        for (k in part.indices) {
                            val j = part[k]
                            val len = lenBuf.get(k).toInt().coerceIn(0, maxT)
                            val rowOff = k * maxT
                            val kept = ArrayList<Int>()
                            var confSum = 0.0
                            var cnt = 0
                            var prev = -1L
                            for (t in 0 until len) {
                                val id = idsBuf.get(rowOff + t)
                                val isNew = (t == 0 || id != prev)
                                prev = id
                                if (id != 0L && isNew) {
                                    kept.add(id.toInt())
                                    cnt++
                                    confSum += if (logitsBuf != null && vocabSize > 0) {
                                        val lOff = (rowOff + t) * vocabSize
                                        var mx = Float.NEGATIVE_INFINITY
                                        for (v in 0 until vocabSize) { val lv = logitsBuf.get(lOff + v); if (lv > mx) mx = lv }
                                        var sum = 0.0
                                        for (v in 0 until vocabSize) sum += kotlin.math.exp((logitsBuf.get(lOff + v) - mx).toDouble())
                                        kotlin.math.exp((logitsBuf.get(lOff + id.toInt()) - mx).toDouble()) / sum
                                    } else 1.0
                                }
                            }
                            val conf = if (cnt > 0) (confSum / cnt).toFloat() else 0f
                            val text = if (kept.isNotEmpty()) vcb.decode(kept) else ""
                            outs[j] = LineOut(text, null, conf, boxes[j])
                        }
                    }
                }
            }
        }

        // 2) math recognition on boxes flagged by mathcls; fall back to text result if it fails
        val mr = mathReader
        if (mr != null) {
            runCatching {
                val flags = mr.flags(crops)
                val mathIdx = flags.indices.filter { flags[it] }
                if (mathIdx.isNotEmpty()) {
                    val mathBoxes = mathIdx.map { boxes[it] }
                    val mathRes = mr.read(gray, mathBoxes)
                    for (mi in mathIdx.indices) {
                        val j = mathIdx[mi]
                        val (text, conf) = mathRes[mi]
                        if (text.isNotBlank()) {
                            val latex = text.trim().removePrefix("$").removeSuffix("$").trim()
                            outs[j] = LineOut(if (latex.isNotEmpty()) latex else text, latex.ifEmpty { text }, if (conf > 0f) conf else 0.9f, boxes[j])
                        }
                    }
                }
            }.onFailure { Log.w(TAG, "公式识别失败，保留文本结果：${it.message}") }
        }

        return outs.filterNotNull().filter { it.text.isNotBlank() || !it.latex.isNullOrBlank() }
    }

    // ---------------- asset helpers ----------------

    private fun hasAsset(name: String): Boolean =
        runCatching { context.assets.open("$ASSET_DIR/$name").use { }; true }.getOrDefault(false)

    private fun readAsset(name: String): ByteArray =
        context.assets.open("$ASSET_DIR/$name").use { it.readBytes() }

    private fun verifyAssets(files: List<String>) {
        val expected = runCatching {
            val txt = String(readAsset("models.sha256"), Charsets.UTF_8)
            txt.lineSequence().mapNotNull { line ->
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size >= 2) parts[1] to parts[0].lowercase() else null
            }.toMap()
        }.getOrElse { emptyMap() }
        if (expected.isEmpty()) {
            Log.w(TAG, "缺少 models.sha256，跳过完整性校验")
            return
        }
        for (name in files) {
            val want = expected[name] ?: error("models.sha256 缺少 $name")
            val got = sha256(readAsset(name))
            require(got.equals(want, ignoreCase = true)) { "模型校验失败：$name" }
        }
    }

    private fun sha256(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    override fun close() {
        runCatching { mathReader?.close() }
        runCatching { det?.close() }
        runCatching { rec?.close() }
        mathReader = null; det = null; rec = null
    }
}
