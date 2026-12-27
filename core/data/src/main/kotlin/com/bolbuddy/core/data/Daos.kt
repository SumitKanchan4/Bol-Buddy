package com.bolbuddy.core.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.bolbuddy.core.domain.MissedPart
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.PracticeDay
import kotlinx.coroutines.flow.Flow

/**
 * Data access operations for child profiles.
 */
@Dao
interface KidProfileDao {
    @Query("SELECT * FROM kid_profiles ORDER BY isDefault DESC, id ASC")
    fun observeProfiles(): Flow<List<KidProfileEntity>>

    @Query("SELECT * FROM kid_profiles WHERE id = :profileId LIMIT 1")
    suspend fun getProfileById(profileId: Long): KidProfileEntity?

    @Query("SELECT * FROM kid_profiles WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultProfile(): KidProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: KidProfileEntity): Long

    @Query("UPDATE kid_profiles SET name = :name, activeClass = :activeClass WHERE id = :profileId")
    suspend fun updateProfile(profileId: Long, name: String, activeClass: String)

    /** Everything of this child goes with it. The last child stays: the app cannot work without one. */
    @Query("DELETE FROM kid_profiles WHERE id = :profileId AND (SELECT COUNT(*) FROM kid_profiles) > 1")
    suspend fun deleteProfile(profileId: Long)

    @Query(
        "UPDATE kid_profiles SET isDefault = 1 WHERE id = (SELECT MIN(id) FROM kid_profiles) " +
            "AND NOT EXISTS (SELECT 1 FROM kid_profiles WHERE isDefault = 1)",
    )
    suspend fun ensureOneIsDefault()
}

private const val QUESTIONS_IN_CHAPTER = "(SELECT COUNT(*) FROM study_questions q WHERE q.topicId = t.id)"
private const val POEMS_IN_CHAPTER = "(SELECT COUNT(*) FROM poem_items m WHERE m.topicId = t.id)"

/** For [SyllabusDao.observeChapters]: count every practice up to now. */
internal const val NO_LIMIT = Long.MAX_VALUE

/**
 * A question is learnt when its newest answer was right, a poem when it was last said well.
 * Only practice before `:beforeSession` counts. Its ids grow with time, so this also tells what was learnt at an earlier day.
 */
private const val LEARNT_IN_CHAPTER = """
    ((SELECT COUNT(*) FROM study_questions q
        INNER JOIN item_attempts a ON a.id = (SELECT id FROM item_attempts
            WHERE questionId = q.id AND sessionId < :beforeSession ORDER BY id DESC LIMIT 1)
        WHERE q.topicId = t.id AND a.isCorrect = 1)
    + (SELECT COUNT(*) FROM poem_items m WHERE m.topicId = t.id AND (
        SELECT p.accuracyPercent FROM practice_sessions p
        WHERE p.topicId = t.id AND p.mode = :poemMode AND p.targetLabel = m.title AND p.id < :beforeSession
        ORDER BY p.id DESC LIMIT 1) >= :learntPercent))"""

/** Everything a [ChapterSummary] shows, for a query over `chapters t`. */
private const val CHAPTER_SUMMARY = """
    SELECT t.id AS topicId, t.title AS title,
        $QUESTIONS_IN_CHAPTER AS questionCount,
        $POEMS_IN_CHAPTER AS poemCount,
        $LEARNT_IN_CHAPTER AS learntCount,
        EXISTS (SELECT 1 FROM item_attempts a INNER JOIN study_questions q ON q.id = a.questionId WHERE q.topicId = t.id)
            OR EXISTS (SELECT 1 FROM practice_sessions p WHERE p.topicId = t.id AND p.mode = :poemMode) AS isStarted,
        (SELECT MAX(p.completedAtEpochMs) FROM practice_sessions p WHERE p.topicId = t.id) AS lastPractisedAtEpochMs,
        (SELECT COUNT(*) FROM practice_sessions p WHERE p.topicId = t.id) AS practiceCount,
        t.bookId, t.bookTitle"""

/**
 * Data access operations for the scalable Profile → Subject → Book → Chapter hierarchy.
 */
@Dao
interface SyllabusDao {
    @Query("SELECT * FROM subjects WHERE profileId = :profileId ORDER BY id ASC")
    fun observeSubjects(profileId: Long): Flow<List<SubjectEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubject(subject: SubjectEntity): Long

