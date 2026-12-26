package com.lizard.errorpicker

import com.lizard.errorpicker.data.model.NormPoint
import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.data.model.RedCircleCandidate
import com.lizard.errorpicker.domain.crop.NormRectMapper
import org.junit.Assert.assertEquals
import org.junit.Test

class NormRectMapperTest {

    private val full = NormRect(0f, 0f, 1f, 1f)
    private val range = NormRect(0.2f, 0.1f, 0.6f, 0.5f) // width=0.4 height=0.4

    @Test
    fun mapRect_identityWhenFullRange() {
        val sub = NormRect(0.1f, 0.2f, 0.7f, 0.9f)
        val m = NormRectMapper.mapRect(sub, full)
        assertEquals(sub.left, m.left, 1e-5f)
        assertEquals(sub.top, m.top, 1e-5f)
        assertEquals(sub.right, m.right, 1e-5f)
        assertEquals(sub.bottom, m.bottom, 1e-5f)
    }

    @Test
    fun mapRect_toFullImage() {
        val sub = NormRect(0.1f, 0.2f, 0.5f, 0.8f)
        val m = NormRectMapper.mapRect(sub, range)
        assertEquals(0.24f, m.left, 1e-4f)   // 0.2 + 0.1*0.4
        assertEquals(0.18f, m.top, 1e-4f)    // 0.1 + 0.2*0.4
        assertEquals(0.40f, m.right, 1e-4f)  // 0.2 + 0.5*0.4
        assertEquals(0.42f, m.bottom, 1e-4f) // 0.1 + 0.8*0.4
    }

    @Test
    fun mapCircle_centerAndRadii() {
        val c = RedCircleCandidate(0.5f, 0.5f, 0.1f, 0.2f, 0.9f, 0.8f)
        val m = NormRectMapper.mapCircle(c, range)
        assertEquals(0.40f, m.centerX, 1e-4f) // 0.2 + 0.5*0.4
        assertEquals(0.30f, m.centerY, 1e-4f) // 0.1 + 0.5*0.4
        assertEquals(0.04f, m.radiusX, 1e-4f) // 0.1*0.4
        assertEquals(0.08f, m.radiusY, 1e-4f) // 0.2*0.4
        assertEquals(0.9f, m.confidence, 1e-5f)
    }

    @Test
    fun mapPoint_andClamp() {
        val p = NormRectMapper.mapPoint(NormPoint(0.5f, 0.25f), range)
        assertEquals(0.40f, p.x, 1e-4f)
        assertEquals(0.20f, p.y, 1e-4f)
        // 越界应夹在 0..1
        val c = NormRectMapper.mapPoint(NormPoint(3.0f, -0.5f), range)
        assertEquals(1f, c.x, 1e-5f)
        assertEquals(0f, c.y, 1e-5f)
    }

    @Test
    fun mapRect_subEqualsRange_mapsToFull() {
        val m = NormRectMapper.mapRect(full, range)
        assertEquals(0.2f, m.left, 1e-4f)
        assertEquals(0.1f, m.top, 1e-4f)
        assertEquals(0.6f, m.right, 1e-4f)
        assertEquals(0.5f, m.bottom, 1e-4f)
    }
}
