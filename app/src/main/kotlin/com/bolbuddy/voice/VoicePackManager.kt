package com.bolbuddy.voice

import com.bolbuddy.core.domain.ModelManifest
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.models.ModelRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared snapshot of the packs the app listens with (`en` and `hi`) and the one Mithu speaks with.
 */
data class VoicePackState(
    val isLoading: Boolean = true,
    val englishPack: ModelPackInfo? = null,
    val englishStatus: ModelPackStatus = ModelPackStatus.NotInstalled,
    val hindiPack: ModelPackInfo? = null,
    val hindiStatus: ModelPackStatus = ModelPackStatus.NotInstalled,
    val hindiError: String? = null,
    /** Mithu's own voice, or `null` where it is not offered because the phone is too small for it. */
    val mithuPack: ModelPackInfo? = null,
    val mithuStatus: ModelPackStatus = ModelPackStatus.NotInstalled,
    /** The voice is here, but this phone turned out to be too slow for it. */
    val mithuTooSlow: Boolean = false,
) {
    val englishDirPath: String? get() = (englishStatus as? ModelPackStatus.Ready)?.modelDir?.absolutePath
    val hindiDirPath: String? get() = (hindiStatus as? ModelPackStatus.Ready)?.modelDir?.absolutePath
    val mithuDirPath: String? get() = (mithuStatus as? ModelPackStatus.Ready)?.modelDir?.absolutePath
    val isHindiReady: Boolean get() = hindiStatus is ModelPackStatus.Ready

    /** Returns the installed model directory matching [languageTag] (`"hi"` or `"en"`), or `null` if not installed. */
    fun modelDirForLanguage(languageTag: String): String? =
        if (languageTag == "hi") hindiDirPath else englishDirPath
}

/**
 * Coordinates manifest resolution and the downloads: Hindi listening, and Mithu's own voice, which is offered only
 * when [offerMithuVoice] says this phone can hold it. [transfers] runs them where they go on with the app closed, and
 * they tell [report] how far they have got.
 */
class VoicePackManager(
    private val modelRepository: ModelRepository,
    private val transfers: PackTransfers,
    private val offerMithuVoice: Boolean = false,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(VoicePackState())
    val state: StateFlow<VoicePackState> = _state.asStateFlow()

    /** Packs whose download is under way: a refresh from disk must not show them as missing. */
    private val inFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()

    init {
        refreshPacks(preferRemote = false)
    }

    /** Refreshes pack install states from disk cache or remote manifest. */
    fun refreshPacks(preferRemote: Boolean = false) {
        scope.launch {
            runCatching {
                val manifest = modelRepository.loadManifest(preferRemote = preferRemote)
                val enPack = manifest.packs.firstOrNull { it.language == "en" || it.language.startsWith("en") }
                    ?: manifest.packs.firstOrNull()
                val hiPack = hindiPackIn(manifest)
                val mithuPack = mithuPackIn(manifest)
                VoicePackState(
                    isLoading = false,
                    englishPack = enPack,
                    englishStatus = enPack?.let { modelRepository.getPackStatus(it) } ?: ModelPackStatus.NotInstalled,
                    hindiPack = hiPack,
                    hindiStatus = hiPack?.let { modelRepository.getPackStatus(it) } ?: ModelPackStatus.NotInstalled,
                    mithuPack = mithuPack,
                    mithuStatus = mithuPack?.let { modelRepository.getPackStatus(it) } ?: ModelPackStatus.NotInstalled,
                )
            }.onSuccess { next ->
                // A download still running keeps its own status.
                _state.update { current ->
                    fun runs(pack: ModelPackInfo?) = pack != null && pack.id in inFlight // the set holds no nulls
                    next.copy(
                        englishStatus = if (runs(next.englishPack)) current.englishStatus else next.englishStatus,
                        hindiStatus = if (runs(next.hindiPack)) current.hindiStatus else next.hindiStatus,
                        hindiError = if (runs(next.hindiPack)) current.hindiError else next.hindiError,
                        mithuStatus = if (runs(next.mithuPack)) current.mithuStatus else next.mithuStatus,
                        mithuTooSlow = current.mithuTooSlow,
                    )
                }
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    hindiError = err.message ?: "Unable to read offline voice pack manifest",
                )
            }
        }
    }

    /** Downloads and verifies the Hindi IndicConformer INT8 pack (`~173 MB`). */
    fun downloadHindiPack() {
        scope.launch {
            val pack = _state.value.hindiPack
                ?: runCatching { hindiPackIn(modelRepository.loadManifest(preferRemote = false)) }.getOrNull()
            if (pack == null) {
                _state.update { it.copy(hindiStatus = ModelPackStatus.Failed(HINDI_NOT_LISTED), hindiError = HINDI_NOT_LISTED) }
                return@launch
            }
            _state.update { it.copy(hindiPack = pack) }
            start(pack)
        }
    }

    /** Downloads and verifies Mithu's own voice, where the phone can hold it. */
    fun downloadMithuVoice() {
        scope.launch {
            val pack = _state.value.mithuPack
                ?: runCatching { mithuPackIn(modelRepository.loadManifest(preferRemote = false)) }.getOrNull()
                ?: return@launch
            _state.update { it.copy(mithuPack = pack) }
            start(pack)
        }
    }

    /** Stops the download of Mithu's voice and resets its state from disk. */
    fun cancelMithuDownload() = stop(_state.value.mithuPack)

    /** Cancels an active Hindi voice pack download and resets state from disk. */
    fun cancelHindiDownload() = stop(_state.value.hindiPack)

    /** Told by a running download, from any thread, how far it has got. */
    fun report(pack: ModelPackInfo, status: ModelPackStatus) {
        val isUnderWay = status is ModelPackStatus.Downloading || status is ModelPackStatus.Verifying ||
            status is ModelPackStatus.Extracting
        if (isUnderWay) inFlight += pack.id else inFlight -= pack.id
        _state.update {
            when (pack.id) {
                it.englishPack?.id -> it.copy(englishStatus = status)
                it.hindiPack?.id -> it.copy(hindiStatus = status, hindiError = (status as? ModelPackStatus.Failed)?.message)
                it.mithuPack?.id -> it.copy(mithuStatus = status)
                else -> it
            }
        }
    }

    private fun start(pack: ModelPackInfo) {
        if (pack.id in inFlight) return // a second press does not start it twice
        report(pack, ModelPackStatus.Downloading(0L, pack.sizeBytes)) // shown at once, before Android starts it
        if (!transfers.start(pack)) report(pack, ModelPackStatus.Failed(NOT_STARTED, canResume = true))
    }

    private fun stop(pack: ModelPackInfo?) {
        if (pack == null) return
        transfers.cancel(pack)
        inFlight -= pack.id
        refreshPacks(preferRemote = false)
    }

    /** Told by the voice itself, once it has been tried on this phone. */
    fun reportMithuTooSlow() {
        _state.update { it.copy(mithuTooSlow = true) }
    }

    private fun mithuPackIn(manifest: ModelManifest): ModelPackInfo? =
        manifest.packs.firstOrNull { offerMithuVoice && it.id.startsWith(SPEAKING_PACK_PREFIX) }

    private fun hindiPackIn(manifest: ModelManifest): ModelPackInfo? =
        manifest.packs.firstOrNull { it.language == "hi" || it.language.startsWith("hi") }

    private companion object {
        /** Packs to speak with; the others are for listening. */
        const val SPEAKING_PACK_PREFIX = "tts-"
        const val HINDI_NOT_LISTED = "Hindi voice pack is not listed in the manifest."
        const val NOT_STARTED = "Android did not start the download. Try again."
    }
}
