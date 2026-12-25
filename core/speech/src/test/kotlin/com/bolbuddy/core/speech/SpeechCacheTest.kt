package com.bolbuddy.core.speech

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SpeechCacheTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun givesBackWhatWasSavedAndNothingElse() {
        val cache = SpeechCache(folder.root)
        cache.write("a", floatArrayOf(0f, 0.5f, -1f, 2f))
        assertArrayEquals(floatArrayOf(0f, 0.5f, -1f, 1f), cache.read("a"), 0.001f) // too loud is cut, not wrapped
        assertNull(cache.read("b"))
    }

    @Test
    fun keepsOnlyTheSoundsUsedLately() {
        val cache = SpeechCache(folder.root, maxFiles = 2)
        for ((i, key) in listOf("a", "b", "c").withIndex()) {
            cache.write(key, floatArrayOf(0f))
            folder.root.listFiles().orEmpty().filter { it.lastModified() > OLD }.forEach { it.setLastModified(OLD - 3_000 + i * 1_000L) }
        }
        assertEquals(2, folder.root.listFiles().orEmpty().size)
        assertNull(cache.read("a"))
    }

    @Test
    fun aFolderThatCannotBeWrittenIsNoProblem() {
        val cache = SpeechCache(File(folder.newFile(), "voice"))
        cache.write("a", floatArrayOf(0f))
        assertNull(cache.read("a"))
    }

    private companion object {
        const val OLD = 1_000_000_000_000L
    }
}
