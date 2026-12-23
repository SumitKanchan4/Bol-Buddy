package com.bolbuddy.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ProfileAndRewardModelsTest {

    @Test
    fun avatarLookupFallsBackToAstronautOnUnknownKey() {
        assertEquals(KidAvatarStyle.OWL, KidAvatarStyle.fromKey("owl"))
        assertEquals(KidAvatarStyle.DINO, KidAvatarStyle.fromKey("DINO"))
        assertEquals(KidAvatarStyle.ASTRONAUT, KidAvatarStyle.fromKey(null))
        assertEquals(KidAvatarStyle.ASTRONAUT, KidAvatarStyle.fromKey("unknown"))
    }

    @Test
    fun classCatalogOrdersPromotesAndHandlesFixedSubjectLanguages() {
        assertEquals("Class 3", ClassCatalog.highestClassOf("Class 2", "Class 3"))
        assertEquals("Class 4", ClassCatalog.highestClassOf("Class 4", "KG"))
        assertEquals("Class 4", ClassCatalog.nextPromotionClass("Class 3"))
        assertEquals("Class 9", ClassCatalog.nextPromotionClass("Class 8"))
        assertNull(ClassCatalog.nextPromotionClass("Class 12"))

        assertTrue(ClassCatalog.isFixedLanguageSubject("English"))
        assertTrue(ClassCatalog.isFixedLanguageSubject("  hindi "))
        assertFalse(ClassCatalog.isFixedLanguageSubject("Science"))
        assertEquals("hi", ClassCatalog.defaultLanguageForSubject("Hindi", requestedLanguage = "en"))
        assertEquals("en", ClassCatalog.defaultLanguageForSubject("English", requestedLanguage = "hi"))
        assertEquals("hi", ClassCatalog.defaultLanguageForSubject("Science", requestedLanguage = "hi"))
        assertTrue(ClassCatalog.isMathsSubject("Maths"))
    }

    @Test
    fun stickerCalculatorUnlocksMilestonesAndStreakBadges() {
        val progress = StickerProgressCalculator.compute(totalStars = 28, streakCount = 4)
        assertTrue(progress.unlockedBadges.any { it.contains("Welcome Star") })
        assertTrue(progress.unlockedBadges.any { it.contains("Fast Learner") })
        assertTrue(progress.unlockedBadges.any { it.contains("4 Clean Streak") })
        assertEquals(30, progress.nextTargetStars)
        assertTrue(progress.nextTitle.contains("Super Star Cup"))
        assertFalse(progress.isAllUnlocked)

        val maxed = StickerProgressCalculator.compute(totalStars = 120, streakCount = 0)
        assertTrue(maxed.isAllUnlocked)
        assertEquals(1f, maxed.progressFraction, 0.001f)
    }

    @Test
    fun tableBandLookupAndParentLockChallengeAreValid() {
        assertEquals("2-5", TableBandCatalog.bandForTable(2).id)
        assertEquals("6-10", TableBandCatalog.bandForTable(7).id)
        assertEquals("11-15", TableBandCatalog.bandForTable(13).id)
        assertEquals("16-20", TableBandCatalog.bandForTable(20).id)

        val challenge = ParentLockGenerator.generate(Random(42))
        assertEquals(3, challenge.options.size)
        assertEquals(3, challenge.options.distinct().size)
        assertTrue(challenge.correctAnswer in challenge.options)
    }
}
