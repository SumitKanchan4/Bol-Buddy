package com.bolbuddy

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolbuddy.core.data.BolBuddyDatabase
import com.bolbuddy.core.data.BolBuddyPreferences
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.ui.home.HomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeViewModelTest {

    /**
     * A slow phone: the page has loaded its books by the time the first setting is saved.
     * Like the real store, it shows the new value before it reports the save as finished.
     */
    private class SlowSettings : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            delay(1_000)
            return transform(data.value).also {
                data.value = it
                delay(200)
            }
        }
    }

    @Test
    fun firstStartAfterInstallingKeepsTheBooksItLoaded() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, BolBuddyDatabase::class.java).build()
        val settings = SlowSettings()
        val viewModel = withContext(Dispatchers.Main) {
            HomeViewModel(PracticeDataRepository(database), BolBuddyPreferences(settings))
        }
        try {
            withTimeout(10_000) {
                viewModel.uiState.first { it.lessons != null && it.books.isNotEmpty() }
                viewModel.uiState.first { it.preferences.activeProfileId != null }
            }
            delay(1_000) // long enough for the saved setting to reach the page
            assertNotNull(viewModel.uiState.value.lessons)
            assertTrue(viewModel.uiState.value.books.isNotEmpty())
        } finally {
            viewModel.viewModelScope.cancel()
            database.close()
        }
    }
}
