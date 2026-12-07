package com.lianglliu.filewise.core.domain.json

import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.model.Limits

class JsonLexer(
    private val maxDepth: Int = Limits.JSON_MAX_DEPTH,
    private val maxNodes: Int = Limits.JSON_MAX_NODES,
    private val maxTokenChars: Int = Limits.DEFAULT.jsonMaxTokenBytes.toInt()
) {

    /**
     * 严格遵循 RFC 8259 的零递归 JSON 词法/语法分析器。
     * 若输入包含 UTF-8 BOM（`\uFEFF`），仅将扫描起点前移 1 位而非裁剪原串，
     * 确保 [JsonNodeStore] 中记录的所有切片偏移与调用方原始字符串严格对齐。
     */
    fun parse(json: String): FwResult<JsonNodeStore> {
        val len = json.length
        if (len == 0) {
            return FwResult.Failure(FwError.JsonSyntax(1, 1, "Empty input"))
        }

        val store = JsonNodeStore(minOf(len / 8 + 16, 65536))
        var index = if (json[0] == '\uFEFF') 1 else 0
        var line = 1
        var lineStartOffset = index

        fun column(): Int = index - lineStartOffset + 1

        fun skipWhitespace() {
            while (index < len) {
                when (json[index]) {
                    ' ', '\t', '\r' -> index++
                    '\n' -> {
                        line++
                        index++
                        lineStartOffset = index
                    }
                    else -> return
                }
            }
        }

        fun scanStringEnd(): FwResult<Int> {
            // 调用时 index 指向起始 '"'
            val start = index
            index++
            while (index < len) {
                val c = json[index]
                if (c == '"') {
                    val tokenLen = index - start + 1
                    if (tokenLen > maxTokenChars) {
                        return FwResult.Failure(FwError.TooLarge(tokenLen.toLong(), maxTokenChars.toLong()))
                    }
                    val endQuote = index
                    index++
                    return FwResult.Success(endQuote)
                }
                if (c < ' ') {
                    return FwResult.Failure(
                        FwError.JsonSyntax(line, column(), "Unescaped control character in string")
                    )
                }
                if (c == '\\') {
                    index++
                    if (index >= len) {
                        return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unterminated escape sequence"))
                    }
                    when (json[index]) {
                        '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> index++
                        'u' -> {
                            if (index + 4 >= len) {
                                return FwResult.Failure(
                                    FwError.JsonSyntax(line, column(), "Incomplete unicode escape")
                                )
                            }
                            for (k in 1..4) {
                                if (!isHexDigit(json[index + k])) {
                                    return FwResult.Failure(
                                        FwError.JsonSyntax(line, column(), "Invalid hex digit in unicode escape")
                                    )
                                }
                            }
                            index += 5
                        }
                        else -> return FwResult.Failure(
                            FwError.JsonSyntax(line, column(), "Invalid escape character '\\${json[index]}'")
                        )
                    }
                } else {
                    index++
                }
            }
            return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unterminated string literal"))
        }

        fun scanNumberEnd(): FwResult<Int> {
            val start = index
            if (index < len && json[index] == '-') index++
            if (index >= len) {
                return FwResult.Failure(FwError.JsonSyntax(line, column(), "Expected digit after '-'"))
            }
            if (json[index] == '0') {
                index++
                if (index < len && json[index] in '0'..'9') {
                    return FwResult.Failure(FwError.JsonSyntax(line, column(), "Leading zeros are not allowed"))
                }
            } else if (json[index] in '1'..'9') {
                while (index < len && json[index] in '0'..'9') index++
            } else {
                return FwResult.Failure(FwError.JsonSyntax(line, column(), "Invalid number literal"))
            }

            if (index < len && json[index] == '.') {
                index++
                if (index >= len || json[index] !in '0'..'9') {
                    return FwResult.Failure(FwError.JsonSyntax(line, column(), "Expected digit after '.'"))
                }
                while (index < len && json[index] in '0'..'9') index++
            }

            if (index < len && (json[index] == 'e' || json[index] == 'E')) {
                index++
                if (index < len && (json[index] == '+' || json[index] == '-')) index++
                if (index >= len || json[index] !in '0'..'9') {
                    return FwResult.Failure(FwError.JsonSyntax(line, column(), "Expected digit in exponent"))
                }
                while (index < len && json[index] in '0'..'9') index++
            }

            val tokenLen = index - start
            if (tokenLen > maxTokenChars) {
                return FwResult.Failure(FwError.TooLarge(tokenLen.toLong(), maxTokenChars.toLong()))
            }
            return FwResult.Success(index)
        }

        // 状态机：每个容器帧记录自身是否已包含元素，严格校验逗号与闭合符
        val stack = IntArray(maxDepth + 2)
        val hasItems = BooleanArray(maxDepth + 2)
        var stackTop = -1

        skipWhitespace()
        if (index >= len) {
            return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unexpected end of input"))
        }

        var rootId = -1

        while (true) {
            skipWhitespace()
            if (index >= len) break

            if (rootId != -1 && stackTop < 0) {
                return FwResult.Failure(
                    FwError.JsonSyntax(line, column(), "Unexpected trailing content after JSON value")
                )
            }

            val currentParent = if (stackTop >= 0) stack[stackTop] else -1
            var keyStart = -1
            var keyEnd = -1

            if (currentParent >= 0) {
                val parentType = store.types[currentParent]
                val c = json[index]
                if (parentType == JsonNodeType.OBJECT.code) {
                    if (c == '}') {
                        store.valueEnds[currentParent] = index + 1
                        index++
                        stackTop--
                        continue
                    }
                    if (hasItems[stackTop]) {
                        if (c != ',') {
                            return FwResult.Failure(FwError.JsonSyntax(line, column(), "Expected ',' or '}' in object"))
                        }
                        index++
                        skipWhitespace()
                        if (index >= len || json[index] == '}') {
                            return FwResult.Failure(FwError.JsonSyntax(line, column(), "Trailing comma in object"))
                        }
                    } else if (c == ',') {
                        return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unexpected leading ',' in object"))
                    }

                    if (index >= len || json[index] != '"') {
                        return FwResult.Failure(FwError.JsonSyntax(line, column(), "Expected string key in object"))
                    }
                    keyStart = index + 1
                    when (val endRes = scanStringEnd()) {
                        is FwResult.Success -> keyEnd = endRes.data
                        is FwResult.Failure -> return endRes
                    }
                    skipWhitespace()
                    if (index >= len || json[index] != ':') {
                        return FwResult.Failure(FwError.JsonSyntax(line, column(), "Expected ':' after key"))
                    }
                    index++
                    skipWhitespace()
                    if (index >= len) {
                        return FwResult.Failure(FwError.JsonSyntax(line, column(), "Expected value after ':'"))
                    }
                } else if (parentType == JsonNodeType.ARRAY.code) {
                    if (c == ']') {
                        store.valueEnds[currentParent] = index + 1
                        index++
                        stackTop--
                        continue
                    }
                    if (hasItems[stackTop]) {
                        if (c != ',') {
                            return FwResult.Failure(FwError.JsonSyntax(line, column(), "Expected ',' or ']' in array"))
                        }
                        index++
                        skipWhitespace()
                        if (index >= len || json[index] == ']') {
                            return FwResult.Failure(FwError.JsonSyntax(line, column(), "Trailing comma in array"))
                        }
                    } else if (c == ',') {
                        return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unexpected leading ',' in array"))
                    }
                }
            }

            if (index >= len) {
                return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unexpected end of input"))
            }

            val currentDepth = stackTop + 1
            if (currentDepth > maxDepth) {
                return FwResult.Failure(FwError.JsonTooDeep(maxDepth))
            }

            val ch = json[index]
            val valueStart = index
            val nodeType = when (ch) {
                '{' -> JsonNodeType.OBJECT
                '[' -> JsonNodeType.ARRAY
                '"' -> JsonNodeType.STRING
                't', 'f' -> JsonNodeType.BOOLEAN
                'n' -> JsonNodeType.NULL
                '-', in '0'..'9' -> JsonNodeType.NUMBER
                else -> return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unexpected character '$ch'"))
            }

            if (store.size >= maxNodes) {
                return FwResult.Failure(FwError.TooLarge(store.size.toLong(), maxNodes.toLong()))
            }

            val nodeId = store.allocateNode(
                type = nodeType,
                depth = currentDepth,
                keyStart = keyStart,
                keyEnd = keyEnd,
                valueStart = valueStart,
                parentIndex = currentParent
            )

            if (rootId == -1) rootId = nodeId
            if (currentParent >= 0) {
                store.addChild(currentParent, nodeId)
                hasItems[stackTop] = true
            }

            when (nodeType) {
                JsonNodeType.OBJECT, JsonNodeType.ARRAY -> {
                    index++
                    stackTop++
                    stack[stackTop] = nodeId
                    hasItems[stackTop] = false
                }
                JsonNodeType.STRING -> {
                    when (val endRes = scanStringEnd()) {
                        is FwResult.Success -> store.valueEnds[nodeId] = endRes.data + 1
                        is FwResult.Failure -> return endRes
                    }
                }
                JsonNodeType.BOOLEAN -> {
                    if (json.startsWith("true", index)) {
                        index += 4
                    } else if (json.startsWith("false", index)) {
                        index += 5
                    } else {
                        return FwResult.Failure(FwError.JsonSyntax(line, column(), "Invalid boolean literal"))
                    }
                    store.valueEnds[nodeId] = index
                }
                JsonNodeType.NULL -> {
                    if (json.startsWith("null", index)) {
                        index += 4
                    } else {
                        return FwResult.Failure(FwError.JsonSyntax(line, column(), "Invalid null literal"))
                    }
                    store.valueEnds[nodeId] = index
                }
                JsonNodeType.NUMBER -> {
                    when (val endRes = scanNumberEnd()) {
                        is FwResult.Success -> store.valueEnds[nodeId] = endRes.data
                        is FwResult.Failure -> return endRes
                    }
                }
            }
        }

        if (stackTop >= 0) {
            return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unexpected end of input"))
        }

        return FwResult.Success(store)
    }

    private fun isHexDigit(c: Char): Boolean =
        c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'
}
