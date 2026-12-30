package com.bolbuddy

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.ocr.NormalizedCropRect
import com.bolbuddy.ocr.Photo
import com.bolbuddy.ocr.PhotoReader
import com.bolbuddy.ui.add.AddLessonSheet
import com.bolbuddy.ui.add.AddWay
import com.bolbuddy.ui.add.LessonEntry
import com.bolbuddy.ui.add.LessonPart
import com.bolbuddy.ui.add.LessonPlace
import com.bolbuddy.ui.add.LessonScreen
import com.bolbuddy.ui.add.LessonUiState
import com.bolbuddy.ui.add.NotebookPhotos
import com.bolbuddy.ui.add.PasteScreen
import com.bolbuddy.ui.add.PdfScreen
import com.bolbuddy.ui.add.PdfUiState
import com.bolbuddy.ui.add.PhotoScreen
import com.bolbuddy.ui.add.PhotoStatus
import com.bolbuddy.ui.add.PhotoUiState
import com.bolbuddy.ui.add.SpeakScreen
import com.bolbuddy.ui.add.SpeakUiState
import com.bolbuddy.ui.theme.BolBuddyTheme
import com.bolbuddy.voice.VoicePackState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Adding a lesson: the ways in, the photo with its frame, speaking, and "Is this right?". */
@RunWith(AndroidJUnit4::class)
class AddLessonUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val english = SubjectEntity(1L, 1L, "English", "en", "Class 3")
    private val tree = LessonPlace(english, Chapter(10L, 1L, "The Banyan Tree"))
    private val newChapter = LessonPlace(english, null)
    private val mixed = LessonUiState(
        isLoading = false,
        parts = listOf(
            LessonPart(StudyQuestionType.QA.name, listOf("x"), listOf(LessonEntry(1, "Where do the birds live?", "They live in the banyan tree."), LessonEntry(2, "Who sits in the shade?", ""))),
            LessonPart(StudyQuestionType.FILL_BLANK.name, listOf("x"), listOf(LessonEntry(3, "The tree gives us ____ in summer.", "shade"))),
            LessonPart(StudyQuestionType.WORD_MEANING.name, listOf("x"), listOf(LessonEntry(4, "brave", "not afraid"), LessonEntry(5, "shelter", "a safe place"))),
            LessonPart(StudyQuestionType.DICTATION.name, listOf("x"), listOf(LessonEntry(6, "branch", ""), LessonEntry(7, "farmer", ""), LessonEntry(8, "summer", ""))),
        ),
        leftOut = listOf("The Banyan Tree", "A. Answer these questions."),
        places = listOf(tree, newChapter),
        place = tree,
    )

    private var changedKind: Pair<Int, String>? = null
    private var changed: Triple<Int, String, String>? = null
    private var removed: Int? = null
    private var chosenPlace: Pair<LessonPlace, String>? = null
    private var saves = 0
    private var leaves = 0
    private var usedLeftOut = 0
    private var lesson by mutableStateOf(mixed)

    private fun showLesson(state: LessonUiState = mixed) {
        lesson = state
        composeRule.setContent {
            BolBuddyTheme {
                LessonScreen(
                    uiState = lesson,
                    onChangeKind = { part, kind -> changedKind = part to kind },
                    onChange = { id, prompt, answer -> changed = Triple(id, prompt, answer) },
                    onRemove = { removed = it },
                    onUseLeftOut = { usedLeftOut++ },
                    onChoosePlace = { place, title -> chosenPlace = place to title },
                    onSave = { saves++ },
                    onBack = { leaves++ },
                )
            }
        }
    }

    private fun choose(text: String) = composeRule.onNode(hasText(text) and hasAnyAncestor(isPopup())).performScrollTo().performClick()

    @Test
    fun everyWayInIsOneTapAndNoneAsksForTheKind() {
        val chosen = mutableListOf<AddWay>()
        composeRule.setContent { BolBuddyTheme { AddLessonSheet(onDismiss = {}, onChoose = { chosen += it }) } }
        composeRule.onNodeWithText("What do you have?").assertIsDisplayed()
        AddWay.entries.forEach { composeRule.onNodeWithTag("add_${it.name.lowercase()}").performScrollTo().performClick() }
        assertEquals(AddWay.entries, chosen)
    }

    @Test
    fun eachKindHasItsOwnFormAndAnythingCanBeCorrected() {
        showLesson()
        composeRule.onNodeWithText("Is this right?").assertIsDisplayed()
        composeRule.onNodeWithText("No answer found. Tap to add it").assertIsDisplayed()
        composeRule.onNodeWithText("Save the other 7").assertIsDisplayed() // the question without an answer waits

        composeRule.onNodeWithTag("lesson_entry_2").performClick()
        composeRule.onNodeWithTag("edit_answer").performTextInput("The farmer")
        composeRule.onNodeWithTag("edit_done").performScrollTo().performClick()
        assertEquals(Triple(2, "Who sits in the shade?", "The farmer"), changed)

        composeRule.onNodeWithTag("lesson_entry_7").performScrollTo().performClick()
        composeRule.onNodeWithTag("edit_remove").performScrollTo().performClick()
        assertEquals(7, removed)

        composeRule.onNodeWithText("Left out: 2 lines, such as headings").performScrollTo().performClick()
        composeRule.onNodeWithText("A. Answer these questions.").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("lesson_use_left_out").performScrollTo().performClick()
        assertEquals(1, usedLeftOut)
        composeRule.onNodeWithTag("lesson_save").performClick()
        assertEquals(1, saves)
    }

    @Test
    fun theHeadingIsTheListOfKindsAndIsGoldWhenMithuIsNotSure() {
        showLesson(mixed.copy(parts = listOf(LessonPart(StudyQuestionType.DICTATION.name, listOf("x"), listOf(LessonEntry(1, "cat", ""), LessonEntry(2, "dog", "")), isUnsure = true))))
        composeRule.onNodeWithText("What are these?").assertIsDisplayed()
        composeRule.onNodeWithTag("lesson_kind_0").performClick()
        choose("Poem")
        assertEquals(0 to PlanTarget.POEM, changedKind)
    }

    @Test
    fun withoutAPlaceNothingIsSavedAndANewChapterCanBeNamed() {
        showLesson(mixed.copy(place = null))
        composeRule.onNodeWithTag("lesson_save").performClick()
        assertEquals(0, saves)
        composeRule.onNodeWithText("Choose the book and chapter first.").assertIsDisplayed()
        composeRule.onNodeWithTag("lesson_place").performClick()
        choose("English, a new chapter")
        composeRule.onNodeWithTag("new_chapter_name_input").performTextInput(" Rhymes ")
        composeRule.onNodeWithTag("confirm_name").performClick()
        assertEquals(newChapter to "Rhymes", chosenPlace)
        composeRule.runOnIdle { lesson = lesson.copy(place = newChapter, newChapterTitle = "Rhymes") }
        composeRule.onNodeWithText("English, Rhymes").assertIsDisplayed()
    }

    @Test
    fun leavingWithChangesAsksFirstAndAnEmptyPageSaysWhatToDo() {
        showLesson(mixed.copy(hasChanges = true))
        composeRule.onNodeWithTag("page_back").performClick()
        assertEquals(0, leaves)
        composeRule.onNodeWithText("Leave").performClick()
        assertEquals(1, leaves)

        composeRule.runOnIdle { lesson = mixed.copy(parts = emptyList()) }
        composeRule.onNodeWithText("Nothing to practise here").assertIsDisplayed()
        composeRule.onAllNodesWithTag("lesson_save").assertCountEquals(0)
    }

    @Test
    fun aSavedPoemStaysAPoemAndCanBeRenamed() {
        showLesson(LessonUiState(isLoading = false, isSaved = true, parts = listOf(LessonPart(PlanTarget.POEM, emptyList(), listOf(LessonEntry(1, "Twinkle twinkle little star\nHow I wonder what you are", "Twinkle")))), places = listOf(tree), place = tree))
        composeRule.onAllNodesWithTag("lesson_save").assertCountEquals(0) // nothing to save yet
        composeRule.onNodeWithTag("lesson_entry_1").performClick()
        composeRule.onAllNodesWithTag("edit_remove").assertCountEquals(0)
        composeRule.onNodeWithTag("edit_answer").performTextReplacement("The star")
        composeRule.onNodeWithTag("edit_done").performScrollTo().performClick()
        assertEquals("The star", changed?.third)
    }

    private fun drawnPage(): Bitmap {
        val page = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
        Canvas(page).apply {
            drawColor(Color.WHITE)
            val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f }
            repeat(8) { drawText("${it + 1}. The tree gives us ________ .", 90f, 180f + it * 110f, ink) }
        }
        return page
    }

    @Test
    fun aCornerMakesTheFrameSmallerAndTheMiddleMovesIt() {
        val page = drawnPage()
        val area = NormalizedCropRect(0.1f, 0.1f, 0.9f, 0.8f)
        var state by mutableStateOf(PhotoUiState(bitmap = page, status = PhotoStatus.FOUND, area = area, count = 2))
        var reads = 0
        var turns = 0
        var aloud = 0
        composeRule.setContent {
            BolBuddyTheme { PhotoScreen(state, onChangeArea = { state = state.copy(area = it) }, onTurn = { turns++ }, onRead = { reads++ }, onReadAloud = { aloud++ }, onBack = {}) }
        }
        /** Where a point of the photo is on the screen: it is fitted into the middle. */
        fun drag(from: Offset, to: Offset) = composeRule.onNodeWithTag("photo_frame").performTouchInput {
            val scale = minOf(width / 900f, height / 1200f)
            fun place(at: Offset) = Offset(width / 2 + (at.x - 0.5f) * 900 * scale, height / 2 + (at.y - 0.5f) * 1200 * scale)
            swipe(place(from), place(to), 400)
        }
        drag(Offset(0.9f, 0.8f), Offset(0.7f, 0.5f))
        val smaller = state.area
        assertTrue("$smaller", smaller.right in 0.68f..0.76f && smaller.bottom in 0.48f..0.56f && smaller.left == area.left && smaller.top == area.top)
        drag(Offset(0.4f, 0.3f), Offset(0.5f, 0.5f))
        val moved = state.area
        assertTrue("$moved", moved.left > smaller.left && moved.top > smaller.top)
        assertEquals(smaller.right - smaller.left, moved.right - moved.left, 0.01f)
        composeRule.onNodeWithTag("photo_turn").performClick()
        composeRule.onNodeWithTag("photo_read").performClick()
        assertEquals(1 to 1, reads to turns)

        composeRule.runOnIdle { state = state.copy(status = PhotoStatus.NOTHING_FOUND) }
        composeRule.onNodeWithText("I see no writing").assertIsDisplayed()
        composeRule.onNodeWithText("Leave this page out").performClick() // the first of two
        assertEquals(2, reads)
        composeRule.onAllNodesWithTag("photo_read").assertCountEquals(0)
        composeRule.onNodeWithTag("photo_read_aloud").performClick()
        assertEquals(1, aloud)
        composeRule.runOnIdle { state = PhotoUiState(status = PhotoStatus.CANNOT_OPEN) }
        composeRule.onNodeWithText("This photo does not open").assertIsDisplayed()
        composeRule.onAllNodesWithTag("photo_read_aloud").assertCountEquals(0)
    }

    @Test
    fun thePagesOfAPdfAreChosenByTheirPictures() {
        val page = drawnPage()
        var state by mutableStateOf(PdfUiState())
        val toggled = mutableListOf<Int>()
        var reads = 0
        var leaves = 0
        composeRule.setContent {
            BolBuddyTheme {
                PdfScreen(state, preview = { if (it == "broken") error("broken") else page }, onToggle = { toggled += it }, onRead = { reads++ }, onBack = { leaves++ })
            }
        }
        composeRule.onNodeWithText("Mithu is looking…").assertIsDisplayed()

        composeRule.runOnIdle { state = PdfUiState(listOf("a", "broken") + List(20) { "$it" }) }
        composeRule.onNodeWithText("Which pages?").assertIsDisplayed()
        composeRule.onAllNodesWithTag("pdf_read").assertCountEquals(0)
        composeRule.onNodeWithTag("pdf_page_2").assertIsOff().performClick()
        composeRule.runOnIdle { state = state.copy(chosen = setOf(1)) }
        composeRule.onNodeWithTag("pdf_page_2").assertIsOn()
        composeRule.onNodeWithText("Open 1 page").performClick()
        assertEquals(1, reads)

        composeRule.runOnIdle { state = state.copy(chosen = (1..10).toSet()) }
        composeRule.onNodeWithTag("pdf_page_1").assertIsNotEnabled()
        composeRule.onNodeWithTag("pdf_page_2").assertIsEnabled().performClick()
        composeRule.onNodeWithText("Open 10 pages").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf_pages").performScrollToIndex(21)
        composeRule.onNodeWithTag("pdf_page_22").assertIsDisplayed()
        assertEquals(listOf(1, 1), toggled)

        composeRule.runOnIdle { state = PdfUiState(cannotOpen = true) }
        composeRule.onNodeWithText("This PDF does not open").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf_back").performClick()
        assertEquals(1, leaves)
    }

    private var speak by mutableStateOf(SpeakUiState())
    private val calls = mutableListOf<String>()

    private fun showSpeak(photo: (@Composable (Modifier) -> Unit)? = null) = composeRule.setContent {
        BolBuddyTheme {
            SpeakScreen(
                uiState = speak,
                voicePacks = VoicePackState(isLoading = false, englishStatus = ModelPackStatus.Ready(File("en"))),
                onChooseKind = { speak = speak.copy(kind = it) },
                onChooseLanguage = { speak = speak.copy(languageTag = it) },
                onMicTap = { calls += "mic" },
                onStopListening = {},
                onNextTurn = { calls += "next" },
                onSayTurnAgain = { calls += "turn again" },
                onStartAgain = { calls += "again" },
                onDone = { calls += "done" },
                onDownloadHindi = {},
                onCancelHindi = {},
                onBack = { calls += "back" },
                initialPermissionGrantedOverride = true,
                photo = photo,
            )
        }
    }

    @Test
    fun speakingHasOneListThatStartsWithMithuWorkingItOut() {
        showSpeak()
        composeRule.onNodeWithTag("speak_kind").performClick()
        choose("Dictation")
        composeRule.onNodeWithText("Say the words one after the other.").assertIsDisplayed()
        composeRule.onAllNodesWithTag("speak_done").assertCountEquals(0)
        composeRule.runOnIdle { speak = speak.copy(said = listOf("branch", "farmer"), saying = "sum", isListening = true, loudness = 0.5f) }
        composeRule.onNodeWithText("branch\nfarmer\nsum").assertIsDisplayed()
        composeRule.onNodeWithTag("speak_done").performClick()
        composeRule.onNodeWithTag("mic_button").performClick()
        assertEquals(listOf("done", "mic"), calls)

        composeRule.onNodeWithTag("speak_language").performScrollTo().performClick()
        choose("हिंदी")
        composeRule.onAllNodesWithTag("mic_button").assertCountEquals(0) // the Hindi voice is not on the phone
        composeRule.onNodeWithTag("speak_language").assertIsDisplayed() // and there is a way back
    }

    @Test
    fun blanksAreReadAllAtOnceAndAGapIsTappedLater() {
        speak = SpeakUiState(kind = StudyQuestionType.FILL_BLANK.name)
        showSpeak()
        composeRule.onNodeWithText("Read all the sentences, one after the other. After a sentence you can say its missing word, or say “blank” for the gap. Or tap the gaps afterwards.").assertIsDisplayed()
        composeRule.runOnIdle { speak = speak.copy(said = listOf("The sun rises in the east.", "Water boils at 100 degrees.")) }
        composeRule.onAllNodesWithTag("speak_next").assertCountEquals(0) // no turns: everything at once
        composeRule.onNodeWithTag("speak_done").assertIsDisplayed()
    }

    @Test
    fun aBlankWhoseGapWasNotFoundIsMarkedWithOneTap() {
        val unplaced = LessonPart(StudyQuestionType.FILL_BLANK.name, listOf("x"), listOf(LessonEntry(1, "The sun rises in the east.", "eat")))
        showLesson(mixed.copy(parts = listOf(unplaced)))
        composeRule.onNodeWithText("Tap the missing word").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("east").performScrollTo().performClick()
        assertEquals(Triple(1, "The sun rises in the ____.", "east"), changed)
    }

    @Test
    fun aNotebookIsReadAloudInTurnsWithThePhotoAbove() {
        val page = drawnPage()
        val opened = mutableListOf<Pair<String, Int>>()
        val reader = object : PhotoReader {
            override suspend fun open(uri: String, turnedBy: Int): Photo {
                opened += uri to turnedBy
                check(uri != "broken")
                return Photo(page)
            }

            override suspend fun findLines(photo: Photo) = error("a notebook is not scanned")
        }
        speak = SpeakUiState(kind = StudyQuestionType.QA.name)
        showSpeak { NotebookPhotos(listOf("first", "broken"), 90, reader, it) }
        composeRule.onNodeWithText("Say question 1.").assertIsDisplayed()
        composeRule.onNodeWithTag("notebook_photo").assertIsDisplayed()
        composeRule.onAllNodesWithTag("speak_next").assertCountEquals(0)

        composeRule.runOnIdle { speak = speak.copy(said = listOf("What does", "the tree give us"), isListening = true, loudness = 0.4f) }
        composeRule.onNodeWithText("What does the tree give us").assertIsDisplayed() // on a small phone too
        composeRule.onAllNodesWithTag("speak_done").assertCountEquals(0) // the answer comes first
        composeRule.onNodeWithText("Now the answer").performClick()
        composeRule.runOnIdle { speak = speak.copy(turns = listOf("What does the tree give us"), said = listOf("Shade")) }
        composeRule.onNodeWithText("Now say the answer to question 1.").assertIsDisplayed()
        composeRule.onNodeWithText("Shade").assertIsDisplayed()
        composeRule.onNodeWithText("Next question").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("speak_done").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("speak_turn_again").performScrollTo().performClick()
        assertEquals(listOf("next", "next", "done", "turn again"), calls)
        composeRule.runOnIdle { speak = speak.copy(turns = listOf("What does the tree give us", "Shade"), said = emptyList()) }
        composeRule.onNodeWithText("Say question 2.").assertExists()
        composeRule.onNodeWithTag("speak_done").assertIsDisplayed()

        // Bigger with two fingers, moved with one, and never out of its place.
        composeRule.onNodeWithTag("notebook_photo").performTouchInput { pinch(center, center - Offset(0f, 200f), center, center + Offset(0f, 200f)) }
        composeRule.onNodeWithTag("notebook_photo").performTouchInput { swipeUp() }
        composeRule.onNodeWithTag("photo_turn").performClick()
        composeRule.onNodeWithTag("photo_next").performClick()
        composeRule.onNodeWithText("This photo does not open").assertIsDisplayed()
        composeRule.onAllNodesWithTag("photo_next").assertCountEquals(0)
        composeRule.onNodeWithTag("photo_before").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("first" to 90, "first" to 180, "broken" to 0, "first" to 0), opened)

        // What was said is not lost by accident.
        composeRule.onNodeWithTag("page_back").performClick()
        assertFalse("back" in calls)
        composeRule.onNodeWithTag("confirm_delete").performClick()
        assertTrue("back" in calls)
    }

    @Test
    fun aPastedTextIsReadWhenThereIsOne() {
        var read: String? = null
        composeRule.setContent { BolBuddyTheme { PasteScreen(onRead = { read = it }, onBack = {}) } }
        composeRule.onAllNodesWithTag("read_text").assertCountEquals(0)
        composeRule.onNodeWithTag("paste_text").performTextInput("brave - not afraid")
        composeRule.onNodeWithTag("read_text").performClick()
        assertEquals("brave - not afraid", read)
    }
}
