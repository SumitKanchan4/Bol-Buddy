package com.bolbuddy.ui.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.Chapter
import com.bolbuddy.core.data.ChapterSummary
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.PoemWithScore
import com.bolbuddy.core.data.QuestionGroup
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.ui.components.AddButton
import com.bolbuddy.ui.components.AddButtonSpace
import com.bolbuddy.ui.components.ConfirmDelete
import com.bolbuddy.ui.components.MenuButton
import com.bolbuddy.ui.components.MenuChoice
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PageReader
import com.bolbuddy.ui.components.PlainButton
import com.bolbuddy.ui.components.notebookHeader
import com.bolbuddy.ui.components.raised
import com.bolbuddy.ui.components.spokenList
import com.bolbuddy.ui.theme.BolBuddyColors

private val ActivityShape = RoundedCornerShape(16.dp)
private val ActivityMinHeight = 76.dp
private val ActivityIconSize = 54.dp

/** One way to learn or practise a chapter. */
private data class Activity(
    val title: String,
    /** The kind of practice, as Mithu says it. */
    val spokenKind: String,
    val detail: String,
    val score: String,
    @DrawableRes val icon: Int,
    val color: Color,
    val tag: String,
    val onStart: () -> Unit,
)

/** What a parent can change in a chapter, behind the menu at the top. */
internal class ChapterEditing(
    val onEditQuestions: () -> Unit = {},
    val onEditPoem: (PoemItemEntity) -> Unit = {},
    val onDeletePoem: (PoemItemEntity) -> Unit = {},
    val onDeleteChapter: () -> Unit = {},
    /** The other chapters of the same book. */
    val otherTitles: List<String> = emptyList(),
    val onRename: (title: String) -> Unit = {},
)

/** One chapter: every way to practise what is saved in it, each with the last result. */
@Composable
internal fun ChapterContent(
    subject: SubjectEntity,
    chapter: Chapter,
    /** Its place in the book, or `null` until the book is read. */
    number: Int?,
    summary: ChapterSummary?,
    questionGroups: List<QuestionGroup>?,
    poems: List<PoemWithScore>?,
    reader: PageReader,
    onBack: () -> Unit,
    onLearn: () -> Unit,
    onPractise: (StudyQuestionType) -> Unit,
    onPractisePoem: (PoemItemEntity) -> Unit,
    onAddMore: () -> Unit,
    onPlan: () -> Unit,
    editing: ChapterEditing,
    modifier: Modifier = Modifier,
) {
    val style = subjectVisualStyle(subject.name)
    val subjectName = chapter.bookTitle.ifEmpty { subjectTitle(subject.name) }
    val isLoaded = questionGroups != null && poems != null
    val activities = activities(questionGroups.orEmpty(), poems.orEmpty(), onLearn, onPractise, onPractisePoem)
    Column(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxWidth().notebookHeader(style.cover, style.ruling)) {
        PageHeader(
            title = chapter.title,
            subtitle = number?.let { stringResource(R.string.chapter_subtitle, subjectName, it) } ?: subjectName,
            pageText = when {
                !isLoaded -> null
                activities.isEmpty() -> stringResource(R.string.chapter_empty)
                else -> {
                    val kinds = activities.map { it.spokenKind }.distinct()
                    stringResource(R.string.chapter_read, spokenList(kinds))
                }
            },
            reader = reader,
            onBack = onBack,
            menu = { if (isLoaded) ChapterMenu(chapter, questionGroups.orEmpty().isNotEmpty(), poems.orEmpty().map { it.poem }, editing) },
        )
        if (summary != null) PracticeStatus(summary.learntPercent, summary.practiceCount, summary.lastPractisedAtEpochMs)
        }
        if (!isLoaded) return@Column
        Box(modifier = Modifier.weight(1f)) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = AddButtonSpace),
            ) {
                activities.forEach { ActivityCard(it) }
                if (activities.isEmpty()) {
                    Text(
                        text = stringResource(R.string.chapter_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = BolBuddyColors.MutedText,
                    )
                } else {
                    PlainButton(
                        text = stringResource(R.string.chapter_plan),
                        onClick = onPlan,
                        icon = R.drawable.ic_plan,
                        modifier = Modifier.fillMaxWidth().testTag("chapter_plan_button"),
                    )
                }
            }
            AddButton(
                text = stringResource(if (activities.isEmpty()) R.string.chapter_add_first else R.string.chapter_add),
                onAdd = onAddMore,
                modifier = Modifier.testTag("chapter_add_button"),
            )
        }
    }
}

