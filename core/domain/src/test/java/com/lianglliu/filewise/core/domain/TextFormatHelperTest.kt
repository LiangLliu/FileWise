package com.lianglliu.filewise.core.domain

import com.lianglliu.filewise.core.domain.format.TextFormatHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextFormatHelperTest {

    @Test
    fun formatsAndMinifiesJson() {
        val raw = "{\"a\":1,\"b\":[2,3]}"
        val formatted = TextFormatHelper.format(raw, "data.json", tabSize = 2)
        assertTrue(formatted.contains("\n"))
        assertTrue(formatted.contains("  \"a\": 1"))

        val minified = TextFormatHelper.minify(formatted, "data.json")
        assertEquals("{\"a\":1,\"b\":[2,3]}", minified)
    }

    @Test
    fun formatsAndMinifiesXml() {
        val raw = "<root><child key=\"val\">text</child></root>"
        val formatted = TextFormatHelper.format(raw, "layout.xml", tabSize = 2)
        assertTrue(formatted.contains("\n"))
        assertTrue(formatted.contains("<child"))

        val minified = TextFormatHelper.minify(formatted, "layout.xml")
        assertTrue(minified.contains("<root><child"))
    }

    @Test
    fun formatsAndMinifiesSql() {
        val raw = "select id, name from users where age > 18 order by id desc"
        val formatted = TextFormatHelper.format(raw, "query.sql")
        assertTrue(formatted.contains("SELECT"))
        assertTrue(formatted.contains("FROM"))
        assertTrue(formatted.contains("WHERE"))

        val minified = TextFormatHelper.minify(formatted, "query.sql")
        assertTrue(!minified.contains("\n") || minified.lines().size <= 2)
    }

    @Test
    fun formatsCodeWithBraces() {
        val raw = "fun main() {\nprintln(\"hello\")\n}"
        val formatted = TextFormatHelper.format(raw, "Main.kt", tabSize = 4)
        val lines = formatted.lines()
        assertEquals(3, lines.size)
        assertEquals("fun main() {", lines[0])
        assertEquals("    println(\"hello\")", lines[1])
        assertEquals("}", lines[2])
    }

    @Test
    fun formatsJson_withSortedKeys() {
        val raw = "{\"zebra\":1,\"apple\":2,\"mango\":3}"
        val formatted = TextFormatHelper.format(
            text = raw,
            fileName = "data.json",
            preferences = com.lianglliu.filewise.core.model.FormattingPreferences(sortJsonKeys = true)
        )
        val appleIdx = formatted.indexOf("\"apple\"")
        val mangoIdx = formatted.indexOf("\"mango\"")
        val zebraIdx = formatted.indexOf("\"zebra\"")
        assertTrue(appleIdx < mangoIdx)
        assertTrue(mangoIdx < zebraIdx)
    }

    @Test
    fun formatsSql_withLowercaseKeywords() {
        val raw = "SELECT name FROM users WHERE id = 1;"
        val formatted = TextFormatHelper.format(
            text = raw,
            fileName = "query.sql",
            preferences = com.lianglliu.filewise.core.model.FormattingPreferences(
                sqlKeywordCase = com.lianglliu.filewise.core.model.SqlKeywordCase.LOWERCASE
            )
        )
        assertTrue(formatted.contains("select"))
        assertTrue(formatted.contains("from"))
        assertTrue(formatted.contains("where"))
    }

    @Test
    fun formatsCode_withAllmanBraceStyleAndTabs() {
        val raw = "class Test {\nfun run() {\ndoSomething()\n}\n}"
        val formatted = TextFormatHelper.format(
            text = raw,
            fileName = "Test.kt",
            preferences = com.lianglliu.filewise.core.model.FormattingPreferences(
                braceStyle = com.lianglliu.filewise.core.model.BraceStyle.NEW_LINE,
                indentStyle = com.lianglliu.filewise.core.model.IndentStyle.TABS
            )
        )
        val lines = formatted.lines()
        assertTrue(lines.any { it.trim() == "{" })
        assertTrue(lines.any { it.startsWith("\t") })
    }
}
