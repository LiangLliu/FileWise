package com.lianglliu.filewise.core.domain

import com.lianglliu.filewise.core.domain.io.LineIndexer
import com.lianglliu.filewise.core.domain.search.StreamSearchResult
import com.lianglliu.filewise.core.domain.search.StreamTextSearcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class StreamTextSearcherTest {

    private val searcher = StreamTextSearcher()

    private suspend fun search(
        data: String,
        query: String,
        maxMatches: Int = 500,
        charset: Charset = StandardCharsets.UTF_8
    ): StreamSearchResult {
        val bytes = data.toByteArray(charset)
        val index = LineIndexer().indexStream(ByteArrayInputStream(bytes), charset)
        return searcher.search(
            openStream = { ByteArrayInputStream(bytes) },
            anchors = index.anchors,
            charset = charset,
            totalLines = index.totalLines,
            query = query,
            maxMatches = maxMatches
        )
    }

    @Test
    fun findsMatches_withLineNumbers() = runTest {
        val data = (1..20).joinToString("\n") { "line $it" } + "\n"
        val result = search(data, "line 1")
        // "line 1", "line 10".."line 19" → 11 hits
        assertEquals(11, result.totalMatches)
        assertEquals(listOf(0, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18), result.matchLines)
    }

    @Test
    fun caseInsensitive_byDefault() = runTest {
        val result = search("Hello\nWORLD\n", "world")
        assertEquals(listOf(1), result.matchLines)
    }

    @Test
    fun noQuery_returnsEmpty() = runTest {
        val result = search("abc\n", "")
        assertEquals(0, result.totalMatches)
    }

    @Test
    fun maxMatches_truncates() = runTest {
        val data = (1..100).joinToString("\n") { "hit $it" } + "\n"
        val result = search(data, "hit", maxMatches = 5)
        assertEquals(5, result.matchLines.size)
        assertEquals(100, result.totalMatches)
        assertTrue(result.isTruncated)
    }

    @Test
    fun gb18030_content_searchable() = runTest {
        val charset = Charset.forName("GB18030")
        val result = search("错误：文件未找到\n正常行\n错误：超限\n", "错误", charset = charset)
        assertEquals(listOf(0, 2), result.matchLines)
    }

    @Test
    fun hugeSingleLine_findsNeedlePastTenThousandCharsWithoutEllipsisFalsePositive() = runTest {
        val longLine = "a".repeat(25_000) + "NEEDLE_AT_25K" + "b".repeat(5_000) + "\nnormal\n"
        val found = search(longLine, "NEEDLE_AT_25K")
        assertEquals(listOf(0), found.matchLines)
        assertEquals(1, found.totalMatches)

        // 不应把显示层截断符 "…" 当作文件内容命中
        val ellipsis = search(longLine, "…")
        assertEquals(0, ellipsis.totalMatches)
        assertTrue(ellipsis.matchLines.isEmpty())
    }
}
