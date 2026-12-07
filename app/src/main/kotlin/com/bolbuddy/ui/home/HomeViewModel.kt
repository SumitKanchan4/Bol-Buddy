package com.bolbuddy.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.BolBuddyPreferences
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.PracticeSessionEntity
import com.bolbuddy.core.data.UserPreferences
import com.bolbuddy.voice.VoicePackManager
import com.bolbuddy.voice.VoicePackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Primary home tab selection (`Tables` vs `Poems`).
 */
enum class HomeTab {
    TABLES,
    POEMS,
}

/**
 * UI state for the Tables & Poems home screen.
 */
data class HomeUiState(
    val selectedTab: HomeTab = HomeTab.TABLES,
    val profile: KidProfileEntity? = null,
    val preferences: UserPreferences = UserPreferences(),
    val recentSessions: List<PracticeSessionEntity> = emptyList(),
    val poems: List<PoemItemEntity> = emptyList(),
    val topicTitlesById: Map<Long, String> = emptyMap(),
    val voicePackState: VoicePackState = VoicePackState(),
)

/**
 * Drives child profile loading/renaming, practice mode toggles, table selection, saved poems, and Hindi voice pack status.
 */
class HomeViewModel(
    private val dataRepository: PracticeDataRepository,
    private val preferences: BolBuddyPreferences,
    private val voicePackManager: VoicePackManager? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val defaultProfile = dataRepository.ensureDefaultProfile()
            dataRepository.ensureDefaultPoemTopics(defaultProfile.id)
            preferences.setActiveProfileId(defaultProfile.id)
            refreshTopics(defaultProfile.id)

            launch {
                dataRepository.observeProfiles().collectLatest { profiles ->
                    val current = profiles.firstOrNull { it.id == defaultProfile.id } ?: profiles.firstOrNull()
                    _uiState.value = _uiState.value.copy(profile = current)
                }
            }
            launch {
                dataRepository.observeRecentSessions(defaultProfile.id).collectLatest { sessions ->
                    _uiState.value = _uiState.value.copy(recentSessions = sessions)
                }
            }
            launch {
                dataRepository.observePoems(defaultProfile.id).collectLatest { poems ->
                    refreshTopics(defaultProfile.id)
                    _uiState.value = _uiState.value.copy(poems = poems)
                }
            }
        }
        viewModelScope.launch {
            preferences.preferences.collectLatest { prefs ->
                _uiState.value = _uiState.value.copy(preferences = prefs)
            }
        }
        voicePackManager?.let { manager ->
            viewModelScope.launch {
                manager.state.collectLatest { packState ->
                    _uiState.value = _uiState.value.copy(voicePackState = packState)
                }
            }
        }
    }

    private suspend fun refreshTopics(profileId: Long) {
        val topics = dataRepository.getTopicsForProfile(profileId)
        _uiState.value = _uiState.value.copy(
            topicTitlesById = topics.associate { it.id to it.title },
        )
    }

    fun selectTab(tab: HomeTab) {
        _uiState.value = _uiState.value.copy(selectedTab = tab)
    }

    fun deletePoem(poemId: Long) {
        viewModelScope.launch {
            dataRepository.deletePoem(poemId)
        }
    }

    fun downloadHindiVoicePack() {
        voicePackManager?.downloadHindiPack()
    }

    fun cancelHindiVoiceDownload() {
        voicePackManager?.cancelHindiDownload()
    }

    fun refreshVoicePacks() {
        voicePackManager?.refreshPacks(preferRemote = false)
    }

    fun renameKidProfile(newName: String) {
        val profileId = _uiState.value.profile?.id ?: return
        viewModelScope.launch {
            dataRepository.renameProfile(profileId, newName)
        }
    }

    fun setWaitOnMistake(enabled: Boolean) {
        viewModelScope.launch { preferences.setWaitOnMistakeDefault(enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setHapticsEnabled(enabled) }
    }

    fun setDebugTranscriptEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setDebugTranscriptEnabled(enabled) }
    }

    fun setNoisyRoomFilterEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setNoisyRoomFilterEnabled(enabled) }
    }

    class Factory(
        private val dataRepository: PracticeDataRepository,
        private val preferences: BolBuddyPreferences,
        private val voicePackManager: VoicePackManager? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            HomeViewModel(dataRepository, preferences, voicePackManager) as T
    }
}
