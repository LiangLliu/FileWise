package com.lianglliu.filewise.core.domain.search

import com.lianglliu.filewise.core.domain.io.LineAnchor
import com.lianglliu.filewise.core.domain.io.TextWindowReader
import com.lianglliu.filewise.core.model.Limits
import java.io.InputStream
import java.nio.charset.Charset

data class StreamSearchResult(
    /** 命中行号（0-based，升序），最多 [Limits.SEARCH_MAX_MATCHES] 条。 */
    val matchLines: List<Int>,
    /** 实际命中总数（可能大于 matchLines.size）。 */
    val totalMatches: Int,
    /** true 表示命中数超过上限，结果被截断。 */
    val isTruncated: Boolean,
    val scannedLines: Int
)

/**
 * 流式全文搜索：复用 [TextWindowReader] 按锚点块顺序扫描全文件。
 * 窗口起止均为行对齐，解码不会在多字节字符中间截断，避免边界漏匹配。
 */
class StreamTextSearcher(
    private val windowReader: TextWindowReader = TextWindowReader()
) {

    suspend fun search(
        openStream: suspend () -> InputStream?,
        anchors: List<LineAnchor>,
        charset: Charset,
        totalLines: Int,
        query: String,
        maxMatches: Int = Limits.SEARCH_MAX_MATCHES,
        checkCancelled: () -> Unit = {},
        onProgress: ((scannedLines: Int, matchesSoFar: Int) -> Unit)? = null
    ): StreamSearchResult {
        if (query.isEmpty() || totalLines <= 0) {
            return StreamSearchResult(emptyList(), 0, isTruncated = false, scannedLines = 0)
        }

        val block = Limits.LINE_INDEX_ANCHOR_STEP
        val matcher = TextSearcher()
        val matches = mutableListOf<Int>()
        var totalMatches = 0
        var truncated = false
        var scanned = 0

        var startLine = 0
        while (startLine < totalLines) {
            checkCancelled()
            val window = windowReader.readWindow(openStream, anchors, charset, startLine, block)
            if (window.lines.isEmpty()) {
                if (window.isPartial) break else { startLine += block; continue }
            }
            for ((i, line) in window.lines.withIndex()) {
                val hits = matcher.search(line, query, ignoreCase = true)
                if (hits.isNotEmpty()) {
                    totalMatches += hits.size
                    if (matches.size < maxMatches) {
                        matches.add(startLine + i)
                    } else {
                        truncated = true
                    }
                }
            }
            scanned += window.lines.size
            onProgress?.invoke(scanned, totalMatches)
            if (truncated) break
            startLine += if (window.lines.isNotEmpty()) window.lines.size else block
        }

        return StreamSearchResult(
            matchLines = matches,
            totalMatches = totalMatches,
            isTruncated = truncated,
            scannedLines = scanned
        )
    }
}
