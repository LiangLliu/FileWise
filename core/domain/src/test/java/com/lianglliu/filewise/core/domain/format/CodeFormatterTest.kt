package com.lianglliu.filewise.core.domain.format

import com.lianglliu.filewise.core.model.BraceStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeFormatterTest {

    @Test
    fun format_doesNotCountBracesInsideLineComments() {
        val out = CodeFormatter.format("void f() {\n// }\ng();\n}")
        assertEquals("void f() {\n    // }\n    g();\n}\n", out)
    }

    @Test
    fun format_doesNotCountBracesInsideBlockComments() {
        val out = CodeFormatter.format("void f() {\n/* } */\ng();\n}")
        assertEquals("void f() {\n    /* } */\n    g();\n}\n", out)
    }

    @Test
    fun format_allmanBraceStyle_doesNotSplitStringsOrComments() {
        val src = """
            void f() {
                val s = "hello { world }";
                // comment ending with {
                run();
            }
        """.trimIndent()
        val out = CodeFormatter.format(src, braceStyle = BraceStyle.NEW_LINE)
        assertTrue("String literal must stay intact:\n$out", out.contains("""val s = "hello { world }";"""))
        assertTrue("Comment must stay intact:\n$out", out.contains("// comment ending with {"))
        assertTrue("Function brace should move to new line:\n$out", out.contains("void f()\n{"))
    }

    @Test
    fun format_bracketSpacing_appliesToInlineBraces() {
        val src = "const obj = {a: 1};\n"
        val spaced = CodeFormatter.format(src, bracketSpacing = true)
        val tight = CodeFormatter.format(src, bracketSpacing = false)
        assertTrue("Expected spaces inside inline braces: $spaced", spaced.contains("{ a: 1 }"))
        assertTrue("Expected tight inline braces: $tight", tight.contains("{a: 1}"))
    }

    @Test
    fun formatPlainText_preservesPythonAndYamlIndentation() {
        val py = "def greet(name):   \n    if name:\n        print(name)  \n\n\n\n    return True\n"
        val out = CodeFormatter.formatPlainText(py, com.lianglliu.filewise.core.model.FormattingPreferences())
        val lines = out.trimEnd('\n').lines()
        assertEquals("def greet(name):", lines[0])
        assertEquals("    if name:", lines[1])
        assertEquals("        print(name)", lines[2])
        assertEquals("", lines[3])
        assertEquals("    return True", lines[4])
    }

    @Test
    fun format_deepNesting_cappedWithoutOom() {
        val deep = "{".repeat(500) + "\nx();\n" + "}".repeat(500)
        val out = CodeFormatter.format(deep, indentSpaces = 2)
        assertTrue(out.contains("x();"))
        val maxLeadingSpaces = out.lines().maxOf { it.takeWhile { ch -> ch == ' ' }.length }
        assertTrue("Indent must be capped, got $maxLeadingSpaces spaces", maxLeadingSpaces <= 128 * 2)
    }
}
