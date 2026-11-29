package com.bolbuddy.ui.practice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bolbuddy.core.domain.FeedbackSignal
import com.bolbuddy.core.domain.StepStatus
import com.bolbuddy.core.domain.TableStep
import com.bolbuddy.ui.theme.BolBuddyColors
import kotlinx.coroutines.delay

/**
 * Full-screen color-reactive Maths table recitation screen (`Neutral Blue`, `Green`, `Red`)
 * paired with [SessionSummaryScreen] once the child taps **Finish**.
 */
@Composable
fun TablePracticeRouteScreen(
    uiState: TablePracticeUiState,
    hapticsEnabled: Boolean,
    showDebugTranscript: Boolean,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onFinish: () -> Unit,
    onPracticeAgain: () -> Unit,
    onBackHome: () -> Unit,
    autoRequestPermission: Boolean = true,
    initialPermissionGrantedOverride: Boolean? = null,
) {
    val summary = uiState.session.summary
    if (uiState.session.isFinished && summary != null) {
        SessionSummaryScreen(
            summary = summary,
            onPracticeAgain = onPracticeAgain,
            onBackHome = onBackHome,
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
            onStartListening()
        }
    }

    var wasStoppedByLifecycle by remember { mutableStateOf(false) }

    LaunchedEffect(hasMicPermission, autoRequestPermission) {
        if (hasMicPermission) {
            onStartListening()
        } else if (autoRequestPermission) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(lifecycleOwner, hasMicPermission) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    wasStoppedByLifecycle = true
                    onStopListening()
                }
                Lifecycle.Event.ON_START -> {
                    if (wasStoppedByLifecycle && hasMicPermission && !uiState.session.isFinished) {
                        wasStoppedByLifecycle = false
                        onStartListening()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Brief visible Red pulse whenever redFlashCount increments (even if skip-lookahead recovers to Green).
    var redPulseActive by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.session.redFlashCount) {
        if (uiState.session.redFlashCount > 0) {
            if (hapticsEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            redPulseActive = true
            delay(650L)
            redPulseActive = false
        }
    }

    val effectiveSignal = resolveVisualFeedback(uiState.session.feedbackSignal, redPulseActive)
    val animatedBg by animateColorAsState(
        targetValue = when (effectiveSignal) {
            FeedbackSignal.NEUTRAL -> BolBuddyColors.SoftBlueBg
            FeedbackSignal.GREEN -> BolBuddyColors.GreenBg
            FeedbackSignal.RED -> BolBuddyColors.RedBg
        },
        animationSpec = tween(durationMillis = 240),
        label = "practiceBg",
    )
    val accentColor = when (effectiveSignal) {
        FeedbackSignal.NEUTRAL -> BolBuddyColors.PrimaryBlue
        FeedbackSignal.GREEN -> BolBuddyColors.GreenAccent
        FeedbackSignal.RED -> BolBuddyColors.RedAccent
    }
    val inkColor = when (effectiveSignal) {
        FeedbackSignal.NEUTRAL -> BolBuddyColors.NeutralInk
        FeedbackSignal.GREEN -> BolBuddyColors.GreenInk
        FeedbackSignal.RED -> BolBuddyColors.RedInk
    }

    Scaffold(containerColor = animatedBg) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = {
                        onStopListening()
                        onBackHome()
                    },
                    modifier = Modifier.testTag("practice_back_button"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = inkColor)
                }

                Text(
                    text = "Table of ${uiState.session.tableNumber}",
                    style = MaterialTheme.typography.titleLarge,
                    color = inkColor,
                )

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (uiState.session.redFlashCount == 0) Color.White.copy(alpha = 0.85f) else BolBuddyColors.RedAccent,
                ) {
                    Text(
                        text = "Reds: ${uiState.session.redFlashCount}",
                        color = if (uiState.session.redFlashCount == 0) inkColor else Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .testTag("red_count_badge"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 10 Step Dots
            StepDotsRow(
                steps = uiState.session.steps,
                activeIndex = uiState.session.currentStepIndex,
            )

            Spacer(modifier = Modifier.weight(1f))

            if (!hasMicPermission) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MicOff,
                            contentDescription = null,
                            tint = BolBuddyColors.PrimaryBlue,
                            modifier = Modifier.size(48.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Microphone Access Needed",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "BolBuddy listens completely offline on this phone to check your recitation.",
                            textAlign = TextAlign.Center,
                            color = BolBuddyColors.MutedText,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("grant_mic_button"),
                        ) {
                            Text("Allow Microphone")
                        }
                    }
                }
            } else {
                // Flashcard
                val allCovered = uiState.session.currentStepIndex >= uiState.session.steps.size
                val cardText = if (allCovered) {
                    "Great job!\nTap Finish"
                } else {
                    val active = uiState.session.activeStep
                    "${active.tableNumber} × ${active.multiplier} = ?"
                }

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color.White.copy(alpha = 0.94f),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(3.dp, accentColor, RoundedCornerShape(28.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 42.dp, horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = cardText,
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = if (allCovered) 34.sp else 54.sp,
                                lineHeight = if (allCovered) 42.sp else 62.sp,
                            ),
                            color = inkColor,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("flashcard_text"),
                        )
                        Spacer(modifier = Modifier.height(18.dp))

                        val pulseScale by animateFloatAsState(
                            targetValue = 1f + (uiState.micAmplitude * 0.45f),
                            animationSpec = tween(durationMillis = 120),
                            label = "micScale",
                        )

                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Listening",
                                tint = accentColor,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = when {
                                uiState.asrError != null -> uiState.asrError
                                uiState.isListening -> if (uiState.session.waitOnMistake) "Listening (Wait Mode)..." else "Listening in Flow..."
                                else -> "Starting offline voice engine..."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (uiState.asrError != null) BolBuddyColors.RedAccent else BolBuddyColors.MutedText,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            if (showDebugTranscript && uiState.liveTranscript.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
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
                            .testTag("debug_transcript_text"),
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = onFinish,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .testTag("finish_button"),
            ) {
                Text(
                    text = "Finish",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun StepDotsRow(
    steps: List<TableStep>,
    activeIndex: Int,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        steps.forEachIndexed { idx, step ->
            val dotColor = when (step.status) {
                StepStatus.CORRECT -> BolBuddyColors.GreenAccent
                StepStatus.WRONG, StepStatus.MISSED -> BolBuddyColors.RedAccent
                StepStatus.SKIPPED_START -> Color(0xFF0D9488)
                StepStatus.PENDING -> if (idx == activeIndex) BolBuddyColors.PrimaryBlue else Color.White.copy(alpha = 0.7f)
            }
            val dotSize = if (idx == activeIndex) 26.dp else 20.dp
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(
                        width = if (idx == activeIndex) 2.dp else 1.dp,
                        color = if (idx == activeIndex) BolBuddyColors.NeutralInk else Color.Black.copy(alpha = 0.12f),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (step.status == StepStatus.CORRECT || step.status == StepStatus.SKIPPED_START) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}