    /** A chapter is learnt when at least [learntPercent] of what is saved in it is learnt. */
    @Query(
        """
        SELECT s.*, COUNT(t.id) AS chapterCount,
            COUNT(CASE WHEN $QUESTIONS_IN_CHAPTER + $POEMS_IN_CHAPTER > 0
                AND $LEARNT_IN_CHAPTER * 100 >= :learntPercent * ($QUESTIONS_IN_CHAPTER + $POEMS_IN_CHAPTER)
            THEN 1 END) AS learntChapterCount
        FROM subjects s LEFT JOIN books b ON b.subjectId = s.id LEFT JOIN topics t ON t.bookId = b.id
        WHERE s.profileId = :profileId AND s.classLabel = :classLabel
        GROUP BY s.id ORDER BY s.id ASC
        """,
    )
    fun observeBooks(
        profileId: Long,
        classLabel: String,
        poemMode: String,
        learntPercent: Int,
        beforeSession: Long = NO_LIMIT,
    ): Flow<List<SubjectBook>>

    /** Chapters with something to practise: never practised first, then the one left alone the longest. */
    @Query(
        """
        SELECT t.id AS topicId, t.title AS title, s.name AS subjectName,
            COUNT(q.id) AS questionCount,
            CASE WHEN MIN(q.questionType) = MAX(q.questionType) THEN MIN(q.questionType) END AS onlyQuestionType,
            (SELECT p.accuracyPercent FROM practice_sessions p WHERE p.topicId = t.id
                ORDER BY p.completedAtEpochMs DESC LIMIT 1) AS lastAccuracyPercent
        FROM chapters t
        INNER JOIN subjects s ON s.id = t.subjectId
        LEFT JOIN study_questions q ON q.topicId = t.id
        WHERE s.profileId = :profileId AND s.classLabel = :classLabel
            AND (q.id IS NOT NULL OR EXISTS (SELECT 1 FROM poem_items m WHERE m.topicId = t.id))
        GROUP BY t.id
        ORDER BY (SELECT MAX(p.completedAtEpochMs) FROM practice_sessions p WHERE p.topicId = t.id) ASC, t.id ASC
        LIMIT :limit
        """,
    )
    fun observeNextLessons(profileId: Long, classLabel: String, limit: Int): Flow<List<LessonSummary>>

    @Query(
        """
        $CHAPTER_SUMMARY
        FROM chapters t WHERE t.subjectId = :subjectId ORDER BY t.bookId, t.id
        """,
    )
    fun observeChapters(
        subjectId: Long,
        poemMode: String,
        learntPercent: Int,
        beforeSession: Long = NO_LIMIT,
    ): Flow<List<ChapterSummary>>

    /** Chapters already practised where less than [learntPercent] is learnt, the least first. */
    @Query(
        """
        $CHAPTER_SUMMARY
        FROM chapters t INNER JOIN subjects s ON s.id = t.subjectId
        WHERE s.profileId = :profileId AND s.classLabel = :classLabel AND isStarted
            AND learntCount * 100 < :learntPercent * (questionCount + poemCount)
        ORDER BY learntCount * 100 / (questionCount + poemCount), t.id LIMIT :limit
        """,
    )
    fun observeWeakestChapters(
        profileId: Long,
        classLabel: String,
        poemMode: String,
        learntPercent: Int,
        limit: Int,
        beforeSession: Long = NO_LIMIT,
    ): Flow<List<ChapterSummary>>

    @Query("SELECT t.* FROM chapters t INNER JOIN subjects s ON s.id = t.subjectId WHERE s.profileId = :profileId ORDER BY s.id, t.bookId, t.id")
    fun observeChaptersOfKid(profileId: Long): Flow<List<Chapter>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTopic(topic: TopicEntity): Long

    @Query("SELECT * FROM subjects WHERE profileId = :profileId ORDER BY id ASC")
    suspend fun getSubjectsForProfile(profileId: Long): List<SubjectEntity>

    @Query("SELECT t.* FROM chapters t INNER JOIN subjects s ON s.id = t.subjectId WHERE s.profileId = :profileId ORDER BY s.id, t.bookId, t.id")
    suspend fun getChaptersOfKid(profileId: Long): List<Chapter>

    @Query("SELECT * FROM chapters WHERE id = :topicId")
    suspend fun getChapter(topicId: Long): Chapter?

