package com.bolbuddy.ocr

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Parsed payload when another app (e.g., WhatsApp) invokes Android `ACTION_SEND` into BolBuddy.
 */
sealed interface IncomingSharePayload {
    data class Text(val text: String) : IncomingSharePayload

    data class Images(
        val localImageUris: List<Uri>,
    ) : IncomingSharePayload

    data class Pdf(val uri: Uri) : IncomingSharePayload
}

/**
 * Pure parser and safe stream copier for incoming `ACTION_SEND` / `ACTION_SEND_MULTIPLE` text, image and PDF shares.
 */
object ShareIntentParser {
    const val PDF_MIME_TYPE = "application/pdf"

    /**
     * Extracts incoming `ACTION_SEND` or `ACTION_SEND_MULTIPLE` payload (`text/plain`, `image` or PDF MIME types).
     * Copies shared image content URI streams into private cache immediately so URI grants cannot expire across navigation.
     */
    suspend fun extractIncomingShare(context: Context, intent: Intent?): IncomingSharePayload? = withContext(Dispatchers.IO) { read(context, intent) }

    private fun read(context: Context, intent: Intent?): IncomingSharePayload? {
        val action = intent?.action ?: return null
        val mime = intent.type.orEmpty()
        return when {
            action == Intent.ACTION_SEND && mime.startsWith("text/") -> {
                intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }?.let(IncomingSharePayload::Text)
            }
            action == Intent.ACTION_SEND && mime.startsWith("image/") -> {
                val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: return null
                IncomingSharePayload.Images(listOf(copySharedImageToCache(context, streamUri)))
            }
            // Copied by [PdfReader] on the page that shows it, because a whole book takes a moment.
            action == Intent.ACTION_SEND && mime == PDF_MIME_TYPE -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(IncomingSharePayload::Pdf)
            }
            action == Intent.ACTION_SEND_MULTIPLE && mime.startsWith("image/") -> {
                val streamUris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    .orEmpty()
                if (streamUris.isEmpty()) null else IncomingSharePayload.Images(streamUris.map { copySharedImageToCache(context, it) })
            }
            else -> null
        }
    }

    /** A photo that cannot be copied keeps its own address, so that the photo page says that it does not open. */
    private fun copySharedImageToCache(context: Context, sourceUri: Uri): Uri =
        runCatching { Uri.fromFile(BitmapLoader.copyToCache(context, sourceUri, ".jpg")) }.getOrDefault(sourceUri)
}
