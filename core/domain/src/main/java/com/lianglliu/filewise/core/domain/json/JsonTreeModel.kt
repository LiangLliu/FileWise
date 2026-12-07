package com.lianglliu.filewise.core.domain.json

import java.util.BitSet

data class JsonRowItem(
    val nodeId: Int,
    val depth: Int,
    val type: JsonNodeType,
    val key: String?,
    val valueSnippet: String,
    val childCount: Int,
    val isExpanded: Boolean
)

class JsonTreeModel(
    val store: JsonNodeStore,
    val rawJson: String,
    private val maxSnippetChars: Int = DEFAULT_MAX_SNIPPET_CHARS
) {
    /** 使用 BitSet 替代 Set<Int>，200k 节点下仅占 ~25 KB（而非 ~16 MB 装箱节点）。 */
    private val expandedBits = BitSet(store.size.coerceAtLeast(16))

    init {
        for (i in 0 until store.size) {
            val t = store.types[i]
            if (store.depths[i] <= 1 && (t == JsonNodeType.OBJECT.code || t == JsonNodeType.ARRAY.code)) {
                expandedBits.set(i)
            }
        }
    }

    fun toggleExpand(nodeId: Int) {
        if (nodeId < 0 || nodeId >= store.size) return
        expandedBits.flip(nodeId)
    }

    fun expandAll() {
        for (i in 0 until store.size) {
            val t = store.types[i]
            if (t == JsonNodeType.OBJECT.code || t == JsonNodeType.ARRAY.code) {
                expandedBits.set(i)
            }
        }
    }

    fun collapseAll() {
        expandedBits.clear()
    }

    /** 迭代展开某节点的所有祖先容器，确保搜索跳转后该节点立即可见。 */
    fun expandAncestors(nodeId: Int) {
        if (nodeId < 0 || nodeId >= store.size) return
        var parent = store.parentIndices[nodeId]
        var guard = 0
        while (parent >= 0 && parent < store.size && guard < store.size) {
            expandedBits.set(parent)
            parent = store.parentIndices[parent]
            guard++
        }
    }

    /**
     * 迭代计算标准 JSONPath（如 `$.users[0].name` 或 `$["a.b"]`），
     * 用于节点详情面板一键复制路径。
     */
    fun computeJsonPath(nodeId: Int): String {
        if (nodeId <= 0 || nodeId >= store.size) return "$"
        val segments = ArrayList<String>()
        var current = nodeId
        var guard = 0
        while (current > 0 && current < store.size && guard < store.size) {
            val parent = store.parentIndices[current]
            if (parent < 0 || parent >= store.size) break
            val parentType = JsonNodeType.fromCode(store.types[parent])
            if (parentType == JsonNodeType.ARRAY) {
                var index = 0
                var sibling = store.firstChildren[parent]
                while (sibling != -1 && sibling != current && index <= store.childCounts[parent]) {
                    index++
                    sibling = store.nextSiblings[sibling]
                }
                segments.add("[$index]")
            } else {
                val ks = store.keyStarts[current]
                val ke = store.keyEnds[current]
                val key = if (ks >= 0 && ke >= ks && ke <= rawJson.length) {
                    rawJson.substring(ks, ke)
                } else {
                    ""
                }
                if (isSimplePathIdentifier(key)) {
                    segments.add(".$key")
                } else {
                    // JsonLexer 切片出的 key 本身已是合法的 RFC 8259 JSON 转义串，禁止二次转义
                    segments.add("[\"$key\"]")
                }
            }
            current = parent
            guard++
        }
        val sb = StringBuilder("$")
        for (i in segments.lastIndex downTo 0) {
            sb.append(segments[i])
        }
        return sb.toString()
    }

    fun getFullKey(nodeId: Int, maxChars: Int = MAX_INSPECT_VALUE_CHARS): String? {
        if (nodeId < 0 || nodeId >= store.size) return null
        val ks = store.keyStarts[nodeId]
        val ke = store.keyEnds[nodeId]
        return if (ks >= 0 && ke >= ks && ks <= rawJson.length) {
            truncateSafely(rawJson, ks, minOf(ke, rawJson.length), maxChars)
        } else null
    }

    fun getRawValue(nodeId: Int, maxChars: Int = Int.MAX_VALUE): String {
        if (nodeId < 0 || nodeId >= store.size) return ""
        val vs = store.valueStarts[nodeId]
        val ve = store.valueEnds[nodeId]
        if (vs >= 0 && ve >= vs && vs <= rawJson.length) {
            val safeEnd = minOf(ve, rawJson.length)
            return if (maxChars == Int.MAX_VALUE || (safeEnd - vs) <= maxChars) {
                rawJson.substring(vs, safeEnd)
            } else {
                truncateSafely(rawJson, vs, safeEnd, maxChars)
            }
        }
        val type = JsonNodeType.fromCode(store.types[nodeId])
        val count = store.childCounts[nodeId]
        return when (type) {
            JsonNodeType.OBJECT -> "{ $count }"
            JsonNodeType.ARRAY -> "[ $count ]"
            else -> ""
        }
    }

    fun isValueTruncated(nodeId: Int, maxChars: Int = MAX_INSPECT_VALUE_CHARS): Boolean {
        if (nodeId < 0 || nodeId >= store.size) return false
        val vs = store.valueStarts[nodeId]
        val ve = store.valueEnds[nodeId]
        return vs >= 0 && ve >= vs && vs <= rawJson.length && (minOf(ve, rawJson.length) - vs) > maxChars
    }

    fun getFullValue(nodeId: Int, maxChars: Int = MAX_INSPECT_VALUE_CHARS): String =
        getRawValue(nodeId, maxChars)

    /**
     * 在全部节点键名与值文本中执行线性搜索（不依赖展开状态，支持上限保护）。
     */
    fun searchNodes(
        query: String,
        ignoreCase: Boolean = true,
        maxMatches: Int = DEFAULT_MAX_SEARCH_MATCHES
    ): List<Int> {
        if (query.isEmpty() || store.size == 0 || maxMatches <= 0) return emptyList()
        val matches = ArrayList<Int>()
        for (i in 0 until store.size) {
            var matched = false
            val ks = store.keyStarts[i]
            val ke = store.keyEnds[i]
            if (ks >= 0 && ke > ks && ke <= rawJson.length) {
                matched = containsRange(rawJson, ks, ke, query, ignoreCase)
            }
            if (!matched) {
                val type = JsonNodeType.fromCode(store.types[i])
                if (type != JsonNodeType.OBJECT && type != JsonNodeType.ARRAY) {
                    val vs = store.valueStarts[i]
                    val ve = store.valueEnds[i]
                    if (vs >= 0 && ve > vs && ve <= rawJson.length) {
                        val searchStart = if (type == JsonNodeType.STRING && ve - vs >= 2 && rawJson[vs] == '"') vs + 1 else vs
                        val searchEnd = if (type == JsonNodeType.STRING && ve - vs >= 2 && rawJson[ve - 1] == '"') ve - 1 else ve
                        if (searchEnd > searchStart) {
                            matched = containsRange(rawJson, searchStart, searchEnd, query, ignoreCase)
                        }
                    }
                }
            }
            if (matched) {
                matches.add(i)
                if (matches.size >= maxMatches) break
            }
        }
        return matches
    }

    /** 迭代式前序遍历构建可见行列表，彻底消除深层嵌套（depth=512）的递归爆栈风险。 */
    fun buildVisibleRows(): List<JsonRowItem> {
        if (store.size == 0) return emptyList()
        val rows = ArrayList<JsonRowItem>(minOf(store.size, 1024))
        var stack = IntArray(64)
        var top = 0
        stack[top++] = 0

        val childrenBuf = IntArray(64)
        while (top > 0) {
            val nodeId = stack[--top]
            val type = JsonNodeType.fromCode(store.types[nodeId])
            val ks = store.keyStarts[nodeId]
            val ke = store.keyEnds[nodeId]
            val key = if (ks >= 0 && ke >= ks && ke <= rawJson.length) {
                truncateSafely(rawJson, ks, ke, maxSnippetChars)
            } else null

            val isContainer = type == JsonNodeType.OBJECT || type == JsonNodeType.ARRAY
            val isExpanded = expandedBits.get(nodeId)

            val snippet = when {
                type == JsonNodeType.OBJECT -> if (isExpanded) "{" else "{ ... }"
                type == JsonNodeType.ARRAY -> if (isExpanded) "[" else "[ ... ]"
                store.valueStarts[nodeId] >= 0 &&
                    store.valueStarts[nodeId] <= rawJson.length &&
                    store.valueEnds[nodeId] >= store.valueStarts[nodeId] -> {
                    val vs = store.valueStarts[nodeId]
                    val ve = minOf(store.valueEnds[nodeId], rawJson.length)
                    truncateSafely(rawJson, vs, ve, maxSnippetChars)
                }
                else -> ""
            }

            rows.add(
                JsonRowItem(
                    nodeId = nodeId,
                    depth = store.depths[nodeId],
                    type = type,
                    key = key,
                    valueSnippet = snippet,
                    childCount = store.childCounts[nodeId],
                    isExpanded = isExpanded
                )
            )

            if (isContainer && isExpanded) {
                val count = store.childCounts[nodeId]
                if (count > 0) {
                    val tmp = if (count <= childrenBuf.size) childrenBuf else IntArray(count)
                    var cCount = 0
                    var child = store.firstChildren[nodeId]
                    while (child != -1 && child < store.size && cCount < tmp.size) {
                        tmp[cCount++] = child
                        child = store.nextSiblings[child]
                    }
                    if (top + cCount > stack.size) {
                        stack = stack.copyOf(maxOf(stack.size * 2, top + cCount))
                    }
                    for (idx in cCount - 1 downTo 0) {
                        stack[top++] = tmp[idx]
                    }
                }
            }
        }
        return rows
    }

    private fun isSimplePathIdentifier(key: String): Boolean {
        if (key.isEmpty()) return false
        val first = key[0]
        if (!first.isLetter() && first != '_') return false
        for (i in 1 until key.length) {
            val c = key[i]
            if (!c.isLetterOrDigit() && c != '_') return false
        }
        return true
    }

    private fun containsRange(
        source: String,
        start: Int,
        end: Int,
        query: String,
        ignoreCase: Boolean
    ): Boolean {
        val qLen = query.length
        val limit = end - qLen
        if (limit < start) return false
        for (pos in start..limit) {
            if (source.regionMatches(pos, query, 0, qLen, ignoreCase = ignoreCase)) {
                return true
            }
        }
        return false
    }

    private fun truncateSafely(source: String, start: Int, end: Int, maxChars: Int): String {
        val len = end - start
        if (len <= maxChars) return source.substring(start, end)
        var cut = start + maxChars
        if (cut > start && Character.isHighSurrogate(source[cut - 1])) {
            cut--
        }
        return source.substring(start, cut) + "…"
    }

    companion object {
        const val DEFAULT_MAX_SNIPPET_CHARS = 512
        const val MAX_INSPECT_VALUE_CHARS = 32_768
        const val DEFAULT_MAX_SEARCH_MATCHES = 500
    }
}
