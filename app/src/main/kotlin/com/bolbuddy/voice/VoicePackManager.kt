package com.bolbuddy.voice

import com.bolbuddy.core.domain.ModelManifest
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.models.ModelRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
 * Coordinates manifest resolution and the on-demand downloads: Hindi listening, and Mithu's own voice, which is
 * offered only when [offerMithuVoice] says this phone can hold it.
 */
class VoicePackManager(
    private val modelRepository: ModelRepository,
    private val offerMithuVoice: Boolean = false,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(VoicePackState())
    val state: StateFlow<VoicePackState> = _state.asStateFlow()

    private var hindiDownloadJob: Job? = null
    private var mithuDownloadJob: Job? = null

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
                val hiPack = manifest.packs.firstOrNull { it.language == "hi" || it.language.startsWith("hi") }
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
                val current = _state.value
                val hindiRuns = hindiDownloadJob?.isActive == true
                val mithuRuns = mithuDownloadJob?.isActive == true
                _state.value = next.copy(
                    hindiStatus = if (hindiRuns) current.hindiStatus else next.hindiStatus,
                    hindiError = if (hindiRuns) current.hindiError else next.hindiError,
                    mithuStatus = if (mithuRuns) current.mithuStatus else next.mithuStatus,
                    mithuTooSlow = current.mithuTooSlow,
                )
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    isLoading = false,
                    hindiError = err.message ?: "Unable to read offline voice pack manifest",
                )
            }
        }
    }

    /** Downloads and verifies the on-demand Hindi IndicConformer INT8 pack (`~173 MB`). */
    fun downloadHindiPack() {
        if (hindiDownloadJob?.isActive == true) return
        hindiDownloadJob = scope.launch {
            _state.value = _state.value.copy(hindiError = null)
            val pack = runCatching {
                val manifest = modelRepository.loadManifest(preferRemote = true)
                manifest.packs.firstOrNull { it.language == "hi" || it.language.startsWith("hi") }
            }.getOrNull() ?: _state.value.hindiPack

            if (pack == null) {
                _state.value = _state.value.copy(
                    hindiStatus = ModelPackStatus.Failed("Hindi voice pack is not listed in the manifest."),
                    hindiError = "Hindi voice pack is not listed in the manifest.",
                )
                return@launch
            }

            _state.value = _state.value.copy(hindiPack = pack)
            modelRepository.downloadAndInstall(pack).collect { status ->
                val error = (status as? ModelPackStatus.Failed)?.message
                _state.value = _state.value.copy(
                    hindiStatus = status,
                    hindiError = error,
                )
            }
        }
    }

    /** Downloads and verifies Mithu's own voice. */
    fun downloadMithuVoice() {
        if (mithuDownloadJob?.isActive == true) return
        mithuDownloadJob = scope.launch {
            val pack = runCatching { mithuPackIn(modelRepository.loadManifest(preferRemote = true)) }.getOrNull()
                ?: _state.value.mithuPack
                ?: return@launch
            modelRepository.downloadAndInstall(pack).collect { status ->
                _state.value = _state.value.copy(mithuPack = pack, mithuStatus = status)
            }
        }
    }

    /** Stops the download of Mithu's voice and resets its state from disk. */
    fun cancelMithuDownload() {
        mithuDownloadJob?.cancel()
        mithuDownloadJob = null
        refreshPacks(preferRemote = false)
    }

    /** Told by the voice itself, once it has been tried on this phone. */
    fun reportMithuTooSlow() {
        _state.update { it.copy(mithuTooSlow = true) }
    }

    private fun mithuPackIn(manifest: ModelManifest): ModelPackInfo? =
        manifest.packs.firstOrNull { offerMithuVoice && it.id.startsWith(SPEAKING_PACK_PREFIX) }

    /** Cancels an active Hindi voice pack download and resets state from disk. */
    fun cancelHindiDownload() {
        hindiDownloadJob?.cancel()
        hindiDownloadJob = null
        refreshPacks(preferRemote = false)
    }

    private companion object {
        /** Packs to speak with; the others are for listening. */
        const val SPEAKING_PACK_PREFIX = "tts-"
    }
}
