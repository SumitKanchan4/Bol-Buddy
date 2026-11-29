package com.bolbuddy.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.models.ModelRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI state for the first-launch offline voice model setup screen.
 */
data class ModelSetupUiState(
    val isLoadingManifest: Boolean = true,
    val primaryPack: ModelPackInfo? = null,
    val packStatus: ModelPackStatus = ModelPackStatus.NotInstalled,
    val errorMessage: String? = null,
) {
    val isReady: Boolean get() = packStatus is ModelPackStatus.Ready
    val modelDirPath: String? get() = (packStatus as? ModelPackStatus.Ready)?.modelDir?.absolutePath
}

/**
 * Coordinates fetching the GitHub Releases model manifest and installing the `en-IN` ASR pack.
 */
class ModelSetupViewModel(
    private val modelRepository: ModelRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ModelSetupUiState())
    val uiState: StateFlow<ModelSetupUiState> = _uiState.asStateFlow()

    private var downloadJob: Job? = null

    init {
        refreshStatus()
    }

    fun refreshStatus() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingManifest = true, errorMessage = null)
            runCatching {
                val manifest = modelRepository.loadManifest(preferRemote = false)
                val activeIds = manifest.packs.map { it.id }.toSet()
                LEGACY_PACK_IDS.filter { it !in activeIds }.forEach { legacyId ->
                    modelRepository.deletePack(legacyId)
                }
                val primaryPack = manifest.packs.firstOrNull { it.language.contains("en") }
                    ?: manifest.packs.firstOrNull()
                val status = primaryPack?.let { modelRepository.getPackStatus(it) }
                    ?: ModelPackStatus.NotInstalled
                ModelSetupUiState(
                    isLoadingManifest = false,
                    primaryPack = primaryPack,
                    packStatus = status,
                )
            }.onSuccess { next ->
                _uiState.value = next
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLoadingManifest = false,
                    errorMessage = err.message ?: "Unable to read offline model manifest",
                )
            }
        }
    }

    fun startDownload() {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(errorMessage = null)
            val pack = runCatching {
                val manifest = modelRepository.loadManifest(preferRemote = true)
                manifest.packs.firstOrNull { it.language.contains("en") } ?: manifest.packs.firstOrNull()
            }.getOrNull() ?: _uiState.value.primaryPack

            if (pack == null) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "No Indian English model pack found in manifest.",
                )
                return@launch
            }

            _uiState.value = _uiState.value.copy(primaryPack = pack)
            modelRepository.downloadAndInstall(pack).collect { status ->
                val error = (status as? ModelPackStatus.Failed)?.message
                _uiState.value = _uiState.value.copy(
                    packStatus = status,
                    errorMessage = error,
                )
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        refreshStatus()
    }

    class Factory(private val modelRepository: ModelRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ModelSetupViewModel(modelRepository) as T
    }

    private companion object {
        val LEGACY_PACK_IDS = listOf("asr-en-in-v1", "asr-whisper-base-en-hi-v1")
    }
}
