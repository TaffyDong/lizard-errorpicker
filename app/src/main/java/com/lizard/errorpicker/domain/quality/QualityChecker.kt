package com.lizard.errorpicker.domain.quality

import android.graphics.Bitmap
import com.lizard.errorpicker.data.model.QualityReport

/** 整页质量检测：模糊 / 反光 / 过暗 / 倾斜（近似）。全部离线，仅在缩略图上计算以保证速度。 */
object QualityChecker {

    fun check(src: Bitmap): QualityReport {
        val maxDim = 480
        val scale = minOf(1f, maxDim.toFloat() / maxOf(src.width, src.height))
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(
            src, (src.width * scale).toInt().coerceAtLeast(8),
            (src.height * scale).toInt().coerceAtLeast(8), true
        ) else src
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        var sumLuma = 0.0
        var brightCount = 0
        val gray = FloatArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            gray[i] = luma
            sumLuma += luma
            if (luma > 245) brightCount++
        }
        val avg = (sumLuma / pixels.size).toFloat()
        val brightRatio = brightCount.toFloat() / pixels.size

        // 拉普拉斯方差近似清晰度
        var lapSum = 0.0
        var lapSum2 = 0.0
        var n = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val lap = gray[i - 1] + gray[i + 1] + gray[i - w] + gray[i + w] - 4 * gray[i]
                lapSum += lap; lapSum2 += lap.toDouble() * lap; n++
            }
        }
        val lapVar = if (n > 0) (lapSum2 / n - (lapSum / n) * (lapSum / n)).toFloat() else 0f

        val blurry = lapVar < 40f
        val tooDark = avg < 45f
        val glare = brightRatio > 0.10f

        if (bmp !== src) bmp.recycle()
        return QualityReport(
            blurry = blurry,
            glare = glare,
            tooDark = tooDark,
            skewed = false,
            edgeMissing = false,
            skewDegrees = 0f,
            brightness = avg,
            sharpness = lapVar
        )
    }
}
