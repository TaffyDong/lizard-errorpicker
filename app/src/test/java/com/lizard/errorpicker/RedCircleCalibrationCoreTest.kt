package com.lizard.errorpicker

import com.lizard.errorpicker.domain.redcircle.calibration.RedCircleCalibrationTrainer
import com.lizard.errorpicker.domain.redcircle.calibration.RedCircleFeatureExtractor
import com.lizard.errorpicker.domain.redcircle.calibration.RedCircleLocalModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class RedCircleCalibrationCoreTest {

    private fun ringGrid(n: Int, radius: Float, thickness: Float): BooleanArray {
        val g = BooleanArray(n * n); val c = (n - 1) / 2f
        for (y in 0 until n) for (x in 0 until n) {
            val d = hypot(x - c, y - c)
            if (kotlin.math.abs(d - radius) <= thickness / 2f) g[y * n + x] = true
        }
        return g
    }

    @Test
    fun featureExtractor_returnsFixedDim() {
        val g = ringGrid(64, 24f, 4f)
        val f = RedCircleFeatureExtractor.extract(g, 64, 64)
        assertEquals(RedCircleFeatureExtractor.FEATURE_DIM, f.size)
        // 空网格也返回固定维度、不崩溃
        val empty = RedCircleFeatureExtractor.extract(BooleanArray(16 * 16), 16, 16)
        assertEquals(RedCircleFeatureExtractor.FEATURE_DIM, empty.size)
        assertTrue(f.any { it != 0f })
    }

    @Test
    fun trainer_convergesOnSimpleSeparableData() {
        // 三类在 4 维上可分：circle ~(1,0,0,0), cross ~(0,1,0,0), neg ~(0,0,1,0)
        val data = ArrayList<Pair<FloatArray, Int>>()
        repeat(10) { data.add(floatArrayOf(1f, 0f, 0f, 0f) to 1) }
        repeat(10) { data.add(floatArrayOf(0f, 1f, 0f, 0f) to 2) }
        repeat(15) { data.add(floatArrayOf(0f, 0f, 1f, 0f) to 0) }
        val model = RedCircleCalibrationTrainer.train(data, seed = 7L, epochs = 300, lr = 0.1f)
        assertNotNull(model)
        var correct = 0
        for ((x, y) in data) {
            val p = model!!.predict(x)
            val pred = p.indices.maxByOrNull { p[it] } ?: 0
            if (pred == y) correct++
        }
        assertTrue("训练应能正确分类简单样本: $correct/${data.size}", correct >= (data.size * 0.9).toInt())
    }

    @Test
    fun model_serializationRoundTrip_predictStable() {
        val data = ArrayList<Pair<FloatArray, Int>>()
        repeat(8) { data.add(floatArrayOf(1f, 1f, 0f) to 1) }
        repeat(8) { data.add(floatArrayOf(0f, 1f, 1f) to 2) }
        repeat(10) { data.add(floatArrayOf(1f, 0f, 1f) to 0) }
        val model = RedCircleCalibrationTrainer.train(data, seed = 3L, epochs = 200)!!
        val restored = RedCircleLocalModel.fromJson(model.toJson())
        assertNotNull(restored)
        val p1 = model.predict(floatArrayOf(1f, 1f, 0f))
        val p2 = restored!!.predict(floatArrayOf(1f, 1f, 0f))
        for (i in 0 until 3) assertEquals(p1[i], p2[i], 1e-4f)
    }
}
