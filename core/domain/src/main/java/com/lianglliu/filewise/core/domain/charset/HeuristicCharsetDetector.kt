package com.lianglliu.filewise.core.domain.charset

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

class HeuristicCharsetDetector : CharsetDetector {
    override fun detect(bytes: ByteArray): Charset {
        if (bytes.isEmpty()) return Charsets.UTF_8
        // 先检查 4 字节 UTF-32 BOM，避免 FF FE 00 00 被误判为 UTF-16LE
        if (bytes.size >= 4) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() &&
                bytes[2] == 0x00.toByte() && bytes[3] == 0x00.toByte()
            ) {
                return runCatching { Charset.forName("UTF-32LE") }.getOrDefault(Charsets.UTF_8)
            }
            if (bytes[0] == 0x00.toByte() && bytes[1] == 0x00.toByte() &&
                bytes[2] == 0xFE.toByte() && bytes[3] == 0xFF.toByte()
            ) {
                return runCatching { Charset.forName("UTF-32BE") }.getOrDefault(Charsets.UTF_8)
            }
        }
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return Charsets.UTF_8
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return Charsets.UTF_16BE
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return Charsets.UTF_16LE

        // 无 BOM 的 UTF-16 启发式探测（Windows 日志/重定向常见）
        detectBomlessUtf16(bytes)?.let { return it }

        val sampleLen = minOf(bytes.size, SAMPLE_BYTES)
        // 调用方读取文件头探针（如 512B / 16KB）可能在多字节字符中间截断，≥ 512 字节时容忍末尾不完整序列
        val isTruncatedSample = bytes.size >= TRUNCATION_TOLERANCE_MIN_BYTES
        if (isValidUtf8(bytes, sampleLen, allowTrailingIncomplete = isTruncatedSample)) {
            return Charsets.UTF_8
        }
        if (isValidCharset(bytes, sampleLen, "GB18030", endOfInput = !isTruncatedSample)) {
            return Charset.forName("GB18030")
        }

        return Charsets.UTF_8
    }

    /**
     * 严格校验 UTF-8：拒绝过长编码、UTF-16 代理区（U+D800..U+DFFF）与超过 U+10FFFF 的非法码点；
     * 仅在采样窗口截断（[allowTrailingIncomplete] == true）时容忍末尾不完整序列。
     */
    private fun isValidUtf8(bytes: ByteArray, length: Int, allowTrailingIncomplete: Boolean): Boolean {
        var i = 0
        while (i < length) {
            val b1 = bytes[i].toInt() and 0xFF
            if (b1 <= 0x7F) {
                i++
                continue
            }
            val bytesNeeded = when {
                b1 in 0xC2..0xDF -> 2
                b1 in 0xE0..0xEF -> 3
                b1 in 0xF0..0xF4 -> 4
                else -> return false
            }
            if (i + bytesNeeded > length) {
                return allowTrailingIncomplete
            }
            val b2 = bytes[i + 1].toInt() and 0xFF
            // 首续字节边界校验（RFC 3629：防过长编码、代理码点与 >U+10FFFF）
            when (b1) {
                0xE0 -> if (b2 !in 0xA0..0xBF) return false
                0xED -> if (b2 !in 0x80..0x9F) return false
                0xF0 -> if (b2 !in 0x90..0xBF) return false
                0xF4 -> if (b2 !in 0x80..0x8F) return false
                else -> if (b2 !in 0x80..0xBF) return false
            }
            for (j in 2 until bytesNeeded) {
                val next = bytes[i + j].toInt() and 0xFF
                if (next !in 0x80..0xBF) return false
            }
            i += bytesNeeded
        }
        return true
    }

    /**
     * 使用 `CharsetDecoder.decode(inBuf, outBuf, endOfInput)` 校验目标字符集：
     * 当样本被截断在 16KB 边界时，`endOfInput = false` 会将末尾半个多字节汉字留在 `UNDERFLOW` 而不误报 `MalformedInput`。
     */
    private fun isValidCharset(
        bytes: ByteArray,
        length: Int,
        charsetName: String,
        endOfInput: Boolean
    ): Boolean {
        return try {
            val charset = Charset.forName(charsetName)
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val inBuf = ByteBuffer.wrap(bytes, 0, length)
            val outBuf = CharBuffer.allocate(minOf(length * 2, 65536).coerceAtLeast(64))
            while (inBuf.hasRemaining()) {
                outBuf.clear()
                val cr = decoder.decode(inBuf, outBuf, endOfInput)
                if (cr.isError) return false
                if (cr.isUnderflow) break
            }
            if (endOfInput) {
                outBuf.clear()
                if (decoder.flush(outBuf).isError) return false
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        private const val SAMPLE_BYTES = 16384
        private const val TRUNCATION_TOLERANCE_MIN_BYTES = 512

        /**
         * 探测无 BOM 的 UTF-16LE / UTF-16BE 文本（允许少量 CJK 如 '一' U+4E00 带来 ≤5% 的对侧零字节，
         * 同时校验非零槽位字符可打印性以排除纯二进制 16-bit 整数数组）。
         */
        fun detectBomlessUtf16(bytes: ByteArray): Charset? {
            val scanLen = minOf(bytes.size, 512) and 1.inv() // 偶数对齐
            if (scanLen < 4) return null
            val pairs = scanLen / 2
            var evenZeros = 0
            var oddZeros = 0
            var printableLe = 0
            var printableBe = 0

            for (p in 0 until pairs) {
                val b0 = bytes[p * 2].toInt() and 0xFF
                val b1 = bytes[p * 2 + 1].toInt() and 0xFF
                if (b0 == 0) evenZeros++
                if (b1 == 0) oddZeros++
                if (b1 == 0 && isPrintableAsciiOrWs(b0)) printableLe++
                if (b0 == 0 && isPrintableAsciiOrWs(b1)) printableBe++
            }

            val oppositeCap = if (pairs >= 8) maxOf(1, (pairs * 0.05f).toInt()) else 0
            val minMatch = maxOf(2, (pairs * 0.5f).toInt())
            if (oddZeros >= minMatch && evenZeros <= oppositeCap && oddZeros > evenZeros * 4 && printableLe >= minMatch) {
                return Charsets.UTF_16LE
            }
            if (evenZeros >= minMatch && oddZeros <= oppositeCap && evenZeros > oddZeros * 4 && printableBe >= minMatch) {
                return Charsets.UTF_16BE
            }
            return null
        }

        private fun isPrintableAsciiOrWs(b: Int): Boolean =
            b == 0x09 || b == 0x0A || b == 0x0D || b in 0x20..0x7E
    }
}
