package com.classrecorder.app.domain

import com.classrecorder.app.data.db.RecordingEntity
import kotlin.math.ceil

object TranscriptChunker {

    /**
     * Conservative token estimate for mixed Traditional Chinese and English text so free-tier
     * providers with tight TPM ceilings (such as Groq 8K TPM) do not hit 429 on single calls.
     */
    fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        var cjk = 0
        var other = 0
        for (ch in text) {
            if (ch.code >= 0x2E80) {
                cjk++
            } else {
                other++
            }
        }
        return ceil(cjk * 1.55 + other * 0.42).toInt().coerceAtLeast(1)
    }

    /**
     * Splits long transcripts into chunks whose estimated token count stays within [maxEstimatedTokens].
     * Prefers newline and sentence boundaries.
     */
    fun splitIntoChunks(text: String, maxEstimatedTokens: Int = 3400): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        if (estimateTokens(clean) <= maxEstimatedTokens) return listOf(clean)

        val units = splitSentencesPreservingContent(clean)
        val result = mutableListOf<String>()
        val current = StringBuilder()

        fun flushCurrent() {
            val s = current.toString().trim()
            if (s.isNotEmpty()) result.add(s)
            current.clear()
        }

        for (unit in units) {
            if (estimateTokens(unit) > maxEstimatedTokens) {
                flushCurrent()
                result.addAll(splitOversizedUnit(unit, maxEstimatedTokens))
                continue
            }
            val candidateTokens = estimateTokens(current.toString()) + estimateTokens(unit) + 2
            if (current.isNotEmpty() && candidateTokens > maxEstimatedTokens) {
                flushCurrent()
            }
            if (current.isNotEmpty()) current.append('\n')
            current.append(unit)
        }
        flushCurrent()
        return result
    }

    private fun splitSentencesPreservingContent(text: String): List<String> {
        val out = mutableListOf<String>()
        val buf = StringBuilder()
        for (ch in text) {
            buf.append(ch)
            if (ch == '\n' || ch == '。' || ch == '！' || ch == '？' || ch == ';' || ch == '；') {
                val item = buf.toString().trim()
                if (item.isNotEmpty()) out.add(item)
                buf.clear()
            }
        }
        val tail = buf.toString().trim()
        if (tail.isNotEmpty()) out.add(tail)
        return out
    }

    private fun splitOversizedUnit(unit: String, maxEstimatedTokens: Int): List<String> {
        val out = mutableListOf<String>()
        var idx = 0
        // Even worst-case pure CJK (~1.6 tok/char) fits safely under half-char budget
        val safeCharStep = (maxEstimatedTokens / 1.65).toInt().coerceAtLeast(200)
        while (idx < unit.length) {
            val end = (idx + safeCharStep).coerceAtMost(unit.length)
            val part = unit.substring(idx, end).trim()
            if (part.isNotEmpty()) out.add(part)
            idx = end
        }
        return out
    }

    fun stripThinkingTags(raw: String): String {
        val withoutThink = raw.replace(Regex("(?s)<think>.*?</think>\\s*"), "")
        return withoutThink.trim()
    }

    const val SUMMARY_SYSTEM_PROMPT =
        "你是親切且精準的大學課堂助教，一律使用台灣繁體中文回答。" +
            "請忠實依據課堂語音轉錄文字與學生補充筆記整理重點，不可憑空捏造未提及的考試或作業日期。" +
            "手機直立閱讀版面較窄，請使用簡潔項目符號（`- `）條列整理，避免使用 `| --- |` 文字框線表格造成換行錯位。" +
            "數學式請以易讀排版撰寫，優先使用清晰純文字與 Unicode 數學符號（如 ≈、≤、≥、×、÷、√、∫、∑、lim、aˣ、x²、dy/dx），非必要請避免輸出過多反斜線語法（如 \\dfrac、\\text、\\( ... \\)）。"

    fun buildSingleClassSummaryPrompt(
        courseTitle: String,
        timeRange: String,
        transcript: String,
        classNote: String,
        homeworkNote: String
    ): String = buildString {
        appendLine("請將以下單節課堂內容整理成條理清晰的重點筆記（繁體中文）：")
        appendLine("- 課程：$courseTitle（$timeRange）")
        if (classNote.isNotBlank()) {
            appendLine("- 學生補充筆記：${classNote.trim()}")
        }
        if (homeworkNote.isNotBlank()) {
            appendLine("- 學生標記待辦／作業：${homeworkNote.trim()}")
        }
        appendLine()
        appendLine("請依下列結構整理（用簡潔項目 `- ` 條列重點，**粗體**僅加在項目關鍵詞且前後不要留空格；數學式優先寫成易讀符號如 `eˣ`、`x²`、`dy/dx`、`≈`）：")
        appendLine("### 核心內容")
        appendLine("- **重點主題**：精簡說明核心概念（自動修正語音同音誤字）")
        appendLine()
        appendLine("### 作業／考試／提醒")
        appendLine("- 列出老師交代事項（若無則寫「無特別交代」）")
        appendLine()
        appendLine("【課堂逐字稿】")
        appendLine(transcript.trim())
    }

    fun buildChunkMapPrompt(
        courseTitle: String,
        chunkIndex: Int,
        totalChunks: Int,
        chunkText: String
    ): String = buildString {
        appendLine("以下是「$courseTitle」課堂逐字稿的第 $chunkIndex/$totalChunks 段，請精簡提煉重點（保留所有專有名詞、公式概念、老師強調與作業/考試期限，不要遺漏細節，約 200~350 字繁體中文）：")
        appendLine()
        appendLine(chunkText.trim())
    }

    fun buildSingleClassReducePrompt(
        courseTitle: String,
        timeRange: String,
        chunkSummaries: List<String>,
        classNote: String,
        homeworkNote: String
    ): String = buildString {
        appendLine("請根據以下同一堂課的分段摘要與筆記，整合成最終完整的一節課重點總結（繁體中文）：")
        appendLine("- 課程：$courseTitle（$timeRange）")
        if (classNote.isNotBlank()) {
            appendLine("- 學生補充筆記：${classNote.trim()}")
        }
        if (homeworkNote.isNotBlank()) {
            appendLine("- 學生標記待辦／作業：${homeworkNote.trim()}")
        }
        appendLine()
        appendLine("請依下列結構整理（用簡潔項目 `- ` 條列重點，**粗體**僅加在項目關鍵詞且前後不要留空格；數學式優先寫成易讀符號如 `eˣ`、`x²`、`dy/dx`、`≈`）：")
        appendLine("### 核心內容")
        appendLine("- **重點主題**：完整合併分段重點，消除重複並保留重要概念")
        appendLine()
        appendLine("### 作業／考試／提醒")
        appendLine("- 列出老師交代事項（若無則寫「無特別交代」）")
        appendLine()
        chunkSummaries.forEachIndexed { idx, summary ->
            appendLine("【第 ${idx + 1} 段重點】")
            appendLine(summary.trim())
            appendLine()
        }
    }

    fun buildDailyContextForSummary(
        dateIso: String,
        dayLabel: String,
        recordings: List<RecordingEntity>
    ): String = buildString {
        appendLine("【日期】$dateIso（$dayLabel）")
        recordings.sortedBy { it.actualStartEpochMs }.forEachIndexed { idx, rec ->
            val title = rec.courseName.ifBlank { rec.periodName }
            val timeRange = AiExportFormatter.formatRecordingTimeRange(rec)
            appendLine("### ${idx + 1}. $timeRange｜$title（${rec.periodName}）")
            if (rec.classNote.isNotBlank()) {
                appendLine("- 手寫筆記：${rec.classNote.trim()}")
            }
            if (rec.homeworkNote.isNotBlank()) {
                appendLine("- 交代事項：${rec.homeworkNote.trim()}")
            }
            val material = when {
                rec.aiTranscriptOrSummary.isNotBlank() -> "單節摘要：\n${rec.aiTranscriptOrSummary.trim()}"
                rec.transcriptText.isNotBlank() -> "逐字稿：\n${rec.transcriptText.trim()}"
                else -> "（本段無文字紀錄）"
            }
            appendLine(material)
            appendLine()
        }
    }

    fun buildDailySummaryPrompt(
        dateIso: String,
        dayLabel: String,
        recordingsContext: String,
        userPromptTemplate: String
    ): String = buildString {
        appendLine(userPromptTemplate.trim())
        appendLine()
        appendLine("請在輸出最第一行先寫一個簡短主題標題，格式為：`標題：〇〇〇〇`（15 字以內），空一行後再接續上述整理內容。")
        appendLine()
        appendLine("---")
        appendLine(recordingsContext.trim())
        if (!recordingsContext.contains(dateIso)) {
            appendLine("日期：$dateIso（$dayLabel）")
        }
    }

    fun parseDailyTitleAndBody(rawOutput: String, fallbackTitle: String): Pair<String, String> {
        val clean = stripThinkingTags(rawOutput)
        val lines = clean.lines()
        val firstNonBlankIdx = lines.indexOfFirst { it.isNotBlank() }
        if (firstNonBlankIdx >= 0) {
            val first = lines[firstNonBlankIdx].trim()
            val match = Regex("^(?:標題|主題)[：:]\\s*(.+)$").find(first)
            if (match != null) {
                val parsedTitle = match.groupValues[1].trim().take(40)
                val body = lines.drop(firstNonBlankIdx + 1).joinToString("\n").trim()
                return (parsedTitle.ifBlank { fallbackTitle }) to body.ifBlank { clean }
            }
        }
        return fallbackTitle to clean
    }
}
