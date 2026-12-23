package com.bolbuddy.ui.study

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bolbuddy.core.domain.FeedbackSignal
import com.bolbuddy.core.domain.StickerProgress
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.domain.StudyQuizEngine
import com.bolbuddy.core.domain.resolveAccuracySignal
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.practice.OralQuizTurnPhase
import com.bolbuddy.ui.practice.StudySummaryScreen
import com.bolbuddy.ui.theme.BolBuddyColors
import com.bolbuddy.ui.theme.resolveFeedbackPalette
import kotlinx.coroutines.delay

/**
 * Hands-free oral Study Q&A, Fill in the Blanks, and Word Meanings quiz screen with
 * live word-by-word `%` 3-color feedback (`>=80%` Green, `50-79%` Amber, `<50%` Red).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StudyQuizRouteScreen(
    uiState: StudyQuizUiState,
    hapticsEnabled: Boolean,
    showDebugTranscript: Boolean,
    onStartOrResume: () -> Unit,
    onPauseAudio: () -> Unit,
    onRepeatPrompt: () -> Unit,
    onSubmitManualDone: () -> Unit,
    onSkipQuestion: () -> Unit,
    onToggleAnswerHint: () -> Unit,
    onDownloadHindiPack: () -> Unit,
    onCancelHindiDownload: () -> Unit,
    onFinish: () -> Unit,
    onRetryMissedOnly: () -> Unit,
    onPracticeAgain: () -> Unit,
    onBackHome: () -> Unit,
    ttsEngine: TtsEngine? = null,
    autoReadMistakes: Boolean = false,
    stickerProgress: StickerProgress? = null,
    autoRequestPermission: Boolean = true,
    initialPermissionGrantedOverride: Boolean? = null,
) {
    val summary = uiState.quiz?.summary
    if (uiState.quiz?.isFinished == true && summary != null) {
        StudySummaryScreen(
            summary = summary,
            onRetryMissedOnly = if (summary.missedItems.isNotEmpty()) onRetryMissedOnly else null,
            onPracticeAgain = onPracticeAgain,
            onBackHome = onBackHome,
            ttsEngine = ttsEngine,
            autoReadMistakes = autoReadMistakes,
            stickerProgress = stickerProgress,
        )
        return
    }

    if (uiState.isLoading) {
        Scaffold(containerColor = BolBuddyColors.PageBackground) { inner ->
            Box(modifier = Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        return
    }

    if (uiState.loadError != null || uiState.quiz == null) {
        Scaffold(containerColor = BolBuddyColors.PageBackground) { inner ->
            Column(
                modifier = Modifier.fillMaxSize().padding(inner).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(uiState.loadError ?: "No questions found.", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onBackHome) { Text("Back Home") }
            }
        }
        return
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current

    var hasMicPermission by remember {
        mutableStateOf(
            initialPermissionGrantedOverride ?: (
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                ),
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPermission = granted
        if (granted && !uiState.requiresHindiDownload) {
            onStartOrResume()
        }
    }

    LaunchedEffect(hasMicPermission, autoRequestPermission, uiState.requiresHindiDownload) {
        if (!hasMicPermission && autoRequestPermission) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (hasMicPermission && !uiState.requiresHindiDownload && uiState.turnPhase == OralQuizTurnPhase.IDLE) {
            onStartOrResume()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                onPauseAudio()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onPauseAudio()
        }
    }

    val session = uiState.quiz
    val activeItem = uiState.displayedItem ?: session.activeItem
    var pulseTick by remember { mutableStateOf(0) }
    LaunchedEffect(uiState.turnPhase, session.redFlashCount, session.correctCount) {
        if (hapticsEnabled &&
            (uiState.turnPhase == OralQuizTurnPhase.CORRECT_FEEDBACK || uiState.turnPhase == OralQuizTurnPhase.WRONG_FEEDBACK)
        ) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        if (uiState.turnPhase == OralQuizTurnPhase.WRONG_FEEDBACK) {
            pulseTick += 1
        }
    }

    var badgeVisible by remember { mutableStateOf(true) }
    LaunchedEffect(pulseTick) {
        if (pulseTick > 0) {
            badgeVisible = true
            delay(1800)
            badgeVisible = false
        }
    }

    val cardSignal = when (uiState.turnPhase) {
        OralQuizTurnPhase.CORRECT_FEEDBACK -> FeedbackSignal.GREEN
        OralQuizTurnPhase.WRONG_FEEDBACK -> {
            if (uiState.displayedWordAccuracyPercent >= 50) FeedbackSignal.AMBER else FeedbackSignal.RED
        }
        OralQuizTurnPhase.LISTENING -> session.feedbackSignal
        else -> FeedbackSignal.NEUTRAL
    }
    val palette = resolveFeedbackPalette(cardSignal)
    val runningPalette = resolveFeedbackPalette(session.overallAccuracySignal)
    val currentQuestionNumber = ((activeItem?.index ?: session.currentIndex) + 1).coerceAtMost(session.items.size)

    Scaffold(
        containerColor = BolBuddyColors.PageBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "${session.subjectName}: ${session.chapterTitle}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Question $currentQuestionNumber of ${session.items.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = BolBuddyColors.MutedText,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        onPauseAudio()
                        onBackHome()
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Surface(
                        color = runningPalette.background,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = "${session.runningAccuracyPercent}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = runningPalette.ink,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("study_running_accuracy"),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    TextButton(
                        onClick = onFinish,
                        modifier = Modifier.testTag("study_finish_button"),
                    ) {
                        Text("Finish", fontWeight = FontWeight.Bold)
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!hasMicPermission) {
                PermissionCard(onRequest = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) })
                return@Column
            }

            if (uiState.requiresHindiDownload) {
                HindiRequiredCard(
                    status = uiState.voicePackState.hindiStatus,
                    error = uiState.voicePackState.hindiError,
                    onDownload = onDownloadHindiPack,
                    onCancel = onCancelHindiDownload,
                )
                return@Column
            }

            // Main study question card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = palette.background,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("study_prompt_card"),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (activeItem != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.White.copy(alpha = 0.75f),
                            ) {
                                Text(
                                    text = "${activeItem.type.label} · ${activeItem.languageTag.uppercase()}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.ink,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            if (uiState.turnPhase == OralQuizTurnPhase.LISTENING && session.hasSpokenAttemptOnActiveItem ||
                                uiState.turnPhase == OralQuizTurnPhase.CORRECT_FEEDBACK ||
                                uiState.turnPhase == OralQuizTurnPhase.WRONG_FEEDBACK
                            ) {
                                val attemptPalette = resolveFeedbackPalette(
                                    resolveAccuracySignal(uiState.displayedWordAccuracyPercent),
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = attemptPalette.background,
                                ) {
                                    Text(
                                        text = "${uiState.displayedWordAccuracyPercent}% match",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = attemptPalette.ink,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                            .testTag("study_word_accuracy_badge"),
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = when (uiState.turnPhase) {
                            OralQuizTurnPhase.SPEAKING_PROMPT -> uiState.statusHint ?: "Listen..."
                            OralQuizTurnPhase.LISTENING -> uiState.statusHint ?: "Your turn! Say the answer"
                            OralQuizTurnPhase.CORRECT_FEEDBACK -> "Great job!"
                            OralQuizTurnPhase.WRONG_FEEDBACK -> uiState.correctionBanner ?: "Check answer"
                            OralQuizTurnPhase.IDLE -> "Ready"
                            OralQuizTurnPhase.FINISHED -> "Done"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.ink,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("study_phase_label"),
                    )

                    Text(
                        text = activeItem?.promptText ?: "All Done!",
                        style = MaterialTheme.typography.headlineMedium,
                        color = BolBuddyColors.NeutralInk,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("study_prompt_text"),
                    )

                    if (activeItem != null && uiState.displayedWordStates.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth().testTag("study_word_pills_row"),
                        ) {
                            val revealAll = uiState.showAnswerHint ||
                                uiState.turnPhase == OralQuizTurnPhase.CORRECT_FEEDBACK ||
                                uiState.turnPhase == OralQuizTurnPhase.WRONG_FEEDBACK
                            uiState.displayedWordStates.forEach { word ->
                                val showWord = word.matched || revealAll
                                val pillBg = when {
                                    word.matched -> BolBuddyColors.GreenBg
                                    uiState.turnPhase == OralQuizTurnPhase.WRONG_FEEDBACK -> BolBuddyColors.RedBg
                                    else -> Color.White.copy(alpha = 0.72f)
                                }
                                val pillInk = when {
                                    word.matched -> BolBuddyColors.GreenInk
                                    uiState.turnPhase == OralQuizTurnPhase.WRONG_FEEDBACK -> BolBuddyColors.RedInk
                                    else -> BolBuddyColors.MutedText
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = pillBg,
                                ) {
                                    Text(
                                        text = if (showWord) word.displayWord else "____",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = pillInk,
                                        fontWeight = if (word.matched) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (activeItem != null &&
                        activeItem.type != StudyQuestionType.WORD_MEANING &&
                        uiState.turnPhase == OralQuizTurnPhase.LISTENING
                    ) {
                        TextButton(
                            onClick = onToggleAnswerHint,
                            modifier = Modifier.testTag("study_toggle_hint_btn"),
                        ) {
                            Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (uiState.showAnswerHint) "Hide Hint" else "Show Answer Hint")
                        }
                    } else if (activeItem?.type == StudyQuestionType.WORD_MEANING &&
                        uiState.turnPhase == OralQuizTurnPhase.LISTENING
                    ) {
                        TextButton(
                            onClick = onToggleAnswerHint,
                            modifier = Modifier.testTag("study_toggle_hint_btn"),
                        ) {
                            Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (uiState.showAnswerHint) "Hide Meaning" else "Peek Meaning")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            val pulseScale by animateFloatAsState(
                targetValue = if (uiState.isListening) 1f + (uiState.micAmplitude * 0.35f) else 1f,
                animationSpec = tween(durationMillis = 120),
                label = "studyMicPulse",
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .scale(pulseScale)
                        .background(palette.accent.copy(alpha = 0.16f), shape = CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when (uiState.turnPhase) {
                            OralQuizTurnPhase.SPEAKING_PROMPT -> Icons.AutoMirrored.Rounded.VolumeUp
                            else -> if (uiState.isListening) Icons.Rounded.Mic else Icons.Rounded.MicOff
                        },
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Text(
                    text = when {
                        uiState.asrError != null -> "Voice error: ${uiState.asrError}"
                        uiState.turnPhase == OralQuizTurnPhase.SPEAKING_PROMPT -> "Speaking prompt..."
                        uiState.isListening -> if (session.waitOnMistake) "Listening (Wait mode)" else "Listening..."
                        else -> "Paused"
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.ink,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onRepeatPrompt,
                    modifier = Modifier.weight(1f).testTag("study_repeat_button"),
                ) {
                    Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Repeat")
                }
                Button(
                    onClick = onSubmitManualDone,
                    enabled = uiState.turnPhase == OralQuizTurnPhase.LISTENING && uiState.liveTranscript.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = BolBuddyColors.GreenAccent),
                    modifier = Modifier.weight(1f).testTag("study_done_button"),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Done")
                }
                OutlinedButton(
                    onClick = onSkipQuestion,
                    modifier = Modifier.weight(1f).testTag("study_skip_button"),
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Skip")
                }
            }

            val showHeardCard = uiState.liveTranscript.isNotBlank() && (
                showDebugTranscript ||
                    uiState.turnPhase == OralQuizTurnPhase.WRONG_FEEDBACK ||
                    uiState.statusHint != null
                )
            if (showHeardCard) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Heard: ${uiState.liveTranscript}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BolBuddyColors.MutedText,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("study_heard_text"),
                    )
                }
            }

            if (badgeVisible && uiState.turnPhase == OralQuizTurnPhase.WRONG_FEEDBACK) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Pass threshold: ${StudyQuizEngine.requiredPassPercent(activeItem?.type ?: StudyQuestionType.QA)}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.ink,
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(onRequest: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
    ) {
        Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Microphone Permission Needed", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "BolBuddy listens offline to grade spoken Q&As, Blanks, and Word Meanings.",
                style = MaterialTheme.typography.bodyMedium,
                color = BolBuddyColors.MutedText,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(onClick = onRequest, modifier = Modifier.fillMaxWidth()) {
                Text("Allow Microphone")
            }
        }
    }
}

@Composable
private fun HindiRequiredCard(
    status: ModelPackStatus,
    error: String?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Hindi Offline Voice Required",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Download the offline Hindi voice pack (~173 MB once over Wi-Fi) to hear and practice Hindi questions.",
                style = MaterialTheme.typography.bodyMedium,
                color = BolBuddyColors.MutedText,
                textAlign = TextAlign.Center,
            )
            when (status) {
                is ModelPackStatus.Downloading -> {
                    val progress = if (status.totalBytes > 0L) {
                        (status.bytesDownloaded.toFloat() / status.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text("${(progress * 100).toInt()}% downloaded", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
                is ModelPackStatus.Verifying -> {
                    CircularProgressIndicator()
                    Text("Verifying Hindi voice pack...", style = MaterialTheme.typography.bodySmall)
                }
                else -> {
                    val errText = error ?: (status as? ModelPackStatus.Failed)?.message
                    if (errText != null) {
                        Text(errText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Button(
                        onClick = onDownload,
                        modifier = Modifier.fillMaxWidth().testTag("study_download_hindi_btn"),
                    ) {
                        Text(if (errText != null) "Retry Download (~173 MB)" else "Download Hindi Voice (~173 MB)")
                    }
                }
            }
        }
    }
}
