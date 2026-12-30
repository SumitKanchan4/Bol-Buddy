package com.bolbuddy

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bolbuddy.R
import com.bolbuddy.core.data.PlanChoice
import com.bolbuddy.core.data.StudyPlan
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.UserPreferences
import com.bolbuddy.core.domain.LearnCard
import com.bolbuddy.core.domain.LessonSorter
import com.bolbuddy.core.domain.LittleKind
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.domain.SortedLesson
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.TableSessionEngine
import com.bolbuddy.di.AppContainer
import com.bolbuddy.di.BolBuddyApplication
import com.bolbuddy.ocr.IncomingSharePayload
import com.bolbuddy.ocr.ShareIntentParser
import com.bolbuddy.reminders.ReminderOffer
import com.bolbuddy.reminders.ReminderTap
import com.bolbuddy.reminders.rememberReminderPermission
import com.bolbuddy.ui.add.AddWay
import com.bolbuddy.ui.add.MAX_PAGES
import com.bolbuddy.ui.add.PdfScreen
import com.bolbuddy.ui.add.PdfViewModel
import com.bolbuddy.ui.add.CameraScreen
import com.bolbuddy.ui.add.LessonScreen
import com.bolbuddy.ui.add.LessonSource
import com.bolbuddy.ui.add.LessonViewModel
import com.bolbuddy.ui.add.NotebookPhotos
import com.bolbuddy.ui.add.PasteScreen
import com.bolbuddy.ui.add.PhotoScreen
import com.bolbuddy.ui.add.PhotoViewModel
import com.bolbuddy.ui.add.SpeakScreen
import com.bolbuddy.ui.add.SpeakViewModel
import com.bolbuddy.ui.components.LocalReadPagesAloud
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeViewModel
import com.bolbuddy.ui.kids.KidsScreen
import com.bolbuddy.ui.kids.ParentsScreen
import com.bolbuddy.ui.licenses.LicensesScreen
import com.bolbuddy.ui.little.LittlePracticeScreen
import com.bolbuddy.ui.little.LittlePracticeViewModel
import com.bolbuddy.ui.little.LittleTopicsScreen
import com.bolbuddy.ui.plan.DateSheetScreen
import com.bolbuddy.ui.plan.ExamScreen
import com.bolbuddy.ui.plan.ExamsScreen
import com.bolbuddy.ui.plan.PlanAddScreen
import com.bolbuddy.ui.poems.PoemPracticeRouteScreen
import com.bolbuddy.ui.poems.PoemPracticeViewModel
import com.bolbuddy.ui.practice.TablePracticeRouteScreen
import com.bolbuddy.ui.practice.TablePracticeViewModel
import com.bolbuddy.ui.setup.ModelSetupScreen
import com.bolbuddy.ui.setup.ModelSetupViewModel
import com.bolbuddy.ui.study.DictationScreen
import com.bolbuddy.ui.study.DictationViewModel
import com.bolbuddy.ui.study.LearnScreen
import com.bolbuddy.ui.study.LessonTime
import com.bolbuddy.ui.study.StudyQuizRouteScreen
import com.bolbuddy.ui.study.StudyQuizViewModel
import com.bolbuddy.ui.theme.BolBuddyTheme
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Entry activity hosting the BolBuddy Compose navigation graph and Android `ACTION_SEND` share receiver.
 */
class MainActivity : AppCompatActivity() {
    private val incomingShareFlow = MutableStateFlow<IncomingSharePayload?>(null)
    private val reminderTapFlow = MutableStateFlow<ReminderTap?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android 12 and older translate only our own texts, not dates and lists such as "Yesterday".
        LocaleList.setDefault(resources.configuration.locales)
        // Every page is light, so the system bar icons stay dark even when the phone is in dark mode.
        val lightBars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = lightBars, navigationBarStyle = lightBars)
        if (savedInstanceState == null) {
            takeShare(intent)
            reminderTapFlow.value = ReminderTap.from(intent)
        }
        val container = (application as BolBuddyApplication).container
        setContent {
            val pendingShare by incomingShareFlow.collectAsStateWithLifecycle()
            val reminderTap by reminderTapFlow.collectAsStateWithLifecycle()
            val preferences by container.preferences.preferences.collectAsStateWithLifecycle(UserPreferences())
            BolBuddyTheme {
                CompositionLocalProvider(LocalReadPagesAloud provides preferences.readPagesAloud) {
                    BolBuddyApp(
                        container = container,
                        pendingShare = pendingShare,
                        onConsumeShare = { incomingShareFlow.value = null },
                        reminderTap = reminderTap,
                        onConsumeReminder = { reminderTapFlow.value = null },
                    )
                }
            }
        }
    }

    private fun takeShare(intent: Intent?) {
        lifecycleScope.launch { ShareIntentParser.extractIncomingShare(this@MainActivity, intent)?.let { incomingShareFlow.value = it } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeShare(intent)
        ReminderTap.from(intent)?.let { reminderTapFlow.value = it }
    }
}

/** What is opened on [Routes.LESSON]. A page of text is too long for the address of a page. */
class LessonHolder : ViewModel() {
    var source: LessonSource? = null
}

private object Routes {
    const val SETUP = "setup"
    const val HOME = "home"
    const val LICENSES = "licenses"
    const val PRACTICE = "practice/{tableNumber}/{modelDir}"
    const val ADD_CAMERA = "add/camera"
    const val ADD_PHOTOS = "add/photos"

    /** Which pages of a PDF. */
    const val ADD_PDF = "add/pdf"
    const val ADD_SPEAK = "add/speak"
    const val ADD_PASTE = "add/paste"

    /** "Is this right?" */
    const val LESSON = "lesson"
    const val POEM_PRACTICE = "poem_practice/{poemId}"
    const val LITTLE = "little/{kind}?topic={topic}"
    const val LITTLE_TOPICS = "little_topics"
    const val STUDY_QUIZ = "study_quiz/{topicId}/{type}?mixSubjectId={mixSubjectId}&mixBookId={mixBookId}&fromTable={fromTable}&toTable={toTable}&questionId={questionId}&minutes={minutes}"

