package com.lianglliu.filewise.feature.viewer.text

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianglliu.filewise.core.designsystem.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ParsedCsvTable(
    val header: List<String>,
    val rows: List<List<String>>,
    val columnCharWidths: List<Int>
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CsvTableView(
    csvContent: String,
    modifier: Modifier = Modifier,
    delimiter: Char = ','
) {
    val parsedTable by produceState<ParsedCsvTable?>(initialValue = null, csvContent, delimiter) {
        value = withContext(Dispatchers.Default) {
            parseCsvTable(csvContent, delimiter)
        }
    }

    val table = parsedTable
    if (table == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (table.header.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.csv_no_data), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val columnWidths = table.columnCharWidths.map { chars ->
        (chars.coerceIn(8, 30) * 8.5f * fontScale + 24f).dp.coerceIn(88.dp, 280.dp)
    }
    val totalTableWidth = columnWidths.fold(0.dp) { acc, w -> acc + w } + 16.dp
    val horizontalScrollState = rememberScrollState()
    val borderColor = MaterialTheme.colorScheme.outlineVariant

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val contentWidth = maxOf(maxWidth, totalTableWidth)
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
                    contentPadding = PaddingValues(8.dp)
                ) {
                    // 粘性冻结表头，所有列采用共享列宽严格垂直对齐
                    stickyHeader(key = "csv_header") {
                        Row(
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .border(0.5.dp, borderColor)
                        ) {
                            table.header.forEachIndexed { colIdx, cell ->
                                Box(
                                    modifier = Modifier
                                        .width(columnWidths[colIdx])
                                        .border(0.5.dp, borderColor)
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = cell,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(table.rows, key = { index, _ -> index }) { index, row ->
                        val bg = if (index % 2 == 0) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }
                        Row(
                            modifier = Modifier
                                .background(bg)
                                .border(0.5.dp, borderColor)
                        ) {
                            row.forEachIndexed { colIdx, cell ->
                                Box(
                                    modifier = Modifier
                                        .width(columnWidths[colIdx])
                                        .border(0.5.dp, borderColor)
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = cell,
                                        style = MaterialTheme.typography.bodySmall,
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
        }
    }
}

/**
 * 完整 RFC 4180 CSV/TSV 解析器：
 * - 剥离 UTF-8 BOM；
 * - 支持双引号字段内嵌换行（`"a\nb"`）与 `""` 转义；
 * - 绝不对整行调用 `.trim()`，确保 TSV 首尾空列（`\t`）完整保留不串列；
 * - 将所有行补齐为统一列数并统计每列推荐宽度实现全表列对齐。
 */
internal fun parseCsvTable(content: String, delimiter: Char): ParsedCsvTable {
    val rawRows = parseCsv(content, delimiter)
    if (rawRows.isEmpty()) return ParsedCsvTable(emptyList(), emptyList(), emptyList())

    val colCount = rawRows.maxOf { it.size }.coerceAtLeast(1)
    val normalized = rawRows.map { row ->
        if (row.size == colCount) row
        else row + List(colCount - row.size) { "" }
    }

    val colWidths = IntArray(colCount) { 8 }
    val sampleLimit = minOf(normalized.size, 200)
    for (r in 0 until sampleLimit) {
        val row = normalized[r]
        for (c in 0 until colCount) {
            val len = row[c].substringBefore('\n').length
            if (len > colWidths[c]) colWidths[c] = len
        }
    }

    return ParsedCsvTable(
        header = normalized.first(),
        rows = normalized.drop(1),
        columnCharWidths = colWidths.toList()
    )
}

internal fun parseCsv(content: String, delimiter: Char): List<List<String>> {
    val source = content.removePrefix("\uFEFF")
    if (source.isEmpty()) return emptyList()

    val rows = mutableListOf<List<String>>()
    var currentRow = mutableListOf<String>()
    val cell = StringBuilder()
    var inQuotes = false
    var i = 0
    val n = source.length

    fun finishRow() {
        currentRow.add(cell.toString())
        cell.setLength(0)
        // 跳过纯空行（仅含 1 个空单元且无分隔符）
        if (currentRow.size > 1 || currentRow[0].isNotEmpty()) {
            rows.add(currentRow)
        }
        currentRow = mutableListOf()
    }

    while (i < n) {
        val c = source[i]
        if (inQuotes) {
            if (c == '"') {
                if (i + 1 < n && source[i + 1] == '"') {
                    cell.append('"')
                    i += 2
                } else {
                    inQuotes = false
                    i++
                }
            } else {
                cell.append(c)
                i++
            }
        } else {
            when {
                c == '"' && cell.isEmpty() -> {
                    inQuotes = true
                    i++
                }
                c == delimiter -> {
                    currentRow.add(cell.toString())
                    cell.setLength(0)
                    i++
                }
                c == '\r' -> {
                    if (i + 1 < n && source[i + 1] == '\n') i += 2 else i++
                    finishRow()
                }
                c == '\n' -> {
                    i++
                    finishRow()
                }
                else -> {
                    cell.append(c)
                    i++
                }
            }
        }
    }

    if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
        finishRow()
    }

    return rows
}
