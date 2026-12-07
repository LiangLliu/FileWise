package com.lianglliu.filewise.feature.viewer.json

import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.designsystem.bodyText
import com.lianglliu.filewise.core.designsystem.formatBytes
import com.lianglliu.filewise.core.designsystem.theme.LocalFwSyntaxColors
import com.lianglliu.filewise.core.domain.json.JsonNodeType
import com.lianglliu.filewise.core.domain.json.JsonRowItem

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
    isTreeMode: Boolean = true,
    onSetTreeMode: (Boolean) -> Unit = {},
    isEditing: Boolean = false,
    isSaving: Boolean = false,
    isDirty: Boolean = false,
    canEdit: Boolean = true,
    canPrettyFormat: Boolean = true,
    editError: FwError? = null,
    wrapLines: Boolean = true,
    showLineNumbers: Boolean = true,
    onToggleEdit: (Boolean) -> Unit = {},
    onDiscardEdit: () -> Unit = {},
    onDismissEditError: () -> Unit = {},
    onTextChange: (String) -> Unit = {},
    onSave: () -> Unit = {},
    onToggleNode: (Int) -> Unit = {},
    onExpandAll: () -> Unit = {},
    onCollapseAll: () -> Unit = {},
    onFormat: () -> Unit = {},
    onMinify: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboardManager = remember(context) { context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager }
    val copiedToast = stringResource(R.string.toast_copied)
    val copyTooLargeToast = stringResource(R.string.toast_content_too_large_copy, formatBytes(SAFE_IPC_TEXT_MAX_BYTES.toLong()))
    val shareTooLargeToast = stringResource(R.string.toast_content_too_large_share, formatBytes(SAFE_IPC_TEXT_MAX_BYTES.toLong()))
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }

    val requestExitEdit = {
        if (isDirty) {
            showDiscardDialog = true
        } else {
            onToggleEdit(false)
        }
    }

    // 编辑态拦截系统返回键，防止未保存更改直接销毁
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

    val copyAction: () -> Unit = {
        if (rawJson.length > SAFE_IPC_TEXT_MAX_BYTES) {
            Toast.makeText(context, copyTooLargeToast, Toast.LENGTH_SHORT).show()
        } else {
            val ok = runCatching {
                clipboardManager?.setPrimaryClip(ClipData.newPlainText("JSON", rawJson))
            }.isSuccess
            Toast.makeText(context, if (ok) copiedToast else copyTooLargeToast, Toast.LENGTH_SHORT).show()
        }
    }

    val shareAction: () -> Unit = {
        if (rawJson.length > SAFE_IPC_TEXT_MAX_BYTES) {
            Toast.makeText(context, shareTooLargeToast, Toast.LENGTH_SHORT).show()
        } else {
            val ok = runCatching {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    putExtra(Intent.EXTRA_TEXT, rawJson)
                    type = "application/json"
                }
                context.startActivity(Intent.createChooser(sendIntent, title))
            }.isSuccess
            if (!ok) {
                Toast.makeText(context, shareTooLargeToast, Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        val displayTitle = if (isEditing) {
                            stringResource(R.string.viewer_edit_title, title.bidiIsolate())
                        } else {
                            title.bidiIsolate()
                        }
                        Text(displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = {
                        if (isEditing) {
                            IconButton(onClick = requestExitEdit) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_close_edit))
                            }
                        } else {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                            }
                        }
                    },
                    actions = {
                        if (isEditing) {
                            // 顶部保留复制与分享；格式化/压缩/保存统一放在下方编辑操作栏，消除重复按钮
                            IconButton(onClick = copyAction) {
                                Icon(FwIcons.ContentCopy, contentDescription = stringResource(R.string.action_copy))
                            }
                            IconButton(onClick = shareAction) {
                                Icon(Icons.Default.Share, contentDescription = stringResource(R.string.action_share))
                            }
                        } else {
                            if (canEdit) {
                                IconButton(onClick = { onToggleEdit(true) }) {
                                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit))
                                }
                            }
                            IconButton(onClick = copyAction) {
                                Icon(FwIcons.ContentCopy, contentDescription = stringResource(R.string.action_copy))
                            }
                            IconButton(onClick = shareAction) {
                                Icon(Icons.Default.Share, contentDescription = stringResource(R.string.action_share))
                            }
                        }
                    }
                )

                if (isEditing) {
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
                                    onClick = onFormat,
                                    enabled = !isSaving && canPrettyFormat,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(FwIcons.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_format), fontSize = 12.sp, maxLines = 1)
                                }

                                FilledTonalButton(
                                    onClick = onMinify,
                                    enabled = !isSaving && canPrettyFormat,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(FwIcons.Compress, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_minify), fontSize = 12.sp, maxLines = 1)
                                }
                            }

                            Button(
                                onClick = onSave,
                                enabled = !isSaving,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Icon(FwIcons.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_save), fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                } else {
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
                            SingleChoiceSegmentedButtonRow {
                                SegmentedButton(
                                    selected = isTreeMode,
                                    onClick = { onSetTreeMode(true) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                    icon = {},
                                    label = {
                                        Icon(
                                            imageVector = FwIcons.AccountTree,
                                            contentDescription = stringResource(R.string.viewer_mode_tree),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                                SegmentedButton(
                                    selected = !isTreeMode,
                                    onClick = { onSetTreeMode(false) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                    icon = {},
                                    label = {
                                        Icon(
                                            imageVector = FwIcons.Code,
                                            contentDescription = stringResource(R.string.viewer_mode_text),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                            }

                            if (isTreeMode) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = onExpandAll,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 40.dp)
                                    ) {
                                        Icon(FwIcons.UnfoldMore, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.action_expand), fontSize = 12.sp, maxLines = 1)
                                    }

                                    FilledTonalButton(
                                        onClick = onCollapseAll,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 40.dp)
                                    ) {
                                        Icon(FwIcons.UnfoldLess, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.action_collapse), fontSize = 12.sp, maxLines = 1)
                                    }
                                }
                            } else if (canPrettyFormat) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = onFormat,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 40.dp)
                                    ) {
                                        Icon(FwIcons.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.action_format), fontSize = 12.sp, maxLines = 1)
                                    }

                                    FilledTonalButton(
                                        onClick = onMinify,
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
            }
        },
        modifier = modifier
    ) { innerPadding ->
        if (isEditing) {
            val lineCount = remember(rawJson) { countLinesFast(rawJson) }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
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

                OutlinedTextField(
                    value = rawJson,
                    enabled = !isSaving,
                    onValueChange = onTextChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(8.dp),
                    textStyle = LocalTextStyle.current.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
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
                            rawJson.length
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
        } else if (isTreeMode) {
            SelectionContainer {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    items(rows, key = { it.nodeId }) { row ->
                        JsonRowView(
                            row = row,
                            onToggle = { onToggleNode(row.nodeId) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        } else {
            val lines = remember(rawJson) { rawJson.lines() }
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val gutterWidth = (maxOf(4, lines.size.toString().length) * 9f * fontScale + 8f).dp
            if (wrapLines) {
                SelectionContainer {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        itemsIndexed(lines, key = { idx, _ -> idx }) { index, line ->
                            JsonTextLineRow(
                                lineNumber = index + 1,
                                line = line,
                                showLineNumbers = showLineNumbers,
                                gutterWidth = gutterWidth,
                                softWrap = true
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
                ) {
                    val contentWidth = maxOf(
                        maxWidth,
                        ((maxChars * 7.6f * fontScale).dp + gutterWidth + 32.dp).coerceAtMost(4000.dp)
                    )
                    SelectionContainer {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .horizontalScroll(horizontalScrollState)
                        ) {
                            LazyColumn(
                                modifier = Modifier
                                    .width(contentWidth)
                                    .fillMaxHeight(),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                itemsIndexed(lines, key = { idx, _ -> idx }) { index, line ->
                                    JsonTextLineRow(
                                        lineNumber = index + 1,
                                        line = line,
                                        showLineNumbers = showLineNumbers,
                                        gutterWidth = gutterWidth,
                                        softWrap = false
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
    showLineNumbers: Boolean,
    gutterWidth: androidx.compose.ui.unit.Dp,
    softWrap: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
    ) {
        if (showLineNumbers) {
            Text(
                text = lineNumber.toString(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.width(gutterWidth)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = line,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            softWrap = softWrap,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun JsonRowView(
    row: JsonRowItem,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isContainer = row.type == JsonNodeType.OBJECT || row.type == JsonNodeType.ARRAY
    val visualDepth = row.depth.coerceAtMost(MAX_VISUAL_INDENT_DEPTH)
    val indentDp = (visualDepth * 16).dp

    val arrowRotation by animateFloatAsState(
        targetValue = if (row.isExpanded) 90f else 0f,
        label = "ChevronRotation"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = isContainer, onClick = onToggle)
            .padding(vertical = if (isContainer) 8.dp else 4.dp)
            .padding(start = indentDp)
            .semantics(mergeDescendants = true) {
                if (isContainer) role = Role.Button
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

        val rowKey = row.key
        if (rowKey != null) {
            Text(
                text = "\"" + rowKey.bidiIsolate() + "\": ",
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary
            )
        }

        val syntax = LocalFwSyntaxColors.current
        val valColor = when (row.type) {
            JsonNodeType.STRING -> syntax.string
            JsonNodeType.NUMBER -> syntax.number
            JsonNodeType.BOOLEAN -> syntax.boolean
            JsonNodeType.NULL -> syntax.nullValue
            else -> MaterialTheme.colorScheme.onSurface
        }

        Text(
            text = row.valueSnippet.bidiIsolate(),
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            color = valColor
        )

        if (isContainer && !row.isExpanded && row.childCount > 0) {
            Text(
                text = " (${row.childCount})",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal fun countLinesFast(text: String): Int {
    if (text.isEmpty()) return 1
    var count = 1
    for (i in text.indices) {
        if (text[i] == '\n') count++
    }
    return count
}
