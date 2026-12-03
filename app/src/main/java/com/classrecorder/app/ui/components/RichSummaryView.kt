package com.classrecorder.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.classrecorder.app.domain.InlineSpan
import com.classrecorder.app.domain.LatexMathFormatter
import com.classrecorder.app.domain.MarkdownSummaryParser
import com.classrecorder.app.domain.ScriptStyle
import com.classrecorder.app.domain.SummaryBlock
import com.classrecorder.app.domain.SummarySection
import com.classrecorder.app.domain.TranscriptSegment

@Composable
fun RichSummaryContent(
    rawText: String,
    modifier: Modifier = Modifier,
    bodyFontSize: TextUnit = 15.sp,
    bodyLineHeight: TextUnit = 25.sp
) {
    val sections = remember(rawText) { MarkdownSummaryParser.groupIntoSections(rawText) }
    if (sections.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        sections.forEach { section ->
            SectionBlock(
                section = section,
                bodyFontSize = bodyFontSize,
                bodyLineHeight = bodyLineHeight
            )
        }
    }
}

@Composable
private fun SectionBlock(
    section: SummarySection,
    bodyFontSize: TextUnit,
    bodyLineHeight: TextUnit
) {
    if (section.isHighlightedSection) {
        Surface(
            shape = RectangleShape,
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.25f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                section.title?.let { title ->
                    SectionHeaderRow(
                        title = title,
                        accentColor = MaterialTheme.colorScheme.tertiary
                    )
                }
                SectionBodyBlocks(
                    blocks = section.blocks,
                    markerColor = MaterialTheme.colorScheme.tertiary,
                    bodyFontSize = bodyFontSize,
                    bodyLineHeight = bodyLineHeight
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            section.title?.let { title ->
                SectionHeaderRow(
                    title = title,
                    accentColor = MaterialTheme.colorScheme.primary
                )
            }
            SectionBodyBlocks(
                blocks = section.blocks,
                markerColor = MaterialTheme.colorScheme.primary,
                bodyFontSize = bodyFontSize,
                bodyLineHeight = bodyLineHeight
            )
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    accentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(accentColor)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SectionBodyBlocks(
    blocks: List<SummaryBlock>,
    markerColor: Color,
    bodyFontSize: TextUnit,
    bodyLineHeight: TextUnit
) {
    val boldColor = MaterialTheme.colorScheme.onSurface
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val codeFg = MaterialTheme.colorScheme.primary
    val mathFg = MaterialTheme.colorScheme.primary

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        blocks.forEach { block ->
            when (block) {
                is SummaryBlock.Divider -> {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
                is SummaryBlock.Heading -> {
                    Text(
                        text = buildSpanAnnotatedString(
                            spans = block.spans,
                            baseFontSize = bodyFontSize,
                            boldColor = boldColor,
                            codeBg = codeBg,
                            codeFg = codeFg,
                            mathFg = mathFg
                        ),
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                is SummaryBlock.BulletItem -> {
                    val indentDp = (block.indentLevel * 14).dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = indentDp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = block.marker,
                            fontSize = bodyFontSize,
                            lineHeight = bodyLineHeight,
                            color = markerColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(20.dp)
                        )
                        Text(
                            text = buildSpanAnnotatedString(
                                spans = block.spans,
                                baseFontSize = bodyFontSize,
                                boldColor = boldColor,
                                codeBg = codeBg,
                                codeFg = codeFg,
                                mathFg = mathFg
                            ),
                            fontSize = bodyFontSize,
                            lineHeight = bodyLineHeight,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is SummaryBlock.Paragraph -> {
                    Text(
                        text = buildSpanAnnotatedString(
                            spans = block.spans,
                            baseFontSize = bodyFontSize,
                            boldColor = boldColor,
                            codeBg = codeBg,
                            codeFg = codeFg,
                            mathFg = mathFg
                        ),
                        fontSize = bodyFontSize,
                        lineHeight = bodyLineHeight,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                is SummaryBlock.MathBlock -> {
                    Surface(
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                    ) {
                        Text(
                            text = buildSpanAnnotatedString(
                                spans = block.spans,
                                baseFontSize = (bodyFontSize.value + 1f).sp,
                                boldColor = boldColor,
                                codeBg = codeBg,
                                codeFg = codeFg,
                                mathFg = mathFg
                            ),
                            fontSize = (bodyFontSize.value + 1f).sp,
                            lineHeight = (bodyLineHeight.value + 2f).sp,
                            color = mathFg,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun buildSpanAnnotatedString(
    spans: List<InlineSpan>,
    baseFontSize: TextUnit,
    boldColor: Color,
    codeBg: Color,
    codeFg: Color,
    mathFg: Color
): AnnotatedString = buildAnnotatedString {
    val scriptFontSize = (baseFontSize.value * 0.72f).sp
    spans.forEach { span ->
        when {
            span.isCode -> {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBg,
                        color = codeFg,
                        fontWeight = FontWeight.Medium
                    )
                ) {
                    append(" ${span.text} ")
                }
            }
            span.script != ScriptStyle.NONE -> {
                val shift = if (span.script == ScriptStyle.SUPERSCRIPT) {
                    BaselineShift.Superscript
                } else {
                    BaselineShift.Subscript
                }
                withStyle(
                    SpanStyle(
                        baselineShift = shift,
                        fontSize = scriptFontSize,
                        fontWeight = FontWeight.Medium,
                        color = if (span.isMath) mathFg else boldColor
                    )
                ) {
                    append(span.text)
                }
            }
            span.isMath -> {
                withStyle(
                    SpanStyle(
                        color = mathFg,
                        fontWeight = if (span.isBold) FontWeight.Bold else FontWeight.Medium
                    )
                ) {
                    append(span.text)
                }
            }
            span.isBold -> {
                withStyle(
                    SpanStyle(
                        fontWeight = FontWeight.Bold,
                        color = boldColor
                    )
                ) {
                    append(span.text)
                }
            }
            else -> append(span.text)
        }
    }
}

@Composable
fun rememberCompactSummaryPreview(
    rawText: String,
    accentColor: Color = MaterialTheme.colorScheme.primary
): AnnotatedString {
    return remember(rawText, accentColor) {
        val blocks = MarkdownSummaryParser.parseBlocks(rawText)
        if (blocks.isEmpty()) {
            AnnotatedString(rawText.trim())
        } else {
            buildAnnotatedString {
                val linesToRender = blocks.filter { it !is SummaryBlock.Divider }.take(6)
                linesToRender.forEachIndexed { idx, block ->
                    if (idx > 0) append('\n')
                    when (block) {
                        is SummaryBlock.Heading -> {
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = accentColor)) {
                                append(block.rawTitle)
                            }
                        }
                        is SummaryBlock.BulletItem -> {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = accentColor)) {
                                append("${block.marker} ")
                            }
                            appendCompactSpans(block.spans, accentColor)
                        }
                        is SummaryBlock.Paragraph -> {
                            appendCompactSpans(block.spans, accentColor)
                        }
                        is SummaryBlock.MathBlock -> {
                            withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.Medium)) {
                                append(LatexMathFormatter.formatSpansToReadablePlainText(block.spans))
                            }
                        }
                        SummaryBlock.Divider -> Unit
                    }
                }
            }
        }
    }
}

private fun AnnotatedString.Builder.appendCompactSpans(
    spans: List<InlineSpan>,
    accentColor: Color
) {
    spans.forEach { span ->
        val display = when (span.script) {
            ScriptStyle.NONE -> span.text
            ScriptStyle.SUPERSCRIPT -> LatexMathFormatter.toUnicodeScriptOrFallback(span.text, isSuper = true)
            ScriptStyle.SUBSCRIPT -> LatexMathFormatter.toUnicodeScriptOrFallback(span.text, isSuper = false)
        }
        when {
            span.isBold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(display) }
            span.isMath -> withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.Medium)) { append(display) }
            else -> append(display)
        }
    }
}

@Composable
fun TranscriptSegmentRow(
    segment: TranscriptSegment,
    searchQuery: String,
    modifier: Modifier = Modifier
) {
    val highlightBg = MaterialTheme.colorScheme.tertiaryContainer
    val highlightFg = MaterialTheme.colorScheme.onTertiaryContainer
    val annotated = remember(segment.text, searchQuery, highlightBg, highlightFg) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            AnnotatedString(segment.text)
        } else {
            buildAnnotatedString {
                val lowerText = segment.text.lowercase()
                val lowerQ = q.lowercase()
                var start = 0
                while (true) {
                    val found = lowerText.indexOf(lowerQ, start)
                    if (found < 0) {
                        append(segment.text.substring(start))
                        break
                    }
                    if (found > start) {
                        append(segment.text.substring(start, found))
                    }
                    withStyle(
                        SpanStyle(
                            background = highlightBg,
                            color = highlightFg,
                            fontWeight = FontWeight.Bold
                        )
                    ) {
                        append(segment.text.substring(found, found + q.length))
                    }
                    start = found + q.length
                }
            }
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        if (segment.timestamp != null) {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Text(
                    text = segment.timestamp,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(
            text = annotated,
            fontSize = 15.sp,
            lineHeight = 24.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
