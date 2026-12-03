package com.classrecorder.app.domain

enum class ScriptStyle {
    NONE,
    SUPERSCRIPT,
    SUBSCRIPT
}

data class InlineSpan(
    val text: String,
    val isBold: Boolean = false,
    val isCode: Boolean = false,
    val isMath: Boolean = false,
    val script: ScriptStyle = ScriptStyle.NONE
)

sealed class SummaryBlock {
    data class Heading(val level: Int, val rawTitle: String, val spans: List<InlineSpan>) : SummaryBlock()
    data class BulletItem(val indentLevel: Int, val marker: String, val spans: List<InlineSpan>) : SummaryBlock()
    data class Paragraph(val spans: List<InlineSpan>) : SummaryBlock()
    data class MathBlock(val spans: List<InlineSpan>) : SummaryBlock()
    data class TableBlock(
        val headers: List<List<InlineSpan>>,
        val rows: List<List<List<InlineSpan>>>
    ) : SummaryBlock()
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

    private val fullLineDisplayMathRegex = Regex("^\\s*(?:\\$\\$(.+)\\$\\$|\\\\\\[(.+)\\\\\\])\\s*$")
    private val tableSeparatorRegex = Regex("^\\s*\\|?[\\s:|-]+\\|\\s*$|^\\s*\\|?\\s*:?-{2,}:?\\s*(?:\\|\\s*:?-{2,}:?\\s*)+\\|?\\s*$")

    private val inlineTokenRegex = Regex(
        "`([^`]+?)`" +
            "|\\\\\\[(.+?)\\\\\\]" +
            "|\\$\\$([^$\\n]+?)\\$\\$" +
            "|\\\\\\((.+?)\\\\\\)" +
            "|(?<!\\\\)\\$([^$\\s][^$\\n]*?[^$\\s]|[^$\\s])(?<!\\\\)\\$" +
            "|\\*\\*([^*]+?)\\*\\*" +
            "|__([^_]+?)__" +
            "|\\*([^\\s*][^*]*?)\\*"
    )

    private val bareLatexTriggerRegex = Regex(
        "\\\\(?:dfrac|frac|tfrac|sqrt|approx|neq|ne|leq|le|geq|ge|times|cdot|div|pm|infty|to|rightarrow|Rightarrow|Leftrightarrow|ln|log|sin|cos|tan|lim|sum|int|alpha|beta|gamma|delta|theta|lambda|pi|sigma|omega|text|mathrm)\\b"
    )

