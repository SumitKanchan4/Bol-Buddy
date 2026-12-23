package com.bolbuddy.core.domain

/**
 * Single question item inside a live or completed [StudyQuizEngine] session.
 */
data class StudyQuizItem(
    val id: Long = 0L,
    val index: Int = 0,
    val type: StudyQuestionType,
    val promptText: String,
    val expectedAnswer: String,
    val languageTag: String = PoemTextNormalizer.LANG_ENGLISH,
    val status: QuizQuestionStatus = QuizQuestionStatus.PENDING,
    val lastAccuracyPercent: Int = 0,
    val heardText: String = "",
) {
    /** Spoken TTS prompt respecting question type and EN/HI language. */
    val spokenPrompt: String
        get() = when (type) {
            StudyQuestionType.QA -> promptText
            StudyQuestionType.FILL_BLANK -> {
                val spokenBlank = if (languageTag == PoemTextNormalizer.LANG_HINDI) "खाली स्थान" else "blank"
                BLANK_REGEX.replace(promptText, spokenBlank)
            }
            StudyQuestionType.WORD_MEANING -> {
                if (languageTag == PoemTextNormalizer.LANG_HINDI) {
                    "$promptText का अर्थ क्या है?"
                } else {
                    "What is the meaning of $promptText?"
                }
            }
        }

    /** Spoken TTS correction read aloud when missed or answered incorrectly. */
    val spokenCorrection: String
        get() = when (type) {
            StudyQuestionType.QA -> {
                if (languageTag == PoemTextNormalizer.LANG_HINDI) "सही उत्तर है $expectedAnswer" else "The answer is $expectedAnswer"
            }
            StudyQuestionType.FILL_BLANK -> {
                if (BLANK_REGEX.containsMatchIn(promptText)) {
                    BLANK_REGEX.replaceFirst(promptText, expectedAnswer)
                } else if (languageTag == PoemTextNormalizer.LANG_HINDI) {
                    "सही उत्तर है $expectedAnswer"
                } else {
                    "The answer is $expectedAnswer"
                }
            }
            StudyQuestionType.WORD_MEANING -> {
                if (languageTag == PoemTextNormalizer.LANG_HINDI) {
                    "$promptText का अर्थ है $expectedAnswer"
                } else {
                    "$promptText means $expectedAnswer"
                }
            }
        }

    /** Readable visual banner answer shown on wrong/timeout feedback. */
    val correctionDisplay: String
        get() = when (type) {
            StudyQuestionType.FILL_BLANK ->
                if (BLANK_REGEX.containsMatchIn(promptText)) BLANK_REGEX.replaceFirst(promptText, expectedAnswer) else expectedAnswer
            StudyQuestionType.WORD_MEANING -> "$promptText = $expectedAnswer"
            StudyQuestionType.QA -> expectedAnswer
        }

    companion object {
        private val BLANK_REGEX = Regex("""_{2,}|\.{3,}|\[blank]|\(\s*\)""", RegexOption.IGNORE_CASE)
    }
}

/**
 * Word-level display state inside the active study answer card for live word-by-word highlighting.
 */
data class StudyAnswerWordState(
    val index: Int,
    val displayWord: String,
    val matched: Boolean,
)

/**
 * Missed or low-accuracy item recorded for end-of-session review and `Retry Missed Only`.
 */
data class StudyMistake(
    val itemIndex: Int,
    val type: StudyQuestionType,
    val promptText: String,
    val expectedAnswer: String,
    val heardText: String,
    val accuracyPercent: Int,
    val mistakeType: MistakeType,
)

/**
 * End-of-session report for a Q&A / Blanks / Word Meanings study drill.
 */
data class StudyQuizSummary(
    val subjectName: String,
    val chapterTitle: String,
    val languageTag: String,
    val totalQuestions: Int,
    val attemptedCount: Int,
    val correctCount: Int,
    val redCount: Int,
    val accuracyPercent: Int,
    val mistakes: List<StudyMistake>,
    val missedItems: List<StudyQuizItem>,
    val starsEarned: Int,
) {
    val isCleanRun: Boolean
        get() = totalQuestions > 0 && redCount == 0 && correctCount == totalQuestions
}

/**
 * Immutable UI snapshot for an active or finished [StudyQuizEngine] session.
 */
