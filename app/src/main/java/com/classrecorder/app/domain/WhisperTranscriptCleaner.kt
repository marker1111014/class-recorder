package com.classrecorder.app.domain

import java.util.Locale

data class WhisperSegment(
    val startSeconds: Int,
    val text: String,
    val noSpeechProb: Double = 0.0,
    val avgLogProb: Double = 0.0,
    val compressionRatio: Double = 1.0
)

object WhisperTranscriptCleaner {

    private const val NO_SPEECH_HARD_THRESHOLD = 0.72
    private const val NO_SPEECH_SOFT_THRESHOLD = 0.45
    private const val AVG_LOGPROB_WITH_NOISE_THRESHOLD = -0.65
    private const val AVG_LOGPROB_HARD_THRESHOLD = -1.05
    private const val COMPRESSION_RATIO_THRESHOLD = 2.20

    private val CLICHE_HALLUCINATION_REGEXES = listOf(
        Regex("繁體中文字幕提供|簡體中文字幕提供|中文字幕提供|中文字幕組|字幕志願者|字幕提供"),
        Regex("由\\s*Amara\\.org\\s*社群提供|Amara\\.org"),
        Regex("請不吝點讚[、,，\\s]*訂閱[、,，\\s]*轉發[、,，\\s]*打賞.*"),
        Regex("支持明鏡與點點欄目|明鏡與點點欄目"),
        Regex("謝謝大家收看|感謝收看|謝謝收看|謝謝觀看|感謝觀看|歡迎訂閱.*頻道|訂閱本頻道"),
        Regex("請選擇中文[：:][^\\s，。！？]*"),
        Regex("這張是國語的文字[,，\\s]*是英文的文字"),
        Regex("CC字幕|(?i)subtitles by\\s+\\S+|(?i)thank(?:s| you) for watching\\.?"),
        Regex("^\\s*中文字幕\\s*$")
    )

    private val REPEATED_LONG_CLAUSE_REGEX = Regex("(.{7,64}?)(?:[\\s,，。！？!?：:]*\\1){2,}")

    /**
     * Builds a minimal Traditional Chinese context seed for Whisper without instruction phrasing
     * (imperative instructions like "請輸出繁體中文" tend to leak verbatim during silent sections).
     */
    fun buildSafeWhisperPrompt(courseTitle: String): String {
        val cleanCourse = courseTitle
            .replace(Regex("[\\r\\n：:]+"), " ")
            .trim()
            .take(24)
        return if (cleanCourse.isNotBlank()) {
            "繁體中文，$cleanCourse。"
        } else {
            "繁體中文，台灣用語。"
        }
    }

    fun cleanSegments(
        segments: List<WhisperSegment>,
        fallbackText: String = "",
        timeOffsetSeconds: Int = 0
    ): String {
        if (segments.isNotEmpty()) {
            val sb = StringBuilder()
            var lastStampSecond = -60
            var lastNormalizedSegment = ""

            for (seg in segments) {
                val rawText = seg.text.trim()
                if (rawText.isEmpty()) continue

                if (shouldDiscardSegment(seg.noSpeechProb, seg.avgLogProb, seg.compressionRatio)) {
                    continue
                }

                val cleaned = cleanSegmentText(rawText)
                if (!hasMeaningfulSpeechContent(cleaned)) continue

                val normalized = normalizeForComparison(cleaned)
                if (normalized.length >= 6 && normalized == lastNormalizedSegment) {
                    continue
                }
                lastNormalizedSegment = normalized

                val startSec = seg.startSeconds.coerceAtLeast(0) + timeOffsetSeconds
                if (startSec - lastStampSecond >= 45 || sb.isEmpty()) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append('[')
                    sb.append(String.format(Locale.US, "%02d:%02d", startSec / 60, startSec % 60))
                    sb.append("] ")
                    lastStampSecond = startSec
                } else {
                    sb.append(' ')
                }
                sb.append(cleaned)
            }
            return sb.toString().trim()
        }

        val cleanedFallback = cleanSegmentText(fallbackText.trim())
        if (!hasMeaningfulSpeechContent(cleanedFallback)) return ""
        val stamp = String.format(Locale.US, "[%02d:%02d] ", timeOffsetSeconds / 60, timeOffsetSeconds % 60)
        return "$stamp$cleanedFallback".trim()
    }

    internal fun shouldDiscardSegment(
        noSpeechProb: Double,
        avgLogProb: Double,
        compressionRatio: Double
    ): Boolean {
        if (noSpeechProb >= NO_SPEECH_HARD_THRESHOLD) return true
        if (noSpeechProb >= NO_SPEECH_SOFT_THRESHOLD && avgLogProb <= AVG_LOGPROB_WITH_NOISE_THRESHOLD) return true
        if (avgLogProb <= AVG_LOGPROB_HARD_THRESHOLD) return true
        if (compressionRatio >= COMPRESSION_RATIO_THRESHOLD) return true
        return false
    }

    internal fun cleanSegmentText(raw: String): String {
        var text = raw.trim()
        for (regex in CLICHE_HALLUCINATION_REGEXES) {
            text = text.replace(regex, " ")
        }
        text = text.replace(REPEATED_LONG_CLAUSE_REGEX) { match ->
            val unit = match.groupValues[1].trim()
            if (unit.length >= 10) "" else unit
        }
        text = collapseRepeatedPairSentences(text)

        return text
            .replace(Regex("\\s{2,}"), " ")
            .replace(Regex("^[\\s,，。、；;：:！？!?]+"), "")
            .trim()
    }

    private fun collapseRepeatedPairSentences(text: String): String {
        val clauses = text.split(Regex("(?<=[。！？!?])\\s*|\\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (clauses.size < 2) return text

        val result = mutableListOf<String>()
        var prevNorm = ""
        for (clause in clauses) {
            val norm = normalizeForComparison(clause)
            if (norm.length >= 8 && norm == prevNorm) {
                continue
            }
            result.add(clause)
            prevNorm = norm
        }
        return result.joinToString(" ")
    }

    internal fun hasMeaningfulSpeechContent(text: String): Boolean {
        val alphaNumOrCjk = text.count { ch ->
            ch.isLetterOrDigit() || Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HAN
        }
        return alphaNumOrCjk >= 2
    }

    private fun normalizeForComparison(text: String): String {
        return text.lowercase(Locale.US)
            .replace(Regex("[\\s,，。、；;：:！？!?「」『』()（）\"']+"), "")
    }
}
