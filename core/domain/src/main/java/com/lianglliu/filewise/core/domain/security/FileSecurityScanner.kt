package com.lianglliu.filewise.core.domain.security

import com.lianglliu.filewise.core.common.FwError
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
 * 安全扫描结果。
 */
sealed interface SecurityScanResult {
    data object Safe : SecurityScanResult

    data class ThreatDetected(
        val category: ThreatCategory,
        val threatName: String,
        val description: String,
        val isDisguisedBinary: Boolean = false,
        val matchedDetail: String? = null
    ) : SecurityScanResult {
        fun toFwError(): FwError.SecurityThreat = FwError.SecurityThreat(
            threatType = category.name,
            threatName = threatName,
            description = description,
            isDisguisedBinary = isDisguisedBinary
        )
    }
}

/**
 * 文件安全与防病毒校验器。
 *
 * 核心防御原则：
 * 1. 绝不执行任何用户输入或文件脚本（零执行通道）。
 * 2. 严防二进制可执行文件（ELF/DEX/PE/Mach-O/Class）通过改扩展名（如 .txt/.log/.json）伪装绕过检测。
 * 3. 严格识别反病毒标准特征码（EICAR）及破坏性清盘/Fork 炸弹/反弹 Shell 等已知高危载荷。
 * 4. 检测文本走私（空字节与二进制注入），防止内存越界或解析溢出。
 */
class FileSecurityScanner {

    private val textExtensions = setOf(
        "txt", "log", "text", "nfo", "err", "out", "md", "markdown", "diff", "patch",
        "json", "jsonl", "ndjson", "geojson", "xml", "html", "htm", "svg", "yaml", "yml",
        "toml", "ini", "conf", "config", "properties", "csv", "tsv",
        "java", "kt", "kts", "groovy", "gradle", "scala", "js", "ts", "css", "py", "sh", "bash",
        "sql", "c", "cpp", "h", "hpp", "rs", "go", "swift", "dockerfile"
    )

    // EICAR 标准测试病毒签名
    private val eicarSignature = "X5O!P%@AP[4\\PZX54(P^)7CC)7}\$EICAR-STANDARD-ANTIVIRUS-TEST-FILE!\$H+H*"

