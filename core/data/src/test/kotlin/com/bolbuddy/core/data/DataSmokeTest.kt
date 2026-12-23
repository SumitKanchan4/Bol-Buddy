package com.bolbuddy.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataSmokeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `reward calculator increments on clean run, resets on dirty completion, preserves on early stop`() {
        assertEquals(4, RewardCalculator.nextCleanStreak(currentStreak = 3, isCleanRun = true, stepsCompleted = true))
        assertEquals(0, RewardCalculator.nextCleanStreak(currentStreak = 3, isCleanRun = false, stepsCompleted = true))
        assertEquals(3, RewardCalculator.nextCleanStreak(currentStreak = 3, isCleanRun = false, stepsCompleted = false))
    }

    @Test
    fun `datastore preferences persist and emit updates cleanly`() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "prefs.preferences_pb") },
        )
        val prefs = BolBuddyPreferences(dataStore)

        val initial = prefs.preferences.first()
        assertFalse(initial.waitOnMistakeDefault)
        assertTrue(initial.hapticsEnabled)
        assertFalse(initial.debugTranscriptEnabled)
        assertFalse(initial.noisyRoomFilterEnabled)
        assertFalse(initial.parentLockEnabled)
        assertFalse(initial.cloudBackupEnabled)
        assertFalse(initial.autoReadMistakesOnFinish)
        assertNull(initial.activeProfileId)

        prefs.setWaitOnMistakeDefault(true)
        prefs.setHapticsEnabled(false)
        prefs.setDebugTranscriptEnabled(true)
        prefs.setNoisyRoomFilterEnabled(true)
        prefs.setParentLockEnabled(true)
        prefs.setCloudBackupEnabled(true)
        prefs.setAutoReadMistakesOnFinish(true)
        prefs.setActiveProfileId(42L)

        val updated = prefs.preferences.first()
        assertTrue(updated.waitOnMistakeDefault)
        assertFalse(updated.hapticsEnabled)
        assertTrue(updated.debugTranscriptEnabled)
        assertTrue(updated.noisyRoomFilterEnabled)
        assertTrue(updated.parentLockEnabled)
        assertTrue(updated.cloudBackupEnabled)
        assertTrue(updated.autoReadMistakesOnFinish)
        assertEquals(42L, updated.activeProfileId)
    }
}
