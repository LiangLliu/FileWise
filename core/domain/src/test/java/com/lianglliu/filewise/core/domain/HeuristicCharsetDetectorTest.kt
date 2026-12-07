package com.lianglliu.filewise.core.domain

import com.lianglliu.filewise.core.domain.charset.HeuristicCharsetDetector
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class HeuristicCharsetDetectorTest {

    private val detector = HeuristicCharsetDetector()

    @Test
    fun emptyBytes_defaultsToUtf8() {
        assertEquals(StandardCharsets.UTF_8, detector.detect(byteArrayOf()))
    }

    @Test
    fun utf8Bom_detectedAsUtf8() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 'a'.code.toByte())
        assertEquals(StandardCharsets.UTF_8, detector.detect(bytes))
    }

    @Test
    fun utf16BeBom_detectedAsUtf16Be() {
        val bytes = byteArrayOf(0xFE.toByte(), 0xFF.toByte(), 0x00, 'a'.code.toByte())
        assertEquals(StandardCharsets.UTF_16BE, detector.detect(bytes))
    }

    @Test
    fun utf16LeBom_detectedAsUtf16Le() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 'a'.code.toByte(), 0x00)
        assertEquals(StandardCharsets.UTF_16LE, detector.detect(bytes))
    }

    @Test
    fun asciiText_detectedAsUtf8() {
        val bytes = "Hello, FileWise!".toByteArray(StandardCharsets.US_ASCII)
        assertEquals(StandardCharsets.UTF_8, detector.detect(bytes))
    }

    @Test
    fun validUtf8ChineseText_detectedAsUtf8() {
        val bytes = "你好，世界！这是一段标准的 UTF-8 编码文本。".toByteArray(StandardCharsets.UTF_8)
        assertEquals(StandardCharsets.UTF_8, detector.detect(bytes))
    }

    @Test
    fun gb18030ChineseText_detectedAsGb18030() {
        val gbCharset = Charset.forName("GB18030")
        val bytes = "你好世界，这是中文GB18030编码文本".toByteArray(gbCharset)
        assertEquals(gbCharset, detector.detect(bytes))
    }

    @Test
    fun bomlessUtf16LeAscii_detectedAsUtf16Le() {
        val bytes = "Hello, FileWise!".toByteArray(StandardCharsets.UTF_16LE)
        assertEquals(StandardCharsets.UTF_16LE, detector.detect(bytes))
    }

    @Test
    fun bomlessUtf16BeAscii_detectedAsUtf16Be() {
        val bytes = "Hello, FileWise!".toByteArray(StandardCharsets.UTF_16BE)
        assertEquals(StandardCharsets.UTF_16BE, detector.detect(bytes))
    }

    @Test
    fun largeGb18030TruncatedAtSampleBoundary_detectedAsGb18030() {
        val gb = Charset.forName("GB18030")
        // 超过 16KB 且在边界恰好截断一个 2 字节汉字（前缀 1 字节 ASCII 使第 16384 字节落于汉字中间）
        val text = "a" + "中文测试内容".repeat(3000)
        val sample = text.toByteArray(gb).copyOf(16 * 1024)
        assertEquals(gb, detector.detect(sample))
    }

    @Test
    fun shortNonUtf8Gb18030_notMisclassifiedAsUtf8() {
        val gb = Charset.forName("GB18030")
        // 单字 GB18030 字节（例如 '中' = D6 D0），UTF-8 下非法，不应被误放行成 UTF-8 截断尾巴
        val bytes = "中".toByteArray(gb)
        assertEquals(gb, detector.detect(bytes))
    }

    @Test
    fun utf32LeBom_notMisdetectedAsUtf16Le() {
        val utf32Le = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00, 0x00, 'A'.code.toByte(), 0x00, 0x00, 0x00)
        val detected = detector.detect(utf32Le)
        assertEquals("UTF-32LE", detected.name())
    }

    @Test
    fun bomlessUtf16Le_withCjkZeroLowByte_stillDetected() {
        // U+4E00 ('一') 在 UTF-16LE 下为 00 4E，包含 1 个偶数位 0x00；混在 ASCII 中仍应识别为 UTF-16LE
        val bytes = "Hello, FileWise 一!".toByteArray(StandardCharsets.UTF_16LE)
        assertEquals(StandardCharsets.UTF_16LE, detector.detect(bytes))
    }
}
