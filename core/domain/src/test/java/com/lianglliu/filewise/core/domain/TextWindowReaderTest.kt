package com.lianglliu.filewise.core.domain

import com.lianglliu.filewise.core.domain.io.LineAnchor
import com.lianglliu.filewise.core.domain.io.TextWindowReader
import com.lianglliu.filewise.core.model.Limits
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class TextWindowReaderTest {

    private val reader = TextWindowReader(maxWindowBytes = 64)

    private fun opener(data: ByteArray): suspend () -> java.io.InputStream? = {
        ByteArrayInputStream(data)
    }

    @Test
    fun windowFromStart_returnsAllLines() = runTest {
        val data = "a\nb\nc\n"
        val window = reader.readWindow(opener(data.toByteArray()), listOf(LineAnchor(0, 0)), StandardCharsets.UTF_8, 0, 10)
        assertEquals(listOf("a", "b", "c"), window.lines)
        assertFalse(window.isPartial)
    }

    @Test
    fun windowFromMidAnchor_skipsToCorrectLine() = runTest {
        val data = "l0\nl1\nl2\nl3\n"
        val anchors = listOf(LineAnchor(0, 0), LineAnchor(2, 6))
        val window = reader.readWindow(opener(data.toByteArray()), anchors, StandardCharsets.UTF_8, 2, 10)
        assertEquals(listOf("l2", "l3"), window.lines)
    }

    @Test
    fun windowWithoutTrailingNewline_keepsFinalLine() = runTest {
        val data = "a\nb"
        val window = reader.readWindow(opener(data.toByteArray()), listOf(LineAnchor(0, 0)), StandardCharsets.UTF_8, 0, 10)
        assertEquals(listOf("a", "b"), window.lines)
    }

    @Test
    fun crlf_handledWithoutCarriageReturn() = runTest {
        val data = "a\r\nb\r\n"
        val window = reader.readWindow(opener(data.toByteArray()), listOf(LineAnchor(0, 0)), StandardCharsets.UTF_8, 0, 10)
        assertEquals(listOf("a", "b"), window.lines)
    }

    @Test
    fun gb18030_decodedCorrectly() = runTest {
        val charset = Charset.forName("GB18030")
        val data = "你好\n世界\n"
        val window = reader.readWindow(opener(data.toByteArray(charset)), listOf(LineAnchor(0, 0)), charset, 0, 10)
        assertEquals(listOf("你好", "世界"), window.lines)
    }

    @Test
    fun utf16LE_windowFromAlignedAnchor() = runTest {
        val charset = StandardCharsets.UTF_16LE
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val data = bom + "abc\ndef\n".toByteArray(charset)
        // BOM + "abc\n" = 2 + 8 = 10
        val anchors = listOf(LineAnchor(0, 0), LineAnchor(1, 10))
        val window = reader.readWindow(opener(data), anchors, charset, 1, 10)
        assertEquals(listOf("def"), window.lines)
    }

    @Test
    fun utf16_bomStrippedFromFirstLine() = runTest {
        val charset = StandardCharsets.UTF_16LE
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val data = bom + "abc\n".toByteArray(charset)
        val window = reader.readWindow(opener(data), listOf(LineAnchor(0, 0)), charset, 0, 10)
        assertEquals(listOf("abc"), window.lines)
    }

    @Test
    fun oversizeLine_truncatedForDisplay() = runTest {
        val longLine = "x".repeat(20_000)
        val data = "$longLine\nend\n"
        val bigReader = TextWindowReader(maxWindowBytes = 64L * 1024)
        val window = bigReader.readWindow(opener(data.toByteArray()), listOf(LineAnchor(0, 0)), StandardCharsets.UTF_8, 0, 10)
        assertEquals(Limits.RENDER_LINE_CHARS_WRAPPED + 1, window.lines[0].length)
        assertTrue(window.lines[0].endsWith("…"))
        assertEquals("end", window.lines[1])
    }

    @Test
    fun byteBudgetExhausted_marksPartial() = runTest {
        val data = "a\n" + "y".repeat(200) + "\n"
        val window = reader.readWindow(opener(data.toByteArray()), listOf(LineAnchor(0, 0)), StandardCharsets.UTF_8, 0, 10)
        assertTrue(window.isPartial)
    }

    @Test
    fun openStreamFails_returnsEmptyPartialWindow() = runTest {
        val window = reader.readWindow({ null }, listOf(LineAnchor(0, 0)), StandardCharsets.UTF_8, 0, 10)
        assertTrue(window.lines.isEmpty())
        assertTrue(window.isPartial)
    }

    @Test
    fun utf16Be_skipLines_doesNotMiscountU0A00AsNewline() = runTest {
        val charset = StandardCharsets.UTF_16BE
        val bom = byteArrayOf(0xFE.toByte(), 0xFF.toByte())
        // Line 0 contains U+0A00 (bytes 0A 00), Line 1 is "target"
        val data = bom + "\u0A00abc\ntarget\n".toByteArray(charset)
        val bigReader = TextWindowReader(maxWindowBytes = 4096)
        val window = bigReader.readWindow(opener(data), listOf(LineAnchor(0, 0)), charset, startLine = 1, maxLines = 5)
        assertEquals(listOf("target"), window.lines)
    }

    @Test
    fun utf8MultiByteSplitAtWindowBoundary_doesNotEmitReplacementChar() = runTest {
        // 每行 1 个汉字 (3 字节) + \n (1 字节) = 4 字节；设置 maxWindowBytes = 5 恰好切在第二个汉字中间
        val tinyReader = TextWindowReader(maxWindowBytes = 5)
        val data = "中\n文\n测\n".toByteArray(StandardCharsets.UTF_8)
        val window = tinyReader.readWindow(opener(data), listOf(LineAnchor(0, 0)), StandardCharsets.UTF_8, 0, 10)
        assertTrue(window.isPartial)
        assertEquals("中", window.lines.first())
        assertFalse("Must not contain replacement char U+FFFD: ${window.lines}", window.lines.any { it.contains('\uFFFD') })
    }

    @Test
    fun readLinesPage_over512KBPageStillReturnsAll512LinesWithoutBlankGaps() = runTest {
        // 512 行 × ~2 KB = ~1 MB（远超 512 KB 单窗口上限），逐行流式分页不得丢弃后半页
        val payload = "A".repeat(2000)
        val content = buildString(512 * 2020) {
            for (i in 0 until 512) {
                append("L").append(i).append(':').append(payload).append('\n')
            }
        }
        val pageReader = TextWindowReader(maxWindowBytes = Limits.TEXT_WINDOW_MAX_BYTES)
        val lines = pageReader.readLinesPage(
            openStream = opener(content.toByteArray(StandardCharsets.UTF_8)),
            anchors = listOf(LineAnchor(0, 0)),
            charset = StandardCharsets.UTF_8,
            startLine = 0,
            maxLines = 512
        )
        assertEquals(512, lines.size)
        assertTrue(lines.first().startsWith("L0:"))
        assertTrue(lines.last().startsWith("L511:"))
    }

    @Test
    fun readLinesPage_hugeFirstLineTruncatedAndFollowingLinesPreserved() = runTest {
        val hugeLine = "Z".repeat(60_000)
        val data = "$hugeLine\nsecond\n\nfourth"
        val pageReader = TextWindowReader(maxDisplayChars = 256)
        val lines = pageReader.readLinesPage(
            openStream = opener(data.toByteArray(StandardCharsets.UTF_8)),
            anchors = listOf(LineAnchor(0, 0)),
            charset = StandardCharsets.UTF_8,
            startLine = 0,
            maxLines = 10
        )
        assertEquals(4, lines.size)
        assertTrue(lines[0].endsWith("…"))
        assertEquals(257, lines[0].length)
        assertEquals("second", lines[1])
        assertEquals("", lines[2])
        assertEquals("fourth", lines[3])
    }
}
