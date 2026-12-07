package com.lianglliu.filewise.core.domain.highlight

import java.util.Locale

enum class SyntaxTokenKind {
    KEYWORD,
    STRING,
    NUMBER,
    BOOLEAN,
    NULL_OR_COMMENT,
    LOG_ERROR,
    LOG_WARN
}

data class SyntaxToken(
    val start: Int,
    val end: Int,
    val kind: SyntaxTokenKind
)

enum class SyntaxLanguage {
    JSON,
    LOG,
    XML,
    SQL,
    CODE,
    CODE_HASH,
    MARKDOWN,
    INI,
    PLAIN
}

/**
 * 零依赖轻量单行语法/日志高亮分词器（纯 JVM）：
 * - 对单行超长文本（> 8000 字符）自动跳过，保障大文件 120fps 流畅滚动与编辑输入零卡顿；
 * - 覆盖 JSON、主流编程语言、XML/HTML、SQL、Markdown、INI/Properties/Env 及日志级别。
 */
object LineSyntaxTokenizer {

    private const val MAX_HIGHLIGHT_LINE_CHARS = 8000

    private val JSON_EXTENSIONS = setOf("json", "jsonc", "geojson", "jsonl", "ndjson")
    private val CODE_EXTENSIONS = setOf(
        "kt", "kts", "java", "gradle", "groovy", "js", "jsx", "mjs", "cjs",
        "ts", "tsx", "go", "rs", "c", "cpp", "cc", "h", "hpp", "cs", "swift",
        "dart", "css", "scss"
    )
    private val HASH_CODE_EXTENSIONS = setOf(
        "py", "sh", "bash", "zsh", "yaml", "yml", "toml", "php", "rb", "pl"
    )

    private val XML_EXTENSIONS = setOf("xml", "html", "htm", "xhtml", "svg", "plist", "pom")
    private val MARKDOWN_EXTENSIONS = setOf("md", "markdown", "mdown", "mkd")
    private val INI_EXTENSIONS = setOf("ini", "conf", "cnf", "config", "properties", "env")

    private val CODE_KEYWORDS = setOf(
        "fun", "val", "var", "class", "interface", "object", "enum", "sealed", "data",
        "override", "private", "public", "protected", "internal", "open", "abstract",
        "return", "if", "else", "when", "for", "while", "do", "try", "catch", "finally",
        "throw", "import", "package", "suspend", "inline", "companion", "const", "let",
        "function", "async", "await", "export", "default", "from", "def", "lambda",
        "elif", "pass", "with", "as", "in", "is", "not", "and", "or", "struct", "impl",
        "fn", "pub", "use", "mod", "match", "mut", "type", "func", "defer", "go",
        "chan", "switch", "case", "break", "continue", "void", "int", "long", "double",
        "float", "boolean", "string", "new", "static", "final", "extends", "implements"
    )

    private val SQL_KEYWORDS = setOf(
        "select", "from", "where", "insert", "into", "values", "update", "set", "delete",
        "create", "table", "alter", "drop", "index", "join", "left", "right", "inner",
        "outer", "on", "group", "by", "order", "having", "limit", "offset", "as", "and",
        "or", "not", "in", "is", "null", "distinct", "union", "all", "with", "case",
        "when", "then", "else", "end", "asc", "desc", "primary", "key", "foreign"
    )

