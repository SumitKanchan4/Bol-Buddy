package com.bolbuddy.core.domain

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class DomainSmokeTest {
    @Test
    fun `manifest round-trips cleanly via kotlinx serialization`() {
        val manifest = ModelManifest(
            schemaVersion = 1,
            packs = listOf(
                ModelPackInfo(
                    id = "asr-en-in-v1",
                    name = "Vosk Small Indian English",
                    language = "en-IN",
                    version = "0.4",
                    downloadUrl = "https://example.com/model.zip",
                    sha256 = "abc123",
                    sizeBytes = 36_000_000L,
                    license = "Apache-2.0",
                    noticeText = "Alpha Cephei Vosk Model (Apache 2.0)",
                ),
            ),
        )

        val encoded = Json.encodeToString(manifest)
        val decoded = Json.decodeFromString<ModelManifest>(encoded)
        assertEquals(manifest, decoded)
    }
}
