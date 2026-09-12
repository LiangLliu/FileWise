package com.lianglliu.filewise.core.domain.json

import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.IndentStyle

object JsonFormatter {

    fun format(
        json: String,
        indentSpaces: Int = 2,
        indentStyle: IndentStyle = IndentStyle.SPACES,
        bracketSpacing: Boolean = true,
        sortKeys: Boolean = false,
        insertFinalNewline: Boolean = true,
        endOfLine: EndOfLine = EndOfLine.LF
    ): String {
        val trimmed = json.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) return json

        val detectedEol = if (json.contains("\r\n")) "\r\n" else "\n"
        val eolStr = when (endOfLine) {
            EndOfLine.LF -> "\n"
            EndOfLine.CRLF -> "\r\n"
            EndOfLine.PRESERVE -> detectedEol
        }
        val indentUnit = if (indentStyle == IndentStyle.TABS) "\t" else " ".repeat(indentSpaces.coerceIn(1, 8))

        if (sortKeys) {
            val lexerResult = JsonLexer().parse(trimmed)
            if (lexerResult is FwResult.Success) {
                val formattedSorted = formatFromTree(trimmed, lexerResult.data, indentUnit, eolStr, bracketSpacing)
                var result = formattedSorted
                if (insertFinalNewline && !result.endsWith(eolStr)) {
                    result += eolStr
                }
                return result
            }
        }

        var result = formatStream(trimmed, indentUnit, eolStr)
        if (insertFinalNewline && !result.endsWith(eolStr)) {
            result += eolStr
        }
        return result
    }

    fun minify(json: String): String {
        val sb = StringBuilder(json.length)
        var inString = false
        var isEscape = false

        for (i in json.indices) {
            val c = json[i]
            if (inString) {
                sb.append(c)
                if (isEscape) {
                    isEscape = false
                } else if (c == '"') {
                    inString = false
                } else if (c == '\\') {
                    isEscape = true
                }
                continue
            }

            when (c) {
                '"' -> {
                    inString = true
                    sb.append(c)
                }
                ' ', '\t', '\r', '\n' -> {}
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun formatStream(json: String, indentUnit: String, eol: String): String {
        val sb = StringBuilder(json.length + json.length / 4)
        var indentLevel = 0
        var inString = false
        var isEscape = false

        for (i in json.indices) {
            val c = json[i]
            if (inString) {
                sb.append(c)
                if (isEscape) {
                    isEscape = false
                } else if (c == '"') {
                    inString = false
                } else if (c == '\\') {
                    isEscape = true
                }
                continue
            }

            when (c) {
                '"' -> {
                    inString = true
                    sb.append(c)
                }
                '{', '[' -> {
                    sb.append(c).append(eol)
                    indentLevel++
                    appendIndentUnit(sb, indentLevel, indentUnit)
                }
                '}', ']' -> {
                    sb.append(eol)
                    indentLevel = maxOf(0, indentLevel - 1)
                    appendIndentUnit(sb, indentLevel, indentUnit)
                    sb.append(c)
                }
                ',' -> {
                    sb.append(c).append(eol)
                    appendIndentUnit(sb, indentLevel, indentUnit)
                }
                ':' -> {
                    sb.append(": ")
                }
                ' ', '\t', '\r', '\n' -> {}
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun formatFromTree(
        raw: String,
        store: JsonNodeStore,
        indentUnit: String,
        eol: String,
        bracketSpacing: Boolean
    ): String {
        val sb = StringBuilder(raw.length + raw.length / 4)

        fun printNode(nodeId: Int, level: Int) {
            val type = JsonNodeType.fromCode(store.types[nodeId])
            when (type) {
                JsonNodeType.OBJECT -> {
                    val childCount = store.childCounts[nodeId]
                    if (childCount == 0) {
                        sb.append(if (bracketSpacing) "{ }" else "{}")
                        return
                    }
                    sb.append("{").append(eol)
                    val children = mutableListOf<Int>()
                    var c = store.firstChildren[nodeId]
                    while (c != -1) {
                        children.add(c)
                        c = store.nextSiblings[c]
                    }
                    children.sortBy { childId ->
                        val ks = store.keyStarts[childId]
                        val ke = store.keyEnds[childId]
                        if (ks in 0 until ke) raw.substring(ks, ke) else ""
                    }
                    for (i in children.indices) {
                        val childId = children[i]
                        appendIndentUnit(sb, level + 1, indentUnit)
                        val ks = store.keyStarts[childId]
                        val ke = store.keyEnds[childId]
                        if (ks in 0 until ke) {
                            sb.append("\"").append(raw.substring(ks, ke)).append("\"")
                        }
                        sb.append(": ")
                        printNode(childId, level + 1)
                        if (i < children.size - 1) {
                            sb.append(",")
                        }
                        sb.append(eol)
                    }
                    appendIndentUnit(sb, level, indentUnit)
                    sb.append("}")
                }
                JsonNodeType.ARRAY -> {
                    val childCount = store.childCounts[nodeId]
                    if (childCount == 0) {
                        sb.append("[]")
                        return
                    }
                    sb.append("[").append(eol)
                    val children = mutableListOf<Int>()
                    var c = store.firstChildren[nodeId]
                    while (c != -1) {
                        children.add(c)
                        c = store.nextSiblings[c]
                    }
                    for (i in children.indices) {
                        val childId = children[i]
                        appendIndentUnit(sb, level + 1, indentUnit)
                        printNode(childId, level + 1)
                        if (i < children.size - 1) {
                            sb.append(",")
                        }
                        sb.append(eol)
                    }
                    appendIndentUnit(sb, level, indentUnit)
                    sb.append("]")
                }
                JsonNodeType.STRING,
                JsonNodeType.NUMBER,
                JsonNodeType.BOOLEAN,
                JsonNodeType.NULL -> {
                    val vs = store.valueStarts[nodeId]
                    val ve = store.valueEnds[nodeId]
                    if (vs in 0 until ve) {
                        sb.append(raw.substring(vs, ve))
                    }
                }
            }
        }

        if (store.size > 0) {
            printNode(0, 0)
        }
        return sb.toString()
    }

    private fun appendIndentUnit(sb: StringBuilder, level: Int, indentUnit: String) {
        for (i in 0 until level) {
            sb.append(indentUnit)
        }
    }
}
