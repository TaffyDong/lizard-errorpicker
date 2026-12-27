package com.lizard.errorpicker.domain.redcircle

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.lizard.errorpicker.data.model.RedCircleCandidate
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** 红圈/红叉检测接口：返回归一化（0—1）候选 */
interface RedCircleDetector {
    fun detect(bitmap: Bitmap): List<RedCircleCandidate>
    fun name(): String
}

/**
 * OpenCV 实现：HSV 红色阈值（含跨越 0/180 两段，放宽以覆盖偏粉/浅红/暗红）→ 形态学开闭 → 轮廓提取。
 * 形状分类：圆形（圆度/填充/长宽比）优先；否则按对角线覆盖率判定红叉（X）。
 */
class OpenCvRedCircleDetector : RedCircleDetector {

    override fun name(): String = "OpenCV"

    override fun detect(bitmap: Bitmap): List<RedCircleCandidate> {
        val rgba = Mat()
        val mask = Mat()
        return try {
            Utils.bitmapToMat(bitmap, rgba)
            // 按图自适应红色掩膜：d = R - max(G,B)，T 由全图中位数+MAD 自适应（见 RedMaskThreshold）
            val imgW = bitmap.width
            val imgH = bitmap.height
            val px = IntArray(imgW * imgH)
            bitmap.getPixels(px, 0, imgW, 0, 0, imgW, imgH)
            val threshold = RedMaskThreshold.computeThreshold(RedMaskThreshold.buildHistogramFromPixels(px))
            val mbytes = ByteArray(imgW * imgH)
            for (i in px.indices) {
                val c = px[i]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                if (RedMaskThreshold.isRed(r, g, b, threshold)) mbytes[i] = 0xFF.toByte()
            }
            mask.create(imgH, imgW, CvType.CV_8UC1)
            mask.put(0, 0, mbytes)
            // 只用 3x3 close 连接断笔；不做强 open（会抹掉细红环）
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)

            val contours = ArrayList<MatOfPoint>()
            Imgproc.findContours(mask, contours, Mat(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

            val w = bitmap.width.toFloat()
            val h = bitmap.height.toFloat()
            val minArea = w * h * 0.0002 // 放宽以提升一次识别成功率
            val maxArea = w * h * 0.30

            contours.mapNotNull { c ->
                val bounding = Imgproc.boundingRect(c)
                val bw = bounding.width
                val bh = bounding.height
                if (bw < 5 || bh < 5) return@mapNotNull null
                val bboxArea = bw.toFloat() * bh.toFloat()
                if (bboxArea < minArea || bboxArea > maxArea) return@mapNotNull null
                val aspect = bw.toFloat() / bh.toFloat().coerceAtLeast(1f)
                if (aspect < 0.40f || aspect > 2.5f) return@mapNotNull null

                val area = Imgproc.contourArea(c)
                val pts2f = MatOfPoint2f(*c.toArray())
                val peri = Imgproc.arcLength(pts2f, true)
                val circularity = if (peri > 1e-3) (4.0 * Math.PI * area / (peri * peri)).toFloat() else 0f

                val center = org.opencv.core.Point()
                val radius = FloatArray(1)
                Imgproc.minEnclosingCircle(pts2f, center, radius)
                val shortSide = minOf(bitmap.width, bitmap.height).toFloat().coerceAtLeast(1f)
                val radiusRatio = radius[0] / shortSide

                val region = regionOf(mask, bounding)
                // 环形（空心圆）判据：中心空心 + 周长闭合 + 圆度/尺寸
                val ring = RedShapeClassifier.ringMetricsFromGrid(region, bw, bh, radiusRatio)
                if (radius[0] >= 6f && RedShapeClassifier.looksLikeRing(ring)) {
                    return@mapNotNull RedCircleCandidate(
                        centerX = (center.x / w).toFloat().coerceIn(0f, 1f),
                        centerY = (center.y / h).toFloat().coerceIn(0f, 1f),
                        radiusX = (radius[0] / w).coerceIn(0f, 1f),
                        radiusY = (radius[0] / h).coerceIn(0f, 1f),
                        confidence = (0.6f + ring.circularity.coerceAtMost(1f) * 0.4f).coerceIn(0f, 1f),
                        circularity = circularity,
                        isCross = false
                    )
                }

                // 红叉（X）：对角线覆盖高、中心横竖线覆盖低（受尺寸下限约束）
                val metrics = RedShapeClassifier.metrics(region, bw, bh)
                if (minOf(bw, bh) >= 6 && radiusRatio >= 0.005f && RedShapeClassifier.looksLikeCross(metrics)) {
                    val cx = (bounding.x + bw / 2f) / w
                    val cy = (bounding.y + bh / 2f) / h
                    val score = RedShapeClassifier.crossScore(metrics)
                    RedCircleCandidate(
                        centerX = cx.coerceIn(0f, 1f),
                        centerY = cy.coerceIn(0f, 1f),
                        radiusX = ((bw / 2f) / w).coerceIn(0f, 1f),
                        radiusY = ((bh / 2f) / h).coerceIn(0f, 1f),
                        confidence = (0.55f + 0.45f * score).coerceIn(0f, 1f),
                        circularity = circularity,
                        isCross = true
                    )
                } else null
            }
        } catch (e: Throwable) {
            Log.w("OpenCvRedCircle", "detect failed: ${e.message}")
            emptyList()
        } finally {
            rgba.release(); mask.release()
        }
    }

    /** 取轮廓外接矩形内的红色布尔网格（供形状分类） */
    private fun regionOf(mask: Mat, r: org.opencv.core.Rect): BooleanArray {
        val sub = mask.submat(r)
        val buf = ByteArray(r.width * r.height)
        sub.get(0, 0, buf)
        sub.release()
        return BooleanArray(buf.size) { buf[it].toInt() != 0 }
    }
}

/**
 * 纯 Kotlin 兜底实现（OpenCV native 不可用时）：
 * 降采样 + 红色像素判定 + 连通域 + 形状分类（圆 / 叉）。
 */
class PixelRedCircleDetector : RedCircleDetector {

