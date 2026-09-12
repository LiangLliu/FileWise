package com.lianglliu.filewise.feature.viewer.text

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianglliu.filewise.core.designsystem.R

@Composable
fun CsvTableView(
    csvContent: String,
    delimiter: Char = ',',
    modifier: Modifier = Modifier
) {
    val tableData = remember(csvContent, delimiter) {
        parseCsv(csvContent, delimiter)
    }

    if (tableData.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.csv_no_data), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val header = tableData.first()
    val rows = tableData.drop(1)
    val horizontalScrollState = rememberScrollState()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .horizontalScroll(horizontalScrollState)
            .padding(8.dp)
    ) {
        // 表头
        item {
            Row(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                header.forEach { cell ->
                    Box(
                        modifier = Modifier
                            .widthIn(min = 100.dp, max = 240.dp)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = cell,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 2
                        )
                    }
                }
            }
        }

        // 数据行
        itemsIndexed(rows) { index, row ->
            val bg = if (index % 2 == 0) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
            Row(
                modifier = Modifier
                    .background(bg)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                row.forEach { cell ->
                    Box(
                        modifier = Modifier
                            .widthIn(min = 100.dp, max = 240.dp)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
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

private fun parseCsv(content: String, delimiter: Char): List<List<String>> {
    val lines = content.lines()
    val result = mutableListOf<List<String>>()
    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) continue
        result.add(parseLine(trimmed, delimiter))
    }
    return result
}

private fun parseLine(line: String, delimiter: Char): List<String> {
    val list = mutableListOf<String>()
    val sb = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
        val c = line[i]
        if (c == '"') {
            if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                sb.append('"')
                i++
            } else {
                inQuotes = !inQuotes
            }
        } else if (c == delimiter && !inQuotes) {
            list.add(sb.toString().trim())
            sb.setLength(0)
        } else {
            sb.append(c)
        }
        i++
    }
    list.add(sb.toString().trim())
    return list
}
