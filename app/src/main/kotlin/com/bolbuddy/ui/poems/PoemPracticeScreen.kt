package com.bolbuddy.ui.poems

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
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
import com.bolbuddy.core.domain.PoemLineStatus
import com.bolbuddy.core.domain.PoemLineStep
import com.bolbuddy.core.domain.StickerProgress
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.practice.PoemSummaryScreen
import com.bolbuddy.ui.practice.resolveVisualFeedback
import com.bolbuddy.ui.theme.BolBuddyColors
import com.bolbuddy.ui.theme.resolveFeedbackPalette
import kotlinx.coroutines.delay

/**
 * Replaces visible characters with bullets for API-level-independent blur masking while keeping word lengths legible.
 */
fun maskPoemLineForBlur(line: String): String =
    line.map { ch -> if (ch.isWhitespace()) ch else '•' }.joinToString("")

/**
 * Live color-reactive English/Hindi poem recitation route (`Read` vs `Blur` + Hold-to-Peek, Finish summary).
 */
@Composable
fun PoemPracticeRouteScreen(
    uiState: PoemPracticeUiState,
    hapticsEnabled: Boolean,
    showDebugTranscript: Boolean,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onToggleBlur: () -> Unit,
    onSetPeeking: (Boolean) -> Unit,
    onDownloadHindiPack: () -> Unit,
    onCancelHindiDownload: () -> Unit,
    onFinish: () -> Unit,
    onPracticeAgain: () -> Unit,
    onBackHome: () -> Unit,
    ttsEngine: TtsEngine? = null,
    autoReadMistakes: Boolean = false,
    stickerProgress: StickerProgress? = null,
    autoRequestPermission: Boolean = true,
    initialPermissionGrantedOverride: Boolean? = null,
) {
    val summary = uiState.session?.summary
    if (uiState.session?.isFinished == true && summary != null) {
        PoemSummaryScreen(
            summary = summary,
            onPracticeAgain = onPracticeAgain,
            onBackHome = onBackHome,
            ttsEngine = ttsEngine,
            autoReadMistakes = autoReadMistakes,
            stickerProgress = stickerProgress,
        )
        return
    }

    if (uiState.isLoadingPoem) {
        Scaffold(containerColor = BolBuddyColors.PageBackground) { inner ->
            Box(
                modifier = Modifier.fillMaxSize().padding(inner),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
        return
    }

    val session = uiState.session
    if (session == null || uiState.loadError != null) {
        Scaffold(containerColor = BolBuddyColors.PageBackground) { inner ->
            Column(
                modifier = Modifier.fillMaxSize().padding(inner).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(uiState.loadError ?: "Poem not available", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onBackHome) { Text("Back") }
            }
        }
        return
    }

    if (uiState.requiresHindiDownload) {
        HindiVoiceRequiredCard(
            poemTitle = session.poemTitle,
            status = uiState.hindiPackStatus,
            error = uiState.hindiPackError,
            onDownload = onDownloadHindiPack,
            onCancel = onCancelHindiDownload,
            onBack = onBackHome,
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
        if (granted && uiState.activeModelDirPath != null) {
            onStartListening()
        }
    }

    var wasStoppedByLifecycle by remember { mutableStateOf(false) }

    LaunchedEffect(hasMicPermission, autoRequestPermission, uiState.activeModelDirPath) {
        if (hasMicPermission) {
            if (uiState.activeModelDirPath != null && !uiState.isListening && !session.isFinished) {
                onStartListening()
            }
        } else if (autoRequestPermission) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(lifecycleOwner, hasMicPermission, uiState.activeModelDirPath) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    wasStoppedByLifecycle = true
                    onStopListening()
                }
                Lifecycle.Event.ON_START -> {
                    if (wasStoppedByLifecycle && hasMicPermission && !session.isFinished && uiState.activeModelDirPath != null) {
                        wasStoppedByLifecycle = false
                        onStartListening()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var redPulseActive by remember { mutableStateOf(false) }
    LaunchedEffect(session.redFlashCount) {
        if (session.redFlashCount > 0) {
            if (hapticsEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            redPulseActive = true
            delay(650L)
            redPulseActive = false
        }
    }

    val effectiveSignal = resolveVisualFeedback(session.feedbackSignal, redPulseActive)
    val palette = resolveFeedbackPalette(effectiveSignal)
    val animatedBg by animateColorAsState(
        targetValue = palette.background,
        animationSpec = tween(durationMillis = 240),
        label = "poemPracticeBg",
    )
    val accentColor = palette.accent

    val listState = rememberLazyListState()
    LaunchedEffect(session.currentLineIndex) {
        if (session.lines.isNotEmpty()) {
            val target = session.currentLineIndex.coerceIn(0, session.lines.lastIndex)
            listState.animateScrollToItem((target - 1).coerceAtLeast(0))
        }
    }

    Scaffold(containerColor = animatedBg) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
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
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }

                Text(
                    text = session.poemTitle,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (session.redFlashCount > 0) BolBuddyColors.RedBg else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.testTag("poem_red_count_badge"),
                ) {
                    Text(
                        text = "Reds: ${session.redFlashCount}",
                        color = if (session.redFlashCount > 0) BolBuddyColors.RedInk else BolBuddyColors.NeutralInk,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Button(
                    onClick = onFinish,
                    colors = ButtonDefaults.buttonColors(containerColor = BolBuddyColors.NeutralInk),
                    modifier = Modifier.testTag("poem_finish_button"),
                ) {
                    Text("Finish")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Mode controls: Read vs Blur toggle + mic status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onToggleBlur,
                    modifier = Modifier.testTag("poem_blur_toggle"),
                ) {
                    Icon(
                        imageVector = if (uiState.isBlurred) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = null,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (uiState.isBlurred) "Blur: ON" else "Read Mode")
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (uiState.isListening) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = when {
                            uiState.asrError != null -> "Voice error"
                            uiState.isListening -> if (session.waitOnMistake) "Listening (Wait)" else "Listening"
                            else -> "Idle"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = BolBuddyColors.MutedText,
                    )
                }
            }

            if (!hasMicPermission) {
                Spacer(modifier = Modifier.height(12.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Microphone Access Needed", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "BolBuddy listens 100% offline to follow your poem line-by-line.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = BolBuddyColors.MutedText,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            modifier = Modifier.fillMaxWidth().testTag("grant_mic_button"),
                        ) {
                            Text("Allow Microphone")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(session.lines, key = { it.index }) { line ->
                    val isCurrent = line.index == session.currentLineIndex && !session.isFinished
                    val hideText = !uiState.linesVisible && line.status != PoemLineStatus.CORRECT
                    PoemLineCard(
                        line = line,
                        isCurrent = isCurrent,
                        currentProgress = if (isCurrent) session.currentLineProgressFraction else 0f,
                        hideText = hideText,
                        accentColor = accentColor,
                    )
                }
            }

            if (uiState.isBlurred) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (uiState.isPeeking) BolBuddyColors.PrimaryBlue else BolBuddyColors.NeutralInk,
                    contentColor = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("hold_to_peek_button")
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    onSetPeeking(true)
                                    try {
                                        awaitRelease()
                                    } finally {
                                        onSetPeeking(false)
                                    }
                                },
                            )
                        },
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = if (uiState.isPeeking) "Peeking..." else "Hold to Peek",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            if (showDebugTranscript && uiState.liveTranscript.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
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
                            .testTag("poem_debug_transcript_text"),
                    )
                }
            }
        }
    }
}

@Composable
private fun PoemLineCard(
    line: PoemLineStep,
    isCurrent: Boolean,
    currentProgress: Float,
    hideText: Boolean,
    accentColor: Color,
) {
    val bgColor = when {
        line.status == PoemLineStatus.CORRECT -> BolBuddyColors.GreenBg
        line.status == PoemLineStatus.WRONG || line.status == PoemLineStatus.MISSED -> BolBuddyColors.RedBg
        isCurrent -> Color.White
        else -> Color.White.copy(alpha = 0.85f)
    }
    val borderMod = if (isCurrent) {
        Modifier.border(2.dp, accentColor, RoundedCornerShape(14.dp))
    } else {
        Modifier
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        modifier = Modifier
            .fillMaxWidth()
            .then(borderMod)
            .testTag("poem_line_${line.index}"),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val textModifier = if (hideText) {
                    val mod = Modifier.weight(1f).alpha(0.45f)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) mod.blur(8.dp) else mod
                } else {
                    Modifier.weight(1f)
                }
                Text(
                    text = if (hideText) maskPoemLineForBlur(line.expectedText) else line.expectedText,
                    style = if (isCurrent) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    modifier = textModifier,
                )
                if (line.status == PoemLineStatus.CORRECT) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Done",
                        tint = BolBuddyColors.GreenAccent,
                    )
                } else if (line.status == PoemLineStatus.WRONG || line.status == PoemLineStatus.MISSED) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = "Missed",
                        tint = BolBuddyColors.RedAccent,
                    )
                }
            }
            if (isCurrent && currentProgress > 0f) {
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { currentProgress },
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                )
            }
        }
    }
}

