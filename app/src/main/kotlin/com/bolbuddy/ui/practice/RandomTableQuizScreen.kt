package com.bolbuddy.ui.practice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.core.speech.TtsVoiceAvailability
import com.bolbuddy.ui.theme.BolBuddyColors
import com.bolbuddy.ui.theme.resolveFeedbackPalette

/**
 * Hands-free oral Random Table ("dodging tables") quiz route combining spoken TTS prompts,
 * offline ASR evaluation, 3-tier accuracy badge, and [RandomTableSummaryScreen].
 */
@Composable
fun RandomTableQuizRouteScreen(
    uiState: RandomTableQuizUiState,
    hapticsEnabled: Boolean,
    showDebugTranscript: Boolean,
    onStartOrResume: () -> Unit,
    onPauseAudio: () -> Unit,
    onRepeatPrompt: () -> Unit,
    onDoneSpeaking: () -> Unit,
    onSkipQuestion: () -> Unit,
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
    val summary = uiState.session.summary
    if (uiState.session.isFinished && summary != null) {
        RandomTableSummaryScreen(
            summary = summary,
            onRetryMissedOnly = if (summary.missedQuestions.isNotEmpty()) onRetryMissedOnly else null,
            onPracticeAgain = onPracticeAgain,
            onBackHome = onBackHome,
            ttsEngine = ttsEngine,
            autoReadMistakes = autoReadMistakes,
            stickerProgress = stickerProgress,
        )
        return
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    var hasMicPermission by remember {
        mutableStateOf(
            initialPermissionGrantedOverride
                ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED),
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            onStartOrResume()
        }
    }

    var wasStoppedByLifecycle by remember { mutableStateOf(false) }

    LaunchedEffect(hasMicPermission, autoRequestPermission) {
        if (hasMicPermission) {
            onStartOrResume()
        } else if (autoRequestPermission) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(lifecycleOwner, hasMicPermission) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    wasStoppedByLifecycle = true
                    onPauseAudio()
                }
                Lifecycle.Event.ON_START -> {
                    if (wasStoppedByLifecycle && hasMicPermission && !uiState.session.isFinished) {
                        wasStoppedByLifecycle = false
                        onStartOrResume()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.session.redFlashCount) {
        if (uiState.session.redFlashCount > 0 && hapticsEnabled) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    val turnSignal = when (uiState.turnPhase) {
        OralQuizTurnPhase.CORRECT_FEEDBACK -> FeedbackSignal.GREEN
        OralQuizTurnPhase.WRONG_FEEDBACK -> FeedbackSignal.RED
        else -> FeedbackSignal.NEUTRAL
    }
    val palette = resolveFeedbackPalette(turnSignal)
    val animatedBg by animateColorAsState(
        targetValue = palette.background,
        animationSpec = tween(durationMillis = 240),
        label = "randomQuizBg",
    )

    val accuracyPalette = resolveFeedbackPalette(uiState.session.overallAccuracySignal)
    val activeQuestion = uiState.displayedQuestion ?: uiState.session.activeQuestion
    val totalCount = uiState.session.questions.size
    val displayNumber = (uiState.session.currentIndex + 1).coerceAtMost(totalCount.coerceAtLeast(1))

    Scaffold(containerColor = animatedBg) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar with Back, Title, 3-tier Accuracy Badge, and Finish
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = {
                        onPauseAudio()
                        onBackHome()
                    },
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }

                val titleLabel = buildString {
                    if (uiState.isRetryMissedRun) append("Retry ")
                    if (uiState.session.minTable == uiState.session.maxTable) {
                        append("Table ${uiState.session.minTable}")
                    } else {
                        append("Tables ${uiState.session.minTable}–${uiState.session.maxTable}")
                    }
                }
                Text(
                    text = titleLabel,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    maxLines = 1,
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accuracyPalette.background,
                    modifier = Modifier.testTag("quiz_accuracy_badge"),
                ) {
                    Text(
                        text = if (uiState.session.attemptedCount == 0) {
                            "Ready"
                        } else {
                            "${uiState.session.runningAccuracyPercent}%"
                        },
                        color = accuracyPalette.ink,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Button(
                    onClick = onFinish,
                    colors = ButtonDefaults.buttonColors(containerColor = BolBuddyColors.NeutralInk),
                    modifier = Modifier.testTag("quiz_finish_button"),
                ) {
                    Text("Finish")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Question $displayNumber of $totalCount",
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.ink,
                    modifier = Modifier.testTag("quiz_progress_label"),
                )
                Text(
                    text = "Reds: ${uiState.session.redFlashCount}",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (uiState.session.redFlashCount > 0) BolBuddyColors.RedInk else BolBuddyColors.MutedText,
                    modifier = Modifier.testTag("quiz_red_count_label"),
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            LinearProgressIndicator(
                progress = {
                    if (totalCount == 0) 0f else uiState.session.attemptedCount.toFloat() / totalCount.toFloat()
                },
                modifier = Modifier.fillMaxWidth().height(8.dp),
            )

            if (uiState.ttsAvailability != TtsVoiceAvailability.READY) {
                Spacer(modifier = Modifier.height(10.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.AmberBg),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Offline English TTS voice missing — install in Android TTS settings for audio prompts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = BolBuddyColors.AmberInk,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                                }
                            },
                        ) {
                            Text("Settings")
                        }
                    }
                }
            }

            if (!hasMicPermission) {
                Spacer(modifier = Modifier.height(20.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text("Microphone Access Needed", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "BolBuddy listens 100% offline for your spoken answers.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = BolBuddyColors.MutedText,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            modifier = Modifier.fillMaxWidth().testTag("quiz_grant_mic_button"),
                        ) {
                            Text("Allow Microphone")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quiz_question_card"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 38.dp, horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = when (uiState.turnPhase) {
                            OralQuizTurnPhase.SPEAKING_PROMPT -> uiState.statusHint ?: "Listen..."
                            OralQuizTurnPhase.LISTENING -> uiState.statusHint ?: "Your turn! Say the answer"
                            OralQuizTurnPhase.CORRECT_FEEDBACK -> "Correct!"
                            OralQuizTurnPhase.WRONG_FEEDBACK -> uiState.correctionBanner ?: "Check answer"
                            OralQuizTurnPhase.IDLE -> "Ready"
                            OralQuizTurnPhase.FINISHED -> "Done"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.accent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("quiz_phase_label"),
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = activeQuestion?.displayPrompt ?: "All Done!",
                        style = MaterialTheme.typography.displayLarge,
                        color = BolBuddyColors.NeutralInk,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("quiz_prompt_text"),
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            val pulseScale by animateFloatAsState(
                targetValue = if (uiState.isListening) 1f + (uiState.micAmplitude * 0.35f) else 1f,
                animationSpec = tween(durationMillis = 120),
                label = "quizMicPulse",
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(palette.accent.copy(alpha = 0.18f)),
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
                        uiState.turnPhase == OralQuizTurnPhase.SPEAKING_PROMPT -> "Speaking question..."
                        uiState.isListening -> if (uiState.session.waitOnMistake) "Listening (Wait mode)" else "Listening..."
                        else -> "Paused"
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.ink,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Controls: Repeat Question, Done (if speaking), Skip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onRepeatPrompt,
                    enabled = hasMicPermission && !uiState.session.isFinished,
                    modifier = Modifier.weight(1f).testTag("quiz_repeat_btn"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Repeat")
                }

                Button(
                    onClick = onDoneSpeaking,
                    enabled = uiState.turnPhase == OralQuizTurnPhase.LISTENING && uiState.liveTranscript.isNotBlank(),
                    modifier = Modifier.weight(1f).testTag("quiz_done_btn"),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Done")
                }

                OutlinedButton(
                    onClick = onSkipQuestion,
                    enabled = hasMicPermission && !uiState.session.isFinished &&
                        uiState.turnPhase != OralQuizTurnPhase.CORRECT_FEEDBACK,
                    modifier = Modifier.weight(1f).testTag("quiz_skip_btn"),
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
                            .testTag("quiz_debug_transcript_text"),
                    )
                }
            }
        }
    }
}
