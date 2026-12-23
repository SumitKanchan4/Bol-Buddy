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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.domain.KidAvatarStyle
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * `Settings` tab keeping profile customization (no Sex field), `Parent Lock`, audio filters,
 * `Auto-Read Mistakes on Finish`, offline Voice Packs, and Open Source Licenses neatly organized.
 */
@Composable
internal fun SettingsTabContent(
    uiState: HomeUiState,
    onEditProfile: () -> Unit,
    onAddProfile: () -> Unit,
    onOpenClassPicker: () -> Unit,
    onToggleParentLock: (Boolean) -> Unit,
    onToggleCloudBackup: (Boolean) -> Unit,
    onToggleAutoReadMistakes: (Boolean) -> Unit,
    onToggleWaitOnMistake: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleNoisyRoomFilter: (Boolean) -> Unit,
    onToggleDebugTranscript: (Boolean) -> Unit,
    onDownloadHindiPack: () -> Unit,
    onCancelHindiPack: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    val profile = uiState.profile
    val avatar = KidAvatarStyle.fromKey(profile?.avatarKey)

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().testTag("settings_list"),
    ) {
        // Active Kid Profile Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${avatar.emoji} ${profile?.name ?: "Learner"} (${uiState.activeClass})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            val agePart = profile?.ageYears?.let { "Age $it · " }.orEmpty()
                            Text(
                                text = "${agePart}Latest Class: ${uiState.highestClass}",
                                style = MaterialTheme.typography.bodySmall,
                                color = BolBuddyColors.MutedText,
                            )
                        }
                        OutlinedButton(
                            onClick = onEditProfile,
                            modifier = Modifier.testTag("settings_edit_profile_btn"),
                        ) {
                            Text("Edit")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onOpenClassPicker,
                            modifier = Modifier.weight(1f).testTag("settings_change_class_btn"),
                        ) {
                            Text("Class / Promote")
                        }
                        OutlinedButton(
                            onClick = onAddProfile,
                            modifier = Modifier.weight(1f).testTag("settings_add_profile_btn"),
                        ) {
                            Text("+ Kid Profile")
                        }
                    }
                }
            }
        }

        // Parent & Audio Controls Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Parent & Audio Controls",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    SettingToggleRow(
                        title = "Parent Lock",
                        subtitle = "Require grown-up math check for Settings & Edits",
                        checked = uiState.preferences.parentLockEnabled,
                        onCheckedChange = onToggleParentLock,
                        tag = "parent_lock_switch",
                    )
                    HorizontalDivider(color = BolBuddyColors.PageBackground)
                    SettingToggleRow(
                        title = stringResource(R.string.settings_backup),
                        subtitle = stringResource(
                            if (uiState.preferences.cloudBackupEnabled) R.string.settings_backup_on else R.string.settings_backup_off,
                        ),
                        checked = uiState.preferences.cloudBackupEnabled,
                        onCheckedChange = onToggleCloudBackup,
                        tag = "cloud_backup_switch",
                    )
                    HorizontalDivider(color = BolBuddyColors.PageBackground)
                    SettingToggleRow(
                        title = "Auto-Read Mistakes on Finish",
                        subtitle = "Speak missed answers automatically at session end",
                        checked = uiState.preferences.autoReadMistakesOnFinish,
                        onCheckedChange = onToggleAutoReadMistakes,
                        tag = "auto_read_mistakes_switch",
                    )
                    HorizontalDivider(color = BolBuddyColors.PageBackground)
                    SettingToggleRow(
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
                    HorizontalDivider(color = BolBuddyColors.PageBackground)
                    SettingToggleRow(
                        title = "Gentle Vibration",
                        subtitle = "Haptic pulse when Red flashes",
                        checked = uiState.preferences.hapticsEnabled,
                        onCheckedChange = onToggleHaptics,
                        tag = "haptics_switch",
                    )
                    HorizontalDivider(color = BolBuddyColors.PageBackground)
                    SettingToggleRow(
                        title = "Noisy Room Filter",
                        subtitle = "Hardware mic noise suppression for busy rooms",
                        checked = uiState.preferences.noisyRoomFilterEnabled,
                        onCheckedChange = onToggleNoisyRoomFilter,
                        tag = "noisy_room_filter_switch",
                    )
                    HorizontalDivider(color = BolBuddyColors.PageBackground)
                    SettingToggleRow(
                        title = "Show Live Heard Words",
                        subtitle = "Display live speech transcript while practicing",
                        checked = uiState.preferences.debugTranscriptEnabled,
                        onCheckedChange = onToggleDebugTranscript,
                        tag = "debug_transcript_switch",
                    )
                }
            }
        }

        // Offline Voice Packs Card
        item {
            HindiVoiceStatusCard(
                status = uiState.voicePackState.hindiStatus,
                error = uiState.voicePackState.hindiError,
                onDownload = onDownloadHindiPack,
                onCancel = onCancelHindiPack,
            )
        }

        // Privacy & Licenses
        item {
            Card(
                onClick = onOpenLicenses,
                colors = CardDefaults.cardColors(containerColor = BolBuddyColors.CardSurface),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().testTag("open_licenses_button"),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Open Source Licenses & Privacy",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "100% offline speech · Zero ads · Commercial notices",
                            style = MaterialTheme.typography.bodySmall,
                            color = BolBuddyColors.MutedText,
                        )
                    }
                    Text("→", style = MaterialTheme.typography.titleMedium, color = BolBuddyColors.PrimaryBlue)
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.MutedText)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
        )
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
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Offline Voice Packs",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "English Voice: Ready (Parakeet 110M)",
                style = MaterialTheme.typography.bodySmall,
                color = BolBuddyColors.GreenInk,
            )
            when (status) {
                is ModelPackStatus.Ready -> {
                    Text(
                        text = "Hindi Voice: Ready (Offline IndicConformer)",
                        style = MaterialTheme.typography.bodySmall,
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
                    Text("Downloading Hindi Voice (${(progress * 100).toInt()}%)...", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
                is ModelPackStatus.Verifying -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp))
                        Text("Verifying Hindi voice pack...", style = MaterialTheme.typography.bodySmall)
                    }
                }
                else -> {
                    val errText = error ?: (status as? ModelPackStatus.Failed)?.message
                    Text(
                        text = "Hindi Voice Pack (~173 MB, optional for Hindi poems & Q&A)",
                        style = MaterialTheme.typography.bodySmall,
                        color = BolBuddyColors.MutedText,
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
