package com.bolbuddy.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolbuddy.core.domain.TableBandCatalog
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * Dedicated Multiplication Tables screen shared across all classes, reachable from both
 * `Home -> Tables Quest` and `Subjects -> Maths -> Multiplication Tables` top card.
 *
 * Uses compact difficulty bands (`2–5`, `6–10`, `11–15`, `16–20`) + `- / +` stepper instead of
 * an overwhelming 19-button table wall, alongside a 2-column Quick Revise card.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TablesSelectScreen(
    backLabel: String,
    masteredTables: Set<Int>,
    bestAccuracyPercent: Int,
    onSelectOrderTable: (Int) -> Unit,
    onStartDodgingQuiz: (minTable: Int, maxTable: Int, count: Int) -> Unit,
    onBack: () -> Unit,
) {
    var isDodgingMode by rememberSaveable { mutableStateOf(false) }
    var selectedTable by rememberSaveable { mutableIntStateOf(7) }
    var selectedBandId by rememberSaveable { mutableStateOf(TableBandCatalog.bandForTable(selectedTable).id) }
    var selectedDodgePresetId by rememberSaveable { mutableStateOf("2-10") }
    var questionCount by rememberSaveable { mutableIntStateOf(10) }

    val activeBand = remember(selectedBandId) {
        TableBandCatalog.BANDS.firstOrNull { it.id == selectedBandId } ?: TableBandCatalog.BANDS.first()
    }
    val selectedPreset = remember(selectedDodgePresetId) {
        TableBandCatalog.DODGE_PRESETS.firstOrNull { it.id == selectedDodgePresetId } ?: TableBandCatalog.DODGE_PRESETS[1]
    }

    fun updateTable(newTable: Int) {
        val clamped = newTable.coerceIn(2, 20)
        selectedTable = clamped
        selectedBandId = TableBandCatalog.bandForTable(clamped).id
    }

    Scaffold(
        containerColor = BolBuddyColors.PageBackground,
        topBar = {
            TopAppBar(
                title = { Text("Multiplication Tables") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("tables_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to $backLabel")
                    }
                },
                actions = {
                    Surface(
                        color = BolBuddyColors.SoftBlueBg,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        Text(
                            text = if (bestAccuracyPercent > 0) "All Classes · $bestAccuracyPercent%" else "All Classes",
                            style = MaterialTheme.typography.labelMedium,
                            color = BolBuddyColors.NeutralInk,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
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
                        // Mode Switch
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            FilterChip(
                                selected = !isDodgingMode,
                                onClick = { isDodgingMode = false },
                                label = { Text("\uD83D\uDCD6 Say in Order", fontWeight = FontWeight.Bold) },
                                modifier = Modifier.weight(1f).testTag("tables_mode_order"),
                            )
                            FilterChip(
                                selected = isDodgingMode,
                                onClick = { isDodgingMode = true },
                                label = { Text("\uD83C\uDFB2 Dodging Quiz", fontWeight = FontWeight.Bold) },
                                modifier = Modifier.weight(1f).testTag("tables_mode_dodge"),
                            )
                        }

                        if (!isDodgingMode) {
                            // 4 Compact Band Tabs (shows only 4-5 table pills at once)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                TableBandCatalog.BANDS.forEach { band ->
                                    FilterChip(
                                        selected = selectedBandId == band.id,
                                        onClick = {
                                            selectedBandId = band.id
                                            if (selectedTable !in band.tables) {
                                                selectedTable = band.tables.first()
                                            }
                                        },
                                        label = { Text(band.label) },
                                        modifier = Modifier.weight(1f).testTag("table_band_${band.id}"),
                                    )
                                }
                            }

                            // Tactile - / Table of N / + Stepper
                            Surface(
                                color = BolBuddyColors.PageBackground,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedButton(
                                        onClick = { updateTable(selectedTable - 1) },
                                        enabled = selectedTable > 2,
                                        modifier = Modifier.size(44.dp).testTag("table_step_minus"),
                                        contentPadding = PaddingValues(0.dp),
                                    ) {
                                        Text("−", style = MaterialTheme.typography.titleLarge)
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "Table of $selectedTable",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.testTag("selected_table_title"),
                                        )
                                        Text(
                                            text = "$selectedTable × 1 = $selectedTable · $selectedTable × 2 = ${selectedTable * 2} … ${selectedTable * 10}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = BolBuddyColors.MutedText,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { updateTable(selectedTable + 1) },
                                        enabled = selectedTable < 20,
                                        modifier = Modifier.size(44.dp).testTag("table_step_plus"),
                                        contentPadding = PaddingValues(0.dp),
                                    ) {
                                        Text("+", style = MaterialTheme.typography.titleLarge)
                                    }
                                }
                            }

                            // Only 4-5 large table buttons for the active band
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                activeBand.tables.forEach { num ->
                                    val isSelected = num == selectedTable
                                    val isMastered = num in masteredTables
                                    Surface(
                                        onClick = { selectedTable = num },
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isSelected) BolBuddyColors.PrimaryBlue else BolBuddyColors.PageBackground,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isSelected) BolBuddyColors.PrimaryBlue else Color(0xFFE2E8F0),
                                        ),
                                        modifier = Modifier.weight(1f).testTag("table_pill_$num"),
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.padding(vertical = 10.dp),
                                        ) {
                                            Text(
                                                text = "$num",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) Color.White else BolBuddyColors.NeutralInk,
                                            )
                                            if (isMastered) {
                                                Text(
                                                    text = "★",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isSelected) Color.White else BolBuddyColors.GreenAccent,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Button(
                                onClick = { onSelectOrderTable(selectedTable) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("start_order_table_btn"),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Say Table of $selectedTable", fontWeight = FontWeight.Bold)
                            }
                        } else {
                            // 4 Clean Dodging Quiz Presets (No 19-button wall)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                TableBandCatalog.DODGE_PRESETS.chunked(2).forEach { rowPresets ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        rowPresets.forEach { preset ->
                                            val selected = selectedDodgePresetId == preset.id
                                            Surface(
                                                onClick = { selectedDodgePresetId = preset.id },
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (selected) BolBuddyColors.SoftBlueBg else BolBuddyColors.PageBackground,
                                                border = BorderStroke(
                                                    width = if (selected) 1.5.dp else 1.dp,
                                                    color = if (selected) BolBuddyColors.PrimaryBlue else Color(0xFFE2E8F0),
                                                ),
                                                modifier = Modifier.weight(1f).testTag("dodge_preset_${preset.id}"),
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp)) {
                                                    Text(preset.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                    Text(
                                                        text = if (preset.isSingleSelected) "Table of $selectedTable" else preset.subtitle,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = BolBuddyColors.MutedText,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (selectedPreset.isSingleSelected) {
                                Surface(
                                    color = BolBuddyColors.PageBackground,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp).fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        OutlinedButton(
                                            onClick = { updateTable(selectedTable - 1) },
                                            enabled = selectedTable > 2,
                                            modifier = Modifier.size(40.dp),
                                            contentPadding = PaddingValues(0.dp),
                                        ) { Text("−") }
                                        Text("Dodging Table of $selectedTable Only", fontWeight = FontWeight.Bold)
                                        OutlinedButton(
                                            onClick = { updateTable(selectedTable + 1) },
                                            enabled = selectedTable < 20,
                                            modifier = Modifier.size(40.dp),
                                            contentPadding = PaddingValues(0.dp),
                                        ) { Text("+") }
                                    }
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Questions:", style = MaterialTheme.typography.labelLarge)
                                listOf(10, 15, 20).forEach { count ->
                                    FilterChip(
                                        selected = questionCount == count,
                                        onClick = { questionCount = count },
                                        label = { Text("$count Q") },
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    val minT = if (selectedPreset.isSingleSelected) selectedTable else selectedPreset.minTable
                                    val maxT = if (selectedPreset.isSingleSelected) selectedTable else selectedPreset.maxTable
                                    onStartDodgingQuiz(minT, maxT, questionCount)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("start_dodge_quiz_btn"),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (selectedPreset.isSingleSelected) {
                                        "Start Dodging: Table of $selectedTable"
                                    } else {
                                        "Start Dodging (${selectedPreset.label})"
                                    },
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            // Quick Revise 2-Column Card for the Selected Table
            item {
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
                                text = "Quick Revise: Table of $selectedTable",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Read along",
                                style = MaterialTheme.typography.bodySmall,
                                color = BolBuddyColors.MutedText,
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (rowIdx in 1..5) {
                                val rightIdx = rowIdx + 5
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    QuickReviseEquationRow(
                                        table = selectedTable,
                                        multiplier = rowIdx,
                                        modifier = Modifier.weight(1f),
                                    )
                                    QuickReviseEquationRow(
                                        table = selectedTable,
                                        multiplier = rightIdx,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickReviseEquationRow(
    table: Int,
    multiplier: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = BolBuddyColors.PageBackground,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "$table × $multiplier",
                style = MaterialTheme.typography.bodyMedium,
                color = BolBuddyColors.MutedText,
            )
            Text(
                text = "${table * multiplier}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = BolBuddyColors.NeutralInk,
            )
        }
    }
}
