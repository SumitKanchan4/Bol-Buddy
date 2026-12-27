package com.bolbuddy.ui.home

import android.text.format.DateUtils
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.BookEntity
import com.bolbuddy.core.data.ChapterSummary
import com.bolbuddy.core.data.PlannedExam
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.ui.components.AddButton
import com.bolbuddy.ui.components.AddButtonSpace
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.ConfirmDelete
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.MenuButton
import com.bolbuddy.ui.components.MenuChoice
import com.bolbuddy.ui.components.NotebookRuling
import com.bolbuddy.ui.components.NotebookShape
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PageReader
import com.bolbuddy.ui.components.dashedOutline
import com.bolbuddy.ui.components.notebookCover
import com.bolbuddy.ui.components.notebookHeader
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.plan.daysLeft
import com.bolbuddy.ui.plan.status
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.LocalDate

private val PaperShape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomEnd = 14.dp, bottomStart = 14.dp)
private val NumberWidth = 46.dp
private val LearntWidth = 58.dp
private val LearntBarHeight = 6.dp
private val LineMinHeight = 66.dp
private val MarginLine = 2.dp
private val PaperLine = 1.5.dp

private val PageSide = 16.dp
private val ShelfHeight = 150.dp
private val ShelfGap = 10.dp
private val ShelfEdge = 2.dp
private val SpineWidth = 58.dp
private val SpineTop = 14.dp
private val CoverMinWidth = 140.dp

/** What can be done with the books of a subject that has more than one. */
internal class BookEditing(
    val onOpen: (bookId: Long) -> Unit = {},
    val onAdd: (title: String, firstTitle: String?) -> Unit = { _, _ -> },
    val onRename: (BookEntity, title: String) -> Unit = { _, _ -> },
    val onDelete: (BookEntity) -> Unit = {},
)

/** What can be done with the subject itself. */
internal class SubjectEditing(
    /** The names of the other subjects of this class, as shown. */
    val otherNames: List<String> = emptyList(),
    val onRename: (name: String) -> Unit = {},
    val onDelete: () -> Unit = {},
)

/** One open book: its chapters as a list on ruled paper, each with how much of it is learnt. */
@Composable
internal fun SubjectContent(
    subject: SubjectEntity,
    /** Of the open book, when the subject has several. */
    chapters: List<ChapterSummary>?,
    shelf: List<BookEntity>,
    openBook: BookEntity?,
    /** The calm look of the senior classes, without notebook paper. */
    isPlain: Boolean,
    reader: PageReader,
    onBack: () -> Unit,
    onOpenTables: () -> Unit,
    onPracticeMix: () -> Unit,
    onOpenChapter: (topicId: Long) -> Unit,
    onAddChapter: () -> Unit,
    editing: BookEditing,
    subjectEditing: SubjectEditing,
    modifier: Modifier = Modifier,
    /** The next one in this subject. */
    exam: PlannedExam? = null,
    today: LocalDate = LocalDate.now(),
    /** Changes the exam, or adds one. */
    onOpenExam: () -> Unit = {},
) {
    val style = subjectVisualStyle(subject.name)
    val ink = if (isPlain) BolBuddyColors.NeutralInk else Color.White
    var isAddingBook by remember { mutableStateOf(false) }
    val stoppedAt = chapters.orEmpty().filter { it.lastPractisedAtEpochMs != null }.maxByOrNull { it.lastPractisedAtEpochMs!! }?.topicId
    var titleHeight by remember { mutableIntStateOf(0) }
    fun paper(heightAbove: Int) = if (isPlain) Modifier else Modifier.notebookHeader(style.cover, style.ruling, heightAbove)
    Column(modifier = modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().onSizeChanged { titleHeight = it.height }.then(paper(0))) {
            PageHeader(
                title = subjectTitle(subject.name),
                subtitle = if (shelf.isEmpty()) {
                    classTitle(subject.classLabel)
                } else {
                    pluralStringResource(R.plurals.subject_books, shelf.size, classTitle(subject.classLabel), shelf.size)
                },
                pageText = chapters?.let { subjectPageText(openBook?.title ?: subjectSpokenName(subject.name), it.size, hasStopped = stoppedAt != null) },
                reader = reader,
                onBack = onBack,
                color = ink,
                menu = { if (chapters != null) SubjectMenu(subjectTitle(subject.name), shelf, openBook, { isAddingBook = true }, onOpenExam.takeIf { exam == null }, editing, subjectEditing) },
            )
        }
        if (chapters == null) return@Column // still being read from the database
        Box(modifier = Modifier.weight(1f)) {
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = AddButtonSpace)) {
                Column(modifier = Modifier.fillMaxWidth().then(paper(titleHeight))) {
                    if (shelf.isNotEmpty()) BookShelf(subject.name, shelf, openBook, editing.onOpen, onAdd = { isAddingBook = true })
                    PracticeStatus(
                        learntPercent = chapters.filter { it.isStarted }.takeIf { it.isNotEmpty() }
                            ?.let { chapters.sumOf(ChapterSummary::learntCount) * 100 / chapters.sumOf(ChapterSummary::itemCount).coerceAtLeast(1) },
                        practiceCount = chapters.sumOf { it.practiceCount },
                        lastPractisedAtEpochMs = chapters.mapNotNull { it.lastPractisedAtEpochMs }.maxOrNull(),
                        color = ink,
                    )
                    if (exam != null) ExamStrip(exam, today, onOpenExam)
                    if (chapters.any { it.questionCount > 0 }) {
                        GoldButton(
                            text = stringResource(R.string.subject_mix),
                            onClick = onPracticeMix,
                            icon = R.drawable.ic_shuffle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 18.dp)
                                .testTag("subject_mix_button"),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(PageSide)) {
                    if (ClassCatalog.isMathsSubject(subject.name)) TablesSlate(onOpenTables)
                    ChapterList(chapters, stoppedAt, isPlain, onOpenChapter)
                }
            }
            AddButton(stringResource(R.string.subject_add_chapter), onAddChapter, Modifier.testTag("add_chapter_button"))
        }
    }
    if (isAddingBook) {
        AddBookDialog(
            subjectName = subject.name,
            mustNameFirst = shelf.isEmpty() && !chapters.isNullOrEmpty(),
            onDismiss = { isAddingBook = false },
            onConfirm = { title, firstTitle ->
                isAddingBook = false
                editing.onAdd(title, firstTitle)
            },
        )
    }
}

