package com.bolbuddy.core.data

import androidx.room.withTransaction
import com.bolbuddy.core.domain.ACCURACY_GREEN_THRESHOLD
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.LittleKind
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.PoemSessionSummary
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.domain.PracticeDay
import com.bolbuddy.core.domain.QuizQuestionStatus
import com.bolbuddy.core.domain.StudyQuestionDraft
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizSummary
import com.bolbuddy.core.domain.TableSessionEngine
import com.bolbuddy.core.domain.TableSessionSummary
import com.bolbuddy.core.domain.TimesTableQuestions
import com.bolbuddy.core.domain.daysOfWeeklyLesson
import com.bolbuddy.core.domain.mostMissed
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Abstraction for persisting completed practice summaries (enables clean ViewModel testing).
 */
interface PracticeHistoryStore {
    suspend fun saveTableSummary(profileId: Long, summary: TableSessionSummary): Long
}

/** The rounds of the KG picture pages. */
interface LittleStore {
    /** How many rounds the child finished, to know which cards come next. */
    suspend fun countLittleRounds(profileId: Long, kind: LittleKind, languageTag: String, topicId: String? = null): Int
    suspend fun saveLittleRound(profileId: Long, kind: LittleKind, languageTag: String, heardCount: Int, topicId: String? = null): Long
}

/**
 * Persistence contract for Subjects (`en`/`hi` defaults), Chapters (`TopicEntity`), and Study Q&A/Blank/Meaning items.
 */
interface StudyContentStore {
    fun observeSubjects(profileId: Long): Flow<List<SubjectEntity>>
    suspend fun getSubjectsForProfile(profileId: Long): List<SubjectEntity>
    suspend fun ensureSubject(profileId: Long, name: String, languageTag: String): SubjectEntity

    /** The chapter with this title in one book. Without a [bookId] it is the first book of the subject. */
    suspend fun ensureChapter(subjectId: Long, chapterTitle: String, bookId: Long? = null): Chapter
    suspend fun getChaptersOfKid(profileId: Long): List<Chapter>
    suspend fun getChapter(topicId: Long): Chapter?
    suspend fun getBooksOf(subjectId: Long): List<BookEntity>
    suspend fun getStudyQuestionsForTopic(topicId: Long, questionType: StudyQuestionType? = null): List<StudyQuestionEntity>

    /** The same questions with new and weak ones first, for a lesson that may end before the last one. */
    suspend fun getWeakestQuestionsFirst(topicId: Long, questionType: StudyQuestionType? = null): List<StudyQuestionEntity> =
        getStudyQuestionsForTopic(topicId, questionType)

    /** Up to [limit] questions from all chapters of a subject, or of only one of its books, in any order. */
    suspend fun getMixedQuestions(subjectId: Long, bookId: Long?, limit: Int): List<StudyQuestionEntity>
    suspend fun saveStudyQuestions(
        topicId: Long,
        drafts: List<StudyQuestionDraft>,
        defaultLanguageTag: String,
        sourceType: String,
    ): Int
    suspend fun updateStudyQuestion(question: StudyQuestionEntity)
    suspend fun deleteStudyQuestion(questionId: Long)
    suspend fun deleteChapter(topicId: Long)

    /** [subjectId] is for a mix of chapters, which has no [topicId]. */
    suspend fun saveStudySummary(profileId: Long, summary: StudyQuizSummary, topicId: Long? = null, subjectId: Long? = null): Long

    /** Saves a round of table sums asked in any order. Its chapter title names the tables. */
    suspend fun saveTimesTableSummary(profileId: Long, summary: StudyQuizSummary): Long
}

/**
 * Persistence contract for saved poems, syllabus topics, and completed poem recitation runs.
 */
interface PoemStore {
    fun observePoems(profileId: Long): Flow<List<PoemItemEntity>>
    fun observeSubjects(profileId: Long): Flow<List<SubjectEntity>>
    suspend fun getPoemById(poemId: Long): PoemItemEntity?
    suspend fun getChaptersOfKid(profileId: Long): List<Chapter>
    suspend fun getChapter(topicId: Long): Chapter?
    suspend fun savePoem(
        profileId: Long,
        poemId: Long?,
        title: String,
        bodyText: String,
        languageTag: String,
        sourceType: String,
        topicId: Long? = null,
    ): Long
    suspend fun deletePoem(poemId: Long)
    suspend fun savePoemSummary(profileId: Long, summary: PoemSessionSummary, topicId: Long? = null): Long
}

/**
 * High-level local repository coordinating child profiles, default subjects, saved poems, and session logging.
 */
