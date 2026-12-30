package com.lizard.errorpicker.domain.redcircle.calibration

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.exp

/**
 * 个人本地轻量模型：MLP inputDim → hidden(ReLU) → 3 softmax(0=negative,1=circle,2=cross)。
 * 含标准化参数；可 JSON 序列化/反序列化（损坏安全返回 null）。
 */
data class RedCircleLocalModel(
    val featureVersion: Int = RedCircleFeatureExtractor.FEATURE_VERSION,
    val inputDim: Int,
    val hiddenDim: Int = 16,
    val labels: List<String> = listOf("negative", "circle", "cross"),
    val mean: FloatArray,
    val std: FloatArray,
    val w1: FloatArray, // [hiddenDim * inputDim]
    val b1: FloatArray, // [hiddenDim]
    val w2: FloatArray, // [3 * hiddenDim]
    val b2: FloatArray, // [3]
    val sampleCounts: Map<String, Int> = emptyMap(),
    val updatedAt: Long = 0L
) {
    fun predict(features: FloatArray): FloatArray {
        val x = FloatArray(inputDim) {
            val v = if (it < features.size) features[it] else 0f
            val s = if (it < std.size && std[it] > 1e-5f) std[it] else 1f
            (v - (mean.getOrElse(it) { 0f })) / s
        }
        val hid = FloatArray(hiddenDim)
        for (i in 0 until hiddenDim) {
            var s = b1.getOrElse(i) { 0f }
            for (j in 0 until inputDim) s += w1[i * inputDim + j] * x[j]
            hid[i] = if (s > 0f) s else 0f
        }
        val logits = FloatArray(3)
        var mx = -Float.MAX_VALUE
        for (c in 0 until 3) {
            var s = b2.getOrElse(c) { 0f }
            for (i in 0 until hiddenDim) s += w2[c * hiddenDim + i] * hid[i]
            logits[c] = s
            if (s > mx) mx = s
        }
        var sum = 0f
        for (c in 0 until 3) { logits[c] = exp((logits[c] - mx).toDouble()).toFloat(); sum += logits[c] }
        if (sum <= 0f) return FloatArray(3) { 1f / 3f }
        for (c in 0 until 3) logits[c] /= sum
        return logits
    }

    fun toJson(): String {
        val o = JSONObject()
        o.put("featureVersion", featureVersion)
        o.put("inputDim", inputDim)
        o.put("hiddenDim", hiddenDim)
        o.put("labels", JSONArray(labels))
        o.put("mean", JSONArray(mean.map { it.toDouble() }))
        o.put("std", JSONArray(std.map { it.toDouble() }))
        o.put("w1", JSONArray(w1.map { it.toDouble() }))
        o.put("b1", JSONArray(b1.map { it.toDouble() }))
        o.put("w2", JSONArray(w2.map { it.toDouble() }))
        o.put("b2", JSONArray(b2.map { it.toDouble() }))
        val sc = JSONObject(); sampleCounts.forEach { (k, v) -> sc.put(k, v) }
        o.put("sampleCounts", sc)
        o.put("updatedAt", updatedAt)
        return o.toString()
    }

    companion object {
        private fun floats(a: JSONArray?): FloatArray {
            if (a == null) return FloatArray(0)
            return FloatArray(a.length()) { a.optDouble(it, 0.0).toFloat() }
        }

        fun fromJson(json: String?): RedCircleLocalModel? {
            if (json.isNullOrBlank()) return null
            return runCatching {
                val o = JSONObject(json)
                val labelsArr = o.optJSONArray("labels")
                val labels = if (labelsArr == null) listOf("negative", "circle", "cross")
                else (0 until labelsArr.length()).map { labelsArr.optString(it) }
                val scObj = o.optJSONObject("sampleCounts")
                val sc = LinkedHashMap<String, Int>()
                scObj?.keys()?.forEach { k -> sc[k] = scObj.optInt(k) }
                RedCircleLocalModel(
                    featureVersion = o.optInt("featureVersion", RedCircleFeatureExtractor.FEATURE_VERSION),
                    inputDim = o.getInt("inputDim"),
                    hiddenDim = o.optInt("hiddenDim", 16),
                    labels = labels,
                    mean = floats(o.optJSONArray("mean")),
                    std = floats(o.optJSONArray("std")),
                    w1 = floats(o.optJSONArray("w1")),
                    b1 = floats(o.optJSONArray("b1")),
                    w2 = floats(o.optJSONArray("w2")),
                    b2 = floats(o.optJSONArray("b2")),
                    sampleCounts = sc,
                    updatedAt = o.optLong("updatedAt")
                )
            }.getOrNull()
        }
    }
}
