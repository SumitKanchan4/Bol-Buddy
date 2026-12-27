package com.bolbuddy.topics

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.bolbuddy.core.domain.LittleTopic
import com.bolbuddy.core.models.GitHubModelRepository
import com.bolbuddy.core.models.ModelCachePaths
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.models.ModelRepository
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The picture topics that can be opened now. */
data class TopicState(
    /** Empty only while the app starts. */
    val topics: List<LittleTopic> = emptyList(),
    /** The downloaded topics, or `null` while there are only those that come with the app. */
    val folder: File? = null,
    val isDownloading: Boolean = false,
)

/**
 * The picture topics for KG. A few come with the app. All of them are downloaded by themselves as soon as a child is in
 * KG and the phone is on the internet, so that nobody else pays for them. What is on the phone stays until newer topics
 * are complete.
 */
class TopicLibrary(
    private val filesDir: File,
    private val repository: ModelRepository,
    /** Opens a file that comes with the app. */
    private val openStarter: (String) -> InputStream,
    hasLittleKid: Flow<Boolean>,
    isOnline: Flow<Boolean>,
    scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow(TopicState())
    val state: StateFlow<TopicState> = _state.asStateFlow()
    private val tries = MutableStateFlow(0)

    init {
        scope.launch {
            load()
            @OptIn(ExperimentalCoroutinesApi::class)
            hasLittleKid.distinctUntilChanged()
                .flatMapLatest { if (it) combine(isOnline, tries, ::Pair) else flowOf(false to 0) }
                .distinctUntilChanged()
                .collectLatest { (canDownload, _) -> if (canDownload) download() }
        }
    }

    /** The app is on the screen again. A download that failed before gets another try. */
    fun tryAgain() {
        if (state.value.folder == null && !state.value.isDownloading) tries.update { it + 1 }
    }

    private suspend fun load() = withContext(ioDispatcher) {
        val folder = ModelCachePaths.packDir(filesDir, PACK_ID).takeIf { File(it, GitHubModelRepository.READY_MARKER_FILE).isFile }
        val downloaded = runCatching { LittleTopic.parse(File(folder, TOPIC_LIST).readText()) }.getOrDefault(emptyList())
        _state.update {
            if (downloaded.isEmpty()) {
                it.copy(topics = LittleTopic.parse(openStarter(TOPIC_LIST).bufferedReader().use { list -> list.readText() }), folder = null)
            } else {
                it.copy(topics = downloaded, folder = folder)
            }
        }
    }

    /** Gets the newest topics, or does nothing when they are here already. A failed try is repeated with the next connection and by [tryAgain]. */
    private suspend fun download() {
        try {
            val pack = repository.loadManifest().packs.firstOrNull { it.id == PACK_ID } ?: return
            if (repository.getPackStatus(pack) is ModelPackStatus.Ready) return
            _state.update { it.copy(isDownloading = true) }
            repository.downloadAndInstall(pack).collect { if (it is ModelPackStatus.Ready) load() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "no topics this time", e)
        } finally {
            _state.update { it.copy(isDownloading = false) }
        }
    }

    /** The picture file of a word, see [LittleTopic.words]. */
    suspend fun readPicture(name: String): ByteArray? = withContext(ioDispatcher) {
        val path = "$PICTURES/$name.webp"
        val file = state.value.folder?.resolve(path)?.takeIf(File::isFile)
        runCatching { (file?.inputStream() ?: openStarter(path)).use(InputStream::readBytes) }.getOrNull()
    }

    companion object {
        private const val TAG = "TopicLibrary"
        const val PACK_ID = "kg-topics"

        /** The folder with the topics that come with the app. It looks the same as the downloaded one. */
        const val STARTER_FOLDER = "kg_topics"
        const val TOPIC_LIST = "topics.tsv"
        private const val PICTURES = "pictures"
    }
}

/** Whether this app really reaches the internet now. With battery saver it does not while the screen is off. */
fun Context.observeOnline(): Flow<Boolean> = callbackFlow {
    val manager = getSystemService(ConnectivityManager::class.java)
    val callback = object : ConnectivityManager.NetworkCallback() {
        private var isWorking = false
        private var isBlocked = false

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            isWorking = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            trySend(isWorking && !isBlocked)
        }

        // Only called on Android 10 and newer.
        override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
            isBlocked = blocked
            trySend(isWorking && !isBlocked)
        }

        override fun onLost(network: Network) {
            isWorking = false
            trySend(false)
        }
    }
    manager.registerDefaultNetworkCallback(callback)
    awaitClose { manager.unregisterNetworkCallback(callback) }
}
