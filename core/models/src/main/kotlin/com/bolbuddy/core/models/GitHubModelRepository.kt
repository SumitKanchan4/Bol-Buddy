package com.bolbuddy.core.models

import com.bolbuddy.core.domain.ModelManifest
import com.bolbuddy.core.domain.ModelPackInfo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Lifecycle state of an offline model pack on disk.
 */
sealed interface ModelPackStatus {
    data object NotInstalled : ModelPackStatus
    data class Downloading(val bytesDownloaded: Long, val totalBytes: Long) : ModelPackStatus {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

        /** Whole megabytes, as phones show sizes: a slow download still moves where a percentage would stand still. */
        val megabytesDownloaded: Int get() = (bytesDownloaded / BYTES_PER_MB).toInt()
        val megabytesTotal: Int get() = (totalBytes / BYTES_PER_MB).toInt()

        private companion object {
            const val BYTES_PER_MB = 1_000_000L
        }
    }

    data object Verifying : ModelPackStatus
    data object Extracting : ModelPackStatus
    data class Ready(val modelDir: File) : ModelPackStatus
    /** [canResume]: it stopped while downloading, and what had arrived is kept, so trying again continues from there. */
    data class Failed(val message: String, val cause: Throwable? = null, val canResume: Boolean = false) : ModelPackStatus
}

/**
 * Contract for discovering, checking, and downloading offline AI model packs.
 */
interface ModelRepository {
    suspend fun loadManifest(preferRemote: Boolean = true): ModelManifest
    fun getPackStatus(pack: ModelPackInfo): ModelPackStatus
    fun downloadAndInstall(pack: ModelPackInfo): Flow<ModelPackStatus>
    suspend fun deletePack(packId: String)
}

/**
 * [ModelRepository] backed by GitHub Releases (`SumitKanchan4/Bol-Buddy`) with SHA-256 verification,
 * Zip Slip protection, and atomic directory swaps.
 */
