package com.lizard.errorpicker.domain.redcircle

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 图像自适应红色掩膜阈值（纯 Kotlin，可 JVM 单测）。
 *
 * 红度定义：d(p) = R - max(G,B)（0~255 区间外的负值保留，范围 -255..255）。
 * 取全图（可降采样）d 的中位数 median 与 MAD，阈值 T = clamp(median + k*MAD, 下限, 上界)：
 *  - 低饱和淡粉红手写（d 约 8~27、S 很低）也能被 d>=T 捕获（本样例图 T=8）；
 *  - 对偏暖/偏红整图有安全阀：若 d>=T 占比 >20%，抬高到 d 的 p99.5 并迭代，避免整图当红。
 */
object RedMaskThreshold {

    const val D_MIN = -255
    const val D_MAX = 255
    private const val HIST_SIZE = D_MAX - D_MIN + 1 // 511

    const val LOWER = 8       // 阈值下限（本样例图 T=8）
    const val K = 6           // median + K*MAD
    const val UPPER = 220     // 阈值上界
    const val MAX_FRACTION = 0.20f // 掩膜占比上限（安全阀）
    const val MIN_R = 40      // 弱绝对亮度下限，避免纯黑噪声

    fun redness(r: Int, g: Int, b: Int): Int = r - max(g, b)

    fun isRed(r: Int, g: Int, b: Int, threshold: Int, minR: Int = MIN_R): Boolean =
        redness(r, g, b) >= threshold && r >= minR

    /** 由像素数组构建 d 的直方图（index = d - D_MIN） */
    fun buildHistogramFromPixels(pixels: IntArray): IntArray {
        val hist = IntArray(HIST_SIZE)
        for (c in pixels) {
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val d = redness(r, g, b).coerceIn(D_MIN, D_MAX)
            hist[d - D_MIN]++
        }
        return hist
    }

    /** 直方图 → 自适应阈值 T */
    fun computeThreshold(hist: IntArray): Int {
        val n = hist.sum()
        if (n == 0) return LOWER
        val med = medianIndex(hist) + D_MIN
        // MAD 直方图（index=偏差 0..255）
        val madHist = IntArray(256)
        for (i in hist.indices) {
            val c = hist[i]
            if (c > 0) {
                val d = i + D_MIN
                madHist[min(abs(d - med), 255)] += c
            }
        }
        val mad = medianIndex(madHist)
        var t = max(LOWER, med + K * mad)
        var frac = fractionAtLeast(hist, t)
        if (frac > MAX_FRACTION) {
            // 安全阀：整图偏暖/偏红 → 抬到 p99.5 并迭代抬高，直到占比 ≤ 上限
            t = max(t, dValueAtPercentile(hist, 0.995))
            while (frac > MAX_FRACTION && t < UPPER) {
                t++
                frac = fractionAtLeast(hist, t)
            }
        }
        return t.coerceIn(0, UPPER)
    }

    /** d>=threshold 的像素占比 */
    fun fractionAtLeast(hist: IntArray, threshold: Int): Float {
        val n = hist.sum()
        if (n == 0) return 0f
        var c = 0
        for (i in hist.indices) {
            if (i + D_MIN >= threshold) c += hist[i]
        }
        return c.toFloat() / n
    }

    private fun medianIndex(hist: IntArray): Int {
        val n = hist.sum()
        if (n == 0) return 0
        val target = (n - 1) / 2
        var cum = 0
        for (i in hist.indices) {
            cum += hist[i]
            if (cum > target) return i
        }
        return hist.size - 1
    }

    private fun dValueAtPercentile(hist: IntArray, p: Double): Int {
        val n = hist.sum()
        if (n == 0) return D_MIN
        val target = (p * (n - 1)).toInt()
        var cum = 0
        for (i in hist.indices) {
            cum += hist[i]
            if (cum > target) return i + D_MIN
        }
        return D_MAX
    }
}
