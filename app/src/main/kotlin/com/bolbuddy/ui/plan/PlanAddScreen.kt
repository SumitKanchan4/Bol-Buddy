package com.bolbuddy.ui.plan

import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.PlanChoice
import com.bolbuddy.core.data.PlannedLesson
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.TableSessionEngine
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.DownButton
import com.bolbuddy.ui.components.Dropdown
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PickTile
import com.bolbuddy.ui.components.RoundButton
import com.bolbuddy.ui.components.currentLocale
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.components.spokenList
import com.bolbuddy.ui.home.nameInBook
import com.bolbuddy.ui.home.subjectTitle
import com.bolbuddy.ui.home.subjectVisualStyle
import com.bolbuddy.ui.theme.BolBuddyColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

private const val MINUTES_IN_AN_HOUR = 60
private const val MINUTES_IN_A_DAY = 24 * MINUTES_IN_AN_HOUR

/** After school and before dinner. */
private const val USUAL_START = 17 * MINUTES_IN_AN_HOUR
private const val USUAL_LENGTH = 20
private const val LENGTH_STEP = 5
private val PossibleLengths = 5..120

/** How much of the day the small timetable shows, with some time before the lesson. */
private const val PREVIEW_HOURS = 3
private const val PREVIEW_MINUTES_BEFORE = 60
private val HourHeight = 60.dp
private val DayNameHeight = 48.dp
private val HourNameWidth = 48.dp
private val QuestionWidth = 84.dp

