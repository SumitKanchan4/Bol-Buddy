package com.bolbuddy.ui.home

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.R
import com.bolbuddy.core.data.BolBuddyPreferences
import com.bolbuddy.core.data.BookEntity
import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.ChapterSummary
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.LessonSummary
import com.bolbuddy.core.data.ComingExam
import com.bolbuddy.core.data.ExamEntity
import com.bolbuddy.core.data.ExamSlot
import com.bolbuddy.core.data.PlannedExam
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.PoemWithScore
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.PracticeSessionEntity
import com.bolbuddy.core.data.QuestionGroup
import com.bolbuddy.core.data.StudyPlan
import com.bolbuddy.core.data.SubjectBook
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.UserPreferences
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.PageLook
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.core.domain.StudyReport
import com.bolbuddy.core.domain.TableSessionEngine
import com.bolbuddy.ui.reports.ReportPage
import com.bolbuddy.ui.reports.ReportsState
import com.bolbuddy.voice.VoicePackManager
import com.bolbuddy.voice.VoicePackState
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Lessons on the Home pile. The next table makes it three books. */
private const val HOME_LESSON_LIMIT = 2

/** Chapters under "Weakest first" on the Home page of the senior classes. */
private const val WEAKEST_LIMIT = 3

/** The bottom bar. */
enum class HomeTab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    HOME(R.string.tab_home, R.drawable.ic_home),
    BOOKS(R.string.tab_books, R.drawable.ic_book),
    PLAN(R.string.tab_plan, R.drawable.ic_plan),
    REPORTS(R.string.tab_reports, R.drawable.ic_chart),
}

/**
 * The page open inside the `Books` tab: the shelf, the tables slate, one book, or one chapter.
 */
enum class SubjectsDrillLevel {
    SUBJECTS_GRID,
    TABLES,
    SUBJECT_CHAPTERS,
    CHAPTER_DETAIL,
}

/**
 * Complete UI state driving `Home`, `Books`, `Plan`, `Reports`, and the pages about the children.
 */
data class HomeUiState(
    val selectedTab: HomeTab = HomeTab.HOME,
    val profiles: List<KidProfileEntity> = emptyList(),
    val profile: KidProfileEntity? = null,
    val preferences: UserPreferences = UserPreferences(),
    val allSubjects: List<SubjectEntity> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val voicePackState: VoicePackState = VoicePackState(),
    val subjectsDrillLevel: SubjectsDrillLevel = SubjectsDrillLevel.SUBJECTS_GRID,
    val selectedSubjectId: Long? = null,
    val selectedChapterId: Long? = null,
    /** The past class opened on the Books page, or `null` for this year's class. Home always shows this year. */
    val viewedClass: String? = null,
    /** Books of [booksClass]. */
    val books: List<SubjectBook> = emptyList(),
    /** Chapters of the open subject, or `null` until they are read from the database. */
    val subjectChapters: List<ChapterSummary>? = null,
    val subjectBooks: List<BookEntity> = emptyList(),
    /** The book picked in a subject with several, or `null` for the first one. */
    val selectedBookId: Long? = null,
    /** What the open chapter holds, or `null` until it is read from the database. */
    val openChapterQuestions: List<QuestionGroup>? = null,
    val openChapterPoems: List<PoemWithScore>? = null,
    /** Lessons for the Home pile, or `null` until they are read from the database. */
    val lessons: List<LessonSummary>? = null,
    val today: LocalDate = LocalDate.now(),
    /** The timetable of this year's class, or `null` until it is read from the database. */
    val plan: StudyPlan? = null,
    /** For the senior Home: the chapters that need the most work. */
    val weakestChapters: List<ChapterSummary> = emptyList(),
    /** For the KG Home: the poems to say, and the picture rounds and poems finished today. */
    val poems: List<PoemItemEntity> = emptyList(),
    val littleStars: Int = 0,
    val masteredTableNumbers: Set<Int> = emptySet(),
    val sessionToFix: PracticeSessionEntity? = null,
    val reports: ReportsState = ReportsState(),
    val parentUnlockedUntilTabChange: Boolean = false,
) {
    val activeClass: String
        get() = ClassCatalog.normalizeClassLabel(profile?.activeClass)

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

    val selectedChapter: Chapter?
        get() = chapters.firstOrNull { it.id == selectedChapterId }

    /** The books of the open subject. Empty when it is not divided into books, as most subjects. */
    val shelf: List<BookEntity>
        get() = if (subjectBooks.any { it.title.isNotEmpty() }) subjectBooks else emptyList()

    val openBook: BookEntity?
        get() = shelf.firstOrNull { it.id == selectedBookId } ?: shelf.firstOrNull()

    val openBookChapters: List<ChapterSummary>?
        get() = openBook?.let { book -> subjectChapters?.filter { it.bookId == book.id } } ?: subjectChapters

    val nextExam: ComingExam?
        get() = plan?.nextExam(today)

    fun nextExamOf(subjectId: Long): PlannedExam? = plan?.exams?.firstOrNull { it.subjectId == subjectId && it.day >= today }

    val look: PageLook
        get() = ClassCatalog.lookOf(activeClass)

    /** The tables, a book or a chapter is open. When it no longer exists, the shelf shows instead. */
    val isInsideBook: Boolean
        get() = selectedTab == HomeTab.BOOKS && when (subjectsDrillLevel) {
            SubjectsDrillLevel.SUBJECTS_GRID -> false
            SubjectsDrillLevel.TABLES -> true
            SubjectsDrillLevel.SUBJECT_CHAPTERS -> selectedSubject != null
            SubjectsDrillLevel.CHAPTER_DETAIL -> selectedSubject != null && selectedChapter != null
        }

    /** The open page of Reports, or `null` while another tab is open. The overview replaces a page whose book is gone. */
    val openReport: ReportPage?
        get() {
            if (selectedTab != HomeTab.REPORTS) return null
            val page = reports.page
            val isThere = when (page) {
                is ReportPage.Book -> page.subjectId == null || allSubjects.any { it.id == page.subjectId }
                is ReportPage.Chapter -> chapters.any { it.id == page.topicId }
                else -> true
            }
            return if (isThere) page else ReportPage.Overview
        }

    /** The page that [openReport] was opened from. */
    val reportAbove: ReportPage
        get() = when (val page = openReport) {
            is ReportPage.Chapter -> ReportPage.Book(chapters.first { it.id == page.topicId }.subjectId)
            is ReportPage.Table -> ReportPage.Book(subjectId = null)
            else -> ReportPage.Overview
        }
}

