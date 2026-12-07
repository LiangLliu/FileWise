package com.lianglliu.filewise.feature.viewer.text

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.designsystem.components.FwBasicTextField
import com.lianglliu.filewise.core.designsystem.components.FwCardDivider
import com.lianglliu.filewise.core.designsystem.components.FwDisplayOptionsSheet
import com.lianglliu.filewise.core.designsystem.components.FwGroupedCard
import com.lianglliu.filewise.core.designsystem.components.FwStatusPill
import com.lianglliu.filewise.core.designsystem.components.FwStatusStrip
import com.lianglliu.filewise.core.designsystem.formatBytes
import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import com.lianglliu.filewise.core.designsystem.theme.FwSyntaxColors
import com.lianglliu.filewise.core.designsystem.theme.LocalFwSyntaxColors
import com.lianglliu.filewise.core.designsystem.theme.editorCodeTextStyle
import com.lianglliu.filewise.core.designsystem.theme.editorGutterTextStyle
import com.lianglliu.filewise.core.domain.highlight.LineSyntaxTokenizer
import com.lianglliu.filewise.core.domain.highlight.SyntaxLanguage
import com.lianglliu.filewise.core.model.Limits
import com.lianglliu.filewise.feature.viewer.common.GoToLineDialog
import com.lianglliu.filewise.feature.viewer.common.ViewerSearchTopBar
import com.lianglliu.filewise.feature.viewer.common.buildHighlightedLine
import com.lianglliu.filewise.feature.viewer.common.rememberSyntaxOutputTransformation
import com.lianglliu.filewise.feature.viewer.json.countLinesFast
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

