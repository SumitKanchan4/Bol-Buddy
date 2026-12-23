package com.bolbuddy

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.di.AppContainer
import com.bolbuddy.di.BolBuddyApplication
import com.bolbuddy.ocr.IncomingSharePayload
import com.bolbuddy.ocr.ShareIntentParser
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeViewModel
import com.bolbuddy.ui.home.TablesSelectScreen
import com.bolbuddy.ui.licenses.LicensesScreen
import com.bolbuddy.ui.ocr.CameraCaptureScreen
import com.bolbuddy.ui.ocr.CropOcrScreen
import com.bolbuddy.ui.ocr.PoemScanViewModel
import com.bolbuddy.ui.poems.PoemPracticeRouteScreen
import com.bolbuddy.ui.poems.PoemPracticeViewModel
import com.bolbuddy.ui.poems.PoemReviewScreen
import com.bolbuddy.ui.poems.PoemReviewViewModel
import com.bolbuddy.ui.practice.RandomTableQuizRouteScreen
import com.bolbuddy.ui.practice.RandomTableQuizViewModel
import com.bolbuddy.ui.practice.TablePracticeRouteScreen
import com.bolbuddy.ui.practice.TablePracticeViewModel
import com.bolbuddy.ui.setup.ModelSetupScreen
import com.bolbuddy.ui.setup.ModelSetupViewModel
import com.bolbuddy.ui.study.StudyQuizRouteScreen
import com.bolbuddy.ui.study.StudyQuizViewModel
import com.bolbuddy.ui.study.StudyReviewScreen
import com.bolbuddy.ui.study.StudyReviewViewModel
import com.bolbuddy.ui.theme.BolBuddyTheme
import kotlinx.coroutines.flow.MutableStateFlow
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Entry activity hosting the BolBuddy Compose navigation graph and Android `ACTION_SEND` share receiver.
 */
