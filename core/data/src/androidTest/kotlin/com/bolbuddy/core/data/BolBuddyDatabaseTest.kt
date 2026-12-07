package com.bolbuddy.core.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.domain.MistakeType
import com.bolbuddy.core.domain.PoemMistake
import com.bolbuddy.core.domain.PoemSessionSummary
import com.bolbuddy.core.domain.TableMistake
import com.bolbuddy.core.domain.TableSessionSummary
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BolBuddyDatabaseTest {

    private lateinit var db: BolBuddyDatabase
    private lateinit var repository: PracticeDataRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BolBuddyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = PracticeDataRepository(db, clockMs = { 1_700_000_000_000L })
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun seedsDefaultProfileAndRecordsSessionMistakesAndRewards() = runTest {
        val profile = repository.ensureDefaultProfile(defaultName = "Kiaan")
        assertEquals("Kiaan", profile.name)
        assertTrue(profile.isDefault)

        val subjects = db.syllabusDao().observeSubjects(profile.id).first()
        assertEquals(listOf("Maths", "English", "Hindi"), subjects.map { it.name })

        // Clean run -> 3 stars, streak 1
        val cleanSummary = TableSessionSummary(
            tableNumber = 2,
            totalSteps = 10,
            stepsCompletedCount = 10,
            redCount = 0,
            mistakes = emptyList(),
            starsEarned = 3,
        )
        repository.saveTableSummary(profile.id, cleanSummary)

        val afterClean = db.kidProfileDao().getProfileById(profile.id)!!
        assertEquals(3, afterClean.totalStars)
        assertEquals(1, afterClean.streakCount)

        // Session with 1 mistake -> 2 stars, streak resets to 0, mistake persisted
        val dirtySummary = TableSessionSummary(
            tableNumber = 5,
            totalSteps = 10,
            stepsCompletedCount = 10,
            redCount = 1,
            mistakes = listOf(
                TableMistake(
                    stepIndex = 2,
                    expectedEquation = "5 × 3 = 15",
                    heardText = "5 × 3 = 16",
                    type = MistakeType.WRONG_ANSWER,
                ),
            ),
            starsEarned = 2,
        )
        val dirtyId = repository.saveTableSummary(profile.id, dirtySummary)

        val afterDirty = db.kidProfileDao().getProfileById(profile.id)!!
        assertEquals(5, afterDirty.totalStars)
        assertEquals(0, afterDirty.streakCount)

        val loggedMistakes = repository.getMistakesForSession(dirtyId)
        assertEquals(1, loggedMistakes.size)
        assertEquals("5 × 3 = 15", loggedMistakes.single().expectedText)
        assertEquals("5 × 3 = 16", loggedMistakes.single().heardText)
    }

    @Test
    fun poemCrudTopicsAndSessionRewardsPersistCleanly() = runTest {
        val profile = repository.ensureDefaultProfile(defaultName = "Aanya")
        val defaultTopics = repository.ensureDefaultPoemTopics(profile.id)
        assertEquals(listOf("Rhymes", "Poems"), defaultTopics.map { it.title })

        val customTopic = repository.ensureTopic(profile.id, "Hindi", "Class 2 Kavita")
        val enId = repository.savePoem(
            profileId = profile.id,
            poemId = null,
            title = "Twinkle Star",
            bodyText = "Twinkle twinkle little star\nHow I wonder what you are",
            languageTag = "en",
            sourceType = "MANUAL",
            topicId = defaultTopics.first().id,
        )
        val hiId = repository.savePoem(
            profileId = profile.id,
            poemId = null,
            title = "मछली जल की रानी",
            bodyText = "मछली जल की रानी है\nजीवन उसका पानी है",
            languageTag = "hi",
            sourceType = "CAMERA",
            topicId = customTopic.id,
        )

        var poems = repository.observePoems(profile.id).first()
        assertEquals(2, poems.size)
        assertTrue(poems.any { it.id == enId && it.languageTag == "en" })
        assertTrue(poems.any { it.id == hiId && it.topicId == customTopic.id })

        // Update existing poem
        repository.savePoem(
            profileId = profile.id,
            poemId = enId,
            title = "Twinkle Little Star",
            bodyText = "Twinkle twinkle little star\nUp above the world so high",
            languageTag = "en",
            sourceType = "MANUAL",
            topicId = defaultTopics.first().id,
        )
        val updated = repository.getPoemById(enId)!!
        assertEquals("Twinkle Little Star", updated.title)

        // Log poem session summary & verify stars + mistakes
        val sessionId = repository.savePoemSummary(
            profileId = profile.id,
            summary = PoemSessionSummary(
                poemTitle = "Twinkle Little Star",
                languageTag = "en",
                totalLines = 4,
                linesCompletedCount = 3,
                redCount = 1,
                mistakes = listOf(
                    PoemMistake(
                        lineIndex = 1,
                        expectedLine = "How I wonder what you are",
                        heardText = "(skipped)",
                        type = MistakeType.MISSED_STEP,
                    ),
                ),
                starsEarned = 2,
            ),
            topicId = defaultTopics.first().id,
        )
        val loggedMistakes = repository.getMistakesForSession(sessionId)
        assertEquals(1, loggedMistakes.size)
        assertEquals("How I wonder what you are", loggedMistakes.single().expectedText)

        val updatedProfile = db.kidProfileDao().getProfileById(profile.id)!!
        assertEquals(2, updatedProfile.totalStars)
        assertEquals(0, updatedProfile.streakCount)

        // Delete poem
        repository.deletePoem(hiId)
        assertNull(repository.getPoemById(hiId))
        poems = repository.observePoems(profile.id).first()
        assertFalse(poems.any { it.id == hiId })
    }

    @Test
    fun migratesV1DatabaseToV2PreservingRewardsAndValidatingSchema() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "bolbuddy_migration_test.db"
        context.deleteDatabase(dbName)
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Construct an actual v1 SQLite database containing existing profile rewards + subjects
        val v1 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v1.execSQL("PRAGMA user_version = 1")
        v1.execSQL(
            """
            CREATE TABLE `kid_profiles` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `streakCount` INTEGER NOT NULL,
                `totalStars` INTEGER NOT NULL,
                `isDefault` INTEGER NOT NULL,
                `createdAtEpochMs` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        v1.execSQL(
            """
            CREATE TABLE `subjects` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `name` TEXT NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v1.execSQL("CREATE INDEX `index_subjects_profileId` ON `subjects` (`profileId`)")
        v1.execSQL(
            """
            CREATE TABLE `topics` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `subjectId` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v1.execSQL("CREATE INDEX `index_topics_subjectId` ON `topics` (`subjectId`)")
        v1.execSQL(
            """
            CREATE TABLE `practice_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `topicId` INTEGER,
                `mode` TEXT NOT NULL,
                `targetLabel` TEXT NOT NULL,
                `redCount` INTEGER NOT NULL,
                `starsEarned` INTEGER NOT NULL,
                `isCleanRun` INTEGER NOT NULL,
                `completedAtEpochMs` INTEGER NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent(),
        )
        v1.execSQL("CREATE INDEX `index_practice_sessions_profileId` ON `practice_sessions` (`profileId`)")
        v1.execSQL("CREATE INDEX `index_practice_sessions_topicId` ON `practice_sessions` (`topicId`)")
        v1.execSQL(
            """
            CREATE TABLE `mistake_records` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sessionId` INTEGER NOT NULL,
                `expectedText` TEXT NOT NULL,
                `heardText` TEXT NOT NULL,
                `mistakeType` TEXT NOT NULL,
                FOREIGN KEY(`sessionId`) REFERENCES `practice_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v1.execSQL("CREATE INDEX `index_mistake_records_sessionId` ON `mistake_records` (`sessionId`)")
        v1.execSQL(
            "INSERT INTO `kid_profiles` (`id`, `name`, `streakCount`, `totalStars`, `isDefault`, `createdAtEpochMs`) VALUES (1, 'Advik', 4, 15, 1, 1000)",
        )
        v1.execSQL("INSERT INTO `subjects` (`id`, `profileId`, `name`) VALUES (1, 1, 'Maths'), (2, 1, 'English')")
        v1.close()

        // Opening with Room v2 runs MIGRATION_1_2 and Room's full compile-time schema validation!
        val migratedDb = Room.databaseBuilder(context, BolBuddyDatabase::class.java, dbName)
            .addMigrations(BolBuddyDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        try {
            val migratedRepo = PracticeDataRepository(migratedDb, clockMs = { 9_000L })
            val profile = migratedRepo.ensureDefaultProfile()
            assertEquals("Advik", profile.name)
            assertEquals(15, profile.totalStars)
            assertEquals(4, profile.streakCount)

            val poemId = migratedRepo.savePoem(
                profileId = profile.id,
                poemId = null,
                title = "Jack and Jill",
                bodyText = "Jack and Jill went up the hill",
                languageTag = "en",
                sourceType = "SHARE",
                topicId = null,
            )
            assertEquals("Jack and Jill", migratedRepo.getPoemById(poemId)?.title)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
