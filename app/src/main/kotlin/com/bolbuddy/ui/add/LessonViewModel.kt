package com.bolbuddy.ui.add

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.core.data.BookEntity
import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.PoemStore
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.StudyContentStore
import com.bolbuddy.core.data.StudyQuestionEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.domain.LessonGroup
import com.bolbuddy.core.domain.LessonSorter
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.domain.SortedLesson
import com.bolbuddy.core.domain.StudyQuestionDraft
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.ocr.OcrLines
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What is opened on the page "Is this right?". */
sealed interface LessonSource {
    /** Something new. [topicId] is the chapter it was added from, if any. */
    data class New(val lesson: SortedLesson, val sourceType: String, val topicId: Long?) : LessonSource
    data class SavedQuestions(val topicId: Long) : LessonSource
    data class SavedPoem(val poemId: Long) : LessonSource
}

/** One thing to practise, as it will be saved. For a poem [prompt] is the poem and [answer] its title. */
data class LessonEntry(val id: Int, val prompt: String, val answer: String, val saved: StudyQuestionEntity? = null)

/** Things of one [kind]. [lines] are what they were read from, so that they can be read again as another kind. */
data class LessonPart(val kind: String, val lines: List<String>, val entries: List<LessonEntry>, val isUnsure: Boolean = false) {
    val isPoem: Boolean get() = kind == PlanTarget.POEM
    private val needsAnswer: Boolean get() = !isPoem && StudyQuestionType.fromStorage(kind).hasAnswer

    fun lacksAnswer(entry: LessonEntry): Boolean = needsAnswer && entry.answer.isBlank()

    /** A blank to fill whose gap could not be placed. Saved like this, the child would read the answer. */
    fun lacksGap(entry: LessonEntry): Boolean = kind == StudyQuestionType.FILL_BLANK.name && LessonSorter.GAP !in entry.prompt
    fun isReady(entry: LessonEntry): Boolean = entry.prompt.isNotBlank() && !lacksAnswer(entry) && !lacksGap(entry)
}

/** Where to save: a [chapter] of a book, or a new one when it is `null`. */
data class LessonPlace(val subject: SubjectEntity, val chapter: Chapter?, val book: BookEntity? = null)

data class LessonUiState(
    val isLoading: Boolean = true,
    /** Something saved earlier is being changed. */
    val isSaved: Boolean = false,
    val parts: List<LessonPart> = emptyList(),
    val leftOut: List<String> = emptyList(),
    val places: List<LessonPlace> = emptyList(),
    /** `null` until someone chooses. A shared text does not say which book it belongs to. */
    val place: LessonPlace? = null,
    val newChapterTitle: String = "",
    val hasChanges: Boolean = false,
    val isSaving: Boolean = false,
    val couldNotSave: Boolean = false,
) {
    val readyCount: Int get() = parts.sumOf { part -> part.entries.count(part::isReady) }
    val incompleteCount: Int get() = parts.sumOf { part -> part.entries.count { !part.isReady(it) } }
    val isUnsure: Boolean get() = parts.any { it.isUnsure }
}

