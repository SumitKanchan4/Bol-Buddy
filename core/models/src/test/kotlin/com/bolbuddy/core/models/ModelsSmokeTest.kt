package com.bolbuddy.core.models

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ModelsSmokeTest {
    @Test
    fun `packDir isolates models inside models subdirectory`() {
        val root = File("build/tmp/test-models")
        val dir = ModelCachePaths.packDir(root, "asr-en-in-v1")
        assertTrue(dir.path.endsWith("models${File.separator}asr-en-in-v1"))
    }
}
