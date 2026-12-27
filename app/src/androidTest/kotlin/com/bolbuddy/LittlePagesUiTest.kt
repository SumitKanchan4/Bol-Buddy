package com.bolbuddy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.LittleStore
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.domain.LittleKind
import com.bolbuddy.core.domain.LittleTopic
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.topics.TopicLibrary
import com.bolbuddy.topics.TopicState
import com.bolbuddy.ui.home.HomeScreen
import com.bolbuddy.ui.home.HomeTab
import com.bolbuddy.ui.home.HomeUiState
import com.bolbuddy.ui.little.LittlePracticeScreen
import com.bolbuddy.ui.little.LittlePracticeViewModel
import com.bolbuddy.ui.little.LittleTopicsScreen
import com.bolbuddy.ui.theme.BolBuddyTheme
import com.bolbuddy.voice.VoicePackState
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The picture pages for KG, with a stand-in for microphone and voice. */
@RunWith(AndroidJUnit4::class)
class LittlePagesUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val ear = FakeEar()
    private val voice = FakeVoice(TtsVoiceAvailability.READY)
    private val calls = mutableListOf<String>()
    private val packs = MutableStateFlow(VoicePackState(isLoading = false, englishStatus = ModelPackStatus.Ready(File("en"))))
    private var home by mutableStateOf(
        HomeUiState(profile = KidProfileEntity(id = 1, name = "Meera", activeClass = "KG"), littleStars = 2),
    )

    private val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
    private val starter = assets.open("${TopicLibrary.STARTER_FOLDER}/${TopicLibrary.TOPIC_LIST}").bufferedReader().use { LittleTopic.parse(it.readText()) }

    private suspend fun readPicture(name: String): ByteArray? =
        runCatching { assets.open("${TopicLibrary.STARTER_FOLDER}/pictures/$name.webp").use { it.readBytes() } }.getOrNull()

    private fun tag(name: String) = composeRule.onNodeWithTag(name)

    @Composable
    private fun Home() = BolBuddyTheme {
        HomeScreen(
            uiState = home,
            onSelectTab = { home = home.copy(selectedTab = it) },
            onStartLittle = { calls += "start $it" },
            onSelectPoem = { calls += "poem ${it.id}" },
            ttsEngine = voice,
        )
    }

    @Composable
    private fun Practice(vm: LittlePracticeViewModel, isMicAllowed: Boolean = true) = BolBuddyTheme {
        val state by vm.uiState.collectAsState()
        val pack by packs.collectAsState()
        LittlePracticeScreen(
            uiState = state,
            packState = pack,
            readPicture = ::readPicture,
            onHome = { calls += "home" },
            onSayCard = vm::sayCard,
            onMicTap = vm::onMicTapped,
            onMicAllowed = vm::setMicAllowed,
            onChangeLanguage = vm::changeLanguage,
            onNext = vm::next,
            onNextRound = vm::nextRound,
            onDownloadHindi = { calls += "download" },
            onCancelDownload = {},
            onPause = vm::pauseAudio,
            onResume = vm::resume,
            autoRequestPermission = false,
            initialPermissionGrantedOverride = isMicAllowed,
        )
    }

    private fun viewModel(kind: LittleKind, language: String = "en", finished: Int = 0) =
        LittlePracticeViewModel(
            kind, 1L, language, ear, voice,
            object : LittleStore {
                override suspend fun countLittleRounds(profileId: Long, kind: LittleKind, languageTag: String, topicId: String?) = finished
                override suspend fun saveLittleRound(profileId: Long, kind: LittleKind, languageTag: String, heardCount: Int, topicId: String?) = 1L
            },
            packs,
            topic = starter.first(),
        )

    private fun poem(id: Long, title: String) =
        PoemItemEntity(id = id, profileId = 1, title = title, bodyText = "Rain on the green grass", languageTag = "en", sourceType = "MANUAL", updatedAtEpochMs = 1)

    @Test
    fun homeHasFourPicturesTheStarsOfTodayAndAWayForGrownUps() {
        composeRule.setContent { Home() }
        tag("little_hello").assertTextEquals("नमस्ते Meera! What shall we say?")
        tag("nav_tab_books").assertDoesNotExist()
        // Without scrolling, also on a small phone.
        listOf("words", "poems", "letters", "numbers").forEach { tag("little_$it").assertIsDisplayed() }
        listOf("words", "letters", "numbers").forEach { tag("little_$it").performScrollTo().performClick() }
        assertEquals(listOf("start WORDS", "start LETTERS", "start NUMBERS"), calls)
        tag("little_stars").performScrollTo().assertContentDescriptionEquals("2 of 5 stars today")

        tag("little_open_books").performScrollTo().performClick()
        assertEquals(HomeTab.BOOKS, home.selectedTab)
        tag("nav_tab_home").performClick()
        tag("little_hello").assertIsDisplayed()
    }

    @Test
    fun thePoemPictureOpensTheOnlyPoemAsksBetweenSeveralAndExplainsWhenThereIsNone() {
        composeRule.setContent { Home() }
        tag("little_poems").performScrollTo().performClick()
        tag("little_poem_title").assertTextEquals("No poem is saved yet. Ask a grown-up to add one in Books.")
        composeRule.runOnIdle { assertEquals("a child cannot read it", 1, voice.spoken.size) }

        home = home.copy(poems = listOf(poem(7, "Rain"), poem(8, "Two Little Birds")))
        tag("little_poem_title").assertTextEquals("Which poem?")
        tag("little_poem_8").performClick()
        home = home.copy(poems = listOf(poem(7, "Rain")))
        tag("little_poems").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(listOf("poem 8", "poem 7"), calls) }
    }

    @Test
    fun topicsShowTheirStarsAndSayWhenMoreCome() {
        var topicState by mutableStateOf(TopicState(starter))
        composeRule.setContent {
            BolBuddyTheme {
                LittleTopicsScreen(topicState, "hi", mapOf("fruits" to 2, "animals" to 99), ::readPicture, voice, { calls += "home" }, { calls += it.id })
            }
        }
        starter.forEach { topic -> composeRule.onNodeWithTag("little_topics").performScrollToNode(hasTestTag("little_topic_${topic.id}")) }
        tag("little_topic_fruits").assert(hasContentDescription("2 of 5 stars")).assert(hasTextInside("फल")).performClick()
        tag("little_topic_animals").assert(hasContentDescription("5 of 5 stars"))
        composeRule.onNodeWithTag("little_topics").performScrollToNode(hasTestTag("little_topics_note"))
        tag("little_topics_note").assertTextEquals("More pictures come as soon as this phone is on the internet.")
        topicState = topicState.copy(isDownloading = true)
        tag("little_topics_note").assertTextEquals("More pictures are on their way.")
        topicState = topicState.copy(folder = File("here"), isDownloading = false)
        tag("little_topics_note").assertDoesNotExist()
        tag("little_home").performClick()
        assertEquals(listOf("fruits", "home"), calls)
    }

    @Test
    fun threePicturesAreHeardSaidAndRewarded() {
        val vm = viewModel(LittleKind.WORDS)
        composeRule.setContent { Practice(vm) }
        tag("little_tip").assert(hasTextInside("Listen!"))
        tag("little_language").assertIsDisplayed()
        for (word in listOf("mango", "apple", "banana")) {
            tag("mic_button").performClick()
            tag("little_tip").assert(hasTextInside("Say it!"))
            ear.hear(word)
            composeRule.waitForIdle()
            tag("little_tip").assert(hasTextInside("Well done!"))
            tag("little_next").performClick()
        }
        tag("little_round_stars").assertContentDescriptionEquals("3 of 3 stars")
        tag("little_round_done").assertIsDisplayed()
        tag("little_more").performScrollTo().performClick()
        tag("little_word").assert(hasTextInside("Orange"))
        tag("little_home").performClick()
        assertEquals(listOf("home"), calls)
    }

    @Test
    fun hindiKeepsThePictureAndOffersTheDownload() {
        val vm = viewModel(LittleKind.WORDS)
        composeRule.setContent { Practice(vm) }
        tag("little_language").assert(hasContentDescription("Change the language to: हिंदी")).performClick()
        tag("little_word").assert(hasTextInside("आम"))
        composeRule.onNodeWithText("Mithu has to learn to hear Hindi").performScrollTo().assertIsDisplayed()
        tag("mic_button").assertDoesNotExist()
        tag("little_next").performClick()
        tag("little_word").assert(hasTextInside("सेब"))
        packs.value = packs.value.copy(hindiStatus = ModelPackStatus.Ready(File("hi")))
        tag("mic_button").assertIsDisplayed()
    }

    @Test
    fun lettersWithoutAPictureAndNumbersToCountAreShown() {
        var vm by mutableStateOf(viewModel(LittleKind.LETTERS, "hi"))
        packs.value = packs.value.copy(hindiStatus = ModelPackStatus.Ready(File("hi")))
        composeRule.setContent { Practice(vm) }
        tag("little_word").assert(hasTextInside("अनार"))
        vm = viewModel(LittleKind.LETTERS, finished = 1)
        tag("little_word").assert(hasTextInside("D"))
        tag("little_second_word").assert(hasTextInside("Dog"))
        vm = viewModel(LittleKind.NUMBERS, finished = 5)
        tag("little_word").assert(hasTextInside("16"))
    }

    @Test
    fun aRefusedMicrophoneIsExplainedAndThePicturesGoOn() {
        val vm = viewModel(LittleKind.WORDS)
        composeRule.setContent { Practice(vm, isMicAllowed = false) }
        tag("grant_mic_button").performScrollTo().assertIsDisplayed()
        tag("little_next").performClick()
        tag("little_word").assert(hasTextInside("Apple"))
    }

    @Test
    fun veryLargeTextKeepsEveryPictureAndTheMicrophoneReachable() {
        val vm = viewModel(LittleKind.WORDS, finished = 3)
        var isPractice by mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                if (isPractice) Practice(vm) else Home()
            }
        }
        listOf("words", "poems", "letters", "numbers", "stars", "open_reports").forEach { tag("little_$it").performScrollTo().assertIsDisplayed() }
        isPractice = true
        tag("mic_button").assertIsDisplayed()
        tag("little_word").performScrollTo().assertIsDisplayed()
        tag("little_language").performScrollTo().assertIsDisplayed()
    }

    /** The word is drawn inside a box that finds its size, so its text is one level deeper than the tag. */
    private fun hasTextInside(text: String) = hasText(text) or hasAnyDescendant(hasText(text))
}
