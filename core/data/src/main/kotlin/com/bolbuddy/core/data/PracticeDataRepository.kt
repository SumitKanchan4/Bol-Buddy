package com.bolbuddy.core.data

import com.bolbuddy.core.domain.TableSessionSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Abstraction for persisting completed practice summaries (enables clean ViewModel testing).
 */
interface PracticeHistoryStore {
    suspend fun saveTableSummary(profileId: Long, summary: TableSessionSummary): Long
}

/**
 * High-level local repository coordinating child profiles, default subjects, and table session logging.
 */
class PracticeDataRepository(
    private val database: BolBuddyDatabase,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) : PracticeHistoryStore {
    private val profileDao = database.kidProfileDao()
    private val syllabusDao = database.syllabusDao()
    private val sessionDao = database.practiceSessionDao()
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
    override suspend fun saveTableSummary(profileId: Long, summary: TableSessionSummary): Long {
        val session = PracticeSessionEntity(
            profileId = profileId,
            mode = MODE_TABLES,
            targetLabel = "Table of ${summary.tableNumber}",
            redCount = summary.redCount,
            starsEarned = summary.starsEarned,
            isCleanRun = summary.isCleanRun,
            completedAtEpochMs = clockMs(),
        )
        val mistakes = summary.mistakes.map { mistake ->
            MistakeRecordEntity(
                sessionId = 0L,
                expectedText = mistake.expectedEquation,
                heardText = mistake.heardText,
                mistakeType = mistake.type.name,
            )
        }
        return sessionDao.recordSessionAndRewards(
            session = session,
            mistakes = mistakes,
            profileDao = profileDao,
        )
    }

    suspend fun getMistakesForSession(sessionId: Long): List<MistakeRecordEntity> =
        sessionDao.getMistakesForSession(sessionId)

    companion object {
        const val MODE_TABLES = "TABLES"
    }
}
