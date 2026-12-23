package com.bolbuddy.core.domain

import kotlin.random.Random

/**
 * Privacy-safe kid profile avatar presets complying with Play Store Families guidelines (no gender/sex fields).
 */
enum class KidAvatarStyle(
    val key: String,
    val emoji: String,
    val label: String,
) {
    ASTRONAUT(key = "ASTRONAUT", emoji = "\uD83D\uDE80", label = "Astronaut"),
    OWL(key = "OWL", emoji = "\uD83E\uDD89", label = "Wise Owl"),
    DINO(key = "DINO", emoji = "\uD83E\uDD95", label = "Dino"),
    UNICORN(key = "UNICORN", emoji = "\uD83E\uDD84", label = "Unicorn"),
    BOT(key = "BOT", emoji = "\uD83E\uDD16", label = "Bot"),
    ;

    companion object {
        fun fromKey(key: String?): KidAvatarStyle =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: ASTRONAUT
    }
}

/**
 * Supported school classes, promotion ordering, and fixed-language subject rules.
 */
object ClassCatalog {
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

    fun highestClassOf(first: String, second: String): String =
        if (classOrderIndex(first) >= classOrderIndex(second)) {
            normalizeClassLabel(first)
        } else {
            normalizeClassLabel(second)
        }

    fun nextPromotionClass(highestClass: String): String? {
        val currentIdx = classOrderIndex(highestClass)
        val nextIdx = currentIdx + 1
        return ALL_CLASSES.getOrNull(nextIdx)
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
 * Collectible reward badge unlocked by accumulating stars.
 */
data class StickerMilestone(
    val id: String,
    val emoji: String,
    val title: String,
    val requiredStars: Int,
)

/**
 * Summary of unlocked trophies/stickers and remaining progress toward the next star milestone.
 */
data class StickerProgress(
    val unlockedBadges: List<String>,
    val nextTitle: String,
    val currentStars: Int,
    val nextTargetStars: Int,
    val isAllUnlocked: Boolean,
) {
    val progressFraction: Float
        get() = if (nextTargetStars <= 0) 1f else (currentStars.toFloat() / nextTargetStars.toFloat()).coerceIn(0f, 1f)
}

/**
 * Pure calculator computing offline collectible sticker unlocks from stars & clean streak.
 */
object StickerProgressCalculator {
    val MILESTONES: List<StickerMilestone> = listOf(
        StickerMilestone(id = "welcome", emoji = "\u2B50", title = "Welcome Star", requiredStars = 0),
        StickerMilestone(id = "clean_start", emoji = "\uD83C\uDF1F", title = "Clean Start", requiredStars = 5),
        StickerMilestone(id = "fast_learner", emoji = "\u26A1", title = "Fast Learner", requiredStars = 15),
        StickerMilestone(id = "super_star_cup", emoji = "\uD83C\uDFC6", title = "Super Star Cup", requiredStars = 30),
        StickerMilestone(id = "wise_owl", emoji = "\uD83E\uDD89", title = "Wise Owl Badge", requiredStars = 60),
        StickerMilestone(id = "space_champ", emoji = "\uD83D\uDE80", title = "Space Champion", requiredStars = 100),
    )

    fun compute(totalStars: Int, streakCount: Int): StickerProgress {
        val safeStars = totalStars.coerceAtLeast(0)
        val badges = MILESTONES
            .filter { safeStars >= it.requiredStars }
            .map { "${it.emoji} ${it.title}" }
            .toMutableList()
        if (streakCount >= 3) {
            badges += "\uD83D\uDD25 $streakCount Clean Streak"
        }
        val next = MILESTONES.firstOrNull { safeStars < it.requiredStars }
        return if (next != null) {
            StickerProgress(
                unlockedBadges = badges,
                nextTitle = "${next.emoji} ${next.title}",
                currentStars = safeStars,
                nextTargetStars = next.requiredStars,
                isAllUnlocked = false,
            )
        } else {
            val top = MILESTONES.last()
            StickerProgress(
                unlockedBadges = badges,
                nextTitle = "${top.emoji} ${top.title}",
                currentStars = safeStars,
                nextTargetStars = top.requiredStars.coerceAtLeast(safeStars),
                isAllUnlocked = true,
            )
        }
    }
}

/**
 * Grouped multiplication table band avoiding a crowded 19-button grid.
 */
data class TableBand(
    val id: String,
    val label: String,
    val hint: String,
    val tables: List<Int>,
)

/**
 * Compact dodging quiz range option.
 */
data class DodgeRangePreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val minTable: Int,
    val maxTable: Int,
    val isSingleSelected: Boolean = false,
)

/**
 * Pure table band and dodging preset catalog shared between `Home -> Tables Quest` and `Subjects -> Maths`.
 */
object TableBandCatalog {
    val BANDS: List<TableBand> = listOf(
        TableBand(id = "2-5", label = "2–5", hint = "Starter", tables = (2..5).toList()),
        TableBand(id = "6-10", label = "6–10", hint = "Core", tables = (6..10).toList()),
        TableBand(id = "11-15", label = "11–15", hint = "Level Up", tables = (11..15).toList()),
        TableBand(id = "16-20", label = "16–20", hint = "Master", tables = (16..20).toList()),
    )

    val DODGE_PRESETS: List<DodgeRangePreset> = listOf(
        DodgeRangePreset(id = "2-5", label = "Starter (2–5)", subtitle = "Gentle warmup", minTable = 2, maxTable = 5),
        DodgeRangePreset(id = "2-10", label = "Core (2–10)", subtitle = "Everyday mix", minTable = 2, maxTable = 10),
        DodgeRangePreset(id = "2-20", label = "Master (2–20)", subtitle = "Full challenge", minTable = 2, maxTable = 20),
        DodgeRangePreset(id = "single", label = "Selected Only", subtitle = "Focus one table", minTable = 2, maxTable = 20, isSingleSelected = true),
    )

    fun bandForTable(tableNumber: Int): TableBand =
        BANDS.firstOrNull { tableNumber in it.tables } ?: BANDS.first()
}

/**
 * Lightweight grown-up math check gating Settings/Edit actions when Parent Lock is active.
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
