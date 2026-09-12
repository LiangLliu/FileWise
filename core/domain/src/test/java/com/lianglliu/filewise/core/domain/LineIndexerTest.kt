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
}
