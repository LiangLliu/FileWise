package com.lianglliu.filewise.feature.viewer.text

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvAndMarkdownParserTest {

    @Test
    fun parseCsv_rfc4180MultilineQuotesEscapedQuotesAndBom() {
        val raw = "\uFEFFname,bio,score\r\n\"Alice\",\"Line 1\n\"\"Quoted\"\"\",100\r\nBob,Simple,95\r\n"
        val table = parseCsvTable(raw, ',')
        assertEquals(listOf("name", "bio", "score"), table.header)
        assertEquals(2, table.rows.size)
        assertEquals(listOf("Alice", "Line 1\n\"Quoted\"", "100"), table.rows[0])
        assertEquals(listOf("Bob", "Simple", "95"), table.rows[1])
    }

    @Test
    fun parseCsv_tsvPreservesLeadingAndTrailingEmptyColumnsWithoutShifting() {
        val tsv = "col1\tcol2\tcol3\n\tmid\t\nval1\t\tval3\n"
        val table = parseCsvTable(tsv, '\t')
        assertEquals(listOf("col1", "col2", "col3"), table.header)
        assertEquals(listOf("", "mid", ""), table.rows[0])
        assertEquals(listOf("val1", "", "val3"), table.rows[1])
    }

    @Test
    fun parseCsv_normalizesRaggedRowColumnCounts() {
        val csv = "a,b,c\n1\n2,3,4,5"
        val table = parseCsvTable(csv, ',')
        assertEquals(4, table.header.size)
        assertEquals(listOf("a", "b", "c", ""), table.header)
        assertEquals(listOf("1", "", "", ""), table.rows[0])
        assertEquals(listOf("2", "3", "4", "5"), table.rows[1])
    }

    @Test
    fun parseMarkdown_supportsH1ToH6NestedListsTildeFencesMergedQuotesAndParagraphs() {
        val md = """
            # H1
            #### H4
            ###### H6

            Paragraph line 1
            Paragraph line 2

            > Quote line 1
            > Quote line 2

            + Top item
              - Nested item
                1. Ordered nested

            ~~~kotlin
            val x = 1
            ~~~
        """.trimIndent()

        val nodes = parseMarkdown(md)
        assertEquals(MarkdownNode.Heading(1, "H1"), nodes[0])
        assertEquals(MarkdownNode.Heading(4, "H4"), nodes[1])
        assertEquals(MarkdownNode.Heading(6, "H6"), nodes[2])
        assertEquals(MarkdownNode.Paragraph("Paragraph line 1 Paragraph line 2"), nodes[3])
        assertEquals(MarkdownNode.Blockquote("Quote line 1\nQuote line 2"), nodes[4])
        assertEquals(MarkdownNode.ListItem("•", "Top item", 0), nodes[5])
        assertEquals(MarkdownNode.ListItem("•", "Nested item", 1), nodes[6])
        assertEquals(MarkdownNode.ListItem("1.", "Ordered nested", 2), nodes[7])
        assertEquals(MarkdownNode.CodeBlock("kotlin", "val x = 1"), nodes[8])
    }

    @Test
    fun renderInlineMarkdown_stripsSyntaxDelimitersAndAppliesSpans() {
        val styled = renderInlineMarkdown(
            text = "Hello **bold** *italic* `code` ~~gone~~ [FileWise](https://example.com)",
            inlineCodeBg = Color.Gray,
            linkColor = Color.Blue
        )
        assertEquals("Hello bold italic code gone FileWise", styled.text)
        assertTrue("Expected at least 5 inline style spans", styled.spanStyles.size >= 5)
    }

    @Test
    fun parseMarkdown_supportsTaskListsAndGfmTables() {
        val md = """
            - [x] Ship Prism Workbench
            - [ ] Add more samples

            | Name | Type |
            | --- | :---: |
            | api.json | JSON |
            | app.log | LOG |
        """.trimIndent()

        val nodes = parseMarkdown(md)
        assertEquals(MarkdownNode.TaskItem(true, "Ship Prism Workbench", 0), nodes[0])
        assertEquals(MarkdownNode.TaskItem(false, "Add more samples", 0), nodes[1])
        val table = nodes[2] as MarkdownNode.Table
        assertEquals(listOf("Name", "Type"), table.headers)
        assertEquals(listOf(listOf("api.json", "JSON"), listOf("app.log", "LOG")), table.rows)
    }

    @Test
    fun parseOffsetInput_supportsHexAndDecimal() {
        assertEquals(0x400L, com.lianglliu.filewise.feature.viewer.hex.parseOffsetInput("0x400"))
        assertEquals(0x400L, com.lianglliu.filewise.feature.viewer.hex.parseOffsetInput("400h"))
        assertEquals(0xFFL, com.lianglliu.filewise.feature.viewer.hex.parseOffsetInput("FF"))
        assertEquals(1024L, com.lianglliu.filewise.feature.viewer.hex.parseOffsetInput("1024"))
        assertEquals(null, com.lianglliu.filewise.feature.viewer.hex.parseOffsetInput("not_a_number"))
        assertEquals(null, com.lianglliu.filewise.feature.viewer.hex.parseOffsetInput("0x-1"))
        assertEquals(null, com.lianglliu.filewise.feature.viewer.hex.parseOffsetInput("+10"))
    }

    @Test
    fun parseMarkdown_handlesEscapedPipesNonTableDividersImagesAndParenUrls() {
        val md = """
            a | b
            ---

            | Expr | Note |
            | - | - |
            | `a | b` | a \| b |

            ----
        """.trimIndent()
        val nodes = parseMarkdown(md)
        // First block is NOT a table because separator "---" has no pipes/matching column count
        assertEquals(MarkdownNode.Paragraph("a | b"), nodes[0])
        assertEquals(MarkdownNode.Divider, nodes[1])
        val table = nodes[2] as MarkdownNode.Table
        assertEquals(listOf("`a | b`", "a | b"), table.rows[0])
        assertEquals(MarkdownNode.Divider, nodes[3])

        val styled = renderInlineMarkdown(
            text = "![Logo](https://example.com/a.png) and [Kotlin](https://en.wikipedia.org/wiki/Kotlin_(lang)) and [Bad](javascript:alert(1))",
            inlineCodeBg = Color.Gray,
            linkColor = Color.Blue
        )
        assertEquals("[Logo] and Kotlin and Bad", styled.text)
    }
}
