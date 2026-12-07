package com.lianglliu.filewise.core.domain.search

import com.lianglliu.filewise.core.domain.io.LineAnchor
import com.lianglliu.filewise.core.domain.io.TextWindowReader
import com.lianglliu.filewise.core.model.Limits
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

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
 * 单遍流式全文搜索：
 * - 仅打开一次输入流顺序扫描（O(N) I/O，彻底消除原每 512 行从 0 跳流的 O(N²) 开销）；
 * - 绝不经由展示层 10,000 字符截断，超长单行（如 50MB 压缩 JSON）按 64K 滑窗带重叠分块扫描，
 *   既不 OOM，又保证超长行 100% 可搜索且不会误匹配截断省略号 `"…"`。
 */
class StreamTextSearcher(
    @Suppress("UNUSED_PARAMETER")
    private val windowReader: TextWindowReader = TextWindowReader(),
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    suspend fun search(
        openStream: suspend () -> InputStream?,
        @Suppress("UNUSED_PARAMETER")
        anchors: List<LineAnchor>,
        charset: Charset,
        totalLines: Int,
        query: String,
        maxMatches: Int = Limits.SEARCH_MAX_MATCHES,
        ignoreCase: Boolean = true,
        checkCancelled: () -> Unit = {},
        onProgress: ((scannedLines: Int, matchesSoFar: Int) -> Unit)? = null
    ): StreamSearchResult = withContext(dispatcher) {
        if (query.isEmpty() || totalLines <= 0 || maxMatches <= 0) {
            return@withContext StreamSearchResult(emptyList(), 0, isTruncated = false, scannedLines = 0)
        }

        val stream = openStream()
            ?: return@withContext StreamSearchResult(emptyList(), 0, isTruncated = false, scannedLines = 0)

        val matches = mutableListOf<Int>()
        var totalMatches = 0
        var truncated = false
        var currentLine = 0
        var lineHasHit = false
        var scanned = 0
        var lineContentSeen = false

        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)

        val overlap = (query.length - 1).coerceAtLeast(0)
        val lineBuf = StringBuilder(minOf(CHUNK_CHARS + overlap + 64, 128 * 1024))
        val readBuf = CharArray(READ_BUF_CHARS)
        var isFirstChar = true

        fun flushLineChunk(isLineEnd: Boolean) {
            if (lineBuf.isEmpty()) return
            var searchFrom = 0
            while (searchFrom < lineBuf.length) {
                val found = lineBuf.indexOf(query, searchFrom, ignoreCase = ignoreCase)
                if (found == -1) break
                totalMatches++
                if (!lineHasHit) {
                    lineHasHit = true
                    if (matches.size < maxMatches) {
                        matches.add(currentLine)
                    } else {
                        truncated = true
                    }
                }
                searchFrom = found + query.length
            }
            if (isLineEnd) {
                lineBuf.setLength(0)
            } else if (overlap > 0 && lineBuf.length > overlap) {
                // 保留尾部 overlap 字符以捕获跨 chunk 边界的匹配，避免重复命中刚匹配过的尾部
                val keepStart = maxOf(lineBuf.length - overlap, searchFrom)
                if (keepStart < lineBuf.length) {
                    val tail = lineBuf.substring(keepStart)
                    lineBuf.setLength(0)
                    lineBuf.append(tail)
                } else {
                    lineBuf.setLength(0)
                }
            } else {
                lineBuf.setLength(0)
            }
        }

        stream.use { raw ->
            val reader = InputStreamReader(BufferedInputStream(raw, 64 * 1024), decoder)
            var stopScanning = false
            while (!stopScanning) {
                checkCancelled()
                val n = reader.read(readBuf)
                if (n == -1) break
                var i = 0
                if (isFirstChar && n > 0) {
                    isFirstChar = false
                    if (readBuf[0] == '\uFEFF') i = 1
                }
                while (i < n) {
                    val c = readBuf[i++]
                    if (c == '\n') {
                        // 去掉 CRLF 的尾部 \r
                        if (lineBuf.isNotEmpty() && lineBuf[lineBuf.length - 1] == '\r') {
                            lineBuf.setLength(lineBuf.length - 1)
                        }
                        flushLineChunk(isLineEnd = true)
                        currentLine++
                        scanned = currentLine
                        lineHasHit = false
                        lineContentSeen = false
                        if (scanned % PROGRESS_INTERVAL_LINES == 0) {
                            checkCancelled()
                            onProgress?.invoke(scanned, totalMatches)
                        }
                        if (truncated && scanned % Limits.SEARCH_SCAN_BLOCK_LINES == 0) {
                            stopScanning = true
                            break
                        }
                        if (currentLine >= totalLines) {
                            stopScanning = true
                            break
                        }
                    } else {
                        lineContentSeen = true
                        lineBuf.append(c)
                        if (lineBuf.length >= CHUNK_CHARS) {
                            flushLineChunk(isLineEnd = false)
                        }
                    }
                }
            }

            if (!stopScanning && (lineBuf.isNotEmpty() || lineContentSeen) && currentLine < totalLines) {
                if (lineBuf.isNotEmpty() && lineBuf[lineBuf.length - 1] == '\r') {
                    lineBuf.setLength(lineBuf.length - 1)
                }
                flushLineChunk(isLineEnd = true)
                scanned = currentLine + 1
            }
        }

        onProgress?.invoke(scanned, totalMatches)

        StreamSearchResult(
            matchLines = matches,
            totalMatches = totalMatches,
            isTruncated = truncated,
            scannedLines = scanned
        )
    }

    private companion object {
        const val READ_BUF_CHARS = 32 * 1024
        const val CHUNK_CHARS = 64 * 1024
        const val PROGRESS_INTERVAL_LINES = 512
    }
}