@Composable
private fun SubjectMenu(
    subjectName: String,
    shelf: List<BookEntity>,
    openBook: BookEntity?,
    onAddBook: () -> Unit,
    onAddExam: (() -> Unit)?,
    editing: BookEditing,
    subjectEditing: SubjectEditing,
) {
    var isRenamingSubject by remember { mutableStateOf(false) }
    var isDeletingSubject by remember { mutableStateOf(false) }
    var isRenaming by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    MenuButton(
        description = stringResource(R.string.subject_menu),
        tag = "subject_menu",
        choices = listOfNotNull(
            MenuChoice(stringResource(R.string.subject_add_book), "add_book", onAddBook),
            onAddExam?.let { MenuChoice(stringResource(R.string.exam_add), "subject_add_exam", it) },
        ) + openBook?.let { book ->
            listOf(
                MenuChoice(stringResource(R.string.chapter_edit_poem, book.title), "rename_book") { isRenaming = true },
                MenuChoice(stringResource(R.string.chapter_delete_poem, book.title), "delete_book") { isDeleting = true },
            )
        }.orEmpty() + listOfNotNull(
            MenuChoice(stringResource(R.string.chapter_edit_poem, subjectName), "rename_subject") { isRenamingSubject = true },
            // The last subject stays: lessons and exams need one.
            MenuChoice(stringResource(R.string.chapter_delete_poem, subjectName), "delete_subject") { isDeletingSubject = true }
                .takeIf { subjectEditing.otherNames.isNotEmpty() },
        ),
    )
    if (isRenamingSubject) {
        RenameDialog(stringResource(R.string.subject_name), subjectName, subjectEditing.otherNames, onDismiss = { isRenamingSubject = false }) { name ->
            isRenamingSubject = false
            if (name != subjectName) subjectEditing.onRename(name) // "गणित" is only how "Maths" is shown
        }
    }
    if (isDeletingSubject) {
        ConfirmDelete(stringResource(R.string.delete_title, subjectName), stringResource(R.string.delete_subject_text), onDismiss = { isDeletingSubject = false }) {
            subjectEditing.onDelete()
        }
    }
    if (isRenaming && openBook != null) {
        RenameDialog(stringResource(R.string.book_name), openBook.title, (shelf - openBook).map { it.title }, onDismiss = { isRenaming = false }) { title ->
            isRenaming = false
            editing.onRename(openBook, title)
        }
    }
    if (isDeleting && openBook != null) {
        ConfirmDelete(stringResource(R.string.delete_title, openBook.title), stringResource(R.string.delete_book_text), onDismiss = { isDeleting = false }) {
            editing.onDelete(openBook)
        }
    }
}

