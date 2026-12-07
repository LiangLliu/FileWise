package com.lianglliu.filewise.core.domain.format

import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.IndentStyle
import java.io.StringReader
import java.io.StringWriter
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.xml.sax.InputSource

object XmlFormatter {

    private const val MAX_INDENT_LEVEL = 128

    private val htmlVoidTags = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "source", "track", "wbr"
    )

    private val dangerousDoctypeRegex = Regex("""<!\s*(DOCTYPE|ENTITY)\b""", RegexOption.IGNORE_CASE)

    /**
     * 安全格式化 XML / SVG / HTML：
     * 1. 严防 XXE 本地文件泄露与 Billion Laughs 实体扩展炸弹：
     *    含 DOCTYPE/ENTITY 直接走纯文本安全容错排版；DOM 解析器启用安全特性并禁用外部 DTD/实体。
     * 2. 支持 SPACES 与 TABS 缩进风格（标准路径输出空格缩进后再按行首精确转换 Tab）。
     * 3. 仅对真实自闭合标签调整 `/>` 前空格，不篡改 CDATA、注释与属性值内部。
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
        val safeSpaces = indentSpaces.coerceIn(1, 8)
        val indentUnit = if (indentStyle == IndentStyle.TABS) "\t" else " ".repeat(safeSpaces)

        var formatted: String? = null

        // 含 DOCTYPE / ENTITY 绝不交给 XML 解析器（防 XXE 与实体扩展 DoS）；
        // 含 CDATA 时同样走容错文本排版，避免 JDK Transformer 剥离 <![CDATA[...]]> 外壳
        if (!dangerousDoctypeRegex.containsMatchIn(trimmed) && !trimmed.contains("<![CDATA[")) {
            formatted = trySecureDomFormat(trimmed, safeSpaces, indentStyle)
        }

        var result = formatted ?: formatFaultTolerant(trimmed, indentUnit)

        // 仅在真实标签末尾调整自闭合空格规范，避开 CDATA / 注释 / 属性引号
        result = normalizeSelfClosingTags(result, spaceBeforeSelfClose)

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
     * 安全压缩 XML：仅折叠真实标签之间的纯空白，绝不破坏 CDATA、注释、属性值与行内文本。
     */
    fun minify(xml: String): String {
        val trimmed = xml.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) return xml

        val sb = StringBuilder(trimmed.length)
        var i = 0
        val n = trimmed.length

        while (i < n) {
            when {
                trimmed.startsWith("<![CDATA[", i) -> {
                    val end = trimmed.indexOf("]]>", i + 9)
                    val stop = if (end == -1) n else end + 3
                    sb.append(trimmed, i, stop)
                    i = stop
                }
                trimmed.startsWith("<!--", i) -> {
                    val end = trimmed.indexOf("-->", i + 4)
                    val stop = if (end == -1) n else end + 3
                    sb.append(trimmed, i, stop)
                    i = stop
                }
                trimmed[i] == '<' -> {
                    val end = findTagEnd(trimmed, i)
                    val stop = if (end == -1) n else end + 1
                    sb.append(trimmed, i, stop)
                    i = stop
                }
                else -> {
                    val nextTag = trimmed.indexOf('<', i)
                    val stop = if (nextTag == -1) n else nextTag
                    val segment = trimmed.substring(i, stop)
                    if (segment.isBlank()) {
                        // 纯空白文本节点位于两个标签之间：仅当紧邻两处都是标签时折叠
                        if (sb.isEmpty() || nextTag == -1) {
                            // 首尾空白直接省略
                        }
                    } else {
                        sb.append(segment)
                    }
                    i = stop
                }
            }
        }
        return sb.toString()
    }

    private fun trySecureDomFormat(
        trimmed: String,
        indentSpaces: Int,
        indentStyle: IndentStyle
    ): String? {
        return try {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isExpandEntityReferences = false
                isXIncludeAware = false
                ignoreFailure { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
                ignoreFailure { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                ignoreFailure { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                ignoreFailure { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                ignoreFailure { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
                ignoreFailure { setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "") }
                ignoreFailure { setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "") }
            }
            val builder = dbf.newDocumentBuilder()
            builder.setErrorHandler(null)
            val doc = builder.parse(InputSource(StringReader(trimmed)))

            // 清除纯空白缩进文本节点，确保 Transformer 按设定步长重新缩进
            stripWhitespaceTextNodes(doc)

            val tf = TransformerFactory.newInstance().apply {
                ignoreFailure { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
                ignoreFailure { setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "") }
                ignoreFailure { setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "") }
                ignoreFailure { setAttribute("indent-number", indentSpaces) }
            }
            val transformer = tf.newTransformer()
            transformer.setOutputProperty(OutputKeys.INDENT, "yes")
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", indentSpaces.toString())
            transformer.setOutputProperty(
                OutputKeys.OMIT_XML_DECLARATION,
                if (trimmed.startsWith("<?xml")) "no" else "yes"
            )

            val out = StringWriter()
            transformer.transform(DOMSource(doc), StreamResult(out))
            var result = out.toString().replace("\r\n", "\n").replace("\r", "\n").trim()
            if (result.isEmpty()) return null

            if (indentStyle == IndentStyle.TABS) {
                result = convertLeadingSpacesToTabs(result, indentSpaces)
            }
            result
        } catch (_: Throwable) {
            null
        }
    }

    private fun stripWhitespaceTextNodes(root: org.w3c.dom.Node) {
        val stack = ArrayDeque<org.w3c.dom.Node>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            val children = node.childNodes
            val toRemove = mutableListOf<org.w3c.dom.Node>()
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child.nodeType == org.w3c.dom.Node.TEXT_NODE && child.nodeValue?.isBlank() == true) {
                    // 仅当父节点含子元素时清理缩进空白，保留 <tag>   </tag> 的纯空白叶子
                    var hasElementSibling = false
                    for (j in 0 until children.length) {
                        if (children.item(j).nodeType == org.w3c.dom.Node.ELEMENT_NODE) {
                            hasElementSibling = true
                            break
                        }
                    }
                    if (hasElementSibling) toRemove.add(child)
                } else if (child.hasChildNodes()) {
                    stack.addLast(child)
                }
            }
            for (rem in toRemove) {
                node.removeChild(rem)
            }
        }
    }

    private fun convertLeadingSpacesToTabs(text: String, spacesPerTab: Int): String {
        val step = spacesPerTab.coerceAtLeast(1)
        return text.lines().joinToString("\n") { line ->
            var spaces = 0
            while (spaces < line.length && line[spaces] == ' ') spaces++
            if (spaces == 0) line
            else "\t".repeat(spaces / step) + " ".repeat(spaces % step) + line.substring(spaces)
        }
    }

    private fun normalizeSelfClosingTags(xml: String, spaceBeforeSelfClose: Boolean): String {
        val sb = StringBuilder(xml.length)
        var i = 0
        val n = xml.length
        while (i < n) {
            when {
                xml.startsWith("<![CDATA[", i) -> {
                    val end = xml.indexOf("]]>", i + 9)
                    val stop = if (end == -1) n else end + 3
                    sb.append(xml, i, stop)
                    i = stop
                }
                xml.startsWith("<!--", i) -> {
                    val end = xml.indexOf("-->", i + 4)
                    val stop = if (end == -1) n else end + 3
                    sb.append(xml, i, stop)
                    i = stop
                }
                xml[i] == '<' -> {
                    val end = findTagEnd(xml, i)
                    if (end == -1) {
                        sb.append(xml, i, n)
                        break
                    }
                    val tag = xml.substring(i, end + 1)
                    if (!tag.startsWith("</") && !tag.startsWith("<?") && !tag.startsWith("<!") && tag.endsWith("/>")) {
                        val beforeSlash = tag.dropLast(2).trimEnd()
                        sb.append(beforeSlash)
                        sb.append(if (spaceBeforeSelfClose) " />" else "/>")
                    } else {
                        sb.append(tag)
                    }
                    i = end + 1
                }
                else -> {
                    sb.append(xml[i])
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun formatFaultTolerant(text: String, indentUnit: String): String {
        val sb = StringBuilder(text.length + text.length / 4)
        var level = 0
        var i = 0
        val n = text.length

        while (i < n) {
            val tagStart = text.indexOf('<', i)
            if (tagStart == -1) {
                val rest = text.substring(i).trim()
                if (rest.isNotEmpty()) {
                    if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append("\n")
                    sb.append(indentUnit.repeat(level)).append(rest)
                }
                break
            }

            if (tagStart > i) {
                val textBetween = text.substring(i, tagStart).trim()
                if (textBetween.isNotEmpty()) {
                    if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append("\n")
                    sb.append(indentUnit.repeat(level)).append(textBetween)
                }
            }

            // 特殊节点：CDATA 与注释完整保留
            if (text.startsWith("<![CDATA[", tagStart)) {
                val end = text.indexOf("]]>", tagStart + 9)
                val stop = if (end == -1) n else end + 3
                if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append("\n")
                sb.append(indentUnit.repeat(level)).append(text, tagStart, stop)
                i = stop
                continue
            }
            if (text.startsWith("<!--", tagStart)) {
                val end = text.indexOf("-->", tagStart + 4)
                val stop = if (end == -1) n else end + 3
                if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append("\n")
                sb.append(indentUnit.repeat(level)).append(text, tagStart, stop)
                i = stop
                continue
            }

            val tagEnd = findTagEnd(text, tagStart)
            if (tagEnd == -1) {
                if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append("\n")
                sb.append(indentUnit.repeat(level)).append(text.substring(tagStart))
                break
            }

            val tag = text.substring(tagStart, tagEnd + 1).trim()
            val isClosing = tag.startsWith("</")
            val isSelfClosing = tag.endsWith("/>") || tag.endsWith("/ >")
            val isDeclaration = tag.startsWith("<?") || tag.startsWith("<!")
            val tagName = extractTagName(tag)
            val isVoidHtml = !isClosing && !isDeclaration && tagName in htmlVoidTags

            if (isClosing) {
                level = (level - 1).coerceAtLeast(0)
            }

            if (sb.isNotEmpty() && !sb.endsWith("\n")) {
                sb.append("\n")
            }
            sb.append(indentUnit.repeat(level)).append(tag)

            if (!isClosing && !isSelfClosing && !isDeclaration && !isVoidHtml) {
                level = (level + 1).coerceAtMost(MAX_INDENT_LEVEL)
            }

            i = tagEnd + 1
        }

        return sb.toString().trim()
    }

    /** 查找标签闭合 `>`，正确跳过属性值单/双引号中的 `>`。 */
    private fun findTagEnd(text: String, tagStart: Int): Int {
        var inQuote: Char? = null
        var i = tagStart + 1
        val n = text.length
        while (i < n) {
            val c = text[i]
            if (inQuote != null) {
                if (c == inQuote) inQuote = null
            } else if (c == '"' || c == '\'') {
                inQuote = c
            } else if (c == '>') {
                return i
            }
            i++
        }
        return -1
    }

    private fun extractTagName(tag: String): String {
        var idx = 1
        if (idx < tag.length && tag[idx] == '/') idx++
        val start = idx
        while (idx < tag.length && !tag[idx].isWhitespace() && tag[idx] != '>' && tag[idx] != '/') {
            idx++
        }
        return tag.substring(start, idx).lowercase(Locale.ROOT)
    }

    private inline fun ignoreFailure(block: () -> Unit) {
        try {
            block()
        } catch (_: Throwable) {
            // 部分平台 XML 实现不支持特定安全特性/属性，静默跳过
        }
    }
}
