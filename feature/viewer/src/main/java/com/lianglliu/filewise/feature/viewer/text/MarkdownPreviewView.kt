package com.lianglliu.filewise.feature.viewer.text

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

sealed interface MarkdownNode {
    data class Heading(val level: Int, val text: String) : MarkdownNode
    data class Paragraph(val text: String) : MarkdownNode
    data class CodeBlock(val language: String, val code: String) : MarkdownNode
    data class Blockquote(val text: String) : MarkdownNode
    data class ListItem(val bullet: String, val text: String) : MarkdownNode
    data object Divider : MarkdownNode
}

@Composable
fun MarkdownPreviewView(
    markdownContent: String,
    modifier: Modifier = Modifier
) {
    val nodes = remember(markdownContent) { parseMarkdown(markdownContent) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(nodes) { node ->
            when (node) {
                is MarkdownNode.Heading -> {
                    val (style, topSpace) = when (node.level) {
                        1 -> MaterialTheme.typography.headlineMedium to 16.dp
                        2 -> MaterialTheme.typography.titleLarge to 12.dp
                        3 -> MaterialTheme.typography.titleMedium to 8.dp
                        else -> MaterialTheme.typography.titleSmall to 6.dp
                    }
                    Spacer(Modifier.height(topSpace))
                    Text(
                        text = node.text,
                        style = style,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                is MarkdownNode.Paragraph -> {
                    Text(
                        text = node.text,
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 22.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                is MarkdownNode.CodeBlock -> {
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
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                is MarkdownNode.Blockquote -> {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Box(
                            Modifier
                                .width(4.dp)
                                .height(24.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = node.text,
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is MarkdownNode.ListItem -> {
                    Row(Modifier.padding(start = 8.dp, top = 2.dp)) {
                        Text(
                            text = node.bullet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = node.text,
                            style = MaterialTheme.typography.bodyMedium,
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

private fun parseMarkdown(raw: String): List<MarkdownNode> {
    val lines = raw.lines()
    val nodes = mutableListOf<MarkdownNode>()
    var inCodeBlock = false
    var codeBlockLang = ""
    val codeBuffer = StringBuilder()

    for (line in lines) {
        val trimmed = line.trim()

        if (trimmed.startsWith("```")) {
            if (inCodeBlock) {
                nodes.add(MarkdownNode.CodeBlock(codeBlockLang, codeBuffer.toString().trimEnd()))
                codeBuffer.clear()
                inCodeBlock = false
            } else {
                inCodeBlock = true
                codeBlockLang = trimmed.removePrefix("```").trim()
            }
            continue
        }

        if (inCodeBlock) {
            codeBuffer.append(line).append("\n")
            continue
        }

        if (trimmed.isEmpty()) continue

        when {
            trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                nodes.add(MarkdownNode.Divider)
            }
            trimmed.startsWith("#### ") -> {
                nodes.add(MarkdownNode.Heading(4, trimmed.removePrefix("#### ").trim()))
            }
            trimmed.startsWith("### ") -> {
                nodes.add(MarkdownNode.Heading(3, trimmed.removePrefix("### ").trim()))
            }
            trimmed.startsWith("## ") -> {
                nodes.add(MarkdownNode.Heading(2, trimmed.removePrefix("## ").trim()))
            }
            trimmed.startsWith("# ") -> {
                nodes.add(MarkdownNode.Heading(1, trimmed.removePrefix("# ").trim()))
            }
            trimmed.startsWith("> ") -> {
                nodes.add(MarkdownNode.Blockquote(trimmed.removePrefix("> ").trim()))
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                nodes.add(MarkdownNode.ListItem("•", trimmed.substring(2).trim()))
            }
            trimmed.matches(Regex("""^\d+\.\s+.*""")) -> {
                val num = trimmed.substringBefore('.')
                val content = trimmed.substringAfter('.').trim()
                nodes.add(MarkdownNode.ListItem("$num.", content))
            }
            else -> {
                nodes.add(MarkdownNode.Paragraph(trimmed))
            }
        }
    }

    if (inCodeBlock && codeBuffer.isNotEmpty()) {
        nodes.add(MarkdownNode.CodeBlock(codeBlockLang, codeBuffer.toString().trimEnd()))
    }

    return nodes
}
