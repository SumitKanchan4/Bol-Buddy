package com.bolbuddy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.domain.TableSessionEngine
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeUiState
import com.bolbuddy.ui.licenses.LicensesScreen
import com.bolbuddy.ui.practice.TablePracticeRouteScreen
import com.bolbuddy.ui.practice.TablePracticeUiState
import com.bolbuddy.ui.setup.ModelSetupScreen
import com.bolbuddy.ui.setup.ModelSetupUiState
import com.bolbuddy.ui.theme.BolBuddyTheme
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
                )
            }
        }

        composeRule.onNodeWithText("Hi, Kiaan!").assertIsDisplayed()
        composeRule.onNodeWithTag("stars_value").assertIsDisplayed()
        composeRule.onNodeWithTag("streak_value").assertIsDisplayed()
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
    }
}
