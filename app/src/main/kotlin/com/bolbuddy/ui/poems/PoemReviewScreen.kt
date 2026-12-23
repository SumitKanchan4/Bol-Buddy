package com.bolbuddy.ui.poems

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.ocr.PoemOcrTextCleaner
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * Editable form screen for reviewing OCR text, pasted/shared text, or manual poem entries before saving.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PoemReviewScreen(
    uiState: PoemReviewUiState,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onSelectTopic: (Long) -> Unit,
    onCreateTopic: (String) -> Unit,
    onSave: () -> Unit,
    onSaveAndPractice: () -> Unit,
    onBack: () -> Unit,
    onSwitchToStudyImport: (() -> Unit)? = null,
) {
    val clipboard = LocalClipboardManager.current
    var showNewTopicDialog by remember { mutableStateOf(false) }
    var pasteNotice by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = BolBuddyColors.PageBackground,
        topBar = {
            TopAppBar(
                title = { Text(if (uiState.poemId != null) "Edit Poem" else "Review & Save Poem") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (onSwitchToStudyImport != null && uiState.poemId == null) {
                        TextButton(
                            onClick = onSwitchToStudyImport,
                            modifier = Modifier.testTag("switch_poem_to_study_btn"),
                        ) {
                            Text("Import as Q&A")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (uiState.isLoading) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = uiState.title,
                onValueChange = onTitleChange,
                singleLine = true,
                label = { Text("Poem Title") },
                placeholder = { Text("e.g. Twinkle Star or मछली जल की रानी") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("poem_title_input"),
            )

            Text("Language", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = uiState.languageTag == PoemTextNormalizer.LANG_ENGLISH,
                    onClick = { onSelectLanguage(PoemTextNormalizer.LANG_ENGLISH) },
                    label = { Text("English (EN)") },
                    modifier = Modifier.testTag("lang_en_chip"),
                )
                FilterChip(
                    selected = uiState.languageTag == PoemTextNormalizer.LANG_HINDI,
                    onClick = { onSelectLanguage(PoemTextNormalizer.LANG_HINDI) },
                    label = { Text("Hindi (HI)") },
                    modifier = Modifier.testTag("lang_hi_chip"),
                )
            }

            Text("Topic / Folder", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                uiState.topics.forEach { topic ->
                    FilterChip(
                        selected = uiState.selectedTopicId == topic.id,
                        onClick = { onSelectTopic(topic.id) },
                        label = { Text(topic.title) },
                    )
                }
                OutlinedButton(
                    onClick = { showNewTopicDialog = true },
                    modifier = Modifier.testTag("add_topic_button"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Topic")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Poem Lines (${uiState.lineCount} lines)",
                    style = MaterialTheme.typography.titleSmall,
                )
                TextButton(
                    onClick = {
                        val pasted = clipboard.getText()?.text?.toString().orEmpty()
                        val cleaned = PoemOcrTextCleaner.normalizeOcrLines(pasted)
                        if (cleaned.isNotEmpty()) {
                            onBodyChange(cleaned)
                            if (uiState.title.isBlank()) {
                                onTitleChange(PoemOcrTextCleaner.suggestPoemTitle(cleaned))
                            }
                            pasteNotice = null
                        } else {
                            pasteNotice = "Clipboard is empty."
                        }
                    },
                    modifier = Modifier.testTag("paste_clipboard_button"),
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Paste Clipboard")
                }
            }

            pasteNotice?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = BolBuddyColors.MutedText,
                )
            }

            OutlinedTextField(
                value = uiState.bodyText,
                onValueChange = onBodyChange,
                minLines = 7,
                maxLines = 16,
                label = { Text("One verse per line") },
                placeholder = { Text("Twinkle, twinkle, little star\nHow I wonder what you are") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("poem_body_input"),
            )

            uiState.validationError?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("poem_validation_error"),
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = onSaveAndPractice,
                enabled = !uiState.isSaving,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_and_practice_button"),
            ) {
                Text(if (uiState.isSaving) "Saving..." else "Save & Practice")
            }

            OutlinedButton(
                onClick = onSave,
                enabled = !uiState.isSaving,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_poem_button"),
            ) {
                Text("Save to Library")
            }
        }
    }

    if (showNewTopicDialog) {
        var topicDraft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewTopicDialog = false },
            title = { Text("New Topic") },
            text = {
                OutlinedTextField(
                    value = topicDraft,
                    onValueChange = { topicDraft = it },
                    singleLine = true,
                    label = { Text("Topic name (e.g. Class 2 Hindi)") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreateTopic(topicDraft)
                        showNewTopicDialog = false
                    },
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewTopicDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
