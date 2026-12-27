package com.bolbuddy.ui.kids

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.UserPreferences
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.backup.CloudBackupSupport
import com.bolbuddy.backup.openScreenLockSettings
import com.bolbuddy.backup.rememberCloudBackupSupport
import com.bolbuddy.reminders.rememberReminderPermission
import com.bolbuddy.ui.components.ConfirmDelete
import com.bolbuddy.ui.components.Languages
import com.bolbuddy.ui.components.PackDownload
import com.bolbuddy.ui.components.PageHeader
import com.bolbuddy.ui.components.PickTile
import com.bolbuddy.ui.components.languageName
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.home.classTitle
import com.bolbuddy.ui.theme.BolBuddyColors
import com.bolbuddy.voice.VoicePackState

private const val BYTES_PER_MEGABYTE = 1_000_000L

/** "For parents": every choice that is not the child's. The way in asks a sum, so nothing here asks again. */
@Composable
fun ParentsScreen(
    kids: List<KidProfileEntity>,
    preferences: UserPreferences,
    packs: VoicePackState,
    onSelectLanguage: (languageTag: String) -> Unit,
    onChangePreferences: ((UserPreferences) -> UserPreferences) -> Unit,
    onUpdateKid: (kidId: Long, name: String, classLabel: String) -> Unit,
    onRemoveKid: (kidId: Long) -> Unit,
    onDownloadHindi: () -> Unit,
    onCancelHindi: () -> Unit,
    onDownloadVoice: () -> Unit,
    onCancelVoice: () -> Unit,
    onOpenLicenses: () -> Unit,
    onBack: () -> Unit,
    ttsEngine: TtsEngine? = null,
    backupSupport: CloudBackupSupport = rememberCloudBackupSupport(),
) {
    val reader = rememberPageReader(ttsEngine)
    val incomplete = stringResource(R.string.kid_incomplete)
    Column(modifier = Modifier.fillMaxSize().background(BolBuddyColors.PageBackground).navigationBarsPadding().imePadding()) {
        PageHeader(
            title = stringResource(R.string.kid_parents),
            subtitle = null,
            pageText = stringResource(R.string.parents_read),
            reader = reader,
            onBack = onBack,
            color = BolBuddyColors.NeutralInk,
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
        ) {
            Section(R.string.settings_language) {
                val current = stringResource(R.string.speech_language)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.selectableGroup()) {
                    Languages.forEach { tag ->
                        PickTile(
                            text = languageName(tag),
                            isPicked = tag == current,
                            onPick = { onSelectLanguage(tag) },
                            modifier = Modifier.weight(1f).testTag("language_$tag"),
                            color = BolBuddyColors.SoftBlueBg,
                        )
                    }
                }
            }
            Section(R.string.parents_children) {
                Children(
                    kids = kids,
                    onUpdate = onUpdateKid,
                    onRemove = onRemoveKid,
                    onIncomplete = {
                        reader.stop()
                        reader.toggle(incomplete)
                    },
                )
            }
            Section(null) { Switches(preferences, backupSupport, onChangePreferences) }
            Section(R.string.parents_listening) {
                if (packs.englishStatus is ModelPackStatus.Ready) Ready(stringResource(R.string.listening_english_ready))
                if (packs.isHindiReady) {
                    Ready(stringResource(R.string.listening_hindi_ready))
                } else {
                    Text(stringResource(R.string.hindi_needed_text), style = MaterialTheme.typography.bodyLarge)
                }
                PackDownload(packs.hindiStatus, packs.hindiError != null, "hindi", onDownloadHindi, onCancelHindi)
            }
            packs.mithuPack?.let { pack ->
                Section(R.string.settings_voice, Modifier.testTag("mithu_voice_card")) {
                    when {
                        packs.mithuTooSlow -> Text(stringResource(R.string.settings_voice_too_slow), style = MaterialTheme.typography.bodyLarge)
                        packs.mithuDirPath != null -> Ready(stringResource(R.string.settings_voice_ready))
                        else -> {
                            val megabytes = (pack.sizeBytes / BYTES_PER_MEGABYTE).toInt()
                            Text(stringResource(R.string.settings_voice_offer, megabytes), style = MaterialTheme.typography.bodyLarge)
                            PackDownload(packs.mithuStatus, hasFailed = false, "mithu_voice", onDownloadVoice, onCancelVoice)
                        }
                    }
                }
            }
            Section(null, Modifier.clickable(role = Role.Button, onClick = onOpenLicenses).testTag("open_licenses_button")) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.parents_privacy), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = stringResource(R.string.parents_privacy_detail),
                            style = MaterialTheme.typography.bodyMedium,
                            color = BolBuddyColors.MutedText,
                        )
                    }
                    Icon(painterResource(R.drawable.ic_next), contentDescription = null)
                }
            }
        }
    }
}

@Composable
private fun Section(title: Int?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(BolBuddyColors.CardSurface, RoundedCornerShape(16.dp))
            .then(modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        if (title != null) {
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
        }
        content()
    }
}

