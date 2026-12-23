package com.lizard.errorpicker.domain.crop

import com.lizard.errorpicker.data.model.LassoAction
import com.lizard.errorpicker.data.model.LassoPolygon
import com.lizard.errorpicker.data.model.LassoType
import com.lizard.errorpicker.data.model.NormPoint
import com.lizard.errorpicker.data.model.NormRect
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * 套索几何处理核心（纯 Kotlin，无 Android 依赖，便于单元测试）。
 *
 * 职责：
 *  - 归一化坐标（0—1）与屏幕/像素坐标互转，兼容不同分辨率
 *  - 自由曲线 / 矩形 / 椭圆套索生成闭合多边形
 *  - 外接矩形、面积、周长、点内判定（射线法）、顶点编辑、简化（Douglas-Peucker）
 *  - 生成 [LassoPolygon]（id/type/points/bounds/action），对应 TASK.md 第 7 节 JSON
 */
object LassoProcessor {

    /** 自由曲线：直接采用手指轨迹点，闭合并去重 */
    fun freehandPolygon(raw: List<NormPoint>): List<NormPoint> {
        if (raw.size < 3) return raw
        val cleaned = mutableListOf<NormPoint>()
        raw.forEach { p ->
            if (cleaned.isEmpty() || distance(cleaned.last(), p) > 0.004f) cleaned.add(p)
        }
        return closePolygon(cleaned)
    }

    /** 矩形套索：由起止两点生成四角（外接矩形） */
    fun rectPolygon(a: NormPoint, b: NormPoint): List<NormPoint> {
        val l = min(a.x, b.x); val r = max(a.x, b.x)
        val t = min(a.y, b.y); val bo = max(a.y, b.y)
        return listOf(
            NormPoint(l, t), NormPoint(r, t), NormPoint(r, bo), NormPoint(l, bo), NormPoint(l, t)
        )
    }

    /** 椭圆套索：以外接矩形内切椭圆采样成多边形 */
    fun ellipsePolygon(a: NormPoint, b: NormPoint, segments: Int = 48): List<NormPoint> {
        val l = min(a.x, b.x); val r = max(a.x, b.x)
        val t = min(a.y, b.y); val bo = max(a.y, b.y)
        val cx = (l + r) / 2f; val cy = (t + bo) / 2f
        val rx = (r - l) / 2f; val ry = (bo - t) / 2f
        val pts = mutableListOf<NormPoint>()
        for (i in 0 until segments) {
            val ang = 2.0 * Math.PI * i / segments
            pts.add(NormPoint(cx + rx * Math.cos(ang).toFloat(), cy + ry * Math.sin(ang).toFloat()))
        }
        pts.add(pts.first())
        return pts
    }

    fun boundsOf(points: List<NormPoint>): NormRect {
        if (points.isEmpty()) return NormRect(0f, 0f, 0f, 0f)
        return NormRect(
            points.minOf { it.x }.coerceIn(0f, 1f),
            points.minOf { it.y }.coerceIn(0f, 1f),
            points.maxOf { it.x }.coerceIn(0f, 1f),
            points.maxOf { it.y }.coerceIn(0f, 1f)
        )
    }

    /** shoelace 面积（归一化单位） */
    fun polygonArea(points: List<NormPoint>): Float {
        if (points.size < 3) return 0f
        var sum = 0.0
        for (i in 0 until points.size - 1) {
            sum += points[i].x.toDouble() * points[i + 1].y - points[i + 1].x.toDouble() * points[i].y
        }
        return (abs(sum) / 2.0).toFloat()
    }

    fun perimeter(points: List<NormPoint>): Float {
        if (points.size < 2) return 0f
        var sum = 0f
        for (i in 0 until points.size - 1) sum += distance(points[i], points[i + 1])
        return sum
    }

