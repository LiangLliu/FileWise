package com.lianglliu.filewise.core.domain.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SqlFormatterTest {

    @Test
    fun format_keepsEscapedQuoteLiteralsIntact() {
        val out = SqlFormatter.format("SELECT 'O''Brien' FROM t")
        assertTrue("escaped-quote literal must survive formatting, got:\n$out", out.contains("'O''Brien'"))
    }

    @Test
    fun format_preservesLineAndMultilineBlockComments() {
        val sql = """
            -- query header comment
            SELECT /* inline
               multi-line comment */ id, name
            FROM users -- active table
            WHERE active = 1
        """.trimIndent()
        val out = SqlFormatter.format(sql)
        assertTrue("line comment must be preserved:\n$out", out.contains("-- query header comment"))
        assertTrue("multiline block comment must be preserved:\n$out", out.contains("/* inline\n   multi-line comment */"))
        assertTrue("trailing line comment must be preserved:\n$out", out.contains("-- active table"))
    }

    @Test
    fun format_handlesCompoundJoinsDdlFunctionsAndUnaryMinus() {
        val sql = "create table items (id int); select count(id), -1 from a cross join b full join c on a.id = c.id"
        val out = SqlFormatter.format(sql)
        assertTrue("CREATE TABLE should stay together:\n$out", out.contains("CREATE TABLE"))
        assertTrue("CROSS JOIN should stay together:\n$out", out.contains("CROSS JOIN"))
        assertTrue("FULL JOIN should stay together:\n$out", out.contains("FULL JOIN"))
        assertTrue("COUNT(id) should have no space before '(':\n$out", out.contains("COUNT(id)"))
        assertTrue("Unary minus should stay attached to number:\n$out", out.contains("-1"))
    }

    @Test
    fun minify_preservesStringLiteralContent() {
        assertEquals("SELECT 'a--b  c' FROM t", SqlFormatter.minify("SELECT 'a--b  c' FROM t"))
    }

    @Test
    fun minify_stripsCommentsAndCollapsesWhitespace() {
        assertEquals("SELECT a FROM t", SqlFormatter.minify("SELECT   a -- note\nFROM t"))
    }

    @Test
    fun minify_insertsSeparatorWhenBlockCommentSeparatesTokens() {
        val minified = SqlFormatter.minify("SELECT/*comment*/a FROM/*multi\nline*/t")
        assertFalse("Tokens must not glue together: $minified", minified.contains("SELECTa") || minified.contains("FROMt"))
        assertEquals("SELECT a FROM t", minified)
    }
}
