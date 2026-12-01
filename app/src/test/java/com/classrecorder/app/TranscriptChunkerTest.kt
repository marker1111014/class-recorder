package com.classrecorder.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptChunkerTest {

    @Test
    fun estimateTokens_conservativelyWeightsChineseAndAscii() {
        assertEquals(0, TranscriptChunker.estimateTokens("   "))
        val chineseTokens = TranscriptChunker.estimateTokens("今天講微積分與線性代數的應用。")
        val englishTokens = TranscriptChunker.estimateTokens("Today we review Ohm's law and Kirchhoff equations.")
        assertTrue(chineseTokens >= 20)
        assertTrue(englishTokens >= 15)
    }

    @Test
    fun splitIntoChunks_splitsLongTranscriptAtSentenceBoundariesWithinBudget() {
        val sentence = "這是測試課程的講解內容，包含公式推導與課後作業提醒。"
        val longText = (1..250).joinToString("") { "第${it}句：$sentence\n" }

        val chunks = TranscriptChunker.splitIntoChunks(longText, maxEstimatedTokens = 1200)
        assertTrue(chunks.size > 3)
        chunks.forEach { chunk ->
            assertTrue("Chunk exceeded token budget: ${TranscriptChunker.estimateTokens(chunk)}",
                TranscriptChunker.estimateTokens(chunk) <= 1250)
        }
        val rejoined = chunks.joinToString("\n")
        assertTrue(rejoined.contains("第1句："))
        assertTrue(rejoined.contains("第250句："))
    }

    @Test
    fun splitIntoChunks_handlesSingleUnpunctuatedHugeBlockGracefully() {
        val giant = "甲".repeat(4000)
        val chunks = TranscriptChunker.splitIntoChunks(giant, maxEstimatedTokens = 1000)
        assertTrue(chunks.size >= 5)
        assertEquals(4000, chunks.sumOf { it.length })
    }

    @Test
    fun stripThinkingTags_and_parseDailyTitleAndBody_extractCleanOutput() {
        val raw = """
            <think>
            internal reasoning steps
            </think>
            標題：基礎電路與微積分重點

            1. 【今日時間軸總覽】
            早上複習克希荷夫定律。
        """.trimIndent()

        val (title, body) = TranscriptChunker.parseDailyTitleAndBody(raw, "備用標題")
        assertEquals("基礎電路與微積分重點", title)
        assertFalse(body.contains("<think>"))
        assertTrue(body.startsWith("1. 【今日時間軸總覽】"))
    }
}
