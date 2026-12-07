package com.lianglliu.filewise.core.domain.json

import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.IndentStyle
import com.lianglliu.filewise.core.model.Limits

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
                var result = formatFromTree(trimmed, lexerResult.data, indentUnit, eolStr, bracketSpacing)
                if (insertFinalNewline && !result.endsWith(eolStr)) {
                    result += eolStr
                }
                return result
            }
        }

        var result = formatStream(trimmed, indentUnit, eolStr, bracketSpacing)
        if (insertFinalNewline && !result.endsWith(eolStr)) {
            result += eolStr
        }
        return result
    }

    fun minify(json: String): String {
        val source = json.removePrefix("\uFEFF")
        val sb = StringBuilder(source.length)
        var inString = false
        var isEscape = false

        for (i in source.indices) {
            val c = source[i]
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

    private fun formatStream(
        json: String,
        indentUnit: String,
        eol: String,
        bracketSpacing: Boolean
    ): String {
        val sb = StringBuilder(json.length + json.length / 4)
        var indentLevel = 0
        var inString = false
        var isEscape = false
        val n = json.length
        var i = 0

        while (i < n) {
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
                i++
                continue
            }

            when (c) {
                '"' -> {
                    inString = true
                    sb.append(c)
                    i++
                }
                '{', '[' -> {
                    // 空对象/空数组不再输出中间带空格的空行，并正确响应 bracketSpacing
                    val closing = if (c == '{') '}' else ']'
                    var peek = i + 1
                    while (peek < n && isJsonWhitespace(json[peek])) peek++
                    if (peek < n && json[peek] == closing) {
                        if (c == '{') {
                            sb.append(if (bracketSpacing) "{ }" else "{}")
                        } else {
                            sb.append("[]")
                        }
                        i = peek + 1
                    } else {
                        sb.append(c).append(eol)
                        indentLevel = minOf(indentLevel + 1, Limits.JSON_MAX_DEPTH)
                        appendIndentUnit(sb, indentLevel, indentUnit)
                        i++
                    }
                }
                '}', ']' -> {
                    sb.append(eol)
                    indentLevel = maxOf(0, indentLevel - 1)
                    appendIndentUnit(sb, indentLevel, indentUnit)
                    sb.append(c)
                    i++
                }
                ',' -> {
                    sb.append(c).append(eol)
                    appendIndentUnit(sb, indentLevel, indentUnit)
                    i++
                }
                ':' -> {
                    sb.append(": ")
                    i++
                }
                ' ', '\t', '\r', '\n' -> { i++ }
                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        return sb.toString()
    }

    /** 迭代式树形排序格式化：支持空字符串键 `""` 且绝不因深嵌套发生 StackOverflowError。 */
    private fun formatFromTree(
        raw: String,
        store: JsonNodeStore,
        indentUnit: String,
        eol: String,
        bracketSpacing: Boolean
    ): String {
        if (store.size == 0) return ""
        val sb = StringBuilder(raw.length + raw.length / 4)

        class Frame(
            val isObject: Boolean,
            val children: IntArray,
            val level: Int,
            var nextIdx: Int = 0
        )

        val frames = ArrayDeque<Frame>()

        fun emitNode(nodeId: Int, level: Int) {
            val type = JsonNodeType.fromCode(store.types[nodeId])
            when (type) {
                JsonNodeType.OBJECT -> {
                    val childCount = store.childCounts[nodeId]
                    if (childCount == 0) {
                        sb.append(if (bracketSpacing) "{ }" else "{}")
                        return
                    }
                    sb.append("{").append(eol)
                    val children = ArrayList<Pair<Int, String>>(childCount)
                    var c = store.firstChildren[nodeId]
                    while (c != -1) {
                        val ks = store.keyStarts[c]
                        val ke = store.keyEnds[c]
                        val keyText = if (ks >= 0 && ke >= ks) raw.substring(ks, ke) else ""
                        children.add(c to keyText)
                        c = store.nextSiblings[c]
                    }
                    children.sortBy { it.second }
                    val sortedIds = IntArray(children.size) { children[it].first }
                    frames.addLast(Frame(isObject = true, children = sortedIds, level = level))
                }
                JsonNodeType.ARRAY -> {
                    val childCount = store.childCounts[nodeId]
                    if (childCount == 0) {
                        sb.append("[]")
                        return
                    }
                    sb.append("[").append(eol)
                    val ids = IntArray(childCount)
                    var idx = 0
                    var c = store.firstChildren[nodeId]
                    while (c != -1 && idx < childCount) {
                        ids[idx++] = c
                        c = store.nextSiblings[c]
                    }
                    frames.addLast(Frame(isObject = false, children = ids, level = level))
                }
                JsonNodeType.STRING,
                JsonNodeType.NUMBER,
                JsonNodeType.BOOLEAN,
                JsonNodeType.NULL -> {
                    val vs = store.valueStarts[nodeId]
                    val ve = store.valueEnds[nodeId]
                    if (vs >= 0 && ve >= vs && ve <= raw.length) {
                        sb.append(raw, vs, ve)
                    }
                }
            }
        }

        emitNode(0, 0)
        while (frames.isNotEmpty()) {
            val frame = frames.last()
            if (frame.nextIdx > 0 && frame.nextIdx < frame.children.size) {
                sb.append(",").append(eol)
            } else if (frame.nextIdx > 0) {
                sb.append(eol)
            }

            if (frame.nextIdx >= frame.children.size) {
                frames.removeLast()
                appendIndentUnit(sb, frame.level, indentUnit)
                sb.append(if (frame.isObject) "}" else "]")
                continue
            }

            val childId = frame.children[frame.nextIdx++]
            appendIndentUnit(sb, frame.level + 1, indentUnit)
            if (frame.isObject) {
                val ks = store.keyStarts[childId]
                val ke = store.keyEnds[childId]
                sb.append('"')
                if (ks >= 0 && ke >= ks && ke <= raw.length) {
                    sb.append(raw, ks, ke)
                }
                sb.append("\": ")
            }
            emitNode(childId, frame.level + 1)
        }
        return sb.toString()
    }

    private fun isJsonWhitespace(c: Char): Boolean = c == ' ' || c == '\t' || c == '\r' || c == '\n'

    private fun appendIndentUnit(sb: StringBuilder, level: Int, indentUnit: String) {
        val capped = level.coerceIn(0, Limits.JSON_MAX_DEPTH)
        for (i in 0 until capped) {
            sb.append(indentUnit)
        }
    }
}
