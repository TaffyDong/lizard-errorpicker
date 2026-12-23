package com.lizard.errorpicker.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.lizard.errorpicker.data.model.Attempt
import com.lizard.errorpicker.data.model.ChildProfile
import com.lizard.errorpicker.data.model.ExplanationFavorite
import com.lizard.errorpicker.data.model.KnowledgeCard
import com.lizard.errorpicker.data.model.KnowledgePoint
import com.lizard.errorpicker.data.model.ParentProfile
import com.lizard.errorpicker.data.model.PracticeBankItem
import com.lizard.errorpicker.data.model.PracticeItem
import com.lizard.errorpicker.data.model.PracticeSet
import com.lizard.errorpicker.data.model.Question
import com.lizard.errorpicker.data.model.QuestionImage
import kotlinx.coroutines.flow.Flow

@Dao
interface ParentDao {
    @Query("SELECT * FROM parent_profile WHERE id = 'parent'")
    suspend fun get(): ParentProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(p: ParentProfile)
}

@Dao
interface ChildDao {
    @Query("SELECT * FROM child_profile ORDER BY sortOrder ASC")
    fun observeAll(): Flow<List<ChildProfile>>

    @Query("SELECT * FROM child_profile ORDER BY sortOrder ASC")
    suspend fun getAll(): List<ChildProfile>

    @Query("SELECT * FROM child_profile WHERE childId = :id")
    suspend fun getById(id: String): ChildProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(c: ChildProfile)

    @Query("DELETE FROM child_profile WHERE childId = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM child_profile")
    suspend fun count(): Int
}

@Dao
interface QuestionDao {
    @Query("SELECT * FROM question WHERE childId = :childId ORDER BY createdAt DESC")
    fun observeByChild(childId: String): Flow<List<Question>>

    @Query("SELECT * FROM question WHERE childId = :childId ORDER BY createdAt DESC")
    suspend fun listByChild(childId: String): List<Question>

    @Query("SELECT * FROM question WHERE questionId = :id")
    suspend fun getById(id: String): Question?

    @Query("SELECT * FROM question WHERE childId = :childId AND questionId <> :excludeId")
    suspend fun listByChildExcluding(childId: String, excludeId: String): List<Question>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(q: Question)

    @Update
    suspend fun update(q: Question)

    @Query("DELETE FROM question WHERE questionId = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM question WHERE childId = :childId")
    suspend fun countByChild(childId: String): Int

    @Query("SELECT COUNT(*) FROM question WHERE childId = :childId AND masteryStatus = 'PENDING_REVIEW'")
    suspend fun pendingCount(childId: String): Int
}

@Dao
interface QuestionImageDao {
    @Query("SELECT * FROM question_image WHERE questionId = :questionId LIMIT 1")
    suspend fun getByQuestion(questionId: String): QuestionImage?

    @Query("SELECT * FROM question_image WHERE childId = :childId")
    suspend fun listByChild(childId: String): List<QuestionImage>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(img: QuestionImage)

    @Query("DELETE FROM question_image WHERE questionId = :questionId")
    suspend fun deleteByQuestion(questionId: String)
}

@Dao
interface KnowledgePointDao {
    @Query("SELECT * FROM knowledge_point ORDER BY subject, name")
    fun observeAll(): Flow<List<KnowledgePoint>>

    @Query("SELECT COUNT(*) FROM knowledge_point")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<KnowledgePoint>)
}

@Dao
interface KnowledgeCardDao {
    @Query("SELECT * FROM knowledge_card ORDER BY subject, knowledgePoint")
    fun observeAll(): Flow<List<KnowledgeCard>>

    @Query("SELECT * FROM knowledge_card WHERE cardId = :id")
    suspend fun getById(id: String): KnowledgeCard?

    @Query("SELECT COUNT(*) FROM knowledge_card")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<KnowledgeCard>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(card: KnowledgeCard)

    @Query("UPDATE knowledge_card SET readAt = :ts WHERE cardId = :id")
    suspend fun markRead(id: String, ts: Long)

    @Query("DELETE FROM knowledge_card WHERE cardId = :id")
    suspend fun delete(id: String)
}

@Dao
interface PracticeBankDao {
    @Query("SELECT * FROM practice_bank_item ORDER BY subject, knowledgePoint")
    fun observeAll(): Flow<List<PracticeBankItem>>

    @Query("SELECT * FROM practice_bank_item WHERE knowledgePoint = :kp AND (:subject = '' OR subject = :subject)")
    suspend fun byKnowledgePoint(kp: String, subject: String): List<PracticeBankItem>

    @Query("SELECT * FROM practice_bank_item WHERE itemId = :id")
    suspend fun getById(id: String): PracticeBankItem?

    @Query("SELECT COUNT(*) FROM practice_bank_item")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<PracticeBankItem>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PracticeBankItem)

    @Query("DELETE FROM practice_bank_item WHERE itemId = :id")
    suspend fun delete(id: String)
}

@Dao
interface PracticeSetDao {
    @Query("SELECT * FROM practice_set WHERE childId = :childId ORDER BY createdAt DESC")
    fun observeByChild(childId: String): Flow<List<PracticeSet>>

    @Query("SELECT * FROM practice_set WHERE setId = :id")
    suspend fun getById(id: String): PracticeSet?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(set: PracticeSet)

    @Query("DELETE FROM practice_set WHERE setId = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM practice_set ORDER BY createdAt DESC")
    suspend fun getAll(): List<PracticeSet>
}

@Dao
interface PracticeItemDao {
    @Query("SELECT * FROM practice_item WHERE setId = :setId ORDER BY orderIndex ASC")
    fun observeBySet(setId: String): Flow<List<PracticeItem>>

    @Query("SELECT * FROM practice_item WHERE setId = :setId ORDER BY orderIndex ASC")
    suspend fun listBySet(setId: String): List<PracticeItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<PracticeItem>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PracticeItem)
}

@Dao
interface AttemptDao {
    @Query("SELECT * FROM attempt WHERE setId = :setId")
    suspend fun listBySet(setId: String): List<Attempt>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(a: Attempt)
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM explanation_favorite WHERE childId = :childId")
    fun observeByChild(childId: String): Flow<List<ExplanationFavorite>>

    @Query("SELECT * FROM explanation_favorite WHERE childId = :childId AND cardId = :cardId LIMIT 1")
    suspend fun find(childId: String, cardId: String): ExplanationFavorite?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(f: ExplanationFavorite)

    @Query("DELETE FROM explanation_favorite WHERE childId = :childId AND cardId = :cardId")
    suspend fun delete(childId: String, cardId: String)
}
