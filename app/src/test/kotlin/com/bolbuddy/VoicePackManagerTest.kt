package com.bolbuddy

import com.bolbuddy.core.domain.ModelManifest
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.models.ModelRepository
import com.bolbuddy.voice.PackTransfers
import com.bolbuddy.voice.VoicePackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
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
        override suspend fun loadManifest(preferRemote: Boolean) = ModelManifest(schemaVersion = 1, packs = packs)
        override fun getPackStatus(pack: ModelPackInfo) = ModelPackStatus.NotInstalled
        override fun downloadAndInstall(pack: ModelPackInfo): Flow<ModelPackStatus> = emptyFlow()
        override suspend fun deletePack(packId: String) = Unit
    }

    /** Stands in for the job or worker Android runs: it only records what was asked. */
    private class FakeTransfers : PackTransfers {
        val started = mutableListOf<String>()
        val cancelled = mutableListOf<String>()
        var willStart = true
        override fun start(pack: ModelPackInfo, overMobileData: Boolean) = willStart.also { started += pack.id }
        override fun cancel(pack: ModelPackInfo) {
            cancelled += pack.id
        }
    }

    private val repository = FakeRepository()
    private val transfers = FakeTransfers()
    private val mithu = packs.last()
    private fun manager(offered: Boolean) =
        VoicePackManager(repository, transfers, offerMithuVoice = offered, scope = CoroutineScope(Dispatchers.Unconfined))

    @Test
    fun `mithu's voice is not offered on a phone that cannot hold it`() {
        val manager = manager(offered = false)
        manager.downloadMithuVoice()
        assertNull(manager.state.value.mithuPack)
        assertTrue(transfers.started.isEmpty())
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
        assertEquals(listOf("tts-mithu"), transfers.started)
        assertEquals(ModelPackStatus.Downloading(0L, 10L), manager.state.value.mithuStatus) // shown before it starts

        manager.report(mithu, ModelPackStatus.Downloading(5L, 10L))
        manager.refreshPacks()
        assertEquals(ModelPackStatus.Downloading(5L, 10L), manager.state.value.mithuStatus)

        manager.report(mithu, ModelPackStatus.Ready(File("voice")))
        assertEquals(File("voice").absolutePath, manager.state.value.mithuDirPath)
    }

    @Test
    fun `stopping the download makes it offered again`() = runTest {
        val manager = manager(offered = true)
        manager.downloadMithuVoice()
        manager.report(mithu, ModelPackStatus.Downloading(5L, 10L))
        manager.cancelMithuDownload()
        assertEquals(listOf("tts-mithu"), transfers.cancelled)
        assertEquals(ModelPackStatus.NotInstalled, manager.state.value.mithuStatus)
    }

    @Test
    fun `a download that broke off can be started again`() {
        val manager = manager(offered = true)
        manager.downloadHindiPack()
        manager.report(packs[1], ModelPackStatus.Failed("no network", canResume = true))
        manager.downloadHindiPack()
        assertEquals(listOf("asr-hi", "asr-hi"), transfers.started)
        assertNull(manager.state.value.hindiError) // trying again clears the old error
    }

    @Test
    fun `a download Android would not start says so`() {
        transfers.willStart = false
        val manager = manager(offered = true)
        manager.downloadHindiPack()
        assertTrue(manager.state.value.hindiStatus is ModelPackStatus.Failed)
    }

    @Test
    fun `the english pack's progress is shown too`() {
        val manager = manager(offered = true)
        manager.report(packs[0], ModelPackStatus.Downloading(3L, 10L))
        assertEquals(ModelPackStatus.Downloading(3L, 10L), manager.state.value.englishStatus)
    }

    @Test
    fun `a phone found too slow stays so after a refresh`() {
        val manager = manager(offered = true)
        manager.reportMithuTooSlow()
        manager.refreshPacks()
        assertTrue(manager.state.value.mithuTooSlow)
    }
}
