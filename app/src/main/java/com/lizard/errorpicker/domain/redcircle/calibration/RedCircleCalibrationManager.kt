package com.lizard.errorpicker.domain.redcircle.calibration

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.data.model.RedCircleCandidate
import com.lizard.errorpicker.domain.crop.BitmapCropper
import kotlin.math.max

/** 候选框 IoU 与样本生成策略（纯逻辑，可 JVM 单测） */
object RedCircleCalibrationPolicy {

    fun iou(a: NormRect, b: NormRect): Float {
        val ix = (minOf(a.right, b.right) - maxOf(a.left, b.left)).coerceAtLeast(0f)
        val iy = (minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)).coerceAtLeast(0f)
        val inter = ix * iy
        val union = a.width * a.height + b.width * b.height - inter
        return if (union <= 0f) 0f else inter / union
    }

    /** 候选框与用户正样本框 IoU > 阈值视为同一目标（不作为负样本） */
    fun isSameTarget(candidate: NormRect, userBoxes: List<NormRect>, iouThreshold: Float = 0.3f): Boolean =
        userBoxes.any { iou(candidate, it) > iouThreshold }

    /** 生成负样本候选索引：与用户标注框不重叠、且非圈/叉标签的候选 */
    fun negativeCandidateIndices(
        candidates: List<NormRect>,
        userBoxes: List<NormRect>,
        iouThreshold: Float = 0.3f
    ): List<Int> = candidates.indices.filter { !isSameTarget(candidates[it], userBoxes, iouThreshold) }

    /** 对候选框做 IoU 去重（保留靠前者） */
    fun dedupe(candidates: List<NormRect>, iouThreshold: Float = 0.4f): List<Int> {
        val kept = ArrayList<Int>()
        candidates.forEachIndexed { i, c ->
            if (kept.none { iou(candidates[it], c) > iouThreshold }) kept.add(i)
        }
        return kept
    }

    /** 融合：negative 概率高且本地分数不高 → 过滤；否则按 argmax 更新类型；保留上限 */
    fun fuse(
        candidates: List<RedCircleCandidate>,
        probs: List<FloatArray>,
        keepProb: Float = 0.5f,
        strongLocal: Float = 0.85f,
        maxCandidates: Int = 30
    ): List<RedCircleCandidate> {
        val out = ArrayList<RedCircleCandidate>()
        for (i in candidates.indices) {
            if (i >= probs.size) break
            val c = candidates[i]; val p = probs[i]
            if (p.size < 3) { out.add(c); continue }
            val arg = p.indices.maxByOrNull { p[it] } ?: 0
            if (arg == CalibrationLabel.NEGATIVE && p[arg] >= keepProb && c.confidence < strongLocal) continue
            if (arg == CalibrationLabel.NEGATIVE && c.confidence >= strongLocal) { out.add(c); continue }
            out.add(c.copy(isCross = arg == CalibrationLabel.CROSS, confidence = max(c.confidence, p[arg]).coerceIn(0f, 1f)))
            if (out.size >= maxCandidates) break
        }
        return out
    }

    fun rectOf(c: RedCircleCandidate): NormRect = NormRect(
        (c.centerX - c.radiusX).coerceIn(0f, 1f),
        (c.centerY - c.radiusY).coerceIn(0f, 1f),
        (c.centerX + c.radiusX).coerceIn(0f, 1f),
        (c.centerY + c.radiusY).coerceIn(0f, 1f)
    )
}

/**
 * 校准管理器：状态/启用判定/后台重训/推理融合。任何异常回退主检测结果。
 */
class RedCircleCalibrationManager(private val context: Context) {

    private val store = RedCircleCalibrationStore(context)

    fun counts(): CalibrationSampleCounts = store.counts()

    fun isEnabled(): Boolean = store.loadModel() != null && store.counts().enabled

    /** 后台重训：读取全部样本 → 特征 → 训练 → 原子保存 */
    fun retrain(): RedCircleLocalModel? = try {
        val samples = store.loadSamples()
        val data = ArrayList<Pair<FloatArray, Int>>()
        for (s in samples) {
            val bmp = store.loadCrop(s) ?: continue
            if (bmp.width < 8 || bmp.height < 8) continue
            data.add(RedCircleFeatureExtractor.extract(bmp) to s.label)
        }
        val model = RedCircleCalibrationTrainer.train(data)
        model?.let { store.saveModel(it); store.saveLastTrainAt(System.currentTimeMillis()) }
        model
    } catch (t: Throwable) {
        Log.w("RedCircleCalib", "retrain 失败：${t.message}"); null
    }

    fun reset() = store.reset()

    /** 在候选上应用本地校准（未启用/异常 → 原样返回） */
    fun enhance(candidates: List<RedCircleCandidate>, bitmap: Bitmap): List<RedCircleCandidate> {
        if (candidates.isEmpty()) return candidates
        val model = runCatching { store.loadModel() }.getOrNull() ?: return candidates
        if (!store.counts().enabled) return candidates
        return try {
            val probs = ArrayList<FloatArray>()
            for (c in candidates) {
                val rect = RedCircleCalibrationPolicy.rectOf(c)
                val crop = runCatching { BitmapCropper.cropRect(bitmap, rect) }.getOrNull()
                probs.add(if (crop != null && crop.width >= 8 && crop.height >= 8) model.predict(RedCircleFeatureExtractor.extract(crop)) else FloatArray(3) { 1f / 3f })
            }
            RedCircleCalibrationPolicy.fuse(candidates, probs)
        } catch (t: Throwable) {
            Log.w("RedCircleCalib", "enhance 失败，回退主检测：${t.message}"); candidates
        }
    }
}