    @Query("SELECT * FROM subjects WHERE id = :subjectId LIMIT 1")
    suspend fun getSubjectById(subjectId: Long): SubjectEntity?

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND LOWER(title) = LOWER(:title) LIMIT 1")
    suspend fun findChapterByTitle(bookId: Long, title: String): Chapter?

    @Query("SELECT * FROM books WHERE subjectId = :subjectId ORDER BY id")
    fun observeBooksOf(subjectId: Long): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE subjectId = :subjectId ORDER BY id")
    suspend fun getBooksOf(subjectId: Long): List<BookEntity>

    @Insert
    suspend fun insertBook(book: BookEntity): Long

    @Query("UPDATE books SET title = :title WHERE id = :bookId")
    suspend fun renameBook(bookId: Long, title: String)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteBook(bookId: Long)

    @Query("UPDATE topics SET title = :title WHERE id = :topicId")
    suspend fun renameTopic(topicId: Long, title: String)

    @Query("UPDATE subjects SET name = :name, languageTag = :languageTag WHERE id = :subjectId")
    suspend fun renameSubject(subjectId: Long, name: String, languageTag: String)

    @Query("DELETE FROM subjects WHERE id = :subjectId")
    suspend fun deleteSubject(subjectId: Long)

    @Query("DELETE FROM topics WHERE id = :topicId")
    suspend fun deleteTopicById(topicId: Long)

    @Query("SELECT * FROM subjects WHERE profileId = :profileId AND classLabel = :classLabel ORDER BY id ASC")
    suspend fun getSubjectsForProfileAndClass(profileId: Long, classLabel: String): List<SubjectEntity>
}

/**
 * Data access operations for saved study questions (Q&A, Blanks, Word Meanings).
 */
@Dao
interface StudyQuestionDao {
    @Query(
        """
        SELECT q.questionType AS questionType, COUNT(*) AS itemCount, COUNT(a.id) AS triedCount,
            COALESCE(SUM(a.isCorrect), 0) AS learntCount,
            CAST(ROUND(AVG(a.matchPercent)) AS INTEGER) AS averageMatchPercent
        FROM study_questions q
        LEFT JOIN item_attempts a ON a.id = (SELECT MAX(id) FROM item_attempts WHERE questionId = q.id)
        WHERE q.topicId = :topicId GROUP BY q.questionType
        """,
    )
    fun observeQuestionGroups(topicId: Long): Flow<List<QuestionGroup>>

    /** Questions from every chapter of one subject, or of only one of its books, in any order. [exceptType] has a page of its own. */
    @Query(
        """
        SELECT q.* FROM study_questions q INNER JOIN chapters t ON t.id = q.topicId
        WHERE t.subjectId = :subjectId AND (:bookId IS NULL OR t.bookId = :bookId) AND q.questionType != :exceptType ORDER BY RANDOM() LIMIT :limit
        """,
    )
    suspend fun getMixedQuestions(subjectId: Long, bookId: Long?, exceptType: String, limit: Int): List<StudyQuestionEntity>

    @Query("SELECT id FROM study_questions WHERE id IN (:questionIds)")
    suspend fun findExisting(questionIds: List<Long>): List<Long>

    @Query("SELECT * FROM study_questions WHERE topicId = :topicId ORDER BY id ASC")
    suspend fun getQuestionsForTopic(topicId: Long): List<StudyQuestionEntity>

    @Query("SELECT * FROM study_questions WHERE topicId = :topicId AND questionType = :questionType ORDER BY id ASC")
    suspend fun getQuestionsForTopicAndType(topicId: Long, questionType: String): List<StudyQuestionEntity>

    /** New questions and those wrong the last time come first, then the ones not asked for the longest. */
    @Query(
        """
        SELECT q.* FROM study_questions q
        LEFT JOIN item_attempts a ON a.id = (SELECT MAX(id) FROM item_attempts WHERE questionId = q.id)
        WHERE q.topicId = :topicId AND (:questionType IS NULL OR q.questionType = :questionType)
        ORDER BY COALESCE(a.isCorrect, 0), COALESCE(a.id, 0), q.id
        """,
    )
    suspend fun getWeakestFirst(topicId: Long, questionType: String?): List<StudyQuestionEntity>

    @Query("SELECT * FROM study_questions WHERE id = :questionId LIMIT 1")
    suspend fun getQuestionById(questionId: Long): StudyQuestionEntity?

    @Insert
    suspend fun insertQuestions(questions: List<StudyQuestionEntity>): List<Long>

    @Update
    suspend fun updateQuestion(question: StudyQuestionEntity)

