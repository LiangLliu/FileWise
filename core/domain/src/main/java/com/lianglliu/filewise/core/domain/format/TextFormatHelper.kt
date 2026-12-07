package com.lianglliu.filewise.core.domain.format

import com.lianglliu.filewise.core.domain.json.JsonFormatter
import com.lianglliu.filewise.core.domain.json.JsonLexer
import com.lianglliu.filewise.core.model.FormattingPreferences
import java.util.Locale

object TextFormatHelper {

    enum class TextFormatCategory {
        JSON,
        XML,
        SQL,
        CODE,
        TEXT
    }

    private val sqlStartRegex = Regex(
        """^(?:--[^\n]*\n\s*|/\*[\s\S]*?\*/\s*)*(?:SELECT|INSERT|UPDATE|DELETE|CREATE|ALTER|DROP|WITH)\b""",
        RegexOption.IGNORE_CASE
    )

    // 严格缩进敏感语言/数据格式：绝不按大括号拍平缩进
    private val indentSensitiveExtensions = setOf(
        "py", "pyw", "pyi", "yaml", "yml", "md", "markdown", "mdown", "mkd",
        "ini", "toml", "conf", "cnf", "config", "properties", "env",
        "csv", "tsv", "sh", "bash", "zsh", "fish",
        "diff", "patch", "jsonl", "ndjson"
    )

    private val braceCodeHeuristicRegex = Regex(
        """\b(?:fun|class|interface|object|struct|enum|function|def|public|private|protected|void|int|val|var|const|let|if|for|while|switch|try|catch)\b[^;\n]*\{"""
    )

    /**
     * 根据文件名扩展名与内容特征探测文本类别
     */
    fun detectCategory(fileName: String?, content: String): TextFormatCategory {
        val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT) ?: ""
        if (ext in setOf("json", "geojson")) return TextFormatCategory.JSON
        if (ext in setOf("xml", "html", "htm", "xhtml", "svg", "plist", "xaml", "xsl", "xslt", "pom", "rss", "atom")) return TextFormatCategory.XML
        if (ext == "sql") return TextFormatCategory.SQL
        if (ext in setOf(
                "java", "kt", "kts", "c", "cpp", "cc", "cxx", "h", "hpp", "cs",
                "js", "mjs", "cjs", "jsx", "ts", "mts", "cts", "tsx", "vue", "svelte",
                "css", "scss", "less", "rs", "go", "php", "dart", "swift", "jsonc"
            )
        ) return TextFormatCategory.CODE
        if (ext in indentSensitiveExtensions) return TextFormatCategory.TEXT

        // 通用文本后缀（.txt / .log）或无后缀（如剪贴板）：按内容启发式识别 JSON / XML / SQL / 大括号代码
        val trimmed = content.removePrefix("\uFEFF").trimStart()
        if (looksLikeStrictJson(trimmed)) return TextFormatCategory.JSON
        if (looksLikeXml(trimmed)) return TextFormatCategory.XML
        if (sqlStartRegex.containsMatchIn(trimmed)) return TextFormatCategory.SQL
        if (trimmed.contains('{') && trimmed.contains('}') && braceCodeHeuristicRegex.containsMatchIn(trimmed)) {
            return TextFormatCategory.CODE
        }

