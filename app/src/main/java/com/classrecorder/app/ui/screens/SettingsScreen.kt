package com.classrecorder.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.classrecorder.app.data.prefs.AiLlmProvider
import com.classrecorder.app.data.prefs.AudioQualityPreset
import com.classrecorder.app.data.prefs.UserSettings
import com.classrecorder.app.domain.FilenameHelper
import com.classrecorder.app.ui.MainUiState
import com.classrecorder.app.ui.PermissionStatus
import com.classrecorder.app.ui.components.PermissionChecklistCard

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    permissionStatus: PermissionStatus,
    onRequestRecordAudio: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onSelectAudioQuality: (AudioQualityPreset) -> Unit,
    onUpdateBuffers: (startSec: Int, endSec: Int) -> Unit,
    onToggleShowWeekends: (Boolean) -> Unit,
    onToggleKeepArmedOvernight: (Boolean) -> Unit,
    onToggleKeepMicWarmBetweenClasses: (Boolean) -> Unit,
    onToggleAutoSummarizeAfterClass: (Boolean) -> Unit,
    onSaveAiProviderConfig: (
        groqApiKey: String,
        whisperModel: String,
        provider: AiLlmProvider,
        llmApiKey: String,
        llmModel: String
    ) -> Unit,
    onFetchAvailableModels: (
        provider: AiLlmProvider,
        apiKey: String,
        onResult: (Result<List<String>>) -> Unit
    ) -> Unit,
    onUpdatePromptTemplate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showPromptDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "設定",
                style = MaterialTheme.typography.headlineSmall
            )
        }

        item {
            PermissionChecklistCard(
                status = permissionStatus,
                onRequestRecordAudio = onRequestRecordAudio,
                onRequestNotifications = onRequestNotifications,
                onOpenExactAlarmSettings = onOpenExactAlarmSettings,
                onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings
            )
        }

        item {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("錄音音質（.m4a）", style = MaterialTheme.typography.titleMedium)
                    AudioQualityPreset.entries.forEach { preset ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectAudioQuality(preset) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = (uiState.settings.audioQuality == preset),
                                onClick = { onSelectAudioQuality(preset) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(preset.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    preset.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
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
                    Text("緩衝時間", style = MaterialTheme.typography.titleMedium)

                    Text("提前開錄", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 15, 30, 60).forEach { sec ->
                            FilterChip(
                                selected = (uiState.settings.startBufferSeconds == sec),
                                onClick = { onUpdateBuffers(sec, uiState.settings.endBufferSeconds) },
                                shape = RectangleShape,
                                label = { Text(if (sec == 0) "準時" else "${sec}秒") }
                            )
                        }
                    }

                    Text("延後停止", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 30, 60, 120).forEach { sec ->
                            FilterChip(
                                selected = (uiState.settings.endBufferSeconds == sec),
                                onClick = { onUpdateBuffers(uiState.settings.startBufferSeconds, sec) },
                                shape = RectangleShape,
                                label = { Text(if (sec == 0) "準時" else "${sec}秒") }
                            )
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("排程選項", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("顯示週六日", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = uiState.settings.showWeekends,
                            onCheckedChange = onToggleShowWeekends
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("課間維持麥克風待機", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "避免系統鎖定背景重啟麥克風；下課期間不寫入檔案",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.settings.keepMicWarmBetweenClasses,
                            onCheckedChange = onToggleKeepMicWarmBetweenClasses
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("跨夜維持守候", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "關閉：放學後結束待機；開啟：隔日自動開錄",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.settings.keepArmedOvernight,
                            onCheckedChange = onToggleKeepArmedOvernight
                        )
                    }
                }
            }
        }

        item {
            AiConfigSettingsCard(
                settings = uiState.settings,
                onToggleAutoSummarizeAfterClass = onToggleAutoSummarizeAfterClass,
                onSaveAiProviderConfig = onSaveAiProviderConfig,
                onFetchAvailableModels = onFetchAvailableModels
            )
        }

        item {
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
                    Text("AI 提示詞範本", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = uiState.settings.aiPromptTemplate,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3
                    )
                    OutlinedButton(
                        onClick = { showPromptDialog = true },
                        shape = RectangleShape
                    ) {
                        Text("編輯範本")
                    }
                }
            }
        }

        item {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("本機空間", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "已使用 ${FilenameHelper.formatFileSize(uiState.totalStorageBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showPromptDialog) {
        PromptEditorDialog(
            currentTemplate = uiState.settings.aiPromptTemplate,
            onSave = {
                onUpdatePromptTemplate(it)
                showPromptDialog = false
            },
            onDismiss = { showPromptDialog = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiConfigSettingsCard(
    settings: UserSettings,
    onToggleAutoSummarizeAfterClass: (Boolean) -> Unit,
    onSaveAiProviderConfig: (
        groqApiKey: String,
        whisperModel: String,
        provider: AiLlmProvider,
        llmApiKey: String,
        llmModel: String
    ) -> Unit,
    onFetchAvailableModels: (
        provider: AiLlmProvider,
        apiKey: String,
        onResult: (Result<List<String>>) -> Unit
    ) -> Unit
) {
    var groqKeyDraft by remember(settings.groqApiKey) { mutableStateOf(settings.groqApiKey) }
    var showGroqKey by remember { mutableStateOf(false) }
    var whisperModelDraft by remember(settings.whisperModel) { mutableStateOf(settings.whisperModel) }

    var selectedProvider by remember(settings.aiLlmProvider) { mutableStateOf(settings.aiLlmProvider) }
    var llmKeyDraft by remember(settings.llmApiKey) { mutableStateOf(settings.llmApiKey) }
    var showLlmKey by remember { mutableStateOf(false) }
    var llmModelDraft by remember(settings.llmModel, settings.aiLlmProvider) {
        mutableStateOf(settings.llmModel.ifBlank { settings.aiLlmProvider.defaultModel })
    }

    var isLoadingModels by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<String>?>(null) }

    Surface(
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("AI 整理（Whisper ＋ LLM）", style = MaterialTheme.typography.titleMedium)
                Surface(
                    shape = RectangleShape,
                    color = if (settings.isSummaryAiConfigured) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = if (settings.isSummaryAiConfigured) "已就緒" else "待設定",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = "1. 語音轉文字（Groq Whisper · 免費每日 8 小時）",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )

            OutlinedTextField(
                value = groqKeyDraft,
                onValueChange = { groqKeyDraft = it },
                label = { Text("Groq API Key（gsk_...）") },
                placeholder = { Text("console.groq.com 免費申請") },
                singleLine = true,
                shape = RectangleShape,
                visualTransformation = if (showGroqKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showGroqKey = !showGroqKey }) {
                        Icon(
                            imageVector = if (showGroqKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "顯示或隱藏 Key"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("whisper-large-v3-turbo", "whisper-large-v3").forEach { modelId ->
                    FilterChip(
                        selected = (whisperModelDraft == modelId),
                        onClick = { whisperModelDraft = modelId },
                        shape = RectangleShape,
                        label = {
                            Text(if (modelId.endsWith("turbo")) "v3-turbo（快）" else "v3（精準）")
                        }
                    )
                }
            }

            HorizontalDivider()

            Text(
                text = "2. 重點總結引擎（免費 LLM）",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )

            AiLlmProvider.entries.forEach { provider ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedProvider = provider
                            llmModelDraft = provider.defaultModel
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = (selectedProvider == provider),
                        onClick = {
                            selectedProvider = provider
                            llmModelDraft = provider.defaultModel
                        }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(provider.label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = provider.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (selectedProvider != AiLlmProvider.GROQ_CHUNKED) {
                OutlinedTextField(
                    value = llmKeyDraft,
                    onValueChange = { llmKeyDraft = it },
                    label = { Text("${selectedProvider.label} API Key") },
                    placeholder = { Text("${selectedProvider.keyHintUrl} 免費取得") },
                    singleLine = true,
                    shape = RectangleShape,
                    visualTransformation = if (showLlmKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showLlmKey = !showLlmKey }) {
                            Icon(
                                imageVector = if (showLlmKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "顯示或隱藏 Key"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    text = "已選擇同組 Groq Key；長逐字稿將自動切段摘要避開 8K TPM 限制",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = llmModelDraft,
                    onValueChange = { llmModelDraft = it },
                    label = { Text("模型 ID") },
                    singleLine = true,
                    shape = RectangleShape,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        val effectiveKey = if (selectedProvider == AiLlmProvider.GROQ_CHUNKED) {
                            llmKeyDraft.ifBlank { groqKeyDraft }
                        } else {
                            llmKeyDraft
                        }
                        isLoadingModels = true
                        onFetchAvailableModels(selectedProvider, effectiveKey) { res ->
                            isLoadingModels = false
                            res.onSuccess { list -> fetchedModels = list }
                        }
                    },
                    enabled = !isLoadingModels,
                    shape = RectangleShape
                ) {
                    if (isLoadingModels) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("載入")
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                selectedProvider.suggestedModels.forEach { presetModel ->
                    FilterChip(
                        selected = (llmModelDraft.trim() == presetModel),
                        onClick = { llmModelDraft = presetModel },
                        shape = RectangleShape,
                        label = { Text(presetModel.substringAfterLast('/')) }
                    )
                }
            }

            Button(
                onClick = {
                    onSaveAiProviderConfig(
                        groqKeyDraft,
                        whisperModelDraft,
                        selectedProvider,
                        llmKeyDraft,
                        llmModelDraft
                    )
                },
                shape = RectangleShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("儲存 AI 設定")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("下課後自動轉字並摘要", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "課堂自動結束後於背景產生單節整理（需設定 Key）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.autoSummarizeAfterClass,
                    onCheckedChange = onToggleAutoSummarizeAfterClass
                )
            }
        }
    }

    fetchedModels?.let { models ->
        AlertDialog(
            onDismissRequest = { fetchedModels = null },
            shape = RectangleShape,
            title = { Text("選擇模型（共 ${models.size} 個）") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    models.forEach { modelId ->
                        Text(
                            text = modelId,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    llmModelDraft = modelId
                                    fetchedModels = null
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                        )
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { fetchedModels = null }, shape = RectangleShape) {
                    Text("關閉")
                }
            }
        )
    }
}

@Composable
private fun PromptEditorDialog(
    currentTemplate: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(currentTemplate) { mutableStateOf(currentTemplate) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        title = { Text("提示詞範本") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    minLines = 6,
                    maxLines = 12,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    onClick = { text = UserSettings.DEFAULT_AI_PROMPT_TEMPLATE },
                    shape = RectangleShape
                ) {
                    Text("恢復預設")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(text) }, shape = RectangleShape) {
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