    private val LOG_ERROR_REGEX = Regex("""\b(?:ERROR|FATAL|SEVERE|CRIT|CRITICAL)\b|[A-Za-z0-9_.]*(?:Exception|Error)\b|\[(?:E|ERR|ERROR|FATAL)\]""")
    private val LOG_WARN_REGEX = Regex("""\b(?:WARN|WARNING)\b|\[(?:W|WARN|WARNING)\]""")
    private val LOG_INFO_REGEX = Regex("""\b(?:INFO|DEBUG|TRACE|VERBOSE)\b|\[(?:I|D|INFO|DEBUG|TRACE)\]""")
    private val LOG_TIMESTAMP_REGEX = Regex("""^\s*\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}:\d{2}(?:[.,]\d{3,6})?""")
    private val JSON_KEY_COLON_REGEX = Regex(""""\s*:""")
    private val JSON_ARRAY_SNIFF_REGEX = Regex("""^\[\s*(?:\{|"|-?\d|true\b|false\b|null\b|\])""")
    private val SQL_SNIFF_REGEX = Regex(
        """^\s*(?:SELECT\s+(?:\*\s+|(?:DISTINCT\s+)?[A-Za-z_"`\[][A-Za-z0-9_.*"`\[\]()]*\s*(?:AS\s+[A-Za-z_]\w*\s*)?(?:,\s*[A-Za-z_"`\[][A-Za-z0-9_.*"`\[\]()]*\s*(?:AS\s+[A-Za-z_]\w*\s*)?)*)FROM\b|INSERT\s+INTO\b|UPDATE\s+[A-Za-z_"`\[][A-Za-z0-9_."`\[\]]*\s+SET\b|DELETE\s+FROM\b|CREATE\s+(?:OR\s+REPLACE\s+)?(?:TABLE|INDEX|VIEW|DATABASE|TRIGGER|SCHEMA)\b|ALTER\s+(?:TABLE|INDEX|VIEW|DATABASE)\b|DROP\s+(?:TABLE|INDEX|VIEW|DATABASE)\b|WITH\s+(?:RECURSIVE\s+)?[A-Za-z_]\w*\s+AS\s*\()""",
        RegexOption.IGNORE_CASE
    )

    fun detectLanguage(fileName: String): SyntaxLanguage = detectLanguage(fileName, contentSample = "")

    fun detectLanguage(fileName: String, contentSample: String): SyntaxLanguage {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val byExt = when {
            ext in JSON_EXTENSIONS -> SyntaxLanguage.JSON
            ext == "log" -> SyntaxLanguage.LOG
            ext in XML_EXTENSIONS -> SyntaxLanguage.XML
            ext == "sql" -> SyntaxLanguage.SQL
            ext in CODE_EXTENSIONS -> SyntaxLanguage.CODE
            ext in HASH_CODE_EXTENSIONS -> SyntaxLanguage.CODE_HASH
            ext in MARKDOWN_EXTENSIONS -> SyntaxLanguage.MARKDOWN
            ext in INI_EXTENSIONS -> SyntaxLanguage.INI
            else -> SyntaxLanguage.PLAIN
        }
        if (byExt != SyntaxLanguage.PLAIN || contentSample.isBlank()) return byExt

        val trimmed = contentSample.removePrefix("\uFEFF").trimStart()
        return when {
            trimmed.startsWith("<?xml", ignoreCase = true) ||
                (trimmed.startsWith("<") && trimmed.length >= 3 && (trimmed[1].isLetter() || trimmed[1] == '!')) -> SyntaxLanguage.XML
            (trimmed.startsWith("{") && JSON_KEY_COLON_REGEX.containsMatchIn(trimmed)) ||
                (trimmed.startsWith("[") && JSON_ARRAY_SNIFF_REGEX.containsMatchIn(trimmed)) -> SyntaxLanguage.JSON
            SQL_SNIFF_REGEX.containsMatchIn(trimmed) -> SyntaxLanguage.SQL
            LOG_TIMESTAMP_REGEX.containsMatchIn(trimmed) -> SyntaxLanguage.LOG
            else -> SyntaxLanguage.PLAIN
        }
    }

    fun tokenize(line: String, language: SyntaxLanguage): List<SyntaxToken> {
        if (line.isEmpty() || line.length > MAX_HIGHLIGHT_LINE_CHARS || language == SyntaxLanguage.PLAIN) {
            return emptyList()
        }
        return when (language) {
            SyntaxLanguage.JSON -> tokenizeJsonLine(line)
            SyntaxLanguage.LOG -> tokenizeLogLine(line)
            SyntaxLanguage.XML -> tokenizeXmlLine(line)
            SyntaxLanguage.SQL -> tokenizeCodeLikeLine(line, isSql = true, allowHashComment = false)
            SyntaxLanguage.CODE -> tokenizeCodeLikeLine(line, isSql = false, allowHashComment = false)
            SyntaxLanguage.CODE_HASH -> tokenizeCodeLikeLine(line, isSql = false, allowHashComment = true)
            SyntaxLanguage.MARKDOWN -> tokenizeMarkdownLine(line)
            SyntaxLanguage.INI -> tokenizeIniLine(line)
            SyntaxLanguage.PLAIN -> emptyList()
        }
    }

