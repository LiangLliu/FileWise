package com.lianglliu.filewise.core.data.file

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.lianglliu.filewise.core.model.FileDescriptor
import com.lianglliu.filewise.core.model.Limits
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

interface FileDataSource {
    fun getFileDescriptor(uri: Uri): FileDescriptor
    fun openInputStream(uri: Uri): InputStream?
    fun openOutputStream(uri: Uri): OutputStream?
    fun readHeaderBytes(uri: Uri, maxBytes: Int = 512): ByteArray?
}

/**
 * 标记被安全策略拒绝的内部沙盒访问（区别于 SAF 授权过期）。
 */
class InternalSandboxAccessException(message: String) : SecurityException(message)

class ContentResolverFileDataSource(
    private val contentResolver: ContentResolver,
    private val appDataDir: File? = null
) : FileDataSource {

    override fun getFileDescriptor(uri: Uri): FileDescriptor {
        assertSafeUri(uri)
        var displayName = uri.lastPathSegment?.take(Limits.DISPLAY_NAME_MAX_CHARS) ?: "unknown_file"
        var sizeBytes = -1L
        var isWritable = false
        var lastModified = 0L
        val mimeType = try {
            contentResolver.getType(uri)
        } catch (e: SecurityException) {
            throw e
        } catch (_: Throwable) {
            null
        }

        val fullProjection = arrayOf(
            OpenableColumns.DISPLAY_NAME,
            OpenableColumns.SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS
        )
        val basicProjection = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)

        fun readCursor(cursor: Cursor) {
            if (!cursor.moveToFirst()) return
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                displayName = cursor.getString(nameIndex).take(Limits.DISPLAY_NAME_MAX_CHARS)
            }
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                sizeBytes = cursor.getLong(sizeIndex)
            }
            val modIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            if (modIndex >= 0 && !cursor.isNull(modIndex)) {
                lastModified = cursor.getLong(modIndex)
            }
            val flagsIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
            if (flagsIndex >= 0 && !cursor.isNull(flagsIndex)) {
                val flags = cursor.getInt(flagsIndex)
                isWritable = (flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
            }
        }

        var queried = false
        try {
            contentResolver.query(uri, fullProjection, null, null, null)?.use {
                readCursor(it)
                queried = true
            }
        } catch (e: SecurityException) {
            throw e
        } catch (_: Throwable) {
            // 部分第三方 provider 不识别 DocumentsContract 扩展列，回退基础列
        }

        if (!queried) {
            try {
                contentResolver.query(uri, basicProjection, null, null, null)?.use { readCursor(it) }
            } catch (e: SecurityException) {
                throw e
            } catch (_: Throwable) {}
        }

        if (sizeBytes < 0) {
            try {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length >= 0) sizeBytes = afd.length
                }
            } catch (e: SecurityException) {
                throw e
            } catch (_: Throwable) {}
        }

        return FileDescriptor(
            uriString = uri.toString(),
            displayName = displayName,
            sizeBytes = maxOf(sizeBytes, 0L),
            mimeType = mimeType,
            isWritable = isWritable,
            lastModified = lastModified
        )
    }

    // SecurityException / FileNotFoundException / IOException 必须如实穿透，由 Repository 精确映射错误类型
    override fun openInputStream(uri: Uri): InputStream? {
        assertSafeUri(uri)
        return contentResolver.openInputStream(uri)
    }

    override fun openOutputStream(uri: Uri): OutputStream? {
        assertSafeUri(uri)
        // 优先使用 "wt"（Android 10+ 覆盖截断），对不支持 "wt" 的第三方 SAF（如 SMB/Nextcloud）按序回退
        val modes = arrayOf("wt", "rwt", "w")
        var lastUnsupported: Throwable? = null
        for (mode in modes) {
            try {
                return contentResolver.openOutputStream(uri, mode)
            } catch (e: SecurityException) {
                throw e
            } catch (e: FileNotFoundException) {
                throw e
            } catch (e: IllegalArgumentException) {
                lastUnsupported = e
            } catch (e: UnsupportedOperationException) {
                lastUnsupported = e
            }
        }
        if (lastUnsupported != null) {
            throw IOException("Provider does not support write modes", lastUnsupported)
        }
        return null
    }

    override fun readHeaderBytes(uri: Uri, maxBytes: Int): ByteArray? {
        assertSafeUri(uri)
        require(maxBytes >= 0) { "maxBytes must be non-negative" }
        if (maxBytes == 0) return ByteArray(0)
        return contentResolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(maxBytes)
            var offset = 0
            // 循环读取直到填满 maxBytes 或真正到达 EOF，修复网络/管道 SAF 流单次 read() 短读缺陷
            while (offset < maxBytes) {
                val read = stream.read(buffer, offset, maxBytes - offset)
                if (read == -1) break
                offset += read
            }
            if (offset == maxBytes) buffer else buffer.copyOf(offset)
        }
    }

    /**
     * 安全防线：阻止外部 Intent 通过 `file://` URI（含符号链接或 `/proc/self`）读取或覆写本应用私有沙盒目录。
     */
    @SuppressLint("SdCardPath")
    private fun assertSafeUri(uri: Uri) {
        val scheme = try { uri.scheme } catch (_: Throwable) { null }
        if (!scheme.equals("file", ignoreCase = true)) return
        val rawPath = try { uri.path } catch (_: Throwable) { null } ?: return
        val canonicalPath = try {
            File(rawPath).canonicalPath
        } catch (_: Throwable) {
            rawPath
        }
        val pidPrefix = "/proc/${runCatching { Process.myPid() }.getOrDefault(-1)}"
        if (canonicalPath == "/proc/self" || canonicalPath.startsWith("/proc/self/") ||
            (pidPrefix != "/proc/-1" && (canonicalPath == pidPrefix || canonicalPath.startsWith("$pidPrefix/")))
        ) {
            throw InternalSandboxAccessException("Blocked access to process procfs path")
        }
        val sandboxCanonical = try {
            appDataDir?.canonicalPath
        } catch (_: Throwable) {
            appDataDir?.absolutePath
        }
        if (sandboxCanonical != null &&
            (canonicalPath == sandboxCanonical || canonicalPath.startsWith("$sandboxCanonical/"))
        ) {
            throw InternalSandboxAccessException("Blocked access to app private sandbox directory")
        }
        // 纵深防御：即使未传入 appDataDir，也拦截明显的本包私有目录路径
        if (canonicalPath.contains("/data/data/com.lianglliu.filewise") ||
            Regex("^/data/user/\\d+/com\\.lianglliu\\.filewise(?:/|$)").containsMatchIn(canonicalPath)
        ) {
            throw InternalSandboxAccessException("Blocked access to FileWise private data directory")
        }
    }
}
