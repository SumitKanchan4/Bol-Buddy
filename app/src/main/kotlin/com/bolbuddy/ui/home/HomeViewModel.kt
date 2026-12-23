package com.bolbuddy.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.BolBuddyPreferences
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.PracticeSessionEntity
import com.bolbuddy.core.data.StudyQuestionEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.TopicEntity
import com.bolbuddy.core.data.UserPreferences
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.ProgressReportEngine
import com.bolbuddy.core.domain.ProgressReportSnapshot
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.core.domain.ReportSessionRecord
import com.bolbuddy.core.domain.ReportSubjectCatalogEntry
import com.bolbuddy.core.domain.StickerProgress
import com.bolbuddy.core.domain.StickerProgressCalculator
import com.bolbuddy.voice.VoicePackManager
import com.bolbuddy.voice.VoicePackState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Primary 4-tab navigation across the redesigned BolBuddy home experience.
 */
enum class HomeTab(val label: String) {
    HOME("Home"),
    SUBJECTS("Subjects"),
    REPORTS("Reports"),
    SETTINGS("Settings"),
}

/**
 * Drill-down level within the `Subjects` tab (`Subjects -> Subject Workbook -> Chapter Detail`).
 */
enum class SubjectsDrillLevel {
    SUBJECTS_GRID,
    SUBJECT_CHAPTERS,
    CHAPTER_DETAIL,
}

/**
 * Complete UI state driving `Home`, `Subjects`, `Reports`, `Settings`, and the top profile switcher.
 */
data class HomeUiState(
    val selectedTab: HomeTab = HomeTab.HOME,
    val profiles: List<KidProfileEntity> = emptyList(),
    val profile: KidProfileEntity? = null,
    val preferences: UserPreferences = UserPreferences(),
    val recentSessions: List<PracticeSessionEntity> = emptyList(),
    val poems: List<PoemItemEntity> = emptyList(),
    val allSubjects: List<SubjectEntity> = emptyList(),
    val chapters: List<TopicEntity> = emptyList(),
    val studyQuestions: List<StudyQuestionEntity> = emptyList(),
    val topicTitlesById: Map<Long, String> = emptyMap(),
    val voicePackState: VoicePackState = VoicePackState(),
    val subjectsDrillLevel: SubjectsDrillLevel = SubjectsDrillLevel.SUBJECTS_GRID,
    val selectedSubjectId: Long? = null,
    val selectedChapterId: Long? = null,
    val showArchivedClasses: Boolean = false,
    val reportPeriod: ReportPeriod = ReportPeriod.SEVEN_DAYS,
    val parentUnlockedUntilTabChange: Boolean = false,
) {
    val activeClass: String
        get() = ClassCatalog.normalizeClassLabel(profile?.activeClass)

    val highestClass: String
        get() = ClassCatalog.normalizeClassLabel(profile?.highestClass ?: profile?.activeClass)

    val isViewingOlderClass: Boolean
        get() = ClassCatalog.classOrderIndex(activeClass) < ClassCatalog.classOrderIndex(highestClass)

    val activeClassSubjects: List<SubjectEntity>
        get() = allSubjects.filter { it.classLabel.equals(activeClass, ignoreCase = true) }

    val archivedClassLabels: List<String>
        get() = allSubjects
            .map { ClassCatalog.normalizeClassLabel(it.classLabel) }
            .distinct()
            .filterNot { it.equals(activeClass, ignoreCase = true) }
            .sortedBy { ClassCatalog.classOrderIndex(it) }

    val archivedClassSubjects: List<SubjectEntity>
        get() = allSubjects.filterNot { it.classLabel.equals(activeClass, ignoreCase = true) }

    val selectedSubject: SubjectEntity?
        get() = allSubjects.firstOrNull { it.id == selectedSubjectId }

    val selectedChapter: TopicEntity?
        get() = chapters.firstOrNull { it.id == selectedChapterId }

    val stickerProgress: StickerProgress
        get() = StickerProgressCalculator.compute(
            totalStars = profile?.totalStars ?: 0,
            streakCount = profile?.streakCount ?: 0,
        )

    val reportSnapshot: ProgressReportSnapshot
        get() {
            val subjectById = allSubjects.associateBy { it.id }
            val topicById = chapters.associateBy { it.id }
            val catalog = activeClassSubjects.map {
                ReportSubjectCatalogEntry(id = it.id, name = it.name, classLabel = it.classLabel)
            }
            val records = recentSessions.map { s ->
                val topic = s.topicId?.let { topicById[it] }
                val subj = s.subjectId?.let { subjectById[it] } ?: topic?.subjectId?.let { subjectById[it] }
                ReportSessionRecord(
                    id = s.id,
                    subjectId = subj?.id ?: s.subjectId,
                    subjectName = subj?.name,
                    topicId = s.topicId,
                    topicTitle = topic?.title,
                    mode = s.mode,
                    targetLabel = s.targetLabel,
                    accuracyPercent = s.accuracyPercent,
                    totalQuestions = s.totalQuestions,
                    correctCount = s.correctCount,
                    starsEarned = s.starsEarned,
                    completedAtEpochMs = s.completedAtEpochMs,
                )
            }
            return ProgressReportEngine.buildReport(
                sessions = records,
                activeClassSubjects = catalog,
                period = reportPeriod,
            )
        }

    val masteredTableNumbers: Set<Int>
        get() = recentSessions
            .filter { it.mode == PracticeDataRepository.MODE_TABLES && it.accuracyPercent >= 90 && it.redCount == 0 }
            .mapNotNull { it.targetLabel.removePrefix("Table of ").trim().toIntOrNull() }
            .toSet()

    val tablesBestAccuracyPercent: Int
        get() = recentSessions
            .filter {
                it.mode == PracticeDataRepository.MODE_TABLES ||
                    it.mode == PracticeDataRepository.MODE_RANDOM_TABLES
            }
            .maxOfOrNull { it.accuracyPercent } ?: 0

    val latestMistakeSession: PracticeSessionEntity?
        get() = recentSessions.firstOrNull { it.redCount > 0 }

    val continueLessonChapter: TopicEntity?
        get() {
            val activeSubjIds = activeClassSubjects.map { it.id }.toSet()
            return chapters.firstOrNull { ch ->
                ch.subjectId in activeSubjIds &&
                    (studyQuestions.any { it.topicId == ch.id } || poems.any { it.topicId == ch.id })
            }
        }
}

