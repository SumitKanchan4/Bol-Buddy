package com.bolbuddy.core.models

import com.bolbuddy.core.domain.ModelPackInfo
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

class GitHubModelRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var serverSocket: ServerSocket
    private lateinit var filesDir: File
    private var baseUrl: String = ""
    private val routes = ConcurrentHashMap<String, MockHttpResponse>()
    @Volatile
    private var running = true

    private data class MockHttpResponse(
        val statusCode: Int,
        val body: ByteArray,
        val advertisedLength: Int = body.size,
        val honoursRange: Boolean = true,
    )

    /** The byte each request asked to start from, by path: 0 for the whole file. */
    private val askedFrom = ConcurrentHashMap<String, MutableList<Int>>()

    @Before
    fun setUp() {
        filesDir = tempFolder.newFolder("files")
        serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        baseUrl = "http://127.0.0.1:${serverSocket.localPort}"
        thread(isDaemon = true, name = "mock-http-server") {
            while (running) {
                try {
                    val client = serverSocket.accept()
                    thread(isDaemon = true) {
                        client.use { socket ->
                            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                            val requestLine = reader.readLine() ?: return@use
                            var from = 0
                            while (true) {
                                val header = reader.readLine() ?: break
                                if (header.isEmpty()) break
                                if (header.startsWith("Range:", ignoreCase = true)) {
                                    from = header.substringAfter("bytes=").substringBefore("-").trim().toInt()
                                }
                            }
                            val path = requestLine.split(" ").getOrNull(1) ?: "/"
                            askedFrom.getOrPut(path) { mutableListOf() }.add(from)
                            val whole = routes[path] ?: MockHttpResponse(404, ByteArray(0))
                            val response = if (from > 0 && whole.honoursRange && whole.statusCode == 200) {
                                MockHttpResponse(206, whole.body.copyOfRange(minOf(from, whole.body.size), whole.body.size), whole.advertisedLength - from)
                            } else {
                                whole
                            }
                            val out = socket.getOutputStream()
                            val headerText = buildString {
                                append("HTTP/1.1 ${response.statusCode} ${if (response.statusCode in 200..299) "OK" else "Error"}\r\n")
                                append("Content-Length: ${response.advertisedLength}\r\n")
                                append("Connection: close\r\n\r\n")
                            }
                            out.write(headerText.toByteArray(Charsets.US_ASCII))
                            if (response.body.isNotEmpty()) {
                                out.write(response.body)
                            }
                            out.flush()
                        }
                    }
                } catch (_: SocketException) {
                    break
                }
            }
        }
    }

    @After
    fun tearDown() {
        running = false
        runCatching { serverSocket.close() }
    }

    @Test
    fun `downloads, verifies sha256, unwraps single folder, and marks pack ready`() = runTest {
        val zipBytes = buildZipBytes(
            "vosk-model-small-en-in-0.4/conf/model.conf" to "sample-rate=16000".toByteArray(),
            "vosk-model-small-en-in-0.4/am/final.mdl" to ByteArray(512) { 7 },
        )
        val sha = sha256Hex(zipBytes)
        routes["/model.zip"] = MockHttpResponse(200, zipBytes)

        val repo = GitHubModelRepository(filesDir = filesDir, manifestUrl = "$baseUrl/missing.json")
        val pack = samplePack(downloadUrl = "$baseUrl/model.zip", sha256 = sha, sizeBytes = zipBytes.size.toLong())

        val emissions = repo.downloadAndInstall(pack).toList()
        assertTrue(emissions.any { it is ModelPackStatus.Downloading })
        assertTrue(emissions.contains(ModelPackStatus.Verifying))
        assertTrue(emissions.contains(ModelPackStatus.Extracting))
        val ready = emissions.last() as ModelPackStatus.Ready

        assertTrue(File(ready.modelDir, "conf/model.conf").exists())
        assertTrue(File(ready.modelDir, "am/final.mdl").exists())
        assertFalse(ModelCachePaths.stagingDir(filesDir, pack.id).exists())
        assertTrue(repo.getPackStatus(pack) is ModelPackStatus.Ready)
    }

    @Test
    fun `checksum mismatch fails cleanly without leaving partial install`() = runTest {
        val zipBytes = buildZipBytes("model/test.txt" to "hello".toByteArray())
        routes["/bad-hash.zip"] = MockHttpResponse(200, zipBytes)

        val repo = GitHubModelRepository(filesDir = filesDir)
        val pack = samplePack(
            downloadUrl = "$baseUrl/bad-hash.zip",
            sha256 = "0000000000000000000000000000000000000000000000000000000000000000",
            sizeBytes = zipBytes.size.toLong(),
        )

        val emissions = repo.downloadAndInstall(pack).toList()
        val last = emissions.last()
        assertTrue(last is ModelPackStatus.Failed)
        assertTrue((last as ModelPackStatus.Failed).message.contains("Checksum mismatch"))
        assertEquals(ModelPackStatus.NotInstalled, repo.getPackStatus(pack))
        assertFalse(ModelCachePaths.stagingDir(filesDir, pack.id).exists())
    }

    @Test
    fun `corrupted zip payload fails during extraction and cleans staging`() = runTest {
        val corruptedBytes = "not-a-valid-zip-stream".toByteArray()
        val sha = sha256Hex(corruptedBytes)
        routes["/corrupt.zip"] = MockHttpResponse(200, corruptedBytes)

        val repo = GitHubModelRepository(filesDir = filesDir)
        val pack = samplePack(downloadUrl = "$baseUrl/corrupt.zip", sha256 = sha, sizeBytes = corruptedBytes.size.toLong())

        val last = repo.downloadAndInstall(pack).toList().last()
        assertTrue(last is ModelPackStatus.Failed)
        assertEquals(ModelPackStatus.NotInstalled, repo.getPackStatus(pack))
        assertFalse(ModelCachePaths.stagingDir(filesDir, pack.id).exists())
    }

    @Test
    fun `blocks zip slip path traversal entries`() = runTest {
        val maliciousZip = buildZipBytes("../../escaped.txt" to "pwned".toByteArray())
        val sha = sha256Hex(maliciousZip)
        routes["/slip.zip"] = MockHttpResponse(200, maliciousZip)

        val repo = GitHubModelRepository(filesDir = filesDir)
        val pack = samplePack(downloadUrl = "$baseUrl/slip.zip", sha256 = sha, sizeBytes = maliciousZip.size.toLong())

        val last = repo.downloadAndInstall(pack).toList().last()
        assertTrue(last is ModelPackStatus.Failed)
        assertFalse(File(tempFolder.root, "escaped.txt").exists())
    }

    @Test
    fun `truncated download fails but keeps what arrived`() = runTest {
        val fullZip = buildZipBytes("model/test.txt" to Random(3).nextBytes(4096))
        routes["/truncated.zip"] = MockHttpResponse(200, fullZip.copyOf(512), advertisedLength = fullZip.size)
        val repo = GitHubModelRepository(filesDir = filesDir)
        val pack = samplePack("$baseUrl/truncated.zip", sha256Hex(fullZip), fullZip.size.toLong())

        val last = repo.downloadAndInstall(pack).toList().last()

        assertTrue(last is ModelPackStatus.Failed && last.canResume)
        assertEquals(ModelPackStatus.NotInstalled, repo.getPackStatus(pack))
        assertEquals(512L, File(ModelCachePaths.stagingDir(filesDir, pack.id), "archive.zip.part").length())
    }

    @Test
    fun `a broken download continues from where it stopped`() = runTest {
        val fullZip = buildZipBytes("model/test.txt" to Random(5).nextBytes(4096))
        routes["/resume.zip"] = MockHttpResponse(200, fullZip.copyOf(700), advertisedLength = fullZip.size)
        val repo = GitHubModelRepository(filesDir = filesDir)
        val pack = samplePack("$baseUrl/resume.zip", sha256Hex(fullZip), fullZip.size.toLong())
        assertTrue(repo.downloadAndInstall(pack).toList().last() is ModelPackStatus.Failed)

        routes["/resume.zip"] = MockHttpResponse(200, fullZip)
        val statuses = repo.downloadAndInstall(pack).toList()

        assertTrue(statuses.last() is ModelPackStatus.Ready)
        assertEquals(listOf(0, 700), askedFrom["/resume.zip"])
        assertEquals(ModelPackStatus.Downloading(700, fullZip.size.toLong()), statuses.first())
        assertFalse(ModelCachePaths.stagingDir(filesDir, pack.id).exists())
    }

    @Test
    fun `a server that ignores the range sends it all again and it is written from the start`() = runTest {
        val fullZip = buildZipBytes("model/test.txt" to Random(6).nextBytes(4096))
        routes["/norange.zip"] = MockHttpResponse(200, fullZip.copyOf(700), advertisedLength = fullZip.size)
        val repo = GitHubModelRepository(filesDir = filesDir)
        val pack = samplePack("$baseUrl/norange.zip", sha256Hex(fullZip), fullZip.size.toLong())
        repo.downloadAndInstall(pack).toList()

        routes["/norange.zip"] = MockHttpResponse(200, fullZip, honoursRange = false)

        assertTrue(repo.downloadAndInstall(pack).toList().last() is ModelPackStatus.Ready)
    }

    @Test
    fun `what arrived for another version of a pack is not continued`() = runTest {
        val oldZip = buildZipBytes("model/test.txt" to Random(7).nextBytes(4096))
        val newZip = buildZipBytes("model/test.txt" to Random(8).nextBytes(4096))
        routes["/old.zip"] = MockHttpResponse(200, oldZip.copyOf(700), advertisedLength = oldZip.size)
        val repo = GitHubModelRepository(filesDir = filesDir)
        repo.downloadAndInstall(samplePack("$baseUrl/old.zip", sha256Hex(oldZip), oldZip.size.toLong())).toList()

        routes["/new.zip"] = MockHttpResponse(200, newZip)
        val statuses = repo.downloadAndInstall(samplePack("$baseUrl/new.zip", sha256Hex(newZip), newZip.size.toLong())).toList()

        assertTrue(statuses.last() is ModelPackStatus.Ready)
        assertEquals(listOf(0), askedFrom["/new.zip"])
    }

    @Test
    fun `a bad archive is thrown away so the next try starts again`() = runTest {
        val fullZip = buildZipBytes("model/test.txt" to Random(9).nextBytes(4096))
        routes["/bad.zip"] = MockHttpResponse(200, fullZip)
        val repo = GitHubModelRepository(filesDir = filesDir)
        val pack = samplePack("$baseUrl/bad.zip", "0".repeat(64), fullZip.size.toLong())

        val last = repo.downloadAndInstall(pack).toList().last()

        assertTrue(last is ModelPackStatus.Failed && !last.canResume)
        assertFalse(ModelCachePaths.stagingDir(filesDir, pack.id).exists())
    }

    @Test
    fun `loadManifest falls back to bundled manifest when remote is unreachable`() = runTest {
        val repo = GitHubModelRepository(
            filesDir = filesDir,
            manifestUrl = "http://127.0.0.1:1/unreachable.json",
        )
        val manifest = repo.loadManifest(preferRemote = true)
        assertEquals(1, manifest.schemaVersion)
        assertEquals(listOf("asr-parakeet-110m-en-v1", "asr-indicconformer-hi-v1", "tts-kokoro-v1", "kg-topics"), manifest.packs.map { it.id })
    }

    @Test
    fun `loadManifest invalidates stale cached manifest from previous release and preserves fresh remote cache`() = runTest {
        // Simulate an older v2 cache left on disk before app upgrade to models-v4
        File(filesDir, "manifest_cache.json").writeText(
            """{"schemaVersion":1,"packs":[{"id":"asr-whisper-base-en-hi-v1","name":"Old Whisper","language":"en,hi","version":"1.0","downloadUrl":"https://example.com/old.zip","sha256":"abc","sizeBytes":10,"license":"MIT","noticeText":"old"}]}""",
        )

        val repoOffline = GitHubModelRepository(
            filesDir = filesDir,
            manifestUrl = "http://127.0.0.1:1/unreachable.json",
        )
        val upgraded = repoOffline.loadManifest(preferRemote = false)
        assertEquals("asr-parakeet-110m-en-v1", upgraded.packs.first().id)
        assertEquals("asr-indicconformer-hi-v1", upgraded.packs[1].id)
        assertFalse(File(filesDir, "manifest_cache.json").exists())

        // Fresh remote fetch for current release caches cleanly for subsequent offline loads
        val remoteJson = """{"schemaVersion":1,"packs":[{"id":"asr-parakeet-110m-en-v1","name":"Remote Parakeet","language":"en","version":"1.1","downloadUrl":"$baseUrl/model.zip","sha256":"def","sizeBytes":123,"license":"CC-BY-4.0","noticeText":"ok"}]}"""
        routes["/manifest.json"] = MockHttpResponse(200, remoteJson.toByteArray())
        val repoOnline = GitHubModelRepository(
            filesDir = filesDir,
            manifestUrl = "$baseUrl/manifest.json",
        )
        assertEquals("1.1", repoOnline.loadManifest(preferRemote = true).packs.single().version)
        assertEquals("1.1", repoOnline.loadManifest(preferRemote = false).packs.single().version)
    }

    @Test
    fun `http 404 emits Failed status cleanly`() = runTest {
        val repo = GitHubModelRepository(filesDir = filesDir)
        val pack = samplePack(downloadUrl = "$baseUrl/missing.zip", sha256 = "abc", sizeBytes = 100L)

        val last = repo.downloadAndInstall(pack).toList().last()
        assertTrue(last is ModelPackStatus.Failed)
        assertEquals(ModelPackStatus.NotInstalled, repo.getPackStatus(pack))
    }

    private fun buildZipBytes(vararg entries: Pair<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, data) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun samplePack(downloadUrl: String, sha256: String, sizeBytes: Long) = ModelPackInfo(
        id = "asr-en-in-v1",
        name = "Test Model",
        language = "en-IN",
        version = "0.4",
        downloadUrl = downloadUrl,
        sha256 = sha256,
        sizeBytes = sizeBytes,
        license = "Apache-2.0",
        noticeText = "Test Apache 2.0",
    )
}
