package com.lianglliu.filewise.feature.viewer.text

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import com.lianglliu.filewise.core.designsystem.theme.editorCodeTextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface MarkdownNode {
    data class Heading(val level: Int, val text: String) : MarkdownNode
    data class Paragraph(val text: String) : MarkdownNode
    data class CodeBlock(val language: String, val code: String) : MarkdownNode
    data class Blockquote(val text: String) : MarkdownNode
    data class ListItem(val bullet: String, val text: String, val indentLevel: Int = 0) : MarkdownNode
    data class TaskItem(val checked: Boolean, val text: String, val indentLevel: Int = 0) : MarkdownNode
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownNode
    data object Divider : MarkdownNode
}

private val ORDERED_LIST_REGEX = Regex("""^\d+\.\s+.*""")
private val HEADING_REGEX = Regex("""^(#{1,6})\s+(.*)$""")
private val FENCE_REGEX = Regex("""^(`{3,}|~{3,})(.*)$""")
private val TASK_ITEM_REGEX = Regex("""^[-*+]\s+\[([ xX])]\s+(.*)$""")
private val TABLE_SEP_CELL_REGEX = Regex("""^:?-{1,}:?$""")
private val HORIZONTAL_RULE_REGEX = Regex("""^(?:-{3,}|\*{3,}|_{3,})$""")

