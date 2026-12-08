package com.bolbuddy.core.domain

import kotlin.random.Random

/**
 * Per-question completion status inside an oral quiz session.
 */
enum class QuizQuestionStatus {
    PENDING,
    CORRECT,
    WRONG,
    SKIPPED,
}

/**
 * Single dodging-table multiplication item (`tableNumber × multiplier = ?`) with spoken TTS prompt text.
 */
data class RandomTableQuestion(
    val index: Int,
    val tableNumber: Int,
    val multiplier: Int,
    val status: QuizQuestionStatus = QuizQuestionStatus.PENDING,
    val heardText: String = "",
) {
    val expectedProduct: Int get() = tableNumber * multiplier
    val displayPrompt: String get() = "$tableNumber × $multiplier = ?"
    val formattedEquation: String get() = "$tableNumber × $multiplier = $expectedProduct"

    /** Clear spoken prompt (e.g. `"What is 7 times 6?"`). */
    val spokenPrompt: String
        get() = "What is $tableNumber times $multiplier?"

    /** Clear spoken correction (e.g. `"7 times 6 is 42"`). */
    val spokenCorrection: String
        get() = "$tableNumber times $multiplier is $expectedProduct"
}

/**
 * End-of-session summary for a [RandomTableQuizEngine] run, preserving missed questions for targeted retry.
 */
data class RandomTableQuizSummary(
    val minTable: Int,
    val maxTable: Int,
    val totalQuestions: Int,
    val attemptedCount: Int,
    val correctCount: Int,
    val redCount: Int,
    val accuracyPercent: Int,
    val mistakes: List<TableMistake>,
    val missedQuestions: List<RandomTableQuestion>,
    val starsEarned: Int,
) {
    val isCleanRun: Boolean
        get() = totalQuestions > 0 && redCount == 0 && correctCount == totalQuestions

    val rangeLabel: String
        get() = if (minTable == maxTable) "Table $minTable (Random)" else "Tables $minTable–$maxTable (Random)"
}

/**
 * Immutable UI snapshot of an active or finished Random Table Quiz session.
 */
data class RandomTableQuizState(
    val minTable: Int,
    val maxTable: Int,
    val waitOnMistake: Boolean,
    val questions: List<RandomTableQuestion>,
    val currentIndex: Int = 0,
    val feedbackSignal: FeedbackSignal = FeedbackSignal.NEUTRAL,
    val redFlashCount: Int = 0,
    val mistakes: List<TableMistake> = emptyList(),
    val lastWrongHeardText: String? = null,
    val isFinished: Boolean = false,
    val summary: RandomTableQuizSummary? = null,
) {
    val activeQuestion: RandomTableQuestion?
        get() = questions.getOrNull(currentIndex)

    val correctCount: Int
        get() = questions.count { it.status == QuizQuestionStatus.CORRECT }

    val attemptedCount: Int
        get() = questions.count { it.status != QuizQuestionStatus.PENDING }

    /** Running accuracy percentage across completed questions, or 100 before the first answer. */
    val runningAccuracyPercent: Int
        get() = if (attemptedCount == 0) 100 else ((correctCount * 100f) / attemptedCount).toInt()

    /** 3-tier overall accuracy signal (`>=80%` Green, `50–79%` Amber, `<50%` Red). */
    val overallAccuracySignal: FeedbackSignal
        get() = when {
            attemptedCount == 0 -> FeedbackSignal.NEUTRAL
            runningAccuracyPercent >= PASS_PERCENT_THRESHOLD -> FeedbackSignal.GREEN
            runningAccuracyPercent >= AMBER_PERCENT_THRESHOLD -> FeedbackSignal.AMBER
            else -> FeedbackSignal.RED
        }

    private companion object {
        const val PASS_PERCENT_THRESHOLD = 80
        const val AMBER_PERCENT_THRESHOLD = 50
    }
}

