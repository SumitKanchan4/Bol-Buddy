package com.bolbuddy.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.domain.MistakeType
import com.bolbuddy.core.domain.TableMistake
import com.bolbuddy.core.domain.TableSessionSummary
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
}
