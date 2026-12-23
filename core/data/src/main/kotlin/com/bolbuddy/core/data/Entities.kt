package com.bolbuddy.core.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Profile entity for an individual child practicing on BolBuddy.
 */
@Entity(tableName = "kid_profiles")
data class KidProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val streakCount: Int = 0,
    val totalStars: Int = 0,
    val isDefault: Boolean = false,
    val createdAtEpochMs: Long = 0L,
    val avatarKey: String = "ASTRONAUT",
    val ageYears: Int? = null,
    val activeClass: String = "Class 1",
    val highestClass: String = "Class 1",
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
 * Topic container (e.g., Tables, Rhymes, Science Ch.1) scoped under a [SubjectEntity].
 */
@Entity(
    tableName = "topics",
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
data class TopicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectId: Long,
    val title: String,
)

/**
 * A subject as a book on the shelf. The database counts its chapters, so no chapter is loaded to draw the shelf.
 */
data class SubjectBook(
    @Embedded val subject: SubjectEntity,
    val chapterCount: Int,
    /** Chapters answered at least once with a good score. */
    val learntChapterCount: Int,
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
    val isCleanRun: Boolean,
    val completedAtEpochMs: Long,
    val subjectId: Long? = null,
    val accuracyPercent: Int = 0,
    val totalQuestions: Int = 0,
    val correctCount: Int = 0,
    val classLabel: String? = null,
)

/**
 * Individual missed or incorrect step logged during a [PracticeSessionEntity].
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
 * Saved poem or recitation text scoped under a [KidProfileEntity] and optional [TopicEntity].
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
data class StudyQuestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val topicId: Long,
    val questionType: String,
    val promptText: String,
    val answerText: String,
    val languageTag: String,
    val sourceType: String,
    val updatedAtEpochMs: Long,
)
