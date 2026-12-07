package com.lianglliu.filewise.core.common

sealed interface FwError {
    data class PermissionDenied(val detail: String? = null) : FwError
    data object UriExpired : FwError
    data class NotFound(val detail: String? = null) : FwError
    data class Io(val message: String? = null) : FwError
    data class TooLarge(val sizeBytes: Long, val limitBytes: Long) : FwError
    /** T3 解压炸弹防护：图片像素尺寸超过安全解码上限。 */
    data class ImageTooLarge(val width: Int, val height: Int, val maxPixels: Long) : FwError
    data object OutOfMemory : FwError
    data class JsonSyntax(val line: Int, val column: Int, val message: String) : FwError
    data class JsonTooDeep(val maxDepth: Int) : FwError
    data class DecodeFailed(val charsetName: String) : FwError
    /** 安全威胁防护：检测到伪装可执行文件、已知病毒特征码或破坏性恶意脚本载荷。 */
    data class SecurityThreat(
        val threatType: String,
        val threatName: String,
        val description: String,
        val isDisguisedBinary: Boolean = false,
        val threatCode: String = ""
    ) : FwError
    data class Unknown(val throwable: Throwable? = null) : FwError
}
