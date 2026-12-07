package com.lianglliu.filewise.core.domain.io

import com.lianglliu.filewise.core.model.Limits
import java.io.InputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

data class LineAnchor(val lineIndex: Int, val byteOffset: Long)

/**
 * 流式行索引器：单遍扫描字节流，每 [anchorStep] 行记录一个字节偏移锚点。
 *
 * - 8-bit 字符集（UTF-8 / GB18030 / Big5 / Shift_JIS 等）：按 0x0A 字节扫描。
 * - UTF-16：按 2 字节码元与真实字节序扫描 U+000A；
 *   跨 chunk 的半码元以无符号 `0..255` 存储（彻底修复有符号 `-1 == 0xFF` 冲突），
 *   并在解析 BOM 后返回具体字节序字符集（`UTF-16LE` / `UTF-16BE`），避免随机跳转后乱码。
 */
class LineIndexer(private val anchorStep: Int = Limits.LINE_INDEX_ANCHOR_STEP) {

    init {
        require(anchorStep > 0) { "anchorStep must be positive" }
    }

    data class IndexResult(
        val totalLines: Int,
        val totalBytes: Long,
        val anchors: List<LineAnchor>,
        val isTruncated: Boolean,
        val charset: Charset
    )

    fun indexStream(
        inputStream: InputStream,
        charset: Charset = StandardCharsets.UTF_8,
        maxBytes: Long = Long.MAX_VALUE,
        checkCancelled: () -> Unit = {},
        onProgress: ((indexedLines: Int, indexedBytes: Long) -> Unit)? = null
    ): IndexResult {
        require(maxBytes >= 0L) { "maxBytes must be non-negative" }
        return if (isUtf16(charset)) {
            indexUtf16(inputStream, charset, maxBytes, checkCancelled, onProgress)
        } else {
            indexByteOriented(inputStream, charset, maxBytes, checkCancelled, onProgress)
        }
    }

    private fun indexByteOriented(
        inputStream: InputStream,
        charset: Charset,
        maxBytes: Long,
        checkCancelled: () -> Unit,
        onProgress: ((Int, Long) -> Unit)?
    ): IndexResult {
        val buffer = ByteArray(BUFFER_SIZE)
        val anchors = mutableListOf(LineAnchor(lineIndex = 0, byteOffset = 0L))
        var totalLines = 0
        var totalBytes = 0L
        var truncated = false
        var lastByte = -1

        while (true) {
            checkCancelled()
            val bytesRead = inputStream.read(buffer)
            if (bytesRead == -1) break

            val remaining = maxBytes - totalBytes
            val limit = if (remaining < bytesRead) remaining.toInt() else bytesRead
            for (j in 0 until limit) {
                val b = buffer[j]
                if (b == NEWLINE_BYTE) {
                    if (totalLines < Int.MAX_VALUE) {
                        totalLines++
                        if (totalLines % anchorStep == 0) {
                            anchors.add(LineAnchor(lineIndex = totalLines, byteOffset = totalBytes + j + 1L))
                        }
                    }
                }
                lastByte = b.toInt() and 0xFF
            }
            totalBytes += limit
            truncated = limit < bytesRead
            onProgress?.invoke(totalLines, totalBytes)
            if (truncated) break
        }

        val finalLines = if (totalBytes > 0 && lastByte != (NEWLINE_BYTE.toInt() and 0xFF)) {
            (totalLines + 1).coerceAtLeast(totalLines)
        } else {
            totalLines
        }
        return IndexResult(finalLines, totalBytes, anchors, truncated, charset)
    }

