package com.bolbuddy.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.BolBuddyPreferences
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.PracticeSessionEntity
import com.bolbuddy.core.data.UserPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * UI state for the Maths Tables home screen.
 */
data class HomeUiState(
    val profile: KidProfileEntity? = null,
    val preferences: UserPreferences = UserPreferences(),
    val recentSessions: List<PracticeSessionEntity> = emptyList(),
)

/**
 * Drives child profile loading/renaming, practice mode toggles, and table selection.
 */
class HomeViewModel(
    private val dataRepository: PracticeDataRepository,
    private val preferences: BolBuddyPreferences,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val defaultProfile = dataRepository.ensureDefaultProfile()
            preferences.setActiveProfileId(defaultProfile.id)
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
        }
        viewModelScope.launch {
            preferences.preferences.collectLatest { prefs ->
                _uiState.value = _uiState.value.copy(preferences = prefs)
            }
        }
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

    class Factory(
        private val dataRepository: PracticeDataRepository,
        private val preferences: BolBuddyPreferences,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            HomeViewModel(dataRepository, preferences) as T
    }
}
