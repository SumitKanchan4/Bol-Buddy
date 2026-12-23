package com.bolbuddy.ui.study

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * Parent review & edit screen for configuring Subject language defaults, Chapters,
 * splitting scanned/pasted text into Q&A / Blanks / Word Meanings cards, and saving to Room.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StudyReviewScreen(
    uiState: StudyReviewUiState,
    onSelectSubject: (Long) -> Unit,
    onCreateSubject: (String, String) -> Unit,
    onSetSubjectLanguage: (Long, String) -> Unit,
    onSelectChapter: (Long) -> Unit,
    onCreateChapter: (String) -> Unit,
    onSelectType: (StudyQuestionType) -> Unit,
    onRawTextChange: (String) -> Unit,
    onAutoSplit: () -> Unit,
    onAddCard: () -> Unit,
    onUpdateCardPrompt: (Int, String) -> Unit,
    onUpdateCardAnswer: (Int, String) -> Unit,
    onUpdateCardType: (Int, StudyQuestionType) -> Unit,
    onCycleCardLanguageOverride: (Int) -> Unit,
    onRemoveCard: (Int) -> Unit,
    onSave: () -> Unit,
    onSaveAndPractice: () -> Unit,
    onBack: () -> Unit,
    onOpenVoiceDictation: () -> Unit = {},
    onCloseVoiceDictation: () -> Unit = {},
    onDictationPromptChange: (String) -> Unit = {},
    onDictationAnswerChange: (String) -> Unit = {},
    onStartDictatingPrompt: () -> Unit = {},
    onStartDictatingAnswer: () -> Unit = {},
    onStopDictating: () -> Unit = {},
    onSaveDictatedCard: (keepOpenForMore: Boolean) -> Unit = {},
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var showNewSubjectDialog by remember { mutableStateOf(false) }
    var showNewChapterDialog by remember { mutableStateOf(false) }
    var pasteNotice by remember { mutableStateOf<String?>(null) }
    var pendingDictateIsPrompt by remember { mutableStateOf<Boolean?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val isPrompt = pendingDictateIsPrompt
        pendingDictateIsPrompt = null
        if (granted && isPrompt != null) {
            if (isPrompt) onStartDictatingPrompt() else onStartDictatingAnswer()
        }
    }

    fun requestMicAndDictate(isPrompt: Boolean) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            if (isPrompt) onStartDictatingPrompt() else onStartDictatingAnswer()
        } else {
            pendingDictateIsPrompt = isPrompt
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Scaffold(
        containerColor = BolBuddyColors.PageBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(if (uiState.isEditingChapter) "Edit Chapter Questions" else "Add Study Questions")
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        if (uiState.isLoading) {
            Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Spacer(modifier = Modifier.height(4.dp)) }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("1. Subject", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            uiState.subjects.forEach { subject ->
                                val showHindiSub = !ClassCatalog.isFixedLanguageSubject(subject.name) &&
                                    subject.languageTag == PoemTextNormalizer.LANG_HINDI
                                FilterChip(
                                    selected = uiState.selectedSubjectId == subject.id,
                                    onClick = { onSelectSubject(subject.id) },
                                    label = {
                                        Text(if (showHindiSub) "${subject.name} · हिंदी" else subject.name)
                                    },
                                    modifier = Modifier.testTag("study_subject_chip_${subject.id}"),
                                )
                            }
                            OutlinedButton(
                                onClick = { showNewSubjectDialog = true },
                                modifier = Modifier.testTag("new_study_subject_btn"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Subject")
                            }
                        }

                        uiState.selectedSubject?.takeIf { !ClassCatalog.isFixedLanguageSubject(it.name) }?.let { subject ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Voice language:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BolBuddyColors.MutedText,
                                )
                                FilterChip(
                                    selected = subject.languageTag == PoemTextNormalizer.LANG_ENGLISH,
                                    onClick = { onSetSubjectLanguage(subject.id, PoemTextNormalizer.LANG_ENGLISH) },
                                    label = { Text("English") },
                                )
                                FilterChip(
                                    selected = subject.languageTag == PoemTextNormalizer.LANG_HINDI,
                                    onClick = { onSetSubjectLanguage(subject.id, PoemTextNormalizer.LANG_HINDI) },
                                    label = { Text("Hindi") },
                                )
                            }
                        }

                        Text("2. Chapter / Lesson", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            uiState.activeChaptersForSubject.forEach { chapter ->
                                FilterChip(
                                    selected = uiState.selectedChapterId == chapter.id,
                                    onClick = { onSelectChapter(chapter.id) },
                                    label = { Text(chapter.title) },
                                    modifier = Modifier.testTag("study_chapter_chip_${chapter.id}"),
                                )
                            }
                            OutlinedButton(
                                onClick = { showNewChapterDialog = true },
                                modifier = Modifier.testTag("new_study_chapter_btn"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Chapter")
                            }
                        }

                        Text("3. Question Style", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StudyQuestionType.entries.forEach { type ->
                                FilterChip(
                                    selected = uiState.selectedType == type,
                                    onClick = { onSelectType(type) },
                                    label = { Text(type.label) },
                                    modifier = Modifier.testTag("study_type_chip_${type.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }
            }

            // Paste / Scan Quick Splitter
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Paste or Edit Raw Notes",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            TextButton(
                                onClick = {
                                    val clip = clipboard.getText()?.text?.trim().orEmpty()
                                    if (clip.isEmpty()) {
                                        pasteNotice = "Clipboard is empty"
                                    } else {
                                        onRawTextChange(clip)
                                        pasteNotice = null
                                    }
                                },
                                modifier = Modifier.testTag("paste_study_clipboard_btn"),
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Paste")
                            }
                        }
                        if (pasteNotice != null) {
                            Text(pasteNotice!!, style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.MutedText)
                        }
                        OutlinedTextField(
                            value = uiState.rawInputText,
                            onValueChange = onRawTextChange,
                            minLines = 3,
                            maxLines = 8,
                            label = { Text("Raw Notes / OCR Text") },
                            placeholder = {
                                val hint = when (uiState.selectedType) {
                                    StudyQuestionType.QA -> "Q1. Why do leaves look green?\nAns: Because of chlorophyll."
                                    StudyQuestionType.FILL_BLANK -> "Plants make food in their [leaves].\nOR: Water freezes at ____ (zero)"
                                    StudyQuestionType.WORD_MEANING -> "Enormous - very big\nBrave : fearless"
                                }
                                Text(hint)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("study_raw_input"),
                        )
                        OutlinedButton(
                            onClick = onAutoSplit,
                            modifier = Modifier.fillMaxWidth().testTag("auto_split_study_btn"),
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Split into ${uiState.selectedType.shortLabel} Cards")
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Question Cards (${uiState.cards.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (uiState.dictationAvailable) {
                            TextButton(
                                onClick = onOpenVoiceDictation,
                                modifier = Modifier.testTag("voice_dictate_study_btn"),
                            ) {
                                Icon(Icons.Rounded.Mic, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Dictate")
                            }
                        }
                        TextButton(
                            onClick = onAddCard,
                            modifier = Modifier.testTag("add_study_card_btn"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Card")
                        }
                    }
                }
            }

            itemsIndexed(uiState.cards, key = { _, card -> card.localId }) { idx, card ->
                val effectiveLang = card.languageOverrideTag ?: uiState.subjectDefaultLanguageTag
                val isOverridden = card.languageOverrideTag != null
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                    modifier = Modifier.fillMaxWidth().testTag("study_edit_card_$idx"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "#${idx + 1} · ${card.type.shortLabel}",
                                style = MaterialTheme.typography.labelLarge,
                                color = BolBuddyColors.NeutralInk,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                FilterChip(
                                    selected = isOverridden,
                                    onClick = { onCycleCardLanguageOverride(card.localId) },
                                    label = {
                                        Text(
                                            if (isOverridden) {
                                                "${effectiveLang.uppercase()} override"
                                            } else {
                                                effectiveLang.uppercase()
                                            },
                                        )
                                    },
                                )
                                IconButton(
                                    onClick = { onRemoveCard(card.localId) },
                                    modifier = Modifier.testTag("remove_study_card_$idx"),
                                ) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Remove card")
                                }
                            }
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudyQuestionType.entries.forEach { t ->
                                FilterChip(
                                    selected = card.type == t,
                                    onClick = { onUpdateCardType(card.localId, t) },
                                    label = { Text(t.shortLabel) },
                                )
                            }
                        }

                        OutlinedTextField(
                            value = card.promptText,
                            onValueChange = { onUpdateCardPrompt(card.localId, it) },
                            label = {
                                val promptLabel = when (card.type) {
                                    StudyQuestionType.QA -> "Question"
                                    StudyQuestionType.FILL_BLANK -> "Sentence with ____"
                                    StudyQuestionType.WORD_MEANING -> "Word"
                                }
                                Text(promptLabel)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("study_card_prompt_$idx"),
                        )

                        OutlinedTextField(
                            value = card.answerText,
                            onValueChange = { onUpdateCardAnswer(card.localId, it) },
                            label = {
                                val ansLabel = when (card.type) {
                                    StudyQuestionType.QA -> "Expected Answer"
                                    StudyQuestionType.FILL_BLANK -> "Missing Word / Phrase"
                                    StudyQuestionType.WORD_MEANING -> "Meaning (${effectiveLang.uppercase()})"
                                }
                                Text(ansLabel)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("study_card_answer_$idx"),
                        )
                    }
                }
            }

            if (uiState.validationError != null) {
                item {
                    Surface(
                        color = BolBuddyColors.RedBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = uiState.validationError,
                            color = BolBuddyColors.RedInk,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onSave,
                        enabled = !uiState.isSaving,
                        modifier = Modifier.weight(1f).testTag("save_study_btn"),
                    ) {
                        Text("Save Only")
                    }
                    Button(
                        onClick = onSaveAndPractice,
                        enabled = !uiState.isSaving,
                        modifier = Modifier.weight(1.2f).testTag("save_and_practice_study_btn"),
                    ) {
                        Text("Save & Practice")
                    }
                }
            }
        }
    }

    if (showNewSubjectDialog) {
        NewSubjectDialog(
            onDismiss = { showNewSubjectDialog = false },
            onConfirm = { name, lang ->
                onCreateSubject(name, lang)
                showNewSubjectDialog = false
            },
        )
    }

    if (showNewChapterDialog) {
        NewChapterDialog(
            onDismiss = { showNewChapterDialog = false },
            onConfirm = { title ->
                onCreateChapter(title)
                showNewChapterDialog = false
            },
        )
    }

    if (uiState.dictationStep != VoiceDictateStep.CLOSED) {
        VoiceDictateDialog(
            step = uiState.dictationStep,
            selectedType = uiState.selectedType,
            promptDraft = uiState.dictationPromptDraft,
            answerDraft = uiState.dictationAnswerDraft,
            error = uiState.dictationError,
            onPromptChange = onDictationPromptChange,
            onAnswerChange = onDictationAnswerChange,
            onSpeakPrompt = { requestMicAndDictate(isPrompt = true) },
            onSpeakAnswer = { requestMicAndDictate(isPrompt = false) },
            onStopSpeaking = onStopDictating,
            onAddAndMore = { onSaveDictatedCard(true) },
            onAddAndClose = { onSaveDictatedCard(false) },
            onDismiss = onCloseVoiceDictation,
        )
    }
}

@Composable
private fun VoiceDictateDialog(
    step: VoiceDictateStep,
    selectedType: StudyQuestionType,
    promptDraft: String,
    answerDraft: String,
    error: String?,
    onPromptChange: (String) -> Unit,
    onAnswerChange: (String) -> Unit,
    onSpeakPrompt: () -> Unit,
    onSpeakAnswer: () -> Unit,
    onStopSpeaking: () -> Unit,
    onAddAndMore: () -> Unit,
    onAddAndClose: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isListeningPrompt = step == VoiceDictateStep.LISTENING_PROMPT
    val isListeningAnswer = step == VoiceDictateStep.LISTENING_ANSWER
    val promptLabel = when (selectedType) {
        StudyQuestionType.QA -> "Question"
        StudyQuestionType.FILL_BLANK -> "Sentence with ____"
        StudyQuestionType.WORD_MEANING -> "Word"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Voice Dictation (${selectedType.shortLabel})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Step 1: Speak the prompt, then Step 2: Speak the answer offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = BolBuddyColors.MutedText,
                )
                OutlinedTextField(
                    value = promptDraft,
                    onValueChange = onPromptChange,
                    label = { Text("1. $promptLabel") },
                    modifier = Modifier.fillMaxWidth().testTag("dictate_prompt_field"),
                )
                Button(
                    onClick = if (isListeningPrompt) onStopSpeaking else onSpeakPrompt,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isListeningPrompt) BolBuddyColors.RedAccent else BolBuddyColors.PrimaryBlue,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("dictate_speak_prompt_btn"),
                ) {
                    Icon(if (isListeningPrompt) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isListeningPrompt) "Stop Listening Prompt" else "Speak $promptLabel")
                }

                OutlinedTextField(
                    value = answerDraft,
                    onValueChange = onAnswerChange,
                    label = { Text("2. Expected Answer") },
                    modifier = Modifier.fillMaxWidth().testTag("dictate_answer_field"),
                )
                Button(
                    onClick = if (isListeningAnswer) onStopSpeaking else onSpeakAnswer,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isListeningAnswer) BolBuddyColors.RedAccent else BolBuddyColors.GreenAccent,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("dictate_speak_answer_btn"),
                ) {
                    Icon(if (isListeningAnswer) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isListeningAnswer) "Stop Listening Answer" else "Speak Answer")
                }

                if (error != null) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = BolBuddyColors.RedInk,
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = onAddAndMore,
                    enabled = promptDraft.isNotBlank() && answerDraft.isNotBlank(),
                ) {
                    Text("+ Next")
                }
                Button(
                    onClick = onAddAndClose,
                    enabled = promptDraft.isNotBlank() && answerDraft.isNotBlank(),
                    modifier = Modifier.testTag("dictate_save_card_btn"),
                ) {
                    Text("Add Card")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun NewSubjectDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var lang by remember { mutableStateOf(PoemTextNormalizer.LANG_ENGLISH) }
    val showLanguagePicker = !ClassCatalog.isFixedLanguageSubject(name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Subject") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Subject Name") },
                    placeholder = { Text("e.g. Science, SST, Hindi") },
                )
                if (showLanguagePicker) {
                    Text("Spoken Voice Language", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = lang == PoemTextNormalizer.LANG_ENGLISH,
                            onClick = { lang = PoemTextNormalizer.LANG_ENGLISH },
                            label = { Text("English") },
                        )
                        FilterChip(
                            selected = lang == PoemTextNormalizer.LANG_HINDI,
                            onClick = { lang = PoemTextNormalizer.LANG_HINDI },
                            label = { Text("Hindi") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val resolved = ClassCatalog.defaultLanguageForSubject(name, lang)
                    onConfirm(name, resolved)
                },
                enabled = name.trim().isNotEmpty(),
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun NewChapterDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Chapter") },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                label = { Text("Chapter / Lesson Name") },
                placeholder = { Text("e.g. Chapter 3: Plants") },
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(title) }, enabled = title.trim().isNotEmpty()) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
