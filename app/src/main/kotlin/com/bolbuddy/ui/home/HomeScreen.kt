package com.bolbuddy.ui.home

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.bolbuddy.R
import com.bolbuddy.core.data.KidProfileEntity
import com.bolbuddy.core.data.PoemItemEntity
import com.bolbuddy.core.data.SubjectEntity
import com.bolbuddy.core.data.TopicEntity
import com.bolbuddy.core.domain.ChapterShiftHighlight
import com.bolbuddy.core.domain.ParentLockChallenge
import com.bolbuddy.core.domain.ParentLockGenerator
import com.bolbuddy.core.domain.ReportPeriod
import com.bolbuddy.core.domain.StudyQuestionType
import com.bolbuddy.core.speech.TtsEngine
import com.bolbuddy.ui.components.rememberPageReader
import com.bolbuddy.ui.theme.BolBuddyColors

/**
 * Main 4-tab shell (`Home`, `Books`, `Reports`, `Settings`) with the dialogs and the parent lock they share.
 * `Home` and `Books` bring their own header (ADR-017). The other pages keep the top bar until they are redesigned.
 */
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
    onOpenTables: (fromLabel: String) -> Unit = {},
    onStartLesson: (topicId: Long) -> Unit = {},
    onStartTable: (tableNumber: Int) -> Unit = {},
    onFixMissed: () -> Unit = {},
    onViewClass: (String) -> Unit = {},
    onOpenSubject: (Long) -> Unit = {},
    onOpenChapter: (Long) -> Unit = {},
    onBackToSubjectsGrid: () -> Unit = {},
    onBackToSubjectChapters: () -> Unit = {},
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
    onToggleCloudBackup: (Boolean) -> Unit = {},
    onToggleAutoReadMistakes: (Boolean) -> Unit = {},
    onToggleWaitOnMistake: (Boolean) -> Unit = {},
    onToggleHaptics: (Boolean) -> Unit = {},
    onToggleNoisyRoomFilter: (Boolean) -> Unit = {},
    onToggleDebugTranscript: (Boolean) -> Unit = {},
    onDownloadHindiPack: () -> Unit = {},
    onCancelHindiPack: () -> Unit = {},
    onOpenLicenses: () -> Unit = {},
    ttsEngine: TtsEngine? = null,
) {
    val profile = uiState.profile
    val reader = rememberPageReader(ttsEngine)
    val isInsideBook = uiState.isInsideBook
    val hasOwnHeader = !isInsideBook && (uiState.selectedTab == HomeTab.HOME || uiState.selectedTab == HomeTab.BOOKS)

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

    /** [alwaysAsk] is for choices only a parent may make, even when the lock is off. */
    fun guardWithParentLock(actionLabel: String, alwaysAsk: Boolean = false, action: () -> Unit) {
        val needsParent = uiState.preferences.parentLockEnabled || alwaysAsk
        if (!needsParent || uiState.parentUnlockedUntilTabChange) {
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

    val kidSwitcher = @Composable {
        KidSwitcher(
            profiles = uiState.profiles,
            activeProfile = profile,
            onSelectProfile = onSelectProfile,
            onAddNewProfile = {
                editingProfileTarget = null
                showProfileDialog = true
            },
        )
    }
    val addBookGateLabel = stringResource(R.string.books_add)
    val backupGateLabel = stringResource(R.string.settings_backup)
    val homeLabel = stringResource(R.string.tab_home)
    val booksLabel = stringResource(R.string.tab_books)

    // The voice stops when the child moves to another page.
    LaunchedEffect(uiState.selectedTab, uiState.subjectsDrillLevel) { reader.stop() }
    StatusBarIcons(isLight = uiState.selectedTab == HomeTab.HOME)
    BackHandler(enabled = uiState.selectedTab != HomeTab.HOME) {
        when {
            !isInsideBook -> onSelectTab(HomeTab.HOME)
            uiState.subjectsDrillLevel == SubjectsDrillLevel.CHAPTER_DETAIL -> onBackToSubjectChapters()
            else -> onBackToSubjectsGrid()
        }
    }

    Scaffold(
        containerColor = BolBuddyColors.PageBackground,
        topBar = {
            if (!hasOwnHeader) KidTopBar(uiState, kidSwitcher)
        },
        bottomBar = {
            NavigationBar(containerColor = BolBuddyColors.CardSurface) {
                HomeTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = uiState.selectedTab == tab,
                        onClick = {
                            when {
                                tab == HomeTab.SETTINGS -> guardWithParentLock("Open Settings") { onSelectTab(tab) }
                                tab == HomeTab.BOOKS && isInsideBook -> onBackToSubjectsGrid()
                                else -> onSelectTab(tab)
                            }
                        },
                        icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                        label = { Text(stringResource(tab.label), style = MaterialTheme.typography.labelMedium) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = BolBuddyColors.StarGold,
                            selectedIconColor = BolBuddyColors.NeutralInk,
                            selectedTextColor = BolBuddyColors.NeutralInk,
                            unselectedIconColor = BolBuddyColors.MutedText,
                            unselectedTextColor = BolBuddyColors.MutedText,
                        ),
                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                    )
                }
            }
        },
    ) { innerPadding ->
        val direction = LocalLayoutDirection.current
        val bodyPadding = if (hasOwnHeader) {
            // These pages colour the space behind the status bar themselves.
            PaddingValues(
                start = innerPadding.calculateStartPadding(direction),
                end = innerPadding.calculateEndPadding(direction),
                bottom = innerPadding.calculateBottomPadding(),
            )
        } else {
            innerPadding
        }
        Column(modifier = Modifier.fillMaxSize().padding(bodyPadding)) {
            when (uiState.selectedTab) {
                HomeTab.HOME -> {
                    HomeContent(
                        uiState = uiState,
                        reader = reader,
                        kidSwitcher = kidSwitcher,
                        onStartLesson = onStartLesson,
                        onStartTable = onStartTable,
                        onOpenTables = { onOpenTables(homeLabel) },
                        onFixMistakes = onFixMissed,
                    )
                }

                HomeTab.BOOKS -> if (!isInsideBook) {
                    BooksContent(
                        uiState = uiState,
                        reader = reader,
                        onSelectClass = onViewClass,
                        onOpenTables = { onOpenTables(booksLabel) },
                        onOpenBook = onOpenSubject,
                        onAddBook = { guardWithParentLock(addBookGateLabel) { showCreateSubjectDialog = true } },
                    )
                } else {
                    SubjectsTabContent(
                        uiState = uiState,
                        onOpenChapter = onOpenChapter,
                        onBackToSubjectsGrid = onBackToSubjectsGrid,
                        onBackToSubjectChapters = onBackToSubjectChapters,
                        onOpenCreateChapterDialog = { subject ->
                            guardWithParentLock("New Chapter") { chapterDialogSubject = subject }
                        },
                        onOpenTablesScreenFromMaths = { onOpenTables(uiState.selectedSubject?.name ?: booksLabel) },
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
                        onToggleCloudBackup = { enabled ->
                            guardWithParentLock(backupGateLabel, alwaysAsk = true) { onToggleCloudBackup(enabled) }
                        },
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

/** Top bar of the pages that are not redesigned yet: who is studying, their stars and the parent lock. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KidTopBar(uiState: HomeUiState, kidSwitcher: @Composable () -> Unit) {
    TopAppBar(
        title = { kidSwitcher() },
        actions = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = BolBuddyColors.StarGold,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "${uiState.profile?.totalStars ?: 0}",
                    style = MaterialTheme.typography.titleSmall,
                    color = BolBuddyColors.NeutralInk,
                    modifier = Modifier.testTag("stars_value"),
                )
                if (uiState.preferences.parentLockEnabled) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Parent Lock enabled",
                        tint = BolBuddyColors.AmberAccent,
                        modifier = Modifier.size(18.dp).testTag("top_parent_lock_badge"),
                    )
                }
            }
        },
    )
}

/** White clock and battery over the blue Home header, dark ones over every light page. */
@Composable
private fun StatusBarIcons(isLight: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, isLight) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = !isLight
        onDispose { bars.isAppearanceLightStatusBars = true }
    }
}
