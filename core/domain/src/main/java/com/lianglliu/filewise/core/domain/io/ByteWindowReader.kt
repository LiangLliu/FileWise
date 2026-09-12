package com.lianglliu.filewise.core.domain.io

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * 按绝对字节偏移的随机窗口读取（Hex 查看器等场景）。
 * 与 [TextWindowReader] 的差异：不做行/字符集语义，纯字节切片；
 * 每次读取打开全新输入流（ContentResolver 流不可 seek）。
 *
 * @return 打开流失败时返回 null；偏移越过 EOF 返回空数组；其余返回 ≤ maxBytes 的实际字节。
 */
class ByteWindowReader(
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    suspend fun readWindow(
        openStream: suspend () -> InputStream?,
        offset: Long,
        maxBytes: Long
    ): ByteArray? = withContext(dispatcher) {
        val stream = openStream() ?: return@withContext null
        stream.use { input ->
            skipFully(input, offset)
            readBounded(input, maxBytes)
        }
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
}
