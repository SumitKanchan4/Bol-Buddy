package com.bolbuddy.core.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

/**
 * Says the words of the KG pages from ready-made sounds, made once in Mithu's voice and checked (`tools/kg_voice`).
 * Some come with the app, the others with the picture topics in [downloaded]. His voice is clear in a sentence but not on a single word, so a word is never made on the phone.
 * What has no sound is left to [otherVoice].
 */
class RecordedWordsEngine(
    context: Context,
    private val otherVoice: TtsEngine,
    private val downloaded: () -> File? = { null },
) : TtsEngine by otherVoice {
    private val assets = context.applicationContext.assets
    private val playing = AtomicReference<CompletableDeferred<Unit>?>()

    override suspend fun checkAvailability(languageTag: String): TtsVoiceAvailability =
        if (withContext(Dispatchers.IO) { assets.list("$FOLDER/$languageTag") }.isNullOrEmpty()) {
            otherVoice.checkAvailability(languageTag)
        } else {
            TtsVoiceAvailability.READY
        }

    /** One word, or several with a full stop after each: "B. Ball." */
    override suspend fun speak(text: String, languageTag: String) {
        stop()
        val ended = CompletableDeferred<Unit>()
        playing.set(ended)
        try {
            for (word in text.split(BETWEEN_WORDS)) {
                if (ended.isCompleted) return
                play("$languageTag/${fileName(word)}", ended)
            }
        } catch (e: IOException) {
            Log.w(TAG, "no sound for $text", e)
            otherVoice.speak(text, languageTag)
        } finally {
            playing.compareAndSet(ended, null)
        }
    }

    override fun stop() {
        playing.getAndSet(null)?.complete(Unit)
        otherVoice.stop()
    }

    /** Returns at the end of the sound, or as soon as [ended] is complete. */
    private suspend fun play(path: String, ended: CompletableDeferred<Unit>) {
        val player = MediaPlayer()
        val finished = CompletableDeferred<Unit>()
        try {
            withContext(Dispatchers.IO) {
                val file = downloaded()?.resolve(path)?.takeIf(File::isFile)
                if (file != null) player.setDataSource(file.path) else assets.openFd("$FOLDER/$path").use { player.setDataSource(it) }
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                player.prepare()
            }
            player.setOnCompletionListener { finished.complete(Unit) }
            player.setOnErrorListener { _, what, extra -> finished.completeExceptionally(IOException("player error $what $extra")) }
            player.start()
            select {
                finished.onAwait { }
                ended.onAwait { }
            }
        } finally {
            player.release()
        }
    }

    companion object {
        private const val TAG = "RecordedWords"
        const val FOLDER = "kg_words"
        private val BETWEEN_WORDS = Regex("""(?<=\.)\s+""")

        /** Only letters every phone and tool can store: "Ice cream." is `icecream.ogg`, "आम." is `u0906u092e.ogg`. */
        fun fileName(word: String): String = word.lowercase().mapNotNull {
            when {
                it in 'a'..'z' || it in '0'..'9' -> it.toString()
                it in " .!" -> null
                else -> "u%04x".format(it.code)
            }
        }.joinToString("", postfix = ".ogg")
    }
}
