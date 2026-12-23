package com.bolbuddy.core.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.domain.MistakeType
import com.bolbuddy.core.domain.PoemMistake
import com.bolbuddy.core.domain.PoemSessionSummary
import com.bolbuddy.core.domain.StudyMistake
import com.bolbuddy.core.domain.StudyQuestionDraft
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizItem
import com.bolbuddy.core.domain.StudyQuizSummary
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
        val profile = repository.ensureDefaultProfile(defaultName = "Aarav")
        assertEquals("Aarav", profile.name)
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

        // Opening with Room v4 runs MIGRATION_1_2 + MIGRATION_2_3 + MIGRATION_3_4 and Room's compile-time schema validation!
        val migratedDb = Room.databaseBuilder(context, BolBuddyDatabase::class.java, dbName)
            .addMigrations(BolBuddyDatabase.MIGRATION_1_2, BolBuddyDatabase.MIGRATION_2_3, BolBuddyDatabase.MIGRATION_3_4)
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

    @Test
    fun migratesV2ToV3PreservingPoemsSettingHindiLanguageAndStoringStudyQuestionsAndAccuracy() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "bolbuddy_v2_to_v3_test.db"
        context.deleteDatabase(dbName)
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val v2 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v2.execSQL("PRAGMA user_version = 2")
        v2.execSQL(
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
        v2.execSQL(
            """
            CREATE TABLE `subjects` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `name` TEXT NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v2.execSQL("CREATE INDEX `index_subjects_profileId` ON `subjects` (`profileId`)")
        v2.execSQL(
            """
            CREATE TABLE `topics` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `subjectId` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v2.execSQL("CREATE INDEX `index_topics_subjectId` ON `topics` (`subjectId`)")
        v2.execSQL(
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
        v2.execSQL("CREATE INDEX `index_practice_sessions_profileId` ON `practice_sessions` (`profileId`)")
        v2.execSQL("CREATE INDEX `index_practice_sessions_topicId` ON `practice_sessions` (`topicId`)")
        v2.execSQL(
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
        v2.execSQL("CREATE INDEX `index_mistake_records_sessionId` ON `mistake_records` (`sessionId`)")
        v2.execSQL(
            """
            CREATE TABLE `poem_items` (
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
        v2.execSQL("CREATE INDEX `index_poem_items_profileId` ON `poem_items` (`profileId`)")
        v2.execSQL("CREATE INDEX `index_poem_items_topicId` ON `poem_items` (`topicId`)")
        v2.execSQL(
            "INSERT INTO `kid_profiles` (`id`, `name`, `streakCount`, `totalStars`, `isDefault`, `createdAtEpochMs`) VALUES (1, 'Aarav', 2, 10, 1, 1000)",
        )
        v2.execSQL("INSERT INTO `subjects` (`id`, `profileId`, `name`) VALUES (1, 1, 'English'), (2, 1, 'Hindi')")
        v2.execSQL("INSERT INTO `poem_items` (`id`, `profileId`, `topicId`, `title`, `bodyText`, `languageTag`, `sourceType`, `updatedAtEpochMs`) VALUES (1, 1, NULL, 'Rain', 'Rain rain go away', 'en', 'MANUAL', 1200)")
        v2.close()

        val migratedDb = Room.databaseBuilder(context, BolBuddyDatabase::class.java, dbName)
            .addMigrations(BolBuddyDatabase.MIGRATION_1_2, BolBuddyDatabase.MIGRATION_2_3, BolBuddyDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = PracticeDataRepository(migratedDb, clockMs = { 50_000L })
            val subjects = repo.getSubjectsForProfile(1L)
            assertEquals("en", subjects.first { it.name == "English" }.languageTag)
            assertEquals("hi", subjects.first { it.name == "Hindi" }.languageTag)
            assertEquals("Rain", repo.getPoemById(1L)?.title)

            val science = repo.ensureSubject(1L, "Science", "en")
            val plants = repo.ensureChapter(science.id, "Chapter 1: Plants")
            val savedCount = repo.saveStudyQuestions(
                profileId = 1L,
                topicId = plants.id,
                drafts = listOf(
                    StudyQuestionDraft("Why do leaves look green?", "Chlorophyll makes leaves green", StudyQuestionType.QA),
                    StudyQuestionDraft("Plants breathe through ____.", "stomata", StudyQuestionType.FILL_BLANK, languageOverrideTag = "en"),
                ),
                defaultLanguageTag = science.languageTag,
                sourceType = "OCR",
            )
            assertEquals(2, savedCount)

            val loaded = repo.getStudyQuestionsForTopic(plants.id)
            assertEquals(2, loaded.size)
            assertEquals(StudyQuestionType.QA.name, loaded[0].questionType)

            val summary = StudyQuizSummary(
                subjectName = science.name,
                chapterTitle = plants.title,
                languageTag = "en",
                totalQuestions = 2,
                attemptedCount = 2,
                correctCount = 1,
                redCount = 1,
                accuracyPercent = 50,
                mistakes = listOf(
                    StudyMistake(1, StudyQuestionType.FILL_BLANK, "Plants breathe through ____.", "stomata", "roots", 0, MistakeType.WRONG_ANSWER),
                ),
                missedItems = listOf(
                    StudyQuizItem(loaded[1].id, 1, StudyQuestionType.FILL_BLANK, loaded[1].promptText, loaded[1].answerText, "en"),
                ),
                starsEarned = 1,
            )
            repo.saveStudySummary(1L, summary, topicId = plants.id)

            val recent = repo.observeRecentSessions(1L).first().single()
            assertEquals(PracticeDataRepository.MODE_STUDY_QA, recent.mode)
            assertEquals(science.id, recent.subjectId)
            assertEquals(50, recent.accuracyPercent)
            assertEquals(2, recent.totalQuestions)
            assertEquals(1, recent.correctCount)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun migratesV3ToV4PreservingDataAndHandlesMultiProfileAndClassPromotion() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "bolbuddy_v3_to_v4_test.db"
        context.deleteDatabase(dbName)
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val v3 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v3.execSQL("PRAGMA user_version = 3")
        v3.execSQL(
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
        v3.execSQL(
            """
            CREATE TABLE `subjects` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `name` TEXT NOT NULL,
                `languageTag` TEXT NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v3.execSQL("CREATE INDEX `index_subjects_profileId` ON `subjects` (`profileId`)")
        v3.execSQL(
            """
            CREATE TABLE `topics` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `subjectId` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v3.execSQL("CREATE INDEX `index_topics_subjectId` ON `topics` (`subjectId`)")
        v3.execSQL(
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
                `subjectId` INTEGER,
                `accuracyPercent` INTEGER NOT NULL,
                `totalQuestions` INTEGER NOT NULL,
                `correctCount` INTEGER NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent(),
        )
        v3.execSQL("CREATE INDEX `index_practice_sessions_profileId` ON `practice_sessions` (`profileId`)")
        v3.execSQL("CREATE INDEX `index_practice_sessions_topicId` ON `practice_sessions` (`topicId`)")
        v3.execSQL(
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
        v3.execSQL("CREATE INDEX `index_mistake_records_sessionId` ON `mistake_records` (`sessionId`)")
        v3.execSQL(
            """
            CREATE TABLE `poem_items` (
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
        v3.execSQL("CREATE INDEX `index_poem_items_profileId` ON `poem_items` (`profileId`)")
        v3.execSQL("CREATE INDEX `index_poem_items_topicId` ON `poem_items` (`topicId`)")
        v3.execSQL(
            """
            CREATE TABLE `study_questions` (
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
        v3.execSQL("CREATE INDEX `index_study_questions_profileId` ON `study_questions` (`profileId`)")
        v3.execSQL("CREATE INDEX `index_study_questions_topicId` ON `study_questions` (`topicId`)")
        v3.execSQL(
            "INSERT INTO `kid_profiles` (`id`, `name`, `streakCount`, `totalStars`, `isDefault`, `createdAtEpochMs`) VALUES (1, 'Aarav', 3, 21, 1, 1000)",
        )
        v3.execSQL("INSERT INTO `subjects` (`id`, `profileId`, `name`, `languageTag`) VALUES (1, 1, 'English', 'en')")
        v3.execSQL("INSERT INTO `topics` (`id`, `subjectId`, `title`) VALUES (1, 1, 'Unit 1: Wake Up')")
        v3.execSQL("INSERT INTO `poem_items` (`id`, `profileId`, `topicId`, `title`, `bodyText`, `languageTag`, `sourceType`, `updatedAtEpochMs`) VALUES (1, 1, 1, 'Wake Up', 'Wake up it is a lovely day', 'en', 'MANUAL', 1500)")
        v3.close()

        val migratedDb = Room.databaseBuilder(context, BolBuddyDatabase::class.java, dbName)
            .addMigrations(
                BolBuddyDatabase.MIGRATION_1_2,
                BolBuddyDatabase.MIGRATION_2_3,
                BolBuddyDatabase.MIGRATION_3_4,
            )
            .allowMainThreadQueries()
            .build()
        try {
            val repo = PracticeDataRepository(migratedDb, clockMs = { 90_000L })
            val aarav = repo.ensureDefaultProfile()
            assertEquals("Class 1", aarav.activeClass)
            assertEquals("Class 1", aarav.highestClass)
            assertEquals("ASTRONAUT", aarav.avatarKey)

            // Promote keeping archive
            val promotedKeep = repo.promoteProfileClass(aarav.id, "Class 2", deletePreviousClassAssets = false)!!
            assertEquals("Class 2", promotedKeep.activeClass)
            assertEquals("Class 2", promotedKeep.highestClass)
            assertTrue("Expected archived poem to remain accessible", repo.getPoemById(1L) != null)

            // Switch back to older Class 1: remembers activeClass=Class 1 while preserving highestClass=Class 2
            val switchedBack = repo.switchActiveClass(aarav.id, "Class 1")!!
            assertEquals("Class 1", switchedBack.activeClass)
            assertEquals("Class 2", switchedBack.highestClass)

            // Record universal table session, then promote deleting Class 1 assets
            repo.saveTableSummary(
                aarav.id,
                TableSessionSummary(2, 10, 10, 0, emptyList(), 3),
            )
            val promotedDelete = repo.promoteProfileClass(aarav.id, "Class 3", deletePreviousClassAssets = true)!!
            assertEquals("Class 3", promotedDelete.activeClass)
            assertEquals("Class 3", promotedDelete.highestClass)
            assertNull(repo.getPoemById(1L))
            assertTrue(repo.observeRecentSessions(aarav.id).first().isNotEmpty())

            // Create secondary profile with OWL avatar & Class 2
            val aanya = repo.createProfile("Aanya", avatarKey = "OWL", ageYears = 6, initialClass = "Class 2")
            assertEquals("OWL", aanya.avatarKey)
            assertEquals(6, aanya.ageYears)
            assertEquals("Class 2", aanya.activeClass)
            assertEquals(listOf("Maths", "English", "Hindi"), repo.getSubjectsForProfile(aanya.id).map { it.name })
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