data class TextViewerActions(
    val ensurePages: (Int) -> Unit = {},
    val onSearch: (query: String, ignoreCase: Boolean) -> Unit = { _, _ -> },
    val onClearSearch: () -> Unit = {},
    val onCharsetChange: (String?) -> Unit = {},
    val onStartEdit: () -> Unit = {},
    val onCancelEdit: () -> Unit = {},
    val onEditTextChange: (String) -> Unit = {},
    val onSaveEdit: () -> Unit = {},
    val onSaveAs: () -> Unit = {},
    val onFormatEdit: () -> Unit = {},
    val onMinifyEdit: () -> Unit = {},
    val onFormatReady: () -> Unit = {},
    val onMinifyReady: () -> Unit = {},
    val onToggleSpecialMode: (Boolean) -> Unit = {},
    val onCopyAll: () -> Unit = {},
    val onCopySnippet: (String) -> Unit = {},
    val onShare: () -> Unit = {},
    val onSetEditorFontSizeSp: (Int) -> Unit = {},
    val onSetWrapLines: (Boolean) -> Unit = {},
    val onSetShowLineNumbers: (Boolean) -> Unit = {},
    val onBack: () -> Unit = {}
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextViewerScreen(
    uiState: TextViewerUiState,
    actions: TextViewerActions,
    modifier: Modifier = Modifier,
    loadedPages: Map<Int, List<String>> = emptyMap(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    editorFontSizeSp: Int = 13,
    wrapLines: Boolean = true,
    showLineNumbers: Boolean = true
) {
    val listState = rememberLazyListState()
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var caseSensitive by rememberSaveable { mutableStateOf(false) }
    var showEncodingSheet by rememberSaveable { mutableStateOf(false) }
    var showDisplaySheet by rememberSaveable { mutableStateOf(false) }
    var showGoToLineDialog by rememberSaveable { mutableStateOf(false) }

    when (uiState) {
        is TextViewerUiState.Loading -> CenterBox { CircularProgressIndicator() }

        is TextViewerUiState.Indexing -> {
            val percent = if (uiState.totalBytes > 0) {
                ((uiState.indexedBytes * 100) / uiState.totalBytes).toInt().coerceIn(0, 100)
            } else null
            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                uiState.title.bidiIsolate(),
                                style = MaterialTheme.typography.titleMedium,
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
            var csvRowCount by remember { mutableIntStateOf(0) }
            var csvColCount by remember { mutableIntStateOf(0) }
            val scope = rememberCoroutineScope()

            val matchLines = (uiState.search as? SearchState.Results)?.matchLines.orEmpty()
            val matchSet = remember(matchLines) { matchLines.toSet() }
            var currentMatch by remember(matchLines) { mutableIntStateOf(if (matchLines.isNotEmpty()) 0 else -1) }
            val activeMatchLine = if (currentMatch in matchLines.indices) matchLines[currentMatch] else -1

            LaunchedEffect(query, caseSensitive, searchActive) {
                if (!searchActive) return@LaunchedEffect
                if (query.isBlank()) {
                    actions.onClearSearch()
                } else {
                    delay(Limits.SEARCH_DEBOUNCE_MS)
                    actions.onSearch(query, !caseSensitive)
                }
            }

            // 首次搜索出结果时自动滚动到第一条命中行
            LaunchedEffect(matchLines) {
                if (matchLines.isNotEmpty()) {
                    val firstLine = matchLines.first()
                    actions.ensurePages(firstLine / TextViewerViewModel.PAGE_LINES)
                    listState.scrollToItem(firstLine)
                }
            }

            BackHandler(enabled = searchActive) {
                query = ""
                currentMatch = -1
                actions.onClearSearch()
                searchActive = false
            }

            fun jumpToLine(lineZeroBased: Int) {
                if (uiState.totalLines <= 0) return
                val clamped = lineZeroBased.coerceIn(0, uiState.totalLines - 1)
                if (uiState.isSpecialModeActive) {
                    actions.onToggleSpecialMode(false)
                }
                actions.ensurePages(clamped / TextViewerViewModel.PAGE_LINES)
                scope.launch {
                    listState.scrollToItem(clamped)
                }
            }

            fun jumpToMatch(index: Int) {
                if (matchLines.isEmpty()) return
                currentMatch = ((index % matchLines.size) + matchLines.size) % matchLines.size
                jumpToLine(matchLines[currentMatch])
            }

            val currentVisibleLine by remember {
                derivedStateOf { (listState.firstVisibleItemIndex + 1).coerceAtLeast(1) }
            }
            val currentPage by remember {
                derivedStateOf { listState.firstVisibleItemIndex / TextViewerViewModel.PAGE_LINES }
            }
            LaunchedEffect(currentPage, uiState.revision) {
                actions.ensurePages(currentPage)
            }

            val extBadge = remember(uiState.title) {
                uiState.title.substringAfterLast('.', "")
                    .takeIf { it.isNotBlank() && it.length <= 8 && uiState.title.contains('.') }
                    ?.uppercase(Locale.ROOT)
                    ?: "TEXT"
            }
            val subtitleText = remember(extBadge, uiState.totalBytes) {
                if (uiState.totalBytes > 0L) "$extBadge · ${formatBytes(uiState.totalBytes)}" else extBadge
            }
            val syntaxLanguage = uiState.syntaxLanguage
            val committedSearchQuery = (uiState.search as? SearchState.Results)?.query.orEmpty()

            val searchStatusLabel = when (val s = uiState.search) {
                is SearchState.Searching -> stringResource(R.string.search_scanning)
                is SearchState.Results -> when {
                    s.matchLines.isEmpty() -> stringResource(R.string.search_no_matches)
                    else -> {
                        val pos = if (currentMatch >= 0) (currentMatch + 1).coerceAtMost(s.matchLines.size) else 0
                        "$pos/${s.matchLines.size}"
                    }
                }
                SearchState.Idle -> ""
            }

            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    if (searchActive) {
                        ViewerSearchTopBar(
                            query = query,
                            statusLabel = searchStatusLabel,
                            hasMatches = matchLines.isNotEmpty(),
                            caseSensitive = caseSensitive,
                            onQueryChange = {
                                query = it
                                currentMatch = -1
                            },
                            onToggleCaseSensitive = { caseSensitive = !caseSensitive },
                            onPrev = { jumpToMatch(currentMatch - 1) },
                            onNext = { jumpToMatch(currentMatch + 1) },
                            onClose = {
                                query = ""
                                currentMatch = -1
                                actions.onClearSearch()
                                searchActive = false
                            }
                        )
                    } else {
                        TopAppBar(
                            title = {
                                Column {
                                    Text(
                                        text = uiState.title.bidiIsolate(),
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = subtitleText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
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
                                IconButton(onClick = { searchActive = true }) {
                                    Icon(Icons.Default.Search, contentDescription = stringResource(R.string.action_search))
                                }
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more))
                                    }
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                        if (uiState.canEdit) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.action_edit)) },
                                                leadingIcon = { Icon(Icons.Default.Edit, null, Modifier.size(18.dp)) },
                                                onClick = {
                                                    menuOpen = false
                                                    actions.onStartEdit()
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_copy)) },
                                            leadingIcon = { Icon(FwIcons.ContentCopy, null, Modifier.size(18.dp)) },
                                            onClick = {
                                                menuOpen = false
                                                actions.onCopyAll()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_share)) },
                                            leadingIcon = { Icon(Icons.Default.Share, null, Modifier.size(18.dp)) },
                                            onClick = {
                                                menuOpen = false
                                                actions.onShare()
                                            }
                                        )
                                        if (uiState.canEdit) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.action_save_as)) },
                                                leadingIcon = { Icon(FwIcons.SaveAs, null, Modifier.size(18.dp)) },
                                                onClick = {
                                                    menuOpen = false
                                                    actions.onSaveAs()
                                                }
                                            )
                                        }
                                        if (uiState.totalLines > 1) {
                                            HorizontalDivider()
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.action_go_to_line)) },
                                                leadingIcon = { Icon(FwIcons.SubdirectoryArrowRight, null, Modifier.size(18.dp)) },
                                                onClick = {
                                                    menuOpen = false
                                                    showGoToLineDialog = true
                                                }
                                            )
                                        }
                                        if (uiState.canEdit && uiState.isFormattable && !uiState.isSpecialModeActive) {
                                            HorizontalDivider()
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.action_format)) },
                                                leadingIcon = { Icon(FwIcons.AutoFixHigh, null, Modifier.size(18.dp)) },
                                                onClick = {
                                                    menuOpen = false
                                                    actions.onFormatReady()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.action_minify)) },
                                                leadingIcon = { Icon(FwIcons.Compress, null, Modifier.size(18.dp)) },
                                                onClick = {
                                                    menuOpen = false
                                                    actions.onMinifyReady()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        )
                    }
                },
                bottomBar = {
                    FwStatusStrip {
                        if (uiState.specialViewMode != SpecialViewMode.NONE) {
                            SingleChoiceSegmentedButtonRow {
                                SegmentedButton(
                                    selected = uiState.isSpecialModeActive,
                                    enabled = !uiState.previewTooLarge,
                                    onClick = { actions.onToggleSpecialMode(true) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                    icon = {},
                                    label = {
                                        val isMd = uiState.specialViewMode == SpecialViewMode.MARKDOWN
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                if (isMd) FwIcons.Visibility else FwIcons.TableChart,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = stringResource(if (isMd) R.string.viewer_mode_preview else R.string.viewer_mode_table),
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                )
                                SegmentedButton(
                                    selected = !uiState.isSpecialModeActive,
                                    onClick = { actions.onToggleSpecialMode(false) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                    icon = {},
                                    label = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(FwIcons.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Text(
                                                text = stringResource(R.string.viewer_mode_source),
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (uiState.specialViewMode == SpecialViewMode.CSV && uiState.isSpecialModeActive && csvColCount > 0) {
                                    val rowsLabel = pluralStringResource(R.plurals.viewer_status_csv_rows, csvRowCount, csvRowCount)
                                    val colsLabel = pluralStringResource(R.plurals.viewer_status_csv_cols, csvColCount, csvColCount)
                                    Text(
                                        text = stringResource(R.string.viewer_status_csv_dims_format, rowsLabel, colsLabel),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                } else if (!uiState.isSpecialModeActive && uiState.supportsEncodingSwitch) {
                                    FwStatusPill(
                                        label = uiState.charsetName,
                                        contentDescription = stringResource(R.string.action_change_encoding),
                                        onClick = { showEncodingSheet = true }
                                    )
                                }
                                FwStatusPill(
                                    label = "Aa",
                                    contentDescription = stringResource(R.string.action_display_options),
                                    onClick = { showDisplaySheet = true }
                                )
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (uiState.supportsEncodingSwitch) {
                                    FwStatusPill(
                                        label = uiState.charsetName,
                                        contentDescription = stringResource(R.string.action_change_encoding),
                                        onClick = { showEncodingSheet = true }
                                    )
                                }
                                if (uiState.totalLines > 0) {
                                    FwStatusPill(
                                        label = stringResource(
                                            R.string.viewer_status_line,
                                            currentVisibleLine.coerceAtMost(uiState.totalLines),
                                            uiState.totalLines
                                        ),
                                        contentDescription = stringResource(R.string.action_go_to_line),
                                        onClick = { showGoToLineDialog = true }
                                    )
                                }
                            }
                            FwStatusPill(
                                label = "Aa",
                                contentDescription = stringResource(R.string.action_display_options),
                                onClick = { showDisplaySheet = true }
                            )
                        }
                    }
                },
                modifier = modifier.fillMaxSize()
            ) { innerPadding ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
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

                    if (uiState.specialViewMode != SpecialViewMode.NONE && uiState.isSpecialModeActive && uiState.previewContent == null) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    } else if (uiState.specialViewMode == SpecialViewMode.MARKDOWN && uiState.isSpecialModeActive && uiState.previewContent != null) {
                        MarkdownPreviewView(
                            markdownContent = uiState.previewContent,
                            editorFontSizeSp = editorFontSizeSp,
                            onCopyCode = actions.onCopySnippet,
                            modifier = Modifier.weight(1f)
                        )
                    } else if (uiState.specialViewMode == SpecialViewMode.CSV && uiState.isSpecialModeActive && uiState.previewContent != null) {
                        val isTsv = uiState.title.endsWith(".tsv", ignoreCase = true)
                        CsvTableView(
                            csvContent = uiState.previewContent,
                            delimiter = if (isTsv) '\t' else ',',
                            editorFontSizeSp = editorFontSizeSp,
                            onTableMeta = { r, c ->
                                csvRowCount = r
                                csvColCount = c
                            },
                            onCopyCell = actions.onCopySnippet,
                            modifier = Modifier.weight(1f)
                        )
                    } else if (uiState.totalLines == 0) {
                        CenterBox {
                            Text(
                                stringResource(R.string.viewer_empty_file),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        VirtualizedTextBody(
                            uiState = uiState,
                            loadedPages = loadedPages,
                            listState = listState,
                            syntaxLanguage = syntaxLanguage,
                            matchSet = matchSet,
                            activeMatchLine = activeMatchLine,
                            searchQuery = if (searchActive) committedSearchQuery else "",
                            caseSensitive = caseSensitive,
                            editorFontSizeSp = editorFontSizeSp,
                            wrapLines = wrapLines,
                            showLineNumbers = showLineNumbers,
                            ensurePages = actions.ensurePages,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (showEncodingSheet) {
                EncodingBottomSheet(
                    selected = if (uiState.isAutoCharset) null else uiState.charsetName,
                    onSelect = {
                        showEncodingSheet = false
                        actions.onCharsetChange(it)
                    },
                    onDismiss = { showEncodingSheet = false }
                )
            }

            if (showDisplaySheet) {
                FwDisplayOptionsSheet(
                    fontSizeSp = editorFontSizeSp,
                    onFontSizeChange = actions.onSetEditorFontSizeSp,
                    showWrapOption = !uiState.isSpecialModeActive,
                    wrapLines = wrapLines,
                    onWrapLinesChange = actions.onSetWrapLines,
                    showLineNumbersOption = !uiState.isSpecialModeActive,
                    showLineNumbers = showLineNumbers,
                    onShowLineNumbersChange = actions.onSetShowLineNumbers,
                    encodingLabel = if (uiState.supportsEncodingSwitch) uiState.charsetName else null,
                    onOpenEncoding = if (uiState.supportsEncodingSwitch) ({ showEncodingSheet = true }) else null,
                    jumpActionLabel = if (uiState.totalLines > 1) stringResource(R.string.action_go_to_line) else null,
                    onOpenJump = if (uiState.totalLines > 1) ({ showGoToLineDialog = true }) else null,
                    onDismiss = { showDisplaySheet = false }
                )
            }

            if (showGoToLineDialog && uiState.totalLines > 0) {
                GoToLineDialog(
                    totalLines = uiState.totalLines,
                    onJump = ::jumpToLine,
                    onDismiss = { showGoToLineDialog = false }
                )
            }
        }

        is TextViewerUiState.Editing -> {
            var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
            val requestExitEdit = {
                if (!uiState.isSaving) {
                    if (uiState.isDirty) showDiscardDialog = true else actions.onCancelEdit()
                }
            }

            BackHandler { requestExitEdit() }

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

            val editState = remember {
                TextFieldState(initialText = uiState.text, initialSelection = TextRange.Zero)
            }
            val latestOnEditChange by rememberUpdatedState(actions.onEditTextChange)
            val lastSyncedRevision = remember { intArrayOf(uiState.editRevision) }
            val lastSyncedText = remember { arrayOf(uiState.text) }

            LaunchedEffect(uiState.editRevision) {
                if (uiState.editRevision != lastSyncedRevision[0]) {
                    lastSyncedRevision[0] = uiState.editRevision
                    lastSyncedText[0] = uiState.text
                    if (editState.text.toString() != uiState.text) {
                        editState.setTextAndPlaceCursorAtEnd(uiState.text)
                    }
                }
            }

            LaunchedEffect(editState) {
                snapshotFlow { editState.text.toString() }
                    .collect { current ->
                        if (current != lastSyncedText[0]) {
                            lastSyncedText[0] = current
                            latestOnEditChange(current)
                        }
                    }
            }

            val currentText = editState.text
            val lineCount = remember(currentText) { countLinesFast(currentText) }
            val editorScroll = rememberScrollState()

            Scaffold(
                contentWindowInsets = WindowInsets.statusBars,
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.imePadding().navigationBarsPadding()
                    )
                },
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = stringResource(R.string.viewer_edit_title, uiState.title.bidiIsolate()) +
                                    if (uiState.isDirty) " •" else "",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = requestExitEdit, enabled = !uiState.isSaving) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.action_close_edit)
                                )
                            }
                        },
                        actions = {
                            Button(
                                onClick = actions.onSaveEdit,
                                enabled = !uiState.isSaving,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .heightIn(min = 38.dp)
                            ) {
                                if (uiState.isSaving) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(FwIcons.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_save), style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    )
                },
                modifier = modifier.fillMaxSize()
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        val extLanguage = remember(uiState.title) {
                            LineSyntaxTokenizer.detectLanguage(uiState.title)
                        }
                        val sniffKey = if (extLanguage == SyntaxLanguage.PLAIN) {
                            currentText.subSequence(0, minOf(currentText.length, 160)).toString()
                        } else ""
                        val editLanguage = remember(extLanguage, sniffKey) {
                            if (extLanguage != SyntaxLanguage.PLAIN) extLanguage
                            else LineSyntaxTokenizer.detectLanguage(uiState.title, sniffKey)
                        }
                        val editHighlighter = rememberSyntaxOutputTransformation(
                            language = editLanguage,
                            syntaxColors = LocalFwSyntaxColors.current
                        )
                        FwBasicTextField(
                            state = editState,
                            enabled = !uiState.isSaving,
                            textStyle = editorCodeTextStyle(editorFontSizeSp).copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            outputTransformation = editHighlighter,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(editorScroll)
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }

                    // 吸附在软键盘/导航栏上方的编辑工具栏
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                        ) {
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (uiState.isFormattable) {
                                        FilledTonalButton(
                                            onClick = actions.onFormatEdit,
                                            enabled = !uiState.isSaving,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.heightIn(min = 36.dp)
                                        ) {
                                            Icon(FwIcons.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(stringResource(R.string.action_format), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                        }
                                        FilledTonalButton(
                                            onClick = actions.onMinifyEdit,
                                            enabled = !uiState.isSaving,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.heightIn(min = 36.dp)
                                        ) {
                                            Icon(FwIcons.Compress, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(stringResource(R.string.action_minify), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                        }
                                    }
                                    IconButton(
                                        onClick = actions.onSaveAs,
                                        enabled = !uiState.isSaving
                                    ) {
                                        Icon(
                                            FwIcons.SaveAs,
                                            contentDescription = stringResource(R.string.action_save_as),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                val linesText = pluralStringResource(R.plurals.viewer_editor_lines, lineCount, lineCount)
                                val charsText = pluralStringResource(R.plurals.viewer_editor_chars, currentText.length, currentText.length)
                                Text(
                                    text = stringResource(R.string.viewer_editor_stats_format, linesText, charsText),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Error 态由宿主 ViewerUriHost 通过 FwErrorScaffold 统一渲染
        is TextViewerUiState.Error -> Unit
    }
}

/**
 * 按行虚拟化流式正文：LazyColumn 直接索引 0..totalLines-1，
 * 数据仍由 512 行 LRU 分页缓存（上限 9 页）按需供给，
 * 使「跳转到行」与「搜索跳转」在自动换行与大字号下均实现 100% 像素级精确命中。
 */
@Composable
private fun VirtualizedTextBody(
    uiState: TextViewerUiState.Ready,
    loadedPages: Map<Int, List<String>>,
    listState: LazyListState,
    syntaxLanguage: SyntaxLanguage,
    matchSet: Set<Int>,
    activeMatchLine: Int,
    searchQuery: String,
    caseSensitive: Boolean,
    editorFontSizeSp: Int,
    wrapLines: Boolean,
    showLineNumbers: Boolean,
    ensurePages: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val digits = maxOf(4, uiState.totalLines.toString().length)
    val gutterWidth = (digits * (editorFontSizeSp * 0.65f) * fontScale + 8f).dp
    val syntaxColors = LocalFwSyntaxColors.current
    val placeholderHeight = (editorFontSizeSp * 1.55f * fontScale + 3f).dp

    // 单一派生列表驱动缺失页预取，消除每行 LaunchedEffect 的协程风暴
    val visibleMissingPages by remember(loadedPages) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo
                .map { it.index / TextViewerViewModel.PAGE_LINES }
                .distinct()
                .filter { it !in loadedPages }
        }
    }
    LaunchedEffect(visibleMissingPages, uiState.revision) {
        visibleMissingPages.forEach { pageIdx -> ensurePages(pageIdx) }
    }

    if (wrapLines) {
        SelectionContainer {
            LazyColumn(
                state = listState,
                modifier = modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentPadding = PaddingValues(vertical = 6.dp)
            ) {
                items(count = uiState.totalLines, key = { it }, contentType = { "line" }) { lineIndex ->
                    val pageIdx = lineIndex / TextViewerViewModel.PAGE_LINES
                    val page = loadedPages[pageIdx]
                    if (page == null) {
                        Box(Modifier.fillMaxWidth().height(placeholderHeight))
                    } else {
                        val lineText = page.getOrElse(lineIndex % TextViewerViewModel.PAGE_LINES) { "" }
                        TextLineRow(
                            lineNumber = lineIndex + 1,
                            line = lineText,
                            syntaxLanguage = syntaxLanguage,
                            syntaxColors = syntaxColors,
                            searchQuery = searchQuery,
                            caseSensitive = caseSensitive,
                            isMatched = lineIndex in matchSet,
                            isActiveMatch = lineIndex == activeMatchLine,
                            editorFontSizeSp = editorFontSizeSp,
                            wrapLines = true,
                            showLineNumbers = showLineNumbers,
                            gutterWidth = gutterWidth
                        )
                    }
                }
            }
        }
    } else {
        val horizontalScroll = rememberScrollState()
        val maxLoadedLineChars = remember(loadedPages) {
            var maxLen = 0
            for (lines in loadedPages.values) {
                for (line in lines) {
                    if (line.length > maxLen) maxLen = line.length
                }
            }
            maxLen
        }
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        ) {
            val estimatedWidth = ((maxLoadedLineChars * (editorFontSizeSp * 0.65f) * fontScale).dp + gutterWidth + 48.dp)
                .coerceAtMost((12000f * fontScale).dp)
            val contentWidth = maxOf(maxWidth, estimatedWidth)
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
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        items(count = uiState.totalLines, key = { it }, contentType = { "line" }) { lineIndex ->
                            val pageIdx = lineIndex / TextViewerViewModel.PAGE_LINES
                            val page = loadedPages[pageIdx]
                            if (page == null) {
                                Box(Modifier.fillMaxWidth().height(placeholderHeight))
                            } else {
                                val lineText = page.getOrElse(lineIndex % TextViewerViewModel.PAGE_LINES) { "" }
                                TextLineRow(
                                    lineNumber = lineIndex + 1,
                                    line = lineText,
                                    syntaxLanguage = syntaxLanguage,
                                    syntaxColors = syntaxColors,
                                    searchQuery = searchQuery,
                                    caseSensitive = caseSensitive,
                                    isMatched = lineIndex in matchSet,
                                    isActiveMatch = lineIndex == activeMatchLine,
                                    editorFontSizeSp = editorFontSizeSp,
                                    wrapLines = false,
                                    showLineNumbers = showLineNumbers,
                                    gutterWidth = gutterWidth
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextLineRow(
    lineNumber: Int,
    line: String,
    syntaxLanguage: SyntaxLanguage,
    syntaxColors: FwSyntaxColors,
    searchQuery: String,
    caseSensitive: Boolean,
    isMatched: Boolean,
    isActiveMatch: Boolean,
    editorFontSizeSp: Int,
    wrapLines: Boolean,
    showLineNumbers: Boolean,
    gutterWidth: Dp
) {
    val highlighted = remember(line, syntaxLanguage, syntaxColors, searchQuery, caseSensitive, isActiveMatch) {
        buildHighlightedLine(
            line = line,
            language = syntaxLanguage,
            syntaxColors = syntaxColors,
            searchQuery = searchQuery,
            caseSensitive = caseSensitive,
            isActiveMatchLine = isActiveMatch
        )
    }
    val rowBg = when {
        isActiveMatch -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        isMatched -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f)
        else -> Color.Transparent
    }

    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .padding(vertical = 1.5.dp, horizontal = 12.dp)
    ) {
        if (showLineNumbers) {
            Text(
                text = lineNumber.toString(),
                style = editorGutterTextStyle(editorFontSizeSp),
                textAlign = TextAlign.End,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.width(gutterWidth)
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = highlighted,
            style = editorCodeTextStyle(editorFontSizeSp),
            softWrap = wrapLines,
            color = MaterialTheme.colorScheme.onSurface
        )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EncodingBottomSheet(
    selected: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 600.dp,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = stringResource(R.string.action_change_encoding),
                style = MaterialTheme.typography.titleMedium
            )
            FwGroupedCard {
                Column(Modifier.selectableGroup()) {
                    val options: List<Pair<String?, String>> = buildList {
                        add(null to stringResource(R.string.encoding_auto))
                        TextViewerViewModel.CHARSET_OPTIONS.forEach { add(it to it) }
                    }
                    options.forEachIndexed { index, (name, label) ->
                        if (index > 0) FwCardDivider(insetStart = false)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .selectable(
                                    selected = selected == name,
                                    role = Role.RadioButton,
                                    onClick = {
                                        scope.launch {
                                            try {
                                                sheetState.hide()
                                            } catch (e: kotlinx.coroutines.CancellationException) {
                                                throw e
                                            } catch (_: Throwable) {
                                            }
                                            onSelect(name)
                                        }
                                    }
                                )
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            RadioButton(selected = selected == name, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CenterBox(content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content)
}
