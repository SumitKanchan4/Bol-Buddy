package com.bolbuddy

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.PracticeSessionEntity
import com.bolbuddy.core.data.StudyQuestionEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.TopicEntity
import com.bolbuddy.core.data.UserPreferences
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.domain.PoemMatcher
import com.bolbuddy.core.domain.RandomTableQuestion
import com.bolbuddy.core.domain.RandomTableQuizEngine
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizEngine
import com.bolbuddy.core.domain.StudyQuizItem
import com.bolbuddy.core.domain.TableSessionEngine
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.ocr.NormalizedBoundingBox
import com.bolbuddy.ocr.OcrLineCandidate
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeUiState
import com.bolbuddy.ui.home.SubjectsDrillLevel
import com.bolbuddy.ui.home.TablesSelectScreen
import com.bolbuddy.ui.licenses.LicensesScreen
import com.bolbuddy.ui.ocr.ActivePagePreviewState
import com.bolbuddy.ui.ocr.CropOcrScreen
import com.bolbuddy.ui.ocr.LoadedPageImage
import com.bolbuddy.ui.ocr.PoemScanUiState
import com.bolbuddy.ui.ocr.ScannedPageState
import com.bolbuddy.ui.poems.PoemPracticeRouteScreen
import com.bolbuddy.ui.poems.PoemPracticeUiState
import com.bolbuddy.ui.poems.PoemReviewScreen
import com.bolbuddy.ui.poems.PoemReviewUiState
import com.bolbuddy.ui.practice.OralQuizTurnPhase
import com.bolbuddy.ui.practice.RandomTableQuizRouteScreen
import com.bolbuddy.ui.practice.RandomTableQuizUiState
import com.bolbuddy.ui.practice.TablePracticeRouteScreen
import com.bolbuddy.ui.practice.TablePracticeUiState
import com.bolbuddy.ui.setup.ModelSetupScreen
import com.bolbuddy.ui.setup.ModelSetupUiState
import com.bolbuddy.ui.study.StudyQuizRouteScreen
import com.bolbuddy.ui.study.StudyQuizUiState
import com.bolbuddy.ui.theme.BolBuddyTheme
import com.bolbuddy.voice.VoicePackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BolBuddyUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun modelSetupScreenShowsDownloadAndRetryOnFailure() {
        var clickedDownload = false
        composeRule.setContent {
            BolBuddyTheme {
                ModelSetupScreen(
                    uiState = ModelSetupUiState(
                        isLoadingManifest = false,
                        primaryPack = ModelPackInfo(
                            id = "asr-en-in-v1",
                            name = "Vosk Small Indian English (0.4)",
                            language = "en-IN",
                            version = "0.4",
                            downloadUrl = "https://example.com",
                            sha256 = "abc",
                            sizeBytes = 37_573_330L,
                            license = "Apache-2.0",
                            noticeText = "Apache 2.0",
                        ),
                        packStatus = ModelPackStatus.Failed("Network unreachable"),
                        errorMessage = "Network unreachable",
                    ),
                    onStartDownload = { clickedDownload = true },
                    onCancelDownload = {},
                    onOpenLicenses = {},
                    onModelReady = {},
                )
            }
        }

        composeRule.onNodeWithText("Network unreachable").assertIsDisplayed()
        composeRule.onNodeWithTag("retry_download_button").performClick()
        assertTrue(clickedDownload)
    }

    @Test
    fun practiceScreenShowsPermissionCardWhenMicDenied() {
        composeRule.setContent {
            BolBuddyTheme {
                val engine = remember { TableSessionEngine(tableNumber = 3) }
                TablePracticeRouteScreen(
                    uiState = TablePracticeUiState(session = engine.currentState()),
                    hapticsEnabled = false,
                    showDebugTranscript = false,
                    onStartListening = {},
                    onStopListening = {},
                    onFinish = {},
                    onPracticeAgain = {},
                    onBackHome = {},
                    autoRequestPermission = false,
                    initialPermissionGrantedOverride = false,
                )
            }
        }

        composeRule.onNodeWithText("Microphone Access Needed").assertIsDisplayed()
        composeRule.onNodeWithTag("grant_mic_button").assertIsDisplayed()
    }

    @Test
    fun practiceFlowUpdatesRedCountAndRendersSessionSummaryOnFinish() {
        composeRule.setContent {
            BolBuddyTheme {
                val engine = remember { TableSessionEngine(tableNumber = 2) }
                var uiState by remember {
                    engine.onTranscript("2 2 ja 4", isFinal = true)
                    val afterError = engine.onTranscript("2 3 ja 7", isFinal = true)
                    mutableStateOf(
                        TablePracticeUiState(
                            session = afterError,
                            isListening = true,
                            liveTranscript = "2 3 ja 7",
                        ),
                    )
                }

                TablePracticeRouteScreen(
                    uiState = uiState,
                    hapticsEnabled = false,
                    showDebugTranscript = true,
                    onStartListening = {},
                    onStopListening = {},
                    onFinish = {
                        uiState = uiState.copy(session = engine.finish(), isListening = false)
                    },
                    onPracticeAgain = {},
                    onBackHome = {},
                    autoRequestPermission = false,
                    initialPermissionGrantedOverride = true,
                )
            }
        }

        composeRule.onNodeWithTag("red_count_badge").assertIsDisplayed()
        composeRule.onNodeWithText("Reds: 1").assertIsDisplayed()
        composeRule.onNodeWithText("2 × 4 = ?").assertIsDisplayed()
        composeRule.onNodeWithTag("debug_transcript_text").assertIsDisplayed()

        composeRule.onNodeWithTag("finish_button").performClick()

        composeRule.onNodeWithTag("summary_red_count").assertIsDisplayed()
        composeRule.onNodeWithText("Total Reds: 1").assertIsDisplayed()
        composeRule.onNodeWithText("2 × 3 = 6").assertIsDisplayed()
    }

    @Test
    fun licensesScreenRendersRequiredApacheAttributions() {
        composeRule.setContent {
            BolBuddyTheme {
                LicensesScreen(onBack = {})
            }
        }

        composeRule.onNodeWithText("Offline Privacy Promise").assertIsDisplayed()
        composeRule.onNodeWithText("Sherpa-ONNX (2.0.3)").assertIsDisplayed()
        composeRule.onNodeWithText("NVIDIA / Suno Parakeet TDT-CTC 110M (INT8 ONNX)").assertIsDisplayed()
        composeRule.onNodeWithText("Silero VAD").assertIsDisplayed()
        composeRule.onNodeWithTag("licenses_list").performScrollToNode(hasText("AI4Bharat IndicConformer Hindi (INT8 ONNX)"))
        composeRule.onNodeWithText("AI4Bharat IndicConformer Hindi (INT8 ONNX)").assertIsDisplayed()
        composeRule.onNodeWithTag("licenses_list").performScrollToNode(hasText("Google ML Kit Text Recognition v2 (Latin & Devanagari)"))
        composeRule.onNodeWithText("Google ML Kit Text Recognition v2 (Latin & Devanagari)").assertIsDisplayed()
        composeRule.onNodeWithTag("licenses_list").performScrollToNode(hasText("AndroidX CameraX"))
        composeRule.onNodeWithText("AndroidX CameraX").assertIsDisplayed()
        composeRule.onNodeWithTag("licenses_list").performScrollToNode(hasText("Mukta (font)"))
        composeRule.onAllNodesWithText("SIL Open Font License 1.1", substring = true).onFirst().assertIsDisplayed()
    }

    @Test
    fun settingsTabDisplaysNoisyRoomFilterParentLockAndHindiDownload() {
        var clickedHindiDownload = false
        var toggledNoisyRoom = false
        var toggledParentLock = false

        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(
                    uiState = HomeUiState(
                        selectedTab = HomeTab.SETTINGS,
                        profile = KidProfileEntity(id = 1L, name = "Aanya"),
                        voicePackState = VoicePackState(
                            isLoading = false,
                            hindiStatus = ModelPackStatus.NotInstalled,
                        ),
                    ),
                    onToggleNoisyRoomFilter = { toggledNoisyRoom = it },
                    onToggleParentLock = { toggledParentLock = it },
                    onDownloadHindiPack = { clickedHindiDownload = true },
                )
            }
        }

        composeRule.onNodeWithTag("parent_lock_switch").performClick()
        assertTrue(toggledParentLock)
        composeRule.onNodeWithTag("noisy_room_filter_switch").performClick()
        assertTrue(toggledNoisyRoom)
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("download_hindi_btn"))
        composeRule.onNodeWithTag("download_hindi_btn").performScrollTo().performClick()
        assertTrue(clickedHindiDownload)
    }

    @Test
    fun backupChangesOnlyAfterTheParentCheckEvenWithTheLockOff() {
        var backup: Boolean? = null
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(
                    uiState = HomeUiState(selectedTab = HomeTab.SETTINGS, profile = KidProfileEntity(id = 1L, name = "Aarav")),
                    onToggleCloudBackup = { backup = it },
                )
            }
        }
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("cloud_backup_switch"))
        composeRule.onNodeWithTag("cloud_backup_switch").performScrollTo().assertIsOff().performClick()
        composeRule.onNodeWithText("Solve to unlock: Backup to Google").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        assertNull(backup)

        composeRule.onNodeWithTag("cloud_backup_switch").performClick()
        val sum = composeRule.onNodeWithText("= ?", substring = true).fetchSemanticsNode()
            .config[SemanticsProperties.Text].joinToString("")
        val (a, b) = Regex("\\d+").findAll(sum).map { it.value.toInt() }.toList()
        composeRule.onNodeWithTag("parent_lock_opt_${a * b}").performClick()
        assertEquals(true, backup)
    }

    @Test
    fun poemPracticeSupportsBlurPeekAndFinishSummary() {
        composeRule.setContent {
            BolBuddyTheme {
                val poemText = "Twinkle twinkle little star\nHow I wonder what you are"
                val matcher = remember { PoemMatcher(poemTitle = "Twinkle Star", bodyText = poemText) }
                var uiState by remember {
                    matcher.onTranscript("Baa baa black sheep", isFinal = true)
                    mutableStateOf(
                        PoemPracticeUiState(
                            isLoadingPoem = false,
                            poem = PoemItemEntity(
                                id = 5L,
                                profileId = 1L,
                                title = "Twinkle Star",
                                bodyText = poemText,
                                languageTag = "en",
                                sourceType = "MANUAL",
                                updatedAtEpochMs = 1L,
                            ),
                            session = matcher.currentState(),
                            isListening = true,
                            activeModelDirPath = "/tmp/en",
                        ),
                    )
                }

                PoemPracticeRouteScreen(
                    uiState = uiState,
                    hapticsEnabled = false,
                    showDebugTranscript = false,
                    onStartListening = {},
                    onStopListening = {},
                    onToggleBlur = { uiState = uiState.copy(isBlurred = !uiState.isBlurred) },
                    onSetPeeking = { peek -> uiState = uiState.copy(isPeeking = peek) },
                    onDownloadHindiPack = {},
                    onCancelHindiDownload = {},
                    onFinish = { uiState = uiState.copy(session = matcher.finish(), isListening = false) },
                    onPracticeAgain = {},
                    onBackHome = {},
                    autoRequestPermission = false,
                    initialPermissionGrantedOverride = true,
                )
            }
        }

        composeRule.onNodeWithTag("poem_red_count_badge").assertIsDisplayed()
        composeRule.onNodeWithText("How I wonder what you are").assertIsDisplayed()

        // Turn Blur ON -> uncompleted lines become masked dots and Hold-to-Peek appears
        composeRule.onNodeWithTag("poem_blur_toggle").performClick()
        composeRule.onNodeWithTag("hold_to_peek_button").assertIsDisplayed()
        composeRule.onNodeWithText("How I wonder what you are").assertDoesNotExist()

        // Press and hold Peek -> line reveals; release -> line masks again
        composeRule.onNodeWithTag("hold_to_peek_button").performTouchInput { down(center) }
        composeRule.onNodeWithText("How I wonder what you are").assertIsDisplayed()
        composeRule.onNodeWithTag("hold_to_peek_button").performTouchInput { up() }
        composeRule.onNodeWithText("How I wonder what you are").assertDoesNotExist()

        // Finish -> summary card displays Reds count and missed line
        composeRule.onNodeWithTag("poem_finish_button").performClick()
        composeRule.onNodeWithTag("summary_red_count").assertIsDisplayed()
        composeRule.onNodeWithText("Total Reds: 1").assertIsDisplayed()
        composeRule.onNodeWithText("Twinkle twinkle little star").assertIsDisplayed()
    }

    @Test
    fun poemReviewScreenShowsValidationError() {
        composeRule.setContent {
            BolBuddyTheme {
                PoemReviewScreen(
                    uiState = PoemReviewUiState(
                        isLoading = false,
                        validationError = "Please enter at least one poem line.",
                    ),
                    onTitleChange = {},
                    onBodyChange = {},
                    onSelectLanguage = {},
                    onSelectTopic = {},
                    onCreateTopic = {},
                    onSave = {},
                    onSaveAndPractice = {},
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag("poem_validation_error").assertIsDisplayed()
    }

    @Test
    fun hindiPoemDownloadPromptShowsRetryButton() {
        var retriedHindi = false
        composeRule.setContent {
            BolBuddyTheme {
                PoemPracticeRouteScreen(
                    uiState = PoemPracticeUiState(
                        isLoadingPoem = false,
                        session = PoemMatcher("मछली", "मछली जल की रानी है").currentState(),
                        requiresHindiDownload = true,
                        hindiPackStatus = ModelPackStatus.Failed("Offline timeout"),
                        hindiPackError = "Offline timeout",
                    ),
                    hapticsEnabled = false,
                    showDebugTranscript = false,
                    onStartListening = {},
                    onStopListening = {},
                    onToggleBlur = {},
                    onSetPeeking = {},
                    onDownloadHindiPack = { retriedHindi = true },
                    onCancelHindiDownload = {},
                    onFinish = {},
                    onPracticeAgain = {},
                    onBackHome = {},
                    autoRequestPermission = false,
                    initialPermissionGrantedOverride = true,
                )
            }
        }
        composeRule.onNodeWithText("Offline timeout").assertIsDisplayed()
        composeRule.onNodeWithTag("poem_download_hindi_btn").performClick()
        assertTrue(retriedHindi)
    }

    @Test
    fun multiPageCropOcrScreenAllowsLineUnselectionAndPageSwitching() {
        val sampleBmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        var proceeded = false
        composeRule.setContent {
            BolBuddyTheme {
                var state by remember {
                    mutableStateOf(
                        PoemScanUiState(
                            activePageIndex = 0,
                            pages = listOf(
                                ScannedPageState(
                                    pageId = "p1",
                                    imageUriString = "file:///p1.jpg",
                                    sourceType = "CAMERA",
                                    hasScanned = true,
                                    lines = listOf(
                                        OcrLineCandidate("p1_0", "Page 14", NormalizedBoundingBox(0.1f, 0.05f, 0.4f, 0.1f), isSelected = true),
                                        OcrLineCandidate("p1_1", "Good books are friendly things to own.", NormalizedBoundingBox(0.1f, 0.2f, 0.9f, 0.3f), isSelected = true),
                                    ),
                                ),
                                ScannedPageState(
                                    pageId = "p2",
                                    imageUriString = "file:///p2.jpg",
                                    sourceType = "CAMERA",
                                    hasScanned = true,
                                    lines = listOf(
                                        OcrLineCandidate("p2_0", "They stand together row by row,", NormalizedBoundingBox(0.1f, 0.2f, 0.9f, 0.3f), isSelected = true),
                                    ),
                                ),
                            ),
                        ),
                    )
                }

                CropOcrScreen(
                    uiState = state,
                    previewState = ActivePagePreviewState(
                        pageId = state.activePage?.pageId,
                        image = LoadedPageImage(400, 600, sampleBmp),
                    ),
                    onSelectPage = { idx -> state = state.copy(activePageIndex = idx) },
                    onRemovePage = {},
                    onMoveActivePage = {},
                    onAddFromCamera = {},
                    onAddFromGallery = {},
                    onToggleCropMode = {
                        val active = state.activePage!!
                        state = state.copy(
                            pages = state.pages.map { if (it.pageId == active.pageId) it.copy(isCropMode = !it.isCropMode) else it },
                        )
                    },
                    onUpdateCropRect = {},
                    onRescanActivePage = {},
                    onRotateActivePage = {},
                    onTapImagePoint = { _, _ -> },
                    onToggleLine = { lineId ->
                        val active = state.activePage!!
                        state = state.copy(
                            pages = state.pages.map { page ->
                                if (page.pageId != active.pageId) page else page.copy(
                                    lines = page.lines.map { if (it.id == lineId) it.copy(isSelected = !it.isSelected) else it },
                                )
                            },
                        )
                    },
                    onSelectAllLines = { selected ->
                        val active = state.activePage!!
                        state = state.copy(
                            pages = state.pages.map { page ->
                                if (page.pageId != active.pageId) page else page.copy(
                                    lines = page.lines.map { it.copy(isSelected = selected) },
                                )
                            },
                        )
                    },
                    onProceedToReview = { proceeded = true },
                    onManualEntryFallback = {},
                    onBack = {},
                )
            }
        }

        // Initially 3 lines selected across 2 pages
        composeRule.onNodeWithText("Use 3 Lines → Review").assertIsDisplayed().assertIsEnabled()

        // Uncheck unwanted "Page 14" header on Page 1 -> drops to 2 selected lines
        composeRule.onNodeWithTag("ocr_line_row_0").performClick()
        composeRule.onNodeWithText("Use 2 Lines → Review").assertIsDisplayed()

        // Switch to Page 2 and confirm Page 2's line renders
        composeRule.onNodeWithTag("remove_page_btn_1", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("scan_page_tab_1").performClick()
        composeRule.onNodeWithTag("remove_page_btn_1", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("They stand together row by row,").assertIsDisplayed()

        // Toggle Crop mode and verify Scan Area appears, then cancel back
        composeRule.onNodeWithTag("toggle_crop_mode_btn").performClick()
        composeRule.onNodeWithTag("scan_crop_area_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("cancel_crop_mode_btn").performClick()

        // Clear Page 2 lines via None, switch back to Page 1 -> Page 1's 1 line still keeps button enabled
        composeRule.onNodeWithTag("unselect_all_lines_btn").performClick()
        composeRule.onNodeWithText("Use 1 Line → Review").assertIsDisplayed()

        // Unselect remaining line on Page 1 -> CTA disables
        composeRule.onNodeWithTag("scan_page_tab_0").performClick()
        composeRule.onNodeWithTag("unselect_all_lines_btn").performClick()
        composeRule.onNodeWithTag("proceed_to_review_btn").assertIsNotEnabled()

        // Re-select all on Page 1 -> proceed succeeds
        composeRule.onNodeWithTag("select_all_lines_btn").performClick()
        composeRule.onNodeWithTag("proceed_to_review_btn").performClick()
        assertTrue(proceeded)
    }

    @Test
    fun tablesSelectScreenSupportsCompactBandsStepperAndDodgingQuiz() {
        var selectedOrder = -1
        var startedDodge: Triple<Int, Int, Int>? = null
        composeRule.setContent {
            BolBuddyTheme {
                TablesSelectScreen(
                    backLabel = "Home",
                    masteredTables = setOf(2, 3, 7),
                    bestAccuracyPercent = 92,
                    onSelectOrderTable = { selectedOrder = it },
                    onStartDodgingQuiz = { min, max, count -> startedDodge = Triple(min, max, count) },
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("table_band_11-15").performClick()
        composeRule.onNodeWithTag("table_step_plus").performClick()
        composeRule.onNodeWithText("Table of 12").assertIsDisplayed()
        composeRule.onNodeWithTag("start_order_table_btn").performClick()
        assertEquals(12, selectedOrder)

        composeRule.onNodeWithTag("tables_mode_dodge").performClick()
        composeRule.onNodeWithTag("dodge_preset_2-10").performClick()
        composeRule.onNodeWithTag("start_dodge_quiz_btn").performClick()
        assertEquals(Triple(2, 10, 10), startedDodge)
    }

    @Test
    fun randomTableQuizScreenShowsPromptAccuracyAndHearMistakesOnFinish() {
        var retriedMissed = false
        var heardMistakes = false
        composeRule.setContent {
            BolBuddyTheme {
                val engine = remember {
                    RandomTableQuizEngine(
                        minTable = 7,
                        maxTable = 8,
                        questions = listOf(
                            RandomTableQuestion(0, 7, 6),
                            RandomTableQuestion(1, 8, 5),
                        ),
                    )
                }
                var uiState by remember {
                    engine.onTranscript("42", isFinal = true)
                    val wrong = engine.onTranscript("48", isFinal = true)
                    mutableStateOf(
                        RandomTableQuizUiState(
                            session = wrong,
                            turnPhase = OralQuizTurnPhase.LISTENING,
                            isListening = true,
                        ),
                    )
                }

                val summary = uiState.session.summary
                if (uiState.session.isFinished && summary != null) {
                    com.bolbuddy.ui.practice.RandomTableSummaryScreen(
                        summary = summary,
                        onRetryMissedOnly = { retriedMissed = true },
                        onPracticeAgain = {},
                        onBackHome = {},
                        onHearMistakesOverride = { heardMistakes = true },
                    )
                } else {
                    RandomTableQuizRouteScreen(
                        uiState = uiState,
                        hapticsEnabled = false,
                        showDebugTranscript = false,
                        onStartOrResume = {},
                        onPauseAudio = {},
                        onRepeatPrompt = {},
                        onDoneSpeaking = {},
                        onSkipQuestion = {},
                        onFinish = {
                            uiState = uiState.copy(session = engine.finish(), turnPhase = OralQuizTurnPhase.FINISHED)
                        },
                        onRetryMissedOnly = { retriedMissed = true },
                        onPracticeAgain = {},
                        onBackHome = {},
                        autoRequestPermission = false,
                        initialPermissionGrantedOverride = true,
                    )
                }
            }
        }

        composeRule.onNodeWithTag("quiz_accuracy_badge").assertIsDisplayed()
        composeRule.onNodeWithText("50%").assertIsDisplayed()
        composeRule.onNodeWithTag("quiz_finish_button").performClick()

        composeRule.onNodeWithTag("hear_mistakes_button").assertIsDisplayed().performClick()
        assertTrue(heardMistakes)
        composeRule.onNodeWithTag("retry_missed_button").assertIsDisplayed().performClick()
        assertTrue(retriedMissed)
    }

    @Test
    fun subjectsMathsTopCardAndReportsTrendsWorkCleanly() {
        var openedTablesFromMaths = false
        var selectedPeriod: ReportPeriod? = null
        val now = System.currentTimeMillis() // the report only shows sessions from the last 7 days
        val subjects = listOf(
            SubjectEntity(1L, 1L, "Maths", "en", "Class 3"),
            SubjectEntity(2L, 1L, "English", "en", "Class 3"),
        )
        composeRule.setContent {
            BolBuddyTheme {
                var currentTab by remember { mutableStateOf(HomeTab.BOOKS) }
                HomeScreen(
                    uiState = HomeUiState(
                        selectedTab = currentTab,
                        subjectsDrillLevel = SubjectsDrillLevel.SUBJECT_CHAPTERS,
                        selectedSubjectId = 1L,
                        profile = KidProfileEntity(id = 1L, name = "Aarav", activeClass = "Class 3", highestClass = "Class 3"),
                        allSubjects = subjects,
                        chapters = listOf(TopicEntity(5L, 2L, "Unit 1: Wake Up")),
                        recentSessions = listOf(
                            PracticeSessionEntity(1L, 1L, 5L, PracticeDataRepository.MODE_POEMS, "Wake Up", 1, 2, false, now - 86_400_000L, 2L, 70, 10, 7),
                            PracticeSessionEntity(2L, 1L, 5L, PracticeDataRepository.MODE_POEMS, "Wake Up", 0, 3, true, now, 2L, 90, 10, 9),
                        ),
                    ),
                    onSelectTab = { currentTab = it },
                    onOpenTables = { from -> openedTablesFromMaths = from == "Maths" },
                    onSelectReportPeriod = { selectedPeriod = it },
                )
            }
        }

        composeRule.onNodeWithTag("maths_tables_top_card").assertIsDisplayed().performClick()
        assertTrue(openedTablesFromMaths)

        composeRule.onNodeWithTag("nav_tab_reports").performClick()
        composeRule.onNodeWithTag("reports_summary_card").assertIsDisplayed()
        composeRule.onNodeWithTag("report_period_thirty_days").performClick()
        assertEquals(ReportPeriod.THIRTY_DAYS, selectedPeriod)
    }

    @Test
    fun studyQuizRouteScreenDisplaysWordAccuracyAndRetryMissedOnFinish() {
        var retried = false
        composeRule.setContent {
            BolBuddyTheme {
                val engine = remember {
                    StudyQuizEngine(
                        subjectName = "Science",
                        chapterTitle = "Plants",
                        items = listOf(
                            StudyQuizItem(1L, 0, StudyQuestionType.QA, "Why leaves green?", "Chlorophyll makes green", "en"),
                            StudyQuizItem(2L, 1, StudyQuestionType.WORD_MEANING, "Enormous", "very big", "en"),
                        ),
                    )
                }
                var uiState by remember {
                    val s = engine.onTranscript("wrong guess", isFinal = true)
                    mutableStateOf(
                        StudyQuizUiState(
                            isLoading = false,
                            quiz = s,
                            displayedItem = s.activeItem,
                            displayedWordStates = s.activeAnswerWords,
                            turnPhase = OralQuizTurnPhase.LISTENING,
                            isListening = true,
                        ),
                    )
                }
                StudyQuizRouteScreen(
                    uiState = uiState,
                    hapticsEnabled = false,
                    showDebugTranscript = false,
                    onStartOrResume = {},
                    onPauseAudio = {},
                    onRepeatPrompt = {},
                    onSubmitManualDone = {},
                    onSkipQuestion = {},
                    onToggleAnswerHint = {},
                    onDownloadHindiPack = {},
                    onCancelHindiDownload = {},
                    onFinish = {
                        uiState = uiState.copy(quiz = engine.finish(), turnPhase = OralQuizTurnPhase.FINISHED)
                    },
                    onRetryMissedOnly = { retried = true },
                    onPracticeAgain = {},
                    onBackHome = {},
                    autoRequestPermission = false,
                    initialPermissionGrantedOverride = true,
                )
            }
        }

        composeRule.onNodeWithTag("study_prompt_text").assertIsDisplayed()
        composeRule.onNodeWithTag("study_running_accuracy").assertIsDisplayed()
        composeRule.onNodeWithTag("study_finish_button").performClick()
        composeRule.onNodeWithTag("retry_missed_button").assertIsDisplayed().performClick()
        assertTrue(retried)
    }
}
