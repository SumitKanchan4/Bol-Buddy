package com.bolbuddy.di

import android.app.Application
import android.content.Context
import com.bolbuddy.core.data.BolBuddyDatabase
import com.bolbuddy.core.data.BolBuddyPreferences
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.PageLook
import com.bolbuddy.core.models.GitHubModelRepository
import com.bolbuddy.core.models.ModelRepository
import com.bolbuddy.core.speech.AndroidOfflineTtsEngine
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.KokoroTtsEngine
import com.bolbuddy.core.speech.RecordedWordsEngine
import com.bolbuddy.core.speech.SherpaModelCache
import com.bolbuddy.core.speech.SherpaParakeetAsrEngine
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ocr.AndroidPdfReader
import com.bolbuddy.ocr.AndroidPhotoReader
import com.bolbuddy.ocr.MlKitOcrTextExtractor
import com.bolbuddy.ocr.PdfReader
import com.bolbuddy.ocr.PhotoReader
import com.bolbuddy.reminders.LessonReminders
import com.bolbuddy.topics.TopicLibrary
import com.bolbuddy.topics.observeOnline
import com.bolbuddy.downloads.BackgroundPackTransfers
import com.bolbuddy.voice.VoicePackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Manual dependency container keeping builds lean without annotation-processor overhead.
 */
interface AppContainer {
    val modelRepository: ModelRepository
    val dataRepository: PracticeDataRepository
    val preferences: BolBuddyPreferences
    val ttsEngine: TtsEngine

    /** The voice of the KG picture cards. */
    val wordVoice: TtsEngine
    val topicLibrary: TopicLibrary
    val photoReader: PhotoReader
    val pdfReader: PdfReader
    val voicePackManager: VoicePackManager
    val lessonReminders: LessonReminders
    suspend fun preloadAsrModel(modelDirPath: String)
    fun createAsrEngine(): AsrEngine
}

class DefaultAppContainer(context: Context) : AppContainer {
    private val appContext = context.applicationContext
    private val database: BolBuddyDatabase by lazy { BolBuddyDatabase.create(appContext) }
    private val sherpaModelCache = SherpaModelCache()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val modelRepository: ModelRepository by lazy {
        GitHubModelRepository(filesDir = appContext.filesDir)
    }

    override val dataRepository: PracticeDataRepository by lazy {
        PracticeDataRepository(database = database)
    }

    override val preferences: BolBuddyPreferences by lazy {
        BolBuddyPreferences(appContext)
    }

    override val lessonReminders: LessonReminders by lazy { LessonReminders(appContext, dataRepository, preferences) }

    override val ttsEngine: TtsEngine by lazy {
        KokoroTtsEngine(
            context = appContext,
            phoneVoice = AndroidOfflineTtsEngine(appContext),
            onTooSlow = voicePackManager::reportMithuTooSlow,
        ).also { engine ->
            appScope.launch {
                voicePackManager.state.map { it.mithuDirPath }.distinctUntilChanged().collect(engine::use)
            }
        }
    }

    override val wordVoice: TtsEngine by lazy { RecordedWordsEngine(appContext, otherVoice = ttsEngine) { topicLibrary.state.value.folder } }

    override val topicLibrary: TopicLibrary by lazy {
        TopicLibrary(
            filesDir = appContext.filesDir,
            repository = modelRepository,
            openStarter = { path -> appContext.assets.open("${TopicLibrary.STARTER_FOLDER}/$path") },
            hasLittleKid = dataRepository.observeProfiles().map { kids -> kids.any { ClassCatalog.lookOf(it.activeClass) == PageLook.LITTLE } },
            isOnline = appContext.observeOnline(),
            scope = appScope,
        )
    }

    override val photoReader: PhotoReader by lazy { AndroidPhotoReader(appContext, MlKitOcrTextExtractor()) }

    override val pdfReader: PdfReader by lazy { AndroidPdfReader(appContext) }

    override val voicePackManager: VoicePackManager by lazy {
        VoicePackManager(
            modelRepository = modelRepository,
            transfers = BackgroundPackTransfers(appContext),
            offerMithuVoice = KokoroTtsEngine.fitsOn(appContext),
        )
    }

    override suspend fun preloadAsrModel(modelDirPath: String) {
        runCatching { sherpaModelCache.preload(modelDirPath) }
    }

    override fun createAsrEngine(): AsrEngine = SherpaParakeetAsrEngine(modelCache = sherpaModelCache)
}

/**
 * Custom [Application] holding the singleton [AppContainer].
 */
class BolBuddyApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
    }
}
