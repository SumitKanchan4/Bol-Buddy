package com.bolbuddy.ui.home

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * Kid-friendly home screen for picking a Maths table (`2..20`), editing the child profile,
 * configuring Flow vs Wait-on-Mistake mode, and viewing earned stars & clean-run streaks.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onSelectTable: (Int) -> Unit,
    onRenameProfile: (String) -> Unit,
    onToggleWaitOnMistake: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleDebugTranscript: (Boolean) -> Unit,
    onOpenLicenses: () -> Unit,
) {
    var showRenameDialog by remember { mutableStateOf(false) }
    val profile = uiState.profile
    val tables = remember { (2..20).toList() }

    Scaffold(
        containerColor = BolBuddyColors.PageBackground,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Hi, ${profile?.name ?: "Learner"}!",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        IconButton(
                            onClick = { showRenameDialog = true },
                            modifier = Modifier.testTag("edit_profile_button"),
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Rename profile")
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenLicenses,
                        modifier = Modifier.testTag("open_licenses_button"),
                    ) {
                        Icon(Icons.Outlined.Info, contentDescription = "Open Source Licenses")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 96.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RewardBadge(
                        modifier = Modifier.weight(1f),
                        icon = {
                            Icon(
                                Icons.Rounded.Star,
                                contentDescription = null,
                                tint = BolBuddyColors.StarGold,
                            )
                        },
                        label = "Stars",
                        value = "${profile?.totalStars ?: 0}",
                        valueTag = "stars_value",
                    )
                    RewardBadge(
                        modifier = Modifier.weight(1f),
                        icon = {
                            Icon(
                                Icons.Rounded.LocalFireDepartment,
                                contentDescription = null,
                                tint = Color(0xFFEA580C),
                            )
                        },
                        label = "Clean Streak",
                        value = "${profile?.streakCount ?: 0}",
                        valueTag = "streak_value",
                    )
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Practice Options",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OptionToggleRow(
                            title = "Wait on Mistake",
                            subtitle = if (uiState.preferences.waitOnMistakeDefault) {
                                "Pauses on Red until corrected"
                            } else {
                                "Flow Mode: keeps pace, flashes Red on errors"
                            },
                            checked = uiState.preferences.waitOnMistakeDefault,
                            onCheckedChange = onToggleWaitOnMistake,
                            tag = "wait_on_mistake_switch",
                        )
                        OptionToggleRow(
                            title = "Gentle Vibration",
                            subtitle = "Haptic pulse when Red flashes",
                            checked = uiState.preferences.hapticsEnabled,
                            onCheckedChange = onToggleHaptics,
                            tag = "haptics_switch",
                        )
                        OptionToggleRow(
                            title = "Show Live Heard Words",
                            subtitle = "Displays offline Whisper text for tuning",
                            checked = uiState.preferences.debugTranscriptEnabled,
                            onCheckedChange = onToggleDebugTranscript,
                            tag = "debug_transcript_switch",
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = "Pick a Table (2 – 20)",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            items(tables, key = { it }) { tableNumber ->
                Button(
                    onClick = { onSelectTable(tableNumber) },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BolBuddyColors.PrimaryBlue,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .height(68.dp)
                        .testTag("table_btn_$tableNumber"),
                ) {
                    Text(
                        text = "$tableNumber",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.SoftBlueBg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Coming Soon in Phase 2 & 3",
                            style = MaterialTheme.typography.titleMedium,
                            color = BolBuddyColors.NeutralInk,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "• Poems (English & Hindi Devanagari OCR + Share)\n• Spoken Mistake Feedback (TTS) & Q&A Quiz Syllabus",
                            style = MaterialTheme.typography.bodyMedium,
                            color = BolBuddyColors.NeutralInk,
                        )
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        var draftName by remember(profile?.name) { mutableStateOf(profile?.name ?: "Learner") }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Child Name") },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    label = { Text("Name") },
                    modifier = Modifier.testTag("profile_name_input"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameProfile(draftName)
                        showRenameDialog = false
                    },
                    modifier = Modifier.testTag("save_profile_button"),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun RewardBadge(
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    label: String,
    value: String,
    valueTag: String,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = BolBuddyColors.CardSurface,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon()
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(value, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag(valueTag))
                Text(label, style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.MutedText)
            }
        }
    }
}

@Composable
private fun OptionToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.MutedText)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
        )
    }
}