/**
 * Pure Kotlin state machine for oral Random Table ("dodging tables") quizzes across tables `2..20`.
 *
 * Accepts either the product alone (`"42"`) or full Indian English phrasing (`"7 six ja 42"`),
 * supports Flow vs. Wait-on-Mistake mode, tracks missed questions for `Retry Missed Only`,
 * and avoids triggering false Reds on unstable partial speech.
 */
class RandomTableQuizEngine(
    private val minTable: Int,
    private val maxTable: Int,
    private val waitOnMistake: Boolean = false,
    questions: List<RandomTableQuestion>,
) {
    init {
        require(minTable in TableSessionEngine.MIN_TABLE..TableSessionEngine.MAX_TABLE) {
            "minTable out of range: $minTable"
        }
        require(maxTable in minTable..TableSessionEngine.MAX_TABLE) {
            "maxTable out of range: $maxTable"
        }
        require(questions.isNotEmpty()) { "Quiz must contain at least one question" }
    }

    private var state = RandomTableQuizState(
        minTable = minTable,
        maxTable = maxTable,
        waitOnMistake = waitOnMistake,
        questions = questions.mapIndexed { idx, q ->
            q.copy(index = idx, status = QuizQuestionStatus.PENDING, heardText = "")
        },
        currentIndex = 0,
    )

    fun currentState(): RandomTableQuizState = state

    /**
     * Evaluates a partial or final ASR transcript against the active question.
     * Only commits a match on partials (strictly waiting for `isFinal = true` before logging wrong answers).
     */
    fun onTranscript(transcript: String, isFinal: Boolean): RandomTableQuizState {
        if (state.isFinished) return state
        val active = state.activeQuestion ?: return state
        val tokens = IndianCadenceNormalizer.normalize(transcript)
        if (tokens.isEmpty()) return state

        val eval = evaluateTokensForQuestion(active, tokens, isFinal)
        return when (eval) {
            EvalResult.WAIT -> state
            EvalResult.MATCHED -> {
                val updatedQuestions = state.questions.toMutableList()
                updatedQuestions[state.currentIndex] = active.copy(
                    status = QuizQuestionStatus.CORRECT,
                    heardText = transcript.trim(),
                )
                state = state.copy(
                    questions = updatedQuestions,
                    currentIndex = state.currentIndex + 1,
                    feedbackSignal = FeedbackSignal.GREEN,
                    lastWrongHeardText = null,
                )
                state
            }
            is EvalResult.WRONG -> {
                if (!isFinal) return state
                recordWrongAttempt(active = active, heardDisplay = eval.heardDisplay)
            }
        }
    }

    /** Marks the active question as skipped (or wrong on silence timeout) and advances cleanly. */
    fun skipCurrentQuestion(heardReason: String = "(skipped)"): RandomTableQuizState {
        if (state.isFinished) return state
        val active = state.activeQuestion ?: return state
        val updatedQuestions = state.questions.toMutableList()
        val finalStatus = if (active.status == QuizQuestionStatus.WRONG) {
            QuizQuestionStatus.WRONG
        } else {
            QuizQuestionStatus.SKIPPED
        }
        updatedQuestions[state.currentIndex] = active.copy(
            status = finalStatus,
            heardText = active.heardText.ifBlank { heardReason },
        )
        val alreadyLogged = state.mistakes.any { it.stepIndex == active.index }
        val updatedMistakes = if (alreadyLogged) {
            state.mistakes
        } else {
            state.mistakes + TableMistake(
                stepIndex = active.index,
                expectedEquation = active.formattedEquation,
                heardText = heardReason,
                type = MistakeType.MISSED_STEP,
            )
        }
        state = state.copy(
            questions = updatedQuestions,
            currentIndex = state.currentIndex + 1,
            feedbackSignal = FeedbackSignal.RED,
            redFlashCount = if (alreadyLogged) state.redFlashCount else state.redFlashCount + 1,
            mistakes = updatedMistakes,
            lastWrongHeardText = null,
        )
        return state
    }

    /** Finalizes the quiz session and builds [RandomTableQuizSummary] with missed questions for retry. */
    fun finish(): RandomTableQuizState {
        if (state.isFinished) return state
        val total = state.questions.size
        val correct = state.questions.count { it.status == QuizQuestionStatus.CORRECT }
        val attempted = state.questions.count { it.status != QuizQuestionStatus.PENDING }
        val accuracy = if (total == 0) 0 else ((correct * 100f) / total).toInt()
        val missedQuestions = state.questions.filter {
            it.status == QuizQuestionStatus.WRONG || it.status == QuizQuestionStatus.SKIPPED
        }
        val stars = when {
            attempted == 0 -> 0
            accuracy == 100 && state.redFlashCount == 0 -> 3
            accuracy >= 80 -> 2
            correct > 0 -> 1
            else -> 0
        }
        val summary = RandomTableQuizSummary(
            minTable = minTable,
            maxTable = maxTable,
            totalQuestions = total,
            attemptedCount = attempted,
            correctCount = correct,
            redCount = state.redFlashCount,
            accuracyPercent = accuracy,
            mistakes = state.mistakes,
            missedQuestions = missedQuestions,
            starsEarned = stars,
        )
        state = state.copy(
            isFinished = true,
            summary = summary,
        )
        return state
    }

    private fun recordWrongAttempt(
        active: RandomTableQuestion,
        heardDisplay: String,
    ): RandomTableQuizState {
        val updatedQuestions = state.questions.toMutableList()
        updatedQuestions[state.currentIndex] = active.copy(
            status = QuizQuestionStatus.WRONG,
            heardText = heardDisplay,
        )
        val newMistake = TableMistake(
            stepIndex = active.index,
            expectedEquation = active.formattedEquation,
            heardText = heardDisplay,
            type = MistakeType.WRONG_ANSWER,
        )
        val alreadyLogged = state.mistakes.any { it.stepIndex == active.index }
        val updatedMistakes = if (alreadyLogged) {
            state.mistakes.map { if (it.stepIndex == active.index) newMistake else it }
        } else {
            state.mistakes + newMistake
        }
        state = state.copy(
            questions = updatedQuestions,
            currentIndex = if (waitOnMistake) state.currentIndex else state.currentIndex + 1,
            feedbackSignal = FeedbackSignal.RED,
            redFlashCount = state.redFlashCount + 1,
            mistakes = updatedMistakes,
            lastWrongHeardText = heardDisplay,
        )
        return state
    }

    private sealed interface EvalResult {
        data object MATCHED : EvalResult
        data object WAIT : EvalResult
        data class WRONG(val heardDisplay: String) : EvalResult
    }

    private fun evaluateTokensForQuestion(
        question: RandomTableQuestion,
        tokens: List<SpokenToken>,
        isFinal: Boolean,
    ): EvalResult {
        val numbers = tokens.filterIsInstance<SpokenToken.Number>().map { it.value }
        if (numbers.isEmpty()) {
            // Hesitation words ("um", "wait", "what") without any digit must not fail a question.
            return EvalResult.WAIT
        }

        // 1. Check explicit full-equation pattern first (e.g. "7 6 ja 42" or merged "76 42")
        val eqProduct = extractSpokenEquationProduct(question, tokens)
        if (eqProduct != null) {
            return if (eqProduct == question.expectedProduct) {
                EvalResult.MATCHED
            } else if (!isFinal) {
                EvalResult.WAIT
            } else {
                EvalResult.WRONG(eqProduct.toString())
            }
        }

        // 2. Guard against echoing `tableNumber` on x1 (e.g. "7..." before finishing "7 ones are 8")
        // or repeating just the prompt factors (e.g. "7 sixes are..." / "7 times 6...") before answering.
        if (question.multiplier == 1 && numbers.size == 1 && numbers.first() == question.tableNumber && !isFinal) {
            return EvalResult.WAIT
        }
        if (numbers == listOf(question.tableNumber, question.multiplier)) {
            return EvalResult.WAIT
        }

        // 3. Direct product match anywhere in spoken numbers (e.g. "42" or "answer is 42")
        if (question.expectedProduct in numbers) {
            return EvalResult.MATCHED
        }

        if (!isFinal) return EvalResult.WAIT

        // On final mismatch, avoid blaming trailing echoed prompt tokens like "7, 6" if no product was spoken;
        // report the last meaningful number spoken.
        val meaningfulWrong = numbers.lastOrNull { it != question.tableNumber && it != question.multiplier }
            ?: numbers.last()
        return EvalResult.WRONG(meaningfulWrong.toString())
    }

    private fun extractSpokenEquationProduct(
        question: RandomTableQuestion,
        tokens: List<SpokenToken>,
    ): Int? {
        for (i in tokens.indices) {
            val t0 = tokens[i] as? SpokenToken.Number ?: continue

            // Merged single-digit table + multiplier (e.g. "76 42" for 7 x 6 = 42)
            if (question.tableNumber in 2..9 &&
                question.multiplier in 1..9 &&
                t0.value == question.tableNumber * 10 + question.multiplier
            ) {
                val nextNum = findNextNumberAfterConnectors(tokens, i + 1)
                if (nextNum != null) return nextNum
            }

            // Standard "[tableNumber] [connector] [multiplier] [connector] [product]"
            if (t0.value == question.tableNumber) {
                var j = i + 1
                while (j < tokens.size && tokens[j] is SpokenToken.Connector) j++
                val multTok = tokens.getOrNull(j) as? SpokenToken.Number
                if (multTok != null && multTok.value == question.multiplier) {
                    val prod = findNextNumberAfterConnectors(tokens, j + 1)
                    if (prod != null) return prod
                }
            }
        }
        return null
    }

    private fun findNextNumberAfterConnectors(tokens: List<SpokenToken>, startIdx: Int): Int? {
        var idx = startIdx
        var skippedNoise = 0
        while (idx < tokens.size) {
            when (val tok = tokens[idx]) {
                is SpokenToken.Connector -> idx++
                is SpokenToken.Noise -> {
                    if (skippedNoise < 1 && idx + 1 < tokens.size) {
                        skippedNoise++
                        idx++
                    } else {
                        return null
                    }
                }
                is SpokenToken.Number -> return tok.value
            }
        }
        return null
    }

    companion object {
        /**
         * Builds a shuffled list of [RandomTableQuestion] across `[minTable]..[maxTable]`.
         * Single-table 10-question quizzes include `×1..×10`; multi-table drills focus on `×2..×10`.
         */
        fun generateQuestions(
            minTable: Int,
            maxTable: Int,
            count: Int,
            random: Random = Random.Default,
        ): List<RandomTableQuestion> {
            require(minTable in TableSessionEngine.MIN_TABLE..TableSessionEngine.MAX_TABLE)
            require(maxTable in minTable..TableSessionEngine.MAX_TABLE)
            require(count > 0)

            val multRange = if (minTable == maxTable && count >= 10) 1..10 else 2..10
            val basePool = (minTable..maxTable).flatMap { table ->
                multRange.map { mult ->
                    RandomTableQuestion(index = 0, tableNumber = table, multiplier = mult)
                }
            }
            val result = mutableListOf<RandomTableQuestion>()
            while (result.size < count) {
                val batch = basePool.shuffled(random).toMutableList()
                // Avoid back-to-back identical question across batch wrap
                if (result.isNotEmpty() && batch.size > 1 &&
                    batch.first().tableNumber == result.last().tableNumber &&
                    batch.first().multiplier == result.last().multiplier
                ) {
                    val swap = batch.removeAt(0)
                    batch.add(swap)
                }
                val needed = minOf(count - result.size, batch.size)
                result.addAll(batch.take(needed))
            }
            return result.mapIndexed { idx, q -> q.copy(index = idx) }
        }
    }
}
