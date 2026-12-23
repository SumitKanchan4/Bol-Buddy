package com.bolbuddy.ui.practice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolbuddy.core.domain.MistakeSpeechFormatter
import com.bolbuddy.core.domain.MistakeType
import com.bolbuddy.core.domain.PoemSessionSummary
import com.bolbuddy.core.domain.RandomTableQuizSummary
import com.bolbuddy.core.domain.SpokenMistakeCue
import com.bolbuddy.core.domain.StickerProgress
import com.bolbuddy.core.domain.StudyQuizSummary
import com.bolbuddy.core.domain.TableSessionSummary
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shared summary line/step mistake display item for Table, Poem, and Study summaries.
 */
data class SummaryMistakeItem(
    val expectedText: String,
    val heardText: String,
    val type: MistakeType,
    val spokenCue: SpokenMistakeCue? = null,
)

/**
 * End-of-session review screen displaying total Red count, earned stars,
 * optional sticker progress, spoken mistake playback, and every missed step.
 */
@Composable
fun SessionSummaryScreen(
    summary: TableSessionSummary,
    onPracticeAgain: () -> Unit,
    onBackHome: () -> Unit,
    ttsEngine: TtsEngine? = null,
    autoReadMistakes: Boolean = false,
    stickerProgress: StickerProgress? = null,
    onHearMistakesOverride: (() -> Unit)? = null,
) {
    PracticeSummaryContent(
        headerTitle = "Table of ${summary.tableNumber} Summary",
        starsEarned = summary.starsEarned,
        redCount = summary.redCount,
        coverageText = "Steps covered: ${summary.stepsCompletedCount} / ${summary.totalSteps}",
        isCleanRun = summary.isCleanRun,
        mistakes = summary.mistakes.map {
            SummaryMistakeItem(
                expectedText = it.expectedEquation,
                heardText = it.heardText,
                type = it.type,
                spokenCue = MistakeSpeechFormatter.formatTableMistake(it.expectedEquation),
            )
        },
        backButtonText = "Pick Another Table",
        onPracticeAgain = onPracticeAgain,
        onBackHome = onBackHome,
        ttsEngine = ttsEngine,
        autoReadMistakes = autoReadMistakes,
        stickerProgress = stickerProgress,
        onHearMistakesOverride = onHearMistakesOverride,
    )
}

/**
 * End-of-session review screen for Poem & Text recitation runs.
 */
@Composable
fun PoemSummaryScreen(
    summary: PoemSessionSummary,
    onPracticeAgain: () -> Unit,
    onBackHome: () -> Unit,
    ttsEngine: TtsEngine? = null,
    autoReadMistakes: Boolean = false,
    stickerProgress: StickerProgress? = null,
    onHearMistakesOverride: (() -> Unit)? = null,
) {
    PracticeSummaryContent(
        headerTitle = "${summary.poemTitle} Summary",
        starsEarned = summary.starsEarned,
        redCount = summary.redCount,
        coverageText = "Lines covered: ${summary.linesCompletedCount} / ${summary.totalLines}",
        isCleanRun = summary.isCleanRun,
        mistakes = summary.mistakes.map {
            SummaryMistakeItem(
                expectedText = it.expectedLine,
                heardText = it.heardText,
                type = it.type,
                spokenCue = MistakeSpeechFormatter.formatPoemMistake(it.expectedLine, summary.languageTag),
            )
        },
        backButtonText = "Back to Subjects",
        onPracticeAgain = onPracticeAgain,
        onBackHome = onBackHome,
        ttsEngine = ttsEngine,
        autoReadMistakes = autoReadMistakes,
        stickerProgress = stickerProgress,
        onHearMistakesOverride = onHearMistakesOverride,
    )
}

/**
 * End-of-session review screen for [RandomTableQuizSummary], featuring accuracy percentage,
 * spoken mistake review, and `Retry Missed Only`.
 */
