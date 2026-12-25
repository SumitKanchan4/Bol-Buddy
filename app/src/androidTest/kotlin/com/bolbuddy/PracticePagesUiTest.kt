package com.bolbuddy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolbuddy.core.data.BolBuddyDatabase
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.domain.StudyQuestionDraft
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizItem
import com.bolbuddy.core.domain.TimesTableQuestions
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.poems.PoemPracticeRouteScreen
import com.bolbuddy.ui.poems.PoemPracticeViewModel
import com.bolbuddy.ui.practice.TablePracticeRouteScreen
import com.bolbuddy.ui.practice.TablePracticeViewModel
import com.bolbuddy.ui.study.DictationScreen
import com.bolbuddy.ui.study.DictationViewModel
import com.bolbuddy.ui.study.StudyQuizRouteScreen
import com.bolbuddy.ui.study.StudyQuizViewModel
import com.bolbuddy.ui.theme.BolBuddyTheme
import com.bolbuddy.voice.VoicePackState
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The pages where the child speaks, driven by the real quiz with a stand-in for microphone and voice. */
@RunWith(AndroidJUnit4::class)
class PracticePagesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        BolBuddyDatabase::class.java,
    ).build()
    private val ear = FakeEar()
    private val voice = FakeVoice(TtsVoiceAvailability.READY)
    private var hasLeft = false

    @After
    fun closeDatabase() = database.close()

    /** English is ready, Hindi is not. */
    private val packs = MutableStateFlow(VoicePackState(isLoading = false, englishStatus = ModelPackStatus.Ready(File("en"))))

    private fun quiz(vararg items: StudyQuizItem, tables: IntRange? = null) = StudyQuizViewModel(
        topicId = -1L,
        tables = tables,
        waitOnMistake = false,
        profileId = 1L,
        asrEngine = ear,
        ttsEngine = voice,
        studyStore = PracticeDataRepository(database),
        voicePackStateFlow = MutableStateFlow(packs.value.copy(hindiStatus = ModelPackStatus.Ready(File("hi")))),
        initialItems = items.toList(),
        correctFeedbackDelayMs = 60_000L,
        postSpeechSilenceMs = 100L,
    )

    private fun item(id: Long, type: StudyQuestionType, prompt: String, answer: String, language: String = "en") =
        StudyQuizItem(id = id, type = type, promptText = prompt, expectedAnswer = answer, languageTag = language)

    @Composable
    private fun Page(quiz: StudyQuizViewModel, mayListen: Boolean = true) {
        val state by quiz.uiState.collectAsState()
        StudyQuizRouteScreen(
            uiState = state,
            hapticsEnabled = false,
            showDebugTranscript = false,
            onStartOrResume = quiz::startOrResumeQuiz,
            onPauseAudio = quiz::pauseAudio,
            onRepeatPrompt = quiz::repeatPrompt,
            onMicTap = quiz::onMicTapped,
            onSkipQuestion = quiz::skipQuestion,
            onSayAgain = quiz::sayAgain,
            onNextQuestion = quiz::nextQuestion,
            onToggleAnswerHint = quiz::toggleAnswerHint,
            onDownloadHindiPack = {},
            onCancelHindiDownload = {},
            onFinish = quiz::finishSession,
            onRetryMissedOnly = quiz::retryMissedOnly,
            onPracticeAgain = quiz::practiceAgain,
            onLeave = { hasLeft = true },
            ttsEngine = voice,
            autoRequestPermission = false,
            initialPermissionGrantedOverride = mayListen,
        )
    }

    /** Taps the microphone and says [words], as a child would. */
    private fun say(words: String, listeningTip: String = "I am listening") {
        composeRule.onNodeWithTag("mic_button").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("mic_tip") and hasText(listeningTip)).fetchSemanticsNodes().isNotEmpty() }
        ear.hear(words)
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("next_button")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun aLongAnswerStaysHiddenAndThenShowsWhatWasLeftOut() {
        val quiz = quiz(item(1, StudyQuestionType.QA, "Why was the potter kind?", "He gave his pots to the poor, and never asked for money."))
        composeRule.setContent { BolBuddyTheme { Page(quiz) } }
        composeRule.onNodeWithTag("practice_title").assertTextEquals("Question 1 of 1")
        composeRule.onNodeWithTag("study_answer").assertContentDescriptionEquals("The answer is hidden")
        composeRule.onNodeWithTag("show_answer_button").performClick()
        composeRule.onNodeWithTag("study_answer").assertContentDescriptionEquals("He gave his pots to the poor, and never asked for money.")
        composeRule.onNodeWithTag("show_answer_button").performClick()

        say("he gave his pots to the poor")
        composeRule.onNodeWithTag("match_percent", useUnmergedTree = true).assertTextEquals("58%")
        composeRule.onNodeWithText("You left out “and never asked for money”.", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aWrongWordWaitsForTheChildAndTheResultOffersItAgain() {
        val quiz = quiz(
            item(1, StudyQuestionType.FILL_BLANK, "Fish live in ____.", "water"),
            item(2, StudyQuestionType.FILL_BLANK, "Birds live in ____.", "nests"),
        )
        composeRule.setContent { BolBuddyTheme { Page(quiz) } }
        composeRule.onNodeWithTag("mithu_says").assertIsDisplayed()
        say("sand")
        composeRule.onNodeWithTag("study_prompt_text").assertContentDescriptionEquals("Fish live in water.")
        composeRule.onNodeWithText("I heard “sand”", useUnmergedTree = true).assertIsDisplayed()
        composeRule.runOnIdle { assertEquals("Fish live in water.", voice.spoken.last()) }

        composeRule.onNodeWithTag("next_button").performClick()
        composeRule.onNodeWithTag("practice_title").assertTextEquals("Fill in the blanks, 2 of 2")
        say("nests")
        composeRule.onNodeWithText("Right!", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("See result").performClick()

        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("result_title")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("result_title").assertTextEquals("1 of 2 right")
        composeRule.onNodeWithText("Answer: water", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("hear_mistakes_button").performClick()
        composeRule.runOnIdle { assertEquals("1 of 2 right. 1 answer needs one more try.", voice.spoken.last()) }
        composeRule.onNodeWithText("Practise this one").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("practice_title")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("practice_title").assertTextEquals("Fill in the blanks, 1 of 1")
    }

    @Test
    fun hindiPageSpeaksToTheChildInHindi() {
        val quiz = quiz(
            item(1, StudyQuestionType.WORD_MEANING, "सफ़र", "यात्रा", "hi"),
            item(2, StudyQuestionType.QA, "कुम्हार दयालु क्यों था?", "वह अपने घड़े गरीबों को दे देता था और कभी पैसे नहीं माँगता था।", "hi"),
        )
        composeRule.setContent { InHindi { Page(quiz) } }
        composeRule.onNodeWithTag("practice_title").assertTextEquals("शब्दों के अर्थ, 1, कुल 2")
        say("यात्रा", listeningTip = "मैं सुन रहा हूँ")
        composeRule.onNodeWithText("शाबाश!", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("अगला शब्द").performClick()
        say("वह अपने घड़े गरीबों को दे देता था", listeningTip = "मैं सुन रहा हूँ")
        composeRule.onNodeWithText("नतीजा देखो").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("result_title")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("result_title").assertTextEquals("2 में से 1 सही")
    }

    @Test
    fun tableSumIsWrittenOnTheSlateAndAsksForTheNumber() {
        val quiz = quiz(TimesTableQuestions.question(7, 8), TimesTableQuestions.question(9, 7), tables = 2..10)
        composeRule.setContent { BolBuddyTheme { Page(quiz) } }
        composeRule.onNodeWithTag("practice_title").assertTextEquals("Any order, 1 of 2")
        composeRule.onNodeWithTag("study_prompt_text").assertContentDescriptionEquals("What is 7 times 8?")
        composeRule.onNodeWithTag("show_answer_button").assertDoesNotExist()
        say("7 8 ja 56")
        composeRule.onNodeWithTag("study_prompt_text").assertContentDescriptionEquals("7 times 8 is 56")
        composeRule.onNodeWithTag("next_button").performClick()
        say("56")
        composeRule.onNodeWithText("I heard “56”", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("next_button").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("result_title")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("9 × 7 = ____", useUnmergedTree = true).assertIsDisplayed()
    }

    private fun table(number: Int) = TablePracticeViewModel(number, false, 1L, "en", ear, PracticeDataRepository(database))

    @Composable
    private fun TablePage(table: TablePracticeViewModel, onAnyOrder: () -> Unit = {}, mayListen: Boolean = true) {
        val state by table.uiState.collectAsState()
        TablePracticeRouteScreen(
            uiState = state,
            hapticsEnabled = false,
            showDebugTranscript = false,
            onStartListening = table::startListening,
            onStopListening = table::stopListening,
            onFinish = table::finishSession,
            onSayAgain = table::resetAndRestart,
            onAnyOrder = onAnyOrder,
            onLeave = { hasLeft = true },
            ttsEngine = voice,
            autoRequestPermission = false,
            initialPermissionGrantedOverride = mayListen,
        )
    }

    /** The microphone opens by itself on this page. */
    private fun waitForTip(tip: String) =
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("mic_tip") and hasText(tip)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun aTableFillsRowByRowAndRemindsOfTheMissedLine() {
        var wantsAnyOrder = false
        val table = table(7)
        composeRule.setContent { BolBuddyTheme { TablePage(table, onAnyOrder = { wantsAnyOrder = true }) } }
        waitForTip("Keep going, I am listening")
        for (step in 1..5) ear.hear("7 $step ja ${7 * step}")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("practice_title").assertTextEquals("Table of 7, 5 of 10")
        composeRule.onNodeWithTag("table_row_5").assertTextContains("35")
        composeRule.onNodeWithTag("table_row_6").assertIsDisplayed().assertTextContains("…")

        ear.hear("7 6 ja 44")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("table_row_6").assertTextContains("heard 44")
        for (step in 7..10) ear.hear("7 $step ja ${7 * step}")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("table_result").assertTextEquals("9 of 10 right. Remember, 7 × 6 = 42")
        composeRule.onNodeWithTag("practice_repeat").performClick()
        composeRule.runOnIdle { assertEquals("9 of 10 right", voice.spoken.single()) }
        composeRule.onNodeWithTag("next_button").performClick()
        assertTrue(wantsAnyOrder)
        composeRule.onNodeWithTag("say_again_button").performClick()
        waitForTip("Keep going, I am listening")
        composeRule.onNodeWithTag("practice_title").assertTextEquals("Table of 7, 0 of 10")
    }

    @Test
    fun hindiTablePageRestsWhenTheMicrophoneIsTapped() {
        val table = table(12)
        composeRule.setContent { InHindi { TablePage(table) } }
        waitForTip("बोलते रहो, मैं सुन रहा हूँ")
        composeRule.onNodeWithTag("mic_button").performClick()
        waitForTip("दबाओ और अंग्रेज़ी में बोलो: 12 ones are 12")
        composeRule.onNodeWithTag("practice_stop").performClick()
        assertTrue(hasLeft)
    }

    @Test
    fun theTablePageAsksForTheMicrophoneFirst() {
        composeRule.setContent { BolBuddyTheme { TablePage(table(3), mayListen = false) } }
        composeRule.onNodeWithTag("grant_mic_button").assertIsDisplayed()
        composeRule.onNodeWithTag("table_row_1").assertDoesNotExist()
    }

    private fun poem(title: String, lines: String, language: String): PoemPracticeViewModel {
        val repository = PracticeDataRepository(database)
        return runBlocking {
            val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4").id
            val id = repository.savePoem(kid, null, title, lines, language, "MANUAL", null)
            PoemPracticeViewModel(id, false, kid, ear, repository, packs)
        }
    }

    @Composable
    private fun PoemPage(poem: PoemPracticeViewModel, onDownload: () -> Unit = {}) {
        val state by poem.uiState.collectAsState()
        PoemPracticeRouteScreen(
            uiState = state,
            hapticsEnabled = false,
            showDebugTranscript = false,
            onStartListening = poem::startListening,
            onStopListening = poem::stopListening,
            onToggleLines = poem::toggleLines,
            onDownloadHindiPack = onDownload,
            onCancelHindiDownload = {},
            onFinish = poem::finishSession,
            onSayAgain = poem::resetAndRestart,
            onLeave = { hasLeft = true },
            ttsEngine = voice,
            autoRequestPermission = false,
            initialPermissionGrantedOverride = true,
        )
    }

    private fun waitForLine(number: Int) =
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("poem_line_$number")).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun aPoemIsHiddenUntilItIsSaidByHeart() {
        val poem = poem("Old Banyan", "Old banyan by the river bend,\nyou are the traveller's shady friend.\nParrots chatter, squirrels play\nin your green house all through the day.", "en")
        composeRule.setContent { BolBuddyTheme { PoemPage(poem) } }
        waitForLine(0)
        composeRule.onNodeWithTag("poem_line_0").assertContentDescriptionEquals("Line 1 is hidden")
        composeRule.onNodeWithTag("practice_repeat").performClick()
        composeRule.runOnIdle { assertEquals("Say the poem Old Banyan from the start.", voice.spoken.last()) }
        composeRule.onNodeWithTag("show_lines_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("poem_line_0").assertTextContains("Old banyan by the river bend,")

        composeRule.onNodeWithTag("mic_button").performClick()
        waitForTip("I am listening")
        composeRule.onNodeWithTag("poem_line_1").assertContentDescriptionEquals("Line 2 is hidden")
        ear.hear("old banyan by the river bend")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poem_line_0").assertTextContains("Old banyan by the river bend,")
        ear.hear("you are the traveller's shady friend")
        ear.hear("parrots chatter squirrels play")
        ear.hear("in your green house all through the day")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poem_result").assertTextContains("All 4 lines by heart!").assertTextContains("You did not look even once.")
        composeRule.onNodeWithTag("next_button").performClick()
        assertTrue(hasLeft)
    }

    @Test
    fun aHindiPoemAsksForTheHindiVoiceAndMarksTheLineLeftOut() {
        val poem = poem("मछली", "मछली जल की रानी है\nजीवन उसका पानी है\nहाथ लगाओ डर जाएगी", "hi")
        var wantsDownload = false
        composeRule.setContent { InHindi { PoemPage(poem, onDownload = { wantsDownload = true }) } }
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag("download_hindi")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("download_hindi").performClick()
        assertTrue(wantsDownload)

        packs.value = packs.value.copy(hindiStatus = ModelPackStatus.Ready(File("hi")))
        waitForLine(0)
        composeRule.onNodeWithTag("mic_button").performClick()
        waitForTip("मैं सुन रहा हूँ")
        ear.hear("मछली जल की रानी है")
        ear.hear("हाथ लगाओ डर जाएगी")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("poem_result").assertTextContains("3 में से 2 सही")
    }

    private fun dictation(language: String, vararg words: String): DictationViewModel {
        val repository = PracticeDataRepository(database)
        return runBlocking {
            val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4").id
            val chapter = repository.ensureChapter(repository.ensureSubject(kid, "English", language).id, "The Banyan Tree").id
            repository.saveStudyQuestions(chapter, words.map { StudyQuestionDraft(it, "", StudyQuestionType.DICTATION) }, language, "MANUAL")
            DictationViewModel(chapter, kid, ear, voice, repository, packs)
        }
    }

    @Composable
    private fun DictationPage(dictation: DictationViewModel) {
        val state by dictation.uiState.collectAsState()
        DictationScreen(
            uiState = state,
            onSayWord = dictation::sayWord,
            onMicTap = dictation::onMicTapped,
            onPauseAudio = dictation::pauseAudio,
            onToggleTapping = dictation::toggleTapping,
            onTypeLetter = dictation::typeLetter,
            onRubOut = dictation::rubOut,
            onCheck = dictation::checkSpelling,
            onSpellAgain = dictation::spellAgain,
            onNextWord = dictation::nextWord,
            onFinish = dictation::finishSession,
            onRetryMissed = dictation::retryMissed,
            onPractiseAgain = dictation::practiseAgain,
            onLeave = { hasLeft = true },
            ttsEngine = voice,
            initialPermissionGrantedOverride = true,
        )
    }

    private fun waitFor(tag: String) =
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun aDictationWordIsSpelledAloudFixedByTappingAndChecked() {
        val dictation = dictation("en", "shelter", "chlorophyll")
        composeRule.setContent { BolBuddyTheme { DictationPage(dictation) } }
        waitFor("copybook")
        composeRule.onNodeWithTag("practice_title").assertTextEquals("Dictation, word 1 of 2")
        composeRule.onNodeWithTag("copybook").assertContentDescriptionEquals("Your letters come here")
        composeRule.onNodeWithTag("mic_button").performClick()
        waitForTip("I am listening")
        ear.hear("S H E L T A R")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("copybook").assertContentDescriptionEquals("s, h, e, l, t, a, r")
        composeRule.onNodeWithTag("mic_button").performClick()
        waitFor("check_button")
        composeRule.onNodeWithTag("check_button").performClick()
        composeRule.onNodeWithText("It is “shelter”", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("You wrote “a”. It should be “e”.", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("next_button").performClick()

        composeRule.onNodeWithTag("tap_letters_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("check_button").performClick()
        composeRule.onNodeWithTag("copybook").assertContentDescriptionEquals("Say or tap the letters first")
        "chlorophyllz".forEach { composeRule.onNodeWithTag("letter_$it").performScrollTo().performClick() }
        composeRule.onNodeWithTag("rub_out_button").performClick()
        composeRule.onNodeWithTag("check_button").performClick()
        composeRule.onNodeWithText("Every letter is correct.", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("next_button").assertTextContains("See result").performClick()
        waitFor("result_title")
        composeRule.onNodeWithTag("result_title").assertTextEquals("1 of 2 right")
        composeRule.onNodeWithText("You wrote: sheltar", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun hindiDictationIsTappedLetterByLetter() {
        val dictation = dictation("hi", "किताब")
        composeRule.setContent { InHindi { DictationPage(dictation) } }
        waitFor("copybook")
        composeRule.onNodeWithTag("tap_letters_button").assertDoesNotExist()
        listOf("क", "ी", "त", "ा", "ब").forEach { composeRule.onNodeWithTag("letter_$it").performScrollTo().performClick() }
        composeRule.onNodeWithTag("copybook").performScrollTo().assertContentDescriptionEquals("की, ता, ब")
        composeRule.onNodeWithTag("check_button").performClick()
        composeRule.onNodeWithText("सही शब्द है “किताब”", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun stoppingBeforeAnyAnswerJustGoesBack() {
        val quiz = quiz(item(1, StudyQuestionType.FILL_BLANK, "Fish live in ____.", "water"))
        composeRule.setContent { BolBuddyTheme { Page(quiz) } }
        composeRule.onNodeWithTag("practice_stop").performClick()
        assertTrue(hasLeft)
    }

    @Test
    fun withoutTheMicrophoneThePageAsksForItAndShowsNoQuestion() {
        val quiz = quiz(item(1, StudyQuestionType.FILL_BLANK, "Fish live in ____.", "water"))
        composeRule.setContent { BolBuddyTheme { Page(quiz, mayListen = false) } }
        composeRule.onNodeWithTag("grant_mic_button").assertIsDisplayed()
        composeRule.onNodeWithTag("mic_button").assertDoesNotExist()
        composeRule.runOnIdle { assertTrue(voice.spoken.isEmpty()) }
    }

    @Test
    fun aChapterWithoutQuestionsSaysWhatToDo() {
        val quiz = quiz()
        composeRule.setContent { BolBuddyTheme { Page(quiz) } }
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("Nothing to practise yet")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Back").performClick()
        assertTrue(hasLeft)
    }
}
