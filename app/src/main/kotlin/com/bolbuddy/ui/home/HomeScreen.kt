package com.bolbuddy.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.TopicEntity
import com.bolbuddy.core.domain.ChapterShiftHighlight
import com.bolbuddy.core.domain.KidAvatarStyle
import com.bolbuddy.core.domain.ParentLockChallenge
import com.bolbuddy.core.domain.ParentLockGenerator
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * Main 4-tab shell (`Home`, `Subjects`, `Reports`, `Settings`) featuring the top Kid Profile dropdown
 * (Avatar + Name only), stars counter, optional `Parent Lock`, Class selector/promotion, and all primary flows.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onSelectTab: (HomeTab) -> Unit = {},
    onMarkParentUnlocked: () -> Unit = {},
    onSelectProfile: (Long) -> Unit = {},
    onCreateProfile: (name: String, avatarKey: String, ageYears: Int?, initialClass: String) -> Unit = { _, _, _, _ -> },
    onUpdateProfile: (name: String, avatarKey: String, ageYears: Int?) -> Unit = { _, _, _ -> },
    onSwitchActiveClass: (String) -> Unit = {},
    onPromoteClass: (targetClass: String, deleteOldAssets: Boolean) -> Unit = { _, _ -> },
    onOpenTablesFromHome: () -> Unit = {},
    onOpenTablesFromMaths: () -> Unit = {},
    onStartDailyMix: () -> Unit = {},
    onContinueLesson: () -> Unit = {},
    onFixMissed: () -> Unit = {},
    onOpenSubject: (Long) -> Unit = {},
    onOpenChapter: (Long) -> Unit = {},
    onBackToSubjectsGrid: () -> Unit = {},
    onBackToSubjectChapters: () -> Unit = {},
    onToggleArchive: () -> Unit = {},
    onCreateSubject: (name: String, languageTag: String) -> Unit = { _, _ -> },
    onCreateChapter: (subjectId: Long, title: String) -> Unit = { _, _ -> },
    onPracticeSubjectMix: (SubjectEntity) -> Unit = {},
    onPracticeChapterMix: (TopicEntity) -> Unit = {},
    onSelectPoem: (PoemItemEntity) -> Unit = {},
    onEditPoem: (PoemItemEntity) -> Unit = {},
    onDeletePoem: (Long) -> Unit = {},
    onCaptureStudyPhoto: (subjectId: Long?, topicId: Long?) -> Unit = { _, _ -> },
    onPickStudyFromGallery: (subjectId: Long?, topicId: Long?) -> Unit = { _, _ -> },
    onAddManualStudy: (subjectId: Long?, topicId: Long?, openDictate: Boolean) -> Unit = { _, _, _ -> },
    onStartStudyQuiz: (topicId: Long, filterType: StudyQuestionType?) -> Unit = { _, _ -> },
    onEditStudyChapter: (Long) -> Unit = {},
    onDeleteStudyChapter: (Long) -> Unit = {},
    onSelectReportPeriod: (ReportPeriod) -> Unit = {},
    onPracticeReportHighlight: (ChapterShiftHighlight) -> Unit = {},
    onToggleParentLock: (Boolean) -> Unit = {},
    onToggleAutoReadMistakes: (Boolean) -> Unit = {},
    onToggleWaitOnMistake: (Boolean) -> Unit = {},
    onToggleHaptics: (Boolean) -> Unit = {},
    onToggleNoisyRoomFilter: (Boolean) -> Unit = {},
    onToggleDebugTranscript: (Boolean) -> Unit = {},
    onDownloadHindiPack: () -> Unit = {},
    onCancelHindiPack: () -> Unit = {},
    onOpenLicenses: () -> Unit = {},
) {
    val profile = uiState.profile
    val activeAvatar = KidAvatarStyle.fromKey(profile?.avatarKey)

    var profileDropdownOpen by remember { mutableStateOf(false) }
    var editingProfileTarget by remember { mutableStateOf<KidProfileEntity?>(null) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showClassPickerDialog by remember { mutableStateOf(false) }
    var showCreateSubjectDialog by remember { mutableStateOf(false) }
    var chapterDialogSubject by remember { mutableStateOf<SubjectEntity?>(null) }
    var addMaterialContext by remember { mutableStateOf<Pair<Long?, Long?>?>(null) }
    var showAddMaterialModal by remember { mutableStateOf(false) }

    var pendingGateActionLabel by remember { mutableStateOf<String?>(null) }
    var pendingGateChallenge by remember { mutableStateOf<ParentLockChallenge?>(null) }
    var pendingGateCallback by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun guardWithParentLock(actionLabel: String, action: () -> Unit) {
        if (!uiState.preferences.parentLockEnabled || uiState.parentUnlockedUntilTabChange) {
            action()
        } else {
            pendingGateActionLabel = actionLabel
            pendingGateChallenge = ParentLockGenerator.generate()
            pendingGateCallback = {
                onMarkParentUnlocked()
                action()
            }
        }
    }

    Scaffold(
        containerColor = BolBuddyColors.PageBackground,
        topBar = {
            TopAppBar(
                title = {
                    Box {
                        Surface(
                            onClick = { profileDropdownOpen = true },
                            shape = RoundedCornerShape(999.dp),
                            color = BolBuddyColors.PageBackground,
                            border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                            modifier = Modifier.testTag("profile_dropdown_button"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(text = activeAvatar.emoji, style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = profile?.name ?: "Learner",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Switch kid profile",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        ProfileSwitcherDropdown(
                            expanded = profileDropdownOpen,
                            profiles = uiState.profiles,
                            activeProfileId = profile?.id,
                            onDismiss = { profileDropdownOpen = false },
                            onSelectProfile = onSelectProfile,
                            onAddNewProfile = {
                                editingProfileTarget = null
                                showProfileDialog = true
                            },
                        )
                    }
                },
                actions = {
                    Surface(
                        color = BolBuddyColors.SoftBlueBg,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.padding(end = if (uiState.preferences.parentLockEnabled) 6.dp else 12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = BolBuddyColors.StarGold,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${profile?.totalStars ?: 0}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = BolBuddyColors.NeutralInk,
                                modifier = Modifier.testTag("stars_value"),
                            )
                        }
                    }
                    if (uiState.preferences.parentLockEnabled) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Parent Lock enabled",
                            tint = BolBuddyColors.AmberAccent,
                            modifier = Modifier.padding(end = 12.dp).size(18.dp).testTag("top_parent_lock_badge"),
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = BolBuddyColors.CardSurface) {
                NavigationBarItem(
                    selected = uiState.selectedTab == HomeTab.HOME,
                    onClick = { onSelectTab(HomeTab.HOME) },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                    label = { Text(HomeTab.HOME.label) },
                    modifier = Modifier.testTag("nav_tab_home"),
                )
                NavigationBarItem(
                    selected = uiState.selectedTab == HomeTab.SUBJECTS,
                    onClick = { onSelectTab(HomeTab.SUBJECTS) },
                    icon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null) },
                    label = { Text(HomeTab.SUBJECTS.label) },
                    modifier = Modifier.testTag("nav_tab_subjects"),
                )
                NavigationBarItem(
                    selected = uiState.selectedTab == HomeTab.REPORTS,
                    onClick = { onSelectTab(HomeTab.REPORTS) },
                    icon = { Icon(Icons.Rounded.BarChart, contentDescription = null) },
                    label = { Text(HomeTab.REPORTS.label) },
                    modifier = Modifier.testTag("nav_tab_reports"),
                )
                NavigationBarItem(
                    selected = uiState.selectedTab == HomeTab.SETTINGS,
                    onClick = {
                        guardWithParentLock("Open Settings") {
                            onSelectTab(HomeTab.SETTINGS)
                        }
                    },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text(HomeTab.SETTINGS.label) },
                    modifier = Modifier.testTag("nav_tab_settings"),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (uiState.selectedTab) {
                HomeTab.HOME -> {
                    HomeDashboardContent(
                        uiState = uiState,
                        onOpenClassPicker = { showClassPickerDialog = true },
                        onBackToLatestClass = { onSwitchActiveClass(uiState.highestClass) },
                        onStartDailyMix = onStartDailyMix,
                        onOpenTablesQuest = onOpenTablesFromHome,
                        onContinueLesson = onContinueLesson,
                        onFixMissed = onFixMissed,
                        onOpenSubjects = { onSelectTab(HomeTab.SUBJECTS) },
                    )
                }

                HomeTab.SUBJECTS -> {
                    SubjectsTabContent(
                        uiState = uiState,
                        onOpenSubject = onOpenSubject,
                        onOpenChapter = onOpenChapter,
                        onBackToSubjectsGrid = onBackToSubjectsGrid,
                        onBackToSubjectChapters = onBackToSubjectChapters,
                        onToggleArchive = onToggleArchive,
                        onOpenCreateSubjectDialog = {
                            guardWithParentLock("New Subject") { showCreateSubjectDialog = true }
                        },
                        onOpenCreateChapterDialog = { subject ->
                            guardWithParentLock("New Chapter") { chapterDialogSubject = subject }
                        },
                        onOpenTablesScreenFromMaths = onOpenTablesFromMaths,
                        onOpenAddMaterial = { subjectId, topicId ->
                            guardWithParentLock("Add Content") {
                                addMaterialContext = subjectId to topicId
                                showAddMaterialModal = true
                            }
                        },
                        onPracticeChapterMix = onPracticeChapterMix,
                        onPracticeSubjectMix = onPracticeSubjectMix,
                        onPracticePoem = onSelectPoem,
                        onEditPoem = { poem ->
                            guardWithParentLock("Edit Poem") { onEditPoem(poem) }
                        },
                        onDeletePoem = { poem ->
                            guardWithParentLock("Delete Poem") { onDeletePoem(poem.id) }
                        },
                        onPracticeStudyType = onStartStudyQuiz,
                        onEditChapterQuestions = { topicId ->
                            guardWithParentLock("Edit Chapter") { onEditStudyChapter(topicId) }
                        },
                        onDeleteChapter = { chapter ->
                            guardWithParentLock("Delete Chapter") { onDeleteStudyChapter(chapter.id) }
                        },
                    )
                }

                HomeTab.REPORTS -> {
                    ReportsTabContent(
                        uiState = uiState,
                        onSelectPeriod = onSelectReportPeriod,
                        onPracticeHighlight = onPracticeReportHighlight,
                    )
                }

                HomeTab.SETTINGS -> {
                    SettingsTabContent(
                        uiState = uiState,
                        onEditProfile = {
                            editingProfileTarget = profile
                            showProfileDialog = true
                        },
                        onAddProfile = {
                            editingProfileTarget = null
                            showProfileDialog = true
                        },
                        onOpenClassPicker = { showClassPickerDialog = true },
                        onToggleParentLock = onToggleParentLock,
                        onToggleAutoReadMistakes = onToggleAutoReadMistakes,
                        onToggleWaitOnMistake = onToggleWaitOnMistake,
                        onToggleHaptics = onToggleHaptics,
                        onToggleNoisyRoomFilter = onToggleNoisyRoomFilter,
                        onToggleDebugTranscript = onToggleDebugTranscript,
                        onDownloadHindiPack = onDownloadHindiPack,
                        onCancelHindiPack = onCancelHindiPack,
                        onOpenLicenses = onOpenLicenses,
                    )
                }
            }
        }
    }

    if (showProfileDialog) {
        KidProfileEditorDialog(
            initialProfile = editingProfileTarget,
            onDismiss = { showProfileDialog = false },
            onSave = { name, avatarKey, ageYears, initialClass ->
                val target = editingProfileTarget
                if (target != null) {
                    onUpdateProfile(name, avatarKey, ageYears)
                } else {
                    onCreateProfile(name, avatarKey, ageYears, initialClass)
                }
                showProfileDialog = false
            },
        )
    }

    if (showClassPickerDialog) {
        val existingClasses = uiState.allSubjects.map { it.classLabel }.distinct()
        ClassPickerDialog(
            profileName = profile?.name ?: "Learner",
            activeClass = uiState.activeClass,
            highestClass = uiState.highestClass,
            existingClasses = existingClasses,
            onDismiss = { showClassPickerDialog = false },
            onSelectExistingClass = { cls ->
                onSwitchActiveClass(cls)
                showClassPickerDialog = false
            },
            onPromoteWithConfirm = { targetClass, deleteOld ->
                onPromoteClass(targetClass, deleteOld)
                showClassPickerDialog = false
            },
        )
    }

    if (showCreateSubjectDialog) {
        CreateSubjectDialog(
            classLabel = uiState.activeClass,
            onDismiss = { showCreateSubjectDialog = false },
            onConfirm = { name, lang ->
                onCreateSubject(name, lang)
                showCreateSubjectDialog = false
            },
        )
    }

    chapterDialogSubject?.let { subject ->
        CreateChapterDialog(
            subjectName = subject.name,
            onDismiss = { chapterDialogSubject = null },
            onConfirm = { title ->
                onCreateChapter(subject.id, title)
                chapterDialogSubject = null
            },
        )
    }

    if (showAddMaterialModal) {
        val (subjId, topicId) = addMaterialContext ?: (uiState.selectedSubjectId to uiState.selectedChapterId)
        AddMaterialMethodDialog(
            title = "Add Study Material",
            onDismiss = { showAddMaterialModal = false },
            onCameraScan = {
                showAddMaterialModal = false
                onCaptureStudyPhoto(subjId, topicId)
            },
            onPickImage = {
                showAddMaterialModal = false
                onPickStudyFromGallery(subjId, topicId)
            },
            onPasteOrType = {
                showAddMaterialModal = false
                onAddManualStudy(subjId, topicId, false)
            },
            onVoiceDictate = {
                showAddMaterialModal = false
                onAddManualStudy(subjId, topicId, true)
            },
        )
    }

    val gateLabel = pendingGateActionLabel
    val gateChallenge = pendingGateChallenge
    if (gateLabel != null && gateChallenge != null) {
        ParentLockDialog(
            actionLabel = gateLabel,
            challenge = gateChallenge,
            onUnlockSuccess = {
                val callback = pendingGateCallback
                pendingGateActionLabel = null
                pendingGateChallenge = null
                pendingGateCallback = null
                callback?.invoke()
            },
            onDismiss = {
                pendingGateActionLabel = null
                pendingGateChallenge = null
                pendingGateCallback = null
            },
        )
    }
}
