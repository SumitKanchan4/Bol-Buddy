package com.bolbuddy.ui.add

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.ocr.NormalizedCropRect
import com.bolbuddy.ocr.OcrLine
import com.bolbuddy.ocr.OcrLines
import com.bolbuddy.ocr.PhotoReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PhotoStatus { LOOKING, FOUND, NOTHING_FOUND, CANNOT_OPEN }

data class PhotoUiState(
    /** Counted from 0. */
    val number: Int = 0,
    val count: Int = 1,
    val bitmap: Bitmap? = null,
    val status: PhotoStatus = PhotoStatus.LOOKING,
    /** The part that will be read. */
    val area: NormalizedCropRect = NormalizedCropRect.FULL,
)

/** Shows the photos one after the other, with the writing already framed, and collects what is to be read. */
class PhotoViewModel(private val photos: List<String>, private val reader: PhotoReader) : ViewModel() {
    private val _uiState = MutableStateFlow(PhotoUiState(count = photos.size))
    val uiState: StateFlow<PhotoUiState> = _uiState.asStateFlow()

    private val readPages = arrayOfNulls<String>(photos.size)
    private var lines: List<OcrLine> = emptyList()

    /** Degrees clockwise the photo on the page was turned by hand. */
    var turnedBy = 0
        private set
    private var job: Job? = null

    init {
        if (photos.isNotEmpty()) show(0)
    }

    private fun show(number: Int) {
        job?.cancel()
        lines = emptyList()
        _uiState.update { PhotoUiState(number = number, count = it.count) }
        job = viewModelScope.launch {
            try {
                val photo = reader.open(photos[number], turnedBy)
                _uiState.update { it.copy(bitmap = photo.bitmap) }
                lines = reader.findLines(photo)
                _uiState.update {
                    it.copy(
                        status = if (lines.isEmpty()) PhotoStatus.NOTHING_FOUND else PhotoStatus.FOUND,
                        area = OcrLines.area(lines) ?: NormalizedCropRect.FULL,
                    )
                }
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (_: Exception) {
                _uiState.update { it.copy(status = if (it.bitmap == null) PhotoStatus.CANNOT_OPEN else PhotoStatus.NOTHING_FOUND) }
            }
        }
    }

    /** For a photo that lies on its side. */
    fun turn() {
        turnedBy = (turnedBy + QUARTER_TURN) % FULL_TURN
        show(_uiState.value.number)
    }

    fun changeArea(area: NormalizedCropRect) = _uiState.update { it.copy(area = area) }

    /** Takes the writing inside the frame and goes on to the next photo. After the last one [onAllRead] gets all pages. */
    fun readArea(onAllRead: (List<String>) -> Unit) {
        val state = _uiState.value
        readPages[state.number] = OcrLines.text(lines, state.area)
        if (state.number < photos.lastIndex) {
            turnedBy = 0
            show(state.number + 1)
        } else {
            onAllRead(readPages.filterNotNull())
        }
    }

    /** What was read on the photos before this one. */
    fun textBefore(): List<String> = readPages.take(_uiState.value.number).filterNotNull()

    /** Back to the photo before this one. `false` when this is the first. */
    fun goBack(): Boolean {
        val number = _uiState.value.number
        if (number == 0) return false
        turnedBy = 0
        show(number - 1)
        return true
    }

    class Factory(private val photos: List<String>, private val reader: PhotoReader) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = PhotoViewModel(photos, reader) as T
    }

    private companion object {
        const val QUARTER_TURN = 90
        const val FULL_TURN = 360
    }
}
