package com.lianglliu.filewise.core.domain.json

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
    val rawJson: String
) {
    private val expandedSet = mutableSetOf<Int>()

    init {
        for (i in 0 until store.size) {
            if (store.depths[i] <= 1 && (store.types[i] == JsonNodeType.OBJECT.code || store.types[i] == JsonNodeType.ARRAY.code)) {
                expandedSet.add(i)
            }
        }
    }

    fun toggleExpand(nodeId: Int) {
        if (expandedSet.contains(nodeId)) {
            expandedSet.remove(nodeId)
        } else {
            expandedSet.add(nodeId)
        }
    }

    fun expandAll() {
        for (i in 0 until store.size) {
            if (store.types[i] == JsonNodeType.OBJECT.code || store.types[i] == JsonNodeType.ARRAY.code) {
                expandedSet.add(i)
            }
        }
    }

    fun collapseAll() {
        expandedSet.clear()
    }

    fun buildVisibleRows(): List<JsonRowItem> {
        if (store.size == 0) return emptyList()
        val rows = mutableListOf<JsonRowItem>()
        traverse(0, rows)
        return rows
    }

    private fun traverse(nodeId: Int, output: MutableList<JsonRowItem>) {
        val type = JsonNodeType.fromCode(store.types[nodeId])
        val key = if (store.keyStarts[nodeId] >= 0 && store.keyEnds[nodeId] >= store.keyStarts[nodeId]) {
            rawJson.substring(store.keyStarts[nodeId], store.keyEnds[nodeId])
        } else null

        val isContainer = type == JsonNodeType.OBJECT || type == JsonNodeType.ARRAY
        val isExpanded = expandedSet.contains(nodeId)

        val snippet = when {
            type == JsonNodeType.OBJECT -> if (isExpanded) "{" else "{ ... }"
            type == JsonNodeType.ARRAY -> if (isExpanded) "[" else "[ ... ]"
            store.valueStarts[nodeId] >= 0 && store.valueEnds[nodeId] >= store.valueStarts[nodeId] -> {
                rawJson.substring(store.valueStarts[nodeId], minOf(store.valueEnds[nodeId], rawJson.length))
            }
            else -> ""
        }

        output.add(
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
            var child = store.firstChildren[nodeId]
            while (child != -1 && child < store.size) {
                traverse(child, output)
                child = store.nextSiblings[child]
            }
        }
    }
}
