package com.bolbuddy.ui.home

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
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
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
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * Kid-friendly home screen for practicing Maths tables (`2..20`), managing saved Poems (EN/HI),
 * configuring practice options, and viewing stars & streaks.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onSelectTable: (Int) -> Unit,
    onRenameProfile: (String) -> Unit,
    onToggleWaitOnMistake: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleDebugTranscript: (Boolean) -> Unit,
    onOpenLicenses: () -> Unit,
    onToggleNoisyRoomFilter: (Boolean) -> Unit = {},
    onStartRandomTableQuiz: (minTable: Int, maxTable: Int, count: Int) -> Unit = { _, _, _ -> },
    onSelectTab: (HomeTab) -> Unit = {},
    onSelectPoem: (PoemItemEntity) -> Unit = {},
    onEditPoem: (PoemItemEntity) -> Unit = {},
    onDeletePoem: (Long) -> Unit = {},
    onCapturePoemPhoto: () -> Unit = {},
    onPickPoemFromGallery: () -> Unit = {},
    onAddManualPoem: () -> Unit = {},
    onDownloadHindiPack: () -> Unit = {},
    onCancelHindiPack: () -> Unit = {},
) {
    var showRenameDialog by remember { mutableStateOf(false) }
    var poemToDelete by remember { mutableStateOf<PoemItemEntity?>(null) }
    var activeTab by remember(uiState.selectedTab) { mutableStateOf(uiState.selectedTab) }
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            PrimaryTabRow(selectedTabIndex = activeTab.ordinal) {
                Tab(
                    selected = activeTab == HomeTab.TABLES,
                    onClick = {
                        activeTab = HomeTab.TABLES
                        onSelectTab(HomeTab.TABLES)
                    },
                    text = { Text("Tables") },
                    modifier = Modifier.testTag("tab_tables"),
                )
                Tab(
                    selected = activeTab == HomeTab.POEMS,
                    onClick = {
                        activeTab = HomeTab.POEMS
                        onSelectTab(HomeTab.POEMS)
                    },
                    text = { Text("Poems") },
                    modifier = Modifier.testTag("tab_poems"),
                )
            }

            if (activeTab == HomeTab.TABLES) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 96.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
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
                            subtitle = "Displays offline heard text for tuning",
                            checked = uiState.preferences.debugTranscriptEnabled,
                            onCheckedChange = onToggleDebugTranscript,
                            tag = "debug_transcript_switch",
                        )
                        OptionToggleRow(
                            title = "Noisy Room Filter",
                            subtitle = if (uiState.preferences.noisyRoomFilterEnabled) {
                                "Multi-mic hardware suppression for fans, traffic & chatter"
                            } else {
                                "Standard sensitive mic (best for quiet rooms & whispers)"
                            },
                            checked = uiState.preferences.noisyRoomFilterEnabled,
                            onCheckedChange = onToggleNoisyRoomFilter,
                            tag = "noisy_room_filter_switch",
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                RandomTableQuizCard(
                    onStartQuiz = onStartRandomTableQuiz,
                )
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
                            text = "Coming Next in Slice 3B",
                            style = MaterialTheme.typography.titleMedium,
                            color = BolBuddyColors.NeutralInk,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "• Chapter Q&A, Fill-in-the-Blanks & Word Meanings (English & Hindi)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = BolBuddyColors.NeutralInk,
                        )
                    }
                }
            }
        }
            } else {
                PoemsLibraryTabContent(
                    uiState = uiState,
                    onCapturePoemPhoto = onCapturePoemPhoto,
                    onPickPoemFromGallery = onPickPoemFromGallery,
                    onAddManualPoem = onAddManualPoem,
                    onSelectPoem = onSelectPoem,
                    onEditPoem = onEditPoem,
                    onRequestDeletePoem = { poemToDelete = it },
                    onDownloadHindiPack = onDownloadHindiPack,
                    onCancelHindiPack = onCancelHindiPack,
                )
            }
        }
    }

    poemToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { poemToDelete = null },
            title = { Text("Delete Poem?") },
            text = { Text("Remove \"${target.title}\" from your saved poems?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeletePoem(target.id)
                        poemToDelete = null
                    },
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { poemToDelete = null }) {
                    Text("Cancel")
                }
            },
        )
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

