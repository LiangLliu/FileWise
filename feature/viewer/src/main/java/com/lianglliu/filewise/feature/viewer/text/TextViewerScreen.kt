package com.lianglliu.filewise.feature.viewer.text

import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.designsystem.formatBytes
import com.lianglliu.filewise.core.model.Limits
import com.lianglliu.filewise.feature.viewer.json.countLinesFast
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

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
    modifier: Modifier = Modifier,
    wrapLines: Boolean = true,
    showLineNumbers: Boolean = true
) {
    // 将滚动位置与搜索状态提升至 when 之上，进出编辑态不再丢失浏览位置与搜索框状态
    val listState = rememberLazyListState()
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showEncodingDialog by rememberSaveable { mutableStateOf(false) }

    when (uiState) {
        is TextViewerUiState.Loading -> CenterBox { CircularProgressIndicator() }

        is TextViewerUiState.Indexing -> {
            val percent = if (uiState.totalBytes > 0) {
                ((uiState.indexedBytes * 100) / uiState.totalBytes).toInt().coerceIn(0, 100)
            } else null
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                uiState.title.bidiIsolate(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = actions.onBack) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back)
                                )
                            }
                        }
                    )
                },
                modifier = modifier.fillMaxSize()
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = if (percent != null) {
                                stringResource(R.string.loading_indexing_percent, percent)
                            } else {
                                pluralStringResource(
                                    R.plurals.loading_indexing_lines,
                                    uiState.indexedLines,
                                    uiState.indexedLines
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        is TextViewerUiState.Ready -> {
            var menuOpen by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val density = LocalDensity.current
            val pageCount = if (uiState.totalLines == 0) 1 else {
                (uiState.totalLines + TextViewerViewModel.PAGE_LINES - 1) / TextViewerViewModel.PAGE_LINES
            }
            val matchLines = (uiState.search as? SearchState.Results)?.matchLines.orEmpty()
            val matchSet = remember(matchLines) { matchLines.toSet() }
            var currentMatch by remember(matchLines) { mutableIntStateOf(if (matchLines.isNotEmpty()) 0 else -1) }

            // 搜索输入防抖（Limits.SEARCH_DEBOUNCE_MS = 300ms），避免每敲一字重扫全盘
            LaunchedEffect(query, searchActive) {
                if (!searchActive) return@LaunchedEffect
                if (query.isBlank()) {
                    actions.onClearSearch()
                } else {
                    delay(Limits.SEARCH_DEBOUNCE_MS)
                    actions.onSearch(query)
                }
            }

            // 搜索栏展开时按返回键先收起搜索栏，而非直接退出整个查看器
            BackHandler(enabled = searchActive) {
                query = ""
                currentMatch = -1
                actions.onClearSearch()
                searchActive = false
            }

            fun jumpTo(index: Int) {
                if (matchLines.isEmpty()) return
                currentMatch = when {
                    index < 0 -> matchLines.size - 1
                    index >= matchLines.size -> 0
                    else -> index
                }
                val targetLine = matchLines[currentMatch]
                val targetPage = targetLine / TextViewerViewModel.PAGE_LINES
                val lineOffsetInPage = targetLine % TextViewerViewModel.PAGE_LINES
                val approxPixelOffset = with(density) { (lineOffsetInPage * (LINE_HEIGHT_DP + 4).dp.toPx()).toInt() }
                scope.launch {
                    listState.scrollToItem(index = targetPage, scrollOffset = approxPixelOffset)
                }
            }

            val currentPage by remember { derivedStateOf { listState.firstVisibleItemIndex } }
            LaunchedEffect(currentPage) { actions.ensurePages(currentPage) }

            Scaffold(
                topBar = {
                    Column {
                        TopAppBar(
                            title = {
                                Text(
                                    text = uiState.title.bidiIsolate(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = actions.onBack) {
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
                                        currentMatch = -1
                                        actions.onClearSearch()
                                    }
                                    searchActive = !searchActive
                                }) {
                                    Icon(
                                        if (searchActive) Icons.Default.Close else Icons.Default.Search,
                                        contentDescription = stringResource(
                                            if (searchActive) R.string.action_close_search else R.string.action_search
                                        )
                                    )
                                }
                                if (uiState.canEdit) {
                                    IconButton(onClick = actions.onStartEdit) {
                                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit))
                                    }
                                }
                                IconButton(onClick = actions.onCopyAll) {
                                    Icon(FwIcons.ContentCopy, contentDescription = stringResource(R.string.action_copy))
                                }
                                IconButton(onClick = actions.onShare) {
                                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.action_share))
                                }
                                if (uiState.canEdit || uiState.supportsEncodingSwitch) {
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
                                                        actions.onMinifyReady()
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
                            }
                        )

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                if (uiState.specialViewMode != SpecialViewMode.NONE) {
                                    SingleChoiceSegmentedButtonRow {
                                        SegmentedButton(
                                            selected = uiState.isSpecialModeActive,
                                            enabled = !uiState.previewTooLarge,
                                            onClick = { actions.onToggleSpecialMode(true) },
                                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                            icon = {},
                                            label = {
                                                val icon = if (uiState.specialViewMode == SpecialViewMode.MARKDOWN) {
                                                    FwIcons.Visibility
                                                } else {
                                                    FwIcons.TableChart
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
                                            onClick = { actions.onToggleSpecialMode(false) },
                                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                            icon = {},
                                            label = {
                                                Icon(
                                                    FwIcons.Code,
                                                    contentDescription = stringResource(R.string.viewer_mode_text),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        )
                                    }
                                } else {
                                    val ext = uiState.title.substringAfterLast('.', "").uppercase(Locale.ROOT)
                                    if (ext.isNotEmpty() && ext != uiState.title.uppercase(Locale.ROOT)) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(6.dp)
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
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilledTonalButton(
                                            onClick = actions.onFormatReady,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.heightIn(min = 40.dp)
                                        ) {
                                            Icon(FwIcons.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(stringResource(R.string.action_format), fontSize = 12.sp, maxLines = 1)
                                        }

                                        FilledTonalButton(
                                            onClick = actions.onMinifyReady,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.heightIn(min = 40.dp)
                                        ) {
                                            Icon(FwIcons.Compress, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(stringResource(R.string.action_minify), fontSize = 12.sp, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                modifier = modifier.fillMaxSize()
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
                            },
                            onClose = {
                                query = ""
                                currentMatch = -1
                                actions.onClearSearch()
                                searchActive = false
                            },
                            onPrev = { jumpTo(currentMatch - 1) },
                            onNext = { jumpTo(currentMatch + 1) }
                        )
                    }

                    if (uiState.isTruncatedByReadCap) {
                        InfoBanner(
                            text = stringResource(
                                R.string.toast_file_truncated_cap,
                                formatBytes(uiState.readHardCapBytes)
                            )
                        )
                    } else if (uiState.previewTooLarge) {
                        InfoBanner(text = stringResource(R.string.toast_preview_too_large))
                    }

                    val searchResults = uiState.search as? SearchState.Results
                    if (searchActive && searchResults != null && searchResults.isTruncated) {
                        InfoBanner(
                            text = pluralStringResource(
                                R.plurals.search_overflow,
                                Limits.SEARCH_MAX_MATCHES,
                                Limits.SEARCH_MAX_MATCHES
                            )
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
                        PagedTextBody(
                            uiState = uiState,
                            listState = listState,
                            pageCount = pageCount,
                            matchSet = matchSet,
                            wrapLines = wrapLines,
                            showLineNumbers = showLineNumbers,
                            loadPage = actions.loadPage
                        )
                    }
                }
            }

            if (showEncodingDialog) {
                EncodingDialog(
                    selected = if (uiState.isAutoCharset) null else uiState.charsetName,
                    onSelect = {
                        showEncodingDialog = false
                        actions.onCharsetChange(it)
                    },
                    onDismiss = { showEncodingDialog = false }
                )
            }
        }

        is TextViewerUiState.Editing -> {
            var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
            val requestExitEdit = {
                if (uiState.isDirty) {
                    showDiscardDialog = true
                } else {
                    actions.onCancelEdit()
                }
            }

            BackHandler {
                requestExitEdit()
            }

            if (showDiscardDialog) {
                AlertDialog(
                    onDismissRequest = { showDiscardDialog = false },
                    title = { Text(stringResource(R.string.dialog_unsaved_title)) },
                    text = { Text(stringResource(R.string.dialog_unsaved_body)) },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showDiscardDialog = false
                                actions.onCancelEdit()
                            }
                        ) {
                            Text(stringResource(R.string.action_discard), color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDiscardDialog = false }) {
                            Text(stringResource(R.string.action_keep_editing))
                        }
                    }
                )
            }

            val lineCount = remember(uiState.text) { countLinesFast(uiState.text) }

            Scaffold(
                topBar = {
                    Column {
                        TopAppBar(
                            title = {
                                Text(
                                    text = stringResource(R.string.viewer_edit_title, uiState.title.bidiIsolate()),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = requestExitEdit) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.action_close_edit)
                                    )
                                }
                            },
                            actions = {
                                // 顶部仅保留复制与分享，格式化/压缩/保存统一放在下方编辑操作栏避免重复
                                IconButton(onClick = actions.onCopyAll) {
                                    Icon(FwIcons.ContentCopy, contentDescription = stringResource(R.string.action_copy))
                                }
                                IconButton(onClick = actions.onShare) {
                                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.action_share))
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
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = actions.onFormatEdit,
                                        enabled = !uiState.isSaving,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 40.dp)
                                    ) {
                                        Icon(FwIcons.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.action_format), fontSize = 12.sp, maxLines = 1)
                                    }

                                    FilledTonalButton(
                                        onClick = actions.onMinifyEdit,
                                        enabled = !uiState.isSaving,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 40.dp)
                                    ) {
                                        Icon(FwIcons.Compress, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.action_minify), fontSize = 12.sp, maxLines = 1)
                                    }
                                }

                                Button(
                                    onClick = actions.onSaveEdit,
                                    enabled = !uiState.isSaving,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(FwIcons.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_save), fontSize = 12.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                },
                modifier = modifier.fillMaxSize()
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                        .imePadding()
                ) {
                    OutlinedTextField(
                        value = uiState.text,
                        enabled = !uiState.isSaving,
                        onValueChange = actions.onEditTextChange,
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
                            text = pluralStringResource(
                                R.plurals.viewer_editor_stats,
                                lineCount,
                                lineCount,
                                uiState.text.length
                            ),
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
private fun PagedTextBody(
    uiState: TextViewerUiState.Ready,
    listState: LazyListState,
    pageCount: Int,
    matchSet: Set<Int>,
    wrapLines: Boolean,
    showLineNumbers: Boolean,
    loadPage: suspend (Int) -> List<String>
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val digits = maxOf(4, uiState.totalLines.toString().length)
    val gutterWidth = (digits * 9f * fontScale + 8f).dp

    if (wrapLines) {
        SelectionContainer {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(count = pageCount, key = { it }, contentType = { "page" }) { page ->
                    PagedTextItem(
                        page = page,
                        uiState = uiState,
                        matchSet = matchSet,
                        wrapLines = true,
                        showLineNumbers = showLineNumbers,
                        gutterWidth = gutterWidth,
                        loadPage = loadPage
                    )
                }
            }
        }
    } else {
        // wrapLines = false 时提供同步横向滚动容器，避免长行右侧被裁切不可见
        val horizontalScroll = rememberScrollState()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val contentWidth = maxOf(maxWidth, (2400f * fontScale).dp)
            SelectionContainer {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(horizontalScroll)
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .width(contentWidth)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        items(count = pageCount, key = { it }, contentType = { "page" }) { page ->
                            PagedTextItem(
                                page = page,
                                uiState = uiState,
                                matchSet = matchSet,
                                wrapLines = false,
                                showLineNumbers = showLineNumbers,
                                gutterWidth = gutterWidth,
                                loadPage = loadPage
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PagedTextItem(
    page: Int,
    uiState: TextViewerUiState.Ready,
    matchSet: Set<Int>,
    wrapLines: Boolean,
    showLineNumbers: Boolean,
    gutterWidth: Dp,
    loadPage: suspend (Int) -> List<String>
) {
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
            showLineNumbers = showLineNumbers,
            gutterWidth = gutterWidth
        )
    }
}

@Composable
private fun PageContent(
    page: Int,
    lines: List<String>,
    matchSet: Set<Int>,
    wrapLines: Boolean,
    showLineNumbers: Boolean,
    gutterWidth: Dp
) {
    // 绝不在容器上设置覆盖子节点文本的 contentDescription，保证 TalkBack 可逐行朗读真实文件内容
    Column(Modifier.fillMaxWidth()) {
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(gutterWidth)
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
private fun InfoBanner(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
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
                else -> {
                    val displayIndex = if (currentMatchIndex >= 0) {
                        (currentMatchIndex + 1).coerceAtMost(search.matchLines.size)
                    } else {
                        0
                    }
                    stringResource(R.string.search_match_position, displayIndex, search.totalMatches)
                }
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
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close_search))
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
            Column(Modifier.selectableGroup()) {
                val options: List<Pair<String?, String>> = buildList {
                    add(null to stringResource(R.string.encoding_auto))
                    TextViewerViewModel.CHARSET_OPTIONS.forEach { add(it to it) }
                }
                options.forEach { (name, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selected == name,
                                role = Role.RadioButton,
                                onClick = { onSelect(name) }
                            )
                            .padding(horizontal = 4.dp)
                    ) {
                        RadioButton(selected = selected == name, onClick = null)
                        Spacer(Modifier.width(8.dp))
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
