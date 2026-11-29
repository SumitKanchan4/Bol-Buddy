package com.bolbuddy.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * First-run setup screen ensuring the Parakeet 110M + Silero VAD offline voice pack (~97 MB)
 * is downloaded from GitHub Releases and verified via SHA-256 before practice starts.
 */
@Composable
fun ModelSetupScreen(
    uiState: ModelSetupUiState,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenLicenses: () -> Unit,
    onModelReady: (String) -> Unit,
) {
    LaunchedEffect(uiState.modelDirPath) {
        uiState.modelDirPath?.let(onModelReady)
    }

    Scaffold(containerColor = BolBuddyColors.PageBackground) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = null,
                tint = BolBuddyColors.PrimaryBlue,
                modifier = Modifier.size(72.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "BolBuddy Offline Voice Setup",
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            val pack = uiState.primaryPack
            val sizeMb = pack?.let { (it.sizeBytes / (1024f * 1024f)).toInt().coerceAtLeast(1) }
            val sizeLabel = if (sizeMb != null) "~$sizeMb MB" else "offline voice model"
            Text(
                text = "One-time Wi-Fi download ($sizeLabel) from GitHub Releases. Everything stays 100% private and offline on your phone afterward.",
                style = MaterialTheme.typography.bodyLarge,
                color = BolBuddyColors.MutedText,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = pack?.name ?: "Parakeet 110M Offline Voice Pack",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "License: ${pack?.license ?: "CC-BY-4.0 / Apache-2.0 / MIT"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BolBuddyColors.MutedText,
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    when (val status = uiState.packStatus) {
                        ModelPackStatus.NotInstalled -> {
                            if (uiState.isLoadingManifest) {
                                CircularProgressIndicator()
                            } else {
                                Button(
                                    onClick = onStartDownload,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .testTag("download_model_button"),
                                ) {
                                    Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("Download Offline Voice Pack")
                                }
                            }
                        }
                        is ModelPackStatus.Downloading -> {
                            val mbDone = status.bytesDownloaded / (1024f * 1024f)
                            val mbTotal = (status.totalBytes.coerceAtLeast(1L)) / (1024f * 1024f)
                            LinearProgressIndicator(
                                progress = { status.progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Downloading %.1f / %.1f MB".format(mbDone, mbTotal),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(onClick = onCancelDownload) {
                                Text("Cancel")
                            }
                        }
                        ModelPackStatus.Verifying -> {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Verifying SHA-256 checksum...")
                        }
                        ModelPackStatus.Extracting -> {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Unpacking offline voice engine...")
                        }
                        is ModelPackStatus.Ready -> {
                            Text("Voice pack ready!", color = BolBuddyColors.GreenAccent)
                        }
                        is ModelPackStatus.Failed -> {
                            Text(
                                text = status.message,
                                color = BolBuddyColors.RedAccent,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onStartDownload,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("retry_download_button"),
                            ) {
                                Text("Retry Download")
                            }
                        }
                    }

                    if (uiState.errorMessage != null && uiState.packStatus !is ModelPackStatus.Failed) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = uiState.errorMessage,
                            color = BolBuddyColors.RedAccent,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            TextButton(
                onClick = onOpenLicenses,
                modifier = Modifier.testTag("setup_licenses_button"),
            ) {
                Text("Open Source Licenses & Privacy")
            }
        }
    }
}
