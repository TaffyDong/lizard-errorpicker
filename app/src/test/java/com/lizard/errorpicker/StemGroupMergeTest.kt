package com.lizard.errorpicker

import com.lizard.errorpicker.domain.group.StemGroupMerge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StemGroupMergeTest {

    @Test
    fun mergeStems_dedupesAndKeepsExtraLines() {
        val merged = StemGroupMerge.mergeStems(
            listOf(
                "Passage line1\nline2",
                "Passage line1\nline2\nline3",
                "other line"
            )
        )
        assertTrue(merged.contains("line3"))
        assertTrue(merged.contains("other line"))
        // line1 只应出现一次（去重）
        assertEquals(1, Regex("line1").findAll(merged).count())
    }

    @Test
    fun mergeStems_emptyInputs() {
        assertEquals("", StemGroupMerge.mergeStems(listOf("", "   ")))
        assertEquals("", StemGroupMerge.mergeStems(emptyList()))
    }

    @Test
    fun mergeStems_singleReturnsTrimmed() {
        assertEquals("abc", StemGroupMerge.mergeStems(listOf("  abc  ")))
    }

    @Test
    fun encodeDecode_roundTrip() {
        val paths = listOf("/a/stem_0.jpg", "/a/stem_1.jpg")
        val json = StemGroupMerge.encodeStemImages(paths)
        assertEquals(paths, StemGroupMerge.decodeStemImages(json))
    }

    @Test
    fun encodeStemImages_dedupes() {
        val json = StemGroupMerge.encodeStemImages(listOf("x", "x", "y"))
        assertEquals(listOf("x", "y"), StemGroupMerge.decodeStemImages(json))
    }

    @Test
    fun decodeStemImages_nullOrEmpty() {
        assertEquals(emptyList<String>(), StemGroupMerge.decodeStemImages(null))
        assertEquals(emptyList<String>(), StemGroupMerge.decodeStemImages(""))
        assertEquals(emptyList<String>(), StemGroupMerge.decodeStemImages("[]"))
        assertFalse(StemGroupMerge.decodeStemImages("garbage").isNotEmpty())
    }
}