class MainActivity : ComponentActivity() {
    private val incomingShareFlow = MutableStateFlow<IncomingSharePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            incomingShareFlow.value = ShareIntentParser.extractIncomingShare(this, intent)
        }
        val container = (application as BolBuddyApplication).container
        setContent {
            val pendingShare by incomingShareFlow.collectAsStateWithLifecycle()
            BolBuddyTheme {
                BolBuddyApp(
                    container = container,
                    pendingShare = pendingShare,
                    onConsumeShare = { incomingShareFlow.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingShareFlow.value = ShareIntentParser.extractIncomingShare(this, intent)
    }
}

private enum class ScanDestination {
    POEM,
    STUDY,
}

private data class PoemReviewDraft(
    val seq: Int = 0,
    val poemId: Long = -1L,
    val topicId: Long = -1L,
    val title: String = "",
    val bodyText: String = "",
    val languageTag: String? = null,
    val sourceType: String = "MANUAL",
)

private data class StudyReviewDraft(
    val seq: Int = 0,
    val topicId: Long = -1L,
    val subjectId: Long = -1L,
    val rawText: String = "",
    val languageTag: String? = null,
    val questionType: StudyQuestionType? = null,
    val sourceType: String = "MANUAL",
    val openDictate: Boolean = false,
)

private object Routes {
    const val SETUP = "setup"
    const val HOME = "home"
    const val TABLES = "tables/{fromLabel}"
    const val LICENSES = "licenses"
    const val PRACTICE = "practice/{tableNumber}/{modelDir}"
    const val RANDOM_TABLE_QUIZ = "random_table_quiz/{minTable}/{maxTable}/{count}/{modelDir}"
    const val POEM_CAMERA = "poem_camera"
    const val POEM_SCAN = "poem_scan"
    const val POEM_REVIEW = "poem_review?poemId={poemId}&source={source}&draftSeq={draftSeq}"
    const val POEM_PRACTICE = "poem_practice/{poemId}"
    const val STUDY_REVIEW = "study_review?topicId={topicId}&subjectId={subjectId}&source={source}&draftSeq={draftSeq}"
    const val STUDY_QUIZ = "study_quiz/{topicId}/{type}"

    fun tables(fromLabel: String): String {
        val encoded = URLEncoder.encode(fromLabel, Charsets.UTF_8.name())
        return "tables/$encoded"
    }

    fun practice(tableNumber: Int, modelDir: String): String {
        val encoded = URLEncoder.encode(modelDir, Charsets.UTF_8.name())
        return "practice/$tableNumber/$encoded"
    }

    fun randomTableQuiz(minTable: Int, maxTable: Int, count: Int, modelDir: String): String {
        val encoded = URLEncoder.encode(modelDir, Charsets.UTF_8.name())
        return "random_table_quiz/$minTable/$maxTable/$count/$encoded"
    }

    fun poemReview(poemId: Long, sourceType: String, draftSeq: Int): String {
        val encodedSource = URLEncoder.encode(sourceType, Charsets.UTF_8.name())
        return "poem_review?poemId=$poemId&source=$encodedSource&draftSeq=$draftSeq"
    }

    fun poemPractice(poemId: Long): String = "poem_practice/$poemId"

    fun studyReview(topicId: Long, subjectId: Long, sourceType: String, draftSeq: Int): String {
        val encodedSource = URLEncoder.encode(sourceType, Charsets.UTF_8.name())
        return "study_review?topicId=$topicId&subjectId=$subjectId&source=$encodedSource&draftSeq=$draftSeq"
    }

    fun studyQuiz(topicId: Long, filterType: StudyQuestionType?): String =
        "study_quiz/$topicId/${filterType?.name ?: "ALL"}"
}

@Composable
fun BolBuddyApp(
    container: AppContainer,
    pendingShare: IncomingSharePayload? = null,
    onConsumeShare: () -> Unit = {},
) {
    val navController = rememberNavController()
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
    val scanViewModel: PoemScanViewModel = viewModel(
        factory = PoemScanViewModel.Factory(container.pageImageProcessor),
    )
    val setupState by setupViewModel.uiState.collectAsStateWithLifecycle()
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val scanState by scanViewModel.uiState.collectAsStateWithLifecycle()
    val scanPreviewState by scanViewModel.previewState.collectAsStateWithLifecycle()
    val currentBackStackEntry by navController.currentBackStackEntryFlow.collectAsStateWithLifecycle(initialValue = null)

    var draftSeq by remember { mutableIntStateOf(0) }
    var activeDraft by remember { mutableStateOf(PoemReviewDraft()) }
    var activeStudyDraft by remember { mutableStateOf(StudyReviewDraft()) }
    var scanDestination by remember { mutableStateOf(ScanDestination.STUDY) }
    var pendingScanSubjectId by remember { mutableLongStateOf(-1L) }
    var pendingScanTopicId by remember { mutableLongStateOf(-1L) }
    var appendToExistingScan by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10),
    ) { uris ->
        if (uris.isNotEmpty()) {
            val uriStrings = uris.map { it.toString() }
            homeViewModel.selectTab(HomeTab.SUBJECTS)
            if (appendToExistingScan && scanState.pages.isNotEmpty()) {
                scanViewModel.appendPages(uriStrings, "GALLERY")
            } else {
                scanViewModel.startSessionWithPages(uriStrings, "GALLERY")
                navController.navigate(Routes.POEM_SCAN) {
                    launchSingleTop = true
                }
            }
        }
        appendToExistingScan = false
    }

    fun openNewPoemDraft(
        title: String,
        bodyText: String,
        languageTag: String?,
        sourceType: String,
        poemId: Long = -1L,
        topicId: Long = -1L,
    ) {
        draftSeq += 1
        activeDraft = PoemReviewDraft(
            seq = draftSeq,
            poemId = poemId,
            topicId = topicId,
            title = title,
            bodyText = bodyText,
            languageTag = languageTag,
            sourceType = sourceType,
        )
        navController.navigate(Routes.poemReview(poemId = poemId, sourceType = sourceType, draftSeq = draftSeq))
    }

    fun openStudyDraft(
        rawText: String,
        languageTag: String?,
        sourceType: String,
        topicId: Long = -1L,
        subjectId: Long = -1L,
        questionType: StudyQuestionType? = null,
        openDictate: Boolean = false,
    ) {
        draftSeq += 1
        activeStudyDraft = StudyReviewDraft(
            seq = draftSeq,
            topicId = topicId,
            subjectId = subjectId,
            rawText = rawText,
            languageTag = languageTag,
            questionType = questionType,
            sourceType = sourceType,
            openDictate = openDictate,
        )
        navController.navigate(
            Routes.studyReview(
                topicId = topicId,
                subjectId = subjectId,
                sourceType = sourceType,
                draftSeq = draftSeq,
            ),
        )
    }

    fun launchTopicPractice(topicId: Long) {
        val hasStudyQuestions = homeState.studyQuestions.any { it.topicId == topicId }
        if (hasStudyQuestions) {
            navController.navigate(Routes.studyQuiz(topicId, null))
            return
        }
        val firstPoem = homeState.poems.firstOrNull { it.topicId == topicId }
        if (firstPoem != null) {
            navController.navigate(Routes.poemPractice(firstPoem.id))
            return
        }
        homeViewModel.openChapter(topicId)
    }

    fun launchRandomTablesOrSetup(minTable: Int, maxTable: Int, count: Int) {
        val modelDir = setupState.modelDirPath
        if (modelDir != null) {
            navController.navigate(Routes.randomTableQuiz(minTable, maxTable, count, modelDir))
        } else {
            navController.navigate(Routes.SETUP)
        }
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

        homeViewModel.selectTab(HomeTab.SUBJECTS)
        when (share) {
            is IncomingSharePayload.Text -> {
                openNewPoemDraft(
                    title = share.suggestedTitle,
                    bodyText = share.bodyText,
                    languageTag = share.languageTag,
                    sourceType = "SHARE",
                )
            }
            is IncomingSharePayload.Images -> {
                appendToExistingScan = false
                scanDestination = ScanDestination.STUDY
                pendingScanSubjectId = -1L
                pendingScanTopicId = -1L
                scanViewModel.startSessionWithPages(
                    uriStrings = share.localImageUris.map { it.toString() },
                    sourceType = "SHARE",
                )
                navController.navigate(Routes.POEM_SCAN) {
                    launchSingleTop = true
                }
            }
        }
        onConsumeShare()
    }

    val activeProfileId = homeState.profile?.id ?: 1L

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
            HomeScreen(
                uiState = homeState,
                onSelectTab = homeViewModel::selectTab,
                onMarkParentUnlocked = homeViewModel::markParentUnlockedForSession,
                onSelectProfile = homeViewModel::selectProfile,
                onCreateProfile = homeViewModel::createProfile,
                onUpdateProfile = homeViewModel::updateProfileDetails,
                onSwitchActiveClass = homeViewModel::switchActiveClass,
                onPromoteClass = homeViewModel::promoteProfileClass,
                onOpenTablesFromHome = { navController.navigate(Routes.tables("Home")) },
                onOpenTablesFromMaths = { navController.navigate(Routes.tables("Maths")) },
                onStartDailyMix = {
                    val chapter = homeState.continueLessonChapter
                    if (chapter != null) {
                        launchTopicPractice(chapter.id)
                    } else {
                        launchRandomTablesOrSetup(minTable = 2, maxTable = 10, count = 8)
                    }
                },
                onContinueLesson = {
                    val chapter = homeState.continueLessonChapter
                    if (chapter != null) {
                        launchTopicPractice(chapter.id)
                    } else {
                        homeViewModel.selectTab(HomeTab.SUBJECTS)
                    }
                },
                onFixMissed = {
                    val missed = homeState.latestMistakeSession
                    when {
                        missed?.topicId != null -> launchTopicPractice(missed.topicId!!)
                        missed?.mode == PracticeDataRepository.MODE_TABLES ||
                            missed?.mode == PracticeDataRepository.MODE_RANDOM_TABLES -> {
                            navController.navigate(Routes.tables("Home"))
                        }
                        else -> homeViewModel.selectTab(HomeTab.REPORTS)
                    }
                },
                onOpenSubject = homeViewModel::openSubject,
                onOpenChapter = homeViewModel::openChapter,
                onBackToSubjectsGrid = homeViewModel::backToSubjectsGrid,
                onBackToSubjectChapters = homeViewModel::backToSubjectChapters,
                onToggleArchive = homeViewModel::toggleArchivedClasses,
                onCreateSubject = homeViewModel::createSubject,
                onCreateChapter = homeViewModel::createChapter,
                onPracticeSubjectMix = { subject ->
                    val subjChapter = homeState.chapters.firstOrNull { ch ->
                        ch.subjectId == subject.id &&
                            (homeState.studyQuestions.any { it.topicId == ch.id } || homeState.poems.any { it.topicId == ch.id })
                    }
                    if (subjChapter != null) {
                        launchTopicPractice(subjChapter.id)
                    }
                },
                onPracticeChapterMix = { chapter -> launchTopicPractice(chapter.id) },
                onSelectPoem = { poem -> navController.navigate(Routes.poemPractice(poem.id)) },
                onEditPoem = { poem ->
                    openNewPoemDraft(
                        poemId = poem.id,
                        topicId = poem.topicId ?: -1L,
                        title = poem.title,
                        bodyText = poem.bodyText,
                        languageTag = poem.languageTag,
                        sourceType = poem.sourceType,
                    )
                },
                onDeletePoem = homeViewModel::deletePoem,
                onCaptureStudyPhoto = { subjId, topicId ->
                    scanDestination = ScanDestination.STUDY
                    pendingScanSubjectId = subjId ?: -1L
                    pendingScanTopicId = topicId ?: -1L
                    appendToExistingScan = false
                    navController.navigate(Routes.POEM_CAMERA)
                },
                onPickStudyFromGallery = { subjId, topicId ->
                    scanDestination = ScanDestination.STUDY
                    pendingScanSubjectId = subjId ?: -1L
                    pendingScanTopicId = topicId ?: -1L
                    appendToExistingScan = false
                    galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onAddManualStudy = { subjId, topicId, openDictate ->
                    openStudyDraft(
                        rawText = "",
                        languageTag = null,
                        sourceType = if (openDictate) "VOICE_DICTATE" else "MANUAL",
                        topicId = topicId ?: -1L,
                        subjectId = subjId ?: -1L,
                        openDictate = openDictate,
                    )
                },
                onStartStudyQuiz = { topicId, filterType ->
                    navController.navigate(Routes.studyQuiz(topicId, filterType))
                },
                onEditStudyChapter = { topicId ->
                    openStudyDraft(
                        rawText = "",
                        languageTag = null,
                        sourceType = "MANUAL",
                        topicId = topicId,
                    )
                },
                onDeleteStudyChapter = homeViewModel::deleteStudyChapter,
                onSelectReportPeriod = homeViewModel::setReportPeriod,
                onPracticeReportHighlight = { highlight ->
                    when {
                        highlight.isTablesTarget -> navController.navigate(Routes.tables("Reports"))
                        highlight.topicId != null -> launchTopicPractice(highlight.topicId!!)
                        else -> homeViewModel.selectTab(HomeTab.SUBJECTS)
                    }
                },
                onToggleParentLock = homeViewModel::setParentLockEnabled,
                onToggleAutoReadMistakes = homeViewModel::setAutoReadMistakesOnFinish,
                onToggleWaitOnMistake = homeViewModel::setWaitOnMistake,
                onToggleHaptics = homeViewModel::setHapticsEnabled,
                onToggleNoisyRoomFilter = homeViewModel::setNoisyRoomFilterEnabled,
                onToggleDebugTranscript = homeViewModel::setDebugTranscriptEnabled,
                onDownloadHindiPack = homeViewModel::downloadHindiVoicePack,
                onCancelHindiPack = homeViewModel::cancelHindiVoiceDownload,
                onOpenLicenses = { navController.navigate(Routes.LICENSES) },
            )
        }

        composable(
            route = Routes.TABLES,
            arguments = listOf(navArgument("fromLabel") { type = NavType.StringType; defaultValue = "Home" }),
        ) { backStackEntry ->
            val fromLabel = URLDecoder.decode(backStackEntry.arguments?.getString("fromLabel") ?: "Home", Charsets.UTF_8.name())
            TablesSelectScreen(
                backLabel = fromLabel,
                masteredTables = homeState.masteredTableNumbers,
                bestAccuracyPercent = homeState.tablesBestAccuracyPercent,
                onSelectOrderTable = { tableNumber ->
                    val modelDir = setupState.modelDirPath
                    if (modelDir != null) {
                        navController.navigate(Routes.practice(tableNumber, modelDir))
                    } else {
                        navController.navigate(Routes.SETUP)
                    }
                },
                onStartDodgingQuiz = { minTable, maxTable, count ->
                    launchRandomTablesOrSetup(minTable, maxTable, count)
                },
                onBack = { navController.popBackStack() },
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
                onPracticeAgain = practiceViewModel::resetAndRestart,
                onBackHome = { navController.popBackStack() },
                ttsEngine = container.ttsEngine,
                autoReadMistakes = homeState.preferences.autoReadMistakesOnFinish,
                stickerProgress = homeState.stickerProgress,
            )
        }

        composable(
            route = Routes.RANDOM_TABLE_QUIZ,
            arguments = listOf(
                navArgument("minTable") { type = NavType.IntType },
                navArgument("maxTable") { type = NavType.IntType },
                navArgument("count") { type = NavType.IntType },
                navArgument("modelDir") { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val minTable = backStackEntry.arguments?.getInt("minTable") ?: 2
            val maxTable = backStackEntry.arguments?.getInt("maxTable") ?: 10
            val count = backStackEntry.arguments?.getInt("count") ?: 10
            val encodedDir = backStackEntry.arguments?.getString("modelDir").orEmpty()
            val modelDir = URLDecoder.decode(encodedDir, Charsets.UTF_8.name())

            val quizViewModel: RandomTableQuizViewModel = viewModel(
                key = "random_quiz_${activeProfileId}_${minTable}_${maxTable}_${count}_${homeState.preferences.noisyRoomFilterEnabled}",
                factory = RandomTableQuizViewModel.Factory(
                    minTable = minTable,
                    maxTable = maxTable,
                    questionCount = count,
                    waitOnMistake = homeState.preferences.waitOnMistakeDefault,
                    profileId = activeProfileId,
                    modelDirPath = modelDir,
                    asrEngine = container.createAsrEngine(),
                    ttsEngine = container.ttsEngine,
                    dataRepository = container.dataRepository,
                    noisyRoomFilter = homeState.preferences.noisyRoomFilterEnabled,
                ),
            )
            val quizState by quizViewModel.uiState.collectAsStateWithLifecycle()

            RandomTableQuizRouteScreen(
                uiState = quizState,
                hapticsEnabled = homeState.preferences.hapticsEnabled,
                showDebugTranscript = homeState.preferences.debugTranscriptEnabled,
                onStartOrResume = quizViewModel::startOrResumeQuiz,
                onPauseAudio = quizViewModel::pauseAudio,
                onRepeatPrompt = quizViewModel::repeatPrompt,
                onDoneSpeaking = quizViewModel::submitManualDone,
                onSkipQuestion = quizViewModel::skipQuestion,
                onFinish = quizViewModel::finishSession,
                onRetryMissedOnly = quizViewModel::retryMissedOnly,
                onPracticeAgain = quizViewModel::startFreshQuiz,
                onBackHome = { navController.popBackStack() },
                ttsEngine = container.ttsEngine,
                autoReadMistakes = homeState.preferences.autoReadMistakesOnFinish,
                stickerProgress = homeState.stickerProgress,
            )
        }

        composable(Routes.POEM_CAMERA) {
            val nextPageNumber = if (appendToExistingScan) scanState.pages.size + 1 else 1
            CameraCaptureScreen(
                title = if (appendToExistingScan && nextPageNumber > 1) {
                    "Take Page $nextPageNumber Photo"
                } else {
                    "Scan Textbook Page"
                },
                onImageCaptured = { uri ->
                    val uriStr = uri.toString()
                    if (appendToExistingScan && scanState.pages.isNotEmpty()) {
                        scanViewModel.appendPages(listOf(uriStr), "CAMERA")
                        appendToExistingScan = false
                        navController.popBackStack()
                    } else {
                        appendToExistingScan = false
                        scanViewModel.startSessionWithPages(listOf(uriStr), "CAMERA")
                        navController.navigate(Routes.POEM_SCAN) {
                            popUpTo(Routes.POEM_CAMERA) { inclusive = true }
                        }
                    }
                },
                onBack = {
                    appendToExistingScan = false
                    navController.popBackStack()
                },
            )
        }

        composable(Routes.POEM_SCAN) {
            CropOcrScreen(
                uiState = scanState,
                previewState = scanPreviewState,
                onSelectPage = scanViewModel::selectPage,
                onRemovePage = scanViewModel::removePage,
                onMoveActivePage = scanViewModel::moveActivePage,
                onAddFromCamera = {
                    appendToExistingScan = true
                    navController.navigate(Routes.POEM_CAMERA)
                },
                onAddFromGallery = {
                    appendToExistingScan = true
                    galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onToggleCropMode = scanViewModel::toggleCropMode,
                onUpdateCropRect = scanViewModel::updateActiveCropRect,
                onRescanActivePage = scanViewModel::rescanActivePage,
                onRotateActivePage = scanViewModel::rotateActivePage90,
                onTapImagePoint = scanViewModel::toggleLineAtPoint,
                onToggleLine = scanViewModel::toggleLineSelection,
                onSelectAllLines = scanViewModel::setAllLinesSelectedOnActivePage,
                onProceedToReview = {
                    val merged = scanState.mergedSelection
                    val primarySource = scanState.pages.firstOrNull()?.sourceType ?: "CAMERA"
                    if (scanDestination == ScanDestination.STUDY) {
                        openStudyDraft(
                            rawText = merged.bodyText,
                            languageTag = merged.detectedLanguageTag,
                            sourceType = primarySource,
                            topicId = pendingScanTopicId,
                            subjectId = pendingScanSubjectId,
                        )
                    } else {
                        openNewPoemDraft(
                            title = merged.suggestedTitle,
                            bodyText = merged.bodyText,
                            languageTag = merged.detectedLanguageTag,
                            sourceType = primarySource,
                            topicId = pendingScanTopicId,
                        )
                    }
                },
                onManualEntryFallback = {
                    val primarySource = scanState.pages.firstOrNull()?.sourceType ?: "MANUAL"
                    if (scanDestination == ScanDestination.STUDY) {
                        openStudyDraft(
                            rawText = "",
                            languageTag = null,
                            sourceType = primarySource,
                            topicId = pendingScanTopicId,
                            subjectId = pendingScanSubjectId,
                        )
                    } else {
                        openNewPoemDraft(
                            title = "",
                            bodyText = "",
                            languageTag = null,
                            sourceType = primarySource,
                            topicId = pendingScanTopicId,
                        )
                    }
                },
                onBack = {
                    scanViewModel.clearSession()
                    navController.popBackStack()
                },
                isStudyScanMode = scanDestination == ScanDestination.STUDY,
                onSelectScanMode = { isStudy ->
                    scanDestination = if (isStudy) ScanDestination.STUDY else ScanDestination.POEM
                },
            )
        }

        composable(
            route = Routes.POEM_REVIEW,
            arguments = listOf(
                navArgument("poemId") { type = NavType.LongType; defaultValue = -1L },
                navArgument("source") { type = NavType.StringType; defaultValue = "MANUAL" },
                navArgument("draftSeq") { type = NavType.IntType; defaultValue = 0 },
            ),
        ) { backStackEntry ->
            val poemIdArg = backStackEntry.arguments?.getLong("poemId") ?: -1L
            val seqArg = backStackEntry.arguments?.getInt("draftSeq") ?: 0
            val sourceArg = URLDecoder.decode(backStackEntry.arguments?.getString("source") ?: "MANUAL", Charsets.UTF_8.name())
            val matchingDraft = if (activeDraft.seq == seqArg) activeDraft else PoemReviewDraft(poemId = poemIdArg, sourceType = sourceArg)

            val reviewViewModel: PoemReviewViewModel = viewModel(
                key = "poem_review_${activeProfileId}_${poemIdArg}_$seqArg",
                factory = PoemReviewViewModel.Factory(
                    profileId = activeProfileId,
                    poemId = poemIdArg.takeIf { it > 0L },
                    initialTitle = matchingDraft.title,
                    initialBody = matchingDraft.bodyText,
                    initialLanguageTag = matchingDraft.languageTag,
                    sourceType = matchingDraft.sourceType,
                    poemStore = container.dataRepository,
                    initialTopicId = matchingDraft.topicId.takeIf { it > 0L },
                ),
            )
            val reviewState by reviewViewModel.uiState.collectAsStateWithLifecycle()

            PoemReviewScreen(
                uiState = reviewState,
                onTitleChange = reviewViewModel::updateTitle,
                onBodyChange = reviewViewModel::updateBodyText,
                onSelectLanguage = reviewViewModel::selectLanguage,
                onSelectTopic = reviewViewModel::selectTopic,
                onCreateTopic = reviewViewModel::createTopic,
                onSave = {
                    reviewViewModel.savePoem {
                        scanViewModel.clearSession()
                        homeViewModel.selectTab(HomeTab.SUBJECTS)
                        navController.popBackStack(Routes.HOME, inclusive = false)
                    }
                },
                onSaveAndPractice = {
                    reviewViewModel.savePoem { savedId ->
                        scanViewModel.clearSession()
                        homeViewModel.selectTab(HomeTab.SUBJECTS)
                        navController.navigate(Routes.poemPractice(savedId)) {
                            popUpTo(Routes.HOME) { inclusive = false }
                        }
                    }
                },
                onBack = { navController.popBackStack() },
                onSwitchToStudyImport = {
                    homeViewModel.selectTab(HomeTab.SUBJECTS)
                    openStudyDraft(
                        rawText = reviewState.bodyText,
                        languageTag = reviewState.languageTag,
                        sourceType = reviewState.sourceType,
                        topicId = reviewState.selectedTopicId ?: -1L,
                        subjectId = homeState.selectedSubjectId ?: -1L,
                    )
                },
            )
        }

        composable(
            route = Routes.STUDY_REVIEW,
            arguments = listOf(
                navArgument("topicId") { type = NavType.LongType; defaultValue = -1L },
                navArgument("subjectId") { type = NavType.LongType; defaultValue = -1L },
                navArgument("source") { type = NavType.StringType; defaultValue = "MANUAL" },
                navArgument("draftSeq") { type = NavType.IntType; defaultValue = 0 },
            ),
        ) { backStackEntry ->
            val topicIdArg = backStackEntry.arguments?.getLong("topicId") ?: -1L
            val subjectIdArg = backStackEntry.arguments?.getLong("subjectId") ?: -1L
            val seqArg = backStackEntry.arguments?.getInt("draftSeq") ?: 0
            val sourceArg = URLDecoder.decode(backStackEntry.arguments?.getString("source") ?: "MANUAL", Charsets.UTF_8.name())
            val matchingDraft = if (activeStudyDraft.seq == seqArg) {
                activeStudyDraft
            } else {
                StudyReviewDraft(topicId = topicIdArg, subjectId = subjectIdArg, sourceType = sourceArg)
            }

            val studyReviewViewModel: StudyReviewViewModel = viewModel(
                key = "study_review_${activeProfileId}_${topicIdArg}_${subjectIdArg}_$seqArg",
                factory = StudyReviewViewModel.Factory(
                    profileId = activeProfileId,
                    initialTopicId = topicIdArg.takeIf { it > 0L },
                    initialSubjectId = subjectIdArg.takeIf { it > 0L },
                    initialRawText = matchingDraft.rawText,
                    initialLanguageTag = matchingDraft.languageTag,
                    initialQuestionType = matchingDraft.questionType,
                    sourceType = matchingDraft.sourceType,
                    studyStore = container.dataRepository,
                    activeClassLabel = homeState.activeClass,
                    asrEngine = container.createAsrEngine(),
                    voicePackStateFlow = container.voicePackManager.state,
                    noisyRoomFilter = homeState.preferences.noisyRoomFilterEnabled,
                    openDictateInitially = matchingDraft.openDictate,
                ),
            )
            val studyReviewState by studyReviewViewModel.uiState.collectAsStateWithLifecycle()

            StudyReviewScreen(
                uiState = studyReviewState,
                onSelectSubject = studyReviewViewModel::selectSubject,
                onCreateSubject = studyReviewViewModel::createSubject,
                onSetSubjectLanguage = studyReviewViewModel::setSubjectLanguage,
                onSelectChapter = studyReviewViewModel::selectChapter,
                onCreateChapter = studyReviewViewModel::createChapter,
                onSelectType = studyReviewViewModel::selectType,
                onRawTextChange = studyReviewViewModel::updateRawInputText,
                onAutoSplit = { studyReviewViewModel.parseRawTextIntoCards(append = false) },
                onAddCard = studyReviewViewModel::addEmptyCard,
                onUpdateCardPrompt = studyReviewViewModel::updateCardPrompt,
                onUpdateCardAnswer = studyReviewViewModel::updateCardAnswer,
                onUpdateCardType = studyReviewViewModel::updateCardType,
                onCycleCardLanguageOverride = studyReviewViewModel::cycleCardLanguageOverride,
                onRemoveCard = studyReviewViewModel::removeCard,
                onSave = {
                    studyReviewViewModel.saveQuestions {
                        scanViewModel.clearSession()
                        homeViewModel.selectTab(HomeTab.SUBJECTS)
                        navController.popBackStack(Routes.HOME, inclusive = false)
                    }
                },
                onSaveAndPractice = {
                    studyReviewViewModel.saveQuestions { savedTopicId ->
                        scanViewModel.clearSession()
                        homeViewModel.selectTab(HomeTab.SUBJECTS)
                        navController.navigate(Routes.studyQuiz(savedTopicId, null)) {
                            popUpTo(Routes.HOME) { inclusive = false }
                        }
                    }
                },
                onBack = { navController.popBackStack() },
                onOpenVoiceDictation = studyReviewViewModel::openVoiceDictation,
                onCloseVoiceDictation = studyReviewViewModel::closeVoiceDictation,
                onDictationPromptChange = studyReviewViewModel::updateDictationPromptDraft,
                onDictationAnswerChange = studyReviewViewModel::updateDictationAnswerDraft,
                onStartDictatingPrompt = { studyReviewViewModel.startDictatingField(isPrompt = true) },
                onStartDictatingAnswer = { studyReviewViewModel.startDictatingField(isPrompt = false) },
                onStopDictating = studyReviewViewModel::stopDictatingField,
                onSaveDictatedCard = studyReviewViewModel::commitDictatedCard,
            )
        }

        composable(
            route = Routes.STUDY_QUIZ,
            arguments = listOf(
                navArgument("topicId") { type = NavType.LongType },
                navArgument("type") { type = NavType.StringType; defaultValue = "ALL" },
            ),
        ) { backStackEntry ->
            val topicId = backStackEntry.arguments?.getLong("topicId") ?: -1L
            val typeStr = backStackEntry.arguments?.getString("type") ?: "ALL"
            val filterType = if (typeStr == "ALL") null else StudyQuestionType.fromStorage(typeStr)

            val studyQuizViewModel: StudyQuizViewModel = viewModel(
                key = "study_quiz_${activeProfileId}_${topicId}_${typeStr}_${homeState.preferences.noisyRoomFilterEnabled}",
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
                onSubmitManualDone = studyQuizViewModel::submitManualDone,
                onSkipQuestion = studyQuizViewModel::skipQuestion,
                onToggleAnswerHint = studyQuizViewModel::toggleAnswerHint,
                onDownloadHindiPack = studyQuizViewModel::downloadHindiPack,
                onCancelHindiDownload = studyQuizViewModel::cancelHindiDownload,
                onFinish = studyQuizViewModel::finishSession,
                onRetryMissedOnly = studyQuizViewModel::retryMissedOnly,
                onPracticeAgain = studyQuizViewModel::practiceAgain,
                onBackHome = {
                    homeViewModel.selectTab(HomeTab.SUBJECTS)
                    navController.popBackStack(Routes.HOME, inclusive = false)
                },
                ttsEngine = container.ttsEngine,
                autoReadMistakes = homeState.preferences.autoReadMistakesOnFinish,
                stickerProgress = homeState.stickerProgress,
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
                onToggleBlur = poemViewModel::toggleBlurMode,
                onSetPeeking = poemViewModel::setPeeking,
                onDownloadHindiPack = poemViewModel::downloadHindiPack,
                onCancelHindiDownload = poemViewModel::cancelHindiDownload,
                onFinish = poemViewModel::finishSession,
                onPracticeAgain = poemViewModel::resetAndRestart,
                onBackHome = {
                    homeViewModel.selectTab(HomeTab.SUBJECTS)
                    navController.popBackStack(Routes.HOME, inclusive = false)
                },
                ttsEngine = container.ttsEngine,
                autoReadMistakes = homeState.preferences.autoReadMistakesOnFinish,
                stickerProgress = homeState.stickerProgress,
            )
        }

        composable(Routes.LICENSES) {
            LicensesScreen(onBack = { navController.popBackStack() })
        }
    }
}