    @Query("DELETE FROM study_questions WHERE id = :questionId")
    suspend fun deleteQuestionById(questionId: Long)
}

/**
 * Data access operations for saved poems and recitation texts.
 */
@Dao
interface PoemDao {
    @Query("SELECT * FROM poem_items WHERE profileId = :profileId ORDER BY updatedAtEpochMs DESC, id DESC")
    fun observePoems(profileId: Long): Flow<List<PoemItemEntity>>

    @Query(
        """
        SELECT m.*, (SELECT p.accuracyPercent FROM practice_sessions p
            WHERE p.topicId = m.topicId AND p.mode = :poemMode AND p.targetLabel = m.title
            ORDER BY p.id DESC LIMIT 1) AS lastAccuracyPercent
        FROM poem_items m WHERE m.topicId = :topicId ORDER BY m.id ASC
        """,
    )
    fun observePoemsInChapter(topicId: Long, poemMode: String): Flow<List<PoemWithScore>>

    /** The poem to say when a chapter has nothing else to practise, else `null`. */
    @Query(
        """
        SELECT id FROM poem_items WHERE topicId = :topicId
            AND NOT EXISTS (SELECT 1 FROM study_questions WHERE topicId = :topicId)
        ORDER BY id ASC LIMIT 1
        """,
    )
    suspend fun findOnlyPoem(topicId: Long): Long?

    @Query("SELECT * FROM poem_items WHERE id = :poemId LIMIT 1")
    suspend fun getPoemById(poemId: Long): PoemItemEntity?

    @Insert
    suspend fun insertPoem(poem: PoemItemEntity): Long

    @Update
    suspend fun updatePoem(poem: PoemItemEntity)

    @Query("DELETE FROM poem_items WHERE id = :poemId")
    suspend fun deletePoemById(poemId: Long)

    @Query("DELETE FROM poem_items WHERE topicId = :topicId")
    suspend fun deletePoemsByTopic(topicId: Long)

    @Query("DELETE FROM poem_items WHERE topicId IN (SELECT id FROM chapters WHERE subjectId = :subjectId)")
    suspend fun deletePoemsOfSubject(subjectId: Long)

    @Query("DELETE FROM poem_items WHERE topicId IN (SELECT id FROM topics WHERE bookId = :bookId)")
    suspend fun deletePoemsOfBook(bookId: Long)
}

/**
 * Data access operations for the timetable: weekly lessons and exam days.
 */
@Dao
interface PlanDao {
    /** The lessons that are in the timetable now, or with [stillPlannedAt] also those taken out since then. */
    @Query(
        """
        SELECT p.*, t.title AS title, s.name AS subjectName, COUNT(q.id) AS questionCount,
            CASE WHEN MIN(q.questionType) = MAX(q.questionType) THEN MIN(q.questionType) END AS onlyQuestionType
        FROM plan_items p
        LEFT JOIN topics t ON t.id = p.topicId
        LEFT JOIN books b ON b.id = t.bookId
        LEFT JOIN subjects s ON s.id = b.subjectId
        LEFT JOIN study_questions q ON q.topicId = p.topicId AND (p.kind IS NULL OR q.questionType = p.kind)
        WHERE p.profileId = :profileId AND (p.topicId IS NULL OR s.classLabel = :classLabel)
            AND COALESCE(p.removedAtEpochMs, $NO_LIMIT) >= :stillPlannedAt
        GROUP BY p.id ORDER BY p.weekday, p.minuteOfDay, p.id
        """,
    )
    fun observeLessons(profileId: Long, classLabel: String, stillPlannedAt: Long = NO_LIMIT): Flow<List<PlannedLesson>>

