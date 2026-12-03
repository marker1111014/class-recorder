package com.classrecorder.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhisperTranscriptCleanerTest {

    @Test
    fun buildSafeWhisperPrompt_avoidsInstructionPhrasesThatLeakIntoSpeech() {
        val prompt = WhisperTranscriptCleaner.buildSafeWhisperPrompt("程式設計")
        assertFalse(prompt.contains("請輸出"))
        assertFalse(prompt.contains("以下"))
        assertFalse(prompt.contains("選擇"))
        assertTrue(prompt.contains("繁體中文"))
        assertTrue(prompt.contains("程式設計"))
    }

    @Test
    fun cleanSegments_filtersHallucinationsSilenceAndRepetitionLoops() {
        val segments = listOf(
            WhisperSegment(
                startSeconds = 0,
                text = "中文字幕提供 這張是國語的文字,是英文的文字",
                noSpeechProb = 0.84,
                avgLogProb = -0.92,
                compressionRatio = 1.15
            ),
            WhisperSegment(
                startSeconds = 60,
                text = "請選擇中文：程式設計 中文字幕提供",
                noSpeechProb = 0.52,
                avgLogProb = -0.78,
                compressionRatio = 1.2
            ),
            WhisperSegment(
                startSeconds = 120,
                text = "獲得一份獎金 上課後,請選擇一張照片,並且請選擇一張照片。上課後,請選擇一張照片,並且請選擇一張照片。",
                noSpeechProb = 0.25,
                avgLogProb = -0.45,
                compressionRatio = 2.65
            ),
            WhisperSegment(
                startSeconds = 284,
                text = "同學請看投影片第三頁的迴圈寫法。中文字幕提供",
                noSpeechProb = 0.05,
                avgLogProb = -0.22,
                compressionRatio = 1.35
            ),
            WhisperSegment(
                startSeconds = 310,
                text = "注意陣列索引從零開始計算。",
                noSpeechProb = 0.04,
                avgLogProb = -0.19,
                compressionRatio = 1.28
            )
        )

        val cleaned = WhisperTranscriptCleaner.cleanSegments(segments, timeOffsetSeconds = 0)
        assertFalse(cleaned.contains("中文字幕提供"))
        assertFalse(cleaned.contains("請選擇中文"))
        assertFalse(cleaned.contains("這張是國語的文字"))
        assertFalse(cleaned.contains("獲得一份獎金"))
        assertEquals("[04:44] 同學請看投影片第三頁的迴圈寫法。 注意陣列索引從零開始計算。", cleaned)
    }

    @Test
    fun cleanSegments_appliesTimeOffsetAcrossChunksAndDropsDuplicateSegments() {
        val segments = listOf(
            WhisperSegment(
                startSeconds = 5,
                text = "這部分在期末考會考。",
                noSpeechProb = 0.03,
                avgLogProb = -0.21,
                compressionRatio = 1.15
            ),
            WhisperSegment(
                startSeconds = 15,
                text = "這部分在期末考會考。",
                noSpeechProb = 0.03,
                avgLogProb = -0.21,
                compressionRatio = 1.15
            )
        )

        val cleaned = WhisperTranscriptCleaner.cleanSegments(segments, timeOffsetSeconds = 1800)
        assertEquals("[30:05] 這部分在期末考會考。", cleaned)
    }
}
