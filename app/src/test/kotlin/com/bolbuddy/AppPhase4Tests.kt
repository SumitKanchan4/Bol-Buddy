package com.bolbuddy

import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.PracticeSessionEntity
import com.bolbuddy.core.data.StudyContentStore
import com.bolbuddy.core.data.StudyQuestionEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.TopicEntity
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.core.domain.StudyQuestionDraft
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizSummary
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeUiState
import com.bolbuddy.ui.home.SubjectsDrillLevel
import com.bolbuddy.ui.study.StudyReviewViewModel
import com.bolbuddy.ui.study.VoiceDictateStep
import com.bolbuddy.voice.VoicePackState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class AppPhase4Tests {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `voice dictation populates prompt and answer cards offline and enforces subject language rules`() = runTest {
        val store = Phase4FakeStudyStore()
        val asr = Phase4FakeAsrEngine()
        val voiceState = MutableStateFlow(readyEnVoice())

        val vm = StudyReviewViewModel(
            profileId = 1L,
            initialTopicId = null,
            initialSubjectId = 2L,
            initialRawText = "",
            initialLanguageTag = null,
            initialQuestionType = StudyQuestionType.QA,
            sourceType = "MANUAL",
            studyStore = store,
            activeClassLabel = "Class 3",
            asrEngine = asr,
            voicePackStateFlow = voiceState,
            openDictateInitially = true,
        )
        runCurrent()

        assertTrue(vm.uiState.value.dictationAvailable)
        assertEquals(VoiceDictateStep.READY, vm.uiState.value.dictationStep)
        // Class filter keeps Class 3 subjects only
        assertEquals(listOf("Science", "Maths"), vm.uiState.value.subjects.map { it.name })

        // Step 1: Dictate Question
        vm.startDictatingField(isPrompt = true)
        runCurrent()
        assertEquals(VoiceDictateStep.LISTENING_PROMPT, vm.uiState.value.dictationStep)
        assertEquals("en", asr.lastLanguageCode)
        asr.emit(AsrEvent.FinalText("Why do leaves look green?"))
        runCurrent()
        assertEquals("Why do leaves look green?", vm.uiState.value.dictationPromptDraft)
        assertEquals(VoiceDictateStep.READY, vm.uiState.value.dictationStep)

        // Step 2: Dictate Answer
        vm.startDictatingField(isPrompt = false)
        runCurrent()
        assertEquals(VoiceDictateStep.LISTENING_ANSWER, vm.uiState.value.dictationStep)
        asr.emit(AsrEvent.FinalText("Because of chlorophyll"))
        runCurrent()
        assertEquals("Because of chlorophyll", vm.uiState.value.dictationAnswerDraft)

        // Commit dictated card (replaces initial empty card)
        vm.commitDictatedCard(keepOpenForMore = false)
        runCurrent()
        assertEquals(VoiceDictateStep.CLOSED, vm.uiState.value.dictationStep)
        assertEquals(1, vm.uiState.value.cards.size)
        assertEquals("Why do leaves look green?", vm.uiState.value.cards.single().promptText)
        assertEquals("Because of chlorophyll", vm.uiState.value.cards.single().answerText)

        // Enforce fixed Hindi language even if EN passed when creating "Hindi"
        vm.createSubject("Hindi", "en")
        runCurrent()
        val hindi = vm.uiState.value.subjects.first { it.name == "Hindi" }
        assertEquals("hi", hindi.languageTag)

        // Dictating into Hindi without Hindi pack shows friendly error instead of crashing
        vm.startDictatingField(isPrompt = true)
        runCurrent()
        assertNotNull(vm.uiState.value.dictationError)
        assertTrue(vm.uiState.value.dictationError!!.contains("Hindi offline voice pack"))
    }

    @Test
    fun `home ui state computes sticker milestones, classes with books, next table, and period deltas cleanly`() {
        val now = System.currentTimeMillis()
        val oneDayMs = 86_400_000L
        val uiState = HomeUiState(
            profile = KidProfileEntity(
                id = 1L,
                name = "Aarav",
                streakCount = 4,
                totalStars = 28,
                avatarKey = "ASTRONAUT",
                activeClass = "Class 2",
                highestClass = "Class 3",
            ),
            allSubjects = listOf(
                SubjectEntity(id = 1L, profileId = 1L, name = "Maths", languageTag = "en", classLabel = "Class 2"),
                SubjectEntity(id = 2L, profileId = 1L, name = "English", languageTag = "en", classLabel = "Class 2"),
                SubjectEntity(id = 3L, profileId = 1L, name = "Maths", languageTag = "en", classLabel = "Class 3"),
            ),
            recentSessions = listOf(
                PracticeSessionEntity(
                    id = 1L,
                    profileId = 1L,
                    topicId = null,
                    mode = PracticeDataRepository.MODE_TABLES,
                    targetLabel = "Table of 7",
                    redCount = 0,
                    starsEarned = 3,
                    isCleanRun = true,
                    completedAtEpochMs = now - oneDayMs,
                    subjectId = 1L,
                    accuracyPercent = 100,
                    totalQuestions = 10,
                    correctCount = 10,
                ),
                PracticeSessionEntity(
                    id = 2L,
                    profileId = 1L,
                    topicId = null,
                    mode = PracticeDataRepository.MODE_RANDOM_TABLES,
                    targetLabel = "2–10",
                    redCount = 2,
                    starsEarned = 2,
                    isCleanRun = false,
                    completedAtEpochMs = now - 9 * oneDayMs,
                    subjectId = 1L,
                    accuracyPercent = 80,
                    totalQuestions = 10,
                    correctCount = 8,
                ),
            ),
            masteredTableNumbers = setOf(2, 3, 7),
            reportPeriod = ReportPeriod.THIRTY_DAYS,
        )

        assertEquals(2, uiState.activeClassSubjects.size)
        assertEquals(listOf("Class 2", "Class 3"), uiState.classesWithBooks)
        assertEquals("Class 2", uiState.booksClass)
        assertEquals("Class 3", uiState.copy(viewedClass = "Class 3").booksClass)
        assertEquals("Class 2", uiState.copy(viewedClass = "Class 3").activeClass)
        assertEquals(4, uiState.nextTable)
        assertNull(uiState.copy(masteredTableNumbers = (2..20).toSet()).nextTable)
        assertEquals(100, uiState.tablesBestAccuracyPercent)
        assertEquals(30, uiState.stickerProgress.nextTargetStars)
        assertTrue(uiState.stickerProgress.nextTitle.contains("Super Star Cup"))
        assertTrue(uiState.reportSnapshot.hasData)
    }

    @Test
    fun `a deleted book or chapter falls back to the shelf instead of an empty page`() {
        val open = HomeUiState(
            selectedTab = HomeTab.BOOKS,
            subjectsDrillLevel = SubjectsDrillLevel.CHAPTER_DETAIL,
            allSubjects = listOf(SubjectEntity(id = 1L, profileId = 1L, name = "English")),
            chapters = listOf(TopicEntity(id = 5L, subjectId = 1L, title = "The Banyan Tree")),
            selectedSubjectId = 1L,
            selectedChapterId = 5L,
        )
        assertTrue(open.isInsideBook)
        assertFalse(open.copy(chapters = emptyList()).isInsideBook)
        assertFalse(open.copy(selectedTab = HomeTab.HOME).isInsideBook)
        val subjectPage = open.copy(subjectsDrillLevel = SubjectsDrillLevel.SUBJECT_CHAPTERS, selectedChapterId = null)
        assertTrue(subjectPage.isInsideBook)
        assertFalse(subjectPage.copy(allSubjects = emptyList()).isInsideBook)
    }

    private fun readyEnVoice(): VoicePackState = VoicePackState(
        isLoading = false,
        englishPack = ModelPackInfo("en", "EN", "en", "3", "https://example.com", "abc", 10L, "CC-BY-4.0", "n"),
        englishStatus = ModelPackStatus.Ready(File("/tmp/en")),
        hindiStatus = ModelPackStatus.NotInstalled,
    )
}