    @Query(
        """
        SELECT e.id AS id, s.name AS subjectName, e.epochDay AS epochDay, e.subjectId AS subjectId, e.isWholeSubject AS isWholeSubject,
            e.roundId AS roundId, r.name AS roundName,
            (SELECT COUNT(*) FROM exam_chapters c WHERE c.examId = e.id) AS pickedCount,
            COUNT(CASE WHEN c.items > 0 THEN 1 END) AS chapterCount,
            COUNT(CASE WHEN c.items > 0 AND c.learnt * 100 >= :learntPercent * c.items THEN 1 END) AS learntChapterCount,
            COALESCE(SUM(c.items), 0) AS itemCount, COALESCE(SUM(c.learnt), 0) AS learntCount
        FROM exams e INNER JOIN subjects s ON s.id = e.subjectId LEFT JOIN exam_rounds r ON r.id = e.roundId
        LEFT JOIN (
            SELECT t.id, t.subjectId, $QUESTIONS_IN_CHAPTER + $POEMS_IN_CHAPTER AS items, $LEARNT_IN_CHAPTER AS learnt
            FROM chapters t INNER JOIN subjects own ON own.id = t.subjectId
            WHERE own.profileId = :profileId AND own.classLabel = :classLabel
        ) c ON c.subjectId = e.subjectId AND (
            e.isWholeSubject OR EXISTS (SELECT 1 FROM exam_chapters x WHERE x.examId = e.id AND x.topicId = c.id)
        )
        WHERE s.profileId = :profileId AND s.classLabel = :classLabel GROUP BY e.id ORDER BY e.epochDay, e.id
        """,
    )
    fun observeExams(
        profileId: Long,
        classLabel: String,
        poemMode: String,
        learntPercent: Int,
        beforeSession: Long = NO_LIMIT,
    ): Flow<List<PlannedExam>>

    @Query(
        "SELECT * FROM exam_rounds WHERE profileId = :profileId AND classLabel = :classLabel " +
            "ORDER BY COALESCE(firstEpochDay, lastEpochDay, $NO_LIMIT), id",
    )
    fun observeRounds(profileId: Long, classLabel: String): Flow<List<ExamRoundEntity>>

    @Insert
    suspend fun insertRounds(rounds: List<ExamRoundEntity>)

    @Query("UPDATE exam_rounds SET name = :name WHERE id = :roundId")
    suspend fun renameRound(roundId: Long, name: String)

    /** A last day that is now before the first one was for the old dates, so it is asked again. */
    @Query("UPDATE exam_rounds SET firstEpochDay = :epochDay, lastEpochDay = CASE WHEN lastEpochDay < :epochDay THEN NULL ELSE lastEpochDay END WHERE id = :roundId")
    suspend fun setFirstDay(roundId: Long, epochDay: Long)

    @Query("UPDATE exam_rounds SET lastEpochDay = :epochDay, firstEpochDay = CASE WHEN firstEpochDay > :epochDay THEN NULL ELSE firstEpochDay END WHERE id = :roundId")
    suspend fun setLastDay(roundId: Long, epochDay: Long)

    @Query("DELETE FROM exam_rounds WHERE id = :roundId")
    suspend fun deleteRound(roundId: Long)

    @Query("UPDATE exams SET epochDay = :epochDay WHERE roundId = :roundId AND subjectId = :subjectId")
    suspend fun movePaper(roundId: Long, subjectId: Long, epochDay: Long): Int

    /** A subject has one paper in a round. A new day keeps its chapters. */
    @Transaction
    suspend fun setPaperDay(roundId: Long, subjectId: Long, epochDay: Long) {
        if (movePaper(roundId, subjectId, epochDay) == 0) insertExam(ExamEntity(subjectId = subjectId, epochDay = epochDay, roundId = roundId))
    }

    /** What there is to practise in every chapter of a class. Empty chapters are left out. */
    @Query(
        """
        SELECT t.id AS topicId, t.title AS title, s.name AS subjectName, k.kind AS kind, t.bookTitle AS bookTitle
        FROM (
            SELECT DISTINCT topicId, questionType AS kind FROM study_questions
            UNION SELECT DISTINCT topicId, :poemKind AS kind FROM poem_items
        ) k
        INNER JOIN chapters t ON t.id = k.topicId
        INNER JOIN subjects s ON s.id = t.subjectId
        WHERE s.profileId = :profileId AND s.classLabel = :classLabel ORDER BY s.id, t.bookId, t.id
        """,
    )
    suspend fun getChoices(profileId: Long, classLabel: String, poemKind: String): List<PlanChoice>

    @Query(
        "UPDATE plan_items SET removedAtEpochMs = :now WHERE removedAtEpochMs IS NULL AND profileId = :profileId AND weekday IN (:weekdays) " +
            "AND topicId IS :topicId AND kind IS :kind AND tableNumber IS :tableNumber AND onlyOnEpochDay IS :onlyOnEpochDay",
    )
    suspend fun endSameLesson(profileId: Long, weekdays: Set<Int>, topicId: Long?, kind: String?, tableNumber: Int?, onlyOnEpochDay: Long?, now: Long)