    fun parseBlocks(raw: String): List<SummaryBlock> {
        val clean = TranscriptChunker.stripThinkingTags(raw)
        if (clean.isBlank()) return emptyList()

        val result = mutableListOf<SummaryBlock>()
        val lines = clean.lines()
        var idx = 0

        while (idx < lines.size) {
            val rawLine = lines[idx]
            val trimmedEnd = rawLine.trimEnd()
            val trimmed = trimmedEnd.trim()
            if (trimmed.isEmpty()) {
                idx++
                continue
            }

            // Markdown tables (supporting "| a | b |" + "|---|---|" even with blank lines between rows)
            if (startsTableBlock(lines, idx)) {
                val (tableBlock, nextIdx) = consumeTableBlock(lines, idx)
                if (tableBlock != null) {
                    result.add(tableBlock)
                    idx = nextIdx
                    continue
                }
            }

            // Multi-line display math blocks (`\[ ... \]` or `$$ ... $$`)
            if ((trimmed.startsWith("\\[") && !trimmed.contains("\\]")) ||
                (trimmed.startsWith("$$") && trimmed.indexOf("$$", startIndex = 2) < 0)
            ) {
                val closeToken = if (trimmed.startsWith("\\[")) "\\]" else "$$"
                val collected = StringBuilder(trimmed)
                var j = idx + 1
                while (j < lines.size) {
                    val nextLine = lines[j].trim()
                    if (nextLine.isNotEmpty()) {
                        collected.append(' ').append(nextLine)
                    }
                    if (nextLine.contains(closeToken)) {
                        j++
                        break
                    }
                    j++
                }
                val spans = LatexMathFormatter.formatLatexToSpans(collected.toString())
                if (spans.isNotEmpty()) {
                    result.add(SummaryBlock.MathBlock(spans))
                }
                idx = j
                continue
            }

            val singleDisplayMatch = fullLineDisplayMathRegex.matchEntire(trimmed)
            if (singleDisplayMatch != null) {
                val inner = singleDisplayMatch.groupValues[1].ifEmpty { singleDisplayMatch.groupValues[2] }
                val spans = LatexMathFormatter.formatLatexToSpans(inner)
                if (spans.isNotEmpty()) {
                    result.add(SummaryBlock.MathBlock(spans))
                }
                idx++
                continue
            }

            if (dividerRegex.matches(trimmed)) {
                result.add(SummaryBlock.Divider)
                idx++
                continue
            }

            val atxMatch = headingPrefixRegex.matchEntire(trimmed)
            if (atxMatch != null) {
                val level = atxMatch.groupValues[1].length.coerceIn(1, 3)
                val body = unwrapOuterBold(atxMatch.groupValues[2].trim())
                if (body.isNotEmpty()) {
                    val spans = parseInlineSpans(body)
                    result.add(
                        SummaryBlock.Heading(
                            level = level,
                            rawTitle = LatexMathFormatter.formatSpansToReadablePlainText(spans).trim(),
                            spans = spans
                        )
                    )
                }
                idx++
                continue
            }

            val unboldedFull = unwrapOuterBold(trimmed)
            val bracketMatch = bracketHeadingRegex.matchEntire(unboldedFull)
            if (bracketMatch != null) {
                val headingCore = unboldedFull.substringBefore('】') + "】"
                val trailing = bracketMatch.groupValues[2].trim()
                val headingSpans = parseInlineSpans(headingCore)
                result.add(
                    SummaryBlock.Heading(
                        level = 2,
                        rawTitle = LatexMathFormatter.formatSpansToReadablePlainText(headingSpans).trim(),
                        spans = headingSpans
                    )
                )
                if (trailing.isNotEmpty() && trailing !in setOf("：", ":")) {
                    val cleanTrailing = trailing.trimStart('：', ':', ' ')
                    if (cleanTrailing.isNotEmpty()) {
                        result.add(SummaryBlock.Paragraph(parseInlineSpans(cleanTrailing)))
                    }
                }
                idx++
                continue
            }

            val bulletMatch = bulletRegex.matchEntire(trimmedEnd)
            if (bulletMatch != null) {
                val leadingSpaces = bulletMatch.groupValues[1].length
                val indentLevel = (leadingSpaces / 2).coerceIn(0, 2)
                val numberPrefix = bulletMatch.groupValues[2]
                val body = bulletMatch.groupValues[3].trim()
                val marker = if (numberPrefix.isNotEmpty()) "$numberPrefix." else "▪"
                if (body.isNotEmpty()) {
                    result.add(SummaryBlock.BulletItem(indentLevel, marker, parseInlineSpans(body)))
                }
                idx++
                continue
            }

            if (boldOnlyLineRegex.matches(trimmed) && unboldedFull.length <= 32 && !unboldedFull.contains('。')) {
                val spans = parseInlineSpans(unboldedFull)
                result.add(
                    SummaryBlock.Heading(
                        level = 3,
                        rawTitle = LatexMathFormatter.formatSpansToReadablePlainText(spans).trim(),
                        spans = spans
                    )
                )
                idx++
                continue
            }

            result.add(SummaryBlock.Paragraph(parseInlineSpans(trimmed)))
            idx++
        }
        return result
    }

    private fun isPipeRow(line: String): Boolean {
        val t = line.trim()
        if (t.isEmpty()) return false
        return (t.startsWith("|") && t.count { it == '|' } >= 2) ||
            isTableSeparatorRow(t)
    }

    private fun isTableSeparatorRow(line: String): Boolean {
        val t = line.trim()
        if (!t.contains('-')) return false
        if (!t.contains('|')) return false
        return tableSeparatorRegex.matches(t)
    }

    private fun startsTableBlock(lines: List<String>, idx: Int): Boolean {
        val cur = lines[idx].trim()
        if (isTableSeparatorRow(cur)) return true
        val nextNonBlank = findNextNonBlankIndex(lines, idx + 1) ?: return false
        val nextLine = lines[nextNonBlank]
        if (cur.contains('|') && isTableSeparatorRow(nextLine)) return true
        return isPipeRow(cur) && isPipeRow(nextLine)
    }

