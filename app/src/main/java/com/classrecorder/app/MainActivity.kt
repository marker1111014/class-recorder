package com.classrecorder.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.classrecorder.app.data.db.RecordingEntity
import com.classrecorder.app.ui.MainViewModel
import com.classrecorder.app.ui.components.AiExportSheet
import com.classrecorder.app.ui.components.AudioPlayerBar
import com.classrecorder.app.ui.screens.ArchiveScreen
import com.classrecorder.app.ui.screens.DailySummaryDetailScreen
import com.classrecorder.app.ui.screens.RecordingDetailScreen
import com.classrecorder.app.ui.screens.SettingsScreen
import com.classrecorder.app.ui.screens.TimetableScreen
import com.classrecorder.app.ui.screens.TodayScreen
import com.classrecorder.app.ui.theme.ClassRecorderTheme

private enum class AppTab(val label: String, val icon: ImageVector) {
    TODAY("今日", Icons.Rounded.Today),
    TIMETABLE("課表", Icons.Rounded.CalendarViewWeek),
    ARCHIVE("紀錄", Icons.Rounded.AutoStories),
    SETTINGS("設定", Icons.Rounded.Settings)
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val pendingOpenExportDate = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingOpenExportDate.value = intent?.getStringExtra(EXTRA_OPEN_EXPORT_DATE)
        refreshPermissionSnapshot()

        setContent {
            ClassRecorderTheme {
                ClassRecorderRoot(
                    viewModel = viewModel,
                    openExportDateFromNotification = pendingOpenExportDate.value,
                    onConsumeNotificationDate = { pendingOpenExportDate.value = null },
                    onRefreshPermissions = { refreshPermissionSnapshot() },
                    onOpenExactAlarmSettings = { openExactAlarmSettings() },
                    onOpenBatteryOptimizationSettings = { openBatteryOptimizationSettings() },
                    onLaunchShareIntent = { intent -> runCatching { startActivity(intent) } }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_OPEN_EXPORT_DATE)?.let {
            pendingOpenExportDate.value = it
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionSnapshot()
    }

    private fun refreshPermissionSnapshot() {
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.refreshPermissions(hasMic)
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:$packageName")
            }
            runCatching { startActivity(intent) }.onFailure {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
    }

    @SuppressLint("BatteryLife")
    private fun openBatteryOptimizationSettings() {
        val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(directIntent) }.onFailure {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }.onFailure {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_EXPORT_DATE = "extra_open_export_date"
    }
}

@Composable
private fun ClassRecorderRoot(
    viewModel: MainViewModel,
    openExportDateFromNotification: String?,
    onConsumeNotificationDate: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onLaunchShareIntent: (Intent) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val permissionStatus by viewModel.permissionStatus.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var detailDateIso by rememberSaveable { mutableStateOf<String?>(null) }
    var aiExportDateIso by rememberSaveable { mutableStateOf<String?>(null) }
    var editingNoteRecordingId by rememberSaveable { mutableStateOf<Long?>(null) }

    val multiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onRefreshPermissions()
    }

    val requestMicAndNotificationPermissions = {
        val toRequest = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        multiPermissionLauncher.launch(toRequest)
    }

    val requestNotificationOnly = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            multiPermissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.shareIntentEvents.collect { shareIntent ->
            onLaunchShareIntent(shareIntent)
        }
    }

    LaunchedEffect(openExportDateFromNotification) {
        if (!openExportDateFromNotification.isNullOrBlank()) {
            aiExportDateIso = openExportDateFromNotification
            onConsumeNotificationDate()
        }
    }

    val playerBarContent: @Composable () -> Unit = {
        AudioPlayerBar(
            playbackState = uiState.playbackState,
            onTogglePlayPause = {
                if (uiState.playbackState.isPlaying) {
                    viewModel.playerController.pause()
                } else {
                    viewModel.playerController.resume()
                }
            },
            onSeek = { viewModel.playerController.seekTo(it) },
            onCycleSpeed = { viewModel.playerController.cycleSpeed() },
            onClose = { viewModel.playerController.stop() }
        )
    }

    val snackbarHostContent: @Composable () -> Unit = {
        SnackbarHost(hostState = snackbarHostState)
    }

    val editingNoteRecording = editingNoteRecordingId?.let { id ->
        uiState.todayRecordings.firstOrNull { it.id == id }
            ?: uiState.dayGroups.asSequence().flatMap { it.recordings.asSequence() }.firstOrNull { it.id == id }
    }
    val activeDetailDate = detailDateIso

