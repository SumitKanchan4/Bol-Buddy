package com.bolbuddy.ocr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri

/** An opened photo, the right way up. [bitmap] is `null` only in tests without Android. */
class Photo(val bitmap: Bitmap?)

/** Opens photos and reads the writing on them. */
interface PhotoReader {
    /** [turnedBy] degrees clockwise, after what the camera noted about the photo. */
    suspend fun open(uri: String, turnedBy: Int): Photo
    suspend fun findLines(photo: Photo): List<OcrLine>
}

class AndroidPhotoReader(context: Context, private val textExtractor: OcrTextExtractor) : PhotoReader {
    private val appContext = context.applicationContext

    override suspend fun open(uri: String, turnedBy: Int): Photo =
        Photo(BitmapLoader.decodeBitmapForOcr(appContext, Uri.parse(uri), extraRotationDegrees = turnedBy))

    override suspend fun findLines(photo: Photo): List<OcrLine> = photo.bitmap?.let { textExtractor.findLines(it) }.orEmpty()
}
