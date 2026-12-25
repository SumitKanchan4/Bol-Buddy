package com.bolbuddy.core.domain

import kotlin.random.Random

/** What the words of a child mean as the answer to one table sum. */
internal sealed interface TimesTableAnswer {
    data object Right : TimesTableAnswer

    /** No answer yet: the child is thinking aloud or repeating the question. */
    data object NotYet : TimesTableAnswer
    data class Wrong(val heard: String) : TimesTableAnswer
}

/** Table sums in any order. [StudyQuizEngine] asks them one by one, as blanks to fill: `"7 × 8 = ____"`. */
object TimesTableQuestions {

    /** One sum to ask. */
    fun question(tableNumber: Int, multiplier: Int): StudyQuizItem {
        val step = TableStep(multiplier - 1, tableNumber, multiplier, tableNumber * multiplier)
        return StudyQuizItem(
            type = StudyQuestionType.FILL_BLANK,
            promptText = "$tableNumber × $multiplier = ____",
            expectedAnswer = step.expectedProduct.toString(),
            tableStep = step,
        )
    }

    /** The name of a round in the saved history. */
    fun label(tables: IntRange): String =
        if (tables.first == tables.last) "Table ${tables.first} (Random)" else "Tables ${tables.first}–${tables.last} (Random)"

    /**
     * Shuffled sums from [tables]. One table with 10 or more questions includes `×1..×10`; the others leave out `×1`.
     */
    fun shuffled(tables: IntRange, count: Int, random: Random = Random.Default): List<StudyQuizItem> {
        require(tables.first >= TableSessionEngine.MIN_TABLE && tables.last <= TableSessionEngine.MAX_TABLE && !tables.isEmpty())
        require(count > 0)
        val multipliers = if (tables.first == tables.last && count >= 10) 1..10 else 2..10
        val pool = tables.flatMap { table -> multipliers.map { table to it } }
        val sums = mutableListOf<Pair<Int, Int>>()
        while (sums.size < count) {
            val batch = pool.shuffled(random).toMutableList()
            // The same sum must not come twice in a row when the pool starts over.
            if (batch.size > 1 && batch.first() == sums.lastOrNull()) batch.add(batch.removeAt(0))
            sums += batch.take(count - sums.size)
        }
        return sums.map { (table, multiplier) -> question(table, multiplier) }
    }

    /**
     * Accepts the product alone (`"42"`) or the whole line (`"7 six ja 42"`).
     * While [isFinal] is `false` the words may still change, so nothing is called wrong.
     */
    internal fun evaluate(step: TableStep, transcript: String, isFinal: Boolean): TimesTableAnswer {
        val tokens = IndianCadenceNormalizer.normalize(transcript)
        val numbers = tokens.filterIsInstance<SpokenToken.Number>().map { it.value }
        // Hesitation words ("um", "wait", "what") without any digit must not fail a question.
        if (numbers.isEmpty()) return TimesTableAnswer.NotYet

        // 1. Check explicit full-equation pattern first (e.g. "7 6 ja 42" or merged "76 42")
        val equationProduct = extractSpokenEquationProduct(step, tokens)
        if (equationProduct != null) {
            return when {
                equationProduct == step.expectedProduct -> TimesTableAnswer.Right
                isFinal -> TimesTableAnswer.Wrong(equationProduct.toString())
                else -> TimesTableAnswer.NotYet
            }
        }

        // 2. Guard against echoing `tableNumber` on x1 (e.g. "7..." before finishing "7 ones are 8")
        // or repeating just the prompt factors (e.g. "7 sixes are..." / "7 times 6...") before answering.
        if (step.multiplier == 1 && numbers == listOf(step.tableNumber) && !isFinal) return TimesTableAnswer.NotYet
        if (numbers == listOf(step.tableNumber, step.multiplier)) return TimesTableAnswer.NotYet

        // 3. Direct product match anywhere in spoken numbers (e.g. "42" or "answer is 42")
        if (step.expectedProduct in numbers) return TimesTableAnswer.Right
        if (!isFinal) return TimesTableAnswer.NotYet

        // On final mismatch, avoid blaming trailing echoed prompt tokens like "7, 6" if no product was spoken;
        // report the last meaningful number spoken.
        val heard = numbers.lastOrNull { it != step.tableNumber && it != step.multiplier } ?: numbers.last()
        return TimesTableAnswer.Wrong(heard.toString())
    }

    private fun extractSpokenEquationProduct(
        step: TableStep,
        tokens: List<SpokenToken>,
    ): Int? {
        for (i in tokens.indices) {
            val t0 = tokens[i] as? SpokenToken.Number ?: continue

            // Merged single-digit table + multiplier (e.g. "76 42" for 7 x 6 = 42)
            if (step.tableNumber in 2..9 &&
                step.multiplier in 1..9 &&
                t0.value == step.tableNumber * 10 + step.multiplier
            ) {
                val nextNum = findNextNumberAfterConnectors(tokens, i + 1)
                if (nextNum != null) return nextNum
            }

            // Standard "[tableNumber] [connector] [multiplier] [connector] [product]"
            if (t0.value == step.tableNumber) {
                var j = i + 1
                while (j < tokens.size && tokens[j] is SpokenToken.Connector) j++
                val multTok = tokens.getOrNull(j) as? SpokenToken.Number
                if (multTok != null && multTok.value == step.multiplier) {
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
}