private enum class RandomRangePreset(val label: String, val min: Int, val max: Int) {
    UP_TO_10("2 – 10", 2, 10),
    UP_TO_12("2 – 12", 2, 12),
    UP_TO_20("2 – 20", 2, 20),
    SINGLE("Single", 7, 7),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RandomTableQuizCard(
    onStartQuiz: (minTable: Int, maxTable: Int, count: Int) -> Unit,
) {
    var selectedPreset by remember { mutableStateOf(RandomRangePreset.UP_TO_10) }
    var singleTable by remember { mutableStateOf(7) }
    var questionCount by remember { mutableStateOf(10) }

    Card(
        colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
        modifier = Modifier.fillMaxWidth().testTag("random_table_quiz_card"),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = null,
                    tint = BolBuddyColors.PrimaryBlue,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Random Table Quiz",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Spoken dodging-table questions with hands-free answer check",
                        style = MaterialTheme.typography.bodySmall,
                        color = BolBuddyColors.MutedText,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                RandomRangePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = selectedPreset == preset,
                        onClick = { selectedPreset = preset },
                        label = { Text(preset.label) },
                        modifier = Modifier.testTag("quiz_range_${preset.name.lowercase()}"),
                    )
                }
            }

            if (selectedPreset == RandomRangePreset.SINGLE) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { if (singleTable > 2) singleTable -= 1 },
                        enabled = singleTable > 2,
                    ) {
                        Text("-")
                    }
                    Text(
                        text = "Table of $singleTable",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    OutlinedButton(
                        onClick = { if (singleTable < 20) singleTable += 1 },
                        enabled = singleTable < 20,
                    ) {
                        Text("+")
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Questions:", style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.MutedText)
                listOf(10, 15, 20).forEach { count ->
                    FilterChip(
                        selected = questionCount == count,
                        onClick = { questionCount = count },
                        label = { Text("$count") },
                        modifier = Modifier.testTag("quiz_count_$count"),
                    )
                }
            }

            Button(
                onClick = {
                    val minT = if (selectedPreset == RandomRangePreset.SINGLE) singleTable else selectedPreset.min
                    val maxT = if (selectedPreset == RandomRangePreset.SINGLE) singleTable else selectedPreset.max
                    onStartQuiz(minT, maxT, questionCount)
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("start_random_quiz_btn"),
            ) {
                Text("Start Random Quiz")
            }
        }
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

@Composable
private fun PoemsLibraryTabContent(
    uiState: HomeUiState,
    onCapturePoemPhoto: () -> Unit,
    onPickPoemFromGallery: () -> Unit,
    onAddManualPoem: () -> Unit,
    onSelectPoem: (PoemItemEntity) -> Unit,
    onEditPoem: (PoemItemEntity) -> Unit,
    onRequestDeletePoem: (PoemItemEntity) -> Unit,
    onDownloadHindiPack: () -> Unit,
    onCancelHindiPack: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Add a Poem or Rhyme", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onCapturePoemPhoto,
                            modifier = Modifier.weight(1f).testTag("add_poem_camera_btn"),
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Camera")
                        }
                        OutlinedButton(
                            onClick = onPickPoemFromGallery,
                            modifier = Modifier.weight(1f).testTag("add_poem_gallery_btn"),
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Gallery")
                        }
                    }
                    OutlinedButton(
                        onClick = onAddManualPoem,
                        modifier = Modifier.fillMaxWidth().testTag("add_poem_manual_btn"),
                    ) {
                        Text("Type or Paste Text")
                    }
                    Text(
                        text = "Tip: You can also Share poem text or photos directly from WhatsApp to BolBuddy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BolBuddyColors.MutedText,
                    )
                }
            }
        }

        item {
            HindiVoiceStatusCard(
                status = uiState.voicePackState.hindiStatus,
                error = uiState.voicePackState.hindiError,
                onDownload = onDownloadHindiPack,
                onCancel = onCancelHindiPack,
            )
        }

        item {
            Text(
                text = "Saved Poems (${uiState.poems.size})",
                style = MaterialTheme.typography.titleLarge,
            )
        }

        if (uiState.poems.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.SoftBlueBg),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No poems saved yet. Snap a textbook page, choose a photo, or paste a rhyme to start!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BolBuddyColors.NeutralInk,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(uiState.poems, key = { it.id }) { poem ->
                val lineCount = PoemTextNormalizer.splitPoemLines(poem.bodyText).size
                val topicLabel = poem.topicId?.let { uiState.topicTitlesById[it] } ?: "General"
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                    modifier = Modifier.fillMaxWidth().testTag("poem_card_${poem.id}"),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(poem.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${poem.languageTag.uppercase()} · $topicLabel · $lineCount lines",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BolBuddyColors.MutedText,
                                )
                            }
                            IconButton(
                                onClick = { onEditPoem(poem) },
                                modifier = Modifier.testTag("edit_poem_${poem.id}"),
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit Poem")
                            }
                            IconButton(
                                onClick = { onRequestDeletePoem(poem) },
                                modifier = Modifier.testTag("delete_poem_${poem.id}"),
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete Poem")
                            }
                        }
                        Button(
                            onClick = { onSelectPoem(poem) },
                            modifier = Modifier.fillMaxWidth().testTag("practice_poem_${poem.id}"),
                        ) {
                            Text("Practice Poem")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HindiVoiceStatusCard(
    status: ModelPackStatus,
    error: String?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (status is ModelPackStatus.Ready) BolBuddyColors.GreenBg else BolBuddyColors.CardSurface,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (status) {
                is ModelPackStatus.Ready -> {
                    Text(
                        text = "Hindi Voice Ready (Offline)",
                        style = MaterialTheme.typography.titleSmall,
                        color = BolBuddyColors.GreenInk,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                is ModelPackStatus.Downloading -> {
                    val progress = if (status.totalBytes > 0L) {
                        (status.bytesDownloaded.toFloat() / status.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    Text("Downloading Hindi Voice (${(progress * 100).toInt()}%)...", style = MaterialTheme.typography.titleSmall)
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
                is ModelPackStatus.Verifying -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp))
                        Text("Verifying Hindi voice pack...", style = MaterialTheme.typography.titleSmall)
                    }
                }
                else -> {
                    val errText = error ?: (status as? ModelPackStatus.Failed)?.message
                    Text(
                        text = "Hindi Poems Voice Pack (~173 MB, optional)",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (errText != null) {
                        Text(errText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    OutlinedButton(
                        onClick = onDownload,
                        modifier = Modifier.fillMaxWidth().testTag("download_hindi_btn"),
                    ) {
                        Text(if (errText != null) "Retry Hindi Voice Download" else "Download Hindi Voice")
                    }
                }
            }
        }
    }
}
