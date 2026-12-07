package com.lianglliu.filewise.feature.viewer.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.components.FwBasicTextField
import com.lianglliu.filewise.core.designsystem.theme.FwSyntaxColors
import com.lianglliu.filewise.core.domain.highlight.LineSyntaxTokenizer
import com.lianglliu.filewise.core.domain.highlight.SyntaxLanguage
import com.lianglliu.filewise.core.domain.highlight.SyntaxToken
import com.lianglliu.filewise.core.domain.highlight.SyntaxTokenKind

/**
 * 编辑态实时语法高亮 OutputTransformation（基于 Compose 1.13 TextFieldBuffer.addStyle）：
 * - 零字符增删，光标、选区与中文输入法组合态 100% 精准无偏移；
 * - 预分配 7 种 SpanStyle + 512 行 LRU 分词缓存（编辑单行时仅重解析改动行）；
 * - 超过 48 KB 文档整体跳过实时高亮，杜绝大文件每键主线程卡顿与边界行截断。
 */
private const val MAX_LIVE_EDIT_HIGHLIGHT_CHARS = 48 * 1024
private const val LIVE_LINE_CACHE_CAPACITY = 512

@Composable
fun rememberSyntaxOutputTransformation(
    language: SyntaxLanguage,
    syntaxColors: FwSyntaxColors
): OutputTransformation? {
    if (language == SyntaxLanguage.PLAIN) return null
    return remember(language, syntaxColors) {
        val keywordStyle = SpanStyle(color = syntaxColors.keyword)
        val stringStyle = SpanStyle(color = syntaxColors.string)
        val numberStyle = SpanStyle(color = syntaxColors.number)
        val booleanStyle = SpanStyle(color = syntaxColors.boolean)
        val nullCommentStyle = SpanStyle(color = syntaxColors.nullValue)
        val logErrorStyle = SpanStyle(color = syntaxColors.logError, fontWeight = FontWeight.SemiBold)
        val logWarnStyle = SpanStyle(color = syntaxColors.logWarn, fontWeight = FontWeight.SemiBold)

        val lineTokenCache = object : LinkedHashMap<String, List<SyntaxToken>>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SyntaxToken>>?): Boolean =
                size > LIVE_LINE_CACHE_CAPACITY
        }

        OutputTransformation {
            val totalLen = length
            if (totalLen == 0 || totalLen > MAX_LIVE_EDIT_HIGHLIGHT_CHARS) return@OutputTransformation
            val seq = asCharSequence()
            var lineStart = 0
            while (lineStart < totalLen) {
                var lineEnd = lineStart
                while (lineEnd < totalLen && seq[lineEnd] != '\n') {
                    lineEnd++
                }
                val contentEnd = if (lineEnd > lineStart && seq[lineEnd - 1] == '\r') lineEnd - 1 else lineEnd
                if (contentEnd > lineStart) {
                    val lineText = seq.subSequence(lineStart, contentEnd).toString()
                    val tokens = lineTokenCache[lineText] ?: LineSyntaxTokenizer.tokenize(lineText, language).also {
                        lineTokenCache[lineText] = it
                    }
                    for (token in tokens) {
                        val absStart = lineStart + token.start
                        val absEnd = lineStart + token.end
                        if (absStart >= 0 && absEnd > absStart && absEnd <= totalLen) {
                            val style = when (token.kind) {
                                SyntaxTokenKind.KEYWORD -> keywordStyle
                                SyntaxTokenKind.STRING -> stringStyle
                                SyntaxTokenKind.NUMBER -> numberStyle
                                SyntaxTokenKind.BOOLEAN -> booleanStyle
                                SyntaxTokenKind.NULL_OR_COMMENT -> nullCommentStyle
                                SyntaxTokenKind.LOG_ERROR -> logErrorStyle
                                SyntaxTokenKind.LOG_WARN -> logWarnStyle
                            }
                            addStyle(style, absStart, absEnd)
                        }
                    }
                }
                lineStart = lineEnd + 1
            }
        }
    }
}

/**
 * 合并语法高亮与搜索命中关键词高亮为单一 AnnotatedString。
 * 命中区间覆盖背景与文字色，当前焦点命中行使用更高对比度的琥珀色强调。
 */