private class Phase4FakeAsrEngine : AsrEngine {
    private val _events = MutableSharedFlow<AsrEvent>(extraBufferCapacity = 32)
    override val events: Flow<AsrEvent> = _events
    var lastLanguageCode: String? = null

    suspend fun emit(event: AsrEvent) = _events.emit(event)
    override suspend fun preloadModel(modelDirPath: String) = Unit
    override suspend fun startListening(config: AsrConfig) {
        lastLanguageCode = config.languageCode
        _events.emit(AsrEvent.Ready)
    }
    override suspend fun stopListening() {
        _events.emit(AsrEvent.Stopped)
    }
    override fun release() = Unit
}

private class Phase4FakeStudyStore : StudyContentStore {
    private val subjects = MutableStateFlow(
        listOf(
            SubjectEntity(1L, 1L, "English", "en", "Class 2"),
            SubjectEntity(2L, 1L, "Science", "en", "Class 3"),
            SubjectEntity(3L, 1L, "Maths", "en", "Class 3"),
        ),
    )
    private val topics = MutableStateFlow(
        listOf(TopicEntity(10L, 2L, "Ch. 1: Plants")),
    )
    private val questions = MutableStateFlow<List<StudyQuestionEntity>>(emptyList())
    private var nextId = 100L

    override fun observeStudyQuestions(profileId: Long): Flow<List<StudyQuestionEntity>> = questions
    override fun observeSubjects(profileId: Long): Flow<List<SubjectEntity>> = subjects
    override suspend fun getSubjectsForProfile(profileId: Long): List<SubjectEntity> = subjects.value

