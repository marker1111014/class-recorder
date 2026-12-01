package com.classrecorder.app.domain

data class InlineSpan(
    val text: String,
    val isBold: Boolean = false,
    val isCode: Boolean = false
)

sealed class SummaryBlock {
    data class Heading(val level: Int, val rawTitle: String, val spans: List<InlineSpan>) : SummaryBlock()
    data class BulletItem(val indentLevel: Int, val marker: String, val spans: List<InlineSpan>) : SummaryBlock()
    data class Paragraph(val spans: List<InlineSpan>) : SummaryBlock()
    data object Divider : SummaryBlock()
}

data class SummarySection(
    val title: String?,
    val isHighlightedSection: Boolean,
    val blocks: List<SummaryBlock>
)

data class TranscriptSegment(
    val timestamp: String?,
    val text: String
)

object MarkdownSummaryParser {

    private val headingPrefixRegex = Regex("^(#{1,6})\\s+(.+)$")
    private val dividerRegex = Regex("^\\s*([-*_])\\1{2,}\\s*$")
    private val boldOnlyLineRegex = Regex("^\\s*\\*{2,3}(.+?)\\*{2,3}\\s*$")
    private val bracketHeadingRegex = Regex("^(?:\\d+\\s*[.、]\\s*)?【([^】]+)】(.*)$")
    private val bulletRegex = Regex("^(\\s*)(?:[-*•]|(\\d+)[.、)])\\s+(.+)$")
    private val transcriptLineRegex = Regex("^\\[(\\d{2}:\\d{2}(?::\\d{2})?)\\]\\s*(.*)$")

    fun parseBlocks(raw: String): List<SummaryBlock> {
        val clean = TranscriptChunker.stripThinkingTags(raw)
        if (clean.isBlank()) return emptyList()

        val result = mutableListOf<SummaryBlock>()
        for (rawLine in clean.lines()) {
            val trimmedEnd = rawLine.trimEnd()
            val trimmed = trimmedEnd.trim()
            if (trimmed.isEmpty()) continue

            if (dividerRegex.matches(trimmed)) {
                result.add(SummaryBlock.Divider)
                continue
            }

            // Markdown ATX headings (# / ## / ###)
            val atxMatch = headingPrefixRegex.matchEntire(trimmed)
            if (atxMatch != null) {
                val level = atxMatch.groupValues[1].length.coerceIn(1, 3)
                val body = unwrapOuterBold(atxMatch.groupValues[2].trim())
                if (body.isNotEmpty()) {
                    result.add(SummaryBlock.Heading(level, stripInlineMarkers(body), parseInlineSpans(body)))
                }
                continue
            }

            // Lines like "**1. 【核心內容】 **" or "1. 【核心內容】" or "**【作業／提醒】**"
            val unboldedFull = unwrapOuterBold(trimmed)
            val bracketMatch = bracketHeadingRegex.matchEntire(unboldedFull)
            if (bracketMatch != null) {
                val headingCore = unboldedFull.substringBefore('】') + "】"
                val trailing = bracketMatch.groupValues[2].trim()
                result.add(
                    SummaryBlock.Heading(
                        level = 2,
                        rawTitle = stripInlineMarkers(headingCore),
                        spans = parseInlineSpans(headingCore)
                    )
                )
                if (trailing.isNotEmpty() && trailing !in setOf("：", ":")) {
                    val cleanTrailing = trailing.trimStart('：', ':', ' ')
                    if (cleanTrailing.isNotEmpty()) {
                        result.add(SummaryBlock.Paragraph(parseInlineSpans(cleanTrailing)))
                    }
                }
                continue
            }

            // Bullet / ordered items (- item, * item, 1. item)
            val bulletMatch = bulletRegex.matchEntire(trimmedEnd)
            if (bulletMatch != null) {
                val leadingSpaces = bulletMatch.groupValues[1].length
                val indentLevel = (leadingSpaces / 2).coerceIn(0, 2)
                val numberPrefix = bulletMatch.groupValues[2]
                val body = bulletMatch.groupValues[3].trim()
                // If line was wrapped purely in bold like "1. **大標題**", check if it's short standalone header
                val marker = if (numberPrefix.isNotEmpty()) "$numberPrefix." else "▪"
                if (body.isNotEmpty()) {
                    result.add(SummaryBlock.BulletItem(indentLevel, marker, parseInlineSpans(body)))
                }
                continue
            }

            // Standalone full-line bold header (<= 30 chars, no sentence-ending period inside)
            if (boldOnlyLineRegex.matches(trimmed) && unboldedFull.length <= 32 && !unboldedFull.contains('。')) {
                result.add(
                    SummaryBlock.Heading(
                        level = 3,
                        rawTitle = stripInlineMarkers(unboldedFull),
                        spans = parseInlineSpans(unboldedFull)
                    )
                )
                continue
            }

            result.add(SummaryBlock.Paragraph(parseInlineSpans(trimmed)))
        }
        return result
    }

