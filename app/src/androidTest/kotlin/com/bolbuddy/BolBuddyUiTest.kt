package com.bolbuddy

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.domain.PoemMatcher
import com.bolbuddy.core.domain.RandomTableQuestion
import com.bolbuddy.core.domain.RandomTableQuizEngine
import com.bolbuddy.core.domain.TableSessionEngine
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.ocr.NormalizedBoundingBox
import com.bolbuddy.ocr.OcrLineCandidate
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeUiState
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
import com.bolbuddy.ui.theme.BolBuddyTheme
import com.bolbuddy.voice.VoicePackState
import org.junit.Assert.assertEquals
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
    fun homeScreenDisplaysProfileRewardsAndTables() {
        var selectedTable = -1
        var toggledNoisyRoom = false
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(
                    uiState = HomeUiState(
                        profile = KidProfileEntity(id = 1, name = "Kiaan", streakCount = 4, totalStars = 12),
                    ),
                    onSelectTable = { selectedTable = it },
                    onRenameProfile = {},
                    onToggleWaitOnMistake = {},
                    onToggleHaptics = {},
                    onToggleDebugTranscript = {},
                    onOpenLicenses = {},
                    onToggleNoisyRoomFilter = { toggledNoisyRoom = it },
                )
            }
        }

        composeRule.onNodeWithText("Hi, Kiaan!").assertIsDisplayed()
        composeRule.onNodeWithTag("stars_value").assertIsDisplayed()
        composeRule.onNodeWithTag("streak_value").assertIsDisplayed()
        composeRule.onNodeWithTag("noisy_room_filter_switch").performClick()
        assertTrue(toggledNoisyRoom)
        composeRule.onNodeWithTag("table_btn_2").performClick()
        assertEquals(2, selectedTable)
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
    }

    @Test
    fun homeScreenPoemsTabShowsSavedPoemsAndHindiDownload() {
        var practicedPoemId = -1L
        var clickedHindiDownload = false
        val samplePoems = listOf(
            PoemItemEntity(
                id = 11L,
                profileId = 1L,
                topicId = 1L,
                title = "Twinkle Star",
                bodyText = "Twinkle twinkle little star\nHow I wonder what you are",
                languageTag = "en",
                sourceType = "MANUAL",
                updatedAtEpochMs = 100L,
            ),
            PoemItemEntity(
                id = 12L,
                profileId = 1L,
                topicId = 2L,
                title = "मछली जल की रानी",
                bodyText = "मछली जल की रानी है\nजीवन उसका पानी है",
                languageTag = "hi",
                sourceType = "CAMERA",
                updatedAtEpochMs = 200L,
            ),
        )

        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(
                    uiState = HomeUiState(
                        selectedTab = HomeTab.POEMS,
                        profile = KidProfileEntity(id = 1L, name = "Aanya"),
                        poems = samplePoems,
                        topicTitlesById = mapOf(1L to "Rhymes", 2L to "Poems"),
                        voicePackState = VoicePackState(
                            isLoading = false,
                            hindiStatus = ModelPackStatus.NotInstalled,
                        ),
                    ),
                    onSelectTable = {},
                    onRenameProfile = {},
                    onToggleWaitOnMistake = {},
                    onToggleHaptics = {},
                    onToggleDebugTranscript = {},
                    onOpenLicenses = {},
                    onSelectPoem = { practicedPoemId = it.id },
                    onDownloadHindiPack = { clickedHindiDownload = true },
                )
            }
        }

        composeRule.onNodeWithTag("add_poem_camera_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("add_poem_gallery_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("add_poem_manual_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("download_hindi_btn").performClick()
        assertTrue(clickedHindiDownload)

        composeRule.onNodeWithText("Twinkle Star").assertIsDisplayed()
        composeRule.onNodeWithText("मछली जल की रानी").assertIsDisplayed()
        composeRule.onNodeWithTag("practice_poem_12").performScrollTo().performClick()
        assertEquals(12L, practicedPoemId)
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
        composeRule.onNodeWithTag("scan_page_tab_1").performClick()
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
    fun homeRandomQuizCardAndQuizSummaryRenderRetryMissedOnly() {
        var startedArgs: Triple<Int, Int, Int>? = null
        composeRule.setContent {
            BolBuddyTheme {
                HomeScreen(
                    uiState = HomeUiState(profile = KidProfileEntity(id = 1L, name = "Kiaan")),
                    onSelectTable = {},
                    onRenameProfile = {},
                    onToggleWaitOnMistake = {},
                    onToggleHaptics = {},
                    onToggleDebugTranscript = {},
                    onOpenLicenses = {},
                    onStartRandomTableQuiz = { min, max, count -> startedArgs = Triple(min, max, count) },
                )
            }
        }
        composeRule.onNodeWithTag("quiz_range_up_to_12").performScrollTo().performClick()
        composeRule.onNodeWithTag("quiz_count_15").performClick()
        composeRule.onNodeWithTag("start_random_quiz_btn").performClick()
        assertEquals(Triple(2, 12, 15), startedArgs)
    }

    @Test
    fun randomTableQuizScreenShowsPromptAccuracyAndRetryMissedOnFinish() {
        var retriedMissed = false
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

        composeRule.onNodeWithTag("quiz_accuracy_badge").assertIsDisplayed()
        composeRule.onNodeWithText("50%").assertIsDisplayed()
        composeRule.onNodeWithTag("quiz_finish_button").performClick()

        composeRule.onNodeWithTag("retry_missed_button").assertIsDisplayed().performClick()
        assertTrue(retriedMissed)
    }
}
