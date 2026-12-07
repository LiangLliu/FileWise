package com.lianglliu.filewise.feature.viewer.hex

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.domain.hex.HexLine
import com.lianglliu.filewise.core.model.Limits

private const val LINE_HEIGHT_SP = 16

/**
 * 十六进制查看器：偏移 + HEX + ASCII 三列。
 * - 列宽随 `fontScale` 等比缩放，彻底避免大字体无障碍模式下折行错位；
 * - 外层单一水平滚动容器包裹 `LazyColumn`，消除多页共用 ScrollState 冲突。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HexViewerScreen(
    uiState: HexViewerUiState,
    loadPage: suspend (Int) -> List<HexLine>,
    ensurePages: (Int) -> Unit,
    onBack: () -> Unit
) {
    when (uiState) {
        is HexViewerUiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        // Error 态由宿主 ViewerUriHost 统一渲染（含操作出路）
        is HexViewerUiState.Error -> Unit
        is HexViewerUiState.Ready -> {
            val listState = rememberLazyListState()
            val horizontalScrollState = rememberScrollState()
            val currentPage by remember { derivedStateOf { listState.firstVisibleItemIndex } }
            LaunchedEffect(currentPage, uiState.pageCount) {
                if (uiState.pageCount > 0) ensurePages(currentPage)
            }

            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = uiState.title.bidiIsolate(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                modifier = Modifier.fillMaxSize()
            ) { innerPadding ->
                if (uiState.isEmpty || uiState.pageCount == 0) {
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
                    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val offsetDigits = if (uiState.totalBytes > 0xFFFFFFFFL) 10 else 8
                    val offsetWidth = (offsetDigits * 8.5f * fontScale + 8f).dp
                    val hexWidth = (336f * fontScale).dp
                    val asciiWidth = (120f * fontScale).dp
                    val totalRowWidth = offsetWidth + hexWidth + asciiWidth + 24.dp
                    val lineHeightDp = (LINE_HEIGHT_DP * fontScale).dp

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        val contentWidth = maxOf(maxWidth, totalRowWidth)
                        SelectionContainer {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .horizontalScroll(horizontalScrollState)
                            ) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .width(contentWidth)
                                        .fillMaxHeight(),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    items(
                                        count = uiState.pageCount,
                                        key = { it },
                                        contentType = { "hexPage" }
                                    ) { page ->
                                        val lines by produceState<List<HexLine>?>(null, page, uiState.revision) {
                                            value = runCatching { loadPage(page) }.getOrDefault(emptyList())
                                        }
                                        if (lines == null) {
                                            val linesInPage = minOf(
                                                PAGE_LINES,
                                                totalLinesInPage(uiState.totalBytes, page)
                                            ).coerceAtLeast(1)
                                            Box(Modifier.height(lineHeightDp * linesInPage))
                                        } else if (lines!!.isEmpty()) {
                                            Box(Modifier.height(lineHeightDp))
                                        } else {
                                            Column {
                                                lines!!.forEach { line ->
                                                    HexRowView(
                                                        line = line,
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

@Composable
private fun HexRowView(
    line: HexLine,
    offsetDigits: Int,
    offsetWidth: Dp,
    hexWidth: Dp,
    asciiWidth: Dp
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "%0${offsetDigits}X".format(line.offset),
            fontSize = 11.sp,
            lineHeight = LINE_HEIGHT_SP.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(offsetWidth)
        )
        Text(
            text = line.hex,
            fontSize = 11.sp,
            lineHeight = LINE_HEIGHT_SP.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(hexWidth)
        )
        Text(
            text = line.ascii,
            fontSize = 11.sp,
            lineHeight = LINE_HEIGHT_SP.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .width(asciiWidth)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                .padding(horizontal = 4.dp)
        )
    }
}

private fun totalLinesInPage(totalBytes: Long, page: Int): Int {
    val remaining = (totalBytes - page.toLong() * PAGE_BYTES).coerceIn(0L, PAGE_BYTES.toLong())
    return ((remaining + BYTES_PER_LINE - 1L) / BYTES_PER_LINE).toInt()
}

private const val BYTES_PER_LINE = 16
private const val PAGE_BYTES = Limits.HEX_PAGE_BYTES
private const val PAGE_LINES = Limits.HEX_PAGE_BYTES / BYTES_PER_LINE
private const val LINE_HEIGHT_DP = 18
