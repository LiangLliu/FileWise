package com.lianglliu.filewise.core.domain.io

import com.lianglliu.filewise.core.model.Limits
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.Charset

/**
 * 一次窗口读取的结果：从 [startLine] 起的完整行列表。
 *
 * @param lines 完整行（不含行尾换行符）；超长行按显示上限截断并追加省略号。
 * @param isPartial true 表示窗口字节预算耗尽、最后一行被截断（数据仍在文件中，
 *   后续窗口从下一个锚点继续）。
 */
data class TextWindow(
    val startLine: Int,
    val lines: List<String>,
    val isPartial: Boolean
)

/**
 * 基于稀疏锚点的随机窗口读取器。
 *
 * 每次读取打开一个全新输入流（ContentResolver 流不可 seek），跳到
 * `startLine` 所在锚点的字节偏移后顺序解码。锚点保证行对齐，因此对任意
 * 8-bit 字符集与对齐过的 UTF-16 都不会劈开多字节字符。
 */
class TextWindowReader(
    private val maxWindowBytes: Long = Limits.TEXT_WINDOW_MAX_BYTES,
    private val maxDisplayChars: Int = Limits.RENDER_LINE_CHARS_WRAPPED,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    suspend fun readWindow(
        openStream: suspend () -> InputStream?,
        anchors: List<LineAnchor>,
        charset: Charset,
        startLine: Int,
        maxLines: Int
    ): TextWindow = withContext(dispatcher) {
        require(maxLines > 0) { "maxLines must be positive" }
        val safeAnchors = if (anchors.isEmpty()) listOf(LineAnchor(0, 0L)) else anchors
        val anchor = floorAnchor(safeAnchors, startLine)
        val stream = openStream() ?: return@withContext TextWindow(startLine, emptyList(), isPartial = true)

        stream.use { rawInput ->
            val input = if (rawInput is java.io.BufferedInputStream) rawInput else java.io.BufferedInputStream(rawInput, 32 * 1024)
            skipFully(input, anchor.byteOffset)
            val linesToSkip = (startLine - anchor.lineIndex).coerceAtLeast(0)
            val isUtf16 = charset.name().startsWith("UTF-16", ignoreCase = true)
            skipLines(input, linesToSkip, isUtf16)

            val bytes = readBounded(input, maxWindowBytes)
            val partial = bytes.size.toLong() == maxWindowBytes &&
                peekByte(input) != -1 &&
                !endsWithNewline(bytes)

            var text = String(bytes, charset)
            if (anchor.byteOffset == 0L && linesToSkip == 0 && text.isNotEmpty() && text[0] == BOM_CHAR) {
                text = text.substring(1)
            }

            val allLines = splitLines(text)
            val window = allLines.take(maxLines).map { truncateForDisplay(it) }
            TextWindow(startLine, window, isPartial = partial)
        }
    }

    private fun floorAnchor(anchors: List<LineAnchor>, startLine: Int): LineAnchor {
        var low = 0
        var high = anchors.size - 1
        var result = anchors[0]
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (anchors[mid].lineIndex <= startLine) {
                result = anchors[mid]
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    private fun skipFully(input: InputStream, byteOffset: Long) {
        var remaining = byteOffset
        val sink = ByteArray(64 * 1024)
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else {
                val read = input.read(sink, 0, minOf(sink.size.toLong(), remaining).toInt())
                if (read == -1) return
                remaining -= read
            }
        }
    }

    private fun readBounded(input: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream(minOf(maxBytes, 1024L * 1024L).toInt())
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (total < maxBytes) {
            val toRead = minOf(buffer.size.toLong(), maxBytes - total).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read == -1) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun peekByte(input: InputStream): Int = input.read()

    private fun endsWithNewline(bytes: ByteArray): Boolean =
        bytes.isNotEmpty() && bytes[bytes.size - 1] == NEWLINE

    private fun splitLines(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val normalized = if (text.endsWith("\n")) text.dropLast(1) else text
        if (normalized.isEmpty()) return listOf("")
        val lines = mutableListOf<String>()
        var start = 0
        for (i in normalized.indices) {
            if (normalized[i] == '\n') {
                lines.add(lineOf(normalized, start, i))
                start = i + 1
            }
        }
        lines.add(lineOf(normalized, start, normalized.length))
        return lines
    }

    private fun lineOf(source: String, start: Int, end: Int): String {
        var e = end
        if (e > start && source[e - 1] == '\r') e-- // 兼容 CRLF
        return source.substring(start, e)
    }

    private fun truncateForDisplay(line: String): String =
        if (line.length > maxDisplayChars) line.substring(0, maxDisplayChars) + "…" else line

    private fun skipLines(input: InputStream, linesToSkip: Int, isUtf16: Boolean) {
        if (linesToSkip <= 0) return
        var remaining = linesToSkip
        if (isUtf16) {
            val buf = ByteArray(2)
            while (remaining > 0) {
                var read = 0
                while (read < 2) {
                    val r = input.read(buf, read, 2 - read)
                    if (r == -1) return
                    read += r
                }
                val b0 = buf[0].toInt() and 0xFF
                val b1 = buf[1].toInt() and 0xFF
                if ((b0 == 0 && b1 == 0x0A) || (b0 == 0x0A && b1 == 0)) {
                    remaining--
                }
            }
        } else {
            while (remaining > 0) {
                val b = input.read()
                if (b == -1) return
                if (b == 0x0A) remaining--
            }
        }
    }

    companion object {
        private const val NEWLINE: Byte = 0x0A
        private const val BOM_CHAR = '\uFEFF'
    }
}
