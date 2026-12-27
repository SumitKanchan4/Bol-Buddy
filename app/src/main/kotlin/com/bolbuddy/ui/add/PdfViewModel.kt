package com.bolbuddy.ui.add

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bolbuddy.ocr.PdfReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PdfUiState(
    /** The address of every page. Empty until the file is open. */
    val pages: List<String> = emptyList(),
    /** Counted from 0. */
    val chosen: Set<Int> = emptySet(),
    val cannotOpen: Boolean = false,
) {
    val isFull: Boolean get() = chosen.size >= MAX_PAGES

    /** In the order of the file, however they were tapped. */
    val chosenPages: List<String> get() = pages.filterIndexed { i, _ -> i in chosen }
}

/** Chooses the pages of a PDF that are read. */
class PdfViewModel(pdf: String, reader: PdfReader) : ViewModel() {
    private val _uiState = MutableStateFlow(PdfUiState())
    val uiState: StateFlow<PdfUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            _uiState.value = try {
                val pages = reader.pages(pdf)
                // A few pages from the teacher are all wanted. Of a whole book only some are.
                PdfUiState(pages, if (pages.size <= MAX_PAGES) pages.indices.toSet() else emptySet(), cannotOpen = pages.isEmpty())
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (_: Exception) {
                PdfUiState(cannotOpen = true)
            }
        }
    }

    fun toggle(page: Int) = _uiState.update {
        when {
            page in it.chosen -> it.copy(chosen = it.chosen - page)
            it.isFull -> it
            else -> it.copy(chosen = it.chosen + page)
        }
    }

    class Factory(private val pdf: String, private val reader: PdfReader) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = PdfViewModel(pdf, reader) as T
    }
}
