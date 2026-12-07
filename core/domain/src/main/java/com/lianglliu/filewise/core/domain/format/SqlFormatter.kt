package com.lianglliu.filewise.core.domain.format

import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.IndentStyle
import com.lianglliu.filewise.core.model.SqlKeywordCase
import java.util.Locale

object SqlFormatter {

    private enum class TokenKind {
        STRING_OR_QUOTED_ID,
        LINE_COMMENT,
        BLOCK_COMMENT,
        WORD,
        PUNCTUATION,
        OPERATOR
    }

    private data class Token(val kind: TokenKind, val text: String)

    private val twoWordMajorClauses = setOf(
        "GROUP BY", "ORDER BY", "INSERT INTO", "DELETE FROM",
        "LEFT JOIN", "RIGHT JOIN", "INNER JOIN", "OUTER JOIN", "CROSS JOIN", "FULL JOIN",
        "CREATE TABLE", "ALTER TABLE", "DROP TABLE", "UNION ALL"
    )

    private val singleWordMajorClauses = setOf(
        "SELECT", "FROM", "WHERE", "HAVING", "LIMIT", "OFFSET",
        "VALUES", "UPDATE", "SET", "JOIN", "UNION", "WITH"
    )

    private val keywords = setOf(
        "SELECT", "FROM", "WHERE", "AND", "OR", "NOT", "IN", "AS", "ON", "WITH",
        "JOIN", "LEFT", "RIGHT", "INNER", "OUTER", "CROSS", "FULL", "GROUP", "BY", "ORDER", "ASC", "DESC",
        "HAVING", "LIMIT", "OFFSET", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE",
        "CREATE", "TABLE", "ALTER", "DROP", "UNION", "ALL", "DISTINCT", "CASE", "WHEN", "THEN",
        "ELSE", "END", "IS", "NULL", "LIKE", "ILIKE", "BETWEEN", "EXISTS", "COUNT", "SUM", "AVG", "MIN", "MAX",
        "PRIMARY", "KEY", "FOREIGN", "REFERENCES", "DEFAULT", "CHECK", "INDEX", "VIEW", "IF", "UNIQUE"
    )

    private val functionKeywords = setOf(
        "COUNT", "SUM", "AVG", "MIN", "MAX", "COALESCE", "IFNULL", "NULLIF", "CAST", "EXISTS"
    )