    fun practice(tableNumber: Int, modelDir: String): String {
        val encoded = URLEncoder.encode(modelDir, Charsets.UTF_8.name())
        return "practice/$tableNumber/$encoded"
    }

    fun little(kind: LittleKind, topicId: String = ""): String = "little/${kind.name}?topic=$topicId"

    fun poemPractice(poemId: Long): String = "poem_practice/$poemId"

    const val KIDS = "kids"
    const val PARENTS = "parents"
    const val PLAN_ADD = "plan_add?topicId={topicId}&day={day}&isOnce={isOnce}"

    fun planAdd(topicId: Long?, day: LocalDate?, isOnce: Boolean): String =
        "plan_add?topicId=${topicId ?: NO_ID}&day=${day?.toEpochDay() ?: NO_ID}&isOnce=$isOnce"

    const val EXAMS = "exams"
    const val DATE_SHEET = "date_sheet/{roundId}"

    fun dateSheet(roundId: Long): String = "date_sheet/$roundId"

    const val EXAM = "exam?examId={examId}&subjectId={subjectId}&day={day}"

    fun exam(examId: Long?, subjectId: Long?, day: LocalDate?): String =
        "exam?examId=${examId ?: NO_ID}&subjectId=${subjectId ?: NO_ID}&day=${day?.toEpochDay() ?: NO_ID}"

    const val LEARN = "learn/{topicId}"

    fun learn(topicId: Long): String = "learn/$topicId"

    const val DICTATION = "dictation/{topicId}?minutes={minutes}"

    /** The page to practise one kind of question of a chapter, or all that are asked aloud, for some [minutes] or to the end. */
    fun practise(topicId: Long, type: StudyQuestionType?, minutes: Int? = null): String =
        (if (type == StudyQuestionType.DICTATION) "dictation/$topicId" else studyQuiz(topicId, type)) + "?minutes=${minutes ?: 0}"

    private fun studyQuiz(topicId: Long, filterType: StudyQuestionType?): String =
        "study_quiz/$topicId/${filterType?.name ?: "ALL"}"

    /** Only one question of a chapter. */
    fun oneQuestion(topicId: Long, questionId: Long): String = "${studyQuiz(topicId, filterType = null)}?questionId=$questionId"

    /** Questions from every chapter of one subject, or of only one of its books. */
    fun subjectMix(subjectId: Long, bookId: Long? = null): String = "study_quiz/$NO_ID/ALL?mixSubjectId=$subjectId&mixBookId=${bookId ?: NO_ID}"

    /** Sums from these tables, in any order. */
    fun tablesInAnyOrder(from: Int, to: Int): String = "study_quiz/$NO_ID/ALL?fromTable=$from&toTable=$to"

    const val NO_ID = -1L
}

/** The time of a planned lesson. The view model keeps the first one it gets, so turning the phone does not start it again. */
private fun NavBackStackEntry.lessonTime(): LessonTime? =
    arguments?.getInt("minutes")?.takeIf { it > 0 }?.let { LessonTime(it) }

