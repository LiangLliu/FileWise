package com.lianglliu.filewise.core.domain

import com.lianglliu.filewise.core.domain.io.LineIndexer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.concurrent.CancellationException

class LineIndexerTest {

    private val indexer = LineIndexer(anchorStep = 2)

    private fun index(data: String, charset: Charset = StandardCharsets.UTF_8) =
        indexer.indexStream(ByteArrayInputStream(data.toByteArray(charset)), charset)

    @Test
    fun emptyStream_hasZeroLines() {
        val result = index("")
        assertEquals(0, result.totalLines)
        assertEquals(0, result.totalBytes)
        assertFalse(result.isTruncated)
    }

    @Test
    fun trailingNewline_doesNotCreatePhantomLine() {
        val result = index("a\nb\n")
        assertEquals(2, result.totalLines)
    }

    @Test
    fun missingTrailingNewline_countsFinalLine() {
        val result = index("a\nb")
        assertEquals(2, result.totalLines)
    }

    @Test
    fun anchors_recordCorrectByteOffsets() {
        // anchorStep = 2 → anchors at line 0, 2, 4
        val data = "l1\nl22\nl333\nl4444\n"
        val result = index(data)
        assertEquals(4, result.totalLines)
        assertEquals(3, result.anchors.size)
        assertEquals(0L, result.anchors[0].byteOffset)
        // "l1\nl22\n" = 7 bytes
        assertEquals(7L, result.anchors[1].byteOffset)
        assertEquals(2, result.anchors[1].lineIndex)
        // + "l333\nl4444\n" = 11 more
        assertEquals(18L, result.anchors[2].byteOffset)
        assertEquals(4, result.anchors[2].lineIndex)
    }

    @Test
    fun maxBytes_truncatesAndFlags() {
        val result = indexer.indexStream(
            ByteArrayInputStream("a\nb\nc\nd\n".toByteArray()),
            maxBytes = 4
        )
        assertTrue(result.isTruncated)
        assertEquals(4L, result.totalBytes)
        assertEquals(2, result.totalLines)
    }

    @Test
    fun gb18030_multibyteSafeByteScan() {
        val data = "你好\n世界\n"
        val result = index(data, Charset.forName("GB18030"))
        assertEquals(2, result.totalLines)
        assertEquals(2, result.anchors.size)
    }

    @Test
    fun utf16LE_withBom_scansAlignedUnits() {
        val data = "abc\ndef\n"
        val result = index(data, StandardCharsets.UTF_16LE) // String() 不写 BOM，手动加
        // 无 BOM 的纯 LE 流也应正确扫描
        assertEquals(2, result.totalLines)
        // anchorStep=2：line 2（EOF 处）记录锚点；"abc\ndef\n" = 16 bytes，偶数对齐
        assertEquals(2, result.anchors[1].lineIndex)
        assertEquals(16L, result.anchors[1].byteOffset)
    }

    @Test
    fun utf16BE_withBom_scansAlignedUnits() {
        val bom = byteArrayOf(0xFE.toByte(), 0xFF.toByte())
        val text = "abc\ndef\n".toByteArray(StandardCharsets.UTF_16BE)
        val bytes = bom + text
        val result = indexer.indexStream(ByteArrayInputStream(bytes), StandardCharsets.UTF_16BE)
        assertEquals(2, result.anchors[1].lineIndex)
        assertEquals(2 + 16, result.anchors[1].byteOffset) // BOM + "abc\ndef\n"
    }

    @Test
    fun utf16_newlineInsideCodeUnit_neverFalsePositive() {
        // U+0A00 在 BE 下为 0A 00 —— 字节级扫描会误判，码元扫描不会
        val text = "\u0A00\nx\n"
        val bytes = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) +
            text.toByteArray(StandardCharsets.UTF_16BE)
        val result = indexer.indexStream(ByteArrayInputStream(bytes), StandardCharsets.UTF_16BE)
        assertEquals(2, result.totalLines)
    }

    @Test(expected = CancellationException::class)
    fun cancellation_throwsImmediately() {
        indexer.indexStream(
            ByteArrayInputStream("a\nb\n".toByteArray()),
            checkCancelled = { throw CancellationException("cancelled") }
        )
    }

    @Test
    fun utf16Le_0xFFByteAt64kChunkBoundary_doesNotLoseLineAlignment() {
        // 回归测试：U+00FF (FF 00) 跨 65536 字节缓冲边界时，旧实现的 carry = -1 哨兵会与 0xFF 冲突丢字节导致错位
        val sb = StringBuilder()
        // 填充 32767 个 ASCII 字符（65534 字节）+ 1 个 U+FF0A（在 LE 下为 0A FF）或 U+00FF 跨边界
        // 让第 65535 字节为 0xFF（奇数字节末尾），第 65536 字节为 0x00，紧接换行 \n
        // 使用 chunked stream 在恰好 65535 字节处切分 read()
        val payload = "\u00FF\nsecond\n".toByteArray(StandardCharsets.UTF_16LE)
        val prefix = "a".repeat(32767).toByteArray(StandardCharsets.UTF_16LE) // 65534 bytes
        val all = prefix + payload
        // 强制第一次 read 返回 65535 字节，令 0xFF 成为 carry 字节
        val splitStream = object : java.io.InputStream() {
            private var pos = 0
            override fun read(): Int = if (pos < all.size) all[pos++].toInt() and 0xFF else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos >= all.size) return -1
                val chunk = if (pos == 0) minOf(len, 65535, all.size) else minOf(len, all.size - pos)
                System.arraycopy(all, pos, b, off, chunk)
                pos += chunk
                return chunk
            }
        }
        val result = LineIndexer(anchorStep = 1).indexStream(splitStream, StandardCharsets.UTF_16LE)
        assertEquals(2, result.totalLines)
        assertEquals(StandardCharsets.UTF_16LE, result.charset)
        // line 1 起始偏移应为 65534 + 4 (\u00FF + \n) = 65538
        assertEquals(65538L, result.anchors[1].byteOffset)
    }

    @Test
    fun utf16GenericCharset_resolvesConcreteEndiannessFromBom() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "hi\nbye\n".toByteArray(StandardCharsets.UTF_16LE)
        val result = indexer.indexStream(ByteArrayInputStream(bytes), StandardCharsets.UTF_16)
        assertEquals(2, result.totalLines)
        assertEquals(StandardCharsets.UTF_16LE, result.charset)
    }
}