/**
 * Coordinates the children and their classes, universal Tables navigation,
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
            dataRepository.ensureDefaultProfile()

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
                    _uiState.update { state ->
                        // Compared with the child on the page: saving the choice below runs this block a second time.
                        val sameProfile = state.profile != null && state.profile.id == resolved?.id
                        state.copy(
                            profiles = profiles,
                            profile = resolved,
                            subjectsDrillLevel = if (sameProfile) state.subjectsDrillLevel else SubjectsDrillLevel.SUBJECTS_GRID,
                            selectedSubjectId = if (sameProfile) state.selectedSubjectId else null,
                            selectedChapterId = if (sameProfile) state.selectedChapterId else null,
                            viewedClass = if (sameProfile) state.viewedClass else null,
                            books = if (sameProfile) state.books else emptyList(),
                            lessons = if (sameProfile) state.lessons else null,
                            plan = if (sameProfile) state.plan else null,
                            reports = if (sameProfile) state.reports else ReportsState(period = state.reports.period),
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
                combine(kidAndClass { it.activeClass }, _uiState.map { it.today }.distinctUntilChanged(), ::Pair)
                    .flatMapLatest { (kidAndClass, today) ->
                        val (pid, classLabel) = kidAndClass
                        dataRepository.observePlan(pid, classLabel, weekStart = today.with(DayOfWeek.MONDAY))
                    }.collectLatest { plan -> _uiState.update { it.copy(plan = plan) } }
            }

            launch {
                whileOpen({ state -> state.profile?.takeIf { state.look == PageLook.LITTLE }?.let { it.id to state.today } }) { (pid, today) ->
                    combine(dataRepository.observePoems(pid), dataRepository.observeLittleStars(pid, today), ::Pair)
                }.collectLatest { read -> _uiState.update { it.copy(poems = read?.first.orEmpty(), littleStars = read?.second ?: 0) } }
            }

            launch {
                whileOpen({ state -> state.profile?.takeIf { state.look == PageLook.SENIOR }?.let { it.id to state.activeClass } }) { (pid, classLabel) ->
                    dataRepository.observeWeakestChapters(pid, classLabel, WEAKEST_LIMIT)
                }.collectLatest { chapters -> _uiState.update { it.copy(weakestChapters = chapters.orEmpty()) } }
            }

            launch {
                kidAndClass { it.booksClass }
                    .flatMapLatest { (pid, classLabel) -> dataRepository.observeBooks(pid, classLabel) }
                    .collectLatest { books -> _uiState.update { it.copy(books = books) } }
            }

            launch {
                activeProfileIdFlow.filterNotNull().flatMapLatest { pid ->
                    dataRepository.observeSubjects(pid)
                }.collectLatest { subjects -> _uiState.update { it.copy(allSubjects = subjects) } }
            }

            launch {
                activeProfileIdFlow.filterNotNull().flatMapLatest { pid ->
                    dataRepository.observeChaptersOfKid(pid)
                }.collectLatest { topics -> _uiState.update { it.copy(chapters = topics) } }
            }

            launch {
                whileOpen({ it.selectedSubjectId }) { id -> combine(dataRepository.observeChapters(id), dataRepository.observeBooksOf(id), ::Pair) }
                    .collectLatest { opened -> _uiState.update { it.copy(subjectChapters = opened?.first, subjectBooks = opened?.second.orEmpty()) } }
            }

            launch {
                whileOpen({ it.selectedChapterId }) { topicId ->
                    combine(dataRepository.observeQuestionGroups(topicId), dataRepository.observePoemsInChapter(topicId), ::Pair)
                }.collectLatest { content ->
                    _uiState.update { it.copy(openChapterQuestions = content?.first, openChapterPoems = content?.second) }
                }
            }

            launch {
                whileOpen({ state -> state.profile?.takeIf { state.openReport != null }?.let { it.id to state.activeClass } }) { (pid, classLabel) ->
                    combine(
                        dataRepository.observePracticeDays(pid, classLabel),
                        dataRepository.observeWeakSpot(pid, classLabel),
                        _uiState.map { it.reports.period to it.today }.distinctUntilChanged(),
                    ) { practice, weakSpot, (period, today) -> StudyReport.of(practice, period, today) to weakSpot }
                        .flowOn(Dispatchers.Default)
                }.collectLatest { opened -> updateReports { it.copy(report = opened?.first, weakSpot = opened?.second) } }
            }

            launch {
                whileOpen({ state -> state.profile?.takeIf { state.openReport != null }?.let { it.id to state.activeClass } }) { (pid, classLabel) ->
                    _uiState.map { it.reports.period.firstDay(it.today) }.distinctUntilChanged()
                        .flatMapLatest { from -> dataRepository.observePastLessons(pid, classLabel, from) }
                        .flowOn(Dispatchers.Default)
                }.collectLatest { lessons -> updateReports { it.copy(pastLessons = lessons) } }
            }

            launch {
                whileOpen({ state ->
                    (state.openReport as? ReportPage.Book)?.let { Triple(state.profile?.id ?: return@let null, it, state.reports.period.firstDay(state.today)) }
                }) { (pid, page, from) -> dataRepository.observeBookReport(pid, page.subjectId, from) }
                    .collectLatest { book -> updateReports { it.copy(book = book) } }
            }

            launch {
                whileOpen({ state -> state.profile?.let { kid -> state.openReport?.let { kid.id to it } } }) { (pid, page) ->
                    when (page) {
                        is ReportPage.Chapter -> dataRepository.observeChapterReport(pid, page.topicId)
                        is ReportPage.Table -> dataRepository.observeTableReport(pid, page.number).map { listOf(it) }
                        else -> emptyFlow()
                    }
                }.collectLatest { items -> updateReports { it.copy(items = items) } }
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

    /** Reads something only while its page is open. `null` first, so an old page never shows under a new title. */
    private fun <K : Any, T> whileOpen(pickId: (HomeUiState) -> K?, read: (K) -> Flow<T>): Flow<T?> =
        _uiState.map(pickId).distinctUntilChanged().flatMapLatest { id ->
            flow {
                emit(null)
                if (id != null) emitAll(read(id))
            }
        }

    private fun updateReports(change: (ReportsState) -> ReportsState) = _uiState.update { it.copy(reports = change(it.reports)) }

    fun selectTab(tab: HomeTab) {
        _uiState.update { it.copy(selectedTab = tab, parentUnlockedUntilTabChange = false) }
    }

    fun markParentUnlockedForSession() {
        _uiState.update { it.copy(parentUnlockedUntilTabChange = true) }
    }

    fun openTables() {
        _uiState.update { it.copy(selectedTab = HomeTab.BOOKS, subjectsDrillLevel = SubjectsDrillLevel.TABLES) }
    }

    fun openSubject(subjectId: Long) {
        _uiState.update {
            it.copy(
                selectedTab = HomeTab.BOOKS,
                subjectsDrillLevel = SubjectsDrillLevel.SUBJECT_CHAPTERS,
                selectedSubjectId = subjectId,
                selectedBookId = null,
                selectedChapterId = null,
            )
        }
    }

    fun openBook(bookId: Long) = _uiState.update { it.copy(selectedBookId = bookId) }

    /** [firstTitle] names the book that holds the chapters saved until now, when it has no name yet. */
    fun addBook(subjectId: Long, title: String, firstTitle: String?) {
        viewModelScope.launch { openBook(dataRepository.addBook(subjectId, title, firstTitle)) }
    }

    fun renameBook(bookId: Long, title: String) {
        viewModelScope.launch { dataRepository.renameBook(bookId, title) }
    }

    fun deleteBook(bookId: Long) {
        viewModelScope.launch { dataRepository.deleteBook(bookId) }
    }

    fun openChapter(topicId: Long) {
        val topic = _uiState.value.chapters.firstOrNull { it.id == topicId }
        _uiState.update {
            it.copy(
                selectedTab = HomeTab.BOOKS,
                subjectsDrillLevel = SubjectsDrillLevel.CHAPTER_DETAIL,
                selectedSubjectId = topic?.subjectId ?: it.selectedSubjectId,
                selectedBookId = topic?.bookId,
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

    /** The app can stay open over midnight, so this runs each time it comes to the front. */
    fun refreshToday(today: LocalDate = LocalDate.now()) {
        _uiState.update { it.copy(today = today) }
    }

    fun addToPlan(target: PlanTarget, weekdays: Set<Int>, minuteOfDay: Int, minutes: Int) {
        val profileId = _uiState.value.profile?.id ?: return
        viewModelScope.launch { dataRepository.addToPlan(profileId, target, weekdays, minuteOfDay, minutes) }
    }

    fun addToPlanOnce(target: PlanTarget, day: LocalDate, minuteOfDay: Int, minutes: Int) {
        val profileId = _uiState.value.profile?.id ?: return
        viewModelScope.launch { dataRepository.addToPlanOnce(profileId, target, day, minuteOfDay, minutes) }
    }

    fun removeFromPlan(lessonId: Long) {
        viewModelScope.launch { dataRepository.removeFromPlan(lessonId) }
    }

    fun saveExam(exam: ExamEntity, topicIds: Set<Long>) {
        viewModelScope.launch { dataRepository.saveExam(exam, topicIds) }
    }

    fun addExamRounds(names: List<String>) {
        val state = _uiState.value
        val profileId = state.profile?.id ?: return
        viewModelScope.launch { dataRepository.addExamRounds(profileId, state.activeClass, names) }
    }

    fun renameExamRound(roundId: Long, name: String) {
        viewModelScope.launch { dataRepository.renameExamRound(roundId, name) }
    }

    fun removeExamRound(roundId: Long) {
        viewModelScope.launch { dataRepository.removeExamRound(roundId) }
    }

    fun setExamDay(roundId: Long, slot: ExamSlot, day: LocalDate) {
        viewModelScope.launch { dataRepository.setExamDay(roundId, slot, day) }
    }

    fun removeExam(examId: Long) {
        viewModelScope.launch { dataRepository.removeExam(examId) }
    }

    fun setReportPeriod(period: ReportPeriod) = updateReports { it.copy(period = period) }

    fun openReport(page: ReportPage) = updateReports { it.copy(page = page) }

    fun selectProfile(profileId: Long) {
        viewModelScope.launch { preferences.setActiveProfileId(profileId) }
    }

    fun addKid(name: String, classLabel: String) {
        viewModelScope.launch { dataRepository.createProfile(name, classLabel) }
    }

    fun updateKid(kidId: Long, name: String, classLabel: String) {
        viewModelScope.launch {
            dataRepository.updateProfile(kidId, name, classLabel)
            if (kidId == _uiState.value.profile?.id) backToSubjectsGrid() // the open book may be of the old class
        }
    }

    fun removeKid(kidId: Long) {
        viewModelScope.launch { dataRepository.deleteProfile(kidId) }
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
            uiState.first { state -> state.allSubjects.any { it.id == created.id } } // so that its page can open
            _uiState.update {
                it.copy(
                    selectedSubjectId = created.id,
                    selectedBookId = null,
                    subjectsDrillLevel = SubjectsDrillLevel.SUBJECT_CHAPTERS,
                    viewedClass = null,
                )
            }
        }
    }

    fun createChapter(subjectId: Long, chapterTitle: String) {
        val clean = chapterTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val topic = dataRepository.ensureChapter(subjectId, clean, _uiState.value.openBook?.id)
            uiState.first { state -> state.chapters.any { it.id == topic.id } } // so that its page can open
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
            if (_uiState.value.selectedChapterId == topicId) {
                backToSubjectChapters()
            }
        }
    }

    fun renameChapter(topicId: Long, title: String) {
        viewModelScope.launch { dataRepository.renameChapter(topicId, title) }
    }

    fun renameSubject(subjectId: Long, name: String) {
        viewModelScope.launch { dataRepository.renameSubject(subjectId, name) }
    }

    fun deleteSubject(subjectId: Long) {
        backToSubjectsGrid()
        viewModelScope.launch { dataRepository.deleteSubject(subjectId) }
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

    fun downloadMithuVoice() {
        voicePackManager?.downloadMithuVoice()
    }

    fun cancelMithuDownload() {
        voicePackManager?.cancelMithuDownload()
    }

    fun refreshVoicePacks() {
        voicePackManager?.refreshPacks(preferRemote = false)
    }

    fun changePreferences(change: (UserPreferences) -> UserPreferences) {
        viewModelScope.launch { preferences.update(change) }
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
