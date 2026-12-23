package com.lizard.errorpicker.domain.explanation

import com.lizard.errorpicker.data.model.KnowledgeCard

/**
 * 知识点讲解：本地预置/导入讲解卡的检索与匹配。
 * 不承诺本地自动生成个性化讲解；无匹配时由 UI 提示“暂无讲解卡，可手动添加或导入”。
 */
object ExplanationManager {

    fun search(
        cards: List<KnowledgeCard>,
        query: String = "",
        subject: String = ""
    ): List<KnowledgeCard> {
        val q = query.trim()
        return cards.filter { c ->
            (subject.isBlank() || c.subject == subject) &&
                (q.isBlank() ||
                    c.title.contains(q, true) ||
                    c.knowledgePoint.contains(q, true) ||
                    c.concept.contains(q, true) ||
                    c.tips.contains(q, true))
        }
    }

    /** 为某知识点找讲解卡 */
    fun forKnowledgePoint(cards: List<KnowledgeCard>, knowledgePoint: String, subject: String = ""): List<KnowledgeCard> =
        cards.filter { it.knowledgePoint == knowledgePoint && (subject.isBlank() || it.subject == subject) }

    fun subjects(cards: List<KnowledgeCard>): List<String> =
        cards.map { it.subject }.distinct().sorted()
}
