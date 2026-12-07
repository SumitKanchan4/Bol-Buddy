package com.bolbuddy

import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.PoemStore
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.TopicEntity
import com.bolbuddy.core.domain.FeedbackSignal
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.domain.PoemSessionSummary
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.ocr.ImageCropMath
import com.bolbuddy.ocr.NormalizedCropRect
import com.bolbuddy.ocr.PoemOcrTextCleaner
import com.bolbuddy.ocr.ShareIntentParser
import com.bolbuddy.ui.poems.PoemPracticeViewModel
import com.bolbuddy.ui.poems.PoemReviewViewModel
import com.bolbuddy.ui.poems.maskPoemLineForBlur
import com.bolbuddy.voice.VoicePackState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
class PoemPhase2Tests {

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
    fun `ocr cleaner chooses Devanagari when present and Latin otherwise`() {
        val hiResult = PoemOcrTextCleaner.chooseBestOcrResult(
            latinText = "garbled latin ###",
            devanagariText = "  मछली   जल की रानी है  \n\n  जीवन उसका पानी है \r\n",
        )
        assertEquals("hi", hiResult.detectedLanguageTag)
        assertEquals("मछली जल की रानी है\nजीवन उसका पानी है", hiResult.cleanedBody)
        assertEquals("मछली जल की रानी है", hiResult.suggestedTitle)

        val enResult = PoemOcrTextCleaner.chooseBestOcrResult(
            latinText = "Twinkle, twinkle, little star!\nHow I wonder what you are",
            devanagariText = "Twinkle twinkle",
        )
        assertEquals("en", enResult.detectedLanguageTag)
        assertEquals("Twinkle, twinkle, little star", enResult.suggestedTitle)

        val blankResult = PoemOcrTextCleaner.chooseBestOcrResult("", "   \n  ")
        assertEquals("", blankResult.cleanedBody)
    }

    @Test
    fun `crop math clamps bounds, translates safely, and computes aspect fit box`() {
        val inverted = NormalizedCropRect(left = 0.8f, top = 0.9f, right = 0.81f, bottom = 0.91f).normalized()
        assertTrue(inverted.right - inverted.left >= NormalizedCropRect.MIN_FRACTION - 0.0001f)
        assertTrue(inverted.bottom - inverted.top >= NormalizedCropRect.MIN_FRACTION - 0.0001f)

        val moved = NormalizedCropRect(0.2f, 0.2f, 0.6f, 0.6f).translated(0.9f, 0.9f)
        assertEquals(0.6f, moved.left, 0.001f)
        assertEquals(1.0f, moved.right, 0.001f)
        assertEquals(0.6f, moved.top, 0.001f)
        assertEquals(1.0f, moved.bottom, 0.001f)

        val px = ImageCropMath.toPixelCropRect(NormalizedCropRect(0.25f, 0.5f, 0.75f, 1.0f), 1000, 800)
        assertEquals(250, px.x)
        assertEquals(400, px.y)
        assertEquals(500, px.width)
        assertEquals(400, px.height)

        val fitLandscape = ImageCropMath.computeFitBounds(1600, 800, 800f, 800f)
        assertEquals(0f, fitLandscape.offsetX, 0.5f)
        assertEquals(200f, fitLandscape.offsetY, 0.5f)
        assertEquals(800f, fitLandscape.width, 0.5f)
        assertEquals(400f, fitLandscape.height, 0.5f)
    }

    @Test
    fun `share parser cleans shared text and detects Hindi vs empty shares`() {
        assertNull(ShareIntentParser.parseSharedText(null, "   \n "))

        val parsed = ShareIntentParser.parseSharedText(
            subject = null,
            extraText = "चंदा मामा दूर के\nपुए पकाएं बूर के",
        )
        assertNotNull(parsed)
        assertEquals("hi", parsed!!.languageTag)
        assertEquals("चंदा मामा दूर के", parsed.suggestedTitle)
    }

    @Test
    fun `poem review viewmodel validates blank poem, auto-detects script, and saves`() = runTest {
        val store = FakePoemStore()
        val vm = PoemReviewViewModel(
            profileId = 1L,
            poemId = null,
            initialTitle = "",
            initialBody = "",
            initialLanguageTag = null,
            sourceType = "MANUAL",
            poemStore = store,
        )
        advanceUntilIdle()

        var savedId = -1L
        vm.savePoem { savedId = it }
        advanceUntilIdle()
        assertEquals(-1L, savedId)
        assertNotNull(vm.uiState.value.validationError)

        vm.updateBodyText("मछली जल की रानी है\nजीवन उसका पानी है")
        assertEquals("hi", vm.uiState.value.languageTag)
        vm.createTopic("Class 2 Kavita")
        advanceUntilIdle()

        vm.savePoem { savedId = it }
        advanceUntilIdle()
        assertTrue(savedId > 0L)
        assertEquals("मछली जल की रानी है", store.savedPoems.single().title)
        assertEquals("hi", store.savedPoems.single().languageTag)
    }

