package com.bolbuddy.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Local Room database storing child profiles, syllabus hierarchy, saved poems, practice sessions, and mistake history.
 */
@Database(
    entities = [
        KidProfileEntity::class,
        SubjectEntity::class,
        TopicEntity::class,
        PracticeSessionEntity::class,
        MistakeRecordEntity::class,
        PoemItemEntity::class,
        StudyQuestionEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class BolBuddyDatabase : RoomDatabase() {
    abstract fun kidProfileDao(): KidProfileDao
    abstract fun syllabusDao(): SyllabusDao
    abstract fun practiceSessionDao(): PracticeSessionDao
    abstract fun poemDao(): PoemDao
    abstract fun studyQuestionDao(): StudyQuestionDao

    companion object {
        /** Also named in the app's `res/xml/backup_rules.xml` and `data_extraction_rules.xml`. */
        private const val DB_NAME = "bolbuddy.db"

        /**
         * Adds the `poem_items` table while preserving existing profiles, rewards, subjects, and session history.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `poem_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `profileId` INTEGER NOT NULL,
                        `topicId` INTEGER,
                        `title` TEXT NOT NULL,
                        `bodyText` TEXT NOT NULL,
                        `languageTag` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_poem_items_profileId` ON `poem_items` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_poem_items_topicId` ON `poem_items` (`topicId`)")
            }
        }

        /**
         * Adds subject default language, `study_questions` table (Profile -> Subject -> Chapter -> Type),
         * and session accuracy/subject metrics on `practice_sessions` for Phase 4 progress reports.
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `languageTag` TEXT NOT NULL DEFAULT 'en'")
                db.execSQL("UPDATE `subjects` SET `languageTag` = 'hi' WHERE LOWER(`name`) = 'hindi'")

                db.execSQL("ALTER TABLE `practice_sessions` ADD COLUMN `subjectId` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `practice_sessions` ADD COLUMN `accuracyPercent` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `practice_sessions` ADD COLUMN `totalQuestions` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `practice_sessions` ADD COLUMN `correctCount` INTEGER NOT NULL DEFAULT 0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `study_questions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `profileId` INTEGER NOT NULL,
                        `topicId` INTEGER NOT NULL,
                        `questionType` TEXT NOT NULL,
                        `promptText` TEXT NOT NULL,
                        `answerText` TEXT NOT NULL,
                        `languageTag` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_study_questions_profileId` ON `study_questions` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_study_questions_topicId` ON `study_questions` (`topicId`)")
            }
        }

        /**
         * Adds Phase 4 privacy-safe profile metadata (`avatarKey`, optional `ageYears`, `activeClass`,
         * `highestClass`), class-scoped subjects (`classLabel`), and optional session `classLabel`.
         */
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `kid_profiles` ADD COLUMN `avatarKey` TEXT NOT NULL DEFAULT 'ASTRONAUT'")
                db.execSQL("ALTER TABLE `kid_profiles` ADD COLUMN `ageYears` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `kid_profiles` ADD COLUMN `activeClass` TEXT NOT NULL DEFAULT 'Class 1'")
                db.execSQL("ALTER TABLE `kid_profiles` ADD COLUMN `highestClass` TEXT NOT NULL DEFAULT 'Class 1'")
                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `classLabel` TEXT NOT NULL DEFAULT 'Class 1'")
                db.execSQL("ALTER TABLE `practice_sessions` ADD COLUMN `classLabel` TEXT DEFAULT NULL")
            }
        }

        fun create(context: Context): BolBuddyDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                BolBuddyDatabase::class.java,
                DB_NAME,
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
    }
}
