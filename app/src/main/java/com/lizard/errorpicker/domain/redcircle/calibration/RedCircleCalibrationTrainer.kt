package com.lizard.errorpicker.domain.redcircle.calibration

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 纯 Kotlin 全量重训（MLP + 类权重 + L2 + 固定种子），后台线程调用。
 * 非增量训练：每次用全部个人样本重训，避免漂移。
 */
object RedCircleCalibrationTrainer {

    fun train(
        data: List<Pair<FloatArray, Int>>,
        seed: Long = 42L,
        epochs: Int = 400,
        lr: Float = 0.05f,
        hidden: Int = 16,
        l2: Float = 1e-4f
    ): RedCircleLocalModel? {
        if (data.isEmpty()) return null
        val inputDim = data.first().first.size
        if (inputDim <= 0) return null
        val n = data.size
        // 均值/方差标准化
        val mean = FloatArray(inputDim)
        for ((x, _) in data) for (j in 0 until inputDim) mean[j] += x.getOrElse(j) { 0f }
        for (j in 0 until inputDim) mean[j] /= n
        val std = FloatArray(inputDim)
        for ((x, _) in data) for (j in 0 until inputDim) {
            val d = x.getOrElse(j) { 0f } - mean[j]; std[j] += d * d
        }
        for (j in 0 until inputDim) std[j] = max(1e-4f, sqrt(std[j] / n))
        val xs = Array(n) { i -> FloatArray(inputDim) { j -> (data[i].first.getOrElse(j) { 0f } - mean[j]) / std[j] } }
        val ys = IntArray(n) { data[it].second }

        // 类别权重（逆频率，缓解负样本过多）
        val counts = IntArray(3)
        ys.forEach { if (it in 0..2) counts[it]++ }
        val classWeight = FloatArray(3) { c -> if (counts[c] == 0) 1f else n.toFloat() / (3f * counts[c]) }

        val rnd = Random(seed)
        val inputDimH = inputDim
        val w1 = FloatArray(hidden * inputDimH) { (rnd.nextFloat() - 0.5f) * 0.2f }
        val b1 = FloatArray(hidden)
        val w2 = FloatArray(3 * hidden) { (rnd.nextFloat() - 0.5f) * 0.2f }
        val b2 = FloatArray(3)

        for (epoch in 0 until epochs) {
            val gw1 = FloatArray(w1.size); val gb1 = FloatArray(b1.size)
            val gw2 = FloatArray(w2.size); val gb2 = FloatArray(b2.size)
            for (i in 0 until n) {
                val x = xs[i]; val y = ys[i]
                val hid = FloatArray(hidden)
                for (hh in 0 until hidden) {
                    var s = b1[hh]; for (j in 0 until inputDimH) s += w1[hh * inputDimH + j] * x[j]
                    hid[hh] = if (s > 0f) s else 0f
                }
                val logits = FloatArray(3)
                for (c in 0 until 3) {
                    var s = b2[c]; for (hh in 0 until hidden) s += w2[c * hidden + hh] * hid[hh]
                    logits[c] = s
                }
                var mx = logits.max(); var sum = 0f
                val p = FloatArray(3)
                for (c in 0 until 3) { p[c] = exp((logits[c] - mx).toDouble()).toFloat(); sum += p[c] }
                for (c in 0 until 3) p[c] /= sum
                val cw = if (y in 0..2) classWeight[y] else 1f
                val dlogits = FloatArray(3) { c -> (p[c] - if (c == y) 1f else 0f) * cw / n }
                // 反向
                for (c in 0 until 3) {
                    gb2[c] += dlogits[c]
                    for (hh in 0 until hidden) gw2[c * hidden + hh] += dlogits[c] * hid[hh]
                }
                val dhid = FloatArray(hidden)
                for (hh in 0 until hidden) {
                    var s = 0f; for (c in 0 until 3) s += dlogits[c] * w2[c * hidden + hh]
                    dhid[hh] = if (hid[hh] > 0f) s else 0f
                }
                for (hh in 0 until hidden) {
                    gb1[hh] += dhid[hh]
                    for (j in 0 until inputDimH) gw1[hh * inputDimH + j] += dhid[hh] * x[j]
                }
            }
            // 更新（含 L2）
            for (k in w1.indices) w1[k] -= lr * (gw1[k] + l2 * w1[k])
            for (k in b1.indices) b1[k] -= lr * gb1[k]
            for (k in w2.indices) w2[k] -= lr * (gw2[k] + l2 * w2[k])
            for (k in b2.indices) b2[k] -= lr * gb2[k]
        }
        return RedCircleLocalModel(
            inputDim = inputDim,
            hiddenDim = hidden,
            mean = mean,
            std = std,
            w1 = w1, b1 = b1, w2 = w2, b2 = b2,
            sampleCounts = mapOf(
                "negative" to counts[0], "circle" to counts[1], "cross" to counts[2]
            ),
            updatedAt = System.currentTimeMillis()
        )
    }
}
