package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalGlassPalette

/**
 * Lightweight native Compose Markdown renderer for AI diagnostics output.
 * Handles headings (#, ##, ###), bullet/numbered lists, **bold**, and inline `code`.
 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val codeColor = palette.accentSecondary
    val accentColor = palette.accent

    val blocks = remember(markdown) { parseMarkdownLines(markdown) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        2 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        else -> MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        text = buildInlineStyledText(block.text, accentColor, codeColor),
                        style = style,
                        color = accentColor,
                        modifier = Modifier.padding(top = if (block.level <= 2) 4.dp else 2.dp)
                    )
                }
                is MarkdownBlock.Bullet -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = block.marker,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = accentColor
                        )
                        Text(
                            text = buildInlineStyledText(block.text, onSurface, codeColor),
                            style = MaterialTheme.typography.bodySmall,
                            color = onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = buildInlineStyledText(block.text, onSurface, codeColor),
                        style = MaterialTheme.typography.bodySmall,
                        color = onSurface
                    )
                }
            }
        }
    }
}

internal sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Bullet(val marker: String, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
}

internal fun parseMarkdownLines(raw: String): List<MarkdownBlock> {
    val result = mutableListOf<MarkdownBlock>()
    val bulletRegex = Regex("^(\\d+\\.|[-*•])\\s+(.*)$")
    raw.lines().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return@forEach
        when {
            trimmed.startsWith("### ") -> result.add(MarkdownBlock.Heading(3, trimmed.removePrefix("### ").trim()))
            trimmed.startsWith("## ") -> result.add(MarkdownBlock.Heading(2, trimmed.removePrefix("## ").trim()))
            trimmed.startsWith("# ") -> result.add(MarkdownBlock.Heading(1, trimmed.removePrefix("# ").trim()))
            else -> {
                val match = bulletRegex.matchEntire(trimmed)
                if (match != null) {
                    val marker = match.groupValues[1].let { if (it == "-" || it == "*") "•" else it }
                    result.add(MarkdownBlock.Bullet(marker, match.groupValues[2]))
                } else {
                    result.add(MarkdownBlock.Paragraph(trimmed))
                }
            }
        }
    }
    return result
}

private fun buildInlineStyledText(
    input: String,
    boldColor: androidx.compose.ui.graphics.Color,
    codeColor: androidx.compose.ui.graphics.Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < input.length) {
        when {
            input.startsWith("**", i) -> {
                val end = input.indexOf("**", i + 2)
                if (end > i + 2) {
                    val startIdx = length
                    append(input.substring(i + 2, end))
                    addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = boldColor), startIdx, length)
                    i = end + 2
                } else {
                    append(input[i])
                    i++
                }
            }
            input[i] == '`' -> {
                val end = input.indexOf('`', i + 1)
                if (end > i + 1) {
                    val startIdx = length
                    append(input.substring(i + 1, end))
                    addStyle(
                        SpanStyle(fontFamily = FontFamily.Monospace, color = codeColor),
                        startIdx,
                        length
                    )
                    i = end + 1
                } else {
                    append(input[i])
                    i++
                }
            }
            else -> {
                append(input[i])
                i++
            }
        }
    }
}
