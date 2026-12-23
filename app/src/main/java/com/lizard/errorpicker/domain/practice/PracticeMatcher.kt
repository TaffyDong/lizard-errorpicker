package com.lizard.errorpicker.domain.practice

import com.lizard.errorpicker.data.model.Difficulty
import com.lizard.errorpicker.data.model.PracticeBankItem

/**
 * 举一反三练习匹配：基于错题知识点从本地题库匹配 3—5 题。
 * 不自动生成题目；无匹配返回空列表，由 UI 提示“暂无匹配题目，可手动添加或导入”。
 */
object PracticeMatcher {

    fun pick(candidates: List<PracticeBankItem>, max: Int = 5): List<PracticeBankItem> {
        if (candidates.isEmpty()) return emptyList()
        val result = mutableListOf<PracticeBankItem>()
        // 先保证难度多样：基础 / 巩固 / 提升 各取一题
        Difficulty.values().forEach { d ->
            candidates.firstOrNull { it.difficulty == d && it !in result }?.let { result.add(it) }
        }
        // 再按顺序补足（上限 max，最少尽量 3）
        for (item in candidates) {
            if (result.size >= max) break
            if (item !in result) result.add(item)
        }
        val target = result.size.coerceIn(1, max)
        return result.sortedBy { it.difficulty.ordinal }.take(target)
    }
}