@Composable
private fun HindiVoiceRequiredCard(
    poemTitle: String,
    status: ModelPackStatus,
    error: String?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(containerColor = BolBuddyColors.PageBackground) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Hindi Voice Needed",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "To listen to \"$poemTitle\" in Hindi offline, download the one-time AI4Bharat Hindi voice pack (~173 MB).",
                style = MaterialTheme.typography.bodyLarge,
                color = BolBuddyColors.MutedText,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(20.dp))

            when (status) {
                is ModelPackStatus.Downloading -> {
                    val progress = if (status.totalBytes > 0L) {
                        (status.bytesDownloaded.toFloat() / status.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Downloading ${(progress * 100).toInt()}%...")
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                        Text("Cancel Download")
                    }
                }
                is ModelPackStatus.Verifying -> {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Verifying and unpacking Hindi model...")
                }
                else -> {
                    val errText = error ?: (status as? ModelPackStatus.Failed)?.message
                    if (errText != null) {
                        Text(
                            text = errText,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    Button(
                        onClick = onDownload,
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("poem_download_hindi_btn"),
                    ) {
                        Text(if (errText != null) "Retry Hindi Voice Download" else "Download Hindi Voice (~173 MB)")
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                        Text("Back to Poems")
                    }
                }
            }
        }
    }
}