data class StudyQuizState(
    val subjectName: String,
    val chapterTitle: String,
    val waitOnMistake: Boolean,
    val items: List<StudyQuizItem>,
    val currentIndex: Int = 0,
    val activeAnswerWords: List<StudyAnswerWordState> = emptyList(),
    val currentWordAccuracyPercent: Int = 0,
    val hasSpokenAttemptOnActiveItem: Boolean = false,
    val feedbackSignal: FeedbackSignal = FeedbackSignal.NEUTRAL,
    val redFlashCount: Int = 0,
    val mistakes: List<StudyMistake> = emptyList(),
    val lastWrongHeardText: String? = null,
    val isFinished: Boolean = false,
    val summary: StudyQuizSummary? = null,
) {
    val activeItem: StudyQuizItem?
        get() = items.getOrNull(currentIndex)

    val correctCount: Int
        get() = items.count { it.status == QuizQuestionStatus.CORRECT }

    val attemptedCount: Int
        get() = items.count { it.status != QuizQuestionStatus.PENDING }

    val runningAccuracyPercent: Int
        get() = if (attemptedCount == 0) 100 else ((correctCount * 100f) / attemptedCount).toInt()

    val overallAccuracySignal: FeedbackSignal
        get() = if (attemptedCount == 0) FeedbackSignal.NEUTRAL else resolveAccuracySignal(runningAccuracyPercent)
}

/**
 * Pure Kotlin state machine for oral Q&A, Fill in the Blanks, and Word Meanings sessions.
 *
 * Matches expected answer words via [PoemTextNormalizer] (`>=80%` required for Q&A; `100%` exact
 * word target match required for Fill in the Blanks and Word Meanings) and classifies live attempts
 * into Green (`>=80%`), Amber (`50–79%`), and Red (`<50%`) tiers.
 */
