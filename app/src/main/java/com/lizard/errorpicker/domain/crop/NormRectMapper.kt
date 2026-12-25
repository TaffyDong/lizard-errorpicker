package com.lizard.errorpicker.domain.crop

import com.lizard.errorpicker.data.model.NormPoint
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.data.model.RedCircleCandidate

/**
 * 把「识别子图」的归一化坐标映射回「整张原图」的归一化坐标。
 * range 为子图在整图中的归一化范围（0..1）。整图范围时映射为恒等。
 */
object NormRectMapper {

    fun mapPoint(sub: NormPoint, range: NormRect): NormPoint = NormPoint(
        (range.left + sub.x * range.width).coerceIn(0f, 1f),
        (range.top + sub.y * range.height).coerceIn(0f, 1f)
    )

    fun mapRect(sub: NormRect, range: NormRect): NormRect {
        val l = range.left + sub.left * range.width
        val r = range.left + sub.right * range.width
        val t = range.top + sub.top * range.height
        val b = range.top + sub.bottom * range.height
        return NormRect(l.coerceIn(0f, 1f), t.coerceIn(0f, 1f), r.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
    }

    fun mapCircle(c: RedCircleCandidate, range: NormRect): RedCircleCandidate = c.copy(
        centerX = (range.left + c.centerX * range.width).coerceIn(0f, 1f),
        centerY = (range.top + c.centerY * range.height).coerceIn(0f, 1f),
        radiusX = c.radiusX * range.width,
        radiusY = c.radiusY * range.height
    )
}
