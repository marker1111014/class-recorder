package com.classrecorder.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiExportSheet(
    dateIso: String,
    recordingCount: Int,
    hasTranscripts: Boolean = false,
    initialSummaryTitle: String,
    initialSummaryText: String,
    isAiDayBusy: Boolean = false,
    aiDayStatus: String? = null,
    onGenerateDailyAiSummary: () -> Unit = {},
    onShareTextReport: () -> Unit = {},
    onCopyTextReport: () -> Unit = {},
    onExportDailyTranscriptTxt: () -> Unit = {},
    onShareDailyTranscriptTxt: () -> Unit = {},
    onCopyPrompt: () -> Unit,
    onShareAllAudioAndPrompt: () -> Unit,
    onShareZipBundle: () -> Unit,
    onExportToDownloads: () -> Unit,
    onSaveSummary: (title: String, summaryText: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var summaryTitle by remember(dateIso, initialSummaryTitle) { mutableStateOf(initialSummaryTitle) }
    var summaryText by remember(dateIso, initialSummaryText) { mutableStateOf(initialSummaryText) }
    var showAdvancedExport by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RectangleShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column {
                Text(
                    text = "今日總結與匯出",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "$dateIso · $recordingCount 段錄音",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = onGenerateDailyAiSummary,
                enabled = recordingCount > 0 && !isAiDayBusy,
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape
            ) {
                if (isAiDayBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(aiDayStatus?.ifBlank { null } ?: "AI 整理中…")
                } else {
                    Text(if (initialSummaryText.isBlank()) "AI 一鍵總結今日課程" else "AI 重新總結今日課程")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onShareTextReport,
                    modifier = Modifier.weight(1f),
                    shape = RectangleShape
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("分享文字")
                }
                FilledTonalButton(
                    onClick = onCopyTextReport,
                    modifier = Modifier.weight(1f),
                    shape = RectangleShape
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("複製報告")
                }
            }

            if (hasTranscripts) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onExportDailyTranscriptTxt,
                        modifier = Modifier.weight(1f),
                        shape = RectangleShape
                    ) {
                        Text("匯出逐字稿 (.txt)")
                    }
                    OutlinedButton(
                        onClick = onShareDailyTranscriptTxt,
                        modifier = Modifier.weight(1f),
                        shape = RectangleShape
                    ) {
                        Text("分享逐字稿 (.txt)")
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "編輯當日總結",
                    style = MaterialTheme.typography.titleSmall
                )
                if (isAiDayBusy && !aiDayStatus.isNullOrBlank()) {
                    Text(
                        text = aiDayStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            OutlinedTextField(
                value = summaryTitle,
                onValueChange = { summaryTitle = it },
                label = { Text("主題（選填）") },
                singleLine = true,
                shape = RectangleShape,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = summaryText,
                onValueChange = { summaryText = it },
                label = { Text("總結內容") },
                minLines = 4,
                maxLines = 10,
                shape = RectangleShape,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    onSaveSummary(summaryTitle, summaryText)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RectangleShape
            ) {
                Text("儲存總結")
            }

            HorizontalDivider(modifier = Modifier.padding(top = 4.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAdvancedExport = !showAdvancedExport }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "檔案備份與外部 AI 匯出",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = if (showAdvancedExport) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = showAdvancedExport) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onShareZipBundle,
                            enabled = recordingCount > 0,
                            modifier = Modifier.weight(1f),
                            shape = RectangleShape
                        ) {
                            Text("匯出 ZIP")
                        }
                        OutlinedButton(
                            onClick = onCopyPrompt,
                            modifier = Modifier.weight(1f),
                            shape = RectangleShape
                        ) {
                            Text("複製提示詞")
                        }
                    }
                    OutlinedButton(
                        onClick = onExportToDownloads,
                        enabled = recordingCount > 0,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RectangleShape
                    ) {
                        Text("存至下載 / ClassRecorder/$dateIso")
                    }
                    OutlinedButton(
                        onClick = onShareAllAudioAndPrompt,
                        enabled = recordingCount > 0,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RectangleShape
                    ) {
                        Text("分享音檔與外部提示詞")
                    }
                }
            }
        }
    }
}
