package com.bolbuddy.di

import android.app.Application
import android.content.Context
import com.bolbuddy.core.data.BolBuddyDatabase
import com.bolbuddy.core.data.BolBuddyPreferences
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.models.GitHubModelRepository
import com.bolbuddy.core.models.ModelRepository
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.NoOpTtsEngine
import com.bolbuddy.core.speech.SherpaModelCache
import com.bolbuddy.core.speech.SherpaParakeetAsrEngine
import com.bolbuddy.core.speech.TtsEngine

/**
 * Manual dependency container keeping Phase 1 builds lean without annotation-processor overhead.
 */
interface AppContainer {
    val modelRepository: ModelRepository
    val dataRepository: PracticeDataRepository
    val preferences: BolBuddyPreferences
    val ttsEngine: TtsEngine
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

    override val ttsEngine: TtsEngine by lazy { NoOpTtsEngine() }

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
