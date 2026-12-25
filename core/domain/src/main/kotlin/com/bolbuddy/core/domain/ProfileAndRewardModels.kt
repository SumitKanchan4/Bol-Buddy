package com.bolbuddy.core.domain

import kotlin.random.Random

/** How the pages look, which goes by the age of the child. */
enum class PageLook {
    /** KG: pictures to tap, nothing to read. */
    LITTLE,
    NOTEBOOK,

    /** The board exam years: calm and dense, with the next exam first. */
    SENIOR,
}

/**
 * Supported school classes, their order, and fixed-language subject rules.
 */
object ClassCatalog {
    private const val FIRST_SENIOR_CLASS = 9

    val ALL_CLASSES: List<String> = listOf(
        "KG",
        "Class 1",
        "Class 2",
        "Class 3",
        "Class 4",
        "Class 5",
        "Class 6",
        "Class 7",
        "Class 8",
        "Class 9",
        "Class 10",
        "Class 11",
        "Class 12",
    )

    fun normalizeClassLabel(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return "Class 1"
        ALL_CLASSES.firstOrNull { it.equals(trimmed, ignoreCase = true) }?.let { return it }
        if (trimmed.equals("Kindergarten", ignoreCase = true)) return "KG"
        val digits = trimmed.filter { it.isDigit() }.toIntOrNull()
        if (digits != null && digits in 1..12) return "Class $digits"
        return trimmed
    }

    fun classOrderIndex(label: String): Int {
        val normalized = normalizeClassLabel(label)
        val knownIdx = ALL_CLASSES.indexOf(normalized)
        if (knownIdx >= 0) return knownIdx
        val digits = normalized.filter { it.isDigit() }.toIntOrNull()
        return digits ?: 1
    }

    fun lookOf(classLabel: String): PageLook = when {
        classOrderIndex(classLabel) == 0 -> PageLook.LITTLE
        classOrderIndex(classLabel) >= FIRST_SENIOR_CLASS -> PageLook.SENIOR
        else -> PageLook.NOTEBOOK
    }

    /**
     * Enforces natural language defaults: Hindi -> `"hi"`, English -> `"en"`, general subjects -> `"en"` unless overridden.
     */
    fun defaultLanguageForSubject(subjectName: String, requestedLanguage: String? = null): String {
        val clean = subjectName.trim().lowercase()
        return when {
            clean == "hindi" -> PoemTextNormalizer.LANG_HINDI
            clean == "english" -> PoemTextNormalizer.LANG_ENGLISH
            requestedLanguage.equals(PoemTextNormalizer.LANG_HINDI, ignoreCase = true) -> PoemTextNormalizer.LANG_HINDI
            else -> PoemTextNormalizer.LANG_ENGLISH
        }
    }

    /** Returns `true` when the subject implies a fixed language (English or Hindi) without showing `(EN)/(HI)` UI pickers. */
    fun isFixedLanguageSubject(subjectName: String): Boolean {
        val clean = subjectName.trim().lowercase()
        return clean == "english" || clean == "hindi"
    }

    fun isMathsSubject(subjectName: String): Boolean {
        val clean = subjectName.trim().lowercase()
        return clean == "maths" || clean == "math" || clean == "mathematics"
    }
}

/**
 * A sum only a grown-up can do, asked before settings and, with the parent lock on, before books are changed.
 */
data class ParentLockChallenge(
    val prompt: String,
    val correctAnswer: Int,
    val options: List<Int>,
)

/**
 * Generates deterministic or varied grown-up multiplication checks for Parent Lock.
 */
object ParentLockGenerator {
    fun generate(random: Random = Random.Default): ParentLockChallenge {
        val a = random.nextInt(6, 10)
        val b = random.nextInt(4, 9)
        val answer = a * b
        val distractors = linkedSetOf(answer)
        var offset = 3
        while (distractors.size < 3) {
            val candidate = if (distractors.size % 2 == 1) answer + offset else (answer - offset).coerceAtLeast(12)
            distractors.add(candidate)
            offset += 4
        }
        return ParentLockChallenge(
            prompt = "$a × $b = ?",
            correctAnswer = answer,
            options = distractors.sorted(),
        )
    }
}
