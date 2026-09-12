package com.lianglliu.filewise.core.domain

import com.lianglliu.filewise.core.domain.hex.HexDumper
import org.junit.Assert.assertEquals
import org.junit.Test

class HexDumperTest {

    private val dumper = HexDumper()

    @Test
    fun emptyInput_producesNoLines() {
        assertEquals(0, dumper.dump(ByteArray(0), startOffset = 0L).size)
    }

    @Test
    fun singleLine_formatMatchesClassicHexdump() {
        val bytes = "ABC".toByteArray(Charsets.US_ASCII)
        val lines = dumper.dump(bytes, startOffset = 0L)

        assertEquals(1, lines.size)
        val line = lines[0]
        assertEquals(0L, line.offset)
        assertEquals("41 42 43", line.hex)
        assertEquals("ABC", line.ascii)
    }

    @Test
    fun nonPrintableBytes_renderAsDot() {
        val bytes = byteArrayOf(0x00, 0x1F, 0x7F, (0xFF.toByte()), 0x41)
        val line = dumper.dump(bytes, startOffset = 0L)[0]
        assertEquals("00 1F 7F FF 41", line.hex)
        assertEquals("....A", line.ascii)
    }

    @Test
    fun multiPage_splitsAtBytesPerLine_withContiguousOffsets() {
        // 4096 字节 = HEX_PAGE_BYTES；每行 16 字节 → 256 行
        val bytes = ByteArray(4096) { it.toByte() }
        val lines = dumper.dump(bytes, startOffset = 0L)
        assertEquals(256, lines.size)
        assertEquals(0L, lines[0].offset)
        assertEquals(16L, lines[1].offset)
        assertEquals(4080L, lines[255].offset)
        assertEquals(16, lines[0].hex.split(' ').size)
        // 末行满 16 字节，ASCII 列全可打印点号之外的字符按内容判断长度即可
        assertEquals(16, lines[255].ascii.length)
    }

    @Test
    fun partialLastLine_padsNothing_trimsColumns() {
        val bytes = ByteArray(17) { 0x41 } // 'A' × 17
        val lines = dumper.dump(bytes, startOffset = 0L)
        assertEquals(2, lines.size)
        assertEquals("41", lines[1].hex)
        assertEquals("A", lines[1].ascii)
        assertEquals(16L, lines[1].offset)
    }

    @Test
    fun nonzeroStartOffset_reflectedInOffsets() {
        val lines = dumper.dump(ByteArray(3), startOffset = 0x1A2B_0000L)
        assertEquals(0x1A2B_0000L, lines[0].offset)
    }
}
