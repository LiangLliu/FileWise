package com.lianglliu.filewise.core.domain.io

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * 按绝对字节偏移的随机窗口读取（Hex 查看器等场景）。
 * 与 [TextWindowReader] 的差异：不做行/字符集语义，纯字节切片；
 * 每次读取打开全新输入流（ContentResolver 流不可 seek），循环中持续响应协程取消。
 */
class ByteWindowReader(
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    suspend fun readWindow(
        openStream: suspend () -> InputStream?,
        offset: Long,
        maxBytes: Long
    ): ByteArray? = withContext(dispatcher) {
        require(offset >= 0L) { "offset must be non-negative" }
        require(maxBytes >= 0L) { "maxBytes must be non-negative" }
        if (maxBytes == 0L) return@withContext ByteArray(0)
        val stream = openStream() ?: return@withContext null
        val ctx = currentCoroutineContext()
        stream.use { input ->
            skipFully(input, offset) { ctx.ensureActive() }
            readBounded(input, maxBytes) { ctx.ensureActive() }
        }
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
}
