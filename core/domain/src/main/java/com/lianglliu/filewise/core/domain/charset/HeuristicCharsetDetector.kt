package com.lianglliu.filewise.core.domain.charset

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

class HeuristicCharsetDetector : CharsetDetector {
    override fun detect(bytes: ByteArray): Charset {
        if (bytes.isEmpty()) return Charsets.UTF_8
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) return Charsets.UTF_8
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return Charsets.UTF_16BE
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return Charsets.UTF_16LE

        val sampleLen = minOf(bytes.size, 16384)
        if (isValidUtf8(bytes, sampleLen)) return Charsets.UTF_8
        if (isValidCharset(bytes, sampleLen, "GB18030")) return Charset.forName("GB18030")

        return Charsets.UTF_8
    }

    private fun isValidUtf8(bytes: ByteArray, length: Int): Boolean {
        var i = 0
        while (i < length) {
            val b1 = bytes[i].toInt() and 0xFF
            if (b1 <= 0x7F) { i++; continue }
            val bytesNeeded = when {
                b1 in 0xC2..0xDF -> 2
                b1 in 0xE0..0xEF -> 3
                b1 in 0xF0..0xF4 -> 4
                else -> return false
            }
            if (i + bytesNeeded > length) break
            for (j in 1 until bytesNeeded) {
                val next = bytes[i + j].toInt() and 0xFF
                if (next !in 0x80..0xBF) return false
            }
            i += bytesNeeded
        }
        return true
    }

    private fun isValidCharset(bytes: ByteArray, length: Int, charsetName: String): Boolean {
        return try {
            val charset = Charset.forName(charsetName)
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val buffer = ByteBuffer.wrap(bytes, 0, length)
            decoder.decode(buffer)
            true
        } catch (_: Throwable) { false }
    }
}