/** The days to the exam in this subject, and how ready the child is. */
@Composable
private fun ExamStrip(exam: PlannedExam, today: LocalDate, onOpen: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(start = PageSide, end = PageSide, bottom = 14.dp)
            .fillMaxWidth()
            .clip(CardShape)
            .background(BolBuddyColors.AmberBg)
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag("subject_exam"),
    ) {
        Icon(painterResource(R.drawable.ic_plan), contentDescription = null, tint = BolBuddyColors.NeutralInk)
        Column(modifier = Modifier.weight(1f)) {
            Text(examCountdown(exam.daysLeft(today)), style = MaterialTheme.typography.titleSmall, color = BolBuddyColors.NeutralInk)
            Text(exam.status(), style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.NeutralInk)
        }
        Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = BolBuddyColors.NeutralInk)
    }
}

/** `Exam in 8 days` */
@Composable
internal fun examCountdown(daysLeft: Int): String =
    if (daysLeft == 0) stringResource(R.string.exam_today) else pluralStringResource(R.plurals.exam_in_days, daysLeft, daysLeft)

/** The books of a subject side by side, the open one with its cover to the front and the others with their spines. */
@Composable
private fun BookShelf(subjectName: String, books: List<BookEntity>, openBook: BookEntity?, onOpen: (Long) -> Unit, onAdd: () -> Unit) {
    val addText = stringResource(R.string.subject_add_book)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        val coverWidth = maxOf(CoverMinWidth, maxWidth - PageSide * 2 - (SpineWidth + ShelfGap) * books.size)
        Row(
            horizontalArrangement = Arrangement.spacedBy(ShelfGap),
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = PageSide).height(ShelfHeight),
        ) {
            books.forEachIndexed { place, book ->
                val isOpen = book.id == openBook?.id
                val width by animateDpAsState(if (isOpen) coverWidth else SpineWidth, label = "book")
                Box(
                    contentAlignment = if (isOpen) Alignment.TopStart else Alignment.TopCenter,
                    modifier = Modifier
                        .width(width)
                        .fillMaxHeight()
                        .background(BolBuddyColors.CardSurface, NotebookShape) // a cover must stand out from a header of its own colour
                        .padding(ShelfEdge)
                        .notebookCover(bookCover(subjectName, place), NotebookRuling.SINGLE_LINES)
                        .selectable(selected = isOpen, role = Role.Tab) { onOpen(book.id) }
                        .semantics(mergeDescendants = true) { contentDescription = book.title }
                        .testTag("book_$place"),
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        maxLines = if (isOpen) 4 else 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (isOpen) Modifier.padding(start = 24.dp, end = 10.dp, top = 14.dp) else Modifier.padding(start = 10.dp).alongSpine(),
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.width(SpineWidth).fillMaxHeight().background(BolBuddyColors.CardSurface, NotebookShape).dashedOutline(NotebookShape)
                    .clip(NotebookShape).clickable(role = Role.Button, onClick = onAdd).semantics { contentDescription = addText }.testTag("shelf_add_book"),
            ) {
                Icon(painterResource(R.drawable.ic_plus), contentDescription = null, tint = BolBuddyColors.PrimaryBlue)
            }
        }
    }
}

/** Turns a line of text to read from top to bottom, as on the spine of a book. */
private fun Modifier.alongSpine(): Modifier = layout { measurable, constraints ->
    val text = measurable.measure(Constraints(maxWidth = (constraints.maxHeight - SpineTop.roundToPx() * 2).coerceAtLeast(0)))
    layout(text.height, text.width + SpineTop.roundToPx()) {
        text.placeWithLayer((text.height - text.width) / 2, SpineTop.roundToPx() + (text.width - text.height) / 2) { rotationZ = 90f }
    }
}

@Composable
private fun subjectPageText(name: String, chapterCount: Int, hasStopped: Boolean): String {
    if (chapterCount == 0) return stringResource(R.string.subject_read_empty, name)
    val count = pluralStringResource(R.plurals.subject_read, chapterCount, chapterCount, name)
    return if (hasStopped) stringResource(R.string.subject_read_stopped, count) else count
}

@Composable
private fun ChapterList(chapters: List<ChapterSummary>, stoppedAt: Long?, isPlain: Boolean, onOpenChapter: (Long) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isPlain) Modifier else Modifier.raised(PaperShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge).clip(PaperShape)),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val y = size.height - MarginLine.toPx() / 2
                    drawLine(if (isPlain) BolBuddyColors.LabelRule else BolBuddyColors.LabelMargin, Offset(0f, y), Offset(size.width, y), MarginLine.toPx())
                }
                .padding(end = 14.dp, top = 6.dp, bottom = 8.dp)
                .clearAndSetSemantics {}, // every line below says this itself
        ) {
            ColumnName(stringResource(R.string.subject_column_number), Modifier.width(NumberWidth), TextAlign.Center)
            ColumnName(stringResource(R.string.subject_column_chapter), Modifier.weight(1f))
            ColumnName(stringResource(R.string.subject_column_learnt))
        }
        if (chapters.isEmpty()) {
            Text(
                text = stringResource(R.string.books_no_chapters),
                style = MaterialTheme.typography.bodyLarge,
                color = BolBuddyColors.MutedText,
                modifier = Modifier.padding(16.dp),
            )
        }
        chapters.forEachIndexed { index, chapter ->
            ChapterLine(index + 1, chapter, isWhereChildStopped = chapter.topicId == stoppedAt, isPlain) { onOpenChapter(chapter.topicId) }
        }
    }
}

