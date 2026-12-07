package com.lianglliu.filewise.feature.viewer.json

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.designsystem.bodyText
import com.lianglliu.filewise.core.designsystem.components.FwBasicTextField
import com.lianglliu.filewise.core.designsystem.components.FwDisplayOptionsSheet
import com.lianglliu.filewise.core.designsystem.components.FwGroupedCard
import com.lianglliu.filewise.core.designsystem.components.FwStatusPill
import com.lianglliu.filewise.core.designsystem.components.FwStatusStrip
import com.lianglliu.filewise.core.designsystem.formatBytes
import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import com.lianglliu.filewise.core.designsystem.theme.LocalFwSyntaxColors
import com.lianglliu.filewise.core.designsystem.theme.editorCodeTextStyle
import com.lianglliu.filewise.core.designsystem.theme.editorGutterTextStyle
import com.lianglliu.filewise.core.domain.highlight.SyntaxLanguage
import com.lianglliu.filewise.core.domain.json.JsonNodeType
import com.lianglliu.filewise.core.domain.json.JsonRowItem
import com.lianglliu.filewise.core.model.Limits
import com.lianglliu.filewise.feature.viewer.common.ViewerSearchTopBar
import com.lianglliu.filewise.feature.viewer.common.buildHighlightedLine
import com.lianglliu.filewise.feature.viewer.common.buildSearchHighlightedText
import com.lianglliu.filewise.feature.viewer.common.rememberSyntaxOutputTransformation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SAFE_IPC_TEXT_MAX_BYTES = 256 * 1024
private const val MAX_VISUAL_INDENT_DEPTH = 16

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JsonViewerScreen(
    title: String,
    rawJson: String,
    rows: List<JsonRowItem>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    rawLines: List<String> = emptyList(),
    rawByteSize: Long = rawJson.length.toLong(),
    editRevision: Int = 0,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    isTreeMode: Boolean = true,
    onSetTreeMode: (Boolean) -> Unit = {},
    isEditing: Boolean = false,
    isSaving: Boolean = false,
    isDirty: Boolean = false,
    canEdit: Boolean = true,
    canPrettyFormat: Boolean = true,
    editError: FwError? = null,
    editorFontSizeSp: Int = 13,
    wrapLines: Boolean = true,
    showLineNumbers: Boolean = true,
    onSetEditorFontSizeSp: (Int) -> Unit = {},
    onSetWrapLines: (Boolean) -> Unit = {},
    onSetShowLineNumbers: (Boolean) -> Unit = {},
    searchQuery: String = "",
    searchCaseSensitive: Boolean = false,
    matchNodeIds: List<Int> = emptyList(),
    matchRawLines: List<Int> = emptyList(),
    currentMatchIndex: Int = -1,
    inspectedNode: JsonNodeDetails? = null,
    onSearch: (query: String, caseSensitive: Boolean) -> Unit = { _, _ -> },
    onClearSearch: () -> Unit = {},
    onJumpToMatch: (Int) -> Unit = {},
    onInspectNode: (Int) -> Unit = {},
    onDismissInspector: () -> Unit = {},
    onToggleEdit: (Boolean) -> Unit = {},
    onDiscardEdit: () -> Unit = {},
    onDismissEditError: () -> Unit = {},
    onTextChange: (String) -> Unit = {},
    onSave: () -> Unit = {},
    onSaveAs: () -> Unit = {},
    onViewAsText: (() -> Unit)? = null,
    onToggleNode: (Int) -> Unit = {},
    onExpandAll: () -> Unit = {},
    onCollapseAll: () -> Unit = {},
    onFormat: () -> Unit = {},
    onMinify: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardManager = remember(context) { context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager }
    val copiedMsg = stringResource(R.string.toast_copied)
    val copyTooLargeMsg = stringResource(R.string.toast_content_too_large_copy, formatBytes(SAFE_IPC_TEXT_MAX_BYTES.toLong()))
    val shareTooLargeMsg = stringResource(R.string.toast_content_too_large_share, formatBytes(SAFE_IPC_TEXT_MAX_BYTES.toLong()))

    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    var showDisplaySheet by rememberSaveable { mutableStateOf(false) }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var queryInput by rememberSaveable { mutableStateOf(searchQuery) }
    var caseSensitive by rememberSaveable { mutableStateOf(searchCaseSensitive) }
    var menuExpanded by remember { mutableStateOf(false) }

    val treeListState = rememberLazyListState()
    val rawListState = rememberLazyListState()

    fun showSnackbar(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    fun copyString(label: String, content: String) {
        if (content.length.toLong() * 2L > SAFE_IPC_TEXT_MAX_BYTES) {
            showSnackbar(copyTooLargeMsg)
            return
        }
        val ok = runCatching {
            clipboardManager?.setPrimaryClip(ClipData.newPlainText(label, content))
        }.isSuccess
        showSnackbar(if (ok) copiedMsg else copyTooLargeMsg)
    }

    val shareAction: () -> Unit = {
        if (rawJson.length.toLong() * 2L > SAFE_IPC_TEXT_MAX_BYTES) {
            showSnackbar(shareTooLargeMsg)
        } else {
            val ok = runCatching {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    putExtra(Intent.EXTRA_TEXT, rawJson)
                    type = "application/json"
                }
                context.startActivity(Intent.createChooser(sendIntent, title))
            }.isSuccess
            if (!ok) showSnackbar(shareTooLargeMsg)
        }
    }

    val requestExitEdit = {
        if (!isSaving) {
            if (isDirty) showDiscardDialog = true else onToggleEdit(false)
        }
    }

    // 搜索防抖
    LaunchedEffect(queryInput, caseSensitive, searchActive) {
        if (!searchActive) return@LaunchedEffect
        if (queryInput.isBlank()) {
            onClearSearch()
        } else {
            delay(Limits.SEARCH_DEBOUNCE_MS)
            onSearch(queryInput, caseSensitive)
        }
    }

    // 搜索命中自动滚动定位
    val activeNodeId = if (isTreeMode && currentMatchIndex in matchNodeIds.indices) {
        matchNodeIds[currentMatchIndex]
    } else -1
    val activeRawLine = if (!isTreeMode && currentMatchIndex in matchRawLines.indices) {
        matchRawLines[currentMatchIndex]
    } else -1

    val latestRows by rememberUpdatedState(rows)
    LaunchedEffect(activeNodeId, currentMatchIndex, searchQuery, isTreeMode) {
        if (isTreeMode && activeNodeId >= 0) {
            val rowIdx = latestRows.indexOfFirst { it.nodeId == activeNodeId }
            if (rowIdx >= 0) treeListState.animateScrollToItem(rowIdx)
        }
    }

    LaunchedEffect(activeRawLine, currentMatchIndex, searchQuery, isTreeMode) {
        if (!isTreeMode && activeRawLine >= 0) {
            rawListState.animateScrollToItem(activeRawLine)
        }
    }

    BackHandler(enabled = searchActive && !isEditing) {
        searchActive = false
        queryInput = ""
        onClearSearch()
    }

    BackHandler(enabled = isEditing) {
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
                        onDiscardEdit()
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

    if (showDisplaySheet) {
        FwDisplayOptionsSheet(
            fontSizeSp = editorFontSizeSp,
            onFontSizeChange = onSetEditorFontSizeSp,
            showWrapOption = !isTreeMode,
            wrapLines = wrapLines,
            onWrapLinesChange = onSetWrapLines,
            showLineNumbersOption = !isTreeMode,
            showLineNumbers = showLineNumbers,
            onShowLineNumbersChange = onSetShowLineNumbers,
            onDismiss = { showDisplaySheet = false }
        )
    }

    if (inspectedNode != null) {
        JsonNodeInspectorSheet(
            details = inspectedNode,
            onCopyPath = {
                copyString("JSONPath", inspectedNode.jsonPath)
                onDismissInspector()
            },
            onCopyKey = {
                inspectedNode.key?.let { copyString("JSON Key", it) }
                onDismissInspector()
            },
            onCopyValue = {
                copyString("JSON Value", inspectedNode.rawCopyValue)
                onDismissInspector()
            },
            onDismiss = onDismissInspector
        )
    }

    val activeMatchCount = if (isTreeMode) matchNodeIds.size else matchRawLines.size
    val searchStatusLabel = when {
        queryInput.isBlank() -> ""
        activeMatchCount == 0 -> stringResource(R.string.search_no_matches)
        else -> "${(currentMatchIndex + 1).coerceIn(1, activeMatchCount)}/$activeMatchCount"
    }

    Scaffold(
        contentWindowInsets = if (isEditing) WindowInsets.statusBars else WindowInsets.statusBars.union(WindowInsets.navigationBars),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = if (isEditing) Modifier.imePadding().navigationBarsPadding() else Modifier
            )
        },
        topBar = {
            when {
                isEditing -> {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = requestExitEdit, enabled = !isSaving) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.action_close_edit)
                                )
                            }
                        },
                        title = {
                            Text(
                                text = stringResource(R.string.viewer_edit_title, title.bidiIsolate()) +
                                    if (isDirty) " •" else "",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        actions = {
                            Button(
                                onClick = onSave,
                                enabled = !isSaving,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .heightIn(min = 38.dp)
                            ) {
                                if (isSaving) {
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
                }
                searchActive -> {
                    ViewerSearchTopBar(
                        query = queryInput,
                        statusLabel = searchStatusLabel,
                        hasMatches = activeMatchCount > 0,
                        caseSensitive = caseSensitive,
                        onQueryChange = { queryInput = it },
                        onToggleCaseSensitive = { caseSensitive = !caseSensitive },
                        onPrev = { onJumpToMatch(currentMatchIndex - 1) },
                        onNext = { onJumpToMatch(currentMatchIndex + 1) },
                        onClose = {
                            searchActive = false
                            queryInput = ""
                            onClearSearch()
                        }
                    )
                }
                else -> {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back)
                                )
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = title.bidiIsolate() + if (isDirty) " •" else "",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "JSON · ${formatBytes(rawByteSize)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = { searchActive = true }) {
                                Icon(Icons.Default.Search, contentDescription = stringResource(R.string.action_search))
                            }
                            Box {
                                IconButton(onClick = { menuExpanded = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more))
                                }
                                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                    if (canEdit) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_edit)) },
                                            leadingIcon = { Icon(Icons.Default.Edit, null, Modifier.size(18.dp)) },
                                            onClick = {
                                                menuExpanded = false
                                                onToggleEdit(true)
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_copy)) },
                                        leadingIcon = { Icon(FwIcons.ContentCopy, null, Modifier.size(18.dp)) },
                                        onClick = {
                                            menuExpanded = false
                                            copyString("JSON", rawJson)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_share)) },
                                        leadingIcon = { Icon(Icons.Default.Share, null, Modifier.size(18.dp)) },
                                        onClick = {
                                            menuExpanded = false
                                            shareAction()
                                        }
                                    )
                                    if (canEdit && isDirty) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_save)) },
                                            leadingIcon = { Icon(FwIcons.Save, null, Modifier.size(18.dp)) },
                                            onClick = {
                                                menuExpanded = false
                                                onSave()
                                            }
                                        )
                                    }
                                    if (canEdit) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_save_as)) },
                                            leadingIcon = { Icon(FwIcons.SaveAs, null, Modifier.size(18.dp)) },
                                            onClick = {
                                                menuExpanded = false
                                                onSaveAs()
                                            }
                                        )
                                    }
                                    if (canPrettyFormat) {
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_format)) },
                                            leadingIcon = { Icon(FwIcons.AutoFixHigh, null, Modifier.size(18.dp)) },
                                            onClick = {
                                                menuExpanded = false
                                                onFormat()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_minify)) },
                                            leadingIcon = { Icon(FwIcons.Compress, null, Modifier.size(18.dp)) },
                                            onClick = {
                                                menuExpanded = false
                                                onMinify()
                                            }
                                        )
                                    }
                                    if (onViewAsText != null) {
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_open_as_text)) },
                                            leadingIcon = { Icon(FwIcons.Description, null, Modifier.size(18.dp)) },
                                            onClick = {
                                                menuExpanded = false
                                                onViewAsText()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
            }
        },
        bottomBar = {
            if (!isEditing) {
                FwStatusStrip {
                    SingleChoiceSegmentedButtonRow {
                        SegmentedButton(
                            selected = isTreeMode,
                            onClick = { onSetTreeMode(true) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            icon = {},
                            label = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(FwIcons.AccountTree, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(stringResource(R.string.viewer_mode_tree), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            }
                        )
                        SegmentedButton(
                            selected = !isTreeMode,
                            onClick = { onSetTreeMode(false) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            icon = {},
                            label = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(FwIcons.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(stringResource(R.string.viewer_mode_raw), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            }
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isTreeMode) {
                            IconButton(onClick = onExpandAll) {
                                Icon(FwIcons.UnfoldMore, contentDescription = stringResource(R.string.action_expand), modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = onCollapseAll) {
                                Icon(FwIcons.UnfoldLess, contentDescription = stringResource(R.string.action_collapse), modifier = Modifier.size(20.dp))
                            }
                        } else if (canPrettyFormat) {
                            IconButton(onClick = onFormat) {
                                Icon(FwIcons.AutoFixHigh, contentDescription = stringResource(R.string.action_format), modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = onMinify) {
                                Icon(FwIcons.Compress, contentDescription = stringResource(R.string.action_minify), modifier = Modifier.size(20.dp))
                            }
                        }
                        FwStatusPill(
                            label = "Aa",
                            contentDescription = stringResource(R.string.action_display_options),
                            onClick = { showDisplaySheet = true }
                        )
                    }
                }
            }
        },
        modifier = modifier
    ) { innerPadding ->
        if (isEditing) {
            val editState = remember {
                TextFieldState(initialText = rawJson, initialSelection = TextRange.Zero)
            }
            val latestOnTextChange by rememberUpdatedState(onTextChange)
            val lastSyncedRevision = remember { intArrayOf(editRevision) }
            val lastSyncedText = remember { arrayOf(rawJson) }

            LaunchedEffect(editRevision) {
                if (editRevision != lastSyncedRevision[0]) {
                    lastSyncedRevision[0] = editRevision
                    lastSyncedText[0] = rawJson
                    if (editState.text.toString() != rawJson) {
                        editState.setTextAndPlaceCursorAtEnd(rawJson)
                    }
                }
            }

            LaunchedEffect(editState) {
                snapshotFlow { editState.text.toString() }
                    .collect { current ->
                        if (current != lastSyncedText[0]) {
                            lastSyncedText[0] = current
                            latestOnTextChange(current)
                        }
                    }
            }

            val currentText = editState.text
            val lineCount = remember(currentText) { countLinesFast(currentText) }
            val editorScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (editError != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = editError.bodyText().asString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onDismissEditError) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.action_dismiss),
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val editHighlighter = rememberSyntaxOutputTransformation(
                        language = SyntaxLanguage.JSON,
                        syntaxColors = LocalFwSyntaxColors.current
                    )
                    FwBasicTextField(
                        state = editState,
                        enabled = !isSaving,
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

                // 吸附在软键盘/导航栏上方的编辑工具栏（背景延展至导航栏底部无断层）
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
                                FilledTonalButton(
                                    onClick = onFormat,
                                    enabled = !isSaving && canPrettyFormat,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 36.dp)
                                ) {
                                    Icon(FwIcons.AutoFixHigh, null, Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_format), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                                FilledTonalButton(
                                    onClick = onMinify,
                                    enabled = !isSaving && canPrettyFormat,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 36.dp)
                                ) {
                                    Icon(FwIcons.Compress, null, Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_minify), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                                IconButton(
                                    onClick = onSaveAs,
                                    enabled = !isSaving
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
        } else if (isTreeMode) {
            val matchNodeSet = remember(matchNodeIds) { matchNodeIds.toSet() }
            LazyColumn(
                state = treeListState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) {
                items(rows, key = { it.nodeId }) { row ->
                    JsonRowView(
                        row = row,
                        fontSizeSp = editorFontSizeSp,
                        searchQuery = if (searchActive) searchQuery else "",
                        caseSensitive = searchCaseSensitive,
                        isMatched = row.nodeId in matchNodeSet,
                        isActiveMatch = row.nodeId == activeNodeId,
                        onToggle = { onToggleNode(row.nodeId) },
                        onInspect = { onInspectNode(row.nodeId) },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        } else {
            val lines = remember(rawLines, rawJson) {
                if (rawLines.isNotEmpty()) rawLines else rawJson.lines()
            }
            val matchLineSet = remember(matchRawLines) { matchRawLines.toSet() }
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val gutterWidth = (maxOf(4, lines.size.toString().length) * (editorFontSizeSp * 0.65f) * fontScale + 8f).dp
            val syntax = LocalFwSyntaxColors.current

            if (wrapLines) {
                SelectionContainer {
                    LazyColumn(
                        state = rawListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        itemsIndexed(lines, key = { idx, _ -> idx }) { index, line ->
                            JsonTextLineRow(
                                lineNumber = index + 1,
                                line = line,
                                fontSizeSp = editorFontSizeSp,
                                showLineNumbers = showLineNumbers,
                                gutterWidth = gutterWidth,
                                softWrap = true,
                                syntax = syntax,
                                searchQuery = if (searchActive) searchQuery else "",
                                caseSensitive = searchCaseSensitive,
                                isMatchedLine = index in matchLineSet,
                                isActiveLine = index == activeRawLine
                            )
                        }
                    }
                }
            } else {
                val maxChars = remember(lines) { lines.maxOfOrNull { it.length } ?: 0 }
                val horizontalScrollState = rememberScrollState()
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                ) {
                    val contentWidth = maxOf(
                        maxWidth,
                        ((maxChars * (editorFontSizeSp * 0.62f) * fontScale).dp + gutterWidth + 32.dp).coerceAtMost(4000.dp)
                    )
                    SelectionContainer {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .horizontalScroll(horizontalScrollState)
                        ) {
                            LazyColumn(
                                state = rawListState,
                                modifier = Modifier
                                    .width(contentWidth)
                                    .fillMaxHeight(),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                itemsIndexed(lines, key = { idx, _ -> idx }) { index, line ->
                                    JsonTextLineRow(
                                        lineNumber = index + 1,
                                        line = line,
                                        fontSizeSp = editorFontSizeSp,
                                        showLineNumbers = showLineNumbers,
                                        gutterWidth = gutterWidth,
                                        softWrap = false,
                                        syntax = syntax,
                                        searchQuery = if (searchActive) searchQuery else "",
                                        caseSensitive = searchCaseSensitive,
                                        isMatchedLine = index in matchLineSet,
                                        isActiveLine = index == activeRawLine
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JsonTextLineRow(
    lineNumber: Int,
    line: String,
    fontSizeSp: Int,
    showLineNumbers: Boolean,
    gutterWidth: Dp,
    softWrap: Boolean,
    syntax: com.lianglliu.filewise.core.designsystem.theme.FwSyntaxColors,
    searchQuery: String,
    caseSensitive: Boolean,
    isMatchedLine: Boolean,
    isActiveLine: Boolean
) {
    val highlighted = remember(line, syntax, searchQuery, caseSensitive, isActiveLine) {
        buildHighlightedLine(
            line = line,
            language = SyntaxLanguage.JSON,
            syntaxColors = syntax,
            searchQuery = searchQuery,
            caseSensitive = caseSensitive,
            isActiveMatchLine = isActiveLine
        )
    }
    val rowBg = when {
        isActiveLine -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        isMatchedLine -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f)
        else -> Color.Transparent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .padding(vertical = 1.dp)
    ) {
        if (showLineNumbers) {
            Text(
                text = lineNumber.toString(),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                style = editorGutterTextStyle(fontSizeSp),
                textAlign = TextAlign.End,
                modifier = Modifier.width(gutterWidth)
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(
            text = highlighted,
            style = editorCodeTextStyle(fontSizeSp),
            softWrap = softWrap,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun JsonRowView(
    row: JsonRowItem,
    fontSizeSp: Int,
    searchQuery: String,
    caseSensitive: Boolean,
    isMatched: Boolean,
    isActiveMatch: Boolean,
    onToggle: () -> Unit,
    onInspect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isContainer = row.type == JsonNodeType.OBJECT || row.type == JsonNodeType.ARRAY
    val visualDepth = row.depth.coerceAtMost(MAX_VISUAL_INDENT_DEPTH)
    val stepDp = 16.dp
    val indentDp = stepDp * visualDepth
    val guideColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    val arrowRotation by animateFloatAsState(
        targetValue = if (row.isExpanded) 90f else 0f,
        label = "ChevronRotation"
    )
    val rowBg = when {
        isActiveMatch -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        isMatched -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
        else -> Color.Transparent
    }
    val codeStyle = editorCodeTextStyle(fontSizeSp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(rowBg, RoundedCornerShape(6.dp))
            .combinedClickable(
                onClick = { if (isContainer) onToggle() else onInspect() },
                onLongClick = onInspect
            )
            .drawBehind {
                if (visualDepth > 0) {
                    val stepPx = stepDp.toPx()
                    val strokePx = 1.dp.toPx()
                    for (level in 1..visualDepth) {
                        val x = (level - 1) * stepPx + stepPx * 0.5f
                        drawLine(
                            color = guideColor,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = strokePx
                        )
                    }
                }
            }
            .padding(vertical = if (isContainer) 7.dp else 5.dp, horizontal = 4.dp)
            .padding(start = indentDp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
            }
    ) {
        if (isContainer) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(arrowRotation)
            )
        } else {
            Spacer(modifier = Modifier.width(16.dp))
        }

        val syntax = LocalFwSyntaxColors.current
        val rowKey = row.key
        if (rowKey != null) {
            val keyText = remember(rowKey, searchQuery, caseSensitive, syntax, isActiveMatch, isMatched) {
                val isolated = rowKey.bidiIsolate()
                if (!isMatched || searchQuery.isEmpty()) {
                    AnnotatedString("\"$isolated\": ")
                } else {
                    buildAnnotatedString {
                        append("\"")
                        val highlightedKey = buildSearchHighlightedText(
                            text = isolated,
                            query = searchQuery,
                            caseSensitive = caseSensitive,
                            syntaxColors = syntax,
                            isActive = isActiveMatch
                        )
                        append(highlightedKey)
                        append("\": ")
                    }
                }
            }
            Text(
                text = keyText,
                style = codeStyle,
                fontWeight = FontWeight.SemiBold,
                color = syntax.keyword
            )
        }

        val valColor = when (row.type) {
            JsonNodeType.STRING -> syntax.string
            JsonNodeType.NUMBER -> syntax.number
            JsonNodeType.BOOLEAN -> syntax.boolean
            JsonNodeType.NULL -> syntax.nullValue
            else -> MaterialTheme.colorScheme.onSurface
        }

        val valText = remember(row.valueSnippet, isContainer, isMatched, searchQuery, caseSensitive, syntax, isActiveMatch) {
            val isolated = row.valueSnippet.bidiIsolate()
            if (isContainer || !isMatched || searchQuery.isEmpty()) {
                AnnotatedString(isolated)
            } else if (row.type == JsonNodeType.STRING && isolated.length >= 2 && isolated.startsWith("\"") && isolated.endsWith("\"")) {
                buildAnnotatedString {
                    append("\"")
                    append(
                        buildSearchHighlightedText(
                            text = isolated.substring(1, isolated.length - 1),
                            query = searchQuery,
                            caseSensitive = caseSensitive,
                            syntaxColors = syntax,
                            isActive = isActiveMatch
                        )
                    )
                    append("\"")
                }
            } else {
                buildSearchHighlightedText(
                    text = isolated,
                    query = searchQuery,
                    caseSensitive = caseSensitive,
                    syntaxColors = syntax,
                    isActive = isActiveMatch
                )
            }
        }
        Text(
            text = valText,
            style = codeStyle,
            color = valColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (isContainer && !row.isExpanded && row.childCount > 0) {
            Text(
                text = " (${row.childCount})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 节点详情面板：展示 JSONPath、类型、完整未截断键/值，支持一键复制。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JsonNodeInspectorSheet(
    details: JsonNodeDetails,
    onCopyPath: () -> Unit,
    onCopyKey: () -> Unit,
    onCopyValue: () -> Unit,
    onDismiss: () -> Unit
) {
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.json_inspector_title),
                    style = MaterialTheme.typography.titleMedium
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = details.type.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            FwGroupedCard {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.json_inspector_path),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    SelectionContainer {
                        Text(
                            text = details.jsonPath,
                            style = editorCodeTextStyle(12),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (details.key != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.json_inspector_key),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 96.dp)
                        ) {
                            SelectionContainer {
                                Text(
                                    text = details.key.bidiIsolate(),
                                    style = editorCodeTextStyle(12),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .verticalScroll(rememberScrollState())
                                        .padding(8.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.json_inspector_value),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                    ) {
                        SelectionContainer {
                            Text(
                                text = details.fullValue.bidiIsolate(),
                                style = editorCodeTextStyle(12),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp)
                            )
                        }
                    }
                    if (details.isValueTruncated) {
                        Text(
                            text = stringResource(R.string.json_value_truncated_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilledTonalButton(
                    onClick = onCopyPath,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_copy_path), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (details.key != null) {
                    FilledTonalButton(
                        onClick = onCopyKey,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.action_copy_key), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Button(
                    onClick = onCopyValue,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_copy_value), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

internal fun countLinesFast(text: CharSequence): Int {
    if (text.isEmpty()) return 1
    var count = 1
    for (i in 0 until text.length) {
        if (text[i] == '\n') count++
    }
    return count
}
