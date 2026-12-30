package com.bolbuddy

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolbuddy.backup.CloudBackupSupport
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.StudyPlan
import com.bolbuddy.core.data.UserPreferences
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.components.LocalReadPagesAloud
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeUiState
import com.bolbuddy.ui.kids.KidsScreen
import com.bolbuddy.ui.kids.ParentsScreen
import com.bolbuddy.ui.theme.BolBuddyTheme
import com.bolbuddy.voice.VoicePackState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** "Who is studying?" and "For parents": choosing, adding, changing and removing a child, and the parent's choices. */
@RunWith(AndroidJUnit4::class)
class KidsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val aarav = KidProfileEntity(id = 1, name = "Aarav", isDefault = true, activeClass = "Class 4")
    private val meera = KidProfileEntity(id = 2, name = "Meera", activeClass = "KG")
    private val riya = KidProfileEntity(id = 3, name = "Riya", activeClass = "Class 10")
    private val calls = mutableListOf<String>()

    private fun solveTheSum() {
        val sum = composeRule.onNodeWithTag("parent_sum").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("")
        val (a, b) = Regex("\\d+").findAll(sum).map { it.value.toInt() }.toList()
        composeRule.onNodeWithTag("parent_lock_opt_${a * b}").performClick()
    }

    @Test
    fun everyChildOpensTheirOwnBookAndANewOneCanBeAdded() {
        val voice = FakeVoice(TtsVoiceAvailability.READY)
        composeRule.setContent {
            BolBuddyTheme {
                KidsScreen(
                    kids = listOf(aarav, meera, riya),
                    studyingKidId = 1,
                    isLocked = false,
                    onStudy = { calls += "study $it" },
                    onAddKid = { name, label -> calls += "add $name $label" },
                    onOpenParents = { calls += "parents" },
                    onBack = {},
                    ttsEngine = voice,
                )
            }
        }
        composeRule.onNodeWithTag("kid_1").assertIsSelected()
        composeRule.onNodeWithTag("kid_2").assertIsNotSelected()
        composeRule.onNodeWithTag("read_aloud_button").performClick()
        composeRule.runOnIdle { assertEquals("Tap your own book. These are the books of Aarav, Meera, and Riya.", voice.spoken.single()) }
        composeRule.onNodeWithTag("kid_2").performClick()

        composeRule.onNodeWithTag("add_kid").performScrollTo().performClick()
        composeRule.onNodeWithTag("kid_save").performScrollTo().performClick() // Mithu says what is missing
        composeRule.runOnIdle { assertEquals("Write the name and tap the class first." to listOf("study 2"), voice.spoken.last() to calls) }
        composeRule.onNodeWithTag("kid_name").performTextInput("Kabir")
        composeRule.onNodeWithTag("kid_class_Class 3").performScrollTo().performClick()
        composeRule.onNodeWithTag("kid_save").performScrollTo().performClick()
        composeRule.onAllNodesWithTag("kid_save").assertCountEquals(0)

        composeRule.onNodeWithTag("open_parents").performClick() // always asks, even with the lock off
        assertEquals(listOf("study 2", "add Kabir Class 3"), calls)
        solveTheSum()
        assertEquals("parents", calls.last())
    }

    @Test
    fun aWrongAnswerBringsANewSumAndTheLockAlsoGuardsAdding() {
        composeRule.setContent {
            BolBuddyTheme { KidsScreen(listOf(aarav), 1, isLocked = true, {}, { _, _ -> }, { calls += "parents" }, {}) }
        }
        composeRule.onNodeWithTag("add_kid").performClick()
        composeRule.onAllNodesWithTag("kid_save").assertCountEquals(0)
        val first = composeRule.onNodeWithTag("parent_sum").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("")
        val (a, b) = Regex("\\d+").findAll(first).map { it.value.toInt() }.toList()
        val wrong = (12..90).first { it != a * b && composeRule.onAllNodesWithTag("parent_lock_opt_$it").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("parent_lock_opt_$wrong").performClick()
        composeRule.onNodeWithText("Not right. Here is a new one.").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onAllNodesWithTag("kid_save").assertCountEquals(0)

        composeRule.onNodeWithTag("add_kid").performClick()
        solveTheSum()
        composeRule.onNodeWithTag("kid_save").performScrollTo().assertIsDisplayed()
        assertTrue(calls.isEmpty())
    }

    private var preferences by mutableStateOf(UserPreferences())
    private var packs by mutableStateOf(VoicePackState())
    private var kids by mutableStateOf(listOf(aarav, meera))
    private var backupSupport by mutableStateOf(CloudBackupSupport.READY)

    @Composable
    private fun Parents(voice: FakeVoice? = null) = ParentsScreen(
        kids = kids,
        preferences = preferences,
        packs = packs,
        onSelectLanguage = { calls += it },
        onChangePreferences = { change -> preferences = change(preferences) },
        onUpdateKid = { id, name, label -> calls += "update $id $name $label" },
        onRemoveKid = { id -> kids = kids.filter { it.id != id } },
        onDownloadHindi = { calls += "get hindi" },
        onCancelHindi = { calls += "stop hindi" },
        onDownloadVoice = { calls += "get voice" },
        onCancelVoice = { calls += "stop voice" },
        onOpenLicenses = { calls += "licences" },
        onBack = {},
        ttsEngine = voice,
        backupSupport = backupSupport,
    )

    @Test
    fun backupNeedsAScreenLockAndIsNotOfferedOnOldPhones() {
        val opened = mutableListOf<String?>()
        backupSupport = CloudBackupSupport.NEEDS_SCREEN_LOCK
        composeRule.setContent {
            val context = LocalContext.current
            val phone = object : ContextWrapper(context) {
                override fun startActivity(intent: Intent) {
                    opened += intent.action
                }
            }
            CompositionLocalProvider(LocalContext provides phone) { BolBuddyTheme { Parents() } }
        }
        val switch = composeRule.onNodeWithTag("cloud_backup_switch")
        switch.performScrollTo().assertTextContains("Set a screen lock", substring = true).performClick().assertIsOff()
        assertEquals(listOf<String?>(DevicePolicyManager.ACTION_SET_NEW_PASSWORD), opened)
        backupSupport = CloudBackupSupport.READY // the parent comes back with a lock
        switch.assertIsOn().assertTextContains("encrypted copy", substring = true)
        backupSupport = CloudBackupSupport.UNAVAILABLE
        switch.assertIsOff().assertIsNotEnabled().assertTextContains("Android 9", substring = true)
        assertEquals(1, opened.size)
    }

    @Test
    fun remindersAreSwitchedOnAndOffWhenThePhoneAllowsThem() {
        val tools = InstrumentationRegistry.getInstrumentation()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            tools.uiAutomation.grantRuntimePermission(tools.targetContext.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        composeRule.setContent { BolBuddyTheme { Parents() } }
        composeRule.onNodeWithTag("reminders_switch").performScrollTo().assertIsOff().performClick().assertIsOn()
        assertEquals(true, preferences.remindersEnabled)
        composeRule.onNodeWithTag("reminders_switch").performClick().assertIsOff()
        assertEquals(false, preferences.remindersEnabled)
    }

    @Test
    fun parentsChangeTheLanguageAndEverySwitchOnItsOwn() {
        composeRule.setContent { BolBuddyTheme { Parents() } }
        composeRule.onNodeWithTag("language_en").assertIsSelected()
        composeRule.onNodeWithTag("language_hi").assertIsNotSelected().performClick()
        composeRule.onNodeWithTag("open_licenses_button").performScrollTo().performClick()
        assertEquals(listOf("hi", "licences"), calls)

        val switches = listOf("read_pages", "parent_lock", "wait_on_mistake", "noisy_room", "heard_words", "cloud_backup")
        for (name in switches) composeRule.onNodeWithTag("${name}_switch").performScrollTo().assertIsOff().performClick().assertIsOn()
        composeRule.onNodeWithTag("vibration_switch").performScrollTo().assertIsOn().performClick().assertIsOff()
        composeRule.onNodeWithText("Your Google account keeps an encrypted copy", substring = true).assertExists()
        assertEquals(
            UserPreferences(
                waitOnMistakeDefault = true,
                hapticsEnabled = false,
                debugTranscriptEnabled = true,
                noisyRoomFilterEnabled = true,
                parentLockEnabled = true,
                cloudBackupEnabled = true,
                readPagesAloud = true,
            ),
            preferences,
        )
    }

    @Test
    fun aChildGetsANewClassAndIsRemovedOnlyAfterAsking() {
        composeRule.setContent { BolBuddyTheme { Parents() } }
        composeRule.onNodeWithTag("change_kid_1").performClick()
        composeRule.onNodeWithTag("kid_name").performTextReplacement("Aarav S")
        composeRule.onNodeWithTag("kid_class_Class 5").performScrollTo().performClick()
        composeRule.onNodeWithText("The Class 4 books are kept.", substring = true).assertExists()
        composeRule.onNodeWithTag("kid_save").performScrollTo().performClick()
        assertEquals(listOf("update 1 Aarav S Class 5"), calls)

        composeRule.onNodeWithTag("change_kid_2").performScrollTo().performClick()
        composeRule.onNodeWithTag("remove_kid").performScrollTo().performClick()
        composeRule.onNodeWithText("Keep it").performClick()
        assertEquals(2, kids.size)
        composeRule.onNodeWithTag("remove_kid").performScrollTo().performClick()
        composeRule.onNodeWithText("cannot be brought back", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_delete").performClick()
        assertEquals(listOf(aarav), kids)
        composeRule.onNodeWithTag("change_kid_1").performScrollTo().performClick()
        composeRule.onAllNodesWithTag("remove_kid").assertCountEquals(0) // the only child stays
    }

    @Test
    fun hindiListeningAndMithusVoiceAreOfferedDownloadedAndShownAsReady() {
        composeRule.setContent { BolBuddyTheme { Parents() } }
        composeRule.onNodeWithTag("mithu_voice_card").assertDoesNotExist() // a phone that cannot hold the voice
        val pack = ModelPackInfo("tts-mithu", "Mithu", "mul", "1", "url", "sha", 329_000_000L, "Apache-2.0", "")
        packs = VoicePackState(mithuPack = pack, englishStatus = ModelPackStatus.Ready(File("en")))
        composeRule.onNodeWithText("English is ready").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("download_hindi").performScrollTo().performClick()
        composeRule.onNodeWithText("329 MB", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("download_mithu_voice").performScrollTo().performClick()

        packs = packs.copy(hindiError = "no internet", mithuStatus = ModelPackStatus.Downloading(50_000_000, 329_000_000))
        composeRule.onNodeWithText("did not finish", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("download_hindi").assertExists() // can be tried again
        composeRule.onNodeWithText("50 of 329 MB", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("cancel_mithu_voice").performScrollTo().performClick()
        assertEquals(listOf("get hindi", "get voice", "stop voice"), calls)

        packs = packs.copy(hindiStatus = ModelPackStatus.Ready(File("hi")), hindiError = null, mithuStatus = ModelPackStatus.Ready(File("voice")))
        composeRule.onNodeWithText("Hindi is ready").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("works without internet", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("download_mithu_voice").assertDoesNotExist()
        packs = packs.copy(mithuTooSlow = true)
        composeRule.onNodeWithText("too slow", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun withReadingOnEveryPageIsReadOnceWhenItOpens() {
        val voice = FakeVoice(TtsVoiceAvailability.READY)
        var state by mutableStateOf(HomeUiState(selectedTab = HomeTab.BOOKS, profile = aarav))
        composeRule.setContent {
            CompositionLocalProvider(LocalReadPagesAloud provides true) { BolBuddyTheme { HomeScreen(state, ttsEngine = voice) } }
        }
        composeRule.runOnIdle { assertTrue("${voice.spoken}", voice.spoken.single().startsWith("These are your Class 4 books")) }
        state = state.copy(selectedTab = HomeTab.PLAN) // still loading, so there is nothing to read yet
        composeRule.runOnIdle { assertEquals(1, voice.spoken.size) }
        state = state.copy(plan = StudyPlan())
        composeRule.runOnIdle { assertTrue("${voice.spoken}", voice.spoken.size == 2 && voice.spoken.last().contains("Nothing is planned")) }
        composeRule.onNodeWithTag("read_aloud_button").performClick()
        composeRule.runOnIdle { assertTrue(voice.wasCancelled) }
    }

    @Test
    fun inHindiOnASmallPhoneWithVeryLargeTextEverythingCanBeReached() {
        var isParents by mutableStateOf(false)
        composeRule.setContent {
            InHindi {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                    Box(Modifier.requiredSize(320.dp, 560.dp)) {
                        if (isParents) Parents() else KidsScreen(kids, 1, false, {}, { _, _ -> }, { isParents = true }, {})
                    }
                }
            }
        }
        composeRule.onNodeWithTag("kid_2").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("open_parents").assertIsDisplayed().performClick()
        solveTheSum()
        composeRule.onNodeWithTag("cloud_backup_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("open_licenses_button").performScrollTo().assertIsDisplayed()
    }
}
