package com.classrecorder.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.classrecorder.app.data.db.RecordingEntity
import com.classrecorder.app.data.db.RecordingStatus
import com.classrecorder.app.domain.AiExportFormatter
import com.classrecorder.app.domain.FilenameHelper
import com.classrecorder.app.domain.ScheduledSlotInstance
import com.classrecorder.app.service.RecorderPhase
import com.classrecorder.app.ui.MainUiState
import com.classrecorder.app.ui.PermissionStatus
import com.classrecorder.app.ui.components.LiveAudioMeter
import com.classrecorder.app.ui.components.rememberCompactSummaryPreview
import com.classrecorder.app.ui.theme.CourseTagColors
import java.time.ZonedDateTime

@Composable
fun TodayScreen(
    uiState: MainUiState,
    permissionStatus: PermissionStatus,
    onArmSchedule: () -> Unit,
    onDisarmSchedule: () -> Unit,
    onStartManual: (String) -> Unit,
    onStartSlotNow: (ScheduledSlotInstance) -> Unit,
    onTogglePauseResume: () -> Unit,
    onStopRecording: () -> Unit,
    onToggleSkipToday: (Long, Boolean) -> Unit,
    onTogglePlayRecording: (RecordingEntity) -> Unit,
    onRunRecordingAi: (RecordingEntity) -> Unit,
    onEditRecordingNotes: (RecordingEntity) -> Unit,
    onShareRecording: (RecordingEntity) -> Unit,
    onDeleteRecording: (RecordingEntity) -> Unit,
    onGenerateDailyAiSummary: () -> Unit,
    onOpenAiExport: () -> Unit,
    onGoToTimetable: () -> Unit,
    onGoToSettings: () -> Unit,
    onRequestMicAndNotifyPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showManualDialog by remember { mutableStateOf(false) }
    var pendingDeleteRecording by remember { mutableStateOf<RecordingEntity?>(null) }

    val completedTodayCount = uiState.todayRecordings.count { it.status == RecordingStatus.COMPLETED }
    val manualTodayRecordings = uiState.todayRecordings.filter { it.periodId == null }
    val recordingsByPeriodId = uiState.todayRecordings
        .filter { it.periodId != null }
        .groupBy { it.periodId!! }
    val isAiDayBusy = uiState.todayDateIso in uiState.aiJobState.summarizingDates
    val aiDayStatus = uiState.aiJobState.dateStatusMap[uiState.todayDateIso]

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "${uiState.todayDateIso} · ${FilenameHelper.dayOfWeekLabel(uiState.todayDayOfWeek)}",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "排程 ${uiState.todayScheduledSlots.count { !it.isSkipped }} 節 · 已錄 $completedTodayCount 段",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!permissionStatus.allCriticalReady || !permissionStatus.hasExactAlarm) {
            item {
                PermissionWarningBanner(
                    permissionStatus = permissionStatus,
                    onRequestBasic = onRequestMicAndNotifyPermissions,
                    onOpenSettings = onGoToSettings
                )
            }
        }

        item {
            RecorderStatusHeroCard(
                uiState = uiState,
                hasMicPermission = permissionStatus.hasRecordAudio,
                onRequestPermission = onRequestMicAndNotifyPermissions,
                onArmSchedule = onArmSchedule,
                onDisarmSchedule = onDisarmSchedule,
                onOpenManualDialog = { showManualDialog = true },
                onStartSlotNow = onStartSlotNow,
                onTogglePauseResume = onTogglePauseResume,
                onStopRecording = onStopRecording
            )
        }

        item {
            AfterSchoolSummaryCard(
                completedCount = completedTodayCount,
                summaryTitle = uiState.todaySummary?.title ?: "",
                summaryText = uiState.todaySummary?.summaryText ?: "",
                isAiDayBusy = isAiDayBusy,
                aiDayStatus = aiDayStatus,
                onGenerateDailyAiSummary = onGenerateDailyAiSummary,
                onOpenExport = onOpenAiExport
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "今日時間軸",
                    style = MaterialTheme.typography.titleMedium
                )
                TextButton(onClick = onGoToTimetable, shape = RectangleShape) {
                    Text("調整課表")
                }
            }
        }

        if (uiState.todayScheduledSlots.isEmpty() && manualTodayRecordings.isEmpty()) {
            item {
                EmptyTodayScheduleCard(onGoToTimetable = onGoToTimetable)
            }
        }

        items(
            items = uiState.todayScheduledSlots,
            key = { "slot_${it.period.id}" }
        ) { slotInstance ->
            val slotRecordings = recordingsByPeriodId[slotInstance.period.id].orEmpty()
            ScheduledSlotTimelineCard(
                slotInstance = slotInstance,
                recordings = slotRecordings,
                activeRecordingId = uiState.serviceState.activeRecordingId,
                playingRecordingId = uiState.playbackState.activeRecordingId,
                isAudioPlaying = uiState.playbackState.isPlaying,
                activeAiIds = uiState.aiJobState.activeRecordingIds,
                aiStatusMap = uiState.aiJobState.recordingStatusMap,
                onToggleSkip = {
                    onToggleSkipToday(slotInstance.period.id, slotInstance.isSkipped)
                },
                onStartSlotNow = { onStartSlotNow(slotInstance) },
                onTogglePlay = onTogglePlayRecording,
                onRunAiSummary = onRunRecordingAi,
                onEditNotes = onEditRecordingNotes,
                onShare = onShareRecording,
                onDelete = { pendingDeleteRecording = it }
            )
        }

        if (manualTodayRecordings.isNotEmpty()) {
            item {
                Text(
                    text = "手動錄音",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(
                items = manualTodayRecordings,
                key = { "manual_${it.id}" }
            ) { rec ->
                RecordingItemCard(
                    recording = rec,
                    isCurrentlyRecording = (rec.id == uiState.serviceState.activeRecordingId),
                    isPlaying = (rec.id == uiState.playbackState.activeRecordingId && uiState.playbackState.isPlaying),
                    isAiBusy = rec.id in uiState.aiJobState.activeRecordingIds,
                    aiStatusText = uiState.aiJobState.recordingStatusMap[rec.id],
                    onTogglePlay = { onTogglePlayRecording(rec) },
                    onRunAiSummary = { onRunRecordingAi(rec) },
                    onEditNotes = { onEditRecordingNotes(rec) },
                    onShare = { onShareRecording(rec) },
                    onDelete = { pendingDeleteRecording = rec }
                )
            }
        }
    }

    if (showManualDialog) {
        ManualRecordDialog(
            onStart = { label ->
                showManualDialog = false
                onStartManual(label)
            },
            onDismiss = { showManualDialog = false }
        )
    }

    pendingDeleteRecording?.let { rec ->
        AlertDialog(
            onDismissRequest = { pendingDeleteRecording = null },
            shape = RectangleShape,
            title = { Text("刪除錄音？") },
            text = { Text("確定要刪除「${rec.courseName.ifBlank { rec.periodName }}」？") },
            confirmButton = {
                Button(
                    shape = RectangleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        onDeleteRecording(rec)
                        pendingDeleteRecording = null
                    }
                ) {
                    Text("刪除")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRecording = null }, shape = RectangleShape) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun PermissionWarningBanner(
    permissionStatus: PermissionStatus,
    onRequestBasic: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Surface(
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (!permissionStatus.allCriticalReady) {
                    "尚未授予麥克風或通知權限"
                } else {
                    "建議開啟精準鬧鐘權限"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = if (!permissionStatus.allCriticalReady) onRequestBasic else onOpenSettings,
                shape = RectangleShape
            ) {
                Text(
                    text = if (!permissionStatus.allCriticalReady) "授權" else "設定",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun RecorderStatusHeroCard(
    uiState: MainUiState,
    hasMicPermission: Boolean,
    onRequestPermission: () -> Unit,
    onArmSchedule: () -> Unit,
    onDisarmSchedule: () -> Unit,
    onOpenManualDialog: () -> Unit,
    onStartSlotNow: (ScheduledSlotInstance) -> Unit,
    onTogglePauseResume: () -> Unit,
    onStopRecording: () -> Unit
) {
    val st = uiState.serviceState
    val isLive = st.phase == RecorderPhase.RECORDING || st.phase == RecorderPhase.PAUSED
    val isArmed = st.phase == RecorderPhase.ARMED

    val containerColor = when {
        isLive -> MaterialTheme.colorScheme.errorContainer
        isArmed -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
    }
    val contentColor = when {
        isLive -> MaterialTheme.colorScheme.onErrorContainer
        isArmed -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        shape = RectangleShape,
        color = containerColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isLive) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(MaterialTheme.colorScheme.error)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (st.phase == RecorderPhase.PAUSED) "已暫停" else "錄音中",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = contentColor
                        )
                    }
                    LiveAudioMeter(
                        amplitude = st.normalizedAmplitude,
                        isPaused = (st.phase == RecorderPhase.PAUSED),
                        barColor = MaterialTheme.colorScheme.error
                    )
                }

                Text(
                    text = st.activeTitle.ifBlank { "課堂錄音" },
                    style = MaterialTheme.typography.titleLarge,
                    color = contentColor
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = st.activeTimeRange,
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = 0.85f)
                    )
                    Text(
                        text = FilenameHelper.formatDuration(st.elapsedMs),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onTogglePauseResume,
                        modifier = Modifier.weight(1f),
                        shape = RectangleShape
                    ) {
                        Text(if (st.phase == RecorderPhase.PAUSED) "繼續" else "暫停")
                    }
                    Button(
                        onClick = onStopRecording,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.weight(1f),
                        shape = RectangleShape
                    ) {
                        Text("停止")
                    }
                }
            } else if (isArmed) {
                Text(
                    text = "排程守候中",
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor
                )
                Text(
                    text = st.nextSlotSummary.ifBlank { "等待下一節自動開錄" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { if (hasMicPermission) onOpenManualDialog() else onRequestPermission() },
                        modifier = Modifier.weight(1f),
                        shape = RectangleShape
                    ) {
                        Text("手動錄音")
                    }
                    OutlinedButton(
                        onClick = onDisarmSchedule,
                        shape = RectangleShape
                    ) {
                        Text("停止守候")
                    }
                }
            } else {
                val activeNow = uiState.activeSlotNow
                val nextSlot = uiState.nextUpcomingSlot
                Text(
                    text = "未開啟排程守候",
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor
                )
                val desc = when {
                    activeNow != null -> "目前時段：${activeNow.displayTitle}（${activeNow.timeRangeText}）"
                    nextSlot != null -> {
                        val dayPrefix = if (nextSlot.dateIso == uiState.todayDateIso) "今日" else "${nextSlot.date.monthValue}/${nextSlot.date.dayOfMonth}"
                        "下一節：$dayPrefix ${nextSlot.timeRangeText} ${nextSlot.displayTitle}"
                    }
                    else -> "尚未設定上課時段"
                }
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.85f)
                )

                if (activeNow != null) {
                    Button(
                        onClick = { if (hasMicPermission) onStartSlotNow(activeNow) else onRequestPermission() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RectangleShape
                    ) {
                        Text("補錄「${activeNow.displayTitle}」並開啟守候")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { if (hasMicPermission) onArmSchedule() else onRequestPermission() },
                        modifier = Modifier.weight(1f),
                        shape = RectangleShape
                    ) {
                        Text("開啟守候")
                    }
                    FilledTonalButton(
                        onClick = { if (hasMicPermission) onOpenManualDialog() else onRequestPermission() },
                        modifier = Modifier.weight(1f),
                        shape = RectangleShape
                    ) {
                        Text("手動錄音")
                    }
                }
            }
        }
    }
}

