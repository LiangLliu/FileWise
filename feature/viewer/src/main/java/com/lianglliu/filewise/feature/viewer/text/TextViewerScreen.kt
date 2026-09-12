package com.lianglliu.filewise.feature.viewer.text

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate

private const val LINE_HEIGHT_DP = 20

data class TextViewerActions(
    val loadPage: suspend (Int) -> List<String>,
    val ensurePages: (Int) -> Unit = {},
    val onSearch: (String) -> Unit = {},
    val onClearSearch: () -> Unit = {},
    val onCharsetChange: (String?) -> Unit = {},
    val onStartEdit: () -> Unit = {},
    val onCancelEdit: () -> Unit = {},
    val onEditTextChange: (String) -> Unit = {},
    val onSaveEdit: () -> Unit = {},
    val onFormatEdit: () -> Unit = {},
    val onMinifyEdit: () -> Unit = {},
    val onFormatReady: () -> Unit = {},
    val onMinifyReady: () -> Unit = {},
    val onToggleSpecialMode: (Boolean) -> Unit = {},
    val onCopyAll: () -> Unit = {},
    val onShare: () -> Unit = {},
    val onBack: () -> Unit = {}
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextViewerScreen(
    uiState: TextViewerUiState,
    actions: TextViewerActions,
    wrapLines: Boolean = true,
    showLineNumbers: Boolean = true,
    modifier: Modifier = Modifier
) {
    val loadPage = actions.loadPage
    val ensurePages = actions.ensurePages
    val onSearch = actions.onSearch
    val onClearSearch = actions.onClearSearch
    val onCharsetChange = actions.onCharsetChange
    val onStartEdit = actions.onStartEdit
    val onCancelEdit = actions.onCancelEdit
    val onEditTextChange = actions.onEditTextChange
    val onSaveEdit = actions.onSaveEdit
    val onFormatEdit = actions.onFormatEdit
    val onMinifyEdit = actions.onMinifyEdit
    val onFormatReady = actions.onFormatReady
    val onMinifyReady = actions.onMinifyReady
    val onToggleSpecialMode = actions.onToggleSpecialMode
    val onCopyAll = actions.onCopyAll
    val onShare = actions.onShare
    val onBack = actions.onBack
    when (uiState) {
        is TextViewerUiState.Loading -> CenterBox { CircularProgressIndicator() }

        is TextViewerUiState.Indexing -> {
            val percent = if (uiState.totalBytes > 0) {
                ((uiState.indexedBytes * 100) / uiState.totalBytes).toInt().coerceIn(0, 100)
            } else null
            CenterBox {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (percent != null) stringResource(R.string.loading_indexing_percent, percent)
                        else stringResource(R.string.loading_indexing_lines, uiState.indexedLines),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        is TextViewerUiState.Ready -> {
            var searchActive by rememberSaveable { mutableStateOf(false) }
            var query by rememberSaveable { mutableStateOf("") }
            var showEncodingDialog by rememberSaveable { mutableStateOf(false) }
            var menuOpen by remember { mutableStateOf(false) }
            val listState = rememberLazyListState()
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val pageCount = if (uiState.totalLines == 0) 1 else {
                (uiState.totalLines + TextViewerViewModel.PAGE_LINES - 1) / TextViewerViewModel.PAGE_LINES
            }
            val matchLines = (uiState.search as? SearchState.Results)?.matchLines.orEmpty()
            val matchSet = remember(matchLines) { matchLines.toSet() }
            var currentMatch by remember { mutableIntStateOf(-1) }

            fun jumpTo(index: Int) {
                if (matchLines.isEmpty()) return
                currentMatch = when {
                    index < 0 -> matchLines.size - 1          // 初始态按“上一个”应落到最后一个匹配
                    index >= matchLines.size -> 0             // 越尾回绕到第一个
                    else -> index
                }
                scope.launch { listState.scrollToItem(matchLines[currentMatch] / TextViewerViewModel.PAGE_LINES) }
            }

            // 视口页变化时预取邻近页
            val currentPage by remember { derivedStateOf { listState.firstVisibleItemIndex } }
            LaunchedEffect(currentPage) { ensurePages(currentPage) }

            Scaffold(
                topBar = {
                    Column {
                        TopAppBar(
                            title = { Text(uiState.title.bidiIsolate(), maxLines = 1) },
                            navigationIcon = {
                                IconButton(onClick = onBack) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.action_back)
                                    )
                                }
                            },
                            actions = {
                                IconButton(onClick = {
                                    if (searchActive) {
                                        query = ""
                                        onClearSearch()
                                    }
                                    searchActive = !searchActive
                                }) {
                                    Icon(
                                        if (searchActive) Icons.Default.Close else Icons.Default.Search,
                                        contentDescription = stringResource(R.string.action_search)
                                    )
                                }
                                if (uiState.canEdit) {
                                    IconButton(onClick = onStartEdit) {
                                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit))
                                    }
                                }
                                IconButton(onClick = onCopyAll) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.action_copy))
                                }
                                IconButton(onClick = onShare) {
                                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.action_share))
                                }
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more))
                                    }
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                        if (uiState.canEdit) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.action_minify)) },
                                                onClick = {
                                                    menuOpen = false
                                                    onMinifyReady()
                                                }
                                            )
                                        }
                                        if (uiState.supportsEncodingSwitch) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.action_change_encoding)) },
                                                onClick = {
                                                    menuOpen = false
                                                    showEncodingDialog = true
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        )

                        // 查看态副工具栏：支持双视图切换（Markdown / CSV）或格式化/压缩快捷动作
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                if (uiState.specialViewMode != SpecialViewMode.NONE) {
                                    SingleChoiceSegmentedButtonRow(
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        SegmentedButton(
                                            selected = uiState.isSpecialModeActive,
                                            onClick = { onToggleSpecialMode(true) },
                                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                            icon = {},
                                            label = {
                                                val icon = if (uiState.specialViewMode == SpecialViewMode.MARKDOWN) {
                                                    Icons.Default.Visibility
                                                } else {
                                                    Icons.Default.TableChart
                                                }
                                                val desc = if (uiState.specialViewMode == SpecialViewMode.MARKDOWN) {
                                                    stringResource(R.string.viewer_mode_preview)
                                                } else {
                                                    stringResource(R.string.viewer_mode_table)
                                                }
                                                Icon(icon, contentDescription = desc, modifier = Modifier.size(18.dp))
                                            }
                                        )
                                        SegmentedButton(
                                            selected = !uiState.isSpecialModeActive,
                                            onClick = { onToggleSpecialMode(false) },
                                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                            icon = {},
                                            label = {
                                                Icon(
                                                    Icons.Default.Code,
                                                    contentDescription = stringResource(R.string.viewer_mode_text),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        )
                                    }
                                } else {
                                    val ext = uiState.title.substringAfterLast('.', "").uppercase()
                                    if (ext.isNotEmpty()) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = ext,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    } else {
                                        Spacer(Modifier.width(1.dp))
                                    }
                                }

                                if (uiState.canEdit) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FilledTonalButton(
                                            onClick = onFormatReady,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.AutoFixHigh,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(Modifier.width(3.dp))
                                            Text(stringResource(R.string.action_format), fontSize = 11.sp)
                                        }

                                        FilledTonalButton(
                                            onClick = onMinifyReady,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Compress,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(Modifier.width(3.dp))
                                            Text(stringResource(R.string.action_minify), fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) { innerPadding ->
                Column(Modifier.padding(innerPadding)) {
                    if (searchActive) {
                        SearchBarRow(
                            query = query,
                            search = uiState.search,
                            currentMatchIndex = currentMatch,
                            onQueryChange = {
                                query = it
                                currentMatch = -1
                                onSearch(it)
                            },
                            onClose = {
                                query = ""
                                currentMatch = -1
                                onClearSearch()
                                searchActive = false
                            },
                            onPrev = { jumpTo(currentMatch - 1) },
                            onNext = { jumpTo(currentMatch + 1) }
                        )
                    }

                    if (uiState.specialViewMode == SpecialViewMode.MARKDOWN && uiState.isSpecialModeActive && uiState.previewContent != null) {
                        MarkdownPreviewView(markdownContent = uiState.previewContent)
                    } else if (uiState.specialViewMode == SpecialViewMode.CSV && uiState.isSpecialModeActive && uiState.previewContent != null) {
                        val isTsv = uiState.title.endsWith(".tsv", ignoreCase = true)
                        CsvTableView(csvContent = uiState.previewContent, delimiter = if (isTsv) '\t' else ',')
                    } else if (uiState.totalLines == 0) {
                        CenterBox {
                            Text(
                                stringResource(R.string.viewer_empty_file),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            items(count = pageCount, key = { it }, contentType = { "page" }) { page ->
                                val lines by produceState<List<String>?>(null, page, uiState.revision) {
                                    value = runCatching { loadPage(page) }.getOrDefault(emptyList())
                                }
                                if (lines == null) {
                                    val linesInPage = minOf(
                                        TextViewerViewModel.PAGE_LINES,
                                        uiState.totalLines - page * TextViewerViewModel.PAGE_LINES
                                    ).coerceAtLeast(1)
                                    Box(Modifier.height((linesInPage * LINE_HEIGHT_DP).dp))
                                } else {
                                    PageContent(
                                        page = page,
                                        lines = lines!!,
                                        matchSet = matchSet,
                                        wrapLines = wrapLines,
                                        showLineNumbers = showLineNumbers
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showEncodingDialog) {
                EncodingDialog(
                    selected = if (uiState.isAutoCharset) null else uiState.charsetName,
                    onSelect = {
                        showEncodingDialog = false
                        onCharsetChange(it)
                    },
                    onDismiss = { showEncodingDialog = false }
                )
            }
        }

        is TextViewerUiState.Editing -> {
            Scaffold(
                topBar = {
                    Column {
                        TopAppBar(
                            title = {
                                Text("${stringResource(R.string.action_edit)}: ${uiState.title.bidiIsolate()}", maxLines = 1)
                            },
                            navigationIcon = {
                                IconButton(onClick = onCancelEdit) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.action_close_edit)
                                    )
                                }
                            },
                            actions = {
                                IconButton(onClick = onFormatEdit) {
                                    Icon(Icons.Default.AutoFixHigh, contentDescription = stringResource(R.string.action_format))
                                }
                                IconButton(onClick = onMinifyEdit) {
                                    Icon(Icons.Default.Compress, contentDescription = stringResource(R.string.action_minify))
                                }
                                IconButton(onClick = onCopyAll) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.action_copy))
                                }
                                IconButton(onClick = onShare) {
                                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.action_share))
                                }
                                IconButton(onClick = onSaveEdit, enabled = !uiState.isSaving) {
                                    Icon(
                                        Icons.Default.Save,
                                        contentDescription = stringResource(R.string.action_save),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        )

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = onFormatEdit,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.action_format), fontSize = 12.sp)
                                    }

                                    FilledTonalButton(
                                        onClick = onMinifyEdit,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Icon(Icons.Default.Compress, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.action_minify), fontSize = 12.sp)
                                    }
                                }

                                Button(
                                    onClick = onSaveEdit,
                                    enabled = !uiState.isSaving,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_save), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    OutlinedTextField(
                        value = uiState.text,
                        onValueChange = onEditTextChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(8.dp),
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = LINE_HEIGHT_DP.sp
                        )
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.viewer_editor_stats, uiState.text.lines().size, uiState.text.length),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Error 态由宿主 ViewerUriHost 统一渲染（含操作出路）
        is TextViewerUiState.Error -> Unit
    }
}

