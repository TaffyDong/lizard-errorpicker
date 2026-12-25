package com.lizard.errorpicker

import com.lizard.errorpicker.data.model.LassoAction
import com.lizard.errorpicker.data.model.LassoPolygon
import com.lizard.errorpicker.data.model.LassoType
import com.lizard.errorpicker.data.model.NormPoint
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.data.model.RedCircleCandidate
import com.lizard.errorpicker.domain.crop.RotationTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RotationTransformTest {

    @Test
    fun point_rotatesOnce_andFourTimesBack() {
        val p = NormPoint(0.1f, 0.2f)
        val r1 = RotationTransform.rotatePoint90CW(p)
        assertEquals(0.8f, r1.x, 1e-4f)
        assertEquals(0.1f, r1.y, 1e-4f)
        var cur = p
        repeat(4) { cur = RotationTransform.rotatePoint90CW(cur) }
        assertEquals(p.x, cur.x, 1e-4f)
        assertEquals(p.y, cur.y, 1e-4f)
    }

    @Test
    fun rect_rotatesCorrectly_andFourTimesBack() {
        val r = NormRect(0.1f, 0.2f, 0.6f, 0.8f)
        val r1 = RotationTransform.rotateRect90CW(r)
        assertEquals(0.2f, r1.left, 1e-4f)   // 1 - bottom
        assertEquals(0.1f, r1.top, 1e-4f)    // left
        assertEquals(0.8f, r1.right, 1e-4f)  // 1 - top
        assertEquals(0.6f, r1.bottom, 1e-4f) // right
        var cur = r
        repeat(4) { cur = RotationTransform.rotateRect90CW(cur) }
        assertEquals(r.left, cur.left, 1e-3f)
        assertEquals(r.top, cur.top, 1e-3f)
        assertEquals(r.right, cur.right, 1e-3f)
        assertEquals(r.bottom, cur.bottom, 1e-3f)
    }

    @Test
    fun circle_swapsRadius_andFourTimesBack() {
        val c = RedCircleCandidate(0.2f, 0.3f, 0.05f, 0.02f, 0.8f, 0.7f, isCross = false)
        val c1 = RotationTransform.rotateCircle90CW(c)
        assertEquals(0.7f, c1.centerX, 1e-4f) // 1 - cy
        assertEquals(0.2f, c1.centerY, 1e-4f) // cx
        assertEquals(c.radiusY, c1.radiusX, 1e-4f)
        assertEquals(c.radiusX, c1.radiusY, 1e-4f)
        assertEquals(c.confidence, c1.confidence, 1e-4f)
        var cur = c
        repeat(4) { cur = RotationTransform.rotateCircle90CW(cur) }
        assertEquals(c.centerX, cur.centerX, 1e-3f)
        assertEquals(c.centerY, cur.centerY, 1e-3f)
        assertEquals(c.radiusX, cur.radiusX, 1e-3f)
        assertEquals(c.radiusY, cur.radiusY, 1e-3f)
    }

    @Test
    fun polygon_recomputesBounds_andFourTimesBack() {
        val pts = listOf(
            NormPoint(0.1f, 0.1f), NormPoint(0.4f, 0.1f),
            NormPoint(0.4f, 0.3f), NormPoint(0.1f, 0.3f)
        )
        val poly = LassoPolygon("id1", LassoType.FREEHAND, pts, RotationTransform.boundsOf(pts), LassoAction.REPLACE)
        val p1 = RotationTransform.rotatePolygon90CW(poly)
        // 变换后 x=1-y, y=x: (0.9,0.1)(0.9,0.4)(0.7,0.4)(0.7,0.1) -> bounds (0.7,0.1,0.9,0.4)
        assertEquals(0.7f, p1.bounds.left, 1e-4f)
        assertEquals(0.1f, p1.bounds.top, 1e-4f)
        assertEquals(0.9f, p1.bounds.right, 1e-4f)
        assertEquals(0.4f, p1.bounds.bottom, 1e-4f)
        // 保持 id/type/action
        assertEquals("id1", p1.id)
        assertEquals(LassoType.FREEHAND, p1.type)

        var cur = poly
        repeat(4) { cur = RotationTransform.rotatePolygon90CW(cur) }
        assertEquals(poly.bounds.left, cur.bounds.left, 1e-3f)
        assertEquals(poly.bounds.top, cur.bounds.top, 1e-3f)
        assertEquals(poly.bounds.right, cur.bounds.right, 1e-3f)
        assertEquals(poly.bounds.bottom, cur.bounds.bottom, 1e-3f)
        assertTrue(cur.points.size == poly.points.size)
    }
}