@Composable
private fun AfterSchoolSummaryCard(
    completedCount: Int,
    summaryTitle: String,
    summaryText: String,
    isAiDayBusy: Boolean,
    aiDayStatus: String?,
    onGenerateDailyAiSummary: () -> Unit,
    onOpenExport: () -> Unit
) {
    Surface(
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (summaryTitle.isNotBlank()) "今日總結 · $summaryTitle" else "今日總結",
                style = MaterialTheme.typography.titleMedium
            )
            if (summaryText.isNotBlank()) {
                val preview = rememberCompactSummaryPreview(summaryText)
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (completedCount > 0) {
                Text(
                    text = "今日已完成 $completedCount 段錄音。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onGenerateDailyAiSummary,
                    enabled = completedCount > 0 && !isAiDayBusy,
                    modifier = Modifier.weight(1f),
                    shape = RectangleShape
                ) {
                    if (isAiDayBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(aiDayStatus?.take(12) ?: "AI 整理中")
                    } else {
                        Text(if (summaryText.isNotBlank()) "AI 重整今日" else "AI 總結今日")
                    }
                }
                FilledTonalButton(
                    onClick = onOpenExport,
                    shape = RectangleShape
                ) {
                    Text(if (summaryText.isNotBlank()) "編輯／匯出" else "匯出／手寫")
                }
            }
        }
    }
}