@Composable
private fun PageContent(
    page: Int,
    lines: List<String>,
    matchSet: Set<Int>,
    wrapLines: Boolean,
    showLineNumbers: Boolean
) {
    val firstLine = page * TextViewerViewModel.PAGE_LINES + 1
    val lastLine = page * TextViewerViewModel.PAGE_LINES + lines.size
    val pageA11yLabel = stringResource(R.string.a11y_lines_range, firstLine, lastLine)
    Column(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = pageA11yLabel }
    ) {
        lines.forEachIndexed { i, line ->
            val globalLine = page * TextViewerViewModel.PAGE_LINES + i
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (matchSet.contains(globalLine)) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surface
                    )
                    .padding(vertical = 2.dp, horizontal = 12.dp)
            ) {
                if (showLineNumbers) {
                    Text(
                        text = "${globalLine + 1}",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.End,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.width(52.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = line,
                    fontSize = 13.sp,
                    lineHeight = LINE_HEIGHT_DP.sp,
                    fontFamily = FontFamily.Monospace,
                    softWrap = wrapLines,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun SearchBarRow(
    query: String,
    search: SearchState,
    currentMatchIndex: Int,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            placeholder = { Text(stringResource(R.string.search_hint)) },
            modifier = Modifier.weight(1f)
        )
        val statusText = when (search) {
            is SearchState.Searching -> stringResource(R.string.search_scanning)
            is SearchState.Results -> when {
                search.totalMatches == 0 -> stringResource(R.string.search_no_matches)
                else -> stringResource(
                    R.string.search_match_position,
                    (currentMatchIndex + 1).coerceAtLeast(1).coerceAtMost(search.matchLines.size),
                    search.totalMatches
                )
            }
            SearchState.Idle -> ""
        }
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        val hasMatches = search is SearchState.Results && search.matchLines.isNotEmpty()
        IconButton(onClick = onPrev, enabled = hasMatches) {
            Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.action_previous_match))
        }
        IconButton(onClick = onNext, enabled = hasMatches) {
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.action_next_match))
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close_edit))
        }
    }
}

@Composable
private fun EncodingDialog(
    selected: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_change_encoding)) },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_clear_dialog_cancel))
            }
        },
        text = {
            Column {
                val options: List<Pair<String?, String>> = buildList {
                    add(null to stringResource(R.string.encoding_auto))
                    TextViewerViewModel.CHARSET_OPTIONS.forEach { add(it to it) }
                }
                options.forEach { (name, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = selected == name, onClick = { onSelect(name) })
                            .padding(vertical = 2.dp)
                    ) {
                        RadioButton(selected = selected == name, onClick = { onSelect(name) })
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    )
}

@Composable
private fun CenterBox(content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content)
}
