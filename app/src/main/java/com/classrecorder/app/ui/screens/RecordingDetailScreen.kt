package com.classrecorder.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.classrecorder.app.data.db.RecordingEntity
import com.classrecorder.app.data.db.RecordingStatus
import com.classrecorder.app.domain.AiExportFormatter
import com.classrecorder.app.domain.FilenameHelper
import com.classrecorder.app.domain.MarkdownSummaryParser
import com.classrecorder.app.ui.components.RichSummaryContent
import com.classrecorder.app.ui.components.TranscriptSegmentRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingDetailScreen(
    recording: RecordingEntity,
    isCurrentlyRecording: Boolean,
    isPlaying: Boolean,
    isAiBusy: Boolean,
    aiStatusText: String?,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onRunAiSummary: () -> Unit,
    onRetranscribeAndSummarize: () -> Unit,
    onCopySummary: (String) -> Unit,
    onCopyTranscript: (String) -> Unit,
    onExportTranscriptTxt: () -> Unit,
    onShareTranscriptTxt: () -> Unit,
    onSaveNotes: (classNote: String, homeworkNote: String, aiSummary: String) -> Unit,
    snackbarHost: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {}
) {
    var selectedTab by remember(recording.id) { mutableIntStateOf(0) }
    var isEditMode by remember(recording.id) { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    var classNoteDraft by remember(recording.id, recording.classNote) { mutableStateOf(recording.classNote) }
    var homeworkNoteDraft by remember(recording.id, recording.homeworkNote) { mutableStateOf(recording.homeworkNote) }
    var aiSummaryDraft by remember(recording.id, recording.aiTranscriptOrSummary) {
        mutableStateOf(recording.aiTranscriptOrSummary)
    }

    var transcriptQuery by remember(recording.id) { mutableStateOf("") }

    BackHandler {
        if (isEditMode) {
            classNoteDraft = recording.classNote
            homeworkNoteDraft = recording.homeworkNote
            aiSummaryDraft = recording.aiTranscriptOrSummary
            isEditMode = false
        } else {
            onBack()
        }
    }

    val title = recording.courseName.ifBlank { recording.periodName }
    val timeRange = AiExportFormatter.formatRecordingTimeRange(recording)

    Scaffold(
        snackbarHost = snackbarHost,
        bottomBar = bottomBar,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val dur = if (recording.status == RecordingStatus.COMPLETED) {
                            " · ${FilenameHelper.formatDuration(recording.durationMs)}"
                        } else {
                            ""
                        }
                        Text(
                            text = "${recording.dateIso} · $timeRange$dur",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (isEditMode) {
                            classNoteDraft = recording.classNote
                            homeworkNoteDraft = recording.homeworkNote
                            aiSummaryDraft = recording.aiTranscriptOrSummary
                            isEditMode = false
                        } else {
                            onBack()
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (isEditMode) {
                        TextButton(
                            onClick = {
                                classNoteDraft = recording.classNote
                                homeworkNoteDraft = recording.homeworkNote
                                aiSummaryDraft = recording.aiTranscriptOrSummary
                                isEditMode = false
                            },
                            shape = RectangleShape
                        ) {
                            Text("取消")
                        }
                        TextButton(
                            onClick = {
                                onSaveNotes(classNoteDraft, homeworkNoteDraft, aiSummaryDraft)
                                isEditMode = false
                            },
                            shape = RectangleShape
                        ) {
                            Text("儲存", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        if (!isCurrentlyRecording && recording.status == RecordingStatus.COMPLETED) {
                            IconButton(onClick = onTogglePlay) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "暫停" else "播放",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        IconButton(onClick = {
                            selectedTab = 0
                            isEditMode = true
                        }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "編輯筆記")
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "更多功能")
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                if (recording.aiTranscriptOrSummary.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text("複製重點整理") },
                                        onClick = {
                                            showOverflowMenu = false
                                            onCopySummary(
                                                MarkdownSummaryParser.stripMarkdownForPreview(
                                                    recording.aiTranscriptOrSummary
                                                )
                                            )
                                        }
                                    )
                                }
                                if (recording.transcriptText.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text("複製完整逐字稿") },
                                        onClick = {
                                            showOverflowMenu = false
                                            onCopyTranscript(recording.transcriptText)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("匯出逐字稿 (.txt)") },
                                        onClick = {
                                            showOverflowMenu = false
                                            onExportTranscriptTxt()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("分享逐字稿 (.txt)") },
                                        onClick = {
                                            showOverflowMenu = false
                                            onShareTranscriptTxt()
                                        }
                                    )
                                }
                                if (!isCurrentlyRecording && recording.status == RecordingStatus.COMPLETED) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(if (recording.aiTranscriptOrSummary.isBlank()) "AI 產生重點整理" else "重新整理 AI 摘要")
                                        },
                                        enabled = !isAiBusy,
                                        onClick = {
                                            showOverflowMenu = false
                                            onRunAiSummary()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("重新轉錄逐字稿") },
                                        enabled = !isAiBusy,
                                        onClick = {
                                            showOverflowMenu = false
                                            onRetranscribeAndSummarize()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("分享音檔") },
                                        onClick = {
                                            showOverflowMenu = false
                                            onShare()
                                        }
                                    )
                                }
                                if (!isCurrentlyRecording) {
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = {
                                            Text("刪除錄音", color = MaterialTheme.colorScheme.error)
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            showDeleteConfirm = true
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!isEditMode) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = (selectedTab == 0),
                        onClick = { selectedTab = 0 },
                        text = { Text("重點整理") }
                    )
                    val txLabel = if (recording.transcriptText.isNotBlank()) {
                        "逐字稿 (${recording.transcriptText.length}字)"
                    } else {
                        "逐字稿"
                    }
                    Tab(
                        selected = (selectedTab == 1),
                        onClick = { selectedTab = 1 },
                        text = { Text(txLabel) }
                    )
                }
            }

            if (isAiBusy) {
                Surface(
                    shape = RectangleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = aiStatusText?.ifBlank { null } ?: "AI 正在整理音檔內容…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            if (isEditMode) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = classNoteDraft,
                        onValueChange = { classNoteDraft = it },
                        label = { Text("課程重點（個人筆記）") },
                        minLines = 3,
                        maxLines = 8,
                        shape = RectangleShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = homeworkNoteDraft,
                        onValueChange = { homeworkNoteDraft = it },
                        label = { Text("作業／提醒") },
                        minLines = 2,
                        maxLines = 5,
                        shape = RectangleShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = aiSummaryDraft,
                        onValueChange = { aiSummaryDraft = it },
                        label = { Text("單節摘要內容") },
                        minLines = 6,
                        maxLines = 18,
                        shape = RectangleShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onSaveNotes(classNoteDraft, homeworkNoteDraft, aiSummaryDraft)
                            isEditMode = false
                        },
                        shape = RectangleShape,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("儲存修改")
                    }
                }
            } else if (selectedTab == 0) {
                SummaryReadTabContent(
                    recording = recording,
                    isCurrentlyRecording = isCurrentlyRecording,
                    isAiBusy = isAiBusy,
                    onRunAiSummary = onRunAiSummary,
                    onCopySummary = onCopySummary,
                    onEnterEdit = { isEditMode = true }
                )
            } else {
                TranscriptReadTabContent(
                    recording = recording,
                    isCurrentlyRecording = isCurrentlyRecording,
                    isAiBusy = isAiBusy,
                    searchQuery = transcriptQuery,
                    onSearchQueryChange = { transcriptQuery = it },
                    onCopyTranscript = onCopyTranscript,
                    onExportTranscriptTxt = onExportTranscriptTxt,
                    onRetranscribe = onRetranscribeAndSummarize
                )
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            shape = RectangleShape,
            title = { Text("刪除錄音？") },
            text = { Text("確定要刪除「$title」的錄音與筆記？") },
            confirmButton = {
                Button(
                    shape = RectangleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    }
                ) {
                    Text("刪除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }, shape = RectangleShape) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun SummaryReadTabContent(
    recording: RecordingEntity,
    isCurrentlyRecording: Boolean,
    isAiBusy: Boolean,
    onRunAiSummary: () -> Unit,
    onCopySummary: (String) -> Unit,
    onEnterEdit: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (recording.homeworkNote.isNotBlank()) {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.25f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "手記作業／提醒",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = recording.homeworkNote.trim(),
                        fontSize = 15.sp,
                        lineHeight = 23.sp
                    )
                }
            }
        }

        if (recording.classNote.isNotBlank()) {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "我的課堂筆記",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = recording.classNote.trim(),
                        fontSize = 15.sp,
                        lineHeight = 23.sp
                    )
                }
            }
        }

        if (recording.aiTranscriptOrSummary.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AI 重點整理",
                    style = MaterialTheme.typography.titleMedium
                )
                IconButton(onClick = {
                    onCopySummary(MarkdownSummaryParser.stripMarkdownForPreview(recording.aiTranscriptOrSummary))
                }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "複製重點整理")
                }
            }
            RichSummaryContent(
                rawText = recording.aiTranscriptOrSummary,
                bodyFontSize = 15.sp,
                bodyLineHeight = 24.sp
            )
        } else {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "尚未產生本節重點整理",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "由 Whisper 轉字並自動摘要重點與作業提醒。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isCurrentlyRecording && recording.status == RecordingStatus.COMPLETED) {
                            Button(
                                onClick = onRunAiSummary,
                                enabled = !isAiBusy,
                                shape = RectangleShape,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("AI 產生重點整理")
                            }
                        }
                        FilledTonalButton(
                            onClick = onEnterEdit,
                            shape = RectangleShape
                        ) {
                            Text("手寫筆記")
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun TranscriptReadTabContent(
    recording: RecordingEntity,
    isCurrentlyRecording: Boolean,
    isAiBusy: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCopyTranscript: (String) -> Unit,
    onExportTranscriptTxt: () -> Unit,
    onRetranscribe: () -> Unit
) {
    if (recording.transcriptText.isBlank()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("尚無語音逐字稿", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "使用 Groq Whisper 將課堂錄音轉為帶時間戳的繁體中文逐字稿。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!isCurrentlyRecording && recording.status == RecordingStatus.COMPLETED) {
                        Button(
                            onClick = onRetranscribe,
                            enabled = !isAiBusy,
                            shape = RectangleShape,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isAiBusy) "轉錄處理中…" else "開始 Whisper 轉字")
                        }
                    }
                }
            }
        }
        return
    }

    var searchExpanded by remember { mutableStateOf(false) }

    val segments = remember(recording.transcriptText) {
        MarkdownSummaryParser.parseTranscriptSegments(recording.transcriptText)
    }
    val filtered = remember(segments, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) segments else segments.filter { it.text.lowercase().contains(q) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "共 ${recording.transcriptText.length} 字 · ${segments.size} 段",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = {
                searchExpanded = !searchExpanded
                if (!searchExpanded) onSearchQueryChange("")
            }) {
                Icon(Icons.Rounded.Search, contentDescription = "搜尋逐字稿")
            }
            IconButton(onClick = { onCopyTranscript(recording.transcriptText) }) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "複製逐字稿")
            }
            IconButton(onClick = onExportTranscriptTxt) {
                Icon(Icons.Rounded.FileDownload, contentDescription = "匯出逐字稿 (.txt)")
            }
        }

        AnimatedVisibility(visible = searchExpanded) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("搜尋逐字稿關鍵字…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = {
                        if (searchQuery.isNotEmpty()) {
                            onSearchQueryChange("")
                        } else {
                            searchExpanded = false
                        }
                    }) {
                        Icon(Icons.Rounded.Close, contentDescription = "關閉搜尋")
                    }
                },
                singleLine = true,
                shape = RectangleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        HorizontalDivider()

        if (filtered.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "找不到符合「$searchQuery」的段落",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(filtered) { segment ->
                    TranscriptSegmentRow(
                        segment = segment,
                        searchQuery = searchQuery
                    )
                }
            }
        }
    }
}