/** Lets a person look through a lesson, correct it, and save it in a chapter. */
class LessonViewModel(
    private val profileId: Long,
    private val classLabel: String,
    private val source: LessonSource,
    private val studyStore: StudyContentStore,
    private val poemStore: PoemStore,
) : ViewModel() {
    private val _uiState = MutableStateFlow(LessonUiState(isSaved = source !is LessonSource.New))
    val uiState: StateFlow<LessonUiState> = _uiState.asStateFlow()

    private var nextId = 1
    private var savedQuestions: List<StudyQuestionEntity> = emptyList()

    init {
        viewModelScope.launch {
            val poem = (source as? LessonSource.SavedPoem)?.let { poemStore.getPoemById(it.poemId) }
            val topicId = when (source) {
                is LessonSource.New -> source.topicId
                is LessonSource.SavedQuestions -> source.topicId
                is LessonSource.SavedPoem -> poem?.topicId
            }
            val chapter = topicId?.let { studyStore.getChapter(it) }
            val subjects = studyStore.getSubjectsForProfile(profileId)
                .filter { it.classLabel.equals(classLabel, ignoreCase = true) || it.id == chapter?.subjectId }
                .ifEmpty { listOf(studyStore.ensureSubject(profileId, PracticeDataRepository.SUBJECT_ENGLISH, PoemTextNormalizer.LANG_ENGLISH)) }
            val chapters = studyStore.getChaptersOfKid(profileId).groupBy { it.subjectId }
            val places = subjects.flatMap { subject ->
                chapters[subject.id].orEmpty().map { LessonPlace(subject, it) } +
                    studyStore.getBooksOf(subject.id).map { LessonPlace(subject, chapter = null, it) }.ifEmpty { listOf(LessonPlace(subject, chapter = null)) }
            }
            val parts = when (source) {
                is LessonSource.New -> source.lesson.groups.map(::read)
                is LessonSource.SavedQuestions -> {
                    savedQuestions = studyStore.getStudyQuestionsForTopic(source.topicId)
                    savedQuestions.groupBy { it.questionType }.map { (kind, questions) ->
                        LessonPart(kind, emptyList(), questions.map { LessonEntry(nextId++, it.promptText, it.answerText, saved = it) })
                    }
                }
                is LessonSource.SavedPoem -> listOfNotNull(poem).map { LessonPart(PlanTarget.POEM, emptyList(), listOf(LessonEntry(nextId++, it.bodyText, it.title))) }
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    parts = parts,
                    leftOut = (source as? LessonSource.New)?.lesson?.leftOut.orEmpty(),
                    places = places,
                    place = places.firstOrNull { place -> place.chapter != null && place.chapter.id == chapter?.id },
                )
            }
        }
    }

    private fun read(group: LessonGroup): LessonPart = LessonPart(
        kind = group.kind,
        lines = group.lines,
        entries = LessonSorter.items(group.kind, group.lines).map { item ->
            LessonEntry(nextId++, item.prompt, if (group.kind == PlanTarget.POEM) OcrLines.poemTitle(item.prompt) else item.answer)
        },
        isUnsure = group.isUnsure,
    )

    private fun changeParts(change: (List<LessonPart>) -> List<LessonPart>) =
        _uiState.update { state -> state.copy(parts = change(state.parts).filter { it.entries.isNotEmpty() }, hasChanges = true, couldNotSave = false) }

    /** Reads the lines of a part again as another kind. Without lines, or after a correction, the texts themselves stay. */
    fun changeKind(index: Int, kind: String) = changeParts { parts ->
        parts.mapIndexed { i, part ->
            when {
                i != index -> part
                part.kind == kind -> part.copy(isUnsure = false)
                part.lines.isNotEmpty() -> read(LessonGroup(kind, part.lines)).let { again ->
                    if (again.entries.isEmpty()) part.copy(kind = kind, isUnsure = false) else again
                }
                else -> part.copy(kind = kind)
            }
        }
    }

    fun change(id: Int, prompt: String, answer: String) = changeParts { parts ->
        parts.map { part ->
            if (part.entries.none { it.id == id }) return@map part
            part.copy(
                lines = emptyList(), // reading them again would undo this correction
                isUnsure = false,
                entries = part.entries.map {
                    if (it.id != id) return@map it
                    val sentence = if (part.kind == StudyQuestionType.FILL_BLANK.name) LessonSorter.withGap(prompt.trim(), answer.trim()) else prompt.trim()
                    it.copy(prompt = sentence, answer = answer.trim())
                },
            )
        }
    }

    fun remove(id: Int) = changeParts { parts ->
        parts.map { part -> if (part.entries.any { it.id == id }) part.copy(lines = emptyList(), entries = part.entries.filter { it.id != id }) else part }
    }

    /** For lines that were left out but are something to practise after all. */
    fun useLeftOut() {
        val lines = _uiState.value.leftOut
        _uiState.update { it.copy(leftOut = emptyList()) }
        changeParts { it + read(LessonGroup(StudyQuestionType.QA.name, lines, isUnsure = true)) }
    }

    fun choosePlace(place: LessonPlace, newChapterTitle: String = "") =
        _uiState.update { it.copy(place = place, newChapterTitle = newChapterTitle.trim(), couldNotSave = false) }

    /** Saves what is complete. [onSaved] gets the chapter. */
    fun save(onSaved: (topicId: Long) -> Unit) {
        val state = _uiState.value
        val place = state.place ?: return
        if (state.isSaving) return
        _uiState.update { it.copy(isSaving = true, couldNotSave = false) }
        viewModelScope.launch {
            try {
                val chapter = place.chapter ?: studyStore.ensureChapter(place.subject.id, state.newChapterTitle, place.book?.id)
                state.parts.forEach { part ->
                    val ready = part.entries.filter(part::isReady)
                    if (part.isPoem) ready.forEach { savePoem(it, chapter.id) } else saveQuestions(part.kind, ready, chapter.id, place.subject.languageTag)
                }
                // What was taken off the page. A question that only lost its answer stays as it was.
                val kept = state.parts.flatMap { it.entries }.mapNotNull { it.saved?.id }.toSet()
                savedQuestions.filter { it.id !in kept }.forEach { studyStore.deleteStudyQuestion(it.id) }
                onSaved(chapter.id)
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false, couldNotSave = true) }
            }
        }
    }

    private suspend fun savePoem(poem: LessonEntry, topicId: Long) {
        val body = PoemTextNormalizer.splitPoemLines(poem.prompt).joinToString("\n")
        val saved = (source as? LessonSource.SavedPoem)?.let { poemStore.getPoemById(it.poemId) }
        poemStore.savePoem(
            profileId = profileId,
            poemId = saved?.id,
            title = poem.answer.ifBlank { OcrLines.poemTitle(body) },
            bodyText = body,
            languageTag = PoemTextNormalizer.detectLanguageTag(body),
            sourceType = saved?.sourceType ?: newSourceType,
            topicId = topicId,
        )
    }

    private suspend fun saveQuestions(kind: String, entries: List<LessonEntry>, topicId: Long, subjectLanguage: String) {
        entries.forEach { entry ->
            val saved = entry.saved ?: return@forEach
            val isSameText = saved.promptText == entry.prompt && saved.answerText == entry.answer
            val changed = saved.copy(
                topicId = topicId,
                questionType = kind,
                promptText = entry.prompt,
                answerText = entry.answer,
                languageTag = if (isSameText) saved.languageTag else languageOf(entry, subjectLanguage),
            )
            if (changed != saved) studyStore.updateStudyQuestion(changed)
        }
        val new = entries.filter { it.saved == null }.map {
            StudyQuestionDraft(it.prompt, it.answer, StudyQuestionType.fromStorage(kind), languageOverrideTag = languageOf(it, subjectLanguage))
        }
        if (new.isNotEmpty()) studyStore.saveStudyQuestions(topicId, new, subjectLanguage, newSourceType)
    }

    private val newSourceType: String get() = (source as? LessonSource.New)?.sourceType ?: SOURCE_TYPED

    /** The language the child answers in: a Hindi meaning in the English book is said in Hindi. */
    private fun languageOf(entry: LessonEntry, subjectLanguage: String): String {
        val text = entry.answer.ifBlank { entry.prompt }
        return if (text.any(Char::isLetter)) PoemTextNormalizer.detectLanguageTag(text) else subjectLanguage
    }

    class Factory(
        private val profileId: Long,
        private val classLabel: String,
        private val source: LessonSource,
        private val studyStore: StudyContentStore,
        private val poemStore: PoemStore,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = LessonViewModel(profileId, classLabel, source, studyStore, poemStore) as T
    }

    companion object {
        /** Saved with every question to know where it came from. */
        const val SOURCE_CAMERA = "CAMERA"
        const val SOURCE_GALLERY = "GALLERY"
        const val SOURCE_PDF = "PDF"
        const val SOURCE_SHARED = "SHARE"
        const val SOURCE_SPOKEN = "VOICE_DICTATE"
        const val SOURCE_TYPED = "MANUAL"
    }
}
