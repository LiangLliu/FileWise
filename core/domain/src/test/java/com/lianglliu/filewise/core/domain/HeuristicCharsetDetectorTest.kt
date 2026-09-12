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
}
