package com.lizard.errorpicker

import com.lizard.errorpicker.data.model.LassoType
import com.lizard.errorpicker.data.model.NormPoint
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.domain.crop.LassoProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LassoProcessorTest {

    @Test
    fun rectPolygon_isClosedWithFivePoints() {
        val p = LassoProcessor.rectPolygon(NormPoint(0.1f, 0.2f), NormPoint(0.5f, 0.6f))
        assertEquals(5, p.size)
        assertTrue(LassoProcessor.isClosed(p))
    }

    @Test
    fun boundsOf_computesTightRect() {
        val pts = listOf(NormPoint(0.2f, 0.3f), NormPoint(0.8f, 0.1f), NormPoint(0.5f, 0.9f))
        val b = LassoProcessor.boundsOf(pts)
        assertEquals(0.2f, b.left, 1e-4f)
        assertEquals(0.1f, b.top, 1e-4f)
        assertEquals(0.8f, b.right, 1e-4f)
        assertEquals(0.9f, b.bottom, 1e-4f)
    }

    @Test
    fun pointInPolygon_insideAndOutside() {
        val square = LassoProcessor.rectPolygon(NormPoint(0f, 0f), NormPoint(1f, 1f))
        assertTrue(LassoProcessor.pointInPolygon(0.5f, 0.5f, square))
        assertFalse(LassoProcessor.pointInPolygon(1.5f, 0.5f, square))
        assertFalse(LassoProcessor.pointInPolygon(-0.1f, 0.5f, square))
    }

    @Test
    fun polygonArea_unitSquareApproxOne() {
        val square = LassoProcessor.rectPolygon(NormPoint(0f, 0f), NormPoint(1f, 1f))
        assertEquals(1.0f, LassoProcessor.polygonArea(square), 1e-3f)
    }

    @Test
    fun ellipsePolygon_staysWithinBounds() {
        val a = NormPoint(0.2f, 0.2f)
        val b = NormPoint(0.6f, 0.5f)
        val pts = LassoProcessor.ellipsePolygon(a, b)
        assertTrue(pts.size > 8)
        val bounds = LassoProcessor.boundsOf(pts)
        assertEquals(0.2f, bounds.left, 1e-3f)
        assertEquals(0.6f, bounds.right, 1e-3f)
    }

    @Test
    fun normalizeRoundTrip() {
        val px = listOf(100f to 200f, 300f to 400f)
        val norm = LassoProcessor.normalize(px, 1000, 800)
        assertEquals(0.1f, norm[0].x, 1e-4f)
        assertEquals(0.25f, norm[0].y, 1e-4f)
        val back = LassoProcessor.denormalize(norm, 1000, 800)
        assertEquals(100f, back[0].first, 1e-2f)
        assertEquals(200f, back[0].second, 1e-2f)
    }

    @Test
    fun createPolygon_setsTypeAndBounds() {
        val sq = LassoProcessor.rectPolygon(NormPoint(0.1f, 0.1f), NormPoint(0.9f, 0.5f))
        val poly = LassoProcessor.createPolygon(LassoType.RECT, sq)
        assertEquals(LassoType.RECT, poly.type)
        assertNotNull(poly.bounds)
        assertEquals(0.1f, poly.bounds.left, 1e-3f)
        assertEquals(0.9f, poly.bounds.right, 1e-3f)
    }

    @Test
    fun nearestVertex_findsClosePoint() {
        val pts = listOf(NormPoint(0f, 0f), NormPoint(1f, 1f))
        assertEquals(1, LassoProcessor.nearestVertex(pts, 0.97f, 0.98f, 0.1f))
        assertEquals(null, LassoProcessor.nearestVertex(pts, 0.5f, 0.5f, 0.1f))
    }

    @Test
    fun moveVertex_keepsClosed() {
        val square = LassoProcessor.rectPolygon(NormPoint(0f, 0f), NormPoint(1f, 1f))
        val moved = LassoProcessor.moveVertex(square, 0, NormPoint(0.05f, 0.05f))
        assertTrue(LassoProcessor.isClosed(moved))
        assertEquals(0.05f, moved.first().x, 1e-4f)
    }

    @Test
    fun simplify_reducesCollinearPoints() {
        val pts = mutableListOf<NormPoint>()
        for (i in 0..20) pts.add(NormPoint(i / 20f, i / 20f))
        val simplified = LassoProcessor.simplify(pts, 0.01f)
        assertTrue(simplified.size < pts.size)
    }

    @Test
    fun fitTransform_roundTrip() {
        val fit = LassoProcessor.computeFit(400f, 600f, 800f, 1200f)
        val screen = fit.normToScreen(NormPoint(0.5f, 0.5f))
        val back = fit.screenToNorm(screen.first, screen.second)
        assertEquals(0.5f, back.x, 1e-3f)
        assertEquals(0.5f, back.y, 1e-3f)
    }
}
