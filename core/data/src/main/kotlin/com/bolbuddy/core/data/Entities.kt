package com.bolbuddy.core.data

import androidx.room.DatabaseView
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bolbuddy.core.domain.ACCURACY_GREEN_THRESHOLD
import com.bolbuddy.core.domain.MissedPart
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizItem
import java.time.LocalDate

/**
 * Profile entity for an individual child practicing on BolBuddy.
 */
@Entity(tableName = "kid_profiles")
data class KidProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isDefault: Boolean = false,
    val createdAtEpochMs: Long = 0L,
    val activeClass: String = "Class 1",
)

/**
 * Subject container (e.g., Maths, English, Hindi) scoped under a [KidProfileEntity].
 */
@Entity(
    tableName = "subjects",
    foreignKeys = [
        ForeignKey(
            entity = KidProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("profileId")],
)
data class SubjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val name: String,
    val languageTag: String = "en",
    val classLabel: String = "Class 1",
)

/**
 * One book of a subject. Most subjects have a single book without a [title], and the app then never mentions books.
 */
@Entity(
    tableName = "books",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("subjectId")],
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectId: Long,
    val title: String = "",
)

/**
 * A chapter as it is stored: in one book. It is read as [Chapter], which also knows the subject.
 */
@Entity(
    tableName = "topics",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("bookId")],
)
data class TopicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val title: String,
)

/** Also written by the migration to version 9. */
internal const val CHAPTERS_VIEW =
    "SELECT t.id, b.subjectId, t.title, t.bookId, b.title AS bookTitle FROM topics t INNER JOIN books b ON b.id = t.bookId"

/** A chapter with the book and the subject it belongs to. */
@DatabaseView(CHAPTERS_VIEW, viewName = "chapters")
data class Chapter(
    val id: Long,
    val subjectId: Long,
    val title: String,
    val bookId: Long = 0L,
    /** Empty while the subject has only one book. */
    val bookTitle: String = "",
)

/**
 * A subject as a book on the shelf. The database counts its chapters, so no chapter is loaded to draw the shelf.
 */
data class SubjectBook(
    @Embedded val subject: SubjectEntity,
    val chapterCount: Int,
    /** Chapters where most of what is saved was right the last time. */
    val learntChapterCount: Int,
)

/**
 * A chapter as one line on its subject's page, counted by the database.
 */
data class ChapterSummary(
    val topicId: Long,
    val title: String,
    /** Saved questions, blanks and meanings. */
    val questionCount: Int,
    val poemCount: Int,
    /** Questions and poems the child got right the last time. */
    val learntCount: Int,
    /** `false` while the child has not answered anything in it. */
    val isStarted: Boolean,
    /** The latest practice, or `null`. The newest one marks where the child stopped. */
    val lastPractisedAtEpochMs: Long?,
    /** How many times it was practised, in any way. */
    val practiceCount: Int = 0,
    val bookId: Long = 0L,
    val bookTitle: String = "",
) {
    val itemCount: Int
        get() = questionCount + poemCount

    /** `null` when there is nothing to show a percentage of yet. */
    val learntPercent: Int?
        get() = if (isStarted && itemCount > 0) learntCount * 100 / itemCount else null

    val isLearnt: Boolean
        get() = (learntPercent ?: 0) >= ACCURACY_GREEN_THRESHOLD
}

/**
 * All questions of one kind in a chapter, with how the child did the last time each was asked.
 */
data class QuestionGroup(
    val questionType: String,
    val itemCount: Int,
    val triedCount: Int,
    val learntCount: Int,
    /** How closely the spoken answers matched, or `null` when none was tried. */
    val averageMatchPercent: Int?,
)

/**
 * A saved poem with the score of the last time it was said, or `null`.
 */
data class PoemWithScore(
    @Embedded val poem: PoemItemEntity,
    val lastAccuracyPercent: Int?,
)

/**
 * A chapter that has something to practise, as shown on the Home pile.
 */
data class LessonSummary(
    val topicId: Long,
    val title: String,
    val subjectName: String,
    /** Saved questions, blanks and meanings. `0` means the chapter only has poems. */
    val questionCount: Int,
    /** The [StudyQuestionEntity.questionType] when every question is of one kind, else `null`. */
    val onlyQuestionType: String?,
    /** Score of the latest practice, or `null` when the chapter is new. */
    val lastAccuracyPercent: Int?,
)

/**
 * Recorded practice session summary for progress and mistake review.
 */
