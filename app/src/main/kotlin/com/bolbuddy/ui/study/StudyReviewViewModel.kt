package com.bolbuddy.ui.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.StudyContentStore
import com.bolbuddy.core.data.StudyQuestionEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.TopicEntity
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.domain.StudyQuestionDraft
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyTextParser
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.voice.VoicePackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Editable question/blank/word-meaning card inside [StudyReviewScreen].
 */
data class EditableStudyCard(
    val localId: Int,
    val existingId: Long? = null,
    val type: StudyQuestionType,
    val promptText: String,
    val answerText: String,
    val languageOverrideTag: String? = null,
)

/**
 * Step state for offline 2-step Voice Dictation (`Question/Prompt -> Answer`).
 */
enum class VoiceDictateStep {
    CLOSED,
    READY,
    LISTENING_PROMPT,
    LISTENING_ANSWER,
}

/**
 * UI state for importing, parsing, organizing by Subject -> Chapter -> Type, and editing Study Q&A items.
 */
data class StudyReviewUiState(
    val subjects: List<SubjectEntity> = emptyList(),
    val selectedSubjectId: Long? = null,
    val chapters: List<TopicEntity> = emptyList(),
    val selectedChapterId: Long? = null,
    val newChapterTitle: String = "",
    val selectedType: StudyQuestionType = StudyQuestionType.QA,
    val rawInputText: String = "",
    val sourceType: String = "MANUAL",
    val cards: List<EditableStudyCard> = emptyList(),
    val isEditingChapter: Boolean = false,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val validationError: String? = null,
    val dictationStep: VoiceDictateStep = VoiceDictateStep.CLOSED,
    val dictationPromptDraft: String = "",
    val dictationAnswerDraft: String = "",
    val dictationError: String? = null,
    val dictationAvailable: Boolean = false,
) {
    val selectedSubject: SubjectEntity?
        get() = subjects.firstOrNull { it.id == selectedSubjectId }

    val subjectDefaultLanguageTag: String
        get() = selectedSubject?.languageTag ?: PoemTextNormalizer.LANG_ENGLISH

    val activeChaptersForSubject: List<TopicEntity>
        get() = chapters.filter { it.subjectId == selectedSubjectId }
}

/**
 * Drives parsing scanned/pasted text into Study Q&A, Blanks, and Word Meanings cards and saving them to Room.
 */
