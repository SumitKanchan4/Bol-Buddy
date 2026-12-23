package com.bolbuddy.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bolbuddy.R
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.domain.ClassCatalog
import com.bolbuddy.core.domain.KidAvatarStyle
import com.bolbuddy.core.domain.ParentLockChallenge
import com.bolbuddy.core.domain.PoemTextNormalizer
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * Top bar Profile Switcher dropdown displaying ONLY the learner's avatar + name on the trigger pill.
 */
/** The child's name and class. Tapping it changes the child. */
@Composable
internal fun KidSwitcher(
    profiles: List<KidProfileEntity>,
    activeProfile: KidProfileEntity?,
    onSelectProfile: (Long) -> Unit,
    onAddNewProfile: () -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { isOpen = true },
            shape = CircleShape,
            color = BolBuddyColors.DeepBlue,
            contentColor = Color.White,
            modifier = Modifier.testTag("profile_dropdown_button"),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp),
            ) {
                Text(
                    text = activeProfile?.let { stringResource(R.string.kid_and_class, it.name, it.activeClass) }
                        ?: stringResource(R.string.kid_default_name),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_down),
                    contentDescription = stringResource(R.string.kid_switch),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        ProfileSwitcherDropdown(
            expanded = isOpen,
            profiles = profiles,
            activeProfileId = activeProfile?.id,
            onDismiss = { isOpen = false },
            onSelectProfile = onSelectProfile,
            onAddNewProfile = onAddNewProfile,
        )
    }
}

@Composable
private fun ProfileSwitcherDropdown(
    expanded: Boolean,
    profiles: List<KidProfileEntity>,
    activeProfileId: Long?,
    onDismiss: () -> Unit,
    onSelectProfile: (Long) -> Unit,
    onAddNewProfile: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        profiles.forEach { prof ->
            val avatar = KidAvatarStyle.fromKey(prof.avatarKey)
            val isCurrent = prof.id == activeProfileId
            DropdownMenuItem(
                text = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${avatar.emoji} ${prof.name}",
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (isCurrent) stringResource(R.string.kid_active) else prof.activeClass,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isCurrent) BolBuddyColors.PrimaryBlue else BolBuddyColors.MutedText,
                        )
                    }
                },
                onClick = {
                    onDismiss()
                    onSelectProfile(prof.id)
                },
                modifier = Modifier.testTag("profile_menu_item_${prof.id}"),
            )
        }
        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(R.string.kid_add),
                    color = BolBuddyColors.PrimaryBlue,
                    fontWeight = FontWeight.Bold,
                )
            },
            onClick = {
                onDismiss()
                onAddNewProfile()
            },
            modifier = Modifier.testTag("add_kid_profile_menu_item"),
        )
    }
}

