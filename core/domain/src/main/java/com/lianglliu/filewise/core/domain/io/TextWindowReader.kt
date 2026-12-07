package com.lianglliu.filewise.core.domain.io

import com.lianglliu.filewise.core.model.Limits
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * 一次窗口读取的结果：从 [startLine] 起的完整行列表。
 *
 * @param lines 完整行（不含行尾换行符）；超长行按显示上限截断并追加省略号。
 * @param isPartial true 表示窗口字节预算耗尽导致返回行数不足或末行被截断。
 */
data class TextWindow(
    val startLine: Int,
    val lines: List<String>,
    val isPartial: Boolean
)

/**
 * 基于稀疏锚点的随机窗口读取器。
 *
 * - 锚点按行对齐，UTF-16 按真实字节序跳行与解码（修复 U+0A00 误判换行问题）；
 * - 窗口字节预算耗尽时使用 `CharsetDecoder(..., endOfInput = false)` 避免在窗口尾部劈开多字节字符产出 `\uFFFD`；
 * - 超长行截断安全避开 UTF-16 代理对边界；循环中持续响应协程取消。
 */
class TextWindowReader(
    private val maxWindowBytes: Long = Limits.TEXT_WINDOW_MAX_BYTES,
    private val maxDisplayChars: Int = Limits.RENDER_LINE_CHARS_WRAPPED,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    init {
        require(maxWindowBytes > 0L) { "maxWindowBytes must be positive" }
        require(maxDisplayChars > 0) { "maxDisplayChars must be positive" }
    }

    suspend fun readWindow(
        openStream: suspend () -> InputStream?,
        anchors: List<LineAnchor>,
        charset: Charset,
        startLine: Int,
        maxLines: Int
    ): TextWindow = withContext(dispatcher) {
        require(startLine >= 0) { "startLine must be non-negative" }
        require(maxLines > 0) { "maxLines must be positive" }
        val safeAnchors = if (anchors.isEmpty()) listOf(LineAnchor(0, 0L)) else anchors
        val anchor = floorAnchor(safeAnchors, startLine)
        val stream = openStream() ?: return@withContext TextWindow(startLine, emptyList(), isPartial = true)

        val ctx = currentCoroutineContext()
        stream.use { rawInput ->
            val input = if (rawInput is java.io.BufferedInputStream) {
                rawInput
            } else {
                java.io.BufferedInputStream(rawInput, 32 * 1024)
            }

            // 若传入通用 UTF-16 且从非 0 锚点跳转，先探查流首 2 字节 BOM 以确定真实字节序
            var effectiveCharset = charset
            val isUtf16 = LineIndexer.isUtf16(charset)
            if (isUtf16 && charset == StandardCharsets.UTF_16) {
                input.mark(2)
                val b0 = input.read()
                val b1 = input.read()
                input.reset()
                effectiveCharset = when {
                    b0 == 0xFF && b1 == 0xFE -> StandardCharsets.UTF_16LE
                    b0 == 0xFE && b1 == 0xFF -> StandardCharsets.UTF_16BE
                    else -> StandardCharsets.UTF_16BE
                }
            }
            val utf16BigEndian = effectiveCharset != StandardCharsets.UTF_16LE

            skipFully(input, anchor.byteOffset) { ctx.ensureActive() }
            // 若在 0 偏移且存在 UTF-16 BOM，跳行前先跳过 2 字节 BOM，确保码元对齐
            var bomSkippedInStream = false
            if (isUtf16 && anchor.byteOffset == 0L) {
                input.mark(2)
                val b0 = input.read()
                val b1 = input.read()
                if ((b0 == 0xFF && b1 == 0xFE) || (b0 == 0xFE && b1 == 0xFF)) {
                    bomSkippedInStream = true
                } else {
                    input.reset()
                }
            }

            val linesToSkip = (startLine - anchor.lineIndex).coerceAtLeast(0)
            skipLines(input, linesToSkip, isUtf16, utf16BigEndian) { ctx.ensureActive() }

            val bytes = readBounded(input, maxWindowBytes) { ctx.ensureActive() }
            val hasMoreData = bytes.size.toLong() == maxWindowBytes && peekByte(input) != -1

            // 若字节预算耗尽且流后仍有数据，采用 endOfInput=false 解码，避免尾端半个多字节字符变成 \uFFFD
            var text = decodeWindowBytes(bytes, effectiveCharset, endOfInput = !hasMoreData)
            if (!bomSkippedInStream && anchor.byteOffset == 0L && linesToSkip == 0 && text.isNotEmpty() && text[0] == BOM_CHAR) {
                text = text.substring(1)
            }

            val allLines = splitLines(text)
            val taken = allLines.take(maxLines)
            val budgetTruncated = hasMoreData && (
                allLines.size < maxLines ||
                    (allLines.size == maxLines && !endsWithNewline(bytes, isUtf16, utf16BigEndian))
                )
            val window = taken.map { truncateForDisplay(it, maxDisplayChars) }
            TextWindow(startLine, window, isPartial = budgetTruncated)
        }
    }

    /**
     * 逐行流式读取固定行数分页，避免单个 512 行分页因原始字节超过 [maxWindowBytes]
     * 而被截断为空行：单行超出展示上限后仅保留前缀显示字节，其余原始字节直接流式跳过至 `\n`，
     * 同时对整页字符总量施加内存保护上限。
     */
    suspend fun readLinesPage(
        openStream: suspend () -> InputStream?,
        anchors: List<LineAnchor>,
        charset: Charset,
        startLine: Int,
        maxLines: Int
    ): List<String> = withContext(dispatcher) {
        require(startLine >= 0) { "startLine must be non-negative" }
        require(maxLines > 0) { "maxLines must be positive" }
        val safeAnchors = if (anchors.isEmpty()) listOf(LineAnchor(0, 0L)) else anchors
        val anchor = floorAnchor(safeAnchors, startLine)
        val stream = openStream() ?: return@withContext emptyList()

        val ctx = currentCoroutineContext()
        stream.use { rawInput ->
            val input = if (rawInput is java.io.BufferedInputStream) {
                rawInput
            } else {
                java.io.BufferedInputStream(rawInput, 32 * 1024)
            }

            var effectiveCharset = charset
            val isUtf16 = LineIndexer.isUtf16(charset)
            if (isUtf16 && charset == StandardCharsets.UTF_16) {
                input.mark(2)
                val b0 = input.read()
                val b1 = input.read()
                input.reset()
                effectiveCharset = when {
                    b0 == 0xFF && b1 == 0xFE -> StandardCharsets.UTF_16LE
                    b0 == 0xFE && b1 == 0xFF -> StandardCharsets.UTF_16BE
                    else -> StandardCharsets.UTF_16BE
                }
            }
            val utf16BigEndian = effectiveCharset != StandardCharsets.UTF_16LE

            skipFully(input, anchor.byteOffset) { ctx.ensureActive() }
            var bomSkippedInStream = false
            if (isUtf16 && anchor.byteOffset == 0L) {
                input.mark(2)
                val b0 = input.read()
                val b1 = input.read()
                if ((b0 == 0xFF && b1 == 0xFE) || (b0 == 0xFE && b1 == 0xFF)) {
                    bomSkippedInStream = true
                } else {
                    input.reset()
                }
            }

            val linesToSkip = (startLine - anchor.lineIndex).coerceAtLeast(0)
            skipLines(input, linesToSkip, isUtf16, utf16BigEndian) { ctx.ensureActive() }

            val lines = ArrayList<String>(minOf(maxLines, 512))
            val lineBuffer = ByteArrayOutputStream(1024)
            var totalStoredChars = 0
            val pairBuf = ByteArray(2)

            for (lineIndex in 0 until maxLines) {
                ctx.ensureActive()
                val effectiveDisplayCap = if (totalStoredChars >= PAGE_SOFT_CHAR_BUDGET) {
                    minOf(maxDisplayChars, FALLBACK_LONG_PAGE_LINE_CHARS)
                } else {
                    maxDisplayChars
                }
                val perLineByteCap = (effectiveDisplayCap.toLong() * 4L + 16L).coerceAtLeast(1024L)
                lineBuffer.reset()
                var bytesRead = 0L
                var rawTruncated = false
                var sawNewline = false
                var ops = 0

                if (isUtf16) {
                    while (true) {
                        if ((++ops and 0x3FFF) == 0) ctx.ensureActive()
                        var pairRead = 0
                        while (pairRead < 2) {
                            val r = input.read(pairBuf, pairRead, 2 - pairRead)
                            if (r == -1) break
                            pairRead += r
                        }
                        if (pairRead == 0) break
                        if (pairRead == 1) {
                            if (bytesRead < perLineByteCap) {
                                lineBuffer.write(pairBuf[0].toInt() and 0xFF)
                            } else {
                                rawTruncated = true
                            }
                            bytesRead += 1
                            break
                        }
                        val b0 = pairBuf[0].toInt() and 0xFF
                        val b1 = pairBuf[1].toInt() and 0xFF
                        val unit = if (utf16BigEndian) (b0 shl 8) or b1 else (b1 shl 8) or b0
                        if (unit == 0x0A) {
                            sawNewline = true
                            break
                        }
                        if (bytesRead + 2 <= perLineByteCap) {
                            lineBuffer.write(b0)
                            lineBuffer.write(b1)
                        } else {
                            rawTruncated = true
                        }
                        bytesRead += 2
                    }
                } else {
                    while (true) {
                        if ((++ops and 0x7FFF) == 0) ctx.ensureActive()
                        val b = input.read()
                        if (b == -1) break
                        if (b == 0x0A) {
                            sawNewline = true
                            break
                        }
                        if (bytesRead < perLineByteCap) {
                            lineBuffer.write(b)
                        } else {
                            rawTruncated = true
                        }
                        bytesRead++
                    }
                }

                if (!sawNewline && bytesRead == 0L) break

                val rawBytes = lineBuffer.toByteArray()
                var decoded = decodeWindowBytes(rawBytes, effectiveCharset, endOfInput = !rawTruncated)
                if (!bomSkippedInStream && anchor.byteOffset == 0L && linesToSkip == 0 && lineIndex == 0 &&
                    decoded.isNotEmpty() && decoded[0] == BOM_CHAR
                ) {
                    decoded = decoded.substring(1)
                }
                if (!rawTruncated && decoded.endsWith('\r')) {
                    decoded = decoded.substring(0, decoded.length - 1)
                }
                val finalLine = if (decoded.length > effectiveDisplayCap) {
                    truncateForDisplay(decoded, effectiveDisplayCap)
                } else if (rawTruncated) {
                    decoded + "…"
                } else {
                    decoded
                }
                lines.add(finalLine)
                totalStoredChars += finalLine.length
            }
            lines
        }
    }

    private fun decodeWindowBytes(bytes: ByteArray, charset: Charset, endOfInput: Boolean): String {
        if (bytes.isEmpty()) return ""
        if (endOfInput) return String(bytes, charset)
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        val inBuf = ByteBuffer.wrap(bytes)
        val outBuf = CharBuffer.allocate((bytes.size * decoder.maxCharsPerByte()).toInt().coerceAtLeast(16))
        decoder.decode(inBuf, outBuf, false)
        outBuf.flip()
        return outBuf.toString()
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

    private fun skipFully(input: InputStream, byteOffset: Long, checkCancelled: () -> Unit) {
        var remaining = byteOffset
        var sink: ByteArray? = null
        while (remaining > 0) {
            checkCancelled()
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else {
                val buf = sink ?: ByteArray(64 * 1024).also { sink = it }
                val read = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (read == -1) return
                remaining -= read
            }
        }
    }

    private fun readBounded(input: InputStream, maxBytes: Long, checkCancelled: () -> Unit): ByteArray {
        val out = ByteArrayOutputStream(minOf(maxBytes, 1024L * 1024L).toInt())
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (total < maxBytes) {
            checkCancelled()
            val toRead = minOf(buffer.size.toLong(), maxBytes - total).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read == -1) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun peekByte(input: InputStream): Int = input.read()

    private fun endsWithNewline(bytes: ByteArray, isUtf16: Boolean, bigEndian: Boolean): Boolean {
        if (isUtf16) {
            if (bytes.size < 2) return false
            val b0 = bytes[bytes.size - 2].toInt() and 0xFF
            val b1 = bytes[bytes.size - 1].toInt() and 0xFF
            val unit = if (bigEndian) (b0 shl 8) or b1 else (b1 shl 8) or b0
            return unit == 0x0A
        }
        return bytes.isNotEmpty() && bytes[bytes.size - 1] == NEWLINE
    }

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
        if (e > start && source[e - 1] == '\r') e--
        return source.substring(start, e)
    }

    private fun truncateForDisplay(line: String, limit: Int): String {
        if (line.length <= limit) return line
        var cut = limit
        if (cut > 0 && Character.isHighSurrogate(line[cut - 1])) {
            cut--
        }
        return line.substring(0, cut) + "…"
    }

    private fun skipLines(
        input: InputStream,
        linesToSkip: Int,
        isUtf16: Boolean,
        bigEndian: Boolean,
        checkCancelled: () -> Unit
    ) {
        if (linesToSkip <= 0) return
        var remaining = linesToSkip
        var ops = 0
        if (isUtf16) {
            val buf = ByteArray(2)
            while (remaining > 0) {
                if ((++ops and 0x3FFF) == 0) checkCancelled()
                var read = 0
                while (read < 2) {
                    val r = input.read(buf, read, 2 - read)
                    if (r == -1) return
                    read += r
                }
                val b0 = buf[0].toInt() and 0xFF
                val b1 = buf[1].toInt() and 0xFF
                val unit = if (bigEndian) (b0 shl 8) or b1 else (b1 shl 8) or b0
                if (unit == 0x0A) {
                    remaining--
                }
            }
        } else {
            while (remaining > 0) {
                if ((++ops and 0x7FFF) == 0) checkCancelled()
                val b = input.read()
                if (b == -1) return
                if (b == 0x0A) remaining--
            }
        }
    }

    companion object {
        private const val NEWLINE: Byte = 0x0A
        private const val BOM_CHAR = '\uFEFF'
        private const val PAGE_SOFT_CHAR_BUDGET = 1_000_000
        private const val FALLBACK_LONG_PAGE_LINE_CHARS = 1024
    }
}
