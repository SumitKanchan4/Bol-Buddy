package com.bolbuddy.ui.home

import android.icu.text.ListFormatter
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.LessonSummary
import com.bolbuddy.core.data.PracticeDataRepository
import com.bolbuddy.core.data.PracticeSessionEntity
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.TableSessionEngine
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.MithuSays
import com.bolbuddy.ui.components.NotebookLabel
import com.bolbuddy.ui.components.PageReader
import com.bolbuddy.ui.components.ReadAloudButton
import com.bolbuddy.ui.components.notebookCover
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.components.slate
import com.bolbuddy.ui.theme.BolBuddyColors

private const val NO_BOOK_OPEN = -1
private const val MITHU_BOBS = 3
private const val MITHU_BOB_MS = 1200
private val MithuBobHeight = 5.dp
private val PageMargin = 16.dp
private val HeaderCurve = 34.dp

/** How far the pile of books climbs onto the blue header, and each book onto the one above it. */
private val PileOverHeader = 30.dp
private val BookOverBook = 14.dp

/** One notebook in today's pile. */
private data class PileBook(
    val subjectName: String,
    val title: String,
    val detail: String,
    val spokenName: String,
    val isLesson: Boolean,
    val lastPercent: Int?,
    val onStart: () -> Unit,
)

/**
 * Home: today's books in a pile with the top one open, then tables and the mistakes still to fix.
 * Until the timetable exists, "today" is the most neglected chapters and the next table not yet mastered.
 */
@Composable
internal fun HomeContent(
    uiState: HomeUiState,
    reader: PageReader,
    kidSwitcher: @Composable () -> Unit,
    onStartLesson: (topicId: Long) -> Unit,
    onStartTable: (tableNumber: Int) -> Unit,
    onOpenTables: () -> Unit,
    onFixMistakes: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        // Stays put while the page scrolls, so the clock and battery are always readable.
        Spacer(
            Modifier
                .fillMaxWidth()
                .background(BolBuddyColors.PrimaryBlue)
                .windowInsetsTopHeight(WindowInsets.statusBars),
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(-PileOverHeader),
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        ) {
            val lessons = uiState.lessons
            val books = lessons?.let { todaysPile(it, uiState.nextTable, onStartLesson, onStartTable) }
            HomeHeader(uiState.kidName, books, reader, kidSwitcher)
            if (books != null) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.padding(start = PageMargin, end = PageMargin, bottom = PageMargin),
                ) {
                    BookPile(uiState.kidName, uiState.profile?.id, books, onAnyStart = reader::stop)
                    QuickCards(uiState.sessionToFix, onOpenTables, onFixMistakes)
                }
            }
        }
    }
}

@Composable
private fun todaysPile(
    lessons: List<LessonSummary>,
    nextTable: Int?,
    onStartLesson: (Long) -> Unit,
    onStartTable: (Int) -> Unit,
): List<PileBook> {
    val books = lessons.map { lesson ->
        PileBook(
            subjectName = lesson.subjectName,
            title = lesson.title,
            detail = lessonDetail(lesson),
            spokenName = lesson.subjectName,
            isLesson = true,
            lastPercent = lesson.lastAccuracyPercent,
            onStart = { onStartLesson(lesson.topicId) },
        )
    }.toMutableList()
    if (nextTable != null) {
        val table = PileBook(
            subjectName = PracticeDataRepository.SUBJECT_MATHS,
            title = stringResource(R.string.home_table_title, nextTable),
            detail = stringResource(R.string.home_table_detail, nextTable),
            spokenName = stringResource(R.string.home_table_spoken, nextTable),
            isLesson = false,
            lastPercent = null,
            onStart = { onStartTable(nextTable) },
        )
        books.add(minOf(1, books.size), table) // second in the pile, to break up the reading
    }
    return books
}

@Composable
private fun lessonDetail(lesson: LessonSummary): String {
    val count = lesson.questionCount
    if (count == 0) return stringResource(R.string.home_poem_detail)
    val plural = when (lesson.onlyQuestionType?.let(StudyQuestionType::fromStorage)) {
        StudyQuestionType.QA -> R.plurals.home_questions
        StudyQuestionType.FILL_BLANK -> R.plurals.home_blanks
        StudyQuestionType.WORD_MEANING -> R.plurals.home_meanings
        null -> R.plurals.home_mixed
    }
    return pluralStringResource(plural, count, count)
}

@Composable
private fun HomeHeader(
    kidName: String,
    books: List<PileBook>?,
    reader: PageReader,
    kidSwitcher: @Composable () -> Unit,
) {
    val spokenBooks = books.orEmpty().map { it.spokenName }.distinct()
    val pageText = if (spokenBooks.isEmpty()) {
        stringResource(R.string.home_read_empty, kidName)
    } else {
        stringResource(R.string.home_read_books, kidName, ListFormatter.getInstance().format(spokenBooks))
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(BolBuddyColors.PrimaryBlue, RoundedCornerShape(bottomStart = HeaderCurve, bottomEnd = HeaderCurve))
            .padding(start = PageMargin, end = PageMargin, top = 12.dp, bottom = PileOverHeader + 10.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(modifier = Modifier.weight(1f, fill = false)) { kidSwitcher() }
            ReadAloudButton(reader, pageText, Modifier.padding(start = 10.dp))
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f).padding(bottom = 10.dp),
            ) {
                val titles = stringArrayResource(R.array.home_titles)
                Text(
                    text = books?.let { titles[it.size.coerceAtMost(titles.lastIndex)] }.orEmpty(),
                    style = MaterialTheme.typography.headlineLarge,
                    color = Color.White,
                    modifier = Modifier.semantics { heading() }.testTag("home_title"),
                )
                Text(
                    text = stringResource(R.string.home_mithu_ready),
                    style = MaterialTheme.typography.bodyLarge,
                    color = BolBuddyColors.SoftBlueBg,
                )
            }
            BobbingMithu()
        }
        MithuSays(reader)
    }
}

