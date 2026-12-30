package com.bolbuddy.ui.add

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.domain.LessonItem
import com.bolbuddy.core.domain.LessonSorter
import com.bolbuddy.core.domain.PlanTarget
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.CardShape
import com.bolbuddy.ui.components.ConfirmDelete
import com.bolbuddy.ui.components.Dropdown
import com.bolbuddy.ui.components.GoldButton
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.home.CreateChapterDialog
import com.bolbuddy.ui.home.nameInBook
import com.bolbuddy.ui.home.subjectTitle
import com.bolbuddy.ui.plan.LessonKinds
import com.bolbuddy.ui.plan.kindTitle
import com.bolbuddy.ui.practice.TextLink
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * "Is this right?": what Mithu found, each kind in its own form. Tapping anything changes it, and the heading of a group
 * is the list to choose another kind from. Nothing is saved before the button is tapped.
 */
@Composable
fun LessonScreen(
    uiState: LessonUiState,
    onChangeKind: (part: Int, kind: String) -> Unit,
    onChange: (id: Int, prompt: String, answer: String) -> Unit,
    onRemove: (id: Int) -> Unit,
    onUseLeftOut: () -> Unit,
    onChoosePlace: (LessonPlace, newChapterTitle: String) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    ttsEngine: TtsEngine? = null,
) {
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var isLeaving by rememberSaveable { mutableStateOf(false) }
    val leave = { if (uiState.hasChanges) isLeaving = true else onBack() }
    BackHandler(onBack = leave)

    val isEmpty = !uiState.isLoading && uiState.parts.isEmpty()
    val title = stringResource(
        when {
            uiState.isSaved -> R.string.lesson_change_title
            isEmpty -> R.string.lesson_empty_title
            uiState.isUnsure -> R.string.lesson_unsure_title
            else -> R.string.lesson_title
        },
    )
    val help = stringResource(
        when {
            isEmpty && !uiState.isSaved -> R.string.lesson_empty_help
            uiState.isUnsure -> R.string.lesson_unsure_help
            else -> R.string.lesson_help
        },
    )
    Column(Modifier.fillMaxSize().background(BolBuddyColors.PageBackground).navigationBarsPadding().imePadding()) {
        PageHeader(title, help, "$title. $help", rememberPageReader(ttsEngine), leave, color = BolBuddyColors.NeutralInk)
        if (uiState.isLoading) return@Column
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            uiState.parts.forEachIndexed { index, part ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("lesson_part_$index")) {
                    Dropdown(
                        label = stringResource(R.string.lesson_kind),
                        chosen = part.kind,
                        // A saved poem and saved questions are kept apart, so one cannot turn into the other.
                        options = LessonKinds.filter { !uiState.isSaved || (it == PlanTarget.POEM) == part.isPoem },
                        name = { kindTitle(it) },
                        onChoose = {
                            editing = null
                            onChangeKind(index, it)
                        },
                        modifier = Modifier.testTag("lesson_kind_$index"),
                        color = if (part.isUnsure) BolBuddyColors.StarGold else BolBuddyColors.SoftBlueBg,
                    )
                    Entries(part, editing, onEdit = { editing = it }, onChange = onChange) { entry ->
                        EntryForm(
                            part = part,
                            entry = entry,
                            canRemove = !(uiState.isSaved && part.isPoem),
                            onDone = { prompt, answer ->
                                editing = null
                                onChange(entry.id, prompt, answer)
                            },
                            onRemove = {
                                editing = null
                                onRemove(entry.id)
                            },
                        )
                    }
                }
            }
            LeftOut(uiState.leftOut, isEmpty, onUseLeftOut)
        }
        if (if (uiState.isSaved) uiState.hasChanges else !isEmpty) SaveBar(uiState, onChoosePlace, onSave)
    }

    if (isLeaving) {
        ConfirmDelete(
            title = stringResource(R.string.lesson_leave_title),
            consequence = stringResource(R.string.lesson_leave_text),
            onDismiss = { isLeaving = false },
            yes = stringResource(R.string.lesson_leave_yes),
            onDelete = onBack,
        )
    }
}