        return TextFormatCategory.TEXT
    }

    /**
     * 智能格式化任意文本或代码内容（带全量格式化偏好设置）
     */
    fun format(text: String, fileName: String? = null, preferences: FormattingPreferences): String {
        return when (detectCategory(fileName, text)) {
            TextFormatCategory.JSON -> JsonFormatter.format(
                json = text,
                indentSpaces = preferences.tabSize,
                indentStyle = preferences.indentStyle,
                bracketSpacing = preferences.bracketSpacing,
                sortKeys = preferences.sortJsonKeys,
                insertFinalNewline = preferences.insertFinalNewline,
                endOfLine = preferences.endOfLine
            )
            TextFormatCategory.XML -> XmlFormatter.format(
                xml = text,
                indentSpaces = preferences.tabSize,
                indentStyle = preferences.indentStyle,
                spaceBeforeSelfClose = preferences.xmlSpaceBeforeSelfClose,
                insertFinalNewline = preferences.insertFinalNewline,
                endOfLine = preferences.endOfLine
            )
            TextFormatCategory.SQL -> SqlFormatter.format(
                sql = text,
                indentSpaces = preferences.tabSize,
                indentStyle = preferences.indentStyle,
                keywordCase = preferences.sqlKeywordCase,
                insertFinalNewline = preferences.insertFinalNewline,
                endOfLine = preferences.endOfLine
            )
            TextFormatCategory.CODE -> CodeFormatter.format(text, preferences)
            TextFormatCategory.TEXT -> CodeFormatter.formatPlainText(text, preferences)
        }
    }

    /**
     * 智能格式化任意文本或代码内容（兼容接口）
     */
    fun format(text: String, fileName: String? = null, tabSize: Int = 2): String {
        return format(text, fileName, FormattingPreferences(tabSize = tabSize))
    }

    /**
     * 智能压缩任意文本或代码内容
     */
    fun minify(text: String, fileName: String? = null): String {
        return when (detectCategory(fileName, text)) {
            TextFormatCategory.JSON -> JsonFormatter.minify(text)
            TextFormatCategory.XML -> XmlFormatter.minify(text)
            TextFormatCategory.SQL -> SqlFormatter.minify(text)
            TextFormatCategory.CODE -> CodeFormatter.minify(text)
            TextFormatCategory.TEXT -> CodeFormatter.minify(text)
        }
    }

    /**
     * 兼容接口：若文本为合法 JSON 则格式化，否则返回 null
     */
    fun tryFormatJson(text: String, preferences: FormattingPreferences): String? {
        val trimmed = text.removePrefix("\uFEFF").trimStart()
        if (!looksLikeStrictJson(trimmed)) return null
        return JsonFormatter.format(
            json = text,
            indentSpaces = preferences.tabSize,
            indentStyle = preferences.indentStyle,
            bracketSpacing = preferences.bracketSpacing,
            sortKeys = preferences.sortJsonKeys,
            insertFinalNewline = preferences.insertFinalNewline,
            endOfLine = preferences.endOfLine
        )
    }

    fun tryFormatJson(text: String, tabSize: Int = 2): String? {
        return tryFormatJson(text, FormattingPreferences(tabSize = tabSize))
    }

    private fun looksLikeStrictJson(trimmed: String): Boolean {
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return false
        // 避免将 INI `[section]` 或日志 `[2026-...]` 误判为 JSON：快速校验前缀并确认语法
        val probe = if (trimmed.length <= 256 * 1024) {
            JsonLexer().parse(trimmed).isSuccess
        } else {
            // 超大文本用结构特征快速判断
            val second = trimmed.drop(1).trimStart().firstOrNull()
            if (trimmed.startsWith("{")) second == '"' || second == '}'
            else second == '{' || second == '[' || second == '"' || second == ']' ||
                second == 't' || second == 'f' || second == 'n' || second == '-' || (second != null && second.isDigit())
        }
        return probe
    }

    private fun looksLikeXml(trimmed: String): Boolean {
        if (trimmed.startsWith("<?xml", ignoreCase = true) || trimmed.startsWith("<!DOCTYPE", ignoreCase = true)) {
            return true
        }
        if (trimmed.startsWith("<!--")) {
            val endComment = trimmed.indexOf("-->")
            if (endComment != -1) {
                val after = trimmed.substring(endComment + 3).trimStart()
                return after.startsWith("<") && after.contains(">")
            }
            return false
        }
        return trimmed.startsWith("<") && trimmed.length >= 3 &&
            (trimmed[1].isLetter() || trimmed[1] == '_' || trimmed[1] == '?') &&
            trimmed.contains(">")
    }
}
