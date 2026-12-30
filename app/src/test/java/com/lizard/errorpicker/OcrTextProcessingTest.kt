package com.lizard.errorpicker

import com.lizard.errorpicker.domain.ocr.text.LatexSegment
import com.lizard.errorpicker.domain.ocr.text.LatexSegmenter
import com.lizard.errorpicker.domain.ocr.text.OcrCharacterWhitelist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrTextProcessingTest {

    @Test
    fun whitelist_keepsChineseEnglishMathLatex_andDropsKanaHangulCyrillic() {
        val text = "你好 abc 123 \\frac{1}{2} \$x^2\$ α≤β こんにちは 한국어 Привет"
        val r = OcrCharacterWhitelist.filter(text)
        assertTrue(r.text.contains("你好"))
        assertTrue(r.text.contains("\\frac{1}{2}"))
        assertTrue(r.text.contains("α"))
        assertTrue(!r.text.contains("こんにちは")) // 假名剔除
        assertTrue(!r.text.contains("한국어"))       // 谚文剔除
        assertTrue(!r.text.contains("Привет"))        // 西里尔剔除
        assertTrue(r.removed > 0)
    }

    @Test
    fun whitelist_allowsLatexCommandsAndGreek() {
        val keep = "\\frac{a}{b} \$x^{2}\$ \\sqrt{} α β γ ∫ ∑ ≤ ≥ ≠"
        assertEquals(0, OcrCharacterWhitelist.filter(keep).removed)
    }

    @Test
    fun segmenter_splitsInlineAndDisplayMath() {
        val segs = LatexSegmenter.split("前面 \$x^2\$ 中间 \$\$\\frac{1}{2}\$\$ 后面")
        assertEquals(5, segs.size)
        assertTrue(segs[0] is LatexSegment.Text)
        assertTrue(segs[1] is LatexSegment.Math && !(segs[1] as LatexSegment.Math).display)
        assertEquals("x^2", (segs[1] as LatexSegment.Math).latex)
        assertTrue(segs[3] is LatexSegment.Math && (segs[3] as LatexSegment.Math).display)
    }

    @Test
    fun segmenter_plainTextIsSingleSegment() {
        val segs = LatexSegmenter.split("没有任何公式")
        assertEquals(1, segs.size)
        assertTrue(segs[0] is LatexSegment.Text)
    }
}
