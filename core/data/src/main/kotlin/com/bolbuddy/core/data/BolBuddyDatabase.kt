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
    ],
    version = 2,
    exportSchema = false,
)
abstract class BolBuddyDatabase : RoomDatabase() {
    abstract fun kidProfileDao(): KidProfileDao
    abstract fun syllabusDao(): SyllabusDao
    abstract fun practiceSessionDao(): PracticeSessionDao
    abstract fun poemDao(): PoemDao

    companion object {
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

        fun create(context: Context): BolBuddyDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                BolBuddyDatabase::class.java,
                DB_NAME,
            )
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