/** The entries in the form a child knows from the book. The one being edited turns into [form]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Entries(
    part: LessonPart,
    editing: Int?,
    onEdit: (Int) -> Unit,
    onChange: (id: Int, prompt: String, answer: String) -> Unit,
    form: @Composable (LessonEntry) -> Unit,
) {
    fun Modifier.opens(entry: LessonEntry) =
        clip(CardShape).clickable(role = Role.Button) { onEdit(entry.id) }.testTag("lesson_entry_${entry.id}")

    val card = Modifier.fillMaxWidth().raised(CardShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge)
    when (if (part.isPoem) null else StudyQuestionType.fromStorage(part.kind)) {
        StudyQuestionType.DICTATION -> {
            part.entries.filter { it.id == editing }.forEach { form(it) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                part.entries.filter { it.id != editing }.forEach { entry ->
                    Text(
                        text = entry.prompt,
                        style = MaterialTheme.typography.titleMedium,
                        color = BolBuddyColors.NeutralInk,
                        modifier = Modifier.raised(CardShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge, depth = 3.dp).opens(entry)
                            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
        }
        StudyQuestionType.WORD_MEANING -> Column(card) {
            part.entries.forEachIndexed { index, entry ->
                if (index > 0) HorizontalDivider(color = BolBuddyColors.LabelRule, modifier = Modifier.padding(horizontal = 16.dp))
                if (entry.id == editing) {
                    form(entry)
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().opens(entry).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(entry.prompt, style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.NeutralInk, modifier = Modifier.weight(2f))
                        Column(Modifier.weight(3f)) { AnswerOrMissing(part, entry, R.string.lesson_no_meaning) }
                    }
                }
            }
        }
        else -> part.entries.forEach { entry ->
            if (entry.id == editing) {
                form(entry)
                return@forEach
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = card.opens(entry).heightIn(min = 56.dp).padding(16.dp)) {
                when (part.kind) {
                    PlanTarget.POEM -> {
                        Text(entry.answer, style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.NeutralInk, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        Text(entry.prompt, style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.NeutralInk, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                    StudyQuestionType.FILL_BLANK.name -> if (part.lacksGap(entry)) {
                        Missing(R.string.lesson_no_gap)
                        GapChoices(entry.prompt) { choice -> onChange(entry.id, choice.prompt, choice.answer) }
                    } else {
                        Text(filledIn(entry), style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.NeutralInk)
                        if (part.lacksAnswer(entry)) Missing(R.string.lesson_no_word)
                    }
                    else -> {
                        Text(entry.prompt, style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.NeutralInk)
                        AnswerOrMissing(part, entry, R.string.lesson_no_answer)
                    }
                }
            }
        }
    }
}

/** The sentence as it is when the blank is filled, with the missing word marked. */
private fun filledIn(entry: LessonEntry) = buildAnnotatedString {
    val gap = entry.prompt.indexOf(LessonSorter.GAP)
    val word = SpanStyle(background = BolBuddyColors.GreenBg, color = BolBuddyColors.GreenInk, fontWeight = FontWeight.SemiBold)
    when {
        entry.answer.isBlank() -> append(entry.prompt)
        gap < 0 -> {
            append(entry.prompt + " ")
            withStyle(word) { append(" ${entry.answer} ") }
        }
        else -> {
            append(entry.prompt.substring(0, gap))
            withStyle(word) { append(" ${entry.answer} ") }
            append(entry.prompt.substring(gap + LessonSorter.GAP.length))
        }
    }
}

@Composable
private fun AnswerOrMissing(part: LessonPart, entry: LessonEntry, missing: Int) {
    if (part.lacksAnswer(entry)) {
        Missing(missing)
    } else {
        Text(entry.answer, style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.NeutralInk)
    }
}

/** The words of a sentence whose gap is not known. The one tapped becomes the gap, and the missing word. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GapChoices(sentence: String, onChoose: (LessonItem) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LessonSorter.gapChoices(sentence).forEachIndexed { index, choice ->
            Text(
                text = choice.answer,
                style = MaterialTheme.typography.titleMedium,
                color = BolBuddyColors.NeutralInk,
                modifier = Modifier.raised(CardShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge, depth = 3.dp).clip(CardShape)
                    .clickable(role = Role.Button) { onChoose(choice) }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("gap_choice_$index"),
            )
        }
    }
}

/** What is still to be done before this can be saved. */
@Composable
private fun Missing(@StringRes text: Int) = Text(
    text = stringResource(text),
    style = MaterialTheme.typography.bodyLarge,
    color = BolBuddyColors.AmberInk,
    modifier = Modifier.background(BolBuddyColors.AmberBg, CardShape).padding(horizontal = 10.dp, vertical = 4.dp),
)

