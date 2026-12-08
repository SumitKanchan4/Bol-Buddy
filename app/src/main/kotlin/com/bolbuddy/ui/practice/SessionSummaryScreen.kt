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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolbuddy.core.domain.MistakeType
import com.bolbuddy.core.domain.PoemSessionSummary
import com.bolbuddy.core.domain.RandomTableQuizSummary
import com.bolbuddy.core.domain.TableSessionSummary
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * Shared summary line/step mistake display item for both Table and Poem summaries.
 */
data class SummaryMistakeItem(
    val expectedText: String,
    val heardText: String,
    val type: MistakeType,
)

/**
 * End-of-session review screen displaying total Red count, earned stars,
 * and every missed or misspoken step from the table session.
 */
@Composable
fun SessionSummaryScreen(
    summary: TableSessionSummary,
    onPracticeAgain: () -> Unit,
    onBackHome: () -> Unit,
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
            )
        },
        backButtonText = "Pick Another Table",
        onPracticeAgain = onPracticeAgain,
        onBackHome = onBackHome,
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
            )
        },
        backButtonText = "Back to Poems",
        onPracticeAgain = onPracticeAgain,
        onBackHome = onBackHome,
    )
}

/**
 * End-of-session review screen for [RandomTableQuizSummary], featuring accuracy percentage and `Retry Missed Only`.
 */
@Composable
fun RandomTableSummaryScreen(
    summary: RandomTableQuizSummary,
    onRetryMissedOnly: (() -> Unit)?,
    onPracticeAgain: () -> Unit,
    onBackHome: () -> Unit,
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
) {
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
            Spacer(modifier = Modifier.height(12.dp))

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
            Spacer(modifier = Modifier.height(14.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (redCount == 0) BolBuddyColors.GreenBg else BolBuddyColors.RedBg,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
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

            Spacer(modifier = Modifier.height(16.dp))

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

            Spacer(modifier = Modifier.height(16.dp))

            if (retryMissedLabel != null && onRetryMissedOnly != null) {
                Button(
                    onClick = onRetryMissedOnly,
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
                    onClick = onPracticeAgain,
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
                    onClick = onPracticeAgain,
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
                onClick = onBackHome,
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
