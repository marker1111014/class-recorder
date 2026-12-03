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

    @Test
    fun parseBlocks_convertsLatexInlineAndBlockMathFromScreenshotCleanly() {
        val raw = """
            ### 核心內容
            - 介紹自然指數\(e\approx2.71828\)、\(e^x\)的導數仍是\(e^x\)，且\(e^x\)永不為0。
            - 一般指數函數\(a^x\)的微分公式為\(\dfrac{d}{dx}a^x=a^x\ln a\)，若\(a=e\)則\(\ln a=1\)。
            - 指數函數分為**第一類**\(a^x\)、**第二類**\((\text{常數})^{f(x)}\)、**第三類**\([f(x)]^{g(x)}\)。
            - 乘積微分公式\((uv)'=u'v+uv'\)。
            \[ \lim_{x \to 0} \frac{\sin x}{x} = 1 \]
        """.trimIndent()

        val preview = MarkdownSummaryParser.stripMarkdownForPreview(raw)
        assertFalse(preview.contains("\\("))
        assertFalse(preview.contains("\\dfrac"))
        assertFalse(preview.contains("\\text"))
        assertFalse(preview.contains("\\approx"))
        assertFalse(preview.contains("\\["))

        assertTrue(preview.contains("e ≈ 2.71828"))
        assertTrue(preview.contains("eˣ"))
        assertTrue(preview.contains("d/dx aˣ = aˣ ln a"))
        assertTrue(preview.contains("a = e"))
        assertTrue(preview.contains("ln a = 1"))
        assertTrue(preview.contains("(常數)^(f(x))"))
        assertTrue(preview.contains("[f(x)]^(g(x))"))
        assertTrue(preview.contains("(uv)' = u'v + uv'"))

        val blocks = MarkdownSummaryParser.parseBlocks(raw)
        val mathBlock = blocks.last() as SummaryBlock.MathBlock
        assertTrue(mathBlock.spans.any { it.script == ScriptStyle.SUBSCRIPT && it.text.contains("x → 0") })
    }

    @Test
    fun parseBlocks_convertsPipeTablesWithBlankLinesIntoStructuredTableBlocks() {
        val raw = """
            1. 今日時間軸總覽
            | 時間        | 課程 | 主要活動 |

            |-------------|------|----------|

            | 09:10 ~ 10:00 | Linux | 介紹 Linux、套件管理、安裝 SM Player。 |

            | 10:10 ~ 11:00 | Linux | Linux 主機概念、Blender 5.3 下載與安裝。 |

            | 15:50 ~ 16:40 | 數學 | 指數與對數、\(e^x\) 微分公式。 |
        """.trimIndent()

        val blocks = MarkdownSummaryParser.parseBlocks(raw)
        val table = blocks.filterIsInstance<SummaryBlock.TableBlock>().single()
        assertEquals(3, table.headers.size)
        assertEquals(3, table.rows.size)
        assertEquals("09:10 ~ 10:00", table.rows[0][0].joinToString("") { it.text })
        assertEquals("Linux", table.rows[0][1].joinToString("") { it.text })

        val preview = MarkdownSummaryParser.stripMarkdownForPreview(raw)
        assertFalse(preview.contains("|---"))
        assertFalse(preview.contains("| Linux |"))
        assertTrue(preview.contains("▪ 09:10 ~ 10:00 Linux：介紹 Linux、套件管理、安裝 SM Player。"))
        assertTrue(preview.contains("eˣ"))
    }
}