@Composable
private fun EntryForm(part: LessonPart, entry: LessonEntry, canRemove: Boolean, onDone: (String, String) -> Unit, onRemove: () -> Unit) {
    var prompt by rememberSaveable(entry.id) { mutableStateOf(entry.prompt) }
    var answer by rememberSaveable(entry.id) { mutableStateOf(entry.answer) }
    val type = if (part.isPoem) null else StudyQuestionType.fromStorage(part.kind)
    val (promptLabel, answerLabel) = when (type) {
        null -> R.string.lesson_poem to R.string.lesson_poem_title
        StudyQuestionType.QA -> R.string.lesson_question to R.string.lesson_answer
        StudyQuestionType.FILL_BLANK -> R.string.lesson_sentence to R.string.lesson_missing_word
        StudyQuestionType.WORD_MEANING -> R.string.lesson_word to R.string.lesson_meaning
        StudyQuestionType.DICTATION -> R.string.lesson_word to null
    }

    @Composable
    fun Field(label: Int, value: String, tag: String, onChange: (String) -> Unit) = OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        shape = CardShape,
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().raised(CardShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge).padding(14.dp),
    ) {
        Field(promptLabel, prompt, "edit_prompt") { prompt = it }
        answerLabel?.let { label -> Field(label, answer, "edit_answer") { answer = it } }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (canRemove) PlainButton(stringResource(R.string.lesson_remove), onRemove, Modifier.weight(1f).testTag("edit_remove"))
            GoldButton(stringResource(R.string.lesson_done), { onDone(prompt, answer) }, Modifier.weight(1f).testTag("edit_done"))
        }
    }
}

/** Nothing on a page disappears silently: what was not used can be looked at, and used after all. */
@Composable
private fun LeftOut(lines: List<String>, isOpenAtOnce: Boolean, onUse: () -> Unit) {
    if (lines.isEmpty()) return
    var isOpen by rememberSaveable { mutableStateOf(isOpenAtOnce) }
    Column(Modifier.fillMaxWidth().background(BolBuddyColors.CardSurface, CardShape).padding(horizontal = 12.dp, vertical = 4.dp)) {
        TextLink(
            text = pluralStringResource(R.plurals.lesson_left_out, lines.size, lines.size),
            onClick = { isOpen = !isOpen },
            modifier = Modifier.testTag("lesson_left_out"),
            icon = if (isOpen) R.drawable.ic_up else R.drawable.ic_down,
        )
        if (isOpen) {
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = BolBuddyColors.MutedText, modifier = Modifier.padding(6.dp)) }
            TextLink(stringResource(R.string.lesson_use_left_out), onUse, Modifier.testTag("lesson_use_left_out"), icon = R.drawable.ic_plus)
        }
    }
}

@Composable
private fun SaveBar(uiState: LessonUiState, onChoosePlace: (LessonPlace, String) -> Unit, onSave: () -> Unit) {
    var placeToName by rememberSaveable { mutableStateOf<Int?>(null) }
    var isPlaceMissing by rememberSaveable { mutableStateOf(false) }
    val ready = uiState.readyCount
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.background(BolBuddyColors.CardSurface).padding(16.dp),
    ) {
        val note = when {
            uiState.couldNotSave -> stringResource(R.string.lesson_not_saved)
            isPlaceMissing && uiState.place == null -> stringResource(R.string.lesson_choose_place)
            uiState.incompleteCount > 0 -> pluralStringResource(R.plurals.lesson_incomplete, uiState.incompleteCount, uiState.incompleteCount)
            else -> null
        }
        if (note != null) {
            Text(note, style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.AmberInk, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("lesson_note"))
        }
        if (!uiState.isSaved || uiState.place == null) {
            Dropdown(
                label = stringResource(R.string.lesson_place),
                chosen = uiState.place,
                options = uiState.places,
                name = { place ->
                    if (place == null) return@Dropdown stringResource(R.string.lesson_place)
                    val book = nameInBook(place.chapter?.bookTitle ?: place.book?.title.orEmpty(), subjectTitle(place.subject.name))
                    val chapter = when {
                        place.chapter != null -> place.chapter.title
                        place == uiState.place -> uiState.newChapterTitle
                        else -> stringResource(R.string.lesson_new_chapter)
                    }
                    stringResource(R.string.lesson_in_chapter, book, chapter)
                },
                onChoose = { place -> if (place?.chapter == null) placeToName = place?.let(uiState.places::indexOf) else onChoosePlace(place, "") },
                modifier = Modifier.testTag("lesson_place"),
                color = if (uiState.place == null) BolBuddyColors.AmberBg else BolBuddyColors.PageBackground,
            )
        }
        if (uiState.isSaved || ready > 0) {
            GoldButton(
                text = when {
                    uiState.isSaved -> stringResource(R.string.lesson_save_changes)
                    uiState.incompleteCount > 0 -> stringResource(R.string.lesson_save_some, ready)
                    ready == 1 -> stringResource(R.string.lesson_save_one)
                    else -> stringResource(R.string.lesson_save_all, ready)
                },
                onClick = { if (uiState.place == null) isPlaceMissing = true else onSave() },
                modifier = Modifier.fillMaxWidth().testTag("lesson_save"),
            )
        }
    }
    placeToName?.let(uiState.places::getOrNull)?.let { place ->
        CreateChapterDialog(
            subjectName = place.subject.name,
            onDismiss = { placeToName = null },
            onConfirm = { name ->
                placeToName = null
                onChoosePlace(place, name)
            },
        )
    }
}
