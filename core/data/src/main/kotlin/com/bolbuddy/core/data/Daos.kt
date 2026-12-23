package com.bolbuddy.core.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Data access operations for child profiles and reward counters.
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

    @Query("UPDATE kid_profiles SET name = :newName WHERE id = :profileId")
    suspend fun renameProfile(profileId: Long, newName: String)

    @Query("UPDATE kid_profiles SET name = :name, avatarKey = :avatarKey, ageYears = :ageYears WHERE id = :profileId")
    suspend fun updateProfileDetails(profileId: Long, name: String, avatarKey: String, ageYears: Int?)

    @Query("UPDATE kid_profiles SET activeClass = :activeClass, highestClass = :highestClass WHERE id = :profileId")
    suspend fun updateProfileClasses(profileId: Long, activeClass: String, highestClass: String)

    @Query("UPDATE kid_profiles SET totalStars = :totalStars, streakCount = :streakCount WHERE id = :profileId")
    suspend fun updateRewards(profileId: Long, totalStars: Int, streakCount: Int)
}

/**
 * Data access operations for the scalable Profile → Subject → Topic hierarchy.
 */
@Dao
interface SyllabusDao {
    @Query("SELECT * FROM subjects WHERE profileId = :profileId ORDER BY id ASC")
    fun observeSubjects(profileId: Long): Flow<List<SubjectEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubject(subject: SubjectEntity): Long

    @Query("SELECT * FROM topics WHERE subjectId = :subjectId ORDER BY id ASC")
    fun observeTopics(subjectId: Long): Flow<List<TopicEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTopic(topic: TopicEntity): Long

    @Query("SELECT * FROM subjects WHERE profileId = :profileId ORDER BY id ASC")
    suspend fun getSubjectsForProfile(profileId: Long): List<SubjectEntity>

    @Query("SELECT * FROM topics WHERE subjectId = :subjectId ORDER BY id ASC")
    suspend fun getTopicsForSubject(subjectId: Long): List<TopicEntity>

    @Query("SELECT topics.* FROM topics INNER JOIN subjects ON topics.subjectId = subjects.id WHERE subjects.profileId = :profileId ORDER BY subjects.id ASC, topics.id ASC")
    suspend fun getTopicsForProfile(profileId: Long): List<TopicEntity>

    @Query("SELECT * FROM topics WHERE id = :topicId LIMIT 1")
    suspend fun getTopicById(topicId: Long): TopicEntity?

    @Query("SELECT * FROM subjects WHERE id = :subjectId LIMIT 1")
    suspend fun getSubjectById(subjectId: Long): SubjectEntity?

    @Query("UPDATE subjects SET languageTag = :languageTag WHERE id = :subjectId")
    suspend fun updateSubjectLanguage(subjectId: Long, languageTag: String)

    @Query("SELECT * FROM topics WHERE subjectId = :subjectId AND LOWER(title) = LOWER(:title) LIMIT 1")
    suspend fun findTopicByTitle(subjectId: Long, title: String): TopicEntity?

    @Query("DELETE FROM topics WHERE id = :topicId")
    suspend fun deleteTopicById(topicId: Long)

    @Query("SELECT * FROM subjects WHERE profileId = :profileId AND classLabel = :classLabel ORDER BY id ASC")
    suspend fun getSubjectsForProfileAndClass(profileId: Long, classLabel: String): List<SubjectEntity>

    @Query("DELETE FROM subjects WHERE id = :subjectId")
    suspend fun deleteSubjectById(subjectId: Long)

    @Query("DELETE FROM topics WHERE subjectId = :subjectId")
    suspend fun deleteTopicsBySubject(subjectId: Long)
}

/**
 * Data access operations for saved study questions (Q&A, Blanks, Word Meanings).
 */
@Dao
interface StudyQuestionDao {
    @Query("SELECT * FROM study_questions WHERE profileId = :profileId ORDER BY topicId ASC, id ASC")
    fun observeQuestions(profileId: Long): Flow<List<StudyQuestionEntity>>

    @Query("SELECT * FROM study_questions WHERE topicId = :topicId ORDER BY id ASC")
    suspend fun getQuestionsForTopic(topicId: Long): List<StudyQuestionEntity>

    @Query("SELECT * FROM study_questions WHERE topicId = :topicId AND questionType = :questionType ORDER BY id ASC")
    suspend fun getQuestionsForTopicAndType(topicId: Long, questionType: String): List<StudyQuestionEntity>

    @Query("SELECT * FROM study_questions WHERE id = :questionId LIMIT 1")
    suspend fun getQuestionById(questionId: Long): StudyQuestionEntity?

    @Insert
    suspend fun insertQuestions(questions: List<StudyQuestionEntity>): List<Long>

    @Update
    suspend fun updateQuestion(question: StudyQuestionEntity)

    @Query("DELETE FROM study_questions WHERE id = :questionId")
    suspend fun deleteQuestionById(questionId: Long)

    @Query("DELETE FROM study_questions WHERE topicId = :topicId AND questionType = :questionType")
    suspend fun deleteByTopicAndType(topicId: Long, questionType: String)
}

/**
 * Data access operations for saved poems and recitation texts.
 */
@Dao
interface PoemDao {
    @Query("SELECT * FROM poem_items WHERE profileId = :profileId ORDER BY updatedAtEpochMs DESC, id DESC")
    fun observePoems(profileId: Long): Flow<List<PoemItemEntity>>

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

    @Query("SELECT * FROM practice_sessions WHERE profileId = :profileId ORDER BY completedAtEpochMs DESC LIMIT :limit")
    fun observeRecentSessions(profileId: Long, limit: Int = 200): Flow<List<PracticeSessionEntity>>

    @Query("SELECT * FROM mistake_records WHERE sessionId = :sessionId ORDER BY id ASC")
    suspend fun getMistakesForSession(sessionId: Long): List<MistakeRecordEntity>

    /**
     * Atomically records a completed session, its mistakes, and updates the profile's stars and clean-run streak.
     */
    @Transaction
    suspend fun recordSessionAndRewards(
        session: PracticeSessionEntity,
        mistakes: List<MistakeRecordEntity>,
        profileDao: KidProfileDao,
    ): Long {
        val sessionId = insertSession(session)
        if (mistakes.isNotEmpty()) {
            insertMistakes(mistakes.map { it.copy(sessionId = sessionId) })
        }
        val profile = profileDao.getProfileById(session.profileId)
        if (profile != null) {
            val nextStars = profile.totalStars + session.starsEarned
            val nextStreak = RewardCalculator.nextCleanStreak(
                currentStreak = profile.streakCount,
                isCleanRun = session.isCleanRun,
                stepsCompleted = session.starsEarned > 0,
            )
            profileDao.updateRewards(
                profileId = profile.id,
                totalStars = nextStars,
                streakCount = nextStreak,
            )
        }
        return sessionId
    }
}

/**
 * Pure helper computing reward progression consistently across DB transactions and unit tests.
 */
object RewardCalculator {
    /**
     * Increments [currentStreak] on a clean full table/poem run; resets to `0` if a full run had reds;
     * leaves streak unchanged on partial/abandoned sessions (`stepsCompleted = false`).
     */
    fun nextCleanStreak(currentStreak: Int, isCleanRun: Boolean, stepsCompleted: Boolean): Int {
        return when {
            isCleanRun -> currentStreak + 1
            stepsCompleted -> 0
            else -> currentStreak
        }
    }
}