/** Mithu nods a few times to say hello. The system setting that removes animations also stops him. */
@Composable
private fun BobbingMithu() {
    val lift = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        repeat(MITHU_BOBS) {
            lift.animateTo(1f, tween(MITHU_BOB_MS))
            lift.animateTo(0f, tween(MITHU_BOB_MS))
        }
    }
    Image(
        painter = painterResource(R.drawable.mithu_talk),
        contentDescription = null,
        modifier = Modifier
            .size(width = 112.dp, height = 134.dp)
            .graphicsLayer { translationY = -MithuBobHeight.toPx() * lift.value },
    )
}

@Composable
private fun BookPile(kidName: String, kidId: Long?, books: List<PileBook>, onAnyStart: () -> Unit) {
    var openIndex by rememberSaveable(kidId) { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(-BookOverBook)) {
        books.forEachIndexed { index, book ->
            val isOpen = index == openIndex
            PileBookCover(
                kidName = kidName,
                book = book,
                isOpen = isOpen,
                isLast = index == books.lastIndex,
                onToggle = { openIndex = if (isOpen) NO_BOOK_OPEN else index },
                onStart = {
                    onAnyStart()
                    book.onStart()
                },
                modifier = Modifier.testTag("home_book_$index"),
            )
        }
    }
}

@Composable
private fun PileBookCover(
    kidName: String,
    book: PileBook,
    isOpen: Boolean,
    isLast: Boolean,
    onToggle: () -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = subjectVisualStyle(book.subjectName)
    Column(modifier = modifier.fillMaxWidth().notebookCover(style.cover, style.ruling)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    onClickLabel = stringResource(if (isOpen) R.string.home_book_close else R.string.home_book_open),
                    onClick = onToggle,
                )
                .padding(start = 26.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
                .heightIn(min = 58.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                )
                Text(text = book.detail, style = MaterialTheme.typography.bodyMedium, color = Color.White)
            }
            if (book.isLesson) LastScore(book.lastPercent)
        }
        AnimatedVisibility(visible = isOpen) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(start = 26.dp, end = 16.dp, bottom = 20.dp),
            ) {
                NotebookLabel(
                    listOf(
                        stringResource(R.string.label_name) to kidName,
                        stringResource(R.string.label_subject) to subjectTitle(book.subjectName),
                    ),
                )
                GoldButton(
                    text = stringResource(R.string.home_start),
                    icon = R.drawable.ic_mic,
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth().testTag("home_start_button"),
                )
            }
        }
        if (!isLast) Spacer(Modifier.height(BookOverBook)) // the part the next book lies on
    }
}

@Composable
private fun LastScore(percent: Int?) {
    val spoken = percent?.let { stringResource(R.string.home_last_score_spoken, it) }
    Text(
        text = percent?.let { stringResource(R.string.home_last_score, it) } ?: stringResource(R.string.home_lesson_new),
        style = MaterialTheme.typography.titleSmall,
        color = Color.White,
        modifier = if (spoken == null) Modifier else Modifier.semantics { contentDescription = spoken },
    )
}

@Composable
private fun QuickCards(sessionToFix: PracticeSessionEntity?, onOpenTables: () -> Unit, onFixMistakes: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
    ) {
        QuickCard(
            title = stringResource(R.string.home_tables),
            detail = stringResource(
                R.string.home_tables_detail,
                TableSessionEngine.MIN_TABLE,
                TableSessionEngine.MAX_TABLE,
            ),
            titleColor = Color.White,
            detailColor = BolBuddyColors.SlateChalk,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("home_tables_card")
                .slate()
                .clickable(onClick = onOpenTables),
        )
        if (sessionToFix != null) {
            QuickCard(
                title = pluralStringResource(R.plurals.home_fix_mistakes, sessionToFix.redCount, sessionToFix.redCount),
                detail = DateUtils.getRelativeTimeSpanString(
                    sessionToFix.completedAtEpochMs,
                    System.currentTimeMillis(),
                    DateUtils.DAY_IN_MILLIS,
                ).toString(),
                titleColor = BolBuddyColors.NeutralInk,
                detailColor = BolBuddyColors.MutedText,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("home_fix_card")
                    .raised(CardShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge)
                    .clip(CardShape)
                    .clickable(onClick = onFixMistakes),
            )
        }
    }
}

@Composable
private fun QuickCard(title: String, detail: String, titleColor: Color, detailColor: Color, modifier: Modifier) {
    Column(
        verticalArrangement = Arrangement.Center,
        modifier = modifier.heightIn(min = 72.dp).padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.titleLarge, color = titleColor)
        Text(text = detail, style = MaterialTheme.typography.bodySmall, color = detailColor)
    }
}
