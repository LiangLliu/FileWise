package com.lianglliu.filewise.core.domain.security

import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.domain.charset.HeuristicCharsetDetector
import com.lianglliu.filewise.core.domain.filetype.MagicBytes
import java.util.Locale

/**
 * 威胁类别。
 */
enum class ThreatCategory {
    /** 伪装成文本的系统/平台二进制可执行文件（ELF, DEX, Windows PE, Mach-O, Java Class, APK 等）。 */
    DISGUISED_EXECUTABLE,
    /** 匹配到全球防病毒行业标准测试特征码（EICAR 等）。 */
    VIRUS_SIGNATURE,
    /** 包含系统级破坏指令、Fork 拒绝服务炸弹或未经授权反弹 Shell 的恶意脚本载荷。 */
    MALICIOUS_SCRIPT,
    /** 声明为文本的文件中夹带异常空字节或高密度二进制走私数据。 */
    BINARY_SMUGGLING
}

/**
 * 结构化威胁编码，供 UI 层按当前语言做本地化展示（领域层绝不硬编码特定自然语言文案）。
 */
enum class ThreatCode {
    EICAR_SIGNATURE,
    DESTRUCTIVE_WIPE,
    RAW_DISK_WIPE,
    PARTITION_FORMAT,
    FORK_BOMB,
    REVERSE_SHELL_TCP,
    REVERSE_SHELL_NC,
    SYSTEM_REMOUNT_RW,
    TMP_PRIV_ESC,
    DISGUISED_ELF,
    DISGUISED_DEX,
    DISGUISED_PE,
    DISGUISED_MACHO,
    DISGUISED_JAVA_CLASS,
    DISGUISED_APK_ZIP,
    NULL_BYTE_SMUGGLING,
    OBFUSCATED_BINARY_SMUGGLING
}

/**
 * 安全扫描结果。
 */
sealed interface SecurityScanResult {
    data object Safe : SecurityScanResult

    data class ThreatDetected(
        val category: ThreatCategory,
        val threatName: String,
        val description: String,
        val isDisguisedBinary: Boolean = false,
        val matchedDetail: String? = null,
        val threatCode: ThreatCode? = null
    ) : SecurityScanResult {
        fun toFwError(): FwError.SecurityThreat = FwError.SecurityThreat(
            threatType = category.name,
            threatName = threatName,
            description = description,
            isDisguisedBinary = isDisguisedBinary,
            threatCode = threatCode?.name.orEmpty()
        )
    }
}

/**
 * 文件安全与防病毒校验器。
 *
 * 核心防御原则：
 * 1. 绝不执行任何用户输入或文件脚本（零执行通道）。
 * 2. 严防可执行二进制（ELF/DEX/PE/Mach-O/Class/APK）改扩展名为文本/JSON 伪装打开（对合法二进制后缀不误报）。
 * 3. 识别完整 EICAR 标准测试特征码及破坏性清盘/Fork 炸弹/反弹 Shell 等高危载荷，严格词边界并避免 ReDoS。
 * 4. 正确豁免带 BOM 与无 BOM 的合法 UTF-16 文本及 ANSI 终端日志（0x1B）。
 */
class FileSecurityScanner {

    private val textExtensions = setOf(
        "txt", "log", "text", "nfo", "err", "out", "md", "markdown", "diff", "patch",
        "json", "jsonl", "ndjson", "geojson", "jsonc", "xml", "html", "htm", "svg", "yaml", "yml",
        "toml", "ini", "conf", "config", "properties", "csv", "tsv",
        "java", "kt", "kts", "groovy", "gradle", "scala", "js", "ts", "css", "py", "sh", "bash",
        "sql", "c", "cpp", "h", "hpp", "rs", "go", "swift", "dockerfile"
    )

    // EICAR 标准测试病毒完整特征签名
    private val eicarSignature = "X5O!P%@AP[4\\PZX54(P^)7CC)7}\$EICAR-STANDARD-ANTIVIRUS-TEST-FILE!\$H+H*"