/**
 * Privacy-safe Kid Profile Create/Edit dialog (`Avatar Style`, `First Name`, optional `Age`, initial `Class` — zero Sex field).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KidProfileEditorDialog(
    initialProfile: KidProfileEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, avatarKey: String, ageYears: Int?, initialClass: String) -> Unit,
) {
    val isEditing = initialProfile != null
    var name by remember(initialProfile) { mutableStateOf(initialProfile?.name.orEmpty()) }
    var avatarKey by remember(initialProfile) {
        mutableStateOf(initialProfile?.avatarKey ?: KidAvatarStyle.DINO.key)
    }
    var ageText by remember(initialProfile) {
        mutableStateOf(initialProfile?.ageYears?.toString().orEmpty())
    }
    var selectedClass by remember(initialProfile) {
        mutableStateOf(initialProfile?.activeClass ?: "Class 1")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "Edit Kid Profile" else "Add Kid Profile") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text("Avatar Style", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    KidAvatarStyle.entries.forEach { style ->
                        FilterChip(
                            selected = avatarKey == style.key,
                            onClick = { avatarKey = style.key },
                            label = { Text("${style.emoji} ${style.label}") },
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Child First Name") },
                    modifier = Modifier.fillMaxWidth().testTag("profile_name_input"),
                )
                OutlinedTextField(
                    value = ageText,
                    onValueChange = { raw -> ageText = raw.filter { it.isDigit() }.take(2) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text("Age (optional)") },
                    placeholder = { Text("e.g. 8") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!isEditing) {
                    Text("Current Class", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ClassCatalog.ALL_CLASSES.forEach { cls ->
                            FilterChip(
                                selected = selectedClass == cls,
                                onClick = { selectedClass = cls },
                                label = { Text(cls) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val age = ageText.toIntOrNull()?.takeIf { it in 2..18 }
                    onSave(name.trim(), avatarKey, age, selectedClass)
                },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("save_kid_profile_btn"),
            ) {
                Text(if (isEditing) "Save" else "Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/**
 * Class selector & promotion modal triggered from Card 1 on `Home`, preserving highest class as `Latest`
 * while letting users switch back or promote (`Archive` vs `Delete`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClassPickerDialog(
    profileName: String,
    activeClass: String,
    highestClass: String,
    existingClasses: List<String>,
    onDismiss: () -> Unit,
    onSelectExistingClass: (String) -> Unit,
    onPromoteWithConfirm: (targetClass: String, deleteOldAssets: Boolean) -> Unit,
) {
    val nextClass = remember(highestClass) { ClassCatalog.nextPromotionClass(highestClass) }
    var pendingPromoteClass by remember { mutableStateOf<String?>(null) }

    if (pendingPromoteClass != null) {
        val target = pendingPromoteClass!!
        AlertDialog(
            onDismissRequest = { pendingPromoteClass = null },
            title = { Text("Promote $profileName: $highestClass → $target?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Sets $target as Latest. Multiplication Tables stay saved across all classes. What should we do with $highestClass subjects and chapters?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BolBuddyColors.MutedText,
                    )
                    Button(
                        onClick = { onPromoteWithConfirm(target, false) },
                        modifier = Modifier.fillMaxWidth().testTag("promote_keep_archive_btn"),
                    ) {
                        Text("Keep in Archive (Recommended)")
                    }
                    OutlinedButton(
                        onClick = { onPromoteWithConfirm(target, true) },
                        border = BorderStroke(1.dp, BolBuddyColors.RedAccent),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = BolBuddyColors.RedInk),
                        modifier = Modifier.fillMaxWidth().testTag("promote_delete_old_btn"),
                    ) {
                        Text("Delete $highestClass Chapters")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pendingPromoteClass = null }) { Text("Back") }
            },
        )
        return
    }

    val classOptions = remember(existingClasses, highestClass) {
        (existingClasses + highestClass).distinct().sortedBy { ClassCatalog.classOrderIndex(it) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$profileName's Class") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Latest class: $highestClass (saved automatically). Switch class or promote:",
                    style = MaterialTheme.typography.bodySmall,
                    color = BolBuddyColors.MutedText,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    classOptions.forEach { cls ->
                        val isLatest = cls.equals(highestClass, ignoreCase = true)
                        FilterChip(
                            selected = cls.equals(activeClass, ignoreCase = true),
                            onClick = { onSelectExistingClass(cls) },
                            label = { Text(if (isLatest) "$cls (Latest)" else cls) },
                        )
                    }
                }
                if (nextClass != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = { pendingPromoteClass = nextClass },
                        modifier = Modifier.fillMaxWidth().testTag("promote_to_next_class_btn"),
                    ) {
                        Text("Promote to $nextClass →")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

/**
 * Grown-up multiplication check, shown when `Parent Lock` is on and before every choice only a parent may make.
 */
