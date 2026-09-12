package com.lianglliu.filewise.core.domain.json

class JsonNodeStore(initialCapacity: Int = 1024) {
    var capacity: Int = initialCapacity
        private set
    var size: Int = 0
        private set

    var types = ByteArray(capacity)
    var lastChildren = IntArray(capacity)
    var keyStarts = IntArray(capacity)
    var keyEnds = IntArray(capacity)
    var valueStarts = IntArray(capacity)
    var valueEnds = IntArray(capacity)
    var firstChildren = IntArray(capacity)
    var nextSiblings = IntArray(capacity)
    var parentIndices = IntArray(capacity)
    var depths = IntArray(capacity)
    var childCounts = IntArray(capacity)

    fun allocateNode(
        type: JsonNodeType,
        depth: Int,
        keyStart: Int = -1,
        keyEnd: Int = -1,
        valueStart: Int = -1,
        valueEnd: Int = -1,
        parentIndex: Int = -1
    ): Int {
        ensureCapacity(size + 1)
        val id = size++
        types[id] = type.code
        depths[id] = depth
        keyStarts[id] = keyStart
        keyEnds[id] = keyEnd
        valueStarts[id] = valueStart
        valueEnds[id] = valueEnd
        firstChildren[id] = -1
        lastChildren[id] = -1
        nextSiblings[id] = -1
        parentIndices[id] = parentIndex
        childCounts[id] = 0
        return id
    }

    fun addChild(parentId: Int, childId: Int) {
        childCounts[parentId]++
        val last = lastChildren[parentId]
        if (last == -1) {
            firstChildren[parentId] = childId
        } else {
            nextSiblings[last] = childId
        }
        lastChildren[parentId] = childId
    }

    private fun ensureCapacity(minCapacity: Int) {
        if (minCapacity <= capacity) return
        var newCap = capacity * 2
        if (newCap < minCapacity) newCap = minCapacity
        types = types.copyOf(newCap)
        keyStarts = keyStarts.copyOf(newCap)
        keyEnds = keyEnds.copyOf(newCap)
        valueStarts = valueStarts.copyOf(newCap)
        valueEnds = valueEnds.copyOf(newCap)
        firstChildren = firstChildren.copyOf(newCap)
        nextSiblings = nextSiblings.copyOf(newCap)
        lastChildren = lastChildren.copyOf(newCap)
        parentIndices = parentIndices.copyOf(newCap)
        depths = depths.copyOf(newCap)
        childCounts = childCounts.copyOf(newCap)
        capacity = newCap
    }
}