    // 高危恶意脚本正则（严格词边界 + 有界量词防 ReDoS + 消除常见误报）
    private val destructiveWipeRegex = Regex(
        """\brm\s+(?:-[a-zA-Z]*[rf][a-zA-Z]*\s+)+(?:/\*?|~(?:/\*?)?|--no-preserve-root)(?:\s+|$)""",
        RegexOption.IGNORE_CASE
    )
    private val diskWipeRegex = Regex(
        """\bdd\s+if=/dev/(?:zero|urandom)\s+of=/dev/(?!null\b|zero\b)[a-zA-Z0-9/_-]+""",
        RegexOption.IGNORE_CASE
    )
    private val formatPartitionRegex = Regex(
        """\bmkfs\.(?:ext[234]|vfat|ntfs|xfs)\s+/dev/[a-zA-Z0-9/_-]+""",
        RegexOption.IGNORE_CASE
    )
    private val forkBombBashRegex = Regex(
        """:\(\)\s*\{\s*:\s*\|\s*:\s*&\s*\}\s*;\s*:"""
    )
    private val forkBombNamedRegex = Regex(
        """\b(\w+)\(\)\s*\{\s*\1\s*\|\s*\1\s*&\s*\}\s*;\s*\1\b"""
    )
    private val reverseShellDevTcpRegex = Regex(
        """/dev/tcp/[a-zA-Z0-9._-]+/\d{1,5}"""
    )
    private val reverseShellNcRegex = Regex(
        """\b(?:nc|ncat|netcat)(?:\.traditional)?\s+[^\n]{0,200}-e\s+/bin/(?:ba|da|z)?sh\b""",
        RegexOption.IGNORE_CASE
    )
    private val rootPartitionTamperRegex = Regex(
        """\bmount\s+-o\s+remount,rw\s+/system\b""",
        RegexOption.IGNORE_CASE
    )
    private val rootTmpChmodRegex = Regex(
        """\bchmod\s+(?:777|a\+x|u\+s)\s+/data/local/tmp""",
        RegexOption.IGNORE_CASE
    )

    /**
     * 针对文件头部字节、文本采样以及文件名称进行多维度深度扫描。
     */
    fun scan(
        headerBytes: ByteArray?,
        textSample: String? = null,
        fileName: String? = null
    ): SecurityScanResult {
        val ext = extractExtension(fileName)

        // 1. 二进制魔数检查：仅当文件声称为文本或无后缀时判定为“伪装可执行文件”
        if (headerBytes != null && headerBytes.isNotEmpty()) {
            val binaryCheck = checkDisguisedBinaries(headerBytes, ext)
            if (binaryCheck is SecurityScanResult.ThreatDetected) {
                return binaryCheck
            }
        }

        // 2. 文本特征与恶意载荷扫描（使用检测到的字符集解码，防止 UTF-16 绕过）
        val textToScan = textSample ?: if (headerBytes != null && headerBytes.isNotEmpty()) {
            runCatching {
                val detected = HeuristicCharsetDetector().detect(headerBytes)
                String(headerBytes, detected)
            }.getOrNull()
        } else null

        if (!textToScan.isNullOrEmpty()) {
            val textCheck = scanContent(textToScan)
            if (textCheck is SecurityScanResult.ThreatDetected) {
                return textCheck
            }
        }

        // 3. 文本文件空字节与二进制走私检查（仅针对明确声明为文本后缀的文件）
        if (headerBytes != null && ext != null && ext in textExtensions) {
            val smugglingCheck = checkBinarySmuggling(headerBytes)
            if (smugglingCheck is SecurityScanResult.ThreatDetected) {
                return smugglingCheck
            }
        }

        return SecurityScanResult.Safe
    }

