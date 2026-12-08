package com.bolbuddy.di

import android.app.Application
import android.content.Context
import com.bolbuddy.core.data.BolBuddyDatabase
import com.bolbuddy.core.data.BolBuddyPreferences
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.models.GitHubModelRepository
import com.bolbuddy.core.models.ModelRepository
import com.bolbuddy.core.speech.AndroidOfflineTtsEngine
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.SherpaModelCache
import com.bolbuddy.core.speech.SherpaParakeetAsrEngine
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ocr.MlKitOcrTextExtractor
import com.bolbuddy.ocr.OcrTextExtractor
import com.bolbuddy.ui.ocr.AndroidPageImageProcessor
import com.bolbuddy.ui.ocr.PageImageProcessor
import com.bolbuddy.voice.VoicePackManager

/**
 * Manual dependency container keeping builds lean without annotation-processor overhead.
 */
interface AppContainer {
    val modelRepository: ModelRepository
    val dataRepository: PracticeDataRepository
    val preferences: BolBuddyPreferences
    val ttsEngine: TtsEngine
    val ocrExtractor: OcrTextExtractor
    val pageImageProcessor: PageImageProcessor
    val voicePackManager: VoicePackManager
    suspend fun preloadAsrModel(modelDirPath: String)
    fun createAsrEngine(): AsrEngine
}

class DefaultAppContainer(context: Context) : AppContainer {
    private val appContext = context.applicationContext
    private val database: BolBuddyDatabase by lazy { BolBuddyDatabase.create(appContext) }
    private val sherpaModelCache = SherpaModelCache()

    override val modelRepository: ModelRepository by lazy {
        GitHubModelRepository(filesDir = appContext.filesDir)
    }

    override val dataRepository: PracticeDataRepository by lazy {
        PracticeDataRepository(database = database)
    }

    override val preferences: BolBuddyPreferences by lazy {
        BolBuddyPreferences(appContext)
    }

    override val ttsEngine: TtsEngine by lazy { AndroidOfflineTtsEngine(appContext) }

    override val ocrExtractor: OcrTextExtractor by lazy { MlKitOcrTextExtractor() }

    override val pageImageProcessor: PageImageProcessor by lazy {
        AndroidPageImageProcessor(context = appContext, ocrExtractor = ocrExtractor)
    }

    override val voicePackManager: VoicePackManager by lazy {
        VoicePackManager(modelRepository = modelRepository)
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
