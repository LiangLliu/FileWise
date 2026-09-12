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
 *   这些字符集的多字节序列在数学上不可能包含 0x0A，因此字节级扫描与字符集无关，
 *   且锚点天然落在行边界上，窗口解码不会劈开多字节字符。
 * - UTF-16：0x0A 可能作为任意码元的高/低位字节出现，必须按 2 字节对齐扫描
 *   U+000A 码元；锚点保持偶数对齐，保证随机窗口解码不劈开码元。
 */
class LineIndexer(private val anchorStep: Int = Limits.LINE_INDEX_ANCHOR_STEP) {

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
    ): IndexResult = if (isUtf16(charset)) {
        indexUtf16(inputStream, charset, maxBytes, checkCancelled, onProgress)
    } else {
        indexByteOriented(inputStream, charset, maxBytes, checkCancelled, onProgress)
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
                    totalLines++
                    if (totalLines % anchorStep == 0) {
                        anchors.add(LineAnchor(lineIndex = totalLines, byteOffset = totalBytes + j + 1L))
                    }
                }
                lastByte = b.toInt()
            }
            totalBytes += limit
            truncated = limit < bytesRead
            onProgress?.invoke(totalLines, totalBytes)
            if (truncated) break
        }

        val finalLines = if (totalBytes > 0 && lastByte != NEWLINE_BYTE.toInt()) totalLines + 1 else totalLines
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
        var truncated = false
        var bigEndian = charset == StandardCharsets.UTF_16BE
        var bomSkipped = false
        var carry: Int = -1 // 跨 chunk 的半个码元
        var lastUnitIsNewline = false

        while (true) {
            checkCancelled()
            val bytesRead = inputStream.read(buffer)
            if (bytesRead == -1) break

            var start = 0
            if (!bomSkipped && totalBytes == 0L && bytesRead >= 2) {
                val b0 = buffer[0]
                val b1 = buffer[1]
                if (b0 == 0xFE.toByte() && b1 == 0xFF.toByte()) {
                    bigEndian = true; start = 2; bomSkipped = true
                } else if (b0 == 0xFF.toByte() && b1 == 0xFE.toByte()) {
                    bigEndian = false; start = 2; bomSkipped = true
                }
            }

            val remaining = maxBytes - totalBytes
            val limit = if (remaining < bytesRead - start) start + remaining.toInt() else bytesRead
            if (limit < bytesRead) truncated = true

            var i = start
            while (i < limit) {
                val first: Int
                if (carry == -1) {
                    if (i + 1 >= limit) {
                        carry = buffer[i].toInt()
                        i++
                        break
                    }
                    first = buffer[i].toInt()
                    i++
                } else {
                    first = carry
                    carry = -1
                }
                val second = buffer[i].toInt()
                i++
                val unit = if (bigEndian) ((first and 0xFF) shl 8) or (second and 0xFF)
                else ((second and 0xFF) shl 8) or (first and 0xFF)
                lastUnitIsNewline = unit == CHAR_NEWLINE
                if (lastUnitIsNewline) {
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

        val finalLines = when {
            totalBytes == 0L -> 0
            carry != -1 || lastUnitIsNewline -> totalLines
            else -> totalLines + 1
        }
        return IndexResult(finalLines, totalBytes, anchors, truncated, charset)
    }

    companion object {
        fun isUtf16(charset: Charset): Boolean = charset.name().startsWith("UTF-16")

        private const val BUFFER_SIZE = 64 * 1024
        private const val NEWLINE_BYTE: Byte = 0x0A
        private const val CHAR_NEWLINE = 0x0A
    }
}
