package com.bolbuddy.core.domain

/**
 * Visual color state emitted to the Compose UI during active recitation and oral quizzes.
 */
enum class FeedbackSignal {
    NEUTRAL,
    GREEN,
    AMBER,
    RED,
}

/**
 * Completion status of an individual multiplication step (`N × k`).
 */
enum class StepStatus {
    PENDING,
    CORRECT,
    WRONG,
    MISSED,
    SKIPPED_START,
}

/**
 * Categorizes logged mistakes for the Finish summary screen.
 */
enum class MistakeType {
    WRONG_ANSWER,
    MISSED_STEP,
}

/**
 * A single multiplication step within a table practice session.
 */
data class TableStep(
    val index: Int,
    val tableNumber: Int,
    val multiplier: Int,
    val expectedProduct: Int,
    val status: StepStatus = StepStatus.PENDING,
) {
    /** Formatted expression, e.g. `"2 × 3 = 6"`. */
    val formattedEquation: String
        get() = "$tableNumber × $multiplier = $expectedProduct"
}

/**
 * Detailed record of a wrong or skipped step captured during a session.
 */
data class TableMistake(
    val stepIndex: Int,
    val expectedEquation: String,
    val heardText: String,
    val type: MistakeType,
)

/**
 * End-of-session summary shown when the child taps Finish.
 */
data class TableSessionSummary(
    val tableNumber: Int,
    val totalSteps: Int,
    val stepsCompletedCount: Int,
    val redCount: Int,
    val mistakes: List<TableMistake>,
    val starsEarned: Int,
) {
    val isCleanRun: Boolean get() = redCount == 0 && stepsCompletedCount >= 9
}

/**
 * Immutable UI snapshot of an active or finished table session.
 */
data class TableSessionState(
    val tableNumber: Int,
    val waitOnMistake: Boolean,
    val steps: List<TableStep>,
    val currentStepIndex: Int,
    val feedbackSignal: FeedbackSignal = FeedbackSignal.NEUTRAL,
    val redFlashCount: Int = 0,
    val mistakes: List<TableMistake> = emptyList(),
    val isFinished: Boolean = false,
    val summary: TableSessionSummary? = null,
) {
    /** Active step shown on the flashcard, or the last step once all 10 are reached. */
    val activeStep: TableStep
        get() = steps[currentStepIndex.coerceIn(0, steps.lastIndex)]
}

/**
 * Pure Kotlin state machine driving Indian English Maths table recitation (`2..20`, `×1..×10`).
 *
 * Supports:
 * - Smart `×1` auto-skip when the child starts straight at `"N 2 ja 2N"`
 * - Non-blocking continuous flow (default) with `+1/+2` skip lookahead and immediate recovery
 * - Optional Wait-on-Mistake beginner mode that holds on the current card until corrected
 * - Streaming ASR token tracking across repeated partial hypotheses and committed final results
 */
