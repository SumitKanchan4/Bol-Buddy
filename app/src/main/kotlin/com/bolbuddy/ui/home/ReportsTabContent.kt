package com.bolbuddy.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bolbuddy.core.domain.ChapterShiftHighlight
import com.bolbuddy.core.domain.ProgressReportSnapshot
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.core.domain.SubjectReportDelta
import com.bolbuddy.core.domain.TrendPoint
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * `Reports` tab surfacing current accuracy alongside historical change (`Improved` vs `Declined`)
 * across `7D`, `30D`, and `All Time`, with a visual trend chart against the previous average.
 */
@Composable
internal fun ReportsTabContent(
    uiState: HomeUiState,
    onSelectPeriod: (ReportPeriod) -> Unit,
    onPracticeHighlight: (ChapterShiftHighlight) -> Unit,
) {
    val snapshot = uiState.reportSnapshot
    val profileName = uiState.profile?.name ?: "Learner"

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // Header + 7D / 30D / All Time Switcher
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$profileName's Progress",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${uiState.activeClass} · ${snapshot.activeSessionCount} sessions",
                        style = MaterialTheme.typography.bodySmall,
                        color = BolBuddyColors.MutedText,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ReportPeriod.entries.forEach { period ->
                        FilterChip(
                            selected = uiState.reportPeriod == period,
                            onClick = { onSelectPeriod(period) },
                            label = { Text(period.label) },
                            modifier = Modifier.testTag("report_period_${period.name.lowercase()}"),
                        )
                    }
                }
            }
        }

        if (!snapshot.hasData) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().testTag("reports_empty_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "No practice data for ${snapshot.period.label} yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Complete a Tables, Poem, or Study Q&A session to see current accuracy and improvement trends over time.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = BolBuddyColors.MutedText,
                        )
                    }
                }
            }
            return@LazyColumn
        }

        // Current vs Previous Hero Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().testTag("reports_summary_card"),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Current Average",
                            style = MaterialTheme.typography.bodySmall,
                            color = BolBuddyColors.MutedText,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "${snapshot.currentAvgPercent}%",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            DeltaBadgePill(
                                deltaPercent = snapshot.overallDeltaPercent,
                                isBaselineOnly = snapshot.isBaselineOnly,
                            )
                        }
                        Text(
                            text = if (snapshot.isBaselineOnly) {
                                snapshot.comparisonLabel
                            } else {
                                "Previous: ${snapshot.previousAvgPercent}% (${snapshot.comparisonLabel})"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = BolBuddyColors.MutedText,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        val trendWord = when {
                            snapshot.isBaselineOnly -> "Baseline"
                            snapshot.overallDeltaPercent > 0 -> "Improving \uD83D\uDCC8"
                            snapshot.overallDeltaPercent < 0 -> "Slipping \uD83D\uDCC9"
                            else -> "Steady"
                        }
                        val trendColor = when {
                            snapshot.isBaselineOnly -> BolBuddyColors.NeutralInk
                            snapshot.overallDeltaPercent > 0 -> BolBuddyColors.GreenInk
                            snapshot.overallDeltaPercent < 0 -> BolBuddyColors.RedInk
                            else -> BolBuddyColors.MutedText
                        }
                        Text(
                            text = trendWord,
                            style = MaterialTheme.typography.titleSmall,
                            color = trendColor,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${snapshot.activeDaysCount} active days",
                            style = MaterialTheme.typography.bodySmall,
                            color = BolBuddyColors.MutedText,
                        )
                    }
                }
            }
        }

        // Accuracy Over Time Trend Chart
        if (snapshot.trendPoints.isNotEmpty()) {
            item {
                AccuracyTrendChartCard(snapshot = snapshot)
            }
        }

        // Subject Change Over Time Breakdown
        if (snapshot.subjectDeltas.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().testTag("reports_subjects_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Subject Change Over Time",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Prev → Now",
                                style = MaterialTheme.typography.bodySmall,
                                color = BolBuddyColors.MutedText,
                            )
                        }
                        snapshot.subjectDeltas.forEach { subj ->
                            SubjectDeltaRow(subj)
                        }
                    }
                }
            }
        }

        // Biggest Improvement Highlight
        snapshot.biggestImprovement?.let { gain ->
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = BolBuddyColors.GreenBg,
                    border = BorderStroke(1.dp, BolBuddyColors.GreenAccent.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "▲ Biggest Improvement",
                                style = MaterialTheme.typography.labelLarge,
                                color = BolBuddyColors.GreenInk,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(gain.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(gain.detail, style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.MutedText)
                        }
                        Text("\uD83C\uDF1F", style = MaterialTheme.typography.headlineMedium)
                    }
                }
            }
        }

        // Declining / Weak Chapter Highlight with 1-Tap Practice
        snapshot.decliningSpot?.let { weak ->
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = BolBuddyColors.RedBg,
                    border = BorderStroke(1.dp, BolBuddyColors.RedAccent.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (weak.deltaPercent < 0) "▼ Declining / Needs Practice" else "Needs Practice Most",
                                style = MaterialTheme.typography.labelLarge,
                                color = BolBuddyColors.RedInk,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = weak.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(weak.detail, style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.MutedText)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { onPracticeHighlight(weak) },
                            modifier = Modifier.testTag("reports_practice_weak_btn"),
                        ) {
                            Text("Practice")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccuracyTrendChartCard(snapshot: ProgressReportSnapshot) {
    val points: List<TrendPoint> = snapshot.trendPoints
    Card(
        colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Accuracy Over Time",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (!snapshot.isBaselineOnly) {
                    Text(
                        text = "--- Prev avg (${snapshot.previousAvgPercent}%)",
                        style = MaterialTheme.typography.bodySmall,
                        color = BolBuddyColors.MutedText,
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .padding(horizontal = 8.dp),
            ) {
                val minY = 20f
                val maxY = 100f
                val w = size.width
                val h = size.height

                fun yFor(pct: Int): Float {
                    val norm = ((pct.toFloat().coerceIn(minY, maxY)) - minY) / (maxY - minY)
                    return h - norm * h
                }

                if (!snapshot.isBaselineOnly) {
                    val prevY = yFor(snapshot.previousAvgPercent)
                    drawLine(
                        color = Color(0xFF94A3B8),
                        start = Offset(0f, prevY),
                        end = Offset(w, prevY),
                        strokeWidth = 3f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                    )
                }

                val offsets = if (points.size == 1) {
                    listOf(Offset(w / 2f, yFor(points.first().accuracyPercent)))
                } else {
                    val stepX = w / (points.size - 1).coerceAtLeast(1)
                    points.mapIndexed { idx, pt ->
                        Offset(idx * stepX, yFor(pt.accuracyPercent))
                    }
                }

                if (offsets.size >= 2) {
                    val path = Path().apply {
                        moveTo(offsets.first().x, offsets.first().y)
                        offsets.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(
                        path = path,
                        color = BolBuddyColors.PrimaryBlue,
                        style = Stroke(width = 6f, cap = StrokeCap.Round),
                    )
                }

                offsets.forEach { pt ->
                    drawCircle(
                        color = BolBuddyColors.PrimaryBlue,
                        radius = 8f,
                        center = pt,
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 3.5f,
                        center = pt,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (points.size == 1) Arrangement.Center else Arrangement.SpaceBetween,
            ) {
                points.forEach { pt ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${pt.accuracyPercent}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = BolBuddyColors.NeutralInk,
                        )
                        Text(
                            text = pt.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = BolBuddyColors.MutedText,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubjectDeltaRow(subj: SubjectReportDelta) {
    val barColor = when {
        subj.deltaPercent < 0 -> BolBuddyColors.RedAccent
        subj.currentPercent >= 80 -> BolBuddyColors.GreenAccent
        else -> BolBuddyColors.PrimaryBlue
    }
    val style = subjectVisualStyle(subj.displayName)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${style.iconText} ${subj.displayName}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!subj.isBaselineOnly) {
                    Text(
                        text = "${subj.previousPercent}% →",
                        style = MaterialTheme.typography.bodySmall,
                        color = BolBuddyColors.MutedText,
                    )
                }
                Text(
                    text = "${subj.currentPercent}%",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                )
                DeltaBadgePill(
                    deltaPercent = subj.deltaPercent,
                    isBaselineOnly = subj.isBaselineOnly,
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = { (subj.currentPercent / 100f).coerceIn(0f, 1f) },
                color = barColor,
                trackColor = BolBuddyColors.PageBackground,
                modifier = Modifier.fillMaxWidth().height(8.dp),
            )
        }
    }
}

@Composable
private fun DeltaBadgePill(
    deltaPercent: Int,
    isBaselineOnly: Boolean,
) {
    val (bg, ink, text) = when {
        isBaselineOnly -> Triple(BolBuddyColors.SoftBlueBg, BolBuddyColors.NeutralInk, "Baseline")
        deltaPercent > 0 -> Triple(BolBuddyColors.GreenBg, BolBuddyColors.GreenInk, "▲ +$deltaPercent%")
        deltaPercent < 0 -> Triple(BolBuddyColors.RedBg, BolBuddyColors.RedInk, "▼ $deltaPercent%")
        else -> Triple(BolBuddyColors.PageBackground, BolBuddyColors.MutedText, "• 0%")
    }
    Surface(color = bg, shape = RoundedCornerShape(999.dp)) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = ink,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
