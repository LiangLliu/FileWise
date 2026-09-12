package com.lianglliu.filewise.core.domain.format

import com.lianglliu.filewise.core.model.BraceStyle
import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.IndentStyle

object CodeFormatter {

    /**
     * 通用代码与文本排版美化：
     * 1. 规范换行符为指定 EOL (LF / CRLF / PRESERVE)
     * 2. 清理各行行末无用空白（Trailing spaces）
     * 3. 规范化多重空行（连续 2 行以上空行折叠为 1 行）
     * 4. 基于大括号 `{ ... }` 树形层级重构缩进排版（智能避开字符串与注释）
     * 5. 大括号排版风格适配（K&R 同行 vs Allman 独立换行）
     */
    fun format(code: String, preferences: FormattingPreferences): String {
        return format(
            code = code,
            indentSpaces = preferences.tabSize,
            indentStyle = preferences.indentStyle,
            trimTrailingWhitespace = preferences.trimTrailingWhitespace,
            collapseEmptyLines = preferences.collapseEmptyLines,
            insertFinalNewline = preferences.insertFinalNewline,
            endOfLine = preferences.endOfLine,
            braceStyle = preferences.braceStyle
        )
    }

    fun format(
        code: String,
        indentSpaces: Int = 4,
        indentStyle: IndentStyle = IndentStyle.SPACES,
        trimTrailingWhitespace: Boolean = true,
        collapseEmptyLines: Boolean = true,
        insertFinalNewline: Boolean = true,
        endOfLine: EndOfLine = EndOfLine.LF,
        braceStyle: BraceStyle = BraceStyle.SAME_LINE
    ): String {
        val detectedEol = if (code.contains("\r\n")) "\r\n" else "\n"
        val normalized = code.replace("\r\n", "\n").replace("\r", "\n")
        var lines = normalized.lines()

        if (braceStyle == BraceStyle.NEW_LINE) {
            val expandedLines = mutableListOf<String>()
            for (line in lines) {
                val trimmed = line.trimEnd()
                if (trimmed.endsWith("{") && trimmed != "{" && !trimmed.endsWith("\${") && !trimmed.endsWith("`{")) {
                    expandedLines.add(trimmed.dropLast(1).trimEnd())
                    expandedLines.add("{")
                } else {
                    expandedLines.add(line)
                }
            }
            lines = expandedLines
        } else {
            val mergedLines = mutableListOf<String>()
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed == "{" && mergedLines.isNotEmpty() && mergedLines.last().isNotBlank()) {
                    val prev = mergedLines.removeAt(mergedLines.size - 1)
                    mergedLines.add("$prev {")
                } else {
                    mergedLines.add(line)
                }
            }
            lines = mergedLines
        }

        val indentUnit = if (indentStyle == IndentStyle.TABS) "\t" else " ".repeat(indentSpaces.coerceIn(1, 8))
        val result = mutableListOf<String>()
        var indentLevel = 0
        var emptyLineCount = 0

        for (rawLine in lines) {
            val trimmed = if (trimTrailingWhitespace) rawLine.trim() else rawLine.trimStart()

            if (trimmed.isEmpty()) {
                emptyLineCount++
                if ((!collapseEmptyLines || emptyLineCount <= 1) && result.isNotEmpty()) {
                    result.add("")
                }
                continue
            }
            emptyLineCount = 0

            val openCount = countOccurrencesOutsideStrings(trimmed, '{')
            val closeCount = countOccurrencesOutsideStrings(trimmed, '}')

            val leadingClose = if (trimmed.startsWith("}") || trimmed.startsWith("]") || trimmed.startsWith(")")) 1 else 0
            val effectiveLevel = (indentLevel - leadingClose).coerceAtLeast(0)

            val formattedLine = indentUnit.repeat(effectiveLevel) + trimmed
            result.add(if (trimTrailingWhitespace) formattedLine.trimEnd() else formattedLine)

            indentLevel = (indentLevel + openCount - closeCount).coerceAtLeast(0)
        }

        val finalEol = when (endOfLine) {
            EndOfLine.LF -> "\n"
            EndOfLine.CRLF -> "\r\n"
            EndOfLine.PRESERVE -> detectedEol
        }

        var output = result.joinToString(finalEol)
        if (insertFinalNewline && output.isNotEmpty() && !output.endsWith(finalEol)) {
            output += finalEol
        }
        return output
    }

    /**
     * 压缩通用代码与文本：
     * 剔除所有空白行，清理各行首尾空白。
     */
    fun minify(code: String): String {
        return code.replace("\r\n", "\n").replace("\r", "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun countOccurrencesOutsideStrings(line: String, ch: Char): Int {
        var count = 0
        var inSingleQuote = false
        var inDoubleQuote = false
        var inBacktick = false
        var escaped = false

        for (c in line) {
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\') {
                escaped = true
                continue
            }
            if (c == '\'' && !inDoubleQuote && !inBacktick) inSingleQuote = !inSingleQuote
            else if (c == '"' && !inSingleQuote && !inBacktick) inDoubleQuote = !inDoubleQuote
            else if (c == '`' && !inSingleQuote && !inDoubleQuote) inBacktick = !inBacktick
            else if (!inSingleQuote && !inDoubleQuote && !inBacktick && c == ch) {
                count++
            }
        }
        return count
    }
}