    @Test
    fun `poem practice viewmodel handles Blur Peek, Hindi on-demand download, and ASR session logging`() = runTest {
        val store = FakePoemStore()
        val hiId = store.savePoem(
            profileId = 1L,
            poemId = null,
            title = "मछली जल की रानी",
            bodyText = "मछली जल की रानी है\nजीवन उसका पानी है",
            languageTag = "hi",
            sourceType = "CAMERA",
            topicId = 2L,
        )
        val fakeAsr = FakeAsrEngine()
        val voiceState = MutableStateFlow(
            VoicePackState(
                isLoading = false,
                englishPack = dummyPack("en"),
                englishStatus = ModelPackStatus.Ready(File("/tmp/en")),
                hindiPack = dummyPack("hi"),
                hindiStatus = ModelPackStatus.NotInstalled,
            ),
        )
        var downloadRequested = false

        val vm = PoemPracticeViewModel(
            poemId = hiId,
            waitOnMistake = false,
            profileId = 1L,
            asrEngine = fakeAsr,
            poemStore = store,
            voicePackStateFlow = voiceState,
            onRequestHindiDownload = { downloadRequested = true },
        )
        advanceUntilIdle()

        assertTrue(vm.uiState.value.requiresHindiDownload)
        vm.downloadHindiPack()
        assertTrue(downloadRequested)

        // Simulate Hindi pack download finishing
        voiceState.value = voiceState.value.copy(
            hindiStatus = ModelPackStatus.Ready(File("/tmp/hi")),
        )
        advanceUntilIdle()
        assertFalse(vm.uiState.value.requiresHindiDownload)

        vm.startListening()
        advanceUntilIdle()
        assertEquals("hi", fakeAsr.lastConfig?.languageCode)
        assertEquals(File("/tmp/hi").absolutePath, fakeAsr.lastConfig?.modelDirPath)

        // Test Blur + Peek flags
        assertTrue(vm.uiState.value.linesVisible)
        vm.toggleBlurMode()
        assertFalse(vm.uiState.value.linesVisible)
        vm.setPeeking(true)
        assertTrue(vm.uiState.value.linesVisible)
        vm.setPeeking(false)
        assertFalse(vm.uiState.value.linesVisible)

        // Test live transcript -> Green progress -> Finish persistence
        fakeAsr.emit(AsrEvent.FinalText("मछली जल की रानी है"))
        advanceUntilIdle()
        assertEquals(FeedbackSignal.GREEN, vm.uiState.value.session?.feedbackSignal)
        assertEquals(1, vm.uiState.value.session?.currentLineIndex)

        vm.finishSession()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.session?.isFinished == true)
        assertEquals(1, store.savedSummaries.size)
        assertEquals(1, store.savedSummaries.single().starsEarned)

        assertEquals("••• ••••", maskPoemLineForBlur("one four"))
    }

    private fun dummyPack(lang: String) = ModelPackInfo(
        id = "pack-$lang",
        name = "Pack $lang",
        language = lang,
        version = "1",
        downloadUrl = "https://example.com/$lang.zip",
        sha256 = "abc",
        sizeBytes = 1000L,
        license = "MIT",
        noticeText = "MIT",
    )

    private class FakeAsrEngine : AsrEngine {
        private val flow = MutableSharedFlow<AsrEvent>(extraBufferCapacity = 32)
        override val events: Flow<AsrEvent> = flow
        var lastConfig: AsrConfig? = null

        override suspend fun startListening(config: AsrConfig) {
            lastConfig = config
            flow.emit(AsrEvent.Ready)
        }

        override suspend fun stopListening() {
            flow.emit(AsrEvent.Stopped)
        }

        override fun release() {}

        suspend fun emit(event: AsrEvent) = flow.emit(event)
    }

    private class FakePoemStore : PoemStore {
        val savedPoems = mutableListOf<PoemItemEntity>()
        val savedSummaries = mutableListOf<PoemSessionSummary>()
        private val topics = mutableListOf(
            TopicEntity(id = 1L, subjectId = 1L, title = "Rhymes"),
            TopicEntity(id = 2L, subjectId = 2L, title = "Poems"),
        )
        private var nextPoemId = 1L
        private var nextTopicId = 3L

        override fun observePoems(profileId: Long): Flow<List<PoemItemEntity>> = MutableStateFlow(savedPoems.toList())
        override fun observeSubjects(profileId: Long): Flow<List<SubjectEntity>> = MutableStateFlow(emptyList())
        override fun observeTopics(subjectId: Long): Flow<List<TopicEntity>> = MutableStateFlow(topics.toList())
        override suspend fun getPoemById(poemId: Long): PoemItemEntity? = savedPoems.firstOrNull { it.id == poemId }
        override suspend fun ensureDefaultPoemTopics(profileId: Long): List<TopicEntity> = topics.toList()
        override suspend fun ensureTopic(profileId: Long, subjectName: String, topicTitle: String): TopicEntity {
            return topics.firstOrNull { it.title.equals(topicTitle, ignoreCase = true) }
                ?: TopicEntity(id = nextTopicId++, subjectId = 1L, title = topicTitle).also { topics += it }
        }
        override suspend fun getTopicsForProfile(profileId: Long): List<TopicEntity> = topics.toList()
        override suspend fun getTopicById(topicId: Long): TopicEntity? = topics.firstOrNull { it.id == topicId }
        override suspend fun savePoem(
            profileId: Long,
            poemId: Long?,
            title: String,
            bodyText: String,
            languageTag: String,
            sourceType: String,
            topicId: Long?,
        ): Long {
            val id = poemId ?: nextPoemId++
            savedPoems.removeAll { it.id == id }
            savedPoems += PoemItemEntity(
                id = id,
                profileId = profileId,
                topicId = topicId,
                title = title,
                bodyText = bodyText,
                languageTag = languageTag,
                sourceType = sourceType,
                updatedAtEpochMs = 1_000L,
            )
            return id
        }
        override suspend fun deletePoem(poemId: Long) {
            savedPoems.removeAll { it.id == poemId }
        }
        override suspend fun savePoemSummary(profileId: Long, summary: PoemSessionSummary, topicId: Long?): Long {
            savedSummaries += summary
            return savedSummaries.size.toLong()
        }
    }
}