class PracticeDataRepository(
    private val database: BolBuddyDatabase,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) : PracticeHistoryStore, PoemStore, StudyContentStore, LittleStore {
    private val profileDao = database.kidProfileDao()
    private val syllabusDao = database.syllabusDao()
    private val sessionDao = database.practiceSessionDao()
    private val poemDao = database.poemDao()
    private val studyQuestionDao = database.studyQuestionDao()
    private val planDao = database.planDao()
    private val reportDao = database.reportDao()
    private val seedMutex = Mutex()

    fun observeProfiles(): Flow<List<KidProfileEntity>> = profileDao.observeProfiles()

    /** Books (subjects) of one class, each with its chapter counts. */
    fun observeBooks(profileId: Long, classLabel: String): Flow<List<SubjectBook>> =
        syllabusDao.observeBooks(profileId, classLabel, MODE_POEMS, learntPercent = ACCURACY_GREEN_THRESHOLD)

    /** Up to [limit] chapters to practise next in [classLabel], the most neglected first. */
    fun observeNextLessons(profileId: Long, classLabel: String, limit: Int): Flow<List<LessonSummary>> =
        syllabusDao.observeNextLessons(profileId, classLabel, limit)

    /** The chapters of one book, each with how much of it is learnt. */
    fun observeChapters(subjectId: Long): Flow<List<ChapterSummary>> =
        syllabusDao.observeChapters(subjectId, MODE_POEMS, learntPercent = ACCURACY_GREEN_THRESHOLD)

    /** Up to [limit] practised chapters of [classLabel] that are not learnt yet, the weakest first. */
    fun observeWeakestChapters(profileId: Long, classLabel: String, limit: Int): Flow<List<ChapterSummary>> =
        syllabusDao.observeWeakestChapters(profileId, classLabel, MODE_POEMS, learntPercent = ACCURACY_GREEN_THRESHOLD, limit)

    /** What can be practised in one chapter, one entry for each kind of question. */
    fun observeQuestionGroups(topicId: Long): Flow<List<QuestionGroup>> = studyQuestionDao.observeQuestionGroups(topicId)

    fun observePoemsInChapter(topicId: Long): Flow<List<PoemWithScore>> = poemDao.observePoemsInChapter(topicId, MODE_POEMS)

    fun observeChaptersOfKid(profileId: Long): Flow<List<Chapter>> = syllabusDao.observeChaptersOfKid(profileId)

    /** The poem to say in a chapter that has no questions, else `null`. */
    suspend fun findOnlyPoem(topicId: Long): Long? = poemDao.findOnlyPoem(topicId)

    /** The newest practice whose mistakes are not fixed yet, or `null`. */
    fun observeSessionToFix(profileId: Long): Flow<PracticeSessionEntity?> =
        sessionDao.observeSessionToFix(profileId)

    /** Tables this child has said without a mistake, from the whole history. */
    fun observeMasteredTables(profileId: Long): Flow<Set<Int>> =
        sessionDao.observeCleanTargets(profileId, MODE_TABLES, minPercent = MASTERED_TABLE_PERCENT).map { labels ->
            labels.mapNotNull(tableByLabel::get).toSet()
        }

    /** Picture rounds and poems finished since the start of [day]: the stars on the KG Home page. */
    fun observeLittleStars(profileId: Long, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Flow<Int> =
        sessionDao.observeRoundsSince(
            profileId,
            LittleKind.entries.map(::littleMode) + MODE_POEMS,
            day.atStartOfDay(zone).toInstant().toEpochMilli(),
        )

    /** The finished rounds of each picture topic in one language, by the topic's id. */
    fun observeTopicRounds(profileId: Long, languageTag: String): Flow<Map<String, Int>> =
        sessionDao.observeRoundsByLabel(profileId, littleMode(LittleKind.WORDS)).map { counts ->
            val before = littleLabel(languageTag, "")
            counts.filter { it.label.startsWith(before) }.associate { it.label.removePrefix(before) to it.rounds }
        }

    override suspend fun countLittleRounds(profileId: Long, kind: LittleKind, languageTag: String, topicId: String?): Int =
        sessionDao.countRounds(profileId, littleMode(kind), littleLabel(languageTag, topicId))

    /** It counts for the subject it belongs to. What was not heard is no mistake: it is left out, so it lowers no report. */
    override suspend fun saveLittleRound(profileId: Long, kind: LittleKind, languageTag: String, heardCount: Int, topicId: String?): Long {
        val subjectName = when {
            kind == LittleKind.NUMBERS -> SUBJECT_MATHS
            languageTag == PoemTextNormalizer.LANG_HINDI -> SUBJECT_HINDI
            else -> SUBJECT_ENGLISH
        }
        return recordSession(
            profileId = profileId,
            topicId = null,
            subjectId = ensureSubjectForClass(profileId, resolveActiveClass(profileId), subjectName, languageTag).id,
            mode = littleMode(kind),
            targetLabel = littleLabel(languageTag, topicId),
            redCount = 0,
            starsEarned = heardCount,
            accuracyPercent = 100,
            totalQuestions = heardCount,
            correctCount = heardCount,
        )
    }

    /** The timetable in [classLabel], with what was practised since [weekStart]. */
    fun observePlan(
        profileId: Long,
        classLabel: String,
        weekStart: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Flow<StudyPlan> = combine(
        planDao.observeLessons(profileId, classLabel),
        planDao.observeExams(profileId, classLabel, MODE_POEMS, ACCURACY_GREEN_THRESHOLD),
        planDao.observeRounds(profileId, classLabel),
        sessionDao.observePracticeSince(profileId, weekStart.atStartOfDay(zone).toInstant().toEpochMilli()),
    ) { lessons, exams, rounds, records ->
        StudyPlan(
            lessons = lessons,
            exams = exams,
            rounds = rounds,
            practised = practisedOnDays(records, zone),
        )
    }

    private fun practisedOnDays(records: List<PracticeRecord>, zone: ZoneId): Set<Pair<LocalDate, PlanTarget>> = records.map { record ->
        Instant.ofEpochMilli(record.completedAtEpochMs).atZone(zone).toLocalDate() to PlanTarget(
            topicId = record.topicId,
            kind = if (record.mode == MODE_POEMS) PlanTarget.POEM else record.questionType,
            tableNumber = tableByLabel[record.targetLabel].takeIf { record.topicId == null },
        )
    }.toSet()

    /**
     * What was planned since [from] (`null`: since the beginning) and whether it was done on that day, the newest first.
     * A lesson counts once its time is over, so nothing looks missed while the child can still be at it.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePastLessons(
        profileId: Long,
        classLabel: String,
        from: LocalDate?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Flow<List<PastLesson>> {
        fun Long.toTime() = Instant.ofEpochMilli(this).atZone(zone).toLocalDateTime()
        val fromEpochMs = from?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: 0L
        return planDao.observeLessons(profileId, classLabel, stillPlannedAt = fromEpochMs).flatMapLatest { lessons ->
            val planned = lessons.flatMap { lesson ->
                val timeIsOver = clockMs().toTime().minusMinutes(lesson.minutes?.toLong() ?: 0L)
                daysOfWeeklyLesson(
                    weekday = lesson.weekday,
                    minuteOfDay = lesson.minuteOfDay,
                    from = maxOf(lesson.addedAtEpochMs, fromEpochMs).toTime(),
                    until = listOfNotNull(timeIsOver, lesson.removedAtEpochMs?.toTime()).min(),
                ).filter(lesson::isOn).map { it to lesson }
            }
                .sortedWith(compareByDescending<Pair<LocalDate, PlannedLesson>> { it.first }.thenByDescending { it.second.minuteOfDay })
                .distinctBy { (day, lesson) -> day to lesson.target } // moved to a later time on that day: still one lesson
            val firstDay = planned.lastOrNull()?.first ?: return@flatMapLatest flowOf(emptyList())
            sessionDao.observePracticeSince(profileId, firstDay.atStartOfDay(zone).toInstant().toEpochMilli()).map { records ->
                val practised = practisedOnDays(records, zone).groupBy({ it.first }, { it.second })
                planned.map { (day, lesson) -> PastLesson(day, lesson, practised[day].orEmpty().any(lesson.target::isDoneBy)) }
            }
        }
    }

    /** What can be planned in [classLabel]. */
    suspend fun getPlanChoices(profileId: Long, classLabel: String): List<PlanChoice> =
        planDao.getChoices(profileId, classLabel, PlanTarget.POEM)

    /** Puts [target] into the timetable every week, on every one of [weekdays] (Monday is 1). */
    suspend fun addToPlan(profileId: Long, target: PlanTarget, weekdays: Set<Int>, minuteOfDay: Int, minutes: Int? = null) =
        planDao.putLessons(profileId, weekdays, minuteOfDay, minutes, target, onlyOnEpochDay = null, clockMs())

    /** Puts [target] into the timetable on [day] alone. */
    suspend fun addToPlanOnce(profileId: Long, target: PlanTarget, day: LocalDate, minuteOfDay: Int, minutes: Int? = null) =
        planDao.putLessons(profileId, setOf(day.dayOfWeek.value), minuteOfDay, minutes, target, day.toEpochDay(), clockMs())

    suspend fun removeFromPlan(lessonId: Long) = planDao.endLesson(lessonId, clockMs())

    /** Adds an exam, or changes the one with its id. Without [topicIds] and not about the whole subject, its chapters are not known yet. */
    suspend fun saveExam(exam: ExamEntity, topicIds: Set<Long> = emptySet()) = planDao.putExam(exam, topicIds)

    suspend fun getExamChapters(examId: Long): Set<Long> = planDao.getExamChapters(examId).toSet()

    suspend fun removeExam(examId: Long) = planDao.deleteExam(examId)

    /** Adds big exams of the year, still without days. */
    suspend fun addExamRounds(profileId: Long, classLabel: String, names: List<String>) =
        planDao.insertRounds(names.map { ExamRoundEntity(profileId = profileId, classLabel = classLabel, name = it.trim()) })

    suspend fun renameExamRound(roundId: Long, name: String) = planDao.renameRound(roundId, name.trim())

    /** The papers in it go with it. */
    suspend fun removeExamRound(roundId: Long) = planDao.deleteRound(roundId)

    suspend fun setExamDay(roundId: Long, slot: ExamSlot, day: LocalDate) = when (slot) {
        ExamSlot.FirstDay -> planDao.setFirstDay(roundId, day.toEpochDay())
        ExamSlot.LastDay -> planDao.setLastDay(roundId, day.toEpochDay())
        is ExamSlot.Paper -> planDao.setPaperDay(roundId, slot.subjectId, day.toEpochDay())
    }

    /** All practice in [classLabel] and in the tables, day by day. */
    fun observePracticeDays(profileId: Long, classLabel: String): Flow<List<PracticeDay>> =
        reportDao.observePracticeDays(profileId, classLabel, TABLE_MODES)

    fun observeWeakSpot(profileId: Long, classLabel: String): Flow<WeakSpot?> =
        reportDao.observeWeakSpot(profileId, classLabel, WRONG_TO_NEED_HELP)

    /** One book, or all tables when [subjectId] is `null`, since [from] or since the beginning. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeBookReport(
        profileId: Long,
        subjectId: Long?,
        from: LocalDate?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Flow<BookReport> {
        val fromMs = from?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: 0L
        return reportDao.observeFirstSessionSince(profileId, fromMs).distinctUntilChanged().flatMapLatest { first ->
            val beforeSession = first ?: NO_LIMIT
            if (subjectId == null) {
                observeTables(profileId, beforeSession, fromMs, hasBefore = from != null)
            } else {
                observeBook(subjectId, beforeSession, fromMs, hasBefore = from != null)
            }
        }
    }

    private fun observeBook(subjectId: Long, beforeSession: Long, fromMs: Long, hasBefore: Boolean): Flow<BookReport> = combine(
        observeChapters(subjectId),
        syllabusDao.observeChapters(subjectId, MODE_POEMS, ACCURACY_GREEN_THRESHOLD, beforeSession),
        reportDao.observeKindsInBook(subjectId, MODE_POEMS, fromMs),
    ) { chapters, chaptersBefore, kinds ->
        val before = chaptersBefore.associateBy { it.topicId }
        BookReport(
            parts = chapters.filter { it.itemCount > 0 }.map { chapter ->
                PartReport(
                    target = PlanTarget(topicId = chapter.topicId),
                    title = chapter.title,
                    percent = chapter.learntPercent,
                    percentBefore = if (hasBefore) before[chapter.topicId]?.learntPercent ?: 0 else null,
                    leftToLearn = chapter.itemCount - chapter.learntCount,
                    lastPractisedAtEpochMs = chapter.lastPractisedAtEpochMs,
                    bookTitle = chapter.bookTitle,
                )
            },
            kinds = kinds,
        )
    }

    private fun observeTables(profileId: Long, beforeSession: Long, fromMs: Long, hasBefore: Boolean): Flow<BookReport> {
        fun byTable(recitals: List<Recital>) = recitals.sortedBy { it.id }.associateBy { tableByLabel.getValue(it.targetLabel) }
        return combine(
            reportDao.observeNewestRecitals(profileId, tableByLabel.keys, TABLE_MODES),
            reportDao.observeNewestRecitals(profileId, tableByLabel.keys, TABLE_MODES, beforeSession),
            reportDao.observeKindsOfTables(profileId, TABLE_MODES, fromMs),
        ) { newest, newestBefore, kinds ->
            val before = byTable(newestBefore)
            BookReport(
                parts = byTable(newest).toSortedMap().map { (table, recital) ->
                    PartReport(
                        target = PlanTarget(tableNumber = table),
                        title = null,
                        percent = recital.accuracyPercent,
                        percentBefore = if (hasBefore) before[table]?.accuracyPercent ?: 0 else null,
                        leftToLearn = null,
                        lastPractisedAtEpochMs = recital.completedAtEpochMs,
                    )
                },
                kinds = kinds,
            )
        }
    }

    /** Every question and poem of one chapter with its newest tries. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeChapterReport(profileId: Long, topicId: Long): Flow<List<ItemReport>> = combine(
        reportDao.observeQuestionTries(topicId, TRIES_SHOWN),
        observePoemsInChapter(topicId).flatMapLatest { poems ->
            val reports = poems.map { (poem) ->
                observeRecital(profileId, ItemReport(poem.id, PlanTarget.POEM, poem.title), setOf(poem.title), topicId, listOf(MODE_POEMS), poem.title)
            }
            if (reports.isEmpty()) flowOf(emptyList()) else combine(reports) { it.toList() }
        },
    ) { tries, poems ->
        val triesByQuestion = tries.groupBy { it.questionId }
        studyQuestionDao.getQuestionsForTopic(topicId).map { it.toReport(triesByQuestion[it.id].orEmpty()) } + poems
    }

    private fun StudyQuestionEntity.toReport(tries: List<QuestionTry>) = ItemReport(
        id = id,
        kind = questionType,
        title = promptText,
        answer = answerText,
        tries = tries.map { ItemTry(it.matchPercent, it.isCorrect, it.completedAtEpochMs) },
        missed = if (questionType == StudyQuestionType.QA.name) {
            toQuizItem(index = 0).mostMissed(tries.mapNotNull { it.heardText }).take(MISSED_PARTS_SHOWN)
        } else {
            emptyList() // only right or wrong
        },
    )

    /** One table with the newest times it was said, in order or in any order. */
    fun observeTableReport(profileId: Long, table: Int): Flow<ItemReport> = observeRecital(
        profileId = profileId,
        item = ItemReport(table.toLong(), ItemReport.TABLE, title = ""),
        labels = tableByLabel.filterValues { it == table }.keys,
        topicId = null,
        modes = TABLE_MODES,
        missedIn = null, // a sum of this table can also be missed in a mix of tables
        missedPattern = "$table × %",
    )

    private fun observeRecital(
        profileId: Long,
        item: ItemReport,
        labels: Set<String>,
        topicId: Long?,
        modes: List<String>,
        missedIn: String?,
        missedPattern: String = "%",
    ): Flow<ItemReport> = reportDao.observeRecitals(profileId, labels, topicId, modes, TRIES_SHOWN).map { newestFirst ->
        item.copy(
            tries = newestFirst.asReversed().map {
                ItemTry(it.accuracyPercent, it.accuracyPercent >= ACCURACY_GREEN_THRESHOLD, it.completedAtEpochMs)
            },
            missed = newestFirst.lastOrNull()?.let { oldest ->
                reportDao.getMissed(profileId, oldest.id, topicId, modes, missedIn, missedPattern, MISSED_PARTS_SHOWN)
            }.orEmpty(),
        )
    }

    /**
     * Ensures at least one default kid profile and base subjects (`Maths`, `English`, `Hindi`) exist.
     */
    suspend fun ensureDefaultProfile(defaultName: String = "Little Learner"): KidProfileEntity =
        seedMutex.withLock {
            val existing = profileDao.getDefaultProfile()
            if (existing != null) return@withLock existing

            val newId = profileDao.insertProfile(
                KidProfileEntity(
                    name = defaultName,
                    isDefault = true,
                    createdAtEpochMs = clockMs(),
                    activeClass = "Class 1",
                ),
            )
            seedBaseSubjectsForClassUnlocked(profileId = newId, classLabel = "Class 1")
            profileDao.getProfileById(newId)!!
        }

    /**
     * Creates a new child profile from a name and a class, nothing more, and seeds base subjects
     * (`Maths`, `English`, `Hindi`) in [initialClass].
     */
    suspend fun createProfile(
        name: String,
        initialClass: String = "Class 1",
    ): KidProfileEntity = seedMutex.withLock {
        val cleanName = name.trim().ifEmpty { "Little Learner" }
        val normalizedClass = ClassCatalog.normalizeClassLabel(initialClass)
        val hasDefault = profileDao.getDefaultProfile() != null
        val newId = profileDao.insertProfile(
            KidProfileEntity(
                name = cleanName,
                isDefault = !hasDefault,
                createdAtEpochMs = clockMs(),
                activeClass = normalizedClass,
            ),
        )
        seedBaseSubjectsForClassUnlocked(profileId = newId, classLabel = normalizedClass)
        profileDao.getProfileById(newId)!!
    }

    /** Gives a child a new name or class. The books of the old class are kept, as an archive. */
    suspend fun updateProfile(profileId: Long, name: String, classLabel: String) = seedMutex.withLock {
        val profile = profileDao.getProfileById(profileId) ?: return@withLock
        val newClass = ClassCatalog.normalizeClassLabel(classLabel)
        database.withTransaction {
            profileDao.updateProfile(
                profileId = profileId,
                name = name.trim().ifEmpty { profile.name },
                activeClass = newClass,
            )
            if (newClass != profile.activeClass) seedBaseSubjectsForClassUnlocked(profileId, newClass)
        }
    }

    /** Deletes a child with all books, answers and plans. Does nothing for the only child. */
    suspend fun deleteProfile(profileId: Long) = seedMutex.withLock {
        database.withTransaction {
            profileDao.deleteProfile(profileId)
            profileDao.ensureOneIsDefault()
        }
    }

    /**
     * Persists a finished [TableSessionSummary], logs all captured mistakes.
     */
    override suspend fun saveTableSummary(profileId: Long, summary: TableSessionSummary): Long {
        val correct = (summary.stepsCompletedCount - summary.redCount).coerceIn(0, summary.totalSteps)
        val accuracy = if (summary.totalSteps == 0) 0 else (correct * 100) / summary.totalSteps
        val activeClass = resolveActiveClass(profileId)
        val subjects = syllabusDao.getSubjectsForProfile(profileId)
        val mathsSubjectId = subjects.firstOrNull {
            ClassCatalog.isMathsSubject(it.name) && it.classLabel.equals(activeClass, ignoreCase = true)
        }?.id ?: subjects.firstOrNull { ClassCatalog.isMathsSubject(it.name) }?.id
        return recordSession(
            profileId = profileId,
            topicId = null,
            subjectId = mathsSubjectId,
            mode = MODE_TABLES,
            targetLabel = "$TABLE_LABEL_PREFIX${summary.tableNumber}",
            redCount = summary.redCount,
            starsEarned = summary.starsEarned,
            accuracyPercent = accuracy,
            totalQuestions = summary.totalSteps,
            correctCount = correct,
            mistakes = summary.mistakes.map { mistake ->
                MistakeRecordEntity(
                    sessionId = 0L,
                    expectedText = mistake.expectedEquation,
                    heardText = mistake.heardText,
                    mistakeType = mistake.type.name,
                )
            },
        )
    }

    /**
     * Persists a finished [RandomTableQuizSummary], logs missed questions.
     */
    override suspend fun saveTimesTableSummary(profileId: Long, summary: StudyQuizSummary): Long {
        val activeClass = resolveActiveClass(profileId)
        val subjects = syllabusDao.getSubjectsForProfile(profileId)
        val mathsSubjectId = subjects.firstOrNull {
            ClassCatalog.isMathsSubject(it.name) && it.classLabel.equals(activeClass, ignoreCase = true)
        }?.id ?: subjects.firstOrNull { ClassCatalog.isMathsSubject(it.name) }?.id
        return recordSession(
            profileId = profileId,
            topicId = null,
            subjectId = mathsSubjectId,
            mode = MODE_RANDOM_TABLES,
            targetLabel = summary.chapterTitle,
            redCount = summary.redCount,
            starsEarned = summary.starsEarned,
            accuracyPercent = summary.accuracyPercent,
            totalQuestions = summary.totalQuestions,
            correctCount = summary.correctCount,
            mistakes = summary.mistakes.map { mistake ->
                MistakeRecordEntity(
                    sessionId = 0L,
                    expectedText = summary.answeredItems.first { it.index == mistake.itemIndex }.correctionDisplay,
                    heardText = mistake.heardText,
                    mistakeType = mistake.mistakeType.name,
                )
            },
        )
    }

    /**
     * Persists a finished [PoemSessionSummary], logs missed/wrong lines.
     */
    override suspend fun savePoemSummary(profileId: Long, summary: PoemSessionSummary, topicId: Long?): Long {
        val topic = topicId?.let { syllabusDao.getChapter(it) }
        val subject = topic?.let { syllabusDao.getSubjectById(it.subjectId) }
        val accuracy = if (summary.totalLines == 0) 0 else (summary.correctCount * 100) / summary.totalLines
        return recordSession(
            profileId = profileId,
            topicId = topicId,
            subjectId = subject?.id,
            mode = MODE_POEMS,
            targetLabel = summary.poemTitle.ifBlank { "Untitled Poem" },
            redCount = summary.redCount,
            starsEarned = summary.starsEarned,
            accuracyPercent = accuracy,
            totalQuestions = summary.totalLines,
            correctCount = summary.correctCount,
            mistakes = summary.mistakes.map { mistake ->
                MistakeRecordEntity(
                    sessionId = 0L,
                    expectedText = mistake.expectedLine,
                    heardText = mistake.heardText,
                    mistakeType = mistake.type.name,
                )
            },
        )
    }

    /**
     * Persists a finished [StudyQuizSummary] (Q&A, Blanks, Word Meanings) with subject & accuracy metrics.
     */
    override suspend fun saveStudySummary(profileId: Long, summary: StudyQuizSummary, topicId: Long?, subjectId: Long?): Long {
        val topic = topicId?.let { syllabusDao.getChapter(it) }
        val subject = (topic?.subjectId ?: subjectId)?.let { syllabusDao.getSubjectById(it) }
        // A question deleted in the meantime must not stop the rest from being saved.
        val existingIds = studyQuestionDao.findExisting(summary.answeredItems.map { it.id }).toSet()
        return recordSession(
            profileId = profileId,
            topicId = topicId,
            subjectId = subject?.id,
            mode = MODE_STUDY_QA,
            targetLabel = "${summary.subjectName}: ${summary.chapterTitle}".trim(),
            redCount = summary.redCount,
            starsEarned = summary.starsEarned,
            accuracyPercent = summary.accuracyPercent,
            totalQuestions = summary.totalQuestions,
            correctCount = summary.correctCount,
            attempts = summary.answeredItems.filter { it.id in existingIds }.map { item ->
                ItemAttemptEntity(
                    sessionId = 0L,
                    questionId = item.id,
                    isCorrect = item.status == QuizQuestionStatus.CORRECT,
                    matchPercent = item.lastAccuracyPercent,
                    heardText = item.heardText,
                )
            },
        )
    }

    private suspend fun recordSession(
        profileId: Long,
        topicId: Long?,
        subjectId: Long?,
        mode: String,
        targetLabel: String,
        redCount: Int,
        starsEarned: Int,
        accuracyPercent: Int,
        totalQuestions: Int,
        correctCount: Int,
        mistakes: List<MistakeRecordEntity> = emptyList(),
        attempts: List<ItemAttemptEntity> = emptyList(),
    ): Long {
        val session = PracticeSessionEntity(
            profileId = profileId,
            topicId = topicId,
            mode = mode,
            targetLabel = targetLabel,
            redCount = redCount,
            starsEarned = starsEarned,
            completedAtEpochMs = clockMs(),
            subjectId = subjectId,
            accuracyPercent = accuracyPercent,
            totalQuestions = totalQuestions,
            correctCount = correctCount,
        )
        return sessionDao.record(session, mistakes, attempts)
    }

    override fun observePoems(profileId: Long): Flow<List<PoemItemEntity>> =
        poemDao.observePoems(profileId)

    override fun observeSubjects(profileId: Long): Flow<List<SubjectEntity>> =
        syllabusDao.observeSubjects(profileId)

    override suspend fun getPoemById(poemId: Long): PoemItemEntity? =
        poemDao.getPoemById(poemId)

    override suspend fun getChaptersOfKid(profileId: Long): List<Chapter> =
        syllabusDao.getChaptersOfKid(profileId)

    override suspend fun getChapter(topicId: Long): Chapter? =
        syllabusDao.getChapter(topicId)

    override suspend fun getSubjectsForProfile(profileId: Long): List<SubjectEntity> =
        syllabusDao.getSubjectsForProfile(profileId)

    override suspend fun ensureSubject(profileId: Long, name: String, languageTag: String): SubjectEntity {
        val activeClass = resolveActiveClass(profileId)
        return ensureSubjectForClass(
            profileId = profileId,
            classLabel = activeClass,
            name = name,
            languageTag = languageTag,
        )
    }

    /**
     * Ensures [name] exists in [classLabel] for [profileId], enforcing English/Hindi fixed languages.
     */
    suspend fun ensureSubjectForClass(
        profileId: Long,
        classLabel: String,
        name: String,
        languageTag: String,
    ): SubjectEntity = seedMutex.withLock {
        val cleanName = name.trim().ifEmpty { SUBJECT_ENGLISH }
        val normalizedClass = ClassCatalog.normalizeClassLabel(classLabel)
        val safeLang = ClassCatalog.defaultLanguageForSubject(cleanName, languageTag)
        val existing = syllabusDao.getSubjectsForProfileAndClass(profileId, normalizedClass)
            .firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
        if (existing != null) return@withLock existing
        val id = syllabusDao.insertSubject(
            SubjectEntity(
                profileId = profileId,
                name = cleanName,
                languageTag = safeLang,
                classLabel = normalizedClass,
            ),
        )
        SubjectEntity(
            id = id,
            profileId = profileId,
            name = cleanName,
            languageTag = safeLang,
            classLabel = normalizedClass,
        )
    }

    override suspend fun ensureChapter(subjectId: Long, chapterTitle: String, bookId: Long?): Chapter =
        seedMutex.withLock { ensureChapterUnlocked(subjectId, chapterTitle.trim().ifEmpty { "Chapter 1" }, bookId) }

    private suspend fun ensureChapterUnlocked(subjectId: Long, title: String, bookId: Long? = null): Chapter = database.withTransaction {
        val book = bookId ?: syllabusDao.getBooksOf(subjectId).firstOrNull()?.id ?: syllabusDao.insertBook(BookEntity(subjectId = subjectId))
        syllabusDao.findChapterByTitle(book, title)
            ?: syllabusDao.getChapter(syllabusDao.insertTopic(TopicEntity(bookId = book, title = title)))!!
    }

    /** The books of one subject. None, or a single one without a title: the subject is not divided into books. */
    fun observeBooksOf(subjectId: Long): Flow<List<BookEntity>> = syllabusDao.observeBooksOf(subjectId)

    /**
     * Adds a book to a subject and returns it. The chapters saved until now stay together in the book called [firstTitle].
     * Without [firstTitle] there are none, and their empty book becomes the new one.
     */
    suspend fun addBook(subjectId: Long, title: String, firstTitle: String?): Long = database.withTransaction {
        val unnamed = syllabusDao.getBooksOf(subjectId).firstOrNull { it.title.isEmpty() }
        if (unnamed != null) syllabusDao.renameBook(unnamed.id, (firstTitle ?: title).trim())
        if (unnamed != null && firstTitle == null) unnamed.id else syllabusDao.insertBook(BookEntity(subjectId = subjectId, title = title.trim()))
    }

    override suspend fun getBooksOf(subjectId: Long): List<BookEntity> = syllabusDao.getBooksOf(subjectId)

    suspend fun renameBook(bookId: Long, title: String) = syllabusDao.renameBook(bookId, title.trim())

    /** Deletes a book with its chapters. What was practised in it stays in the reports of the subject. */
    suspend fun deleteBook(bookId: Long) = database.withTransaction {
        poemDao.deletePoemsOfBook(bookId) // the database itself would keep them, on no page
        syllabusDao.deleteBook(bookId)
    }

    suspend fun renameChapter(topicId: Long, title: String) = syllabusDao.renameTopic(topicId, title.trim())

    /** The language stays, except that English and Hindi have their own. */
    suspend fun renameSubject(subjectId: Long, name: String) {
        val subject = syllabusDao.getSubjectById(subjectId) ?: return
        syllabusDao.renameSubject(subjectId, name.trim(), ClassCatalog.defaultLanguageForSubject(name, subject.languageTag))
    }

    /** Deletes a subject with its books, exams and everything practised in them. Tables and picture rounds belong to the child and stay. */
    suspend fun deleteSubject(subjectId: Long) = database.withTransaction {
        sessionDao.deletePracticeOfSubject(subjectId, listOf(MODE_POEMS, MODE_STUDY_QA))
        sessionDao.forgetSubject(subjectId)
        poemDao.deletePoemsOfSubject(subjectId) // the database itself would keep them, on no page
        syllabusDao.deleteSubject(subjectId)
    }

    override suspend fun getWeakestQuestionsFirst(topicId: Long, questionType: StudyQuestionType?): List<StudyQuestionEntity> =
        studyQuestionDao.getWeakestFirst(topicId, questionType?.name)

    override suspend fun getStudyQuestionsForTopic(
        topicId: Long,
        questionType: StudyQuestionType?,
    ): List<StudyQuestionEntity> = if (questionType == null) {
        studyQuestionDao.getQuestionsForTopic(topicId)
    } else {
        studyQuestionDao.getQuestionsForTopicAndType(topicId, questionType.name)
    }

    override suspend fun saveStudyQuestions(
        topicId: Long,
        drafts: List<StudyQuestionDraft>,
        defaultLanguageTag: String,
        sourceType: String,
    ): Int {
        val cleanDrafts = drafts.mapNotNull { it.completed() }
        if (cleanDrafts.isEmpty()) return 0
        val now = clockMs()
        val safeDefault = normalizeLangTag(defaultLanguageTag)
        val entities = cleanDrafts.map { draft ->
            StudyQuestionEntity(
                topicId = topicId,
                questionType = draft.type.name,
                promptText = draft.promptText,
                answerText = draft.answerText,
                languageTag = draft.languageOverrideTag?.let(::normalizeLangTag) ?: safeDefault,
                sourceType = sourceType,
                updatedAtEpochMs = now,
            )
        }
        return studyQuestionDao.insertQuestions(entities).size
    }

    override suspend fun updateStudyQuestion(question: StudyQuestionEntity) {
        studyQuestionDao.updateQuestion(
            question.copy(
                promptText = question.promptText.trim(),
                answerText = question.answerText.trim(),
                languageTag = normalizeLangTag(question.languageTag),
                updatedAtEpochMs = clockMs(),
            ),
        )
    }

    override suspend fun deleteStudyQuestion(questionId: Long) {
        studyQuestionDao.deleteQuestionById(questionId)
    }

    override suspend fun getMixedQuestions(subjectId: Long, bookId: Long?, limit: Int): List<StudyQuestionEntity> =
        studyQuestionDao.getMixedQuestions(subjectId, bookId, StudyQuestionType.DICTATION.name, limit)

    override suspend fun deleteChapter(topicId: Long) {
        database.withTransaction {
            poemDao.deletePoemsByTopic(topicId) // the database itself would keep them, on no page
            syllabusDao.deleteTopicById(topicId)
        }
    }

    override suspend fun savePoem(
        profileId: Long,
        poemId: Long?,
        title: String,
        bodyText: String,
        languageTag: String,
        sourceType: String,
        topicId: Long?,
    ): Long {
        val normalizedTitle = title.trim().ifEmpty { "Untitled Poem" }
        val normalizedBody = bodyText.trim()
        require(normalizedBody.isNotEmpty()) { "Poem text cannot be blank" }
        val now = clockMs()
        val existing = poemId?.takeIf { it > 0L }?.let { poemDao.getPoemById(it) }
        return if (existing != null) {
            poemDao.updatePoem(
                existing.copy(
                    topicId = topicId,
                    title = normalizedTitle,
                    bodyText = normalizedBody,
                    languageTag = languageTag,
                    sourceType = sourceType,
                    updatedAtEpochMs = now,
                ),
            )
            existing.id
        } else {
            poemDao.insertPoem(
                PoemItemEntity(
                    profileId = profileId,
                    topicId = topicId,
                    title = normalizedTitle,
                    bodyText = normalizedBody,
                    languageTag = languageTag,
                    sourceType = sourceType,
                    updatedAtEpochMs = now,
                ),
            )
        }
    }

    override suspend fun deletePoem(poemId: Long) {
        poemDao.deletePoemById(poemId)
    }

    private suspend fun seedBaseSubjectsForClassUnlocked(profileId: Long, classLabel: String) {
        val normalizedClass = ClassCatalog.normalizeClassLabel(classLabel)
        val existing = syllabusDao.getSubjectsForProfileAndClass(profileId, normalizedClass)
        listOf(
            SUBJECT_MATHS to PoemTextNormalizer.LANG_ENGLISH,
            SUBJECT_ENGLISH to PoemTextNormalizer.LANG_ENGLISH,
            SUBJECT_HINDI to PoemTextNormalizer.LANG_HINDI,
        ).forEach { (subjectName, defaultLang) ->
            if (existing.none { it.name.equals(subjectName, ignoreCase = true) }) {
                syllabusDao.insertSubject(
                    SubjectEntity(
                        profileId = profileId,
                        name = subjectName,
                        languageTag = defaultLang,
                        classLabel = normalizedClass,
                    ),
                )
            }
        }
    }

    private suspend fun resolveActiveClass(profileId: Long): String =
        ClassCatalog.normalizeClassLabel(profileDao.getProfileById(profileId)?.activeClass)

    private fun normalizeLangTag(raw: String): String =
        if (raw.trim().equals(PoemTextNormalizer.LANG_HINDI, ignoreCase = true)) {
            PoemTextNormalizer.LANG_HINDI
        } else {
            PoemTextNormalizer.LANG_ENGLISH
        }

    companion object {
        const val MODE_TABLES = "TABLES"
        const val MODE_RANDOM_TABLES = "RANDOM_TABLES"
        const val MODE_POEMS = "POEMS"
        const val MODE_STUDY_QA = "STUDY_QA"

        /** The [PracticeSessionEntity.mode] of a KG round. */
        private fun littleMode(kind: LittleKind) = "LITTLE_${kind.name}"

        /** The [PracticeSessionEntity.targetLabel] of a KG round: the language, and for words the topic after it. */
        private fun littleLabel(languageTag: String, topicId: String?) = listOfNotNull(languageTag, topicId).joinToString(" ")
        private val TABLE_MODES = listOf(MODE_TABLES, MODE_RANDOM_TABLES)

        /** One slip is no reason to say that a child needs help. */
        private const val WRONG_TO_NEED_HELP = 2

        /** As many bars as fit on a small phone. */
        private const val TRIES_SHOWN = 7
        private const val MISSED_PARTS_SHOWN = 2
        private const val TABLE_LABEL_PREFIX = "Table of "

        /** The names under which practice of one single table is saved, in order and in any order. */
        private val tableByLabel: Map<String, Int> = (TableSessionEngine.MIN_TABLE..TableSessionEngine.MAX_TABLE)
            .flatMap { listOf("$TABLE_LABEL_PREFIX$it" to it, TimesTableQuestions.label(it..it) to it) }.toMap()
        private const val MASTERED_TABLE_PERCENT = 90
        const val SUBJECT_MATHS = "Maths"
        const val SUBJECT_ENGLISH = "English"
        const val SUBJECT_HINDI = "Hindi"
    }
}