    private fun findNextNonBlankIndex(lines: List<String>, start: Int): Int? {
        var k = start
        while (k < lines.size) {
            if (lines[k].trim().isNotEmpty()) return k
            k++
        }
        return null
    }

    private fun consumeTableBlock(lines: List<String>, startIdx: Int): Pair<SummaryBlock.TableBlock?, Int> {
        val rawRows = mutableListOf<String>()
        var idx = startIdx
        var lastConsumedIdx = startIdx

        while (idx < lines.size) {
            val t = lines[idx].trim()
            if (t.isEmpty()) {
                val next = findNextNonBlankIndex(lines, idx + 1)
                if (next != null && isPipeRow(lines[next])) {
                    idx = next
                    continue
                } else {
                    break
                }
            }
            if (!isPipeRow(t) && !isTableSeparatorRow(t)) {
                break
            }
            rawRows.add(t)
            idx++
            lastConsumedIdx = idx
        }

        if (rawRows.size < 2) return null to startIdx

        val separatorIdx = rawRows.indexOfFirst { isTableSeparatorRow(it) }
        val headerCellsRaw: List<String>
        val bodyRowsRaw: List<List<String>>

        if (separatorIdx == 1) {
            headerCellsRaw = splitTableCells(rawRows[0])
            bodyRowsRaw = rawRows.drop(2)
                .filterNot { isTableSeparatorRow(it) }
                .map { splitTableCells(it) }
        } else if (separatorIdx == 0) {
            headerCellsRaw = emptyList()
            bodyRowsRaw = rawRows.drop(1)
                .filterNot { isTableSeparatorRow(it) }
                .map { splitTableCells(it) }
        } else {
            val nonSep = rawRows.filterNot { isTableSeparatorRow(it) }.map { splitTableCells(it) }
            if (nonSep.size < 2) return null to startIdx
            headerCellsRaw = nonSep.first()
            bodyRowsRaw = nonSep.drop(1)
        }

        val colCount = maxOf(
            headerCellsRaw.size,
            bodyRowsRaw.maxOfOrNull { it.size } ?: 0
        )
        if (colCount < 2) return null to startIdx

        val parsedHeaders = if (headerCellsRaw.isNotEmpty()) {
            List(colCount) { col -> parseInlineSpans(headerCellsRaw.getOrElse(col) { "" }) }
        } else {
            emptyList()
        }
        val parsedRows = bodyRowsRaw
            .filter { row -> row.any { it.isNotBlank() } }
            .map { row ->
                List(colCount) { col -> parseInlineSpans(row.getOrElse(col) { "" }) }
            }

        if (parsedHeaders.isEmpty() && parsedRows.isEmpty()) {
            return null to startIdx
        }

        return SummaryBlock.TableBlock(headers = parsedHeaders, rows = parsedRows) to lastConsumedIdx
    }

