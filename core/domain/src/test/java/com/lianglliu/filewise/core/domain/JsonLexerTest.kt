package com.lianglliu.filewise.core.domain

import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.domain.json.JsonFormatter
import com.lianglliu.filewise.core.domain.json.JsonLexer
import com.lianglliu.filewise.core.domain.json.JsonNodeType
import com.lianglliu.filewise.core.domain.json.JsonTreeModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonLexerTest {
    private val lexer = JsonLexer(maxDepth = 10)

    @Test
    fun parseSimpleObject_success() {
        val json = """{"name": "FileWise", "fast": true, "size": 1024}"""
        val result = lexer.parse(json)
        assertTrue(result.isSuccess)
        val store = result.getOrNull()!!
        assertEquals(4, store.size)
        assertEquals(JsonNodeType.OBJECT.code, store.types[0])
    }

    @Test
    fun parseNestedJson_andTreeModel() {
        val json = """{"app": {"name": "FileWise", "tags": ["tool", "json"]}}"""
        val result = lexer.parse(json)
        assertTrue(result.isSuccess)
        val store = result.getOrNull()!!
        val model = JsonTreeModel(store, json)
        val rows = model.buildVisibleRows()
        assertTrue(rows.isNotEmpty())
    }

    @Test
    fun syntaxError_reportsLineAndColumn() {
        val badJson = """{
  "name": 
  invalid
}"""
        val result = lexer.parse(badJson)
        assertTrue(result.isFailure)
        val error = result.errorOrNull() as FwError.JsonSyntax
        assertEquals(3, error.line)
    }

    @Test
    fun formatting_worksCorrectly() {
        val minified = """{"a":1,"b":true}"""
        val formatted = JsonFormatter.format(minified)
        assertTrue(formatted.contains("\n"))
        val reminified = JsonFormatter.minify(formatted)
        assertEquals(minified, reminified)
    }

    @Test
    fun trailingContent_afterScalarRoot_rejected() {
        val result = lexer.parse("123 456")
        assertTrue(result.isFailure)
    }

    @Test
    fun trailingContent_afterObjectRoot_rejected() {
        assertTrue(lexer.parse("""{"a":1}""").isSuccess)
        assertTrue(lexer.parse("""{"a":1} {"b":2}""").isFailure)
        assertTrue(lexer.parse("""{"a":1} garbage""").isFailure)
    }

    @Test
    fun unterminatedContainer_rejected() {
        val result = lexer.parse("""{"a": [1, 2""")
        assertTrue(result.isFailure)
    }

    @Test
    fun largeArray_siblingOrderPreserved() {
        // 验证 O(1) 尾指针追加后兄弟链顺序仍正确（原 O(n) 实现的正确性回归）
        val json = (0 until 10_000).joinToString(",", prefix = "[", postfix = "]") { it.toString() }
        val result = JsonLexer().parse(json)
        assertTrue(result.isSuccess)
        val store = result.getOrNull()!!
        var child = store.firstChildren[0]
        var expected = 0
        while (child != -1) {
            assertEquals(expected.toString(), json.substring(store.valueStarts[child], store.valueEnds[child]))
            expected++
            child = store.nextSiblings[child]
        }
        assertEquals(10_000, expected)
    }

    @Test
    fun maxNodes_exceeded_returnsTooLargeError() {
        val json = """[1, 2, 3, 4, 5]"""
        val lexer = JsonLexer(maxDepth = 10, maxNodes = 3)
        val result = lexer.parse(json)
        assertTrue(result.isFailure)
        assertTrue(result.errorOrNull() is FwError.TooLarge)
    }

    @Test
    fun depthExceeded_returnsJsonTooDeepError() {
        val lexer = JsonLexer(maxDepth = 3)
        val deepJson = "[[[[1]]]]"
        val result = lexer.parse(deepJson)
        assertTrue(result.isFailure)
        assertTrue(result.errorOrNull() is FwError.JsonTooDeep)
        assertEquals(3, (result.errorOrNull() as FwError.JsonTooDeep).maxDepth)
    }

    @Test
    fun strictRfc8259_rejectsMalformedGrammarAndNumbersAndStrings() {
        val invalidSamples = listOf(
            """{"a":}""",
            """{"a":1 "b":2}""",
            """{"a":1,}""",
            """[1,]""",
            """[1 2]""",
            """{"a" 1}""",
            """[01]""",
            """[1.2.3]""",
            """[1.]""",
            """[-]""",
            "\"raw\nnewline\"",
            """["\q"]""",
            """["\u123G"]"""
        )
        for (sample in invalidSamples) {
            val res = JsonLexer().parse(sample)
            assertTrue("Expected failure for invalid JSON: $sample", res.isFailure)
        }
    }

    @Test
    fun bomPrefix_offsetsRemainAlignedWithTreeModel() {
        val bomJson = "\uFEFF{\"hello\":\"world\"}"
        val res = JsonLexer().parse(bomJson)
        assertTrue(res.isSuccess)
        val store = res.getOrNull()!!
        val model = JsonTreeModel(store, bomJson)
        val rows = model.buildVisibleRows()
        val entry = rows.first { it.key != null }
        assertEquals("hello", entry.key)
        assertEquals("\"world\"", entry.valueSnippet)
    }

    @Test
    fun formatter_preservesEmptyKeyWhenSortingKeys() {
        val json = """{"b":2,"":1,"a":3}"""
        val formatted = JsonFormatter.format(json, sortKeys = true)
        assertTrue("Empty key must be preserved:\n$formatted", formatted.contains("\"\": 1"))
        val emptyIdx = formatted.indexOf("\"\": 1")
        val aIdx = formatted.indexOf("\"a\": 3")
        val bIdx = formatted.indexOf("\"b\": 2")
        assertTrue(emptyIdx < aIdx && aIdx < bIdx)
    }

    @Test
    fun formatter_bracketSpacingAndBomMinify() {
        assertEquals("{ }", JsonFormatter.format("{}", bracketSpacing = true, insertFinalNewline = false))
        assertEquals("{}", JsonFormatter.format("{}", bracketSpacing = false, insertFinalNewline = false))
        val minified = JsonFormatter.minify("\uFEFF{ \"a\" : 1 }")
        assertEquals("{\"a\":1}", minified)
    }

    @Test
    fun deepNesting512_iterativeTreeAndFormatterAvoidStackOverflow() {
        val depth = 512
        val deepJson = "[".repeat(depth) + "1" + "]".repeat(depth)
        val res = JsonLexer(maxDepth = 512).parse(deepJson)
        assertTrue("Depth 512 should parse within maxDepth=512", res.isSuccess)
        val store = res.getOrNull()!!
        val model = JsonTreeModel(store, deepJson)
        model.expandAll()
        val rows = model.buildVisibleRows()
        assertEquals(depth + 1, rows.size)

        val formatted = JsonFormatter.format(deepJson, sortKeys = true)
        assertTrue(formatted.contains("1"))
    }

    @Test
    fun unclosedDeepBraces_streamFormatterCapsIndentWithoutOom() {
        val malicious = "{".repeat(20_000)
        val formatted = JsonFormatter.format(malicious, indentSpaces = 2)
        assertTrue(formatted.isNotEmpty())
    }
}
