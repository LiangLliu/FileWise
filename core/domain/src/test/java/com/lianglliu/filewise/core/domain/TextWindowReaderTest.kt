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
}
