package com.lianglliu.filewise.core.domain.highlight

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineSyntaxTokenizerTest {

    @Test
    fun detectLanguage_mapsCommonExtensions() {
        assertEquals(SyntaxLanguage.JSON, LineSyntaxTokenizer.detectLanguage("api.json"))
        assertEquals(SyntaxLanguage.LOG, LineSyntaxTokenizer.detectLanguage("crash.log"))
        assertEquals(SyntaxLanguage.XML, LineSyntaxTokenizer.detectLanguage("AndroidManifest.xml"))
        assertEquals(SyntaxLanguage.SQL, LineSyntaxTokenizer.detectLanguage("schema.sql"))
        assertEquals(SyntaxLanguage.CODE, LineSyntaxTokenizer.detectLanguage("Main.kt"))
        assertEquals(SyntaxLanguage.PLAIN, LineSyntaxTokenizer.detectLanguage("notes.txt"))
    }

    @Test
    fun tokenizeJsonLine_distinguishesKeysStringsNumbersBooleansAndNull() {
        val line = """  "enabled": true, "count": -42, "msg": "ok", "extra": null"""
        val tokens = LineSyntaxTokenizer.tokenize(line, SyntaxLanguage.JSON)
        assertTrue(tokens.any { it.kind == SyntaxTokenKind.KEYWORD && line.substring(it.start, it.end) == "\"enabled\"" })
        assertTrue(tokens.any { it.kind == SyntaxTokenKind.BOOLEAN && line.substring(it.start, it.end) == "true" })
        assertTrue(tokens.any { it.kind == SyntaxTokenKind.NUMBER && line.substring(it.start, it.end) == "-42" })
        assertTrue(tokens.any { it.kind == SyntaxTokenKind.STRING && line.substring(it.start, it.end) == "\"ok\"" })
        assertTrue(tokens.any { it.kind == SyntaxTokenKind.NULL_OR_COMMENT && line.substring(it.start, it.end) == "null" })
    }

    @Test
    fun tokenizeLogLine_highlightsTimestampAndSeverities() {
        val errLine = "2026-12-07 14:00:00.123 [ERROR] SocketTimeoutException"
        val errTokens = LineSyntaxTokenizer.tokenize(errLine, SyntaxLanguage.LOG)
        assertTrue(errTokens.any { it.kind == SyntaxTokenKind.NULL_OR_COMMENT })
        assertTrue(errTokens.any { it.kind == SyntaxTokenKind.LOG_ERROR })

        val warnLine = "2026-12-07 14:00:01 [WARN] Retrying connection"
        val warnTokens = LineSyntaxTokenizer.tokenize(warnLine, SyntaxLanguage.LOG)
        assertTrue(warnTokens.any { it.kind == SyntaxTokenKind.LOG_WARN })
    }

    @Test
    fun tokenizeCodeAndSql_handlesKeywordsCommentsAndLongLineSafetyCap() {
        val ktLine = """val count = 10 // total items"""
        val ktTokens = LineSyntaxTokenizer.tokenize(ktLine, SyntaxLanguage.CODE)
        assertTrue(ktTokens.any { it.kind == SyntaxTokenKind.KEYWORD && ktLine.substring(it.start, it.end) == "val" })
        assertTrue(ktTokens.any { it.kind == SyntaxTokenKind.NUMBER && ktLine.substring(it.start, it.end) == "10" })
        assertTrue(ktTokens.any { it.kind == SyntaxTokenKind.NULL_OR_COMMENT && ktLine.substring(it.start, it.end).startsWith("//") })

        val sqlLine = "select id from users -- filter"
        val sqlTokens = LineSyntaxTokenizer.tokenize(sqlLine, SyntaxLanguage.SQL)
        assertTrue(sqlTokens.any { it.kind == SyntaxTokenKind.KEYWORD && sqlLine.substring(it.start, it.end) == "select" })
        assertTrue(sqlTokens.any { it.kind == SyntaxTokenKind.NULL_OR_COMMENT })

        val hugeLine = "\"a\":".repeat(2500) // > 8000 chars
        assertTrue(LineSyntaxTokenizer.tokenize(hugeLine, SyntaxLanguage.JSON).isEmpty())
    }

    @Test
    fun tokenizeMarkdownIniAndContentSniffing_worksForEditMode() {
        assertEquals(SyntaxLanguage.MARKDOWN, LineSyntaxTokenizer.detectLanguage("README.md"))
        val mdHead = LineSyntaxTokenizer.tokenize("## Title", SyntaxLanguage.MARKDOWN)
        assertTrue(mdHead.any { it.kind == SyntaxTokenKind.KEYWORD })
        val mdInline = LineSyntaxTokenizer.tokenize("See **bold** and `code` [link](https://a.com)", SyntaxLanguage.MARKDOWN)
        assertTrue(mdInline.any { it.kind == SyntaxTokenKind.BOOLEAN })
        assertTrue(mdInline.any { it.kind == SyntaxTokenKind.STRING })

        assertEquals(SyntaxLanguage.INI, LineSyntaxTokenizer.detectLanguage("app.properties"))
        val iniLine = LineSyntaxTokenizer.tokenize("timeout = 30", SyntaxLanguage.INI)
        assertTrue(iniLine.any { it.kind == SyntaxTokenKind.KEYWORD })
        assertTrue(iniLine.any { it.kind == SyntaxTokenKind.NUMBER })

        assertEquals(SyntaxLanguage.JSON, LineSyntaxTokenizer.detectLanguage("Clipboard", """{"k":"v"}"""))
        assertEquals(SyntaxLanguage.JSON, LineSyntaxTokenizer.detectLanguage("Clipboard", """{"k" : "v"}"""))
        assertEquals(SyntaxLanguage.JSON, LineSyntaxTokenizer.detectLanguage("Clipboard", """[{"id": 1}]"""))
        assertEquals(SyntaxLanguage.XML, LineSyntaxTokenizer.detectLanguage("Clipboard", "<root/>"))
        assertEquals(SyntaxLanguage.SQL, LineSyntaxTokenizer.detectLanguage("Clipboard", "SELECT * FROM t"))
        // Plain English prose starting with SQL verbs must NOT be misclassified as SQL
        assertEquals(SyntaxLanguage.PLAIN, LineSyntaxTokenizer.detectLanguage("notes.txt", "Update: meeting moved to 3pm"))
        assertEquals(SyntaxLanguage.PLAIN, LineSyntaxTokenizer.detectLanguage("notes.txt", "Select a file from the picker"))
        assertEquals(SyntaxLanguage.PLAIN, LineSyntaxTokenizer.detectLanguage("notes.txt", "With regards, Alice"))
    }

    @Test
    fun tokenizeEdgeCases_logExceptionsXmlApostropheSqlEscapesAndHashComments() {
        // Log exception without [ERROR] prefix
        val npeLine = "java.lang.NullPointerException: missing key"
        val npeTokens = LineSyntaxTokenizer.tokenize(npeLine, SyntaxLanguage.LOG)
        assertTrue(npeTokens.any { it.kind == SyntaxTokenKind.LOG_ERROR && npeLine.substring(it.start, it.end).endsWith("NullPointerException") })

        // XML text apostrophe must not swallow closing tag
        val xmlLine = """<string name="hint">Don't delete</string>"""
        val xmlTokens = LineSyntaxTokenizer.tokenize(xmlLine, SyntaxLanguage.XML)
        assertTrue(xmlTokens.any { it.kind == SyntaxTokenKind.KEYWORD && xmlLine.substring(it.start, it.end) == "</string" })
        assertTrue(xmlTokens.any { it.kind == SyntaxTokenKind.STRING && xmlLine.substring(it.start, it.end) == "\"hint\"" })

        // SQL backslash inside single-quoted string must not escape the closing quote, and NULL/TRUE match regardless of case
        val sqlLine = """SELECT * FROM t WHERE path = 'C:\dir\' AND active = TRUE AND deleted_at IS NULL"""
        val sqlTokens = LineSyntaxTokenizer.tokenize(sqlLine, SyntaxLanguage.SQL)
        assertTrue(sqlTokens.any { it.kind == SyntaxTokenKind.STRING && sqlLine.substring(it.start, it.end) == """'C:\dir\'""" })
        assertTrue(sqlTokens.any { it.kind == SyntaxTokenKind.BOOLEAN && sqlLine.substring(it.start, it.end) == "TRUE" })
        assertTrue(sqlTokens.any { it.kind == SyntaxTokenKind.NULL_OR_COMMENT && sqlLine.substring(it.start, it.end) == "NULL" })

        // Hash comments only apply to CODE_HASH (Python/Shell/YAML), NOT CSS/C/Rust (CODE)
        assertEquals(SyntaxLanguage.CODE, LineSyntaxTokenizer.detectLanguage("style.css"))
        assertEquals(SyntaxLanguage.CODE_HASH, LineSyntaxTokenizer.detectLanguage("script.py"))
        val cssLine = "color: #2B4ACB; /* brand */"
        val cssTokens = LineSyntaxTokenizer.tokenize(cssLine, SyntaxLanguage.CODE)
        assertTrue(cssTokens.none { it.kind == SyntaxTokenKind.NULL_OR_COMMENT && cssLine.substring(it.start, it.end).startsWith("#") })
        val pyLine = "x = 1 # comment"
        val pyTokens = LineSyntaxTokenizer.tokenize(pyLine, SyntaxLanguage.CODE_HASH)
        assertTrue(pyTokens.any { it.kind == SyntaxTokenKind.NULL_OR_COMMENT && pyLine.substring(it.start, it.end) == "# comment" })
    }
}
