package com.bolbuddy.core.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bolbuddy.core.domain.LittleKind
import com.bolbuddy.core.domain.MissedPart
import com.bolbuddy.core.domain.MistakeType
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.PoemMistake
import com.bolbuddy.core.domain.PoemSessionSummary
import com.bolbuddy.core.domain.PracticeDay
import com.bolbuddy.core.domain.QuizQuestionStatus
import com.bolbuddy.core.domain.StudyMistake
import com.bolbuddy.core.domain.StudyQuestionDraft
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizEngine
import com.bolbuddy.core.domain.StudyQuizItem
import com.bolbuddy.core.domain.StudyQuizSummary
import com.bolbuddy.core.domain.TableMistake
import com.bolbuddy.core.domain.TableSessionSummary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BolBuddyDatabaseTest {

    private lateinit var db: BolBuddyDatabase
    private lateinit var repository: PracticeDataRepository
    private var nowMs = 1_700_000_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BolBuddyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = PracticeDataRepository(db, clockMs = { nowMs++ })
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun seedsDefaultProfileAndRecordsSessionMistakes() = runTest {
        val profile = repository.ensureDefaultProfile(defaultName = "Aarav")
        assertEquals("Aarav", profile.name)
        assertTrue(profile.isDefault)

        val subjects = db.syllabusDao().observeSubjects(profile.id).first()
        assertEquals(listOf("Maths", "English", "Hindi"), subjects.map { it.name })

        // A round without a mistake
        val cleanSummary = TableSessionSummary(
            tableNumber = 2,
            totalSteps = 10,
            stepsCompletedCount = 10,
            redCount = 0,
            mistakes = emptyList(),
            starsEarned = 3,
        )
        repository.saveTableSummary(profile.id, cleanSummary)


        // One mistake is kept
        val dirtySummary = TableSessionSummary(
            tableNumber = 5,
            totalSteps = 10,
            stepsCompletedCount = 10,
            redCount = 1,
            mistakes = listOf(
                TableMistake(
                    stepIndex = 2,
                    expectedEquation = "5 × 3 = 15",
                    heardText = "5 × 3 = 16",
                    type = MistakeType.WRONG_ANSWER,
                ),
            ),
            starsEarned = 2,
        )
        repository.saveTableSummary(profile.id, dirtySummary)


        val five = repository.observeTableReport(profile.id, 5).first()
        assertEquals(listOf(90), five.tries.map { it.percent })
        assertEquals(listOf(MissedPart("5 × 3 = 15", 1)), five.missed)
    }

    @Test
    fun shelfCountsOnlyTheAskedClassAndKidAndKnowsLearntChapters() = runTest {
        val aarav = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val meera = repository.createProfile(name = "Meera", initialClass = "Class 4")
        val english = repository.ensureSubjectForClass(aarav.id, "Class 4", "English", "en")
        val learnt = repository.ensureChapter(english.id, "The Kind Potter")
        val weak = repository.ensureChapter(english.id, "The Banyan Tree")
        repository.ensureChapter(english.id, "Not started")
        val oldEnglish = repository.ensureSubjectForClass(aarav.id, "Class 3", "English", "en")
        repository.ensureChapter(oldEnglish.id, "Old chapter")
        for (chapter in listOf(learnt, weak)) addQuestions(chapter.id, *Array(5) { StudyQuestionType.QA })
        val easy = repository.getStudyQuestionsForTopic(learnt.id)
        val hard = repository.getStudyQuestionsForTopic(weak.id)
        answer(aarav.id, learnt.id, *easy.mapIndexed { index, question -> question to if (index == 0) 0 else 100 }.toTypedArray())
        answer(aarav.id, weak.id, *hard.map { it to 0 }.toTypedArray())
        answer(aarav.id, weak.id, hard.first() to 100) // a perfect round with one question is not a learnt chapter

        val shelf = repository.observeBooks(aarav.id, "Class 4").first().associateBy { it.subject.name }
        assertEquals(setOf("Maths", "English", "Hindi"), shelf.keys)
        assertEquals(3, shelf.getValue("English").chapterCount)
        assertEquals(1, shelf.getValue("English").learntChapterCount)
        assertEquals(0, shelf.getValue("Maths").chapterCount)
        assertEquals(1, repository.observeBooks(aarav.id, "Class 3").first().sumOf { it.chapterCount })
        assertEquals(0, repository.observeBooks(meera.id, "Class 4").first().sumOf { it.chapterCount })
        assertTrue(repository.observeBooks(aarav.id, "Class 9").first().isEmpty())
    }

    @Test
    fun nextLessonsSkipEmptyChaptersAndPutTheMostNeglectedFirst() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val english = repository.ensureSubjectForClass(kid.id, "Class 4", "English", "en")
        val older = repository.ensureChapter(english.id, "Practised long ago")
        val recent = repository.ensureChapter(english.id, "Practised just now")
        val poemOnly = repository.ensureChapter(english.id, "Only a poem")
        repository.ensureChapter(english.id, "Nothing inside")
        addQuestions(older.id, StudyQuestionType.QA, StudyQuestionType.QA)
        addQuestions(recent.id, StudyQuestionType.QA, StudyQuestionType.WORD_MEANING)
        repository.savePoem(kid.id, null, "Rain", "Rain on the green grass", "en", "MANUAL", poemOnly.id)
        practise(kid.id, older.id, percent = 55)
        practise(kid.id, recent.id, percent = 90)

        val lessons = repository.observeNextLessons(kid.id, "Class 4", limit = 5).first()
        assertEquals(listOf(poemOnly.id, older.id, recent.id), lessons.map { it.topicId })
        assertEquals(listOf(0, 2, 2), lessons.map { it.questionCount })
        assertEquals(listOf(null, "QA", null), lessons.map { it.onlyQuestionType })
        assertEquals(listOf(null, 55, 90), lessons.map { it.lastAccuracyPercent })
        assertEquals(1, repository.observeNextLessons(kid.id, "Class 4", limit = 1).first().size)
        assertTrue(repository.observeNextLessons(kid.id, "Class 3", limit = 5).first().isEmpty())
    }

    @Test
    fun eachPictureTopicHasItsOwnRoundsInEachLanguage() = runTest {
        val kid = repository.createProfile(name = "Meera", initialClass = "KG")
        val other = repository.createProfile(name = "Aarav", initialClass = "KG")
        repeat(2) { repository.saveLittleRound(kid.id, LittleKind.WORDS, "en", heardCount = 3, topicId = "fruits") }
        repository.saveLittleRound(kid.id, LittleKind.WORDS, "hi", heardCount = 1, topicId = "fruits")
        repository.saveLittleRound(kid.id, LittleKind.WORDS, "en", heardCount = 2, topicId = "birds")
        repository.saveLittleRound(other.id, LittleKind.WORDS, "en", heardCount = 2, topicId = "animals")

        assertEquals(mapOf("fruits" to 2, "birds" to 1), repository.observeTopicRounds(kid.id, "en").first())
        assertEquals(mapOf("fruits" to 1), repository.observeTopicRounds(kid.id, "hi").first())
        assertEquals(2, repository.countLittleRounds(kid.id, LittleKind.WORDS, "en", "fruits"))
        assertEquals(0, repository.countLittleRounds(kid.id, LittleKind.WORDS, "en", "animals"))
    }

    @Test
    fun pictureRoundsAreCountedByKindLanguageAndDayAndLowerNoReport() = runTest {
        val kid = repository.createProfile(name = "Meera", initialClass = "KG")
        val other = repository.createProfile(name = "Aarav", initialClass = "KG")
        repository.saveLittleRound(kid.id, LittleKind.WORDS, "hi", heardCount = 1)
        repository.saveLittleRound(kid.id, LittleKind.WORDS, "en", heardCount = 3)
        repository.saveLittleRound(kid.id, LittleKind.NUMBERS, "en", heardCount = 2)
        repository.saveLittleRound(other.id, LittleKind.WORDS, "en", heardCount = 3)

        assertEquals(1, repository.countLittleRounds(kid.id, LittleKind.WORDS, "en"))
        assertEquals(1, repository.countLittleRounds(kid.id, LittleKind.WORDS, "hi"))
        assertEquals(0, repository.countLittleRounds(kid.id, LittleKind.LETTERS, "en"))
        assertEquals("rounds from before there were topics", emptyMap<String, Int>(), repository.observeTopicRounds(kid.id, "en").first())
        val day = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate()
        assertEquals(3, repository.observeLittleStars(kid.id, day).first())
        assertEquals(0, repository.observeLittleStars(kid.id, day.plusDays(1)).first())
        assertNull(repository.observeSessionToFix(kid.id).first())

        val practised = db.reportDao().observePracticeDays(kid.id, "KG", listOf("TABLES")).first()
        val names = db.syllabusDao().observeSubjects(kid.id).first().associate { it.id to it.name }
        assertEquals(mapOf("Hindi" to 1, "English" to 3, "Maths" to 2), practised.associate { names[it.subjectId] to it.answers })
        assertTrue("words that were not heard are no mistakes", practised.all { it.points == it.answers * 100 })
    }

    @Test
    fun masteredTablesNeverExpireAndFixedMistakesStopShowing() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        assertNull(repository.observeSessionToFix(kid.id).first())
        sayTable(kid.id, table = 7, mistakes = 0)
        sayTable(kid.id, table = 8, mistakes = 2)
        repeat(210) { sayTable(kid.id, table = 9, mistakes = 1) }

        assertEquals(setOf(7), repository.observeMasteredTables(kid.id).first())
        assertEquals("Table of 9", repository.observeSessionToFix(kid.id).first()?.targetLabel)
        sayTable(kid.id, table = 9, mistakes = 0)
        assertEquals("Table of 8", repository.observeSessionToFix(kid.id).first()?.targetLabel)
        sayTable(kid.id, table = 8, mistakes = 0)
        assertNull(repository.observeSessionToFix(kid.id).first())
        assertEquals(setOf(7, 8, 9), repository.observeMasteredTables(kid.id).first())
    }

    @Test
    fun aChapterCountsAsLearntFromTheNewestAnswerToEachQuestion() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val english = repository.ensureSubjectForClass(kid.id, "Class 4", "English", "en")
        val chapter = repository.ensureChapter(english.id, "The Banyan Tree")
        val empty = repository.ensureChapter(english.id, "Night at the Station")
        addQuestions(chapter.id, StudyQuestionType.QA, StudyQuestionType.QA, StudyQuestionType.WORD_MEANING)
        val poemId = repository.savePoem(kid.id, null, "Rain", "Rain on the green grass", "en", "MANUAL", chapter.id)
        val (first, second, word) = repository.getStudyQuestionsForTopic(chapter.id)

        assertEquals(listOf(null, null), repository.observeChapters(english.id).first().map { it.learntPercent })

        answer(kid.id, chapter.id, first to 90, second to 30, word to 0)
        var line = repository.observeChapters(english.id).first().first()
        assertEquals(4, line.itemCount)
        assertEquals(25, line.learntPercent)
        assertEquals(1, line.practiceCount)
        // A lesson that may end early begins with what is not known: wrong ones first, the known one last.
        assertEquals(listOf(second, word, first).map { it.id }, repository.getWeakestQuestionsFirst(chapter.id).map { it.id })
        assertEquals(listOf(second, first).map { it.id }, repository.getWeakestQuestionsFirst(chapter.id, StudyQuestionType.QA).map { it.id })
        var questions = repository.observeQuestionGroups(chapter.id).first().associateBy { it.questionType }
        assertEquals(60, questions.getValue("QA").averageMatchPercent)
        assertEquals(1, questions.getValue("QA").learntCount)

        // Repeating only the missed ones must not make the rest count as learnt or forgotten.
        answer(kid.id, chapter.id, second to 85)
        line = repository.observeChapters(english.id).first().first()
        assertEquals(50, line.learntPercent)
        assertEquals(2, line.practiceCount)
        questions = repository.observeQuestionGroups(chapter.id).first().associateBy { it.questionType }
        assertEquals(88, questions.getValue("QA").averageMatchPercent)
        assertEquals(0, questions.getValue("WORD_MEANING").learntCount)
        assertEquals(1, questions.getValue("WORD_MEANING").triedCount)

        assertNull(repository.observePoemsInChapter(chapter.id).first().single().lastAccuracyPercent)
        repository.savePoemSummary(kid.id, PoemSessionSummary("Rain", "en", 1, 1, 1, 0, emptyList(), 3), chapter.id)
        assertEquals(100, repository.observePoemsInChapter(chapter.id).first().single().lastAccuracyPercent)
        assertEquals(75, repository.observeChapters(english.id).first().first().learntPercent)

        // Forgetting shows too.
        answer(kid.id, chapter.id, first to 10)
        assertEquals(50, repository.observeChapters(english.id).first().first().learntPercent)
        assertNull(repository.observeChapters(english.id).first().last().lastPractisedAtEpochMs)

        assertNull(repository.findOnlyPoem(chapter.id)) // it has questions, so the poem is not all there is
        assertNull(repository.findOnlyPoem(empty.id))
        repository.getStudyQuestionsForTopic(chapter.id).forEach { repository.deleteStudyQuestion(it.id) }
        assertEquals(poemId, repository.findOnlyPoem(chapter.id))
    }

    @Test
    fun aMixAsksFromAllChaptersOfOneBookAndIsSavedUnderTheBook() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val english = repository.ensureSubjectForClass(kid.id, "Class 4", "English", "en")
        val hindi = repository.ensureSubjectForClass(kid.id, "Class 4", "Hindi", "hi")
        val chapters = List(3) { repository.ensureChapter(english.id, "Chapter $it") }
        chapters.forEach { addQuestions(it.id, StudyQuestionType.QA, StudyQuestionType.FILL_BLANK) }
        addQuestions(repository.ensureChapter(hindi.id, "Other book").id, StudyQuestionType.QA)

        val mix = repository.getMixedQuestions(english.id, bookId = null, limit = 10)
        assertEquals(chapters.map { it.id }.toSet(), mix.map { it.topicId }.toSet())
        assertEquals(6, mix.distinctBy { it.id }.size)
        assertEquals(4, repository.getMixedQuestions(english.id, bookId = null, limit = 4).size)

        // One question is deleted before the result is saved: the others are still kept.
        repository.deleteStudyQuestion(mix.first().id)
        answer(kid.id, topicId = null, *mix.map { it to 100 }.toTypedArray(), subjectId = english.id)
        val practised = repository.observePracticeDays(kid.id, "Class 4").first().single()
        assertEquals(english.id to 5, practised.subjectId to practised.answers)
        assertEquals(5, repository.observeChapters(english.id).first().sumOf { it.learntCount })
    }

    @Test
    fun dictationWordsAreStoredOnceCountedInTheirChapterAndLeftOutOfAMix() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val english = repository.ensureSubjectForClass(kid.id, "Class 4", "English", "en")
        val chapter = repository.ensureChapter(english.id, "The Banyan Tree")
        addQuestions(chapter.id, StudyQuestionType.QA)
        val drafts = listOf("branch", " shelter ", "").map { StudyQuestionDraft(it, "", StudyQuestionType.DICTATION) }
        assertEquals(2, repository.saveStudyQuestions(chapter.id, drafts, "en", "MANUAL"))

        val words = repository.getStudyQuestionsForTopic(chapter.id, StudyQuestionType.DICTATION)
        assertEquals(listOf("branch" to "", "shelter" to ""), words.map { it.promptText to it.answerText })
        assertEquals(listOf("QA"), repository.getMixedQuestions(english.id, bookId = null, limit = 10).map { it.questionType })

        val items = words.map { StudyQuizItem(id = it.id, type = StudyQuestionType.DICTATION, promptText = it.promptText, expectedAnswer = it.promptText) }
        val engine = StudyQuizEngine("English", chapter.title, items = items)
        engine.onTranscript("branch", isFinal = true)
        engine.onTranscript("sheltar", isFinal = true)
        repository.saveStudySummary(kid.id, engine.finish().summary!!, chapter.id)
        val tries = db.reportDao().observeQuestionTries(chapter.id, limit = 7).first()
        assertEquals(listOf("branch" to true, "sheltar" to false), tries.map { it.heardText to it.isCorrect })
        val group = repository.observeQuestionGroups(chapter.id).first().single { it.questionType == "DICTATION" }
        assertEquals(listOf(2, 2, 1), listOf(group.itemCount, group.triedCount, group.learntCount))
    }

    @Test
    fun deletingAChapterDeletesEverythingInItButKeepsTheHistory() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val english = repository.ensureSubjectForClass(kid.id, "Class 4", "English", "en")
        val chapter = repository.ensureChapter(english.id, "The Banyan Tree")
        addQuestions(chapter.id, StudyQuestionType.QA)
        repository.savePoem(kid.id, null, "Rain", "Rain on the green grass", "en", "MANUAL", chapter.id)
        answer(kid.id, chapter.id, repository.getStudyQuestionsForTopic(chapter.id).single() to 100)

        repository.deleteChapter(chapter.id)

        assertTrue(repository.observeChapters(english.id).first().isEmpty())
        assertTrue(repository.observePoems(kid.id).first().isEmpty())
        assertEquals(1, repository.observePracticeDays(kid.id, "Class 4").first().single().lessons)
    }

    @Test
    fun aSubjectAndAChapterGetNewNamesAndKeepTheirWork() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val science = repository.ensureSubjectForClass(kid.id, "Class 4", "Sience", "hi")
        val chapter = repository.ensureChapter(science.id, "Plnts")
        addQuestions(chapter.id, StudyQuestionType.QA)
        answer(kid.id, chapter.id, repository.getStudyQuestionsForTopic(chapter.id).single() to 100)

        repository.renameSubject(science.id, " Science ")
        repository.renameChapter(chapter.id, " Plants ")

        val renamed = repository.getSubjectsForProfile(kid.id).single { it.id == science.id }
        assertEquals("Science" to "hi", renamed.name to renamed.languageTag)
        val summary = repository.observeChapters(science.id).first().single()
        assertEquals("Plants" to 1, summary.title to summary.learntCount)
        repository.renameSubject(science.id, "English 2")
        repository.deleteSubject(repository.getSubjectsForProfile(kid.id).single { it.name == "English" }.id)
        repository.renameSubject(science.id, "English")
        assertEquals("en", repository.getSubjectsForProfile(kid.id).single { it.id == science.id }.languageTag)
    }

    @Test
    fun deletingASubjectDeletesItsWorkButNotTheTablesOrTheOtherSubjects() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val subjects = repository.getSubjectsForProfile(kid.id)
        val maths = subjects.single { it.name == "Maths" }
        val english = subjects.single { it.name == "English" }
        val chapters = listOf(maths, english).map { repository.ensureChapter(it.id, "One") }
        chapters.forEach { chapter ->
            addQuestions(chapter.id, StudyQuestionType.QA)
            repository.savePoem(kid.id, null, "Rain ${chapter.id}", "Rain on the green grass", "en", "MANUAL", chapter.id)
            answer(kid.id, chapter.id, repository.getStudyQuestionsForTopic(chapter.id).single() to 40)
        }
        repository.saveExam(ExamEntity(subjectId = maths.id, epochDay = 20_000), emptySet())
        sayTable(kid.id, table = 7, mistakes = 0)

        repository.deleteSubject(maths.id)

        assertEquals(setOf("English", "Hindi"), repository.getSubjectsForProfile(kid.id).map { it.name }.toSet())
        assertEquals(listOf(chapters[1].id), repository.observePoems(kid.id).first().map { it.topicId })
        assertEquals(setOf(7), repository.observeMasteredTables(kid.id).first())
        val practice = repository.observePracticeDays(kid.id, "Class 4").first()
        assertEquals(mapOf<Long?, Int>(null to 1, english.id to 1), practice.associate { it.subjectId to it.lessons })
        assertEquals(chapters[1].id, repository.observeSessionToFix(kid.id).first()?.topicId)
        db.query("SELECT (SELECT COUNT(*) FROM exams) + (SELECT COUNT(*) FROM practice_sessions WHERE subjectId = ${maths.id})", null).use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
    }

    @Test
    fun aReportAddsUpPracticeByDayAndBookInOneClass() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val english = repository.ensureSubjectForClass(kid.id, "Class 4", "English", "en")
        val oldEnglish = repository.ensureSubjectForClass(kid.id, "Class 3", "English", "en")
        val chapter = repository.ensureChapter(english.id, "The Banyan Tree")
        val oldChapter = repository.ensureChapter(oldEnglish.id, "Old chapter")
        for (topic in listOf(chapter, oldChapter)) addQuestions(topic.id, *Array(3) { StudyQuestionType.QA })
        val questions = repository.getStudyQuestionsForTopic(chapter.id)
        val monday = LocalDate.of(2026, 1, 12)

        nowMs = noon(monday)
        answer(kid.id, chapter.id, questions[0] to 100, questions[1] to 100, questions[2] to 0) // 66%
        answer(kid.id, chapter.id, questions[2] to 100)
        answer(kid.id, oldChapter.id, repository.getStudyQuestionsForTopic(oldChapter.id).first() to 0)
        sayTable(kid.id, table = 7, mistakes = 2)
        nowMs = noon(monday.plusDays(1))
        sayTable(kid.id, table = 7, mistakes = 0)

        assertEquals(
            setOf(
                PracticeDay(monday.toEpochDay(), english.id, lessons = 2, answers = 4, points = 66 * 3 + 100),
                PracticeDay(monday.toEpochDay(), null, lessons = 1, answers = 10, points = 800),
                PracticeDay(monday.plusDays(1).toEpochDay(), null, lessons = 1, answers = 10, points = 1000),
            ),
            repository.observePracticeDays(kid.id, "Class 4").first().toSet(),
        )
        assertEquals(setOf(null, oldEnglish.id), repository.observePracticeDays(kid.id, "Class 3").first().map { it.subjectId }.toSet())
        val other = repository.createProfile(name = "Meera", initialClass = "Class 4")
        assertTrue(repository.observePracticeDays(other.id, "Class 4").first().isEmpty())
    }

    @Test
    fun aBookReportShowsWhatChangedSinceTheFirstDayOfThePeriod() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val english = repository.ensureSubjectForClass(kid.id, "Class 4", "English", "en")
        val chapter = repository.ensureChapter(english.id, "The Banyan Tree")
        val newChapter = repository.ensureChapter(english.id, "A Letter to Nani")
        repository.ensureChapter(english.id, "Nothing in it")
        addQuestions(chapter.id, StudyQuestionType.QA, StudyQuestionType.QA, StudyQuestionType.WORD_MEANING)
        addQuestions(newChapter.id, StudyQuestionType.FILL_BLANK)
        repository.savePoem(kid.id, null, "Rain", "Rain on the green grass", "en", "MANUAL", chapter.id)
        val (first, second, word) = repository.getStudyQuestionsForTopic(chapter.id)
        val monday = LocalDate.of(2026, 1, 12)
        fun report(subjectId: Long?, from: LocalDate?) = repository.observeBookReport(kid.id, subjectId, from)

        nowMs = noon(monday.minusDays(1))
        answer(kid.id, chapter.id, first to 100, second to 40, word to 100)
        sayTable(kid.id, table = 7, mistakes = 6)
        nowMs = noon(monday)
        answer(kid.id, chapter.id, second to 90, word to 0)
        repository.savePoemSummary(kid.id, PoemSessionSummary("Rain", "en", 1, 1, 1, 0, emptyList(), 3), chapter.id)
        sayTable(kid.id, table = 7, mistakes = 1)
        sayTable(kid.id, table = 12, mistakes = 0)

        val week = report(english.id, monday).first()
        assertEquals(listOf("The Banyan Tree", "A Letter to Nani"), week.parts.map { it.title })
        assertEquals(listOf(75, 50, 1), week.parts.first().run { listOf(percent, percentBefore, leftToLearn) })
        assertEquals(listOf(null, 0, 1), week.parts.last().run { listOf(percent, percentBefore, leftToLearn) })
        assertEquals(
            setOf(KindScore("QA", 1, 1, 90), KindScore("WORD_MEANING", 1, 0, 0), KindScore("POEMS", 1, 1, null)),
            week.kinds.toSet(),
        )
        // From the beginning there is nothing before. From tomorrow, everything is.
        assertEquals(listOf(null, null), report(english.id, null).first().parts.map { it.percentBefore })
        assertEquals(3, report(english.id, null).first().kinds.single { it.kind == "QA" }.answers)
        val tomorrow = report(english.id, monday.plusDays(1)).first()
        assertEquals(75 to 75, tomorrow.parts.first().run { percent to percentBefore })
        assertTrue(tomorrow.kinds.isEmpty())

        val tables = report(null, monday).first()
        assertEquals(listOf(7, 12), tables.parts.map { it.target.tableNumber })
        assertEquals(listOf(90 to 40, 100 to 0), tables.parts.map { it.percent to it.percentBefore })
        assertEquals(listOf(KindScore("TABLES", 20, 19, null)), tables.kinds)
    }

    @Test
    fun aChapterReportShowsTheNewestTriesOfEveryQuestionAndWhatIsMissed() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val english = repository.ensureSubjectForClass(kid.id, "Class 4", "English", "en")
        val chapter = repository.ensureChapter(english.id, "The Banyan Tree")
        repository.saveStudyQuestions(
            chapter.id,
            listOf(
                StudyQuestionDraft("Why do birds love the banyan tree?", "They eat its red fruits and make safe nests.", StudyQuestionType.QA),
                StudyQuestionDraft("shelter", "", StudyQuestionType.DICTATION),
            ),
            "en",
            "MANUAL",
        )
        repository.savePoem(kid.id, null, "Rain", "Rain on the green grass\nRain on the tree", "en", "MANUAL", chapter.id)
        val (question, word) = repository.getStudyQuestionsForTopic(chapter.id)
        fun say(vararg answers: Pair<StudyQuestionEntity, String>) = StudyQuizEngine(
            "English", chapter.title, items = answers.mapIndexed { index, (saved) -> saved.toQuizItem(index) },
        ).run {
            answers.forEach { (_, heard) -> onTranscript(heard, isFinal = true) }
            finish().summary!!
        }

        repository.observeChapterReport(kid.id, chapter.id).first().let { new ->
            assertEquals(listOf("QA", "DICTATION", "POEM"), new.map { it.kind })
            assertTrue(new.all { it.tries.isEmpty() && it.missed.isEmpty() })
        }
        assertNull(repository.observeWeakSpot(kid.id, "Class 4").first())

        repeat(6) { repository.saveStudySummary(kid.id, say(question to "They eat red fruits"), chapter.id) }
        repository.saveStudySummary(kid.id, say(question to "They eat its red fruits and make nests", word to "shelter"), chapter.id)
        repository.saveStudySummary(kid.id, say(question to "They eat its red fruits and make safe nests"), chapter.id)
        val missedLine = PoemMistake(1, "Rain on the tree", "(skipped)", MistakeType.MISSED_STEP)
        repository.savePoemSummary(kid.id, PoemSessionSummary("Rain", "en", 2, 2, 1, 1, listOf(missedLine), 1), chapter.id)

        val (qa, dictation, poem) = repository.observeChapterReport(kid.id, chapter.id).first()
        assertEquals(listOf(44, 44, 44, 44, 44, 88, 100), qa.tries.map { it.percent }) // the newest seven, the oldest first
        assertEquals(listOf(MissedPart("safe", 6), MissedPart("and make", 5)), qa.missed)
        assertEquals(listOf(true), dictation.tries.map { it.isRight })
        assertTrue(dictation.missed.isEmpty())
        assertEquals(listOf(50) to listOf(MissedPart("Rain on the tree", 1)), poem.tries.map { it.percent } to poem.missed)

        // An answer from before version 7 has no text. It is a try, but tells nothing about what was missed.
        db.openHelper.writableDatabase.execSQL("UPDATE item_attempts SET heardText = NULL")
        assertEquals(7 to 0, repository.observeChapterReport(kid.id, chapter.id).first().first().run { tries.size to missed.size })
    }

    @Test
    fun helpIsOfferedWhereMostAnswersWereWrongTheLastTime() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val hindi = repository.ensureSubjectForClass(kid.id, "Class 4", "Hindi", "hi")
        val chapter = repository.ensureChapter(hindi.id, "Nadi")
        addQuestions(chapter.id, *Array(3) { StudyQuestionType.WORD_MEANING }, StudyQuestionType.QA, StudyQuestionType.QA)
        val questions = repository.getStudyQuestionsForTopic(chapter.id)
        val words = questions.filter { it.questionType == "WORD_MEANING" }
        fun spot(classLabel: String = "Class 4") = repository.observeWeakSpot(kid.id, classLabel)

        answer(kid.id, chapter.id, words[0] to 0) // one slip is not "needs help"
        assertNull(spot().first())
        answer(kid.id, chapter.id, *questions.map { it to 0 }.toTypedArray())
        assertEquals(WeakSpot(chapter.id, "Nadi", "Hindi", "WORD_MEANING", 3), spot().first())
        assertNull(spot("Class 3").first())
        answer(kid.id, chapter.id, words[0] to 100, words[1] to 100)
        assertEquals("QA" to 2, spot().first()?.run { kind to wrongCount })
    }

    @Test
    fun reportsKnowWhichPlannedLessonsWereDoneAndWhichWereMissed() = runTest {
        val monday = LocalDate.of(2026, 1, 12)
        fun goTo(day: LocalDate, hour: Int, minute: Int = 0) {
            nowMs = day.atTime(hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()
        }
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val chapter = repository.ensureChapter(repository.ensureSubjectForClass(kid.id, "Class 4", "English", "en").id, "The Banyan Tree")
        addQuestions(chapter.id, StudyQuestionType.QA)
        val question = repository.getStudyQuestionsForTopic(chapter.id).single()
        suspend fun past(from: LocalDate? = null, classLabel: String = "Class 4") =
            repository.observePastLessons(kid.id, classLabel, from, ZoneOffset.UTC).first().map { Triple(it.day, it.lesson.minuteOfDay / 60, it.isDone) }
        val table = PlanTarget(tableNumber = 7)

        // Planned on Monday evening: the lesson at five that day was never missed.
        goTo(monday, 18)
        repository.addToPlan(kid.id, PlanTarget(topicId = chapter.id), setOf(1, 3), 17 * 60, minutes = 20)
        repository.addToPlan(kid.id, table, setOf(3), 16 * 60)
        val wednesday = monday.plusDays(2)
        goTo(wednesday, 17, 10)
        assertEquals(listOf(Triple(wednesday, 16, false)), past()) // the lesson at five is still going on

        // Done on the same day counts, whatever the time. The day after does not.
        goTo(wednesday, 20)
        answer(kid.id, chapter.id, question to 100)
        assertEquals(listOf(Triple(wednesday, 17, true), Triple(wednesday, 16, false)), past())

        // Moved on the day itself: one lesson, at its new time. Taken out: the days before stay.
        goTo(wednesday, 21)
        repository.addToPlan(kid.id, table, setOf(3), 22 * 60)
        goTo(wednesday, 23)
        assertEquals(listOf(Triple(wednesday, 22, false), Triple(wednesday, 17, true)), past())
        repository.observePlan(kid.id, "Class 4", monday, ZoneOffset.UTC).first().lessons.forEach { repository.removeFromPlan(it.id) }
        assertTrue(repository.observePlan(kid.id, "Class 4", monday, ZoneOffset.UTC).first().lessons.isEmpty())
        goTo(monday.plusWeeks(4), 12)
        assertEquals(2, past().size)
        assertEquals(2, past(from = wednesday).size)
        assertTrue(past(from = wednesday.plusDays(1)).isEmpty())
        assertEquals(listOf(22), past(classLabel = "Class 5").map { it.second }) // a table belongs to every class
    }

    @Test
    fun aSingleLessonIsOnItsDayAloneAndLeavesTheWeeklyOnesInPeace() = runTest {
        val monday = LocalDate.of(2026, 1, 12)
        fun goTo(day: LocalDate, hour: Int) {
            nowMs = day.atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        }
        val kid = repository.createProfile(name = "Riya", initialClass = "Class 4")
        val table = PlanTarget(tableNumber = 7)
        suspend fun plan() = repository.observePlan(kid.id, "Class 4", monday, ZoneOffset.UTC).first()
        suspend fun hoursOn(day: LocalDate) = plan().lessonsOn(day).map { it.minuteOfDay / 60 }
        val saturday = monday.plusDays(5)

        goTo(monday, 8)
        repository.addToPlan(kid.id, table, setOf(6), 17 * 60)
        repository.addToPlanOnce(kid.id, table, saturday.plusWeeks(1), 9 * 60, minutes = 20)
        repository.addToPlanOnce(kid.id, table, saturday.plusWeeks(1), 10 * 60, minutes = 20) // again: only the time changes
        repository.addToPlanOnce(kid.id, table, saturday.plusWeeks(2), 11 * 60)
        repository.addToPlan(kid.id, table, setOf(6), 18 * 60)
        assertEquals(listOf(listOf(18), listOf(10, 18), listOf(11, 18), listOf(18)), (0L..3L).map { hoursOn(saturday.plusWeeks(it)) })

        // In Reports it is missed or done once, on its day.
        val chapter = repository.ensureChapter(repository.ensureSubjectForClass(kid.id, "Class 4", "English", "en").id, "The Banyan Tree")
        repository.addToPlanOnce(kid.id, PlanTarget(topicId = chapter.id), monday.plusDays(1), 15 * 60, minutes = 20)
        goTo(monday.plusWeeks(6), 8)
        val chapterDays = repository.observePastLessons(kid.id, "Class 4", from = null, ZoneOffset.UTC).first().filter { it.lesson.target.topicId == chapter.id }
        assertEquals(listOf(monday.plusDays(1) to false), chapterDays.map { it.day to it.isDone })
    }

    @Test
    fun migratesV8KeepingEveryRow() = migratesKeepingEveryRow(from = 8)

    @Test
    fun migratesV6KeepingEveryRow() = migratesKeepingEveryRow(from = 6)

    /** Builds an old database with work of two children, opens it with this version, and looks for every row. */
    private fun migratesKeepingEveryRow(from: Int) = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "bolbuddy_v${from}_test.db"
        val startedAt = System.currentTimeMillis()
        context.deleteDatabase(dbName)
        val file = context.getDatabasePath(dbName).apply { parentFile?.mkdirs() }
        val isNewest = from == 8
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            InstrumentationRegistry.getInstrumentation().context.assets.open("schema_v8.sql").bufferedReader().useLines { lines ->
                lines.filter { it.isNotBlank() }.forEach { line ->
                    old.execSQL(if (isNewest) line else line.replace(" `heardText` TEXT DEFAULT NULL,", "").replace(" `minutes` INTEGER DEFAULT NULL,", ""))
                }
            }
            listOf(
                "INSERT INTO kid_profiles VALUES (1, 'Aarav', 4, 15, 1, 1000, 'ASTRONAUT', NULL, 'Class 4', 'Class 4'), (2, 'Meera', 0, 0, 0, 1001, 'ROCKET', NULL, 'KG', 'KG')",
                "INSERT INTO subjects VALUES (3, 1, 'English', 'en', 'Class 4'), (7, 1, 'Science', 'en', 'Class 4'), (8, 2, 'Hindi', 'hi', 'KG')",
                "INSERT INTO topics VALUES (5, 3, 'The Banyan Tree'), (6, 7, 'Light'), (9, 3, 'Rhymes'), (10, 8, 'Poems'), (11, 7, 'Rhymes')",
                "INSERT INTO practice_sessions VALUES (11, 1, 5, 'STUDY_QA', 'x', 1, 2, 0, 5000, 3, 50, 2, 1, 'Class 4'), (12, 1, NULL, 'TABLES', '7', 0, 3, 1, 6000, NULL, 100, 10, 10, 'Class 4')",
                "INSERT INTO mistake_records VALUES (1, 11, 'nest', 'best', 'WRONG_ANSWER')",
                "INSERT INTO study_questions VALUES (21, 1, 5, 'QA', 'Q1', 'A1', 'en', 'MANUAL', 100), (22, 1, 5, 'QA', 'Q2', 'A2', 'en', 'OCR', 101)",
                "INSERT INTO poem_items VALUES (1, 1, 5, 'Rain', 'Rain rain', 'en', 'MANUAL', 100), (2, 2, 10, 'Machhli', 'Jal ki rani', 'hi', 'MANUAL', 100)",
                "INSERT INTO item_attempts (id, sessionId, questionId, isCorrect, matchPercent) VALUES (1, 11, 21, 1, 90), (2, 11, 22, 0, 30)",
                "INSERT INTO plan_items (id, profileId, weekday, minuteOfDay, topicId, kind, tableNumber) VALUES (1, 1, 1, 1020, 5, 'QA', NULL), (2, 1, 2, 900, NULL, NULL, 7)",
                "INSERT INTO exams VALUES (1, 7, 20000)",
            ).forEach(old::execSQL)
            old.version = from
        }
        val migrated = Room.databaseBuilder(context, BolBuddyDatabase::class.java, dbName)
            .addMigrations(*BolBuddyDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            fun rows(sql: String) = migrated.query(sql, null).use { rows ->
                generateSequence { if (rows.moveToNext()) (0 until rows.columnCount).joinToString { rows.getString(it) ?: "-" } else null }.toList()
            }
            assertEquals(listOf("1, Aarav, 1, 1000, Class 4", "2, Meera, 0, 1001, KG"), rows("SELECT id, name, isDefault, createdAtEpochMs, activeClass FROM kid_profiles"))
            assertEquals(listOf("3, 3, ", "7, 7, ", "8, 8, "), rows("SELECT id, subjectId, title FROM books ORDER BY id"))
            // Of the sample chapters only the unused one (9) is gone.
            assertEquals(listOf("5, 3, The Banyan Tree, 3, ", "6, 7, Light, 7, ", "10, 8, Poems, 8, ", "11, 7, Rhymes, 7, "), rows("SELECT id, subjectId, title, bookId, bookTitle FROM chapters ORDER BY id"))
            assertEquals(
                listOf("11, 1, 5, STUDY_QA, x, 1, 2, 5000, 3, 50, 2, 1", "12, 1, -, TABLES, 7, 0, 3, 6000, -, 100, 10, 10"),
                rows("SELECT id, profileId, topicId, mode, targetLabel, redCount, starsEarned, completedAtEpochMs, subjectId, accuracyPercent, totalQuestions, correctCount FROM practice_sessions"),
            )
            assertEquals(listOf("11, nest, best, WRONG_ANSWER"), rows("SELECT sessionId, expectedText, heardText, mistakeType FROM mistake_records"))
            assertEquals(
                listOf("21, 5, QA, Q1, A1, en, MANUAL, 100", "22, 5, QA, Q2, A2, en, OCR, 101"),
                rows("SELECT id, topicId, questionType, promptText, answerText, languageTag, sourceType, updatedAtEpochMs FROM study_questions"),
            )
            assertEquals(listOf("5, Rain", "10, Machhli"), rows("SELECT topicId, title FROM poem_items"))
            assertEquals(listOf("11, 21, 1, 90, -", "11, 22, 0, 30, -"), rows("SELECT sessionId, questionId, isCorrect, matchPercent, heardText FROM item_attempts"))
            assertEquals(listOf("1, 1, 1020, 5, QA, -, -", "1, 2, 900, -, -, 7, -"), rows("SELECT profileId, weekday, minuteOfDay, topicId, kind, tableNumber, minutes FROM plan_items"))
            // An old exam becomes a class test, and nobody can tell whether the whole subject was meant.
            assertEquals(listOf("7, 20000, -, 0"), rows("SELECT subjectId, epochDay, roundId, isWholeSubject FROM exams"))
            // When these lessons were planned was never saved: they count from the update on, and none is missed before it.
            assertEquals(listOf("1"), rows("SELECT COUNT(DISTINCT addedAtEpochMs) FROM plan_items WHERE addedAtEpochMs >= $startedAt AND removedAtEpochMs IS NULL"))
            assertEquals(listOf("2"), rows("SELECT COUNT(*) FROM plan_items WHERE onlyOnEpochDay IS NULL")) // they all repeat
            assertEquals(emptyList<PastLesson>(), PracticeDataRepository(migrated).observePastLessons(1L, "Class 4", from = null).first())
            assertEquals(emptyList<String>(), rows("PRAGMA foreign_key_check"))

            // Deleting still reaches everything inside, and new numbers do not repeat old ones.
            val repo = PracticeDataRepository(migrated)
            assertTrue(repo.ensureChapter(7L, "Sound").id > 11L)
            repo.deleteChapter(5L)
            assertEquals(listOf("0, 0, 1"), rows("SELECT (SELECT COUNT(*) FROM study_questions), (SELECT COUNT(*) FROM item_attempts), (SELECT COUNT(*) FROM poem_items)"))
            assertEquals(listOf("2"), rows("SELECT COUNT(*) FROM practice_sessions"))
        } finally {
            migrated.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun aSubjectCanHaveSeveralBooksWithTheirOwnChapters() = runTest {
        val kid = repository.createProfile(name = "Riya", initialClass = "Class 10")
        val science = repository.ensureSubjectForClass(kid.id, "Class 10", "Science", "en")
        val light = repository.ensureChapter(science.id, "Light")
        val untitled = repository.observeBooksOf(science.id).first().single()
        assertEquals("" to light.bookId, untitled.title to untitled.id)

        val chemistry = repository.addBook(science.id, " Chemistry ", firstTitle = "Physics")
        assertEquals(listOf("Physics", "Chemistry"), repository.observeBooksOf(science.id).first().map { it.title })
        assertEquals("Physics", repository.getChapter(light.id)?.bookTitle)
        val introduction = repository.ensureChapter(science.id, "Introduction", chemistry)
        val other = repository.ensureChapter(science.id, "Introduction", light.bookId)
        assertTrue("the same title in two books is two chapters", introduction.id != other.id)
        assertEquals(introduction.id, repository.ensureChapter(science.id, "introduction", chemistry).id)

        addQuestions(light.id, StudyQuestionType.QA)
        addQuestions(introduction.id, StudyQuestionType.QA)
        repository.savePoem(kid.id, null, "Atoms", "Atoms are small", "en", "MANUAL", introduction.id)
        assertEquals(listOf(introduction.id), repository.getMixedQuestions(science.id, chemistry, limit = 10).map { it.topicId })
        assertEquals(2, repository.getMixedQuestions(science.id, bookId = null, limit = 10).size)
        assertEquals(1, repository.observeBooks(kid.id, "Class 10").first().count { it.subject.id == science.id })

        repository.renameBook(chemistry, "Chemistry 1")
        assertEquals("Chemistry 1", repository.getChapter(introduction.id)?.bookTitle)
        repository.deleteBook(chemistry)
        assertEquals(setOf(light.id, other.id), repository.observeChapters(science.id).first().map { it.topicId }.toSet())
        assertTrue(repository.observePoems(kid.id).first().isEmpty())
    }

    @Test
    fun theFirstNamedBookOfASubjectWithoutChaptersLeavesNoEmptyBookBehind() = runTest {
        val kid = repository.createProfile(name = "Riya", initialClass = "Class 10")
        val maths = repository.getSubjectsForProfile(kid.id).first { it.name == "Maths" }
        repository.addBook(maths.id, "Algebra", firstTitle = null)
        repository.addBook(maths.id, "Geometry", firstTitle = null)
        assertEquals(listOf("Algebra", "Geometry"), repository.observeBooksOf(maths.id).first().map { it.title })
        assertEquals("Algebra", repository.ensureChapter(maths.id, "Sets").bookTitle)
    }

    @Test
    fun theWeakestPractisedChaptersOfTheClassComeFirst() = runTest {
        val kid = repository.createProfile(name = "Riya", initialClass = "Class 10")
        val maths = repository.ensureSubjectForClass(kid.id, "Class 10", "Maths", "en")
        val chapters = List(4) { repository.ensureChapter(maths.id, "Chapter $it") }
        chapters.forEach { addQuestions(it.id, *Array(5) { StudyQuestionType.QA }) }
        // 3, 5 and 1 of 5 right. The last chapter was never practised.
        for ((chapter, right) in chapters.zip(listOf(3, 5, 1))) {
            val asked = repository.getStudyQuestionsForTopic(chapter.id).mapIndexed { index, question -> question to if (index < right) 100 else 0 }
            answer(kid.id, chapter.id, *asked.toTypedArray())
        }
        fun weakest(classLabel: String, limit: Int = 3) = repository.observeWeakestChapters(kid.id, classLabel, limit)
        assertEquals(listOf("Chapter 2" to 20, "Chapter 0" to 60), weakest("Class 10").first().map { it.title to it.learntPercent })
        assertEquals(1, weakest("Class 10", limit = 1).first().size)
        assertTrue(weakest("Class 9").first().isEmpty())
    }

    @Test
    fun anExamCountsOnlyItsChaptersOrTheWholeSubjectAndNothingWhileTheyAreNotKnown() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val maths = repository.ensureSubjectForClass(kid.id, "Class 4", "Maths", "en")
        val chapters = listOf("Fractions", "Shapes", "Time").map { repository.ensureChapter(maths.id, it) }
        addQuestions(chapters[0].id, StudyQuestionType.QA, StudyQuestionType.QA)
        addQuestions(chapters[1].id, StudyQuestionType.QA, StudyQuestionType.QA)
        val first = repository.getStudyQuestionsForTopic(chapters[0].id, StudyQuestionType.QA)
        answer(kid.id, chapters[0].id, first[0] to 100, first[1] to 100)

        val day = LocalDate.of(2026, 1, 22)
        suspend fun exams() = repository.observePlan(kid.id, "Class 4", day, ZoneOffset.UTC).first().exams
        repository.saveExam(ExamEntity(subjectId = maths.id, epochDay = day.toEpochDay()))
        val unknown = exams().single()
        assertEquals(listOf(0, 0, null), unknown.run { listOf(pickedCount, chapterCount, learntPercent) })
        assertFalse(unknown.hasChapters)
        repository.saveExam(ExamEntity(unknown.id, maths.id, day.toEpochDay(), isWholeSubject = true))
        val whole = exams().single()
        assertEquals(listOf(0, 2, 1, 50), whole.run { listOf(pickedCount, chapterCount, learntChapterCount, learntPercent) }) // "Time" is empty

        repository.saveExam(ExamEntity(whole.id, maths.id, day.toEpochDay() + 1), setOf(chapters[0].id, chapters[2].id))
        val changed = exams().single()
        assertEquals(whole.id to day.plusDays(1), changed.id to changed.day)
        assertEquals(listOf(2, 1, 1, 100), changed.run { listOf(pickedCount, chapterCount, learntChapterCount, learntPercent) })
        assertEquals(setOf(chapters[0].id, chapters[2].id), repository.getExamChapters(whole.id))

        repository.saveExam(ExamEntity(subjectId = maths.id, epochDay = day.toEpochDay()), setOf(chapters[2].id))
        assertEquals(listOf(day to null, day.plusDays(1) to 100), exams().map { it.day to it.learntPercent })
        repository.deleteChapter(chapters[0].id)
        assertEquals(setOf(chapters[2].id), repository.getExamChapters(whole.id))
    }

    private fun noon(day: LocalDate) = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun theBigExamsOfAYearEachHaveTheirOwnDaysAndChapters() = runTest {
        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val maths = repository.ensureSubjectForClass(kid.id, "Class 4", "Maths", "en")
        val hindi = repository.ensureSubjectForClass(kid.id, "Class 4", "Hindi", "hi")
        val chapter = repository.ensureChapter(maths.id, "Fractions")
        val today = LocalDate.of(2026, 4, 1)
        suspend fun plan() = repository.observePlan(kid.id, "Class 4", today, ZoneOffset.UTC).first()
        repository.addExamRounds(kid.id, "Class 4", listOf("Unit test 1", " Half-yearly ", "Annual exam"))
        assertEquals(listOf("Unit test 1", "Half-yearly", "Annual exam"), plan().rounds.map { it.name })
        assertNull(plan().nextExam(today))
        val (unit, half, annual) = plan().rounds.map { it.id }

        // At the start of the year only the first and last day are known.
        val september = LocalDate.of(2026, 9, 14)
        repository.setExamDay(half, ExamSlot.FirstDay, september)
        repository.setExamDay(half, ExamSlot.LastDay, september.plusDays(11))
        assertEquals("Half-yearly", plan().rounds.first().name) // the ones with days come first
        assertEquals(september to half, plan().nextExam(today)!!.run { day to round?.id })
        assertEquals(september.plusDays(3), plan().nextExam(september.plusDays(3))!!.day) // it is on
        assertNull(plan().nextExam(september.plusDays(12)))
        assertEquals(listOf(half), plan().roundsWithoutPapersOn(september.plusDays(2)).map { it.id })

        // A new first day after the old last one: the last day is asked again. And the other way round.
        repository.setExamDay(annual, ExamSlot.LastDay, september)
        repository.setExamDay(annual, ExamSlot.FirstDay, september.plusDays(150))
        assertEquals(null to september.plusDays(150).toEpochDay(), plan().rounds.first { it.id == annual }.run { lastEpochDay to firstEpochDay })
        repository.setExamDay(annual, ExamSlot.LastDay, september.plusDays(140))
        assertNull(plan().rounds.first { it.id == annual }.firstEpochDay)

        // The date sheet. A new day moves the paper and keeps its chapters; the same subject is in every exam.
        val july = LocalDate.of(2026, 7, 6)
        repository.setExamDay(unit, ExamSlot.Paper(maths.id), july)
        repository.setExamDay(unit, ExamSlot.Paper(hindi.id), july.plusDays(2))
        repository.setExamDay(half, ExamSlot.Paper(maths.id), september.plusDays(1))
        val paper = plan().papersOf(unit).first()
        repository.saveExam(ExamEntity(paper.id, maths.id, paper.epochDay, unit), setOf(chapter.id))
        repository.setExamDay(unit, ExamSlot.Paper(maths.id), july.plusDays(1))
        assertEquals(listOf(july.plusDays(1) to 1, july.plusDays(2) to 0), plan().papersOf(unit).map { it.day to it.pickedCount })
        assertEquals(july.plusDays(1)..july.plusDays(2), plan().daysOf(plan().rounds.first { it.id == unit }))
        assertEquals("Unit test 1", plan().nextExam(today)?.paper?.roundName)

        // A class test on the day of a paper is another exam. A child sees the nearest round and the tests before its end.
        repository.saveExam(ExamEntity(subjectId = maths.id, epochDay = july.toEpochDay() + 1))
        repository.saveExam(ExamEntity(subjectId = hindi.id, epochDay = july.toEpochDay() + 30))
        assertEquals(5, plan().exams.size)
        assertEquals(listOf(unit, null, unit), plan().nearestExams(today).map { it.roundId }.sortedBy { it == null }.let { listOf(it[0], it[2], it[1]) })
        assertTrue(plan().nearestExams(today).none { it.day > july.plusDays(2) })

        repository.renameExamRound(unit, "UT 1")
        assertEquals("UT 1", plan().papersOf(unit).first().roundName)
        repository.removeExamRound(unit)
        assertEquals(listOf(half, annual).toSet() to 3, plan().run { rounds.map { it.id }.toSet() to exams.size })
        assertTrue(repository.observePlan(kid.id, "Class 5", today, ZoneOffset.UTC).first().rounds.isEmpty())
    }

    @Test
    fun theTimetableIsKeptPerWeekdayAndKnowsWhatWasDoneToday() = runTest {
        val monday = LocalDate.of(2026, 1, 12)
        fun at(day: LocalDate) = day.atTime(17, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        fun plan(kidId: Long) = repository.observePlan(kidId, "Class 4", monday, ZoneOffset.UTC)

        val kid = repository.createProfile(name = "Aarav", initialClass = "Class 4")
        val english = repository.ensureSubjectForClass(kid.id, "Class 4", "English", "en")
        val chapter = repository.ensureChapter(english.id, "The Banyan Tree")
        val empty = repository.ensureChapter(english.id, "Not started")
        addQuestions(chapter.id, StudyQuestionType.QA, StudyQuestionType.QA, StudyQuestionType.WORD_MEANING)
        repository.savePoem(kid.id, null, "Rain", "Rain on the green grass", "en", "MANUAL", chapter.id)
        assertEquals(listOf("POEM", "QA", "WORD_MEANING"), repository.getPlanChoices(kid.id, "Class 4").map { it.kind }.sorted())
        assertTrue(repository.getPlanChoices(kid.id, "Class 4").none { it.topicId == empty.id })
        assertTrue(repository.getPlanChoices(kid.id, "Class 3").isEmpty())

        val words = PlanTarget(topicId = chapter.id, kind = "WORD_MEANING")
        repository.addToPlan(kid.id, words, setOf(1, 3), 17 * 60)
        repository.addToPlan(kid.id, PlanTarget(topicId = chapter.id), setOf(1), 18 * 60)
        repository.addToPlan(kid.id, PlanTarget(tableNumber = 7), setOf(1), 16 * 60)
        repository.addToPlan(kid.id, words, setOf(1), 15 * 60, minutes = 20) // planned again: only the time changes
        val lessons = plan(kid.id).first().lessonsOn(monday)
        assertEquals(listOf(15 * 60, 16 * 60, 18 * 60), lessons.map { it.minuteOfDay })
        assertEquals(listOf(20, null, null), lessons.map { it.minutes })
        assertEquals(listOf("The Banyan Tree" to 1, null to 0, "The Banyan Tree" to 3), lessons.map { it.title to it.questionCount })
        assertEquals(listOf("WORD_MEANING", null, null), lessons.map { it.onlyQuestionType })
        assertEquals(4, plan(kid.id).first().lessons.size)

        // Questions said on Monday finish "everything", not the word meanings. Sunday before this week does not count.
        val questions = repository.getStudyQuestionsForTopic(chapter.id, StudyQuestionType.QA)
        nowMs = at(monday.minusDays(1))
        sayTable(kid.id, table = 7, mistakes = 0)
        nowMs = at(monday)
        answer(kid.id, chapter.id, questions.first() to 20)
        assertEquals(listOf(false, false, true), plan(kid.id).first().let { p -> lessons.map { p.isDone(it, monday) } })
        sayTable(kid.id, table = 7, mistakes = 3)
        assertTrue(plan(kid.id).first().isDone(lessons[1], monday))
        assertFalse(plan(kid.id).first().isDone(lessons[1], monday.plusDays(1)))

        repeat(2) { repository.saveExam(ExamEntity(subjectId = english.id, epochDay = monday.toEpochDay() + 9)) } // twice is once
        assertEquals(listOf("English" to monday.plusDays(9)), plan(kid.id).first().exams.map { it.subjectName to it.day })

        // Another child and another class see nothing of it. A table belongs to every class.
        val other = repository.createProfile(name = "Meera", initialClass = "Class 4")
        assertEquals(StudyPlan(), plan(other.id).first())
        val nextClass = repository.observePlan(kid.id, "Class 5", monday, ZoneOffset.UTC).first()
        assertEquals(listOf(7), nextClass.lessons.map { it.target.tableNumber })
        assertTrue(nextClass.exams.isEmpty())

        repository.removeFromPlan(lessons[1].id)
        repository.removeExam(plan(kid.id).first().exams.single().id)
        repository.deleteChapter(chapter.id)
        assertTrue(plan(kid.id).first().run { this.lessons.isEmpty() && exams.isEmpty() })
    }

    @Test
    fun removingAChildTakesOnlyTheirWorkAndNeverTheLastChild() = runTest {
        val aarav = repository.ensureDefaultProfile("Aarav")
        val meera = repository.createProfile(name = "Meera", initialClass = "KG")
        for (kid in listOf(aarav, meera)) {
            val english = repository.ensureSubjectForClass(kid.id, kid.activeClass, "English", "en")
            val chapter = repository.ensureChapter(english.id, "Rhymes of ${kid.name}")
            addQuestions(chapter.id, StudyQuestionType.QA)
            repository.savePoem(kid.id, null, "Rain", "Rain on the green grass", "en", "MANUAL", chapter.id)
            answer(kid.id, chapter.id, repository.getStudyQuestionsForTopic(chapter.id, StudyQuestionType.QA).single() to 20)
            repository.addToPlan(kid.id, PlanTarget(topicId = chapter.id), setOf(1), 17 * 60)
            repository.addExamRounds(kid.id, "Class 4", listOf("Annual exam"))
            repository.saveExam(ExamEntity(subjectId = english.id, epochDay = 20475), setOf(chapter.id))
        }
        val tables = listOf(
            "subjects", "books", "topics", "study_questions", "poem_items", "practice_sessions", "mistake_records", "item_attempts", "plan_items", "exams", "exam_chapters", "exam_rounds",
        )
        fun rows() = tables.associateWith { table ->
            db.query("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst(); it.getInt(0) }
        }
        val both = rows()

        repository.deleteProfile(aarav.id) // the first child, which the app falls back to
        assertEquals(both.mapValues { it.value / 2 }, rows())
        val left = repository.observeProfiles().first().single()
        assertEquals("Meera" to true, left.name to left.isDefault)
        assertEquals("Meera", repository.ensureDefaultProfile("Learner").name) // no new child appears at the next start

        repository.deleteProfile(meera.id)
        assertEquals(listOf("Meera"), repository.observeProfiles().first().map { it.name })
    }

    /** Saves one practice with the given match for each question; 80 percent and more is right. */
    private suspend fun answer(
        kidId: Long,
        topicId: Long?,
        vararg answers: Pair<StudyQuestionEntity, Int>,
        subjectId: Long? = null,
    ) {
        val right = answers.count { it.second >= 80 }
        repository.saveStudySummary(
            kidId,
            StudyQuizSummary(
                subjectName = "English",
                chapterTitle = "Chapter",
                languageTag = "en",
                totalQuestions = answers.size,
                attemptedCount = answers.size,
                correctCount = right,
                redCount = answers.size - right,
                accuracyPercent = right * 100 / answers.size,
                mistakes = emptyList(),
                missedItems = emptyList(),
                starsEarned = 1,
                answeredItems = answers.map { (question, match) ->
                    StudyQuizItem(
                        id = question.id,
                        type = StudyQuestionType.fromStorage(question.questionType),
                        promptText = question.promptText,
                        expectedAnswer = question.answerText,
                        status = if (match >= 80) QuizQuestionStatus.CORRECT else QuizQuestionStatus.WRONG,
                        lastAccuracyPercent = match,
                    )
                },
            ),
            topicId,
            subjectId,
        )
    }

    private suspend fun sayTable(kidId: Long, table: Int, mistakes: Int) {
        repository.saveTableSummary(
            kidId,
            TableSessionSummary(
                tableNumber = table,
                totalSteps = 10,
                stepsCompletedCount = 10,
                redCount = mistakes,
                mistakes = emptyList(),
                starsEarned = 1,
            ),
        )
    }

    private suspend fun practise(kidId: Long, topicId: Long, percent: Int) {
        db.practiceSessionDao().insertSession(
            PracticeSessionEntity(
                profileId = kidId,
                topicId = topicId,
                mode = PracticeDataRepository.MODE_STUDY_QA,
                targetLabel = "Chapter",
                redCount = if (percent == 100) 0 else 1,
                starsEarned = 1,
                completedAtEpochMs = nowMs++,
                accuracyPercent = percent,
            ),
        )
    }

    private suspend fun addQuestions(topicId: Long, vararg types: StudyQuestionType) {
        repository.saveStudyQuestions(
            topicId = topicId,
            drafts = types.mapIndexed { index, type -> StudyQuestionDraft("Question $index", "Answer $index", type) },
            defaultLanguageTag = "en",
            sourceType = "MANUAL",
        )
    }

    @Test
    fun poemsAndTheirPracticeAreSaved() = runTest {
        val profile = repository.ensureDefaultProfile(defaultName = "Aanya")
        val rhymes = repository.ensureChapter(repository.ensureSubject(profile.id, "English", "en").id, "Rhymes")

        val customTopic = repository.ensureChapter(repository.ensureSubject(profile.id, "Hindi", "hi").id, "Class 2 Kavita")
        val enId = repository.savePoem(
            profileId = profile.id,
            poemId = null,
            title = "Twinkle Star",
            bodyText = "Twinkle twinkle little star\nHow I wonder what you are",
            languageTag = "en",
            sourceType = "MANUAL",
            topicId = rhymes.id,
        )
        val hiId = repository.savePoem(
            profileId = profile.id,
            poemId = null,
            title = "मछली जल की रानी",
            bodyText = "मछली जल की रानी है\nजीवन उसका पानी है",
            languageTag = "hi",
            sourceType = "CAMERA",
            topicId = customTopic.id,
        )

        var poems = repository.observePoems(profile.id).first()
        assertEquals(2, poems.size)
        assertTrue(poems.any { it.id == enId && it.languageTag == "en" })
        assertTrue(poems.any { it.id == hiId && it.topicId == customTopic.id })

        // Update existing poem
        repository.savePoem(
            profileId = profile.id,
            poemId = enId,
            title = "Twinkle Little Star",
            bodyText = "Twinkle twinkle little star\nUp above the world so high",
            languageTag = "en",
            sourceType = "MANUAL",
            topicId = rhymes.id,
        )
        val updated = repository.getPoemById(enId)!!
        assertEquals("Twinkle Little Star", updated.title)

        // Saying it is saved with the lines that were missed
        repository.savePoemSummary(
            profileId = profile.id,
            summary = PoemSessionSummary(
                poemTitle = "Twinkle Little Star",
                languageTag = "en",
                totalLines = 4,
                linesCompletedCount = 3,
                correctCount = 2,
                redCount = 1,
                mistakes = listOf(
                    PoemMistake(
                        lineIndex = 1,
                        expectedLine = "How I wonder what you are",
                        heardText = "(skipped)",
                        type = MistakeType.MISSED_STEP,
                    ),
                ),
                starsEarned = 2,
            ),
            topicId = rhymes.id,
        )
        val said = repository.observeChapterReport(profile.id, rhymes.id).first().single { it.id == enId }
        assertEquals(listOf(MissedPart("How I wonder what you are", 1)), said.missed)
        // Three of four lines were said, one of them wrong: only two count.
        assertEquals(50, said.tries.single().percent)

        // Delete poem
        repository.deletePoem(hiId)
        assertNull(repository.getPoemById(hiId))
        poems = repository.observePoems(profile.id).first()
        assertFalse(poems.any { it.id == hiId })
    }

    @Test
    fun migratesV1KeepingTheChildAndSubjects() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "bolbuddy_migration_test.db"
        context.deleteDatabase(dbName)
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Construct an actual v1 SQLite database containing existing profile rewards + subjects
        val v1 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v1.execSQL("PRAGMA user_version = 1")
        v1.execSQL(
            """
            CREATE TABLE `kid_profiles` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `streakCount` INTEGER NOT NULL,
                `totalStars` INTEGER NOT NULL,
                `isDefault` INTEGER NOT NULL,
                `createdAtEpochMs` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        v1.execSQL(
            """
            CREATE TABLE `subjects` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `name` TEXT NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v1.execSQL("CREATE INDEX `index_subjects_profileId` ON `subjects` (`profileId`)")
        v1.execSQL(
            """
            CREATE TABLE `topics` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `subjectId` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v1.execSQL("CREATE INDEX `index_topics_subjectId` ON `topics` (`subjectId`)")
        v1.execSQL(
            """
            CREATE TABLE `practice_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `topicId` INTEGER,
                `mode` TEXT NOT NULL,
                `targetLabel` TEXT NOT NULL,
                `redCount` INTEGER NOT NULL,
                `starsEarned` INTEGER NOT NULL,
                `isCleanRun` INTEGER NOT NULL,
                `completedAtEpochMs` INTEGER NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent(),
        )
        v1.execSQL("CREATE INDEX `index_practice_sessions_profileId` ON `practice_sessions` (`profileId`)")
        v1.execSQL("CREATE INDEX `index_practice_sessions_topicId` ON `practice_sessions` (`topicId`)")
        v1.execSQL(
            """
            CREATE TABLE `mistake_records` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sessionId` INTEGER NOT NULL,
                `expectedText` TEXT NOT NULL,
                `heardText` TEXT NOT NULL,
                `mistakeType` TEXT NOT NULL,
                FOREIGN KEY(`sessionId`) REFERENCES `practice_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v1.execSQL("CREATE INDEX `index_mistake_records_sessionId` ON `mistake_records` (`sessionId`)")
        v1.execSQL(
            "INSERT INTO `kid_profiles` (`id`, `name`, `streakCount`, `totalStars`, `isDefault`, `createdAtEpochMs`) VALUES (1, 'Advik', 4, 15, 1, 1000)",
        )
        v1.execSQL("INSERT INTO `subjects` (`id`, `profileId`, `name`) VALUES (1, 1, 'Maths'), (2, 1, 'English')")
        v1.close()

        // Opening with Room v4 runs MIGRATION_1_2 + MIGRATION_2_3 + MIGRATION_3_4 and Room's compile-time schema validation!
        val migratedDb = Room.databaseBuilder(context, BolBuddyDatabase::class.java, dbName)
            .addMigrations(*BolBuddyDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val migratedRepo = PracticeDataRepository(migratedDb, clockMs = { 9_000L })
            val profile = migratedRepo.ensureDefaultProfile()
            assertEquals("Advik", profile.name)

            val poemId = migratedRepo.savePoem(
                profileId = profile.id,
                poemId = null,
                title = "Jack and Jill",
                bodyText = "Jack and Jill went up the hill",
                languageTag = "en",
                sourceType = "SHARE",
                topicId = null,
            )
            assertEquals("Jack and Jill", migratedRepo.getPoemById(poemId)?.title)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun migratesV2ToV3PreservingPoemsSettingHindiLanguageAndStoringStudyQuestionsAndAccuracy() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "bolbuddy_v2_to_v3_test.db"
        context.deleteDatabase(dbName)
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val v2 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v2.execSQL("PRAGMA user_version = 2")
        v2.execSQL(
            """
            CREATE TABLE `kid_profiles` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `streakCount` INTEGER NOT NULL,
                `totalStars` INTEGER NOT NULL,
                `isDefault` INTEGER NOT NULL,
                `createdAtEpochMs` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        v2.execSQL(
            """
            CREATE TABLE `subjects` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `name` TEXT NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v2.execSQL("CREATE INDEX `index_subjects_profileId` ON `subjects` (`profileId`)")
        v2.execSQL(
            """
            CREATE TABLE `topics` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `subjectId` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v2.execSQL("CREATE INDEX `index_topics_subjectId` ON `topics` (`subjectId`)")
        v2.execSQL(
            """
            CREATE TABLE `practice_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `topicId` INTEGER,
                `mode` TEXT NOT NULL,
                `targetLabel` TEXT NOT NULL,
                `redCount` INTEGER NOT NULL,
                `starsEarned` INTEGER NOT NULL,
                `isCleanRun` INTEGER NOT NULL,
                `completedAtEpochMs` INTEGER NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent(),
        )
        v2.execSQL("CREATE INDEX `index_practice_sessions_profileId` ON `practice_sessions` (`profileId`)")
        v2.execSQL("CREATE INDEX `index_practice_sessions_topicId` ON `practice_sessions` (`topicId`)")
        v2.execSQL(
            """
            CREATE TABLE `mistake_records` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sessionId` INTEGER NOT NULL,
                `expectedText` TEXT NOT NULL,
                `heardText` TEXT NOT NULL,
                `mistakeType` TEXT NOT NULL,
                FOREIGN KEY(`sessionId`) REFERENCES `practice_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v2.execSQL("CREATE INDEX `index_mistake_records_sessionId` ON `mistake_records` (`sessionId`)")
        v2.execSQL(
            """
            CREATE TABLE `poem_items` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `topicId` INTEGER,
                `title` TEXT NOT NULL,
                `bodyText` TEXT NOT NULL,
                `languageTag` TEXT NOT NULL,
                `sourceType` TEXT NOT NULL,
                `updatedAtEpochMs` INTEGER NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent(),
        )
        v2.execSQL("CREATE INDEX `index_poem_items_profileId` ON `poem_items` (`profileId`)")
        v2.execSQL("CREATE INDEX `index_poem_items_topicId` ON `poem_items` (`topicId`)")
        v2.execSQL(
            "INSERT INTO `kid_profiles` (`id`, `name`, `streakCount`, `totalStars`, `isDefault`, `createdAtEpochMs`) VALUES (1, 'Aarav', 2, 10, 1, 1000)",
        )
        v2.execSQL("INSERT INTO `subjects` (`id`, `profileId`, `name`) VALUES (1, 1, 'English'), (2, 1, 'Hindi')")
        v2.execSQL("INSERT INTO `poem_items` (`id`, `profileId`, `topicId`, `title`, `bodyText`, `languageTag`, `sourceType`, `updatedAtEpochMs`) VALUES (1, 1, NULL, 'Rain', 'Rain rain go away', 'en', 'MANUAL', 1200)")
        v2.close()

        val migratedDb = Room.databaseBuilder(context, BolBuddyDatabase::class.java, dbName)
            .addMigrations(*BolBuddyDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = PracticeDataRepository(migratedDb, clockMs = { 50_000L })
            val subjects = repo.getSubjectsForProfile(1L)
            assertEquals("en", subjects.first { it.name == "English" }.languageTag)
            assertEquals("hi", subjects.first { it.name == "Hindi" }.languageTag)
            assertEquals("Rain", repo.getPoemById(1L)?.title)

            val science = repo.ensureSubject(1L, "Science", "en")
            val plants = repo.ensureChapter(science.id, "Chapter 1: Plants")
            val savedCount = repo.saveStudyQuestions(
                topicId = plants.id,
                drafts = listOf(
                    StudyQuestionDraft("Why do leaves look green?", "Chlorophyll makes leaves green", StudyQuestionType.QA),
                    StudyQuestionDraft("Plants breathe through ____.", "stomata", StudyQuestionType.FILL_BLANK, languageOverrideTag = "en"),
                ),
                defaultLanguageTag = science.languageTag,
                sourceType = "OCR",
            )
            assertEquals(2, savedCount)

            val loaded = repo.getStudyQuestionsForTopic(plants.id)
            assertEquals(2, loaded.size)
            assertEquals(StudyQuestionType.QA.name, loaded[0].questionType)

            val summary = StudyQuizSummary(
                subjectName = science.name,
                chapterTitle = plants.title,
                languageTag = "en",
                totalQuestions = 2,
                attemptedCount = 2,
                correctCount = 1,
                redCount = 1,
                accuracyPercent = 50,
                mistakes = listOf(
                    StudyMistake(1, StudyQuestionType.FILL_BLANK, "Plants breathe through ____.", "stomata", "roots", 0, MistakeType.WRONG_ANSWER),
                ),
                missedItems = listOf(
                    StudyQuizItem(loaded[1].id, 1, StudyQuestionType.FILL_BLANK, loaded[1].promptText, loaded[1].answerText, "en"),
                ),
                starsEarned = 1,
                answeredItems = loaded.mapIndexed { index, question ->
                    StudyQuizItem(
                        question.id, index, StudyQuestionType.fromStorage(question.questionType), question.promptText, question.answerText,
                        status = if (index == 0) QuizQuestionStatus.CORRECT else QuizQuestionStatus.WRONG,
                    )
                },
            )
            repo.saveStudySummary(1L, summary, topicId = plants.id)
            assertEquals(50, repo.observeChapters(science.id).first().single().learntPercent)

            val recent = repo.observeSessionToFix(1L).first()!!
            assertEquals(PracticeDataRepository.MODE_STUDY_QA, recent.mode)
            assertEquals(science.id, recent.subjectId)
            assertEquals(50, recent.accuracyPercent)
            assertEquals(2, recent.totalQuestions)
            assertEquals(1, recent.correctCount)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun migratesV3ToV4PreservingDataAndHandlesMultiProfileAndClassPromotion() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "bolbuddy_v3_to_v4_test.db"
        context.deleteDatabase(dbName)
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val v3 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v3.execSQL("PRAGMA user_version = 3")
        v3.execSQL(
            """
            CREATE TABLE `kid_profiles` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `streakCount` INTEGER NOT NULL,
                `totalStars` INTEGER NOT NULL,
                `isDefault` INTEGER NOT NULL,
                `createdAtEpochMs` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        v3.execSQL(
            """
            CREATE TABLE `subjects` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `name` TEXT NOT NULL,
                `languageTag` TEXT NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v3.execSQL("CREATE INDEX `index_subjects_profileId` ON `subjects` (`profileId`)")
        v3.execSQL(
            """
            CREATE TABLE `topics` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `subjectId` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v3.execSQL("CREATE INDEX `index_topics_subjectId` ON `topics` (`subjectId`)")
        v3.execSQL(
            """
            CREATE TABLE `practice_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `topicId` INTEGER,
                `mode` TEXT NOT NULL,
                `targetLabel` TEXT NOT NULL,
                `redCount` INTEGER NOT NULL,
                `starsEarned` INTEGER NOT NULL,
                `isCleanRun` INTEGER NOT NULL,
                `completedAtEpochMs` INTEGER NOT NULL,
                `subjectId` INTEGER,
                `accuracyPercent` INTEGER NOT NULL,
                `totalQuestions` INTEGER NOT NULL,
                `correctCount` INTEGER NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent(),
        )
        v3.execSQL("CREATE INDEX `index_practice_sessions_profileId` ON `practice_sessions` (`profileId`)")
        v3.execSQL("CREATE INDEX `index_practice_sessions_topicId` ON `practice_sessions` (`topicId`)")
        v3.execSQL(
            """
            CREATE TABLE `mistake_records` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sessionId` INTEGER NOT NULL,
                `expectedText` TEXT NOT NULL,
                `heardText` TEXT NOT NULL,
                `mistakeType` TEXT NOT NULL,
                FOREIGN KEY(`sessionId`) REFERENCES `practice_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v3.execSQL("CREATE INDEX `index_mistake_records_sessionId` ON `mistake_records` (`sessionId`)")
        v3.execSQL(
            """
            CREATE TABLE `poem_items` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `topicId` INTEGER,
                `title` TEXT NOT NULL,
                `bodyText` TEXT NOT NULL,
                `languageTag` TEXT NOT NULL,
                `sourceType` TEXT NOT NULL,
                `updatedAtEpochMs` INTEGER NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent(),
        )
        v3.execSQL("CREATE INDEX `index_poem_items_profileId` ON `poem_items` (`profileId`)")
        v3.execSQL("CREATE INDEX `index_poem_items_topicId` ON `poem_items` (`topicId`)")
        v3.execSQL(
            """
            CREATE TABLE `study_questions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `topicId` INTEGER NOT NULL,
                `questionType` TEXT NOT NULL,
                `promptText` TEXT NOT NULL,
                `answerText` TEXT NOT NULL,
                `languageTag` TEXT NOT NULL,
                `sourceType` TEXT NOT NULL,
                `updatedAtEpochMs` INTEGER NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `kid_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        v3.execSQL("CREATE INDEX `index_study_questions_profileId` ON `study_questions` (`profileId`)")
        v3.execSQL("CREATE INDEX `index_study_questions_topicId` ON `study_questions` (`topicId`)")
        v3.execSQL(
            "INSERT INTO `kid_profiles` (`id`, `name`, `streakCount`, `totalStars`, `isDefault`, `createdAtEpochMs`) VALUES (1, 'Aarav', 3, 21, 1, 1000)",
        )
        v3.execSQL("INSERT INTO `subjects` (`id`, `profileId`, `name`, `languageTag`) VALUES (1, 1, 'English', 'en')")
        v3.execSQL("INSERT INTO `topics` (`id`, `subjectId`, `title`) VALUES (1, 1, 'Unit 1: Wake Up')")
        v3.execSQL("INSERT INTO `poem_items` (`id`, `profileId`, `topicId`, `title`, `bodyText`, `languageTag`, `sourceType`, `updatedAtEpochMs`) VALUES (1, 1, 1, 'Wake Up', 'Wake up it is a lovely day', 'en', 'MANUAL', 1500)")
        v3.close()

        val migratedDb = Room.databaseBuilder(context, BolBuddyDatabase::class.java, dbName)
            .addMigrations(*BolBuddyDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = PracticeDataRepository(migratedDb, clockMs = { 90_000L })
            val aarav = repo.ensureDefaultProfile()
            assertEquals("Class 1", aarav.activeClass)

            // A new class keeps the books of the old one. Going back to it and up again changes nothing in them.
            repo.saveTableSummary(aarav.id, TableSessionSummary(2, 10, 10, 0, emptyList(), 3))
            for (label in listOf("Class 2", "Class 1", "Class 3")) {
                repo.updateProfile(aarav.id, " Aarav S ", label)
                val changed = repo.observeProfiles().first().single { it.id == aarav.id }
                assertEquals("Aarav S" to label, changed.name to changed.activeClass)
                assertTrue("Expected the old poem to stay", repo.getPoemById(1L) != null)
                assertEquals(1, repo.getSubjectsForProfile(aarav.id).count { it.classLabel == label && it.name == "Maths" })
            }
            assertTrue(repo.observePracticeDays(aarav.id, "Class 3").first().isNotEmpty())

            // The timetable, new in version 6, works in a database that came from an old version.
            repo.addToPlan(aarav.id, PlanTarget(tableNumber = 7), setOf(1), 17 * 60)
            repo.saveExam(ExamEntity(subjectId = repo.getSubjectsForProfile(aarav.id).last().id, epochDay = 20475))
            val plan = repo.observePlan(aarav.id, "Class 3", LocalDate.of(2026, 1, 12)).first()
            assertEquals(1 to 1, plan.lessons.size to plan.exams.size)

            // A second child starts with the usual books of their class.
            val aanya = repo.createProfile("Aanya", initialClass = "Class 2")
            assertEquals("Class 2", aanya.activeClass)
            assertEquals(listOf("Maths", "English", "Hindi"), repo.getSubjectsForProfile(aanya.id).map { it.name })
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
