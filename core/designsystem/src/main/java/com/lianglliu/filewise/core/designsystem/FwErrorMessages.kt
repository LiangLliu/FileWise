package com.lianglliu.filewise.core.designsystem

import com.lianglliu.filewise.core.common.FwError
import java.util.Locale

/** FwError → 用户可见文案（title/body）的集中映射，杜绝散落在 UI 层的硬编码错误串。 */
fun FwError.titleText(): UiText = when (this) {
    is FwError.PermissionDenied -> UiText.StringResource(R.string.err_permission_title)
    FwError.UriExpired -> UiText.StringResource(R.string.err_uri_expired_title)
    is FwError.NotFound -> UiText.StringResource(R.string.err_not_found_title)
    is FwError.Io -> UiText.StringResource(R.string.err_unknown_title)
    is FwError.TooLarge -> UiText.StringResource(R.string.err_too_large_title)
    is FwError.ImageTooLarge -> UiText.StringResource(R.string.err_image_too_large_title)
    FwError.OutOfMemory -> UiText.StringResource(R.string.err_unknown_title)
    is FwError.JsonSyntax -> UiText.StringResource(R.string.err_json_syntax_title)
    is FwError.JsonTooDeep -> UiText.StringResource(R.string.err_json_too_deep_title)
    is FwError.DecodeFailed -> UiText.StringResource(R.string.err_decode_failed_title)
    is FwError.SecurityThreat -> UiText.StringResource(R.string.err_security_threat_title)
    is FwError.Unknown -> UiText.StringResource(R.string.err_unknown_title)
}

fun FwError.bodyText(): UiText = when (this) {
    is FwError.PermissionDenied -> UiText.StringResource(R.string.err_permission_body)
    FwError.UriExpired -> UiText.StringResource(R.string.err_uri_expired_body)
    is FwError.NotFound -> UiText.StringResource(R.string.err_not_found_body)
    is FwError.Io -> UiText.StringResource(R.string.err_unknown_body)
    is FwError.TooLarge -> UiText.StringResource(
        R.string.err_too_large_body,
        listOf(formatBytes(sizeBytes), formatBytes(limitBytes))
    )
    is FwError.ImageTooLarge -> UiText.StringResource(
        R.string.err_image_too_large_body,
        listOf("${width}×$height", maxPixels.toString())
    )
    FwError.OutOfMemory -> UiText.StringResource(R.string.err_unknown_body)
    is FwError.JsonSyntax -> UiText.StringResource(R.string.err_json_syntax_body, listOf(line, column))
    is FwError.JsonTooDeep -> UiText.StringResource(R.string.err_json_too_deep_body, listOf(maxDepth))
    is FwError.DecodeFailed -> UiText.StringResource(R.string.err_decode_failed_body, listOf(charsetName))
    is FwError.SecurityThreat -> UiText.StringResource(
        R.string.err_security_threat_body,
        listOf(threatName, description)
    )
    is FwError.Unknown -> UiText.StringResource(R.string.err_unknown_body)
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.getDefault(), "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.getDefault(), "%.1f MB", mb)
}
