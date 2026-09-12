package com.lianglliu.filewise.core.domain.filetype

import com.lianglliu.filewise.core.domain.security.FileSecurityScanner
import com.lianglliu.filewise.core.domain.security.SecurityScanResult
import com.lianglliu.filewise.core.model.ViewerType
import java.util.Locale

class FileTypeResolver(
    private val securityScanner: FileSecurityScanner = FileSecurityScanner()
) {
    private val jsonExtensions = setOf("json", "jsonl", "ndjson", "geojson", "jsonc")
    private val textExtensions = setOf(
        // 纯文本、日志与文档
        "txt", "log", "text", "nfo", "err", "out", "md", "markdown", "mdown", "mkd", "diff", "patch",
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
    private val imageExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")

    fun resolve(
        mimeType: String?,
        fileName: String?,
        headerBytes: ByteArray?
    ): ViewerType {
        // 安全前置拦截：若头部字节属于可执行程序（ELF / DEX / Windows PE / Mach-O / Java Class 等）
        // 绝不因伪装的文件后缀（.txt / .json 等）或伪造的 MIME 误导为文本模式，直接强制以 HEX 隔离
        if (headerBytes != null && headerBytes.isNotEmpty()) {
            val securityScan = securityScanner.scan(
                headerBytes = headerBytes,
                fileName = fileName
            )
            if (securityScan is SecurityScanResult.ThreatDetected && securityScan.isDisguisedBinary) {
                return ViewerType.HEX
            }
        }

        if (!mimeType.isNullOrBlank() && !mimeType.equals("application/octet-stream", ignoreCase = true)) {
            val normalizedMime = mimeType.lowercase(Locale.ROOT)
            when {
                normalizedMime == "application/json" || normalizedMime.endsWith("+json") -> return ViewerType.JSON
                normalizedMime.startsWith("text/") -> return ViewerType.TEXT
                normalizedMime.startsWith("image/") -> return ViewerType.IMAGE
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
            }
        }

        val ext = extractExtension(fileName)
        if (ext != null) {
            when {
                ext in jsonExtensions -> return ViewerType.JSON
                ext in textExtensions -> return ViewerType.TEXT
                ext in imageExtensions -> return ViewerType.IMAGE
            }
        }

        if (headerBytes != null && headerBytes.isNotEmpty()) {
            when {
                MagicBytes.isPng(headerBytes) || MagicBytes.isJpeg(headerBytes) ||
                MagicBytes.isGif(headerBytes) || MagicBytes.isWebp(headerBytes) -> return ViewerType.IMAGE
                MagicBytes.isPdf(headerBytes) || MagicBytes.isZipOrJar(headerBytes) -> return ViewerType.HEX
            }

            if (isProbableText(headerBytes)) {
                if (isUtf16Bom(headerBytes)) {
                    val charset = if ((headerBytes[0].toInt() and 0xFF) == 0xFE) Charsets.UTF_16BE else Charsets.UTF_16LE
                    val text = String(headerBytes, 2, headerBytes.size - 2, charset).trimStart()
                    if (text.startsWith("{") || text.startsWith("[")) {
                        return ViewerType.JSON
                    }
                    return ViewerType.TEXT
                }
                val trimmed = String(headerBytes, Charsets.UTF_8).removePrefix("\uFEFF").trimStart()
                if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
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
        if (isUtf16Bom(bytes)) return true
        var nonPrintableCount = 0
        val sampleSize = minOf(bytes.size, 8192)
        for (i in 0 until sampleSize) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return false
            if (b < 0x09 || (b in 0x0E..0x1F) || b == 0x7F) {
                nonPrintableCount++
            }
        }
        return (nonPrintableCount.toFloat() / sampleSize) < 0.05f
    }

    private fun isUtf16Bom(bytes: ByteArray): Boolean {
        if (bytes.size < 2) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        return (b0 == 0xFE && b1 == 0xFF) || (b0 == 0xFF && b1 == 0xFE)
    }
}
