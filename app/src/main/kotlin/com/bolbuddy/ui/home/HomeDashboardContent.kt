package com.bolbuddy.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * `Home` tab Kid Study Launchpad featuring greeting + class selector + Daily Goal,
 * a 2×2 interactive launcher grid, and collectible trophy progress.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeDashboardContent(
    uiState: HomeUiState,
    onOpenClassPicker: () -> Unit,
    onBackToLatestClass: () -> Unit,
    onStartDailyMix: () -> Unit,
    onOpenTablesQuest: () -> Unit,
    onContinueLesson: () -> Unit,
    onFixMissed: () -> Unit,
    onOpenSubjects: () -> Unit,
) {
    val profile = uiState.profile
    val name = profile?.name ?: "Learner"
    val streak = profile?.streakCount ?: 0
    val sticker = uiState.stickerProgress
    val dailyGoal = uiState.preferences.dailyGoalSessions.coerceAtLeast(1)
    val todayDone = uiState.reportSnapshot.todaySessionsCount
    val dailyFraction = (todayDone.toFloat() / dailyGoal.toFloat()).coerceIn(0f, 1f)
    val continueChapter = uiState.continueLessonChapter
    val missedSession = uiState.latestMistakeSession

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // Hero Card 1: Welcome + Smart Class Selector + Today's Goal
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Welcome back, $name! \uD83D\uDC4B",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.testTag("home_welcome_title"),
                            )
                            Text(
                                text = "\uD83D\uDD25 $streak-clean-run streak · Keep it going!",
                                style = MaterialTheme.typography.bodySmall,
                                color = BolBuddyColors.MutedText,
                                modifier = Modifier.testTag("streak_value"),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            onClick = onOpenClassPicker,
                            shape = RoundedCornerShape(999.dp),
                            color = BolBuddyColors.SoftBlueBg,
                            modifier = Modifier.testTag("home_class_picker_btn"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = uiState.activeClass,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = BolBuddyColors.NeutralInk,
                                    fontWeight = FontWeight.Bold,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Change Class",
                                    tint = BolBuddyColors.NeutralInk,
                                )
                            }
                        }
                    }

                    if (uiState.isViewingOlderClass) {
                        Surface(
                            color = BolBuddyColors.AmberBg,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Viewing older ${uiState.activeClass}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BolBuddyColors.AmberInk,
                                    fontWeight = FontWeight.Medium,
                                )
                                TextButton(onClick = onBackToLatestClass) {
                                    Text(
                                        text = "Back to Latest (${uiState.highestClass})",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Today's Goal",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "$todayDone / $dailyGoal sessions",
                                style = MaterialTheme.typography.bodySmall,
                                color = BolBuddyColors.MutedText,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { dailyFraction },
                            color = BolBuddyColors.GreenAccent,
                            trackColor = BolBuddyColors.PageBackground,
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                        )
                    }
                }
            }
        }

        // Section Label
        item {
            Text(
                text = "JUMP RIGHT IN",
                style = MaterialTheme.typography.labelLarge,
                color = BolBuddyColors.MutedText,
                fontWeight = FontWeight.Bold,
            )
        }

        // 2x2 Action Launchpad Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    LaunchpadTile(
                        emoji = "\u26A1",
                        title = "5-Min Daily Mix",
                        subtitle = if (continueChapter != null) {
                            "${uiState.activeClass} + Tables"
                        } else {
                            "Quick Dodging Tables"
                        },
                        containerColor = BolBuddyColors.PrimaryBlue,
                        contentColor = Color.White,
                        subtitleColor = Color.White.copy(alpha = 0.88f),
                        onClick = onStartDailyMix,
                        modifier = Modifier.weight(1f).testTag("home_tile_daily_mix"),
                    )
                    LaunchpadTile(
                        emoji = "\uD83C\uDFB2",
                        title = "Tables Quest",
                        subtitle = if (uiState.tablesBestAccuracyPercent > 0) {
                            "All Classes · Best ${uiState.tablesBestAccuracyPercent}%"
                        } else {
                            "2–20 · All Classes"
                        },
                        containerColor = BolBuddyColors.CardSurface,
                        contentColor = BolBuddyColors.NeutralInk,
                        subtitleColor = BolBuddyColors.MutedText,
                        onClick = onOpenTablesQuest,
                        modifier = Modifier.weight(1f).testTag("home_tile_tables_quest"),
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    LaunchpadTile(
                        emoji = "\uD83D\uDCD6",
                        title = if (continueChapter != null) "Continue Lesson" else "Pick a Subject",
                        subtitle = continueChapter?.title ?: "${uiState.activeClass} Workbook",
                        containerColor = BolBuddyColors.CardSurface,
                        contentColor = BolBuddyColors.NeutralInk,
                        subtitleColor = BolBuddyColors.MutedText,
                        onClick = {
                            if (continueChapter != null) onContinueLesson() else onOpenSubjects()
                        },
                        modifier = Modifier.weight(1f).testTag("home_tile_continue_lesson"),
                    )
                    LaunchpadTile(
                        emoji = "\uD83C\uDFAF",
                        title = if (missedSession != null) {
                            "Fix ${missedSession.redCount} Missed"
                        } else {
                            "Zero Missed!"
                        },
                        subtitle = missedSession?.targetLabel ?: "Keep accuracy green",
                        containerColor = BolBuddyColors.CardSurface,
                        contentColor = if (missedSession != null) BolBuddyColors.AmberInk else BolBuddyColors.GreenInk,
                        subtitleColor = BolBuddyColors.MutedText,
                        borderColor = if (missedSession != null) BolBuddyColors.AmberAccent else BolBuddyColors.GreenAccent,
                        onClick = onFixMissed,
                        modifier = Modifier.weight(1f).testTag("home_tile_fix_missed"),
                    )
                }
            }
        }

        // Trophy / Sticker Milestone Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().testTag("home_trophy_card"),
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
                        Text(
                            text = if (sticker.isAllUnlocked) {
                                "All Trophies Unlocked!"
                            } else {
                                "Next Trophy: ${sticker.nextTitle}"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${sticker.currentStars} / ${sticker.nextTargetStars} \u2B50",
                            style = MaterialTheme.typography.labelLarge,
                            color = BolBuddyColors.PrimaryBlue,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { sticker.progressFraction },
                        color = BolBuddyColors.PrimaryBlue,
                        trackColor = BolBuddyColors.PageBackground,
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        sticker.unlockedBadges.forEach { badge ->
                            Surface(
                                color = BolBuddyColors.SoftBlueBg,
                                shape = RoundedCornerShape(999.dp),
                            ) {
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = BolBuddyColors.NeutralInk,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LaunchpadTile(
    emoji: String,
    title: String,
    subtitle: String,
    containerColor: Color,
    contentColor: Color,
    subtitleColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = borderColor?.let { BorderStroke(1.5.dp, it) },
        tonalElevation = 1.dp,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text = emoji, style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
