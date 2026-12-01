package com.classrecorder.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownSummaryParserTest {

    @Test
    fun parseBlocks_handlesRealScreenshotOutputWithoutStrayAsterisks() {
        val raw = """
            **1. 【核心內容】 **
            - **AI 協作**：只要了解其運作，修改與調整都不會太困難。
            - **專題與考試的差異**：專題較複雜，需要處理硬件問題。
            - **硬體配置** (`Arduino UNO`)

            2. 【作業／考試／提醒】
            - 下週三繳交報告
        """.trimIndent()

        val sections = MarkdownSummaryParser.groupIntoSections(raw)
        assertEquals(2, sections.size)

        assertEquals("1. 【核心內容】", sections[0].title)
        assertFalse(sections[0].isHighlightedSection)
        assertEquals(3, sections[0].blocks.size)

        val firstBullet = sections[0].blocks[0] as SummaryBlock.BulletItem
        assertEquals("AI 協作", firstBullet.spans[0].text)
        assertTrue(firstBullet.spans[0].isBold)
        assertFalse(firstBullet.spans.joinToString("") { it.text }.contains("*"))

        val thirdBullet = sections[0].blocks[2] as SummaryBlock.BulletItem
        assertTrue(thirdBullet.spans.any { it.isCode && it.text == "Arduino UNO" })

        assertEquals("2. 【作業／考試／提醒】", sections[1].title)
        assertTrue(sections[1].isHighlightedSection)
        assertEquals(1, sections[1].blocks.size)
    }

    @Test
    fun stripMarkdownForPreview_removesAsterisksAndHashes() {
        val raw = """
            ### 課程重點
            - **克希荷夫定律**：節點電流總和為零
            - 複習 *習題二* 與 `RC 電路`
        """.trimIndent()

        val preview = MarkdownSummaryParser.stripMarkdownForPreview(raw)
        assertFalse(preview.contains("*"))
        assertFalse(preview.contains("#"))
        assertFalse(preview.contains("`"))
        assertTrue(preview.contains("▪ 克希荷夫定律：節點電流總和為零"))
        assertTrue(preview.contains("▪ 複習 習題二 與 RC 電路"))
    }

    @Test
    fun parseTranscriptSegments_splitsTimestampsAndText() {
        val raw = """
            [00:00] 各位同學早安，今天我們來看 Arduino UNO 的序列埠。
            這段沒有時間戳但應該保留。
            [01:45] 請大家打開範例程式。
        """.trimIndent()

        val segments = MarkdownSummaryParser.parseTranscriptSegments(raw)
        assertEquals(3, segments.size)
        assertEquals("00:00", segments[0].timestamp)
        assertTrue(segments[0].text.contains("Arduino UNO"))
        assertEquals(null, segments[1].timestamp)
        assertEquals("01:45", segments[2].timestamp)
    }
}