@Composable
internal fun ParentLockDialog(
    actionLabel: String,
    challenge: ParentLockChallenge,
    onUnlockSuccess: () -> Unit,
    onDismiss: () -> Unit,
) {
    var wrongAttempt by remember(challenge) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = BolBuddyColors.PrimaryBlue) },
        title = { Text("Parent Check") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Solve to unlock: $actionLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BolBuddyColors.MutedText,
                )
                Text(
                    text = challenge.prompt,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                )
                if (wrongAttempt) {
                    Text(
                        text = "Ask a grown-up to try again!",
                        style = MaterialTheme.typography.bodySmall,
                        color = BolBuddyColors.RedAccent,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    challenge.options.forEach { option ->
                        OutlinedButton(
                            onClick = {
                                if (option == challenge.correctAnswer) {
                                    onUnlockSuccess()
                                } else {
                                    wrongAttempt = true
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("parent_lock_opt_$option"),
                        ) {
                            Text("$option", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/**
 * 4-way `+ Add Content` chooser (`Camera Scan`, `Pick Image`, `Paste / Type Text`, `Voice Dictate`).
 */
@Composable
internal fun AddMaterialMethodDialog(
    title: String,
    onDismiss: () -> Unit,
    onCameraScan: () -> Unit,
    onPickImage: () -> Unit,
    onPasteOrType: () -> Unit,
    onVoiceDictate: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Choose how to add Poems, Q&A, Blanks, or Word Meanings:",
                    style = MaterialTheme.typography.bodySmall,
                    color = BolBuddyColors.MutedText,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    AddMethodTile(
                        icon = { Icon(Icons.Outlined.CameraAlt, contentDescription = null) },
                        label = "Camera Scan",
                        subtitle = "Multi-page OCR",
                        onClick = onCameraScan,
                        modifier = Modifier.weight(1f).testTag("add_method_camera"),
                    )
                    AddMethodTile(
                        icon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                        label = "Pick Image",
                        subtitle = "Gallery photo",
                        onClick = onPickImage,
                        modifier = Modifier.weight(1f).testTag("add_method_gallery"),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    AddMethodTile(
                        icon = { Icon(Icons.Outlined.EditNote, contentDescription = null) },
                        label = "Paste / Type",
                        subtitle = "Auto-split cards",
                        onClick = onPasteOrType,
                        modifier = Modifier.weight(1f).testTag("add_method_manual"),
                    )
                    AddMethodTile(
                        icon = { Icon(Icons.Rounded.Mic, contentDescription = null, tint = BolBuddyColors.PrimaryBlue) },
                        label = "Voice Dictate",
                        subtitle = "Speak Q -> A",
                        onClick = onVoiceDictate,
                        highlighted = true,
                        modifier = Modifier.weight(1f).testTag("add_method_dictate"),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun AddMethodTile(
    icon: @Composable () -> Unit,
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (highlighted) BolBuddyColors.SoftBlueBg else BolBuddyColors.PageBackground,
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) BolBuddyColors.PrimaryBlue else ColorTokensBorder,
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            icon()
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = BolBuddyColors.MutedText)
        }
    }
}

private val ColorTokensBorder = androidx.compose.ui.graphics.Color(0xFFE2E8F0)

@Composable
internal fun CreateSubjectDialog(
    classLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, languageTag: String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var lang by remember { mutableStateOf(PoemTextNormalizer.LANG_ENGLISH) }
    val showLanguagePicker = !ClassCatalog.isFixedLanguageSubject(name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Subject ($classLabel)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Subject Name") },
                    placeholder = { Text("e.g. Science, EVS, History") },
                    modifier = Modifier.fillMaxWidth().testTag("new_subject_name_input"),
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
                onClick = { onConfirm(name.trim(), ClassCatalog.defaultLanguageForSubject(name, lang)) },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("confirm_create_subject_btn"),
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
internal fun CreateChapterDialog(
    subjectName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Chapter ($subjectName)") },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                label = { Text("Chapter / Lesson Name") },
                placeholder = { Text("e.g. Ch. 1: How Plants Grow") },
                modifier = Modifier.fillMaxWidth().testTag("new_chapter_name_input"),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title.trim()) },
                enabled = title.trim().isNotEmpty(),
                modifier = Modifier.testTag("confirm_create_chapter_btn"),
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