class GitHubModelRepository(
    private val filesDir: File,
    private val manifestUrl: String = DEFAULT_MANIFEST_URL,
    private val fallbackManifestJson: String = DEFAULT_FALLBACK_MANIFEST_JSON,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ModelRepository {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun loadManifest(preferRemote: Boolean): ModelManifest = withContext(ioDispatcher) {
        val cachedFile = File(filesDir, CACHED_MANIFEST_FILE)
        val cacheMetaFile = File(filesDir, CACHED_MANIFEST_META_FILE)
        val fallbackManifest = json.decodeFromString<ModelManifest>(fallbackManifestJson)
        val expectedMeta = "$manifestUrl|${fallbackManifest.packs.joinToString(",") { it.id }}"

        if (preferRemote) {
            runCatching {
                val remoteText = fetchText(manifestUrl)
                val parsed = json.decodeFromString<ModelManifest>(remoteText)
                cachedFile.parentFile?.mkdirs()
                cachedFile.writeText(remoteText)
                cacheMetaFile.writeText(expectedMeta)
                return@withContext parsed
            }
        }
        val cachedMeta = runCatching { if (cacheMetaFile.exists()) cacheMetaFile.readText() else null }.getOrNull()
        if (cachedFile.exists() && cachedMeta == expectedMeta) {
            runCatching {
                return@withContext json.decodeFromString<ModelManifest>(cachedFile.readText())
            }
        } else if (cachedFile.exists() || cacheMetaFile.exists()) {
            // Invalidate cached manifests from prior releases or mismatched manifest URLs on app upgrades.
            cachedFile.delete()
            cacheMetaFile.delete()
        }
        fallbackManifest
    }

    override fun getPackStatus(pack: ModelPackInfo): ModelPackStatus {
        val packDir = ModelCachePaths.packDir(filesDir, pack.id)
        val readyMarker = File(packDir, READY_MARKER_FILE)
        if (!packDir.isDirectory || !readyMarker.isFile) {
            return ModelPackStatus.NotInstalled
        }
        val recordedSha = readyMarker.readText().trim()
        val hasContent = packDir.listFiles()?.any { it.name != READY_MARKER_FILE } == true
        return if (recordedSha.equals(pack.sha256, ignoreCase = true) && hasContent) {
            ModelPackStatus.Ready(packDir)
        } else {
            ModelPackStatus.NotInstalled
        }
    }

    override fun downloadAndInstall(pack: ModelPackInfo): Flow<ModelPackStatus> = flow {
        val existing = getPackStatus(pack)
        if (existing is ModelPackStatus.Ready) {
            emit(existing)
            return@flow
        }

        val stagingDir = ModelCachePaths.stagingDir(filesDir, pack.id)
        val packDir = ModelCachePaths.packDir(filesDir, pack.id)
        val backupDir = File(filesDir, "models_backup/${pack.id}")
        // What arrived last time is kept so that a broken download continues; only if it was for this same archive.
        val stagedFor = File(stagingDir, STAGED_FOR_FILE)
        if (!stagedFor.isFile || !stagedFor.readText().equals(pack.sha256, ignoreCase = true)) stagingDir.deleteRecursively()
        File(stagingDir, EXTRACT_DIR).deleteRecursively()
        stagingDir.mkdirs()
        stagedFor.writeText(pack.sha256)

        var isDownloaded = false
        try {
            val archiveFile = File(stagingDir, "archive.zip.part")
            val totalExpected = try {
                downloadFile(pack.downloadUrl, archiveFile, pack.sizeBytes) { downloaded, total ->
                    emit(ModelPackStatus.Downloading(downloaded, total))
                }
            } catch (e: IOException) {
                throw ResumableException(e)
            }
            isDownloaded = true
            if (totalExpected > 0L && archiveFile.length() == 0L) {
                throw IOException("Downloaded archive was empty")
            }

            emit(ModelPackStatus.Verifying)
            val actualSha = computeSha256(archiveFile)
            if (!actualSha.equals(pack.sha256, ignoreCase = true)) {
                throw IOException("Checksum mismatch: expected ${pack.sha256}, got $actualSha")
            }

            emit(ModelPackStatus.Extracting)
            val rawExtractDir = File(stagingDir, EXTRACT_DIR)
            unzipSafely(archiveFile, rawExtractDir)
            val resolvedRoot = unwrapSingleTopDirectory(rawExtractDir)
            File(resolvedRoot, READY_MARKER_FILE).writeText(pack.sha256.lowercase())

            // Atomic swap with rollback protection if rename fails
            backupDir.deleteRecursively()
            packDir.parentFile?.mkdirs()
            if (packDir.exists()) {
                backupDir.parentFile?.mkdirs()
                if (!packDir.renameTo(backupDir)) {
                    packDir.deleteRecursively()
                }
            }
            if (!resolvedRoot.renameTo(packDir)) {
                resolvedRoot.copyRecursively(packDir, overwrite = true)
            }
            backupDir.deleteRecursively()
            emit(ModelPackStatus.Ready(packDir))
        } catch (t: Throwable) {
            if (!packDir.exists() && backupDir.exists()) {
                backupDir.renameTo(packDir)
            }
            throw t
        } finally {
            // A finished archive is used up or was bad; an unfinished one stays for the next try.
            if (isDownloaded) stagingDir.deleteRecursively()
        }
    }.catch { error ->
        val cause = (error as? ResumableException)?.cause ?: error
        emit(ModelPackStatus.Failed(cause.message ?: "Model installation failed", cause, canResume = error is ResumableException))
    }.flowOn(ioDispatcher)

    /** A download that broke off; what arrived is kept. */
    private class ResumableException(cause: IOException) : IOException(cause.message, cause)

    override suspend fun deletePack(packId: String) = withContext(ioDispatcher) {
        ModelCachePaths.packDir(filesDir, packId).deleteRecursively()
        ModelCachePaths.stagingDir(filesDir, packId).deleteRecursively()
        Unit
    }

    private fun fetchText(urlString: String): String {
        val connection = openConnection(urlString)
        return try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("HTTP $code fetching $urlString")
            }
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun downloadFile(
        urlString: String,
        target: File,
        fallbackTotalBytes: Long,
        onProgress: suspend (Long, Long) -> Unit,
    ): Long {
        val arrived = target.length()
        if (fallbackTotalBytes in 1..arrived) return arrived // all of it came last time; the checksum decides
        val connection = openConnection(urlString)
        if (arrived > 0L) connection.setRequestProperty("Range", "bytes=$arrived-")
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("HTTP $code downloading ${target.name}")
            }
            // A server that ignores the range sends the whole file again, so it is written from the start.
            val isResumed = arrived > 0L && code == HttpURLConnection.HTTP_PARTIAL
            val from = if (isResumed) arrived else 0L
            val contentLength = connection.contentLengthLong.takeIf { it > 0L }?.plus(from) ?: fallbackTotalBytes
            onProgress(from, contentLength)

            val buffer = ByteArray(16 * 1024)
            var totalRead = from
            var lastEmitted = from
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(target, isResumed).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        totalRead += read
                        if (totalRead - lastEmitted >= PROGRESS_EMIT_STEP_BYTES || totalRead == contentLength) {
                            onProgress(totalRead, contentLength)
                            lastEmitted = totalRead
                        }
                    }
                }
            }
            // Some connections end a cut-off body quietly; the rest is fetched next time.
            if (connection.contentLengthLong > 0L && totalRead < contentLength) {
                throw IOException("Download broke off at $totalRead of $contentLength bytes")
            }
            return contentLength
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(urlString: String): HttpURLConnection {
        val conn = URL(urlString).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.requestMethod = "GET"
        return conn
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun unzipSafely(zipFile: File, targetDir: File) {
        targetDir.mkdirs()
        val canonicalRoot = targetDir.canonicalPath + File.separator
        var extractedFiles = 0

        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val destFile = File(targetDir, entry.name)
                val destCanonical = destFile.canonicalPath
                if (!destCanonical.startsWith(canonicalRoot) && destCanonical != targetDir.canonicalPath) {
                    throw SecurityException("Blocked unsafe zip entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    destFile.mkdirs()
                } else {
                    destFile.parentFile?.mkdirs()
                    FileOutputStream(destFile).use { fos ->
                        zis.copyTo(fos)
                    }
                    extractedFiles++
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (extractedFiles == 0) {
            throw IOException("Archive contained no extractable files")
        }
    }

    /**
     * Unwraps archives containing a single outer directory (such as `vosk-model-small-en-in-0.4/`)
     * so `packDir` directly holds the model's `am/`, `conf/`, and `graph/` folders.
     */
    private fun unwrapSingleTopDirectory(extractDir: File): File {
        val children = extractDir.listFiles().orEmpty()
        return if (children.size == 1 && children[0].isDirectory) {
            children[0]
        } else {
            extractDir
        }
    }

    companion object {
        const val READY_MARKER_FILE = ".bolbuddy-ready"
        private const val CACHED_MANIFEST_FILE = "manifest_cache.json"
        private const val CACHED_MANIFEST_META_FILE = "manifest_cache_meta.txt"
        private const val PROGRESS_EMIT_STEP_BYTES = 64 * 1024L
        private const val STAGED_FOR_FILE = "staged-for.sha256"
        private const val EXTRACT_DIR = "extracted"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 20_000

        const val DEFAULT_MANIFEST_URL =
            "https://github.com/SumitKanchan4/Bol-Buddy/releases/download/models-v6/manifest.json"

        const val DEFAULT_FALLBACK_MANIFEST_JSON = """
            {
              "schemaVersion": 1,
              "packs": [
                {
                  "id": "asr-parakeet-110m-en-v1",
                  "name": "Parakeet TDT-CTC 110M + Silero VAD (INT8)",
                  "language": "en",
                  "version": "1.0",
                  "downloadUrl": "https://github.com/SumitKanchan4/Bol-Buddy/releases/download/models-v3/bolbuddy-asr-parakeet-110m-int8-v1.zip",
                  "sha256": "352c214758d2034e5e7357b2ed3267bddc8f14630043987361074531e315b2da",
                  "sizeBytes": 101529675,
                  "license": "CC-BY-4.0 / Apache-2.0 / MIT",
                  "noticeText": "NVIDIA & Suno Parakeet TDT-CTC 110M (CC-BY-4.0) + Silero VAD (MIT) powered by Sherpa-ONNX (Apache License 2.0)."
                },
                {
                  "id": "asr-indicconformer-hi-v1",
                  "name": "AI4Bharat IndicConformer Hindi + Silero VAD (INT8)",
                  "language": "hi",
                  "version": "1.0",
                  "downloadUrl": "https://github.com/SumitKanchan4/Bol-Buddy/releases/download/models-v4/bolbuddy-asr-indicconformer-hi-int8-v1.zip",
                  "sha256": "32b780dcdf0a3927c0f198a596cc238b1b9999f24ceb7befe3224d469ef962ac",
                  "sizeBytes": 181430754,
                  "license": "MIT / Apache-2.0",
                  "noticeText": "AI4Bharat IndicConformer Hindi (MIT) + ONNX export (Apache 2.0) + Silero VAD (MIT) powered by Sherpa-ONNX (Apache License 2.0)."
                },
                {
                  "id": "tts-kokoro-v1",
                  "name": "Kokoro-82M voice for Mithu",
                  "language": "mul",
                  "version": "1.0",
                  "downloadUrl": "https://github.com/SumitKanchan4/Bol-Buddy/releases/download/models-v5/bolbuddy-tts-kokoro-v1.zip",
                  "sha256": "b4fa892007088bed51e2aee03100be3f1aa7282e3f549d4ff7a284a026b86f33",
                  "sizeBytes": 328597899,
                  "license": "Apache-2.0",
                  "noticeText": "Kokoro-82M by hexgrad (Apache License 2.0), ONNX export by k2-fsa, powered by Sherpa-ONNX (Apache License 2.0)."
                },
                {
                  "id": "kg-topics",
                  "name": "Picture topics for KG",
                  "language": "mul",
                  "version": "1.0",
                  "downloadUrl": "https://github.com/SumitKanchan4/Bol-Buddy/releases/download/models-v6/bolbuddy-kg-topics.zip",
                  "sha256": "2ee222b98a7586dec05942d71b751d903449b4a86cc45f22b1b3837ff0e9c097",
                  "sizeBytes": 4392750,
                  "license": "Apache-2.0",
                  "noticeText": "Pictures from Noto Emoji 2.042 by Google (Apache License 2.0), saved as WebP. Words spoken with Kokoro-82M by hexgrad (Apache License 2.0)."
                }
              ]
            }
        """
    }
}