    fun groupIntoSections(raw: String): List<SummarySection> {
        val blocks = parseBlocks(raw)
        if (blocks.isEmpty()) return emptyList()

        val sections = mutableListOf<SummarySection>()
        var currentTitle: String? = null
        var currentBlocks = mutableListOf<SummaryBlock>()

        fun flush() {
            if (currentTitle != null || currentBlocks.isNotEmpty()) {
                val highlighted = isActionOrHomeworkTitle(currentTitle)
                sections.add(
                    SummarySection(
                        title = currentTitle,
                        isHighlightedSection = highlighted,
                        blocks = currentBlocks.toList()
                    )
                )
                currentBlocks = mutableListOf()
            }
        }

        for (block in blocks) {
            if (block is SummaryBlock.Heading && block.level <= 2) {
                flush()
                currentTitle = block.rawTitle
            } else {
                currentBlocks.add(block)
            }
        }
        flush()
        return sections
    }

    internal fun isActionOrHomeworkTitle(title: String?): Boolean {
        if (title.isNullOrBlank()) return false
        return listOf("作業", "考試", "小考", "提醒", "待辦", "期限").any { title.contains(it) }
    }

    /**
     * Parses inline `**bold**`, `__bold__`, `*italic*` (rendered cleanly without stars), and `` `code` ``
     * spans while stripping any dangling or unclosed markdown markers so raw `*` characters never appear.
     */
    fun parseInlineSpans(input: String): List<InlineSpan> {
        if (input.isEmpty()) return emptyList()
        val spans = mutableListOf<InlineSpan>()
        val tokenRegex = Regex("\\*\\*([^*]+?)\\*\\*|__([^_]+?)__|`([^`]+?)`|\\*([^\\s*][^*]*?)\\*")
        var cursor = 0

        for (match in tokenRegex.findAll(input)) {
            if (match.range.first > cursor) {
                val plain = stripOrphanMarkers(input.substring(cursor, match.range.first))
                if (plain.isNotEmpty()) spans.add(InlineSpan(text = plain))
            }
            val boldDouble = match.groups[1]?.value?.trim()
            val boldUnderscore = match.groups[2]?.value?.trim()
            val codeText = match.groups[3]?.value?.trim()
            val italicSingle = match.groups[4]?.value?.trim()

            when {
                !boldDouble.isNullOrEmpty() -> spans.add(InlineSpan(text = boldDouble, isBold = true))
                !boldUnderscore.isNullOrEmpty() -> spans.add(InlineSpan(text = boldUnderscore, isBold = true))
                !codeText.isNullOrEmpty() -> spans.add(InlineSpan(text = codeText, isCode = true))
                !italicSingle.isNullOrEmpty() -> spans.add(InlineSpan(text = italicSingle, isBold = false))
            }
            cursor = match.range.last + 1
        }

        if (cursor < input.length) {
            val tail = stripOrphanMarkers(input.substring(cursor))
            if (tail.isNotEmpty()) spans.add(InlineSpan(text = tail))
        }

        return mergeAdjacentPlainSpans(spans)
    }

    fun stripMarkdownForPreview(raw: String): String {
        val blocks = parseBlocks(raw)
        if (blocks.isEmpty()) return raw.trim()
        return blocks.mapNotNull { block ->
            when (block) {
                is SummaryBlock.Divider -> null
                is SummaryBlock.Heading -> block.rawTitle
                is SummaryBlock.BulletItem -> "${block.marker} ${block.spans.joinToString("") { it.text }}"
                is SummaryBlock.Paragraph -> block.spans.joinToString("") { it.text }
            }
        }.joinToString("\n").trim()
    }

    fun parseTranscriptSegments(raw: String): List<TranscriptSegment> {
        if (raw.isBlank()) return emptyList()
        val segments = mutableListOf<TranscriptSegment>()
        for (line in raw.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val match = transcriptLineRegex.matchEntire(trimmed)
            if (match != null) {
                val ts = match.groupValues[1]
                val body = match.groupValues[2].trim()
                if (body.isNotEmpty()) {
                    segments.add(TranscriptSegment(timestamp = ts, text = body))
                }
            } else {
                segments.add(TranscriptSegment(timestamp = null, text = trimmed))
            }
        }
        return segments
    }

    private fun unwrapOuterBold(line: String): String {
        var current = line.trim()
        // Repeatedly strip matching ** ... ** wrappers (tolerating spaces right before closing **)
        while (current.startsWith("**") && current.endsWith("**") && current.length > 4) {
            current = current.substring(2, current.length - 2).trim()
        }
        return current
    }

    private fun stripInlineMarkers(text: String): String =
        parseInlineSpans(text).joinToString("") { it.text }.trim()

    private fun stripOrphanMarkers(text: String): String {
        return text
            .replace("**", "")
            .replace("`", "")
            .replace(Regex("(?<=\\s|^)\\*(?=\\S)"), "")
            .replace(Regex("(?<=\\S)\\*(?=\\s|$)"), "")
    }

    private fun mergeAdjacentPlainSpans(spans: List<InlineSpan>): List<InlineSpan> {
        if (spans.size <= 1) return spans
        val merged = mutableListOf<InlineSpan>()
        for (span in spans) {
            val prev = merged.lastOrNull()
            if (prev != null && !prev.isBold && !prev.isCode && !span.isBold && !span.isCode) {
                merged[merged.lastIndex] = prev.copy(text = prev.text + span.text)
            } else {
                merged.add(span)
            }
        }
        return merged
    }
}