/** Puts one lesson into the timetable: which book, what to do, and when, either every week or on one day. */
@Composable
internal fun PlanAddScreen(
    /** What can be planned, or `null` until it is read from the database. */
    choices: List<PlanChoice>?,
    onSave: (PlanTarget, weekdays: Set<Int>, minuteOfDay: Int, minutes: Int) -> Unit,
    onBack: () -> Unit,
    onSaveOnce: (PlanTarget, day: LocalDate, minuteOfDay: Int, minutes: Int) -> Unit = { _, _, _, _ -> },
    today: LocalDate = LocalDate.now(),
    /** The timetable as it is, to see what is free. */
    planned: List<PlannedLesson> = emptyList(),
    /** The chapter this page was opened from, if any. */
    startTopicId: Long? = null,
    startDay: LocalDate? = null,
    startsOnce: Boolean = false,
    startTable: Int = TableSessionEngine.MIN_TABLE,
    ttsEngine: TtsEngine? = null,
) {
    val reader = rememberPageReader(ttsEngine)
    Column(modifier = Modifier.fillMaxSize().background(BolBuddyColors.PageBackground).navigationBarsPadding()) {
        PageHeader(
            title = stringResource(R.string.plan_add),
            subtitle = null,
            pageText = stringResource(R.string.plan_add_read),
            reader = reader,
            onBack = onBack,
            color = BolBuddyColors.NeutralInk,
        )
        if (choices == null) return@Column

        var pickedBook by rememberSaveable { mutableStateOf(choices.firstOrNull { it.topicId == startTopicId }?.subjectName) }
        var pickedTopicId by rememberSaveable { mutableStateOf(startTopicId) }
        var pickedKind by rememberSaveable { mutableStateOf<String?>(null) }
        var table by rememberSaveable { mutableIntStateOf(startTable) }
        var weekdays by rememberSaveable { mutableStateOf(listOfNotNull(startDay?.dayOfWeek?.value)) }
        var isOnce by rememberSaveable { mutableStateOf(startsOnce) }
        // This week also shows days that are over.
        var onlyEpochDay by rememberSaveable { mutableStateOf(startDay?.takeIf { it >= today }?.toEpochDay()) }
        val onlyDay = onlyEpochDay?.let(LocalDate::ofEpochDay)
        var month by remember { mutableStateOf(YearMonth.from(onlyDay ?: today)) }
        var minuteOfDay by rememberSaveable { mutableIntStateOf(USUAL_START) }
        var minutes by rememberSaveable { mutableIntStateOf(USUAL_LENGTH) }

        val books = choices.map { it.subjectName }.distinct()
        val isTable = pickedBook == TABLES_BOOK || books.isEmpty()
        val book = pickedBook ?: books.firstOrNull()
        val chapters = choices.filter { it.subjectName == book }.distinctBy { it.topicId }
        val chapter = (chapters.firstOrNull { it.topicId == pickedTopicId } ?: chapters.firstOrNull()).takeUnless { isTable }
        val kinds = choices.filter { it.topicId == chapter?.topicId }.map { it.kind }.sortedBy(LessonKinds::indexOf)
        val kind = pickedKind?.takeIf { it in kinds }

        Column(
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice(R.string.plan_subject) { label ->
                    Dropdown(
                        label = label,
                        chosen = if (isTable) TABLES_BOOK else book.orEmpty(),
                        options = books + TABLES_BOOK,
                        name = { if (it == TABLES_BOOK) stringResource(R.string.home_tables) else subjectTitle(it) },
                        onChoose = { pickedBook = it },
                        modifier = Modifier.testTag("plan_subject"),
                    )
                }
                if (chapter == null) {
                    Choice(R.string.plan_table) { label ->
                        Dropdown(
                            label = label,
                            chosen = table,
                            options = (TableSessionEngine.MIN_TABLE..TableSessionEngine.MAX_TABLE).toList(),
                            name = { tableTitle(it) },
                            onChoose = { table = it },
                            modifier = Modifier.testTag("plan_table"),
                        )
                    }
                } else {
                    Choice(R.string.plan_chapter) { label ->
                        Dropdown(label, chapter, chapters, { nameInBook(it.bookTitle, it.title) }, { pickedTopicId = it.topicId }, Modifier.testTag("plan_chapter"))
                    }
                    Choice(R.string.plan_what) { label ->
                        Dropdown(
                            label = label,
                            chosen = kind,
                            // With only one kind there, "everything" would be the same thing twice.
                            options = if (kinds.size > 1) listOf(null) + kinds else listOf(null),
                            name = { option -> (option ?: kinds.singleOrNull())?.let { kindTitle(it) } ?: stringResource(R.string.plan_everything) },
                            onChoose = { pickedKind = it },
                            modifier = Modifier.testTag("plan_what"),
                        )
                    }
                }
                if (books.isEmpty()) {
                    Text(stringResource(R.string.plan_no_chapters), style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.MutedText)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice(R.string.plan_starts) { label -> StartTime(label, minuteOfDay) { minuteOfDay = it } }
                Choice(R.string.plan_length) { LessonLength(minutes) { minutes = it } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.selectableGroup()) {
                PickTile(stringResource(R.string.plan_weekly), !isOnce, { isOnce = false }, Modifier.weight(1f).testTag("plan_weekly"))
                PickTile(stringResource(R.string.plan_once), isOnce, { isOnce = true }, Modifier.weight(1f).testTag("plan_once"))
            }
            if (isOnce) {
                Column {
                    MonthSwitch(today, month) { month = it }
                    MonthCard(
                        month = month,
                        picked = onlyDay,
                        look = { day ->
                            DayLook(
                                description = day.written(DAY_AND_MONTH_PATTERN),
                                background = if (day == onlyDay) BolBuddyColors.StarGold else BolBuddyColors.PageBackground,
                                dots = planned.filter { it.isOn(day) }.map { it.color },
                                isOpen = day >= today,
                            )
                        },
                        onPick = { onlyEpochDay = it.toEpochDay() },
                    )
                }
            } else {
                WeekPreview(
                    planned = planned.filter { it.onlyDay == null },
                    weekdays = weekdays,
                    minuteOfDay = minuteOfDay,
                    minutes = minutes,
                    name = chapter?.let { subjectTitle(it.subjectName) } ?: tableTitle(table),
                    color = chapter?.let { subjectVisualStyle(it.subjectName).cover } ?: BolBuddyColors.Slate,
                    onToggleDay = { day -> weekdays = if (day in weekdays) weekdays - day else weekdays + day },
                )
            }
        }

        val lesson = chapter?.title ?: tableTitle(table)
        val time = clockTime(minuteOfDay)
        val summary = when {
            isOnce -> onlyDay?.let { stringResource(R.string.plan_sum_once, lesson, time, it.written(DAY_AND_MONTH_PATTERN), minutes) } ?: stringResource(R.string.plan_pick_date)
            weekdays.isEmpty() -> stringResource(R.string.plan_pick_day)
            weekdays.size == DayOfWeek.entries.size -> stringResource(R.string.plan_sum_daily, lesson, time, minutes)
            else -> {
                val names = weekdays.sorted().map { DayOfWeek.of(it).getDisplayName(TextStyle.FULL, currentLocale()) }
                stringResource(R.string.plan_sum, lesson, time, spokenList(names), minutes)
            }
        }
        val target = chapter?.let { PlanTarget(topicId = it.topicId, kind = kind) } ?: PlanTarget(tableNumber = table)
        // Planning the same lesson again only moves it, so it is never in its own way.
        val clash = planned.firstOrNull {
            val isSameDay = if (isOnce) onlyDay != null && it.isOn(onlyDay) else it.weekday in weekdays && (it.onlyDay ?: today) >= today
            isSameDay && it.target != target &&
                minuteOfDay < it.minuteOfDay + (it.minutes ?: USUAL_LENGTH) && it.minuteOfDay < minuteOfDay + minutes
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().background(BolBuddyColors.SoftBlueBg, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Image(painterResource(R.drawable.mithu_talk), contentDescription = null, modifier = Modifier.size(width = 46.dp, height = 56.dp))
                Text(
                    text = clash?.let { stringResource(R.string.plan_clash, summary, it.shownTitle()) } ?: summary,
                    style = MaterialTheme.typography.bodyLarge,
                    color = BolBuddyColors.NeutralInk,
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("plan_summary"),
                )
            }
            GoldButton(
                text = stringResource(R.string.plan_save),
                onClick = {
                    when {
                        isOnce && onlyDay != null -> onSaveOnce(target, onlyDay, minuteOfDay, minutes)
                        isOnce || weekdays.isEmpty() -> reader.toggle(summary) // says what is missing
                        else -> onSave(target, weekdays.toSet(), minuteOfDay, minutes)
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("plan_save_button"),
            )
        }
    }
}

/** Stands beside the subjects. No subject can have this name, because a typed name is never empty. */
private const val TABLES_BOOK = ""

/** One line of the form: what is asked, and the answer beside it. */
@Composable
internal fun Choice(textRes: Int, answer: @Composable (label: String) -> Unit) {
    val label = stringResource(textRes)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = BolBuddyColors.NeutralInk,
            modifier = Modifier.width(QuestionWidth).clearAndSetSemantics {}, // the answer says it
        )
        Box(Modifier.weight(1f)) { answer(label) }
    }
}

/** The phone's own clock, which every family already knows. */
@Composable
private fun StartTime(label: String, minuteOfDay: Int, onChoose: (Int) -> Unit) {
    val context = LocalContext.current
    DownButton(
        text = clockTime(minuteOfDay),
        label = label,
        modifier = Modifier.testTag("plan_starts"),
        onClick = {
            TimePickerDialog(
                context,
                { _, hour, minute -> onChoose(hour * MINUTES_IN_AN_HOUR + minute) },
                minuteOfDay / MINUTES_IN_AN_HOUR,
                minuteOfDay % MINUTES_IN_AN_HOUR,
                DateFormat.is24HourFormat(context),
            ).show()
        },
    )
}

@Composable
private fun LessonLength(minutes: Int, onChange: (Int) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().background(BolBuddyColors.CardSurface, CardShape).padding(horizontal = 4.dp),
    ) {
        RoundButton(R.drawable.ic_minus, stringResource(R.string.plan_shorter), { onChange((minutes - LENGTH_STEP).coerceIn(PossibleLengths)) }, Modifier.testTag("plan_shorter"))
        Text(
            text = stringResource(R.string.plan_minutes, minutes),
            style = MaterialTheme.typography.titleMedium,
            color = BolBuddyColors.NeutralInk,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("plan_length"),
        )
        RoundButton(R.drawable.ic_plus, stringResource(R.string.plan_longer), { onChange((minutes + LENGTH_STEP).coerceIn(PossibleLengths)) }, Modifier.testTag("plan_longer"))
    }
}

