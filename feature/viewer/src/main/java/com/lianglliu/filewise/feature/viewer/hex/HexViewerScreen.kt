package com.lianglliu.filewise.feature.viewer.hex

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.domain.hex.HexLine
import com.lianglliu.filewise.core.model.Limits

private const val LINE_HEIGHT_SP = 16

/** 十六进制查看器：偏移 + HEX + ASCII 三列，页内横向滚动保持列对齐。 */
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
            LaunchedEffect(currentPage) { ensurePages(currentPage) }

            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(uiState.title.bidiIsolate(), maxLines = 1) },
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
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(count = uiState.pageCount, key = { it }, contentType = { "hexPage" }) { page ->
                        val lines by produceState<List<HexLine>?>(null, page, uiState.revision) {
                            value = runCatching { loadPage(page) }.getOrDefault(emptyList())
                        }
                        if (lines == null) {
                            val linesInPage = minOf(
                                PAGE_LINES,
                                totalLinesInPage(uiState.totalBytes, page)
                            ).coerceAtLeast(1)
                            Box(Modifier.height((linesInPage * LINE_HEIGHT_DP).dp))
                        } else if (lines!!.isEmpty()) {
                            Box(Modifier.height(LINE_HEIGHT_DP.dp))
                        } else {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(horizontalScrollState)
                                    .padding(horizontal = 12.dp)
                            ) {
                                lines!!.forEach { line ->
                                    HexRowView(line = line)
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
private fun HexRowView(line: HexLine) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "%08X".format(line.offset),
            fontSize = 11.sp,
            lineHeight = LINE_HEIGHT_SP.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(OFFSET_COLUMN_WIDTH)
        )
        Text(
            text = line.hex,
            fontSize = 11.sp,
            lineHeight = LINE_HEIGHT_SP.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(HEX_COLUMN_WIDTH)
        )
        Text(
            text = line.ascii,
            fontSize = 11.sp,
            lineHeight = LINE_HEIGHT_SP.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .width(ASCII_COLUMN_WIDTH)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
        )
    }
}

private fun totalLinesInPage(totalBytes: Long, page: Int): Int =
    ((minOf(totalBytes - page.toLong() * PAGE_BYTES, PAGE_BYTES.toLong())) / BYTES_PER_LINE).toInt()

// 11sp 等宽约 6.6dp/字符：偏移 8 字符、HEX 47 字符（16×3−1）、ASCII 16 字符
private const val BYTES_PER_LINE = 16
private const val PAGE_BYTES = Limits.HEX_PAGE_BYTES
private const val PAGE_LINES = Limits.HEX_PAGE_BYTES / BYTES_PER_LINE
private const val LINE_HEIGHT_DP = 18

private val OFFSET_COLUMN_WIDTH = 68.dp
private val HEX_COLUMN_WIDTH = 320.dp
private val ASCII_COLUMN_WIDTH = 112.dp
