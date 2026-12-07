package com.lianglliu.filewise.core.domain.filetype

import com.lianglliu.filewise.core.domain.charset.HeuristicCharsetDetector
import com.lianglliu.filewise.core.domain.security.FileSecurityScanner
import com.lianglliu.filewise.core.domain.security.SecurityScanResult
import com.lianglliu.filewise.core.model.ViewerType
import java.util.Locale

class FileTypeResolver(
    private val securityScanner: FileSecurityScanner = FileSecurityScanner()
) {
    // 严格单文档 JSON 走树形查看器；jsonl / ndjson / jsonc 走文本查看器避免误报语法错
    private val jsonExtensions = setOf("json", "geojson")
    private val textExtensions = setOf(
        // 纯文本、日志、JSON 变体与文档
        "txt", "log", "text", "nfo", "err", "out", "md", "markdown", "mdown", "mkd", "diff", "patch",
        "jsonl", "ndjson", "jsonc",
        // 结构化配置与数据交换
        "xml", "html", "htm", "xhtml", "svg", "plist", "xaml", "xsl", "xslt", "rss", "atom", "kml", "gpx", "pom", "resx", "iml",
        "yaml", "yml", "toml", "ini", "conf", "cnf", "config", "properties", "env",
        "editorconfig", "gitattributes", "gitmodules", "gitconfig", "gitignore", "npmrc", "yarnrc",
        "csv", "tsv",
        // JVM 语言与构建脚本
        "java", "kt", "kts", "groovy", "gradle", "scala", "clj",
        // Web 前端与脚本
        "js", "mjs", "cjs", "jsx", "ts", "mts", "cts", "tsx", "vue", "svelte", "astro",
        "css", "scss", "sass", "less",
        // 脚本与通用编程语言
        "py", "pyw", "pyi", "rb", "lua", "php", "pl", "pm", "dart",
        // 系统级编程语言与头文件
        "c", "cpp", "cc", "cxx", "h", "hpp", "hxx", "m", "mm", "rs", "go", "swift", "zig",
        // 数据库与终端脚本
        "sql", "sh", "bash", "zsh", "fish", "bat", "cmd", "ps1",
        // 容器与协议定义
        "dockerfile", "proto", "thrift"
    )
    private val imageExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heif", "heic")
    private val decodableImageMimes = setOf(
        "image/png", "image/jpeg", "image/jpg", "image/webp", "image/gif",
        "image/bmp", "image/x-ms-bmp", "image/heif", "image/heic", "image/avif"
    )

    fun resolve(
        mimeType: String?,
        fileName: String?,
        headerBytes: ByteArray?
    ): ViewerType {
        // 安全前置拦截：伪装可执行二进制强制隔离为 HEX
        if (headerBytes != null && headerBytes.isNotEmpty()) {
            val securityScan = securityScanner.scan(
                headerBytes = headerBytes,
                fileName = fileName
            )
            if (securityScan is SecurityScanResult.ThreatDetected && securityScan.isDisguisedBinary) {
                return ViewerType.HEX
            }
            // 即便是明确二进制魔数（PDF/ZIP/PNG 等），若以纯文本 MIME 传入也优先按魔数纠正
            if (MagicBytes.isPdf(headerBytes) || MagicBytes.isZipOrJar(headerBytes)) {
                return ViewerType.HEX
            }
        }

        val normalizedMime = mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() && it != "application/octet-stream" }

        val ext = extractExtension(fileName)

        if (normalizedMime != null) {
            when {
                normalizedMime == "application/json" || normalizedMime.endsWith("+json") -> {
                    return if (ext in setOf("jsonl", "ndjson", "jsonc")) ViewerType.TEXT else ViewerType.JSON
                }
                normalizedMime.startsWith("text/") -> return ViewerType.TEXT
                normalizedMime in setOf(
                    "application/xml", "text/xml", "image/svg+xml", "application/xhtml+xml",
                    "application/yaml", "application/x-yaml", "text/yaml",
                    "application/toml", "application/x-toml",
                    "application/javascript", "application/x-javascript", "text/javascript",
                    "application/typescript", "application/x-typescript",
                    "application/sql", "application/x-sql",
                    "application/x-sh", "application/x-bash",
                    "application/csv", "text/csv", "text/tab-separated-values"
                ) -> return ViewerType.TEXT
                normalizedMime in decodableImageMimes -> return ViewerType.IMAGE
            }
        }

        if (ext != null) {
            when {
                ext in jsonExtensions -> return ViewerType.JSON
                ext in textExtensions -> return ViewerType.TEXT
                ext in imageExtensions -> return ViewerType.IMAGE
            }
        }

        if (headerBytes != null) {
            if (headerBytes.isEmpty()) return ViewerType.TEXT

            when {
                MagicBytes.isPng(headerBytes) || MagicBytes.isJpeg(headerBytes) ||
                    MagicBytes.isGif(headerBytes) || MagicBytes.isWebp(headerBytes) ||
                    MagicBytes.isBmp(headerBytes) -> return ViewerType.IMAGE
                MagicBytes.isPdf(headerBytes) || MagicBytes.isZipOrJar(headerBytes) -> return ViewerType.HEX
            }

            if (isProbableText(headerBytes)) {
                val decoded = decodeHeaderPreview(headerBytes).trimStart()
                if (looksLikeJsonPrefix(decoded)) {
                    return ViewerType.JSON
                }
                return ViewerType.TEXT
            }
        }

        return ViewerType.HEX
    }

    private fun extractExtension(fileName: String?): String? {
        if (fileName.isNullOrBlank()) return null
        val lower = fileName.lowercase(Locale.ROOT).trim()
        if (lower == "dockerfile" || lower.endsWith(".dockerfile")) return "dockerfile"
        val lastDot = lower.lastIndexOf('.')
        if (lastDot < 0 || lastDot == lower.length - 1) return null
        return lower.substring(lastDot + 1)
    }

    private fun isProbableText(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return true
        if (isUtf16Bom(bytes) || HeuristicCharsetDetector.detectBomlessUtf16(bytes) != null) return true
        var nonPrintableCount = 0
        val sampleSize = minOf(bytes.size, 8192)
        for (i in 0 until sampleSize) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return false
            // 允许 ANSI 转义符 0x1B
            if (b < 0x09 || (b in 0x0E..0x1F && b != 0x1B) || b == 0x7F) {
                nonPrintableCount++
            }
        }
        return (nonPrintableCount.toFloat() / sampleSize) < 0.05f
    }

    private fun decodeHeaderPreview(bytes: ByteArray): String {
        if (isUtf16Bom(bytes)) {
            val charset = if ((bytes[0].toInt() and 0xFF) == 0xFE) Charsets.UTF_16BE else Charsets.UTF_16LE
            return String(bytes, 2, bytes.size - 2, charset)
        }
        val bomless = HeuristicCharsetDetector.detectBomlessUtf16(bytes)
        if (bomless != null) {
            return String(bytes, bomless)
        }
        return String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }

    private fun looksLikeJsonPrefix(trimmed: String): Boolean {
        if (trimmed.isEmpty()) return false
        val first = trimmed[0]
        if (first != '{' && first != '[') return false
        val rest = trimmed.drop(1).trimStart()
        val second = rest.firstOrNull() ?: return false
        return if (first == '{') {
            second == '"' || second == '}'
        } else {
            when {
                second == '{' || second == '[' || second == '"' || second == ']' -> true
                rest.startsWith("true") || rest.startsWith("false") || rest.startsWith("null") -> true
                second == '-' || second.isDigit() -> {
                    // 避免把 `[2026-01-01]` 或 `[12:34:56]` 等无扩展名日志误判为 JSON 数组
                    val numMatch = JSON_NUMBER_PREFIX.find(rest) ?: return false
                    val after = rest.getOrNull(numMatch.value.length)
                    after == null || after == ',' || after == ']' || after.isWhitespace()
                }
                else -> false
            }
        }
    }

    private companion object {
        val JSON_NUMBER_PREFIX = Regex("""^-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?""")
    }

    private fun isUtf16Bom(bytes: ByteArray): Boolean {
        if (bytes.size < 2) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        // 排除 UTF-32LE (FF FE 00 00)
        if (bytes.size >= 4 && b0 == 0xFF && b1 == 0xFE &&
            bytes[2] == 0.toByte() && bytes[3] == 0.toByte()
        ) return false
        return (b0 == 0xFE && b1 == 0xFF) || (b0 == 0xFF && b1 == 0xFE)
    }
}
