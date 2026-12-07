package com.lianglliu.filewise.core.domain.search

import com.lianglliu.filewise.core.model.Limits

data class SearchMatch(
    val startIndex: Int,
    val length: Int,
    val lineIndex: Int = 0
)

class TextSearcher {
    fun search(
        text: String,
        query: String,
        ignoreCase: Boolean = true,
        maxMatches: Int = Limits.SEARCH_MAX_MATCHES * 4
    ): List<SearchMatch> {
        if (query.isEmpty() || text.isEmpty() || maxMatches <= 0) return emptyList()
        val results = mutableListOf<SearchMatch>()
        var startIndex = 0
        var lineIndex = 0
        var lastScannedOffset = 0
        while (startIndex < text.length && results.size < maxMatches) {
            val found = text.indexOf(query, startIndex, ignoreCase = ignoreCase)
            if (found == -1) break
            for (i in lastScannedOffset until found) {
                if (text[i] == '\n') lineIndex++
            }
            lastScannedOffset = found
            results.add(SearchMatch(startIndex = found, length = query.length, lineIndex = lineIndex))
            startIndex = found + query.length
        }
        return results
    }
}
