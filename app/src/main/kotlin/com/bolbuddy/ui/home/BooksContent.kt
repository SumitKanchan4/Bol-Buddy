package com.bolbuddy.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.SubjectBook
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.TableSessionEngine
import com.bolbuddy.ui.components.MithuSays
import com.bolbuddy.ui.components.NotebookLabel
import com.bolbuddy.ui.components.NotebookShape
import com.bolbuddy.ui.components.PageReader
import com.bolbuddy.ui.components.ReadAloudButton
import com.bolbuddy.ui.components.dashedOutline
import com.bolbuddy.ui.components.notebookCover
import com.bolbuddy.ui.components.slate
import com.bolbuddy.ui.theme.BolBuddyColors

/** Two books side by side on a phone, more on a tablet, one on a very small screen. */
private val BookMinWidth = 140.dp
private val BookMinHeight = 158.dp
private val ClassMenuMinWidth = 200.dp

/** Books: the tables slate, then every subject of the chosen class as a notebook. Past classes are behind the class menu. */
@Composable
internal fun BooksContent(
    uiState: HomeUiState,
    reader: PageReader,
    onSelectClass: (String) -> Unit,
    onOpenTables: () -> Unit,
    onOpenBook: (subjectId: Long) -> Unit,
    onAddBook: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isThisYear = uiState.booksClass == uiState.activeClass
    LazyVerticalGrid(
        columns = GridCells.Adaptive(BookMinWidth),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize().statusBarsPadding(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { BooksHeader(uiState, reader, onSelectClass) }
        item(span = { GridItemSpan(maxLineSpan) }) { TablesSlate(onOpenTables) }
        if (!isThisYear) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.books_old_note),
                    style = MaterialTheme.typography.bodyLarge,
                    color = BolBuddyColors.MutedText,
                )
            }
        }
        items(uiState.books, key = { it.subject.id }) { book ->
            BookCover(book, isThisYear, onOpen = { onOpenBook(book.subject.id) })
        }
        if (isThisYear) {
            item(span = { GridItemSpan(maxLineSpan) }) { AddBookPlace(onAddBook) }
        }
    }
}

@Composable
private fun BooksHeader(uiState: HomeUiState, reader: PageReader, onSelectClass: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.books_title, uiState.kidName),
                style = MaterialTheme.typography.headlineMedium,
                color = BolBuddyColors.NeutralInk,
                modifier = Modifier.weight(1f).semantics { heading() }.testTag("books_title"),
            )
            ClassMenu(uiState, onSelectClass)
            ReadAloudButton(reader, stringResource(R.string.books_read, uiState.booksClass))
        }
        MithuSays(reader)
    }
}

@Composable
private fun ClassMenu(uiState: HomeUiState, onSelectClass: (String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val description = stringResource(R.string.books_class_menu, uiState.booksClass)
    Box {
        Surface(
            onClick = { isOpen = true },
            shape = CircleShape,
            color = BolBuddyColors.NeutralInk,
            contentColor = Color.White,
            modifier = Modifier.semantics { contentDescription = description }.testTag("class_menu_button"),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = 12.dp),
            ) {
                Text(uiState.booksClass, style = MaterialTheme.typography.titleMedium)
                Icon(painterResource(R.drawable.ic_down), contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(
            expanded = isOpen,
            onDismissRequest = { isOpen = false },
            shape = RoundedCornerShape(18.dp),
            containerColor = BolBuddyColors.CardSurface,
        ) {
            uiState.classesWithBooks.forEach { classLabel ->
                val isChosen = classLabel == uiState.booksClass
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(classLabel, style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.NeutralInk)
                            Text(
                                text = stringResource(classNote(classLabel, uiState.activeClass)),
                                style = MaterialTheme.typography.bodySmall,
                                color = BolBuddyColors.MutedText,
                            )
                        }
                    },
                    onClick = {
                        isOpen = false
                        onSelectClass(classLabel)
                    },
                    modifier = Modifier
                        .widthIn(min = ClassMenuMinWidth)
                        .heightIn(min = 56.dp)
                        .background(if (isChosen) BolBuddyColors.SoftBlueBg else BolBuddyColors.CardSurface)
                        .semantics { selected = isChosen }
                        .testTag("class_menu_item_${ClassCatalog.classOrderIndex(classLabel)}"),
                )
            }
        }
    }
}

private fun classNote(classLabel: String, activeClass: String): Int {
    val order = ClassCatalog.classOrderIndex(classLabel).compareTo(ClassCatalog.classOrderIndex(activeClass))
    return when {
        order == 0 -> R.string.books_class_now
        order < 0 -> R.string.books_class_old
        else -> R.string.books_class_other
    }
}

@Composable
private fun TablesSlate(onOpenTables: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("books_tables_slate")
            .slate(frame = 8.dp)
            .clickable(onClick = onOpenTables)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.books_tables, TableSessionEngine.MIN_TABLE, TableSessionEngine.MAX_TABLE),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
            )
            Text(
                text = stringResource(R.string.books_tables_detail),
                style = MaterialTheme.typography.bodyMedium,
                color = BolBuddyColors.SlateChalk,
            )
        }
        Text(
            text = stringResource(R.string.books_tables_sum),
            style = MaterialTheme.typography.titleLarge,
            color = BolBuddyColors.StarGold,
            modifier = Modifier.clearAndSetSemantics {}, // decoration
        )
    }
}

@Composable
private fun BookCover(book: SubjectBook, isThisYear: Boolean, onOpen: () -> Unit) {
    val style = subjectVisualStyle(book.subject.name)
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subject_card_${book.subject.id}")
            .notebookCover(style.cover, style.ruling)
            .clickable(onClick = onOpen)
            .heightIn(min = BookMinHeight)
            .padding(start = 22.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
    ) {
        NotebookLabel(listOf(stringResource(R.string.label_subject) to subjectTitle(book.subject.name)))
        Text(
            text = chapterNote(book, isThisYear),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun chapterNote(book: SubjectBook, isThisYear: Boolean): String {
    val left = book.chapterCount - book.learntChapterCount
    return when {
        book.chapterCount == 0 -> stringResource(R.string.books_no_chapters)
        isThisYear -> pluralStringResource(R.plurals.books_chapters, book.chapterCount, book.chapterCount)
        left == 0 -> stringResource(R.string.books_all_done)
        else -> pluralStringResource(R.plurals.books_chapters_left, left, left)
    }
}

@Composable
private fun AddBookPlace(onAddBook: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("add_subject_btn")
            .dashedOutline(NotebookShape)
            .clip(NotebookShape)
            .clickable(onClick = onAddBook)
            .heightIn(min = 58.dp),
    ) {
        Icon(painterResource(R.drawable.ic_plus), contentDescription = null, tint = BolBuddyColors.PrimaryBlue)
        Text(
            text = stringResource(R.string.books_add),
            style = MaterialTheme.typography.titleMedium,
            color = BolBuddyColors.PrimaryBlue,
        )
    }
}
