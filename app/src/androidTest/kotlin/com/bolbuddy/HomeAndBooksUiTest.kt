package com.bolbuddy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.LessonSummary
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.PracticeSessionEntity
import com.bolbuddy.core.data.SubjectBook
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeUiState
import com.bolbuddy.ui.home.SubjectsDrillLevel
import com.bolbuddy.ui.theme.BolBuddyTheme
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The redesigned `Home` and `Books` pages: what a child sees and can tap, with and without saved work. */
@RunWith(AndroidJUnit4::class)
class HomeAndBooksUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val home = HomeUiState(
        profile = KidProfileEntity(id = 1, name = "Aarav", activeClass = "Class 4", highestClass = "Class 4"),
        allSubjects = listOf(
            SubjectEntity(1, 1, "English", "en", "Class 4"),
            SubjectEntity(2, 1, "Hindi", "hi", "Class 4"),
            SubjectEntity(3, 1, "Maths", "en", "Class 4"),
            SubjectEntity(4, 1, "EVS", "en", "Class 4"),
            SubjectEntity(5, 1, "English", "en", "Class 3"),
        ),
        lessons = listOf(
            LessonSummary(11, "The Banyan Tree", "English", 8, "QA", null),
            LessonSummary(12, "नदी का सफ़र", "Hindi", 6, "WORD_MEANING", 72),
        ),
        masteredTableNumbers = (2..6).toSet(),
        sessionToFix = PracticeSessionEntity(
            1, 1, null, PracticeDataRepository.MODE_TABLES, "Table of 6", 5, 1, false,
            System.currentTimeMillis() - 86_400_000L,
        ),
    )
    private val thisYear = home.copy(
        selectedTab = HomeTab.BOOKS,
        books = listOf(5, 7, 10, 0).mapIndexed { index, chapters -> SubjectBook(home.allSubjects[index], chapters, 1) },
    )

    @Test
    fun homeOpensOneBookAtATimeAndStartsTheRightWork() {
        val started = mutableListOf<String>()
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(
                    uiState = home,
                    onStartLesson = { started += "lesson $it" },
                    onStartTable = { started += "table $it" },
                    onOpenTables = { started += "tables from $it" },
                    onFixMissed = { started += "fix" },
                )
            }
        }

        composeRule.onNodeWithText("Aarav, Class 4").assertIsDisplayed()
        composeRule.onNodeWithText("Three books to open today").assertIsDisplayed()
        composeRule.onNodeWithText("8 questions and answers").assertIsDisplayed()
        composeRule.onNodeWithText("New").assertIsDisplayed()
        composeRule.onNodeWithText("72%").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("home_start_button").assertCountEquals(1)
        composeRule.onNodeWithTag("home_start_button").performClick()

        composeRule.onNodeWithText("Table of 7").performClick()
        composeRule.onAllNodesWithTag("home_start_button").assertCountEquals(1)
        composeRule.onNodeWithTag("home_start_button").performScrollTo().performClick()

        composeRule.onNodeWithText("Table of 7").performClick()
        composeRule.onAllNodesWithTag("home_start_button").assertCountEquals(0)
        composeRule.onNodeWithTag("home_tables_card").performScrollTo().performClick()
        composeRule.onNodeWithText("Fix 5 mistakes").performScrollTo().performClick()

        assertEquals(listOf("lesson 11", "table 7", "tables from Home", "fix"), started)
    }

    @Test
    fun homeWithNothingLeftToDoSaysWhatToDoNextAndHidesTheMistakesCard() {
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(home.copy(lessons = emptyList(), masteredTableNumbers = (2..20).toSet(), sessionToFix = null))
            }
        }
        composeRule.onNodeWithText("Add a lesson to open today").assertIsDisplayed()
        composeRule.onAllNodesWithTag("home_start_button").assertCountEquals(0)
        composeRule.onAllNodesWithTag("home_fix_card").assertCountEquals(0)
        composeRule.onNodeWithTag("home_tables_card").assertIsDisplayed()
    }

    @Test
    fun homeShowsNoWrongNumbersWhileTheSavedWorkIsStillLoading() {
        composeRule.setContent { BolBuddyTheme { HomeScreen(home.copy(lessons = null)) } }
        composeRule.onNodeWithText("Aarav, Class 4").assertIsDisplayed()
        composeRule.onAllNodesWithTag("home_book_0").assertCountEquals(0)
        composeRule.onNodeWithText("One book to open today").assertDoesNotExist()
    }

    @Test
    fun booksShowChaptersAndPastClassesStayBehindTheMenu() {
        var opened = 0L
        composeRule.setContent {
            BolBuddyTheme {
                var state by remember { mutableStateOf(thisYear) }
                HomeScreen(
                    uiState = state,
                    onOpenSubject = { opened = it },
                    onViewClass = { label ->
                        state = state.copy(
                            viewedClass = label,
                            books = listOf(
                                SubjectBook(home.allSubjects[4], chapterCount = 3, learntChapterCount = 1),
                                SubjectBook(home.allSubjects[4].copy(id = 6, name = "EVS"), 2, 2),
                            ),
                        )
                    },
                )
            }
        }
        composeRule.onNodeWithText("Aarav's books").assertIsDisplayed()
        composeRule.onNodeWithText("5 chapters").assertIsDisplayed()
        composeRule.onNodeWithText("हिंदी").assertIsDisplayed()
        composeRule.onNodeWithText("No chapters yet").assertExists()
        composeRule.onNodeWithTag("subject_card_1").performClick()
        assertEquals(1L, opened)

        composeRule.onNodeWithTag("class_menu_button").performClick()
        composeRule.onNodeWithText("This year").assertIsDisplayed()
        composeRule.onNodeWithTag("class_menu_item_3").performClick()
        composeRule.onNodeWithText("Old books stay here, so you can go back and revise.").assertIsDisplayed()
        composeRule.onNodeWithText("2 chapters left").assertIsDisplayed()
        composeRule.onNodeWithText("All chapters done").assertIsDisplayed()
        composeRule.onAllNodesWithTag("add_subject_btn").assertCountEquals(0)
    }

    @Test
    fun addingABookAsksTheParentFirstWhenTheLockIsOn() {
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(thisYear.copy(books = emptyList(), preferences = home.preferences.copy(parentLockEnabled = true)))
            }
        }
        composeRule.onNodeWithTag("add_subject_btn").performClick()
        composeRule.onNodeWithText("Solve to unlock: Add a book").assertIsDisplayed()
    }

    @Test
    fun speakerReadsThePageAndASecondPressStopsIt() {
        val voice = FakeVoice(TtsVoiceAvailability.READY)
        composeRule.setContent { BolBuddyTheme { HomeScreen(home, ttsEngine = voice) } }
        composeRule.onNodeWithTag("read_aloud_button").performClick()
        composeRule.onNodeWithTag("mithu_says").assertIsDisplayed()
        composeRule.runOnIdle {
            assertTrue(voice.spoken.single().contains("English, the table of 7, and Hindi"))
            assertEquals("en", voice.language)
        }
        composeRule.onNodeWithTag("read_aloud_button").performClick()
        composeRule.onAllNodesWithTag("mithu_says").assertCountEquals(0)
        composeRule.runOnIdle { assertTrue(voice.wasCancelled) }
    }

    @Test
    fun phoneWithoutAVoiceSaysHowToGetOne() {
        composeRule.setContent {
            BolBuddyTheme { HomeScreen(thisYear, ttsEngine = FakeVoice(TtsVoiceAvailability.MISSING_VOICE_DATA)) }
        }
        composeRule.onNodeWithTag("read_aloud_button").performClick()
        composeRule.onNodeWithText("Text-to-speech", substring = true).assertIsDisplayed()
    }

    @Test
    fun everythingCanBeReachedOnASmallPhoneWithVeryLargeText() {
        var started = false
        composeRule.setContent {
            BolBuddyTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                    Box(Modifier.requiredSize(320.dp, 560.dp)) {
                        var tab by remember { mutableStateOf(HomeTab.HOME) }
                        HomeScreen(
                            uiState = (if (tab == HomeTab.HOME) home else thisYear).copy(selectedTab = tab),
                            onSelectTab = { tab = it },
                            onStartLesson = { started = true },
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithTag("home_start_button").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(started)
        composeRule.onNodeWithTag("home_fix_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_books").performClick()
        composeRule.onNodeWithTag("class_menu_button").assertIsDisplayed()
        composeRule.onNodeWithTag("books_tables_slate").assertExists()
    }

    @Test
    fun insideABookTheOldPagesStillOpenWithTheTopBar() {
        composeRule.setContent {
            BolBuddyTheme {
                var state by remember {
                    mutableStateOf(thisYear.copy(subjectsDrillLevel = SubjectsDrillLevel.SUBJECT_CHAPTERS, selectedSubjectId = 1))
                }
                HomeScreen(
                    uiState = state,
                    onBackToSubjectsGrid = { state = state.copy(subjectsDrillLevel = SubjectsDrillLevel.SUBJECTS_GRID) },
                )
            }
        }
        composeRule.onNodeWithTag("stars_value").assertIsDisplayed()
        composeRule.onNodeWithTag("within_subject_back_btn").assertIsDisplayed()
        composeRule.onAllNodesWithTag("books_title").assertCountEquals(0)
        composeRule.onNodeWithTag("nav_tab_books").performClick()
        composeRule.onNodeWithTag("books_title").assertIsDisplayed()
    }

    private class FakeVoice(private val availability: TtsVoiceAvailability) : TtsEngine {
        val spoken = mutableListOf<String>()
        var language = ""
        var wasCancelled = false

        override suspend fun checkAvailability(languageTag: String) = availability

        override suspend fun speak(text: String, languageTag: String) {
            spoken += text
            language = languageTag
            try {
                awaitCancellation()
            } finally {
                wasCancelled = true
            }
        }

        override fun stop() = Unit
        override fun release() = Unit
    }
}
