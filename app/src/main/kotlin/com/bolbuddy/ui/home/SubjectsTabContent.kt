package com.bolbuddy.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.TopicEntity
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * Student-first `Subjects` tab implementing clean Subject tiles (no `(EN)`/`(HI)` clutter),
 * a Maths top card linking to the dedicated Tables screen, actionable Within-Subject cards,
 * and unified Chapter Assets (Poems + Q&A + Blanks + Word Meanings + Add).
 */
@Composable
internal fun SubjectsTabContent(
    uiState: HomeUiState,
    onOpenSubject: (Long) -> Unit,
    onOpenChapter: (Long) -> Unit,
    onBackToSubjectsGrid: () -> Unit,
    onBackToSubjectChapters: () -> Unit,
    onToggleArchive: () -> Unit,
    onOpenCreateSubjectDialog: () -> Unit,
    onOpenCreateChapterDialog: (SubjectEntity) -> Unit,
    onOpenTablesScreenFromMaths: () -> Unit,
    onOpenAddMaterial: (subjectId: Long?, topicId: Long?) -> Unit,
    onPracticeChapterMix: (TopicEntity) -> Unit,
    onPracticeSubjectMix: (SubjectEntity) -> Unit,
    onPracticePoem: (PoemItemEntity) -> Unit,
    onEditPoem: (PoemItemEntity) -> Unit,
    onDeletePoem: (PoemItemEntity) -> Unit,
    onPracticeStudyType: (topicId: Long, type: StudyQuestionType?) -> Unit,
    onEditChapterQuestions: (topicId: Long) -> Unit,
    onDeleteChapter: (TopicEntity) -> Unit,
) {
    when (uiState.subjectsDrillLevel) {
        SubjectsDrillLevel.CHAPTER_DETAIL -> {
            val subject = uiState.selectedSubject
            val chapter = uiState.selectedChapter
            if (subject != null && chapter != null) {
                ChapterDetailScreenContent(
                    uiState = uiState,
                    subject = subject,
                    chapter = chapter,
                    onBack = onBackToSubjectChapters,
                    onOpenAddMaterial = { onOpenAddMaterial(subject.id, chapter.id) },
                    onPracticeAll = { onPracticeChapterMix(chapter) },
                    onPracticePoem = onPracticePoem,
                    onEditPoem = onEditPoem,
                    onDeletePoem = onDeletePoem,
                    onPracticeStudyType = onPracticeStudyType,
                    onEditChapterQuestions = onEditChapterQuestions,
                )
                return
            }
        }
        SubjectsDrillLevel.SUBJECT_CHAPTERS -> {
            val subject = uiState.selectedSubject
            if (subject != null) {
                WithinSubjectWorkbookContent(
                    uiState = uiState,
                    subject = subject,
                    onBack = onBackToSubjectsGrid,
                    onOpenCreateChapterDialog = { onOpenCreateChapterDialog(subject) },
                    onOpenTablesScreen = onOpenTablesScreenFromMaths,
                    onPracticeSubjectMix = { onPracticeSubjectMix(subject) },
                    onOpenAddMaterial = { topicId -> onOpenAddMaterial(subject.id, topicId) },
                    onOpenChapter = onOpenChapter,
                    onPracticeChapterQuiz = onPracticeChapterMix,
                    onPracticePoem = onPracticePoem,
                    onPracticeStudyType = onPracticeStudyType,
                    onDeleteChapter = onDeleteChapter,
                )
                return
            }
        }
        SubjectsDrillLevel.SUBJECTS_GRID -> Unit
    }

    SubjectsRootGridContent(
        uiState = uiState,
        onOpenSubject = onOpenSubject,
        onToggleArchive = onToggleArchive,
        onOpenCreateSubjectDialog = onOpenCreateSubjectDialog,
    )
}