    private fun tokenizeJsonLine(line: String): List<SyntaxToken> {
        val tokens = ArrayList<SyntaxToken>()
        val n = line.length
        var i = 0
        while (i < n) {
            val c = line[i]
            when {
                c == '"' -> {
                    val start = i++
                    while (i < n) {
                        val ch = line[i++]
                        if (ch == '\\' && i < n) {
                            i++
                        } else if (ch == '"') {
                            break
                        }
                    }
                    var lookahead = i
                    while (lookahead < n && line[lookahead].isWhitespace()) lookahead++
                    val kind = if (lookahead < n && line[lookahead] == ':') {
                        SyntaxTokenKind.KEYWORD
                    } else {
                        SyntaxTokenKind.STRING
                    }
                    tokens.add(SyntaxToken(start, i, kind))
                }
                c == '-' || c.isDigit() -> {
                    val start = i
                    if (c == '-') i++
                    while (i < n && (line[i].isDigit() || line[i] == '.' || line[i] == 'e' || line[i] == 'E' ||
                            ((line[i] == '+' || line[i] == '-') && i > start && (line[i - 1] == 'e' || line[i - 1] == 'E')))
                    ) {
                        i++
                    }
                    if (i > start && (c.isDigit() || i > start + 1)) {
                        tokens.add(SyntaxToken(start, i, SyntaxTokenKind.NUMBER))
                    } else {
                        i = start + 1
                    }
                }
                c.isLetter() -> {
                    val start = i
                    while (i < n && line[i].isLetter()) i++
                    when (line.substring(start, i)) {
                        "true", "false" -> tokens.add(SyntaxToken(start, i, SyntaxTokenKind.BOOLEAN))
                        "null" -> tokens.add(SyntaxToken(start, i, SyntaxTokenKind.NULL_OR_COMMENT))
                    }
                }
                else -> i++
            }
        }
        return tokens
    }

    private fun tokenizeLogLine(line: String): List<SyntaxToken> {
        val tokens = ArrayList<SyntaxToken>()
        LOG_TIMESTAMP_REGEX.find(line)?.let { m ->
            tokens.add(SyntaxToken(m.range.first, m.range.last + 1, SyntaxTokenKind.NULL_OR_COMMENT))
        }
        LOG_ERROR_REGEX.findAll(line).forEach { m ->
            tokens.add(SyntaxToken(m.range.first, m.range.last + 1, SyntaxTokenKind.LOG_ERROR))
        }
        LOG_WARN_REGEX.findAll(line).forEach { m ->
            tokens.add(SyntaxToken(m.range.first, m.range.last + 1, SyntaxTokenKind.LOG_WARN))
        }
        LOG_INFO_REGEX.findAll(line).forEach { m ->
            tokens.add(SyntaxToken(m.range.first, m.range.last + 1, SyntaxTokenKind.KEYWORD))
        }
        return tokens
    }

