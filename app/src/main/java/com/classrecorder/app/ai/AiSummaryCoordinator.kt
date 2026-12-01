package com.classrecorder.app.ai

import android.content.Context
import com.classrecorder.app.audio.AudioChunker
import com.classrecorder.app.data.db.DailySummaryEntity
import com.classrecorder.app.data.db.RecordingEntity
import com.classrecorder.app.data.db.RecordingStatus
import com.classrecorder.app.data.prefs.AiLlmProvider
import com.classrecorder.app.data.prefs.UserSettings
import com.classrecorder.app.data.repository.ClassRecorderRepository
import com.classrecorder.app.domain.AiExportFormatter
import com.classrecorder.app.domain.FilenameHelper
import com.classrecorder.app.domain.TranscriptChunker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.time.LocalDate

data class AiJobState(
    val activeRecordingIds: Set<Long> = emptySet(),
    val summarizingDates: Set<String> = emptySet(),
    val recordingStatusMap: Map<Long, String> = emptyMap(),
    val dateStatusMap: Map<String, String> = emptyMap()
)

class AiSummaryCoordinator(
    private val context: Context,
    private val repository: ClassRecorderRepository
) {

    private val _jobState = MutableStateFlow(AiJobState())
    val jobState: StateFlow<AiJobState> = _jobState.asStateFlow()

    suspend fun transcribeRecordingOnly(
        recordingId: Long,
        forceRetranscribe: Boolean = false
    ): Result<String> {
        if (recordingId in _jobState.value.activeRecordingIds) {
            return Result.failure(IllegalStateException("該錄音正在 AI 處理中"))
        }
        setRecordingBusy(recordingId, "準備轉錄音檔…")
        return try {
            val rec = repository.getRecordingById(recordingId)
                ?: return Result.failure(IllegalStateException("找不到錄音資料"))
            val settings = repository.preferences.getSettings()
            val transcript = ensureTranscript(rec, settings, forceRetranscribe) { status ->
                setRecordingStatus(recordingId, status)
            }
            Result.success(transcript)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            clearRecordingBusy(recordingId)
        }
    }

    suspend fun summarizeSingleRecording(
        recordingId: Long,
        forceRetranscribe: Boolean = false
    ): Result<RecordingEntity> {
        if (recordingId in _jobState.value.activeRecordingIds) {
            return Result.failure(IllegalStateException("該錄音正在 AI 處理中"))
        }
        setRecordingBusy(recordingId, "準備轉錄與整理…")
        return try {
            val rec = repository.getRecordingById(recordingId)
                ?: return Result.failure(IllegalStateException("找不到錄音資料"))
            val settings = repository.preferences.getSettings()

            val transcript = ensureTranscript(rec, settings, forceRetranscribe) { status ->
                setRecordingStatus(recordingId, status)
            }

            if (settings.effectiveLlmApiKey.isEmpty()) {
                return Result.failure(IllegalStateException("已儲存逐字稿，但尚未設定文字總結 API Key"))
            }

            setRecordingStatus(recordingId, "正在整理重點摘要…")
            val summary = summarizeTranscriptText(
                settings = settings,
                courseTitle = rec.courseName.ifBlank { rec.periodName },
                timeRange = AiExportFormatter.formatRecordingTimeRange(rec),
                transcript = transcript,
                classNote = rec.classNote,
                homeworkNote = rec.homeworkNote,
                onStatusUpdate = { status -> setRecordingStatus(recordingId, status) }
            )
            repository.updateRecordingAiSummary(rec.id, summary)
            val updated = repository.getRecordingById(rec.id) ?: rec.copy(
                transcriptText = transcript,
                aiTranscriptOrSummary = summary
            )
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            clearRecordingBusy(recordingId)
        }
    }

    suspend fun summarizeDay(dateIso: String): Result<DailySummaryEntity> {
        if (dateIso in _jobState.value.summarizingDates) {
            return Result.failure(IllegalStateException("此日期正在產生 AI 總結"))
        }
        setDateBusy(dateIso, "準備整理 $dateIso 課程…")
        return try {
            val settings = repository.preferences.getSettings()
            val recordings = repository.getRecordingsForDate(dateIso)
                .filter { it.status == RecordingStatus.COMPLETED }
                .sortedBy { it.actualStartEpochMs }

            if (recordings.isEmpty()) {
                return Result.failure(IllegalStateException("$dateIso 沒有已完成的錄音可供總結"))
            }
            if (settings.effectiveLlmApiKey.isEmpty()) {
                return Result.failure(
                    IllegalStateException("請先於設定填寫 ${settings.aiLlmProvider.label} 的 API Key")
                )
            }

            val updatedRecordings = mutableListOf<RecordingEntity>()
            recordings.forEachIndexed { idx, rec ->
                val title = rec.courseName.ifBlank { rec.periodName }
                val fileExists = File(rec.filePath).let { it.exists() && it.length() > 512L }

                var currentRec = rec
                if (currentRec.transcriptText.isBlank() && fileExists) {
                    if (!settings.isWhisperConfigured) {
                        throw IllegalStateException("請先於設定填寫 Groq API Key 以轉錄「$title」")
                    }
                    setDateStatus(dateIso, "轉錄 (${idx + 1}/${recordings.size})：$title…")
                    val transcript = ensureTranscript(currentRec, settings, force = false) { s ->
                        setDateStatus(dateIso, "($title) $s")
                    }
                    currentRec = currentRec.copy(transcriptText = transcript)
                }

                if (currentRec.aiTranscriptOrSummary.isBlank() && currentRec.transcriptText.isNotBlank()) {
                    setDateStatus(dateIso, "摘要 (${idx + 1}/${recordings.size})：$title…")
                    val classSummary = summarizeTranscriptText(
                        settings = settings,
                        courseTitle = title,
                        timeRange = AiExportFormatter.formatRecordingTimeRange(currentRec),
                        transcript = currentRec.transcriptText,
                        classNote = currentRec.classNote,
                        homeworkNote = currentRec.homeworkNote,
                        onStatusUpdate = { s -> setDateStatus(dateIso, "($title) $s") }
                    )
                    repository.updateRecordingAiSummary(currentRec.id, classSummary)
                    currentRec = currentRec.copy(aiTranscriptOrSummary = classSummary)
                }
                updatedRecordings.add(currentRec)
            }

            val dow = runCatching { LocalDate.parse(dateIso).dayOfWeek.value }.getOrDefault(1)
            val dayLabel = FilenameHelper.dayOfWeekLabel(dow)
            setDateStatus(dateIso, "正在統整今日總結…")

            val contextText = TranscriptChunker.buildDailyContextForSummary(
                dateIso = dateIso,
                dayLabel = dayLabel,
                recordings = updatedRecordings
            )
            val fullPrompt = TranscriptChunker.buildDailySummaryPrompt(
                dateIso = dateIso,
                dayLabel = dayLabel,
                recordingsContext = contextText,
                userPromptTemplate = settings.aiPromptTemplate
            )

            val rawDaily = if (settings.aiLlmProvider == AiLlmProvider.GROQ_CHUNKED &&
                TranscriptChunker.estimateTokens(fullPrompt) > 4800
            ) {
                val condensedItems = updatedRecordings.joinToString("\n\n") { rec ->
                    val name = rec.courseName.ifBlank { rec.periodName }
                    val time = AiExportFormatter.formatRecordingTimeRange(rec)
                    val summaryLine = rec.aiTranscriptOrSummary.ifBlank {
                        rec.transcriptText.take(600)
                    }
                    "- $time $name：${summaryLine.take(700)}\n  筆記：${rec.classNote} / 作業：${rec.homeworkNote}"
                }
                val compactPrompt = TranscriptChunker.buildDailySummaryPrompt(
                    dateIso = dateIso,
                    dayLabel = dayLabel,
                    recordingsContext = condensedItems,
                    userPromptTemplate = settings.aiPromptTemplate
                )
                AiApiClient.completeText(
                    provider = settings.aiLlmProvider,
                    apiKey = settings.effectiveLlmApiKey,
                    model = settings.effectiveLlmModel,
                    systemPrompt = TranscriptChunker.SUMMARY_SYSTEM_PROMPT,
                    userPrompt = compactPrompt,
                    maxTokens = 2048,
                    onStatusUpdate = { s -> setDateStatus(dateIso, s) }
                )
            } else {
                AiApiClient.completeText(
                    provider = settings.aiLlmProvider,
                    apiKey = settings.effectiveLlmApiKey,
                    model = settings.effectiveLlmModel,
                    systemPrompt = TranscriptChunker.SUMMARY_SYSTEM_PROMPT,
                    userPrompt = fullPrompt,
                    maxTokens = 3072,
                    onStatusUpdate = { s -> setDateStatus(dateIso, s) }
                )
            }

            val fallbackTitle = "$dateIso 課堂總整理"
            val (parsedTitle, parsedBody) = TranscriptChunker.parseDailyTitleAndBody(rawDaily, fallbackTitle)
            repository.saveDailySummary(
                dateIso = dateIso,
                title = parsedTitle,
                summaryText = parsedBody
            )
            val saved = repository.getDailySummary(dateIso) ?: DailySummaryEntity(
                dateIso = dateIso,
                title = parsedTitle,
                summaryText = parsedBody,
                updatedAtEpochMs = System.currentTimeMillis()
            )
            Result.success(saved)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            clearDateBusy(dateIso)
        }
    }

    private suspend fun ensureTranscript(
        rec: RecordingEntity,
        settings: UserSettings,
        force: Boolean,
        onStatus: (String) -> Unit
    ): String {
        if (!force && rec.transcriptText.isNotBlank()) {
            return rec.transcriptText
        }
        val groqKey = settings.groqApiKey.trim()
        if (groqKey.isEmpty()) {
            throw IllegalStateException("請先至設定填寫 Groq API Key（Whisper 轉字用）")
        }
        val audioFile = File(rec.filePath)
        if (!audioFile.exists() || audioFile.length() <= 512L) {
            throw IllegalStateException("找不到有效音檔，無法進行語音轉錄")
        }

        val chunkDir = File(context.cacheDir, "ai_chunks/${rec.id}")
        val split = AudioChunker.splitM4aIfNeeded(audioFile, chunkDir)
        val hint = listOf(rec.courseName, rec.classNote.take(60))
            .filter { it.isNotBlank() }
            .joinToString(" ")

        return try {
            val parts = mutableListOf<String>()
            split.files.forEachIndexed { idx, chunkFile ->
                val prefix = if (split.files.size > 1) {
                    "轉錄第 ${idx + 1}/${split.files.size} 段音檔…"
                } else {
                    "Groq Whisper 轉錄中…"
                }
                onStatus(prefix)
                val partText = AiApiClient.transcribeWithGroqWhisper(
                    apiKey = groqKey,
                    audioFile = chunkFile,
                    model = settings.whisperModel,
                    promptHint = hint,
                    onStatusUpdate = onStatus
                )
                if (partText.isNotBlank()) {
                    if (split.files.size > 1) {
                        parts.add("── 音檔分段 ${idx + 1}/${split.files.size} ──\n$partText")
                    } else {
                        parts.add(partText)
                    }
                }
            }
            val merged = parts.joinToString("\n\n").trim()
            if (merged.isEmpty()) {
                throw IllegalStateException("音檔中未偵測到可轉錄的語音內容")
            }
            repository.updateRecordingTranscript(rec.id, merged)
            merged
        } finally {
            split.cleanupTemps()
            runCatching { chunkDir.deleteRecursively() }
        }
    }

    private suspend fun summarizeTranscriptText(
        settings: UserSettings,
        courseTitle: String,
        timeRange: String,
        transcript: String,
        classNote: String,
        homeworkNote: String,
        onStatusUpdate: (String) -> Unit
    ): String {
        val maxSingleChunkTokens = if (settings.aiLlmProvider == AiLlmProvider.GROQ_CHUNKED) {
            3200
        } else {
            24000
        }
        val chunks = TranscriptChunker.splitIntoChunks(transcript, maxEstimatedTokens = maxSingleChunkTokens)
        if (chunks.size <= 1) {
            val prompt = TranscriptChunker.buildSingleClassSummaryPrompt(
                courseTitle = courseTitle,
                timeRange = timeRange,
                transcript = transcript,
                classNote = classNote,
                homeworkNote = homeworkNote
            )
            return AiApiClient.completeText(
                provider = settings.aiLlmProvider,
                apiKey = settings.effectiveLlmApiKey,
                model = settings.effectiveLlmModel,
                systemPrompt = TranscriptChunker.SUMMARY_SYSTEM_PROMPT,
                userPrompt = prompt,
                maxTokens = 2048,
                onStatusUpdate = onStatusUpdate
            )
        }

        val chunkSummaries = mutableListOf<String>()
        chunks.forEachIndexed { idx, chunk ->
            onStatusUpdate("分段摘要 ${idx + 1}/${chunks.size}…")
            val mapPrompt = TranscriptChunker.buildChunkMapPrompt(
                courseTitle = courseTitle,
                chunkIndex = idx + 1,
                totalChunks = chunks.size,
                chunkText = chunk
            )
            val partSummary = AiApiClient.completeText(
                provider = settings.aiLlmProvider,
                apiKey = settings.effectiveLlmApiKey,
                model = settings.effectiveLlmModel,
                systemPrompt = TranscriptChunker.SUMMARY_SYSTEM_PROMPT,
                userPrompt = mapPrompt,
                maxTokens = 1024,
                onStatusUpdate = onStatusUpdate
            )
            chunkSummaries.add(partSummary)
        }

        onStatusUpdate("統整單節重點…")
        val reducePrompt = TranscriptChunker.buildSingleClassReducePrompt(
            courseTitle = courseTitle,
            timeRange = timeRange,
            chunkSummaries = chunkSummaries,
            classNote = classNote,
            homeworkNote = homeworkNote
        )
        return AiApiClient.completeText(
            provider = settings.aiLlmProvider,
            apiKey = settings.effectiveLlmApiKey,
            model = settings.effectiveLlmModel,
            systemPrompt = TranscriptChunker.SUMMARY_SYSTEM_PROMPT,
            userPrompt = reducePrompt,
            maxTokens = 2048,
            onStatusUpdate = onStatusUpdate
        )
    }

    private fun setRecordingBusy(id: Long, msg: String) {
        _jobState.update {
            it.copy(
                activeRecordingIds = it.activeRecordingIds + id,
                recordingStatusMap = it.recordingStatusMap + (id to msg)
            )
        }
    }

    private fun setRecordingStatus(id: Long, msg: String) {
        _jobState.update {
            it.copy(recordingStatusMap = it.recordingStatusMap + (id to msg))
        }
    }

    private fun clearRecordingBusy(id: Long) {
        _jobState.update {
            it.copy(
                activeRecordingIds = it.activeRecordingIds - id,
                recordingStatusMap = it.recordingStatusMap - id
            )
        }
    }

    private fun setDateBusy(dateIso: String, msg: String) {
        _jobState.update {
            it.copy(
                summarizingDates = it.summarizingDates + dateIso,
                dateStatusMap = it.dateStatusMap + (dateIso to msg)
            )
        }
    }

    private fun setDateStatus(dateIso: String, msg: String) {
        _jobState.update {
            it.copy(dateStatusMap = it.dateStatusMap + (dateIso to msg))
        }
    }

    private fun clearDateBusy(dateIso: String) {
        _jobState.update {
            it.copy(
                summarizingDates = it.summarizingDates - dateIso,
                dateStatusMap = it.dateStatusMap - dateIso
            )
        }
    }
}
