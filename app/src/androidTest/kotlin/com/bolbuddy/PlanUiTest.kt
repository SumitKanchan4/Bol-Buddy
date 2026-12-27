package com.bolbuddy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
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
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.ExamEntity
import com.bolbuddy.core.data.ExamRoundEntity
import com.bolbuddy.core.data.ExamSlot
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
import com.bolbuddy.ui.plan.DateSheetScreen
import com.bolbuddy.ui.plan.ExamScreen
import com.bolbuddy.ui.plan.ExamsScreen
import com.bolbuddy.ui.plan.PlanAddScreen
import com.bolbuddy.ui.theme.BolBuddyTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
                    onAddToPlan = { topicId, day, isOnce -> asked += "add $topicId $day $isOnce" },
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
        composeRule.onNodeWithTag("plan_add_lesson").performClick()

        composeRule.onNodeWithTag("plan_day_1").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_lesson_1").assertTextContains("Done")
        scrollClearOfAddButton("plan_remove_2").performClick()
        composeRule.onNodeWithText("Take out Table of 6?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_delete").performClick()
        assertEquals(listOf("chapter 12", "tables", "add null 2026-01-18 false", "remove 2"), asked)
    }

    @Test
    fun examsShowInTheWeekAndTheMonthAndAreAddedFromTheSameButtonAsLessons() {
        val asked = mutableListOf<String>()
        val exams = listOf(plan.exams[0].copy(pickedCount = 3, itemCount = 20, learntCount = 9), plan.exams[1])
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(
                    state.copy(plan = plan.copy(exams = exams)),
                    onOpenExam = { examId, _, day -> asked += "exam $examId on $day" },
                    onRemoveExam = { asked += "remove $it" },
                )
            }
        }
        composeRule.onNodeWithTag("plan_exam_1").assertIsDisplayed().assertTextContains("Thu 22 Jan, 8 days left").assertTextContains("3 chapters, 45% learnt").performClick()
        composeRule.onNodeWithTag("plan_exam_2").assertTextContains("Chapters not added yet")
        composeRule.onNodeWithTag("plan_add_button").performClick()
        composeRule.onNodeWithTag("plan_add_exam").performClick() // the week chooses a weekday, not the day of an exam

        composeRule.onNodeWithTag("plan_month").performScrollTo().assertTextEquals("January").performClick()
        composeRule.onNodeWithTag("plan_date_22").assertContentDescriptionEquals("Thursday 22 January, 0 lessons planned, exam: Maths")
        composeRule.onAllNodesWithTag("plan_month_before").assertCountEquals(0)
        composeRule.onNodeWithTag("plan_month_next").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_month_name").assertTextEquals("February 2026")
        composeRule.onNodeWithTag("plan_date_2").performClick()
        composeRule.onNodeWithTag("plan_add_button").performClick()
        composeRule.onNodeWithTag("plan_add_exam").performClick()
        scrollClearOfAddButton("plan_remove_exam_2").performClick()
        composeRule.onNodeWithTag("confirm_delete").performClick()
        assertEquals(listOf("exam 1 on null", "exam null on null", "exam null on 2026-02-02", "remove 2"), asked)

        composeRule.onNodeWithTag("plan_week").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_day_3").assertIsSelected() // back to today
    }

    @Test
    fun withoutAnyExamThePlanAsksForOne() {
        var isAsked = false
        composeRule.setContent { BolBuddyTheme { HomeScreen(state.copy(plan = StudyPlan()), onOpenExams = { isAsked = true }) } }
        composeRule.onNodeWithTag("plan_no_exam").assertIsDisplayed().performClick()
        assertTrue(isAsked)
    }

    @Test
    fun missingChaptersAreAskedForTwoWeeksBeforeAnExamAndOnlyTheNearestExamShows() {
        val asked = mutableListOf<String>()
        fun paper(id: Long, subject: String, daysLeft: Long, round: Long?, picked: Int = 0) =
            PlannedExam(id, subject, wednesday.plusDays(daysLeft).toEpochDay(), id, pickedCount = picked, roundId = round, roundName = round?.let { "Exam $it" })
        val rounds = listOf(ExamRoundEntity(1, 1, "Class 4", "Exam 1"), ExamRoundEntity(2, 1, "Class 4", "Exam 2"))
        val exams = listOf(paper(1, "Maths", 9, 1), paper(2, "Hindi", 10, 1, picked = 2), paper(3, "EVS", 15, 1), paper(4, "Maths", 80, 2), paper(5, "English", 3, null))
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(state.copy(plan = StudyPlan(exams = exams, rounds = rounds)), onOpenExam = { id, _, _ -> asked += "exam $id" }, onOpenExams = { asked += "round $it" })
            }
        }
        composeRule.onNodeWithTag("plan_exam_1").assertTextContains("Maths exam").assertTextContains("Exam 1").assertTextContains("Chapters not added yet")
        composeRule.onNodeWithTag("plan_exam_5").assertTextContains("English test")
        composeRule.onAllNodesWithTag("plan_exam_4").assertCountEquals(0) // the next big exam comes later
        composeRule.onNodeWithTag("plan_ask_chapters").assertTextContains("Add the chapters for Maths and English").performClick()
        composeRule.onNodeWithTag("plan_exams").performClick()
        assertEquals(listOf("exam 1", "round null"), asked)
    }

    @Test
    fun anExamWithOnlyItsDatesShowsOnThePlanAndInTheMonth() {
        var opened: Long? = null
        val round = ExamRoundEntity(4, 1, "Class 4", "Half-yearly", wednesday.toEpochDay() + 5, wednesday.toEpochDay() + 7)
        composeRule.setContent { BolBuddyTheme { HomeScreen(state.copy(plan = StudyPlan(rounds = listOf(round))), onOpenExams = { opened = it }) } }
        composeRule.onNodeWithTag("plan_round_4").assertTextContains("Mon 19 Jan to Wed 21 Jan, 5 days left").performClick()
        assertEquals(4L, opened)
        composeRule.onNodeWithTag("plan_month").performClick()
        composeRule.onNodeWithTag("plan_date_20").assertContentDescriptionEquals("Tuesday 20 January, 0 lessons planned, exam: Half-yearly")
    }

    private val syllabus = listOf(Chapter(21, 3, "Fractions"), Chapter(22, 3, "Shapes"), Chapter(31, 1, "The Kind Potter"))

    @Test
    fun theUsualExamsAreAddedInOneTapAndClassTestsStandBelow() {
        val asked = mutableListOf<Any?>()
        var shown by mutableStateOf(StudyPlan())
        composeRule.setContent {
            BolBuddyTheme { ExamsScreen(shown, 4, wednesday, { asked.add(it) }, { asked += "round $it" }, { asked += "test $it" }, onBack = {}) }
        }
        composeRule.onNodeWithTag("exams_add_usual").performClick()
        shown = StudyPlan(
            exams = listOf(
                PlannedExam(1, "Maths", wednesday.toEpochDay() - 4, 3, roundId = 1),
                PlannedExam(7, "Hindi", wednesday.toEpochDay() - 2, 2),
                PlannedExam(8, "Maths", wednesday.toEpochDay() + 2, 3, pickedCount = 1),
            ),
            rounds = listOf(ExamRoundEntity(1, 1, "Class 4", "Unit test 1"), ExamRoundEntity(2, 1, "Class 4", "Annual exam")),
        )
        composeRule.onAllNodesWithTag("exams_add_usual").assertCountEquals(0)
        composeRule.onNodeWithTag("exam_round_1").assertTextContains("Sat 10 Jan, over").assertTextContains("1 of 4 subjects have a day")
        composeRule.onNodeWithTag("exam_round_2").assertTextContains("Tap to add the days").performClick()
        composeRule.onNodeWithTag("exam_round_add").performClick()
        composeRule.onNodeWithTag("exam_round_name_input").performTextInput("Pre-board")
        composeRule.onNodeWithTag("confirm_name").performClick()
        composeRule.onNodeWithTag("exams_list").performScrollToNode(hasTestTag("exam_test_7"))
        composeRule.onNodeWithTag("exam_test_7").assertTextContains("Mon 12 Jan, over")
        composeRule.onNodeWithTag("exam_test_8").performClick()
        composeRule.onNodeWithTag("exam_test_add").performClick()
        assertEquals(listOf<Any?>(listOf("Unit test 1", "Half-yearly", "Unit test 2", "Annual exam"), "round 2", listOf("Pre-board"), "test 8", "test null"), asked)
    }

    /** The date sheet over a plan that takes every day at once, as the database does. */
    @Composable
    private fun DateSheet(taps: MutableList<Pair<ExamSlot, LocalDate>>, onOpenPaper: (Long) -> Unit = {}, onRename: (String) -> Unit = {}, onRemove: () -> Unit = {}) {
        var round by remember { mutableStateOf(ExamRoundEntity(1, 1, "Class 4", "Unit test 2")) }
        var papers by remember { mutableStateOf(emptyList<PlannedExam>()) }
        DateSheetScreen(
            round = round,
            plan = StudyPlan(exams = papers, rounds = listOf(round)),
            subjects = state.activeClassSubjects,
            today = wednesday,
            onSetDay = { slot, day ->
                taps += slot to day
                when (slot) {
                    ExamSlot.FirstDay -> round = round.copy(firstEpochDay = day.toEpochDay())
                    ExamSlot.LastDay -> round = round.copy(lastEpochDay = day.toEpochDay())
                    is ExamSlot.Paper -> {
                        val name = state.allSubjects.first { it.id == slot.subjectId }.name
                        papers = papers.filter { it.subjectId != slot.subjectId } + PlannedExam(slot.subjectId + 100, name, day.toEpochDay(), slot.subjectId, roundId = 1)
                    }
                }
            },
            onOpenPaper = onOpenPaper,
            onRename = onRename,
            onRemove = onRemove,
            onBack = {},
        )
    }

    @Test
    fun aDateSheetIsEnteredWithOneTapForEachSubject() {
        val taps = mutableListOf<Pair<ExamSlot, LocalDate>>()
        val opened = mutableListOf<Any>()
        composeRule.setContent { BolBuddyTheme { DateSheet(taps, onOpenPaper = { opened += it }, onRename = { opened += it }, onRemove = { opened += "removed" }) } }
        fun hint(text: String) = composeRule.onNodeWithTag("exam_hint").performScrollTo().assertTextEquals(text)
        fun tap(day: Int) = composeRule.onNodeWithTag("plan_date_$day").performScrollTo().performClick()
        hint("Tap the first day of the exams.")
        composeRule.onNodeWithTag("plan_date_13").assertIsNotEnabled() // is over
        tap(19)
        hint("Now tap the last day.")
        tap(23)
        hint("Tap the day of the English exam.")
        tap(19)
        hint("Tap the day of the हिंदी exam.")
        composeRule.onNodeWithTag("exam_paper_3").performScrollTo().performClick() // Maths first
        hint("Tap the day of the Maths exam.")
        tap(20)
        hint("Tap the day of the EVS exam.")
        tap(23)
        hint("Tap the day of the हिंदी exam.") // the one that was left out
        tap(22)
        hint("Every subject has its day. To change one, tap it and then the new day.")
        tap(21) // no line is marked: nothing changes
        composeRule.onNodeWithTag("exam_paper_1").performScrollTo().performTouchInput { click(topCenter + Offset(0f, 60f)) } // above the button for the chapters
        composeRule.onNodeWithTag("exam_hint").assertIsDisplayed() // the calendar is back in view
        tap(21)
        composeRule.onNodeWithTag("plan_date_21").assertContentDescriptionEquals("Wednesday 21 January, English")
        val monday19 = LocalDate.of(2026, 1, 19)
        assertEquals(
            listOf(ExamSlot.FirstDay to 0L, ExamSlot.LastDay to 4L, ExamSlot.Paper(1) to 0L, ExamSlot.Paper(3) to 1L, ExamSlot.Paper(4) to 4L, ExamSlot.Paper(2) to 3L, ExamSlot.Paper(1) to 2L)
                .map { (slot, after) -> slot to monday19.plusDays(after) },
            taps,
        )
        composeRule.onNodeWithTag("exam_scope_3", useUnmergedTree = true).performScrollTo().performClick()
        composeRule.onNodeWithTag("exam_round_menu").performClick()
        composeRule.onNodeWithTag("exam_round_rename").performClick()
        composeRule.onNodeWithTag("exam_round_name_input").performTextReplacement("Term 2")
        composeRule.onNodeWithTag("confirm_name").performClick()
        composeRule.onNodeWithTag("exam_round_menu").performClick()
        composeRule.onNodeWithTag("exam_round_remove").performClick()
        assertEquals(listOf<Any>(103L, "Term 2"), opened) // asks first
        composeRule.onNodeWithTag("confirm_delete").performClick()
        assertEquals("removed", opened.last())
    }

    @Test
    fun onASmallPhoneWithVeryLargeTextADateSheetCanStillBeEntered() {
        val taps = mutableListOf<Pair<ExamSlot, LocalDate>>()
        composeRule.setContent { SmallInHindi { DateSheet(taps) } }
        composeRule.onNodeWithTag("exam_paper_4").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("plan_month_next").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_date_2").performScrollTo().performClick()
        composeRule.onNodeWithTag("exam_scope_4", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        assertEquals(listOf<Any>(ExamSlot.Paper(4) to LocalDate.of(2026, 2, 2)), taps)
    }

    @Composable
    private fun SmallInHindi(content: @Composable () -> Unit) = InHindi {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
            Box(Modifier.requiredSize(320.dp, 560.dp)) { content() }
        }
    }

    @Test
    fun aClassTestNeedsOnlyASubjectAndADay() {
        val voice = FakeVoice(TtsVoiceAvailability.READY)
        val saved = mutableListOf<Pair<ExamEntity, Set<Long>>>()
        var hasLeft = false
        composeRule.setContent {
            BolBuddyTheme {
                ExamScreen(state.activeClassSubjects, syllabus, StudyPlan(), wednesday, { exam, topicIds -> saved += exam to topicIds }, { hasLeft = true }, startSubjectId = 3, ttsEngine = voice)
            }
        }
        composeRule.onNodeWithTag("exam_save").performClick() // no day yet: Mithu says so, nothing is saved
        composeRule.runOnIdle { assertEquals("Tap the day of the test." to 0, voice.spoken.single() to saved.size) }
        composeRule.onNodeWithTag("plan_date_22").performScrollTo().performClick()
        composeRule.onNodeWithTag("exam_summary").assertTextEquals("Maths test on Thursday 22 January, 8 days left. Chapters not added yet.")
        composeRule.onNodeWithTag("exam_whole").performScrollTo().assertIsOff().performClick().assertIsOn()
        composeRule.onAllNodesWithTag("exam_chapter_31").assertCountEquals(0) // of another subject
        composeRule.onNodeWithTag("exam_chapter_21").performScrollTo().performClick().assertIsOn()
        composeRule.onNodeWithTag("exam_whole").assertIsOff()
        composeRule.onNodeWithTag("exam_save").performClick()
        assertEquals(listOf(ExamEntity(0, 3, wednesday.toEpochDay() + 8) to setOf(21L)), saved)
        assertTrue(hasLeft)
    }

    @Test
    fun anOldExamCanJoinOneOfTheBigExamsAlsoOnASmallPhone() {
        var isRemoved = false
        val saved = mutableListOf<Pair<ExamEntity, Set<Long>>>()
        val test = plan.exams[0].copy(subjectId = 3)
        val rounds = listOf(ExamRoundEntity(1, 1, "Class 4", "Unit test 1"), ExamRoundEntity(2, 1, "Class 4", "Unit test 2"))
        val taken = PlannedExam(9, "Maths", wednesday.toEpochDay() + 40, 3, roundId = 1)
        composeRule.setContent {
            SmallInHindi {
                ExamScreen(
                    state.activeClassSubjects, syllabus, StudyPlan(exams = listOf(test, taken), rounds = rounds), wednesday,
                    onSave = { exam, topicIds -> saved += exam to topicIds }, onBack = {}, exam = test, examTopicIds = setOf(21), onRemove = { isRemoved = true },
                )
            }
        }
        composeRule.onNodeWithTag("exam_chapter_21").performScrollTo().assertIsOn()
        composeRule.onNodeWithTag("exam_chapter_22").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("exam_part_of").performScrollTo().performClick()
        composeRule.onNode(hasText("Unit test 1") and hasAnyAncestor(isPopup())).assertDoesNotExist() // has a Maths paper already
        composeRule.onNode(hasText("Unit test 2") and hasAnyAncestor(isPopup())).performScrollTo().performClick()
        composeRule.onAllNodesWithTag("plan_date_22").assertCountEquals(0) // the day of a paper is on its date sheet
        composeRule.onNodeWithTag("exam_save").assertIsDisplayed().performClick()
        assertEquals(listOf(ExamEntity(1, 3, test.epochDay, roundId = 2) to setOf(21L, 22L)), saved)
        composeRule.onNodeWithTag("exam_remove").performScrollTo().performClick()
        assertFalse(isRemoved) // asks first
        composeRule.onNodeWithTag("confirm_delete").performClick()
        assertTrue(isRemoved)
    }

    /** The add button floats over the last lines, so a finger scrolls them a little higher. */
    private fun scrollClearOfAddButton(tag: String): SemanticsNodeInteraction {
        val node = composeRule.onNodeWithTag(tag).performScrollTo()
        composeRule.onNode(hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performTouchInput { swipeUp(startY = centerY, endY = top) }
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
    fun aLessonCanBePlannedForOneDayOnly() {
        val voice = FakeVoice(TtsVoiceAvailability.READY)
        val saved = mutableListOf<Pair<PlanTarget, LocalDate>>()
        val once = plan.lessons[1].copy(id = 9, weekday = 6, minuteOfDay = 17 * 60, onlyOnEpochDay = wednesday.plusDays(10).toEpochDay())
        composeRule.setContent {
            BolBuddyTheme {
                PlanAddScreen(
                    choices, { _, _, _, _ -> error("not every week") }, onBack = {}, onSaveOnce = { target, day, _, _ -> saved += target to day },
                    today = wednesday, planned = listOf(once), startTopicId = 12, startDay = monday, ttsEngine = voice,
                )
            }
        }
        composeRule.onNodeWithTag("plan_weekday_1").performScrollTo().assertIsOn()
        composeRule.onNodeWithTag("plan_once").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_save_button").performClick() // Monday is over, so no day is chosen yet
        composeRule.runOnIdle { assertEquals("Tap the day of the lesson." to 0, voice.spoken.single() to saved.size) }
        composeRule.onNodeWithTag("plan_date_12").performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag("plan_date_17").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_summary").assertTextContains("for 20 minutes, on Saturday 17 January.", substring = true)
        composeRule.onNode(hasText("is at the same time", substring = true)).assertDoesNotExist() // that one is a week later
        composeRule.onNodeWithTag("plan_date_24").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_summary").assertTextContains("is at the same time", substring = true)
        composeRule.onNodeWithTag("plan_month_next").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_date_7").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_save_button").performClick()
        assertEquals(listOf(PlanTarget(12) to LocalDate.of(2026, 2, 7)), saved)
    }

    @Test
    fun aSingleLessonStandsOnlyOnItsDayAndTheMonthOffersOne() {
        val asked = mutableListOf<String>()
        val once = lesson(9, 6, 9, "English", "The Kind Potter", PlanTarget(11)).copy(onlyOnEpochDay = LocalDate.of(2026, 1, 24).toEpochDay())
        composeRule.setContent {
            BolBuddyTheme { HomeScreen(state.copy(plan = plan.copy(lessons = plan.lessons + once)), onAddToPlan = { _, day, isOnce -> asked += "$day $isOnce" }) }
        }
        composeRule.onNodeWithTag("plan_day_6").performScrollTo().assertContentDescriptionEquals("Saturday 17 January, 1 lesson planned")
        composeRule.onNodeWithTag("plan_month").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_date_31").performScrollTo().assertContentDescriptionEquals("Saturday 31 January, 1 lesson planned")
        composeRule.onNodeWithTag("plan_date_24").assertContentDescriptionEquals("Saturday 24 January, 2 lessons planned").performClick()
        composeRule.onNodeWithTag("plan_lesson_9").assertTextContains("Only once", substring = true)
        composeRule.onNodeWithTag("plan_add_button").performClick()
        composeRule.onNodeWithTag("plan_add_lesson").performClick()
        assertEquals(listOf("2026-01-24 true"), asked)
    }

    @Test
    fun withNothingSavedOnlyTablesCanBePlanned() {
        composeRule.setContent { BolBuddyTheme { PlanAddScreen(emptyList(), { _, _, _, _ -> }, onBack = {}, startDay = wednesday.plusDays(2), today = wednesday) } }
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
        composeRule.setContent { InHindi { HomeScreen(state, onAddToPlan = { _, _, isOnce -> added = isOnce }) } }
        composeRule.onNodeWithTag("plan_picked_day").assertTextEquals("बुधवार 14, आज")
        composeRule.onNodeWithTag("plan_month").assertTextEquals("जनवरी").performClick()
        composeRule.onNodeWithTag("plan_add_button").performClick()
        composeRule.onNodeWithTag("plan_add_lesson").performClick()
        assertTrue(added)
    }

    @Test
    fun onASmallPhoneWithVeryLargeTextALessonCanStillBeAdded() {
        var saved = false
        composeRule.setContent {
            InHindi {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                    Box(Modifier.requiredSize(320.dp, 560.dp)) {
                        PlanAddScreen(choices, { _, _, _, _ -> saved = true }, onBack = {}, startTopicId = 12, startDay = monday, today = wednesday)
                    }
                }
            }
        }
        composeRule.onNodeWithTag("plan_starts").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("plan_save_button").assertIsDisplayed().performClick()
        assertTrue(saved)
    }
}
