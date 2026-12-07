package com.lianglliu.filewise.core.designsystem

import com.lianglliu.filewise.core.common.FwError
import java.util.Locale

/** FwError → 用户可见文案（title/body）的集中映射，杜绝散落在 UI 层的硬编码错误串。 */
fun FwError.titleText(): UiText = when (this) {
    is FwError.PermissionDenied -> UiText.StringResource(R.string.err_permission_title)
    FwError.UriExpired -> UiText.StringResource(R.string.err_uri_expired_title)
    is FwError.NotFound -> UiText.StringResource(R.string.err_not_found_title)
    is FwError.Io -> UiText.StringResource(R.string.err_io_title)
    is FwError.TooLarge -> UiText.StringResource(R.string.err_too_large_title)
    is FwError.ImageTooLarge -> UiText.StringResource(R.string.err_image_too_large_title)
    FwError.OutOfMemory -> UiText.StringResource(R.string.err_oom_title)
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
    is FwError.Io -> UiText.StringResource(R.string.err_io_body)
    is FwError.TooLarge -> UiText.StringResource(
        R.string.err_too_large_body,
        listOf(formatBytes(sizeBytes), formatBytes(limitBytes))
    )
    is FwError.ImageTooLarge -> UiText.StringResource(
        R.string.err_image_too_large_body,
        listOf("${width}×$height", formatPixels(maxPixels))
    )
    FwError.OutOfMemory -> UiText.StringResource(R.string.err_oom_body)
    is FwError.JsonSyntax -> UiText.StringResource(R.string.err_json_syntax_body, listOf(line, column))
    is FwError.JsonTooDeep -> UiText.StringResource(R.string.err_json_too_deep_body, listOf(maxDepth))
    is FwError.DecodeFailed -> UiText.StringResource(R.string.err_decode_failed_body, listOf(charsetName))
    is FwError.SecurityThreat -> UiText.StringResource(
        R.string.err_security_threat_body,
        listOf(threatName, localizedThreatDescription(threatCode, description))
    )
    is FwError.Unknown -> UiText.StringResource(R.string.err_unknown_body)
}

private fun localizedThreatDescription(threatCode: String, fallback: String): UiText {
    val resId = when (threatCode) {
        "EICAR_SIGNATURE" -> R.string.threat_desc_eicar
        "DESTRUCTIVE_WIPE" -> R.string.threat_desc_destructive_wipe
        "RAW_DISK_WIPE" -> R.string.threat_desc_raw_disk_wipe
        "PARTITION_FORMAT" -> R.string.threat_desc_partition_format
        "FORK_BOMB" -> R.string.threat_desc_fork_bomb
        "REVERSE_SHELL_TCP" -> R.string.threat_desc_reverse_shell_tcp
        "REVERSE_SHELL_NC" -> R.string.threat_desc_reverse_shell_nc
        "SYSTEM_REMOUNT_RW" -> R.string.threat_desc_system_remount_rw
        "TMP_PRIV_ESC" -> R.string.threat_desc_tmp_priv_esc
        "DISGUISED_ELF" -> R.string.threat_desc_disguised_elf
        "DISGUISED_DEX" -> R.string.threat_desc_disguised_dex
        "DISGUISED_PE" -> R.string.threat_desc_disguised_pe
        "DISGUISED_MACHO" -> R.string.threat_desc_disguised_macho
        "DISGUISED_JAVA_CLASS" -> R.string.threat_desc_disguised_java_class
        "DISGUISED_APK_ZIP" -> R.string.threat_desc_disguised_apk_zip
        "NULL_BYTE_SMUGGLING" -> R.string.threat_desc_null_byte_smuggling
        "OBFUSCATED_BINARY_SMUGGLING" -> R.string.threat_desc_obfuscated_binary_smuggling
        else -> null
    }
    return if (resId != null) UiText.StringResource(resId) else UiText.DynamicString(fallback)
}

fun formatBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    if (safe < 1024L) return "$safe B"
    val kb = safe / 1024.0
    if (kb < 1024.0) return String.format(Locale.getDefault(), "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.getDefault(), "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.getDefault(), "%.2f GB", gb)
}

fun formatPixels(pixels: Long): String {
    val safe = pixels.coerceAtLeast(0L)
    return if (safe >= 1_000_000L) {
        String.format(Locale.getDefault(), "%.0f MP", safe / 1_000_000.0)
    } else {
        String.format(Locale.getDefault(), "%,d", safe)
    }
}