@Composable
private fun SubjectsRootGridContent(
    uiState: HomeUiState,
    onOpenSubject: (Long) -> Unit,
    onToggleArchive: () -> Unit,
    onOpenCreateSubjectDialog: () -> Unit,
) {
    val visibleSubjects = if (uiState.showArchivedClasses) {
        uiState.archivedClassSubjects
    } else {
        uiState.activeClassSubjects
    }
    val archivedCount = uiState.archivedClassLabels.size

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(2) }) {
            Card(
                colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${uiState.profile?.name ?: "Learner"}'s Workbook",
                            style = MaterialTheme.typography.bodySmall,
                            color = BolBuddyColors.MutedText,
                        )
                        Text(
                            text = if (uiState.showArchivedClasses) {
                                "Other Classes"
                            } else {
                                "${uiState.activeClass} Subjects"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (archivedCount > 0) {
                            OutlinedButton(
                                onClick = onToggleArchive,
                                modifier = Modifier.testTag("subjects_archive_toggle_btn"),
                            ) {
                                Text(if (uiState.showArchivedClasses) "Back" else "Archive ($archivedCount)")
                            }
                        }
                        if (!uiState.showArchivedClasses) {
                            Button(
                                onClick = onOpenCreateSubjectDialog,
                                modifier = Modifier.testTag("add_subject_btn"),
                            ) {
                                Text("+ Subject")
                            }
                        }
                    }
                }
            }
        }

        items(visibleSubjects, key = { it.id }) { subject ->
            val style = subjectVisualStyle(subject.name)
            val chapterCount = uiState.chapters.count { it.subjectId == subject.id }
            val isMaths = ClassCatalog.isMathsSubject(subject.name)
            val mastery = computeSubjectAccuracyPercent(subject, uiState.recentSessions)
            val mediumLabel = optionalSubjectMediumLabel(subject)

            Surface(
                onClick = { onOpenSubject(subject.id) },
                shape = RoundedCornerShape(20.dp),
                color = style.containerColor,
                border = BorderStroke(1.dp, style.borderColor),
                modifier = Modifier.fillMaxWidth().testTag("subject_card_${subject.id}"),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = BolBuddyColors.CardSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, style.borderColor),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(38.dp),
                            ) {
                                Text(
                                    text = style.iconText,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        if (mastery != null) {
                            val (pillBg, pillInk) = masteryPillColors(mastery)
                            Surface(color = pillBg, shape = RoundedCornerShape(999.dp)) {
                                Text(
                                    text = "$mastery%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = pillInk,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = subject.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = BolBuddyColors.NeutralInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtitle = when {
                            isMaths -> "Tables 2–20 + $chapterCount Ch"
                            uiState.showArchivedClasses -> "${subject.classLabel} · $chapterCount Chapters"
                            mediumLabel != null -> "$chapterCount Chapters · $mediumLabel"
                            else -> "$chapterCount Chapters"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = BolBuddyColors.MutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    LinearProgressIndicator(
                        progress = { ((mastery ?: 0) / 100f).coerceIn(0f, 1f) },
                        color = style.accentColor,
                        trackColor = BolBuddyColors.CardSurface,
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WithinSubjectWorkbookContent(
    uiState: HomeUiState,
    subject: SubjectEntity,
    onBack: () -> Unit,
    onOpenCreateChapterDialog: () -> Unit,
    onOpenTablesScreen: () -> Unit,
    onPracticeSubjectMix: () -> Unit,
    onOpenAddMaterial: (topicId: Long?) -> Unit,
    onOpenChapter: (Long) -> Unit,
    onPracticeChapterQuiz: (TopicEntity) -> Unit,
    onPracticePoem: (PoemItemEntity) -> Unit,
    onPracticeStudyType: (topicId: Long, type: StudyQuestionType?) -> Unit,
    onDeleteChapter: (TopicEntity) -> Unit,
) {
    val chapters = remember(uiState.chapters, subject.id) {
        uiState.chapters.filter { it.subjectId == subject.id }
    }
    val style = subjectVisualStyle(subject.name)
    val isMaths = ClassCatalog.isMathsSubject(subject.name)
    val mastery = computeSubjectAccuracyPercent(subject, uiState.recentSessions)
    val mediumNote = optionalSubjectMediumLabel(subject)
    var chapterPendingDelete by remember { mutableStateOf<TopicEntity?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // Slim Top Nav Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("within_subject_back_btn"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Subjects")
                }
                OutlinedButton(
                    onClick = onOpenCreateChapterDialog,
                    modifier = Modifier.testTag("new_chapter_btn"),
                ) {
                    Text("+ New Chapter")
                }
            }
        }

        // Top Card: Universal Tables (for Maths) OR Actionable Subject Workbook Banner
        if (isMaths) {
            item {
                Surface(
                    onClick = onOpenTablesScreen,
                    shape = RoundedCornerShape(20.dp),
                    color = style.containerColor,
                    border = BorderStroke(1.5.dp, style.borderColor),
                    modifier = Modifier.fillMaxWidth().testTag("maths_tables_top_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Surface(
                                    color = BolBuddyColors.CardSurface,
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(42.dp)) {
                                        Text("\uD83C\uDFB2", style = MaterialTheme.typography.titleLarge)
                                    }
                                }
                                Column {
                                    Text(
                                        text = "Multiplication Tables (2–20)",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "For all classes · Say in order or dodging",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = BolBuddyColors.MutedText,
                                    )
                                }
                            }
                            Surface(
                                color = BolBuddyColors.PrimaryBlue,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    text = "Open →",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${uiState.masteredTableNumbers.size} tables mastered",
                                style = MaterialTheme.typography.bodySmall,
                                color = BolBuddyColors.MutedText,
                            )
                            val best = uiState.tablesBestAccuracyPercent
                            if (best > 0) {
                                val (pillBg, pillInk) = masteryPillColors(best)
                                Surface(color = pillBg, shape = RoundedCornerShape(999.dp)) {
                                    Text(
                                        text = "Best $best%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = pillInk,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            item {
                val totalSavedItems = chapters.sumOf { ch ->
                    uiState.poems.count { it.topicId == ch.id } +
                        uiState.studyQuestions.count { it.topicId == ch.id }
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = style.containerColor,
                    border = BorderStroke(1.dp, style.borderColor),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Surface(
                                    color = BolBuddyColors.CardSurface,
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(42.dp)) {
                                        Text(
                                            text = style.iconText,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = subject.name,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        if (mediumNote != null) {
                                            Surface(
                                                color = BolBuddyColors.CardSurface,
                                                shape = RoundedCornerShape(999.dp),
                                            ) {
                                                Text(
                                                    text = mediumNote,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = BolBuddyColors.MutedText,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "${chapters.size} Chapters · $totalSavedItems saved items",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = BolBuddyColors.MutedText,
                                    )
                                }
                            }
                            if (mastery != null) {
                                val (pillBg, pillInk) = masteryPillColors(mastery)
                                Surface(color = pillBg, shape = RoundedCornerShape(999.dp)) {
                                    Text(
                                        text = "$mastery%",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = pillInk,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Button(
                                onClick = onPracticeSubjectMix,
                                enabled = totalSavedItems > 0,
                                modifier = Modifier.weight(1f).testTag("subject_practice_mix_btn"),
                            ) {
                                Text("\u26A1 Practice Mix")
                            }
                            OutlinedButton(
                                onClick = { onOpenAddMaterial(chapters.firstOrNull()?.id) },
                                modifier = Modifier.weight(1f).testTag("subject_scan_dictate_btn"),
                            ) {
                                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan / Dictate")
                            }
                        }
                    }
                }
            }
        }

        // Chapters Heading
        item {
            Text(
                text = if (isMaths) {
                    "${subject.classLabel.uppercase()} MATHS CHAPTERS (${chapters.size})"
                } else {
                    "CHAPTERS (${chapters.size})"
                },
                style = MaterialTheme.typography.labelLarge,
                color = BolBuddyColors.MutedText,
                fontWeight = FontWeight.Bold,
            )
        }

        if (chapters.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(20.dp).fillMaxWidth(),
                    ) {
                        Text(
                            text = if (isMaths) {
                                "No extra ${subject.classLabel} Maths chapters yet. Practice Multiplication Tables above or add word problems!"
                            } else {
                                "No chapters yet in ${subject.name}."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = BolBuddyColors.MutedText,
                        )
                        Button(onClick = { onOpenAddMaterial(null) }) {
                            Text("+ Add First Material")
                        }
                    }
                }
            }
        } else {
            items(chapters, key = { it.id }) { chapter ->
                val chPoems = uiState.poems.filter { it.topicId == chapter.id }
                val chQuestions = uiState.studyQuestions.filter { it.topicId == chapter.id }
                val qaCount = chQuestions.count { it.questionType == StudyQuestionType.QA.name }
                val blankCount = chQuestions.count { it.questionType == StudyQuestionType.FILL_BLANK.name }
                val meaningCount = chQuestions.count { it.questionType == StudyQuestionType.WORD_MEANING.name }
                val hasContent = chPoems.isNotEmpty() || chQuestions.isNotEmpty()
                val chMastery = computeChapterAccuracyPercent(chapter, uiState.recentSessions)

                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().testTag("subject_chapter_card_${chapter.id}"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                if (chMastery != null) {
                                    val (pillBg, pillInk) = masteryPillColors(chMastery)
                                    Surface(color = pillBg, shape = RoundedCornerShape(999.dp)) {
                                        Text(
                                            text = "$chMastery%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = pillInk,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                }
                                Text(
                                    text = chapter.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { chapterPendingDelete = chapter }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Delete Chapter")
                                }
                                if (hasContent) {
                                    Surface(
                                        onClick = { onPracticeChapterQuiz(chapter) },
                                        color = BolBuddyColors.GreenBg,
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                tint = BolBuddyColors.GreenInk,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = "Quiz",
                                                color = BolBuddyColors.GreenInk,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Inline 1-tap asset pills directly on chapter card
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            chPoems.forEach { poem ->
                                ChapterAssetChip(
                                    label = "\uD83C\uDFA4 ${poem.title}",
                                    onClick = { onPracticePoem(poem) },
                                )
                            }
                            if (qaCount > 0) {
                                ChapterAssetChip(
                                    label = "\u2753 Q&A · $qaCount",
                                    onClick = { onPracticeStudyType(chapter.id, StudyQuestionType.QA) },
                                )
                            }
                            if (blankCount > 0) {
                                ChapterAssetChip(
                                    label = "\u270F\uFE0F Blanks · $blankCount",
                                    onClick = { onPracticeStudyType(chapter.id, StudyQuestionType.FILL_BLANK) },
                                )
                            }
                            if (meaningCount > 0) {
                                ChapterAssetChip(
                                    label = "\uD83D\uDD24 Meanings · $meaningCount",
                                    onClick = { onPracticeStudyType(chapter.id, StudyQuestionType.WORD_MEANING) },
                                )
                            }
                            Surface(
                                onClick = { onOpenAddMaterial(chapter.id) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, BolBuddyColors.PrimaryBlue),
                                color = Color.Transparent,
                            ) {
                                Text(
                                    text = "+ Add",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = BolBuddyColors.PrimaryBlue,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                            TextButton(
                                onClick = { onOpenChapter(chapter.id) },
                                modifier = Modifier.testTag("view_all_chapter_${chapter.id}"),
                            ) {
                                Text("View all →")
                            }
                        }
                    }
                }
            }
        }
    }

    chapterPendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = { chapterPendingDelete = null },
            title = { Text("Delete Chapter?") },
            text = { Text("Removes \"${pending.title}\" and its saved study items from ${subject.name}.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteChapter(pending)
                        chapterPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BolBuddyColors.RedAccent),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { chapterPendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ChapterAssetChip(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = BolBuddyColors.PageBackground,
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = BolBuddyColors.NeutralInk,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun ChapterDetailScreenContent(
    uiState: HomeUiState,
    subject: SubjectEntity,
    chapter: TopicEntity,
    onBack: () -> Unit,
    onOpenAddMaterial: () -> Unit,
    onPracticeAll: () -> Unit,
    onPracticePoem: (PoemItemEntity) -> Unit,
    onEditPoem: (PoemItemEntity) -> Unit,
    onDeletePoem: (PoemItemEntity) -> Unit,
    onPracticeStudyType: (topicId: Long, type: StudyQuestionType?) -> Unit,
    onEditChapterQuestions: (topicId: Long) -> Unit,
) {
    val chPoems = uiState.poems.filter { it.topicId == chapter.id }
    val chQuestions = uiState.studyQuestions.filter { it.topicId == chapter.id }
    val groupedTypes = StudyQuestionType.entries.mapNotNull { type ->
        val items = chQuestions.filter { it.questionType == type.name }
        if (items.isEmpty()) null else type to items
    }
    val style = subjectVisualStyle(subject.name)
    var poemPendingDelete by remember { mutableStateOf<PoemItemEntity?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(subject.name)
                }
                Button(onClick = onOpenAddMaterial) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Item")
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = style.containerColor,
                border = BorderStroke(1.dp, style.borderColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${style.iconText} ${subject.name}",
                            style = MaterialTheme.typography.labelLarge,
                            color = BolBuddyColors.MutedText,
                        )
                        Text(
                            text = chapter.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (chPoems.isNotEmpty() || chQuestions.isNotEmpty()) {
                        Button(onClick = onPracticeAll) {
                            Text("\u25B6 Practice All")
                        }
                    }
                }
            }
        }

        if (chPoems.isEmpty() && chQuestions.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Nothing saved inside this chapter yet. Tap + Add below to scan textbook pages, paste notes, or dictate Q&A by voice!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BolBuddyColors.MutedText,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        items(chPoems, key = { "poem_${it.id}" }) { poem ->
            val lineCount = poem.bodyText.lines().count { it.isNotBlank() }
            Card(
                colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "\uD83C\uDFA4 Poem · $lineCount lines",
                                style = MaterialTheme.typography.labelMedium,
                                color = BolBuddyColors.PrimaryBlue,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(poem.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Row {
                            IconButton(onClick = { onEditPoem(poem) }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit Poem")
                            }
                            IconButton(onClick = { poemPendingDelete = poem }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete Poem")
                            }
                        }
                    }
                    Button(onClick = { onPracticePoem(poem) }, modifier = Modifier.fillMaxWidth()) {
                        Text("\u25B6 Recite Poem")
                    }
                }
            }
        }

        items(groupedTypes, key = { "type_${it.first.name}" }) { (type, items) ->
            val preview = items.firstOrNull()?.let { "${it.promptText} → ${it.answerText}" }.orEmpty()
            Card(
                colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${type.shortLabel} (${items.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        OutlinedButton(onClick = { onEditChapterQuestions(chapter.id) }) {
                            Text("Edit")
                        }
                    }
                    if (preview.isNotBlank()) {
                        Text(
                            text = preview,
                            style = MaterialTheme.typography.bodySmall,
                            color = BolBuddyColors.MutedText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = { onPracticeStudyType(chapter.id, type) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("\u25B6 Practice ${type.shortLabel}")
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onOpenAddMaterial,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("+ Scan Camera, Pick Image, Paste or Voice Dictate")
            }
        }
    }

    poemPendingDelete?.let { poem ->
        AlertDialog(
            onDismissRequest = { poemPendingDelete = null },
            title = { Text("Delete Poem?") },
            text = { Text("Remove \"${poem.title}\" from ${chapter.title}?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePoem(poem)
                        poemPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BolBuddyColors.RedAccent),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { poemPendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}
