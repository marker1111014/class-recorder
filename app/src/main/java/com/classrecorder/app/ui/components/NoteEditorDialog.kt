package com.classrecorder.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.classrecorder.app.data.db.RecordingEntity
import com.classrecorder.app.domain.AiExportFormatter

@Composable
fun NoteEditorDialog(
    recording: RecordingEntity,
    isAiBusy: Boolean = false,
    aiStatusText: String? = null,
    onRunAiSummary: (() -> Unit)? = null,
    onCopyTranscript: ((String) -> Unit)? = null,
    onSave: (classNote: String, homeworkNote: String, aiSummary: String) -> Unit,
    onDismiss: () -> Unit
) {
    var classNote by remember(recording.id) { mutableStateOf(recording.classNote) }
    var homeworkNote by remember(recording.id) { mutableStateOf(recording.homeworkNote) }
    var aiSummary by remember(recording.id, recording.aiTranscriptOrSummary) {
        mutableStateOf(recording.aiTranscriptOrSummary)
    }

    val title = recording.courseName.ifBlank { recording.periodName }
    val timeRange = AiExportFormatter.formatRecordingTimeRange(recording)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        title = {
            Text(text = "$title · 筆記與摘要")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${recording.dateIso} · $timeRange",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = classNote,
                    onValueChange = { classNote = it },
                    label = { Text("課程重點") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = homeworkNote,
                    onValueChange = { homeworkNote = it },
                    label = { Text("作業／提醒") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxWidth()
                )

                if (onRunAiSummary != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isAiBusy && !aiStatusText.isNullOrBlank()) aiStatusText else "單節 AI 摘要",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = onRunAiSummary,
                            enabled = !isAiBusy,
                            shape = RectangleShape
                        ) {
                            if (isAiBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("處理中")
                            } else {
                                Text(if (recording.aiTranscriptOrSummary.isBlank()) "AI 轉錄摘要" else "重新摘要")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = aiSummary,
                    onValueChange = { aiSummary = it },
                    label = { Text("單節摘要（選填）") },
                    minLines = 3,
                    maxLines = 8,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxWidth()
                )

                if (recording.transcriptText.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Whisper 逐字稿（${recording.transcriptText.length} 字）",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (onCopyTranscript != null) {
                            TextButton(
                                onClick = { onCopyTranscript(recording.transcriptText) },
                                shape = RectangleShape
                            ) {
                                Text("複製逐字稿")
                            }
                        }
                    }
                    OutlinedTextField(
                        value = recording.transcriptText,
                        onValueChange = {},
                        readOnly = true,
                        minLines = 4,
                        maxLines = 8,
                        shape = RectangleShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(classNote, homeworkNote, aiSummary)
                onDismiss()
            }, shape = RectangleShape) {
                Text("儲存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = RectangleShape) {
                Text("取消")
            }
        }
    )
}
