package com.bolbuddy.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.bolbuddy.R
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.LittleKind
import com.bolbuddy.core.domain.PageLook
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.add.AddLessonSheet
import com.bolbuddy.ui.add.AddWay
import com.bolbuddy.ui.components.StatusBarIcons
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.components.rememberParentCheck
import com.bolbuddy.ui.little.LittleHomeContent
import com.bolbuddy.ui.plan.PlanContent
import com.bolbuddy.ui.plan.tableTitle
import com.bolbuddy.ui.reports.BookReportContent
import com.bolbuddy.ui.reports.ItemsReportContent
import com.bolbuddy.ui.reports.PastLessonsContent
import com.bolbuddy.ui.reports.ReportPage
import com.bolbuddy.ui.reports.ReportsContent
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.LocalDate

/**
 * The four tabs (`Home`, `Books`, `Plan`, `Reports`) with the dialogs and the parent lock they share.
 * Every page brings its own header, which also colours the space behind the status bar (ADR-017).
 */
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onSelectTab: (HomeTab) -> Unit = {},
    onMarkParentUnlocked: () -> Unit = {},
    onChangeKid: () -> Unit = {},
    onOpenParents: () -> Unit = {},
    onOpenTables: () -> Unit = {},
    onStartLesson: (topicId: Long) -> Unit = {},
    onStartTable: (tableNumber: Int) -> Unit = {},
    onStartPlanned: (PlanTarget, minutes: Int?) -> Unit = { _, _ -> },
    onAddToPlan: (topicId: Long?, day: LocalDate?, isOnce: Boolean) -> Unit = { _, _, _ -> },
    onRemoveFromPlan: (lessonId: Long) -> Unit = {},
    /** Opens all exams of the year, or one of the big ones. */
    onOpenExams: (roundId: Long?) -> Unit = {},
    /** Changes an exam, or adds a class test that may already have its subject or day. */
    onOpenExam: (examId: Long?, subjectId: Long?, day: LocalDate?) -> Unit = { _, _, _ -> },
    onRemoveExam: (examId: Long) -> Unit = {},
    onStartTableQuiz: (fromTable: Int, toTable: Int) -> Unit = { _, _ -> },
    onFixMissed: () -> Unit = {},
    onViewClass: (String) -> Unit = {},
    onOpenSubject: (Long) -> Unit = {},
    onOpenBook: (bookId: Long) -> Unit = {},
    onAddBook: (subjectId: Long, title: String, firstTitle: String?) -> Unit = { _, _, _ -> },
    onRenameBook: (bookId: Long, title: String) -> Unit = { _, _ -> },
    onDeleteBook: (bookId: Long) -> Unit = {},
    onOpenChapter: (Long) -> Unit = {},
    onBackToSubjectsGrid: () -> Unit = {},
    onBackToSubjectChapters: () -> Unit = {},
    onCreateSubject: (name: String, languageTag: String) -> Unit = { _, _ -> },
    onCreateChapter: (subjectId: Long, title: String) -> Unit = { _, _ -> },
    onPracticeSubjectMix: (SubjectEntity) -> Unit = {},
    onSelectPoem: (PoemItemEntity) -> Unit = {},
    onStartLittle: (LittleKind) -> Unit = {},
    onEditPoem: (PoemItemEntity) -> Unit = {},
    onDeletePoem: (Long) -> Unit = {},
    onAddLesson: (topicId: Long, AddWay) -> Unit = { _, _ -> },
    onLearn: (topicId: Long) -> Unit = {},
    onStartStudyQuiz: (topicId: Long, filterType: StudyQuestionType?) -> Unit = { _, _ -> },
    onEditStudyChapter: (Long) -> Unit = {},
    onDeleteStudyChapter: (Long) -> Unit = {},
    onRenameChapter: (topicId: Long, title: String) -> Unit = { _, _ -> },
    onRenameSubject: (subjectId: Long, name: String) -> Unit = { _, _ -> },
    onDeleteSubject: (Long) -> Unit = {},
    onSelectReportPeriod: (ReportPeriod) -> Unit = {},
    onOpenReport: (ReportPage) -> Unit = {},
    onSayQuestion: (topicId: Long, questionId: Long) -> Unit = { _, _ -> },
    ttsEngine: TtsEngine? = null,
) {
    val profile = uiState.profile
    val reader = rememberPageReader(ttsEngine)
    val isInsideBook = uiState.isInsideBook
    val report = uiState.openReport

    var showCreateSubjectDialog by remember { mutableStateOf(false) }
    var chapterDialogSubject by remember { mutableStateOf<SubjectEntity?>(null) }
    var addToTopic by remember { mutableStateOf<Long?>(null) }

    val parentCheck = rememberParentCheck()

    /** One right answer is enough until the child goes to another tab. */
    fun guardWithParentLock(what: String, action: () -> Unit) {
        val isNeeded = uiState.preferences.parentLockEnabled && !uiState.parentUnlockedUntilTabChange
        parentCheck.ask(what, isNeeded) {
            if (isNeeded) onMarkParentUnlocked()
            action()
        }
    }

    val kidSwitcher = @Composable { KidSwitcher(profile, onChangeKid) }
    val parentsText = stringResource(R.string.kid_parents)
    val addBookGateLabel = stringResource(R.string.books_add)
    val addChapterLabel = stringResource(R.string.subject_add_chapter)
    val addMaterialLabel = stringResource(R.string.chapter_add_first)
    val changeChapterLabel = stringResource(R.string.chapter_menu)
    val changeSubjectLabel = stringResource(R.string.subject_menu)

    @Composable
    fun InsideBooks() {
        val subject = uiState.selectedSubject
        val chapter = uiState.selectedChapter
        if (uiState.subjectsDrillLevel == SubjectsDrillLevel.TABLES) {
            TablesContent(
                masteredTables = uiState.masteredTableNumbers,
                nextTable = uiState.nextTable,
                reader = reader,
                onBack = onBackToSubjectsGrid,
                onSayInOrder = onStartTable,
                onAnyOrder = onStartTableQuiz,
            )
        } else if (uiState.subjectsDrillLevel == SubjectsDrillLevel.CHAPTER_DETAIL && subject != null && chapter != null) {
            ChapterContent(
                subject = subject,
                chapter = chapter,
                number = uiState.openBookChapters?.indexOfFirst { it.topicId == chapter.id }?.takeIf { it >= 0 }?.plus(1),
                summary = uiState.openBookChapters?.firstOrNull { it.topicId == chapter.id },
                questionGroups = uiState.openChapterQuestions,
                poems = uiState.openChapterPoems,
                reader = reader,
                onBack = onBackToSubjectChapters,
                onLearn = { onLearn(chapter.id) },
                onPractise = { type -> onStartStudyQuiz(chapter.id, type) },
                onPractisePoem = onSelectPoem,
                onAddMore = { guardWithParentLock(addMaterialLabel) { addToTopic = chapter.id } },
                onPlan = { onAddToPlan(chapter.id, null, false) },
                editing = ChapterEditing(
                    onEditQuestions = { guardWithParentLock(changeChapterLabel) { onEditStudyChapter(chapter.id) } },
                    onEditPoem = { poem -> guardWithParentLock(changeChapterLabel) { onEditPoem(poem) } },
                    onDeletePoem = { poem -> guardWithParentLock(changeChapterLabel) { onDeletePoem(poem.id) } },
                    onDeleteChapter = { guardWithParentLock(changeChapterLabel) { onDeleteStudyChapter(chapter.id) } },
                    otherTitles = uiState.chapters.filter { it.bookId == chapter.bookId && it.id != chapter.id }.map { it.title },
                    onRename = { title -> guardWithParentLock(changeChapterLabel) { onRenameChapter(chapter.id, title) } },
                ),
            )
        } else if (subject != null) {
            val exam = uiState.nextExamOf(subject.id)
            SubjectContent(
                subject = subject,
                exam = exam,
                today = uiState.today,
                onOpenExam = { onOpenExam(exam?.id, subject.id, null) },
                chapters = uiState.openBookChapters,
                shelf = uiState.shelf,
                openBook = uiState.openBook,
                isPlain = ClassCatalog.lookOf(subject.classLabel) == PageLook.SENIOR,
                reader = reader,
                onBack = onBackToSubjectsGrid,
                onOpenTables = onOpenTables,
                onPracticeMix = { onPracticeSubjectMix(subject) },
                onOpenChapter = onOpenChapter,
                onAddChapter = { guardWithParentLock(addChapterLabel) { chapterDialogSubject = subject } },
                editing = BookEditing(
                    onOpen = onOpenBook,
                    onAdd = { title, firstTitle -> guardWithParentLock(changeSubjectLabel) { onAddBook(subject.id, title, firstTitle) } },
                    onRename = { book, title -> guardWithParentLock(changeSubjectLabel) { onRenameBook(book.id, title) } },
                    onDelete = { book -> guardWithParentLock(changeSubjectLabel) { onDeleteBook(book.id) } },
                ),
                subjectEditing = SubjectEditing(
                    otherNames = uiState.allSubjects.filter { it.classLabel == subject.classLabel && it.id != subject.id }.map { subjectTitle(it.name) },
                    onRename = { name -> guardWithParentLock(changeSubjectLabel) { onRenameSubject(subject.id, name) } },
                    onDelete = { guardWithParentLock(changeSubjectLabel) { onDeleteSubject(subject.id) } },
                ),
            )
        }
    }

    @Composable
    fun Reports(page: ReportPage) {
        val reports = uiState.reports
        val onBack = { onOpenReport(uiState.reportAbove) }
        when (page) {
            ReportPage.Overview -> ReportsContent(
                kidName = uiState.kidName,
                state = reports,
                subjects = uiState.activeClassSubjects,
                reader = reader,
                onSelectPeriod = onSelectReportPeriod,
                onOpen = onOpenReport,
                onPractise = onStartStudyQuiz,
            )
            ReportPage.Lessons -> PastLessonsContent(
                period = reports.period,
                lessons = reports.pastLessons,
                reader = reader,
                onBack = onBack,
            )
            is ReportPage.Book -> BookReportContent(
                kidName = uiState.kidName,
                subjectName = uiState.allSubjects.firstOrNull { it.id == page.subjectId }?.name,
                period = reports.period,
                report = reports.book,
                today = uiState.today,
                reader = reader,
                onBack = onBack,
                onOpen = onOpenReport,
            )
            is ReportPage.Chapter -> ItemsReportContent(
                title = uiState.chapters.first { it.id == page.topicId }.title,
                items = reports.items,
                today = uiState.today,
                reader = reader,
                onBack = onBack,
                onSay = { item ->
                    if (item.kind == PlanTarget.POEM) {
                        onStartPlanned(PlanTarget(topicId = page.topicId, kind = PlanTarget.POEM), null)
                    } else {
                        onSayQuestion(page.topicId, item.id)
                    }
                },
            )
            is ReportPage.Table -> ItemsReportContent(
                title = tableTitle(page.number),
                items = reports.items,
                today = uiState.today,
                reader = reader,
                onBack = onBack,
                onSay = { onStartTable(page.number) },
            )
        }
    }

    val isPlainSubject = uiState.subjectsDrillLevel == SubjectsDrillLevel.SUBJECT_CHAPTERS &&
        uiState.selectedSubject?.let { ClassCatalog.lookOf(it.classLabel) } == PageLook.SENIOR
    val isDarkTop = if (uiState.selectedTab == HomeTab.HOME) uiState.look == PageLook.NOTEBOOK else isInsideBook && !isPlainSubject

    // The voice stops when the child moves to another page.
    LaunchedEffect(uiState.selectedTab, uiState.subjectsDrillLevel, report) { reader.stop() }
    StatusBarIcons(isLight = isDarkTop || report is ReportPage.Book)
    BackHandler(enabled = uiState.selectedTab != HomeTab.HOME) {
        when {
            report != null && report != ReportPage.Overview -> onOpenReport(uiState.reportAbove)
            !isInsideBook -> onSelectTab(HomeTab.HOME)
            uiState.subjectsDrillLevel == SubjectsDrillLevel.CHAPTER_DETAIL -> onBackToSubjectChapters()
            else -> onBackToSubjectsGrid()
        }
    }

    val isLittleHome = uiState.selectedTab == HomeTab.HOME && uiState.look == PageLook.LITTLE
    Scaffold(
        containerColor = if (isLittleHome) BolBuddyColors.CardSurface else BolBuddyColors.PageBackground,
        bottomBar = {
            // A child who cannot read yet has no use for four small tabs. The page itself leads to them.
            if (!isLittleHome) NavigationBar(containerColor = BolBuddyColors.CardSurface) {
                HomeTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = uiState.selectedTab == tab,
                        onClick = {
                            when {
                                tab == HomeTab.BOOKS && isInsideBook -> onBackToSubjectsGrid()
                                tab == HomeTab.REPORTS && report != null -> onOpenReport(ReportPage.Overview)
                                else -> onSelectTab(tab)
                            }
                        },
                        icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                        label = { Text(stringResource(tab.label), style = MaterialTheme.typography.labelMedium) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = BolBuddyColors.StarGold,
                            selectedIconColor = BolBuddyColors.NeutralInk,
                            selectedTextColor = BolBuddyColors.NeutralInk,
                            unselectedIconColor = BolBuddyColors.MutedText,
                            unselectedTextColor = BolBuddyColors.MutedText,
                        ),
                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                    )
                }
            }
        },
    ) { innerPadding ->
        val direction = LocalLayoutDirection.current
        val bodyPadding = PaddingValues(
            start = innerPadding.calculateStartPadding(direction),
            end = innerPadding.calculateEndPadding(direction),
            bottom = innerPadding.calculateBottomPadding(),
        )
        Column(modifier = Modifier.fillMaxSize().padding(bodyPadding)) {
            when (uiState.selectedTab) {
                HomeTab.HOME -> {
                    val books = todaysBooks(uiState, onStartLesson, onStartTable, onStartPlanned)
                    val onOpenSettings = { parentCheck.ask(parentsText, isNeeded = true, onOpenParents) }
                    when (uiState.look) {
                        PageLook.LITTLE -> LittleHomeContent(uiState, reader, onChangeKid, onOpenSettings, onStartLittle, onSelectPoem, onSelectTab)
                        PageLook.NOTEBOOK -> HomeContent(uiState, books, reader, kidSwitcher, onOpenTables, onFixMissed, onOpenSettings)
                        PageLook.SENIOR ->
                            SeniorHomeContent(
                                uiState = uiState,
                                today = books,
                                reader = reader,
                                onChangeKid = onChangeKid,
                                onOpenSettings = onOpenSettings,
                                onOpenPlan = { onSelectTab(HomeTab.PLAN) },
                                onOpenExam = { next -> next?.paper?.let { onOpenExam(it.id, null, null) } ?: onOpenExams(next?.round?.id) },
                                onOpenChapter = onOpenChapter,
                            )
                    }
                }

                HomeTab.BOOKS -> if (!isInsideBook) {
                    BooksContent(
                        uiState = uiState,
                        reader = reader,
                        onSelectClass = onViewClass,
                        onOpenTables = onOpenTables,
                        onOpenBook = onOpenSubject,
                        onAddBook = { guardWithParentLock(addBookGateLabel) { showCreateSubjectDialog = true } },
                    )
                } else {
                    InsideBooks()
                }

                HomeTab.PLAN -> PlanContent(
                    today = uiState.today,
                    plan = uiState.plan,
                    reader = reader,
                    onOpenLesson = { lesson -> lesson.target.topicId?.let(onOpenChapter) ?: onOpenTables() },
                    onAdd = { day, isOnce -> onAddToPlan(null, day, isOnce) },
                    onRemoveLesson = onRemoveFromPlan,
                    onAddTest = { day -> onOpenExam(null, null, day) },
                    onOpenExams = onOpenExams,
                    onOpenExam = { exam -> onOpenExam(exam.id, null, null) },
                    onRemoveExam = onRemoveExam,
                )

                HomeTab.REPORTS -> Reports(uiState.openReport!!)
            }
        }
    }

    if (showCreateSubjectDialog) {
        CreateSubjectDialog(
            classLabel = uiState.activeClass,
            onDismiss = { showCreateSubjectDialog = false },
            onConfirm = { name, lang ->
                onCreateSubject(name, lang)
                showCreateSubjectDialog = false
            },
        )
    }

    chapterDialogSubject?.let { subject ->
        CreateChapterDialog(
            subjectName = subject.name,
            onDismiss = { chapterDialogSubject = null },
            onConfirm = { title ->
                onCreateChapter(subject.id, title)
                chapterDialogSubject = null
            },
        )
    }

    addToTopic?.let { topicId ->
        AddLessonSheet(
            onDismiss = { addToTopic = null },
            onChoose = { way ->
                addToTopic = null
                onAddLesson(topicId, way)
            },
        )
    }
}