@Composable
fun MarkdownPreviewView(
    markdownContent: String,
    modifier: Modifier = Modifier,
    editorFontSizeSp: Int = 13,
    onCopyCode: (String) -> Unit = {}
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
    val uriHandler = LocalUriHandler.current
    val linkHandler = remember(uriHandler) {
        LinkInteractionListener { link ->
            val url = (link as? LinkAnnotation.Url)?.url ?: return@LinkInteractionListener
            if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true) ||
                url.startsWith("mailto:", ignoreCase = true)
            ) {
                try { uriHandler.openUri(url) } catch (_: Throwable) {}
            }
        }
    }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
        SelectionContainer {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            val formatted = remember(node.text, codeBg, linkColor, linkHandler) {
                                renderInlineMarkdown(node.text, codeBg, linkColor, linkHandler)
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
                            val formatted = remember(node.text, codeBg, linkColor, linkHandler) {
                                renderInlineMarkdown(node.text, codeBg, linkColor, linkHandler)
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
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surfaceContainer)
                                            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                                    ) {
                                        Text(
                                            text = node.language.ifBlank { "code" },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        IconButton(
                                            onClick = { onCopyCode(node.code) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = FwIcons.ContentCopy,
                                                contentDescription = stringResource(R.string.action_copy_code),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = node.code,
                                        softWrap = false,
                                        style = editorCodeTextStyle(editorFontSizeSp),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(hScroll)
                                            .padding(12.dp)
                                    )
                                }
                            }
                        }

                        is MarkdownNode.Blockquote -> {
                            val formatted = remember(node.text, codeBg, linkColor, linkHandler) {
                                renderInlineMarkdown(node.text, codeBg, linkColor, linkHandler)
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .padding(vertical = 2.dp)
                            ) {
                                Box(
                                    Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Spacer(Modifier.width(12.dp))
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
                            val formatted = remember(node.text, codeBg, linkColor, linkHandler) {
                                renderInlineMarkdown(node.text, codeBg, linkColor, linkHandler)
                            }
                            val indentDp = (6 + node.indentLevel.coerceAtMost(6) * 16).dp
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

                        is MarkdownNode.TaskItem -> {
                            val formatted = remember(node.text, codeBg, linkColor, linkHandler) {
                                renderInlineMarkdown(node.text, codeBg, linkColor, linkHandler)
                            }
                            val indentDp = (4 + node.indentLevel.coerceAtMost(6) * 16).dp
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.padding(start = indentDp, top = 2.dp)
                            ) {
                                Icon(
                                    imageVector = if (node.checked) FwIcons.CheckBox else FwIcons.CheckBoxOutlineBlank,
                                    contentDescription = null,
                                    tint = if (node.checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = formatted,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textDecoration = if (node.checked) TextDecoration.LineThrough else null,
                                    lineHeight = 22.sp,
                                    color = if (node.checked) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }

                        is MarkdownNode.Table -> {
                            val hScroll = rememberScrollState()
                            val borderColor = MaterialTheme.colorScheme.outlineVariant
                            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                            val colWidths = remember(node, fontScale) {
                                node.headers.indices.map { c ->
                                    var maxChars = node.headers[c].length
                                    for (r in node.rows) {
                                        val len = r.getOrElse(c) { "" }.length
                                        if (len > maxChars) maxChars = len
                                    }
                                    (maxChars.coerceIn(8, 30) * 8.5f * fontScale + 24f).dp.coerceIn(100.dp, 260.dp)
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.5.dp, borderColor),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(hScroll)
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .height(IntrinsicSize.Min)
                                            .background(MaterialTheme.colorScheme.surfaceContainer)
                                    ) {
                                        node.headers.forEachIndexed { cIdx, cell ->
                                            val formatted = remember(cell, codeBg, linkColor, linkHandler) {
                                                renderInlineMarkdown(cell, codeBg, linkColor, linkHandler)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .width(colWidths[cIdx])
                                                    .fillMaxHeight()
                                                    .border(0.5.dp, borderColor)
                                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = formatted,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                    node.rows.forEachIndexed { rIdx, row ->
                                        val rowBg = if (rIdx % 2 == 0) {
                                            MaterialTheme.colorScheme.surfaceContainerLowest
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        }
                                        Row(
                                            modifier = Modifier
                                                .height(IntrinsicSize.Min)
                                                .background(rowBg)
                                        ) {
                                            for (c in node.headers.indices) {
                                                val cell = row.getOrElse(c) { "" }
                                                val formatted = remember(cell, codeBg, linkColor, linkHandler) {
                                                    renderInlineMarkdown(cell, codeBg, linkColor, linkHandler)
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .width(colWidths[c])
                                                        .fillMaxHeight()
                                                        .border(0.5.dp, borderColor)
                                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Text(
                                                        text = formatted,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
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
}

/** 渲染行内 Markdown：粗体 `**..**`、斜体 `*..*`、删除线 `~~..~~`、行内代码 `` `..` `` 与可点击链接 `[text](url)`。 */
internal fun renderInlineMarkdown(
    text: String,
    inlineCodeBg: Color,
    linkColor: Color,
    linkInteractionListener: LinkInteractionListener? = null
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val n = text.length
    while (i < n) {
        when {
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
            text[i] == '!' && i + 1 < n && text[i + 1] == '[' -> {
                val closeBracket = text.indexOf(']', i + 2)
                val openParen = if (closeBracket != -1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') closeBracket + 1 else -1
                val closeParen = if (openParen != -1) findMatchingCloseParen(text, openParen) else -1
                if (closeBracket != -1 && openParen != -1 && closeParen != -1) {
                    val alt = text.substring(i + 2, closeBracket).ifBlank { "image" }
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append("[$alt]")
                    }
                    i = closeParen + 1
                } else {
                    append(text[i++])
                }
            }
            text[i] == '[' -> {
                val closeBracket = text.indexOf(']', i + 1)
                val openParen = if (closeBracket != -1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') closeBracket + 1 else -1
                val closeParen = if (openParen != -1) findMatchingCloseParen(text, openParen) else -1
                if (closeBracket != -1 && openParen != -1 && closeParen != -1) {
                    val label = text.substring(i + 1, closeBracket)
                    val url = text.substring(openParen + 1, closeParen).trim()
                    val isAllowedUrl = isSafeExternalUrl(url)
                    val linkStyle = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
                    if (linkInteractionListener != null && isAllowedUrl) {
                        withLink(
                            LinkAnnotation.Url(
                                url = url,
                                styles = TextLinkStyles(style = linkStyle),
                                linkInteractionListener = linkInteractionListener
                            )
                        ) {
                            append(label)
                        }
                    } else if (isAllowedUrl) {
                        withStyle(linkStyle) { append(label) }
                    } else {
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

private fun isSafeExternalUrl(url: String): Boolean =
    url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("https://", ignoreCase = true) ||
        url.startsWith("mailto:", ignoreCase = true)

private fun findMatchingCloseParen(text: String, openParen: Int): Int {
    var depth = 0
    for (idx in openParen until text.length) {
        when (text[idx]) {
            '(' -> depth++
            ')' -> {
                depth--
                if (depth == 0) return idx
            }
        }
    }
    return -1
}

private fun splitPipeRow(trimmedLine: String): List<String> {
    val body = trimmedLine.removePrefix("|").let {
        if (it.endsWith("|") && !it.endsWith("\\|")) it.dropLast(1) else it
    }
    val cells = mutableListOf<String>()
    val current = StringBuilder()
    var inBacktick = false
    var i = 0
    val n = body.length
    while (i < n) {
        val c = body[i]
        when {
            c == '\\' && i + 1 < n && body[i + 1] == '|' && !inBacktick -> {
                current.append('|')
                i += 2
            }
            c == '`' -> {
                inBacktick = !inBacktick
                current.append(c)
                i++
            }
            c == '|' && !inBacktick -> {
                cells.add(current.toString().trim())
                current.setLength(0)
                i++
            }
            else -> {
                current.append(c)
                i++
            }
        }
    }
    cells.add(current.toString().trim())
    return cells
}

private fun isTableSeparatorRow(trimmedLine: String, expectedColumns: Int): Boolean {
    if (!trimmedLine.contains('-') || !trimmedLine.contains('|')) return false
    val cells = splitPipeRow(trimmedLine)
    return cells.size == expectedColumns && cells.isNotEmpty() && cells.all { TABLE_SEP_CELL_REGEX.matches(it) }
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

    var idx = 0
    while (idx < lines.size) {
        val line = lines[idx]
        val trimmed = line.trim()

        if (inCodeBlock) {
            val isClosingFence = trimmed.length >= fenceLen && trimmed.all { it == fenceChar }
            if (isClosingFence) {
                nodes.add(MarkdownNode.CodeBlock(codeBlockLang, codeBuffer.toString().trimEnd()))
                codeBuffer.setLength(0)
                inCodeBlock = false
            } else {
                codeBuffer.append(line).append("\n")
            }
            idx++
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
            idx++
            continue
        }

        if (trimmed.isEmpty()) {
            flushParagraph()
            flushQuote()
            idx++
            continue
        }

        if (trimmed.startsWith(">")) {
            flushParagraph()
            val quoteText = trimmed.removePrefix(">").trimStart()
            if (quoteBuffer.isNotEmpty()) quoteBuffer.append("\n")
            quoteBuffer.append(quoteText)
            idx++
            continue
        } else {
            flushQuote()
        }

        // GFM 管道表格：当前行含 '|' 且下一行为合法分隔行 `|---|---|`（列数必须与表头一致）
        if (trimmed.contains('|') && idx + 1 < lines.size) {
            val candidateHeaders = splitPipeRow(trimmed)
            if (isTableSeparatorRow(lines[idx + 1].trim(), candidateHeaders.size)) {
                flushParagraph()
                idx += 2
                val tableRows = mutableListOf<List<String>>()
                while (idx < lines.size) {
                    val rowTrim = lines[idx].trim()
                    if (rowTrim.isEmpty() || !rowTrim.contains('|')) break
                    tableRows.add(splitPipeRow(rowTrim))
                    idx++
                }
                nodes.add(MarkdownNode.Table(candidateHeaders, tableRows))
                continue
            }
        }

        val headingMatch = HEADING_REGEX.matchEntire(trimmed)
        val taskMatch = TASK_ITEM_REGEX.matchEntire(trimmed)
        val leadingSpaces = line.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 4 else 1 }
        val indentLevel = leadingSpaces / 2

        when {
            HORIZONTAL_RULE_REGEX.matches(trimmed) -> {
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
            taskMatch != null -> {
                flushParagraph()
                val checked = taskMatch.groupValues[1].equals("x", ignoreCase = true)
                nodes.add(MarkdownNode.TaskItem(checked, taskMatch.groupValues[2].trim(), indentLevel))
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
        idx++
    }

    flushParagraph()
    flushQuote()
    if (inCodeBlock && codeBuffer.isNotEmpty()) {
        nodes.add(MarkdownNode.CodeBlock(codeBlockLang, codeBuffer.toString().trimEnd()))
    }

    return nodes
}