@Composable
fun RandomTableSummaryScreen(
    summary: RandomTableQuizSummary,
    onRetryMissedOnly: (() -> Unit)?,
    onPracticeAgain: () -> Unit,
    onBackHome: () -> Unit,
    ttsEngine: TtsEngine? = null,
    autoReadMistakes: Boolean = false,
    stickerProgress: StickerProgress? = null,
    onHearMistakesOverride: (() -> Unit)? = null,
) {
    PracticeSummaryContent(
        headerTitle = "${summary.rangeLabel} Summary",
        starsEarned = summary.starsEarned,
        redCount = summary.redCount,
        coverageText = "Accuracy: ${summary.accuracyPercent}% (${summary.correctCount}/${summary.totalQuestions} correct)",
        isCleanRun = summary.isCleanRun,
        mistakes = summary.mistakes.map {
            SummaryMistakeItem(
                expectedText = it.expectedEquation,
                heardText = it.heardText,
                type = it.type,
                spokenCue = MistakeSpeechFormatter.formatTableMistake(it.expectedEquation),
            )
        },
        backButtonText = "Back to Tables",
        retryMissedLabel = if (summary.missedQuestions.isNotEmpty() && onRetryMissedOnly != null) {
            "Retry Missed Only (${summary.missedQuestions.size})"
        } else {
            null
        },
        onRetryMissedOnly = onRetryMissedOnly,
        practiceAgainLabel = "Practice New Set",
        onPracticeAgain = onPracticeAgain,
        onBackHome = onBackHome,
        ttsEngine = ttsEngine,
        autoReadMistakes = autoReadMistakes,
        stickerProgress = stickerProgress,
        onHearMistakesOverride = onHearMistakesOverride,
    )
}

/**
 * End-of-session review screen for [StudyQuizSummary] (Q&A, Blanks, Word Meanings).
 */
@Composable
fun StudySummaryScreen(
    summary: StudyQuizSummary,
    onRetryMissedOnly: (() -> Unit)?,
    onPracticeAgain: () -> Unit,
    onBackHome: () -> Unit,
    ttsEngine: TtsEngine? = null,
    autoReadMistakes: Boolean = false,
    stickerProgress: StickerProgress? = null,
    onHearMistakesOverride: (() -> Unit)? = null,
) {
    PracticeSummaryContent(
        headerTitle = "${summary.subjectName}: ${summary.chapterTitle}",
        starsEarned = summary.starsEarned,
        redCount = summary.redCount,
        coverageText = "Accuracy: ${summary.accuracyPercent}% (${summary.correctCount}/${summary.totalQuestions} passed)",
        isCleanRun = summary.isCleanRun,
        mistakes = summary.mistakes.map { mistake ->
            SummaryMistakeItem(
                expectedText = "${mistake.promptText} → ${mistake.expectedAnswer}",
                heardText = "${mistake.heardText} (${mistake.accuracyPercent}%)",
                type = mistake.mistakeType,
                spokenCue = MistakeSpeechFormatter.formatStudyMistake(
                    promptText = mistake.promptText,
                    expectedAnswer = mistake.expectedAnswer,
                    questionType = mistake.type,
                    languageTag = summary.languageTag,
                ),
            )
        },
        backButtonText = "Back to Subjects",
        retryMissedLabel = if (summary.missedItems.isNotEmpty() && onRetryMissedOnly != null) {
            "Retry Missed Only (${summary.missedItems.size})"
        } else {
            null
        },
        onRetryMissedOnly = onRetryMissedOnly,
        practiceAgainLabel = "Practice Chapter Again",
        onPracticeAgain = onPracticeAgain,
        onBackHome = onBackHome,
        ttsEngine = ttsEngine,
        autoReadMistakes = autoReadMistakes,
        stickerProgress = stickerProgress,
        onHearMistakesOverride = onHearMistakesOverride,
    )
}

