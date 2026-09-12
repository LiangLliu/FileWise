package com.lianglliu.filewise.feature.viewer.json

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.domain.json.JsonNodeType
import com.lianglliu.filewise.core.domain.json.JsonRowItem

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
    onToggleEdit: (Boolean) -> Unit = {},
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

    val copyAction: () -> Unit = {
        clipboardManager?.setPrimaryClip(ClipData.newPlainText("JSON", rawJson))
        Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
    }

    val shareAction: () -> Unit = {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, rawJson)
            type = "application/json"
        }
        context.startActivity(Intent.createChooser(sendIntent, title))
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        val displayTitle = if (isEditing) {
                            "${stringResource(R.string.action_edit)}: ${title.bidiIsolate()}"
                        } else {
                            title.bidiIsolate()
                        }
                        Text(displayTitle, maxLines = 1)
                    },
                    navigationIcon = {
                        // 0、返回按钮：编辑态返回（退出编辑），查看态返回上一级
                        if (isEditing) {
                            IconButton(onClick = { onToggleEdit(false) }) {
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
                            // 编辑态顶部操作栏：格式化、压缩、复制、分享、保存
                            IconButton(onClick = onFormat) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = stringResource(R.string.action_format))
                            }
                            IconButton(onClick = onMinify) {
                                Icon(Icons.Default.Compress, contentDescription = stringResource(R.string.action_minify))
                            }
                            IconButton(onClick = copyAction) {
                                Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.action_copy))
                            }
                            IconButton(onClick = shareAction) {
                                Icon(Icons.Default.Share, contentDescription = stringResource(R.string.action_share))
                            }
                            IconButton(onClick = onSave) {
                                Icon(Icons.Default.Save, contentDescription = stringResource(R.string.action_save), tint = MaterialTheme.colorScheme.primary)
                            }
                        } else {
                            // 查看态操作栏：编辑、复制、分享（格式化已在下方次级工具栏中提供）
                            IconButton(onClick = { onToggleEdit(true) }) {
                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit))
                            }
                            IconButton(onClick = copyAction) {
                                Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.action_copy))
                            }
                            IconButton(onClick = shareAction) {
                                Icon(Icons.Default.Share, contentDescription = stringResource(R.string.action_share))
                            }
                        }
                    }
                )

                if (isEditing) {
                    // 编辑态专属辅助工具栏：格式化、压缩快捷按钮与保存操作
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
                                    onClick = onFormat,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_format), fontSize = 12.sp)
                                }

                                FilledTonalButton(
                                    onClick = onMinify,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Icon(Icons.Default.Compress, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_minify), fontSize = 12.sp)
                                }
                            }

                            Button(
                                onClick = onSave,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_save), fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    // 查看态模式切换工具栏（树形视图 + 文本模式）与展开/折叠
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
                            // 1、文件显示模式切换：纯图标切换（树形视图 vs 文本代码模式）
                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier.height(34.dp)
                            ) {
                                SegmentedButton(
                                    selected = isTreeMode,
                                    onClick = { onSetTreeMode(true) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                    icon = {},
                                    label = {
                                        Icon(
                                            imageVector = Icons.Default.AccountTree,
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
                                            imageVector = Icons.Default.Code,
                                            contentDescription = stringResource(R.string.viewer_mode_text),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                            }

                            // 5、模式联动快捷操作：树形视图下为「展开/折叠」；文本模式下为「格式化/压缩」
                            if (isTreeMode) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = onExpandAll,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.UnfoldMore,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(3.dp))
                                        Text(stringResource(R.string.action_expand), fontSize = 11.sp)
                                    }

                                    FilledTonalButton(
                                        onClick = onCollapseAll,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.UnfoldLess,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(3.dp))
                                        Text(stringResource(R.string.action_collapse), fontSize = 11.sp)
                                    }
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = onFormat,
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
                                        onClick = onMinify,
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
            }
        },
        modifier = modifier
    ) { innerPadding ->
        if (isEditing) {
            // 编辑模式：等宽输入区 + 底部统计状态栏
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                OutlinedTextField(
                    value = rawJson,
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

                // 底部状态提示
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.viewer_editor_stats, rawJson.lines().size, rawJson.length),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
        } else if (isTreeMode) {
            // 树形视图（AST 折叠树）
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 8.dp)
            ) {
                items(rows, key = { it.nodeId }) { row ->
                    JsonRowView(
                        row = row,
                        onToggle = { onToggleNode(row.nodeId) },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        } else {
            // 文本模式（带行号的原始文本查看）
            val lines = remember(rawJson) { rawJson.lines() }
            val horizontalScrollState = rememberScrollState()
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 8.dp)
                    .horizontalScroll(horizontalScrollState)
            ) {
                itemsIndexed(lines) { index, line ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.dp)
                    ) {
                        Text(
                            text = "${index + 1}".padStart(4, ' '),
                            color = MaterialTheme.colorScheme.outline,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.width(42.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JsonRowView(
    row: JsonRowItem,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isContainer = row.type == JsonNodeType.OBJECT || row.type == JsonNodeType.ARRAY
    val indentDp = (row.depth * 16).dp

    val arrowRotation by animateFloatAsState(
        targetValue = if (row.isExpanded) 90f else 0f,
        label = "ChevronRotation"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = isContainer, onClick = onToggle)
            .padding(vertical = 3.dp)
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

        if (row.key != null) {
            Text(
                text = "\"" + row.key + "\": ",
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary
            )
        }

        val valColor = when (row.type) {
            JsonNodeType.STRING -> Color(0xFF388E3C)
            JsonNodeType.NUMBER -> Color(0xFFD32F2F)
            JsonNodeType.BOOLEAN -> Color(0xFF7B1FA2)
            JsonNodeType.NULL -> Color(0xFF757575)
            else -> MaterialTheme.colorScheme.onSurface
        }

        Text(
            text = row.valueSnippet,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            color = valColor
        )

        if (isContainer && !row.isExpanded && row.childCount > 0) {
            Text(
                text = " (${row.childCount})",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}
