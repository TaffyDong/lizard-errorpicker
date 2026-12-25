package com.lizard.errorpicker.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "parent_profile")
data class ParentProfile(
    @PrimaryKey val id: String = "parent",
    val pin: String? = null,
    val preferencesJson: String = "{}",
    val lastChildId: String? = null
)

@Entity(tableName = "child_profile")
data class ChildProfile(
    @PrimaryKey val childId: String,
    val name: String,
    val grade: String,
    val avatarEmoji: String = "🦎",
    val subjectPreference: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val sortOrder: Int = 0
)

@Entity(
    tableName = "question",
    foreignKeys = [
        ForeignKey(
            entity = ChildProfile::class,
            parentColumns = ["childId"],
            childColumns = ["childId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("childId"), Index("subject"), Index("masteryStatus"), Index("createdAt")]
)
data class Question(
    @PrimaryKey val questionId: String,
    val childId: String,
    val subject: String,
    val number: String,
    val stem: String,
    val optionsJson: String = "[]",
    val answer: String = "",
    val knowledgePoint: String = "",
    val errorReason: String = "",
    val masteryStatus: MasteryStatus = MasteryStatus.PENDING_REVIEW,
    val source: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val reviewRecordsJson: String = "[]",
    val confidence: Float = 1f,
    val lowConfidence: Boolean = false,
    @ColumnInfo(defaultValue = "") val groupId: String = "",
    @ColumnInfo(defaultValue = "[]") val stemImagesJson: String = "[]"
)

@Entity(
    tableName = "question_image",
    foreignKeys = [
        ForeignKey(
            entity = Question::class,
            parentColumns = ["questionId"],
            childColumns = ["questionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("questionId"), Index("childId")]
)
data class QuestionImage(
    @PrimaryKey val imageId: String,
    val questionId: String,
    val childId: String,
    val originalImagePath: String,
    val croppedImagePath: String,
    val redCircleJson: String = "[]",
    val questionNumberText: String = "",
    val boundaryLeft: Float = 0f,
    val boundaryTop: Float = 0f,
    val boundaryRight: Float = 1f,
    val boundaryBottom: Float = 1f,
    val confidence: Float = 1f,
    val layoutJson: String = "{}",
    val lassoPolygons: List<LassoPolygon> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "knowledge_point", indices = [Index("subject"), Index("name")])
data class KnowledgePoint(
    @PrimaryKey val kpId: String,
    val subject: String,
    val grade: String,
    val name: String,
    val parentId: String? = null
)

@Entity(tableName = "knowledge_card", indices = [Index("subject"), Index("knowledgePoint")])
data class KnowledgeCard(
    @PrimaryKey val cardId: String,
    val subject: String,
    val knowledgePoint: String,
    val title: String,
    val concept: String,
    val steps: String,
    val tips: String,
    val pitfalls: String,
    val examples: String,
    val grade: String = "",
    val source: String = "preset",
    val readAt: Long? = null
)

@Entity(tableName = "practice_bank_item", indices = [Index("subject"), Index("knowledgePoint"), Index("difficulty")])
data class PracticeBankItem(
    @PrimaryKey val itemId: String,
    val subject: String,
    val knowledgePoint: String,
    val grade: String,
    val type: QuestionType,
    val difficulty: Difficulty,
    val stem: String,
    val optionsJson: String = "[]",
    val answer: String,
    val explanation: String,
    val source: String = "preset"
)

@Entity(tableName = "practice_set", indices = [Index("childId")])
data class PracticeSet(
    @PrimaryKey val setId: String,
    val childId: String,
    val title: String,
    val knowledgePoint: String,
    val subject: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "practice_item",
    foreignKeys = [
        ForeignKey(
            entity = PracticeSet::class,
            parentColumns = ["setId"],
            childColumns = ["setId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("setId")]
)
data class PracticeItem(
    @PrimaryKey val practiceItemId: String,
    val setId: String,
    val bankItemId: String,
    val orderIndex: Int,
    val answeredCorrect: Boolean? = null,
    val userAnswer: String = ""
)

@Entity(tableName = "attempt", indices = [Index("setId"), Index("childId")])
data class Attempt(
    @PrimaryKey val attemptId: String,
    val setId: String,
    val practiceItemId: String,
    val childId: String,
    val userAnswer: String,
    val correct: Boolean?,
    val submittedAt: Long = System.currentTimeMillis(),
    val autoGraded: Boolean = true
)

@Entity(tableName = "explanation_favorite", indices = [Index("childId"), Index("cardId")])
data class ExplanationFavorite(
    @PrimaryKey val id: String,
    val childId: String,
    val cardId: String,
    val createdAt: Long = System.currentTimeMillis()
)