    /** 射线法判断点是否在多边形内（含闭合边界） */
    fun pointInPolygon(px: Float, py: Float, points: List<NormPoint>): Boolean {
        if (points.size < 3) return false
        var inside = false
        var j = points.size - 1
        for (i in points.indices) {
            val xi = points[i].x; val yi = points[i].y
            val xj = points[j].x; val yj = points[j].y
            val intersect = ((yi > py) != (yj > py)) &&
                (px < (xj - xi) * (py - yi) / ((yj - yi).takeIf { it != 0f } ?: 1e-6f) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    fun isClosed(points: List<NormPoint>, eps: Float = 1e-4f): Boolean =
        points.size >= 2 && distance(points.first(), points.last()) <= eps

    fun closePolygon(points: List<NormPoint>): List<NormPoint> {
        if (points.isEmpty()) return points
        return if (isClosed(points)) points else points + points.first()
    }

    /** 归一化 -> 像素 */
    fun denormalize(points: List<NormPoint>, width: Int, height: Int): List<Pair<Float, Float>> =
        points.map { it.x * width to it.y * height }

    /** 像素 -> 归一化（裁剪到 0—1） */
    fun normalize(px: List<Pair<Float, Float>>, width: Int, height: Int): List<NormPoint> =
        px.map { NormPoint((it.first / width).coerceIn(0f, 1f), (it.second / height).coerceIn(0f, 1f)) }

    /**
     * 由归一化点生成套索多边形对象。
     * @param action replace / add / split
     */
    fun createPolygon(
        type: LassoType,
        points: List<NormPoint>,
        action: LassoAction = LassoAction.REPLACE,
        closed: Boolean = true,
        id: String = UUID.randomUUID().toString()
    ): LassoPolygon {
        val finalPoints = if (closed) closePolygon(points) else points
        return LassoPolygon(
            id = id,
            type = type,
            points = finalPoints,
            bounds = boundsOf(finalPoints),
            action = action
        )
    }

    /** 拖动/编辑顶点：返回替换后的顶点列表 */
    fun moveVertex(points: List<NormPoint>, index: Int, to: NormPoint): List<NormPoint> {
        if (index !in points.indices) return points
        val mutable = points.toMutableList()
        mutable[index] = NormPoint(to.x.coerceIn(0f, 1f), to.y.coerceIn(0f, 1f))
        // 若首尾闭合，保持闭合
        if (points.size > 2 && isClosed(points) && index == 0) mutable[mutable.lastIndex] = mutable[0]
        if (points.size > 2 && isClosed(points) && index == points.lastIndex) mutable[0] = mutable[mutable.lastIndex]
        return mutable
    }

    /** 命中最近的顶点（用于编辑顶点），threshold 为归一化距离阈值 */
    fun nearestVertex(points: List<NormPoint>, x: Float, y: Float, threshold: Float = 0.04f): Int? {
        var best = -1
        var bestD = threshold
        points.forEachIndexed { i, p ->
            val d = hypot(p.x - x, p.y - y)
            if (d <= bestD) { bestD = d; best = i }
        }
        return if (best >= 0) best else null
    }

    /** Douglas-Peucker 折线简化，保留轮廓关键点 */
    fun simplify(points: List<NormPoint>, tolerance: Float = 0.006f): List<NormPoint> {
        if (points.size < 3) return points
        val keep = BooleanArray(points.size)
        keep[0] = true; keep[points.lastIndex] = true
        simplifySection(points, 0, points.lastIndex, tolerance, keep)
        return points.filterIndexed { i, _ -> keep[i] }
    }

    private fun simplifySection(pts: List<NormPoint>, start: Int, end: Int, tol: Float, keep: BooleanArray) {
        if (end <= start + 1) return
        var maxD = 0f; var idx = -1
        for (i in start + 1 until end) {
            val d = perpendicularDistance(pts[i], pts[start], pts[end])
            if (d > maxD) { maxD = d; idx = i }
        }
        if (maxD > tol && idx > 0) {
            keep[idx] = true
            simplifySection(pts, start, idx, tol, keep)
            simplifySection(pts, idx, end, tol, keep)
        }
    }

    private fun perpendicularDistance(p: NormPoint, a: NormPoint, b: NormPoint): Float {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 1e-6f) return hypot(p.x - a.x, p.y - a.y)
        return abs(dy * p.x - dx * p.y + b.x * a.y - b.y * a.x) / len
    }

    private fun distance(a: NormPoint, b: NormPoint): Float = hypot(a.x - b.x, a.y - b.y)

    /**
     * 计算归一化坐标到画布坐标的等比缩放（ContentScale.Fit 居中）。
     * 返回 scale 与偏移 dx/dy（像素）。
     */
    fun computeFit(canvasW: Float, canvasH: Float, imageW: Float, imageH: Float): FitTransform {
        if (imageW <= 0f || imageH <= 0f || canvasW <= 0f || canvasH <= 0f) {
            return FitTransform(1f, 0f, 0f, imageW, imageH)
        }
        val scale = min(canvasW / imageW, canvasH / imageH)
        val dx = (canvasW - imageW * scale) / 2f
        val dy = (canvasH - imageH * scale) / 2f
        return FitTransform(scale, dx, dy, imageW, imageH)
    }

    data class FitTransform(
        val scale: Float,
        val dx: Float,
        val dy: Float,
        val imageW: Float,
        val imageH: Float
    ) {
        fun normToScreen(p: NormPoint): Pair<Float, Float> =
            (dx + p.x * imageW * scale) to (dy + p.y * imageH * scale)

        fun screenToNorm(x: Float, y: Float): NormPoint =
            NormPoint(
                ((x - dx) / (imageW * scale)).coerceIn(0f, 1f),
                ((y - dy) / (imageH * scale)).coerceIn(0f, 1f)
            )
    }
}
