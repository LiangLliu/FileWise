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

    /** 迭代式前序遍历构建可见行列表，彻底消除深层嵌套（depth=512）的递归爆栈风险。 */
    fun buildVisibleRows(): List<JsonRowItem> {
        if (store.size == 0) return emptyList()
        val rows = ArrayList<JsonRowItem>(minOf(store.size, 1024))
        // 显式迭代栈保存待访问节点索引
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
                store.valueStarts[nodeId] >= 0 && store.valueEnds[nodeId] >= store.valueStarts[nodeId] -> {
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
                    // 逆序压栈以保持原始顺序出栈
                    for (idx in cCount - 1 downTo 0) {
                        stack[top++] = tmp[idx]
                    }
                }
            }
        }
        return rows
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
    }
}
