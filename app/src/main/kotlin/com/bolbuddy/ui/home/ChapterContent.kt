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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.Image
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
private val BubbleShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp)
private val MithuWidth = 66.dp
private val MithuHeight = 79.dp

/** The bubble sits a little higher than Mithu's feet, beside his beak. */
private val BubbleLift = 18.dp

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
    val activities = activities(questionGroups.orEmpty(), poems.orEmpty(), onPractise, onPractisePoem)
    val learnTitle = stringResource(R.string.learn_title)
    Column(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxWidth().notebookHeader(style.cover, style.ruling)) {
        PageHeader(
            title = chapter.title,
            subtitle = number?.let { stringResource(R.string.chapter_subtitle, subjectName, it) } ?: subjectName,
            pageText = when {
                !isLoaded -> null
                activities.isEmpty() -> stringResource(R.string.chapter_empty)
                else -> {
                    val kinds = (listOf(learnTitle) + activities.map { it.spokenKind }).distinct()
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
                if (activities.isNotEmpty()) {
                    LearnBubble(onLearn)
                    Text(
                        text = stringResource(R.string.chapter_practise),
                        style = MaterialTheme.typography.titleMedium,
                        color = BolBuddyColors.MutedText,
                        modifier = Modifier.semantics { heading() },
                    )
                }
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
    onPractise: (StudyQuestionType) -> Unit,
    onPractisePoem: (PoemItemEntity) -> Unit,
): List<Activity> {
    if (groups.isEmpty() && poems.isEmpty()) return emptyList()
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
    return questions + poems.map { (poem, lastPercent) ->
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

/** Mithu offers to read the chapter first. A speech bubble, not a card, so it is never taken for one more practice. */
@Composable
private fun LearnBubble(onLearn: () -> Unit) {
    val spoken = stringResource(R.string.learn_title) + ". " + stringResource(R.string.learn_detail)
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(BubbleShape)
            .clickable(role = Role.Button, onClick = onLearn)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick { onLearn(); true }
            }
            .testTag("learn_with_mithu"),
    ) {
        Image(painterResource(R.drawable.mithu_talk), contentDescription = null, modifier = Modifier.size(MithuWidth, MithuHeight))
        Box(Modifier.weight(1f).padding(bottom = BubbleLift)) {
            // The tail points at Mithu, so the words are his.
            Box(
                Modifier.align(Alignment.BottomStart).offset(x = (-7).dp, y = (-12).dp).size(16.dp).rotate(45f)
                    .background(BolBuddyColors.StarGold, RoundedCornerShape(3.dp)),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().raised(BubbleShape, BolBuddyColors.StarGold, BolBuddyColors.GoldEdge)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(stringResource(R.string.learn_ask), style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.NeutralInk)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.learn_only_listen),
                        style = MaterialTheme.typography.bodyMedium,
                        color = BolBuddyColors.NeutralInk,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.heightIn(min = 44.dp).background(BolBuddyColors.NeutralInk, RoundedCornerShape(22.dp))
                            .padding(start = 12.dp, end = 16.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_play), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.learn_listen), style = MaterialTheme.typography.titleSmall, color = Color.White)
                    }
                }
            }
        }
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
