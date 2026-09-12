package com.lianglliu.filewise.core.domain.format

import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.IndentStyle
import com.lianglliu.filewise.core.model.SqlKeywordCase

object SqlFormatter {

    private val majorClauses = listOf(
        "SELECT", "FROM", "WHERE", "GROUP BY", "ORDER BY", "HAVING", "LIMIT", "OFFSET",
        "INSERT INTO", "VALUES", "UPDATE", "SET", "DELETE FROM",
        "LEFT JOIN", "RIGHT JOIN", "INNER JOIN", "OUTER JOIN", "CROSS JOIN", "JOIN",
        "CREATE TABLE", "ALTER TABLE", "DROP TABLE", "UNION ALL", "UNION"
    )

    private val keywords = setOf(
        "SELECT", "FROM", "WHERE", "AND", "OR", "NOT", "IN", "AS", "ON",
        "JOIN", "LEFT", "RIGHT", "INNER", "OUTER", "CROSS", "GROUP", "BY", "ORDER", "ASC", "DESC",
        "HAVING", "LIMIT", "OFFSET", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE",
        "CREATE", "TABLE", "ALTER", "DROP", "UNION", "ALL", "DISTINCT", "CASE", "WHEN", "THEN",
        "ELSE", "END", "IS", "NULL", "LIKE", "BETWEEN", "EXISTS", "COUNT", "SUM", "AVG", "MIN", "MAX",
        "PRIMARY", "KEY", "FOREIGN", "REFERENCES", "DEFAULT", "CHECK", "INDEX", "VIEW"
    )

    fun format(
        sql: String,
        indentSpaces: Int = 2,
        indentStyle: IndentStyle = IndentStyle.SPACES,
        keywordCase: SqlKeywordCase = SqlKeywordCase.UPPERCASE,
        insertFinalNewline: Boolean = true,
        endOfLine: EndOfLine = EndOfLine.LF
    ): String {
        val trimmed = sql.trim()
        if (trimmed.isEmpty()) return sql

        val detectedEol = if (sql.contains("\r\n")) "\r\n" else "\n"
        val eol = when (endOfLine) {
            EndOfLine.LF -> "\n"
            EndOfLine.CRLF -> "\r\n"
            EndOfLine.PRESERVE -> detectedEol
        }

        val indent = if (indentStyle == IndentStyle.TABS) "\t" else " ".repeat(indentSpaces.coerceIn(1, 8))
        val tokens = tokenize(trimmed)
        val sb = StringBuilder()
        var atLineStart = true

        fun formatKeyword(k: String): String = when (keywordCase) {
            SqlKeywordCase.UPPERCASE -> k.uppercase()
            SqlKeywordCase.LOWERCASE -> k.lowercase()
            SqlKeywordCase.PRESERVE -> k
        }

        for (token in tokens) {
            val upper = token.uppercase()
            val isMajor = majorClauses.any { it.equals(upper, ignoreCase = true) }

            if (isMajor) {
                if (sb.isNotEmpty() && !sb.endsWith(eol)) {
                    sb.append(eol)
                }
                sb.append(formatKeyword(token))
                atLineStart = false
            } else if (upper == "AND" || upper == "OR") {
                if (sb.isNotEmpty() && !sb.endsWith(eol)) {
                    sb.append(eol).append(indent)
                }
                sb.append(formatKeyword(token))
                atLineStart = false
            } else {
                if (!atLineStart && !sb.endsWith(" ") && !sb.endsWith("(") && token != "," && token != ")" && token != ";") {
                    sb.append(" ")
                }
                if (token.startsWith("'") || token.startsWith("\"")) {
                    sb.append(token)
                } else if (keywords.contains(upper)) {
                    sb.append(formatKeyword(token))
                } else {
                    sb.append(token)
                }
                atLineStart = false
            }

            if (token == ";") {
                sb.append(eol)
                atLineStart = true
            }
        }

        var result = sb.toString().trim()
        if (insertFinalNewline && result.isNotEmpty() && !result.endsWith(eol)) {
            result += eol
        }
        return result
    }

    fun minify(sql: String): String {
        val trimmed = sql.trim()
        if (trimmed.isEmpty()) return sql
        return trimmed
            .replace(Regex("--.*"), "")
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun tokenize(text: String): List<String> {
        val list = mutableListOf<String>()
        val regex = Regex("""'[^']*'|"[^"]*"|--.*|/\*.*?\*/|(?i)LEFT\s+JOIN|(?i)RIGHT\s+JOIN|(?i)INNER\s+JOIN|(?i)GROUP\s+BY|(?i)ORDER\s+BY|(?i)INSERT\s+INTO|(?i)DELETE\s+FROM|(?i)UNION\s+ALL|[(),;]|[\w.]+|[^\s\w(),;]+""")
        val matches = regex.findAll(text)
        for (m in matches) {
            val v = m.value.trim()
            if (v.isNotEmpty() && !v.startsWith("--") && !v.startsWith("/*")) {
                list.add(v)
            }
        }
        return list
    }
}
