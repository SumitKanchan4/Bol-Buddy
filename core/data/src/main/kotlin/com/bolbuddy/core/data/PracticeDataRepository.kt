package com.bolbuddy.core.data

import com.bolbuddy.core.domain.PoemSessionSummary
import com.bolbuddy.core.domain.RandomTableQuizSummary
import com.bolbuddy.core.domain.TableSessionSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Abstraction for persisting completed practice summaries (enables clean ViewModel testing).
 */
interface PracticeHistoryStore {
    suspend fun saveTableSummary(profileId: Long, summary: TableSessionSummary): Long
    suspend fun saveRandomTableSummary(profileId: Long, summary: RandomTableQuizSummary): Long = 0L
}

/**
 * Persistence contract for saved poems, syllabus topics, and completed poem recitation runs.
 */
interface PoemStore {
    fun observePoems(profileId: Long): Flow<List<PoemItemEntity>>
    fun observeSubjects(profileId: Long): Flow<List<SubjectEntity>>
    fun observeTopics(subjectId: Long): Flow<List<TopicEntity>>
    suspend fun getPoemById(poemId: Long): PoemItemEntity?
    suspend fun ensureDefaultPoemTopics(profileId: Long): List<TopicEntity>
    suspend fun ensureTopic(profileId: Long, subjectName: String, topicTitle: String): TopicEntity
    suspend fun getTopicsForProfile(profileId: Long): List<TopicEntity>
    suspend fun getTopicById(topicId: Long): TopicEntity?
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
) : PracticeHistoryStore, PoemStore {
    private val profileDao = database.kidProfileDao()
    private val syllabusDao = database.syllabusDao()
    private val sessionDao = database.practiceSessionDao()
    private val poemDao = database.poemDao()
    private val seedMutex = Mutex()

    fun observeProfiles(): Flow<List<KidProfileEntity>> = profileDao.observeProfiles()

    fun observeRecentSessions(profileId: Long): Flow<List<PracticeSessionEntity>> =
        sessionDao.observeRecentSessions(profileId)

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
                ),
            )
            listOf("Maths", "English", "Hindi").forEach { subjectName ->
                syllabusDao.insertSubject(SubjectEntity(profileId = newId, name = subjectName))
            }
            profileDao.getProfileById(newId)!!
        }

    suspend fun renameProfile(profileId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty()) {
            profileDao.renameProfile(profileId, trimmed)
        }
    }

    /**
     * Persists a finished [TableSessionSummary], logs all captured mistakes, and awards stars/streak.
     */
    override suspend fun saveTableSummary(profileId: Long, summary: TableSessionSummary): Long =
        recordSession(
            profileId = profileId,
            topicId = null,
            mode = MODE_TABLES,
            targetLabel = "Table of ${summary.tableNumber}",
            redCount = summary.redCount,
            starsEarned = summary.starsEarned,
            isCleanRun = summary.isCleanRun,
            mistakes = summary.mistakes.map { mistake ->
                MistakeRecordEntity(
                    sessionId = 0L,
                    expectedText = mistake.expectedEquation,
                    heardText = mistake.heardText,
                    mistakeType = mistake.type.name,
                )
            },
        )

    /**
     * Persists a finished [RandomTableQuizSummary], logs missed questions, and awards stars/streak.
     */
    override suspend fun saveRandomTableSummary(profileId: Long, summary: RandomTableQuizSummary): Long =
        recordSession(
            profileId = profileId,
            topicId = null,
            mode = MODE_RANDOM_TABLES,
            targetLabel = summary.rangeLabel,
            redCount = summary.redCount,
            starsEarned = summary.starsEarned,
            isCleanRun = summary.isCleanRun,
            mistakes = summary.mistakes.map { mistake ->
                MistakeRecordEntity(
                    sessionId = 0L,
                    expectedText = mistake.expectedEquation,
                    heardText = mistake.heardText,
                    mistakeType = mistake.type.name,
                )
            },
        )

    /**
     * Persists a finished [PoemSessionSummary], logs missed/wrong lines, and awards stars/streak.
     */
    override suspend fun savePoemSummary(profileId: Long, summary: PoemSessionSummary, topicId: Long?): Long =
        recordSession(
            profileId = profileId,
            topicId = topicId,
            mode = MODE_POEMS,
            targetLabel = summary.poemTitle.ifBlank { "Untitled Poem" },
            redCount = summary.redCount,
            starsEarned = summary.starsEarned,
            isCleanRun = summary.isCleanRun,
            mistakes = summary.mistakes.map { mistake ->
                MistakeRecordEntity(
                    sessionId = 0L,
                    expectedText = mistake.expectedLine,
                    heardText = mistake.heardText,
                    mistakeType = mistake.type.name,
                )
            },
        )

    private suspend fun recordSession(
        profileId: Long,
        topicId: Long?,
        mode: String,
        targetLabel: String,
        redCount: Int,
        starsEarned: Int,
        isCleanRun: Boolean,
        mistakes: List<MistakeRecordEntity>,
    ): Long {
        val session = PracticeSessionEntity(
            profileId = profileId,
            topicId = topicId,
            mode = mode,
            targetLabel = targetLabel,
            redCount = redCount,
            starsEarned = starsEarned,
            isCleanRun = isCleanRun,
            completedAtEpochMs = clockMs(),
        )
        return sessionDao.recordSessionAndRewards(
            session = session,
            mistakes = mistakes,
            profileDao = profileDao,
        )
    }

    override fun observePoems(profileId: Long): Flow<List<PoemItemEntity>> =
        poemDao.observePoems(profileId)

    override fun observeSubjects(profileId: Long): Flow<List<SubjectEntity>> =
        syllabusDao.observeSubjects(profileId)

    override fun observeTopics(subjectId: Long): Flow<List<TopicEntity>> =
        syllabusDao.observeTopics(subjectId)

    override suspend fun getPoemById(poemId: Long): PoemItemEntity? =
        poemDao.getPoemById(poemId)

    override suspend fun ensureDefaultPoemTopics(profileId: Long): List<TopicEntity> =
        seedMutex.withLock {
            val englishTopic = ensureTopicUnlocked(profileId, SUBJECT_ENGLISH, DEFAULT_ENGLISH_TOPIC)
            val hindiTopic = ensureTopicUnlocked(profileId, SUBJECT_HINDI, DEFAULT_HINDI_TOPIC)
            listOf(englishTopic, hindiTopic)
        }

    override suspend fun ensureTopic(profileId: Long, subjectName: String, topicTitle: String): TopicEntity =
        seedMutex.withLock {
            ensureTopicUnlocked(profileId, subjectName, topicTitle)
        }

    override suspend fun getTopicsForProfile(profileId: Long): List<TopicEntity> =
        syllabusDao.getTopicsForProfile(profileId)

    override suspend fun getTopicById(topicId: Long): TopicEntity? =
        syllabusDao.getTopicById(topicId)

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

    private suspend fun ensureTopicUnlocked(profileId: Long, subjectName: String, topicTitle: String): TopicEntity {
        val cleanSubject = subjectName.trim().ifEmpty { SUBJECT_ENGLISH }
        val cleanTopic = topicTitle.trim().ifEmpty { DEFAULT_ENGLISH_TOPIC }
        val subjects = syllabusDao.getSubjectsForProfile(profileId)
        val subject = subjects.firstOrNull { it.name.equals(cleanSubject, ignoreCase = true) }
            ?: run {
                val id = syllabusDao.insertSubject(SubjectEntity(profileId = profileId, name = cleanSubject))
                SubjectEntity(id = id, profileId = profileId, name = cleanSubject)
            }
        val existingTopic = syllabusDao.findTopicByTitle(subject.id, cleanTopic)
        if (existingTopic != null) return existingTopic
        val topicId = syllabusDao.insertTopic(TopicEntity(subjectId = subject.id, title = cleanTopic))
        return TopicEntity(id = topicId, subjectId = subject.id, title = cleanTopic)
    }

    suspend fun getMistakesForSession(sessionId: Long): List<MistakeRecordEntity> =
        sessionDao.getMistakesForSession(sessionId)

    companion object {
        const val MODE_TABLES = "TABLES"
        const val MODE_RANDOM_TABLES = "RANDOM_TABLES"
        const val MODE_POEMS = "POEMS"
        const val SUBJECT_ENGLISH = "English"
        const val SUBJECT_HINDI = "Hindi"
        const val DEFAULT_ENGLISH_TOPIC = "Rhymes"
        const val DEFAULT_HINDI_TOPIC = "Poems"
    }
}
