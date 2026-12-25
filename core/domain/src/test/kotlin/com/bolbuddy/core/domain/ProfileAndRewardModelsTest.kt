package com.bolbuddy.core.domain

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileAndRewardModelsTest {

    @Test
    fun classCatalogOrdersClassesAndHandlesFixedSubjectLanguages() {

        assertTrue(ClassCatalog.isFixedLanguageSubject("English"))
        assertTrue(ClassCatalog.isFixedLanguageSubject("  hindi "))
        assertFalse(ClassCatalog.isFixedLanguageSubject("Science"))
        assertEquals("hi", ClassCatalog.defaultLanguageForSubject("Hindi", requestedLanguage = "en"))
        assertEquals("en", ClassCatalog.defaultLanguageForSubject("English", requestedLanguage = "hi"))
        assertEquals("hi", ClassCatalog.defaultLanguageForSubject("Science", requestedLanguage = "hi"))
        assertTrue(ClassCatalog.isMathsSubject("Maths"))
    }

    @Test
    fun parentLockChallengeIsValid() {
        val challenge = ParentLockGenerator.generate(Random(42))
        assertEquals(3, challenge.options.size)
        assertEquals(3, challenge.options.distinct().size)
        assertTrue(challenge.correctAnswer in challenge.options)
    }
}
