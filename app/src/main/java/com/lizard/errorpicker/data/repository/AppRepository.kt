package com.lizard.errorpicker.data.repository

import android.content.Context
import com.lizard.errorpicker.data.db.AppDatabase
import com.lizard.errorpicker.data.model.Attempt
import com.lizard.errorpicker.data.model.ChildProfile
import com.lizard.errorpicker.data.model.KnowledgeCard
import com.lizard.errorpicker.data.model.PracticeBankItem
import com.lizard.errorpicker.data.model.Question
import com.lizard.errorpicker.data.model.QuestionImage
import com.lizard.errorpicker.data.seed.SeedData
import com.lizard.errorpicker.data.storage.ImageStorage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 统一数据门面：聚合 Room DAO、图片存储、种子数据，供 ViewModel / Worker 使用 */
class AppRepository(private val context: Context) {

    val db: AppDatabase get() = AppDatabase.get(context)
    val images = ImageStorage(context)

    suspend fun seedIfNeeded() = SeedData.seedIfNeeded(context, db)

    // ---------------- 孩子档案 ----------------
    fun observeChildren(): Flow<List<ChildProfile>> = db.childDao().observeAll()
    suspend fun children(): List<ChildProfile> = db.childDao().getAll()
    suspend fun child(id: String): ChildProfile? = db.childDao().getById(id)
    suspend fun upsertChild(c: ChildProfile) = db.childDao().upsert(c)
    suspend fun nextChildSort(): Int = (db.childDao().getAll().maxOfOrNull { it.sortOrder } ?: 0) + 1

    /** 删除档案并级联删除图片与数据库记录（外键 CASCADE 已配置） */
    suspend fun deleteChild(childId: String) {
        images.deleteChildDir(childId)
        db.childDao().delete(childId)
    }

    // ---------------- 错题 ----------------
    fun observeQuestions(childId: String): Flow<List<Question>> = db.questionDao().observeByChild(childId)
    suspend fun questions(childId: String): List<Question> = db.questionDao().listByChild(childId)
    suspend fun question(id: String): Question? = db.questionDao().getById(id)
    suspend fun questionCount(childId: String): Int = db.questionDao().countByChild(childId)
    suspend fun pendingCount(childId: String): Int = db.questionDao().pendingCount(childId)

    suspend fun saveQuestion(question: Question, image: QuestionImage?) {
        db.questionDao().upsert(question)
        image?.let { db.questionImageDao().upsert(it) }
    }

    suspend fun updateQuestion(q: Question) = db.questionDao().update(q.copy(updatedAt = System.currentTimeMillis()))
    suspend fun imageOf(questionId: String): QuestionImage? = db.questionImageDao().getByQuestion(questionId)
    suspend fun imagesByChild(childId: String): Map<String, QuestionImage> =
        db.questionImageDao().listByChild(childId).associateBy { it.questionId }

    suspend fun deleteQuestion(q: Question) {
        db.questionImageDao().deleteByQuestion(q.questionId)
        images.deleteQuestionDir(q.childId, q.questionId)
        db.questionDao().delete(q.questionId)
    }

    /**
     * 批量迁移题目到新孩子：更新 Question.childId、迁移图片目录、更新 QuestionImage 的 childId 与绝对路径，
     * 并同步修正 stemImagesJson 中旧目录前缀的绝对路径（保证新孩子下图片正常显示）。
     */
    suspend fun moveQuestionsToChild(questions: List<Question>, newChildId: String) = withContext(Dispatchers.IO) {
        for (q in questions) {
            val oldChildId = q.childId
            val img = db.questionImageDao().getByQuestion(q.questionId)
            var newStemJson = q.stemImagesJson
            var newOrig = img?.originalImagePath
            var newCrop = img?.croppedImagePath
            if (oldChildId != newChildId) {
                val oldDirAbs = File(images.childDir(oldChildId), q.questionId).absolutePath
                val dest = images.moveQuestionDir(oldChildId, newChildId, q.questionId)
                if (dest != null) {
                    if (img != null) {
                        newOrig = File(dest, File(img.originalImagePath).name).absolutePath
                        newCrop = File(dest, File(img.croppedImagePath).name).absolutePath
                    }
                    if (newStemJson.isNotBlank()) newStemJson = newStemJson.replace(oldDirAbs, dest.absolutePath)
                }
            }
            db.questionDao().upsert(q.copy(childId = newChildId, stemImagesJson = newStemJson))
            if (img != null && newOrig != null && newCrop != null) {
                db.questionImageDao().upsert(img.copy(childId = newChildId, originalImagePath = newOrig, croppedImagePath = newCrop))
            }
        }
    }

    // ---------------- 讲解卡 ----------------
    fun observeCards(): Flow<List<KnowledgeCard>> = db.knowledgeCardDao().observeAll()
    suspend fun card(id: String): KnowledgeCard? = db.knowledgeCardDao().getById(id)
    suspend fun upsertCard(c: KnowledgeCard) = db.knowledgeCardDao().upsert(c)
    suspend fun deleteCard(id: String) = db.knowledgeCardDao().delete(id)
    suspend fun markCardRead(id: String) = db.knowledgeCardDao().markRead(id, System.currentTimeMillis())
    fun observeFavorites(childId: String) = db.favoriteDao().observeByChild(childId)
    suspend fun toggleFavorite(childId: String, cardId: String) {
        val exist = db.favoriteDao().find(childId, cardId)
        if (exist == null) {
            db.favoriteDao().insert(
                com.lizard.errorpicker.data.model.ExplanationFavorite(
                    id = "${childId}_$cardId", childId = childId, cardId = cardId
                )
            )
        } else {
            db.favoriteDao().delete(childId, cardId)
        }
    }

    // ---------------- 题库 / 练习 ----------------
    fun observeBank(): Flow<List<PracticeBankItem>> = db.practiceBankDao().observeAll()
    suspend fun bankByKnowledgePoint(kp: String, subject: String = ""): List<PracticeBankItem> =
        db.practiceBankDao().byKnowledgePoint(kp, subject)
    suspend fun bankItem(id: String): PracticeBankItem? = db.practiceBankDao().getById(id)
    suspend fun upsertBankItem(item: PracticeBankItem) = db.practiceBankDao().upsert(item)
    suspend fun deleteBankItem(id: String) = db.practiceBankDao().delete(id)

    fun observePracticeSets(childId: String) = db.practiceSetDao().observeByChild(childId)
    suspend fun practiceSet(id: String) = db.practiceSetDao().getById(id)
    suspend fun upsertPracticeSet(set: com.lizard.errorpicker.data.model.PracticeSet) = db.practiceSetDao().upsert(set)
    suspend fun deletePracticeSet(id: String) = db.practiceSetDao().delete(id)
    fun observePracticeItems(setId: String) = db.practiceItemDao().observeBySet(setId)
    suspend fun practiceItems(setId: String) = db.practiceItemDao().listBySet(setId)
    suspend fun upsertPracticeItems(items: List<com.lizard.errorpicker.data.model.PracticeItem>) = db.practiceItemDao().upsertAll(items)
    suspend fun upsertPracticeItem(item: com.lizard.errorpicker.data.model.PracticeItem) = db.practiceItemDao().upsert(item)
    suspend fun insertAttempt(a: Attempt) = db.attemptDao().insert(a)
    suspend fun attempts(setId: String) = db.attemptDao().listBySet(setId)
}