    private fun indexUtf16(
        inputStream: InputStream,
        charset: Charset,
        maxBytes: Long,
        checkCancelled: () -> Unit,
        onProgress: ((Int, Long) -> Unit)?
    ): IndexResult {
        val buffer = ByteArray(BUFFER_SIZE)
        val anchors = mutableListOf(LineAnchor(lineIndex = 0, byteOffset = 0L))
        var totalLines = 0
        var totalBytes = 0L
        var payloadBytes = 0L
        var truncated = false
        // 按 Java 规范，无 BOM 的通用 UTF-16 默认 Big-Endian
        var bigEndian = charset != StandardCharsets.UTF_16LE
        var resolvedCharset = charset
        var bomChecked = false
        var pendingFirstByte = -1 // 处理首次 read 仅返回 1 字节的 BOM 场景
        var carry = -1 // 跨 chunk 的半个码元，严格存为 0..255（-1 表示无结转）
        var lastUnitIsNewline = false

        while (true) {
            checkCancelled()
            val bytesRead = inputStream.read(buffer)
            if (bytesRead == -1) break

            val remaining = maxBytes - totalBytes
            val limit = if (remaining < bytesRead) remaining.toInt() else bytesRead
            if (limit < bytesRead) truncated = true

            var i = 0
            // 处理流头部的 2 字节 BOM（兼容首次 read 仅读到 1 字节的情况）
            if (!bomChecked && limit > 0) {
                if (pendingFirstByte == -1 && limit == 1) {
                    pendingFirstByte = buffer[0].toInt() and 0xFF
                    totalBytes += 1
                    onProgress?.invoke(totalLines, totalBytes)
                    if (truncated) break
                    continue
                }
                val b0 = if (pendingFirstByte != -1) pendingFirstByte else (buffer[0].toInt() and 0xFF)
                val b1 = if (pendingFirstByte != -1) (buffer[0].toInt() and 0xFF) else (buffer[1].toInt() and 0xFF)
                bomChecked = true
                if (b0 == 0xFE && b1 == 0xFF) {
                    bigEndian = true
                    resolvedCharset = StandardCharsets.UTF_16BE
                    i = if (pendingFirstByte != -1) 1 else 2
                    pendingFirstByte = -1
                } else if (b0 == 0xFF && b1 == 0xFE) {
                    bigEndian = false
                    resolvedCharset = StandardCharsets.UTF_16LE
                    i = if (pendingFirstByte != -1) 1 else 2
                    pendingFirstByte = -1
                } else {
                    if (charset == StandardCharsets.UTF_16) {
                        resolvedCharset = StandardCharsets.UTF_16BE
                    }
                    if (pendingFirstByte != -1) {
                        carry = pendingFirstByte
                        pendingFirstByte = -1
                    }
                }
            }

            while (i < limit) {
                val first: Int
                if (carry == -1) {
                    if (i + 1 >= limit) {
                        carry = buffer[i].toInt() and 0xFF
                        i++
                        break
                    }
                    first = buffer[i].toInt() and 0xFF
                    i++
                } else {
                    first = carry
                    carry = -1
                }
                val second = buffer[i].toInt() and 0xFF
                i++
                payloadBytes += 2
                val unit = if (bigEndian) (first shl 8) or second else (second shl 8) or first
                lastUnitIsNewline = unit == CHAR_NEWLINE
                if (lastUnitIsNewline && totalLines < Int.MAX_VALUE) {
                    totalLines++
                    if (totalLines % anchorStep == 0) {
                        anchors.add(LineAnchor(lineIndex = totalLines, byteOffset = totalBytes + i))
                    }
                }
            }

            totalBytes += limit
            onProgress?.invoke(totalLines, totalBytes)
            if (truncated) break
        }

        val hasTrailingOddByte = pendingFirstByte != -1 || carry != -1
        val finalLines = when {
            payloadBytes == 0L && !hasTrailingOddByte -> 0
            lastUnitIsNewline && !hasTrailingOddByte -> totalLines
            else -> (totalLines + 1).coerceAtLeast(totalLines)
        }
        return IndexResult(finalLines, totalBytes, anchors, truncated, resolvedCharset)
    }

    companion object {
        fun isUtf16(charset: Charset): Boolean = charset.name().startsWith("UTF-16", ignoreCase = true)

        private const val BUFFER_SIZE = 64 * 1024
        private const val NEWLINE_BYTE: Byte = 0x0A
        private const val CHAR_NEWLINE = 0x0A
    }
}