@Composable
private fun activities(
    groups: List<QuestionGroup>,
    poems: List<PoemWithScore>,
    onLearn: () -> Unit,
    onPractise: (StudyQuestionType) -> Unit,
    onPractisePoem: (PoemItemEntity) -> Unit,
): List<Activity> {
    if (groups.isEmpty() && poems.isEmpty()) return emptyList()
    val learnTitle = stringResource(R.string.learn_title)
    val learn = Activity(
        title = learnTitle,
        spokenKind = learnTitle,
        detail = stringResource(R.string.learn_detail),
        score = "",
        icon = R.drawable.ic_speak,
        color = BolBuddyColors.PrimaryBlue,
        tag = "learn_with_mithu",
        onStart = onLearn,
    )
    val new = stringResource(R.string.home_lesson_new)
    val questions = StudyQuestionType.entries.mapNotNull { type ->
        val group = groups.firstOrNull { it.questionType == type.name } ?: return@mapNotNull null
        val title = stringResource(type.titleRes)
        val match = group.averageMatchPercent
        Activity(
            title = title,
            spokenKind = title,
            detail = pluralStringResource(
                when (type) {
                    StudyQuestionType.WORD_MEANING -> R.plurals.chapter_words
                    StudyQuestionType.DICTATION -> R.plurals.home_dictation
                    else -> R.plurals.chapter_to_say
                },
                group.itemCount,
                group.itemCount,
            ),
            score = when {
                group.triedCount == 0 || match == null -> new
                // Only long answers can be nearly right.
                type == StudyQuestionType.QA -> stringResource(R.string.chapter_match, match)
                else -> stringResource(R.string.chapter_right, group.learntCount)
            },
            icon = type.icon,
            color = type.color,
            tag = "practise_${type.name.lowercase()}",
            onStart = { onPractise(type) },
        )
    }
    return listOf(learn) + questions + poems.map { (poem, lastPercent) ->
        val lines = poem.bodyText.lines().count { it.isNotBlank() }
        Activity(
            title = poem.title,
            spokenKind = stringResource(R.string.chapter_poem),
            detail = pluralStringResource(R.plurals.chapter_poem_lines, lines, lines),
            score = lastPercent?.let { stringResource(R.string.home_last_score, it) } ?: new,
            icon = R.drawable.ic_poem,
            color = BolBuddyColors.CoverOther,
            tag = "practise_poem_${poem.id}",
            onStart = { onPractisePoem(poem) },
        )
    }
}

@Composable
private fun ActivityCard(activity: Activity) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(activity.tag)
            .raised(ActivityShape, BolBuddyColors.CardSurface, BolBuddyColors.CardEdge)
            .clip(ActivityShape)
            .clickable(onClick = activity.onStart)
            .heightIn(min = ActivityMinHeight)
            .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(ActivityIconSize).background(activity.color, RoundedCornerShape(14.dp)),
        ) {
            Icon(painterResource(activity.icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(activity.title, style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.NeutralInk)
            Text(activity.detail, style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.MutedText)
        }
        Text(
            text = activity.score,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = BolBuddyColors.NeutralInk,
        )
    }
}

@Composable
private fun ChapterMenu(chapter: Chapter, hasQuestions: Boolean, poems: List<PoemItemEntity>, editing: ChapterEditing) {
    var poemToDelete by remember { mutableStateOf<PoemItemEntity?>(null) }
    var isRenaming by remember { mutableStateOf(false) }
    var isDeletingChapter by remember { mutableStateOf(false) }
    MenuButton(
        description = stringResource(R.string.chapter_menu),
        tag = "chapter_menu",
        choices = buildList {
            if (hasQuestions) add(MenuChoice(stringResource(R.string.chapter_edit_questions), "edit_questions", editing.onEditQuestions))
            poems.forEach { poem ->
                add(MenuChoice(stringResource(R.string.chapter_edit_poem, poem.title), "edit_poem_${poem.id}") { editing.onEditPoem(poem) })
                add(MenuChoice(stringResource(R.string.chapter_delete_poem, poem.title), "delete_poem_${poem.id}") { poemToDelete = poem })
            }
            add(MenuChoice(stringResource(R.string.book_rename), "rename_chapter") { isRenaming = true })
            add(MenuChoice(stringResource(R.string.chapter_delete), "delete_chapter") { isDeletingChapter = true })
        },
    )
    if (isRenaming) {
        RenameDialog(stringResource(R.string.new_chapter_name), chapter.title, editing.otherTitles, onDismiss = { isRenaming = false }) { title ->
            isRenaming = false
            editing.onRename(title)
        }
    }
    poemToDelete?.let { poem ->
        ConfirmDelete(stringResource(R.string.delete_title, poem.title), stringResource(R.string.delete_poem_text), onDismiss = { poemToDelete = null }) {
            editing.onDeletePoem(poem)
        }
    }
    if (isDeletingChapter) {
        ConfirmDelete(stringResource(R.string.delete_title, chapter.title), stringResource(R.string.delete_chapter_text), onDismiss = { isDeletingChapter = false }) {
            editing.onDeleteChapter()
        }
    }
}
