package com.lianglliu.filewise.core.domain.json

import com.lianglliu.filewise.core.common.FwResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonTreeModelTest {

    private fun buildModel(json: String): JsonTreeModel {
        val parsed = JsonLexer().parse(json)
        assertTrue("Expected valid JSON: $parsed", parsed is FwResult.Success)
        return JsonTreeModel((parsed as FwResult.Success).data, json)
    }

    @Test
    fun computeJsonPath_handlesSimpleArrayEscapedDollarAndEmptyKeys() {
        val json = """{"${'$'}schema":"v1","a\"b":{"c\\d":[10,{"":true,"x\ny":2}]}}"""
        val model = buildModel(json)
        model.expandAll()
        val rows = model.buildVisibleRows()

        val schemaRow = rows.first { it.key == "\$schema" }
        assertEquals("""$["${'$'}schema"]""", model.computeJsonPath(schemaRow.nodeId))

        val abRow = rows.first { it.key == """a\"b""" }
        assertEquals("""$["a\"b"]""", model.computeJsonPath(abRow.nodeId))

        val cdRow = rows.first { it.key == """c\\d""" }
        assertEquals("""$["a\"b"]["c\\d"]""", model.computeJsonPath(cdRow.nodeId))

        val emptyKeyRow = rows.first { it.key == "" }
        assertEquals("""$["a\"b"]["c\\d"][1][""]""", model.computeJsonPath(emptyKeyRow.nodeId))

        val newlineKeyRow = rows.first { it.key == """x\ny""" }
        assertEquals("""$["a\"b"]["c\\d"][1]["x\ny"]""", model.computeJsonPath(newlineKeyRow.nodeId))
    }

    @Test
    fun searchNodes_excludesSurroundingQuotesAndRespectsCaseAndCap() {
        val json = """{"alpha":"hello","beta":"WORLD","gamma":"say \"hi\""}"""
        val model = buildModel(json)

        // Searching a bare quote should NOT match ordinary strings without escaped quotes inside
        val quoteMatches = model.searchNodes("\"", ignoreCase = true)
        assertEquals(1, quoteMatches.size)
        assertEquals("gamma", model.getFullKey(quoteMatches.first()))

        // Case sensitivity
        assertEquals(1, model.searchNodes("world", ignoreCase = true).size)
        assertEquals(0, model.searchNodes("world", ignoreCase = false).size)
        assertEquals(1, model.searchNodes("WORLD", ignoreCase = false).size)

        // Max matches cap
        assertEquals(1, model.searchNodes("a", ignoreCase = true, maxMatches = 1).size)
    }

    @Test
    fun getFullKeyAndValue_truncateSafelyAndReportRawCopyValue() {
        val longVal = "A".repeat(40_000)
        val json = """{"big":"$longVal"}"""
        val model = buildModel(json)
        val rows = model.buildVisibleRows()
        val bigNode = rows.first { it.key == "big" }

        assertTrue(model.isValueTruncated(bigNode.nodeId, maxChars = 100))
        val preview = model.getFullValue(bigNode.nodeId, maxChars = 100)
        assertEquals(101, preview.length)
        assertTrue(preview.endsWith("…"))

        val rawFull = model.getRawValue(bigNode.nodeId)
        assertEquals("\"$longVal\"", rawFull)
        assertFalse(rawFull.endsWith("…"))

        val truncatedKey = model.getFullKey(bigNode.nodeId, maxChars = 2)
        assertEquals("bi…", truncatedKey)
    }
}