    override fun name(): String = "Pixel"

    override fun detect(bitmap: Bitmap): List<RedCircleCandidate> {
        val maxDim = 800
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
        val threshold = RedMaskThreshold.computeThreshold(RedMaskThreshold.buildHistogramFromPixels(pixels))
        for (i in pixels.indices) {
            val c = pixels[i]
            if (RedMaskThreshold.isRed((c ushr 16) and 0xFF, (c ushr 8) and 0xFF, c and 0xFF, threshold)) red[i] = true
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
            while (head < tail) {
                val idx = queue[head++]
                val x = idx % w; val y = idx / w
                count++
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
                if (x > 0) { val n = idx - 1; if (red[n] && !visited[n]) { visited[n] = true; queue[tail++] = n } }
                if (x < w - 1) { val n = idx + 1; if (red[n] && !visited[n]) { visited[n] = true; queue[tail++] = n } }
                if (y > 0) { val n = idx - w; if (red[n] && !visited[n]) { visited[n] = true; queue[tail++] = n } }
                if (y < h - 1) { val n = idx + w; if (red[n] && !visited[n]) { visited[n] = true; queue[tail++] = n } }
                // 8 连通（与 OpenCV findContours 一致），避免细笔画/叉被拆断
                if (x > 0 && y > 0) { val n = idx - w - 1; if (red[n] && !visited[n]) { visited[n] = true; queue[tail++] = n } }
                if (x < w - 1 && y > 0) { val n = idx - w + 1; if (red[n] && !visited[n]) { visited[n] = true; queue[tail++] = n } }
                if (x > 0 && y < h - 1) { val n = idx + w - 1; if (red[n] && !visited[n]) { visited[n] = true; queue[tail++] = n } }
                if (x < w - 1 && y < h - 1) { val n = idx + w + 1; if (red[n] && !visited[n]) { visited[n] = true; queue[tail++] = n } }
            }
            val bw = maxX - minX + 1
            val bh = maxY - minY + 1
            val bboxArea = bw.toFloat() * bh.toFloat()
            val minArea = w * h * 0.0003f // 放宽以提升一次识别成功率
            if (bboxArea < minArea || bboxArea > w * h * 0.30f) continue
            val aspect = bw.toFloat() / bh.coerceAtLeast(1)
            if (aspect < 0.45f || aspect > 2.2f) continue

            val region = BooleanArray(bw * bh) { k ->
                val xx = minX + (k % bw)
                val yy = minY + (k / bw)
                red[yy * w + xx]
            }
            val minSide = minOf(w, h).toFloat().coerceAtLeast(1f)
            val radiusRatio = (minOf(bw, bh) / 2f) / minSide
            val ring = RedShapeClassifier.ringMetricsFromGrid(region, bw, bh, radiusRatio)
            if (minOf(bw, bh) >= 6 && RedShapeClassifier.looksLikeRing(ring)) {
                result.add(
                    RedCircleCandidate(
                        centerX = (((minX + maxX) / 2f) / w).coerceIn(0f, 1f),
                        centerY = (((minY + maxY) / 2f) / h).coerceIn(0f, 1f),
                        radiusX = ((bw / 2f) / w).coerceIn(0f, 1f),
                        radiusY = ((bh / 2f) / h).coerceIn(0f, 1f),
                        confidence = (0.6f + ring.circularity.coerceAtMost(1f) * 0.4f).coerceIn(0f, 1f),
                        circularity = ring.circularity,
                        isCross = false
                    )
                )
                continue
            }
            val metrics = RedShapeClassifier.metrics(region, bw, bh)
            if (minOf(bw, bh) >= 6 && radiusRatio >= 0.005f && RedShapeClassifier.looksLikeCross(metrics)) {
                val score = RedShapeClassifier.crossScore(metrics)
                result.add(
                    RedCircleCandidate(
                        centerX = (((minX + maxX) / 2f) / w).coerceIn(0f, 1f),
                        centerY = (((minY + maxY) / 2f) / h).coerceIn(0f, 1f),
                        radiusX = ((bw / 2f) / w).coerceIn(0f, 1f),
                        radiusY = ((bh / 2f) / h).coerceIn(0f, 1f),
                        confidence = (0.5f + 0.5f * score).coerceIn(0f, 1f),
                        circularity = score,
                        isCross = true
                    )
                )
                continue
            }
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

    fun get(context: Context): RedCircleDetector {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val onnx = RedCircleOnnxDetector(context)
            val opencv: RedCircleDetector? = try {
                openCvReady = OpenCVLoader.initLocal()
                if (openCvReady) OpenCvRedCircleDetector() else null
            } catch (e: Throwable) {
                Log.w("RedCircleDetection", "OpenCV init failed: ${e.message}")
                null
            }
            val selected: RedCircleDetector = FallbackChainRedCircleDetector(onnx, opencv, PixelRedCircleDetector())
            cached = selected
            return selected
        }
    }
}