@Composable
private fun PracticeSummaryContent(
    headerTitle: String,
    starsEarned: Int,
    redCount: Int,
    coverageText: String,
    isCleanRun: Boolean,
    mistakes: List<SummaryMistakeItem>,
    backButtonText: String,
    onPracticeAgain: () -> Unit,
    onBackHome: () -> Unit,
    retryMissedLabel: String? = null,
    onRetryMissedOnly: (() -> Unit)? = null,
    practiceAgainLabel: String = "Practice Again",
    ttsEngine: TtsEngine? = null,
    autoReadMistakes: Boolean = false,
    stickerProgress: StickerProgress? = null,
    onHearMistakesOverride: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var isReadingMistakes by remember { mutableStateOf(false) }
    var readingIndex by remember { mutableIntStateOf(0) }
    var readJob by remember { mutableStateOf<Job?>(null) }

    val spokenCues = remember(mistakes) {
        mistakes.mapNotNull { it.spokenCue ?: SpokenMistakeCue(it.expectedText) }
            .filter { it.speechText.isNotBlank() }
    }

    fun stopReadingMistakes() {
        readJob?.cancel()
        readJob = null
        isReadingMistakes = false
        readingIndex = 0
        scope.launch { ttsEngine?.stop() }
    }

    fun startReadingMistakes() {
        if (onHearMistakesOverride != null) {
            onHearMistakesOverride()
            return
        }
        val engine = ttsEngine ?: return
        if (spokenCues.isEmpty()) return
        readJob?.cancel()
        isReadingMistakes = true
        readJob = scope.launch {
            try {
                spokenCues.forEachIndexed { idx, cue ->
                    readingIndex = idx + 1
                    engine.speak(cue.speechText, cue.languageTag)
                    delay(260L)
                }
            } finally {
                isReadingMistakes = false
                readingIndex = 0
            }
        }
    }

    LaunchedEffect(summaryKey(headerTitle, mistakes.size), autoReadMistakes) {
        if (autoReadMistakes && spokenCues.isNotEmpty() && ttsEngine != null) {
            delay(350L)
            startReadingMistakes()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            readJob?.cancel()
            ttsEngine?.let { engine ->
                scope.launch { runCatching { engine.stop() } }
            }
        }
    }

    Scaffold(containerColor = BolBuddyColors.PageBackground) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = headerTitle,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (starIdx in 1..3) {
                    Icon(
                        imageVector = if (starIdx <= starsEarned) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = null,
                        tint = BolBuddyColors.StarGold,
                        modifier = Modifier.size(44.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (redCount == 0) BolBuddyColors.GreenBg else BolBuddyColors.RedBg,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Total Reds: $redCount",
                        style = MaterialTheme.typography.titleLarge,
                        color = if (redCount == 0) BolBuddyColors.GreenInk else BolBuddyColors.RedInk,
                        modifier = Modifier.testTag("summary_red_count"),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = coverageText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = BolBuddyColors.MutedText,
                    )
                }
            }

            if (stickerProgress != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.SoftBlueBg),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val trophyText = if (stickerProgress.isAllUnlocked) {
                            "Unlocked all trophies! (${stickerProgress.currentStars} ★)"
                        } else {
                            "Next Trophy: ${stickerProgress.nextTitle} (${stickerProgress.currentStars}/${stickerProgress.nextTargetStars} ★)"
                        }
                        Text(
                            text = trophyText,
                            style = MaterialTheme.typography.labelLarge,
                            color = BolBuddyColors.NeutralInk,
                            fontWeight = FontWeight.SemiBold,
                        )
                        LinearProgressIndicator(
                            progress = { stickerProgress.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (mistakes.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = BolBuddyColors.GreenAccent,
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (isCleanRun) {
                                "Clean run! Zero mistakes!"
                            } else {
                                "No mistakes recorded so far."
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
            } else {
                Text(
                    text = "What to Review",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.Start),
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(mistakes) { mistake ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = BolBuddyColors.RedAccent,
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = mistake.expectedText,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    val detail = when (mistake.type) {
                                        MistakeType.MISSED_STEP -> "Skipped step"
                                        MistakeType.WRONG_ANSWER -> "Heard: ${mistake.heardText}"
                                    }
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = BolBuddyColors.MutedText,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (mistakes.isNotEmpty() && (ttsEngine != null || onHearMistakesOverride != null)) {
                OutlinedButton(
                    onClick = {
                        if (isReadingMistakes) stopReadingMistakes() else startReadingMistakes()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("hear_mistakes_button"),
                ) {
                    Icon(
                        imageVector = if (isReadingMistakes) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (isReadingMistakes) {
                            "Stop Reading ($readingIndex/${spokenCues.size})"
                        } else {
                            "Hear Mistakes Aloud (${spokenCues.size})"
                        },
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (retryMissedLabel != null && onRetryMissedOnly != null) {
                Button(
                    onClick = {
                        stopReadingMistakes()
                        onRetryMissedOnly()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("retry_missed_button"),
                ) {
                    Text(retryMissedLabel)
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        stopReadingMistakes()
                        onPracticeAgain()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("practice_again_button"),
                ) {
                    Text(practiceAgainLabel)
                }
            } else {
                Button(
                    onClick = {
                        stopReadingMistakes()
                        onPracticeAgain()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("practice_again_button"),
                ) {
                    Text(practiceAgainLabel)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    stopReadingMistakes()
                    onBackHome()
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("back_home_button"),
            ) {
                Text(backButtonText)
            }
        }
    }
}

private fun summaryKey(headerTitle: String, count: Int): String = "$headerTitle:$count"
