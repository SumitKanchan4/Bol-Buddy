package com.bolbuddy.core.data

import androidx.room.withTransaction
import com.bolbuddy.core.domain.ACCURACY_GREEN_THRESHOLD
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.KidAvatarStyle
import com.bolbuddy.core.domain.PoemSessionSummary
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.domain.RandomTableQuizSummary
import com.bolbuddy.core.domain.StudyQuestionDraft
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizSummary
import com.bolbuddy.core.domain.TableSessionSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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
 * Persistence contract for Subjects (`en`/`hi` defaults), Chapters (`TopicEntity`), and Study Q&A/Blank/Meaning items.
 */
interface StudyContentStore {
    fun observeStudyQuestions(profileId: Long): Flow<List<StudyQuestionEntity>>
    fun observeSubjects(profileId: Long): Flow<List<SubjectEntity>>
    suspend fun getSubjectsForProfile(profileId: Long): List<SubjectEntity>
    suspend fun ensureSubject(profileId: Long, name: String, languageTag: String): SubjectEntity
    suspend fun updateSubjectLanguage(subjectId: Long, languageTag: String)
    suspend fun ensureChapter(subjectId: Long, chapterTitle: String): TopicEntity
    suspend fun getTopicsForProfile(profileId: Long): List<TopicEntity>
    suspend fun getTopicById(topicId: Long): TopicEntity?
    suspend fun getStudyQuestionsForTopic(topicId: Long, questionType: StudyQuestionType? = null): List<StudyQuestionEntity>
    suspend fun saveStudyQuestions(
        profileId: Long,
        topicId: Long,
        drafts: List<StudyQuestionDraft>,
        defaultLanguageTag: String,
        sourceType: String,
        replaceExistingForType: StudyQuestionType? = null,
    ): Int
    suspend fun updateStudyQuestion(question: StudyQuestionEntity)
    suspend fun deleteStudyQuestion(questionId: Long)
    suspend fun deleteChapter(topicId: Long)
    suspend fun saveStudySummary(profileId: Long, summary: StudyQuizSummary, topicId: Long? = null): Long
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
) : PracticeHistoryStore, PoemStore, StudyContentStore {
    private val profileDao = database.kidProfileDao()
    private val syllabusDao = database.syllabusDao()
    private val sessionDao = database.practiceSessionDao()
    private val poemDao = database.poemDao()
    private val studyQuestionDao = database.studyQuestionDao()
    private val seedMutex = Mutex()

    fun observeProfiles(): Flow<List<KidProfileEntity>> = profileDao.observeProfiles()

    fun observeRecentSessions(profileId: Long, limit: Int = 200): Flow<List<PracticeSessionEntity>> =
        sessionDao.observeRecentSessions(profileId, limit)

    /** Books (subjects) of one class, each with its chapter counts. */
    fun observeBooks(profileId: Long, classLabel: String): Flow<List<SubjectBook>> =
        syllabusDao.observeBooks(profileId, classLabel, learntPercent = ACCURACY_GREEN_THRESHOLD)

    /** Up to [limit] chapters to practise next in [classLabel], the most neglected first. */
    fun observeNextLessons(profileId: Long, classLabel: String, limit: Int): Flow<List<LessonSummary>> =
        syllabusDao.observeNextLessons(profileId, classLabel, limit)

    /** The newest practice whose mistakes are not fixed yet, or `null`. */
    fun observeSessionToFix(profileId: Long): Flow<PracticeSessionEntity?> =
        sessionDao.observeSessionToFix(profileId)

    /** Tables this child has said without a mistake, from the whole history. */
    fun observeMasteredTables(profileId: Long): Flow<Set<Int>> =
        sessionDao.observeCleanTargets(profileId, MODE_TABLES, minPercent = MASTERED_TABLE_PERCENT).map { labels ->
            labels.mapNotNull { it.removePrefix(TABLE_LABEL_PREFIX).toIntOrNull() }.toSet()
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
                    avatarKey = KidAvatarStyle.ASTRONAUT.key,
                    activeClass = "Class 1",
                    highestClass = "Class 1",
                ),
            )
            seedBaseSubjectsForClassUnlocked(profileId = newId, classLabel = "Class 1")
            profileDao.getProfileById(newId)!!
        }

    /**
     * Creates a new child profile (Play Store Families compliant: no Sex field) and seeds base subjects
     * (`Maths`, `English`, `Hindi`) in [initialClass].
     */
    suspend fun createProfile(
        name: String,
        avatarKey: String = KidAvatarStyle.DINO.key,
        ageYears: Int? = null,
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
                avatarKey = KidAvatarStyle.fromKey(avatarKey).key,
                ageYears = ageYears?.takeIf { it in 2..18 },
                activeClass = normalizedClass,
                highestClass = normalizedClass,
            ),
        )
        seedBaseSubjectsForClassUnlocked(profileId = newId, classLabel = normalizedClass)
        profileDao.getProfileById(newId)!!
    }

    suspend fun renameProfile(profileId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty()) {
            profileDao.renameProfile(profileId, trimmed)
        }
    }

    suspend fun updateProfileDetails(
        profileId: Long,
        name: String,
        avatarKey: String,
        ageYears: Int?,
    ) {
        val cleanName = name.trim().ifEmpty { return }
        profileDao.updateProfileDetails(
            profileId = profileId,
            name = cleanName,
            avatarKey = KidAvatarStyle.fromKey(avatarKey).key,
            ageYears = ageYears?.takeIf { it in 2..18 },
        )
    }

    /**
     * Switches the learner's remembered [activeClass] while preserving [KidProfileEntity.highestClass]
     * as the greatest promoted/selected class and ensuring default subjects exist in [targetClass].
     */
    suspend fun switchActiveClass(profileId: Long, targetClass: String): KidProfileEntity? =
        seedMutex.withLock {
            val profile = profileDao.getProfileById(profileId) ?: return@withLock null
            val normalizedTarget = ClassCatalog.normalizeClassLabel(targetClass)
            val updatedHighest = ClassCatalog.highestClassOf(profile.highestClass, normalizedTarget)
            profileDao.updateProfileClasses(
                profileId = profileId,
                activeClass = normalizedTarget,
                highestClass = updatedHighest,
            )
            seedBaseSubjectsForClassUnlocked(profileId = profileId, classLabel = normalizedTarget)
            profileDao.getProfileById(profileId)
        }

    /**
     * Promotes a child to [targetClass], seeding its subjects and either keeping older class content in Archive
     * or deleting old class chapters/poems while leaving Multiplication Tables stats untouched.
     */
    suspend fun promoteProfileClass(
        profileId: Long,
        targetClass: String,
        deletePreviousClassAssets: Boolean,
    ): KidProfileEntity? = seedMutex.withLock {
        val profile = profileDao.getProfileById(profileId) ?: return@withLock null
        val oldClass = ClassCatalog.normalizeClassLabel(profile.activeClass)
        val normalizedTarget = ClassCatalog.normalizeClassLabel(targetClass)
        val updatedHighest = ClassCatalog.highestClassOf(profile.highestClass, normalizedTarget)

        database.withTransaction {
            if (deletePreviousClassAssets && !oldClass.equals(normalizedTarget, ignoreCase = true)) {
                val oldSubjects = syllabusDao.getSubjectsForProfileAndClass(profileId, oldClass)
                oldSubjects.forEach { oldSubject ->
                    val oldTopics = syllabusDao.getTopicsForSubject(oldSubject.id)
                    oldTopics.forEach { topic ->
                        poemDao.deletePoemsByTopic(topic.id)
                    }
                    syllabusDao.deleteSubjectById(oldSubject.id)
                }
            }
            profileDao.updateProfileClasses(
                profileId = profileId,
                activeClass = normalizedTarget,
                highestClass = updatedHighest,
            )
            seedBaseSubjectsForClassUnlocked(profileId = profileId, classLabel = normalizedTarget)
        }
        profileDao.getProfileById(profileId)
    }

    /**
     * Persists a finished [TableSessionSummary], logs all captured mistakes, and awards stars/streak.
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
            classLabel = null, // Tables mastery stays universal across all classes
            mode = MODE_TABLES,
            targetLabel = "$TABLE_LABEL_PREFIX${summary.tableNumber}",
            redCount = summary.redCount,
            starsEarned = summary.starsEarned,
            isCleanRun = summary.isCleanRun,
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
     * Persists a finished [RandomTableQuizSummary], logs missed questions, and awards stars/streak.
     */
    override suspend fun saveRandomTableSummary(profileId: Long, summary: RandomTableQuizSummary): Long {
        val activeClass = resolveActiveClass(profileId)
        val subjects = syllabusDao.getSubjectsForProfile(profileId)
        val mathsSubjectId = subjects.firstOrNull {
            ClassCatalog.isMathsSubject(it.name) && it.classLabel.equals(activeClass, ignoreCase = true)
        }?.id ?: subjects.firstOrNull { ClassCatalog.isMathsSubject(it.name) }?.id
        return recordSession(
            profileId = profileId,
            topicId = null,
            subjectId = mathsSubjectId,
            classLabel = null, // Tables mastery stays universal across all classes
            mode = MODE_RANDOM_TABLES,
            targetLabel = summary.rangeLabel,
            redCount = summary.redCount,
            starsEarned = summary.starsEarned,
            isCleanRun = summary.isCleanRun,
            accuracyPercent = summary.accuracyPercent,
            totalQuestions = summary.totalQuestions,
            correctCount = summary.correctCount,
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
     * Persists a finished [PoemSessionSummary], logs missed/wrong lines, and awards stars/streak.
     */
    override suspend fun savePoemSummary(profileId: Long, summary: PoemSessionSummary, topicId: Long?): Long {
        val topic = topicId?.let { syllabusDao.getTopicById(it) }
        val subject = topic?.let { syllabusDao.getSubjectById(it.subjectId) }
        val accuracy = if (summary.totalLines == 0) 0 else (summary.linesCompletedCount * 100) / summary.totalLines
        return recordSession(
            profileId = profileId,
            topicId = topicId,
            subjectId = subject?.id,
            classLabel = subject?.classLabel ?: resolveActiveClass(profileId),
            mode = MODE_POEMS,
            targetLabel = summary.poemTitle.ifBlank { "Untitled Poem" },
            redCount = summary.redCount,
            starsEarned = summary.starsEarned,
            isCleanRun = summary.isCleanRun,
            accuracyPercent = accuracy,
            totalQuestions = summary.totalLines,
            correctCount = summary.linesCompletedCount,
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
    override suspend fun saveStudySummary(profileId: Long, summary: StudyQuizSummary, topicId: Long?): Long {
        val topic = topicId?.let { syllabusDao.getTopicById(it) }
        val subject = topic?.let { syllabusDao.getSubjectById(it.subjectId) }
        return recordSession(
            profileId = profileId,
            topicId = topicId,
            subjectId = subject?.id,
            classLabel = subject?.classLabel ?: resolveActiveClass(profileId),
            mode = MODE_STUDY_QA,
            targetLabel = "${summary.subjectName}: ${summary.chapterTitle}".trim(),
            redCount = summary.redCount,
            starsEarned = summary.starsEarned,
            isCleanRun = summary.isCleanRun,
            accuracyPercent = summary.accuracyPercent,
            totalQuestions = summary.totalQuestions,
            correctCount = summary.correctCount,
            mistakes = summary.mistakes.map { mistake ->
                MistakeRecordEntity(
                    sessionId = 0L,
                    expectedText = "${mistake.promptText} → ${mistake.expectedAnswer}",
                    heardText = mistake.heardText,
                    mistakeType = mistake.mistakeType.name,
                )
            },
        )
    }

    private suspend fun recordSession(
        profileId: Long,
        topicId: Long?,
        subjectId: Long?,
        classLabel: String?,
        mode: String,
        targetLabel: String,
        redCount: Int,
        starsEarned: Int,
        isCleanRun: Boolean,
        accuracyPercent: Int,
        totalQuestions: Int,
        correctCount: Int,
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
            subjectId = subjectId,
            accuracyPercent = accuracyPercent,
            totalQuestions = totalQuestions,
            correctCount = correctCount,
            classLabel = classLabel,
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

    override fun observeStudyQuestions(profileId: Long): Flow<List<StudyQuestionEntity>> =
        studyQuestionDao.observeQuestions(profileId)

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

    override suspend fun updateSubjectLanguage(subjectId: Long, languageTag: String) {
        syllabusDao.updateSubjectLanguage(subjectId, normalizeLangTag(languageTag))
    }

    override suspend fun ensureChapter(subjectId: Long, chapterTitle: String): TopicEntity =
        seedMutex.withLock {
            val cleanTitle = chapterTitle.trim().ifEmpty { "Chapter 1" }
            val existing = syllabusDao.findTopicByTitle(subjectId, cleanTitle)
            if (existing != null) return@withLock existing
            val id = syllabusDao.insertTopic(TopicEntity(subjectId = subjectId, title = cleanTitle))
            TopicEntity(id = id, subjectId = subjectId, title = cleanTitle)
        }

    override suspend fun getStudyQuestionsForTopic(
        topicId: Long,
        questionType: StudyQuestionType?,
    ): List<StudyQuestionEntity> = if (questionType == null) {
        studyQuestionDao.getQuestionsForTopic(topicId)
    } else {
        studyQuestionDao.getQuestionsForTopicAndType(topicId, questionType.name)
    }

    override suspend fun saveStudyQuestions(
        profileId: Long,
        topicId: Long,
        drafts: List<StudyQuestionDraft>,
        defaultLanguageTag: String,
        sourceType: String,
        replaceExistingForType: StudyQuestionType?,
    ): Int {
        val cleanDrafts = drafts.mapNotNull { draft ->
            val prompt = draft.promptText.trim()
            val answer = draft.answerText.trim()
            if (prompt.isEmpty() || answer.isEmpty()) null else draft.copy(promptText = prompt, answerText = answer)
        }
        if (replaceExistingForType != null) {
            studyQuestionDao.deleteByTopicAndType(topicId, replaceExistingForType.name)
        }
        if (cleanDrafts.isEmpty()) return 0
        val now = clockMs()
        val safeDefault = normalizeLangTag(defaultLanguageTag)
        val entities = cleanDrafts.map { draft ->
            StudyQuestionEntity(
                profileId = profileId,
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

    override suspend fun deleteChapter(topicId: Long) {
        syllabusDao.deleteTopicById(topicId)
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

    private suspend fun ensureTopicUnlocked(profileId: Long, subjectName: String, topicTitle: String): TopicEntity {
        val cleanSubject = subjectName.trim().ifEmpty { SUBJECT_ENGLISH }
        val cleanTopic = topicTitle.trim().ifEmpty { DEFAULT_ENGLISH_TOPIC }
        val activeClass = resolveActiveClass(profileId)
        val subjects = syllabusDao.getSubjectsForProfileAndClass(profileId, activeClass)
        val subject = subjects.firstOrNull { it.name.equals(cleanSubject, ignoreCase = true) }
            ?: run {
                val lang = ClassCatalog.defaultLanguageForSubject(cleanSubject)
                val id = syllabusDao.insertSubject(
                    SubjectEntity(
                        profileId = profileId,
                        name = cleanSubject,
                        languageTag = lang,
                        classLabel = activeClass,
                    ),
                )
                SubjectEntity(
                    id = id,
                    profileId = profileId,
                    name = cleanSubject,
                    languageTag = lang,
                    classLabel = activeClass,
                )
            }
        val existingTopic = syllabusDao.findTopicByTitle(subject.id, cleanTopic)
        if (existingTopic != null) return existingTopic
        val topicId = syllabusDao.insertTopic(TopicEntity(subjectId = subject.id, title = cleanTopic))
        return TopicEntity(id = topicId, subjectId = subject.id, title = cleanTopic)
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

    suspend fun getMistakesForSession(sessionId: Long): List<MistakeRecordEntity> =
        sessionDao.getMistakesForSession(sessionId)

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
        private const val TABLE_LABEL_PREFIX = "Table of "
        private const val MASTERED_TABLE_PERCENT = 90
        const val SUBJECT_MATHS = "Maths"
        const val SUBJECT_ENGLISH = "English"
        const val SUBJECT_HINDI = "Hindi"
        const val DEFAULT_ENGLISH_TOPIC = "Rhymes"
        const val DEFAULT_HINDI_TOPIC = "Poems"
    }
}