    private fun splitTableCells(row: String): List<String> {
        var trimmed = row.trim()
        if (trimmed.startsWith("|")) trimmed = trimmed.substring(1)
        if (trimmed.endsWith("|")) trimmed = trimmed.substring(0, trimmed.length - 1)
        return trimmed.split('|').map { it.trim() }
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
     * Parses inline `` `code` ``, LaTeX math (`\(...\)`, `\[...\]`, `$...$`, `$$...$$`),
     * `**bold**`, `__bold__`, and `*italic*` spans cleanly.
     */
    fun parseInlineSpans(input: String, forceBold: Boolean = false): List<InlineSpan> {
        if (input.isEmpty()) return emptyList()
        val spans = mutableListOf<InlineSpan>()
        var cursor = 0

        for (match in inlineTokenRegex.findAll(input)) {
            if (match.range.first > cursor) {
                emitPlainSegmentWithOptionalBareMath(
                    input.substring(cursor, match.range.first),
                    forceBold = forceBold,
                    out = spans
                )
            }
            val codeText = match.groups[1]?.value?.trim()
            val bracketMath = match.groups[2]?.value
            val dollarBlockMath = match.groups[3]?.value
            val parenMath = match.groups[4]?.value
            val dollarMath = match.groups[5]?.value
            val boldDouble = match.groups[6]?.value?.trim()
            val boldUnderscore = match.groups[7]?.value?.trim()
            val italicSingle = match.groups[8]?.value?.trim()

            when {
                !codeText.isNullOrEmpty() -> {
                    spans.add(InlineSpan(text = codeText, isBold = forceBold, isCode = true))
                }
                bracketMath != null -> {
                    spans.addAll(LatexMathFormatter.formatLatexToSpans(bracketMath, isBold = forceBold))
                }
                dollarBlockMath != null -> {
                    spans.addAll(LatexMathFormatter.formatLatexToSpans(dollarBlockMath, isBold = forceBold))
                }
                parenMath != null -> {
                    spans.addAll(LatexMathFormatter.formatLatexToSpans(parenMath, isBold = forceBold))
                }
                dollarMath != null -> {
                    spans.addAll(LatexMathFormatter.formatLatexToSpans(dollarMath, isBold = forceBold))
                }
                !boldDouble.isNullOrEmpty() -> {
                    if (containsMathMarkup(boldDouble)) {
                        spans.addAll(parseInlineSpans(boldDouble, forceBold = true))
                    } else {
                        spans.add(InlineSpan(text = boldDouble, isBold = true))
                    }
                }
                !boldUnderscore.isNullOrEmpty() -> {
                    if (containsMathMarkup(boldUnderscore)) {
                        spans.addAll(parseInlineSpans(boldUnderscore, forceBold = true))
                    } else {
                        spans.add(InlineSpan(text = boldUnderscore, isBold = true))
                    }
                }
                !italicSingle.isNullOrEmpty() -> {
                    spans.add(InlineSpan(text = italicSingle, isBold = forceBold))
                }
            }
            cursor = match.range.last + 1
        }

        if (cursor < input.length) {
            emitPlainSegmentWithOptionalBareMath(
                input.substring(cursor),
                forceBold = forceBold,
                out = spans
            )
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
                is SummaryBlock.BulletItem ->
                    "${block.marker} ${LatexMathFormatter.formatSpansToReadablePlainText(block.spans)}"
                is SummaryBlock.Paragraph ->
                    LatexMathFormatter.formatSpansToReadablePlainText(block.spans)
                is SummaryBlock.MathBlock ->
                    LatexMathFormatter.formatSpansToReadablePlainText(block.spans)
                is SummaryBlock.TableBlock -> formatTableAsReadableText(block)
            }
        }.joinToString("\n").trim()
    }

    internal fun formatTableAsReadableText(table: SummaryBlock.TableBlock): String {
        return table.rows.joinToString("\n") { row ->
            val cellTexts = row.map { LatexMathFormatter.formatSpansToReadablePlainText(it).trim() }
                .filter { it.isNotEmpty() }
            when {
                cellTexts.isEmpty() -> ""
                cellTexts.size == 1 -> "▪ ${cellTexts[0]}"
                cellTexts.size == 2 -> "▪ ${cellTexts[0]}：${cellTexts[1]}"
                else -> "▪ ${cellTexts[0]} ${cellTexts[1]}：${cellTexts.drop(2).joinToString(" · ")}"
            }
        }.trim()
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

    private fun containsMathMarkup(text: String): Boolean {
        return text.contains("\\(") || text.contains("\\[") || text.contains("$") ||
            bareLatexTriggerRegex.containsMatchIn(text)
    }

    private fun emitPlainSegmentWithOptionalBareMath(
        rawSegment: String,
        forceBold: Boolean,
        out: MutableList<InlineSpan>
    ) {
        val clean = stripOrphanMarkers(rawSegment)
        if (clean.isEmpty()) return
        if (bareLatexTriggerRegex.containsMatchIn(clean)) {
            out.addAll(LatexMathFormatter.formatLatexToSpans(clean, isBold = forceBold))
        } else {
            out.add(InlineSpan(text = clean, isBold = forceBold))
        }
    }

    private fun unwrapOuterBold(line: String): String {
        var current = line.trim()
        while (current.startsWith("**") && current.endsWith("**") && current.length > 4) {
            current = current.substring(2, current.length - 2).trim()
        }
        return current
    }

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
            if (span.text.isEmpty()) continue
            val prev = merged.lastOrNull()
            if (prev != null &&
                prev.isBold == span.isBold &&
                prev.isCode == span.isCode &&
                prev.isMath == span.isMath &&
                prev.script == span.script
            ) {
                merged[merged.lastIndex] = prev.copy(text = prev.text + span.text)
            } else {
                merged.add(span)
            }
        }
        return merged
    }
}
