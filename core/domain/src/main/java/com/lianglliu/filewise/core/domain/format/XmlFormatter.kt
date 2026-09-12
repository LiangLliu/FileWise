package com.lianglliu.filewise.core.domain.format

import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.IndentStyle
import java.io.StringReader
import java.io.StringWriter
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.stream.StreamResult
import javax.xml.transform.stream.StreamSource

object XmlFormatter {

    /**
     * 格式化 XML / SVG / HTML：
     * 优先尝试标准 Transformer；若遇到未闭合片段或 HTML 宽松标签，回退至容错流式缩进排版。
     */
    fun format(
        xml: String,
        indentSpaces: Int = 2,
        indentStyle: IndentStyle = IndentStyle.SPACES,
        spaceBeforeSelfClose: Boolean = true,
        insertFinalNewline: Boolean = true,
        endOfLine: EndOfLine = EndOfLine.LF
    ): String {
        val trimmed = xml.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) return xml

        val detectedEol = if (xml.contains("\r\n")) "\r\n" else "\n"
        val eol = when (endOfLine) {
            EndOfLine.LF -> "\n"
            EndOfLine.CRLF -> "\r\n"
            EndOfLine.PRESERVE -> detectedEol
        }
        val indentUnit = if (indentStyle == IndentStyle.TABS) "\t" else " ".repeat(indentSpaces.coerceIn(1, 8))

        var formatted: String? = null

        // 1. 优先尝试标准 XML 转换器
        try {
            val factory = TransformerFactory.newInstance()
            try {
                factory.setAttribute("indent-number", indentSpaces.coerceIn(1, 8))
            } catch (_: Throwable) {}
            val transformer = factory.newTransformer()
            transformer.setOutputProperty(OutputKeys.INDENT, "yes")
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", indentSpaces.coerceIn(1, 8).toString())
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, if (trimmed.startsWith("<?xml")) "no" else "yes")

            val out = StringWriter()
            transformer.transform(StreamSource(StringReader(trimmed)), StreamResult(out))
            val result = out.toString().trim()
            if (result.isNotEmpty()) {
                formatted = result
            }
        } catch (_: Throwable) {
            // 失败时回退至容错排版器
        }

        var result = formatted ?: formatFaultTolerant(trimmed, indentUnit)

        // 调整自闭合标签空格规范 <tag /> vs <tag/>
        result = if (spaceBeforeSelfClose) {
            result.replace(Regex("(?<=\\S)/>"), " />")
        } else {
            result.replace(Regex("(?<=\\S)\\s+/>"), "/>")
        }

        // 统一换行符
        result = result.replace("\r\n", "\n").replace("\r", "\n")
        if (eol != "\n") {
            result = result.replace("\n", eol)
        }

        if (insertFinalNewline && result.isNotEmpty() && !result.endsWith(eol)) {
            result += eol
        }

        return result
    }

    /**
     * 压缩 XML：剔除标签间多余空白，消除空白行。
     */
    fun minify(xml: String): String {
        val trimmed = xml.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) return xml
        return trimmed
            .replace(Regex(">\\s+<"), "><")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("")
    }

    private fun formatFaultTolerant(text: String, indentUnit: String): String {
        val sb = StringBuilder()
        var level = 0
        var i = 0
        val n = text.length

        while (i < n) {
            val tagStart = text.indexOf('<', i)
            if (tagStart == -1) {
                val rest = text.substring(i).trim()
                if (rest.isNotEmpty()) {
                    if (sb.isNotEmpty()) sb.append("\n")
                    sb.append(indentUnit.repeat(level)).append(rest)
                }
                break
            }

            if (tagStart > i) {
                val textBetween = text.substring(i, tagStart).trim()
                if (textBetween.isNotEmpty()) {
                    if (sb.isNotEmpty() && !sb.endsWith("\n") && !sb.endsWith(">")) sb.append("\n")
                    sb.append(indentUnit.repeat(level)).append(textBetween)
                }
            }

            val tagEnd = text.indexOf('>', tagStart)
            if (tagEnd == -1) {
                sb.append(text.substring(tagStart))
                break
            }

            val tag = text.substring(tagStart, tagEnd + 1).trim()
            val isClosing = tag.startsWith("</")
            val isSelfClosing = tag.endsWith("/>") || tag.endsWith("/ >")
            val isDeclaration = tag.startsWith("<?") || tag.startsWith("<!")

            if (isClosing) {
                level = (level - 1).coerceAtLeast(0)
            }

            if (sb.isNotEmpty() && !sb.endsWith("\n")) {
                sb.append("\n")
            }
            sb.append(indentUnit.repeat(level)).append(tag)

            if (!isClosing && !isSelfClosing && !isDeclaration) {
                level++
            }

            i = tagEnd + 1
        }

        return sb.toString().trim()
    }
}
