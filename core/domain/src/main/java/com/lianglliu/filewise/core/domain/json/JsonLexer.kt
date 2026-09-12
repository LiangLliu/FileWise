package com.lianglliu.filewise.core.domain.json

import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.model.Limits

class JsonLexer(
    private val maxDepth: Int = Limits.JSON_MAX_DEPTH,
    private val maxNodes: Int = Limits.JSON_MAX_NODES
) {

    fun parse(json: String): FwResult<JsonNodeStore> {
        val len = json.length
        if (len == 0) {
            return FwResult.Failure(FwError.JsonSyntax(1, 1, "Empty input"))
        }

        val store = JsonNodeStore(minOf(len / 8 + 16, 65536))
        var index = 0
        var line = 1
        var lineStartOffset = 0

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

        val stack = IntArray(maxDepth + 2)
        var stackTop = -1

        skipWhitespace()
        if (index >= len) {
            return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unexpected end of input"))
        }

        var rootId = -1

        while (index < len) {
            skipWhitespace()
            if (index >= len) break
            if (rootId != -1 && stackTop < 0) {
                return FwResult.Failure(
                    FwError.JsonSyntax(line, column(), "Unexpected trailing content after JSON value")
                )
            }

            val currentParent = if (stackTop >= 0) stack[stackTop] else -1
            val currentDepth = stackTop + 1

            if (currentDepth > maxDepth) {
                return FwResult.Failure(FwError.JsonTooDeep(maxDepth))
            }

            var keyStart = -1
            var keyEnd = -1

            if (currentParent >= 0 && store.types[currentParent] == JsonNodeType.OBJECT.code) {
                val c = json[index]
                if (c == '}') {
                    index++
                    stackTop--
                    continue
                }
                if (c == ',') {
                    index++
                    skipWhitespace()
                }
                if (index >= len || json[index] != '"') {
                    return FwResult.Failure(FwError.JsonSyntax(line, column(), "Expected string key in object"))
                }
                keyStart = index + 1
                index++
                while (index < len && json[index] != '"') {
                    if (json[index] == '\\') index++
                    index++
                }
                if (index >= len) return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unterminated string key"))
                keyEnd = index
                index++
                skipWhitespace()
                if (index >= len || json[index] != ':') {
                    return FwResult.Failure(FwError.JsonSyntax(line, column(), "Expected ':' after key"))
                }
                index++
                skipWhitespace()
            } else if (currentParent >= 0 && store.types[currentParent] == JsonNodeType.ARRAY.code) {
                val c = json[index]
                if (c == ']') {
                    index++
                    stackTop--
                    continue
                }
                if (c == ',') {
                    index++
                    skipWhitespace()
                }
            }

            if (index >= len) break
            val char = json[index]
            val valueStart = index

            val nodeType = when (char) {
                '{' -> JsonNodeType.OBJECT
                '[' -> JsonNodeType.ARRAY
                '"' -> JsonNodeType.STRING
                't', 'f' -> JsonNodeType.BOOLEAN
                'n' -> JsonNodeType.NULL
                '-', in '0'..'9' -> JsonNodeType.NUMBER
                '}' -> {
                    if (currentParent >= 0 && store.types[currentParent] == JsonNodeType.OBJECT.code) {
                        index++
                        stackTop--
                        continue
                    } else {
                        return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unexpected '}'"))
                    }
                }
                ']' -> {
                    if (currentParent >= 0 && store.types[currentParent] == JsonNodeType.ARRAY.code) {
                        index++
                        stackTop--
                        continue
                    } else {
                        return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unexpected ']'"))
                    }
                }
                else -> return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unexpected character '$char'"))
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
            }

            when (nodeType) {
                JsonNodeType.OBJECT, JsonNodeType.ARRAY -> {
                    index++
                    stackTop++
                    stack[stackTop] = nodeId
                }
                JsonNodeType.STRING -> {
                    index++
                    while (index < len && json[index] != '"') {
                        if (json[index] == '\\') index++
                        index++
                    }
                    if (index >= len) return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unterminated string literal"))
                    index++
                    store.valueEnds[nodeId] = index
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
                    while (index < len && isNumberChar(json[index])) {
                        index++
                    }
                    store.valueEnds[nodeId] = index
                }
            }
        }

        if (stackTop >= 0) {
            return FwResult.Failure(FwError.JsonSyntax(line, column(), "Unexpected end of input"))
        }

        return FwResult.Success(store)
    }

    private fun isNumberChar(c: Char): Boolean =
        c in '0'..'9' || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E'
}
