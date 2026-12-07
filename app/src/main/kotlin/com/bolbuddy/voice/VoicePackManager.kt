package com.bolbuddy.voice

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
import kotlinx.coroutines.launch

/**
 * Shared snapshot of installed and on-demand offline voice packs (`en` and `hi`).
 */
data class VoicePackState(
    val isLoading: Boolean = true,
    val englishPack: ModelPackInfo? = null,
    val englishStatus: ModelPackStatus = ModelPackStatus.NotInstalled,
    val hindiPack: ModelPackInfo? = null,
    val hindiStatus: ModelPackStatus = ModelPackStatus.NotInstalled,
    val hindiError: String? = null,
) {
    val englishDirPath: String? get() = (englishStatus as? ModelPackStatus.Ready)?.modelDir?.absolutePath
    val hindiDirPath: String? get() = (hindiStatus as? ModelPackStatus.Ready)?.modelDir?.absolutePath
    val isHindiReady: Boolean get() = hindiStatus is ModelPackStatus.Ready

    /** Returns the installed model directory matching [languageTag] (`"hi"` or `"en"`), or `null` if not installed. */
    fun modelDirForLanguage(languageTag: String): String? =
        if (languageTag == "hi") hindiDirPath else englishDirPath
}

/**
 * Coordinates manifest resolution and on-demand Hindi IndicConformer download across Home and Poem Practice screens.
 */
class VoicePackManager(
    private val modelRepository: ModelRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(VoicePackState())
    val state: StateFlow<VoicePackState> = _state.asStateFlow()

    private var hindiDownloadJob: Job? = null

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
                VoicePackState(
                    isLoading = false,
                    englishPack = enPack,
                    englishStatus = enPack?.let { modelRepository.getPackStatus(it) } ?: ModelPackStatus.NotInstalled,
                    hindiPack = hiPack,
                    hindiStatus = hiPack?.let { modelRepository.getPackStatus(it) } ?: ModelPackStatus.NotInstalled,
                )
            }.onSuccess { next ->
                // Preserve active in-flight Hindi download status if already downloading.
                val current = _state.value
                _state.value = if (current.hindiStatus is ModelPackStatus.Downloading) {
                    next.copy(hindiStatus = current.hindiStatus, hindiError = current.hindiError)
                } else {
                    next
                }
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

    /** Cancels an active Hindi voice pack download and resets state from disk. */
    fun cancelHindiDownload() {
        hindiDownloadJob?.cancel()
        hindiDownloadJob = null
        refreshPacks(preferRemote = false)
    }
}