    /**
     * 格式化 SQL：
     * - 使用手写扫描器（无递归正则回溯风险），支持 `'...'`（含 `''` 转义）、`"..."`、`` `...` ``、`[...]` 标识符
     * - **完整保留** `--` 单行注释与 `/* ... */` 多行块注释（绝不在保存或格式化时删除用户注释）
     * - 完整覆盖 `OUTER JOIN`、`CROSS JOIN`、`CREATE/ALTER/DROP TABLE` 等复合子句并严格遵守词边界
     */
    fun format(
        sql: String,
        indentSpaces: Int = 2,
        indentStyle: IndentStyle = IndentStyle.SPACES,
        keywordCase: SqlKeywordCase = SqlKeywordCase.UPPERCASE,
        insertFinalNewline: Boolean = true,
        endOfLine: EndOfLine = EndOfLine.LF
    ): String {
        val trimmed = sql.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) return sql

        val detectedEol = if (sql.contains("\r\n")) "\r\n" else "\n"
        val eol = when (endOfLine) {
            EndOfLine.LF -> "\n"
            EndOfLine.CRLF -> "\r\n"
            EndOfLine.PRESERVE -> detectedEol
        }

        val indent = if (indentStyle == IndentStyle.TABS) "\t" else " ".repeat(indentSpaces.coerceIn(1, 8))
        val rawTokens = scanTokens(trimmed)
        val tokens = mergeCompoundClauses(rawTokens)

        val sb = StringBuilder(trimmed.length + trimmed.length / 4)
        var atLineStart = true
        var prevToken: Token? = null

        fun formatKeyword(k: String): String = when (keywordCase) {
            SqlKeywordCase.UPPERCASE -> k.uppercase(Locale.ROOT)
            SqlKeywordCase.LOWERCASE -> k.lowercase(Locale.ROOT)
            SqlKeywordCase.PRESERVE -> k
        }

        for ((tokenIndex, token) in tokens.withIndex()) {
            when (token.kind) {
                TokenKind.LINE_COMMENT -> {
                    if (!atLineStart && !sb.endsWith(" ")) sb.append(" ")
                    sb.append(token.text).append(eol)
                    atLineStart = true
                    prevToken = token
                    continue
                }
                TokenKind.BLOCK_COMMENT -> {
                    if (!atLineStart && !sb.endsWith(" ") && !sb.endsWith("(")) sb.append(" ")
                    sb.append(token.text)
                    if (token.text.contains('\n')) {
                        sb.append(eol)
                        atLineStart = true
                    } else {
                        atLineStart = false
                    }
                    prevToken = token
                    continue
                }
                else -> {}
            }

            val upper = if (token.kind == TokenKind.WORD) token.text.uppercase(Locale.ROOT) else ""
            val isMajor = token.kind == TokenKind.WORD &&
                (upper in singleWordMajorClauses || upper in twoWordMajorClauses)

            if (isMajor) {
                if (sb.isNotEmpty() && !sb.endsWith(eol)) {
                    sb.append(eol)
                }
                sb.append(formatKeyword(token.text))
                atLineStart = false
            } else if (token.kind == TokenKind.WORD && (upper == "AND" || upper == "OR")) {
                if (sb.isNotEmpty() && !sb.endsWith(eol)) {
                    sb.append(eol).append(indent)
                }
                sb.append(formatKeyword(token.text))
                atLineStart = false
            } else {
                val isCallParen = token.text == "(" && prevToken?.kind == TokenKind.WORD &&
                    (prevToken.text.uppercase(Locale.ROOT) in functionKeywords ||
                        prevToken.text.uppercase(Locale.ROOT) !in keywords)
                val suppressSpace = atLineStart ||
                    sb.endsWith(" ") ||
                    sb.endsWith("(") ||
                    token.text == "," ||
                    token.text == ")" ||
                    token.text == ";" ||
                    isCallParen ||
                    (prevToken?.text == "-" && isUnaryMinusContext(tokens, tokenIndex - 1))

                if (!suppressSpace) {
                    sb.append(" ")
                }

                if (token.kind == TokenKind.WORD && upper in keywords) {
                    sb.append(formatKeyword(token.text))
                } else {
                    sb.append(token.text)
                }
                atLineStart = false
            }

            if (token.text == ";") {
                sb.append(eol)
                atLineStart = true
            }
            prevToken = token
        }

        var result = sb.toString().trim()
        if (insertFinalNewline && result.isNotEmpty() && !result.endsWith(eol)) {
            result += eol
        }
        return result
    }

    /**
     * 压缩 SQL：剔除注释并折叠空白，绝不改动字符串与引号标识符内部，
     * 并在块注释移除处保留必要词边界空格（避免 `SELECT/*c*/1` 合并为 `SELECT1`）。
     */
    fun minify(sql: String): String {
        val source = sql.removePrefix("\uFEFF")
        val n = source.length
        val sb = StringBuilder(n)
        var pendingSpace = false
        var i = 0
        while (i < n) {
            val c = source[i]
            when {
                c == '\'' || c == '"' || c == '`' -> {
                    if (pendingSpace && sb.isNotEmpty()) sb.append(' ')
                    pendingSpace = false
                    sb.append(c)
                    i++
                    while (i < n) {
                        val ch = source[i]
                        sb.append(ch)
                        if (ch == c) {
                            if (i + 1 < n && source[i + 1] == c) {
                                sb.append(c)
                                i += 2
                            } else {
                                i++
                                break
                            }
                        } else {
                            i++
                        }
                    }
                }
                c == '[' -> {
                    if (pendingSpace && sb.isNotEmpty()) sb.append(' ')
                    pendingSpace = false
                    sb.append(c)
                    i++
                    while (i < n) {
                        val ch = source[i]
                        sb.append(ch)
                        i++
                        if (ch == ']') break
                    }
                }
                c == '-' && i + 1 < n && source[i + 1] == '-' -> {
                    pendingSpace = true
                    i += 2
                    while (i < n && source[i] != '\n') i++
                }
                c == '/' && i + 1 < n && source[i + 1] == '*' -> {
                    pendingSpace = true
                    i += 2
                    while (i + 1 < n && !(source[i] == '*' && source[i + 1] == '/')) i++
                    i = if (i + 1 < n) i + 2 else n
                }
                c.isWhitespace() -> {
                    pendingSpace = true
                    i++
                }
                else -> {
                    if (pendingSpace && sb.isNotEmpty()) sb.append(' ')
                    pendingSpace = false
                    sb.append(c)
                    i++
                }
            }
        }
        return sb.toString().trim()
    }

    private fun scanTokens(text: String): List<Token> {
        val result = mutableListOf<Token>()
        val n = text.length
        var i = 0
        while (i < n) {
            val c = text[i]
            when {
                c.isWhitespace() -> i++
                c == '\'' || c == '"' || c == '`' -> {
                    val start = i
                    i++
                    while (i < n) {
                        val ch = text[i]
                        if (ch == c) {
                            if (i + 1 < n && text[i + 1] == c) {
                                i += 2
                            } else {
                                i++
                                break
                            }
                        } else {
                            i++
                        }
                    }
                    result.add(Token(TokenKind.STRING_OR_QUOTED_ID, text.substring(start, i)))
                }
                c == '[' -> {
                    val start = i
                    i++
                    while (i < n && text[i] != ']') i++
                    if (i < n) i++
                    result.add(Token(TokenKind.STRING_OR_QUOTED_ID, text.substring(start, i)))
                }
                c == '-' && i + 1 < n && text[i + 1] == '-' -> {
                    val start = i
                    i += 2
                    while (i < n && text[i] != '\n' && text[i] != '\r') i++
                    result.add(Token(TokenKind.LINE_COMMENT, text.substring(start, i).trimEnd()))
                }
                c == '/' && i + 1 < n && text[i + 1] == '*' -> {
                    val start = i
                    i += 2
                    while (i + 1 < n && !(text[i] == '*' && text[i + 1] == '/')) i++
                    i = if (i + 1 < n) i + 2 else n
                    result.add(Token(TokenKind.BLOCK_COMMENT, text.substring(start, i)))
                }
                c == '(' || c == ')' || c == ',' || c == ';' -> {
                    result.add(Token(TokenKind.PUNCTUATION, c.toString()))
                    i++
                }
                c.isLetterOrDigit() || c == '_' -> {
                    val start = i
                    while (i < n && (text[i].isLetterOrDigit() || text[i] == '_' || text[i] == '.')) i++
                    result.add(Token(TokenKind.WORD, text.substring(start, i)))
                }
                else -> {
                    val start = i
                    // 合并常见双字符操作符（<=, >=, <>, !=, ||, ::）
                    if (i + 1 < n) {
                        val two = text.substring(i, i + 2)
                        if (two in setOf("<=", ">=", "<>", "!=", "||", "::", ":=")) {
                            result.add(Token(TokenKind.OPERATOR, two))
                            i += 2
                            continue
                        }
                    }
                    i++
                    result.add(Token(TokenKind.OPERATOR, text.substring(start, i)))
                }
            }
        }
        return result
    }

    private fun mergeCompoundClauses(tokens: List<Token>): List<Token> {
        val merged = ArrayList<Token>(tokens.size)
        var i = 0
        while (i < tokens.size) {
            val cur = tokens[i]
            if (cur.kind == TokenKind.WORD && i + 1 < tokens.size && tokens[i + 1].kind == TokenKind.WORD) {
                val pairUpper = "${cur.text.uppercase(Locale.ROOT)} ${tokens[i + 1].text.uppercase(Locale.ROOT)}"
                if (pairUpper in twoWordMajorClauses) {
                    merged.add(Token(TokenKind.WORD, "${cur.text} ${tokens[i + 1].text}"))
                    i += 2
                    continue
                }
            }
            merged.add(cur)
            i++
        }
        return merged
    }

    private fun isUnaryMinusContext(tokens: List<Token>, minusIdx: Int): Boolean {
        if (minusIdx <= 0) return true
        val before = tokens[minusIdx - 1]
        return before.kind == TokenKind.OPERATOR || before.text == "(" || before.text == "," ||
            (before.kind == TokenKind.WORD && before.text.uppercase(Locale.ROOT) in keywords)
    }
}