    private fun tokenizeXmlLine(line: String): List<SyntaxToken> {
        val tokens = ArrayList<SyntaxToken>()
        val n = line.length
        var i = 0
        var inTag = false
        while (i < n) {
            when {
                line.startsWith("<!--", i) -> {
                    val end = line.indexOf("-->", i + 4).let { if (it == -1) n else it + 3 }
                    tokens.add(SyntaxToken(i, end, SyntaxTokenKind.NULL_OR_COMMENT))
                    i = end
                }
                inTag && (line[i] == '"' || line[i] == '\'') -> {
                    val quote = line[i]
                    val start = i++
                    while (i < n && line[i] != quote) i++
                    if (i < n) i++
                    tokens.add(SyntaxToken(start, i, SyntaxTokenKind.STRING))
                }
                line[i] == '<' -> {
                    inTag = true
                    val start = i++
                    if (i < n && (line[i] == '/' || line[i] == '?' || line[i] == '!')) i++
                    while (i < n && (line[i].isLetterOrDigit() || line[i] == ':' || line[i] == '-' || line[i] == '_' || line[i] == '.')) {
                        i++
                    }
                    if (i > start + 1) {
                        tokens.add(SyntaxToken(start, i, SyntaxTokenKind.KEYWORD))
                    }
                }
                line[i] == '>' -> {
                    inTag = false
                    i++
                }
                else -> i++
            }
        }
        return tokens
    }

