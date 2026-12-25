package com.lizard.errorpicker.domain.crop

import com.lizard.errorpicker.data.model.LassoPolygon
import com.lizard.errorpicker.data.model.NormPoint
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.data.model.RedCircleCandidate

/**
 * 90° 顺时针旋转下的归一化几何变换（纯 Kotlin，便于单元测试）。
 * 归一化坐标系 (x, y) ∈ [0,1]²，y 向下。
 *
 *  - 点： (x, y) → (1 - y, x)
 *  - 矩形： NormRect(l,t,r,b) → NormRect(1-b, l, 1-t, r)
 *  - 圆： center (cx,cy) → (1-cy, cx)，radiusX/radiusY 互换
 *  - 多边形： 逐点变换后重新计算外接矩形
 */
object RotationTransform {

    fun rotatePoint90CW(p: NormPoint): NormPoint = NormPoint(1f - p.y, p.x)

    fun rotateRect90CW(r: NormRect): NormRect =
        NormRect(1f - r.bottom, r.left, 1f - r.top, r.right)

    /** 保留 confidence / circularity / isCross 等其它字段 */
    fun rotateCircle90CW(c: RedCircleCandidate): RedCircleCandidate = c.copy(
        centerX = 1f - c.centerY,
        centerY = c.centerX,
        radiusX = c.radiusY,
        radiusY = c.radiusX
    )

    fun rotatePolygon90CW(poly: LassoPolygon): LassoPolygon {
        val pts = poly.points.map { rotatePoint90CW(it) }
        return poly.copy(points = pts, bounds = boundsOf(pts))
    }

    fun boundsOf(points: List<NormPoint>): NormRect {
        if (points.isEmpty()) return NormRect(0f, 0f, 1f, 1f)
        return NormRect(
            left = points.minOf { it.x },
            top = points.minOf { it.y },
            right = points.maxOf { it.x },
            bottom = points.maxOf { it.y }
        )
    }
}
