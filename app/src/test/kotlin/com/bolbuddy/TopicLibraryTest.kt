package com.bolbuddy

import com.bolbuddy.core.domain.ModelManifest
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.models.GitHubModelRepository
import com.bolbuddy.core.models.ModelCachePaths
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.models.ModelRepository
import com.bolbuddy.topics.TopicLibrary
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class TopicLibraryTest {
    @get:Rule
    val files = TemporaryFolder()

    private val hasLittleKid = MutableStateFlow(true)
    private val isOnline = MutableStateFlow(true)
    private val server = Server()
    private val packDir get() = ModelCachePaths.packDir(files.root, TopicLibrary.PACK_ID)

    private fun TestScope.library() = TopicLibrary(
        files.root, server, ::openStarter, hasLittleKid, isOnline, backgroundScope, StandardTestDispatcher(testScheduler),
    ).also { runCurrent() }

    private fun openStarter(path: String): InputStream = when (path) {
        "topics.tsv" -> list("fruits").byteInputStream()
        "pictures/a.webp" -> "starter".byteInputStream()
        else -> throw IOException(path)
    }

    private fun TopicLibrary.ids() = state.value.topics.map { it.id }

    @Test
    fun `a child in KG gets all topics without asking`() = runTest {
        val library = library()
        assertEquals(listOf("fruits", "birds"), library.ids())
        assertEquals(packDir, library.state.value.folder)
        assertFalse(library.state.value.isDownloading)
        assertArrayEquals("new".toByteArray(), library.readPicture("a"))
        assertNull(library.readPicture("missing"))
    }

    @Test
    fun `without a child in KG nothing is downloaded, until there is one`() = runTest {
        hasLittleKid.value = false
        val library = library()
        assertEquals(0, server.asked)
        assertEquals(listOf("fruits"), library.ids())
        hasLittleKid.value = true
        runCurrent()
        assertEquals(listOf("fruits", "birds"), library.ids())
    }

    @Test
    fun `without internet the topics of the app work, and the rest comes with the connection`() = runTest {
        isOnline.value = false
        val library = library()
        assertEquals(0, server.asked)
        assertEquals(listOf("fruits"), library.ids())
        assertArrayEquals("starter".toByteArray(), library.readPicture("a"))
        isOnline.value = true
        runCurrent()
        assertEquals(2, library.state.value.topics.size)
    }

    @Test
    fun `a failed or broken-off download is tried again and harms nothing`() = runTest {
        server.answer = Answer.FAIL
        val library = library()
        assertEquals(listOf("fruits"), library.ids())
        assertFalse(library.state.value.isDownloading)

        isOnline.value = false
        runCurrent()
        server.answer = Answer.HANG
        isOnline.value = true
        runCurrent()
        assertTrue(library.state.value.isDownloading)
        isOnline.value = false
        runCurrent()
        assertFalse(library.state.value.isDownloading)

        server.answer = Answer.GOOD
        isOnline.value = true
        runCurrent()
        assertEquals(2, library.state.value.topics.size)
    }

    @Test
    fun `opening the app again repeats a failed download, but not a running or finished one`() = runTest {
        server.answer = Answer.FAIL
        val library = library()
        server.answer = Answer.HANG
        library.tryAgain()
        runCurrent()
        assertEquals(2, server.downloads)
        library.tryAgain()
        runCurrent()
        assertEquals("still running", 2, server.downloads)

        isOnline.value = false
        runCurrent()
        server.answer = Answer.GOOD
        isOnline.value = true
        runCurrent()
        assertEquals(2, library.state.value.topics.size)
        library.tryAgain()
        runCurrent()
        assertEquals("finished", 3, server.downloads)
    }

    @Test
    fun `older topics stay until the newer ones are here`() = runTest {
        server.put(list("fruits", "birds"), sha = "old")
        server.answer = Answer.FAIL
        assertEquals(listOf("fruits", "birds"), library().ids())
        server.answer = Answer.GOOD
        server.content = list("fruits", "birds", "days")
        assertEquals(3, library().ids().size)
        // The newest are here, so nothing is downloaded again.
        val before = server.downloads
        library()
        assertEquals(before, server.downloads)
    }

    @Test
    fun `an unreadable download falls back to the topics of the app`() = runTest {
        server.content = "<html>"
        val library = library()
        assertEquals(listOf("fruits"), library.ids())
        assertNull(library.state.value.folder)
    }

    @Test
    fun `a release without topics changes nothing`() = runTest {
        server.packs = emptyList()
        assertEquals(listOf("fruits"), library().ids())
    }

    private enum class Answer { GOOD, FAIL, HANG }

    private inner class Server : ModelRepository {
        var answer = Answer.GOOD
        var content = list("fruits", "birds")
        var packs = listOf(ModelPackInfo(TopicLibrary.PACK_ID, "Topics", "mul", "1", "https://example.com/t.zip", "new", 1, "Apache-2.0", ""))
        var asked = 0
        var downloads = 0
        private val marker get() = File(packDir, GitHubModelRepository.READY_MARKER_FILE)

        fun put(content: String, sha: String) {
            packDir.resolve("pictures").mkdirs()
            packDir.resolve("topics.tsv").writeText(content)
            packDir.resolve("pictures/a.webp").writeText("new")
            marker.writeText(sha)
        }

        override suspend fun loadManifest(preferRemote: Boolean): ModelManifest {
            asked++
            return ModelManifest(schemaVersion = 1, packs = packs)
        }

        override fun getPackStatus(pack: ModelPackInfo) =
            if (marker.isFile && marker.readText() == pack.sha256) ModelPackStatus.Ready(packDir) else ModelPackStatus.NotInstalled

        override fun downloadAndInstall(pack: ModelPackInfo): Flow<ModelPackStatus> = flow {
            downloads++
            emit(ModelPackStatus.Downloading(0, 1))
            when (answer) {
                Answer.GOOD -> {
                    put(content, pack.sha256)
                    emit(ModelPackStatus.Ready(packDir))
                }
                Answer.FAIL -> emit(ModelPackStatus.Failed("no"))
                Answer.HANG -> awaitCancellation()
            }
        }

        override suspend fun deletePack(packId: String) = Unit
    }

    private companion object {
        fun list(vararg ids: String) = ids.joinToString("") { "$it\tName\tनाम\t\n$it\tMango\tआम\ta\n" }
    }
}