/**
 * The hours around the lesson as a timetable, with what is planned already.
 * It only shows the time. A day is chosen by tapping anywhere in its column, so nothing small has to be hit.
 */
@Composable
private fun WeekPreview(
    planned: List<PlannedLesson>,
    weekdays: List<Int>,
    minuteOfDay: Int,
    minutes: Int,
    name: String,
    color: Color,
    onToggleDay: (Int) -> Unit,
) {
    val firstMinute = ((minuteOfDay - PREVIEW_MINUTES_BEFORE) / MINUTES_IN_AN_HOUR * MINUTES_IN_AN_HOUR)
        .coerceIn(0, MINUTES_IN_A_DAY - PREVIEW_HOURS * MINUTES_IN_AN_HOUR)
    fun heightOf(length: Int) = HourHeight * (length / MINUTES_IN_AN_HOUR.toFloat())

    @Composable
    fun Block(start: Int, length: Int, text: String, blockColor: Color, textColor: Color) {
        val from = start.coerceAtLeast(firstMinute)
        val until = (start + length).coerceAtMost(firstMinute + PREVIEW_HOURS * MINUTES_IN_AN_HOUR)
        if (until <= from) return
        Box(
            Modifier.padding(horizontal = 1.dp).offset(y = heightOf(from - firstMinute)).fillMaxWidth().height(heightOf(until - from))
                .background(blockColor, RoundedCornerShape(4.dp)).padding(horizontal = 3.dp),
        ) {
            Text(text, style = MaterialTheme.typography.labelSmall, color = textColor, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.plan_which_days),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = BolBuddyColors.NeutralInk,
            modifier = Modifier.semantics { heading() },
        )
        Row(Modifier.fillMaxWidth().clip(CardShape).background(BolBuddyColors.CardSurface)) {
            Column(Modifier.width(HourNameWidth).padding(top = DayNameHeight).clearAndSetSemantics {}) {
                repeat(PREVIEW_HOURS) { hour ->
                    Text(
                        text = clockTime(firstMinute + hour * MINUTES_IN_AN_HOUR),
                        style = MaterialTheme.typography.labelSmall,
                        color = BolBuddyColors.MutedText,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth().height(HourHeight).padding(end = 4.dp),
                    )
                }
            }
            DayOfWeek.entries.forEach { day ->
                val isPicked = day.value in weekdays
                val dayName = day.getDisplayName(TextStyle.FULL, currentLocale())
                Column(
                    Modifier.weight(1f)
                        .testTag("plan_weekday_${day.value}")
                        .toggleable(value = isPicked, role = Role.Checkbox, onValueChange = { onToggleDay(day.value) })
                        .clearAndSetSemantics {
                            contentDescription = dayName
                            toggleableState = ToggleableState(isPicked)
                            role = Role.Checkbox
                            onClick { onToggleDay(day.value); true }
                        },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth().height(DayNameHeight)
                            .background(if (isPicked) BolBuddyColors.StarGold else BolBuddyColors.CardSurface, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)),
                    ) {
                        Text(
                            text = day.getDisplayName(TextStyle.SHORT, currentLocale()),
                            style = MaterialTheme.typography.labelMedium,
                            color = BolBuddyColors.NeutralInk,
                            maxLines = 1,
                        )
                    }
                    Box(
                        Modifier.fillMaxWidth().height(HourHeight * PREVIEW_HOURS)
                            .background(if (isPicked) BolBuddyColors.AmberBg else BolBuddyColors.CardSurface)
                            .drawBehind {
                                repeat(PREVIEW_HOURS) { hour ->
                                    val y = HourHeight.toPx() * hour
                                    drawLine(BolBuddyColors.LabelRule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                                }
                                drawLine(BolBuddyColors.CardEdge, Offset.Zero, Offset(0f, size.height), 1.dp.toPx())
                            },
                    ) {
                        planned.filter { it.weekday == day.value }.forEach {
                            Block(it.minuteOfDay, it.minutes ?: USUAL_LENGTH, it.bookTitle(), it.color.copy(alpha = 0.3f), BolBuddyColors.NeutralInk)
                        }
                        if (isPicked) Block(minuteOfDay, minutes, name, color, Color.White)
                    }
                }
            }
        }
    }
}