    override suspend fun ensureSubject(profileId: Long, name: String, languageTag: String): SubjectEntity {
        val existing = subjects.value.firstOrNull { it.name.equals(name, ignoreCase = true) && it.classLabel == "Class 3" }
        if (existing != null) return existing
        val created = SubjectEntity(nextId++, profileId, name, languageTag, "Class 3")
        subjects.value = subjects.value + created
        return created
    }

    override suspend fun updateSubjectLanguage(subjectId: Long, languageTag: String) {
        subjects.value = subjects.value.map { if (it.id == subjectId) it.copy(languageTag = languageTag) else it }
    }

    override suspend fun ensureChapter(subjectId: Long, chapterTitle: String): TopicEntity {
        val created = TopicEntity(nextId++, subjectId, chapterTitle)
        topics.value = topics.value + created
        return created
    }

    override suspend fun getTopicsForProfile(profileId: Long): List<TopicEntity> = topics.value
    override suspend fun getTopicById(topicId: Long): TopicEntity? = topics.value.firstOrNull { it.id == topicId }
    override suspend fun getStudyQuestionsForTopic(topicId: Long, questionType: StudyQuestionType?): List<StudyQuestionEntity> =
        questions.value.filter { it.topicId == topicId && (questionType == null || it.questionType == questionType.name) }

    override suspend fun saveStudyQuestions(
        profileId: Long,
        topicId: Long,
        drafts: List<StudyQuestionDraft>,
        defaultLanguageTag: String,
        sourceType: String,
        replaceExistingForType: StudyQuestionType?,
    ): Int {
        val inserted = drafts.map {
            StudyQuestionEntity(
                id = nextId++,
                profileId = profileId,
                topicId = topicId,
                questionType = it.type.name,
                promptText = it.promptText,
                answerText = it.answerText,
                languageTag = it.languageOverrideTag ?: defaultLanguageTag,
                sourceType = sourceType,
                updatedAtEpochMs = 1L,
            )
        }
        questions.value = questions.value + inserted
        return inserted.size
    }

    override suspend fun updateStudyQuestion(question: StudyQuestionEntity) = Unit
    override suspend fun deleteStudyQuestion(questionId: Long) = Unit
    override suspend fun deleteChapter(topicId: Long) = Unit
    override suspend fun saveStudySummary(profileId: Long, summary: StudyQuizSummary, topicId: Long?): Long = 1L
}
