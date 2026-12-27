package com.bolbuddy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.data.BookReport
import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.ItemReport
import com.bolbuddy.core.data.ItemTry
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.KindScore
import com.bolbuddy.core.data.PartReport
import com.bolbuddy.core.data.PastLesson
import com.bolbuddy.core.data.PlannedLesson
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.WeakSpot
import com.bolbuddy.core.domain.MissedPart
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.PracticeDay
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.core.domain.StudyReport
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeUiState
import com.bolbuddy.ui.reports.ReportPage
import com.bolbuddy.ui.reports.ReportsState
import com.bolbuddy.ui.theme.BolBuddyTheme
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Reports from the whole child down to one question, in both languages. */
@RunWith(AndroidJUnit4::class)
class ReportsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 1, 14)
    private val voice = FakeVoice(TtsVoiceAvailability.READY)
    private val asked = mutableListOf<String>()

    private fun day(daysAgo: Long, subjectId: Long?, percent: Int, lessons: Int = 1) =
        PracticeDay(today.minusDays(daysAgo).toEpochDay(), subjectId, lessons, answers = 10, points = percent * 10)

    private val practice = listOf(
        day(9, 1, 60), day(8, 2, 70), day(8, null, 80),
        day(6, 1, 70), day(5, 2, 55), day(4, null, 90), day(2, 1, 80, lessons = 3), day(1, 3, 88), day(0, null, 100), day(0, 1, 84),
    )

    private fun noon(day: LocalDate) = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun tries(vararg percents: Int) =
        percents.mapIndexed { i, percent -> ItemTry(percent, percent >= 80, noon(today.minusDays((percents.size - 1 - i) * 2L))) }

    private val book = BookReport(
        parts = listOf(
            PartReport(PlanTarget(11), "The Kind Potter", 100, 80, 0, noon(today)),
            PartReport(PlanTarget(12), "The Banyan Tree", 64, 70, 3, noon(today.minusDays(1))),
            PartReport(PlanTarget(13), "A Day at the Fair", 50, 50, 4, noon(today.minusDays(12))),
            PartReport(PlanTarget(14), "My Garden", null, null, 6, null),
        ),
        kinds = listOf(
            KindScore("QA", 12, 7, 72),
            KindScore("FILL_BLANK", 30, 27, null),
            KindScore("WORD_MEANING", 8, 8, null),
            KindScore(PracticeDataRepository.MODE_POEMS, 14, 9, null),
        ),
    )
    private val tables = BookReport(
        parts = listOf(PartReport(PlanTarget(tableNumber = 7), null, 80, 60, null, noon(today))),
        kinds = listOf(KindScore(PracticeDataRepository.MODE_TABLES, 20, 18, null), KindScore(PracticeDataRepository.MODE_RANDOM_TABLES, 10, 6, null)),
    )
    private val items = listOf(
        ItemReport(31, "QA", "Where do the birds make their nests?", "In the safe branches.", tries(40, 55, 72), listOf(MissedPart("safe branches", 4), MissedPart("many", 1))),
        ItemReport(32, "QA", "Who sits in the shade?", "The old men.", tries(90, 100)),
        ItemReport(33, "QA", "Why is the tree old?", "It is a hundred years old."),
        ItemReport(41, "FILL_BLANK", "The roots hang from the ____.", "branches", tries(0, 100, 0, 100, 100)),
        ItemReport(42, "WORD_MEANING", "shade", "a cool dark place", tries(100)),
        ItemReport(43, "DICTATION", "banyan", "banyan"),
    )

    private fun past(daysAgo: Long, id: Long, isDone: Boolean) = PastLesson(
        day = today.minusDays(daysAgo),
        lesson = if (id == 7L) {
            PlannedLesson(7, 1, 16 * 60, PlanTarget(tableNumber = 7), null, null, 0, null)
        } else {
            PlannedLesson(id, 1, 17 * 60, PlanTarget(12, "WORD_MEANING"), "The Banyan Tree", "English", 4, "WORD_MEANING", 20)
        },
        isDone = isDone,
    )

    private var state by mutableStateOf(
        HomeUiState(
            selectedTab = HomeTab.REPORTS,
            profile = KidProfileEntity(id = 1, name = "Aarav", activeClass = "Class 4"),
            allSubjects = listOf("English", "Hindi", "EVS").mapIndexed { i, name -> SubjectEntity(i + 1L, 1, name, "en", "Class 4") },
            chapters = listOf(Chapter(12, 1, "The Banyan Tree")),
            today = today,
        ),
    )

    private var pastLessons = emptyList<PastLesson>()

    /** What the view model does when a page or a period is picked. */
    private fun show(page: ReportPage = state.reports.page, period: ReportPeriod = state.reports.period, days: List<PracticeDay> = practice) {
        state = state.copy(
            reports = ReportsState(
                period = period,
                page = page,
                report = StudyReport.of(days, period, today),
                pastLessons = pastLessons,
                weakSpot = WeakSpot(12, "The Banyan Tree", "English", "FILL_BLANK", 3).takeIf { days.isNotEmpty() },
                book = (page as? ReportPage.Book)?.let { if (it.subjectId == null) tables else book },
                items = when (page) {
                    is ReportPage.Chapter -> items
                    is ReportPage.Table -> listOf(ItemReport(7, ItemReport.TABLE, "", tries = tries(60, 80), missed = listOf(MissedPart("7 × 8", 3))))
                    else -> null
                },
            ),
        )
    }

    @Composable
    private fun Reports() = HomeScreen(
        state,
        ttsEngine = voice,
        onSelectReportPeriod = { show(period = it) },
        onOpenReport = { show(page = it) },
        onStartStudyQuiz = { topicId, type -> asked += "practise $topicId $type" },
        onSayQuestion = { topicId, questionId -> asked += "say $topicId $questionId" },
        onStartTable = { asked += "table $it" },
    )

    private fun setEnglish() = composeRule.setContent { BolBuddyTheme { Reports() } }

    @Test
    fun theOverviewShowsTheScoreTheChangeAndEachBook() {
        show()
        setEnglish()
        composeRule.onNodeWithTag("report_period_seven_days").assertIsSelected()
        composeRule.onNodeWithTag("report_percent").assertTextEquals("81%")
        composeRule.onNodeWithText("Up 11").assertIsDisplayed()
        composeRule.onNodeWithText("from the 7 days before").assertIsDisplayed()
        composeRule.onNodeWithText("9 lessons on 6 days").assertExists()
        composeRule.onNodeWithTag("bar_4").assertContentDescriptionEquals("Monday 12 January, 80 percent").performClick().assertIsSelected()
        composeRule.onNodeWithTag("report_book_2").performScrollTo().assertContentDescriptionEquals("Hindi, 55 percent, Down 15")
        composeRule.onNodeWithTag("read_aloud_button").performClick()
        composeRule.runOnIdle {
            assertEquals("Last 7 days: Aarav is at 81 percent. That is 11 more than before. English needs help.", voice.spoken.single())
        }
        composeRule.onNodeWithTag("report_practise").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(listOf("practise 12 FILL_BLANK"), asked) }
    }

    @Test
    fun plannedLessonsAreDoneOrMissedDayByDay() {
        pastLessons = listOf(past(0, 1, true), past(0, 7, false), past(2, 1, true))
        show()
        setEnglish()
        composeRule.onNodeWithTag("read_aloud_button").performClick()
        composeRule.runOnIdle { assertTrue(voice.spoken.single(), "Planned lessons: 2 of 3 done." in voice.spoken.single()) }
        composeRule.onNodeWithTag("report_planned").performScrollTo().assertTextContains("2 of 3 done").performClick()
        composeRule.onNodeWithText("Wednesday 14 January").assertIsDisplayed()
        composeRule.onNodeWithTag("report_planned_${today}_1").assertTextContains("The Banyan Tree").assertTextContains("Done")
        composeRule.onNodeWithTag("report_planned_${today}_7").assertTextContains("Missed")
        composeRule.onNodeWithText("Monday 12 January").assertIsDisplayed()
        pressBack()
        composeRule.runOnIdle { assertEquals(ReportPage.Overview, state.openReport) }
    }

    @Test
    fun withoutAPlanNothingIsSaidAboutIt() {
        show()
        setEnglish()
        composeRule.onAllNodesWithTag("report_planned").assertCountEquals(0)
        composeRule.runOnIdle { show(ReportPage.Lessons) } // the period was changed, or the last lesson deleted
        composeRule.onNodeWithText("In this time no lesson was planned.").assertIsDisplayed()
    }

    @Test
    fun everyPeriodHasItsOwnChart() {
        show()
        setEnglish()
        for (period in ReportPeriod.entries) {
            composeRule.onNodeWithTag("report_period_${period.name.lowercase()}").performScrollTo().performClick().assertIsSelected()
        }
        composeRule.onNodeWithTag("report_period_today").performClick()
        composeRule.onNodeWithText("from yesterday").assertIsDisplayed()
        composeRule.onNodeWithTag("bar_0").assertContentDescriptionEquals("English, 84 percent")
        composeRule.onNodeWithTag("bar_1").assertContentDescriptionEquals("Tables, 100 percent")
        composeRule.onAllNodesWithTag("bar_2").assertCountEquals(0)
    }

    @Test
    fun withoutPracticeThePageSaysWhatToDo() {
        show(days = emptyList())
        setEnglish()
        composeRule.onNodeWithText("Nothing was practised in this time. After a lesson the score is here.").assertIsDisplayed()
        composeRule.onAllNodesWithTag("report_books").assertCountEquals(0)
        composeRule.onAllNodesWithTag("report_help").assertCountEquals(0)
    }

    @Test
    fun aBookLeadsToAChapterAndBackAgain() {
        show()
        setEnglish()
        composeRule.onNodeWithTag("report_book_1").performScrollTo().performClick()
        composeRule.onNodeWithTag("report_part_11").assertTextContains("Learnt well").assertTextContains("Up 20")
        composeRule.onNodeWithTag("report_part_12").assertTextContains("3 things need work").assertTextContains("Down 6")
        composeRule.onNodeWithTag("report_part_13").assertTextContains("Not opened for 12 days").assertTextContains("No change")
        composeRule.onNodeWithTag("report_part_14").assertTextContains("New")
        composeRule.onNodeWithTag("report_kinds").performScrollTo()
        composeRule.onNodeWithText("72% match").assertExists()
        composeRule.onNodeWithText("27 of 30").assertExists()
        composeRule.onNodeWithText("All right").assertExists()
        composeRule.onNodeWithTag("report_part_12").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(ReportPage.Chapter(12), state.openReport) }
        pressBack()
        composeRule.runOnIdle { assertEquals(ReportPage.Book(1), state.openReport) }
        pressBack()
        composeRule.runOnIdle { assertEquals(ReportPage.Overview, state.openReport) }
    }

    @Test
    fun aChapterShowsEveryTryOfEveryQuestion() {
        show(ReportPage.Chapter(12))
        setEnglish()
        // The weakest answer is open first.
        composeRule.onNodeWithText("Missed most often: safe branches (4 times) and many (1 time)").assertIsDisplayed()
        composeRule.onNodeWithTag("bar_0").assertContentDescriptionEquals("Saturday 10 January, 40 percent")
        composeRule.onNodeWithTag("bar_2").assertContentDescriptionEquals("Today, 72 percent")
        composeRule.onNodeWithTag("report_say_now").performScrollTo().performClick()
        composeRule.onNodeWithText("Why is the tree old?").performScrollTo().performClick()
        composeRule.onNodeWithText("Not tried yet.").assertIsDisplayed()
        composeRule.onAllNodesWithTag("report_say_now").assertCountEquals(1)
        composeRule.onNodeWithTag("report_item_41").performScrollTo().assertTextContains("branches")
            .assertContentDescriptionEquals("right, wrong, right, right")
        composeRule.onNode(hasText("New") and hasAnyAncestor(hasTestTag("report_marks")), useUnmergedTree = true).assertExists()
        composeRule.runOnIdle { assertEquals(listOf("say 12 31"), asked) }
    }

    @Test
    fun aTableShowsItsTriesAndTheMissedSums() {
        show(ReportPage.Book(null))
        setEnglish()
        composeRule.onNodeWithTag("report_part_7").performClick()
        composeRule.onNodeWithText("Missed most often: 7 × 8 (3 times)").assertIsDisplayed()
        composeRule.onNodeWithTag("report_say_now").performClick()
        composeRule.runOnIdle { assertEquals(listOf("table 7"), asked) }
    }

    @Test
    fun allPagesAreInHindiToo() {
        show()
        composeRule.setContent { InHindi { Reports() } }
        composeRule.onNodeWithText("11 बढ़ा").assertIsDisplayed()
        composeRule.onNodeWithTag("report_help").performScrollTo()
        composeRule.onNodeWithTag("report_book_1").performScrollTo().performClick()
        composeRule.onNodeWithTag("report_kinds").assertExists()
        composeRule.onNodeWithTag("report_part_12").performClick()
        composeRule.onNodeWithTag("report_marks").performScrollTo()
    }

    @Test
    fun onASmallPhoneWithVeryLargeTextEverythingCanStillBeReached() {
        pastLessons = listOf(past(0, 1, true), past(0, 7, false))
        show()
        composeRule.setContent {
            InHindi {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                    Box(Modifier.requiredSize(320.dp, 560.dp)) { Reports() }
                }
            }
        }
        composeRule.onNodeWithTag("report_planned").performScrollTo().performClick()
        composeRule.onNodeWithText("छूट गया").assertIsDisplayed()
        pressBack()
        composeRule.onNodeWithTag("report_book_1").performScrollTo()
        composeRule.onNodeWithTag("report_practise").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("report_book_1").performScrollTo().performClick()
        composeRule.onNodeWithTag("report_kinds").performScrollTo()
        composeRule.onNodeWithTag("report_part_12").performScrollTo().performClick()
        composeRule.onNodeWithTag("report_say_now").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("report_item_41").performScrollTo().assertIsDisplayed()
    }
}
