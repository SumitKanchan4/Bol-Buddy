package com.bolbuddy.core.data

import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase

/**
 * Profile entity for an individual child practicing on BolBuddy.
 */
@Entity(tableName = "kid_profiles")
data class KidProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val streakCount: Int = 0,
    val totalStars: Int = 0,
    val isDefault: Boolean = false,
)

/**
 * Local Room database storing child profiles, practice sessions, and future syllabus content.
 */
@Database(
    entities = [KidProfileEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class BolBuddyDatabase : RoomDatabase()
