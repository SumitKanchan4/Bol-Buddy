package com.bolbuddy.ui.home

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.R
import com.bolbuddy.core.data.BolBuddyPreferences
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.LessonSummary
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.PracticeSessionEntity
import com.bolbuddy.core.data.StudyQuestionEntity
import com.bolbuddy.core.data.SubjectBook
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
import com.bolbuddy.core.domain.TableSessionEngine
import com.bolbuddy.voice.VoicePackManager
import com.bolbuddy.voice.VoicePackState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Lessons on the Home pile. The next table makes it three books. */
private const val HOME_LESSON_LIMIT = 2

/**
 * The bottom bar. `Plan` takes the place of `Settings` once the timetable is built (ADR-017).
 */
enum class HomeTab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    HOME(R.string.tab_home, R.drawable.ic_home),
    BOOKS(R.string.tab_books, R.drawable.ic_book),
    REPORTS(R.string.tab_reports, R.drawable.ic_chart),
    SETTINGS(R.string.tab_settings, R.drawable.ic_settings),
}

/**
 * Drill-down level within the `Books` tab (`Books -> Subject Workbook -> Chapter Detail`).
 */
enum class SubjectsDrillLevel {
    SUBJECTS_GRID,
    SUBJECT_CHAPTERS,
    CHAPTER_DETAIL,
}

/**
 * Complete UI state driving `Home`, `Books`, `Reports`, `Settings`, and the profile switcher.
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
    /** The past class opened on the Books page, or `null` for this year's class. Home always shows this year. */
    val viewedClass: String? = null,
    /** Books of [booksClass]. */
    val books: List<SubjectBook> = emptyList(),
    /** Lessons for the Home pile, or `null` until they are read from the database. */
    val lessons: List<LessonSummary>? = null,
    val masteredTableNumbers: Set<Int> = emptySet(),
    val sessionToFix: PracticeSessionEntity? = null,
    val reportPeriod: ReportPeriod = ReportPeriod.SEVEN_DAYS,
    val parentUnlockedUntilTabChange: Boolean = false,
) {
    val activeClass: String
        get() = ClassCatalog.normalizeClassLabel(profile?.activeClass)

    val highestClass: String
        get() = ClassCatalog.normalizeClassLabel(profile?.highestClass ?: profile?.activeClass)

    val kidName: String
        get() = profile?.name.orEmpty()

    /** Class shown on the Books page. */
    val booksClass: String
        get() = viewedClass ?: activeClass

    /** Every class this child has books in, this year's first. */
    val classesWithBooks: List<String>
        get() = (allSubjects.map { ClassCatalog.normalizeClassLabel(it.classLabel) } + activeClass)
            .distinct()
            .sortedWith(compareByDescending<String> { it == activeClass }.thenByDescending(ClassCatalog::classOrderIndex))

    /** The smallest table not yet said without a mistake, or `null` when all are done. */
    val nextTable: Int?
        get() = (TableSessionEngine.MIN_TABLE..TableSessionEngine.MAX_TABLE).firstOrNull { it !in masteredTableNumbers }

    val activeClassSubjects: List<SubjectEntity>
        get() = allSubjects.filter { it.classLabel.equals(activeClass, ignoreCase = true) }

    val selectedSubject: SubjectEntity?
        get() = allSubjects.firstOrNull { it.id == selectedSubjectId }

    val selectedChapter: TopicEntity?
        get() = chapters.firstOrNull { it.id == selectedChapterId }

    /** A subject or chapter page is open. When it no longer exists, the shelf shows instead. */
    val isInsideBook: Boolean
        get() = selectedTab == HomeTab.BOOKS && when (subjectsDrillLevel) {
            SubjectsDrillLevel.SUBJECTS_GRID -> false
            SubjectsDrillLevel.SUBJECT_CHAPTERS -> selectedSubject != null
            SubjectsDrillLevel.CHAPTER_DETAIL -> selectedSubject != null && selectedChapter != null
        }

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

    val tablesBestAccuracyPercent: Int
        get() = recentSessions
            .filter {
                it.mode == PracticeDataRepository.MODE_TABLES ||
                    it.mode == PracticeDataRepository.MODE_RANDOM_TABLES
            }
            .maxOfOrNull { it.accuracyPercent } ?: 0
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
                            viewedClass = if (sameProfile) state.viewedClass else null,
                            books = if (sameProfile) state.books else emptyList(),
                            lessons = if (sameProfile) state.lessons else null,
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
                kidAndClass { it.activeClass }
                    .flatMapLatest { (pid, classLabel) ->
                        combine(
                            dataRepository.observeNextLessons(pid, classLabel, HOME_LESSON_LIMIT),
                            dataRepository.observeMasteredTables(pid),
                            dataRepository.observeSessionToFix(pid),
                            ::Triple,
                        )
                    }.collectLatest { (lessons, mastered, toFix) ->
                        _uiState.update {
                            it.copy(lessons = lessons, masteredTableNumbers = mastered, sessionToFix = toFix)
                        }
                    }
            }

            launch {
                kidAndClass { it.booksClass }
                    .flatMapLatest { (pid, classLabel) -> dataRepository.observeBooks(pid, classLabel) }
                    .collectLatest { books -> _uiState.update { it.copy(books = books) } }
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

    /** Child and class always change together, so one child's work can never show under another's name. */
    private fun kidAndClass(pickClass: (HomeUiState) -> String): Flow<Pair<Long, String>> =
        _uiState.mapNotNull { state -> state.profile?.let { it.id to pickClass(state) } }.distinctUntilChanged()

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
                selectedTab = HomeTab.BOOKS,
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
                selectedTab = HomeTab.BOOKS,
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

    /** Opens the books of [classLabel]. This only looks: the child stays in this year's class. */
    fun viewClass(classLabel: String) {
        _uiState.update { it.copy(viewedClass = classLabel.takeIf { label -> label != it.activeClass }) }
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
                    viewedClass = null,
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
                    viewedClass = null,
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
                    viewedClass = null,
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

    fun setCloudBackupEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setCloudBackupEnabled(enabled) }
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