/**
 * Coordinates multi-kid profiles, class promotion/archiving, universal Tables navigation,
 * Subjects/Chapters syllabus, time-trend Reports, and parent settings.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val dataRepository: PracticeDataRepository,
    private val preferences: BolBuddyPreferences,
    private val voicePackManager: VoicePackManager? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val activeProfileIdFlow = MutableStateFlow<Long?>(null)

    init {
        viewModelScope.launch {
            val defaultProfile = dataRepository.ensureDefaultProfile()
            dataRepository.ensureDefaultPoemTopics(defaultProfile.id)

            launch {
                preferences.preferences.collectLatest { prefs ->
                    _uiState.update { it.copy(preferences = prefs) }
                }
            }

            launch {
                combine(
                    dataRepository.observeProfiles(),
                    preferences.preferences.map { it.activeProfileId }.distinctUntilChanged(),
                ) { profiles, storedId ->
                    val resolved = profiles.firstOrNull { it.id == storedId }
                        ?: profiles.firstOrNull { it.isDefault }
                        ?: profiles.firstOrNull()
                    profiles to resolved
                }.collectLatest { (profiles, resolved) ->
                    val prevId = activeProfileIdFlow.value
                    _uiState.update { state ->
                        val sameProfile = prevId != null && prevId == resolved?.id
                        state.copy(
                            profiles = profiles,
                            profile = resolved,
                            subjectsDrillLevel = if (sameProfile) state.subjectsDrillLevel else SubjectsDrillLevel.SUBJECTS_GRID,
                            selectedSubjectId = if (sameProfile) state.selectedSubjectId else null,
                            selectedChapterId = if (sameProfile) state.selectedChapterId else null,
                            showArchivedClasses = if (sameProfile) state.showArchivedClasses else false,
                        )
                    }
                    if (resolved != null) {
                        if (_uiState.value.preferences.activeProfileId != resolved.id) {
                            preferences.setActiveProfileId(resolved.id)
                        }
                        if (activeProfileIdFlow.value != resolved.id) {
                            activeProfileIdFlow.value = resolved.id
                        }
                    }
                }
            }

            launch {
                activeProfileIdFlow.filterNotNull().flatMapLatest { pid ->
                    dataRepository.observeRecentSessions(pid)
                }.collectLatest { sessions ->
                    _uiState.update { it.copy(recentSessions = sessions) }
                }
            }

            launch {
                activeProfileIdFlow.filterNotNull().flatMapLatest { pid ->
                    dataRepository.observeSubjects(pid)
                }.collectLatest { subjects ->
                    val pid = activeProfileIdFlow.value ?: return@collectLatest
                    refreshTopics(pid)
                    _uiState.update { it.copy(allSubjects = subjects) }
                }
            }

            launch {
                activeProfileIdFlow.filterNotNull().flatMapLatest { pid ->
                    dataRepository.observePoems(pid)
                }.collectLatest { poems ->
                    val pid = activeProfileIdFlow.value ?: return@collectLatest
                    refreshTopics(pid)
                    _uiState.update { it.copy(poems = poems) }
                }
            }

            launch {
                activeProfileIdFlow.filterNotNull().flatMapLatest { pid ->
                    dataRepository.observeStudyQuestions(pid)
                }.collectLatest { questions ->
                    val pid = activeProfileIdFlow.value ?: return@collectLatest
                    refreshTopics(pid)
                    _uiState.update { it.copy(studyQuestions = questions) }
                }
            }
        }

        voicePackManager?.let { manager ->
            viewModelScope.launch {
                manager.state.collectLatest { packState ->
                    _uiState.update { it.copy(voicePackState = packState) }
                }
            }
        }
    }

    private suspend fun refreshTopics(profileId: Long) {
        val topics = dataRepository.getTopicsForProfile(profileId)
        _uiState.update {
            it.copy(
                chapters = topics,
                topicTitlesById = topics.associate { t -> t.id to t.title },
            )
        }
    }

    fun selectTab(tab: HomeTab) {
        _uiState.update {
            it.copy(
                selectedTab = tab,
                parentUnlockedUntilTabChange = if (tab == HomeTab.SETTINGS) it.parentUnlockedUntilTabChange else false,
            )
        }
    }

    fun markParentUnlockedForSession() {
        _uiState.update { it.copy(parentUnlockedUntilTabChange = true) }
    }

    fun openSubject(subjectId: Long) {
        _uiState.update {
            it.copy(
                selectedTab = HomeTab.SUBJECTS,
                subjectsDrillLevel = SubjectsDrillLevel.SUBJECT_CHAPTERS,
                selectedSubjectId = subjectId,
                selectedChapterId = null,
            )
        }
    }

    fun openChapter(topicId: Long) {
        val topic = _uiState.value.chapters.firstOrNull { it.id == topicId }
        _uiState.update {
            it.copy(
                selectedTab = HomeTab.SUBJECTS,
                subjectsDrillLevel = SubjectsDrillLevel.CHAPTER_DETAIL,
                selectedSubjectId = topic?.subjectId ?: it.selectedSubjectId,
                selectedChapterId = topicId,
            )
        }
    }

    fun backToSubjectsGrid() {
        _uiState.update {
            it.copy(
                subjectsDrillLevel = SubjectsDrillLevel.SUBJECTS_GRID,
                selectedSubjectId = null,
                selectedChapterId = null,
            )
        }
    }

    fun backToSubjectChapters() {
        _uiState.update {
            it.copy(
                subjectsDrillLevel = SubjectsDrillLevel.SUBJECT_CHAPTERS,
                selectedChapterId = null,
            )
        }
    }

    fun toggleArchivedClasses() {
        _uiState.update { it.copy(showArchivedClasses = !it.showArchivedClasses) }
    }

    fun setReportPeriod(period: ReportPeriod) {
        _uiState.update { it.copy(reportPeriod = period) }
    }

    fun selectProfile(profileId: Long) {
        viewModelScope.launch {
            preferences.setActiveProfileId(profileId)
            dataRepository.ensureDefaultPoemTopics(profileId)
        }
    }

    fun createProfile(name: String, avatarKey: String, ageYears: Int?, initialClass: String) {
        viewModelScope.launch {
            val created = dataRepository.createProfile(
                name = name,
                avatarKey = avatarKey,
                ageYears = ageYears,
                initialClass = initialClass,
            )
            preferences.setActiveProfileId(created.id)
        }
    }

    fun updateProfileDetails(name: String, avatarKey: String, ageYears: Int?) {
        val profileId = _uiState.value.profile?.id ?: return
        viewModelScope.launch {
            dataRepository.updateProfileDetails(profileId, name, avatarKey, ageYears)
        }
    }

    fun renameKidProfile(newName: String) {
        val profileId = _uiState.value.profile?.id ?: return
        viewModelScope.launch {
            dataRepository.renameProfile(profileId, newName)
        }
    }

    fun switchActiveClass(targetClass: String) {
        val profileId = _uiState.value.profile?.id ?: return
        viewModelScope.launch {
            dataRepository.switchActiveClass(profileId, targetClass)
            _uiState.update {
                it.copy(
                    subjectsDrillLevel = SubjectsDrillLevel.SUBJECTS_GRID,
                    selectedSubjectId = null,
                    selectedChapterId = null,
                    showArchivedClasses = false,
                )
            }
        }
    }

    fun promoteProfileClass(targetClass: String, deletePreviousClassAssets: Boolean) {
        val profileId = _uiState.value.profile?.id ?: return
        viewModelScope.launch {
            dataRepository.promoteProfileClass(
                profileId = profileId,
                targetClass = targetClass,
                deletePreviousClassAssets = deletePreviousClassAssets,
            )
            refreshTopics(profileId)
            _uiState.update {
                it.copy(
                    subjectsDrillLevel = SubjectsDrillLevel.SUBJECTS_GRID,
                    selectedSubjectId = null,
                    selectedChapterId = null,
                    showArchivedClasses = false,
                )
            }
        }
    }

    fun createSubject(name: String, languageTag: String) {
        val profileId = _uiState.value.profile?.id ?: return
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val resolvedLang = ClassCatalog.defaultLanguageForSubject(clean, languageTag)
            val created = dataRepository.ensureSubjectForClass(
                profileId = profileId,
                classLabel = _uiState.value.activeClass,
                name = clean,
                languageTag = resolvedLang,
            )
            refreshTopics(profileId)
            _uiState.update {
                it.copy(
                    selectedSubjectId = created.id,
                    subjectsDrillLevel = SubjectsDrillLevel.SUBJECT_CHAPTERS,
                    showArchivedClasses = false,
                )
            }
        }
    }

    fun createChapter(subjectId: Long, chapterTitle: String) {
        val profileId = _uiState.value.profile?.id ?: return
        val clean = chapterTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val topic = dataRepository.ensureChapter(subjectId, clean)
            refreshTopics(profileId)
            _uiState.update {
                it.copy(
                    subjectsDrillLevel = SubjectsDrillLevel.CHAPTER_DETAIL,
                    selectedSubjectId = subjectId,
                    selectedChapterId = topic.id,
                )
            }
        }
    }

    fun deleteStudyChapter(topicId: Long) {
        viewModelScope.launch {
            dataRepository.deleteChapter(topicId)
            _uiState.value.profile?.id?.let { refreshTopics(it) }
            if (_uiState.value.selectedChapterId == topicId) {
                backToSubjectChapters()
            }
        }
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

    fun setParentLockEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setParentLockEnabled(enabled) }
    }

    fun setAutoReadMistakesOnFinish(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoReadMistakesOnFinish(enabled) }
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
