package com.bolbuddy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.LessonSummary
import com.bolbuddy.core.data.PlanChoice
import com.bolbuddy.core.data.PlannedExam
import com.bolbuddy.core.data.PlannedLesson
import com.bolbuddy.core.data.StudyPlan
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeUiState
import com.bolbuddy.ui.plan.PlanAddScreen
import com.bolbuddy.ui.theme.BolBuddyTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The timetable: the week, the month with its exams, adding a lesson, and what Home makes of it. */
@RunWith(AndroidJUnit4::class)
class PlanUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val wednesday = LocalDate.of(2026, 1, 14)
    private val monday = wednesday.minusDays(2)

    private fun lesson(id: Long, weekday: Int, hour: Int, subject: String?, title: String?, target: PlanTarget, questions: Int = 8) =
        PlannedLesson(id, weekday, hour * 60, target, title, subject, questions, target.kind ?: "QA")

    private val plan = StudyPlan(
        lessons = listOf(
            lesson(1, 1, 17, "English", "The Kind Potter", PlanTarget(11)),
            lesson(2, 1, 18, null, null, PlanTarget(tableNumber = 6)),
            lesson(3, 3, 16, "English", "The Banyan Tree", PlanTarget(12, "DICTATION"), questions = 12),
            lesson(4, 3, 17, null, null, PlanTarget(tableNumber = 7)),
            lesson(5, 3, 18, "Hindi", "नदी का सफ़र", PlanTarget(13)),
            lesson(6, 6, 10, "EVS", "Food we eat", PlanTarget(14)),
        ),
        exams = listOf(PlannedExam(1, "Maths", LocalDate.of(2026, 1, 22).toEpochDay()), PlannedExam(2, "Hindi", LocalDate.of(2026, 2, 2).toEpochDay())),
        practised = setOf(monday to PlanTarget(11, "QA"), wednesday to PlanTarget(tableNumber = 7)),
    )
    private val state = HomeUiState(
        selectedTab = HomeTab.PLAN,
        profile = KidProfileEntity(id = 1, name = "Aarav", activeClass = "Class 4"),
        allSubjects = listOf("English", "Hindi", "Maths", "EVS").mapIndexed { i, name -> SubjectEntity(i + 1L, 1, name, "en", "Class 4") },
        lessons = listOf(LessonSummary(11, "The Kind Potter", "English", 8, "QA", null)),
        today = wednesday,
        plan = plan,
    )

    @Test
    fun theWeekShowsWhatIsPlannedAndWhatIsDone() {
        val voice = FakeVoice(TtsVoiceAvailability.READY)
        val asked = mutableListOf<String>()
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(
                    state,
                    ttsEngine = voice,
                    onOpenChapter = { asked += "chapter $it" },
                    onOpenTables = { asked += "tables" },
                    onAddToPlan = { topicId, weekday -> asked += "add $topicId $weekday" },
                    onRemoveFromPlan = { asked += "remove $it" },
                )
            }
        }
        composeRule.onNodeWithTag("plan_day_3").assertIsSelected().assertContentDescriptionEquals("Wednesday 14 January, 3 lessons planned")
        composeRule.onNodeWithTag("plan_picked_day").assertTextEquals("Wednesday 14, today")
        composeRule.onNodeWithTag("plan_lesson_3").assertTextContains("Dictation")
        composeRule.onNodeWithTag("plan_lesson_4").assertTextContains("Done")
        composeRule.onNodeWithTag("read_aloud_button").performClick()
        composeRule.runOnIdle {
            assertEquals(
                "Today is Wednesday. The plan says English, the table of 7, and Hindi. The next exam is Maths, on Thursday 22 January.",
                voice.spoken.single(),
            )
        }
        scrollClearOfAddButton("plan_lesson_3").performClick()
        scrollClearOfAddButton("plan_lesson_4").performClick()

        composeRule.onNodeWithTag("plan_day_7").performScrollTo().performClick()
        composeRule.onNodeWithText("Nothing planned", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("plan_add_button").performClick()

        composeRule.onNodeWithTag("plan_day_1").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_lesson_1").assertTextContains("Done")
        scrollClearOfAddButton("plan_remove_2").performClick()
        composeRule.onNodeWithText("Take out Table of 6?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_delete").performClick()
        assertEquals(listOf("chapter 12", "tables", "add null 7", "remove 2"), asked)
    }

    @Test
    fun theMonthShowsExamsAndTakesNewOnes() {
        val asked = mutableListOf<String>()
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(state, onAddExam = { subject, day -> asked += "$subject on $day" }, onRemoveExam = { asked += "remove $it" })
            }
        }
        composeRule.onNodeWithTag("plan_month").assertTextEquals("January").performClick()
        composeRule.onNodeWithTag("plan_date_22").assertContentDescriptionEquals("Thursday 22 January, 0 lessons planned, exam: Maths")
        composeRule.onNodeWithText("Thursday 22, 8 days left", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("plan_month_before").assertCountEquals(0)
        composeRule.onNodeWithTag("plan_date_13").performScrollTo().performClick()
        composeRule.onAllNodesWithTag("plan_exam_button").assertCountEquals(0) // that day is over

        composeRule.onNodeWithTag("plan_month_next").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_month_name").assertTextEquals("February 2026")
        composeRule.onNodeWithTag("plan_date_2").performClick()
        scrollClearOfAddButton("plan_exam_button").assertTextContains("Exam on Monday 2").performClick()
        composeRule.onNodeWithTag("plan_exam_subject_1").performClick()
        scrollClearOfAddButton("plan_remove_exam_2").performClick()
        composeRule.onNodeWithTag("confirm_delete").performClick()
        assertEquals(listOf("1 on 2026-02-02", "remove 2"), asked)

        composeRule.onNodeWithTag("plan_week").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_day_3").assertIsSelected() // back to today
    }

    /** The add button floats over the last lines, so a finger scrolls them a little higher. */
    private fun scrollClearOfAddButton(tag: String): SemanticsNodeInteraction {
        val node = composeRule.onNodeWithTag(tag).performScrollTo()
        composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp(startY = centerY, endY = top) }
        return node
    }

    private val choices = listOf(
        PlanChoice(11, "The Kind Potter", "English", "QA"),
        PlanChoice(12, "The Banyan Tree", "English", "QA"),
        PlanChoice(12, "The Banyan Tree", "English", "DICTATION"),
        PlanChoice(12, "The Banyan Tree", "English", "POEM"),
        PlanChoice(13, "नदी का सफ़र", "Hindi", "WORD_MEANING"),
    )

    /** Opens a dropdown and takes the option with this name. */
    private fun choose(tag: String, option: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        composeRule.onNode(hasText(option) and hasAnyAncestor(isPopup())).performScrollTo().performClick()
    }

    private data class Saved(val target: PlanTarget, val days: Set<Int>, val at: Int, val minutes: Int)

    @Test
    fun aLessonIsChosenBySubjectThenChapterThenWhat() {
        val voice = FakeVoice(TtsVoiceAvailability.READY)
        val saved = mutableListOf<Saved>()
        composeRule.setContent {
            BolBuddyTheme {
                PlanAddScreen(
                    choices = choices,
                    onSave = { target, days, at, minutes -> saved += Saved(target, days, at, minutes) },
                    onBack = {},
                    planned = plan.lessons,
                    startTopicId = 12,
                    startTable = 7,
                    ttsEngine = voice,
                )
            }
        }
        fun shows(tag: String, text: String) = composeRule.onNode(hasText(text) and hasAnyAncestor(hasTestTag(tag))).assertExists()
        shows("plan_subject", "English")
        shows("plan_chapter", "The Banyan Tree")
        shows("plan_what", "Everything")
        composeRule.onNodeWithTag("plan_save_button").performClick() // no day yet: Mithu says so, nothing is saved
        composeRule.runOnIdle { assertEquals("Pick at least one day." to 0, voice.spoken.single() to saved.size) }

        choose("plan_what", "Dictation")
        repeat(2) { composeRule.onNodeWithTag("plan_longer").performScrollTo().performClick() }
        composeRule.onNodeWithTag("plan_shorter").performClick()
        composeRule.onNodeWithTag("plan_length").assertTextEquals("25 minutes")
        composeRule.onNodeWithTag("plan_weekday_1").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_weekday_6").performClick().assertIsOn()
        composeRule.onNodeWithTag("plan_summary").assertTextContains("for 25 minutes, every Monday and Saturday.", substring = true)
        composeRule.onNodeWithTag("plan_save_button").performClick()

        choose("plan_subject", "हिंदी")
        shows("plan_chapter", "नदी का सफ़र") // the chapters and the work follow the subject
        shows("plan_what", "Word meanings")
        composeRule.onNodeWithTag("plan_save_button").performClick()
        choose("plan_subject", "Tables")
        shows("plan_table", "Table of 7")
        composeRule.onNodeWithTag("plan_save_button").performClick()
        assertEquals(
            listOf(PlanTarget(12, "DICTATION"), PlanTarget(13), PlanTarget(tableNumber = 7)).map { Saved(it, setOf(1, 6), 17 * 60, 25) },
            saved,
        )
    }

    @Test
    fun aLessonAtTheSameTimeAsAnotherIsPointedOut() {
        val other = plan.lessons.first { it.weekday == 3 }
        composeRule.setContent {
            BolBuddyTheme {
                PlanAddScreen(choices, { _, _, _, _ -> }, onBack = {}, planned = listOf(other.copy(minuteOfDay = 17 * 60 + 10)), startTopicId = 11)
            }
        }
        composeRule.onNodeWithTag("plan_weekday_2").performScrollTo().performClick()
        composeRule.onNode(hasText("is at the same time", substring = true)).assertDoesNotExist()
        composeRule.onNodeWithTag("plan_weekday_3").performClick()
        composeRule.onNodeWithTag("plan_summary").assertTextContains("is at the same time", substring = true)
    }

    @Test
    fun withNothingSavedOnlyTablesCanBePlanned() {
        composeRule.setContent { BolBuddyTheme { PlanAddScreen(emptyList(), { _, _, _, _ -> }, onBack = {}, startWeekday = 5) } }
        composeRule.onNodeWithTag("plan_table").assertIsDisplayed()
        composeRule.onNodeWithText("Add questions, words or a poem", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("plan_weekday_5").performScrollTo().assertIsOn()
    }

    @Test
    fun homeOpensTodaysPlanAndMovesWhatIsDoneToTheEnd() {
        var started: PlanTarget? = null
        var shown by mutableStateOf(state.copy(selectedTab = HomeTab.HOME))
        composeRule.setContent { BolBuddyTheme { HomeScreen(shown, onStartPlanned = { target, _ -> started = target }) } }
        composeRule.onNodeWithTag("home_title").assertTextEquals("Two books to open today")
        composeRule.onNodeWithText("12 words to spell", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("home_start_button").performClick()
        assertEquals(PlanTarget(12, "DICTATION"), started)

        val all = plan.practised + setOf(wednesday to PlanTarget(12, "DICTATION"), wednesday to PlanTarget(13, "QA"))
        shown = shown.copy(plan = plan.copy(practised = all))
        composeRule.onNodeWithTag("home_title").assertTextEquals("All done for today!")

        shown = shown.copy(today = wednesday.plusDays(1)) // nothing planned on Thursday
        composeRule.onNodeWithTag("home_title").assertTextEquals("Two books to open today")
        composeRule.onNodeWithText("The Kind Potter").assertIsDisplayed()
        shown = shown.copy(plan = null)
        composeRule.onAllNodesWithTag("home_book_0").assertCountEquals(0)
    }

    @Test
    fun inHindiAndOnASmallPhoneWithLargeTextEverythingCanBeReached() {
        var added = false
        composeRule.setContent { InHindi { HomeScreen(state, onAddToPlan = { _, _ -> added = true }) } }
        composeRule.onNodeWithTag("plan_picked_day").assertTextEquals("बुधवार 14, आज")
        composeRule.onNodeWithTag("plan_month").assertTextEquals("जनवरी").performClick()
        composeRule.onNodeWithTag("plan_add_button").performClick()
        assertTrue(added)
    }

    @Test
    fun onASmallPhoneWithVeryLargeTextALessonCanStillBeAdded() {
        var saved = false
        composeRule.setContent {
            InHindi {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                    Box(Modifier.requiredSize(320.dp, 560.dp)) {
                        PlanAddScreen(choices, { _, _, _, _ -> saved = true }, onBack = {}, startTopicId = 12, startWeekday = 1)
                    }
                }
            }
        }
        composeRule.onNodeWithTag("plan_starts").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("plan_save_button").assertIsDisplayed().performClick()
        assertTrue(saved)
    }
}
