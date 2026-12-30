package com.bolbuddy

import com.bolbuddy.core.data.BookEntity
import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.PoemStore
import com.bolbuddy.core.data.StudyContentStore
import com.bolbuddy.core.data.StudyQuestionEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.domain.LessonGroup
import com.bolbuddy.core.domain.LessonSorter
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.SortedLesson
import com.bolbuddy.core.domain.SpokenLesson
import com.bolbuddy.core.domain.StudyQuestionDraft
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.AsrConfig
import com.bolbuddy.core.speech.AsrEngine
import com.bolbuddy.core.speech.AsrEvent
import com.bolbuddy.ocr.NormalizedBoundingBox
import com.bolbuddy.ocr.NormalizedCropRect
import com.bolbuddy.ocr.OcrLine
import com.bolbuddy.ocr.OcrLines
import com.bolbuddy.ocr.Photo
import com.bolbuddy.ocr.PdfReader
import com.bolbuddy.ocr.PhotoReader
import com.bolbuddy.ui.add.LessonSource
import com.bolbuddy.ui.add.LessonViewModel
import com.bolbuddy.ui.add.PdfViewModel
import com.bolbuddy.ui.add.PhotoStatus
import com.bolbuddy.ui.add.PhotoViewModel
import com.bolbuddy.ui.add.SpeakViewModel
import com.bolbuddy.voice.VoicePackState
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** From the photo or the voice to the saved lesson. What a text is made of is tested in LessonSorterTest. */
@OptIn(ExperimentalCoroutinesApi::class)
class AddLessonTest {
    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private val qa = StudyQuestionType.QA.name
    private val meaning = StudyQuestionType.WORD_MEANING.name
    private val dictation = StudyQuestionType.DICTATION.name
    private val blank = StudyQuestionType.FILL_BLANK.name

    // ---- Photo

    private fun line(text: String, top: Float) = OcrLine(text, NormalizedBoundingBox(0.1f, top, 0.9f, top + 0.04f))

    private class Reader(private val pages: Map<String, List<OcrLine>>) : PhotoReader {
        val opened = mutableListOf<Pair<String, Int>>()
        private var last = ""

        override suspend fun open(uri: String, turnedBy: Int): Photo {
            opened += uri to turnedBy
            check(uri != "broken")
            last = uri
            return Photo(null)
        }

        override suspend fun findLines(photo: Photo): List<OcrLine> = pages[last].orEmpty()
    }

    @Test
    fun `only the framed part of each photo is read, one photo after the other`() = runTest {
        val reader = Reader(mapOf("a" to listOf(line("Heading", 0.1f), line("First", 0.5f), line("Second", 0.6f)), "b" to listOf(line("Third", 0.3f))))
        val vm = PhotoViewModel(listOf("a", "b"), reader)
        assertEquals(PhotoStatus.LOOKING, vm.uiState.value.status)
        advanceUntilIdle()
        val framed = vm.uiState.value.area
        assertEquals(PhotoStatus.FOUND, vm.uiState.value.status)
        assertTrue(framed.top in 0.05f..0.1f && framed.bottom in 0.64f..0.7f)

        var pages: List<String>? = null
        vm.changeArea(NormalizedCropRect(0f, 0.4f, 1f, 1f))
        vm.readArea { pages = it }
        assertNull(pages)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.number)
        assertEquals(listOf("First\nSecond"), vm.textBefore())
        vm.readArea { pages = it }
        assertEquals(listOf("First\nSecond", "Third"), pages)