@Composable
private fun EmptyTodayScheduleCard(onGoToTimetable: () -> Unit) {
    Surface(
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "今日無排程",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "請至「課表」設定自動錄音時段。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onGoToTimetable,
                shape = RectangleShape
            ) {
                Text("設定課表")
            }
        }
    }
}

@Composable
private fun ScheduledSlotTimelineCard(
    slotInstance: ScheduledSlotInstance,
    recordings: List<RecordingEntity>,
    activeRecordingId: Long?,
    playingRecordingId: Long?,
    isAudioPlaying: Boolean,
    activeAiIds: Set<Long>,
    aiStatusMap: Map<Long, String>,
    onToggleSkip: () -> Unit,
    onStartSlotNow: () -> Unit,
    onTogglePlay: (RecordingEntity) -> Unit,
    onRunAiSummary: (RecordingEntity) -> Unit,
    onEditNotes: (RecordingEntity) -> Unit,
    onShare: (RecordingEntity) -> Unit,
    onDelete: (RecordingEntity) -> Unit
) {
    val now = ZonedDateTime.now()
    val isPast = !now.isBefore(slotInstance.effectiveEnd)
    val isCurrent = !now.isBefore(slotInstance.effectiveStart) && now.isBefore(slotInstance.effectiveEnd)
    val tagColor = CourseTagColors[slotInstance.slot.colorTag.mod(CourseTagColors.size)]
    val isLiveNow = recordings.any { it.id == activeRecordingId }
    val hasCompleted = recordings.any { it.status == RecordingStatus.COMPLETED }

    val statusText = when {
        isLiveNow -> "錄音中"
        slotInstance.isSkipped -> "已跳過"
        hasCompleted -> "已錄 ${recordings.count { it.status == RecordingStatus.COMPLETED }} 段"
        isCurrent -> "進行中"
        isPast -> "已結束"
        else -> "待錄音"
    }

    val statusBg = when {
        isLiveNow -> MaterialTheme.colorScheme.errorContainer
        hasCompleted -> MaterialTheme.colorScheme.secondaryContainer
        slotInstance.isSkipped -> MaterialTheme.colorScheme.surfaceVariant
        isCurrent -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    }

    Surface(
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isLiveNow || isCurrent) 1.5.dp else 1.dp,
            color = if (isLiveNow) MaterialTheme.colorScheme.error else if (isCurrent) tagColor else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(if (slotInstance.isSkipped) MaterialTheme.colorScheme.outline else tagColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${slotInstance.period.name} · ${slotInstance.timeRangeText}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = slotInstance.displayTitle + if (slotInstance.slot.classroom.isNotBlank()) "（${slotInstance.slot.classroom}）" else "",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Surface(
                    shape = RectangleShape,
                    color = statusBg
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (!isPast && !isLiveNow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isCurrent && !slotInstance.isSkipped) {
                        FilledTonalButton(
                            onClick = onStartSlotNow,
                            shape = RectangleShape
                        ) {
                            Text("立即開錄")
                        }
                    }
                    OutlinedButton(
                        onClick = onToggleSkip,
                        shape = RectangleShape
                    ) {
                        Text(if (slotInstance.isSkipped) "恢復" else "跳過")
                    }
                }
            }

            recordings.forEach { rec ->
                RecordingInlineRow(
                    recording = rec,
                    isCurrentlyRecording = (rec.id == activeRecordingId),
                    isPlaying = (rec.id == playingRecordingId && isAudioPlaying),
                    isAiBusy = rec.id in activeAiIds,
                    aiStatusText = aiStatusMap[rec.id],
                    onTogglePlay = { onTogglePlay(rec) },
                    onRunAiSummary = { onRunAiSummary(rec) },
                    onEditNotes = { onEditNotes(rec) },
                    onShare = { onShare(rec) },
                    onDelete = { onDelete(rec) }
                )
            }
        }
    }
}

