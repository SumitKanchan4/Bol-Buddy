package com.bolbuddy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.ui.licenses.LicensesScreen
import com.bolbuddy.ui.setup.ModelSetupScreen
import com.bolbuddy.ui.setup.ModelSetupUiState
import com.bolbuddy.ui.theme.BolBuddyTheme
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
    fun licensesScreenRendersRequiredApacheAttributions() {
        composeRule.setContent {
            BolBuddyTheme {
                LicensesScreen(onBack = {})
            }
        }

        composeRule.onNodeWithText("Offline Privacy Promise").assertIsDisplayed()
        composeRule.onNodeWithText("Sherpa-ONNX (2.0.3)").assertIsDisplayed()
        for (name in listOf("NVIDIA / Suno Parakeet TDT-CTC 110M (INT8 ONNX)", "Silero VAD")) {
            composeRule.onNodeWithTag("licenses_list").performScrollToNode(hasText(name))
            composeRule.onNodeWithText(name).assertIsDisplayed()
        }
        composeRule.onNodeWithTag("licenses_list").performScrollToNode(hasText("AI4Bharat IndicConformer Hindi (INT8 ONNX)"))
        composeRule.onNodeWithText("AI4Bharat IndicConformer Hindi (INT8 ONNX)").assertIsDisplayed()
        composeRule.onNodeWithTag("licenses_list").performScrollToNode(hasText("Google ML Kit Text Recognition v2 (Latin & Devanagari)"))
        composeRule.onNodeWithText("Google ML Kit Text Recognition v2 (Latin & Devanagari)").assertIsDisplayed()
        composeRule.onNodeWithTag("licenses_list").performScrollToNode(hasText("AndroidX CameraX"))
        composeRule.onNodeWithText("AndroidX CameraX").assertIsDisplayed()
        composeRule.onNodeWithTag("licenses_list").performScrollToNode(hasText("Mukta (font)"))
        composeRule.onAllNodesWithText("SIL Open Font License 1.1", substring = true).onFirst().assertIsDisplayed()
    }
}
