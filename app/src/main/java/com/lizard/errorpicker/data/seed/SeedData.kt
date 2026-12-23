package com.lizard.errorpicker.data.seed

import android.content.Context
import com.lizard.errorpicker.data.db.AppDatabase
import com.lizard.errorpicker.data.model.ChildProfile
import com.lizard.errorpicker.data.model.Difficulty
import com.lizard.errorpicker.data.model.KnowledgeCard
import com.lizard.errorpicker.data.model.KnowledgePoint
import com.lizard.errorpicker.data.model.ParentProfile
import com.lizard.errorpicker.data.model.PracticeBankItem
import com.lizard.errorpicker.data.model.QuestionType
import org.json.JSONArray
import org.json.JSONObject

/**
 * 首次启动种子数据：
 *  - 本地家长主账号 + 孩子A / 孩子B 两个档案
 *  - 预置知识点 / 讲解卡 / 练习题库（优先读 assets，缺失则用内置兜底样本）
 */
object SeedData {

    suspend fun seedIfNeeded(context: Context, db: AppDatabase) {
        if (db.parentDao().get() == null) {
            db.parentDao().upsert(ParentProfile())
        }
        if (db.childDao().count() == 0) {
            db.childDao().upsert(ChildProfile("child_a", "孩子A", "三年级", "🦎", "数学", 1, 1))
            db.childDao().upsert(ChildProfile("child_b", "孩子B", "一年级", "🐢", "语文", 2, 2))
        }
        if (db.knowledgeCardDao().count() == 0) {
            val cards = loadKnowledgeCards(context)
            if (cards.isNotEmpty()) db.knowledgeCardDao().upsertAll(cards)
        }
        if (db.practiceBankDao().count() == 0) {
            val items = loadPracticeBank(context)
            if (items.isNotEmpty()) db.practiceBankDao().upsertAll(items)
        }
        if (db.knowledgePointDao().count() == 0) {
            val cards = loadKnowledgeCards(context)
            val points = cards.map { c ->
                KnowledgePoint(
                    kpId = "kp_" + slug(c.subject) + "_" + slug(c.knowledgePoint),
                    subject = c.subject,
                    grade = c.grade,
                    name = c.knowledgePoint
                )
            }.distinctBy { it.kpId }
            if (points.isNotEmpty()) db.knowledgePointDao().upsertAll(points)
        }
    }

    private fun slug(s: String): String = s.replace(Regex("[^\\p{IsHan}\\w]"), "_").trim('_')

    private fun readAsset(context: Context, name: String): String? = runCatching {
        context.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }.getOrNull()

    private fun loadKnowledgeCards(context: Context): List<KnowledgeCard> {
        val raw = readAsset(context, "knowledge_cards/knowledge_cards.json") ?: return fallbackCards()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                KnowledgeCard(
                    cardId = o.getString("cardId"),
                    subject = o.optString("subject", ""),
                    knowledgePoint = o.optString("knowledgePoint", ""),
                    title = o.optString("title", ""),
                    concept = o.optString("concept", ""),
                    steps = o.optString("steps", ""),
                    tips = o.optString("tips", ""),
                    pitfalls = o.optString("pitfalls", ""),
                    examples = o.optString("examples", ""),
                    grade = o.optString("grade", ""),
                    source = "preset"
                )
            }
        }.getOrDefault(fallbackCards())
    }

    private fun loadPracticeBank(context: Context): List<PracticeBankItem> {
        val raw = readAsset(context, "practice_bank/practice_bank.json") ?: return fallbackPractice()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val options = o.optJSONArray("options")?.let { a ->
                    JSONArray().also { out -> for (j in 0 until a.length()) out.put(a.optString(j)) }
                } ?: JSONArray()
                PracticeBankItem(
                    itemId = o.getString("itemId"),
                    subject = o.optString("subject", ""),
                    knowledgePoint = o.optString("knowledgePoint", ""),
                    grade = o.optString("grade", ""),
                    type = runCatching { QuestionType.valueOf(o.optString("type", "CHOICE")) }.getOrDefault(QuestionType.CHOICE),
                    difficulty = runCatching { Difficulty.valueOf(o.optString("difficulty", "BASIC")) }.getOrDefault(Difficulty.BASIC),
                    stem = o.optString("stem", ""),
                    optionsJson = options.toString(),
                    answer = o.optString("answer", ""),
                    explanation = o.optString("explanation", ""),
                    source = "preset"
                )
            }
        }.getOrDefault(fallbackPractice())
    }

    private fun fallbackCards(): List<KnowledgeCard> = listOf(
        KnowledgeCard(
            cardId = "kc_fb_add",
            subject = "数学",
            knowledgePoint = "两位数进位加法",
            title = "两位数进位加法",
            concept = "个位相加满十要向十位进一。",
            steps = "1. 个位对齐相加；2. 满十进一；3. 十位相加并加上进位。",
            tips = "先算个位，进位别忘加。",
            pitfalls = "忘记进位是常见错误。",
            examples = "37 + 45 = 82",
            grade = "一年级"
        )
    )

    private fun fallbackPractice(): List<PracticeBankItem> = listOf(
        PracticeBankItem(
            itemId = "pb_fb_add_1",
            subject = "数学",
            knowledgePoint = "两位数进位加法",
            grade = "一年级",
            type = QuestionType.CHOICE,
            difficulty = Difficulty.BASIC,
            stem = "28 + 35 = ?",
            optionsJson = JSONArray().put("53").put("63").put("62").put("73").toString(),
            answer = "63",
            explanation = "个位 8+5=13 进一，十位 2+3+1=6，所以是 63。"
        )
    )
}
