package com.lianglliu.filewise.core.domain.format

import com.lianglliu.filewise.core.model.BraceStyle
import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.IndentStyle

object CodeFormatter {

    private const val MAX_INDENT_LEVEL = 128

    /**
     * 大括号系代码排版美化（Java / Kotlin / JS / TS / C / C++ / Go / Rust / CSS 等）：
     * 1. 规范换行符为指定 EOL (LF / CRLF / PRESERVE)
     * 2. 清理各行行末无用空白（Trailing spaces）
     * 3. 规范化多重空行（连续 2 行以上空行折叠为 1 行）
     * 4. 基于大括号 `{ ... }` 树形层级重构缩进排版（正确跳过字符串与单/多行注释）
     * 5. 大括号排版风格适配（K&R 同行 vs Allman 独立换行，绝不劈开字符串或注释行）
     * 6. 支持对象字面量括号内空格 `bracketSpacing`（`{ a: 1 }` vs `{a: 1}`）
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
            braceStyle = preferences.braceStyle,
            bracketSpacing = preferences.bracketSpacing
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
        braceStyle: BraceStyle = BraceStyle.SAME_LINE,
        bracketSpacing: Boolean = true
    ): String {
        val detectedEol = if (code.contains("\r\n")) "\r\n" else "\n"
        val normalized = code.replace("\r\n", "\n").replace("\r", "\n")
        var lines = normalized.lines()

        // 大括号风格预处理：先判断该行去注释后的真实代码尾部，避免误伤字符串和 // 注释
        lines = applyBraceStyle(lines, braceStyle)

        val indentUnit = if (indentStyle == IndentStyle.TABS) "\t" else " ".repeat(indentSpaces.coerceIn(1, 8))
        val result = mutableListOf<String>()
        var indentLevel = 0
        var emptyLineCount = 0
        var inBlockComment = false
        var inBacktick = false
        var inTripleDouble = false

        fun stripCommentsAndTrackState(line: String): String {
            val sb = StringBuilder(line.length)
            var inSingle = false
            var inDouble = false
            var escaped = false
            var i = 0
            val n = line.length
            while (i < n) {
                val c = line[i]
                if (inBlockComment) {
                    if (c == '*' && i + 1 < n && line[i + 1] == '/') {
                        inBlockComment = false
                        i += 2
                    } else {
                        i++
                    }
                    continue
                }
                if (inTripleDouble) {
                    if (c == '"' && i + 2 < n && line[i + 1] == '"' && line[i + 2] == '"') {
                        inTripleDouble = false
                        i += 3
                    } else {
                        i++
                    }
                    continue
                }
                if (inBacktick) {
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '`') {
                        inBacktick = false
                    }
                    i++
                    continue
                }
                if (escaped) {
                    escaped = false
                    i++
                    continue
                }
                if (inSingle) {
                    if (c == '\\') escaped = true
                    else if (c == '\'') inSingle = false
                    i++
                    continue
                }
                if (inDouble) {
                    if (c == '\\') escaped = true
                    else if (c == '"') inDouble = false
                    i++
                    continue
                }
                when {
                    c == '"' && i + 2 < n && line[i + 1] == '"' && line[i + 2] == '"' -> {
                        inTripleDouble = true
                        i += 3
                    }
                    c == '"' -> { inDouble = true; i++ }
                    c == '\'' -> {
                        // 兼容 Rust 生命周期（如 'a）与字符字面量：仅当本行存在闭合单引号才视为字符串
                        if (hasClosingSingleQuote(line, i + 1)) {
                            inSingle = true
                        }
                        i++
                    }
                    c == '`' -> { inBacktick = true; i++ }
                    c == '/' && i + 1 < n && line[i + 1] == '/' -> i = n
                    c == '/' && i + 1 < n && line[i + 1] == '*' -> { inBlockComment = true; i += 2 }
                    else -> { sb.append(c); i++ }
                }
            }
            return sb.toString()
        }

        for (rawLine in lines) {
            val trimmed = if (trimTrailingWhitespace) rawLine.trim() else rawLine.trimStart()

            if (trimmed.isEmpty()) {
                emptyLineCount++
                if (!collapseEmptyLines || (emptyLineCount <= 1 && result.isNotEmpty())) {
                    result.add("")
                }
                continue
            }
            emptyLineCount = 0

            val wasInBlockComment = inBlockComment
            val codeOnly = stripCommentsAndTrackState(trimmed)
            val openCount = codeOnly.count { it == '{' }
            val closeCount = codeOnly.count { it == '}' }

            // 仅当真实代码（非注释延续行）以 `}` 开头时前置回退一层缩进，避免 `)` / `]` 误降级
            val leadingClose = if (!wasInBlockComment && codeOnly.trimStart().startsWith("}")) 1 else 0
            val effectiveLevel = (indentLevel - leadingClose).coerceIn(0, MAX_INDENT_LEVEL)

            val contentLine = if (!wasInBlockComment && !inBlockComment && !inBacktick && !inTripleDouble) {
                applyInlineBracketSpacing(trimmed, bracketSpacing)
            } else {
                trimmed
            }

            val formattedLine = indentUnit.repeat(effectiveLevel) + contentLine
            result.add(if (trimTrailingWhitespace) formattedLine.trimEnd() else formattedLine)

            indentLevel = (indentLevel + openCount - closeCount).coerceIn(0, MAX_INDENT_LEVEL)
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
     * 安全格式化缩进敏感的纯文本 / Python / YAML / Markdown：
     * 规范 EOL、可选清理行尾空白与折叠多余空行、按需补全末尾换行，**完整保留每行原有前导缩进**。
     */
    fun formatPlainText(
        text: String,
        preferences: FormattingPreferences
    ): String {
        val detectedEol = if (text.contains("\r\n")) "\r\n" else "\n"
        val normalized = text.replace("\r\n", "\n").replace("\r", "\n")
        val lines = normalized.lines()
        val result = ArrayList<String>(lines.size)
        var emptyLineCount = 0

        for (rawLine in lines) {
            val line = if (preferences.trimTrailingWhitespace) rawLine.trimEnd() else rawLine
            if (line.isBlank()) {
                emptyLineCount++
                if (!preferences.collapseEmptyLines || (emptyLineCount <= 1 && result.isNotEmpty())) {
                    result.add(if (preferences.trimTrailingWhitespace) "" else line)
                }
            } else {
                emptyLineCount = 0
                result.add(line)
            }
        }

        val finalEol = when (preferences.endOfLine) {
            EndOfLine.LF -> "\n"
            EndOfLine.CRLF -> "\r\n"
            EndOfLine.PRESERVE -> detectedEol
        }
        var output = result.joinToString(finalEol)
        if (preferences.insertFinalNewline && output.isNotEmpty() && !output.endsWith(finalEol)) {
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

    private fun applyBraceStyle(lines: List<String>, braceStyle: BraceStyle): List<String> {
        var inBlockComment = false

        fun endsWithCodeOpenBrace(line: String): Int {
            var inSingle = false
            var inDouble = false
            var inBacktick = false
            var escaped = false
            var lastCodeCharIdx = -1
            var i = 0
            val n = line.length
            while (i < n) {
                val c = line[i]
                if (inBlockComment) {
                    if (c == '*' && i + 1 < n && line[i + 1] == '/') {
                        inBlockComment = false
                        i += 2
                    } else {
                        i++
                    }
                    continue
                }
                if (escaped) {
                    escaped = false
                    i++
                    continue
                }
                if (inSingle || inDouble || inBacktick) {
                    if (c == '\\') escaped = true
                    else if (inSingle && c == '\'') inSingle = false
                    else if (inDouble && c == '"') inDouble = false
                    else if (inBacktick && c == '`') inBacktick = false
                    lastCodeCharIdx = i
                    i++
                    continue
                }
                when {
                    c == '"' -> { inDouble = true; lastCodeCharIdx = i; i++ }
                    c == '\'' && hasClosingSingleQuote(line, i + 1) -> { inSingle = true; lastCodeCharIdx = i; i++ }
                    c == '`' -> { inBacktick = true; lastCodeCharIdx = i; i++ }
                    c == '/' && i + 1 < n && line[i + 1] == '/' -> return -1 // 行末存在行注释，不拆不并
                    c == '/' && i + 1 < n && line[i + 1] == '*' -> { inBlockComment = true; i += 2 }
                    !c.isWhitespace() -> { lastCodeCharIdx = i; i++ }
                    else -> i++
                }
            }
            if (inSingle || inDouble || inBacktick || inBlockComment) return -1
            if (lastCodeCharIdx >= 0 && line[lastCodeCharIdx] == '{') {
                // 避免拆开插值 `${` 或独立 `{`
                if (lastCodeCharIdx > 0 && line[lastCodeCharIdx - 1] == '$') return -1
                if (line.substring(0, lastCodeCharIdx).isBlank()) return -1
                return lastCodeCharIdx
            }
            return -1
        }

        fun hasTrailingLineComment(line: String): Boolean {
            var inSingle = false
            var inDouble = false
            var inBacktick = false
            var escaped = false
            var i = 0
            val n = line.length
            while (i < n) {
                val c = line[i]
                if (escaped) { escaped = false; i++; continue }
                if (inSingle || inDouble || inBacktick) {
                    if (c == '\\') escaped = true
                    else if (inSingle && c == '\'') inSingle = false
                    else if (inDouble && c == '"') inDouble = false
                    else if (inBacktick && c == '`') inBacktick = false
                    i++
                    continue
                }
                when {
                    c == '"' -> { inDouble = true; i++ }
                    c == '\'' && hasClosingSingleQuote(line, i + 1) -> { inSingle = true; i++ }
                    c == '`' -> { inBacktick = true; i++ }
                    c == '/' && i + 1 < n && line[i + 1] == '/' -> return true
                    else -> i++
                }
            }
            return false
        }

        return if (braceStyle == BraceStyle.NEW_LINE) {
            val expanded = ArrayList<String>(lines.size)
            for (line in lines) {
                val braceIdx = endsWithCodeOpenBrace(line)
                if (braceIdx > 0) {
                    expanded.add(line.substring(0, braceIdx).trimEnd())
                    expanded.add("{")
                } else {
                    expanded.add(line)
                }
            }
            expanded
        } else {
            val merged = ArrayList<String>(lines.size)
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed == "{" && merged.isNotEmpty()) {
                    val prev = merged.last()
                    val prevTrimmed = prev.trimEnd()
                    if (prevTrimmed.isNotBlank() &&
                        !prevTrimmed.startsWith("//") &&
                        !hasTrailingLineComment(prevTrimmed) &&
                        !prevTrimmed.endsWith("*/")
                    ) {
                        merged[merged.size - 1] = "$prevTrimmed {"
                        continue
                    }
                }
                merged.add(line)
            }
            merged
        }
    }

