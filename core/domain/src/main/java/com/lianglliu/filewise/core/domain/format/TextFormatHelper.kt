package com.lianglliu.filewise.core.domain.format

import com.lianglliu.filewise.core.domain.json.JsonFormatter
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

    /**
     * 根据文件名扩展名与内容特征探测文本类别
     */
    fun detectCategory(fileName: String?, content: String): TextFormatCategory {
        val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT) ?: ""
        if (ext in setOf("json", "jsonl", "ndjson", "geojson", "jsonc")) return TextFormatCategory.JSON
        if (ext in setOf("xml", "html", "htm", "xhtml", "svg", "plist", "xaml", "xsl", "xslt", "pom", "rss", "atom")) return TextFormatCategory.XML
        if (ext in setOf("sql")) return TextFormatCategory.SQL
        if (ext in setOf(
                "java", "kt", "kts", "c", "cpp", "cc", "cxx", "h", "hpp", "cs",
                "js", "mjs", "cjs", "jsx", "ts", "mts", "cts", "tsx", "vue", "svelte",
                "css", "scss", "less", "rs", "go", "php", "dart", "swift"
            )
        ) return TextFormatCategory.CODE

        // 基于内容启发式特征探测
        val trimmed = content.removePrefix("\uFEFF").trimStart()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return TextFormatCategory.JSON
        if (trimmed.startsWith("<?xml") || (trimmed.startsWith("<") && trimmed.contains(">") && !trimmed.startsWith("<!--"))) return TextFormatCategory.XML
        if (trimmed.startsWith("SELECT ", ignoreCase = true) ||
            trimmed.startsWith("INSERT ", ignoreCase = true) ||
            trimmed.startsWith("CREATE TABLE", ignoreCase = true) ||
            trimmed.startsWith("UPDATE ", ignoreCase = true)
        ) return TextFormatCategory.SQL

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
            TextFormatCategory.CODE,
            TextFormatCategory.TEXT -> CodeFormatter.format(text, preferences)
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
     * 兼容接口：若文本为 JSON 则格式化，否则返回 null
     */
    fun tryFormatJson(text: String, preferences: FormattingPreferences): String? {
        val trimmed = text.removePrefix("\uFEFF").trimStart()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return null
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
}
