package com.bolbuddy.ui.licenses

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.ui.theme.BolBuddyColors

private data class LicenseEntry(
    val name: String,
    val author: String,
    val license: String,
    val notice: String,
)

private const val FONT_LICENSE = "SIL Open Font License 1.1"

private val openSourceAttributions = listOf(
    LicenseEntry(
        name = "Sherpa-ONNX (2.0.3)",
        author = "Next-gen Kaldi (k2-fsa)",
        license = "Apache License 2.0",
        notice = "On-device speech inference runtime licensed under the Apache License, Version 2.0.",
    ),
    LicenseEntry(
        name = "NVIDIA / Suno Parakeet TDT-CTC 110M (INT8 ONNX)",
        author = "NVIDIA Corporation & Suno AI",
        license = "Creative Commons Attribution 4.0 International (CC-BY-4.0)",
        notice = "Copyright NVIDIA & Suno. Licensed under CC-BY-4.0 (https://creativecommons.org/licenses/by/4.0/); converted to INT8 ONNX via k2-fsa/sherpa-onnx.",
    ),
    LicenseEntry(
        name = "Silero VAD",
        author = "Silero Team",
        license = "MIT License",
        notice = "Voice activity detector ONNX model released under the MIT License.",
    ),
    LicenseEntry(
        name = "AI4Bharat IndicConformer Hindi (INT8 ONNX)",
        author = "AI4Bharat (IIT Madras)",
        license = "MIT License",
        notice = "On-device Hindi Conformer CTC speech recognition model by AI4Bharat (MIT License); quantized ONNX export via sherpa-onnx.",
    ),
    LicenseEntry(
        name = "Kokoro-82M (ONNX)",
        author = "hexgrad",
        license = "Apache License 2.0",
        notice = "Mithu's own voice, with the English word list of the misaki project. Licensed under the Apache License, Version 2.0; converted to ONNX via k2-fsa/sherpa-onnx.",
    ),
    LicenseEntry(
        name = "Noto Emoji (2.042)",
        author = "Google LLC",
        license = "Apache License 2.0",
        notice = "The pictures of the KG topics, saved as WebP. Copyright Google LLC. Licensed under the Apache License, Version 2.0 (https://www.apache.org/licenses/LICENSE-2.0).",
    ),
    LicenseEntry(
        name = "Google ML Kit Text Recognition v2 (Latin & Devanagari)",
        author = "Google LLC",
        license = "Google APIs Terms of Service / Apache License 2.0",
        notice = "Bundled offline on-device OCR models (`com.google.mlkit:text-recognition` & `text-recognition-devanagari`). Processing stays 100% local on-device.",
    ),
    LicenseEntry(
        name = "AndroidX CameraX",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        notice = "Copyright (C) The Android Open Source Project. Licensed under Apache 2.0.",
    ),
    LicenseEntry(
        name = "ONNX Runtime (bundled in Sherpa-ONNX)",
        author = "Microsoft Corporation",
        license = "MIT License",
        notice = "Cross-platform inference engine licensed under the MIT License.",
    ),
    LicenseEntry(
        name = "AndroidX Jetpack (AppCompat, Compose, Room, DataStore, Lifecycle, Navigation, WorkManager)",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        notice = "Copyright (C) The Android Open Source Project. Licensed under Apache 2.0.",
    ),
    LicenseEntry(
        name = "Kotlin, Coroutines & Kotlinx Serialization",
        author = "JetBrains s.r.o.",
        license = "Apache License 2.0",
        notice = "Copyright JetBrains s.r.o. and contributors. Licensed under Apache 2.0.",
    ),
    LicenseEntry(
        name = "Baloo 2 (font)",
        author = "The Baloo 2 Project Authors, Ek Type",
        license = FONT_LICENSE,
        notice = "Copyright 2019 The Baloo 2 Project Authors (https://github.com/EkType/Baloo2). Licence text: https://openfontlicense.org.",
    ),
    LicenseEntry(
        name = "Mukta (font)",
        author = "Girish Dalvi, Ek Type",
        license = FONT_LICENSE,
        notice = "Copyright (c) 2014, Girish Dalvi, Ek Type. All rights reserved. Licence text: https://openfontlicense.org.",
    ),
    LicenseEntry(
        name = "Kalam (font)",
        author = "Indian Type Foundry",
        license = FONT_LICENSE,
        notice = "Copyright (c) 2014, Indian Type Foundry (info@indiantypefoundry.com). Licence text: https://openfontlicense.org.",
    ),
)

/**
 * In-app Open Source Licenses & offline privacy notice screen for commercial Play Store compliance.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    Scaffold(
        containerColor = BolBuddyColors.PageBackground,
        topBar = {
            TopAppBar(
                title = { Text("Open Source Licenses") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("licenses_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("licenses_list"),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.SoftBlueBg),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Offline Privacy Promise",
                            style = MaterialTheme.typography.titleMedium,
                            color = BolBuddyColors.NeutralInk,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.privacy_promise),
                            style = MaterialTheme.typography.bodyMedium,
                            color = BolBuddyColors.NeutralInk,
                        )
                    }
                }
            }

            items(openSourceAttributions) { entry ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(entry.name, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${entry.author} · ${entry.license}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = BolBuddyColors.PrimaryBlue,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = entry.notice,
                            style = MaterialTheme.typography.bodyMedium,
                            color = BolBuddyColors.MutedText,
                        )
                    }
                }
            }
        }
    }
}