@Composable
fun RecordingItemCard(
    recording: RecordingEntity,
    isCurrentlyRecording: Boolean,
    isPlaying: Boolean,
    isAiBusy: Boolean = false,
    aiStatusText: String? = null,
    onTogglePlay: () -> Unit,
    onRunAiSummary: () -> Unit = {},
    onEditNotes: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column {
                Text(
                    text = "${recording.periodName} · ${AiExportFormatter.formatRecordingTimeRange(recording)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = recording.courseName.ifBlank { recording.periodName },
                    style = MaterialTheme.typography.titleMedium
                )
            }
            RecordingInlineRow(
                recording = recording,
                isCurrentlyRecording = isCurrentlyRecording,
                isPlaying = isPlaying,
                isAiBusy = isAiBusy,
                aiStatusText = aiStatusText,
                onTogglePlay = onTogglePlay,
                onRunAiSummary = onRunAiSummary,
                onEditNotes = onEditNotes,
                onShare = onShare,
                onDelete = onDelete
            )
        }
    }
}

@Composable
fun RecordingInlineRow(
    recording: RecordingEntity,
    isCurrentlyRecording: Boolean,
    isPlaying: Boolean,
    isAiBusy: Boolean = false,
    aiStatusText: String? = null,
    onTogglePlay: () -> Unit,
    onRunAiSummary: () -> Unit = {},
    onEditNotes: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEditNotes)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isCurrentlyRecording && recording.status == RecordingStatus.COMPLETED) {
                    IconButton(onClick = onTogglePlay, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "暫停" else "播放",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    val info = when {
                        isCurrentlyRecording -> "錄音中"
                        recording.status == RecordingStatus.FAILED -> "錄音失敗"
                        else -> "${FilenameHelper.formatDuration(recording.durationMs)} · ${FilenameHelper.formatFileSize(recording.fileSizeBytes)}"
                    }
                    Text(
                        text = info,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = recording.fileName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isCurrentlyRecording && recording.status == RecordingStatus.COMPLETED) {
                    if (isAiBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(horizontal = 7.dp)
                                .size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        IconButton(onClick = onRunAiSummary, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "AI 摘要",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                IconButton(onClick = onEditNotes, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = "筆記",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                if (!isCurrentlyRecording && recording.status == RecordingStatus.COMPLETED) {
                    IconButton(onClick = onShare, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "分享"
                        )
                    }
                }
                if (!isCurrentlyRecording) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "刪除",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (isAiBusy && !aiStatusText.isNullOrBlank()) {
                Text(
                    text = aiStatusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }

            if (recording.classNote.isNotBlank() ||
                recording.homeworkNote.isNotBlank() ||
                recording.aiTranscriptOrSummary.isNotBlank() ||
                recording.transcriptText.isNotBlank()
            ) {
                Column(
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (recording.classNote.isNotBlank()) {
                        Text(
                            text = "筆記：${recording.classNote}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (recording.homeworkNote.isNotBlank()) {
                        Text(
                            text = "作業：${recording.homeworkNote}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (recording.aiTranscriptOrSummary.isNotBlank()) {
                        val previewBody = rememberCompactSummaryPreview(recording.aiTranscriptOrSummary)
                        val primaryColor = MaterialTheme.colorScheme.primary
                        val taggedPreview = remember(previewBody, primaryColor) {
                            buildAnnotatedString {
                                withStyle(
                                    SpanStyle(
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryColor
                                    )
                                ) {
                                    append("摘要：")
                                }
                                append(previewBody)
                            }
                        }
                        Text(
                            text = taggedPreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                        val txHint = if (recording.transcriptText.isNotBlank()) {
                            " · 含逐字稿（${recording.transcriptText.length} 字）"
                        } else {
                            ""
                        }
                        Text(
                            text = "點擊閱讀完整重點整理$txHint",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (recording.transcriptText.isNotBlank()) {
                        Text(
                            text = "已轉逐字稿（${recording.transcriptText.length} 字 · 點擊閱讀或整理重點）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualRecordDialog(
    onStart: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var label by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        title = { Text("手動錄音") },
        text = {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("名稱（選填）") },
                singleLine = true,
                shape = RectangleShape,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onStart(label) }, shape = RectangleShape) {
                Text("開始")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = RectangleShape) {
                Text("取消")
            }
        }
    )
}
