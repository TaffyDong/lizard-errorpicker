package com.lizard.errorpicker

import com.lizard.errorpicker.data.model.Difficulty
import com.lizard.errorpicker.data.model.PracticeBankItem
import com.lizard.errorpicker.data.model.QuestionType
import com.lizard.errorpicker.domain.practice.PracticeMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeMatcherTest {

    private fun item(id: String, d: Difficulty) = PracticeBankItem(
        itemId = id, subject = "数学", knowledgePoint = "kp", grade = "一年级",
        type = QuestionType.CHOICE, difficulty = d, stem = "stem", optionsJson = "[]",
        answer = "A", explanation = "e"
    )

    @Test
    fun pick_emptyReturnsEmpty() {
        assertTrue(PracticeMatcher.pick(emptyList()).isEmpty())
    }

    @Test
    fun pick_matchesThreeToFiveWithDifficultyVariety() {
        val candidates = listOf(
            item("1", Difficulty.BASIC), item("2", Difficulty.BASIC),
            item("3", Difficulty.CONSOLIDATE), item("4", Difficulty.IMPROVE),
            item("5", Difficulty.CONSOLIDATE), item("6", Difficulty.IMPROVE)
        )
        val picked = PracticeMatcher.pick(candidates)
        assertTrue(picked.size in 3..5)
        assertEquals(picked.size, picked.distinctBy { it.itemId }.size)
        // 难度多样性：至少包含两种难度
        assertTrue(picked.map { it.difficulty }.distinct().size >= 2)
    }
}