    // 高危恶意脚本正则
    private val destructiveWipeRegex = Regex(
        """rm\s+(-[a-zA-Z]*[rf][a-zA-Z]*)\s+([/~*]|--no-preserve-root)(\s+|$)""",
        RegexOption.IGNORE_CASE
    )
    private val diskWipeRegex = Regex(
        """dd\s+if=/dev/(zero|urandom)\s+of=/dev/""",
        RegexOption.IGNORE_CASE
    )
    private val formatPartitionRegex = Regex(
        """mkfs\.(ext[234]|vfat|ntfs|xfs)\s+/dev/""",
        RegexOption.IGNORE_CASE
    )
    private val forkBombBashRegex = Regex(
        """:\(\)\s*\{\s*:\s*\|\s*:\s*&\s*\}\s*;\s*:"""
    )
    private val forkBombNamedRegex = Regex(
        """\w+\(\)\s*\{\s*\w+\s*\|\s*\w+\s*&\s*\}\s*;\s*\w+"""
    )
    private val reverseShellDevTcpRegex = Regex(
        """/dev/tcp/\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}/\d+"""
    )
    private val reverseShellNcRegex = Regex(
        """nc(\.traditional)?\s+.*-e\s+/bin/(ba)?sh""",
        RegexOption.IGNORE_CASE
    )
    private val rootPartitionTamperRegex = Regex(
        """mount\s+-o\s+remount,rw\s+/system""",
        RegexOption.IGNORE_CASE
    )
    private val rootTmpChmodRegex = Regex(
        """chmod\s+(777|a\+x|u\+s)\s+/data/local/tmp""",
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

        // 1. 二进制魔数检查：严防各类可执行二进制伪装为文本
        if (headerBytes != null && headerBytes.isNotEmpty()) {
            val binaryCheck = checkDisguisedBinaries(headerBytes, ext)
            if (binaryCheck is SecurityScanResult.ThreatDetected) {
                return binaryCheck
            }
        }

        // 2. 文本特征与恶意载荷扫描（EICAR 病毒特征码、破坏性指令、反弹 Shell 等）
        val textToScan = textSample ?: if (headerBytes != null && headerBytes.isNotEmpty()) {
            runCatching { String(headerBytes, Charsets.UTF_8) }.getOrNull()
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
        // A. 行业标准 EICAR 病毒特征码检测
        if (text.contains(eicarSignature, ignoreCase = true) ||
            text.contains("EICAR-STANDARD-ANTIVIRUS-TEST-FILE", ignoreCase = true)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.VIRUS_SIGNATURE,
                threatName = "EICAR-Standard-AV-Test",
                description = "检测到反病毒行业标准测试病毒特征码 (EICAR)",
                matchedDetail = "EICAR Signature Match"
            )
        }

        // B. 破坏性清盘/格式化指令
        if (destructiveWipeRegex.containsMatchIn(text)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Destructive Wipe Command",
                description = "检测到破坏系统根目录或全盘文件的极高危指令 (rm -rf /)",
                matchedDetail = destructiveWipeRegex.find(text)?.value
            )
        }
        if (diskWipeRegex.containsMatchIn(text)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Raw Disk Wipe Command",
                description = "检测到对系统原始块设备进行零填充清空的破坏性指令 (dd to /dev/)",
                matchedDetail = diskWipeRegex.find(text)?.value
            )
        }
        if (formatPartitionRegex.containsMatchIn(text)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Partition Format Command",
                description = "检测到针对底层磁盘分区的强制格式化破坏性指令 (mkfs)",
                matchedDetail = formatPartitionRegex.find(text)?.value
            )
        }

        // C. 拒绝服务 Fork 炸弹
        if (forkBombBashRegex.containsMatchIn(text) || forkBombNamedRegex.containsMatchIn(text)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Denial of Service Fork Bomb",
                description = "检测到试图耗尽系统进程与内存资源的恶意 Fork 炸弹代码",
                matchedDetail = ":(){ :|:& };:"
            )
        }

        // D. 未经授权的反弹 Shell
        if (reverseShellDevTcpRegex.containsMatchIn(text)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Reverse Shell Payload",
                description = "检测到尝试建立未经授权远程控制的 /dev/tcp 反弹 Shell 指令",
                matchedDetail = reverseShellDevTcpRegex.find(text)?.value
            )
        }
        if (reverseShellNcRegex.containsMatchIn(text)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Reverse Shell Netcat Payload",
                description = "检测到使用 Netcat 监听或反弹 Shell 的指令 (nc -e /bin/sh)",
                matchedDetail = reverseShellNcRegex.find(text)?.value
            )
        }

        // E. Android 提权与系统分区篡改
        if (rootPartitionTamperRegex.containsMatchIn(text)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "System Root Partition Tampering",
                description = "检测到试图将 /system 系统分区重新挂载为可读写的高危指令",
                matchedDetail = "mount remount,rw /system"
            )
        }
        if (rootTmpChmodRegex.containsMatchIn(text)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.MALICIOUS_SCRIPT,
                threatName = "Privilege Escalation Exploit Vector",
                description = "检测到修改 /data/local/tmp 提权执行权限的高危指令",
                matchedDetail = rootTmpChmodRegex.find(text)?.value
            )
        }

        return SecurityScanResult.Safe
    }

    private fun checkDisguisedBinaries(bytes: ByteArray, extension: String?): SecurityScanResult {
        // 1. Linux / Android 原生可执行文件 (ELF: \x7fELF)
        if (isElfBinary(bytes)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.DISGUISED_EXECUTABLE,
                threatName = "Linux/Android ELF Executable Binary",
                description = "检测到伪装为文本的 ELF 原生二进制可执行程序或共享库",
                isDisguisedBinary = true,
                matchedDetail = "ELF Magic (0x7F 'E' 'L' 'F')"
            )
        }

        // 2. Android Dalvik/ART 可执行字节码 (DEX: dex\n / dey\n)
        if (isDexBinary(bytes)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.DISGUISED_EXECUTABLE,
                threatName = "Android DEX Executable Bytecode",
                description = "检测到伪装为文本的 Android Dalvik/ART 可执行字节码文件",
                isDisguisedBinary = true,
                matchedDetail = "DEX Magic (dex\\n / dey\\n)"
            )
        }

        // 3. Windows PE / DOS 可执行文件 (.exe, .dll, .sys)
        if (isWindowsPeBinary(bytes)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.DISGUISED_EXECUTABLE,
                threatName = "Windows PE / DOS Executable Binary",
                description = "检测到伪装为文本的 Windows PE 可执行程序或动态链接库 (.exe / .dll)",
                isDisguisedBinary = true,
                matchedDetail = "PE/MZ Signature"
            )
        }

        // 4. macOS / iOS Mach-O 原生二进制
        if (isMachOBinary(bytes)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.DISGUISED_EXECUTABLE,
                threatName = "Mach-O Native Executable Binary",
                description = "检测到伪装为文本的 Mach-O 原生可执行二进制文件",
                isDisguisedBinary = true,
                matchedDetail = "Mach-O Magic"
            )
        }

        // 5. Java Class 字节码 / Universal Binary (0xCAFEBABE)
        if (isJavaClassBinary(bytes)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.DISGUISED_EXECUTABLE,
                threatName = "Compiled Java Bytecode / Universal Binary",
                description = "检测到伪装为文本的编译后 Java Class 字节码或 Universal 二进制文件",
                isDisguisedBinary = true,
                matchedDetail = "0xCAFEBABE Magic"
            )
        }

        // 6. 伪装成普通文本的 ZIP / APK 压缩包
        if (extension != null && extension in textExtensions && isZipOrApk(bytes)) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.DISGUISED_EXECUTABLE,
                threatName = "Disguised APK / Archive Package",
                description = "检测到改名为文本后缀的 APK 安装包或 ZIP 归档包",
                isDisguisedBinary = true,
                matchedDetail = "PK Signature (0x50 0x4B)"
            )
        }

        return SecurityScanResult.Safe
    }

    private fun checkBinarySmuggling(bytes: ByteArray): SecurityScanResult {
        if (bytes.size < 4) return SecurityScanResult.Safe
        // 允许合法的 UTF-16 字节序标记 (0xFE 0xFF 或 0xFF 0xFE)
        val isUtf16 = (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) ||
                (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte())
        if (isUtf16) return SecurityScanResult.Safe

        // 非 UTF-16 的声明文本中，严禁存在 0x00 空字节（空字节是常见的 C 字符串截断与二进制注入载体）
        val sampleLen = minOf(bytes.size, 1024)
        var nullByteCount = 0
        var controlByteCount = 0

        for (i in 0 until sampleLen) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) nullByteCount++
            // 控制字符（除常见文本排版字符 \t(9), \n(10), \r(13) 之外）
            if (b < 0x09 || (b in 0x0E..0x1F) || b == 0x7F) {
                controlByteCount++
            }
        }

        if (nullByteCount > 0) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.BINARY_SMUGGLING,
                threatName = "Null-Byte Binary Smuggling",
                description = "文本头部检测到异常空字节 (0x00)，疑为伪装文本的恶意注入或隐藏二进制代码",
                isDisguisedBinary = true,
                matchedDetail = "Found $nullByteCount null bytes in sample"
            )
        }

        // 异常控制字符比例超过 10%
        if (controlByteCount.toFloat() / sampleLen > 0.10f) {
            return SecurityScanResult.ThreatDetected(
                category = ThreatCategory.BINARY_SMUGGLING,
                threatName = "Obfuscated Binary Smuggling",
                description = "文本头部非打印控制字符比例异常（高于 10%），疑为混淆混入的二进制载荷",
                isDisguisedBinary = true,
                matchedDetail = "Control char ratio: ${(controlByteCount.toFloat() / sampleLen * 100).toInt()}%"
            )
        }

        return SecurityScanResult.Safe
    }

    private fun isElfBinary(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return bytes[0] == 0x7F.toByte() &&
                bytes[1] == 0x45.toByte() && // 'E'
                bytes[2] == 0x4C.toByte() && // 'L'
                bytes[3] == 0x46.toByte()    // 'F'
    }

    private fun isDexBinary(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val prefix = String(bytes, 0, 4, Charsets.US_ASCII)
        return prefix == "dex\n" || prefix == "dey\n"
    }

    private fun isWindowsPeBinary(bytes: ByteArray): Boolean {
        if (bytes.size < 64) return false
        // 'M', 'Z'
        if (bytes[0] != 0x4D.toByte() || bytes[1] != 0x5A.toByte()) return false
        // 读取 PE 签名偏移（offset 0x3C 处的 32 位小端整数）
        val peOffset = (bytes[0x3C].toInt() and 0xFF) or
                ((bytes[0x3D].toInt() and 0xFF) shl 8) or
                ((bytes[0x3E].toInt() and 0xFF) shl 16) or
                ((bytes[0x3F].toInt() and 0xFF) shl 24)
        if (peOffset in 64..(bytes.size - 4)) {
            return bytes[peOffset] == 0x50.toByte() &&     // 'P'
                    bytes[peOffset + 1] == 0x45.toByte() && // 'E'
                    bytes[peOffset + 2] == 0x00.toByte() &&
                    bytes[peOffset + 3] == 0x00.toByte()
        }
        // 如果文件偏小但明确有有效 PE 偏移指针范围，判定为 PE/DOS 可执行
        return peOffset in 64..4096
    }

    private fun isMachOBinary(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF

        return (b0 == 0xFE && b1 == 0xED && b2 == 0xFA && b3 == 0xCE) || // 32-bit BE
                (b0 == 0xCE && b1 == 0xFA && b2 == 0xED && b3 == 0xFE) || // 32-bit LE
                (b0 == 0xFE && b1 == 0xED && b2 == 0xFA && b3 == 0xCF) || // 64-bit BE
                (b0 == 0xCF && b1 == 0xFA && b2 == 0xED && b3 == 0xFE)    // 64-bit LE
    }

    private fun isJavaClassBinary(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        return b0 == 0xCA && b1 == 0xFE && b2 == 0xBA && b3 == 0xBE
    }

    private fun isZipOrApk(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte() || bytes[2] == 0x07.toByte()) &&
                (bytes[3] == 0x04.toByte() || bytes[3] == 0x06.toByte() || bytes[3] == 0x08.toByte())
    }

    private fun extractExtension(fileName: String?): String? {
        if (fileName.isNullOrBlank()) return null
        val lower = fileName.lowercase(Locale.ROOT).trim()
        val lastDot = lower.lastIndexOf('.')
        if (lastDot < 0 || lastDot == lower.length - 1) return null
        return lower.substring(lastDot + 1)
    }
}
