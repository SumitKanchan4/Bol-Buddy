package com.bolbuddy.core.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DataSmokeTest {
    @Test
    fun `kid profile defaults to zero stars and streak`() {
        val profile = KidProfileEntity(name = "Kiaan", isDefault = true)
        assertEquals(0, profile.totalStars)
        assertEquals(0, profile.streakCount)
    }
}
