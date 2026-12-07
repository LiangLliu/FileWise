package com.lianglliu.filewise

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri

/**
 * 尽力持久化 SAF URI 权限：优先申请 READ|WRITE；若文档提供方仅授 READ（下载目录/云盘常见），
 * 自动降级为仅申请 READ，避免整次持久化静默失败导致近期文件立即出现 UriExpired。
 */
internal fun takePersistableUriPermissionBestEffort(
    contentResolver: ContentResolver,
    uri: Uri
) {
    try {
        contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
    } catch (_: SecurityException) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Throwable) {
            // 非 persistable 授权（如外部临时 VIEW Intent）安全忽略
        }
    } catch (_: Throwable) {
    }
}

/**
 * 移除近期文件记录时同步释放对应的 SAF 持久化授权，防止长期使用触及系统 128/512 条上限。
 */
internal fun releasePersistableUriPermissionBestEffort(
    contentResolver: ContentResolver,
    uri: Uri
) {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    try {
        contentResolver.releasePersistableUriPermission(uri, flags)
    } catch (_: Throwable) {
        try {
            contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Throwable) {
        }
    }
}