        assertTrue(vm.goBack())
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.number)
        assertFalse(vm.goBack())
        assertEquals(1, vm.uiState.value.let { reader.opened.count { it.first == "b" } })
    }

    @Test
    fun `a photo that is broken or empty says so, and turning reads it again`() = runTest {
        val broken = PhotoViewModel(listOf("broken"), Reader(emptyMap()))
        advanceUntilIdle()
        assertEquals(PhotoStatus.CANNOT_OPEN, broken.uiState.value.status)

        val reader = Reader(emptyMap())
        val empty = PhotoViewModel(listOf("a"), reader)
        advanceUntilIdle()
        assertEquals(PhotoStatus.NOTHING_FOUND, empty.uiState.value.status)
        repeat(4) {
            empty.turn()
            advanceUntilIdle()
        }
        assertEquals(listOf(0, 90, 180, 270, 0), reader.opened.map { it.second })
    }

    private fun pdf(pages: suspend () -> List<String>) = PdfViewModel(
        "pdf",
        object : PdfReader {
            override suspend fun pages(pdf: String) = pages()
            override suspend fun preview(page: String) = error("not looked at here")
        },
    )

    @Test
    fun `a few pages of a PDF are all wanted, of a long one at most ten are chosen, in the order of the file`() = runTest {
        val short = pdf { listOf("1", "2", "3") }
        advanceUntilIdle()
        short.toggle(1)
        assertEquals(listOf("1", "3"), short.uiState.value.chosenPages)

        val long = pdf { List(40) { "$it" } }
        advanceUntilIdle()
        assertTrue(long.uiState.value.chosen.isEmpty())
        (12 downTo 1).forEach(long::toggle)
        assertEquals((3..12).map { "$it" }, long.uiState.value.chosenPages)
        long.toggle(12)
        long.toggle(1)
        assertEquals(listOf("1") + (3..11).map { "$it" }, long.uiState.value.chosenPages)
    }

    @Test
    fun `a PDF that is damaged, locked or empty says so`() = runTest {
        val all = listOf(pdf { throw java.io.IOException() }, pdf { throw SecurityException() }, pdf { emptyList() })
        advanceUntilIdle()
        assertTrue(all.all { it.uiState.value.cannotOpen })
    }

    @Test
    fun `a page without writing can be left out`() = runTest {
        val vm = PhotoViewModel(listOf("broken", "empty", "b"), Reader(mapOf("b" to listOf(line("Third", 0.3f)))))
        var pages: List<String>? = null
        repeat(3) {
            advanceUntilIdle()
            vm.readArea { pages = it }
        }
        assertEquals(listOf("", "", "Third"), pages)
    }

    @Test
    fun `the Hindi reading is taken as soon as there is Hindi, and a poem is named after its first line`() {
        val hindi = listOf(OcrLine("  मछली   जल की रानी है ", null), OcrLine(" ", null))
        assertEquals(listOf("मछली जल की रानी है"), OcrLines.choose(listOf(OcrLine("garbled ###", null)), hindi).map { it.text })
        val english = listOf(OcrLine("Twinkle, twinkle, little star!", null))
        assertEquals(english, OcrLines.choose(english, listOf(OcrLine("Twinkle twinkle", null))))
        assertTrue(OcrLines.choose(emptyList(), emptyList()).isEmpty())
        assertNull(OcrLines.area(english))
        assertEquals("Twinkle, twinkle, little star", OcrLines.poemTitle("\nTwinkle, twinkle, little star!\nHow I wonder"))
        assertEquals("", OcrLines.poemTitle(""))
    }

    @Test
    fun `pieces beside each other are one line again, on a tilted photo too, but columns of text stay apart`() {
        fun piece(text: String, left: Float, right: Float, y: Float, tilt: Float = 0f) =
            OcrLine(text, NormalizedBoundingBox(left, y + tilt * left, right, y + tilt * right + 0.03f), tilt)

        for (tilt in listOf(0f, 0.06f, -0.06f)) {
            val lines = listOf(
                piece("1. The tree gives us,", 0.05f, 0.4f, 0.1f, tilt),
                piece("2. Birds build a", 0.05f, 0.3f, 0.15f, tilt),
                piece("3.", 0.05f, 0.07f, 0.2f, tilt),
                piece("-in summer.", 0.6f, 0.8f, 0.1f, tilt),
                piece("is the king.", 0.3f, 0.6f, 0.2f, tilt),
            )
            assertEquals("tilt $tilt", "1. The tree gives us\tin summer.\n2. Birds build a\n3.\tis the king.", OcrLines.text(lines, NormalizedCropRect.FULL))
            assertEquals("any order", OcrLines.text(lines, NormalizedCropRect.FULL), OcrLines.text(lines.reversed(), NormalizedCropRect.FULL))
            // Outside the frame nothing is read, not even the other half of a line.
            assertEquals("1. The tree gives us,\n2. Birds build a\n3.", OcrLines.text(lines, NormalizedCropRect(0f, 0f, 0.42f, 1f)))
        }
        // Long rests under each other look like a column, but their lines are numbered.
        val blanks = listOf("1. The tree gives us" to "shade in the summer.", "2." to "is the king of the jungle.", "3. We" to "water every single day.")
            .flatMapIndexed { i, (left, right) -> listOf(piece(left, 0.05f, 0.3f, 0.1f + i * 0.04f), piece(right, 0.4f, 0.7f, 0.1f + i * 0.04f)) }
        assertEquals("1. The tree gives us\tshade in the summer.\n2.\tis the king of the jungle.\n3. We\twater every single day.", OcrLines.text(blanks, NormalizedCropRect.FULL))
        val questions = listOf(piece("1. Who sleeps?", 0.05f, 0.3f, 0.1f), piece("2. Who runs?", 0.05f, 0.3f, 0.2f), piece("3. Who sings?", 0.5f, 0.8f, 0.1f))
        assertEquals("1. Who sleeps?\n2. Who runs?\n3. Who sings?", OcrLines.text(questions, NormalizedCropRect.FULL))
        val columns = listOf(0.05f to 1, 0.55f to 2).flatMap { (left, block) -> (0..2).map { piece("line $it of column $block", left, left + 0.4f, 0.1f + it * 0.04f) } }
        assertEquals(columns.joinToString("\n") { it.text }, OcrLines.text(columns, NormalizedCropRect.FULL))
    }

    // ---- Voice

    private class Ear : AsrEngine {
        override val events = MutableSharedFlow<AsrEvent>(extraBufferCapacity = 32)
        var config: AsrConfig? = null
        override suspend fun startListening(config: AsrConfig) {
            this.config = config
            events.emit(AsrEvent.Ready)
        }

        /** Words the engine still has to write down when the microphone closes. */
        var lastWords: String? = null
        override suspend fun stopListening() {
            lastWords?.let { events.emit(AsrEvent.FinalText(it)) }
            lastWords = null
            events.emit(AsrEvent.Stopped)
        }

        override fun release() = Unit
    }

    private fun TestScope.speaking(ear: Ear, language: String = "en", kind: String? = null) = SpeakViewModel(
        language, kind, ear, MutableStateFlow(VoicePackState(isLoading = false, englishStatus = ModelPackStatus.Ready(File("en")))), false,
    ).also { runCurrent() }

    @Test
    fun `what is said becomes a lesson, and the microphone rests when it is quiet`() = runTest {
        val ear = Ear()
        val vm = speaking(ear)
        vm.onMicTapped()
        runCurrent()
        assertTrue(vm.uiState.value.isListening)
        ear.events.emit(AsrEvent.FinalText("Question who lives in the tree"))
        ear.events.emit(AsrEvent.PartialText("answer the birds"))
        runCurrent()
        assertEquals(listOf("Question who lives in the tree", "answer the birds"), vm.uiState.value.everythingSaid)
        advanceTimeBy(21_000)
        assertFalse(vm.uiState.value.isListening)
        ear.events.emit(AsrEvent.FinalText("Answer the birds live there")) // the end of it arrives late
        runCurrent()

        fun lesson(): SortedLesson {
            var lesson: SortedLesson? = null
            vm.finish { lesson = it }
            runCurrent()
            return lesson!!
        }
        val group = lesson().groups.single()
        assertEquals(qa, group.kind)
        assertEquals("the birds live there", LessonSorter.items(qa, group.lines).single().answer)

        vm.chooseKind(dictation)
        assertEquals(listOf(dictation), lesson().groups.map { it.kind })
        vm.startAgain()
        runCurrent()
        assertTrue(vm.uiState.value.everythingSaid.isEmpty())
        assertEquals(dictation, vm.uiState.value.kind)
    }

    @Test
    fun `questions are said in turns, and late words stay in the turn they belong to`() = runTest {
        val ear = Ear()
        val vm = speaking(ear, kind = qa)
        fun state() = vm.uiState.value
        vm.onMicTapped()
        runCurrent()
        // A long rest inside a question does not begin the answer.
        ear.events.emit(AsrEvent.FinalText("What made Alice"))
        ear.events.emit(AsrEvent.FinalText("follow the white"))
        ear.lastWords = "rabbit"
        vm.nextTurn()
        vm.nextTurn() // a second tap while Mithu is still writing does nothing
        runCurrent()
        assertEquals(listOf("What made Alice follow the white rabbit"), state().turns)
        assertTrue(state().isAnswerTurn && state().isListening && state().everythingSaid.isEmpty())

        ear.events.emit(AsrEvent.FinalText("She was bored"))
        runCurrent()
        vm.sayTurnAgain()
        runCurrent()
        assertTrue(state().everythingSaid.isEmpty() && state().isAnswerTurn && !state().isListening)
        ear.events.emit(AsrEvent.FinalText("Out of curiosity"))
        runCurrent()
        vm.nextTurn()
        runCurrent()
        assertFalse("the microphone stays closed when it was closed", state().isListening)

        // Nothing said yet: back to the answer before.
        vm.sayTurnAgain()
        runCurrent()
        assertEquals(1, state().turns.size)

        vm.onMicTapped()
        runCurrent()
        ear.lastWords = "Out of curiosity and boredom"
        var lesson: SortedLesson? = null
        vm.finish { lesson = it }
        runCurrent()
        val group = lesson!!.groups.single()
        assertEquals(listOf("What made Alice follow the white rabbit?" to "Out of curiosity and boredom"), LessonSorter.items(qa, group.lines).map { it.prompt to it.answer })

        vm.chooseKind(dictation) // nothing said is lost
        assertEquals(listOf("What made Alice follow the white rabbit", "Out of curiosity and boredom"), state().everythingSaid)
        assertTrue(state().turns.isEmpty())
    }

    @Test
    fun `blanks are read all at once, and a missing word said after its sentence becomes the gap`() = runTest {
        val ear = Ear()
        val vm = speaking(ear, kind = blank)
        assertFalse(vm.uiState.value.isInTurns)
        vm.onMicTapped()
        runCurrent()
        ear.events.emit(AsrEvent.FinalText("The sun rises in the east."))
        ear.events.emit(AsrEvent.FinalText("East."))
        ear.events.emit(AsrEvent.FinalText("Water boils at 100 degrees."))
        runCurrent()
        var lesson: SortedLesson? = null
        vm.finish { lesson = it }
        runCurrent()
        val group = lesson!!.groups.single()
        assertEquals(blank, group.kind)
        assertEquals(
            listOf("The sun rises in the ____." to "East", "Water boils at 100 degrees." to ""),
            LessonSorter.items(blank, group.lines).map { it.prompt to it.answer },
        )
    }

    @Test
    fun `the language can be changed on the page, and what was said stays`() = runTest {
        val ear = Ear()
        val vm = speaking(ear, "hi", qa)
        vm.onMicTapped()
        runCurrent()
        assertTrue(vm.uiState.value.hasMicProblem) // no Hindi voice on this phone
        vm.chooseLanguage("en")
        vm.onMicTapped()
        runCurrent()
        assertEquals("en", ear.config?.languageCode)
        ear.events.emit(AsrEvent.FinalText("Who runs"))
        vm.chooseLanguage("hi")
        runCurrent()
        assertEquals(listOf("Who runs"), vm.uiState.value.everythingSaid)
        assertFalse(vm.uiState.value.isListening)
    }

    @Test
    fun `without the voice pack nothing starts`() = runTest {
        val ear = Ear()
        val vm = speaking(ear, "hi")
        vm.onMicTapped()
        runCurrent()
        assertNull(ear.config)
        assertTrue(vm.uiState.value.hasMicProblem)
    }

    // ---- "Is this right?"

    private val store = Store()
    private val poems = Poems()
    private fun TestScope.lesson(source: LessonSource) = LessonViewModel(1L, "Class 3", source, store, poems).also { advanceUntilIdle() }
    private fun new(text: String, topicId: Long? = 10L) = LessonSource.New(LessonSorter.sort(listOf(text)), LessonViewModel.SOURCE_CAMERA, topicId)

    @Test
    fun `a mixed page is saved in the chapter it was added from, each answer in its own language`() = runTest {
        val vm = lesson(new("Who sleeps?\nAns. The cat.\nbrave - बहादुर\nरवि - not afraid"))
        assertEquals(listOf(qa, meaning), vm.uiState.value.parts.map { it.kind })
        assertEquals(10L, vm.uiState.value.place?.chapter?.id)
        var savedIn: Long? = null
        vm.save { savedIn = it }
        advanceUntilIdle()
        assertEquals(10L, savedIn)
        assertEquals(listOf("en", "hi", "en"), store.questions.map { it.languageTag })
        assertEquals(setOf("CAMERA"), store.questions.map { it.sourceType }.toSet())
    }

    @Test
    fun `another kind reads the lines again, but never undoes a correction`() = runTest {
        val vm = lesson(new("cat, dog, sun"))
        assertTrue(vm.uiState.value.isUnsure)
        assertEquals(3, vm.uiState.value.parts.single().entries.size)
        vm.changeKind(0, PlanTarget.POEM)
        assertEquals("cat, dog, sun", vm.uiState.value.parts.single().entries.single().prompt)
        assertFalse(vm.uiState.value.isUnsure)
        vm.changeKind(0, dictation)
        val first = vm.uiState.value.parts.single().entries.first()
        vm.change(first.id, " cart ", "")
        vm.changeKind(0, meaning)
        assertEquals(listOf("cart", "dog", "sun"), vm.uiState.value.parts.single().entries.map { it.prompt })
        assertEquals(3, vm.uiState.value.incompleteCount) // they need a meaning now
        assertEquals(0, vm.uiState.value.readyCount)
    }

    @Test
    fun `questions without an answer are not saved, and left out lines can still be used`() = runTest {
        val vm = lesson(new("A. Answer these questions\nWho sleeps?\nWho runs?\nAns. The dog."))
        assertEquals(1, vm.uiState.value.readyCount)
        assertEquals(1, vm.uiState.value.incompleteCount)
        assertEquals(listOf("A. Answer these questions"), vm.uiState.value.leftOut)
        vm.useLeftOut()
        assertTrue(vm.uiState.value.leftOut.isEmpty())
        assertTrue(vm.uiState.value.parts.last().isUnsure)
        vm.save {}
        advanceUntilIdle()
        assertEquals(listOf("The dog."), store.questions.map { it.answerText })
    }

    @Test
    fun `a shared text has no place until one is chosen, and may open a new chapter`() = runTest {
        val vm = lesson(new("Twinkle twinkle little star\nHow I wonder what you are\nUp above the world so high\nLike a diamond in the sky", topicId = null))
        assertNull(vm.uiState.value.place)
        vm.save { error("saved nowhere") }
        advanceUntilIdle()
        assertTrue(poems.saved.isEmpty())
        // Only the books of this class, each with its chapters and a new one.
        assertEquals(listOf(2L to 10L, 2L to null), vm.uiState.value.places.map { it.subject.id to it.chapter?.id })
        vm.choosePlace(vm.uiState.value.places.last(), " Rhymes ")
        var savedIn: Long? = null
        vm.save { savedIn = it }
        advanceUntilIdle()
        assertEquals("Rhymes", store.topics.first { it.id == savedIn }.title)
        assertEquals("Twinkle twinkle little star", poems.saved.single().title)
        assertEquals(savedIn, poems.saved.single().topicId)
    }

    @Test
    fun `changing a saved chapter updates, removes and keeps, and adds nothing twice`() = runTest {
        store.saveStudyQuestions(10L, listOf("one", "two", "three").map { StudyQuestionDraft(it, "answer $it", StudyQuestionType.QA) }, "en", "MANUAL")
        val vm = lesson(LessonSource.SavedQuestions(10L))
        val (one, two, three) = vm.uiState.value.parts.single().entries
        assertFalse(vm.uiState.value.hasChanges)
        vm.change(one.id, "one", "better")
        vm.remove(two.id)
        vm.change(three.id, "three", "") // without an answer the old one stays
        vm.save {}
        advanceUntilIdle()
        assertEquals(listOf("one" to "better", "three" to "answer three"), store.questions.map { it.promptText to it.answerText })
    }

    @Test
    fun `a saved poem keeps its place and where it came from`() = runTest {
        poems.saved += PoemItemEntity(id = 7L, profileId = 1L, topicId = 10L, title = "Old", bodyText = "a\nb", languageTag = "en", sourceType = "GALLERY", updatedAtEpochMs = 1L)
        val vm = lesson(LessonSource.SavedPoem(7L))
        val poem = vm.uiState.value.parts.single().entries.single()
        vm.change(poem.id, "चंदा मामा\nदूर के", "New")
        vm.save {}
        advanceUntilIdle()
        val saved = poems.saved.single()
        assertEquals(listOf<Any?>(7L, "New", "hi", "GALLERY", 10L), listOf(saved.id, saved.title, saved.languageTag, saved.sourceType, saved.topicId))
    }

    @Test
    fun `a new chapter goes into the book chosen in a subject with several`() = runTest {
        store.books = listOf(BookEntity(20L, 2L, "Physics"), BookEntity(21L, 2L, "Chemistry"))
        val vm = lesson(LessonSource.New(SortedLesson(listOf(LessonGroup(dictation, listOf("atom"))), emptyList()), LessonViewModel.SOURCE_SPOKEN, null))
        val newOnes = vm.uiState.value.places.filter { it.subject.id == 2L && it.chapter == null }
        assertEquals(listOf("Physics", "Chemistry"), newOnes.map { it.book?.title })
        vm.choosePlace(newOnes.last(), "Atoms")
        vm.save {}
        advanceUntilIdle()
        assertEquals("Atoms" to 21L, store.topics.last().let { it.title to it.bookId })
        assertEquals(store.topics.last().id, store.questions.single().topicId)
    }

    @Test
    fun `when saving fails the lesson stays on the page`() = runTest {
        store.isFull = true
        val vm = lesson(LessonSource.New(SortedLesson(listOf(LessonGroup(dictation, listOf("cat"))), emptyList()), LessonViewModel.SOURCE_SPOKEN, 10L))
        vm.save { error("not saved") }
        advanceUntilIdle()
        assertTrue(vm.uiState.value.couldNotSave)
        assertFalse(vm.uiState.value.isSaving)
        assertEquals(1, vm.uiState.value.readyCount)
    }

    private class Store(private val unused: StudyContentStore = unused()) : StudyContentStore by unused {
        val topics = mutableListOf(Chapter(9L, 1L, "Old class"), Chapter(10L, 2L, "Plants"))
        val questions = mutableListOf<StudyQuestionEntity>()
        var books = emptyList<BookEntity>()
        var isFull = false
        private var nextId = 100L

        override suspend fun getSubjectsForProfile(profileId: Long) =
            listOf(SubjectEntity(1L, 1L, "English", "en", "Class 2"), SubjectEntity(2L, 1L, "Science", "en", "Class 3"))

        override suspend fun getChaptersOfKid(profileId: Long): List<Chapter> = topics
        override suspend fun getChapter(topicId: Long) = topics.firstOrNull { it.id == topicId }
        override suspend fun getBooksOf(subjectId: Long) = books.filter { it.subjectId == subjectId }
        override suspend fun ensureChapter(subjectId: Long, chapterTitle: String, bookId: Long?) =
            Chapter(nextId++, subjectId, chapterTitle, bookId ?: 0L).also { topics += it }
        override suspend fun getStudyQuestionsForTopic(topicId: Long, questionType: StudyQuestionType?) = questions.filter { it.topicId == topicId }
        override suspend fun saveStudyQuestions(
            topicId: Long,
            drafts: List<StudyQuestionDraft>,
            defaultLanguageTag: String,
            sourceType: String,
        ): Int {
            check(!isFull)
            drafts.forEach {
                questions += StudyQuestionEntity(nextId++, topicId, it.type.name, it.promptText, it.answerText, it.languageOverrideTag ?: defaultLanguageTag, sourceType, 1L)
            }
            return drafts.size
        }

        override suspend fun updateStudyQuestion(question: StudyQuestionEntity) = questions.replaceAll { if (it.id == question.id) question else it }
        override suspend fun deleteStudyQuestion(questionId: Long) {
            questions.removeAll { it.id == questionId }
        }
    }

    private class Poems(private val unused: PoemStore = unused()) : PoemStore by unused {
        val saved = mutableListOf<PoemItemEntity>()
        override suspend fun getPoemById(poemId: Long) = saved.firstOrNull { it.id == poemId }
        override suspend fun savePoem(profileId: Long, poemId: Long?, title: String, bodyText: String, languageTag: String, sourceType: String, topicId: Long?): Long {
            val id = poemId ?: 1L
            saved.removeAll { it.id == id }
            saved += PoemItemEntity(id = id, profileId = profileId, topicId = topicId, title = title, bodyText = bodyText, languageTag = languageTag, sourceType = sourceType, updatedAtEpochMs = 1L)
            return id
        }
    }

    private companion object {
        inline fun <reified T> unused(): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> error("${method.name} is not used here") } as T
    }

    @Test
    fun `a blank without its gap is not saved until a word is tapped or written as in the sentence`() = runTest {
        val vm = lesson(LessonSource.New(SpokenLesson.write(listOf("The sun rises in the east.", "Water boils at 100 degrees."), blank), LessonViewModel.SOURCE_SPOKEN, 10L))
        val (sun, water) = vm.uiState.value.parts.single().entries
        assertTrue(vm.uiState.value.parts.single().lacksGap(sun))
        assertEquals(0, vm.uiState.value.readyCount)

        val tapped = LessonSorter.gapChoices(sun.prompt).single { it.answer == "east" }
        vm.change(sun.id, tapped.prompt, tapped.answer)
        vm.change(water.id, water.prompt, "100") // written in the form
        assertEquals(
            listOf("The sun rises in the ____." to "east", "Water boils at ____ degrees." to "100"),
            vm.uiState.value.parts.single().entries.map { it.prompt to it.answer },
        )
        assertEquals(2, vm.uiState.value.readyCount)
    }
}