    @Insert
    suspend fun insertLessons(lessons: List<PlanItemEntity>)

    /** Planning the same lesson again on the same day moves it to the new time. A single lesson and a weekly one leave each other alone. */
    @Transaction
    suspend fun putLessons(profileId: Long, weekdays: Set<Int>, minuteOfDay: Int, minutes: Int?, target: PlanTarget, onlyOnEpochDay: Long?, now: Long) {
        endSameLesson(profileId, weekdays, target.topicId, target.kind, target.tableNumber, onlyOnEpochDay, now)
        insertLessons(
            weekdays.map {
                PlanItemEntity(profileId = profileId, weekday = it, minuteOfDay = minuteOfDay, minutes = minutes, target = target, addedAtEpochMs = now, onlyOnEpochDay = onlyOnEpochDay)
            },
        )
    }

    @Query("UPDATE plan_items SET removedAtEpochMs = :now WHERE id = :lessonId AND removedAtEpochMs IS NULL")
    suspend fun endLesson(lessonId: Long, now: Long)

    @Query("SELECT topicId FROM exam_chapters WHERE examId = :examId")
    suspend fun getExamChapters(examId: Long): List<Long>

    @Insert
    suspend fun insertExam(exam: ExamEntity): Long

    @Insert
    suspend fun insertExamChapters(chapters: List<ExamChapterEntity>)

    @Query("DELETE FROM exams WHERE id = :examId")
    suspend fun deleteExam(examId: Long)

    @Query(
        "DELETE FROM exams WHERE subjectId = :subjectId AND " +
            "CASE WHEN :roundId IS NULL THEN roundId IS NULL AND epochDay = :epochDay ELSE roundId = :roundId END",
    )
    suspend fun deleteSameExam(subjectId: Long, epochDay: Long, roundId: Long?)

    /** Saves a new or changed exam. It takes the place of a class test on the same day, or of the same paper in its round. */
    @Transaction
    suspend fun putExam(exam: ExamEntity, topicIds: Set<Long>) {
        deleteExam(exam.id)
        deleteSameExam(exam.subjectId, exam.epochDay, exam.roundId)
        val examId = insertExam(exam)
        insertExamChapters(topicIds.map { ExamChapterEntity(examId, it) })
    }
}

/**
 * Data access operations for completed practice sessions and logged mistakes.
 */
@Dao
interface PracticeSessionDao {
    @Insert
    suspend fun insertSession(session: PracticeSessionEntity): Long

    @Insert
    suspend fun insertMistakes(mistakes: List<MistakeRecordEntity>)

    @Insert
    suspend fun insertAttempts(attempts: List<ItemAttemptEntity>)

    /**
     * The newest practice that still has mistakes to fix: a later try of the same table, poem or chapter replaces it.
     * SQLite takes `id` and `redCount` from the row that holds the `MAX`.
     */
    @Query(
        """
        SELECT * FROM practice_sessions WHERE id = (
            SELECT id FROM (
                SELECT id, redCount, MAX(completedAtEpochMs) AS latestMs FROM practice_sessions
                WHERE profileId = :profileId GROUP BY mode, targetLabel, topicId
            ) WHERE redCount > 0 ORDER BY latestMs DESC LIMIT 1
        )
        """,
    )
    fun observeSessionToFix(profileId: Long): Flow<PracticeSessionEntity?>

    @Query(
        "SELECT DISTINCT targetLabel FROM practice_sessions " +
            "WHERE profileId = :profileId AND mode = :mode AND redCount = 0 AND accuracyPercent >= :minPercent",
    )
    fun observeCleanTargets(profileId: Long, mode: String, minPercent: Int): Flow<List<String>>

    @Query("DELETE FROM practice_sessions WHERE mode IN (:modes) AND (subjectId = :subjectId OR topicId IN (SELECT id FROM chapters WHERE subjectId = :subjectId))")
    suspend fun deletePracticeOfSubject(subjectId: Long, modes: List<String>)

    @Query("UPDATE practice_sessions SET subjectId = NULL WHERE subjectId = :subjectId")
    suspend fun forgetSubject(subjectId: Long)

    /** Each kind of practice since [fromEpochMs], once for every sitting. */
    @Query(
        """
        SELECT DISTINCT p.completedAtEpochMs, p.topicId, p.mode, p.targetLabel, q.questionType
        FROM practice_sessions p
        LEFT JOIN item_attempts a ON a.sessionId = p.id
        LEFT JOIN study_questions q ON q.id = a.questionId
        WHERE p.profileId = :profileId AND p.completedAtEpochMs >= :fromEpochMs
        """,
    )
    fun observePracticeSince(profileId: Long, fromEpochMs: Long): Flow<List<PracticeRecord>>