    if (editingNoteRecording != null) {
        RecordingDetailScreen(
            recording = editingNoteRecording,
            isCurrentlyRecording = (editingNoteRecording.id == uiState.serviceState.activeRecordingId),
            isPlaying = (editingNoteRecording.id == uiState.playbackState.activeRecordingId && uiState.playbackState.isPlaying),
            isAiBusy = editingNoteRecording.id in uiState.aiJobState.activeRecordingIds,
            aiStatusText = uiState.aiJobState.recordingStatusMap[editingNoteRecording.id],
            onBack = { editingNoteRecordingId = null },
            onTogglePlay = {
                viewModel.playerController.togglePlay(
                    editingNoteRecording.id,
                    editingNoteRecording.filePath,
                    editingNoteRecording.courseName.ifBlank { editingNoteRecording.periodName }
                )
            },
            onShare = { viewModel.shareSingleRecording(editingNoteRecording) },
            onDelete = {
                editingNoteRecordingId = null
                viewModel.deleteRecording(editingNoteRecording)
            },
            onRunAiSummary = { viewModel.summarizeSingleRecording(editingNoteRecording.id) },
            onRetranscribeAndSummarize = {
                viewModel.summarizeSingleRecording(editingNoteRecording.id, forceRetranscribe = true)
            },
            onCopySummary = { text ->
                viewModel.copySummaryToClipboard(
                    editingNoteRecording.courseName.ifBlank { editingNoteRecording.periodName },
                    text
                )
            },
            onCopyTranscript = { text ->
                viewModel.copyTranscriptToClipboard(
                    editingNoteRecording.courseName.ifBlank { editingNoteRecording.periodName },
                    text
                )
            },
            onExportTranscriptTxt = {
                viewModel.exportSingleRecordingTranscriptToDownloads(editingNoteRecording)
            },
            onShareTranscriptTxt = {
                viewModel.shareSingleRecordingTranscriptTxt(editingNoteRecording)
            },
            onSaveNotes = { classNote, hwNote, aiSummary ->
                viewModel.saveRecordingNotes(editingNoteRecording.id, classNote, hwNote, aiSummary)
            },
            snackbarHost = snackbarHostContent,
            bottomBar = playerBarContent
        )
    } else if (activeDetailDate != null) {
        DailySummaryDetailScreen(
            dateIso = activeDetailDate,
            uiState = uiState,
            onBack = { detailDateIso = null },
            onOpenAiExport = { aiExportDateIso = activeDetailDate },
            onGenerateDailyAiSummary = { viewModel.summarizeDay(activeDetailDate) },
            onCopyMarkdownReport = { viewModel.copyMarkdownReportToClipboard(activeDetailDate) },
            onTogglePlayRecording = { rec ->
                viewModel.playerController.togglePlay(
                    rec.id,
                    rec.filePath,
                    rec.courseName.ifBlank { rec.periodName }
                )
            },
            onRunRecordingAi = { rec -> viewModel.summarizeSingleRecording(rec.id) },
            onEditRecordingNotes = { editingNoteRecordingId = it.id },
            snackbarHost = snackbarHostContent,
            bottomBar = playerBarContent
        )
    } else {
        Scaffold(
            snackbarHost = snackbarHostContent,
            bottomBar = {
                Column {
                    playerBarContent()
                    HorizontalDivider()
                    NavigationBar(tonalElevation = 0.dp) {
                        AppTab.entries.forEachIndexed { idx, tab ->
                            NavigationBarItem(
                                selected = (selectedTabIndex == idx),
                                onClick = { selectedTabIndex = idx },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = Color.Transparent,
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            val mod = Modifier
                .fillMaxSize()
                .padding(innerPadding)

            when (AppTab.entries[selectedTabIndex]) {
                AppTab.TODAY -> TodayScreen(
                    uiState = uiState,
                    permissionStatus = permissionStatus,
                    onArmSchedule = { viewModel.armSchedule(autoStartIfInActiveSlot = true) },
                    onDisarmSchedule = { viewModel.disarmSchedule() },
                    onStartManual = { label -> viewModel.startManualRecording(label) },
                    onStartSlotNow = { slot -> viewModel.startScheduledSlotNow(slot) },
                    onTogglePauseResume = { viewModel.togglePauseResume() },
                    onStopRecording = { viewModel.stopRecording() },
                    onToggleSkipToday = { periodId, currentlySkipped ->
                        viewModel.toggleSkipToday(periodId, currentlySkipped)
                    },
                    onTogglePlayRecording = { rec ->
                        viewModel.playerController.togglePlay(
                            rec.id,
                            rec.filePath,
                            rec.courseName.ifBlank { rec.periodName }
                        )
                    },
                    onRunRecordingAi = { rec -> viewModel.summarizeSingleRecording(rec.id) },
                    onEditRecordingNotes = { editingNoteRecordingId = it.id },
                    onGenerateDailyAiSummary = { viewModel.summarizeDay(uiState.todayDateIso) },
                    onOpenDailyDetail = { detailDateIso = uiState.todayDateIso },
                    onOpenAiExport = { aiExportDateIso = uiState.todayDateIso },
                    onGoToTimetable = { selectedTabIndex = AppTab.TIMETABLE.ordinal },
                    onGoToSettings = { selectedTabIndex = AppTab.SETTINGS.ordinal },
                    onRequestMicAndNotifyPermissions = requestMicAndNotificationPermissions,
                    modifier = mod
                )

                AppTab.TIMETABLE -> TimetableScreen(
                    uiState = uiState,
                    onSaveTimetableSlotsBatch = { dow, periodIds, enabled, courseName, classroom, colorTag ->
                        viewModel.saveTimetableSlotsBatch(dow, periodIds, enabled, courseName, classroom, colorTag)
                    },
                    onQuickPaintSlot = { dow, periodId, courseName, classroom, colorTag, eraseMode ->
                        viewModel.quickPaintTimetableSlot(dow, periodId, courseName, classroom, colorTag, eraseMode)
                    },
                    onSavePeriod = { viewModel.savePeriod(it) },
                    onDeletePeriod = { viewModel.deletePeriod(it) },
                    onApplyUniversityPreset = { viewModel.applyUniversityPeriodPreset() },
                    onApplyHighSchoolPreset = { viewModel.applyHighSchoolPeriodPreset() },
                    modifier = mod
                )

                AppTab.ARCHIVE -> ArchiveScreen(
                    uiState = uiState,
                    onSelectDate = { dateIso -> detailDateIso = dateIso },
                    modifier = mod
                )

                AppTab.SETTINGS -> SettingsScreen(
                    uiState = uiState,
                    permissionStatus = permissionStatus,
                    onRequestRecordAudio = requestMicAndNotificationPermissions,
                    onRequestNotifications = requestNotificationOnly,
                    onOpenExactAlarmSettings = onOpenExactAlarmSettings,
                    onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
                    onSelectAudioQuality = { viewModel.updateAudioQuality(it) },
                    onUpdateBuffers = { s, e -> viewModel.updateBuffers(s, e) },
                    onToggleShowWeekends = { viewModel.updateShowWeekends(it) },
                    onToggleKeepArmedOvernight = { viewModel.updateKeepArmedOvernight(it) },
                    onToggleKeepMicWarmBetweenClasses = { viewModel.updateKeepMicWarmBetweenClasses(it) },
                    onToggleAutoSummarizeAfterClass = { viewModel.updateAutoSummarizeAfterClass(it) },
                    onSaveAiProviderConfig = { groqKey, whisperModel, provider, llmKey, llmModel ->
                        viewModel.updateAiProviderConfig(groqKey, whisperModel, provider, llmKey, llmModel)
                    },
                    onFetchAvailableModels = { provider, apiKey, onResult ->
                        viewModel.fetchAvailableModelsForProvider(provider, apiKey, onResult)
                    },
                    onUpdatePromptTemplate = { viewModel.updatePromptTemplate(it) },
                    modifier = mod
                )
            }
        }
    }

    aiExportDateIso?.let { dateIso ->
        val dayGroup = uiState.dayGroups.firstOrNull { it.dateIso == dateIso }
        val dayRecordings = dayGroup?.recordings
            ?: uiState.todayRecordings.filter { it.dateIso == dateIso }
        val recordingsCount = dayRecordings.count { it.status == com.classrecorder.app.data.db.RecordingStatus.COMPLETED }
        val hasTranscripts = dayRecordings.any { it.transcriptText.isNotBlank() }
        val existingSummary = dayGroup?.summary ?: if (dateIso == uiState.todayDateIso) uiState.todaySummary else null

        AiExportSheet(
            dateIso = dateIso,
            recordingCount = recordingsCount,
            hasTranscripts = hasTranscripts,
            initialSummaryTitle = existingSummary?.title ?: "",
            initialSummaryText = existingSummary?.summaryText ?: "",
            isAiDayBusy = dateIso in uiState.aiJobState.summarizingDates,
            aiDayStatus = uiState.aiJobState.dateStatusMap[dateIso],
            onGenerateDailyAiSummary = { viewModel.summarizeDay(dateIso) },
            onShareTextReport = { viewModel.shareDailyTextSummary(dateIso) },
            onCopyTextReport = { viewModel.copyMarkdownReportToClipboard(dateIso) },
            onExportDailyTranscriptTxt = { viewModel.exportDailyTranscriptToDownloads(dateIso) },
            onShareDailyTranscriptTxt = { viewModel.shareDailyTranscriptTxt(dateIso) },
            onCopyPrompt = { viewModel.copyAiPromptToClipboard(dateIso) },
            onShareAllAudioAndPrompt = { viewModel.shareAllAudioForDate(dateIso) },
            onShareZipBundle = { viewModel.shareDailyZipBundle(dateIso) },
            onExportToDownloads = { viewModel.exportDateToDownloads(dateIso) },
            onSaveSummary = { title, text -> viewModel.saveDailySummary(dateIso, title, text) },
            onDismiss = { aiExportDateIso = null }
        )
    }
}
