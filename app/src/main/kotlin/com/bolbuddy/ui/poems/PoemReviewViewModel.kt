package com.bolbuddy.ui.poems

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.PoemStore
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.TopicEntity
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.ocr.PoemOcrTextCleaner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Editable form state for reviewing/saving a scanned, shared, or manually entered poem.
 */
data class PoemReviewUiState(
    val poemId: Long? = null,
    val title: String = "",
    val bodyText: String = "",
    val languageTag: String = PoemTextNormalizer.LANG_ENGLISH,
    val languageManuallySelected: Boolean = false,
    val sourceType: String = "MANUAL",
    val topics: List<TopicEntity> = emptyList(),
    val selectedTopicId: Long? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val validationError: String? = null,
) {
    val lineCount: Int get() = PoemTextNormalizer.splitPoemLines(bodyText).size
}

/**
 * Coordinates loading existing poems/topics, auto-detecting EN/HI script, adding topics, and saving poems.
 */
class PoemReviewViewModel(
    private val profileId: Long,
    private val poemId: Long?,
    initialTitle: String,
    initialBody: String,
    initialLanguageTag: String?,
    sourceType: String,
    private val poemStore: PoemStore,
    private val initialTopicId: Long? = null,
) : ViewModel() {

    private val initialCleanBody = PoemOcrTextCleaner.normalizeOcrLines(initialBody)
    private val resolvedInitialLang = initialLanguageTag?.takeIf { it == "en" || it == "hi" }
        ?: PoemTextNormalizer.detectLanguageTag(initialCleanBody)

    private val _uiState = MutableStateFlow(
        PoemReviewUiState(
            poemId = poemId?.takeIf { it > 0L },
            title = initialTitle.trim().ifEmpty { PoemOcrTextCleaner.suggestPoemTitle(initialCleanBody) },
            bodyText = initialCleanBody,
            languageTag = resolvedInitialLang,
            languageManuallySelected = initialLanguageTag != null && poemId != null && poemId > 0L,
            sourceType = sourceType,
        ),
    )
    val uiState: StateFlow<PoemReviewUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            poemStore.ensureDefaultPoemTopics(profileId)
            val allTopics = poemStore.getTopicsForProfile(profileId)
            val existing = poemId?.takeIf { it > 0L }?.let { poemStore.getPoemById(it) }
            if (existing != null) {
                _uiState.value = _uiState.value.copy(
                    poemId = existing.id,
                    title = existing.title,
                    bodyText = existing.bodyText,
                    languageTag = existing.languageTag,
                    languageManuallySelected = true,
                    sourceType = existing.sourceType,
                    topics = allTopics,
                    selectedTopicId = existing.topicId ?: pickDefaultTopicId(allTopics, existing.languageTag),
                    isLoading = false,
                )
            } else {
                val lang = _uiState.value.languageTag
                val preselected = initialTopicId?.takeIf { id -> allTopics.any { it.id == id } }
                _uiState.value = _uiState.value.copy(
                    topics = allTopics,
                    selectedTopicId = preselected ?: pickDefaultTopicId(allTopics, lang),
                    isLoading = false,
                )
            }
        }
    }

    fun updateTitle(title: String) {
        _uiState.value = _uiState.value.copy(title = title, validationError = null)
    }

    fun updateBodyText(body: String) {
        val current = _uiState.value
        val nextLang = if (current.languageManuallySelected) {
            current.languageTag
        } else {
            PoemTextNormalizer.detectLanguageTag(body)
        }
        val nextTopic = if (!current.languageManuallySelected && nextLang != current.languageTag) {
            pickDefaultTopicId(current.topics, nextLang) ?: current.selectedTopicId
        } else {
            current.selectedTopicId
        }
        _uiState.value = current.copy(
            bodyText = body,
            languageTag = nextLang,
            selectedTopicId = nextTopic,
            validationError = null,
        )
    }

    fun selectLanguage(languageTag: String) {
        val current = _uiState.value
        _uiState.value = current.copy(
            languageTag = languageTag,
            languageManuallySelected = true,
            selectedTopicId = current.selectedTopicId ?: pickDefaultTopicId(current.topics, languageTag),
        )
    }

    fun selectTopic(topicId: Long) {
        _uiState.value = _uiState.value.copy(selectedTopicId = topicId)
    }

    fun createTopic(topicTitle: String) {
        val clean = topicTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val subjectName = if (_uiState.value.languageTag == PoemTextNormalizer.LANG_HINDI) {
                PracticeDataRepository.SUBJECT_HINDI
            } else {
                PracticeDataRepository.SUBJECT_ENGLISH
            }
            val created = poemStore.ensureTopic(profileId, subjectName, clean)
            val refreshedTopics = poemStore.getTopicsForProfile(profileId)
            _uiState.value = _uiState.value.copy(
                topics = refreshedTopics,
                selectedTopicId = created.id,
            )
        }
    }

    fun savePoem(onSaved: (Long) -> Unit) {
        val current = _uiState.value
        if (current.isSaving) return
        val lines = PoemTextNormalizer.splitPoemLines(current.bodyText)
        if (lines.isEmpty()) {
            _uiState.value = current.copy(validationError = "Please enter at least one poem line.")
            return
        }
        val normalizedBody = lines.joinToString("\n")
        val finalTitle = current.title.trim().ifEmpty {
            PoemOcrTextCleaner.suggestPoemTitle(normalizedBody).ifEmpty { "Untitled Poem" }
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, validationError = null)
            runCatching {
                poemStore.savePoem(
                    profileId = profileId,
                    poemId = current.poemId,
                    title = finalTitle,
                    bodyText = normalizedBody,
                    languageTag = current.languageTag,
                    sourceType = current.sourceType,
                    topicId = current.selectedTopicId,
                )
            }.onSuccess { savedId ->
                _uiState.value = _uiState.value.copy(poemId = savedId, isSaving = false)
                onSaved(savedId)
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    validationError = err.message ?: "Failed to save poem",
                )
            }
        }
    }

    private fun pickDefaultTopicId(topics: List<TopicEntity>, languageTag: String): Long? {
        val preferred = if (languageTag == PoemTextNormalizer.LANG_HINDI) {
            PracticeDataRepository.DEFAULT_HINDI_TOPIC
        } else {
            PracticeDataRepository.DEFAULT_ENGLISH_TOPIC
        }
        return topics.firstOrNull { it.title.equals(preferred, ignoreCase = true) }?.id
            ?: topics.firstOrNull()?.id
    }

    class Factory(
        private val profileId: Long,
        private val poemId: Long?,
        private val initialTitle: String,
        private val initialBody: String,
        private val initialLanguageTag: String?,
        private val sourceType: String,
        private val poemStore: PoemStore,
        private val initialTopicId: Long? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = PoemReviewViewModel(
            profileId = profileId,
            poemId = poemId,
            initialTitle = initialTitle,
            initialBody = initialBody,
            initialLanguageTag = initialLanguageTag,
            sourceType = sourceType,
            poemStore = poemStore,
            initialTopicId = initialTopicId,
        ) as T
    }
}
