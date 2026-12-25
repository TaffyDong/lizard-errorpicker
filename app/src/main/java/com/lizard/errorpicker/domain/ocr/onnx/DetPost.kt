// Ported from radianceskills-dev/ocr (Apache-2.0). See app/src/main/assets/ocr_models/NOTICE.txt
package com.lizard.errorpicker.domain.ocr.onnx

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DetInput(
    val data: FloatArray, // [ph * pw] ink map (0 = white, 1 = ink)
    val height: Int,      // ph (multiple of 32)
    val width: Int,       // pw (multiple of 32)
    val scale: Float,
)

data class DetBox(
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    val score: Float,
)

object DetPost {
    private const val CORE_X_SHRINK = 0.15f
    private const val OUT_STRIDE = 2
    private const val INPUT_MULTIPLE = 32

    fun pageToInput(gray: GrayImage, longSide: Int): DetInput {
        val h = gray.height
        val w = gray.width
        val scale = longSide.toFloat() / max(h, w)
        val nh = max(1, (h * scale).roundToInt())
        val nw = max(1, (w * scale).roundToInt())
        val resized = if (nh != h || nw != w) ImageOps.resize(gray, nw, nh) else gray
        val ph = ceil(nh.toDouble() / INPUT_MULTIPLE).toInt() * INPUT_MULTIPLE
        val pw = ceil(nw.toDouble() / INPUT_MULTIPLE).toInt() * INPUT_MULTIPLE
        val out = FloatArray(ph * pw)
        for (y in 0 until nh) {
            val sRow = y * nw
            val dRow = y * pw
            for (x in 0 until nw) {
                out[dRow + x] = 1.0f - (resized.pixels[sRow + x].toInt() and 0xFF) / 255.0f
            }
        }
        return DetInput(out, ph, pw, scale)
    }

    /** Decode detector output [C, h, w] where channel 0 = core logit, 1 = top dist, 2 = bottom dist. */
    fun decode(
        coreLogit: FloatArray,
        topDist: FloatArray,
        botDist: FloatArray,
        h: Int,
        w: Int,
        thresh: Float = 0.5f,
        minArea: Int = 2,
        growY: Float = 0.0f,
        growX: Float = 0.0f,
    ): List<DetBox> {
        val size = h * w
        val prob = FloatArray(size)
        val mask = ByteArray(size)
        for (i in 0 until size) {
            val p = (1.0 / (1.0 + exp(-coreLogit[i].toDouble()))).toFloat()
            prob[i] = p
            if (p > thresh) mask[i] = 1
        }
        val cc = ImageOps.connectedComponents(mask, w, h, connectivity8 = false)
        if (cc.count <= 1) return emptyList()

        val sumTop = DoubleArray(cc.count)
        val sumBot = DoubleArray(cc.count)
        val sumScore = DoubleArray(cc.count)
        val cnt = IntArray(cc.count)

        for (p in 0 until size) {
            val idx = cc.labels[p]
            if (idx <= 0) continue
            val y = p / w
            val ys = (y + 0.5) * OUT_STRIDE
            sumTop[idx] += ys - topDist[p]
            sumBot[idx] += ys + botDist[p]
            sumScore[idx] += prob[p]
            cnt[idx]++
        }

        val boxes = ArrayList<DetBox>()
        for (i in 1 until cc.count) {
            if (cc.areas[i] < minArea) continue
            val c = max(1, cnt[i])
            val y0 = (sumTop[i] / c).toFloat()
            val y1 = (sumBot[i] / c).toFloat()
            val score = (sumScore[i] / c).toFloat()
            val lh = max(1.0f, y1 - y0)
            val ex = min(CORE_X_SHRINK * lh, 0.5f * lh)
            val x0 = cc.lefts[i] * OUT_STRIDE - ex
            val x1 = (cc.lefts[i] + cc.widths[i]) * OUT_STRIDE + ex
            boxes.add(
                DetBox(
                    x0 = x0 - growX * lh,
                    y0 = y0 - growY * lh,
                    x1 = x1 + growX * lh,
                    y1 = y1 + growY * lh,
                    score = score,
                )
            )
        }
        return boxes
    }
}
