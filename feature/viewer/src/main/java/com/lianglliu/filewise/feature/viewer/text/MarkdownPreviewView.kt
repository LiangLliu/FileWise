package com.lianglliu.filewise.feature.viewer.text

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianglliu.filewise.core.designsystem.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface MarkdownNode {
    data class Heading(val level: Int, val text: String) : MarkdownNode
    data class Paragraph(val text: String) : MarkdownNode
    data class CodeBlock(val language: String, val code: String) : MarkdownNode
    data class Blockquote(val text: String) : MarkdownNode
    data class ListItem(val bullet: String, val text: String, val indentLevel: Int = 0) : MarkdownNode
    data object Divider : MarkdownNode
}

private val ORDERED_LIST_REGEX = Regex("""^\d+\.\s+.*""")
private val HEADING_REGEX = Regex("""^(#{1,6})\s+(.*)$""")
private val FENCE_REGEX = Regex("""^(`{3,}|~{3,})(.*)$""")

@Composable
fun MarkdownPreviewView(
    markdownContent: String,
    modifier: Modifier = Modifier
) {
    val parsedNodes by produceState<List<MarkdownNode>?>(initialValue = null, markdownContent) {
        value = withContext(Dispatchers.Default) { parseMarkdown(markdownContent) }
    }

    val nodes = parsedNodes
    if (nodes == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (nodes.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.viewer_empty_file), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val linkColor = MaterialTheme.colorScheme.primary

    SelectionContainer {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(
                items = nodes,
                key = { index, _ -> index },
                contentType = { _, node -> node::class.simpleName }
            ) { _, node ->
                when (node) {
                    is MarkdownNode.Heading -> {
                        val (style, topSpace) = when (node.level) {
                            1 -> MaterialTheme.typography.headlineMedium to 14.dp
                            2 -> MaterialTheme.typography.titleLarge to 10.dp
                            3 -> MaterialTheme.typography.titleMedium to 8.dp
                            4 -> MaterialTheme.typography.titleSmall to 6.dp
                            else -> MaterialTheme.typography.labelLarge to 4.dp
                        }
                        val formatted = remember(node.text, codeBg, linkColor) {
                            renderInlineMarkdown(node.text, codeBg, linkColor)
                        }
                        Column {
                            Spacer(Modifier.height(topSpace))
                            Text(
                                text = formatted,
                                style = style,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    is MarkdownNode.Paragraph -> {
                        val formatted = remember(node.text, codeBg, linkColor) {
                            renderInlineMarkdown(node.text, codeBg, linkColor)
                        }
                        Text(
                            text = formatted,
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = 22.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    is MarkdownNode.CodeBlock -> {
                        val hScroll = rememberScrollState()
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                if (node.language.isNotEmpty()) {
                                    Text(
                                        text = node.language,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                }
                                Text(
                                    text = node.code,
                                    softWrap = false,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(hScroll)
                                )
                            }
                        }
                    }

                    is MarkdownNode.Blockquote -> {
                        val formatted = remember(node.text, codeBg, linkColor) {
                            renderInlineMarkdown(node.text, codeBg, linkColor)
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .padding(vertical = 4.dp)
                        ) {
                            Box(
                                Modifier
                                    .width(4.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = formatted,
                                style = MaterialTheme.typography.bodyMedium,
                                fontStyle = FontStyle.Italic,
                                lineHeight = 22.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    is MarkdownNode.ListItem -> {
                        val formatted = remember(node.text, codeBg, linkColor) {
                            renderInlineMarkdown(node.text, codeBg, linkColor)
                        }
                        val indentDp = (8 + node.indentLevel.coerceAtMost(6) * 16).dp
                        Row(Modifier.padding(start = indentDp, top = 2.dp)) {
                            Text(
                                text = node.bullet,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = formatted,
                                style = MaterialTheme.typography.bodyMedium,
                                lineHeight = 22.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    MarkdownNode.Divider -> {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

/** 渲染行内 Markdown：粗体 `**..**`、斜体 `*..*`、删除线 `~~..~~`、行内代码 `` `..` `` 与链接 `[text](url)`。 */
internal fun renderInlineMarkdown(
    text: String,
    inlineCodeBg: Color,
    linkColor: Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val n = text.length
    while (i < n) {
        when {
            // 行内代码 `code`
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end != -1 && end > i + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = inlineCodeBg
                        )
                    ) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(text[i++])
                }
            }
            // 粗体 **bold**
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end != -1 && end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(text[i++])
                }
            }
            // 删除线 ~~strike~~
            text.startsWith("~~", i) -> {
                val end = text.indexOf("~~", i + 2)
                if (end != -1 && end > i + 2) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(text[i++])
                }
            }
            // 斜体 *italic*
            text[i] == '*' -> {
                val end = text.indexOf('*', i + 1)
                if (end != -1 && end > i + 1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(text[i++])
                }
            }
            // 链接 [label](url)
            text[i] == '[' -> {
                val closeBracket = text.indexOf(']', i + 1)
                val openParen = if (closeBracket != -1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') closeBracket + 1 else -1
                val closeParen = if (openParen != -1) text.indexOf(')', openParen + 1) else -1
                if (closeBracket != -1 && openParen != -1 && closeParen != -1) {
                    val label = text.substring(i + 1, closeBracket)
                    withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                        append(label)
                    }
                    i = closeParen + 1
                } else {
                    append(text[i++])
                }
            }
            else -> append(text[i++])
        }
    }
}

internal fun parseMarkdown(raw: String): List<MarkdownNode> {
    val lines = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n").lines()
    val nodes = mutableListOf<MarkdownNode>()
    var inCodeBlock = false
    var fenceChar = '`'
    var fenceLen = 3
    var codeBlockLang = ""
    val codeBuffer = StringBuilder()
    val paragraphBuffer = StringBuilder()
    val quoteBuffer = StringBuilder()

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            nodes.add(MarkdownNode.Paragraph(paragraphBuffer.toString().trim()))
            paragraphBuffer.setLength(0)
        }
    }

    fun flushQuote() {
        if (quoteBuffer.isNotEmpty()) {
            nodes.add(MarkdownNode.Blockquote(quoteBuffer.toString().trim()))
            quoteBuffer.setLength(0)
        }
    }

    for (line in lines) {
        val trimmed = line.trim()

        if (inCodeBlock) {
            val isClosingFence = trimmed.length >= fenceLen &&
                trimmed.all { it == fenceChar }
            if (isClosingFence) {
                nodes.add(MarkdownNode.CodeBlock(codeBlockLang, codeBuffer.toString().trimEnd()))
                codeBuffer.setLength(0)
                inCodeBlock = false
            } else {
                codeBuffer.append(line).append("\n")
            }
            continue
        }

        val fenceMatch = FENCE_REGEX.matchEntire(trimmed)
        if (fenceMatch != null) {
            flushParagraph()
            flushQuote()
            val marker = fenceMatch.groupValues[1]
            fenceChar = marker[0]
            fenceLen = marker.length
            codeBlockLang = fenceMatch.groupValues[2].trim()
            inCodeBlock = true
            continue
        }

        if (trimmed.isEmpty()) {
            flushParagraph()
            flushQuote()
            continue
        }

        if (trimmed.startsWith(">")) {
            flushParagraph()
            val quoteText = trimmed.removePrefix(">").trimStart()
            if (quoteBuffer.isNotEmpty()) quoteBuffer.append("\n")
            quoteBuffer.append(quoteText)
            continue
        } else {
            flushQuote()
        }

        val headingMatch = HEADING_REGEX.matchEntire(trimmed)
        val leadingSpaces = line.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 4 else 1 }
        val indentLevel = leadingSpaces / 2

        when {
            trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                flushParagraph()
                nodes.add(MarkdownNode.Divider)
            }
            headingMatch != null -> {
                flushParagraph()
                nodes.add(
                    MarkdownNode.Heading(
                        level = headingMatch.groupValues[1].length,
                        text = headingMatch.groupValues[2].trim()
                    )
                )
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ") -> {
                flushParagraph()
                nodes.add(MarkdownNode.ListItem("•", trimmed.substring(2).trim(), indentLevel))
            }
            ORDERED_LIST_REGEX.matches(trimmed) -> {
                flushParagraph()
                val num = trimmed.substringBefore('.')
                val content = trimmed.substringAfter('.').trim()
                nodes.add(MarkdownNode.ListItem("$num.", content, indentLevel))
            }
            else -> {
                if (paragraphBuffer.isNotEmpty()) paragraphBuffer.append(" ")
                paragraphBuffer.append(trimmed)
            }
        }
    }

    flushParagraph()
    flushQuote()
    if (inCodeBlock && codeBuffer.isNotEmpty()) {
        nodes.add(MarkdownNode.CodeBlock(codeBlockLang, codeBuffer.toString().trimEnd()))
    }

    return nodes
}