@Entity(
    tableName = "practice_sessions",
    foreignKeys = [
        ForeignKey(
            entity = KidProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["topicId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("profileId"), Index("topicId")],
)
data class PracticeSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val topicId: Long? = null,
    val mode: String,
    val targetLabel: String,
    val redCount: Int,
    val starsEarned: Int,
    val completedAtEpochMs: Long,
    /** Kept beside [topicId] for a mix of chapters and tables, which have none, and for chapters deleted later. */
    val subjectId: Long? = null,
    val accuracyPercent: Int = 0,
    val totalQuestions: Int = 0,
    val correctCount: Int = 0,
)

/**
 * A missed line of a table or poem, or a missed sum. Questions of a chapter have an [ItemAttemptEntity] instead.
 */
@Entity(
    tableName = "mistake_records",
    foreignKeys = [
        ForeignKey(
            entity = PracticeSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sessionId")],
)
data class MistakeRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val expectedText: String,
    val heardText: String,
    val mistakeType: String,
)

/**
 * Saved poem or recitation text of a chapter. The child is kept here because poems from version 2 may have no chapter.
 */
@Entity(
    tableName = "poem_items",
    foreignKeys = [
        ForeignKey(
            entity = KidProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["topicId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("profileId"), Index("topicId")],
)
data class PoemItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val topicId: Long? = null,
    val title: String,
    val bodyText: String,
    val languageTag: String,
    val sourceType: String,
    val updatedAtEpochMs: Long,
)

/**
 * Saved Q&A, Fill in the Blank, or Word Meaning study question scoped under a chapter ([TopicEntity]).
 */
@Entity(
    tableName = "study_questions",
    foreignKeys = [
        ForeignKey(
            entity = TopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["topicId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("topicId")],
)
data class StudyQuestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val topicId: Long,
    val questionType: String,
    val promptText: String,
    val answerText: String,
    val languageTag: String,
    val sourceType: String,
    val updatedAtEpochMs: Long,
)

/**
 * How one question was answered in one practice. The time and the child are reached through the session.
 * What the child has learnt is always counted from the newest attempt of each question.
 */
@Entity(
    tableName = "item_attempts",
    foreignKeys = [
        ForeignKey(
            entity = PracticeSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = StudyQuestionEntity::class,
            parentColumns = ["id"],
            childColumns = ["questionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sessionId"), Index("questionId")],
)
data class ItemAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val questionId: Long,
    val isCorrect: Boolean,
    val matchPercent: Int,
    /** What the child said or spelled, so that Reports can tell what is still missed. `null` before version 7. */
    val heardText: String? = null,
)

/**
 * One lesson of the timetable, on one weekday. It repeats every week, or is there once ([onlyOnEpochDay]).
 * The child is kept here because a times table belongs to no book. Whether a lesson was done is read from the practice.
 * A lesson that is taken out or moved keeps its row, so that Reports still knows what was planned in the weeks before.
 */
@Entity(
    tableName = "plan_items",
    foreignKeys = [
        ForeignKey(
            entity = KidProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["topicId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("profileId"), Index("topicId")],
)
data class PlanItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    /** Monday is 1, as in [java.time.DayOfWeek]. */
    val weekday: Int,
    val minuteOfDay: Int,
    /** After this many minutes the practice ends with the question being asked. `null`: it goes on to the last question. */
    val minutes: Int? = null,
    @Embedded val target: PlanTarget,
    val addedAtEpochMs: Long,
    /** `null` while it is in the timetable. */
    val removedAtEpochMs: Long? = null,
    /** The day of a lesson that does not repeat, else `null`. [weekday] is then the one of that day, so that all lessons are read in one way. */
    val onlyOnEpochDay: Long? = null,
)

/**
 * One of the big exams of a school year, such as "Half-yearly". Schools often tell only its first and last day at the
 * start of the year, and the day of each subject ([ExamEntity]) later. Both days are `null` until they are known.
 * The child and the class are kept here because it belongs to no single subject.
 */
@Entity(
    tableName = "exam_rounds",
    foreignKeys = [
        ForeignKey(
            entity = KidProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("profileId")],
)
data class ExamRoundEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val classLabel: String,
    val name: String,
    val firstEpochDay: Long? = null,
    val lastEpochDay: Long? = null,
)

/**
 * The day of an exam in one subject: a class test, or one paper of an [ExamRoundEntity].
 */
@Entity(
    tableName = "exams",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ExamRoundEntity::class,
            parentColumns = ["id"],
            childColumns = ["roundId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("subjectId"), Index("roundId")],
)
data class ExamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectId: Long,
    val epochDay: Long,
    /** `null` for a class test. */
    val roundId: Long? = null,
    /** Everything in the subject is asked, also chapters added later. Else only the [ExamChapterEntity] rows. */
    val isWholeSubject: Boolean = false,
)

/**
 * One chapter that an exam is about. Without any, and not about the whole subject, nobody has told yet what is asked.
 */
@Entity(
    tableName = "exam_chapters",
    primaryKeys = ["examId", "topicId"],
    foreignKeys = [
        ForeignKey(
            entity = ExamEntity::class,
            parentColumns = ["id"],
            childColumns = ["examId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["topicId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("topicId")],
)
data class ExamChapterEntity(val examId: Long, val topicId: Long)

/**
 * A lesson of the timetable with what is needed to show it.
 */
data class PlannedLesson(
    val id: Long,
    val weekday: Int,
    val minuteOfDay: Int,
    @Embedded val target: PlanTarget,
    /** The chapter and its subject, or `null` for a times table. */
    val title: String?,
    val subjectName: String?,
    /** Saved questions of the planned kind. `0` means there are only poems. */
    val questionCount: Int,
    /** The [StudyQuestionEntity.questionType] when all of them are of one kind, else `null`. */
    val onlyQuestionType: String?,
    val minutes: Int? = null,
    val addedAtEpochMs: Long = 0L,
    val removedAtEpochMs: Long? = null,
    val onlyOnEpochDay: Long? = null,
) {
    /** The day of a lesson that does not repeat. */
    val onlyDay: LocalDate? get() = onlyOnEpochDay?.let(LocalDate::ofEpochDay)

    fun isOn(day: LocalDate): Boolean = weekday == day.dayOfWeek.value && (onlyDay ?: day) == day
}

/** A planned lesson on a day when its time is over. */
data class PastLesson(val day: LocalDate, val lesson: PlannedLesson, val isDone: Boolean)

/** An exam, and how much of what it asks is learnt. */
data class PlannedExam(
    val id: Long,
    val subjectName: String,
    val epochDay: Long,
    val subjectId: Long = 0L,
    /** How many chapters were chosen for it. */
    val pickedCount: Int = 0,
    val isWholeSubject: Boolean = false,
    /** `null` for a class test. */
    val roundId: Long? = null,
    val roundName: String? = null,
    /** Its chapters that have something to practise. */
    val chapterCount: Int = 0,
    val learntChapterCount: Int = 0,
    /** Questions and poems in those chapters. */
    val itemCount: Int = 0,
    val learntCount: Int = 0,
) {
    val day: LocalDate get() = LocalDate.ofEpochDay(epochDay)

    /** Whether it is known what will be asked. */
    val hasChapters: Boolean get() = isWholeSubject || pickedCount > 0

    /** `null` while there is nothing to practise. */
    val learntPercent: Int? get() = if (itemCount > 0) learntCount * 100 / itemCount else null
}

/** What can get a day on the date sheet of an [ExamRoundEntity]. */
sealed interface ExamSlot {
    data object FirstDay : ExamSlot
    data object LastDay : ExamSlot
    data class Paper(val subjectId: Long) : ExamSlot
}

/** The next exam: either one [paper], or a [round] whose papers have no day yet. */
data class ComingExam(val day: LocalDate, val paper: PlannedExam? = null, val round: ExamRoundEntity? = null)

/** One kind of practice that a chapter offers. */
data class PlanChoice(val topicId: Long, val title: String, val subjectName: String, val kind: String, val bookTitle: String = "")

/** What a child needs help with most: the kind of practice in one chapter with the most answers wrong the last time. */
data class WeakSpot(
    val topicId: Long,
    val title: String,
    val subjectName: String,
    /** The name of a [StudyQuestionType]. */
    val kind: String,
    val wrongCount: Int,
)

/** All answers of one kind in a period. */
data class KindScore(
    /** The name of a [StudyQuestionType], or the mode of a poem or table practice. */
    val kind: String,
    val answers: Int,
    val rightCount: Int,
    /** How closely the answers matched. Only long answers can be nearly right. */
    val averageMatchPercent: Int?,
)

/** One time a poem or a table was said. */
data class Recital(val id: Long, val targetLabel: String, val accuracyPercent: Int, val completedAtEpochMs: Long)

/** One answer to one question, with the time it was given. */
data class QuestionTry(
    val questionId: Long,
    val isCorrect: Boolean,
    val matchPercent: Int,
    val heardText: String?,
    val completedAtEpochMs: Long,
)

/** One book, or all tables, as Reports shows it. */
data class BookReport(val parts: List<PartReport>, val kinds: List<KindScore>)

/** One chapter or one table: how much is learnt, and how much it was before the period. */
data class PartReport(
    val target: PlanTarget,
    /** The chapter, or `null` for a table. */
    val title: String?,
    /** `null` while nothing in it was answered. */
    val percent: Int?,
    /** `null` for a report that goes back to the beginning. */
    val percentBefore: Int?,
    /** Questions and poems not learnt yet. For a table this is not counted. */
    val leftToLearn: Int?,
    val lastPractisedAtEpochMs: Long?,
    val bookTitle: String = "",
)

/** One question, poem or table with its newest tries, the oldest first. */
data class ItemReport(
    /** The question, the poem, or the number of the table. */
    val id: Long,
    /** The name of a [StudyQuestionType], [PlanTarget.POEM] or [TABLE]. */
    val kind: String,
    val title: String,
    val answer: String = "",
    val tries: List<ItemTry> = emptyList(),
    val missed: List<MissedPart> = emptyList(),
) {
    companion object {
        const val TABLE = "TABLE"
    }
}

data class ItemTry(val percent: Int, val isRight: Boolean, val completedAtEpochMs: Long)

/** The saved question as one question of a round. */
fun StudyQuestionEntity.toQuizItem(index: Int): StudyQuizItem {
    val type = StudyQuestionType.fromStorage(questionType)
    return StudyQuizItem(
        id = id,
        index = index,
        type = type,
        promptText = promptText,
        expectedAnswer = if (type.hasAnswer) answerText else promptText,
        languageTag = languageTag,
    )
}

/** One thing practised in one sitting, as the database counts it. */
data class PracticeRecord(
    val completedAtEpochMs: Long,
    val topicId: Long?,
    val mode: String,
    val targetLabel: String,
    val questionType: String?,
)

/**
 * The timetable of one child in one class.
 */
data class StudyPlan(
    /** In the order of the week and the clock. */
    val lessons: List<PlannedLesson> = emptyList(),
    val exams: List<PlannedExam> = emptyList(),
    /** The big exams of the year, by their first day. Those without a day come last. */
    val rounds: List<ExamRoundEntity> = emptyList(),
    /** What was practised on which day of this week. */
    val practised: Set<Pair<LocalDate, PlanTarget>> = emptySet(),
) {
    fun lessonsOn(day: LocalDate): List<PlannedLesson> = lessons.filter { it.isOn(day) }

    fun examsOn(day: LocalDate): List<PlannedExam> = exams.filter { it.epochDay == day.toEpochDay() }

    fun papersOf(roundId: Long): List<PlannedExam> = exams.filter { it.roundId == roundId }

    /** From the first to the last day that is known of [round], or `null`. */
    fun daysOf(round: ExamRoundEntity): ClosedRange<LocalDate>? {
        val known = listOfNotNull(round.firstEpochDay, round.lastEpochDay) + papersOf(round.id).map { it.epochDay }
        return if (known.isEmpty()) null else LocalDate.ofEpochDay(known.min())..LocalDate.ofEpochDay(known.max())
    }

    /** What comes next: a class test, a paper, or a round of which only the dates are known. */
    fun nextExam(today: LocalDate): ComingExam? {
        val papers = exams.filter { it.day >= today }.map { ComingExam(it.day, paper = it) }
        val rounds = rounds.filter { papersOf(it.id).isEmpty() }.mapNotNull { round ->
            daysOf(round)?.takeIf { it.endInclusive >= today }?.let { ComingExam(maxOf(it.start, today), round = round) }
        }
        return (papers + rounds).minByOrNull { it.day }
    }

    /**
     * The exams to show a child: the coming papers of the nearest round and the class tests until it is over.
     * Never the whole year at once.
     */
    fun nearestExams(today: LocalDate): List<PlannedExam> {
        val coming = exams.filter { it.day >= today }
        val round = nearestRound(today) ?: return coming
        val lastDay = daysOf(round)!!.endInclusive
        return coming.filter { it.roundId == round.id || (it.roundId == null && it.day <= lastDay) }
    }

    /** The big exam that is on, or comes next. */
    fun nearestRound(today: LocalDate): ExamRoundEntity? =
        rounds.filter { round -> daysOf(round)?.let { it.endInclusive >= today } == true }.minByOrNull { daysOf(it)!!.start }

    fun roundsWithoutPapersOn(day: LocalDate): List<ExamRoundEntity> =
        rounds.filter { round -> papersOf(round.id).isEmpty() && daysOf(round)?.contains(day) == true }

    fun isDone(lesson: PlannedLesson, day: LocalDate): Boolean =
        practised.any { (practisedOn, what) -> practisedOn == day && lesson.target.isDoneBy(what) }
}

/** How often something was practised to the end. */
data class RoundCount(
    val label: String,
    val rounds: Int,
)
