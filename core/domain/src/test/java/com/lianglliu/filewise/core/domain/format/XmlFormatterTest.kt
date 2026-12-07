package com.lianglliu.filewise.core.domain.format

import com.lianglliu.filewise.core.model.IndentStyle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class XmlFormatterTest {

    @get:Rule
    val tmpFolder = TemporaryFolder()

    @Test
    fun minify_collapsesWhitespaceBetweenTags() {
        assertEquals("<a><b>text</b></a>", XmlFormatter.minify("<a>\n  <b>text</b>\n</a>"))
    }

    @Test
    fun minify_keepsNewlinesInsideTextContent() {
        val src = "<p>Hello\n<b>x</b>!</p>"
        assertEquals(src, XmlFormatter.minify(src))
    }

    @Test
    fun minify_preservesCdataAndCommentsAndAttributeValues() {
        val src = "<root attr=\"a  b\"><!-- keep  spaces --><![CDATA[  raw > <  ]]>\n  <child />\n</root>"
        val minified = XmlFormatter.minify(src)
        assertTrue(minified.contains("attr=\"a  b\""))
        assertTrue(minified.contains("<!-- keep  spaces -->"))
        assertTrue(minified.contains("<![CDATA[  raw > <  ]]>"))
    }

    @Test
    fun format_blocksXxeExternalEntityExpansion() {
        val secretFile: File = tmpFolder.newFile("secret.txt")
        secretFile.writeText("TOP_SECRET_LEAK_TOKEN_987654")
        val xxeXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "${secretFile.toURI()}"> ]>
            <root>&xxe;</root>
        """.trimIndent()

        val formatted = XmlFormatter.format(xxeXml)
        assertFalse("XXE must never read local files", formatted.contains("TOP_SECRET_LEAK_TOKEN_987654"))
        assertTrue("Entity reference should remain unexpanded text", formatted.contains("&xxe;"))
    }

    @Test
    fun format_blocksBillionLaughsEntityExpansion() {
        val bomb = """
            <?xml version="1.0"?>
            <!DOCTYPE lolz [
              <!ENTITY lol "lol">
              <!ENTITY lol2 "&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;">
              <!ENTITY lol3 "&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;">
              <!ENTITY lol4 "&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;&lol3;">
            ]>
            <lolz>&lol4;</lolz>
        """.trimIndent()

        val formatted = XmlFormatter.format(bomb)
        assertTrue("Output must stay bounded without expanding entities", formatted.length < 2048)
        assertTrue(formatted.contains("&lol4;"))
    }

    @Test
    fun format_supportsTabIndentation() {
        val xml = "<root><child><leaf>ok</leaf></child></root>"
        val formatted = XmlFormatter.format(xml, indentSpaces = 2, indentStyle = IndentStyle.TABS)
        assertTrue("Expected tab indentation in:\n$formatted", formatted.contains("\t<child>"))
        assertTrue("Expected nested tab indentation in:\n$formatted", formatted.contains("\t\t<leaf>"))
    }

    @Test
    fun format_spaceBeforeSelfClose_doesNotMutateCdataOrAttributes() {
        val xml = """<root url="https://a/b/>"><tag/><![CDATA[<fake/>]]></root>"""
        val withSpace = XmlFormatter.format(xml, spaceBeforeSelfClose = true)
        assertTrue(withSpace.contains("<tag />"))
        assertTrue(withSpace.contains("url=\"https://a/b/>\""))
        assertTrue(withSpace.contains("<![CDATA[<fake/>]]>"))

        val withoutSpace = XmlFormatter.format(xml, spaceBeforeSelfClose = false)
        assertTrue(withoutSpace.contains("<tag/>"))
    }

    @Test
    fun format_htmlVoidTags_doNotAccumulateIndentInFaultTolerantMode() {
        val html = "<div><br><img src=\"a.png\"><p>ok</p></div>"
        val formatted = XmlFormatter.format(html, indentSpaces = 2)
        val lines = formatted.trim().lines()
        val pLine = lines.first { it.contains("<p>") }
        val brLine = lines.first { it.contains("<br>") }
        val brIndent = brLine.takeWhile { it == ' ' }.length
        val pIndent = pLine.takeWhile { it == ' ' }.length
        assertEquals("HTML void tags must not increase indentation for siblings:\n$formatted", brIndent, pIndent)
    }
}