    /**
     * 仅扫描文本字符串内容（如剪贴板输入、示例文本或已加载内容）。
     */
    fun scanContent(text: String): SecurityScanResult {
        if (text.contains(eicarSignature, ignoreCase = true)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.VIRUS_SIGNATURE,
                threatName = "EICAR-Standard-AV-Test",
                description = "Detected standard EICAR antivirus test signature.",
                matchedDetail = "EICAR Signature Match",
                threatCode = ThreatCode.EICAR_SIGNATURE
            )
        }

        destructiveWipeRegex.find(text)?.let { match ->
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Destructive Wipe Command",
                description = "Detected high-risk root/filesystem wipe command (rm -rf /).",
                matchedDetail = match.value,
                threatCode = ThreatCode.DESTRUCTIVE_WIPE
            )
        }
        diskWipeRegex.find(text)?.let { match ->
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Raw Disk Wipe Command",
                description = "Detected destructive raw block-device wipe command (dd to /dev/).",
                matchedDetail = match.value,
                threatCode = ThreatCode.RAW_DISK_WIPE
            )
        }
        formatPartitionRegex.find(text)?.let { match ->
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Partition Format Command",
                description = "Detected destructive partition format command (mkfs).",
                matchedDetail = match.value,
                threatCode = ThreatCode.PARTITION_FORMAT
            )
        }

        if (forkBombBashRegex.containsMatchIn(text) || forkBombNamedRegex.containsMatchIn(text)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Denial of Service Fork Bomb",
                description = "Detected recursive fork bomb payload.",
                matchedDetail = ":(){ :|:& };:",
                threatCode = ThreatCode.FORK_BOMB
            )
        }

        reverseShellDevTcpRegex.find(text)?.let { match ->
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Reverse Shell Payload",
                description = "Detected /dev/tcp reverse shell payload.",
                matchedDetail = match.value,
                threatCode = ThreatCode.REVERSE_SHELL_TCP
            )
        }
        reverseShellNcRegex.find(text)?.let { match ->
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Reverse Shell Netcat Payload",
                description = "Detected Netcat reverse shell payload (nc -e /bin/sh).",
                matchedDetail = match.value,
                threatCode = ThreatCode.REVERSE_SHELL_NC
            )
        }

        if (rootPartitionTamperRegex.containsMatchIn(text)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "System Root Partition Tampering",
                description = "Detected attempt to remount /system as read-write.",
                matchedDetail = "mount remount,rw /system",
                threatCode = ThreatCode.SYSTEM_REMOUNT_RW
            )
        }
        rootTmpChmodRegex.find(text)?.let { match ->
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Privilege Escalation Exploit Vector",
                description = "Detected suspicious privilege escalation command targeting /data/local/tmp.",
                matchedDetail = match.value,
                threatCode = ThreatCode.TMP_PRIV_ESC
            )
        }

        return SecurityScanResult.Safe
    }

    private fun checkDisguisedBinaries(bytes: ByteArray, extension: String?): SecurityScanResult {
        // 仅当文件声称为文本后缀（或无扩展名）时判定为“伪装”；合法 .so/.exe/.dex/.class 直接正常进入 Hex
        val claimsText = extension == null || extension in textExtensions
        if (!claimsText) return SecurityScanResult.Safe

        if (isElfBinary(bytes)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.DISGUISED_EXECUTABLE,
                threatName = "Linux/Android ELF Executable Binary",
                description = "Detected ELF executable binary disguised as a text file.",
                isDisguisedBinary = true,
                matchedDetail = "ELF Magic (0x7F 'E' 'L' 'F')",
                threatCode = ThreatCode.DISGUISED_ELF
            )
        }

        if (isDexBinary(bytes)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.DISGUISED_EXECUTABLE,
                threatName = "Android DEX Executable Bytecode",
                description = "Detected Android DEX bytecode disguised as a text file.",
                isDisguisedBinary = true,
                matchedDetail = "DEX Magic (dex\\n / dey\\n)",
                threatCode = ThreatCode.DISGUISED_DEX
            )
        }

        if (isWindowsPeBinary(bytes)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.DISGUISED_EXECUTABLE,
                threatName = "Windows PE / DOS Executable Binary",
                description = "Detected Windows PE executable disguised as a text file.",
                isDisguisedBinary = true,
                matchedDetail = "PE/MZ Signature",
                threatCode = ThreatCode.DISGUISED_PE
            )
        }

        if (isMachOBinary(bytes)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.DISGUISED_EXECUTABLE,
                threatName = "Mach-O Native Executable Binary",
                description = "Detected Mach-O executable binary disguised as a text file.",
                isDisguisedBinary = true,
                matchedDetail = "Mach-O Magic",
                threatCode = ThreatCode.DISGUISED_MACHO
            )
        }

        if (isJavaClassBinary(bytes)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.DISGUISED_EXECUTABLE,
                threatName = "Compiled Java Bytecode / Universal Binary",
                description = "Detected compiled Java Class bytecode disguised as a text file.",
                isDisguisedBinary = true,
                matchedDetail = "0xCAFEBABE Magic",
                threatCode = ThreatCode.DISGUISED_JAVA_CLASS
            )
        }

        if (extension != null && extension in textExtensions && MagicBytes.isZipOrJar(bytes)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.DISGUISED_EXECUTABLE,
                threatName = "Disguised APK / Archive Package",
                description = "Detected APK or ZIP archive disguised with a text extension.",
                isDisguisedBinary = true,
                matchedDetail = "PK Signature (0x50 0x4B)",
                threatCode = ThreatCode.DISGUISED_APK_ZIP
            )
        }

        return SecurityScanResult.Safe
    }

    private fun checkBinarySmuggling(bytes: ByteArray): SecurityScanResult {
        if (bytes.size < 4) return SecurityScanResult.Safe

        // 1. 合法的带 BOM UTF-16：不仅看前 2 字节 BOM，还校验后续内容不含高比例控制字符（防止 FF FE 绕过）
        val hasUtf16BeBom = bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()
        val hasUtf16LeBom = bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() &&
            !(bytes.size >= 4 && bytes[2] == 0.toByte() && bytes[3] == 0.toByte())
        if (hasUtf16BeBom || hasUtf16LeBom) {
            return verifyUtf16PayloadPlausibility(bytes, offset = 2, bigEndian = hasUtf16BeBom)
        }

        // 2. 合法的无 BOM UTF-16（与 HeuristicCharsetDetector 共用检测逻辑，消除 Windows UTF-16 日志误报）
        val bomlessUtf16 = HeuristicCharsetDetector.detectBomlessUtf16(bytes)
        if (bomlessUtf16 != null) {
            return SecurityScanResult.Safe
        }

        // 3. 8-bit 文本扫描：检测异常 0x00 空字节与高比例非打印控制字节（豁免 ANSI 转义符 0x1B）
        val sampleLen = minOf(bytes.size, 1024)
        var nullByteCount = 0
        var controlByteCount = 0

        for (i in 0 until sampleLen) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) nullByteCount++
            if (b < 0x09 || (b in 0x0E..0x1F && b != 0x1B) || b == 0x7F) {
                controlByteCount++
            }
        }

        if (nullByteCount > 0) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.BINARY_SMUGGLING,
                threatName = "Null-Byte Binary Smuggling",
                description = "Detected unexpected NUL (0x00) bytes inside a declared text file.",
                isDisguisedBinary = true,
                matchedDetail = "Found $nullByteCount null bytes in sample",
                threatCode = ThreatCode.NULL_BYTE_SMUGGLING
            )
        }

        if (controlByteCount.toFloat() / sampleLen > 0.10f) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.BINARY_SMUGGLING,
                threatName = "Obfuscated Binary Smuggling",
                description = "Detected excessive non-printable control bytes (>10%) inside a declared text file.",
                isDisguisedBinary = true,
                matchedDetail = "Control char ratio: ${(controlByteCount.toFloat() / sampleLen * 100).toInt()}%",
                threatCode = ThreatCode.OBFUSCATED_BINARY_SMUGGLING
            )
        }

        return SecurityScanResult.Safe
    }

    private fun verifyUtf16PayloadPlausibility(
        bytes: ByteArray,
        offset: Int,
        bigEndian: Boolean
    ): SecurityScanResult {
        val sampleEnd = minOf(bytes.size, offset + 1024)
        val unitCount = (sampleEnd - offset) / 2
        if (unitCount == 0) return SecurityScanResult.Safe
        var controlUnits = 0
        for (i in 0 until unitCount) {
            val b0 = bytes[offset + i * 2].toInt() and 0xFF
            val b1 = bytes[offset + i * 2 + 1].toInt() and 0xFF
            val unit = if (bigEndian) (b0 shl 8) or b1 else (b1 shl 8) or b0
            if (unit == 0 || (unit < 0x09) || (unit in 0x0E..0x1F && unit != 0x1B) || unit == 0x7F) {
                controlUnits++
            }
        }
        if (controlUnits.toFloat() / unitCount > 0.10f) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.BINARY_SMUGGLING,
                threatName = "Obfuscated Binary Smuggling",
                description = "Detected suspicious binary payload hidden behind a UTF-16 BOM.",
                isDisguisedBinary = true,
                matchedDetail = "UTF-16 control unit ratio: ${(controlUnits.toFloat() / unitCount * 100).toInt()}%",
                threatCode = ThreatCode.OBFUSCATED_BINARY_SMUGGLING
            )
        }
        return SecurityScanResult.Safe
    }

    private fun isElfBinary(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return bytes[0] == 0x7F.toByte() &&
            bytes[1] == 0x45.toByte() &&
            bytes[2] == 0x4C.toByte() &&
            bytes[3] == 0x46.toByte()
    }

    private fun isDexBinary(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val prefix = String(bytes, 0, 4, Charsets.US_ASCII)
        return prefix == "dex\n" || prefix == "dey\n"
    }

    private fun isWindowsPeBinary(bytes: ByteArray): Boolean {
        if (bytes.size < 64) return false
        if (bytes[0] != 0x4D.toByte() || bytes[1] != 0x5A.toByte()) return false
        val peOffset = (bytes[0x3C].toInt() and 0xFF) or
            ((bytes[0x3D].toInt() and 0xFF) shl 8) or
            ((bytes[0x3E].toInt() and 0xFF) shl 16) or
            ((bytes[0x3F].toInt() and 0xFF) shl 24)
        if (peOffset !in 64..(bytes.size - 4)) return false
        return bytes[peOffset] == 0x50.toByte() &&
            bytes[peOffset + 1] == 0x45.toByte() &&
            bytes[peOffset + 2] == 0x00.toByte() &&
            bytes[peOffset + 3] == 0x00.toByte()
    }

    private fun isMachOBinary(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF

        return (b0 == 0xFE && b1 == 0xED && b2 == 0xFA && b3 == 0xCE) ||
            (b0 == 0xCE && b1 == 0xFA && b2 == 0xED && b3 == 0xFE) ||
            (b0 == 0xFE && b1 == 0xED && b2 == 0xFA && b3 == 0xCF) ||
            (b0 == 0xCF && b1 == 0xFA && b2 == 0xED && b3 == 0xFE)
    }

    private fun isJavaClassBinary(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        return b0 == 0xCA && b1 == 0xFE && b2 == 0xBA && b3 == 0xBE
    }

    private fun extractExtension(fileName: String?): String? {
        if (fileName.isNullOrBlank()) return null
        val lower = fileName.lowercase(Locale.ROOT).trim()
        if (lower == "dockerfile" || lower.endsWith(".dockerfile")) return "dockerfile"
        val lastDot = lower.lastIndexOf('.')
        if (lastDot < 0 || lastDot == lower.length - 1) return null
        return lower.substring(lastDot + 1)
    }
}
