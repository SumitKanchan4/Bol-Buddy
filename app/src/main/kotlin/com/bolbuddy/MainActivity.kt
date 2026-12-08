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
import com.bolbuddy.di.AppContainer
import com.bolbuddy.di.BolBuddyApplication
import com.bolbuddy.ocr.IncomingSharePayload
import com.bolbuddy.ocr.ShareIntentParser
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeViewModel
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

private data class PoemReviewDraft(
    val seq: Int = 0,
    val poemId: Long = -1L,
    val title: String = "",
    val bodyText: String = "",
    val languageTag: String? = null,
    val sourceType: String = "MANUAL",
)

private object Routes {
    const val SETUP = "setup"
    const val HOME = "home"
    const val LICENSES = "licenses"
    const val PRACTICE = "practice/{tableNumber}/{modelDir}"
    const val RANDOM_TABLE_QUIZ = "random_table_quiz/{minTable}/{maxTable}/{count}/{modelDir}"
    const val POEM_CAMERA = "poem_camera"
    const val POEM_SCAN = "poem_scan"
    const val POEM_REVIEW = "poem_review?poemId={poemId}&source={source}&draftSeq={draftSeq}"
    const val POEM_PRACTICE = "poem_practice/{poemId}"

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
    var appendToExistingScan by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10),
    ) { uris ->
        if (uris.isNotEmpty()) {
            val uriStrings = uris.map { it.toString() }
            homeViewModel.selectTab(HomeTab.POEMS)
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

    fun openNewDraft(title: String, bodyText: String, languageTag: String?, sourceType: String, poemId: Long = -1L) {
        draftSeq += 1
        activeDraft = PoemReviewDraft(
            seq = draftSeq,
            poemId = poemId,
            title = title,
            bodyText = bodyText,
            languageTag = languageTag,
            sourceType = sourceType,
        )
        navController.navigate(Routes.poemReview(poemId = poemId, sourceType = sourceType, draftSeq = draftSeq))
    }

    // Refresh voice pack state and preload English weights once installed.
    LaunchedEffect(setupState.modelDirPath) {
        setupState.modelDirPath?.let { dir ->
            container.voicePackManager.refreshPacks(preferRemote = false)
            container.preloadAsrModel(dir)
        }
    }

    // Handle external ACTION_SEND / ACTION_SEND_MULTIPLE shares once setup transitions out of Routes.SETUP cleanly.
    val currentRoute = currentBackStackEntry?.destination?.route
    LaunchedEffect(pendingShare, setupState.isReady, currentRoute) {
        val share = pendingShare ?: return@LaunchedEffect
        if (!setupState.isReady || currentRoute == null || currentRoute == Routes.SETUP) return@LaunchedEffect

        homeViewModel.selectTab(HomeTab.POEMS)
        when (share) {
            is IncomingSharePayload.Text -> {
                openNewDraft(
                    title = share.suggestedTitle,
                    bodyText = share.bodyText,
                    languageTag = share.languageTag,
                    sourceType = "SHARE",
                )
            }
            is IncomingSharePayload.Images -> {
                appendToExistingScan = false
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
                onSelectTable = { tableNumber ->
                    val modelDir = setupState.modelDirPath
                    if (modelDir != null) {
                        navController.navigate(Routes.practice(tableNumber, modelDir))
                    } else {
                        navController.navigate(Routes.SETUP)
                    }
                },
                onRenameProfile = homeViewModel::renameKidProfile,
                onToggleWaitOnMistake = homeViewModel::setWaitOnMistake,
                onToggleHaptics = homeViewModel::setHapticsEnabled,
                onToggleDebugTranscript = homeViewModel::setDebugTranscriptEnabled,
                onOpenLicenses = { navController.navigate(Routes.LICENSES) },
                onToggleNoisyRoomFilter = homeViewModel::setNoisyRoomFilterEnabled,
                onStartRandomTableQuiz = { minTable, maxTable, count ->
                    val modelDir = setupState.modelDirPath
                    if (modelDir != null) {
                        navController.navigate(Routes.randomTableQuiz(minTable, maxTable, count, modelDir))
                    } else {
                        navController.navigate(Routes.SETUP)
                    }
                },
                onSelectTab = homeViewModel::selectTab,
                onSelectPoem = { poem ->
                    navController.navigate(Routes.poemPractice(poem.id))
                },
                onEditPoem = { poem ->
                    openNewDraft(
                        poemId = poem.id,
                        title = poem.title,
                        bodyText = poem.bodyText,
                        languageTag = poem.languageTag,
                        sourceType = poem.sourceType,
                    )
                },
                onDeletePoem = homeViewModel::deletePoem,
                onCapturePoemPhoto = {
                    appendToExistingScan = false
                    navController.navigate(Routes.POEM_CAMERA)
                },
                onPickPoemFromGallery = {
                    appendToExistingScan = false
                    galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onAddManualPoem = {
                    openNewDraft(
                        title = "",
                        bodyText = "",
                        languageTag = null,
                        sourceType = "MANUAL",
                    )
                },
                onDownloadHindiPack = homeViewModel::downloadHindiVoicePack,
                onCancelHindiPack = homeViewModel::cancelHindiVoiceDownload,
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
                key = "table_${tableNumber}_${homeState.preferences.noisyRoomFilterEnabled}",
                factory = TablePracticeViewModel.Factory(
                    tableNumber = tableNumber,
                    waitOnMistake = homeState.preferences.waitOnMistakeDefault,
                    profileId = homeState.profile?.id ?: 1L,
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
                key = "random_quiz_${minTable}_${maxTable}_${count}_${homeState.preferences.noisyRoomFilterEnabled}",
                factory = RandomTableQuizViewModel.Factory(
                    minTable = minTable,
                    maxTable = maxTable,
                    questionCount = count,
                    waitOnMistake = homeState.preferences.waitOnMistakeDefault,
                    profileId = homeState.profile?.id ?: 1L,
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
            )
        }

        composable(Routes.POEM_CAMERA) {
            val nextPageNumber = if (appendToExistingScan) scanState.pages.size + 1 else 1
            CameraCaptureScreen(
                title = if (appendToExistingScan && nextPageNumber > 1) {
                    "Take Page $nextPageNumber Photo"
                } else {
                    "Take Poem Photo"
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
                    openNewDraft(
                        title = merged.suggestedTitle,
                        bodyText = merged.bodyText,
                        languageTag = merged.detectedLanguageTag,
                        sourceType = primarySource,
                    )
                },
                onManualEntryFallback = {
                    val primarySource = scanState.pages.firstOrNull()?.sourceType ?: "MANUAL"
                    openNewDraft(
                        title = "",
                        bodyText = "",
                        languageTag = null,
                        sourceType = primarySource,
                    )
                },
                onBack = {
                    scanViewModel.clearSession()
                    navController.popBackStack()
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
                key = "poem_review_${poemIdArg}_$seqArg",
                factory = PoemReviewViewModel.Factory(
                    profileId = homeState.profile?.id ?: 1L,
                    poemId = poemIdArg.takeIf { it > 0L },
                    initialTitle = matchingDraft.title,
                    initialBody = matchingDraft.bodyText,
                    initialLanguageTag = matchingDraft.languageTag,
                    sourceType = matchingDraft.sourceType,
                    poemStore = container.dataRepository,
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
                        homeViewModel.selectTab(HomeTab.POEMS)
                        navController.popBackStack(Routes.HOME, inclusive = false)
                    }
                },
                onSaveAndPractice = {
                    reviewViewModel.savePoem { savedId ->
                        scanViewModel.clearSession()
                        homeViewModel.selectTab(HomeTab.POEMS)
                        navController.navigate(Routes.poemPractice(savedId)) {
                            popUpTo(Routes.HOME) { inclusive = false }
                        }
                    }
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = Routes.POEM_PRACTICE,
            arguments = listOf(navArgument("poemId") { type = NavType.LongType }),
        ) { backStackEntry ->
            val poemId = backStackEntry.arguments?.getLong("poemId") ?: -1L
            val poemViewModel: PoemPracticeViewModel = viewModel(
                key = "poem_practice_${poemId}_${homeState.preferences.noisyRoomFilterEnabled}",
                factory = PoemPracticeViewModel.Factory(
                    poemId = poemId,
                    waitOnMistake = homeState.preferences.waitOnMistakeDefault,
                    profileId = homeState.profile?.id ?: 1L,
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
                    homeViewModel.selectTab(HomeTab.POEMS)
                    navController.popBackStack(Routes.HOME, inclusive = false)
                },
            )
        }

        composable(Routes.LICENSES) {
            LicensesScreen(onBack = { navController.popBackStack() })
        }
    }
}