    @Query("SELECT COUNT(*) FROM practice_sessions WHERE profileId = :profileId AND mode IN (:modes) AND completedAtEpochMs >= :fromEpochMs")
    fun observeRoundsSince(profileId: Long, modes: List<String>, fromEpochMs: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM practice_sessions WHERE profileId = :profileId AND mode = :mode AND targetLabel = :label")
    suspend fun countRounds(profileId: Long, mode: String, label: String): Int

    @Query("SELECT targetLabel AS label, COUNT(*) AS rounds FROM practice_sessions WHERE profileId = :profileId AND mode = :mode GROUP BY targetLabel")
    fun observeRoundsByLabel(profileId: Long, mode: String): Flow<List<RoundCount>>

    /** Saves a finished practice with its mistakes and answers, or nothing at all. */
    @Transaction
    suspend fun record(session: PracticeSessionEntity, mistakes: List<MistakeRecordEntity>, attempts: List<ItemAttemptEntity>): Long {
        val sessionId = insertSession(session)
        insertMistakes(mistakes.map { it.copy(sessionId = sessionId) })
        insertAttempts(attempts.map { it.copy(sessionId = sessionId) })
        return sessionId
    }
}

/**
 * What Reports shows. Everything is counted from the saved practice each time.
 */
@Dao
interface ReportDao {
    /**
     * The whole practice of one child in one class, one row for each day and book. Tables belong to every class.
     * A lesson counts with its answers. Practice from before version 5 has no single answers, but knows how many there were.
     */
    @Query(
        """
        SELECT epochDay, subjectId, COUNT(*) AS lessons, SUM(answers) AS answers, SUM(percent * answers) AS points
        FROM (
            SELECT CAST(julianday(p.completedAtEpochMs / 1000, 'unixepoch', 'localtime', 'start of day')
                    - julianday('1970-01-01') AS INTEGER) AS epochDay,
                CASE WHEN p.mode IN (:tableModes) THEN NULL ELSE s.id END AS subjectId,
                p.accuracyPercent AS percent,
                COALESCE(NULLIF((SELECT COUNT(*) FROM item_attempts a WHERE a.sessionId = p.id), 0), NULLIF(p.totalQuestions, 0), 1) AS answers
            FROM practice_sessions p
            LEFT JOIN topics t ON t.id = p.topicId
            LEFT JOIN books b ON b.id = t.bookId
            LEFT JOIN subjects s ON s.id = COALESCE(b.subjectId, p.subjectId)
            WHERE p.profileId = :profileId AND (p.mode IN (:tableModes) OR s.classLabel = :classLabel)
                AND (p.totalQuestions > 0 OR p.accuracyPercent > 0)
        )
        GROUP BY epochDay, subjectId ORDER BY epochDay
        """,
    )
    fun observePracticeDays(profileId: Long, classLabel: String, tableModes: List<String>): Flow<List<PracticeDay>>

    @Query(
        """
        SELECT t.id AS topicId, t.title AS title, s.name AS subjectName, q.questionType AS kind, COUNT(*) AS wrongCount
        FROM study_questions q
        INNER JOIN item_attempts a ON a.id = (SELECT MAX(id) FROM item_attempts WHERE questionId = q.id)
        INNER JOIN chapters t ON t.id = q.topicId
        INNER JOIN subjects s ON s.id = t.subjectId
        WHERE s.profileId = :profileId AND s.classLabel = :classLabel AND a.isCorrect = 0
        GROUP BY t.id, q.questionType HAVING COUNT(*) >= :minWrong ORDER BY wrongCount DESC, MAX(a.id) DESC LIMIT 1
        """,
    )
    fun observeWeakSpot(profileId: Long, classLabel: String, minWrong: Int): Flow<WeakSpot?>

    /** The first practice at or after [fromEpochMs]: everything before it is the time before the period. */
    @Query("SELECT MIN(id) FROM practice_sessions WHERE profileId = :profileId AND completedAtEpochMs >= :fromEpochMs")
    fun observeFirstSessionSince(profileId: Long, fromEpochMs: Long): Flow<Long?>

