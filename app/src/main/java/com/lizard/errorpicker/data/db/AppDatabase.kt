package com.lizard.errorpicker.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

@Database(
    entities = [
        ParentProfile::class,
        ChildProfile::class,
        Question::class,
        QuestionImage::class,
        KnowledgePoint::class,
        KnowledgeCard::class,
        PracticeBankItem::class,
        PracticeSet::class,
        PracticeItem::class,
        Attempt::class,
        ExplanationFavorite::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun parentDao(): ParentDao
    abstract fun childDao(): ChildDao
    abstract fun questionDao(): QuestionDao
    abstract fun questionImageDao(): QuestionImageDao
    abstract fun knowledgePointDao(): KnowledgePointDao
    abstract fun knowledgeCardDao(): KnowledgeCardDao
    abstract fun practiceBankDao(): PracticeBankDao
    abstract fun practiceSetDao(): PracticeSetDao
    abstract fun practiceItemDao(): PracticeItemDao
    abstract fun attemptDao(): AttemptDao
    abstract fun favoriteDao(): FavoriteDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /** 1 -> 2：Question 增加 groupId / stemImagesJson（保留老数据） */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE question ADD COLUMN groupId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE question ADD COLUMN stemImagesJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "lizard_errorpicker.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }

        /** 关闭并重置单例（供备份导入恢复使用） */
        fun closeAndReset() {
            synchronized(this) {
                INSTANCE?.close()
                INSTANCE = null
            }
        }
    }
}
