package com.lizard.errorpicker

import com.lizard.errorpicker.domain.imaging.ImageOrientation
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageOrientationTest {

    @Test
    fun exifOrientationToRotation_mapsKnownAndFlipConstants() {
        // NORMAL(1) / UNDEFINED(0) -> 0
        assertEquals(0, ImageOrientation.exifOrientationToRotation(1))
        assertEquals(0, ImageOrientation.exifOrientationToRotation(0))
        // ROTATE_180(3) / ROTATE_90(6) / ROTATE_270(8)
        assertEquals(180, ImageOrientation.exifOrientationToRotation(3))
        assertEquals(90, ImageOrientation.exifOrientationToRotation(6))
        assertEquals(270, ImageOrientation.exifOrientationToRotation(8))
        // flip / transpose 类（2/4/5/7）→ 0（归一，不崩）
        assertEquals(0, ImageOrientation.exifOrientationToRotation(2))
        assertEquals(0, ImageOrientation.exifOrientationToRotation(4))
        assertEquals(0, ImageOrientation.exifOrientationToRotation(5))
        assertEquals(0, ImageOrientation.exifOrientationToRotation(7))
        // 未知值不崩
        assertEquals(0, ImageOrientation.exifOrientationToRotation(999))
    }
}
