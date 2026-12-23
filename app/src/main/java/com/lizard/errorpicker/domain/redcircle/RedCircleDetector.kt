package com.lizard.errorpicker.domain.redcircle

import android.graphics.Bitmap
import android.util.Log
import com.lizard.errorpicker.data.model.RedCircleCandidate
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** 红圈检测接口：返回归一化（0—1）红圈候选 */
interface RedCircleDetector {
    fun detect(bitmap: Bitmap): List<RedCircleCandidate>
    fun name(): String
}

/**
 * OpenCV 实现：HSV 红色阈值（含跨越 0/180 两段）→ 形态学开闭 → 轮廓提取。
 * 通过圆度（4πA/P²）、面积、长宽比过滤红叉 / 红批改线 / 红色印刷字。
 */
class OpenCvRedCircleDetector : RedCircleDetector {

    override fun name(): String = "OpenCV"

    override fun detect(bitmap: Bitmap): List<RedCircleCandidate> {
        val rgba = Mat()
        val hsv = Mat()
        val mask1 = Mat()
        val mask2 = Mat()
        val mask = Mat()
        return try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, hsv, Imgproc.COLOR_RGB2HSV)
            // 红色在 HSV 中跨越 0 度两侧
            Core.inRange(hsv, Scalar(0.0, 70.0, 50.0), Scalar(10.0, 255.0, 255.0), mask1)
            Core.inRange(hsv, Scalar(160.0, 70.0, 50.0), Scalar(180.0, 255.0, 255.0), mask2)
            Core.bitwise_or(mask1, mask2, mask)
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)

            val contours = ArrayList<MatOfPoint>()
            Imgproc.findContours(mask, contours, Mat(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

            val w = bitmap.width.toFloat()
            val h = bitmap.height.toFloat()
            val minArea = w * h * 0.0004
            val maxArea = w * h * 0.30

            contours.mapNotNull { c ->
                val area = Imgproc.contourArea(c)
                if (area < minArea || area > maxArea) return@mapNotNull null
                val pts2f = MatOfPoint2f(*c.toArray())
                val peri = Imgproc.arcLength(pts2f, true)
                if (peri <= 1e-3) return@mapNotNull null
                val circularity = (4.0 * Math.PI * area / (peri * peri)).toFloat()
                // 红叉/直线圆度低，直接排除；椭圆圈略低于圆
                if (circularity < 0.55f) return@mapNotNull null
                val center = org.opencv.core.Point()
                val radius = FloatArray(1)
                Imgproc.minEnclosingCircle(pts2f, center, radius)
                if (radius[0] < 6f) return@mapNotNull null
                val bx = org.opencv.core.Rect()
                bx.x = 0
                val bounding = Imgproc.boundingRect(c)
                val aspect = bounding.width.toFloat() / bounding.height.toFloat().coerceAtLeast(1f)
                if (aspect < 0.45f || aspect > 2.2f) return@mapNotNull null
                val fillRatio = (area / (bounding.width.toDouble() * bounding.height.toDouble())).coerceIn(0.0, 1.0).toFloat()
                if (fillRatio < 0.45f) return@mapNotNull null
                RedCircleCandidate(
                    centerX = (center.x / w).toFloat().coerceIn(0f, 1f),
                    centerY = (center.y / h).toFloat().coerceIn(0f, 1f),
                    radiusX = (radius[0] / w).coerceIn(0f, 1f),
                    radiusY = (radius[0] / h).coerceIn(0f, 1f),
                    confidence = (0.5f + circularity * 0.5f).coerceIn(0f, 1f),
                    circularity = circularity
                )
            }
        } catch (e: Throwable) {
            Log.w("OpenCvRedCircle", "detect failed: ${e.message}")
            emptyList()
        } finally {
            rgba.release(); hsv.release(); mask1.release(); mask2.release(); mask.release()
        }
    }
}

/**
 * 纯 Kotlin 兜底实现（OpenCV native 不可用时）：
 * 降采样 + 红色像素判定 + 连通域 + 圆度/填充率近似过滤。
 */
class PixelRedCircleDetector : RedCircleDetector {

    override fun name(): String = "Pixel"

    override fun detect(bitmap: Bitmap): List<RedCircleCandidate> {
        val maxDim = 560
        val scale = minOf(1f, maxDim.toFloat() / maxOf(bitmap.width, bitmap.height))
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1), true
        ) else bitmap
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        val red = BooleanArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            red[i] = r > 100 && r > g * 1.45f && r > b * 1.45f && (r - g) > 40
        }

        val visited = BooleanArray(w * h)
        val result = mutableListOf<RedCircleCandidate>()
        val queue = IntArray(w * h)
        for (start in pixels.indices) {
            if (!red[start] || visited[start]) continue
            var head = 0; var tail = 0
            queue[tail++] = start; visited[start] = true
            var minX = w; var maxX = 0; var minY = h; var maxY = 0
            var count = 0
            var sumX = 0L; var sumY = 0L
            while (head < tail) {
                val idx = queue[head++]
                val x = idx % w; val y = idx / w
                count++
                sumX += x; sumY += y
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
                if (x > 0) { val n = idx - 1; if (red[n] && !visited[n]) { visited[n] = true; queue[tail++] = n } }
                if (x < w - 1) { val n = idx + 1; if (red[n] && !visited[n]) { visited[n] = true; queue[tail++] = n } }
                if (y > 0) { val n = idx - w; if (red[n] && !visited[n]) { visited[n] = true; queue[tail++] = n } }
                if (y < h - 1) { val n = idx + w; if (red[n] && !visited[n]) { visited[n] = true; queue[tail++] = n } }
            }
            val bw = (maxX - minX + 1).toFloat()
            val bh = (maxY - minY + 1).toFloat()
            val area = bw * bh
            val minArea = w * h * 0.0006f
            if (area < minArea || area > w * h * 0.30f) continue
            val aspect = bw / bh.coerceAtLeast(1f)
            if (aspect < 0.45f || aspect > 2.2f) continue
            val fill = count / area
            if (fill < 0.42f) continue // 红叉/线条填充率低
            val cx = (sumX.toFloat() / count) / w
            val cy = (sumY.toFloat() / count) / h
            val rx = (bw / 2f) / w
            val ry = (bh / 2f) / h
            result.add(
                RedCircleCandidate(
                    centerX = cx.coerceIn(0f, 1f),
                    centerY = cy.coerceIn(0f, 1f),
                    radiusX = rx.coerceIn(0f, 1f),
                    radiusY = ry.coerceIn(0f, 1f),
                    confidence = (0.4f + fill * 0.5f).coerceIn(0f, 1f),
                    circularity = fill
                )
            )
        }
        if (bmp !== bitmap) bmp.recycle()
        return result
    }
}

/** 红圈检测器工厂：优先 OpenCV，初始化失败回退纯 Kotlin */
object RedCircleDetection {
    @Volatile
    private var cached: RedCircleDetector? = null

    @Volatile
    var openCvReady: Boolean = false
        private set

    fun get(): RedCircleDetector {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val selected: RedCircleDetector = try {
                openCvReady = OpenCVLoader.initLocal()
                if (openCvReady) OpenCvRedCircleDetector() else PixelRedCircleDetector()
            } catch (e: Throwable) {
                Log.w("RedCircleDetection", "OpenCV init failed, fallback pixel: ${e.message}")
                PixelRedCircleDetector()
            }
            cached = selected
            return selected
        }
    }
}
