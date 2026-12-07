package com.lianglliu.filewise.feature.viewer.text

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.designsystem.theme.editorCodeTextStyle
import com.lianglliu.filewise.core.designsystem.theme.editorGutterTextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ParsedCsvTable(
    val header: List<String>,
    val rows: List<List<String>>,
    val columnCharWidths: List<Int>
)

private data class InspectedCell(
    val rowNumber: Int,
    val columnName: String,
    val value: String
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CsvTableView(
    csvContent: String,
    modifier: Modifier = Modifier,
    delimiter: Char = ',',
    editorFontSizeSp: Int = 12,
    onTableMeta: (rows: Int, cols: Int) -> Unit = { _, _ -> },
    onCopyCell: (String) -> Unit = {}
) {
    val parsedTable by produceState<ParsedCsvTable?>(initialValue = null, csvContent, delimiter) {
        value = withContext(Dispatchers.Default) {
            parseCsvTable(csvContent, delimiter)
        }
    }

    var inspectedCell by remember { mutableStateOf<InspectedCell?>(null) }

    val table = parsedTable
    LaunchedEffect(table) {
        if (table != null) {
            onTableMeta(table.rows.size, table.header.size)
        }
    }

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

    if (inspectedCell != null) {
        val cell = inspectedCell!!
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
        ModalBottomSheet(
            onDismissRequest = { inspectedCell = null },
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
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.csv_cell_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = stringResource(R.string.csv_cell_position, cell.rowNumber, cell.columnName.bidiIsolate()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                ) {
                    SelectionContainer {
                        Text(
                            text = cell.value.bidiIsolate(),
                            style = editorCodeTextStyle(editorFontSizeSp),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        )
                    }
                }
                Button(
                    onClick = {
                        onCopyCell(cell.value)
                        inspectedCell = null
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.action_copy))
                }
            }
        }
    }

    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val rowNumDigits = maxOf(2, table.rows.size.toString().length)
    val rowNumWidth = ((rowNumDigits * 8.5f * fontScale) + 20f).dp.coerceIn(44.dp, 84.dp)
    val columnWidths = table.columnCharWidths.map { chars ->
        (chars.coerceIn(8, 28) * (editorFontSizeSp * 0.68f) * fontScale + 24f).dp.coerceIn(88.dp, 280.dp)
    }
    val totalTableWidth = rowNumWidth + columnWidths.fold(0.dp) { acc, w -> acc + w } + 16.dp
    val horizontalScrollState = rememberScrollState()
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val cellTextStyle = editorCodeTextStyle(editorFontSizeSp)
    val gutterStyle = editorGutterTextStyle(editorFontSizeSp)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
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
                    stickyHeader(key = "csv_header") {
                        Row(
                            modifier = Modifier
                                .height(IntrinsicSize.Min)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(0.5.dp, borderColor)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .width(rowNumWidth)
                                    .fillMaxHeight()
                                    .border(0.5.dp, borderColor)
                                    .padding(horizontal = 6.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = "#",
                                    style = gutterStyle,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            table.header.forEachIndexed { colIdx, cell ->
                                Box(
                                    modifier = Modifier
                                        .width(columnWidths[colIdx])
                                        .fillMaxHeight()
                                        .border(0.5.dp, borderColor)
                                        .padding(horizontal = 10.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        text = cell.bidiIsolate(),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(table.rows, key = { index, _ -> index }) { index, row ->
                        val bg = if (index % 2 == 0) {
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }
                        Row(
                            modifier = Modifier
                                .height(IntrinsicSize.Min)
                                .background(bg)
                                .border(0.5.dp, borderColor)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(rowNumWidth)
                                    .fillMaxHeight()
                                    .border(0.5.dp, borderColor)
                                    .padding(horizontal = 6.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    style = gutterStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            row.forEachIndexed { colIdx, cell ->
                                val colHeader = table.header.getOrElse(colIdx) { "" }.ifBlank { "#${colIdx + 1}" }
                                Box(
                                    modifier = Modifier
                                        .width(columnWidths[colIdx])
                                        .fillMaxHeight()
                                        .border(0.5.dp, borderColor)
                                        .clickable(role = Role.Button) {
                                            inspectedCell = InspectedCell(
                                                rowNumber = index + 1,
                                                columnName = colHeader,
                                                value = cell
                                            )
                                        }
                                        .padding(horizontal = 10.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = cell.bidiIsolate(),
                                        style = cellTextStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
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
