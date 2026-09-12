package com.lianglliu.filewise.core.domain.search

data class SearchMatch(
    val startIndex: Int,
    val length: Int,
    val lineIndex: Int = 0
)

class TextSearcher {
    fun search(text: String, query: String, ignoreCase: Boolean = true): List<SearchMatch> {
        if (query.isEmpty() || text.isEmpty()) return emptyList()
        val results = mutableListOf<SearchMatch>()
        var startIndex = 0
        while (startIndex < text.length) {
            val found = text.indexOf(query, startIndex, ignoreCase = ignoreCase)
            if (found == -1) break
            results.add(SearchMatch(startIndex = found, length = query.length))
            startIndex = found + query.length
        }
        return results
    }
}