/** How a book or a chapter is going, on one line of its cover. Nothing is shown before the first practice. */
@Composable
internal fun PracticeStatus(learntPercent: Int?, practiceCount: Int, lastPractisedAtEpochMs: Long?, color: Color = Color.White) {
    if (learntPercent == null || lastPractisedAtEpochMs == null) return
    val learnt = stringResource(R.string.subject_learnt_spoken, learntPercent)
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp).testTag("practice_status")
            .semantics(mergeDescendants = true) {},
    ) {
        Text(
            text = stringResource(R.string.home_last_score, learntPercent),
            style = MaterialTheme.typography.titleMedium,
            color = color,
            modifier = Modifier.semantics { contentDescription = learnt },
        )
        Box(Modifier.width(LearntWidth).height(LearntBarHeight).clip(CircleShape).background(color.copy(alpha = 0.35f))) {
            Box(Modifier.fillMaxWidth(learntPercent / 100f).fillMaxHeight().background(BolBuddyColors.StarGold))
        }
        Text(practisedText(practiceCount, lastPractisedAtEpochMs), style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

@Composable
private fun practisedText(count: Int, lastAtEpochMs: Long): String = pluralStringResource(
    R.plurals.practised_times,
    count,
    count,
    DateUtils.getRelativeTimeSpanString(lastAtEpochMs, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS),
)

@Composable
private fun ColumnName(text: String, modifier: Modifier = Modifier, align: TextAlign? = null) =
    Text(text, modifier, BolBuddyColors.MutedText, style = MaterialTheme.typography.bodySmall, textAlign = align)

@Composable
private fun ChapterLine(number: Int, chapter: ChapterSummary, isWhereChildStopped: Boolean, isPlain: Boolean, onOpen: () -> Unit) {
    val stoppedHere = stringResource(R.string.subject_stopped_here)
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chapter_line_$number")
            .background(if (isWhereChildStopped) BolBuddyColors.LineHighlight else BolBuddyColors.CardSurface)
            .drawBehind {
                val y = size.height - PaperLine.toPx() / 2
                drawLine(BolBuddyColors.LabelRule, Offset(0f, y), Offset(size.width, y), PaperLine.toPx())
                val x = NumberWidth.toPx()
                if (!isPlain) drawLine(BolBuddyColors.LabelMargin, Offset(x, 0f), Offset(x, size.height), MarginLine.toPx())
            }
            .clickable(onClick = onOpen)
            .semantics { if (isWhereChildStopped) stateDescription = stoppedHere }
            .height(IntrinsicSize.Min)
            .heightIn(min = LineMinHeight)
            .padding(end = 14.dp),
    ) {
        Text(
            text = "$number",
            style = MaterialTheme.typography.titleMedium,
            color = BolBuddyColors.NeutralInk,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(NumberWidth),
        )
        Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(chapter.title, style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.NeutralInk)
            Text(
                text = if (chapter.itemCount == 0) {
                    stringResource(R.string.subject_nothing_added)
                } else if (chapter.lastPractisedAtEpochMs != null) {
                    practisedText(chapter.practiceCount, chapter.lastPractisedAtEpochMs!!)
                } else {
                    pluralStringResource(R.plurals.home_mixed, chapter.itemCount, chapter.itemCount)
                },
                style = MaterialTheme.typography.bodySmall,
                color = BolBuddyColors.MutedText,
            )
        }
        Learnt(chapter.learntPercent)
    }
}

@Composable
private fun Learnt(percent: Int?) {
    val spoken = percent?.let { stringResource(R.string.subject_learnt_spoken, it) } ?: stringResource(R.string.home_lesson_new)
    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.widthIn(min = LearntWidth).clearAndSetSemantics { contentDescription = spoken },
    ) {
        Text(
            text = percent?.let { stringResource(R.string.home_last_score, it) } ?: stringResource(R.string.home_lesson_new),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = BolBuddyColors.NeutralInk,
        )
        LearntBar(percent ?: 0, Modifier.width(LearntWidth).height(LearntBarHeight))
    }
}

@Composable
internal fun LearntBar(percent: Int, modifier: Modifier) {
    Box(modifier.clip(CircleShape).background(BolBuddyColors.CardEdge)) {
        Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight().background(BolBuddyColors.PrimaryBlue))
    }
}