fun buildHighlightedLine(
    line: String,
    language: SyntaxLanguage,
    syntaxColors: FwSyntaxColors,
    searchQuery: String = "",
    caseSensitive: Boolean = false,
    isActiveMatchLine: Boolean = false
): AnnotatedString {
    val tokens = LineSyntaxTokenizer.tokenize(line, language)
    val hasSearch = searchQuery.isNotEmpty()
    if (tokens.isEmpty() && !hasSearch) return AnnotatedString(line)

    return buildAnnotatedString {
        append(line)
        for (token in tokens) {
            val color = when (token.kind) {
                SyntaxTokenKind.KEYWORD -> syntaxColors.keyword
                SyntaxTokenKind.STRING -> syntaxColors.string
                SyntaxTokenKind.NUMBER -> syntaxColors.number
                SyntaxTokenKind.BOOLEAN -> syntaxColors.boolean
                SyntaxTokenKind.NULL_OR_COMMENT -> syntaxColors.nullValue
                SyntaxTokenKind.LOG_ERROR -> syntaxColors.logError
                SyntaxTokenKind.LOG_WARN -> syntaxColors.logWarn
            }
            val weight = if (token.kind == SyntaxTokenKind.LOG_ERROR || token.kind == SyntaxTokenKind.LOG_WARN) {
                FontWeight.SemiBold
            } else null
            addStyle(SpanStyle(color = color, fontWeight = weight), token.start, token.end)
        }
        if (hasSearch) {
            applySearchHighlights(
                text = line,
                query = searchQuery,
                caseSensitive = caseSensitive,
                syntaxColors = syntaxColors,
                isActive = isActiveMatchLine
            )
        }
    }
}

/** 仅叠加搜索关键词高亮（用于 JSON 树形行键名/值）。 */
fun buildSearchHighlightedText(
    text: String,
    query: String,
    caseSensitive: Boolean,
    syntaxColors: FwSyntaxColors,
    isActive: Boolean
): AnnotatedString {
    if (query.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        applySearchHighlights(text, query, caseSensitive, syntaxColors, isActive)
    }
}

private fun AnnotatedString.Builder.applySearchHighlights(
    text: String,
    query: String,
    caseSensitive: Boolean,
    syntaxColors: FwSyntaxColors,
    isActive: Boolean
) {
    if (query.isEmpty() || text.isEmpty()) return
    val bg = if (isActive) syntaxColors.activeMatchBg else syntaxColors.searchMatchBg
    val fg = if (isActive) syntaxColors.activeMatchFg else syntaxColors.searchMatchFg
    val style = SpanStyle(background = bg, color = fg, fontWeight = FontWeight.SemiBold)
    var pos = 0
    while (pos < text.length) {
        val hit = text.indexOf(query, startIndex = pos, ignoreCase = !caseSensitive)
        if (hit == -1) break
        addStyle(style, hit, hit + query.length)
        pos = hit + query.length
    }
}

/**
 * 查看器嵌入式搜索顶栏：取代原本的三层堆叠顶栏。
 * 自动聚焦键盘、支持大小写切换、显示紧凑匹配计数与上/下一个跳转。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerSearchTopBar(
    query: String,
    statusLabel: String,
    hasMatches: Boolean,
    caseSensitive: Boolean,
    onQueryChange: (String) -> Unit,
    onToggleCaseSensitive: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_close_search)
                )
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FwBasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    placeholder = stringResource(R.string.search_hint),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = KeyboardActionHandler { if (hasMatches) onNext() },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                )

                if (statusLabel.isNotEmpty()) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        },
        actions = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_clear_search),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            val caseSensitiveDesc = stringResource(R.string.action_case_sensitive)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (caseSensitive) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                onClick = onToggleCaseSensitive,
                modifier = Modifier
                    .padding(end = 2.dp)
                    .semantics {
                        contentDescription = caseSensitiveDesc
                        role = Role.Checkbox
                        selected = caseSensitive
                    }
            ) {
                Text(
                    text = "Aa",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (caseSensitive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
            IconButton(onClick = onPrev, enabled = hasMatches) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.action_previous_match)
                )
            }
            IconButton(onClick = onNext, enabled = hasMatches) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.action_next_match)
                )
            }
        }
    )
}

/** 跳转到指定行号对话框（1-based 输入，自动约束在 1..totalLines）。 */
@Composable
fun GoToLineDialog(
    totalLines: Int,
    onJump: (lineIndexZeroBased: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var input by rememberSaveable { mutableStateOf("") }
    val parsedLine = input.trim().toIntOrNull()
    val valid = parsedLine != null && parsedLine in 1..totalLines

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_go_to_line)) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { if (it.length <= 9 && it.all(Char::isDigit)) input = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.dialog_go_to_line_hint, totalLines)) },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Go
                ),
                keyboardActions = KeyboardActions(
                    onGo = {
                        if (parsedLine != null && valid) {
                            onJump(parsedLine - 1)
                            onDismiss()
                        }
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    if (parsedLine != null) {
                        onJump(parsedLine - 1)
                        onDismiss()
                    }
                }
            ) {
                Text(stringResource(R.string.action_jump))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_clear_dialog_cancel))
            }
        }
    )
}