    /** What was answered in one book since [fromEpochMs]: every kind of question, and the lines of poems. */
    @Query(
        """
        SELECT q.questionType AS kind, COUNT(*) AS answers, SUM(a.isCorrect) AS rightCount,
            CAST(ROUND(AVG(a.matchPercent)) AS INTEGER) AS averageMatchPercent
        FROM item_attempts a
        INNER JOIN practice_sessions p ON p.id = a.sessionId
        INNER JOIN study_questions q ON q.id = a.questionId
        INNER JOIN chapters t ON t.id = q.topicId
        WHERE t.subjectId = :subjectId AND p.completedAtEpochMs >= :fromEpochMs GROUP BY q.questionType
        UNION ALL
        SELECT p.mode AS kind, SUM(p.totalQuestions) AS answers, SUM(p.correctCount) AS rightCount, NULL AS averageMatchPercent
        FROM practice_sessions p INNER JOIN chapters t ON t.id = p.topicId
        WHERE t.subjectId = :subjectId AND p.mode = :poemMode AND p.completedAtEpochMs >= :fromEpochMs GROUP BY p.mode
        """,
    )
    fun observeKindsInBook(subjectId: Long, poemMode: String, fromEpochMs: Long): Flow<List<KindScore>>

    @Query(
        """
        SELECT mode AS kind, SUM(totalQuestions) AS answers, SUM(correctCount) AS rightCount, NULL AS averageMatchPercent
        FROM practice_sessions
        WHERE profileId = :profileId AND mode IN (:modes) AND completedAtEpochMs >= :fromEpochMs GROUP BY mode
        """,
    )
    fun observeKindsOfTables(profileId: Long, modes: List<String>, fromEpochMs: Long): Flow<List<KindScore>>

    /** The newest time each of [labels] was said before [beforeSession]. SQLite takes the other columns from the row of the `MAX`. */
    @Query(
        """
        SELECT MAX(id) AS id, targetLabel, accuracyPercent, completedAtEpochMs FROM practice_sessions
        WHERE profileId = :profileId AND targetLabel IN (:labels) AND mode IN (:modes) AND id < :beforeSession GROUP BY targetLabel
        """,
    )
    fun observeNewestRecitals(
        profileId: Long,
        labels: Collection<String>,
        modes: List<String>,
        beforeSession: Long = NO_LIMIT,
    ): Flow<List<Recital>>

    /** The newest [limit] times a poem ([topicId] is its chapter) or a table was said, the newest first. */
    @Query(
        """
        SELECT id, targetLabel, accuracyPercent, completedAtEpochMs FROM practice_sessions
        WHERE profileId = :profileId AND targetLabel IN (:labels) AND topicId IS :topicId AND mode IN (:modes)
        ORDER BY id DESC LIMIT :limit
        """,
    )
    fun observeRecitals(profileId: Long, labels: Collection<String>, topicId: Long?, modes: List<String>, limit: Int): Flow<List<Recital>>

    /** Lines of one poem, or sums like [pattern], missed since the practice [fromSession], the most often missed first. */
    @Query(
        """
        SELECT m.expectedText AS text, COUNT(*) AS times
        FROM mistake_records m INNER JOIN practice_sessions p ON p.id = m.sessionId
        WHERE p.profileId = :profileId AND p.id >= :fromSession AND p.topicId IS :topicId AND p.mode IN (:modes)
            AND (:label IS NULL OR p.targetLabel = :label) AND m.expectedText LIKE :pattern
        GROUP BY m.expectedText ORDER BY times DESC, MAX(m.id) DESC LIMIT :limit
        """,
    )
    suspend fun getMissed(
        profileId: Long,
        fromSession: Long,
        topicId: Long?,
        modes: List<String>,
        label: String?,
        pattern: String,
        limit: Int,
    ): List<MissedPart>

    /** The newest [limit] answers to every question of a chapter, the oldest first. */
    @Query(
        """
        SELECT a.questionId, a.isCorrect, a.matchPercent, a.heardText, p.completedAtEpochMs
        FROM study_questions q
        INNER JOIN item_attempts a ON a.questionId = q.id
        INNER JOIN practice_sessions p ON p.id = a.sessionId
        WHERE q.topicId = :topicId AND a.id IN (SELECT id FROM item_attempts WHERE questionId = q.id ORDER BY id DESC LIMIT :limit)
        ORDER BY a.id
        """,
    )
    fun observeQuestionTries(topicId: Long, limit: Int): Flow<List<QuestionTry>>
}
