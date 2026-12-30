package com.bolbuddy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.domain.LearnCard
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.study.BREATH_MILLIS
import com.bolbuddy.ui.study.LearnScreen
import com.bolbuddy.ui.study.THINK_MILLIS
import com.bolbuddy.ui.theme.BolBuddyTheme
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** "Learn it with Mithu". */
@RunWith(AndroidJUnit4::class)
class LearnUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    /** Says a line until [finishLine]. */
    private class SlowVoice : TtsEngine {
        val spoken = mutableListOf<String>()
        val prepared = mutableListOf<String>()
        private val ends = Channel<Unit>(Channel.RENDEZVOUS)
        override suspend fun checkAvailability(languageTag: String) = TtsVoiceAvailability.READY
        override suspend fun prepare(text: String, languageTag: String) {
            prepared += text
        }
        override suspend fun speak(text: String, languageTag: String) {
            spoken += text
            ends.receive()
        }
        override fun stop() = Unit
        override fun release() = Unit
        fun finishLine() = check(ends.trySend(Unit).isSuccess)
    }

    private val question = LearnCard.ofQuestion(StudyQuestionType.QA, "Who was the potter?", "He was a kind old man. He made pots of red clay.", "en")
    private val meaning = LearnCard.ofQuestion(StudyQuestionType.WORD_MEANING, "brave", "not afraid", "en")

    /** Ends the line Mithu is saying, and lets the breath before the next one pass. */
    private fun next(voice: SlowVoice) {
        composeRule.runOnIdle { voice.finishLine() }
        composeRule.mainClock.advanceTimeBy(BREATH_MILLIS + 50)
        composeRule.waitForIdle()
    }

    /** Lets the time to think run out. */
    private fun thinkingIsOver() {
        composeRule.mainClock.advanceTimeBy(THINK_MILLIS + 100)
        composeRule.waitForIdle()
    }

    @Test
    fun mithuAsksWaitsForTheChildToThinkThenShowsTheAnswer() {
        val voice = SlowVoice()
        var practised = 0
        composeRule.setContent { BolBuddyTheme { LearnScreen(listOf(meaning, question), { practised++ }, {}, voice) } }
        composeRule.onNodeWithTag("practice_title").assertTextEquals("Learn it, 1 of 2")
        composeRule.onNodeWithTag("learn_tip").assertTextEquals("Brave. What does brave mean?")
        composeRule.onNodeWithText("brave means not afraid").assertDoesNotExist() // the gap hides it
        composeRule.onNodeWithTag("learn_line_0").assertIsSelected()
        next(voice)
        composeRule.onNodeWithTag("learn_tip").assertTextEquals("What could it be? Think!")
        next(voice)
        composeRule.onNodeWithTag("learn_tip").assertTextEquals("Think…")
        composeRule.onNodeWithTag("learn_show_button").assertIsDisplayed()

        thinkingIsOver()
        composeRule.runOnIdle { assertEquals("It means not afraid!", voice.spoken.last()) }
        composeRule.onNodeWithText("brave means not afraid").assertIsDisplayed()
        next(voice)
        composeRule.runOnIdle { assertEquals("brave means not afraid", voice.spoken.last()) }
        next(voice)
        // The next card is made during the last beat of this one, so that it starts at once.
        composeRule.runOnIdle { assertTrue("Who was the potter?" in voice.prepared) }
        next(voice)
        composeRule.onNodeWithTag("learn_tip").assertTextEquals("Now you say it")
        composeRule.onNodeWithTag("learn_read_button").assertTextEquals("Hear it again")

        composeRule.onNodeWithTag("learn_next_button").assertTextEquals("Next").performClick()
        composeRule.onNodeWithTag("learn_think_of_it").assertIsDisplayed()
        composeRule.onNodeWithTag("learn_line_1").assertDoesNotExist()
        composeRule.onNodeWithTag("learn_show_button").performClick()
        composeRule.runOnIdle { assertEquals("He was a kind old man.", voice.spoken.last()) }
        composeRule.onNodeWithTag("learn_next_button").assertTextEquals("Now practise").performClick()
        assertEquals(1, practised)
    }

    @Test
    fun pauseGoesOnAtTheSameStepAndATapReadsFromThere() {
        val voice = SlowVoice()
        composeRule.setContent { BolBuddyTheme { LearnScreen(listOf(question), {}, {}, voice) } }
        composeRule.onNodeWithTag("learn_show_button").performClick()
        composeRule.onNodeWithTag("learn_line_1").assertIsSelected()
        composeRule.onNodeWithTag("learn_read_button").assertTextEquals("Pause").performClick()
        composeRule.onNodeWithTag("learn_tip").assertTextEquals("I am waiting. Tap Go on reading.")
        composeRule.onNodeWithTag("learn_line_1").assertIsSelected() // where he will go on
        composeRule.onNodeWithTag("learn_read_button").assertTextEquals("Go on reading").performClick()
        composeRule.runOnIdle { assertEquals(List(2) { "He was a kind old man." }, voice.spoken.takeLast(2)) }

        composeRule.onNodeWithTag("learn_line_2").performScrollTo().performClick()
        composeRule.onNodeWithTag("learn_line_2").assertIsSelected()
        composeRule.onNodeWithTag("learn_line_1").assertIsNotSelected()
        composeRule.runOnIdle { assertEquals("He made pots of red clay.", voice.spoken.last()) }
        next(voice)
        next(voice)
        composeRule.onNodeWithTag("learn_read_button").assertTextEquals("Hear it again").performClick()
        composeRule.onNodeWithTag("learn_line_0").assertIsSelected()
        composeRule.onNodeWithTag("learn_think_of_it").assertIsDisplayed() // asked again, answer hidden again
    }

    @Test
    fun withoutAVoiceTheLessonCanStillBeReadAndAnEmptyOneSaysSo() {
        var cards by mutableStateOf<List<LearnCard>?>(null)
        composeRule.setContent { BolBuddyTheme { LearnScreen(cards, {}, {}, FakeVoice(TtsVoiceAvailability.MISSING_VOICE_DATA)) } }
        cards = listOf(question)
        composeRule.onNodeWithTag("mithu_says").assertIsDisplayed()
        // The time to think and the breaths still run, so the answer shows without a voice too.
        composeRule.mainClock.advanceTimeBy(THINK_MILLIS + 10 * BREATH_MILLIS)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("learn_line_2").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("learn_next_button").assertTextEquals("Now practise")
        cards = emptyList()
        composeRule.onNodeWithText("Nothing to practise yet").assertIsDisplayed()
    }
}
