package com.bolbuddy

import com.bolbuddy.core.domain.ModelManifest
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.models.ModelRepository
import com.bolbuddy.voice.VoicePackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VoicePackManagerTest {

    private val packs = listOf("asr-en" to "en", "asr-hi" to "hi", "tts-mithu" to "mul").map { (id, language) ->
        ModelPackInfo(id, id, language, "1", "url", "sha", 10L, "Apache-2.0", "")
    }

    private inner class FakeRepository : ModelRepository {
        val progress = MutableSharedFlow<ModelPackStatus>()
        val asked = mutableListOf<String>()
        override suspend fun loadManifest(preferRemote: Boolean) = ModelManifest(schemaVersion = 1, packs = packs)
        override fun getPackStatus(pack: ModelPackInfo) = ModelPackStatus.NotInstalled
        override fun downloadAndInstall(pack: ModelPackInfo): Flow<ModelPackStatus> = progress.also { asked += pack.id }
        override suspend fun deletePack(packId: String) = Unit
    }

    private val repository = FakeRepository()
    private fun manager(offered: Boolean) =
        VoicePackManager(repository, offerMithuVoice = offered, scope = CoroutineScope(Dispatchers.Unconfined))

    @Test
    fun `mithu's voice is not offered on a phone that cannot hold it`() {
        val manager = manager(offered = false)
        manager.downloadMithuVoice()
        assertNull(manager.state.value.mithuPack)
        assertTrue(repository.asked.isEmpty())
    }

    @Test
    fun `the speaking pack never takes the place of a listening pack`() {
        val state = manager(offered = true).state.value
        assertEquals(listOf("asr-en", "asr-hi", "tts-mithu"), listOf(state.englishPack?.id, state.hindiPack?.id, state.mithuPack?.id))
    }

    @Test
    fun `a running download survives a refresh and ends ready`() = runTest {
        val manager = manager(offered = true)
        manager.downloadMithuVoice()
        manager.downloadMithuVoice() // a second press does not start it twice
        assertEquals(listOf("tts-mithu"), repository.asked)

        repository.progress.emit(ModelPackStatus.Downloading(5L, 10L))
        manager.refreshPacks()
        assertEquals(ModelPackStatus.Downloading(5L, 10L), manager.state.value.mithuStatus)

        repository.progress.emit(ModelPackStatus.Ready(File("voice")))
        assertEquals(File("voice").absolutePath, manager.state.value.mithuDirPath)
    }

    @Test
    fun `stopping the download makes it offered again`() = runTest {
        val manager = manager(offered = true)
        manager.downloadMithuVoice()
        repository.progress.emit(ModelPackStatus.Downloading(5L, 10L))
        manager.cancelMithuDownload()
        assertEquals(ModelPackStatus.NotInstalled, manager.state.value.mithuStatus)
    }

    @Test
    fun `a phone found too slow stays so after a refresh`() {
        val manager = manager(offered = true)
        manager.reportMithuTooSlow()
        manager.refreshPacks()
        assertTrue(manager.state.value.mithuTooSlow)
    }
}
