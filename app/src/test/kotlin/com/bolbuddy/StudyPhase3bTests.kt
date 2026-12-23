package com.bolbuddy

import com.bolbuddy.core.data.StudyContentStore
import com.bolbuddy.core.data.StudyQuestionEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.TopicEntity
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.domain.StudyQuestionDraft
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizItem
import com.bolbuddy.core.domain.StudyQuizSummary
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.practice.OralQuizTurnPhase
import com.bolbuddy.ui.study.StudyQuizViewModel
import com.bolbuddy.ui.study.StudyReviewViewModel
import com.bolbuddy.voice.VoicePackState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class StudyPhase3bTests {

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
    fun `study review parses cards, respects subject language default and per-item override, and edits chapter cleanly`() = runTest {
        val store = FakeStudyStore()
        val vm = StudyReviewViewModel(
            profileId = 1L,
            initialTopicId = null,
            initialSubjectId = null,
            initialRawText = "Plants make food in their [leaves].\nWater freezes at ____ (zero)",
            initialLanguageTag = "en",
            initialQuestionType = null,
            sourceType = "OCR",
            studyStore = store,
        )
        runCurrent()

        assertEquals(StudyQuestionType.FILL_BLANK, vm.uiState.value.selectedType)
        assertEquals(2, vm.uiState.value.cards.size)
        assertEquals("leaves", vm.uiState.value.cards[0].answerText)
        assertEquals("zero", vm.uiState.value.cards[1].answerText)

        // Create custom Science (en) subject and Chapter 1, toggle override on item #2, then save
        vm.createSubject("Science", "en")
        runCurrent()
        vm.createChapter("Chapter 1: Plants")
        runCurrent()
        vm.cycleCardLanguageOverride(vm.uiState.value.cards[1].localId)

        var savedTopicId = -1L
        vm.saveQuestions { savedTopicId = it }
        runCurrent()
        assertTrue(savedTopicId > 0L)

        val savedQuestions = store.getStudyQuestionsForTopic(savedTopicId)
        assertEquals(2, savedQuestions.size)
        assertEquals("en", savedQuestions[0].languageTag)
        assertEquals("hi", savedQuestions[1].languageTag)

        // Open existing chapter for editing -> remove item #2 -> save verifies delete
        val editVm = StudyReviewViewModel(
            profileId = 1L,
            initialTopicId = savedTopicId,
            initialSubjectId = null,
            initialRawText = "",
            initialLanguageTag = null,
            initialQuestionType = null,
            sourceType = "MANUAL",
            studyStore = store,
        )
        runCurrent()
        assertTrue(editVm.uiState.value.isEditingChapter)
        assertEquals(2, editVm.uiState.value.cards.size)

        editVm.removeCard(editVm.uiState.value.cards[1].localId)
        editVm.saveQuestions {}
        runCurrent()
        assertEquals(1, store.getStudyQuestionsForTopic(savedTopicId).size)
    }

    @Test
    fun `study quiz enforces cooldown, guards flushed final transcripts, speaks blank correction, and retries missed only`() = runTest {
        val store = FakeStudyStore()
        val asr = FakeStudyAsrEngine()
        val tts = FakeStudyTtsEngine()
        val voiceState = MutableStateFlow(readyEnVoiceState())
        val items = listOf(
            StudyQuizItem(
                id = 1L,
                type = StudyQuestionType.QA,
                promptText = "Why do plants need sunlight?",
                expectedAnswer = "Plants make food using sunlight water",
                languageTag = "en",
            ),
            StudyQuizItem(
                id = 2L,
                type = StudyQuestionType.FILL_BLANK,
                promptText = "Plants make food in their ____.",
                expectedAnswer = "green leaves",
                languageTag = "en",
            ),
        )

        val vm = StudyQuizViewModel(
            topicId = 5L,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = asr,
            ttsEngine = tts,
            studyStore = store,
            voicePackStateFlow = voiceState,
            initialItems = items,
            initialSubjectName = "Science",
            initialChapterTitle = "Plants",
            correctFeedbackDelayMs = 100L,
            wrongFeedbackDelayMs = 100L,
            postTtsCooldownMs = 300L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 2_000L,
        )
        runCurrent()
        vm.startOrResumeQuiz()
        runCurrent()

        // Spoken prompt plays before cooldown & mic start
        assertEquals(listOf("Why do plants need sunlight?"), tts.spokenTexts.map { it.first })
        assertFalse(asr.isListening)
        advanceTimeBy(310L)
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertTrue(asr.isListening)

        // Simulate flushed FinalText on stopListening right after >=80% Q&A partial pass
        asr.flushFinalOnStop = "plants make food using sunlight"
        asr.emit(AsrEvent.PartialText("plants make food using sunlight"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.CORRECT_FEEDBACK, vm.uiState.value.turnPhase)
        assertEquals(1L, vm.uiState.value.displayedItem?.id)
        assertEquals(0, vm.uiState.value.quiz?.redFlashCount)

        // Advance to Blank item -> cooldown -> listening
        advanceTimeBy(450L)
        runCurrent()
        assertEquals(2L, vm.uiState.value.displayedItem?.id)
        assertTrue(tts.spokenTexts.any { it.first == "Plants make food in their blank." })
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)

        // Partial "leaves" (50% < 100%) on Blank -> AMBER miss, speaks complete sentence correction
        asr.emit(AsrEvent.FinalText("leaves"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.WRONG_FEEDBACK, vm.uiState.value.turnPhase)
        assertEquals(50, vm.uiState.value.displayedWordAccuracyPercent)
        assertTrue(tts.spokenTexts.any { it.first == "Plants make food in their green leaves." })
        advanceTimeBy(150L)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.quiz?.isFinished == true)
        assertEquals(50, vm.uiState.value.quiz?.summary?.accuracyPercent)
        assertEquals(1, store.savedSummaries.size)
        assertEquals(50, store.savedSummaries.single().accuracyPercent)

        // Retry Missed Only runs only Blank item #2
        tts.spokenTexts.clear()
        vm.retryMissedOnly()
        runCurrent()
        advanceTimeBy(310L)
        runCurrent()
        assertTrue(vm.uiState.value.isRetryMissedRun)
        assertEquals(listOf("Plants make food in their blank."), tts.spokenTexts.map { it.first })

        asr.emit(AsrEvent.FinalText("green leaves"))
        advanceTimeBy(150L)
        advanceUntilIdle()
        assertEquals(100, vm.uiState.value.quiz?.summary?.accuracyPercent)
    }

    @Test
    fun `hindi study item waits for offline hindi pack and resumes automatically once downloaded`() = runTest {
        val store = FakeStudyStore()
        val asr = FakeStudyAsrEngine()
        val tts = FakeStudyTtsEngine()
        val voiceState = MutableStateFlow(readyEnVoiceState())
        val hiItem = listOf(
            StudyQuizItem(
                id = 9L,
                type = StudyQuestionType.WORD_MEANING,
                promptText = "आश्चर्य",
                expectedAnswer = "हैरानी",
                languageTag = "hi",
            ),
        )

        val vm = StudyQuizViewModel(
            topicId = 7L,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = asr,
            ttsEngine = tts,
            studyStore = store,
            voicePackStateFlow = voiceState,
            initialItems = hiItem,
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 2_000L,
        )
        runCurrent()
        vm.startOrResumeQuiz()
        runCurrent()

        assertTrue(vm.uiState.value.requiresHindiDownload)
        assertEquals(OralQuizTurnPhase.IDLE, vm.uiState.value.turnPhase)

        // Simulate Hindi pack download finishing
        voiceState.value = voiceState.value.copy(
            hindiPack = ModelPackInfo("hi", "IndicConformer", "hi", "v4", "url", "sha", 10L, "MIT", ""),
            hindiStatus = ModelPackStatus.Ready(File("/tmp/hi")),
        )
        runCurrent()
        assertFalse(vm.uiState.value.requiresHindiDownload)
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals("hi", asr.lastConfig?.languageCode)
        assertEquals("आश्चर्य का अर्थ क्या है?" to "hi", tts.spokenTexts.single())

        asr.emit(AsrEvent.FinalText("हैरानी"))
        advanceUntilIdle()
        assertEquals(100, vm.uiState.value.quiz?.summary?.accuracyPercent)
    }

    @Test
    fun `multi-pause QA answer accumulates chunks without premature answer spoiler readout`() = runTest {
        val store = FakeStudyStore()
        val asr = FakeStudyAsrEngine()
        val tts = FakeStudyTtsEngine()
        val voiceState = MutableStateFlow(readyEnVoiceState())
        val qaItem = listOf(
            StudyQuizItem(
                id = 21L,
                type = StudyQuestionType.QA,
                promptText = "How do plants make food?",
                expectedAnswer = "Plants make their food using sunlight water and air",
                languageTag = "en",
            ),
        )

        val vm = StudyQuizViewModel(
            topicId = 8L,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = asr,
            ttsEngine = tts,
            studyStore = store,
            voicePackStateFlow = voiceState,
            initialItems = qaItem,
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 4_000L,
        )
        runCurrent()
        vm.startOrResumeQuiz()
        runCurrent()

        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertTrue((asr.lastConfig?.silenceCommitShortSec ?: 0f) >= 1.5f)
        assertTrue((asr.lastConfig?.maxUtteranceSec ?: 0f) >= 10f)

        // Child speaks first chunk and pauses naturally -> must NOT mark wrong or spoil answer!
        asr.emit(AsrEvent.FinalText("plants make their"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals(0, vm.uiState.value.quiz?.redFlashCount)
        assertEquals("plants make their", vm.uiState.value.liveTranscript)
        assertEquals(listOf("How do plants make food?"), tts.spokenTexts.map { it.first })

        // Brief breath / unrecognized noise between phrases preserves accumulated chunks cleanly
        advanceTimeBy(150L)
        asr.emit(AsrEvent.UnrecognizedSpeech)
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals("plants make their", vm.uiState.value.liveTranscript)

        // Child speaks second chunk and pauses again -> merges cleanly
        asr.emit(AsrEvent.FinalText("food using"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals("plants make their food using", vm.uiState.value.liveTranscript)
        assertEquals(0, vm.uiState.value.quiz?.redFlashCount)

        // Final trailing phrase lifts merged score >= 80% (8/9 = 88%) -> celebrates immediately
        asr.emit(AsrEvent.PartialText("sunlight and air"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.quiz?.isFinished == true)
        assertEquals(0, vm.uiState.value.quiz?.redFlashCount)
        assertEquals(100, vm.uiState.value.quiz?.summary?.accuracyPercent)
    }

    @Test
    fun `incomplete QA answer commits once after silence grace period and Done merges partial`() = runTest {
        val store = FakeStudyStore()
        val asr = FakeStudyAsrEngine()
        val tts = FakeStudyTtsEngine()
        val voiceState = MutableStateFlow(readyEnVoiceState())
        val items = listOf(
            StudyQuizItem(
                id = 31L,
                index = 0,
                type = StudyQuestionType.QA,
                promptText = "Why do leaves look green?",
                expectedAnswer = "Leaves contain green chlorophyll pigment to absorb sunlight",
                languageTag = "en",
            ),
            StudyQuizItem(
                id = 32L,
                index = 1,
                type = StudyQuestionType.QA,
                promptText = "Where do roots grow?",
                expectedAnswer = "Roots grow deep underground inside the soil",
                languageTag = "en",
            ),
        )

        val vm = StudyQuizViewModel(
            topicId = 9L,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = asr,
            ttsEngine = tts,
            studyStore = store,
            voicePackStateFlow = voiceState,
            initialItems = items,
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 4_000L,
        )
        runCurrent()
        vm.startOrResumeQuiz()
        runCurrent()

        // Q1: Child says only 2 words and genuinely stops -> held open during grace period, then marked once
        asr.emit(AsrEvent.FinalText("leaves contain"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals(1, tts.spokenTexts.size)
        advanceTimeBy(510L)
        runCurrent()
        assertEquals(OralQuizTurnPhase.WRONG_FEEDBACK, vm.uiState.value.turnPhase)
        assertTrue(tts.spokenTexts.any { it.first.contains("chlorophyll") })

        advanceTimeBy(100L)
        runCurrent()
        assertEquals(32L, vm.uiState.value.displayedItem?.id)
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)

        // Q2: Manual Done merges Final chunk + trailing PartialText immediately (even below auto-green 80%)
        asr.emit(AsrEvent.FinalText("roots grow"))
        runCurrent()
        asr.emit(AsrEvent.PartialText("inside soil"))
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        vm.submitManualDone()
        runCurrent()
        assertEquals(OralQuizTurnPhase.WRONG_FEEDBACK, vm.uiState.value.turnPhase)
        assertEquals("roots grow inside soil", vm.uiState.value.liveTranscript)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.quiz?.isFinished == true)
        assertEquals(2, vm.uiState.value.quiz?.redFlashCount)
    }

    @Test
    fun `active SpeechActivity protects late starter and multi-chunk pause from mid-answer cutoff`() = runTest {
        val store = FakeStudyStore()
        val asr = FakeStudyAsrEngine()
        val tts = FakeStudyTtsEngine()
        val voiceState = MutableStateFlow(readyEnVoiceState())
        val qaItem = listOf(
            StudyQuizItem(
                id = 41L,
                type = StudyQuestionType.QA,
                promptText = "What will happen if satellites stop working?",
                expectedAnswer = "Long distance communication television radio and telephone services may stop",
                languageTag = "en",
            ),
        )

        val vm = StudyQuizViewModel(
            topicId = 10L,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = asr,
            ttsEngine = tts,
            studyStore = store,
            voicePackStateFlow = voiceState,
            initialItems = qaItem,
            correctFeedbackDelayMs = 50L,
            wrongFeedbackDelayMs = 50L,
            postTtsCooldownMs = 0L,
            postSpeechSilenceMs = 500L,
            noSpeechTimeoutMs = 1_000L,
        )
        runCurrent()
        vm.startOrResumeQuiz()
        runCurrent()

        // Child begins speaking softly right before 1000ms no-speech cutoff -> SpeechActivity extends deadline
        advanceTimeBy(900L)
        asr.emit(AsrEvent.SpeechActivity)
        runCurrent()
        advanceTimeBy(800L) // t=1700ms (past initial 1000ms timeout!)
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals(0, vm.uiState.value.quiz?.redFlashCount)

        // Chunk 1 commits, then SpeechActivity fires at 400ms to protect ongoing speech past 500ms grace
        asr.emit(AsrEvent.FinalText("long distance communication"))
        runCurrent()
        advanceTimeBy(400L)
        asr.emit(AsrEvent.SpeechActivity)
        runCurrent()
        advanceTimeBy(400L) // t=800ms since Chunk 1 final (past 500ms grace!) -> STILL listening!
        runCurrent()
        assertEquals(OralQuizTurnPhase.LISTENING, vm.uiState.value.turnPhase)
        assertEquals(listOf("What will happen if satellites stop working?"), tts.spokenTexts.map { it.first })

        asr.emit(AsrEvent.PartialText("television radio telephone services stop"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.quiz?.isFinished == true)
        assertEquals(0, vm.uiState.value.quiz?.redFlashCount)
        assertEquals(100, vm.uiState.value.quiz?.summary?.accuracyPercent)
    }

    private fun readyEnVoiceState() = VoicePackState(
        isLoading = false,
        englishPack = ModelPackInfo("en", "Parakeet", "en", "v3", "url", "sha", 10L, "CC-BY-4.0", ""),
        englishStatus = ModelPackStatus.Ready(File("/tmp/en")),
    )

    private class FakeStudyAsrEngine : AsrEngine {
        private val flow = MutableSharedFlow<AsrEvent>(extraBufferCapacity = 32)
        override val events: Flow<AsrEvent> = flow
        var isListening = false
        var lastConfig: AsrConfig? = null
        var flushFinalOnStop: String? = null

        override suspend fun startListening(config: AsrConfig) {
            isListening = true
            lastConfig = config
            flow.emit(AsrEvent.Ready)
        }

        override suspend fun stopListening() {
            val pending = flushFinalOnStop
            flushFinalOnStop = null
            if (isListening && pending != null) {
                flow.emit(AsrEvent.FinalText(pending))
            }
            isListening = false
            flow.emit(AsrEvent.Stopped)
        }

        override fun release() {
            isListening = false
        }

        suspend fun emit(event: AsrEvent) = flow.emit(event)
    }

    private class FakeStudyTtsEngine : TtsEngine {
        val spokenTexts = mutableListOf<Pair<String, String>>()
        override suspend fun speak(text: String, languageTag: String) {
            spokenTexts += (text to languageTag)
        }
        override fun stop() = Unit
        override fun release() = Unit
    }

    private class FakeStudyStore : StudyContentStore {
        private var seq = 10L
        private val subjects = MutableStateFlow(
            listOf(
                SubjectEntity(id = 1L, profileId = 1L, name = "English", languageTag = "en"),
                SubjectEntity(id = 2L, profileId = 1L, name = "Hindi", languageTag = "hi"),
            ),
        )
        private val chapters = mutableListOf<TopicEntity>()
        private val questions = MutableStateFlow<List<StudyQuestionEntity>>(emptyList())
        val savedSummaries = mutableListOf<StudyQuizSummary>()

        override fun observeStudyQuestions(profileId: Long): Flow<List<StudyQuestionEntity>> =
            questions.map { list -> list.filter { it.profileId == profileId } }

        override fun observeSubjects(profileId: Long): Flow<List<SubjectEntity>> =
            subjects.map { list -> list.filter { it.profileId == profileId } }

        override suspend fun getSubjectsForProfile(profileId: Long): List<SubjectEntity> =
            subjects.value.filter { it.profileId == profileId }

        override suspend fun ensureSubject(profileId: Long, name: String, languageTag: String): SubjectEntity {
            val existing = subjects.value.firstOrNull { it.profileId == profileId && it.name.equals(name, ignoreCase = true) }
            if (existing != null) return existing
            val created = SubjectEntity(id = seq++, profileId = profileId, name = name, languageTag = languageTag)
            subjects.value = subjects.value + created
            return created
        }

        override suspend fun updateSubjectLanguage(subjectId: Long, languageTag: String) {
            subjects.value = subjects.value.map { if (it.id == subjectId) it.copy(languageTag = languageTag) else it }
        }

        override suspend fun ensureChapter(subjectId: Long, chapterTitle: String): TopicEntity {
            val existing = chapters.firstOrNull { it.subjectId == subjectId && it.title.equals(chapterTitle, ignoreCase = true) }
            if (existing != null) return existing
            val created = TopicEntity(id = seq++, subjectId = subjectId, title = chapterTitle)
            chapters += created
            return created
        }

        override suspend fun getTopicsForProfile(profileId: Long): List<TopicEntity> = chapters.toList()
        override suspend fun getTopicById(topicId: Long): TopicEntity? = chapters.firstOrNull { it.id == topicId }

        override suspend fun getStudyQuestionsForTopic(topicId: Long, questionType: StudyQuestionType?): List<StudyQuestionEntity> =
            questions.value.filter {
                it.topicId == topicId && (questionType == null || it.questionType == questionType.name)
            }

        override suspend fun saveStudyQuestions(
            profileId: Long,
            topicId: Long,
            drafts: List<StudyQuestionDraft>,
            defaultLanguageTag: String,
            sourceType: String,
            replaceExistingForType: StudyQuestionType?,
        ): Int {
            val inserted = drafts.map { d ->
                StudyQuestionEntity(
                    id = seq++,
                    profileId = profileId,
                    topicId = topicId,
                    questionType = d.type.name,
                    promptText = d.promptText,
                    answerText = d.answerText,
                    languageTag = d.languageOverrideTag ?: defaultLanguageTag,
                    sourceType = sourceType,
                    updatedAtEpochMs = 100L,
                )
            }
            questions.value = questions.value + inserted
            return inserted.size
        }

        override suspend fun updateStudyQuestion(question: StudyQuestionEntity) {
            questions.value = questions.value.map { if (it.id == question.id) question else it }
        }

        override suspend fun deleteStudyQuestion(questionId: Long) {
            questions.value = questions.value.filterNot { it.id == questionId }
        }

        override suspend fun deleteChapter(topicId: Long) {
            chapters.removeAll { it.id == topicId }
            questions.value = questions.value.filterNot { it.topicId == topicId }
        }

        override suspend fun saveStudySummary(profileId: Long, summary: StudyQuizSummary, topicId: Long?): Long {
            savedSummaries += summary
            return savedSummaries.size.toLong()
        }
    }
}
