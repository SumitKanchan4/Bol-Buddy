package com.bolbuddy.ocr

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import com.bolbuddy.core.domain.PoemTextNormalizer
import java.io.IOException

/**
 * Parsed payload when another app (e.g., WhatsApp) invokes Android `ACTION_SEND` into BolBuddy.
 */
sealed interface IncomingSharePayload {
    data class Text(
        val suggestedTitle: String,
        val bodyText: String,
        val languageTag: String,
    ) : IncomingSharePayload

    data class Images(
        val localImageUris: List<Uri>,
    ) : IncomingSharePayload
}

/**
 * Pure parser and safe stream copier for incoming `ACTION_SEND` / `ACTION_SEND_MULTIPLE` text and image shares.
 */
object ShareIntentParser {

    /**
     * Parses `text/plain` share extras into cleaned poem title, body, and auto-detected language.
     */
    fun parseSharedText(subject: String?, extraText: String?): IncomingSharePayload.Text? {
        val cleaned = PoemOcrTextCleaner.normalizeOcrLines(extraText.orEmpty())
        if (cleaned.isBlank()) return null
        val suggestedTitle = subject?.trim()?.takeIf { it.isNotEmpty() }
            ?: PoemOcrTextCleaner.suggestPoemTitle(cleaned)
        return IncomingSharePayload.Text(
            suggestedTitle = suggestedTitle,
            bodyText = cleaned,
            languageTag = PoemTextNormalizer.detectLanguageTag(cleaned),
        )
    }

    /**
     * Extracts incoming `ACTION_SEND` or `ACTION_SEND_MULTIPLE` payload (`text/plain` or `image` MIME types).
     * Copies shared image content URI streams into private cache immediately so URI grants cannot expire across navigation.
     */
    fun extractIncomingShare(context: Context, intent: Intent?): IncomingSharePayload? {
        val action = intent?.action ?: return null
        val mime = intent.type.orEmpty()
        return when {
            action == Intent.ACTION_SEND && mime.startsWith("text/") -> {
                val body = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                val subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()
                parseSharedText(subject = subject, extraText = body)
            }
            action == Intent.ACTION_SEND && mime.startsWith("image/") -> {
                val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: return null
                copySharedImageToCache(context, streamUri)?.let { cachedUri ->
                    IncomingSharePayload.Images(localImageUris = listOf(cachedUri))
                }
            }
            action == Intent.ACTION_SEND_MULTIPLE && mime.startsWith("image/") -> {
                val streamUris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    .orEmpty()
                val cachedUris = streamUris.mapNotNull { copySharedImageToCache(context, it) }
                if (cachedUris.isEmpty()) null else IncomingSharePayload.Images(localImageUris = cachedUris)
            }
            else -> null
        }
    }

    private fun copySharedImageToCache(context: Context, sourceUri: Uri): Uri? =
        runCatching {
            val outFile = BitmapLoader.createCaptureOutputFile(context)
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: throw IOException("Cannot open shared image stream")
            Uri.fromFile(outFile)
        }.getOrNull()
}