class StudyQuizEngine(
    private val subjectName: String,
    private val chapterTitle: String,
    private val waitOnMistake: Boolean = false,
    items: List<StudyQuizItem>,
) {
    private val indexedItems = items.mapIndexed { idx, item ->
        item.copy(
            index = idx,
            status = QuizQuestionStatus.PENDING,
            lastAccuracyPercent = 0,
            heardText = "",
        )
    }

    private var state: StudyQuizState

    init {
        require(indexedItems.isNotEmpty()) { "Study quiz requires at least one question." }
        state = StudyQuizState(
            subjectName = subjectName.ifBlank { "Study" },
            chapterTitle = chapterTitle.ifBlank { "Chapter" },
            waitOnMistake = waitOnMistake,
            items = indexedItems,
            currentIndex = 0,
            activeAnswerWords = buildWordStates(indexedItems.first(), emptySet()),
        )
    }

    fun currentState(): StudyQuizState = state

    /**
     * Evaluates streaming (`isFinal = false`) or committed (`isFinal = true`) ASR text on the active item.
     */
    fun onTranscript(transcript: String, isFinal: Boolean): StudyQuizState {
        if (state.isFinished) return state
        val active = state.activeItem ?: return finish()

        val cleaned = transcript.trim()
        val match = evaluateAnswer(active, cleaned)

        if (!isFinal) {
            if (cleaned.isEmpty()) return state
            val wordStates = buildWordStates(active, match.matchedExpectedIndices)
            if (match.passed) {
                return markActiveCorrect(
                    active = active,
                    heardDisplay = cleaned,
                    accuracyPercent = match.accuracyPercent,
                )
            }
            val partialSignal = if (match.accuracyPercent >= AMBER_THRESHOLD) {
                FeedbackSignal.AMBER
            } else {
                state.feedbackSignal.takeIf { it == FeedbackSignal.AMBER } ?: FeedbackSignal.NEUTRAL
            }
            state = state.copy(
                activeAnswerWords = wordStates,
                currentWordAccuracyPercent = match.accuracyPercent,
                hasSpokenAttemptOnActiveItem = true,
                feedbackSignal = partialSignal,
            )
            return state
        }

        // Final utterance handling
        if (cleaned.isEmpty() || match.spokenTokens.isEmpty()) {
            return state
        }

        if (match.passed) {
            return markActiveCorrect(
                active = active,
                heardDisplay = cleaned,
                accuracyPercent = match.accuracyPercent,
            )
        }

        return recordWrongAttempt(
            active = active,
            heardDisplay = cleaned,
            accuracyPercent = match.accuracyPercent,
            matchedIndices = match.matchedExpectedIndices,
        )
    }

    /**
     * Skips the active question (timeout or Skip button), recording it as missed for `Retry Missed Only`.
     */
    fun skipCurrentItem(reasonText: String = "(skipped)"): StudyQuizState {
        if (state.isFinished) return state
        val active = state.activeItem ?: return finish()

        val updatedItems = state.items.toMutableList()
        updatedItems[state.currentIndex] = active.copy(
            status = QuizQuestionStatus.SKIPPED,
            lastAccuracyPercent = state.currentWordAccuracyPercent,
            heardText = reasonText,
        )
        val newMistake = StudyMistake(
            itemIndex = active.index,
            type = active.type,
            promptText = active.promptText,
            expectedAnswer = active.expectedAnswer,
            heardText = reasonText,
            accuracyPercent = state.currentWordAccuracyPercent,
            mistakeType = MistakeType.MISSED_STEP,
        )
        val nextIndex = state.currentIndex + 1
        val nextItem = updatedItems.getOrNull(nextIndex)
        state = state.copy(
            items = updatedItems,
            currentIndex = nextIndex,
            activeAnswerWords = nextItem?.let { buildWordStates(it, emptySet()) } ?: emptyList(),
            currentWordAccuracyPercent = 0,
            hasSpokenAttemptOnActiveItem = false,
            feedbackSignal = FeedbackSignal.RED,
            redFlashCount = state.redFlashCount + 1,
            mistakes = state.mistakes + newMistake,
            lastWrongHeardText = reasonText,
        )
        return state
    }

    /** Finalizes the session and generates [StudyQuizSummary]. */
    fun finish(): StudyQuizState {
        if (state.isFinished) return state
        val total = state.items.size
        val attempted = state.items.count { it.status != QuizQuestionStatus.PENDING }
        val correct = state.items.count { it.status == QuizQuestionStatus.CORRECT }
        val accuracyPercent = if (total == 0) 0 else ((correct * 100f) / total).toInt()
        val missedItems = state.items.filter { it.status != QuizQuestionStatus.CORRECT }
        val stars = when {
            attempted == 0 -> 0
            accuracyPercent >= 80 && state.redFlashCount == 0 -> 3
            accuracyPercent >= 60 -> 2
            else -> 1
        }
        val summary = StudyQuizSummary(
            subjectName = state.subjectName,
            chapterTitle = state.chapterTitle,
            languageTag = state.items.firstOrNull()?.languageTag ?: PoemTextNormalizer.LANG_ENGLISH,
            totalQuestions = total,
            attemptedCount = attempted,
            correctCount = correct,
            redCount = state.redFlashCount,
            accuracyPercent = accuracyPercent,
            mistakes = state.mistakes,
            missedItems = missedItems,
            starsEarned = stars,
        )
        state = state.copy(
            isFinished = true,
            summary = summary,
        )
        return state
    }

    private fun markActiveCorrect(
        active: StudyQuizItem,
        heardDisplay: String,
        accuracyPercent: Int,
    ): StudyQuizState {
        val updatedItems = state.items.toMutableList()
        updatedItems[state.currentIndex] = active.copy(
            status = QuizQuestionStatus.CORRECT,
            lastAccuracyPercent = accuracyPercent,
            heardText = heardDisplay,
        )
        val nextIndex = state.currentIndex + 1
        val nextItem = updatedItems.getOrNull(nextIndex)
        state = state.copy(
            items = updatedItems,
            currentIndex = nextIndex,
            activeAnswerWords = nextItem?.let { buildWordStates(it, emptySet()) } ?: emptyList(),
            currentWordAccuracyPercent = accuracyPercent,
            hasSpokenAttemptOnActiveItem = false,
            feedbackSignal = FeedbackSignal.GREEN,
            lastWrongHeardText = null,
        )
        return state
    }

    private fun recordWrongAttempt(
        active: StudyQuizItem,
        heardDisplay: String,
        accuracyPercent: Int,
        matchedIndices: Set<Int>,
    ): StudyQuizState {
        val updatedItems = state.items.toMutableList()
        updatedItems[state.currentIndex] = active.copy(
            status = QuizQuestionStatus.WRONG,
            lastAccuracyPercent = accuracyPercent,
            heardText = heardDisplay,
        )
        val existingMissed = state.mistakes.any { it.itemIndex == active.index }
        val updatedMistakes = if (existingMissed) {
            state.mistakes
        } else {
            state.mistakes + StudyMistake(
                itemIndex = active.index,
                type = active.type,
                promptText = active.promptText,
                expectedAnswer = active.expectedAnswer,
                heardText = heardDisplay,
                accuracyPercent = accuracyPercent,
                mistakeType = MistakeType.WRONG_ANSWER,
            )
        }
        val signal = resolveAccuracySignal(accuracyPercent) // AMBER (50..79) or RED (<50)
        return if (waitOnMistake) {
            state = state.copy(
                items = updatedItems,
                activeAnswerWords = buildWordStates(active, matchedIndices),
                currentWordAccuracyPercent = accuracyPercent,
                hasSpokenAttemptOnActiveItem = true,
                feedbackSignal = signal,
                redFlashCount = state.redFlashCount + 1,
                mistakes = updatedMistakes,
                lastWrongHeardText = heardDisplay,
            )
            state
        } else {
            val nextIndex = state.currentIndex + 1
            val nextItem = updatedItems.getOrNull(nextIndex)
            state = state.copy(
                items = updatedItems,
                currentIndex = nextIndex,
                activeAnswerWords = nextItem?.let { buildWordStates(it, emptySet()) } ?: emptyList(),
                currentWordAccuracyPercent = accuracyPercent,
                hasSpokenAttemptOnActiveItem = true,
                feedbackSignal = signal,
                redFlashCount = state.redFlashCount + 1,
                mistakes = updatedMistakes,
                lastWrongHeardText = heardDisplay,
            )
            state
        }
    }

    private data class AnswerEvaluation(
        val spokenTokens: List<String>,
        val matchedExpectedIndices: Set<Int>,
        val accuracyPercent: Int,
        val passed: Boolean,
    )

    private fun evaluateAnswer(item: StudyQuizItem, transcript: String): AnswerEvaluation {
        val expectedTokens = PoemTextNormalizer.tokenize(item.expectedAnswer, item.languageTag)
        val spokenTokens = PoemTextNormalizer.tokenize(transcript, item.languageTag)
        if (expectedTokens.isEmpty()) {
            val match = spokenTokens.isNotEmpty()
            return AnswerEvaluation(spokenTokens, emptySet(), if (match) 100 else 0, match)
        }

        val usedSpoken = BooleanArray(spokenTokens.size)
        val matchedExpected = linkedSetOf<Int>()
        for (expIdx in expectedTokens.indices) {
            val expToken = expectedTokens[expIdx]
            for (spIdx in spokenTokens.indices) {
                if (!usedSpoken[spIdx] && PoemTextNormalizer.wordsMatch(expToken, spokenTokens[spIdx])) {
                    usedSpoken[spIdx] = true
                    matchedExpected += expIdx
                    break
                }
            }
        }
        val percent = ((matchedExpected.size * 100f) / expectedTokens.size).toInt().coerceIn(0, 100)
        val required = requiredPassPercent(item.type)
        return AnswerEvaluation(
            spokenTokens = spokenTokens,
            matchedExpectedIndices = matchedExpected,
            accuracyPercent = percent,
            passed = percent >= required,
        )
    }

    private fun buildWordStates(item: StudyQuizItem, matchedExpectedIndices: Set<Int>): List<StudyAnswerWordState> {
        val rawWords = item.expectedAnswer.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        var tokenCursor = 0
        return rawWords.mapIndexed { idx, rawWord ->
            val wordTokens = PoemTextNormalizer.tokenize(rawWord, item.languageTag)
            val isMatched = if (wordTokens.isEmpty()) {
                false
            } else {
                val rangeEnd = tokenCursor + wordTokens.size
                val allHit = (tokenCursor until rangeEnd).all { it in matchedExpectedIndices }
                tokenCursor = rangeEnd
                allHit
            }
            StudyAnswerWordState(
                index = idx,
                displayWord = rawWord,
                matched = isMatched,
            )
        }
    }

    companion object {
        private const val AMBER_THRESHOLD = 50
        private const val QA_PASS_THRESHOLD = 80
        private const val STRICT_PASS_THRESHOLD = 100

        /** Minimum word-accuracy percentage required to pass an item of [type]. */
        fun requiredPassPercent(type: StudyQuestionType): Int =
            if (type == StudyQuestionType.QA) QA_PASS_THRESHOLD else STRICT_PASS_THRESHOLD
    }
}
