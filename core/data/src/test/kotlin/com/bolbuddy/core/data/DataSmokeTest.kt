package com.bolbuddy.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataSmokeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `datastore preferences persist and emit updates cleanly`() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "prefs.preferences_pb") },
        )
        val prefs = BolBuddyPreferences(dataStore)

        val initial = prefs.preferences.first()
        assertEquals(UserPreferences(), initial)
        assertTrue(initial.hapticsEnabled)
        assertFalse(initial.cloudBackupEnabled) // only the parent turns it on

        prefs.setActiveProfileId(42L)
        val allChanged = UserPreferences(
            waitOnMistakeDefault = true,
            hapticsEnabled = false,
            debugTranscriptEnabled = true,
            noisyRoomFilterEnabled = true,
            parentLockEnabled = true,
            cloudBackupEnabled = true,
            readPagesAloud = true,
            littleLanguageTag = "hi",
            activeProfileId = 42L,
        )
        prefs.update { allChanged }
        assertEquals(allChanged, prefs.preferences.first())

        prefs.update { it.copy(cloudBackupEnabled = false) } // one switch leaves the others alone
        assertEquals(allChanged.copy(cloudBackupEnabled = false), prefs.preferences.first())
    }
}
