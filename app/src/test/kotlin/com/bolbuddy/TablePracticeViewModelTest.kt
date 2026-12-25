package com.bolbuddy

import com.bolbuddy.core.data.PracticeHistoryStore
import com.bolbuddy.core.domain.FeedbackSignal
import com.bolbuddy.core.domain.TableSessionSummary
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.ui.practice.TablePracticeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TablePracticeViewModelTest {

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
    fun `asr events drive session progress, finish persistence, and reset`() = runTest {
        val fakeAsr = FakeAsrEngine()
        val fakeRepo = FakePracticeHistoryStore()

        val vm = TablePracticeViewModel(
            tableNumber = 2,
            waitOnMistake = false,
            profileId = 1L,
            modelDirPath = "/tmp/model",
            asrEngine = fakeAsr,
            dataRepository = fakeRepo,
            noisyRoomFilter = true,
        )

        vm.startListening()
        advanceUntilIdle()
        assertTrue(fakeAsr.started)
        assertEquals(true, fakeAsr.lastConfig?.noisyRoomFilter)

        fakeAsr.emit(AsrEvent.Ready)
        fakeAsr.emit(AsrEvent.Amplitude(0.6f))
        fakeAsr.emit(AsrEvent.PartialText("two two za"))
        fakeAsr.emit(AsrEvent.FinalText("two two za four"))
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isListening)
        assertEquals(0.6f, vm.uiState.value.micAmplitude)
        assertEquals(FeedbackSignal.GREEN, vm.uiState.value.session.feedbackSignal)
        assertEquals(2, vm.uiState.value.session.currentStepIndex)

        fakeAsr.emit(AsrEvent.FinalText("two three za seven"))
        advanceUntilIdle()
        assertEquals(FeedbackSignal.RED, vm.uiState.value.session.feedbackSignal)
        assertEquals(1, vm.uiState.value.session.redFlashCount)

        vm.finishSession()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.session.isFinished)
        assertTrue(fakeAsr.stopped)
        assertEquals(1, fakeRepo.savedSummaries.size)
        assertEquals(1, fakeRepo.savedSummaries.single().redCount)

        vm.resetAndRestart()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.session.isFinished)
        assertEquals(0, vm.uiState.value.session.redFlashCount)
        assertEquals(0, vm.uiState.value.session.currentStepIndex)
    }

    @Test
    fun `the tenth line ends the table and saves it, and an untouched table is not saved`() = runTest {
        val fakeAsr = FakeAsrEngine()
        val fakeRepo = FakePracticeHistoryStore()
        val vm = TablePracticeViewModel(2, waitOnMistake = false, profileId = 1L, modelDirPath = "/tmp/model", asrEngine = fakeAsr, dataRepository = fakeRepo)
        vm.startListening()
        assertTrue(vm.uiState.value.isStarting)
        advanceUntilIdle()
        vm.finishSession()
        advanceUntilIdle()
        assertTrue(fakeRepo.savedSummaries.isEmpty())

        vm.resetAndRestart()
        advanceUntilIdle()
        for (step in 1..10) fakeAsr.emit(AsrEvent.FinalText("2 $step ja ${2 * step}"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.session.isFinished)
        assertEquals(3, fakeRepo.savedSummaries.single().starsEarned)

        fakeAsr.emit(AsrEvent.FinalText("2 3 ja 7")) // a late word must not change a finished table
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.session.redFlashCount)
    }

    private class FakeAsrEngine : AsrEngine {
        private val flow = MutableSharedFlow<AsrEvent>(extraBufferCapacity = 32)
        override val events: Flow<AsrEvent> = flow
        var started = false
        var stopped = false
        var lastConfig: AsrConfig? = null

        suspend fun emit(event: AsrEvent) {
            flow.emit(event)
        }

        override suspend fun startListening(config: AsrConfig) {
            started = true
            lastConfig = config
        }

        override suspend fun stopListening() {
            stopped = true
            flow.emit(AsrEvent.Stopped)
        }

        override fun release() = Unit
    }

    private class FakePracticeHistoryStore : PracticeHistoryStore {
        val savedSummaries = mutableListOf<TableSessionSummary>()

        override suspend fun saveTableSummary(profileId: Long, summary: TableSessionSummary): Long {
            savedSummaries += summary
            return savedSummaries.size.toLong()
        }
    }
}
