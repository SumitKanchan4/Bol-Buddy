package com.bolbuddy.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.net.toFile
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

/** Opens the pages of a PDF as pictures, so that they are read like photos. */
interface PdfReader {
    /** The address of each page, for [PhotoReader.open]. Fails when the file is damaged or locked with a password. */
    suspend fun pages(pdf: String): List<String>

    /** A small picture to choose the page by. */
    suspend fun preview(page: String): Bitmap
}

class AndroidPdfReader(context: Context) : PdfReader {
    private val appContext = context.applicationContext

    override suspend fun pages(pdf: String): List<String> = withContext(Dispatchers.IO) {
        // The copy can be read in any order, which a file from the internet often cannot, and outlives the permission to read it.
        val copy = BitmapLoader.copyToCache(appContext, Uri.parse(pdf), PDF_SUFFIX)
        try {
            val address = Uri.fromFile(copy)
            open(copy) { renderer -> List(renderer.pageCount) { address.buildUpon().fragment("$it").build().toString() } }
        } catch (broken: Exception) {
            copy.delete()
            throw broken
        }
    }

    override suspend fun preview(page: String): Bitmap = render(Uri.parse(page), PREVIEW_SIZE)

    companion object {
        private const val PDF_SUFFIX = ".pdf"
        private const val PREVIEW_SIZE = 480

        /** About 200 dots per inch on A4, enough for small print. */
        private const val READING_SIZE = 2400

        /** Android draws one page at a time anyway. In a queue, pages that were scrolled past are never drawn. */
        @OptIn(ExperimentalCoroutinesApi::class)
        private val oneAtATime = Dispatchers.IO.limitedParallelism(1)

        fun isPage(uri: Uri): Boolean = uri.fragment != null && uri.path.orEmpty().endsWith(PDF_SUFFIX)

        /** [page] on white paper, [size] pixels on its longer side. */
        suspend fun render(page: Uri, size: Int = READING_SIZE): Bitmap = withContext(oneAtATime) {
            open(page.buildUpon().fragment(null).build().toFile()) { renderer ->
                renderer.openPage(page.fragment!!.toInt()).use { sheet ->
                    val scale = size.toFloat() / max(sheet.width, sheet.height)
                    fun pixels(points: Int) = (points * scale).roundToInt().coerceAtLeast(1)
                    Bitmap.createBitmap(pixels(sheet.width), pixels(sheet.height), Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(Color.WHITE)
                        sheet.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }

        private fun <T> open(file: File, use: (PdfRenderer) -> T): T =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use(use) }
    }
}
