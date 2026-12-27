package com.bolbuddy.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Local Room database storing child profiles, syllabus hierarchy, timetable, saved poems, practice sessions, and mistake history.
 */
@Database(
    entities = [
        KidProfileEntity::class,
        SubjectEntity::class,
        BookEntity::class,
        TopicEntity::class,
        PracticeSessionEntity::class,
        MistakeRecordEntity::class,
        PoemItemEntity::class,
        StudyQuestionEntity::class,
        ItemAttemptEntity::class,
        PlanItemEntity::class,
        ExamRoundEntity::class,
        ExamEntity::class,
        ExamChapterEntity::class,
    ],
    views = [Chapter::class],
    version = 14,
    exportSchema = false,
)
abstract class BolBuddyDatabase : RoomDatabase() {
    abstract fun kidProfileDao(): KidProfileDao
    abstract fun syllabusDao(): SyllabusDao
    abstract fun practiceSessionDao(): PracticeSessionDao
    abstract fun poemDao(): PoemDao
    abstract fun studyQuestionDao(): StudyQuestionDao
    abstract fun planDao(): PlanDao
    abstract fun reportDao(): ReportDao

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

        /** Adds `item_attempts`, so that progress can be shown for every single question. Nothing old is changed. */
        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `item_attempts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` INTEGER NOT NULL,
                        `questionId` INTEGER NOT NULL,
                        `isCorrect` INTEGER NOT NULL,
                        `matchPercent` INTEGER NOT NULL,
                        FOREIGN KEY(`sessionId`) REFERENCES `practice_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`questionId`) REFERENCES `study_questions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_item_attempts_sessionId` ON `item_attempts` (`sessionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_item_attempts_questionId` ON `item_attempts` (`questionId`)")
            }
        }

        /** Adds the timetable: `plan_items` and `exams`. Nothing old is changed. */
        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `plan_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `profileId` INTEGER NOT NULL,
                        `weekday` INTEGER NOT NULL,
                        `minuteOfDay` INTEGER NOT NULL,
                        `topicId` INTEGER,
                        `kind` TEXT,
                        `tableNumber` INTEGER,
                        FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_items_profileId` ON `plan_items` (`profileId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_items_topicId` ON `plan_items` (`topicId`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `exams` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `subjectId` INTEGER NOT NULL,
                        `epochDay` INTEGER NOT NULL,
                        FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_exams_subjectId_epochDay` ON `exams` (`subjectId`, `epochDay`)")
            }
        }

        /** Adds what was heard to each answer. Answers from before keep `null`. */
        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `item_attempts` ADD COLUMN `heardText` TEXT DEFAULT NULL")
            }
        }

        /** Adds how long a planned lesson is. Lessons planned before have no length and go on until everything was asked. */
        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `plan_items` ADD COLUMN `minutes` INTEGER DEFAULT NULL")
            }
        }

        /**
         * Puts a book between each subject and its chapters, and drops what was unused or kept twice: stars, streak, avatar,
         * age and highest class of a child, and the child, class or "clean run" of rows that reach them in another way.
         * Old SQLite cannot drop a column, so each table is written anew. Room turns the foreign keys on only after this,
         * so nothing that belongs to an old table goes with it.
         */
        val MIGRATION_8_9: Migration = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `books` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `subjectId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_subjectId` ON `books` (`subjectId`)")
                // The first book of a subject gets the subject's own number, so its chapters already point to it.
                db.execSQL("INSERT INTO `books` (`id`, `subjectId`, `title`) SELECT `id`, `id`, '' FROM `subjects`")
                rewrite(
                    db,
                    table = "topics",
                    columns = """
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    """,
                    newNames = "`id`, `bookId`, `title`",
                    oldNames = "`id`, `subjectId`, `title`",
                    indexed = listOf("bookId"),
                )
                rewrite(
                    db,
                    table = "kid_profiles",
                    columns = """
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `isDefault` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `activeClass` TEXT NOT NULL
                    """,
                    newNames = "`id`, `name`, `isDefault`, `createdAtEpochMs`, `activeClass`",
                )
                rewrite(
                    db,
                    table = "practice_sessions",
                    columns = """
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `profileId` INTEGER NOT NULL,
                        `topicId` INTEGER,
                        `mode` TEXT NOT NULL,
                        `targetLabel` TEXT NOT NULL,
                        `redCount` INTEGER NOT NULL,
                        `starsEarned` INTEGER NOT NULL,
                        `completedAtEpochMs` INTEGER NOT NULL,
                        `subjectId` INTEGER,
                        `accuracyPercent` INTEGER NOT NULL,
                        `totalQuestions` INTEGER NOT NULL,
                        `correctCount` INTEGER NOT NULL,
                        FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    """,
                    newNames = "`id`, `profileId`, `topicId`, `mode`, `targetLabel`, `redCount`, `starsEarned`, " +
                        "`completedAtEpochMs`, `subjectId`, `accuracyPercent`, `totalQuestions`, `correctCount`",
                    indexed = listOf("profileId", "topicId"),
                )
                rewrite(
                    db,
                    table = "study_questions",
                    columns = """
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `topicId` INTEGER NOT NULL,
                        `questionType` TEXT NOT NULL,
                        `promptText` TEXT NOT NULL,
                        `answerText` TEXT NOT NULL,
                        `languageTag` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    """,
                    newNames = "`id`, `topicId`, `questionType`, `promptText`, `answerText`, `languageTag`, `sourceType`, `updatedAtEpochMs`",
                    indexed = listOf("topicId"),
                )
                db.execSQL("CREATE VIEW `chapters` AS $CHAPTERS_VIEW")
            }

            /** The order SQLite asks for: fill a new table, drop the old one, and only then take its name. */
            private fun rewrite(
                db: SupportSQLiteDatabase,
                table: String,
                columns: String,
                newNames: String,
                oldNames: String = newNames,
                indexed: List<String> = emptyList(),
            ) {
                db.execSQL("CREATE TABLE `new_$table` (${columns.trimIndent()})")
                db.execSQL("INSERT INTO `new_$table` ($newNames) SELECT $oldNames FROM `$table`")
                db.execSQL("DROP TABLE `$table`")
                db.execSQL("ALTER TABLE `new_$table` RENAME TO `$table`")
                indexed.forEach { db.execSQL("CREATE INDEX `index_${table}_$it` ON `$table` (`$it`)") }
            }
        }

        /** Removes the sample chapters that older versions added for every child, unless they were used. The tables stay as they are. */
        val MIGRATION_9_10: Migration = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val unused = listOf("study_questions", "poem_items", "practice_sessions", "plan_items")
                    .joinToString(" AND ") { "NOT EXISTS (SELECT 1 FROM `$it` WHERE `topicId` = `topics`.`id`)" }
                db.execSQL(
                    """
                    DELETE FROM `topics` WHERE $unused AND EXISTS (
                        SELECT 1 FROM `books` b INNER JOIN `subjects` s ON s.`id` = b.`subjectId`
                        WHERE b.`id` = `topics`.`bookId`
                            AND ((s.`name` = 'English' AND `topics`.`title` = 'Rhymes') OR (s.`name` = 'Hindi' AND `topics`.`title` = 'Poems'))
                    )
                    """.trimIndent(),
                )
            }
        }

        /** Adds the chapters of an exam. The exams there are stay about the whole subject. */
        val MIGRATION_10_11: Migration = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `exam_chapters` (
                        `examId` INTEGER NOT NULL,
                        `topicId` INTEGER NOT NULL,
                        PRIMARY KEY(`examId`, `topicId`),
                        FOREIGN KEY(`examId`) REFERENCES `exams`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exam_chapters_topicId` ON `exam_chapters` (`topicId`)")
            }
        }

        /**
         * Adds since when and until when a lesson was planned. The start of the lessons there are was never saved,
         * so they count from now on and none of them looks missed in the weeks before.
         */
        val MIGRATION_11_12: Migration = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `plan_items` ADD COLUMN `addedAtEpochMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `plan_items` ADD COLUMN `removedAtEpochMs` INTEGER DEFAULT NULL")
                db.execSQL("UPDATE `plan_items` SET `addedAtEpochMs` = ?", arrayOf<Any>(System.currentTimeMillis()))
            }
        }

        /**
         * Adds the big exams of the year. The exams there are become class tests. One without chosen chapters is not taken
         * for the whole subject any more, because nobody can tell whether that was meant.
         */
        val MIGRATION_12_13: Migration = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `exam_rounds` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `profileId` INTEGER NOT NULL,
                        `classLabel` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `firstEpochDay` INTEGER,
                        `lastEpochDay` INTEGER,
                        FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exam_rounds_profileId` ON `exam_rounds` (`profileId`)")
                db.execSQL("ALTER TABLE `exams` ADD COLUMN `roundId` INTEGER DEFAULT NULL REFERENCES `exam_rounds`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE")
                db.execSQL("ALTER TABLE `exams` ADD COLUMN `isWholeSubject` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("DROP INDEX IF EXISTS `index_exams_subjectId_epochDay`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exams_subjectId` ON `exams` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exams_roundId` ON `exams` (`roundId`)")
            }
        }

        /** Adds lessons for a single day. All those there are repeat every week. */
        val MIGRATION_13_14: Migration = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) =
                db.execSQL("ALTER TABLE `plan_items` ADD COLUMN `onlyOnEpochDay` INTEGER DEFAULT NULL")
        }

        val ALL_MIGRATIONS: Array<Migration> =
            arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14)

        fun create(context: Context): BolBuddyDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                BolBuddyDatabase::class.java,
                DB_NAME,
            )
                .addMigrations(*ALL_MIGRATIONS)
                .build()
    }
}