@Composable
fun BolBuddyApp(
    container: AppContainer,
    pendingShare: IncomingSharePayload? = null,
    onConsumeShare: () -> Unit = {},
    reminderTap: ReminderTap? = null,
    onConsumeReminder: () -> Unit = {},
) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val setupViewModel: ModelSetupViewModel = viewModel(
        factory = ModelSetupViewModel.Factory(container.modelRepository),
    )
    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModel.Factory(
            dataRepository = container.dataRepository,
            preferences = container.preferences,
            voicePackManager = container.voicePackManager,
        ),
    )
    val setupState by setupViewModel.uiState.collectAsStateWithLifecycle()
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val currentBackStackEntry by navController.currentBackStackEntryFlow.collectAsStateWithLifecycle(initialValue = null)

    val activity = LocalActivity.current
    DisposableEffect(navController) {
        val listener = NavController.OnDestinationChangedListener { _, _, _ ->
            activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView).isAppearanceLightStatusBars = true }
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }

    // What is being added. It outlives turning the phone, but not Android closing the app: then the pages below go back.
    var addToTopic by rememberSaveable { mutableStateOf<Long?>(null) }
    var photos by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var pdf by rememberSaveable { mutableStateOf("") }
    var photoSource by rememberSaveable { mutableStateOf(LessonViewModel.SOURCE_CAMERA) }
    // Reading a notebook aloud: the photos from this one on, how it was turned, and what was scanned on those before it.
    var aloudFrom by rememberSaveable { mutableStateOf<Int?>(null) }
    var aloudTurnedBy by rememberSaveable { mutableStateOf(0) }
    var scannedBefore by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val lessonHolder: LessonHolder = viewModel()

    /** Back from the first photo leads to [backTo]. */
    fun openPhotos(uris: List<String>, sourceType: String, backTo: String = Routes.HOME) {
        photos = uris
        photoSource = sourceType
        navController.navigate(Routes.ADD_PHOTOS) { popUpTo(backTo) }
    }

    fun openPdf(uri: Uri) {
        pdf = uri.toString()
        navController.navigate(Routes.ADD_PDF) { popUpTo(Routes.HOME) }
    }

    fun openLesson(source: LessonSource) {
        lessonHolder.source = source
        navController.navigate(Routes.LESSON)
    }

    fun openNewLesson(lesson: SortedLesson, sourceType: String) = openLesson(LessonSource.New(lesson, sourceType, addToTopic))

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PAGES)) { uris ->
        if (uris.isNotEmpty()) openPhotos(uris.map(Uri::toString), LessonViewModel.SOURCE_GALLERY)
    }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::openPdf) }

    fun addLesson(topicId: Long, way: AddWay) {
        addToTopic = topicId
        when (way) {
            AddWay.CAMERA -> navController.navigate(Routes.ADD_CAMERA)
            AddWay.GALLERY -> galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            AddWay.PDF -> pdfLauncher.launch(arrayOf(ShareIntentParser.PDF_MIME_TYPE))
            AddWay.SPEAK -> {
                aloudFrom = null
                scannedBefore = emptyList()
                navController.navigate(Routes.ADD_SPEAK)
            }
            AddWay.PASTE -> navController.navigate(Routes.ADD_PASTE)
        }
    }

    /**
     * Everything in the chapter that is asked aloud, else its dictation, else its poem; or only one [PlanTarget.kind].
     * When that is gone or there are several poems, the chapter opens instead.
     */
    fun launchTopicPractice(topicId: Long, kind: String? = null, minutes: Int? = null) {
        scope.launch {
            val repository = container.dataRepository
            val poemId = if (kind == PlanTarget.POEM) {
                repository.observePoemsInChapter(topicId).first().singleOrNull()?.poem?.id
            } else {
                repository.findOnlyPoem(topicId).takeIf { kind == null }
            }
            val types = repository.getStudyQuestionsForTopic(topicId).map { it.questionType }.distinct()
                .filter { kind == null || it == kind }
            when {
                poemId != null -> navController.navigate(Routes.poemPractice(poemId))
                types.isEmpty() -> homeViewModel.openChapter(topicId)
                else -> navController.navigate(Routes.practise(topicId, types.singleOrNull()?.let(StudyQuestionType::fromStorage), minutes))
            }
        }
    }

    fun launchTableOrSetup(tableNumber: Int) {
        navController.navigate(setupState.modelDirPath?.let { Routes.practice(tableNumber, it) } ?: Routes.SETUP)
    }

    fun launchPlanned(target: PlanTarget, minutes: Int?) {
        target.tableNumber?.let(::launchTableOrSetup)
        target.topicId?.let { launchTopicPractice(it, target.kind, minutes) }
    }

    fun launchTablesInAnyOrder(from: Int, to: Int) {
        navController.navigate(if (setupState.modelDirPath != null) Routes.tablesInAnyOrder(from, to) else Routes.SETUP)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        homeViewModel.refreshToday()
        container.topicLibrary.tryAgain()
    }

    LaunchedEffect(setupState.modelDirPath) {
        setupState.modelDirPath?.let { dir ->
            container.voicePackManager.refreshPacks(preferRemote = false)
            container.preloadAsrModel(dir)
        }
    }

    val currentRoute = currentBackStackEntry?.destination?.route
    LaunchedEffect(pendingShare, setupState.isReady, currentRoute) {
        val share = pendingShare ?: return@LaunchedEffect
        if (!setupState.isReady || currentRoute == null || currentRoute == Routes.SETUP) return@LaunchedEffect

        addToTopic = null
        when (share) {
            is IncomingSharePayload.Text -> openNewLesson(LessonSorter.sort(listOf(share.text)), LessonViewModel.SOURCE_SHARED)
            is IncomingSharePayload.Images -> openPhotos(share.localImageUris.map(Uri::toString), LessonViewModel.SOURCE_SHARED)
            is IncomingSharePayload.Pdf -> openPdf(share.uri)
        }
        onConsumeShare()
    }

    LaunchedEffect(Unit) { container.lessonReminders.keepUpToDate() }

    // On any other page something may be half done, so the lesson waits until the child is back.
    LaunchedEffect(reminderTap, currentRoute) {
        val tap = reminderTap ?: return@LaunchedEffect
        if (currentRoute != Routes.HOME) return@LaunchedEffect
        onConsumeReminder()
        scope.launch {
            if (homeViewModel.uiState.first { it.profiles.isNotEmpty() }.profiles.none { it.id == tap.kidId }) return@launch // removed since
            homeViewModel.selectProfile(tap.kidId)
            val plan = homeViewModel.uiState.first { it.profile?.id == tap.kidId && it.plan != null }.plan
            val lesson = plan?.lessons?.firstOrNull { it.id == tap.lessonId }
            if (lesson != null) launchPlanned(lesson.target, lesson.minutes) else homeViewModel.selectTab(HomeTab.PLAN)
        }
    }

    val activeProfileId = homeState.profile?.id ?: 1L
    val topicState by container.topicLibrary.state.collectAsStateWithLifecycle()

    NavHost(navController = navController, startDestination = Routes.SETUP) {
        composable(Routes.SETUP) {
            ModelSetupScreen(
                uiState = setupState,
                onStartDownload = setupViewModel::startDownload,
                onCancelDownload = setupViewModel::cancelDownload,
                onOpenLicenses = { navController.navigate(Routes.LICENSES) },
                onModelReady = {
                    container.voicePackManager.refreshPacks(preferRemote = false)
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.SETUP) { inclusive = true }
                    }
                },
            )
        }

        composable(Routes.HOME) {
            var isOfferingReminders by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(Unit) { isOfferingReminders = container.preferences.preferences.first().remindersEnabled == null }
            if (isOfferingReminders) {
                val permission = rememberReminderPermission()
                ReminderOffer { isWanted ->
                    isOfferingReminders = false
                    homeViewModel.changePreferences { it.copy(remindersEnabled = isWanted) }
                    if (isWanted) permission.ask()
                }
            }
            HomeScreen(
                uiState = homeState,
                onSelectTab = homeViewModel::selectTab,
                onMarkParentUnlocked = homeViewModel::markParentUnlockedForSession,
                onChangeKid = { navController.navigate(Routes.KIDS) },
                onOpenParents = { navController.navigate(Routes.PARENTS) },
                onOpenTables = homeViewModel::openTables,
                onStartLesson = { topicId -> launchTopicPractice(topicId) },
                onStartTable = ::launchTableOrSetup,
                onStartPlanned = ::launchPlanned,
                onAddToPlan = { topicId, day, isOnce -> navController.navigate(Routes.planAdd(topicId, day, isOnce)) },
                onRemoveFromPlan = homeViewModel::removeFromPlan,
                onOpenExam = { examId, subjectId, day -> navController.navigate(Routes.exam(examId, subjectId, day)) },
                onOpenExams = { roundId -> navController.navigate(roundId?.let(Routes::dateSheet) ?: Routes.EXAMS) },
                onRemoveExam = homeViewModel::removeExam,
                onStartTableQuiz = ::launchTablesInAnyOrder,
                onViewClass = homeViewModel::viewClass,
                onFixMissed = {
                    val missed = homeState.sessionToFix
                    when {
                        missed?.topicId != null -> launchTopicPractice(missed.topicId!!)
                        missed?.mode == PracticeDataRepository.MODE_TABLES ||
                            missed?.mode == PracticeDataRepository.MODE_RANDOM_TABLES -> homeViewModel.openTables()
                        missed?.subjectId != null -> navController.navigate(Routes.subjectMix(missed.subjectId!!))
                        else -> homeViewModel.selectTab(HomeTab.REPORTS)
                    }
                },
                onOpenSubject = homeViewModel::openSubject,
                onOpenBook = homeViewModel::openBook,
                onAddBook = homeViewModel::addBook,
                onRenameBook = homeViewModel::renameBook,
                onDeleteBook = homeViewModel::deleteBook,
                onOpenChapter = homeViewModel::openChapter,
                onBackToSubjectsGrid = homeViewModel::backToSubjectsGrid,
                onBackToSubjectChapters = homeViewModel::backToSubjectChapters,
                onCreateSubject = homeViewModel::createSubject,
                onCreateChapter = homeViewModel::createChapter,
                onPracticeSubjectMix = { subject -> navController.navigate(Routes.subjectMix(subject.id, homeState.openBook?.id)) },
                onSelectPoem = { poem -> navController.navigate(Routes.poemPractice(poem.id)) },
                onStartLittle = { kind -> navController.navigate(if (kind == LittleKind.WORDS) Routes.LITTLE_TOPICS else Routes.little(kind)) },
                onEditPoem = { poem -> openLesson(LessonSource.SavedPoem(poem.id)) },
                onDeletePoem = homeViewModel::deletePoem,
                onAddLesson = ::addLesson,
                onLearn = { topicId -> navController.navigate(Routes.learn(topicId)) },
                onStartStudyQuiz = { topicId, filterType ->
                    navController.navigate(Routes.practise(topicId, filterType))
                },
                onEditStudyChapter = { topicId -> openLesson(LessonSource.SavedQuestions(topicId)) },
                onDeleteStudyChapter = homeViewModel::deleteStudyChapter,
                onRenameChapter = homeViewModel::renameChapter,
                onRenameSubject = homeViewModel::renameSubject,
                onDeleteSubject = homeViewModel::deleteSubject,
                onSelectReportPeriod = homeViewModel::setReportPeriod,
                onOpenReport = homeViewModel::openReport,
                onSayQuestion = { topicId, questionId -> navController.navigate(Routes.oneQuestion(topicId, questionId)) },
                ttsEngine = container.ttsEngine,
            )
        }

        composable(
            route = Routes.PRACTICE,
            arguments = listOf(
                navArgument("tableNumber") { type = NavType.IntType },
                navArgument("modelDir") { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val tableNumber = backStackEntry.arguments?.getInt("tableNumber") ?: 2
            val encodedDir = backStackEntry.arguments?.getString("modelDir").orEmpty()
            val modelDir = URLDecoder.decode(encodedDir, Charsets.UTF_8.name())

            val practiceViewModel: TablePracticeViewModel = viewModel(
                key = "table_${activeProfileId}_${tableNumber}_${homeState.preferences.noisyRoomFilterEnabled}",
                factory = TablePracticeViewModel.Factory(
                    tableNumber = tableNumber,
                    waitOnMistake = homeState.preferences.waitOnMistakeDefault,
                    profileId = activeProfileId,
                    modelDirPath = modelDir,
                    asrEngine = container.createAsrEngine(),
                    dataRepository = container.dataRepository,
                    noisyRoomFilter = homeState.preferences.noisyRoomFilterEnabled,
                ),
            )
            val practiceState by practiceViewModel.uiState.collectAsStateWithLifecycle()

            TablePracticeRouteScreen(
                uiState = practiceState,
                hapticsEnabled = homeState.preferences.hapticsEnabled,
                showDebugTranscript = homeState.preferences.debugTranscriptEnabled,
                onStartListening = practiceViewModel::startListening,
                onStopListening = practiceViewModel::stopListening,
                onFinish = practiceViewModel::finishSession,
                onSayAgain = practiceViewModel::resetAndRestart,
                onAnyOrder = { launchTablesInAnyOrder(tableNumber, tableNumber) },
                onLeave = { navController.popBackStack(Routes.HOME, inclusive = false) },
                ttsEngine = container.ttsEngine,
            )
        }

        composable(Routes.ADD_CAMERA) {
            CameraScreen(
                onTaken = { uri -> openPhotos(listOf(uri.toString()), LessonViewModel.SOURCE_CAMERA, backTo = Routes.ADD_CAMERA) },
                onBack = navController::popBackStack,
                ttsEngine = container.ttsEngine,
            )
        }

        composable(Routes.ADD_PDF) {
            val pdfViewModel: PdfViewModel = viewModel(factory = PdfViewModel.Factory(pdf, container.pdfReader))
            val pdfState by pdfViewModel.uiState.collectAsStateWithLifecycle()
            // Of one page there is nothing to choose.
            LaunchedEffect(pdfState.pages) {
                pdfState.pages.singleOrNull()?.let { openPhotos(listOf(it), LessonViewModel.SOURCE_PDF) }
            }
            if (pdfState.pages.size == 1) return@composable
            PdfScreen(
                uiState = pdfState,
                preview = container.pdfReader::preview,
                onToggle = pdfViewModel::toggle,
                onRead = { openPhotos(pdfState.chosenPages, LessonViewModel.SOURCE_PDF, backTo = Routes.ADD_PDF) },
                onBack = navController::popBackStack,
                ttsEngine = container.ttsEngine,
            )
        }

        composable(Routes.ADD_PHOTOS) {
            val photoViewModel: PhotoViewModel = viewModel(factory = PhotoViewModel.Factory(photos, container.photoReader))
            val photoState by photoViewModel.uiState.collectAsStateWithLifecycle()
            val goBack = { if (!photoViewModel.goBack()) navController.popBackStack() }
            BackHandler(onBack = goBack)
            PhotoScreen(
                uiState = photoState,
                onChangeArea = photoViewModel::changeArea,
                onTurn = photoViewModel::turn,
                onRead = { photoViewModel.readArea { pages -> openNewLesson(LessonSorter.sort(pages), photoSource) } },
                onReadAloud = {
                    aloudFrom = photoState.number
                    aloudTurnedBy = photoViewModel.turnedBy
                    scannedBefore = photoViewModel.textBefore()
                    navController.navigate(Routes.ADD_SPEAK)
                },
                onBack = goBack,
                ttsEngine = container.ttsEngine,
            )
        }

        composable(Routes.ADD_PASTE) {
            PasteScreen(
                onRead = { text -> openNewLesson(LessonSorter.sort(listOf(text)), LessonViewModel.SOURCE_TYPED) },
                onBack = navController::popBackStack,
                ttsEngine = container.ttsEngine,
            )
        }

        composable(Routes.ADD_SPEAK) {
            val subjectId = homeState.chapters.firstOrNull { it.id == addToTopic }?.subjectId
            val languageTag = homeState.allSubjects.firstOrNull { it.id == subjectId }?.languageTag ?: PoemTextNormalizer.LANG_ENGLISH
            val notebook = aloudFrom?.let { photos.drop(it) }.orEmpty()
            val speakViewModel: SpeakViewModel = viewModel(
                factory = SpeakViewModel.Factory(
                    languageTag = languageTag,
                    kind = if (notebook.isEmpty()) null else StudyQuestionType.QA.name,
                    asrEngine = container.createAsrEngine(),
                    voicePacks = container.voicePackManager.state,
                    noisyRoomFilter = homeState.preferences.noisyRoomFilterEnabled,
                ),
            )
            val speakState by speakViewModel.uiState.collectAsStateWithLifecycle()
            val voicePacks by container.voicePackManager.state.collectAsStateWithLifecycle()
            SpeakScreen(
                uiState = speakState,
                voicePacks = voicePacks,
                onChooseKind = speakViewModel::chooseKind,
                onChooseLanguage = speakViewModel::chooseLanguage,
                onMicTap = speakViewModel::onMicTapped,
                onStopListening = speakViewModel::stopListening,
                onNextTurn = speakViewModel::nextTurn,
                onSayTurnAgain = speakViewModel::sayTurnAgain,
                onStartAgain = speakViewModel::startAgain,
                onDone = {
                    speakViewModel.finish { spoken ->
                        val scanned = LessonSorter.sort(scannedBefore)
                        openNewLesson(SortedLesson(scanned.groups + spoken.groups, scanned.leftOut + spoken.leftOut), LessonViewModel.SOURCE_SPOKEN)
                    }
                },
                onDownloadHindi = container.voicePackManager::downloadHindiPack,
                onCancelHindi = container.voicePackManager::cancelHindiDownload,
                onBack = navController::popBackStack,
                ttsEngine = container.ttsEngine,
                photo = if (notebook.isEmpty()) null else ({ modifier -> NotebookPhotos(notebook, aloudTurnedBy, container.photoReader, modifier) }),
            )
        }

        composable(Routes.LESSON) {
            val source = lessonHolder.source
            if (source == null) {
                LaunchedEffect(Unit) { navController.popBackStack(Routes.HOME, inclusive = false) }
                return@composable
            }
            val lessonViewModel: LessonViewModel = viewModel(
                factory = LessonViewModel.Factory(
                    profileId = activeProfileId,
                    classLabel = homeState.activeClass,
                    source = source,
                    studyStore = container.dataRepository,
                    poemStore = container.dataRepository,
                ),
            )
            val lessonState by lessonViewModel.uiState.collectAsStateWithLifecycle()
            LessonScreen(
                uiState = lessonState,
                onChangeKind = lessonViewModel::changeKind,
                onChange = lessonViewModel::change,
                onRemove = lessonViewModel::remove,
                onUseLeftOut = lessonViewModel::useLeftOut,
                onChoosePlace = lessonViewModel::choosePlace,
                onSave = {
                    lessonViewModel.save { topicId ->
                        homeViewModel.openChapter(topicId)
                        navController.popBackStack(Routes.HOME, inclusive = false)
                    }
                },
                onBack = navController::popBackStack,
                ttsEngine = container.ttsEngine,
            )
        }

        composable(
            route = Routes.STUDY_QUIZ,
            arguments = listOf(
                navArgument("topicId") { type = NavType.LongType },
                navArgument("type") { type = NavType.StringType; defaultValue = "ALL" },
                navArgument("mixSubjectId") { type = NavType.LongType; defaultValue = Routes.NO_ID },
                navArgument("mixBookId") { type = NavType.LongType; defaultValue = Routes.NO_ID },
                navArgument("fromTable") { type = NavType.IntType; defaultValue = 0 },
                navArgument("toTable") { type = NavType.IntType; defaultValue = 0 },
                navArgument("questionId") { type = NavType.LongType; defaultValue = Routes.NO_ID },
                navArgument("minutes") { type = NavType.IntType; defaultValue = 0 },
            ),
        ) { backStackEntry ->
            val topicId = backStackEntry.arguments?.getLong("topicId") ?: Routes.NO_ID
            val mixSubjectId = backStackEntry.arguments?.getLong("mixSubjectId")?.takeIf { it != Routes.NO_ID }
            val mixBookId = backStackEntry.arguments?.getLong("mixBookId")?.takeIf { it != Routes.NO_ID }
            val tables = backStackEntry.arguments?.run { getInt("fromTable")..getInt("toTable") }?.takeIf { it.first > 0 }
            val onlyQuestionId = backStackEntry.arguments?.getLong("questionId")?.takeIf { it != Routes.NO_ID }
            val typeStr = backStackEntry.arguments?.getString("type") ?: "ALL"
            val filterType = if (typeStr == "ALL") null else StudyQuestionType.fromStorage(typeStr)

            val studyQuizViewModel: StudyQuizViewModel = viewModel(
                key = "study_quiz_${activeProfileId}_${topicId}_${onlyQuestionId}_${mixSubjectId}_${mixBookId}_${tables}_${typeStr}_${homeState.preferences.noisyRoomFilterEnabled}",
                factory = StudyQuizViewModel.Factory(
                    topicId = topicId,
                    filterType = filterType,
                    waitOnMistake = homeState.preferences.waitOnMistakeDefault,
                    profileId = activeProfileId,
                    asrEngine = container.createAsrEngine(),
                    ttsEngine = container.ttsEngine,
                    studyStore = container.dataRepository,
                    voicePackStateFlow = container.voicePackManager.state,
                    noisyRoomFilter = homeState.preferences.noisyRoomFilterEnabled,
                    onRequestHindiDownload = container.voicePackManager::downloadHindiPack,
                    onCancelHindiDownload = container.voicePackManager::cancelHindiDownload,
                    onlyQuestionId = onlyQuestionId,
                    mixSubjectId = mixSubjectId,
                    mixBookId = mixBookId,
                    mixTitle = stringResource(R.string.subject_mix_title),
                    tables = tables,
                    lessonTime = backStackEntry.lessonTime(),
                ),
            )
            val studyQuizState by studyQuizViewModel.uiState.collectAsStateWithLifecycle()

            StudyQuizRouteScreen(
                uiState = studyQuizState,
                hapticsEnabled = homeState.preferences.hapticsEnabled,
                showDebugTranscript = homeState.preferences.debugTranscriptEnabled,
                onStartOrResume = studyQuizViewModel::startOrResumeQuiz,
                onPauseAudio = studyQuizViewModel::pauseAudio,
                onRepeatPrompt = studyQuizViewModel::repeatPrompt,
                onMicTap = studyQuizViewModel::onMicTapped,
                onSkipQuestion = studyQuizViewModel::skipQuestion,
                onSayAgain = studyQuizViewModel::sayAgain,
                onNextQuestion = studyQuizViewModel::nextQuestion,
                onToggleAnswerHint = studyQuizViewModel::toggleAnswerHint,
                onDownloadHindiPack = studyQuizViewModel::downloadHindiPack,
                onCancelHindiDownload = studyQuizViewModel::cancelHindiDownload,
                onFinish = studyQuizViewModel::finishSession,
                onRetryMissedOnly = studyQuizViewModel::retryMissedOnly,
                onPracticeAgain = studyQuizViewModel::practiceAgain,
                onLeave = { navController.popBackStack(Routes.HOME, inclusive = false) },
                ttsEngine = container.ttsEngine,
            )
        }

        composable(Routes.KIDS) {
            KidsScreen(
                kids = homeState.profiles,
                studyingKidId = homeState.profile?.id,
                isLocked = homeState.preferences.parentLockEnabled,
                onStudy = { kidId ->
                    homeViewModel.selectProfile(kidId)
                    homeViewModel.selectTab(HomeTab.HOME)
                    navController.popBackStack(Routes.HOME, inclusive = false)
                },
                onAddKid = homeViewModel::addKid,
                onOpenParents = { navController.navigate(Routes.PARENTS) },
                onBack = { navController.popBackStack() },
                ttsEngine = container.ttsEngine,
            )
        }

        composable(Routes.PARENTS) {
            ParentsScreen(
                kids = homeState.profiles,
                preferences = homeState.preferences,
                packs = homeState.voicePackState,
                onSelectLanguage = { tag -> AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) },
                onChangePreferences = homeViewModel::changePreferences,
                onUpdateKid = homeViewModel::updateKid,
                onRemoveKid = homeViewModel::removeKid,
                onDownloadHindi = homeViewModel::downloadHindiVoicePack,
                onCancelHindi = homeViewModel::cancelHindiVoiceDownload,
                onDownloadVoice = homeViewModel::downloadMithuVoice,
                onCancelVoice = homeViewModel::cancelMithuDownload,
                onOpenLicenses = { navController.navigate(Routes.LICENSES) },
                onBack = { navController.popBackStack() },
                ttsEngine = container.ttsEngine,
            )
        }

        composable(
            route = Routes.PLAN_ADD,
            arguments = listOf(
                navArgument("topicId") {
                    type = NavType.LongType
                    defaultValue = Routes.NO_ID
                },
                navArgument("day") {
                    type = NavType.LongType
                    defaultValue = Routes.NO_ID
                },
                navArgument("isOnce") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) { backStackEntry ->
            val choices by produceState<List<PlanChoice>?>(null, activeProfileId, homeState.activeClass) {
                value = container.dataRepository.getPlanChoices(activeProfileId, homeState.activeClass)
            }
            val backToPlan = {
                homeViewModel.selectTab(HomeTab.PLAN)
                navController.popBackStack(Routes.HOME, inclusive = false)
            }
            PlanAddScreen(
                choices = choices,
                today = homeState.today,
                planned = homeState.plan?.lessons.orEmpty(),
                onSave = { target, weekdays, minuteOfDay, minutes ->
                    homeViewModel.addToPlan(target, weekdays, minuteOfDay, minutes)
                    backToPlan()
                },
                onSaveOnce = { target, day, minuteOfDay, minutes ->
                    homeViewModel.addToPlanOnce(target, day, minuteOfDay, minutes)
                    backToPlan()
                },
                onBack = { navController.popBackStack() },
                startTopicId = backStackEntry.arguments?.getLong("topicId")?.takeIf { it > 0L },
                startDay = backStackEntry.arguments?.getLong("day")?.takeIf { it != Routes.NO_ID }?.let(LocalDate::ofEpochDay),
                startsOnce = backStackEntry.arguments?.getBoolean("isOnce") == true,
                startTable = homeState.nextTable ?: TableSessionEngine.MIN_TABLE,
                ttsEngine = container.ttsEngine,
            )
        }

        composable(Routes.EXAMS) {
            ExamsScreen(
                plan = homeState.plan ?: return@composable,
                subjectCount = homeState.activeClassSubjects.size,
                today = homeState.today,
                onAddRounds = homeViewModel::addExamRounds,
                onOpenRound = { navController.navigate(Routes.dateSheet(it)) },
                onOpenTest = { navController.navigate(Routes.exam(it, subjectId = null, day = null)) },
                onBack = { navController.popBackStack() },
                ttsEngine = container.ttsEngine,
            )
        }

        composable(Routes.DATE_SHEET, arguments = listOf(navArgument("roundId") { type = NavType.LongType })) { backStackEntry ->
            val plan = homeState.plan ?: return@composable
            val round = plan.rounds.firstOrNull { it.id == backStackEntry.arguments?.getLong("roundId") } ?: return@composable
            DateSheetScreen(
                round = round,
                plan = plan,
                subjects = homeState.activeClassSubjects,
                today = homeState.today,
                onSetDay = { slot, day -> homeViewModel.setExamDay(round.id, slot, day) },
                onOpenPaper = { navController.navigate(Routes.exam(it, subjectId = null, day = null)) },
                onRename = { homeViewModel.renameExamRound(round.id, it) },
                onRemove = {
                    navController.popBackStack()
                    homeViewModel.removeExamRound(round.id)
                },
                onBack = { navController.popBackStack() },
                ttsEngine = container.ttsEngine,
            )
        }

        composable(
            route = Routes.EXAM,
            arguments = listOf("examId", "subjectId", "day").map { name ->
                navArgument(name) {
                    type = NavType.LongType
                    defaultValue = Routes.NO_ID
                }
            },
        ) { backStackEntry ->
            fun argument(name: String) = backStackEntry.arguments?.getLong(name)?.takeIf { it != Routes.NO_ID }
            val examId = argument("examId")
            val exam = homeState.plan?.exams?.firstOrNull { it.id == examId }
            val examTopicIds by produceState<Set<Long>?>(null, examId) {
                value = examId?.let { container.dataRepository.getExamChapters(it) }.orEmpty()
            }
            // Everything must be read before the form is filled in for the first time.
            if (homeState.activeClassSubjects.isEmpty() || examTopicIds == null || (examId != null && exam == null)) return@composable
            ExamScreen(
                subjects = homeState.activeClassSubjects,
                chapters = homeState.chapters,
                plan = homeState.plan ?: StudyPlan(),
                today = homeState.today,
                onSave = homeViewModel::saveExam,
                onBack = { navController.popBackStack() },
                exam = exam,
                examTopicIds = examTopicIds.orEmpty(),
                onRemove = {
                    navController.popBackStack()
                    examId?.let(homeViewModel::removeExam)
                },
                startSubjectId = argument("subjectId"),
                startDay = argument("day")?.let(LocalDate::ofEpochDay),
                ttsEngine = container.ttsEngine,
            )
        }

        composable(Routes.LEARN, arguments = listOf(navArgument("topicId") { type = NavType.LongType })) { backStackEntry ->
            val topicId = backStackEntry.arguments?.getLong("topicId") ?: Routes.NO_ID
            val cards by produceState<List<LearnCard>?>(null, topicId) {
                val repository = container.dataRepository
                val questions = repository.getWeakestQuestionsFirst(topicId).mapIndexed { place, it ->
                    LearnCard.ofQuestion(StudyQuestionType.fromStorage(it.questionType), it.promptText, it.answerText, it.languageTag, place)
                }
                value = questions + repository.observePoemsInChapter(topicId).first().map { (poem, _) ->
                    LearnCard.ofPoem(poem.title, poem.bodyText, poem.languageTag)
                }
            }
            LearnScreen(
                cards = cards,
                onPractise = {
                    navController.popBackStack()
                    launchTopicPractice(topicId)
                },
                onLeave = { navController.popBackStack() },
                ttsEngine = container.ttsEngine,
            )
        }

        composable(
            route = Routes.DICTATION,
            arguments = listOf(
                navArgument("topicId") { type = NavType.LongType },
                navArgument("minutes") { type = NavType.IntType; defaultValue = 0 },
            ),
        ) { backStackEntry ->
            val topicId = backStackEntry.arguments?.getLong("topicId") ?: Routes.NO_ID
            val dictationViewModel: DictationViewModel = viewModel(
                factory = DictationViewModel.Factory(
                    topicId = topicId,
                    profileId = activeProfileId,
                    asrEngine = container.createAsrEngine(),
                    ttsEngine = container.ttsEngine,
                    studyStore = container.dataRepository,
                    voicePackStateFlow = container.voicePackManager.state,
                    noisyRoomFilter = homeState.preferences.noisyRoomFilterEnabled,
                    lessonTime = backStackEntry.lessonTime(),
                ),
            )
            val dictationState by dictationViewModel.uiState.collectAsStateWithLifecycle()
            DictationScreen(
                uiState = dictationState,
                onSayWord = dictationViewModel::sayWord,
                onMicTap = dictationViewModel::onMicTapped,
                onPauseAudio = dictationViewModel::pauseAudio,
                onToggleTapping = dictationViewModel::toggleTapping,
                onTypeLetter = dictationViewModel::typeLetter,
                onRubOut = dictationViewModel::rubOut,
                onCheck = dictationViewModel::checkSpelling,
                onSpellAgain = dictationViewModel::spellAgain,
                onNextWord = dictationViewModel::nextWord,
                onFinish = dictationViewModel::finishSession,
                onRetryMissed = dictationViewModel::retryMissed,
                onPractiseAgain = dictationViewModel::practiseAgain,
                onLeave = { navController.popBackStack(Routes.HOME, inclusive = false) },
                ttsEngine = container.ttsEngine,
            )
        }

        composable(Routes.LITTLE_TOPICS) {
            val languageTag = homeState.preferences.littleLanguageTag
            val finishedRounds by remember(activeProfileId, languageTag) { container.dataRepository.observeTopicRounds(activeProfileId, languageTag) }
                .collectAsStateWithLifecycle(emptyMap())
            LittleTopicsScreen(
                topicState = topicState,
                languageTag = languageTag,
                finishedRounds = finishedRounds,
                readPicture = container.topicLibrary::readPicture,
                ttsEngine = container.ttsEngine,
                onHome = { navController.popBackStack(Routes.HOME, inclusive = false) },
                onOpen = { topic -> navController.navigate(Routes.little(LittleKind.WORDS, topic.id)) },
            )
        }

        composable(
            route = Routes.LITTLE,
            arguments = listOf(
                navArgument("kind") { type = NavType.StringType },
                navArgument("topic") {
                    type = NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStackEntry ->
            val kind = LittleKind.valueOf(backStackEntry.arguments?.getString("kind").orEmpty())
            val topicId = backStackEntry.arguments?.getString("topic")
            // Kept while the page is open, also when newer topics arrive.
            val topic = remember(topicState.topics.isEmpty()) { topicState.topics.firstOrNull { it.id == topicId } }
            if (kind == LittleKind.WORDS && topic == null) {
                // The app was restarted here. The topics are read in a moment, or this one is gone.
                if (topicState.topics.isNotEmpty()) LaunchedEffect(Unit) { navController.popBackStack(Routes.HOME, inclusive = false) }
                return@composable
            }
            val littleViewModel: LittlePracticeViewModel = viewModel(
                factory = LittlePracticeViewModel.Factory(
                    kind = kind,
                    profileId = activeProfileId,
                    startLanguage = homeState.preferences.littleLanguageTag,
                    asrEngine = container.createAsrEngine(),
                    ttsEngine = container.wordVoice,
                    store = container.dataRepository,
                    voicePackStateFlow = container.voicePackManager.state,
                    noisyRoomFilter = homeState.preferences.noisyRoomFilterEnabled,
                    topic = topic,
                ),
            )
            val littleState by littleViewModel.uiState.collectAsStateWithLifecycle()
            val packState by container.voicePackManager.state.collectAsStateWithLifecycle()
            LittlePracticeScreen(
                uiState = littleState,
                packState = packState,
                readPicture = container.topicLibrary::readPicture,
                onHome = { navController.popBackStack(Routes.HOME, inclusive = false) },
                onSayCard = littleViewModel::sayCard,
                onMicTap = littleViewModel::onMicTapped,
                onMicAllowed = littleViewModel::setMicAllowed,
                onChangeLanguage = { languageTag ->
                    homeViewModel.changePreferences { it.copy(littleLanguageTag = languageTag) }
                    littleViewModel.changeLanguage(languageTag)
                },
                onNext = littleViewModel::next,
                onNextRound = littleViewModel::nextRound,
                onDownloadHindi = container.voicePackManager::downloadHindiPack,
                onCancelDownload = container.voicePackManager::cancelHindiDownload,
                onPause = littleViewModel::pauseAudio,
                onResume = littleViewModel::resume,
            )
        }

        composable(
            route = Routes.POEM_PRACTICE,
            arguments = listOf(navArgument("poemId") { type = NavType.LongType }),
        ) { backStackEntry ->
            val poemId = backStackEntry.arguments?.getLong("poemId") ?: -1L
            val poemViewModel: PoemPracticeViewModel = viewModel(
                key = "poem_practice_${activeProfileId}_${poemId}_${homeState.preferences.noisyRoomFilterEnabled}",
                factory = PoemPracticeViewModel.Factory(
                    poemId = poemId,
                    waitOnMistake = homeState.preferences.waitOnMistakeDefault,
                    profileId = activeProfileId,
                    asrEngine = container.createAsrEngine(),
                    poemStore = container.dataRepository,
                    voicePackStateFlow = container.voicePackManager.state,
                    noisyRoomFilter = homeState.preferences.noisyRoomFilterEnabled,
                    onRequestHindiDownload = container.voicePackManager::downloadHindiPack,
                    onCancelHindiDownload = container.voicePackManager::cancelHindiDownload,
                ),
            )
            val poemState by poemViewModel.uiState.collectAsStateWithLifecycle()

            PoemPracticeRouteScreen(
                uiState = poemState,
                hapticsEnabled = homeState.preferences.hapticsEnabled,
                showDebugTranscript = homeState.preferences.debugTranscriptEnabled,
                onStartListening = poemViewModel::startListening,
                onStopListening = poemViewModel::stopListening,
                onToggleLines = poemViewModel::toggleLines,
                onDownloadHindiPack = poemViewModel::downloadHindiPack,
                onCancelHindiDownload = poemViewModel::cancelHindiDownload,
                onFinish = poemViewModel::finishSession,
                onSayAgain = poemViewModel::resetAndRestart,
                onLeave = { navController.popBackStack(Routes.HOME, inclusive = false) },
                ttsEngine = container.ttsEngine,
            )
        }

        composable(Routes.LICENSES) {
            LicensesScreen(onBack = { navController.popBackStack() })
        }
    }
}