    private fun tokenizeMarkdownLine(line: String): List<SyntaxToken> {
        val trimmed = line.trimStart()
        val lead = line.length - trimmed.length
        val n = line.length
        if (trimmed.startsWith("#")) {
            return listOf(SyntaxToken(lead, n, SyntaxTokenKind.KEYWORD))
        }
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            return listOf(SyntaxToken(lead, n, SyntaxTokenKind.STRING))
        }
        if (trimmed.startsWith(">")) {
            return listOf(SyntaxToken(lead, n, SyntaxTokenKind.NULL_OR_COMMENT))
        }
        val tokens = ArrayList<SyntaxToken>()
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ")) {
            tokens.add(SyntaxToken(lead, lead + 1, SyntaxTokenKind.KEYWORD))
        }
        var i = lead
        while (i < n) {
            when {
                line[i] == '`' -> {
                    val end = line.indexOf('`', i + 1)
                    if (end != -1) {
                        tokens.add(SyntaxToken(i, end + 1, SyntaxTokenKind.STRING))
                        i = end + 1
                    } else {
                        i++
                    }
                }
                line.startsWith("**", i) -> {
                    val end = line.indexOf("**", i + 2)
                    if (end != -1) {
                        tokens.add(SyntaxToken(i, end + 2, SyntaxTokenKind.BOOLEAN))
                        i = end + 2
                    } else {
                        i++
                    }
                }
                line[i] == '[' -> {
                    val closeBracket = line.indexOf(']', i + 1)
                    val openParen = if (closeBracket != -1 && closeBracket + 1 < n && line[closeBracket + 1] == '(') closeBracket + 1 else -1
                    val closeParen = if (openParen != -1) line.indexOf(')', openParen + 1) else -1
                    if (closeBracket != -1 && closeParen != -1) {
                        tokens.add(SyntaxToken(i, closeBracket + 1, SyntaxTokenKind.KEYWORD))
                        tokens.add(SyntaxToken(openParen, closeParen + 1, SyntaxTokenKind.STRING))
                        i = closeParen + 1
                    } else {
                        i++
                    }
                }
                else -> i++
            }
        }
        return tokens
    }

    private fun tokenizeIniLine(line: String): List<SyntaxToken> {
        val trimmed = line.trimStart()
        val lead = line.length - trimmed.length
        val n = line.length
        if (trimmed.startsWith("#") || trimmed.startsWith(";")) {
            return listOf(SyntaxToken(lead, n, SyntaxTokenKind.NULL_OR_COMMENT))
        }
        if (trimmed.startsWith("[") && trimmed.trimEnd().endsWith("]")) {
            return listOf(SyntaxToken(lead, line.trimEnd().length, SyntaxTokenKind.BOOLEAN))
        }
        val eqIdx = line.indexOf('=', lead)
        if (eqIdx <= lead) return emptyList()
        val tokens = ArrayList<SyntaxToken>(3)
        tokens.add(SyntaxToken(lead, eqIdx, SyntaxTokenKind.KEYWORD))
        val valStart = (eqIdx + 1).let { start ->
            var p = start
            while (p < n && line[p].isWhitespace()) p++
            p
        }
        if (valStart < n) {
            val rawVal = line.substring(valStart).trimEnd()
            val valEnd = valStart + rawVal.length
            val kind = when {
                rawVal.equals("true", ignoreCase = true) || rawVal.equals("false", ignoreCase = true) -> SyntaxTokenKind.BOOLEAN
                rawVal.toDoubleOrNull() != null -> SyntaxTokenKind.NUMBER
                else -> SyntaxTokenKind.STRING
            }
            if (valEnd > valStart) {
                tokens.add(SyntaxToken(valStart, valEnd, kind))
            }
        }
        return tokens
    }

    private fun tokenizeCodeLikeLine(
        line: String,
        isSql: Boolean,
        allowHashComment: Boolean
    ): List<SyntaxToken> {
        val tokens = ArrayList<SyntaxToken>()
        val n = line.length
        var i = 0
        while (i < n) {
            val c = line[i]
            when {
                (c == '/' && i + 1 < n && line[i + 1] == '/') ||
                    (isSql && c == '-' && i + 1 < n && line[i + 1] == '-') ||
                    (allowHashComment && c == '#') -> {
                    tokens.add(SyntaxToken(i, n, SyntaxTokenKind.NULL_OR_COMMENT))
                    break
                }
                c == '/' && i + 1 < n && line[i + 1] == '*' -> {
                    val end = line.indexOf("*/", i + 2).let { if (it == -1) n else it + 2 }
                    tokens.add(SyntaxToken(i, end, SyntaxTokenKind.NULL_OR_COMMENT))
                    i = end
                }
                c == '"' || c == '\'' || c == '`' -> {
                    val quote = c
                    val start = i++
                    while (i < n) {
                        val ch = line[i++]
                        if (isSql && quote == '\'') {
                            if (ch == '\'') {
                                if (i < n && line[i] == '\'') i++ else break
                            }
                        } else if (ch == '\\' && i < n) {
                            i++
                        } else if (ch == quote) {
                            break
                        }
                    }
                    tokens.add(SyntaxToken(start, i, SyntaxTokenKind.STRING))
                }
                c.isDigit() -> {
                    val start = i
                    if (c == '0' && i + 1 < n && (line[i + 1] == 'x' || line[i + 1] == 'X')) {
                        i += 2
                        while (i < n && (line[i].isDigit() || line[i] in 'a'..'f' || line[i] in 'A'..'F' || line[i] == '_')) i++
                    } else {
                        while (i < n && (line[i].isDigit() || line[i] == '.' || line[i] == '_')) i++
                    }
                    tokens.add(SyntaxToken(start, i, SyntaxTokenKind.NUMBER))
                }
                c.isLetter() || c == '_' || c == '@' -> {
                    val start = i++
                    while (i < n && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                    val word = line.substring(start, i)
                    when {
                        word.startsWith("@") -> tokens.add(SyntaxToken(start, i, SyntaxTokenKind.BOOLEAN))
                        isSql && (word.equals("true", ignoreCase = true) || word.equals("false", ignoreCase = true)) -> {
                            tokens.add(SyntaxToken(start, i, SyntaxTokenKind.BOOLEAN))
                        }
                        isSql && word.equals("null", ignoreCase = true) -> {
                            tokens.add(SyntaxToken(start, i, SyntaxTokenKind.NULL_OR_COMMENT))
                        }
                        word == "true" || word == "false" || word == "True" || word == "False" -> {
                            tokens.add(SyntaxToken(start, i, SyntaxTokenKind.BOOLEAN))
                        }
                        word == "null" || word == "None" || word == "nil" || word == "undefined" -> {
                            tokens.add(SyntaxToken(start, i, SyntaxTokenKind.NULL_OR_COMMENT))
                        }
                        isSql && word.lowercase(Locale.ROOT) in SQL_KEYWORDS -> {
                            tokens.add(SyntaxToken(start, i, SyntaxTokenKind.KEYWORD))
                        }
                        !isSql && word in CODE_KEYWORDS -> {
                            tokens.add(SyntaxToken(start, i, SyntaxTokenKind.KEYWORD))
                        }
                    }
                }
                else -> i++
            }
        }
        return tokens
    }
}
