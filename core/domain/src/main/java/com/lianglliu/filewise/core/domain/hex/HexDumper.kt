package com.lianglliu.filewise.core.domain.hex

/**
 * 单行十六进制转储。
 *
 * @param offset 该行首字节在文件中的绝对偏移
 * @param hex 十六进制对，空格分隔，如 "41 42 43"
 * @param ascii 可打印 ASCII 原样，其余以 '.' 占位
 */
data class HexLine(
    val offset: Long,
    val hex: String,
    val ascii: String
)

/**
 * 经典 hexdump 格式化器（纯 JVM，可毫秒级单测）。
 * 每行 [bytesPerLine] 字节；输入字节不足一行时末行按实际长度截断列。
 */
class HexDumper(private val bytesPerLine: Int = 16) {

    init {
        require(bytesPerLine > 0) { "bytesPerLine must be positive" }
    }

    fun dump(bytes: ByteArray, startOffset: Long): List<HexLine> {
        if (bytes.isEmpty()) return emptyList()
        val lines = ArrayList<HexLine>(bytes.size / bytesPerLine + 1)
        val hexBuilder = StringBuilder(bytesPerLine * 3)
        val asciiBuilder = StringBuilder(bytesPerLine)

        var i = 0
        while (i < bytes.size) {
            val lineEnd = minOf(i + bytesPerLine, bytes.size)
            hexBuilder.setLength(0)
            asciiBuilder.setLength(0)

            for (j in i until lineEnd) {
                val b = bytes[j].toInt() and 0xFF
                if (j > i) hexBuilder.append(' ')
                hexBuilder.append(HEX_DIGITS[b ushr 4]).append(HEX_DIGITS[b and 0x0F])
                asciiBuilder.append(if (b in 0x20..0x7E) b.toChar() else '.')
            }

            lines.add(HexLine(offset = startOffset + i, hex = hexBuilder.toString(), ascii = asciiBuilder.toString()))
            i = lineEnd
        }
        return lines
    }

    private companion object {
        const val HEX_DIGITS = "0123456789ABCDEF"
    }
}
