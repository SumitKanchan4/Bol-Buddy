package com.bolbuddy

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.data.BookEntity
import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.ChapterSummary
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.PlannedExam
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.PoemWithScore
import com.bolbuddy.core.data.QuestionGroup
import com.bolbuddy.core.data.StudyPlan
import com.bolbuddy.core.data.SubjectBook
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeUiState
import com.bolbuddy.ui.home.SubjectsDrillLevel
import com.bolbuddy.ui.theme.BolBuddyTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The pages inside `Books`: one book, one chapter and the tables. */
@RunWith(AndroidJUnit4::class)
class BookPagesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val now = System.currentTimeMillis()
    private val book = HomeUiState(
        selectedTab = HomeTab.BOOKS,
        subjectsDrillLevel = SubjectsDrillLevel.SUBJECT_CHAPTERS,
        selectedSubjectId = 1,
        profile = KidProfileEntity(id = 1, name = "Aarav", activeClass = "Class 4"),
        allSubjects = listOf(SubjectEntity(1, 1, "English", "en", "Class 4"), SubjectEntity(3, 1, "Maths", "en", "Class 4")),
        chapters = listOf(Chapter(11, 1, "The Kind Potter"), Chapter(12, 1, "The Banyan Tree"), Chapter(13, 1, "Night at the Station")),
        subjectChapters = listOf(
            ChapterSummary(11, "The Kind Potter", 28, 0, 24, true, now - DateUtils.DAY_IN_MILLIS, practiceCount = 6),
            ChapterSummary(12, "The Banyan Tree", 36, 1, 21, true, now, practiceCount = 1),
            ChapterSummary(13, "Night at the Station", 0, 0, 0, false, null),
        ),
        masteredTableNumbers = setOf(2, 3, 4, 5, 10),
    )
    private val poem = PoemItemEntity(7, 1, 12, "Rain", "Rain on the green grass\n\nAnd rain on the tree", "en", "MANUAL", 0)
    private val chapter = book.copy(
        subjectsDrillLevel = SubjectsDrillLevel.CHAPTER_DETAIL,
        selectedChapterId = 12,
        openChapterQuestions = listOf(
            QuestionGroup("QA", 8, 8, 5, 72),
            QuestionGroup("FILL_BLANK", 6, 6, 5, 83),
            QuestionGroup("WORD_MEANING", 10, 0, 0, null),
        ),
        openChapterPoems = listOf(PoemWithScore(poem, 100)),
    )
    private val tables = book.copy(subjectsDrillLevel = SubjectsDrillLevel.TABLES)

    @Test
    fun bookListsItsChaptersWithWhatIsLearntAndWhereTheChildStopped() {
        val voice = FakeVoice(TtsVoiceAvailability.READY)
        var opened = 0L
        var mixed = ""
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(book, ttsEngine = voice, onOpenChapter = { opened = it }, onPracticeSubjectMix = { mixed = it.name })
            }
        }
        composeRule.onNodeWithTag("page_title").assertTextEquals("English")
        composeRule.onNodeWithTag("chapter_line_1").assertTextContains("Done 6 times, last: Yesterday")
            .assertContentDescriptionEquals("85 percent learnt")
        composeRule.onNodeWithTag("chapter_line_2").assertTextContains("Done 1 time, last: Today")
        composeRule.onNodeWithTag("practice_status").assertTextContains("69%").assertTextContains("Done 7 times, last: Today")
        composeRule.onNodeWithTag("chapter_line_3").assertTextContains("Nothing added yet").assertContentDescriptionEquals("New")

        composeRule.onNodeWithTag("read_aloud_button").performClick()
        composeRule.runOnIdle {
            assertEquals("English has 3 chapters. The yellow one is where you stopped.", voice.spoken.single())
        }
        composeRule.onNodeWithTag("subject_mix_button").performClick()
        assertEquals("English", mixed)
        composeRule.onNodeWithTag("chapter_line_2").performScrollTo().performTouchInput { click(centerLeft + Offset(40f, 0f)) } // beside the add button
        assertEquals(12L, opened)
    }

    @Test
    fun theExamShowsItsDaysAndWhatIsLearntOnTheCoverAndInTheSubject() {
        val asked = mutableListOf<String>()
        val today = LocalDate.of(2026, 1, 14)
        val exams = listOf(
            PlannedExam(5, "English", today.minusDays(1).toEpochDay(), 1),
            PlannedExam(6, "English", today.plusDays(8).toEpochDay(), 1, pickedCount = 2, chapterCount = 2, itemCount = 20, learntCount = 9),
        )
        var state by mutableStateOf(book.copy(today = today, plan = StudyPlan(exams = exams)))
        composeRule.setContent { BolBuddyTheme { HomeScreen(state, onOpenExam = { examId, subjectId, _ -> asked += "$examId $subjectId" }) } }
        composeRule.onNodeWithTag("subject_exam").assertIsDisplayed()
            .assertTextContains("Exam in 8 days").assertTextContains("2 chapters, 45% learnt").performClick()

        state = state.copy(selectedSubjectId = 3) // no exam in Maths yet
        composeRule.onAllNodesWithTag("subject_exam").assertCountEquals(0)
        composeRule.onNodeWithTag("subject_menu").performClick()
        composeRule.onNodeWithTag("subject_add_exam").performClick()
        assertEquals(listOf("6 1", "null 3"), asked)

        state = state.copy(subjectsDrillLevel = SubjectsDrillLevel.SUBJECTS_GRID, books = state.allSubjects.map { SubjectBook(it, 3, 1) })
        composeRule.onNodeWithTag("subject_card_1").assertTextContains("Exam in 8 days")
        composeRule.onNode(hasText("Exam in", substring = true) and hasTestTag("subject_card_3")).assertDoesNotExist()
    }

    @Test
    fun aSubjectWithSeveralBooksShowsThemOnAShelfAndOpensOne() {
        var state by mutableStateOf(
            book.copy(
                allSubjects = listOf(SubjectEntity(1, 1, "Science", "en", "Class 10")),
                subjectBooks = listOf(BookEntity(21, 1, "Physics"), BookEntity(22, 1, "Chemistry"), BookEntity(23, 1, "Biology and the living world")),
                subjectChapters = book.subjectChapters!!.mapIndexed { index, chapter -> chapter.copy(bookId = if (index == 0) 22 else 21) },
            ),
        )
        val changes = mutableListOf<Any?>()
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(
                    uiState = state,
                    onOpenBook = { state = state.copy(selectedBookId = it) },
                    onAddBook = { subject, title, first -> changes.add(listOf(subject, title, first)) },
                    onRenameBook = { id, title -> changes += id to title },
                    onDeleteBook = { changes += it },
                )
            }
        }
        composeRule.onNodeWithTag("book_0").assertIsSelected()
        composeRule.onNodeWithTag("chapter_line_2").assertTextContains("Night at the Station")
        composeRule.onNodeWithTag("book_1").performClick().assertIsSelected()
        composeRule.onNodeWithTag("chapter_line_1").assertTextContains("The Kind Potter")
        composeRule.onAllNodesWithTag("chapter_line_2").assertCountEquals(0)

        composeRule.onNodeWithTag("shelf_add_book").performScrollTo().performClick()
        composeRule.onAllNodesWithTag("first_book_name_input").assertCountEquals(0) // the others have names already
        composeRule.onNodeWithTag("book_name_input").performTextInput("Lab manual ")
        composeRule.onNodeWithTag("confirm_name").performClick()

        composeRule.onNodeWithTag("subject_menu").performClick()
        composeRule.onNodeWithTag("rename_book").performClick()
        composeRule.onNodeWithTag("rename_input").performTextReplacement("physics")
        composeRule.onNodeWithTag("confirm_name").assertIsNotEnabled() // the other book has this name
        composeRule.onNodeWithTag("rename_input").performTextReplacement("Chemistry 1")
        composeRule.onNodeWithTag("confirm_name").performClick()

        composeRule.onNodeWithTag("subject_menu").performClick()
        composeRule.onNodeWithTag("delete_book").performClick()
        composeRule.onNodeWithText("Delete “Chemistry”?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_delete").performClick()
        assertEquals(listOf<Any?>(listOf(1L, "Lab manual", null), 22L to "Chemistry 1", 22L), changes)
    }

    @Test
    fun aSubjectAndAChapterCanBeRenamedButNotLikeTheirNeighbours() {
        val changes = mutableListOf<Any>()
        var state by mutableStateOf(book)
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(
                    state,
                    onRenameSubject = { id, name -> changes += id to name },
                    onDeleteSubject = { changes += it },
                    onRenameChapter = { id, title -> changes += id to title },
                )
            }
        }
        composeRule.onNodeWithTag("subject_menu").performClick()
        composeRule.onNodeWithTag("rename_subject").performClick()
        composeRule.onNodeWithTag("rename_input").performTextReplacement("maths ")
        composeRule.onNodeWithText("This name is already used. Choose another one.").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_name").assertIsNotEnabled()
        composeRule.onNodeWithTag("rename_input").performTextReplacement("English Reader ")
        composeRule.onNodeWithTag("confirm_name").performClick()

        composeRule.onNodeWithTag("subject_menu").performClick()
        composeRule.onNodeWithTag("delete_subject").performClick()
        composeRule.onNodeWithText("Delete “English”?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_delete").performClick()

        state = chapter
        composeRule.onNodeWithTag("chapter_menu").performClick()
        composeRule.onNodeWithTag("rename_chapter").performClick()
        composeRule.onNodeWithTag("rename_input").performTextReplacement("The Kind Potter")
        composeRule.onNodeWithTag("confirm_name").assertIsNotEnabled()
        composeRule.onNodeWithTag("rename_input").performTextReplacement("The Old Banyan")
        composeRule.onNodeWithTag("confirm_name").performClick()
        assertEquals(listOf<Any>(1L to "English Reader", 1L, 12L to "The Old Banyan"), changes)

        // The only subject of a class stays.
        state = book.copy(allSubjects = book.allSubjects.take(1))
        composeRule.onNodeWithTag("subject_menu").performClick()
        composeRule.onNodeWithTag("rename_subject").assertIsDisplayed()
        composeRule.onAllNodesWithTag("delete_subject").assertCountEquals(0)
    }

    @Test
    fun theSecondBookOfASubjectAsksForTheNameOfTheFirst() {
        var added: Pair<String, String?>? = null
        composeRule.setContent { BolBuddyTheme { HomeScreen(book, onAddBook = { _, title, first -> added = title to first }) } }
        composeRule.onAllNodesWithTag("shelf_add_book").assertCountEquals(0)
        composeRule.onNodeWithTag("subject_menu").performClick()
        composeRule.onNodeWithTag("add_book").performClick()
        composeRule.onNodeWithTag("book_name_input").performTextInput("Workbook")
        composeRule.onNodeWithTag("confirm_name").assertIsNotEnabled()
        composeRule.onNodeWithTag("first_book_name_input").performTextInput("Reader")
        composeRule.onNodeWithTag("confirm_name").performClick()
        assertEquals("Workbook" to "Reader", added)
    }

    @Test
    fun emptyBookOffersOnlyAChapterToAddAndAsksTheParent() {
        val state = book.copy(subjectChapters = emptyList(), preferences = book.preferences.copy(parentLockEnabled = true))
        composeRule.setContent { BolBuddyTheme { HomeScreen(state) } }
        composeRule.onNodeWithText("No chapters yet").assertIsDisplayed()
        composeRule.onAllNodesWithTag("subject_mix_button").assertCountEquals(0)
        composeRule.onNodeWithTag("add_chapter_button").performClick()
        composeRule.onNodeWithText("Add a chapter: solve this first.").assertIsDisplayed()
    }

    @Test
    fun mathsBookLeadsToTheTables() {
        var opened = false
        composeRule.setContent {
            BolBuddyTheme { HomeScreen(book.copy(selectedSubjectId = 3, subjectChapters = emptyList()), onOpenTables = { opened = true }) }
        }
        composeRule.onNodeWithTag("books_tables_slate").performClick()
        assertTrue(opened)
    }

    @Test
    fun chapterShowsEveryWayToPractiseWithTheLastResult() {
        val voice = FakeVoice(TtsVoiceAvailability.READY)
        var type: StudyQuestionType? = null
        var recited = ""
        var learnt = 0L
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(chapter, ttsEngine = voice, onLearn = { learnt = it }, onStartStudyQuiz = { _, picked -> type = picked }, onSelectPoem = { recited = it.title })
            }
        }
        composeRule.onNodeWithText("English, chapter 2").assertIsDisplayed()
        // Mithu's bubble is one button for TalkBack, apart from the practice below its heading.
        composeRule.onNodeWithTag("learn_with_mithu").assertIsDisplayed()
            .assertContentDescriptionEquals("Learn it with Mithu. He reads, you think and listen. Nothing is checked.").performClick()
        assertEquals(12L, learnt)
        composeRule.onNodeWithText("Practise").assertIsDisplayed()
        composeRule.onNodeWithTag("practice_status").assertTextContains("Done 1 time, last: Today")
        composeRule.onNodeWithTag("practise_qa").assertTextContains("8 to say").assertTextContains("72% match")
        composeRule.onNodeWithTag("practise_fill_blank").assertTextContains("5 right")
        composeRule.onNodeWithTag("practise_word_meaning").assertTextContains("10 words").assertTextContains("New")

        composeRule.onNodeWithTag("read_aloud_button").performClick()
        composeRule.runOnIdle { assertTrue(voice.spoken.single().endsWith("Word meanings, and the poem.")) }
        composeRule.onNodeWithTag("practise_fill_blank").performScrollTo().performClick()
        assertEquals(StudyQuestionType.FILL_BLANK, type)
        composeRule.onNodeWithTag("practise_poem_7").performScrollTo().assertTextContains("Poem, 2 lines by heart")
            .assertTextContains("100%").performClick()
        assertEquals("Rain", recited)
    }

    @Test
    fun deletingAPoemOrAChapterAsksFirst() {
        var deletedPoem = 0L
        var deletedChapter = 0L
        composeRule.setContent {
            BolBuddyTheme { HomeScreen(chapter, onDeletePoem = { deletedPoem = it }, onDeleteStudyChapter = { deletedChapter = it }) }
        }
        composeRule.onNodeWithTag("chapter_menu").performClick()
        composeRule.onNodeWithTag("delete_chapter").performClick()
        composeRule.onNodeWithText("Keep it").performClick()
        assertEquals(0L, deletedChapter)

        composeRule.onNodeWithTag("chapter_menu").performClick()
        composeRule.onNodeWithTag("delete_poem_7").performClick()
        composeRule.onNodeWithText("Delete “Rain”?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_delete").performClick()
        assertEquals(7L, deletedPoem)

        composeRule.onNodeWithTag("chapter_menu").performClick()
        composeRule.onNodeWithTag("delete_chapter").performClick()
        composeRule.onNodeWithTag("confirm_delete").performClick()
        assertEquals(12L, deletedChapter)
    }

    @Test
    fun emptyChapterSaysWhatToDoAndLoadingChapterDoesNotCallItselfEmpty() {
        var state by mutableStateOf(chapter.copy(openChapterQuestions = null, openChapterPoems = null))
        composeRule.setContent { BolBuddyTheme { HomeScreen(state) } }
        composeRule.onAllNodesWithTag("chapter_add_button").assertCountEquals(0)
        composeRule.onAllNodesWithTag("read_aloud_button").assertCountEquals(0)
        state = book.copy(subjectChapters = null)
        composeRule.onAllNodesWithTag("read_aloud_button").assertCountEquals(0)

        state = chapter.copy(openChapterQuestions = emptyList(), openChapterPoems = emptyList())
        composeRule.onNodeWithText("Nothing is saved here yet", substring = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("learn_with_mithu").assertCountEquals(0) // nothing to learn yet
        composeRule.onNodeWithTag("chapter_add_button").assertTextEquals("Add to this chapter").performClick() // TalkBack reads this
        composeRule.onNodeWithTag("add_camera").assertIsDisplayed()
    }

    @Test
    fun tablesStartWithTheNextOneAndCanBeSaidInThreeWays() {
        var inOrder = 0
        val rounds = mutableListOf<Pair<Int, Int>>()
        composeRule.setContent {
            BolBuddyTheme { HomeScreen(tables, onStartTable = { inOrder = it }, onStartTableQuiz = { from, to -> rounds += from to to }) }
        }
        composeRule.onNodeWithTag("table_6").assertIsSelected() // 2 to 5 are known
        composeRule.onNodeWithTag("table_10").assertContentDescriptionEquals("Table of 10, known")
        composeRule.onNodeWithTag("table_12").assertContentDescriptionEquals("Table of 12").performClick()
        composeRule.onNodeWithTag("picked_table").performScrollTo().assertTextEquals("Say the table of 12")
        composeRule.onNodeWithTag("table_in_order").performScrollTo().performClick()
        assertEquals(12, inOrder)
        composeRule.onNodeWithTag("table_any_order").performScrollTo().performClick()
        composeRule.onNodeWithTag("table_mix").performClick()
        assertEquals(listOf(12 to 12, 2 to 12), rounds)

        composeRule.onNodeWithTag("table_2").performScrollTo().performClick()
        composeRule.onAllNodesWithTag("table_mix").assertCountEquals(0) // nothing smaller to mix with
    }

    @Test
    fun pagesAreInHindiAndBackReturnsStepByStep() {
        composeRule.setContent {
            InHindi {
                var state by remember { mutableStateOf(chapter) }
                HomeScreen(
                    uiState = state,
                    onBackToSubjectChapters = { state = book },
                    onBackToSubjectsGrid = { state = book.copy(subjectsDrillLevel = SubjectsDrillLevel.SUBJECTS_GRID) },
                )
            }
        }
        composeRule.onNodeWithText("अंग्रेज़ी, पाठ 2").assertIsDisplayed()
        composeRule.onNodeWithText("सवाल-जवाब").assertIsDisplayed()
        composeRule.onNodeWithTag("page_back").performClick()
        composeRule.onNodeWithTag("page_title").assertTextEquals("अंग्रेज़ी")
        composeRule.onNodeWithTag("page_back").performClick()
        composeRule.onNodeWithTag("books_title").assertIsDisplayed()
    }

    @Test
    fun pagesStillWorkOnASmallScreenWithVeryLargeText() {
        var state by mutableStateOf(book)
        composeRule.setContent {
            BolBuddyTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                    Box(Modifier.requiredSize(320.dp, 560.dp)) { HomeScreen(state) }
                }
            }
        }
        composeRule.onNodeWithTag("add_chapter_button").assertIsDisplayed()
        state = chapter
        composeRule.onNodeWithTag("chapter_add_button").assertIsDisplayed()
        state = tables
        composeRule.onNodeWithTag("table_4").performClick() // brings its buttons into view by itself
        composeRule.onNodeWithTag("table_mix").assertIsDisplayed()
    }
}
