package com.bolbuddy.core.speech

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Sounds Mithu has already made, so that repeated lines such as quiz questions play at once and cost no battery.
 * They are the app's own voice, never a recording, and Android may clear them at any time.
 */
internal class SpeechCache(private val dir: File, private val maxFiles: Int = MAX_FILES) {

    fun has(key: String): Boolean = file(key).isFile

    /** The sound saved under [key], or `null` if there is none. */
    fun read(key: String): FloatArray? = runCatching {
        val file = file(key).takeIf { it.isFile } ?: return null
        file.setLastModified(System.currentTimeMillis()) // sounds used lately are the last to go
        val shorts = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        FloatArray(shorts.remaining()) { shorts.get(it) / Short.MAX_VALUE.toFloat() }
    }.getOrNull()

    fun write(key: String, samples: FloatArray) {
        runCatching {
            dir.mkdirs()
            val bytes = ByteBuffer.allocate(samples.size * Short.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            for (s in samples) bytes.putShort((s.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort())
            // Renamed when complete, so a half-written sound is never played.
            val part = File(dir, file(key).name + ".part")
            part.writeBytes(bytes.array())
            part.renameTo(file(key))
            dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(maxFiles).forEach { it.delete() }
        }
    }

    private fun file(key: String) =
        File(dir, MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) })

    private companion object {
        const val MAX_FILES = 300 // about 30 MB
    }
}