class StudyReviewViewModel(
    private val profileId: Long,
    private val initialTopicId: Long?,
    private val initialSubjectId: Long?,
    initialRawText: String,
    initialLanguageTag: String?,
    initialQuestionType: StudyQuestionType?,
    private val sourceType: String,
    private val studyStore: StudyContentStore,
    private val activeClassLabel: String? = null,
    private val asrEngine: AsrEngine? = null,
    private val voicePackStateFlow: StateFlow<VoicePackState>? = null,
    private val noisyRoomFilter: Boolean = false,
    openDictateInitially: Boolean = false,
) : ViewModel() {

    private var nextLocalId = 1
    private var initialLoadedIds: Set<Long> = emptySet()
    private var awaitingDictationReady = false

    private val _uiState = MutableStateFlow(
        StudyReviewUiState(
            rawInputText = initialRawText.trim(),
            sourceType = sourceType,
            selectedType = initialQuestionType
                ?: if (initialRawText.isNotBlank()) {
                    StudyTextParser.detectQuestionType(initialRawText)
                } else {
                    StudyQuestionType.QA
                },
            isEditingChapter = initialTopicId != null && initialTopicId > 0L && initialRawText.isBlank(),
            dictationStep = if (openDictateInitially && asrEngine != null) VoiceDictateStep.READY else VoiceDictateStep.CLOSED,
            dictationAvailable = asrEngine != null,
        ),
    )
    val uiState: StateFlow<StudyReviewUiState> = _uiState.asStateFlow()

    init {
        asrEngine?.let { engine ->
            viewModelScope.launch {
                engine.events.collect { event ->
                    handleDictationAsrEvent(event)
                }
            }
        }
        viewModelScope.launch {
            val allSubjects = studyStore.getSubjectsForProfile(profileId).ifEmpty {
                listOf(
                    studyStore.ensureSubject(profileId, "English", PoemTextNormalizer.LANG_ENGLISH),
                    studyStore.ensureSubject(profileId, "Hindi", PoemTextNormalizer.LANG_HINDI),
                )
            }
            val topics = studyStore.getTopicsForProfile(profileId)
            val editingTopic = initialTopicId?.takeIf { it > 0L }?.let { studyStore.getTopicById(it) }
            val editingSubjectId = editingTopic?.subjectId

            val subjects = if (activeClassLabel != null) {
                allSubjects.filter {
                    it.classLabel.equals(activeClassLabel, ignoreCase = true) || it.id == editingSubjectId
                }.ifEmpty { allSubjects }
            } else {
                allSubjects
            }

            val pickedSubject = editingTopic?.let { t -> subjects.firstOrNull { it.id == t.subjectId } }
                ?: initialSubjectId?.takeIf { it > 0L }?.let { sid -> subjects.firstOrNull { it.id == sid } }
                ?: initialLanguageTag?.let { lang -> subjects.firstOrNull { it.languageTag == lang } }
                ?: subjects.firstOrNull { !it.name.equals(PracticeDataRepository.SUBJECT_MATHS, ignoreCase = true) }
                ?: subjects.first()

            val subjectChapters = topics.filter { it.subjectId == pickedSubject.id }
            val pickedChapter = editingTopic ?: subjectChapters.firstOrNull()

            val initialCards = if (editingTopic != null && initialRawText.isBlank()) {
                val existing = studyStore.getStudyQuestionsForTopic(editingTopic.id)
                initialLoadedIds = existing.map { it.id }.toSet()
                existing.map { entity ->
                    val type = StudyQuestionType.fromStorage(entity.questionType)
                    val overrideLang = if (entity.languageTag != pickedSubject.languageTag) entity.languageTag else null
                    EditableStudyCard(
                        localId = nextLocalId++,
                        existingId = entity.id,
                        type = type,
                        promptText = entity.promptText,
                        answerText = entity.answerText,
                        languageOverrideTag = overrideLang,
                    )
                }
            } else if (initialRawText.isNotBlank()) {
                val type = _uiState.value.selectedType
                StudyTextParser.parse(initialRawText, type).map { draft ->
                    EditableStudyCard(
                        localId = nextLocalId++,
                        type = draft.type,
                        promptText = draft.promptText,
                        answerText = draft.answerText,
                    )
                }.ifEmpty {
                    listOf(
                        EditableStudyCard(
                            localId = nextLocalId++,
                            type = type,
                            promptText = initialRawText.trim(),
                            answerText = "",
                        ),
                    )
                }
            } else {
                listOf(
                    EditableStudyCard(
                        localId = nextLocalId++,
                        type = _uiState.value.selectedType,
                        promptText = "",
                        answerText = "",
                    ),
                )
            }

            _uiState.update {
                it.copy(
                    subjects = subjects,
                    selectedSubjectId = pickedSubject.id,
                    chapters = topics,
                    selectedChapterId = pickedChapter?.id,
                    newChapterTitle = if (pickedChapter == null) "Chapter 1" else "",
                    cards = initialCards,
                    selectedType = initialQuestionType ?: initialCards.firstOrNull()?.type ?: it.selectedType,
                    isLoading = false,
                )
            }
        }
    }

    fun selectSubject(subjectId: Long) {
        _uiState.update { current ->
            val firstChapter = current.chapters.firstOrNull { it.subjectId == subjectId }
            current.copy(
                selectedSubjectId = subjectId,
                selectedChapterId = firstChapter?.id,
                newChapterTitle = if (firstChapter == null) "Chapter 1" else "",
                validationError = null,
            )
        }
    }

    fun createSubject(name: String, languageTag: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val resolvedLang = ClassCatalog.defaultLanguageForSubject(clean, languageTag)
        viewModelScope.launch {
            val subject = studyStore.ensureSubject(profileId, clean, resolvedLang)
            val allSubjects = studyStore.getSubjectsForProfile(profileId)
            val subjects = if (activeClassLabel != null) {
                allSubjects.filter {
                    it.classLabel.equals(activeClassLabel, ignoreCase = true) || it.id == subject.id
                }.ifEmpty { allSubjects }
            } else {
                allSubjects
            }
            val chapters = studyStore.getTopicsForProfile(profileId)
            _uiState.update {
                it.copy(
                    subjects = subjects,
                    selectedSubjectId = subject.id,
                    chapters = chapters,
                    selectedChapterId = chapters.firstOrNull { c -> c.subjectId == subject.id }?.id,
                    newChapterTitle = "Chapter 1",
                    validationError = null,
                )
            }
        }
    }

    fun setSubjectLanguage(subjectId: Long, languageTag: String) {
        viewModelScope.launch {
            studyStore.updateSubjectLanguage(subjectId, languageTag)
            val subjects = studyStore.getSubjectsForProfile(profileId)
            _uiState.update { it.copy(subjects = subjects) }
        }
    }

    fun selectChapter(chapterId: Long) {
        _uiState.update {
            it.copy(selectedChapterId = chapterId, newChapterTitle = "", validationError = null)
        }
    }

    fun createChapter(chapterTitle: String) {
        val subjectId = _uiState.value.selectedSubjectId ?: return
        val clean = chapterTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val created = studyStore.ensureChapter(subjectId, clean)
            val allChapters = studyStore.getTopicsForProfile(profileId)
            _uiState.update {
                it.copy(
                    chapters = allChapters,
                    selectedChapterId = created.id,
                    newChapterTitle = "",
                    validationError = null,
                )
            }
        }
    }

    fun selectType(type: StudyQuestionType) {
        _uiState.update { current ->
            val updatedCards = if (current.isEditingChapter) {
                current.cards
            } else {
                current.cards.map { if (it.existingId == null) it.copy(type = type) else it }
            }
            current.copy(selectedType = type, cards = updatedCards, validationError = null)
        }
    }

    fun updateRawInputText(text: String) {
        _uiState.update { it.copy(rawInputText = text, validationError = null) }
    }

    /** Splits pasted or scanned text into editable cards using the currently selected [StudyQuestionType]. */
    fun parseRawTextIntoCards(append: Boolean = false) {
        val current = _uiState.value
        val raw = current.rawInputText.trim()
        if (raw.isEmpty()) {
            _uiState.update { it.copy(validationError = "Paste or scan text first to auto-split.") }
            return
        }
        val parsed = StudyTextParser.parse(raw, current.selectedType).map { draft ->
            EditableStudyCard(
                localId = nextLocalId++,
                type = draft.type,
                promptText = draft.promptText,
                answerText = draft.answerText,
            )
        }
        if (parsed.isEmpty()) {
            _uiState.update { it.copy(validationError = "Couldn't split into prompt/answer pairs. Try adding cards below.") }
            return
        }
        _uiState.update { state ->
            val nonBlankExisting = state.cards.filter { it.promptText.isNotBlank() || it.answerText.isNotBlank() }
            state.copy(
                cards = if (append) nonBlankExisting + parsed else parsed,
                validationError = null,
            )
        }
    }

    fun addEmptyCard() {
        _uiState.update { current ->
            val card = EditableStudyCard(
                localId = nextLocalId++,
                type = current.selectedType,
                promptText = "",
                answerText = "",
            )
            current.copy(cards = current.cards + card, validationError = null)
        }
    }

    fun updateCardPrompt(localId: Int, prompt: String) {
        _uiState.update { current ->
            current.copy(
                cards = current.cards.map { if (it.localId == localId) it.copy(promptText = prompt) else it },
                validationError = null,
            )
        }
    }

    fun updateCardAnswer(localId: Int, answer: String) {
        _uiState.update { current ->
            current.copy(
                cards = current.cards.map { if (it.localId == localId) it.copy(answerText = answer) else it },
                validationError = null,
            )
        }
    }

    fun updateCardType(localId: Int, type: StudyQuestionType) {
        _uiState.update { current ->
            current.copy(
                cards = current.cards.map { if (it.localId == localId) it.copy(type = type) else it },
            )
        }
    }

    fun cycleCardLanguageOverride(localId: Int) {
        val defaultLang = _uiState.value.subjectDefaultLanguageTag
        _uiState.update { current ->
            current.copy(
                cards = current.cards.map { card ->
                    if (card.localId != localId) {
                        card
                    } else {
                        val nextOverride = when (card.languageOverrideTag) {
                            null -> if (defaultLang == PoemTextNormalizer.LANG_HINDI) PoemTextNormalizer.LANG_ENGLISH else PoemTextNormalizer.LANG_HINDI
                            else -> null
                        }
                        card.copy(languageOverrideTag = nextOverride)
                    }
                },
            )
        }
    }

    fun removeCard(localId: Int) {
        _uiState.update { current ->
            current.copy(cards = current.cards.filterNot { it.localId == localId }, validationError = null)
        }
    }

    fun openVoiceDictation() {
        if (asrEngine == null) return
        _uiState.update {
            it.copy(
                dictationStep = VoiceDictateStep.READY,
                dictationError = null,
            )
        }
    }

    fun closeVoiceDictation() {
        viewModelScope.launch {
            runCatching { asrEngine?.stopListening() }
            _uiState.update {
                it.copy(
                    dictationStep = VoiceDictateStep.CLOSED,
                    dictationError = null,
                )
            }
        }
    }

    fun updateDictationPromptDraft(text: String) {
        _uiState.update { it.copy(dictationPromptDraft = text, dictationError = null) }
    }

    fun updateDictationAnswerDraft(text: String) {
        _uiState.update { it.copy(dictationAnswerDraft = text, dictationError = null) }
    }

    fun startDictatingField(isPrompt: Boolean) {
        val engine = asrEngine ?: return
        val lang = _uiState.value.subjectDefaultLanguageTag
        val packState = voicePackStateFlow?.value
        val dirPath = packState?.modelDirForLanguage(lang)
        if (dirPath == null) {
            _uiState.update {
                it.copy(
                    dictationError = if (lang == PoemTextNormalizer.LANG_HINDI) {
                        "Hindi offline voice pack is needed for Hindi dictation. Download it in Settings."
                    } else {
                        "Offline voice pack is not ready yet."
                    },
                )
            }
            return
        }
        viewModelScope.launch {
            val prevStep = _uiState.value.dictationStep
            if (prevStep == VoiceDictateStep.LISTENING_PROMPT || prevStep == VoiceDictateStep.LISTENING_ANSWER) {
                awaitingDictationReady = true
                runCatching { engine.stopListening() }
            } else {
                awaitingDictationReady = true
            }
            _uiState.update {
                it.copy(
                    dictationStep = if (isPrompt) VoiceDictateStep.LISTENING_PROMPT else VoiceDictateStep.LISTENING_ANSWER,
                    dictationError = null,
                )
            }
            engine.startListening(
                AsrConfig(
                    modelDirPath = dirPath,
                    languageCode = lang,
                    enableAec = false,
                    noisyRoomFilter = noisyRoomFilter,
                    silenceCommitShortSec = 1.4f,
                    silenceCommitLongSec = 0.9f,
                    maxUtteranceSec = 12.0f,
                ),
            )
        }
    }

    fun stopDictatingField() {
        viewModelScope.launch {
            runCatching { asrEngine?.stopListening() }
            _uiState.update { it.copy(dictationStep = VoiceDictateStep.READY) }
        }
    }

    fun commitDictatedCard(keepOpenForMore: Boolean) {
        val current = _uiState.value
        val prompt = current.dictationPromptDraft.trim()
        val answer = current.dictationAnswerDraft.trim()
        if (prompt.isEmpty() || answer.isEmpty()) {
            _uiState.update { it.copy(dictationError = "Speak or enter both a Question and an Answer.") }
            return
        }
        viewModelScope.launch {
            runCatching { asrEngine?.stopListening() }
            _uiState.update { state ->
                val newCard = EditableStudyCard(
                    localId = nextLocalId++,
                    type = state.selectedType,
                    promptText = prompt,
                    answerText = answer,
                )
                val replacedInitialBlank = state.cards.size == 1 &&
                    state.cards.first().existingId == null &&
                    state.cards.first().promptText.isBlank() &&
                    state.cards.first().answerText.isBlank()
                val updatedCards = if (replacedInitialBlank) listOf(newCard) else state.cards + newCard
                state.copy(
                    cards = updatedCards,
                    sourceType = if (state.sourceType == "MANUAL") "VOICE_DICTATE" else state.sourceType,
                    dictationPromptDraft = "",
                    dictationAnswerDraft = "",
                    dictationError = null,
                    dictationStep = if (keepOpenForMore) VoiceDictateStep.READY else VoiceDictateStep.CLOSED,
                    validationError = null,
                )
            }
        }
    }

    private fun handleDictationAsrEvent(event: AsrEvent) {
        val step = _uiState.value.dictationStep
        if (step != VoiceDictateStep.LISTENING_PROMPT && step != VoiceDictateStep.LISTENING_ANSWER) {
            return
        }
        when (event) {
            AsrEvent.Ready -> {
                awaitingDictationReady = false
            }
            is AsrEvent.PartialText -> {
                awaitingDictationReady = false
                applyDictatedText(step, event.text, isFinal = false)
            }
            is AsrEvent.FinalText -> {
                awaitingDictationReady = false
                applyDictatedText(step, event.text, isFinal = true)
                _uiState.update { it.copy(dictationStep = VoiceDictateStep.READY) }
            }
            AsrEvent.UnrecognizedSpeech -> {
                _uiState.update { it.copy(dictationError = "Didn't catch that — try speaking closer to the mic.") }
            }
            is AsrEvent.Error -> {
                awaitingDictationReady = false
                _uiState.update { it.copy(dictationStep = VoiceDictateStep.READY, dictationError = event.message) }
            }
            AsrEvent.Stopped -> {
                if (!awaitingDictationReady && (step == VoiceDictateStep.LISTENING_PROMPT || step == VoiceDictateStep.LISTENING_ANSWER)) {
                    _uiState.update { it.copy(dictationStep = VoiceDictateStep.READY) }
                }
            }
            else -> Unit
        }
    }

    private fun applyDictatedText(step: VoiceDictateStep, rawText: String, isFinal: Boolean) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        _uiState.update { current ->
            if (step == VoiceDictateStep.LISTENING_PROMPT) {
                current.copy(dictationPromptDraft = clean, dictationError = null)
            } else {
                current.copy(dictationAnswerDraft = clean, dictationError = null)
            }
        }
        if (isFinal) {
            viewModelScope.launch { runCatching { asrEngine?.stopListening() } }
        }
    }

    override fun onCleared() {
        runCatching { asrEngine?.release() }
        super.onCleared()
    }

    fun saveQuestions(onSaved: (topicId: Long) -> Unit) {
        val current = _uiState.value
        val subjectId = current.selectedSubjectId
        if (subjectId == null) {
            _uiState.update { it.copy(validationError = "Please select or create a Subject.") }
            return
        }

        val validCards = current.cards
            .map { it.copy(promptText = it.promptText.trim(), answerText = it.answerText.trim()) }
            .filter { it.promptText.isNotEmpty() || it.answerText.isNotEmpty() }

        if (validCards.isEmpty()) {
            _uiState.update { it.copy(validationError = "Add at least one complete question/blank/word pair.") }
            return
        }
        val incomplete = validCards.firstOrNull { it.promptText.isEmpty() || it.answerText.isEmpty() }
        if (incomplete != null) {
            _uiState.update { it.copy(validationError = "Every card needs both a question/word and an answer.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, validationError = null) }
            val resolvedChapterId = current.selectedChapterId ?: studyStore.ensureChapter(
                subjectId = subjectId,
                chapterTitle = current.newChapterTitle.ifBlank { "Chapter 1" },
            ).id

            val defaultLang = current.subjectDefaultLanguageTag
            val retainedIds = validCards.mapNotNull { it.existingId }.toSet()
            initialLoadedIds
                .filterNot { it in retainedIds }
                .forEach { deletedId -> studyStore.deleteStudyQuestion(deletedId) }

            validCards.filter { it.existingId != null }.forEach { card ->
                studyStore.updateStudyQuestion(
                    StudyQuestionEntity(
                        id = card.existingId!!,
                        profileId = profileId,
                        topicId = resolvedChapterId,
                        questionType = card.type.name,
                        promptText = card.promptText,
                        answerText = card.answerText,
                        languageTag = card.languageOverrideTag ?: defaultLang,
                        sourceType = current.sourceType,
                        updatedAtEpochMs = 0L,
                    ),
                )
            }

            val newDrafts = validCards
                .filter { it.existingId == null }
                .map { card ->
                    StudyQuestionDraft(
                        promptText = card.promptText,
                        answerText = card.answerText,
                        type = card.type,
                        languageOverrideTag = card.languageOverrideTag,
                    )
                }
            if (newDrafts.isNotEmpty()) {
                studyStore.saveStudyQuestions(
                    profileId = profileId,
                    topicId = resolvedChapterId,
                    drafts = newDrafts,
                    defaultLanguageTag = defaultLang,
                    sourceType = current.sourceType,
                )
            }
            _uiState.update { it.copy(isSaving = false) }
            onSaved(resolvedChapterId)
        }
    }

    class Factory(
        private val profileId: Long,
        private val initialTopicId: Long?,
        private val initialSubjectId: Long?,
        private val initialRawText: String,
        private val initialLanguageTag: String?,
        private val initialQuestionType: StudyQuestionType?,
        private val sourceType: String,
        private val studyStore: StudyContentStore,
        private val activeClassLabel: String? = null,
        private val asrEngine: AsrEngine? = null,
        private val voicePackStateFlow: StateFlow<VoicePackState>? = null,
        private val noisyRoomFilter: Boolean = false,
        private val openDictateInitially: Boolean = false,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = StudyReviewViewModel(
            profileId = profileId,
            initialTopicId = initialTopicId,
            initialSubjectId = initialSubjectId,
            initialRawText = initialRawText,
            initialLanguageTag = initialLanguageTag,
            initialQuestionType = initialQuestionType,
            sourceType = sourceType,
            studyStore = studyStore,
            activeClassLabel = activeClassLabel,
            asrEngine = asrEngine,
            voicePackStateFlow = voicePackStateFlow,
            noisyRoomFilter = noisyRoomFilter,
            openDictateInitially = openDictateInitially,
        ) as T
    }
}