/** Name, class and removing a child. One child is open at a time. */
@Composable
private fun Children(
    kids: List<KidProfileEntity>,
    onUpdate: (kidId: Long, name: String, classLabel: String) -> Unit,
    onRemove: (kidId: Long) -> Unit,
    onIncomplete: () -> Unit,
) {
    var openKidId by rememberSaveable { mutableStateOf<Long?>(null) }
    var kidToRemove by rememberSaveable { mutableStateOf<Long?>(null) }
    kids.forEach { kid ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { openKidId = if (openKidId == kid.id) null else kid.id }
                .heightIn(min = 48.dp)
                .testTag("change_kid_${kid.id}"),
        ) {
            Text(
                text = stringResource(R.string.kid_and_class, kid.name, classTitle(kid.activeClass)),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(stringResource(R.string.parents_change), style = MaterialTheme.typography.titleSmall, color = BolBuddyColors.PrimaryBlue)
        }
        if (openKidId == kid.id) {
            KidForm(
                kid = kid,
                onSave = { name, classLabel ->
                    openKidId = null
                    onUpdate(kid.id, name, classLabel)
                },
                onIncomplete = onIncomplete,
            )
            if (kids.size > 1) { // the app always needs one child
                TextButton(onClick = { kidToRemove = kid.id }, modifier = Modifier.fillMaxWidth().testTag("remove_kid")) {
                    Text(
                        text = stringResource(R.string.kid_remove, kid.name),
                        style = MaterialTheme.typography.titleSmall,
                        color = BolBuddyColors.RedInk,
                    )
                }
            }
        }
        if (kidToRemove == kid.id) {
            ConfirmDelete(
                title = stringResource(R.string.delete_title, kid.name),
                consequence = stringResource(R.string.kid_remove_text, kid.name),
                onDismiss = { kidToRemove = null },
            ) {
                openKidId = null
                onRemove(kid.id)
            }
        }
    }
}

@Composable
private fun Switches(preferences: UserPreferences, backupSupport: CloudBackupSupport, onChange: ((UserPreferences) -> UserPreferences) -> Unit) {
    val permission = rememberReminderPermission()
    val context = LocalContext.current
    Column {
        SwitchRow(
            name = "reminders",
            title = R.string.switch_reminders,
            detail = stringResource(if (preferences.remindersEnabled == true && !permission.isAllowed) R.string.switch_reminders_blocked else R.string.switch_reminders_detail),
            isOn = preferences.remindersEnabled == true && permission.isAllowed,
        ) { on ->
            onChange { it.copy(remindersEnabled = on) }
            if (on) permission.ask()
        }
        SwitchRow("read_pages", R.string.switch_read, stringResource(R.string.switch_read_detail), preferences.readPagesAloud) { on ->
            onChange { it.copy(readPagesAloud = on) }
        }
        SwitchRow("parent_lock", R.string.switch_lock, stringResource(R.string.switch_lock_detail), preferences.parentLockEnabled) { on ->
            onChange { it.copy(parentLockEnabled = on) }
        }
        SwitchRow("wait_on_mistake", R.string.switch_wait, stringResource(R.string.switch_wait_detail), preferences.waitOnMistakeDefault) { on ->
            onChange { it.copy(waitOnMistakeDefault = on) }
        }
        SwitchRow("noisy_room", R.string.switch_noisy, stringResource(R.string.switch_noisy_detail), preferences.noisyRoomFilterEnabled) { on ->
            onChange { it.copy(noisyRoomFilterEnabled = on) }
        }
        SwitchRow("vibration", R.string.switch_vibrate, stringResource(R.string.switch_vibrate_detail), preferences.hapticsEnabled) { on ->
            onChange { it.copy(hapticsEnabled = on) }
        }
        SwitchRow("heard_words", R.string.switch_heard, stringResource(R.string.switch_heard_detail), preferences.debugTranscriptEnabled) { on ->
            onChange { it.copy(debugTranscriptEnabled = on) }
        }
        SwitchRow(
            name = "cloud_backup",
            title = R.string.settings_backup,
            detail = stringResource(
                when {
                    backupSupport == CloudBackupSupport.UNAVAILABLE -> R.string.settings_backup_unavailable
                    backupSupport == CloudBackupSupport.NEEDS_SCREEN_LOCK -> R.string.settings_backup_needs_lock
                    preferences.cloudBackupEnabled -> R.string.settings_backup_on
                    else -> R.string.settings_backup_off
                },
            ),
            isOn = preferences.cloudBackupEnabled && backupSupport == CloudBackupSupport.READY,
            isLast = true,
            isEnabled = backupSupport != CloudBackupSupport.UNAVAILABLE,
        ) { on ->
            onChange { it.copy(cloudBackupEnabled = on) }
            if (backupSupport == CloudBackupSupport.NEEDS_SCREEN_LOCK) openScreenLockSettings(context)
        }
    }
}

@Composable
private fun SwitchRow(
    name: String,
    title: Int,
    detail: String,
    isOn: Boolean,
    isLast: Boolean = false,
    isEnabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = isOn, enabled = isEnabled, role = Role.Switch, onValueChange = onChange)
            .testTag("${name}_switch")
            .padding(vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = BolBuddyColors.MutedText)
        }
        Switch(
            checked = isOn,
            onCheckedChange = null, // the whole row is the switch
            enabled = isEnabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = BolBuddyColors.PrimaryBlue,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = BolBuddyColors.MutedText,
                uncheckedBorderColor = BolBuddyColors.MutedText,
            ),
        )
    }
    if (!isLast) HorizontalDivider(color = BolBuddyColors.CardEdge)
}

@Composable
private fun Ready(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_tick), contentDescription = null, tint = BolBuddyColors.GreenInk)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