    /** 对同行对象/块 `{ ... }` 应用 `bracketSpacing`（跳过字符串字面量内部）。 */
    private fun applyInlineBracketSpacing(line: String, bracketSpacing: Boolean): String {
        if (!line.contains('{') || !line.contains('}')) return line
        val sb = StringBuilder(line.length + 4)
        var inSingle = false
        var inDouble = false
        var inBacktick = false
        var escaped = false
        var i = 0
        val n = line.length

        while (i < n) {
            val c = line[i]
            if (escaped) {
                escaped = false
                sb.append(c)
                i++
                continue
            }
            if (inSingle || inDouble || inBacktick) {
                if (c == '\\') escaped = true
                else if (inSingle && c == '\'') inSingle = false
                else if (inDouble && c == '"') inDouble = false
                else if (inBacktick && c == '`') inBacktick = false
                sb.append(c)
                i++
                continue
            }
            if (c == '/' && i + 1 < n && line[i + 1] == '/') {
                sb.append(line, i, n)
                break
            }
            when (c) {
                '"' -> { inDouble = true; sb.append(c); i++ }
                '\'' -> {
                    if (hasClosingSingleQuote(line, i + 1)) inSingle = true
                    sb.append(c)
                    i++
                }
                '`' -> { inBacktick = true; sb.append(c); i++ }
                '{' -> {
                    // 跳过模板插值 `${...}`
                    if (i > 0 && line[i - 1] == '$') {
                        sb.append(c)
                        i++
                        continue
                    }
                    sb.append('{')
                    var next = i + 1
                    while (next < n && line[next] == ' ') next++
                    if (next < n && line[next] == '}') {
                        // 空 `{}`
                        if (bracketSpacing) sb.append(' ')
                        sb.append('}')
                        i = next + 1
                    } else if (next < n) {
                        if (bracketSpacing) sb.append(' ')
                        i = next
                    } else {
                        i++
                    }
                }
                '}' -> {
                    // 若前面不是行首缩进空白，调整 `}` 前空格
                    val hasNonSpaceBefore = sb.any { !it.isWhitespace() }
                    if (hasNonSpaceBefore) {
                        while (sb.isNotEmpty() && sb[sb.length - 1] == ' ') {
                            sb.setLength(sb.length - 1)
                        }
                        if (bracketSpacing && sb.isNotEmpty() && sb[sb.length - 1] != '{') {
                            sb.append(' ')
                        }
                    }
                    sb.append('}')
                    i++
                }
                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun hasClosingSingleQuote(line: String, start: Int): Boolean {
        var i = start
        var escaped = false
        while (i < line.length) {
            val ch = line[i]
            if (escaped) {
                escaped = false
            } else if (ch == '\\') {
                escaped = true
            } else if (ch == '\'') {
                return true
            }
            i++
        }
        return false
    }
}
