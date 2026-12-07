package com.lianglliu.filewise.feature.viewer.hex

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.designsystem.components.FwDisplayOptionsSheet
import com.lianglliu.filewise.core.designsystem.components.FwStatusPill
import com.lianglliu.filewise.core.designsystem.components.FwStatusStrip
import com.lianglliu.filewise.core.designsystem.formatBytes
import com.lianglliu.filewise.core.designsystem.theme.editorCodeTextStyle
import com.lianglliu.filewise.core.designsystem.theme.editorGutterTextStyle
import com.lianglliu.filewise.core.domain.hex.HexLine
import com.lianglliu.filewise.core.model.Limits
import kotlinx.coroutines.launch

private const val PAGE_BYTES = Limits.HEX_PAGE_BYTES

/**
 * 十六进制检查器：
 * - 固定列头（OFFSET | 00..07/0F | ASCII）与按行虚拟化精确偏移跳转；
 * - 窄屏（< 440dp）默认 8B/行免横滑，底部可一键切换 8B / 16B 与实时字号面板。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HexViewerScreen(
    uiState: HexViewerUiState,
    loadedPages: Map<Int, List<HexLine>>,
    ensurePages: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    failedPages: Set<Int> = emptySet(),
    onRetryPage: (Int) -> Unit = ensurePages,
    editorFontSizeSp: Int = 12,
    onSetEditorFontSizeSp: (Int) -> Unit = {}
) {
    when (uiState) {
        is HexViewerUiState.Loading -> {
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        is HexViewerUiState.Error -> Unit
        is HexViewerUiState.Ready -> {
            val listState = rememberLazyListState()
            val horizontalScrollState = rememberScrollState()
            val scope = rememberCoroutineScope()

            var userBytesPerRow by rememberSaveable { mutableStateOf<Int?>(null) }
            var showJumpDialog by rememberSaveable { mutableStateOf(false) }
            var showDisplaySheet by rememberSaveable { mutableStateOf(false) }

            BoxWithConstraints(modifier = modifier.fillMaxSize()) {
                val defaultWidthMode = if (maxWidth < 440.dp) 8 else 16
                val bytesPerRow = userBytesPerRow ?: defaultWidthMode
                val totalRows = remember(uiState.totalBytes, bytesPerRow) {
                    if (uiState.isEmpty || uiState.totalBytes <= 0L) 0
                    else ((uiState.totalBytes + bytesPerRow - 1L) / bytesPerRow)
                        .coerceAtMost(Int.MAX_VALUE.toLong())
                        .toInt()
                }
                var pendingAnchorByte by remember { mutableStateOf<Long?>(null) }
                var lastBytesPerRow by remember { mutableIntStateOf(bytesPerRow) }
                var lastStableOffset by remember { mutableLongStateOf(0L) }

                val currentOffset by remember(bytesPerRow) {
                    derivedStateOf { listState.firstVisibleItemIndex.toLong() * bytesPerRow }
                }
                val currentPage by remember(bytesPerRow) {
                    derivedStateOf { ((listState.firstVisibleItemIndex.toLong() * bytesPerRow) / PAGE_BYTES).toInt() }
                }

                LaunchedEffect(currentOffset, bytesPerRow) {
                    if (bytesPerRow == lastBytesPerRow) {
                        lastStableOffset = currentOffset
                    }
                }

                // 在重组应用新 totalRows 后精确重定位字节锚点（兼顾手动切换 8B/16B 与旋转自动切换）
                LaunchedEffect(bytesPerRow, totalRows) {
                    if (bytesPerRow != lastBytesPerRow && totalRows > 0) {
                        val anchor = pendingAnchorByte ?: lastStableOffset
                        lastBytesPerRow = bytesPerRow
                        pendingAnchorByte = null
                        val targetRow = (anchor / bytesPerRow)
                            .coerceIn(0L, (totalRows - 1).toLong())
                            .toInt()
                        ensurePages((anchor / PAGE_BYTES).toInt())
                        listState.scrollToItem(targetRow)
                    } else if (bytesPerRow != lastBytesPerRow) {
                        lastBytesPerRow = bytesPerRow
                        pendingAnchorByte = null
                    }
                }

                LaunchedEffect(currentPage, uiState.pageCount, uiState.revision) {
                    if (uiState.pageCount > 0) ensurePages(currentPage)
                }

                val offsetDigits = if (uiState.totalBytes > 0xFFFFFFFFL) 10 else 8
                val currentOffsetLabel = "0x%0${offsetDigits}X".format(currentOffset)

                fun jumpToByteOffset(byteOffset: Long) {
                    if (totalRows == 0) return
                    val clamped = byteOffset.coerceIn(0L, (uiState.totalBytes - 1L).coerceAtLeast(0L))
                    val targetRow = (clamped / bytesPerRow)
                        .coerceIn(0L, (totalRows - 1).toLong())
                        .toInt()
                    val targetPage = (clamped / PAGE_BYTES).toInt()
                    ensurePages(targetPage)
                    scope.launch {
                        listState.scrollToItem(targetRow)
                    }
                }

                if (showJumpDialog) {
                    JumpToOffsetDialog(
                        maxOffset = (uiState.totalBytes - 1L).coerceAtLeast(0L),
                        onJump = ::jumpToByteOffset,
                        onDismiss = { showJumpDialog = false }
                    )
                }

                if (showDisplaySheet) {
                    FwDisplayOptionsSheet(
                        fontSizeSp = editorFontSizeSp,
                        onFontSizeChange = onSetEditorFontSizeSp,
                        showWrapOption = false,
                        showLineNumbersOption = false,
                        jumpActionLabel = if (totalRows > 0) stringResource(R.string.hex_jump_offset) else null,
                        onOpenJump = if (totalRows > 0) ({ showJumpDialog = true }) else null,
                        onDismiss = { showDisplaySheet = false }
                    )
                }

                Scaffold(
                    topBar = {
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
                                        text = "HEX · ${formatBytes(uiState.totalBytes)} (${uiState.totalBytes} B)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            },
                            navigationIcon = {
                                IconButton(onClick = onBack) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.action_back)
                                    )
                                }
                            }
                        )
                    },
                    bottomBar = {
                        FwStatusStrip {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (totalRows > 0) {
                                    FwStatusPill(
                                        label = currentOffsetLabel,
                                        contentDescription = stringResource(R.string.hex_offset_pill_desc, currentOffsetLabel),
                                        onClick = { showJumpDialog = true }
                                    )
                                }
                                FwStatusPill(
                                    label = stringResource(R.string.hex_bytes_per_row, bytesPerRow),
                                    highlighted = true,
                                    contentDescription = pluralStringResource(R.plurals.hex_bytes_per_row_desc, bytesPerRow, bytesPerRow),
                                    onClick = {
                                        pendingAnchorByte = currentOffset
                                        userBytesPerRow = if (bytesPerRow == 8) 16 else 8
                                    }
                                )
                            }
                            FwStatusPill(
                                label = "Aa",
                                contentDescription = stringResource(R.string.action_display_options),
                                onClick = { showDisplaySheet = true }
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->
                    if (uiState.isEmpty || totalRows == 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.viewer_empty_file),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        val effectiveFont = editorFontSizeSp.coerceIn(11, 18)
                        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                        val charWidthDp = effectiveFont * 0.62f * fontScale
                        val offsetWidth = (offsetDigits * charWidthDp + 10f).dp
                        val hexCharCount = bytesPerRow * 3
                        val hexWidth = (hexCharCount * charWidthDp + 10f).dp
                        val asciiWidth = (bytesPerRow * charWidthDp + 14f).dp
                        val totalRowWidth = offsetWidth + hexWidth + asciiWidth + 24.dp
                        val rowHeightDp = (effectiveFont * 1.55f * fontScale).dp
                        val contentWidth = maxOf(maxWidth, totalRowWidth)

                        val visibleMissingPages by remember(loadedPages, failedPages, bytesPerRow) {
                            derivedStateOf {
                                listState.layoutInfo.visibleItemsInfo
                                    .map { ((it.index.toLong() * bytesPerRow) / PAGE_BYTES).toInt() }
                                    .distinct()
                                    .filter { it !in loadedPages && it !in failedPages }
                            }
                        }
                        LaunchedEffect(visibleMissingPages, uiState.revision) {
                            visibleMissingPages.forEach { ensurePages(it) }
                        }

                        val hexHeaderCols = remember(bytesPerRow) {
                            (0 until bytesPerRow).joinToString(" ") { "%02X".format(it) }
                        }

                        SelectionContainer {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                    .horizontalScroll(horizontalScrollState)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .width(contentWidth)
                                        .fillMaxHeight()
                                ) {
                                    // 粘性列头
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surfaceContainer)
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.hex_header_offset),
                                            style = editorGutterTextStyle(effectiveFont),
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.width(offsetWidth)
                                        )
                                        Text(
                                            text = hexHeaderCols,
                                            style = editorCodeTextStyle(effectiveFont),
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.width(hexWidth)
                                        )
                                        Text(
                                            text = stringResource(R.string.hex_header_ascii),
                                            style = editorCodeTextStyle(effectiveFont),
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier
                                                .width(asciiWidth)
                                                .padding(horizontal = 4.dp)
                                        )
                                    }
                                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

                                    LazyColumn(
                                        state = listState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        items(count = totalRows, key = { it }, contentType = { "hexRow" }) { rowIdx ->
                                            val byteOffset = rowIdx.toLong() * bytesPerRow
                                            val pageIdx = (byteOffset / PAGE_BYTES).toInt()
                                            val page = loadedPages[pageIdx]
                                            if (page == null) {
                                                if (pageIdx in failedPages && (byteOffset % PAGE_BYTES) == 0L) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        modifier = Modifier.padding(vertical = 4.dp)
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.hex_page_load_failed),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.error
                                                        )
                                                        TextButton(onClick = { onRetryPage(pageIdx) }) {
                                                            Text(stringResource(R.string.action_retry))
                                                        }
                                                    }
                                                } else {
                                                    Box(Modifier.height(rowHeightDp))
                                                }
                                            } else {
                                                val offsetInPage = (byteOffset % PAGE_BYTES).toInt()
                                                val baseLineIdx = offsetInPage / 16
                                                val baseLine = page.getOrNull(baseLineIdx)
                                                if (baseLine == null) {
                                                    Box(Modifier.height(rowHeightDp))
                                                } else {
                                                    val displayLine = sliceHexLine(baseLine, offsetInPage % 16, bytesPerRow)
                                                    HexRowView(
                                                        line = displayLine,
                                                        fontSizeSp = effectiveFont,
                                                        offsetDigits = offsetDigits,
                                                        offsetWidth = offsetWidth,
                                                        hexWidth = hexWidth,
                                                        asciiWidth = asciiWidth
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
            }
        }
    }
}

private fun sliceHexLine(baseLine: HexLine, startByteInLine: Int, bytesPerRow: Int): HexLine {
    if (bytesPerRow >= 16 && startByteInLine == 0) return baseLine
    val totalInLine = baseLine.ascii.length
    if (startByteInLine >= totalInLine) return HexLine(baseLine.offset + startByteInLine, "", "")
    val endByte = minOf(startByteInLine + bytesPerRow, totalInLine)
    val hexStart = startByteInLine * 3
    val hexEnd = (endByte * 3 - 1).coerceAtMost(baseLine.hex.length)
    val slicedHex = if (hexStart < hexEnd) baseLine.hex.substring(hexStart, hexEnd) else ""
    val slicedAscii = baseLine.ascii.substring(startByteInLine, endByte)
    return HexLine(
        offset = baseLine.offset + startByteInLine,
        hex = slicedHex,
        ascii = slicedAscii
    )
}

@Composable
private fun HexRowView(
    line: HexLine,
    fontSizeSp: Int,
    offsetDigits: Int,
    offsetWidth: Dp,
    hexWidth: Dp,
    asciiWidth: Dp
) {
    val codeStyle = editorCodeTextStyle(fontSizeSp)
    val gutterStyle = editorGutterTextStyle(fontSizeSp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "%0${offsetDigits}X".format(line.offset),
            style = gutterStyle,
            maxLines = 1,
            softWrap = false,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(offsetWidth)
        )
        Text(
            text = line.hex,
            style = codeStyle,
            maxLines = 1,
            softWrap = false,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(hexWidth)
        )
        Text(
            text = line.ascii,
            style = codeStyle,
            maxLines = 1,
            softWrap = false,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .width(asciiWidth)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun JumpToOffsetDialog(
    maxOffset: Long,
    onJump: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var input by rememberSaveable { mutableStateOf("") }
    val parsedOffset = remember(input) { parseOffsetInput(input) }
    val valid = parsedOffset != null && parsedOffset in 0L..maxOffset
    val isError = input.isNotBlank() && !valid
    val maxHex = remember(maxOffset) { maxOffset.toString(16).uppercase() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hex_jump_offset)) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { if (it.length <= 18) input = it },
                singleLine = true,
                isError = isError,
                placeholder = { Text(stringResource(R.string.hex_jump_hint)) },
                supportingText = {
                    Text(
                        text = if (isError) {
                            stringResource(R.string.hex_jump_invalid)
                        } else {
                            stringResource(R.string.hex_jump_range_hint, maxHex)
                        }
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(
                    onGo = {
                        if (parsedOffset != null && valid) {
                            onJump(parsedOffset)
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
                    if (parsedOffset != null) {
                        onJump(parsedOffset)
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

internal fun parseOffsetInput(raw: String): Long? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val digits = when {
        trimmed.startsWith("0x", ignoreCase = true) -> trimmed.substring(2)
        trimmed.endsWith("h", ignoreCase = true) -> trimmed.dropLast(1)
        else -> trimmed
    }
    if (digits.isEmpty() || digits[0] == '+' || digits[0] == '-') return null
    return when {
        trimmed.startsWith("0x", ignoreCase = true) -> digits.toLongOrNull(16)
        trimmed.endsWith("h", ignoreCase = true) -> digits.toLongOrNull(16)
        digits.any { it in 'a'..'f' || it in 'A'..'F' } -> digits.toLongOrNull(16)
        else -> digits.toLongOrNull(10)
    }
}
