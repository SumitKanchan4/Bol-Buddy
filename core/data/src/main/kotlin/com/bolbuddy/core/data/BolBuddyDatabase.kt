package com.bolbuddy.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Local Room database storing child profiles, syllabus hierarchy, practice sessions, and mistake history.
 */
@Database(
    entities = [
        KidProfileEntity::class,
        SubjectEntity::class,
        TopicEntity::class,
        PracticeSessionEntity::class,
        MistakeRecordEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class BolBuddyDatabase : RoomDatabase() {
    abstract fun kidProfileDao(): KidProfileDao
    abstract fun syllabusDao(): SyllabusDao
    abstract fun practiceSessionDao(): PracticeSessionDao

    companion object {
        private const val DB_NAME = "bolbuddy.db"

        fun create(context: Context): BolBuddyDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                BolBuddyDatabase::class.java,
                DB_NAME,
            ).build()
    }
}