class TableSessionEngine(
    val tableNumber: Int,
    val waitOnMistake: Boolean = false,
    private val maxMultiplier: Int = DEFAULT_MAX_MULTIPLIER,
) {
    init {
        require(tableNumber in MIN_TABLE..MAX_TABLE) {
            "Table number must be between $MIN_TABLE and $MAX_TABLE, got $tableNumber"
        }
        require(maxMultiplier in 2..20) {
            "Max multiplier must be >= 2"
        }
    }

    private var state = TableSessionState(
        tableNumber = tableNumber,
        waitOnMistake = waitOnMistake,
        steps = (1..maxMultiplier).map { mult ->
            TableStep(
                index = mult - 1,
                tableNumber = tableNumber,
                multiplier = mult,
                expectedProduct = tableNumber * mult,
            )
        },
        currentStepIndex = 0,
    )

    /**
     * Tracks how many normalized tokens from the current ongoing ASR utterance
     * have already been consumed so partial updates don't re-trigger prior matches.
     */
    private var consumedTokenCount: Int = 0

    /**
     * Remembers steps already matched inside the current ongoing ASR utterance so
     * partial-to-final revisions (e.g., `"twenty five ten"` -> `"to five job ten"`)
     * never trigger a false wrong answer on an already-accepted product.
     */
    private val utteranceMatchedProducts = mutableSetOf<Int>()

    /** Returns the current immutable [TableSessionState]. */
    fun currentState(): TableSessionState = state

    /**
     * Processes an ASR transcript update (`isFinal = false` for live streaming partials,
     * `isFinal = true` when Vosk finalizes an utterance segment).
     */
    fun onTranscript(transcript: String, isFinal: Boolean): TableSessionState {
        if (state.isFinished) return state

        val tokens = IndianCadenceNormalizer.normalize(transcript)
        if (consumedTokenCount > tokens.size) {
            // ASR revised an earlier partial slightly shorter; re-sync safely.
            consumedTokenCount = tokens.size
        }

        while (consumedTokenCount < tokens.size && !state.isFinished && state.currentStepIndex < state.steps.size) {
            val window = tokens.subList(consumedTokenCount, tokens.size)
            val leadingIgnored = countLeadingNonNumbers(window)
            if (leadingIgnored >= window.size) {
                if (isFinal) consumedTokenCount += leadingIgnored
                break
            }
            val effectiveWindow = window.subList(leadingIgnored, window.size)
            val previousRedCount = state.redFlashCount
            val previousStepIndex = state.currentStepIndex
            val consumed = tryProcessWindow(effectiveWindow, isFinal)
            if (consumed <= 0) break
            // Only advance consumedTokenCount past leading noise/connectors once an actual match/action committed.
            consumedTokenCount += leadingIgnored + consumed
            // Prevent a noisy/repetitive ASR segment (e.g. "3, 4, 4, 4, 4" or "1, 2, 3") from cascading multiple WRONG advances.
            val loggedWrongStep = state.redFlashCount > previousRedCount &&
                state.steps.getOrNull(previousStepIndex)?.status == StepStatus.WRONG
            if (loggedWrongStep) {
                if (isFinal) consumedTokenCount = tokens.size
                break
            }
        }

        if (isFinal) {
            consumedTokenCount = 0
            utteranceMatchedProducts.clear()
        }
        return state
    }

    private fun countLeadingNonNumbers(window: List<SpokenToken>): Int {
        var idx = 0
        while (idx < window.size && window[idx] !is SpokenToken.Number) {
            idx++
        }
        return idx
    }

    /**
     * Marks the session as finished manually and generates the [TableSessionSummary].
     */
    fun finish(): TableSessionState {
        if (state.isFinished) return state
        val completedCount = state.steps.count {
            it.status == StepStatus.CORRECT ||
                it.status == StepStatus.WRONG ||
                it.status == StepStatus.SKIPPED_START
        }
        val stars = calculateStars(completedCount = completedCount, redCount = state.redFlashCount)
        val summary = TableSessionSummary(
            tableNumber = tableNumber,
            totalSteps = state.steps.size,
            stepsCompletedCount = completedCount,
            redCount = state.redFlashCount,
            mistakes = state.mistakes,
            starsEarned = stars,
        )
        state = state.copy(
            isFinished = true,
            summary = summary,
        )
        return state
    }

    /**
     * Attempts to consume one meaningful utterance step from [window].
     * Returns the number of tokens consumed, or `0` if more streaming audio is needed.
     */
    private fun tryProcessWindow(window: List<SpokenToken>, isFinal: Boolean): Int {
        val first = window.first()
        if (first !is SpokenToken.Number) {
            return 1
        }

        // Handle ASR merged "tens + unit" tokens caused by Indian cadence (e.g., "2 2 ja 4" -> "twenty four" [24],
        // "2 5 ja 10" -> "twenty five ten" [25, 10]) when tableNumber is 2..9.
        val mergedResult = tryHandleMergedTableNumber(window, isFinal)
        if (mergedResult != null) {
            return mergedResult
        }

        // Try matching a full or partial equation starting with tableNumber.
        val eqMatch = parseEquationAtStart(window)
        if (eqMatch != null) {
            return when (eqMatch) {
                is EquationParse.Complete -> {
                    if (!isFinal && !wouldMatchOrRecover(eqMatch.multiplier, eqMatch.product)) {
                        // Do not penalize unstable partial speech as WRONG before Vosk finalizes the segment.
                        return 0
                    }
                    handleCandidateAnswer(
                        spokenMultiplier = eqMatch.multiplier,
                        spokenProduct = eqMatch.product,
                        rawSpanText = formatEquationSpeech(eqMatch.multiplier, eqMatch.product),
                    )
                    eqMatch.tokensConsumed
                }
                EquationParse.IncompletePrefix -> {
                    if (!isFinal) {
                        0
                    } else {
                        handleDanglingFinalPrefix(window)
                    }
                }
            }
        }

        // Guard against duplicate product emitted during partial-to-final ASR revision of the same utterance.
        if (first.value in utteranceMatchedProducts && first.value != state.steps[state.currentStepIndex].expectedProduct) {
            return 1
        }

        // Ignore isolated tableNumber ("two") once past step 0 so breath pauses before "two ..." don't log false reds.
        if (first.value == tableNumber && state.currentStepIndex > 0) {
            if (!isFinal && window.size == 1) return 0
            val matchesCurrentOrLookahead = matchesStepOrLookaheadProduct(state.currentStepIndex, first.value)
            if (!matchesCurrentOrLookahead) {
                return if (isFinal) 1 else 0
            }
        }

        // Wait if first token equals tableNumber at step 0 and stream isn't final yet,
        // because the child may be starting "2 3 ja 6" rather than saying counting answer "2".
        if (first.value == tableNumber && !isFinal && window.size == 1) {
            return 0
        }

        // Only accept matching/lookahead answers on partials; wait for isFinal before firing RED wrong answers.
        if (!isFinal && !wouldMatchOrRecover(spokenMultiplier = null, spokenProduct = first.value)) {
            return 0
        }

        handleCandidateAnswer(
            spokenMultiplier = null,
            spokenProduct = first.value,
            rawSpanText = first.value.toString(),
        )
        return 1
    }

    private fun wouldMatchOrRecover(spokenMultiplier: Int?, spokenProduct: Int): Boolean {
        val currentIdx = state.currentStepIndex
        val steps = state.steps
        val currentStep = steps[currentIdx]

        // Smart x1 auto-skip match at step 0
        if (currentIdx == 0 && steps.size >= 2 &&
            (spokenMultiplier == 2 || spokenMultiplier == null) &&
            spokenProduct == steps[1].expectedProduct
        ) {
            return true
        }
        // Retroactive immediate correction
        if (!waitOnMistake && spokenMultiplier != null && currentIdx > 0 &&
            spokenMultiplier == steps[currentIdx - 1].multiplier &&
            spokenProduct == steps[currentIdx - 1].expectedProduct &&
            steps[currentIdx - 1].status == StepStatus.WRONG
        ) {
            return true
        }
        // Exact current match
        if ((spokenMultiplier == null || spokenMultiplier == currentStep.multiplier) &&
            spokenProduct == currentStep.expectedProduct
        ) {
            return true
        }
        // Forward resync match in Flow mode ONLY within LOOKAHEAD_WINDOW when an explicit multiplier was spoken ("2 5 ja 10").
        if (!waitOnMistake && spokenMultiplier != null) {
            val maxTargetIdx = minOf(steps.lastIndex, currentIdx + LOOKAHEAD_WINDOW)
            for (i in (currentIdx + 1)..maxTargetIdx) {
                val cand = steps[i]
                if (spokenMultiplier == cand.multiplier && spokenProduct == cand.expectedProduct) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Handles Indian English ASR outputs where `"<table 2..9> <mult/prod>"` merges into a single
     * two-digit number `"twenty two"` (`22`), `"twenty four"` (`24`), `"twenty five ten"` (`25, 10`), etc.
     *
     * Returns tokens consumed (`> 0`), `0` to wait for more streaming tokens, or `null` if not applicable.
     */
    private fun tryHandleMergedTableNumber(window: List<SpokenToken>, isFinal: Boolean): Int? {
        if (tableNumber !in 2..9) return null
        val first = window.firstOrNull() as? SpokenToken.Number ?: return null
        if (first.value !in 21..99 || first.value / 10 != tableNumber) return null

        val unitDigit = first.value % 10
        val currentIdx = state.currentStepIndex
        val currentStep = state.steps[currentIdx]
        val maxValidProduct = tableNumber * maxMultiplier
        val isImpossibleProduct = first.value > maxValidProduct || first.value % tableNumber != 0

        // Case 1: "<merged table+mult> [connectors/1 noise] <product>" e.g., "twenty five ten" -> (2, 5, 10)
        if (unitDigit in 1..maxMultiplier) {
            var prodIdx = 1
            var skippedNoise = 0
            while (prodIdx < window.size) {
                when (window[prodIdx]) {
                    is SpokenToken.Connector -> prodIdx++
                    is SpokenToken.Noise -> {
                        if (skippedNoise < 1 && prodIdx + 1 < window.size) {
                            skippedNoise++
                            prodIdx++
                        } else {
                            break
                        }
                    }
                    is SpokenToken.Number -> break
                }
            }
            val prodToken = window.getOrNull(prodIdx) as? SpokenToken.Number
            val nextExpectedForMult = state.steps.getOrNull(unitDigit - 1)?.expectedProduct
            if (prodToken != null &&
                (prodToken.value == nextExpectedForMult || (isImpossibleProduct && prodToken.value >= tableNumber))
            ) {
                handleCandidateAnswer(
                    spokenMultiplier = unitDigit,
                    spokenProduct = prodToken.value,
                    rawSpanText = formatEquationSpeech(unitDigit, prodToken.value),
                )
                return prodIdx + 1
            }

            // While partial is still growing ("twenty five"), wait if next token could be "ten".
            if (!isFinal &&
                prodToken == null &&
                unitDigit >= currentStep.multiplier &&
                first.value != currentStep.expectedProduct
            ) {
                return 0
            }
        }

        // Case 2: Merged "<table 2..9> <unit product>" e.g. "twenty two" -> 2, "twenty four" -> 4, "twenty six" -> 6, "twenty eight" -> 8
        if (isImpossibleProduct && unitDigit > 0) {
            val matchesCurrentOrLookahead = matchesStepOrLookaheadProduct(currentIdx, unitDigit)
            if (matchesCurrentOrLookahead) {
                handleCandidateAnswer(
                    spokenMultiplier = null,
                    spokenProduct = unitDigit,
                    rawSpanText = unitDigit.toString(),
                )
                return 1
            }
        }
        return null
    }

    private fun matchesStepOrLookaheadProduct(currentIdx: Int, candidateProduct: Int): Boolean {
        if (currentIdx == 0 && state.steps.size >= 2 && candidateProduct == state.steps[1].expectedProduct) {
            return true
        }
        return state.steps[currentIdx].expectedProduct == candidateProduct
    }

    private fun handleDanglingFinalPrefix(window: List<SpokenToken>): Int {
        // If the entire final segment was just "[tableNumber]" while on step 0 (e.g. "2" in counting mode),
        // accept it as 2 x 1 = 2; otherwise skip trailing incomplete connector/noise.
        val first = window.first() as? SpokenToken.Number ?: return window.size
        if (window.size == 1 && first.value == tableNumber && state.currentStepIndex == 0) {
            handleCandidateAnswer(
                spokenMultiplier = null,
                spokenProduct = first.value,
                rawSpanText = first.value.toString(),
            )
        }
        return window.size
    }

    private sealed interface EquationParse {
        data class Complete(val multiplier: Int, val product: Int, val tokensConsumed: Int) : EquationParse
        data object IncompletePrefix : EquationParse
    }

    private fun parseEquationAtStart(window: List<SpokenToken>): EquationParse? {
        val t0 = window.getOrNull(0) as? SpokenToken.Number ?: return null
        if (t0.value != tableNumber) return null

        if (window.size == 1) return EquationParse.IncompletePrefix

        // Skip connector(s) between tableNumber and multiplier (e.g., "2 into 3 = 6")
        var idx = 1
        var sawConnectorBeforeMult = false
        while (idx < window.size && idx <= 2 && window[idx] is SpokenToken.Connector) {
            sawConnectorBeforeMult = true
            idx++
        }
        val multToken = window.getOrNull(idx)
        if (multToken == null) return EquationParse.IncompletePrefix
        if (multToken !is SpokenToken.Number) {
            return null
        }

        // Look past connector(s) or up to 1 unrecognized Noise syllable after multiplier ("2 3 ja 6" / "2 3 yeah 6")
        var prodIdx = idx + 1
        var sawConnectorAfterMult = false
        var skippedNoise = 0
        while (prodIdx < window.size) {
            when (window[prodIdx]) {
                is SpokenToken.Connector -> {
                    sawConnectorAfterMult = true
                    prodIdx++
                }
                is SpokenToken.Noise -> {
                    if (skippedNoise < 1 && prodIdx + 1 < window.size) {
                        skippedNoise++
                        sawConnectorAfterMult = true
                        prodIdx++
                    } else {
                        break
                    }
                }
                is SpokenToken.Number -> break
            }
        }
        val hasConnector = sawConnectorBeforeMult || sawConnectorAfterMult

        // Handle clipped Indian cadence like "2 za 4" -> [table=2, Connector, prod=4]
        // when rapid speech merges "2 2" into a single "2".
        val currentIdx = state.currentStepIndex
        val currentStep = state.steps[currentIdx]
        if (sawConnectorBeforeMult && !sawConnectorAfterMult) {
            val clippedMatch = findClippedProductStep(currentIdx, multToken.value)
            if (clippedMatch != null) {
                return EquationParse.Complete(
                    multiplier = clippedMatch.multiplier,
                    product = multToken.value,
                    tokensConsumed = idx + 1,
                )
            }
        }

        if (multToken.value !in 1..maxMultiplier) {
            return null
        }

        // Disambiguate counting mode at step 0 ("2, 4, 6", "3, 6, 9", "5, 10, 15") from
        // connector-less equations ("2 2 4", "12 3 36").
        val nextStepProduct = state.steps.getOrNull(currentIdx + 1)?.expectedProduct
        if (!hasConnector &&
            currentIdx == 0 &&
            nextStepProduct != null &&
            multToken.value == nextStepProduct
        ) {
            return null
        }

        val prodToken = window.getOrNull(prodIdx)
        if (prodToken == null) {
            return EquationParse.IncompletePrefix
        }
        if (prodToken is SpokenToken.Number) {
            // Do not bridge across Noise if the trailing number looks like the start of the NEXT equation ("to to afford to").
            if (skippedNoise > 0 && prodToken.value == tableNumber && !wouldMatchOrRecover(multToken.value, prodToken.value)) {
                return null
            }
            return EquationParse.Complete(
                multiplier = multToken.value,
                product = prodToken.value,
                tokensConsumed = prodIdx + 1,
            )
        }
        return null
    }

    private fun findClippedProductStep(currentIdx: Int, spokenProduct: Int): TableStep? {
        if (currentIdx == 0 && state.steps.size >= 2 && spokenProduct == state.steps[1].expectedProduct) {
            return state.steps[1]
        }
        return state.steps[currentIdx].takeIf { it.expectedProduct == spokenProduct }
    }

    private fun handleCandidateAnswer(
        spokenMultiplier: Int?,
        spokenProduct: Int,
        rawSpanText: String,
    ) {
        val currentIdx = state.currentStepIndex
        val steps = state.steps.toMutableList()
        val currentStep = steps[currentIdx]

        // 1. Smart x1 auto-skip: at step 0 (N x 1), if child starts at N x 2 = 2N
        if (currentIdx == 0 &&
            steps.size >= 2 &&
            (spokenMultiplier == 2 || (spokenMultiplier == null && spokenProduct == steps[1].expectedProduct))
        ) {
            val step2 = steps[1]
            steps[0] = steps[0].copy(status = StepStatus.SKIPPED_START)
            if (spokenProduct == step2.expectedProduct) {
                utteranceMatchedProducts += step2.expectedProduct
                steps[1] = step2.copy(status = StepStatus.CORRECT)
                state = state.copy(
                    steps = steps,
                    currentStepIndex = 2,
                    feedbackSignal = FeedbackSignal.GREEN,
                )
            } else {
                // Started at x2 with wrong product!
                steps[1] = step2.copy(status = StepStatus.WRONG)
                val mistake = TableMistake(
                    stepIndex = 1,
                    expectedEquation = step2.formattedEquation,
                    heardText = rawSpanText,
                    type = MistakeType.WRONG_ANSWER,
                )
                state = state.copy(
                    steps = steps,
                    currentStepIndex = if (waitOnMistake) 1 else 2,
                    feedbackSignal = FeedbackSignal.RED,
                    redFlashCount = state.redFlashCount + 1,
                    mistakes = state.mistakes + mistake,
                )
            }
            return
        }

        // 2. Retroactive immediate self-correction in Flow mode:
        // If child just got previous step wrong and immediately corrects with explicit multiplier
        // (e.g. "2 3 ja 7" -> "2 3 ja 6" before moving to 2 x 4), recover to GREEN.
        if (!waitOnMistake &&
            spokenMultiplier != null &&
            currentIdx > 0 &&
            spokenMultiplier == steps[currentIdx - 1].multiplier &&
            spokenProduct == steps[currentIdx - 1].expectedProduct &&
            steps[currentIdx - 1].status == StepStatus.WRONG
        ) {
            steps[currentIdx - 1] = steps[currentIdx - 1].copy(status = StepStatus.CORRECT)
            state = state.copy(
                steps = steps,
                feedbackSignal = FeedbackSignal.GREEN,
            )
            return
        }

        // 3. Exact match on current step
        val multiplierMatchesCurrent = spokenMultiplier == null || spokenMultiplier == currentStep.multiplier
        if (multiplierMatchesCurrent && spokenProduct == currentStep.expectedProduct) {
            utteranceMatchedProducts += currentStep.expectedProduct
            steps[currentIdx] = currentStep.copy(status = StepStatus.CORRECT)
            state = state.copy(
                steps = steps,
                currentStepIndex = currentIdx + 1,
                feedbackSignal = FeedbackSignal.GREEN,
            )
            return
        }

        // 4. Forward resync when child skipped step(s) in Flow mode (bounded by LOOKAHEAD_WINDOW = +2):
        //    Only trigger forward skip recovery when an explicit multiplier ("N k ja P") was spoken,
        //    so noisy ASR outputs cannot teleport across the whole table.
        if (!waitOnMistake && spokenMultiplier != null) {
            val maxTargetIdx = minOf(steps.lastIndex, currentIdx + LOOKAHEAD_WINDOW)
            for (targetIdx in (currentIdx + 1)..maxTargetIdx) {
                val candidate = steps[targetIdx]
                if (spokenMultiplier == candidate.multiplier && spokenProduct == candidate.expectedProduct) {
                    val newMistakes = mutableListOf<TableMistake>()
                    for (missedIdx in currentIdx until targetIdx) {
                        val missedStep = steps[missedIdx]
                        steps[missedIdx] = missedStep.copy(status = StepStatus.MISSED)
                        newMistakes += TableMistake(
                            stepIndex = missedIdx,
                            expectedEquation = missedStep.formattedEquation,
                            heardText = "(skipped)",
                            type = MistakeType.MISSED_STEP,
                        )
                    }
                    steps[targetIdx] = candidate.copy(status = StepStatus.CORRECT)
                    utteranceMatchedProducts += candidate.expectedProduct
                    state = state.copy(
                        steps = steps,
                        currentStepIndex = targetIdx + 1,
                        feedbackSignal = FeedbackSignal.GREEN,
                        redFlashCount = state.redFlashCount + newMistakes.size,
                        mistakes = state.mistakes + newMistakes,
                    )
                    return
                }
            }
        }

        // 5. Wrong answer on current step
        steps[currentIdx] = currentStep.copy(status = StepStatus.WRONG)
        val mistake = TableMistake(
            stepIndex = currentIdx,
            expectedEquation = currentStep.formattedEquation,
            heardText = rawSpanText,
            type = MistakeType.WRONG_ANSWER,
        )
        state = state.copy(
            steps = steps,
            currentStepIndex = if (waitOnMistake) currentIdx else currentIdx + 1,
            feedbackSignal = FeedbackSignal.RED,
            redFlashCount = state.redFlashCount + 1,
            mistakes = state.mistakes + mistake,
        )
    }

    private fun formatEquationSpeech(multiplier: Int, product: Int): String =
        "$tableNumber × $multiplier = $product"

    private fun calculateStars(completedCount: Int, redCount: Int): Int {
        if (completedCount < MIN_STEPS_FOR_STARS) return 0
        return when {
            redCount == 0 -> 3
            redCount <= 2 -> 2
            else -> 1
        }
    }

    companion object {
        const val MIN_TABLE = 2
        const val MAX_TABLE = 20
        const val DEFAULT_MAX_MULTIPLIER = 10
        private const val LOOKAHEAD_WINDOW = 2
        private const val MIN_STEPS_FOR_STARS = 9
    }
}
